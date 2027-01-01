package com.sunkensam.smoothplayer.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-latency background keyframe extractor for the player scrub preview viewer.
 * Uses OPTION_CLOSEST_SYNC + scaled 320x180 decode so even 30 GB 4K HDR local
 * files scrub smoothly without stalling MPV playback or the UI thread.
 */
class ScrubFrameExtractor(private val appContext: Context) {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GlideScrubExtractor").apply { isDaemon = true }
    }
    private val cache = LruCache<Int, Bitmap>(28)
    private val requestSeq = AtomicInteger(0)

    @Volatile private var currentKey: String? = null
    private var retriever: MediaMetadataRetriever? = null
    private var retrieverKey: String? = null

    fun requestFrame(
        uri: Uri?,
        dataPath: String?,
        targetSec: Double,
        onFrame: (Bitmap) -> Unit,
    ) {
        val localSource = resolveLocalSource(uri, dataPath) ?: return
        val bucket = ((targetSec.coerceAtLeast(0.0) / 2.0).toInt()) * 2
        val cacheKey = localSource.hashCode() * 31 + bucket

        synchronized(cache) {
            cache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) {
                    onFrame(cached)
                    return
                }
            }
        }

        val seq = requestSeq.incrementAndGet()
        currentKey = localSource
        executor.execute {
            // Drop superseded scrub requests immediately so fast drags stay instant
            if (seq != requestSeq.get()) return@execute
            try {
                val r = ensureRetriever(localSource, uri, dataPath) ?: return@execute
                val timeUs = (bucket * 1_000_000L).coerceAtLeast(0L)
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    r.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        320,
                        180,
                    )
                } else {
                    r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                if (bmp != null && seq == requestSeq.get()) {
                    synchronized(cache) { cache.put(cacheKey, bmp) }
                    onFrame(bmp)
                }
            } catch (_: Throwable) {
                // Unsupported codec or transient read error — preview falls back to timestamp card
            }
        }
    }

    private fun resolveLocalSource(uri: Uri?, dataPath: String?): String? {
        if (!dataPath.isNullOrBlank() && File(dataPath).canRead()) return dataPath
        val scheme = uri?.scheme?.lowercase() ?: return null
        if (scheme == "file" || scheme == "content") return uri.toString()
        return null
    }

    private fun ensureRetriever(key: String, uri: Uri?, dataPath: String?): MediaMetadataRetriever? {
        if (retrieverKey == key && retriever != null) return retriever
        releaseRetrieverInternal()
        val r = MediaMetadataRetriever()
        return try {
            if (!dataPath.isNullOrBlank() && File(dataPath).canRead()) {
                r.setDataSource(dataPath)
            } else if (uri != null) {
                r.setDataSource(appContext, uri)
            } else {
                r.release()
                return null
            }
            retriever = r
            retrieverKey = key
            r
        } catch (_: Throwable) {
            runCatching { r.release() }
            null
        }
    }

    private fun releaseRetrieverInternal() {
        runCatching { retriever?.release() }
        retriever = null
        retrieverKey = null
    }

    fun reset() {
        requestSeq.incrementAndGet()
        currentKey = null
        synchronized(cache) { cache.evictAll() }
        executor.execute { releaseRetrieverInternal() }
    }

    fun shutdown() {
        requestSeq.incrementAndGet()
        synchronized(cache) { cache.evictAll() }
        executor.execute { releaseRetrieverInternal() }
        executor.shutdown()
    }
}
