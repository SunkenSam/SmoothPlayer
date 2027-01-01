package com.sunkensam.smoothplayer.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.Surface
import com.sunkensam.smoothplayer.data.AppSettings
import com.sunkensam.smoothplayer.data.AspectMode
import com.sunkensam.smoothplayer.data.MediaFormat
import dev.jdtech.mpv.MPVLib
import java.io.File
import java.io.FileOutputStream
import kotlin.math.log2
import kotlin.math.roundToInt

data class TrackInfo(
    val id: Int,
    val type: String, // "audio" or "sub"
    val title: String?,
    val lang: String?,
    val codec: String?,
    val selected: Boolean,
    val isDefault: Boolean,
    val isExternal: Boolean,
) {
    val displayName: String
        get() {
            val langName = MediaFormat.languageDisplayName(lang)
            val main = when {
                !langName.isNullOrBlank() && !title.isNullOrBlank() && !title.equals(langName, ignoreCase = true) ->
                    "$langName — $title"
                !langName.isNullOrBlank() -> langName
                !title.isNullOrBlank() -> title
                else -> "${if (type == "audio") "Audio" else "Subtitle"} Track $id"
            }
            val tags = buildList {
                if (isDefault) add("Original")
                if (isExternal) add("External")
            }
            return if (tags.isEmpty()) main else "$main (${tags.joinToString(", ")})"
        }

    val detailLabel: String
        get() = listOfNotNull(
            codec?.uppercase()?.takeIf { it.isNotBlank() },
            if (isExternal) "External file" else null,
        ).joinToString(" • ")

    val shortValue: String
        get() = MediaFormat.languageDisplayName(lang)
            ?: title?.takeIf { it.isNotBlank() }
            ?: "Track $id"
}

data class ChapterInfo(
    val index: Int,
    val title: String,
    val timeSec: Double,
)

data class FileMediaInfo(
    val width: Int = 0,
    val height: Int = 0,
    val fps: Double = 0.0,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val audioChannels: Int = 0,
    val audioSampleRate: Int = 0,
    val decoder: String = "",
    val fileFormat: String = "",
    val fileSizeBytes: Long = 0L,
    val videoBitrate: Long = 0L,
    val audioBitrate: Long = 0L,
    val isHdr: Boolean = false,
    val cacheDurationSec: Double = 0.0,
    val droppedFrames: Int = 0,
) {
    val resolutionBadge: String?
        get() = when {
            width >= 3800 || height >= 2000 -> if (isHdr) "4K HDR" else "4K"
            width >= 2500 || height >= 1400 -> if (isHdr) "1440p HDR" else "1440p"
            width >= 1800 || height >= 1000 -> if (isHdr) "1080p HDR" else "1080p"
            width >= 1200 || height >= 700 -> "720p"
            height > 0 -> "${height}p"
            else -> null
        }

    val resolutionText: String
        get() = if (width > 0 && height > 0) "${width} × ${height}" else "—"

    val decoderLabel: String
        get() = when {
            decoder.isBlank() || decoder == "no" -> "Software (CPU)"
            else -> "Hardware ($decoder)"
        }
}

interface MpvListener {
    fun onMpvPropertyBoolean(name: String, value: Boolean)
    fun onMpvPropertyDouble(name: String, value: Double)
    fun onMpvEndFile(eofReached: Boolean)
    fun onMpvFileLoaded() {}
}

/**
 * Single owner of all MPVLib calls (Plan 4.5).
 * Separates surface attach/detach from media loading so returning from home
 * or screen-off never reloads the video back to 0:00 (B2).
 */
