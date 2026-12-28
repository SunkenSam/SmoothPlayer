package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Transfers a single file to `<localPath>.part` with strict cancellation,
 * Range resume (200 / 206 / 416), streaming MD5 verification, exponential
 * backoff retry, and atomic rename to final path only after verification.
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

    suspend fun run(): Result {
        val finalFile = File(record.localPath)
        val partFile = File(record.partPath)
        partFile.parentFile?.mkdirs()

        // If a previous run left a completed file directly at finalPath (v2.3.2 legacy),
        // move it to .part so it can go through verification safely.
        if (!partFile.exists() && finalFile.exists() && finalFile.length() > 0L) {
            finalFile.renameTo(partFile)
        }

        var expectedSize = record.sizeBytes
        var attempt = 0
        var attemptStartBytes = -1L
        var retried401 = false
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

            val currentOffset = if (partFile.exists()) partFile.length() else 0L
            lastPartBytes = currentOffset
            // Transient drops spread over a multi-GB download must not
            // exhaust the retry budget: reset it after real progress.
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

            // If partial file already matches expected size, skip straight to verification.
            if (expectedSize > 0L && currentOffset == expectedSize) {
                return verifyAndCommit(partFile, finalFile, expectedSize)
            }

            val req = requestProvider()
                ?: return Result.Failed("Not signed in to Google Drive", currentOffset)

            var conn: HttpURLConnection? = null
            try {
                conn = (URL(req.url).openConnection() as HttpURLConnection).apply {
                    req.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (currentOffset > 0L) setRequestProperty("Range", "bytes=$currentOffset-")
                    connectTimeout = 20_000
                    readTimeout = 30_000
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

                // 416 Range Not Satisfiable: if file is already complete, verify it!
                if (code == 416) {
                    val totalFromHeader = parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                    val targetSize = if (expectedSize > 0L) expectedSize else (totalFromHeader ?: 0L)
                    safeDisconnect(conn)
                    if (targetSize > 0L && currentOffset >= targetSize) {
                        if (currentOffset > targetSize) {
                            partFile.delete()
                            lastPartBytes = 0L
                            attemptStartBytes = 0L
                            if (attempt < retryDelaysMs.size) {
                                delay(retryDelaysMs[attempt++])
                                continue
                            }
                            return Result.Failed("Download failed (range error)", 0L)
                        }
                        return verifyAndCommit(partFile, finalFile, targetSize)
                    }
                    // Otherwise partial length is stale/invalid: restart
                    // cleanly from 0, but count it against the retry budget
                    // with backoff so a server stuck on 416 can't tight-loop.
                    partFile.delete()
                    lastPartBytes = 0L
                    attemptStartBytes = 0L
                    if (attempt < retryDelaysMs.size) {
                        delay(retryDelaysMs[attempt++])
                        continue
                    }
                    return Result.Failed("Download failed (range error)", 0L)
                }

                // Read error body for 4xx/5xx diagnostics & retryable rate-limit check
                if (code !in 200..299) {
                    val errBody = try {
                        conn.errorStream?.bufferedReader()?.let { r -> val buf = CharArray(8192); val n = r.read(buf); if (n > 0) String(buf, 0, n) else "" }.orEmpty()
                    } catch (_: Throwable) {
                        ""
                    }
                    safeDisconnect(conn)
                    val googleReason = extractGoogleErrorReason(errBody)
                    val isRetryable = code == 429 || code in 500..599 ||
                        (code == 403 && isRateLimitReason(googleReason, errBody))
                    if (isRetryable && attempt < retryDelaysMs.size) {
                        val waitMs = retryDelaysMs[attempt++]
                        delay(waitMs)
                        continue
                    }
                    val detail = googleReason?.takeIf { it.isNotBlank() } ?: "HTTP $code"
                    return Result.Failed("Download failed ($detail)", currentOffset)
                }

                // Determine resume vs restart semantics
                val contentRange = conn.getHeaderField("Content-Range")
                val isValid206 = code == 206 && currentOffset > 0L &&
                    isMatchingContentRangeStart(contentRange, currentOffset)
                val append = isValid206
                if (expectedSize <= 0L) {
                    expectedSize = parseContentRangeTotal(contentRange)
                        ?: conn.contentLengthLong.takeIf { it > 0L }?.let { if (append) currentOffset + it else it }
                        ?: 0L
                }

                val digest = MessageDigest.getInstance("MD5")
                var written = 0L
                if (append) {
                    // Hash existing .part once so we can verify streaming MD5 without rereading full file!
                    partFile.inputStream().use { existingIn ->
                        val hBuf = ByteArray(128 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            if (cancelledByCaller) return Result.Cancelled
                            val hn = existingIn.read(hBuf)
                            if (hn < 0) break
                            digest.update(hBuf, 0, hn)
                            written += hn
                        }
                    }
                }

                var lastReportMs = 0L
                var lastBytes = written
                var lastTimeMs = System.currentTimeMillis()
                var smoothSpeed = 0L
                var lastNetworkCheckMs = lastTimeMs

                RandomAccessFile(partFile, "rw").use { raf ->
                    if (append) {
                        raf.seek(written)
                    } else {
                        raf.setLength(0L)
                        raf.seek(0L)
                        written = 0L
                    }
                    conn.inputStream.use { input ->
                        val buf = ByteArray(128 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            if (cancelledByCaller) return Result.Cancelled
                            val n = input.read(buf)
                            if (n < 0) break
                            coroutineContext.ensureActive()
                            if (cancelledByCaller) return Result.Cancelled

                            raf.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            written += n
                            lastPartBytes = written

                            val now = System.currentTimeMillis()
                            if (now - lastNetworkCheckMs >= 1500L) {
                                lastNetworkCheckMs = now
                                if (!canUseNetwork(record.wifiOnly)) {
                                    safeDisconnect(conn)
                                    return Result.Waiting(
                                        if (record.wifiOnly) "Waiting for Wi-Fi" else "Waiting for connection",
                                        written,
                                    )
                                }
                            }
                            if (now - lastReportMs >= 450L) {
                                lastReportMs = now
                                val dt = (now - lastTimeMs).coerceAtLeast(1L)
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
                safeDisconnect(conn)
                connection = null

                // Verify size + streaming MD5 before committing rename
                onVerifying()
                if (expectedSize > 0L && written != expectedSize) {
                    if (attempt < retryDelaysMs.size) {
                        delay(retryDelaysMs[attempt++])
                        continue
                    }
                    return Result.Failed("Size mismatch ($written of $expectedSize)", written)
                }

                val computedMd5 = digest.digest().joinToString("") { "%02x".format(it) }
                val expectedMd5 = record.md5Expected
                if (!expectedMd5.isNullOrBlank() && !computedMd5.equals(expectedMd5, ignoreCase = true)) {
                    // Rename bad partial aside rather than silently looping forever
                    partFile.delete()
                    lastPartBytes = 0L
                    return Result.Failed("Checksum mismatch — please retry download", 0L)
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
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

    private suspend fun verifyAndCommit(
        partFile: File,
        finalFile: File,
        expectedSize: Long,
    ): Result {
        onVerifying()
        val digest = MessageDigest.getInstance("MD5")
        var bytes = 0L
        partFile.inputStream().use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                if (cancelledByCaller) return Result.Cancelled
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
                bytes += n
            }
        }
        if (expectedSize > 0L && bytes != expectedSize) {
            return Result.Failed("Size mismatch ($bytes of $expectedSize)", bytes)
        }
        val md5 = digest.digest().joinToString("") { "%02x".format(it) }
        val expectedMd5 = record.md5Expected
        if (!expectedMd5.isNullOrBlank() && !md5.equals(expectedMd5, ignoreCase = true)) {
            partFile.delete()
            return Result.Failed("Checksum mismatch — please retry download", 0L)
        }
        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        return Result.Done(finalFile.length(), md5)
    }

    private fun safeDisconnect(conn: HttpURLConnection?) {
        try {
            conn?.disconnect()
        } catch (_: Throwable) {}
    }

    companion object {
        val DEFAULT_RETRY_DELAYS_MS = listOf(1_500L, 4_000L, 10_000L, 20_000L, 40_000L)

        internal fun parseContentRangeTotal(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val slash = header.substringAfter('/', "").trim()
            return if (slash == "*" || slash.isBlank()) null else slash.toLongOrNull()
        }

        internal fun isMatchingContentRangeStart(header: String?, expectedStart: Long): Boolean {
            if (header.isNullOrBlank()) return false
            val m = Regex("""bytes\s+(\d+)-""").find(header) ?: return false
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
