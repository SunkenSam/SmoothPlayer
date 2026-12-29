package com.sunkensam.smoothplayer.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.io.File

class MediaRepository(private val context: Context) {

    private var videoObserver: ContentObserver? = null
    private var audioObserver: ContentObserver? = null
    private var observerHandler: Handler? = null
    private var debouncedRunnable: Runnable? = null

    fun scanAll(showWhatsAppFolders: Boolean): Pair<List<MediaItem>, List<MediaItem>> {
        val videos = try {
            queryMedia(isVideo = true, showWhatsAppFolders = showWhatsAppFolders)
        } catch (_: Exception) {
            emptyList()
        }
        val audios = try {
            queryMedia(isVideo = false, showWhatsAppFolders = showWhatsAppFolders)
        } catch (_: Exception) {
            emptyList()
        }
        return videos to audios
    }

    fun scanFolderSiblings(folder: String, isVideo: Boolean, showWhatsAppFolders: Boolean): List<MediaItem> {
        if (folder.isBlank()) return emptyList()
        return try {
            queryMedia(isVideo = isVideo, showWhatsAppFolders = showWhatsAppFolders)
                .filter { it.folder == folder }
                .sortedWith { a, b -> MediaFormat.naturalOrder.compare(a.title, b.title) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun findByUri(uriString: String, showWhatsAppFolders: Boolean = true): MediaItem? {
        val (videos, audios) = scanAll(showWhatsAppFolders)
        return (videos + audios).firstOrNull { it.uriString == uriString }
    }

    fun findNextInFolder(current: MediaItem?, allItems: List<MediaItem>): MediaItem? {
        if (current == null || current.folder.isBlank()) return null
        val siblings = allItems
            .filter { it.isVideo == current.isVideo && it.folder == current.folder }
            .sortedWith { a, b -> MediaFormat.naturalOrder.compare(a.title, b.title) }
        val idx = siblings.indexOfFirst { it.uriString == current.uriString }
        return if (idx >= 0 && idx + 1 < siblings.size) siblings[idx + 1] else null
    }

    private fun queryMedia(isVideo: Boolean, showWhatsAppFolders: Boolean): List<MediaItem> {
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val modern = Build.VERSION.SDK_INT >= 29
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DURATION,
        )
        if (isVideo) {
            projection += MediaStore.MediaColumns.WIDTH
            projection += MediaStore.MediaColumns.HEIGHT
        }
        if (modern) {
            projection += MediaStore.MediaColumns.RELATIVE_PATH
        }
        @Suppress("DEPRECATION")
        projection += MediaStore.MediaColumns.DATA

        val out = mutableListOf<MediaItem>()
        context.contentResolver.query(
            collection,
            projection.distinct().toTypedArray(),
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iSize = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val iDate = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
            val iMime = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val iDur = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
            val iWidth = if (isVideo) c.getColumnIndex(MediaStore.MediaColumns.WIDTH) else -1
            val iHeight = if (isVideo) c.getColumnIndex(MediaStore.MediaColumns.HEIGHT) else -1
            val iRel = if (modern) c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH) else -1
            @Suppress("DEPRECATION")
            val iData = c.getColumnIndex(MediaStore.MediaColumns.DATA)

            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val dataPath = if (iData >= 0) c.getString(iData) else null
                val rawFolder = when {
                    iRel >= 0 && !c.getString(iRel).isNullOrBlank() -> c.getString(iRel).trim('/')
                    !dataPath.isNullOrBlank() -> File(dataPath).parentFile?.name.orEmpty()
                    else -> ""
                }
                // L4: Filter WhatsApp FOLDERS only (not filenames containing "whatsapp").
                if (!showWhatsAppFolders) {
                    val folderLower = rawFolder.lowercase()
                    val segments = folderLower.split('/')
                    if (segments.any { it.contains("whatsapp") || it == ".statuses" }) continue
                }
                val rawName = c.getString(iName) ?: "Untitled"
                val folderDisplay = rawFolder.substringAfterLast('/').ifBlank { "Internal Storage" }
                out += MediaItem(
                    id = id,
                    title = rawName,
                    cleanTitle = MediaFormat.cleanTitle(rawName),
                    uri = ContentUris.withAppendedId(collection, id),
                    isVideo = isVideo,
                    durationMs = if (iDur >= 0) c.getLong(iDur) else 0L,
                    sizeBytes = if (iSize >= 0) c.getLong(iSize) else 0L,
                    dateAddedSec = if (iDate >= 0) c.getLong(iDate) else 0L,
                    folder = rawFolder,
                    folderDisplay = folderDisplay,
                    mime = if (iMime >= 0) c.getString(iMime).orEmpty() else "",
                    width = if (iWidth >= 0) c.getInt(iWidth) else 0,
                    height = if (iHeight >= 0) c.getInt(iHeight) else 0,
                    year = MediaFormat.extractYear(rawName),
                    dataPath = dataPath,
                )
            }
        }
        return out
    }

    /** L1: Watch MediaStore for newly added or removed media files. */
    fun registerObserver(onChange: () -> Unit) {
        unregisterObserver()
        val handler = Handler(Looper.getMainLooper())
        val debounced = Runnable { onChange() }
        observerHandler = handler
        debouncedRunnable = debounced
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(debounced)
                handler.postDelayed(debounced, 400)
            }
        }
        videoObserver = observer
        audioObserver = observer
        try {
            context.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            context.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
        } catch (_: Exception) {}
    }

    fun unregisterObserver() {
        debouncedRunnable?.let { observerHandler?.removeCallbacks(it) }
        debouncedRunnable = null
        observerHandler = null
        videoObserver?.let {
            try {
                context.contentResolver.unregisterContentObserver(it)
            } catch (_: Exception) {}
        }
        videoObserver = null
        audioObserver = null
    }
}
