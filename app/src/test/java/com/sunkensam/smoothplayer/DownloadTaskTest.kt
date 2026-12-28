package com.sunkensam.smoothplayer

import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.DownloadTask
import com.sunkensam.smoothplayer.data.drive.StreamRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class DownloadTaskTest {

    private class FakeRequest(
        val path: String,
        val headers: Map<String, String>,
        val out: OutputStream,
    ) {
        fun respond(
            status: Int,
            reason: String,
            headers: Map<String, String> = emptyMap(),
            body: ByteArray = ByteArray(0),
            writeBody: ((OutputStream) -> Unit)? = null,
        ) {
            val sb = StringBuilder()
            sb.append("HTTP/1.1 $status $reason\r\n")
            sb.append("Connection: close\r\n")
            headers.forEach { (k, v) -> sb.append("$k: $v\r\n") }
            if (writeBody == null && !headers.keys.any { it.equals("Content-Length", true) }) {
                sb.append("Content-Length: ${body.size}\r\n")
            }
            sb.append("\r\n")
            out.write(sb.toString().toByteArray(Charsets.US_ASCII))
            if (writeBody != null) {
                writeBody(out)
            } else if (body.isNotEmpty()) {
                out.write(body)
            }
            out.flush()
        }
    }

    private lateinit var tempDir: File
    private lateinit var serverSocket: ServerSocket
    private val pool = Executors.newCachedThreadPool()
    private val running = AtomicBoolean(true)
    private val handlers = ConcurrentHashMap<String, (FakeRequest) -> Unit>()
    private var baseUrl = ""

    @Before
    fun setUp() {
        tempDir = kotlin.io.path.createTempDirectory("smooth-dl-test").toFile()
        serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        baseUrl = "http://127.0.0.1:${serverSocket.localPort}"
        pool.submit {
            while (running.get()) {
                val sock: Socket = try {
                    serverSocket.accept()
                } catch (_: Exception) {
                    break
                }
                pool.submit {
                    sock.use { s ->
                        try {
                            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.US_ASCII))
                            val requestLine = reader.readLine() ?: return@use
                            val path = requestLine.split(" ").getOrNull(1)?.substringBefore('?') ?: "/"
                            val reqHeaders = mutableMapOf<String, String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                val idx = line.indexOf(':')
                                if (idx > 0) {
                                    reqHeaders[line.substring(0, idx).trim().lowercase()] =
                                        line.substring(idx + 1).trim()
                                }
                            }
                            val handler = handlers[path]
                            val req = FakeRequest(path, reqHeaders, s.getOutputStream())
                            if (handler != null) handler(req)
                            else req.respond(404, "Not Found")
                        } catch (_: Throwable) {}
                    }
                }
            }
        }
    }

    @After
    fun tearDown() {
        running.set(false)
        try { serverSocket.close() } catch (_: Exception) {}
        pool.shutdownNow()
        tempDir.deleteRecursively()
    }

    private fun md5(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun makeTask(
        name: String,
        urlPath: String,
        expectedSize: Long = 0L,
        expectedMd5: String? = null,
        retryDelays: List<Long> = listOf(10L, 10L, 10L),
    ): Pair<DownloadTask, File> {
        val target = File(tempDir, name)
        val rec = DownloadRecord(
            fileId = name,
            name = name,
            localPath = target.absolutePath,
            sizeBytes = expectedSize,
            md5Expected = expectedMd5,
            wifiOnly = false,
        )
        val task = DownloadTask(
            record = rec,
            requestProvider = { StreamRequest("$baseUrl$urlPath", emptyMap(), name) },
            onUnauthorized = { false },
            canUseNetwork = { true },
            availableBytes = { Long.MAX_VALUE },
            onProgress = { _, _, _, _ -> },
            onVerifying = {},
            retryDelaysMs = retryDelays,
        )
        return task to target
    }

    @Test
    fun downloadsFull200WithMd5Verification() = runBlocking {
        val payload = ByteArray(128 * 1024) { (it % 251).toByte() }
        val expected = md5(payload)
        handlers["/full"] = { req ->
            req.respond(200, "OK", mapOf("Content-Length" to payload.size.toString()), payload)
        }
        val (task, target) = makeTask("full.bin", "/full", payload.size.toLong(), expected)
        val result = task.run()
        assertTrue("Expected Done, got $result", result is DownloadTask.Result.Done)
        assertArrayEquals(payload, target.readBytes())
        assertFalse(File("${target.absolutePath}.part").exists())
    }

    @Test
    fun resumesFromPartialFileWith206() = runBlocking {
        val payload = ByteArray(64 * 1024) { (it * 3 % 253).toByte() }
        val split = 20_000
        val (task, target) = makeTask("resume.bin", "/resume", payload.size.toLong(), md5(payload))
        File("${target.absolutePath}.part").writeBytes(payload.copyOfRange(0, split))

        val sawRangeHeader = AtomicBoolean(false)
        handlers["/resume"] = { req ->
            val range = req.headers["range"]
            if (range == "bytes=$split-") {
                sawRangeHeader.set(true)
                val slice = payload.copyOfRange(split, payload.size)
                req.respond(
                    206,
                    "Partial Content",
                    mapOf(
                        "Content-Range" to "bytes $split-${payload.size - 1}/${payload.size}",
                        "Content-Length" to slice.size.toString(),
                    ),
                    slice,
                )
            } else {
                req.respond(200, "OK", mapOf("Content-Length" to payload.size.toString()), payload)
            }
        }
        val result = task.run()
        assertTrue(sawRangeHeader.get())
        assertTrue("Expected Done, got $result", result is DownloadTask.Result.Done)
        assertArrayEquals(payload, target.readBytes())
    }

    @Test
    fun handles416OnCompletePartFileByVerifying() = runBlocking {
        val payload = "hello-complete-416-payload".toByteArray()
        val (task, target) = makeTask("done416.bin", "/done416", 0L, md5(payload))
        File("${target.absolutePath}.part").writeBytes(payload)

        handlers["/done416"] = { req ->
            req.respond(416, "Range Not Satisfiable", mapOf("Content-Range" to "bytes */${payload.size}"))
        }
        val result = task.run()
        assertTrue("Expected Done on 416 complete file, got $result", result is DownloadTask.Result.Done)
        assertArrayEquals(payload, target.readBytes())
    }

    @Test
    fun retries429ThenSucceeds() = runBlocking {
        val payload = "retry-429-ok".toByteArray()
        val calls = AtomicInteger(0)
        handlers["/rl"] = { req ->
            if (calls.incrementAndGet() < 3) {
                req.respond(429, "Too Many Requests")
            } else {
                req.respond(200, "OK", mapOf("Content-Length" to payload.size.toString()), payload)
            }
        }
        val (task, target) = makeTask("rl.bin", "/rl", payload.size.toLong(), md5(payload))
        val result = task.run()
        assertEquals(3, calls.get())
        assertTrue("Expected Done after retries, got $result", result is DownloadTask.Result.Done)
        assertArrayEquals(payload, target.readBytes())
    }

    @Test
    fun retriesAfterDroppedConnectionAndResumes() = runBlocking {
        val payload = ByteArray(48 * 1024) { (it * 7 % 241).toByte() }
        val dropAt = 12_000
        val calls = AtomicInteger(0)
        handlers["/drop"] = { req ->
            val attempt = calls.incrementAndGet()
            if (attempt == 1) {
                // Send full Content-Length but truncate stream mid-way
                req.respond(
                    200,
                    "OK",
                    mapOf("Content-Length" to payload.size.toString()),
                    writeBody = { out ->
                        out.write(payload.copyOfRange(0, dropAt))
                        out.flush()
                    },
                )
            } else {
                val start = req.headers["range"]
                    ?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
                val slice = payload.copyOfRange(start, payload.size)
                req.respond(
                    if (start > 0) 206 else 200,
                    if (start > 0) "Partial Content" else "OK",
                    buildMap {
                        put("Content-Length", slice.size.toString())
                        if (start > 0) put("Content-Range", "bytes $start-${payload.size - 1}/${payload.size}")
                    },
                    slice,
                )
            }
        }
        val (task, target) = makeTask("drop.bin", "/drop", payload.size.toLong(), md5(payload))
        val result = task.run()
        assertTrue("Expected Done after mid-stream drop, got $result", result is DownloadTask.Result.Done)
        assertTrue("Expected retry after drop", calls.get() >= 2)
        assertArrayEquals(payload, target.readBytes())
    }

    @Test
    fun disconnectForStopCancelsBlockedTransfer() = runBlocking {
        handlers["/slow"] = { req ->
            req.respond(
                200,
                "OK",
                mapOf("Content-Length" to "1000000"),
                writeBody = { out ->
                    try {
                        out.write(ByteArray(1024))
                        out.flush()
                        Thread.sleep(5_000)
                    } catch (_: Throwable) {}
                },
            )
        }
        val (task, target) = makeTask("slow.bin", "/slow", 1_000_000L)
        val deferred = async(Dispatchers.IO) { task.run() }
        delay(150)
        task.disconnectForStop()
        val result = deferred.await()
        assertEquals(DownloadTask.Result.Cancelled, result)
        assertFalse(target.exists())
    }

    @Test
    fun helpersParseHeadersAndGoogleErrors() {
        assertEquals(1234L, DownloadTask.parseContentRangeTotal("bytes 0-9/1234"))
        assertEquals(true, DownloadTask.isMatchingContentRangeStart("bytes 512-1023/2048", 512L))
        assertEquals(false, DownloadTask.isMatchingContentRangeStart("bytes 0-1023/2048", 512L))
        val errJson = """{"error":{"message":"Quota exceeded","errors":[{"reason":"userRateLimitExceeded"}]}}"""
        assertTrue(DownloadTask.extractGoogleErrorReason(errJson)?.contains("userRateLimitExceeded") == true)
    }
}
