package com.sunkensam.smoothplayer.ui.player

import android.graphics.Bitmap
import com.sunkensam.smoothplayer.data.AspectMode
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.RememberScope
import com.sunkensam.smoothplayer.data.SubAssOverrideMode
import com.sunkensam.smoothplayer.player.ChapterInfo
import com.sunkensam.smoothplayer.player.FileMediaInfo
import com.sunkensam.smoothplayer.player.TrackInfo

enum class DrawerPage(val title: String) {
    MAIN("Playback menu"),
    SPEED("Playback speed"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
    SUBTITLE_STYLE("Subtitle style"),
    ASPECT("Aspect ratio"),
    SLEEP_TIMER("Sleep timer"),
    UP_NEXT("Up next"),
    FILE_INFO("File info"),
    CHAPTERS("Chapters"),
}

data class SwipeSeekPreview(
    val targetSec: Double,
    val deltaSec: Double,
    val frame: Bitmap? = null,
    val fromBar: Boolean = false,
    val fraction: Float = 0f,
    val chapterTitle: String? = null,
)

data class DoubleTapFeedback(
    val isForward: Boolean,
    val totalDeltaSec: Int,
    val seq: Int,
)

data class PlayerQueueEntry(
    val id: String,
    val isDrive: Boolean,
    val driveFileId: String? = null,
    val mediaItem: MediaItem? = null,
    val title: String,
    val metaLine: String,
    val overview: String = "",
    val stillUrl: String? = null,
    val localThumbPath: String? = null,
    val durationMs: Long = 0L,
    val watched: Boolean = false,
    val isCurrent: Boolean = false,
    val isDownloaded: Boolean = false,
)

data class PlayerUiState(
    val uriString: String = "",
    val cleanTitle: String = "Glide",
    val rawFileName: String = "",
    val isVideo: Boolean = true,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val cacheSec: Double = 0.0,
    val paused: Boolean = false,
    val buffering: Boolean = false,
    val errorMessage: String? = null,
    val controlsVisible: Boolean = true,
    val locked: Boolean = false,
    val speed: Double = 1.0,
    val holdSpeed: Double = 2.0,
    val isHoldBoosting: Boolean = false,
    val skipSeconds: Int = 10,
    val swipeSeekSeconds: Int = 90,
    val aspectMode: AspectMode = AspectMode.FIT,
    val zoom: Double = 1.0,
    val isLandscape: Boolean = true,
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val audioDelaySec: Double = 0.0,
    val subDelaySec: Double = 0.0,
    val volumeBoostPct: Int = 100,
    val subFontSize: Int = 55,
    val subPos: Int = 95,
    val subColor: String = "#FFFFFFFF",
    val subAssOverride: SubAssOverrideMode = SubAssOverrideMode.NO,
    val rememberScope: RememberScope = RememberScope.VIDEO,
    val sleepTimerRemainingSec: Int? = null,
    val sleepAtEndOfVideo: Boolean = false,
    val upNextItems: List<MediaItem> = emptyList(),
    val queueEntries: List<PlayerQueueEntry> = emptyList(),
    val queueHeaderTitle: String = "Episodes",
    val queueHeaderSubtitle: String = "",
    val chapters: List<ChapterInfo> = emptyList(),
    val fileInfo: FileMediaInfo = FileMediaInfo(),
    val abLoopASec: Double? = null,
    val abLoopBSec: Double? = null,
    val autoPlayNextItem: MediaItem? = null,
    val autoPlayCountdownSec: Int? = null,
    val skipIntroEndSec: Double? = null,
    val upNextPromptTitle: String? = null,
    val upNextPromptSubtitle: String? = null,
    val upNextPromptCountdownSec: Int? = null,
    val showStillWatching: Boolean = false,
    val swipeSeekPreview: SwipeSeekPreview? = null,
    val doubleTapFeedback: DoubleTapFeedback? = null,
    val hudMessage: String? = null,
    val drawerOpen: Boolean = false,
    val drawerPage: DrawerPage = DrawerPage.MAIN,
    val drawerThumb: Bitmap? = null,
    val drawerYear: String? = null,
) {
    val activeAudioLabel: String
        get() = audioTracks.firstOrNull { it.selected }?.shortValue
            ?: if (audioTracks.isEmpty()) "None" else "Auto"

    val activeSubtitleLabel: String
        get() = subtitleTracks.firstOrNull { it.selected }?.shortValue ?: "Off"

    val sleepTimerLabel: String
        get() = when {
            sleepAtEndOfVideo -> "End of video"
            sleepTimerRemainingSec != null -> {
                val m = (sleepTimerRemainingSec + 59) / 60
                "${m}m"
            }
            else -> "Off"
        }

    val drawerMetaLine: String
        get() = listOfNotNull(
            drawerYear,
            if (durationSec > 0) com.sunkensam.smoothplayer.data.MediaFormat.formatSeconds(durationSec) else null,
            fileInfo.resolutionBadge,
        ).joinToString(" • ")

    val abLoopLabel: String
        get() = when {
            abLoopASec != null && abLoopBSec != null -> "A-B active"
            abLoopASec != null -> "A set"
            else -> "Off"
        }

    val currentQueueIndex: Int
        get() = queueEntries.indexOfFirst { it.isCurrent }

    val hasPrevInQueue: Boolean
        get() = currentQueueIndex > 0

    val hasNextInQueue: Boolean
        get() {
            val idx = currentQueueIndex
            return idx >= 0 && idx + 1 < queueEntries.size
        }

    val hasQueue: Boolean
        get() = queueEntries.isNotEmpty()
}