class MpvController(
    private val context: Context,
    private val listener: MpvListener,
) : MPVLib.EventObserver {

    var isReady: Boolean = false
        private set

    var loadedUri: String? = null
        private set

    private var pfd: ParcelFileDescriptor? = null
    private var pendingClosePfd: ParcelFileDescriptor? = null
    private var surfaceAttached = false
    private var voDisabledForSurfaceLoss = false
    private var currentHeaders: String? = null
    private var currentAspectMode: AspectMode = AspectMode.FIT
    private var pendingSidecars: List<String> = emptyList()
    private var lastSurfaceWidth = 1
    private var lastSurfaceHeight = 1

    fun init(settings: AppSettings, headers: String?): Result<Unit> {
        if (isReady) return Result.success(Unit)
        currentHeaders = headers
        return try {
            MPVLib.create(context)
            isReady = true

            val mpvDir = File(context.filesDir, "mpv").apply { mkdirs() }
            val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
            extractAssetIfNeeded("fonts/NotoSans-Regular.ttf", File(fontsDir, "NotoSans-Regular.ttf"), 100_000L)
            val caFile = File(mpvDir, "cacert.pem")
            extractAssetIfNeeded("cacert.pem", caFile, 20_000L)

            try {
                File(mpvDir, "fonts.conf").writeText(
                    "<?xml version=\"1.0\"?><fontconfig>" +
                        "<dir>${fontsDir.absolutePath}</dir><dir>/system/fonts</dir>" +
                        "<cachedir>${context.cacheDir.absolutePath}/fontconfig</cachedir>" +
                        "<alias><family>sans-serif</family><prefer><family>Noto Sans</family></prefer></alias>" +
                        "</fontconfig>",
                )
            } catch (_: Throwable) {}

            // Match v1.3.1 proven option sequence; set force-window before init().
            safeSetOption("vo", "gpu")
            safeSetOption("gpu-context", "android")
            safeSetOption("force-window", "yes")
            safeSetOption("hwdec", settings.hwDecoder.mpvValue)
            safeSetOption("hwdec-codecs", "all")
            safeSetOption("hwdec-extra-frames", "4")
            // Cap SW decoder threads so Android SystemUI & Compose never starve during 4K/HDR playback
            val lavcThreads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
            safeSetOption("vd-lavc-threads", lavcThreads.toString())
            safeSetOption("vd-lavc-fast", "yes")
            // Fast mobile GPU pipeline: disable heavy per-frame 4K HDR compute shaders & expensive scalers
            // that saturate mobile GPUs and make the whole device (notification shade / controls) lag.
            safeSetOption("hdr-compute-peak", "no")
            safeSetOption("tone-mapping", "hable")
            safeSetOption("scale", "bilinear")
            safeSetOption("cscale", "bilinear")
            safeSetOption("dscale", "bilinear")
            safeSetOption("dither-depth", "no")
            safeSetOption("correct-downscaling", "no")
            safeSetOption("linear-downscaling", "no")
            safeSetOption("sigmoid-upscaling", "no")
            safeSetOption("deband", "no")
            safeSetOption("interpolation", "no")
            // Allow decoder+vo framedrop so 1.5x–2x+ speed on 4K/HDR stays silky smooth
            safeSetOption("framedrop", "decoder+vo")
            safeSetOption("video-sync", "audio")
            safeSetOption("ao", "audiotrack")
            safeSetOption("volume-max", "200")
            // Engage pitch correction automatically only when speed != 1.0 (zero CPU overhead at 1x)
            safeSetOption("audio-pitch-correction", "yes")
            safeSetOption("audio-buffer", "0.2")
            safeSetOption("audio-stream-silence", "yes")
            // Dynamic cache tuned per-source in loadMedia (instant open for local 4K files, deep cache for streams)
            safeSetOption("cache", "auto")
            safeSetOption("demuxer-max-bytes", "64MiB")
            safeSetOption("demuxer-max-back-bytes", "16MiB")
            safeSetOption("cache-secs", "45")
            safeSetOption("demuxer-readahead-secs", "15")
            safeSetOption("cache-pause-initial", "no")
            safeSetOption("cache-pause-wait", "1")
            safeSetOption("network-timeout", "20")
            safeSetOption("stream-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5")
            safeSetOption("sub-auto", "fuzzy")

            safeSetOption("config-dir", mpvDir.absolutePath)
            safeSetOption("cache-dir", context.cacheDir.absolutePath)
            safeSetOption("sub-fonts-dir", fontsDir.absolutePath)
            safeSetOption("sub-font", "Noto Sans")
            safeSetOption("osd-font", "Noto Sans")
            safeSetOption("sub-visibility", "yes")
            safeSetOption("sub-ass", "yes")
            safeSetOption("sub-ass-override", settings.subAssOverride.mpvValue)
            safeSetOption("blend-subtitles", "no")
            safeSetOption("sub-scale", "1.0")
            safeSetOption("sub-font-size", settings.subFontSize.toString())
            safeSetOption("sub-pos", settings.subPos.toString())
            safeSetOption("sub-color", settings.subColor)
            safeSetOption("sub-border-color", "#FF000000")
            safeSetOption("sub-border-size", "3")
            safeSetOption("sub-shadow-offset", "1")
            safeSetOption("embeddedfonts", "yes")
            safeSetOption("demuxer-mkv-subtitle-preroll", "no")
            safeSetOption("sub-fix-timing", "yes")
            safeSetOption("ytdl", "no")
            safeSetOption("keep-open", "yes")
            safeSetOption("hr-seek", "no")
            safeSetOption("hr-seek-framedrop", "yes")

            // S1: Enable TLS verification using bundled CA certificates.
            if (caFile.exists() && caFile.length() > 20_000L) {
                safeSetOption("tls-verify", "yes")
                safeSetOption("tls-ca-file", caFile.absolutePath)
            } else {
                safeSetOption("tls-verify", "no")
            }

            if (!headers.isNullOrBlank()) {
                safeSetOption("http-header-fields", headers)
            }

            MPVLib.init()
            MPVLib.addObserver(this)
            safeObserve("pause", MPVLib.MPV_FORMAT_FLAG)
            safeObserve("paused-for-cache", MPVLib.MPV_FORMAT_FLAG)
            safeObserve("speed", MPVLib.MPV_FORMAT_DOUBLE)
            safeObserve("sid", MPVLib.MPV_FORMAT_INT64)
            safeObserve("aid", MPVLib.MPV_FORMAT_INT64)
            Result.success(Unit)
        } catch (t: Throwable) {
            isReady = false
            Result.failure(t)
        }
    }

    private fun safeSetOption(name: String, value: String) {
        try {
            MPVLib.setOptionString(name, value)
        } catch (_: Throwable) {}
    }

    private fun safeObserve(name: String, format: Int) {
        try {
            MPVLib.observeProperty(name, format)
        } catch (_: Throwable) {}
    }

    private fun extractAssetIfNeeded(assetPath: String, dest: File, minBytes: Long) {
        if (dest.exists() && dest.length() >= minBytes) return
        try {
            dest.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            }
        } catch (_: Throwable) {}
    }

    /** B2: Attach surface without reloading the currently loaded file. */
    fun attachSurface(surface: Surface, width: Int = 0, height: Int = 0) {
        if (!isReady || !surface.isValid) return
        try {
            MPVLib.attachSurface(surface)
            // Only restore vo=gpu if detachSurface() previously cleared it (avoids
            // re-initializing vo=gpu mid-startup before surfaceChanged sets size).
            if (voDisabledForSurfaceLoss) {
                voDisabledForSurfaceLoss = false
                MPVLib.setPropertyString("vo", "gpu")
            }
            if (width > 0 && height > 0) {
                lastSurfaceWidth = width
                lastSurfaceHeight = height
                MPVLib.setPropertyString("android-surface-size", "${width}x$height")
            }
            surfaceAttached = true
        } catch (_: Throwable) {}
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        if (!isReady || width <= 0 || height <= 0) return
        lastSurfaceWidth = width
        lastSurfaceHeight = height
        try {
            MPVLib.setPropertyString("android-surface-size", "${width}x$height")
            if (currentAspectMode == AspectMode.STRETCH) {
                val ratio = width.coerceAtLeast(1).toDouble() / height.coerceAtLeast(1)
                MPVLib.setPropertyString("video-aspect-override", ratio.toString())
            }
        } catch (_: Throwable) {}
    }

    /** B2: Disable vo before detaching surface to avoid GPU surface loss / restart bugs. */
    fun detachSurface() {
        if (!isReady || !surfaceAttached) return
        surfaceAttached = false
        voDisabledForSurfaceLoss = true
        try {
            MPVLib.setPropertyString("vo", "null")
        } catch (_: Throwable) {}
        try {
            MPVLib.detachSurface()
        } catch (_: Throwable) {}
    }

    /** B2: Only load if URI changed (or explicit forceReload = true). */
    fun loadMedia(
        uri: Uri,
        headers: String? = null,
        sidecarSubPaths: List<String> = emptyList(),
        forceReload: Boolean = false,
        startSec: Double = 0.0,
    ): Result<Unit> {
        if (!isReady) return Result.failure(IllegalStateException("Player not initialized"))
        val uriStr = uri.toString()
        if (!forceReload && loadedUri == uriStr) {
            return Result.success(Unit)
        }
        currentHeaders = headers
        pendingSidecars = sidecarSubPaths
        return try {
            val isLocalSource = uri.scheme == "content" || uri.scheme == "file"
            // Tune cache per source: local 4K files open immediately without a 128MiB buffer stall,
            // while remote Drive/HTTP streams get generous readahead and pause-for-cache protection.
            if (isLocalSource) {
                MPVLib.setPropertyString("cache", "no")
                MPVLib.setPropertyString("cache-pause-initial", "no")
                MPVLib.setPropertyString("demuxer-readahead-secs", "2")
                MPVLib.setPropertyString("demuxer-max-bytes", "32MiB")
                MPVLib.setPropertyString("demuxer-max-back-bytes", "8MiB")
            } else {
                MPVLib.setPropertyString("cache", "yes")
                MPVLib.setPropertyString("cache-pause-initial", "yes")
                MPVLib.setPropertyString("cache-pause-wait", "2")
                MPVLib.setPropertyString("demuxer-readahead-secs", "30")
                MPVLib.setPropertyString("demuxer-max-bytes", "96MiB")
                MPVLib.setPropertyString("demuxer-max-back-bytes", "16MiB")
            }
            // Seek directly at demuxer open when resuming so large 4K files never stall on a black frame
            MPVLib.setPropertyString("start", if (startSec > 5.0) "+${String.format(java.util.Locale.US, "%.2f", startSec)}" else "none")
            // Always clear previous HTTP headers so Drive Bearer tokens never leak to non-Drive URLs
            MPVLib.setPropertyString("http-header-fields", headers.orEmpty())
            val oldPfd = pfd
            val target: String = when (uri.scheme) {
                "content" -> {
                    val opened = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: return Result.failure(IllegalStateException("Cannot open file descriptor"))
                    pfd = opened
                    "fd://${opened.fd}"
                }
                "file" -> {
                    pfd = null
                    uri.path ?: uriStr
                }
                else -> {
                    pfd = null
                    uriStr
                }
            }
            if (oldPfd != null && oldPfd !== pfd) {
                try { pendingClosePfd?.close() } catch (_: Throwable) {}
                pendingClosePfd = oldPfd
            }
            loadedUri = uriStr
            MPVLib.command(arrayOf("loadfile", target))
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun attachPendingSidecars() {
        if (!isReady || pendingSidecars.isEmpty()) return
        val list = pendingSidecars
        pendingSidecars = emptyList()
        list.forEachIndexed { idx, path ->
            try {
                MPVLib.command(arrayOf("sub-add", path, if (idx == 0) "select" else "auto"))
            } catch (_: Exception) {}
        }
    }

    fun addExternalSubtitle(path: String) {
        if (!isReady) return
        try {
            MPVLib.command(arrayOf("sub-add", path, "select"))
            MPVLib.setPropertyBoolean("sub-visibility", true)
        } catch (_: Exception) {}
    }

    fun setPaused(paused: Boolean) {
        if (!isReady) return
        try {
            MPVLib.setPropertyBoolean("pause", paused)
        } catch (_: Exception) {}
    }

    fun isPaused(): Boolean {
        if (!isReady) return false
        return try {
            MPVLib.getPropertyBoolean("pause") ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun togglePause(): Boolean {
        val next = !isPaused()
        setPaused(next)
        return next
    }

    fun getPositionSec(): Double = safeGetDouble("time-pos") ?: 0.0
    fun getDurationSec(): Double = safeGetDouble("duration") ?: 0.0
    fun getCacheTimeSec(): Double = safeGetDouble("demuxer-cache-time") ?: getPositionSec()
    fun isBuffering(): Boolean = safeGetBoolean("paused-for-cache") ?: false
    fun isEofReached(): Boolean = safeGetBoolean("eof-reached") ?: false
    fun getSpeed(): Double = safeGetDouble("speed") ?: 1.0

    /** B5: Round instead of truncate so 1.20 - 0.1 = 1.10 (never 1.09). */
    fun setSpeed(value: Double): Double {
        val rounded = (value.coerceIn(0.25, 4.0) * 100.0).roundToInt() / 100.0
        if (isReady) {
            try {
                MPVLib.setPropertyDouble("speed", rounded)
            } catch (_: Exception) {}
        }
        return rounded
    }

    fun seekRelative(deltaSec: Double) {
        if (!isReady) return
        try {
            MPVLib.command(arrayOf("seek", deltaSec.toString(), "relative"))
        } catch (_: Exception) {}
    }

    fun seekPreview(targetSec: Double) {
        if (!isReady) return
        try {
            MPVLib.command(arrayOf("seek", targetSec.coerceAtLeast(0.0).toString(), "absolute+keyframes"))
        } catch (_: Exception) {}
    }

    fun seekFast(targetSec: Double) {
        if (!isReady) return
        try {
            MPVLib.command(arrayOf("seek", targetSec.coerceAtLeast(0.0).toString(), "absolute+keyframes"))
        } catch (_: Exception) {}
    }

    fun seekExact(targetSec: Double) {
        if (!isReady) return
        try {
            MPVLib.command(arrayOf("seek", targetSec.coerceAtLeast(0.0).toString(), "absolute+exact"))
        } catch (_: Exception) {}
    }

    fun setAspectMode(mode: AspectMode) {
        currentAspectMode = mode
        if (!isReady) return
        try {
            when (mode) {
                AspectMode.FIT -> {
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyString("video-aspect-override", "-1")
                }
                AspectMode.FILL -> {
                    MPVLib.setPropertyDouble("panscan", 1.0)
                    MPVLib.setPropertyString("video-aspect-override", "-1")
                }
                AspectMode.STRETCH -> {
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    val ratio = lastSurfaceWidth.coerceAtLeast(1).toDouble() / lastSurfaceHeight.coerceAtLeast(1)
                    MPVLib.setPropertyString("video-aspect-override", ratio.toString())
                }
                AspectMode.RATIO_16_9 -> {
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyString("video-aspect-override", "16:9")
                }
                AspectMode.RATIO_4_3 -> {
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyString("video-aspect-override", "4:3")
                }
            }
        } catch (_: Exception) {}
    }

    fun setZoom(zoomFactor: Double) {
        if (!isReady) return
        try {
            MPVLib.setPropertyDouble("video-zoom", log2(zoomFactor.coerceIn(0.5, 4.0)))
        } catch (_: Exception) {}
    }

    fun setHwDecoder(mpvValue: String) {
        if (!isReady) return
        try {
            MPVLib.setPropertyString("hwdec", mpvValue)
        } catch (_: Exception) {}
    }

    fun setAudioDelay(seconds: Double) {
        if (!isReady) return
        try {
            MPVLib.setPropertyDouble("audio-delay", (seconds * 100.0).roundToInt() / 100.0)
        } catch (_: Exception) {}
    }

    fun setSubDelay(seconds: Double) {
        if (!isReady) return
        try {
            MPVLib.setPropertyDouble("sub-delay", (seconds * 100.0).roundToInt() / 100.0)
        } catch (_: Exception) {}
    }

    fun setVolumeBoost(percent: Int) {
        if (!isReady) return
        try {
            MPVLib.setPropertyDouble("volume", percent.coerceIn(0, 200).toDouble())
        } catch (_: Exception) {}
    }

    fun applySubtitleStyle(fontSize: Int, pos: Int, colorHex: String, assOverride: String) {
        if (!isReady) return
        try {
            MPVLib.setPropertyString("sub-font-size", fontSize.toString())
            MPVLib.setPropertyString("sub-pos", pos.toString())
            MPVLib.setPropertyString("sub-color", colorHex)
            MPVLib.setPropertyString("sub-ass-override", assOverride)
        } catch (_: Exception) {}
    }

    fun selectAudioTrack(id: Int) {
        if (!isReady) return
        try {
            MPVLib.setPropertyInt("aid", id)
        } catch (_: Exception) {}
    }

    fun selectSubtitleTrack(id: Int?) {
        if (!isReady) return
        try {
            if (id == null) {
                MPVLib.setPropertyString("sid", "no")
                MPVLib.setPropertyBoolean("sub-visibility", false)
            } else {
                MPVLib.setPropertyInt("sid", id)
                MPVLib.setPropertyBoolean("sub-visibility", true)
            }
        } catch (_: Exception) {}
    }

    fun getTracks(type: String): List<TrackInfo> {
        if (!isReady) return emptyList()
        val count = safeGetInt("track-list/count") ?: 0
        val out = mutableListOf<TrackInfo>()
        for (i in 0 until count) {
            if (safeGetString("track-list/$i/type") != type) continue
            val id = safeGetInt("track-list/$i/id") ?: continue
            out += TrackInfo(
                id = id,
                type = type,
                title = safeGetString("track-list/$i/title"),
                lang = safeGetString("track-list/$i/lang"),
                codec = safeGetString("track-list/$i/codec"),
                selected = safeGetBoolean("track-list/$i/selected") ?: false,
                isDefault = safeGetBoolean("track-list/$i/default") ?: false,
                isExternal = safeGetBoolean("track-list/$i/external") ?: false,
            )
        }
        return out
    }

    fun getChapters(): List<ChapterInfo> {
        if (!isReady) return emptyList()
        val count = safeGetInt("chapter-list/count") ?: 0
        return (0 until count).mapNotNull { i ->
            val time = safeGetDouble("chapter-list/$i/time") ?: return@mapNotNull null
            val title = safeGetString("chapter-list/$i/title")?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}"
            ChapterInfo(i, title, time)
        }
    }

    fun getFileInfo(): FileMediaInfo {
        if (!isReady) return FileMediaInfo()
        val primaries = safeGetString("video-params/primaries").orEmpty().lowercase()
        val gamma = safeGetString("video-params/gamma").orEmpty().lowercase()
        val isHdr = primaries.contains("bt.2020") || gamma.contains("pq") || gamma.contains("hlg")
        return FileMediaInfo(
            width = safeGetInt("width") ?: 0,
            height = safeGetInt("height") ?: 0,
            fps = safeGetDouble("container-fps") ?: safeGetDouble("estimated-vf-fps") ?: 0.0,
            videoCodec = safeGetString("video-codec").orEmpty(),
            audioCodec = safeGetString("audio-codec-name").orEmpty(),
            audioChannels = safeGetInt("audio-params/channel-count") ?: 0,
            audioSampleRate = safeGetInt("audio-params/samplerate") ?: 0,
            decoder = safeGetString("hwdec-current").orEmpty(),
            fileFormat = safeGetString("file-format").orEmpty(),
            fileSizeBytes = safeGetString("file-size")?.toLongOrNull()?.takeIf { it > 0L }
                ?: safeGetDouble("file-size")?.toLong()?.takeIf { it > 0L } ?: 0L,
            videoBitrate = safeGetString("video-bitrate")?.toLongOrNull()?.takeIf { it > 0L }
                ?: safeGetDouble("video-bitrate")?.toLong()?.takeIf { it > 0L } ?: 0L,
            audioBitrate = safeGetString("audio-bitrate")?.toLongOrNull()?.takeIf { it > 0L }
                ?: safeGetDouble("audio-bitrate")?.toLong()?.takeIf { it > 0L } ?: 0L,
            isHdr = isHdr,
            cacheDurationSec = safeGetDouble("demuxer-cache-duration") ?: 0.0,
            droppedFrames = (safeGetInt("decoder-frame-drop-count") ?: 0) +
                (safeGetInt("frame-drop-count") ?: 0),
        )
    }

    fun setAbLoopPointA(sec: Double?) {
        if (!isReady) return
        try {
            MPVLib.setPropertyString("ab-loop-a", sec?.toString() ?: "no")
        } catch (_: Exception) {}
    }

    fun setAbLoopPointB(sec: Double?) {
        if (!isReady) return
        try {
            MPVLib.setPropertyString("ab-loop-b", sec?.toString() ?: "no")
        } catch (_: Exception) {}
    }

    fun frameStep(forward: Boolean) {
        if (!isReady) return
        try {
            MPVLib.command(arrayOf(if (forward) "frame-step" else "frame-back-step"))
        } catch (_: Exception) {}
    }

    fun takeScreenshot(): File? {
        if (!isReady) return null
        return try {
            val dir = File(context.cacheDir, "screenshots").apply { mkdirs() }
            // Prune older screenshots so cache doesn't grow unbounded
            runCatching {
                val old = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
                if (old.size > 8) old.drop(8).forEach { it.delete() }
            }
            val out = File(dir, "smooth_${System.currentTimeMillis()}.png")
            MPVLib.command(arrayOf("screenshot-to-file", out.absolutePath, "subtitles"))
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun closePendingPfd() {
        val old = pendingClosePfd ?: return
        pendingClosePfd = null
        try { old.close() } catch (_: Throwable) {}
    }

    fun destroy() {
        if (!isReady) return
        detachSurface()
        try {
            MPVLib.removeObserver(this)
            MPVLib.destroy()
        } catch (_: Throwable) {}
        isReady = false
        surfaceAttached = false
        voDisabledForSurfaceLoss = false
        loadedUri = null
        closePendingPfd()
        try {
            pfd?.close()
        } catch (_: Throwable) {}
        pfd = null
    }

    override fun event(eventId: Int) {
        try {
            when (eventId) {
                MPVLib.MPV_EVENT_FILE_LOADED -> {
                    closePendingPfd()
                    listener.onMpvFileLoaded()
                }
                MPVLib.MPV_EVENT_END_FILE -> {
                    closePendingPfd()
                    listener.onMpvEndFile(isEofReached())
                }
            }
        } catch (_: Throwable) {}
    }

    override fun eventProperty(property: String) {}
    override fun eventProperty(property: String, value: Long) {}
    override fun eventProperty(property: String, value: Double) {
        try {
            listener.onMpvPropertyDouble(property, value)
        } catch (_: Throwable) {}
    }
    override fun eventProperty(property: String, value: Boolean) {
        try {
            listener.onMpvPropertyBoolean(property, value)
        } catch (_: Throwable) {}
    }
    override fun eventProperty(property: String, value: String) {}

    private fun safeGetDouble(prop: String): Double? = if (!isReady) null else try { MPVLib.getPropertyDouble(prop) } catch (_: Throwable) { null }
    private fun safeGetInt(prop: String): Int? = if (!isReady) null else try { MPVLib.getPropertyInt(prop) } catch (_: Throwable) { null }
    private fun safeGetBoolean(prop: String): Boolean? = if (!isReady) null else try { MPVLib.getPropertyBoolean(prop) } catch (_: Throwable) { null }
    private fun safeGetString(prop: String): String? = if (!isReady) null else try { MPVLib.getPropertyString(prop) } catch (_: Throwable) { null }
}
