package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest

/** Contract shared with Anvil (TMDB + UI slice). Identity is always fileId;
 *  ancestorSegments are folder names root->parent, never joined into a path key. */

data class SelectedFolder(val id: String, val name: String, val ancestorSegments: List<String> = emptyList())

data class DriveFileItem(
    val fileId: String, val name: String, val mime: String, val sizeBytes: Long = 0,
    val modifiedTimeMs: Long = 0, val ancestorSegments: List<String> = emptyList(),
    val parentId: String = "", val parentChainIds: List<String> = emptyList(),
    val selectedRootId: String = "", val shortcutTargetId: String? = null,
    val md5: String? = null, val durationMs: Long? = null,
    val width: Int? = null, val height: Int? = null,
    val shortcutTargetMime: String? = null,
) {
    val isFolder get() = mime == MIME_FOLDER
    val isShortcut get() = mime == MIME_SHORTCUT
    val isVideo get() = mime.startsWith("video/") || name.substringAfterLast('.', "").lowercase() in VIDEO_EXTS
    val isAudio get() = mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in AUDIO_EXTS
    val isSidecar get() = name.substringAfterLast('.', "").lowercase() in SIDECAR_EXTS
    /** Group folder = immediate parent folder id (stable), fallback hash of segments. */
    val groupKey: String get() = groupKeyFor(parentId, ancestorSegments)
    companion object {
        const val MIME_FOLDER = "application/vnd.google-apps.folder"
        const val MIME_SHORTCUT = "application/vnd.google-apps.shortcut"
        val VIDEO_EXTS = setOf("mkv","webm","avi","mp4","mov","m4v","wmv","flv","ts","m2ts","mpg","mpeg","ogv","3gp")
        val AUDIO_EXTS = setOf("mp3","m4a","aac","flac","ogg","oga","opus","wav","wma","mka","ape","m4b")
        val SIDECAR_EXTS = setOf("srt","ass","ssa","vtt","sub","ttml","elrc","lrc","nfo","jpg","jpeg","png","webp")
        fun groupKeyFor(parentId: String, ancestorSegments: List<String>): String {
            if (parentId.isNotBlank()) return "folder:$parentId"
            val norm = ancestorSegments.joinToString("/") { it.trim().lowercase() }
            val hash = MessageDigest.getInstance("SHA-256").digest(norm.toByteArray())
                .joinToString("") { "%02x".format(it) }.take(24)
            return "path:$hash"
        }
    }
}

enum class DriveScanPhase { IDLE, SCANNING, DONE, ERROR }
data class DriveScanState(
    val phase: DriveScanPhase = DriveScanPhase.IDLE,
    val foldersScanned: Int = 0, val filesFound: Int = 0,
    val lastScanAtMs: Long = 0, val error: String? = null,
)

data class ParsedEpisode(val season: Int?, val episode: Int?, val absolute: Int? = null, val title: String = "")
data class ParsedMovie(val title: String, val year: Int? = null)
enum class ParsedKind { EPISODE, MOVIE, EXTRA, UNKNOWN }
data class ParsedDriveFile(val file: DriveFileItem, val kind: ParsedKind,
    val episode: ParsedEpisode? = null, val movie: ParsedMovie? = null)

sealed interface LibraryGroup { val groupKey: String; val title: String; val files: List<ParsedDriveFile> }
data class ShowGroup(override val groupKey: String, override val title: String,
    override val files: List<ParsedDriveFile>) : LibraryGroup
data class MovieTitleGroup(override val groupKey: String, override val title: String,
    override val files: List<ParsedDriveFile>) : LibraryGroup

data class StreamRequest(val url: String, val headers: Map<String, String>, val fileId: String)

interface DriveLibrarySource {
    val index: StateFlow<List<DriveFileItem>>
    val scanState: StateFlow<DriveScanState>
    suspend fun scan(force: Boolean = false)
    /** alt=media URL + Authorization header; refreshes token proactively. */
    suspend fun streamRequest(fileId: String): StreamRequest?
    /** 401 hook: refresh token, return true if caller should retry once. */
    suspend fun onUnauthorized(): Boolean
    fun sidecarsFor(file: DriveFileItem): List<DriveFileItem>
}
