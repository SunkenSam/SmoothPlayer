package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Transfers a single file to `<localPath>.part` with strict cancellation,
 * Range resume (200 / 206 / 416), buffered high-throughput I/O, monotonic speed/ETA,
 * MD5 verification, exponential backoff retry, and atomic rename to final path.
 *
 * Pure JVM + java.net so it can be unit-tested against a local fake HTTP server.
 */
class DownloadTask(
    val record: DownloadRecord,
    private val requestProvider: suspend () -> StreamRequest?,
    private val onUnauthorized: suspend () -> Boolean,
    private val canUseNetwork: (wifiOnly: Boolean) -> Boolean,
    private val availableBytes: () -> Long,
    private val onProgress: (downloadedBytes: Long, speedBytesPerSec: Long, etaSeconds: Long, sizeBytes: Long) -> Unit,
    private val onVerifying: () -> Unit,
    private val retryDelaysMs: List<Long> = DEFAULT_RETRY_DELAYS_MS,
) {
    @Volatile
    var connection: HttpURLConnection? = null
        private set

    @Volatile
    private var cancelledByCaller: Boolean = false

    fun disconnectForStop() {
        cancelledByCaller = true
        try {
            connection?.disconnect()
        } catch (_: Throwable) {}
    }

    sealed interface Result {
        data class Done(val finalBytes: Long, val md5: String) : Result
        data class Waiting(val reason: String, val downloadedBytes: Long) : Result
        data class Failed(val reason: String, val downloadedBytes: Long) : Result
        data object Cancelled : Result
    }

    private fun monotonicMs(): Long = System.nanoTime() / 1_000_000L

    suspend fun run(): Result {
        val finalFile = File(record.localPath)
        val partFile = File(record.partPath)
        partFile.parentFile?.mkdirs()

        // Legacy v2.3.2 migration: only move finalFile to .part if size does not match expected.
        if (!partFile.exists() && finalFile.exists() && finalFile.length() > 0L &&
            (record.sizeBytes <= 0L || finalFile.length() != record.sizeBytes)
        ) {
            finalFile.renameTo(partFile)
        }

        var expectedSize = record.sizeBytes
        var attempt = 0
        var attemptStartBytes = -1L
        var retried401 = false
        var forceFromZero = false
        var lastPartBytes = if (partFile.exists()) partFile.length() else 0L

        while (true) {
            coroutineContext.ensureActive()
            if (cancelledByCaller) return Result.Cancelled

            if (!canUseNetwork(record.wifiOnly)) {
                return Result.Waiting(
                    if (record.wifiOnly) "Waiting for Wi-Fi" else "Waiting for connection",
                    lastPartBytes,
                )
            }

            val currentOffset = if (!forceFromZero && partFile.exists()) partFile.length() else 0L
            forceFromZero = false
            lastPartBytes = currentOffset
            if (attemptStartBytes < 0L) attemptStartBytes = currentOffset
            if (currentOffset - attemptStartBytes >= 8L * 1024 * 1024) {
                attempt = 0
                attemptStartBytes = currentOffset
            }
            if (expectedSize > 0L) {
                val remaining = (expectedSize - currentOffset).coerceAtLeast(0L)
                if (remaining > availableBytes()) {
                    return Result.Waiting("Waiting for storage space", currentOffset)
                }
            }

            // If partial file already matches expected size, verify inside error handling.
            if (expectedSize > 0L && currentOffset == expectedSize) {
                return try {
                    verifyAndCommit(partFile, finalFile, expectedSize)
                } catch (ce: CancellationException) {
                    Result.Cancelled
                } catch (t: Throwable) {
                    if (cancelledByCaller) Result.Cancelled
                    else Result.Failed(t.message ?: "Verification failed", currentOffset)
                }
            }

            val req = requestProvider()
                ?: return Result.Failed("Not signed in to Google Drive", currentOffset)

            var conn: HttpURLConnection? = null
            try {
                conn = (URL(req.url).openConnection() as HttpURLConnection).apply {
                    req.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    // Prevent transparent gzip compression which corrupts Range offsets and Content-Length
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("Connection", "keep-alive")
                    if (currentOffset > 0L) setRequestProperty("Range", "bytes=$currentOffset-")
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    instanceFollowRedirects = true
                }
                connection = conn
                val code = conn.responseCode
                coroutineContext.ensureActive()
                if (cancelledByCaller) return Result.Cancelled

                // 401 -> refresh once and retry immediately
                if (code == 401 && !retried401) {
                    retried401 = true
                    safeDisconnect(conn)
                    if (onUnauthorized()) continue
                    return Result.Failed("Drive session expired — sign in again", currentOffset)
                }

                // 416 Range Not Satisfiable: verify if complete, else bounded retry from 0
                if (code == 416) {
                    val totalFromHeader = parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                    val targetSize = if (expectedSize > 0L) expectedSize else (totalFromHeader ?: 0L)
                    safeDisconnect(conn)
                    if (targetSize > 0L && currentOffset == targetSize) {
                        return verifyAndCommit(partFile, finalFile, targetSize)
                    }
                    partFile.delete()
                    lastPartBytes = 0L
                    if (attempt < retryDelaysMs.size) {
                        delay(retryDelaysMs[attempt++])
                        continue
                    }
                    return Result.Failed("Range error (HTTP 416)", 0L)
                }

                // Read error body for 4xx/5xx diagnostics & retryable rate-limit check
                if (code !in 200..299) {
                    val errBody = try {
                        conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    } catch (_: Throwable) {
                        ""
                    }
                    safeDisconnect(conn)
                    val googleReason = extractGoogleErrorReason(errBody)
                    val isRetryable = code == 429 || code in 500..599 ||
                        (code == 403 && isRateLimitReason(googleReason, errBody))
                    if (isRetryable && attempt < retryDelaysMs.size) {
                        delay(retryDelaysMs[attempt++])
                        continue
                    }
                    val detail = googleReason?.takeIf { it.isNotBlank() } ?: "HTTP $code"
                    return Result.Failed("Download failed ($detail)", currentOffset)
                }

                // Determine resume vs restart semantics
                val contentRange = conn.getHeaderField("Content-Range")
                if (code == 206 && currentOffset > 0L && !isMatchingContentRangeStart(contentRange, currentOffset)) {
                    // Server returned a different byte range start — never overwrite file with a misaligned slice
                    safeDisconnect(conn)
                    if (attempt < retryDelaysMs.size) {
                        forceFromZero = true
                        delay(retryDelaysMs[attempt++])
                        continue
                    }
                    return Result.Failed("Server returned mismatched byte range", currentOffset)
                }
                val append = code == 206 && currentOffset > 0L
                if (expectedSize <= 0L) {
                    expectedSize = parseContentRangeTotal(contentRange)
                        ?: conn.contentLengthLong.takeIf { it > 0L }?.let { if (append) currentOffset + it else it }
                        ?: 0L
                }

                // Stream without stalling the open socket to pre-hash a multi-GB .part file.
                // When starting fresh (append == false), compute MD5 inline; on resume, verify once at EOF.
                val inlineDigest = if (!append) MessageDigest.getInstance("MD5") else null
                var written = if (append) currentOffset else 0L
                val startClockMs = monotonicMs()
                var lastReportMs = startClockMs
                var lastBytes = written
                var lastTimeMs = startClockMs
                var smoothSpeed = 0L
                var lastNetworkCheckMs = startClockMs
                var sinceTickBytes = 0L

                RandomAccessFile(partFile, "rw").use { raf ->
                    if (append) {
                        raf.seek(written)
                    } else {
                        raf.setLength(0L)
                        raf.seek(0L)
                    }
                    BufferedOutputStream(FileOutputStream(raf.fd), OUTPUT_BUFFER_BYTES).use { out ->
                        conn.inputStream.use { input ->
                            val buf = ByteArray(READ_BUFFER_BYTES)
                            while (true) {
                                coroutineContext.ensureActive()
                                if (cancelledByCaller) return Result.Cancelled
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                inlineDigest?.update(buf, 0, n)
                                written += n
                                lastPartBytes = written
                                sinceTickBytes += n
                                if (retried401 && written > currentOffset) {
                                    // Reset 401 guard once post-refresh bytes flow so a later 1h expiry can also refresh
                                    retried401 = false
                                }

                                if (sinceTickBytes >= TICK_BYTES_INTERVAL) {
                                    sinceTickBytes = 0L
                                    val now = monotonicMs()
                                    if (now - lastNetworkCheckMs >= 1_500L) {
                                        lastNetworkCheckMs = now
                                        if (!canUseNetwork(record.wifiOnly)) {
                                            out.flush()
                                            safeDisconnect(conn)
                                            return Result.Waiting(
                                                if (record.wifiOnly) "Waiting for Wi-Fi" else "Waiting for connection",
                                                written,
                                            )
                                        }
                                    }
                                    val dt = now - lastTimeMs
                                    if (now - lastReportMs >= 450L && dt >= 250L) {
                                        lastReportMs = now
                                        val inst = ((written - lastBytes) * 1000L) / dt
                                        smoothSpeed = if (smoothSpeed == 0L) inst else (smoothSpeed * 3 + inst) / 4
                                        lastBytes = written
                                        lastTimeMs = now
                                        val eta = if (smoothSpeed > 0L && expectedSize > written) {
                                            (expectedSize - written) / smoothSpeed
                                        } else -1L
                                        onProgress(written, smoothSpeed, eta, expectedSize)
                                    }
                                }
                            }
                        }
                        out.flush()
                    }
                    try { raf.fd.sync() } catch (_: Throwable) {}
                }
                safeDisconnect(conn)
                connection = null

                onVerifying()
                if (expectedSize > 0L && written != expectedSize) {
                    if (attempt < retryDelaysMs.size) {
                        delay(retryDelaysMs[attempt++])
                        continue
                    }
                    return Result.Failed("Size mismatch ($written of $expectedSize)", written)
                }

                val computedMd5 = if (inlineDigest != null) {
                    inlineDigest.digest().joinToString("") { "%02x".format(it) }
                } else {
                    hashFileMd5(partFile)
                }
                val expectedMd5 = record.md5Expected
                if (!expectedMd5.isNullOrBlank() && !computedMd5.equals(expectedMd5, ignoreCase = true)) {
                    partFile.delete()
                    lastPartBytes = 0L
                    return Result.Failed("Checksum mismatch — please retry download", 0L)
                }

                commitFile(partFile, finalFile)
                return Result.Done(finalFile.length(), computedMd5)
            } catch (ce: CancellationException) {
                return Result.Cancelled
            } catch (io: IOException) {
                if (cancelledByCaller) return Result.Cancelled
                coroutineContext.ensureActive()
                if (!canUseNetwork(record.wifiOnly)) {
                    return Result.Waiting(
                        if (record.wifiOnly) "Waiting for Wi-Fi" else "Waiting for connection",
                        lastPartBytes,
                    )
                }
                if (attempt < retryDelaysMs.size) {
                    delay(retryDelaysMs[attempt++])
                    continue
                }
                return Result.Failed(io.message ?: "Network error", lastPartBytes)
            } catch (t: Throwable) {
                if (cancelledByCaller || t is CancellationException) return Result.Cancelled
                return Result.Failed(t.message ?: "Download failed", lastPartBytes)
            } finally {
                safeDisconnect(conn)
                if (connection === conn) connection = null
            }
        }
    }

    private suspend fun hashFileMd5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().buffered(OUTPUT_BUFFER_BYTES).use { input ->
            val buf = ByteArray(READ_BUFFER_BYTES)
            while (true) {
                coroutineContext.ensureActive()
                if (cancelledByCaller) throw CancellationException("Cancelled")
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun commitFile(partFile: File, finalFile: File) {
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
    }

    private suspend fun verifyAndCommit(
        partFile: File,
        finalFile: File,
        expectedSize: Long,
    ): Result {
        onVerifying()
        val bytes = partFile.length()
        if (expectedSize > 0L && bytes != expectedSize) {
            return Result.Failed("Size mismatch ($bytes of $expectedSize)", bytes)
        }
        val md5 = hashFileMd5(partFile)
        val expectedMd5 = record.md5Expected
        if (!expectedMd5.isNullOrBlank() && !md5.equals(expectedMd5, ignoreCase = true)) {
            partFile.delete()
            return Result.Failed("Checksum mismatch — please retry download", 0L)
        }
        commitFile(partFile, finalFile)
        return Result.Done(finalFile.length(), md5)
    }

    private fun safeDisconnect(conn: HttpURLConnection?) {
        try {
            conn?.disconnect()
        } catch (_: Throwable) {}
    }

    companion object {
        private const val READ_BUFFER_BYTES = 256 * 1024
        private const val OUTPUT_BUFFER_BYTES = 1024 * 1024
        private const val TICK_BYTES_INTERVAL = 512L * 1024L
        private val CONTENT_RANGE_START_RE = Regex("""bytes\s+(\d+)-""", RegexOption.IGNORE_CASE)
        val DEFAULT_RETRY_DELAYS_MS = listOf(1_500L, 4_000L, 10_000L, 20_000L, 40_000L)

        internal fun parseContentRangeTotal(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val slash = header.substringAfter('/', "").trim()
            return if (slash == "*" || slash.isBlank()) null else slash.toLongOrNull()
        }

        internal fun isMatchingContentRangeStart(header: String?, expectedStart: Long): Boolean {
            if (header.isNullOrBlank()) return false
            val m = CONTENT_RANGE_START_RE.find(header) ?: return false
            return m.groupValues[1].toLongOrNull() == expectedStart
        }

        internal fun extractGoogleErrorReason(body: String): String? {
            if (body.isBlank()) return null
            return try {
                val err = JSONObject(body).optJSONObject("error") ?: return null
                val msg = err.optString("message").takeIf { it.isNotBlank() }
                val reason = err.optJSONArray("errors")?.optJSONObject(0)?.optString("reason")
                when {
                    !reason.isNullOrBlank() && !msg.isNullOrBlank() -> "$reason: $msg"
                    !reason.isNullOrBlank() -> reason
                    else -> msg
                }
            } catch (_: Throwable) {
                null
            }
        }

        internal fun isRateLimitReason(reason: String?, body: String): Boolean {
            val combined = "${reason.orEmpty()} $body".lowercase()
            return combined.contains("ratelimit") ||
                combined.contains("quota") ||
                combined.contains("userratelimitexceeded") ||
                combined.contains("toomanyrequests")
        }
    }
}
