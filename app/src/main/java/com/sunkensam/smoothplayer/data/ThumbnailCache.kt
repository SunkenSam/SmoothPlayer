package com.sunkensam.smoothplayer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Collections
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Memory + disk thumbnail cache.
 * Grid cards use ~480x270; hero backdrops extract a sharp ~1280px frame at the
 * saved playback position (or 15% into the video) so tablets never see blurry
 * stretched 320x180 thumbnails.
 */
class ThumbnailCache(private val context: Context) {

    private val diskDir = File(context.cacheDir, "thumbs_v2").apply { mkdirs() }

    // Cap concurrent decoder/retriever work to avoid CPU spikes and UI scroll jank
    private val decodeSemaphore = Semaphore(3)
    private val failedKeys = Collections.synchronizedSet(HashSet<String>())

    private val memCache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun getCardThumb(item: MediaItem): Bitmap? {
        val key = "card:${item.uriString}"
        memCache.get(key)?.let { return it }
        if (failedKeys.contains(key)) return null
        return withContext(Dispatchers.IO) {
            readDisk(key)?.also { memCache.put(key, it); return@withContext it }
            decodeSemaphore.withPermit {
                memCache.get(key)?.let { return@withPermit it }
                val bmp = try {
                when {
                    Build.VERSION.SDK_INT >= 29 ->
                        context.contentResolver.loadThumbnail(item.uri, Size(480, 270), null)
                    item.isVideo ->
                        @Suppress("DEPRECATION")
                        MediaStore.Video.Thumbnails.getThumbnail(
                            context.contentResolver,
                            item.id,
                            MediaStore.Video.Thumbnails.MINI_KIND,
                            null,
                        )
                    else -> extractAlbumArt(item.uri)
                }
            } catch (_: Exception) {
                if (!item.isVideo) extractAlbumArt(item.uri) else null
            }
                if (bmp != null) {
                    memCache.put(key, bmp)
                    writeDisk(key, bmp, 82)
                } else {
                    if (failedKeys.size > 512) failedKeys.clear()
                    failedKeys.add(key)
                }
                bmp
            }
        }
    }

    suspend fun getHeroFrame(uri: Uri, positionMs: Long, durationMs: Long, isVideo: Boolean = true): Bitmap? {
        // Bucket position into 30-second steps so cache hits stay fast while reflecting progress
        val bucketSec = if (positionMs > 5_000L) (positionMs / 30_000L) * 30L else 0L
        val key = "hero:$uri:$bucketSec"
        memCache.get(key)?.let { return it }
        if (failedKeys.contains(key)) return null
        return withContext(Dispatchers.IO) {
            readDisk(key)?.also { memCache.put(key, it); return@withContext it }
            decodeSemaphore.withPermit {
            if (!isVideo) {
                val art = extractAlbumArt(uri)
                if (art != null) {
                    memCache.put(key, art)
                    writeDisk(key, art, 88)
                }
                return@withPermit art
            }
            val retriever = MediaMetadataRetriever()
            val bmp = try {
                retriever.setDataSource(context, uri)
                val targetUs = when {
                    positionMs > 5_000L -> positionMs * 1_000L
                    durationMs > 30_000L -> (durationMs / 6L) * 1_000L
                    else -> 2_000_000L
                }
                val raw = if (Build.VERSION.SDK_INT >= 27) {
                    retriever.getScaledFrameAtTime(
                        targetUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        1280,
                        720,
                    )
                } else {
                    retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                raw ?: if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(uri, Size(960, 540), null)
                } else null
            } catch (_: Exception) {
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        context.contentResolver.loadThumbnail(uri, Size(640, 360), null)
                    } else null
                } catch (_: Exception) {
                    null
                }
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {}
            }
            if (bmp != null) {
                memCache.put(key, bmp)
                writeDisk(key, bmp, 88)
            } else {
                if (failedKeys.size > 512) failedKeys.clear()
                failedKeys.add(key)
            }
            bmp
            }
        }
    }

    private fun extractAlbumArt(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture ?: return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    private fun cacheFile(key: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) } + ".jpg"
        return File(diskDir, name)
    }

    private fun readDisk(key: String): Bitmap? {
        val f = cacheFile(key)
        if (!f.exists() || f.length() < 100L) return null
        return try {
            BitmapFactory.decodeFile(f.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDisk(key: String, bmp: Bitmap, quality: Int) {
        try {
            FileOutputStream(cacheFile(key)).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
        } catch (_: Exception) {}
    }
}
