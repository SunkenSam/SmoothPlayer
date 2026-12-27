package com.sunkensam.smoothplayer.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream

/**
 * P7: Match external sidecar subtitles next to local files (since content:// URIs
 * passed to libmpv as fd:// prevent mpv from discovering siblings automatically),
 * and copy user-picked SAF subtitle URIs into app cache so libmpv can load them.
 */
object SubtitleMatcher {

    private val SUB_EXTENSIONS = listOf("srt", "ass", "ssa", "vtt", "sub")

    fun findSidecarsForPath(videoPath: String?): List<String> {
        if (videoPath.isNullOrBlank()) return emptyList()
        val videoFile = File(videoPath)
        val parent = videoFile.parentFile ?: return emptyList()
        if (!parent.exists() || !parent.canRead()) return emptyList()
        val baseName = videoFile.nameWithoutExtension.lowercase()
        val matches = parent.listFiles()?.filter { f ->
            if (!f.isFile || !f.canRead()) return@filter false
            val ext = f.extension.lowercase()
            if (ext !in SUB_EXTENSIONS) return@filter false
            val name = f.nameWithoutExtension.lowercase()
            name == baseName || name.startsWith("$baseName.") || name.startsWith("${baseName}_")
        }?.sortedBy { it.name.lowercase() }.orEmpty()
        return matches.map { it.absolutePath }
    }

    fun copySubtitleToCache(context: Context, uri: Uri): File? {
        return try {
            val name = queryDisplayName(context, uri)
                ?.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                ?: "external_sub.srt"
            val dir = File(context.cacheDir, "subs").apply { mkdirs() }
            val out = File(dir, "${System.currentTimeMillis()}_$name")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (out.length() > 0L) out else null
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
