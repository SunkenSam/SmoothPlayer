package com.sunkensam.smoothplayer

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Rational
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.sunkensam.smoothplayer.data.AspectMode
import com.sunkensam.smoothplayer.data.CrashStore
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.RememberScope
import com.sunkensam.smoothplayer.data.SubAssOverrideMode
import com.sunkensam.smoothplayer.data.SubtitleMatcher
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.player.MpvController
import com.sunkensam.smoothplayer.player.MpvListener
import com.sunkensam.smoothplayer.player.PlaybackAudioHelper
import com.sunkensam.smoothplayer.player.PlaybackService
import com.sunkensam.smoothplayer.ui.player.DoubleTapFeedback
import com.sunkensam.smoothplayer.ui.player.DrawerPage
import com.sunkensam.smoothplayer.ui.player.PlayerDrawerActions
import com.sunkensam.smoothplayer.ui.player.PlayerQueueEntry
import com.sunkensam.smoothplayer.ui.player.PlayerScreen
import com.sunkensam.smoothplayer.ui.player.PlayerScreenCallbacks
import com.sunkensam.smoothplayer.ui.player.PlayerUiState
import com.sunkensam.smoothplayer.ui.player.SwipeSeekPreview
import com.sunkensam.smoothplayer.ui.theme.SmoothPlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class PlayerActivity : AppCompatActivity(), SurfaceHolder.Callback, MpvListener {

    private lateinit var app: SmoothPlayerApp
    private lateinit var mpv: MpvController
    private lateinit var audioHelper: PlaybackAudioHelper
    private lateinit var audioManager: AudioManager

    private val handler = Handler(Looper.getMainLooper())
    private val ioExec = Executors.newSingleThreadExecutor()

    private var surfaceView: SurfaceView? = null
    private var currentUri: Uri? = null
    private var currentFolder: String = ""
    private var currentDataPath: String? = null
    private var currentHeaders: String? = null
    private var isVideo: Boolean = true
    private var forceStartFromBeginning: Boolean = false
    private var resumedPositionApplied: Boolean = false
    private var appliedRememberedChoices: Boolean = false
    private var sidecarsAttached: Boolean = false
    private var tracksLoadedForCurrentUri: Boolean = false
    private var fileLoadedForCurrentUri: Boolean = false
    private var hasLoadFailed: Boolean = false
    private var isSeekingFromBar: Boolean = false
    private var seekBarStartSec: Double = 0.0
    private lateinit var scrubExtractor: com.sunkensam.smoothplayer.player.ScrubFrameExtractor
    private var speedBeforeHold: Double? = null
    private var lastDoubleTapForward: Boolean? = null
    private var doubleTapAccum = 0
    private var doubleTapSeq = 0
    private var sleepDeadlineMs: Long? = null
    private var autoPlayTarget: MediaItem? = null
    private var autoPlaySecondsLeft: Int = 0
    private var lastVolumeBeforeDuck = 100
    private var isDucked = false
    private var loadStartedAtMs = 0L
    private var loadJob: kotlinx.coroutines.Job? = null
    private var loadGeneration = 0
    private var driveFileId: String? = null
    private var loadedDriveFileId: String? = null
    private var driveQueue: List<String> = emptyList()
    private var customLocalQueueUris: List<String> = emptyList()
    private var pendingResumeHudMs: Long = 0L
    private var driveRetried401 = false
    private var playingLocalDriveFile = false
    private var driveResumeOverrideMs: Long? = null
    private var resolvedDriveQueue: com.sunkensam.smoothplayer.data.drive.ResolvedQueue =
        com.sunkensam.smoothplayer.data.drive.ResolvedQueue(emptyList())
    private var currentDriveGroupKey: String = ""
    private var consecutiveAutoPlays = 0
    private var userTouchedThisEpisode = false
    private var cancelledPromptForCurrent = false
    private var drivePromptDeadlineMs: Long = 0L
    private var drivePromptStarted = false
    private var lastSessionPlaying: Boolean? = null
    private var lastSessionSpeed: Double = -1.0
    private var lastSessionPosSec: Long = -10L
    private var lastKeepScreenOn: Boolean? = null

    private val uiState = MutableStateFlow(PlayerUiState())

    private val noisyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (::mpv.isInitialized && mpv.isReady && !mpv.isPaused()) {
                    mpv.setPaused(true)
                    uiState.update { it.copy(paused = true) }
                }
            }
        }
    }
    private var noisyReceiverRegistered = false

    private val hideRunnable = Runnable {
        if (!uiState.value.locked && !uiState.value.drawerOpen && !isSeekingFromBar) {
            uiState.update { it.copy(controlsVisible = false) }
        }
    }
    private val hudClearRunnable = Runnable {
        uiState.update { it.copy(hudMessage = null) }
    }
    private val doubleTapClearRunnable = Runnable {
        doubleTapAccum = 0
        lastDoubleTapForward = null
        uiState.update { it.copy(doubleTapFeedback = null) }
    }
    private val autoPlayTickRunnable = object : Runnable {
        override fun run() {
            val target = autoPlayTarget ?: return
            if (autoPlaySecondsLeft <= 0) {
                autoPlayTarget = null
                uiState.update { it.copy(autoPlayNextItem = null, autoPlayCountdownSec = null) }
                switchToMediaItem(target)
                return
            }
            uiState.update { it.copy(autoPlayNextItem = target, autoPlayCountdownSec = autoPlaySecondsLeft) }
            autoPlaySecondsLeft--
            handler.postDelayed(this, 1000)
        }
    }
    private val pollRunnable = object : Runnable {
        override fun run() {
            if (drivePromptStarted && !cancelledPromptForCurrent &&
                !uiState.value.paused && uiState.value.upNextPromptCountdownSec != null
            ) {
                val remMs = drivePromptDeadlineMs - android.os.SystemClock.elapsedRealtime()
                if (remMs <= 0L) {
                    val nextId = nextDriveFileId()
                    if (nextId != null) {
                        drivePromptStarted = false
                        drivePromptDeadlineMs = 0L
                        if (!userTouchedThisEpisode) consecutiveAutoPlays++ else consecutiveAutoPlays = 0
                        userTouchedThisEpisode = false
                        if (consecutiveAutoPlays >= 3) {
                            mpv.setPaused(true)
                            uiState.update {
                                it.copy(
                                    paused = true,
                                    showStillWatching = true,
                                    controlsVisible = true,
                                    upNextPromptTitle = null,
                                    upNextPromptSubtitle = null,
                                    upNextPromptCountdownSec = null,
                                )
                            }
                        } else {
                            switchDriveFile(nextId)
                        }
                    }
                }
            }
            pollMpvState()
            val s = uiState.value
            val delayMs = when {
                !s.paused && (s.controlsVisible || s.drawerOpen || drivePromptStarted) -> 350L
                !s.paused -> 1000L
                s.controlsVisible || s.drawerOpen -> 600L
                else -> 1500L
            }
            handler.postDelayed(this, delayMs)
        }
    }

    private val subtitlePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        ioExec.execute {
            val copied = SubtitleMatcher.copySubtitleToCache(this, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed || !::mpv.isInitialized || !mpv.isReady) return@runOnUiThread
                if (copied != null) {
                    mpv.addExternalSubtitle(copied.absolutePath)
                    showHud("Subtitle loaded")
                    refreshTracksAndInfo()
                } else {
                    toast("Could not load subtitle file")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        com.sunkensam.smoothplayer.ui.theme.DisplayRefreshRate.apply90Hz(this)
        scrubExtractor = com.sunkensam.smoothplayer.player.ScrubFrameExtractor(applicationContext)
        app = application as SmoothPlayerApp
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager

        val settings = app.settingsStore.settings.value
        uiState.update {
            it.copy(
                skipSeconds = settings.skipSeconds,
                holdSpeed = settings.holdSpeed,
                swipeSeekSeconds = settings.swipeSeekSeconds,
                aspectMode = settings.defaultAspect,
                subFontSize = settings.subFontSize,
                subPos = settings.subPos,
                subColor = settings.subColor,
                subAssOverride = settings.subAssOverride,
                rememberScope = settings.rememberScope,
                isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            )
        }

        audioHelper = PlaybackAudioHelper(
            context = this,
            onPlay = {
                if (!::mpv.isInitialized) return@PlaybackAudioHelper
                mpv.setPaused(false)
                audioHelper.requestAudioFocus()
                uiState.update { it.copy(paused = false) }
            },
            onPause = {
                if (!::mpv.isInitialized) return@PlaybackAudioHelper
                mpv.setPaused(true)
                uiState.update { it.copy(paused = true) }
            },
            onSeekBy = { delta -> if (::mpv.isInitialized) seekBy(delta) },
            onSeekTo = { sec -> if (::mpv.isInitialized) mpv.seekExact(sec) },
            onNext = { if (::mpv.isInitialized) playNextInFolderIfAny() },
            onPrevious = { if (::mpv.isInitialized) playPreviousInFolderIfAny() },
            onAudioFocusLost = {
                if (!::mpv.isInitialized) return@PlaybackAudioHelper
                mpv.setPaused(true)
                uiState.update { it.copy(paused = true) }
            },
            onAudioFocusDuck = { duck ->
                if (!::mpv.isInitialized) return@PlaybackAudioHelper
                if (duck) {
                    lastVolumeBeforeDuck = uiState.value.volumeBoostPct
                    mpv.setVolumeBoost((lastVolumeBeforeDuck * 0.35f).roundToInt())
                } else {
                    mpv.setVolumeBoost(lastVolumeBeforeDuck)
                }
            },
        )
        audioHelper.requestAudioFocus()
        if (!noisyReceiverRegistered) {
            try {
                registerReceiver(noisyReceiver, android.content.IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
                noisyReceiverRegistered = true
            } catch (_: Throwable) {}
        }

        mpv = MpvController(this, this)
        try {
            parseIntent(intent)
            val initRes = mpv.init(settings, currentHeaders)
            if (initRes.isFailure) {
                val err = initRes.exceptionOrNull()
                if (err != null) CrashStore.record(this, "MpvController.init", err)
                uiState.update {
                    it.copy(
                        buffering = false,
                        errorMessage = "MPV engine failed to start: ${err?.javaClass?.simpleName}: ${err?.message}",
                    )
                }
            } else if (settings.defaultAspect != AspectMode.FIT) {
                mpv.setAspectMode(settings.defaultAspect)
            }
        } catch (t: Throwable) {
            CrashStore.record(this, "PlayerActivity.onCreate", t)
            uiState.update {
                it.copy(
                    buffering = false,
                    errorMessage = "Player startup error: ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }

        setContent {
            val s = app.settingsStore.settings.collectAsState().value
            val savedPreset = com.sunkensam.smoothplayer.ui.theme.ThemePreset.fromId(s.themePresetId)
            val savedAccent = com.sunkensam.smoothplayer.ui.theme.ThemePreset.fromId(s.accentPresetId)
            val savedGlass = com.sunkensam.smoothplayer.ui.theme.GlassStyle.fromId(s.glassStyleId)
            val uiStyle = com.sunkensam.smoothplayer.ui.theme.UiStyle.fromId(s.uiStyleId)
            val matSource = com.sunkensam.smoothplayer.ui.theme.MaterialColorSource.fromId(s.materialColorSourceId)
            val matVariant = com.sunkensam.smoothplayer.ui.theme.MaterialVariant.fromId(s.materialVariantId)
            val matMode = com.sunkensam.smoothplayer.ui.theme.MaterialThemeMode.fromId(s.materialModeId)
            val matContrast = com.sunkensam.smoothplayer.ui.theme.MaterialContrast.fromId(s.materialContrastId)
            SmoothPlayerTheme(
                preset = savedPreset,
                accentPreset = savedAccent,
                glassStyle = savedGlass,
                glassBlurDp = s.glassBlurDp,
                glassTintPercent = s.glassTintPercent,
                glassGlowPercent = s.glassGlowPercent,
                appIconId = s.appIconId,
                uiStyle = uiStyle,
                materialColorSource = matSource,
                materialPaletteId = s.materialPaletteId,
                materialSeedThemeId = s.materialSeedThemeId,
                materialCustomHex = s.materialCustomHex,
                materialVariant = matVariant,
                materialMode = matMode,
                materialAmoled = s.materialAmoled,
                materialContrast = matContrast,
                forceDark = true,
            ) {
                val state by uiState.collectAsState()
                PlayerScreen(
                    state = state,
                    callbacks = screenCallbacks,
                    drawerActions = drawerActions,
                )
            }
        }

        hideSystemUi()
        handler.post(pollRunnable)
        scheduleHide()
    }

    override fun onNewIntent(intent: Intent) {
        // B7: Always save the previous video's position BEFORE parsing the new intent!
        savePositionNow()
        super.onNewIntent(intent)
        setIntent(intent)
        cancelAutoPlay()
        resetPerVideoState()
        parseIntent(intent)
        loadCurrentIfReady(forceReload = true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        uiState.update {
            it.copy(isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
        }
        hideSystemUi()
    }

    // P10: Re-hide system bars after dialogs/pickers/notifications steal focus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isInPictureInPictureMode) {
            hideSystemUi()
        }
    }

    private fun hideSystemUi() {
        try {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } catch (_: Throwable) {}
    }

    private fun parseIntent(intent: Intent) {
        var u: Uri? = intent.data
        if (u == null && intent.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            u = intent.getParcelableExtra(Intent.EXTRA_STREAM)
            if (u == null) {
                intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.let {
                    if (it.startsWith("http")) u = Uri.parse(it)
                }
            }
        }
        currentUri = u
        val rawName = intent.getStringExtra("title")
            ?: queryDisplayName(u)
            ?: u?.lastPathSegment
            ?: "Glide"
        driveFileId = intent.getStringExtra("drive_file_id")
            ?: u?.takeIf { it.scheme == "drive" }?.toString()?.removePrefix("drive:")
        driveQueue = intent.getStringArrayListExtra("drive_queue")?.toList().orEmpty()
        customLocalQueueUris = intent.getStringArrayListExtra("local_queue_uris")?.toList().orEmpty()
        driveRetried401 = false
        currentFolder = intent.getStringExtra("folder").orEmpty()
        currentDataPath = intent.getStringExtra("data_path")
        forceStartFromBeginning = intent.getBooleanExtra("from_start", false)
        isVideo = intent.getBooleanExtra("is_video", !rawName.lowercase().endsWith(".mp3") && !rawName.lowercase().endsWith(".flac") && !rawName.lowercase().endsWith(".opus"))

        val foundHeaders = mutableListOf<String>()
        intent.extras?.let { b ->
            for (key in listOf("headers", "http-header-fields", "http_headers")) {
                when (val v = b.get(key)) {
                    is Bundle -> for (k in v.keySet()) foundHeaders += "$k: ${v.getString(k)}"
                    is Array<*> -> v.forEach { foundHeaders += it.toString() }
                    is String -> foundHeaders += v
                }
            }
            b.getString("User-Agent")?.let { foundHeaders += "User-Agent: $it" }
            b.getString("Referer")?.let { foundHeaders += "Referer: $it" }
            b.getString("Cookie")?.let { foundHeaders += "Cookie: $it" }
        }
        currentHeaders = if (foundHeaders.isEmpty()) null else foundHeaders.joinToString(",")

        val clean = MediaFormat.cleanTitle(rawName)
        val year = MediaFormat.extractYear(rawName)
        val isExternal = u?.scheme in listOf("http", "https", "ftp")

        // B6: Update both cleanTitle and rawFileName cleanly!
        uiState.update {
            it.copy(
                uriString = u?.toString().orEmpty(),
                cleanTitle = clean,
                rawFileName = rawName,
                isVideo = isVideo,
                drawerYear = year,
                errorMessage = null,
                buffering = true,
                abLoopASec = null,
                abLoopBSec = null,
            )
        }

        u?.let { uri ->
            val uriStr = uri.toString()
            val folderSnap = currentFolder
            app.appScope.launch(Dispatchers.IO) {
                app.historyStore.recordPlayback(
                    uri = uriStr,
                    title = rawName,
                    positionMs = 0L,
                    durationMs = 0L,
                    folder = folderSnap,
                    isExternal = isExternal,
                )
            }
            audioHelper.updateMetadata(clean, currentFolder.substringAfterLast('/'), 0L)
            if (driveFileId == null) loadFolderQueueAndThumb(uri)
        }
    }

    private fun loadFolderQueueAndThumb(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val showWa = app.settingsStore.settings.value.showWhatsAppFolders
                val resolvedItem = if (currentFolder.isBlank() || currentDataPath.isNullOrBlank()) {
                    app.mediaRepository.findByUri(uri.toString(), showWa)
                } else null
                if (resolvedItem != null) {
                    if (currentFolder.isBlank()) currentFolder = resolvedItem.folder
                    if (currentDataPath.isNullOrBlank()) currentDataPath = resolvedItem.dataPath
                    isVideo = resolvedItem.isVideo
                }
                val siblings = if (customLocalQueueUris.isNotEmpty()) {
                    val (allVids, allAuds) = app.mediaRepository.scanAll(showWa)
                    val byUri = (allVids + allAuds).associateBy { it.uriString }
                    customLocalQueueUris.mapNotNull { byUri[it] }
                } else if (currentFolder.isNotBlank()) {
                    app.mediaRepository.scanFolderSiblings(currentFolder, isVideo, showWa)
                } else emptyList()
                val folderName = if (customLocalQueueUris.isNotEmpty()) {
                    "Selected Queue (${siblings.size})"
                } else {
                    currentFolder.trimEnd('/').substringAfterLast('/').ifBlank { "Folder" }
                }
                val localEntries = siblings.mapIndexed { idx, item ->
                    val watched = app.watchStateStore.get(item.uriString)?.watched == true ||
                        app.historyStore.getEntry(item.uriString)?.finished == true
                    val durLabel = MediaFormat.formatDuration(item.durationMs).takeIf { item.durationMs > 0L }
                    val sizeLabel = MediaFormat.formatSize(item.sizeBytes).takeIf { item.sizeBytes > 0L }
                    val meta = listOfNotNull(
                        if (siblings.size > 1) "#${idx + 1}" else null,
                        durLabel,
                        sizeLabel,
                    ).joinToString(" · ")
                    PlayerQueueEntry(
                        id = item.uriString,
                        isDrive = false,
                        mediaItem = item,
                        title = item.cleanTitle,
                        metaLine = meta,
                        durationMs = item.durationMs,
                        watched = watched,
                        isCurrent = item.uriString == uri.toString(),
                    )
                }
                // Use cached card thumbnail instead of spawning MediaMetadataRetriever
                // concurrently with libmpv opening the same URI (which can contend for HW codecs).
                val thumb = resolvedItem?.let { app.thumbnailCache.getCardThumb(it) }
                withContext(Dispatchers.Main) {
                    uiState.update {
                        it.copy(
                            upNextItems = siblings,
                            queueEntries = localEntries,
                            queueHeaderTitle = "Queue",
                            queueHeaderSubtitle = folderName,
                            drawerThumb = thumb ?: it.drawerThumb,
                        )
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun queryDisplayName(u: Uri?): String? {
        if (u == null || u.scheme != "content") return null
        return try {
            contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadCurrentIfReady(forceReload: Boolean = false) {
        val driveId = driveFileId
        if (driveId != null) {
            if (!forceReload && loadedDriveFileId == driveId) return
            loadStartedAtMs = System.currentTimeMillis()
            hasLoadFailed = false
            fileLoadedForCurrentUri = false
            loadJob?.cancel()
            val gen = ++loadGeneration
            loadJob = lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val graph = DriveGraph.get(this@PlayerActivity)
                    val local = graph.downloads.localFileFor(driveId)
                    if (local != null) {
                        playingLocalDriveFile = true
                        currentHeaders = null
                        val localSubs = graph.downloads.localSubtitlesFor(driveId)
                        val resumeMs = if (forceStartFromBeginning) 0L else {
                            driveResumeOverrideMs ?: app.historyStore.getResumePositionMs("drive:$driveId", 0L)
                        }
                        if (resumeMs > 5_000L) {
                            driveResumeOverrideMs = null
                            resumedPositionApplied = true
                            pendingResumeHudMs = resumeMs
                        }
                        withContext(Dispatchers.Main) {
                            if (gen != loadGeneration) return@withContext
                            val res = mpv.loadMedia(
                                Uri.fromFile(java.io.File(local)),
                                null,
                                localSubs,
                                forceReload = true,
                                startSec = resumeMs / 1000.0,
                            )
                            if (res.isSuccess) loadedDriveFileId = driveId
                            if (res.isFailure) {
                                hasLoadFailed = true
                                uiState.update {
                                    it.copy(errorMessage = res.exceptionOrNull()?.message ?: "Failed to open download.", buffering = false)
                                }
                            } else uiState.update { it.copy(errorMessage = null) }
                        }
                    } else {
                        playingLocalDriveFile = false
                        val req = graph.library.streamRequest(driveId)
                        if (req == null) {
                            withContext(Dispatchers.Main) {
                                if (gen != loadGeneration) return@withContext
                                hasLoadFailed = true
                                uiState.update { it.copy(errorMessage = "Not signed in to Google Drive.", buffering = false) }
                            }
                            return@launch
                        }
                        val headerStr = req.headers.entries.joinToString(",") { "${it.key}: ${it.value}" }
                        currentHeaders = headerStr
                        val resumeMs = if (forceStartFromBeginning) 0L else {
                            driveResumeOverrideMs ?: app.historyStore.getResumePositionMs("drive:$driveId", 0L)
                        }
                        if (resumeMs > 5_000L) {
                            driveResumeOverrideMs = null
                            resumedPositionApplied = true
                            pendingResumeHudMs = resumeMs
                        }
                        withContext(Dispatchers.Main) {
                            if (gen != loadGeneration) return@withContext
                            val res = mpv.loadMedia(
                                Uri.parse(req.url),
                                headerStr,
                                emptyList(),
                                forceReload = true,
                                startSec = resumeMs / 1000.0,
                            )
                            if (res.isSuccess) loadedDriveFileId = driveId
                            if (res.isFailure) {
                                hasLoadFailed = true
                                uiState.update {
                                    it.copy(errorMessage = res.exceptionOrNull()?.message ?: "Failed to open Drive stream.", buffering = false)
                                }
                            } else uiState.update { it.copy(errorMessage = null) }
                        }
                        // Fetch sidecar subtitles in parallel without blocking video start
                        launch(Dispatchers.IO) {
                            val sidecarPaths = downloadDriveSidecars(graph, driveId)
                            if (sidecarPaths.isNotEmpty() && gen == loadGeneration) {
                                withContext(Dispatchers.Main) {
                                    if (gen == loadGeneration && mpv.isReady) {
                                        sidecarPaths.forEach { mpv.addExternalSubtitle(it) }
                                        refreshTracksAndInfo()
                                    }
                                }
                            }
                        }
                    }

                    // Resolve Drive queue in background after playback has already started
                    try {
                        val cm = getSystemService(android.net.ConnectivityManager::class.java)
                        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
                        val hasNet = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                        val idx = graph.library.index.value
                        val filesById = idx.associateBy { it.fileId }
                        val parsed = if (idx.isNotEmpty()) {
                            com.sunkensam.smoothplayer.data.drive.DriveParser.parse(
                                idx,
                                graph.settingsStore.settings.value.selectedFolders,
                                graph.overrides.all(),
                            )
                        } else null
                        val groups = parsed?.groups.orEmpty()
                        val dlMap = graph.downloads.downloads.value.associateBy { it.fileId }
                        val matchMap = if (groups.isNotEmpty()) graph.matcher.matchesFor(groups) else emptyMap()
                        val titleMap = groups.associate { g ->
                            g.groupKey to (matchMap[g.groupKey]?.title?.takeIf(String::isNotBlank) ?: g.displayTitle)
                        }
                        val resolved = com.sunkensam.smoothplayer.data.drive.EpisodeQueueResolver.resolve(
                            currentFileId = driveId,
                            groups = groups,
                            filesById = filesById,
                            downloads = dlMap,
                            offlineOnly = !hasNet,
                            titleOverrideByGroupKey = titleMap,
                        )
                        if (gen != loadGeneration) return@launch
                        if (resolved.items.isNotEmpty()) {
                            resolvedDriveQueue = resolved
                            driveQueue = resolved.fileIds
                        }
                        val matchedGroup = groups.firstOrNull { g ->
                            when (g) {
                                is com.sunkensam.smoothplayer.data.drive.ShowTitleGroup ->
                                    g.seasons.values.flatten().any { it.primaryFileId == driveId || driveId in it.variantFileIds }
                                is com.sunkensam.smoothplayer.data.drive.MovieLibraryGroup ->
                                    driveId in g.fileIdsInPlayOrder || driveId in g.variantFileIds
                            }
                        }
                        currentDriveGroupKey = matchedGroup?.groupKey.orEmpty()
                        val isShowQueue = matchedGroup is com.sunkensam.smoothplayer.data.drive.ShowTitleGroup ||
                            resolved.items.any { it.season != null && it.episode != null }
                        val headerSub = resolved.items.firstOrNull()?.title?.takeIf { it.isNotBlank() }
                            ?: matchedGroup?.let { titleMap[it.groupKey] ?: it.displayTitle }
                            ?: ""
                        val driveQueueEntries = resolved.items.map { q ->
                            val epMeta = if (currentDriveGroupKey.isNotBlank() && q.season != null && q.episode != null) {
                                graph.matcher.episodeMeta(currentDriveGroupKey, q.season, q.episode)
                            } else null
                            val fileItem = filesById[q.fileId]
                            val dl = dlMap[q.fileId]
                            val durationMs = fileItem?.durationMs?.takeIf { it > 0L }
                                ?: epMeta?.runtimeMinutes?.takeIf { it > 0 }?.let { it * 60_000L }
                                ?: 0L
                            val epTitle = epMeta?.title?.takeIf { it.isNotBlank() }
                                ?: q.episodeLabel.takeIf { it.isNotBlank() }
                                ?: fileItem?.name?.let { MediaFormat.cleanTitle(it) }
                                ?: q.title
                            val metaParts = buildList {
                                if (q.episodeLabel.isNotBlank() && epTitle != q.episodeLabel) {
                                    add(q.episodeLabel)
                                } else if (q.episode != null) {
                                    add("Episode ${q.episode}")
                                }
                                if (durationMs > 0L) {
                                    val mins = (durationMs / 60_000L).coerceAtLeast(1L)
                                    add("$mins min")
                                } else if (epMeta?.runtimeMinutes != null && epMeta.runtimeMinutes > 0) {
                                    add("${epMeta.runtimeMinutes} min")
                                }
                            }
                            val watched = app.watchStateStore.get("drive:${q.fileId}")?.watched == true ||
                                app.historyStore.getEntry("drive:${q.fileId}")?.finished == true
                            PlayerQueueEntry(
                                id = "drive:${q.fileId}",
                                isDrive = true,
                                driveFileId = q.fileId,
                                title = epTitle,
                                metaLine = metaParts.joinToString(" · "),
                                overview = epMeta?.overview?.trim().orEmpty(),
                                stillUrl = TmdbImages.stillUrl(epMeta?.stillPath)
                                    ?: dl?.backdropPath?.let { TmdbImages.backdropUrl(it) },
                                localThumbPath = dl?.localBackdropPath,
                                durationMs = durationMs,
                                watched = watched,
                                isCurrent = q.fileId == driveId,
                                isDownloaded = q.isDownloaded,
                            )
                        }
                        if (driveQueueEntries.isNotEmpty()) {
                            withContext(Dispatchers.Main) {
                                if (gen == loadGeneration) {
                                    uiState.update {
                                        it.copy(
                                            queueEntries = driveQueueEntries,
                                            queueHeaderTitle = if (isShowQueue) "Episodes" else "Queue",
                                            queueHeaderSubtitle = headerSub,
                                        )
                                    }
                                }
                            }
                        }
                        if (!hasNet && resolved.skippedOfflineCount > 0) {
                            withContext(Dispatchers.Main) {
                                if (gen == loadGeneration) {
                                    showHud("Offline: skipped ${resolved.skippedOfflineCount} undownloaded ep(s)", 2500L)
                                }
                            }
                        }
                    } catch (_: Throwable) {}
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    withContext(Dispatchers.Main) {
                        if (gen == loadGeneration) {
                            hasLoadFailed = true
                            uiState.update { it.copy(errorMessage = "Drive stream failed: ${t.message}", buffering = false) }
                        }
                    }
                }
            }
            return
        }
        playingLocalDriveFile = false
        currentHeaders = null
        val u = currentUri ?: run {
            hasLoadFailed = true
            uiState.update { it.copy(errorMessage = "No file or stream URL provided.", buffering = false) }
            return
        }
        val sidecars = if (u.scheme == "file" || !currentDataPath.isNullOrBlank()) {
            SubtitleMatcher.findSidecarsForPath(currentDataPath ?: u.path)
        } else emptyList()
        loadStartedAtMs = System.currentTimeMillis()
        hasLoadFailed = false
        fileLoadedForCurrentUri = false
        val resumeMs = if (forceStartFromBeginning) 0L else {
            app.historyStore.getResumePositionMs(u.toString(), 0L)
        }
        if (resumeMs > 5_000L) {
            resumedPositionApplied = true
            pendingResumeHudMs = resumeMs
        }
        val res = mpv.loadMedia(u, currentHeaders, sidecars, forceReload = forceReload, startSec = resumeMs / 1000.0)
        if (res.isFailure) {
            hasLoadFailed = true
            uiState.update {
                it.copy(
                    errorMessage = res.exceptionOrNull()?.message ?: "Failed to open stream.",
                    buffering = false,
                )
            }
        } else {
            uiState.update { it.copy(errorMessage = null) }
        }
    }

    /** Downloads same-folder subtitle sidecars to cache (auth header), returns paths. */
    private suspend fun downloadDriveSidecars(graph: DriveGraph, fileId: String): List<String> {
        val file = graph.library.index.value.firstOrNull { it.fileId == fileId } ?: return emptyList()
        val subs = graph.library.sidecarsFor(file).filter {
            it.name.substringAfterLast('.', "").lowercase() in setOf("srt", "ass", "ssa", "vtt", "sub")
        }
        val out = mutableListOf<String>()
        for (sub in subs) {
            var conn: java.net.HttpURLConnection? = null
            try {
                val req = graph.library.streamRequest(sub.fileId) ?: continue
                val dest = java.io.File(cacheDir, "drive-sub-${sub.fileId}-${sub.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
                if (!dest.exists() || dest.length() == 0L) {
                    conn = (java.net.URL(req.url).openConnection() as java.net.HttpURLConnection).apply {
                        req.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                        setRequestProperty("Accept-Encoding", "identity")
                        connectTimeout = 10_000; readTimeout = 15_000
                    }
                    if (conn.responseCode in 200..299) {
                        val tmp = java.io.File(dest.parentFile, "${dest.name}.tmp")
                        conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                        tmp.renameTo(dest)
                    }
                }
                if (dest.exists() && dest.length() > 0) out += dest.absolutePath
            } catch (_: Exception) {
            } finally {
                try { conn?.disconnect() } catch (_: Throwable) {}
            }
        }
        return out
    }

    /** 401/expired stream: refresh once, reload same file at saved position. */
    private fun retryDriveAfter401() {
        val driveId = driveFileId ?: return
        if (driveRetried401) return
        driveRetried401 = true
        val posMs = (mpv.getPositionSec() * 1000).toLong()
        driveResumeOverrideMs = posMs.takeIf { it > 0 }
        savePositionNow()
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = DriveGraph.get(this@PlayerActivity).library.onUnauthorized()
            withContext(Dispatchers.Main) {
                if (ok) {
                    resumedPositionApplied = false
                    sidecarsAttached = false
                    loadCurrentIfReady(forceReload = true)
                } else {
                    hasLoadFailed = true
                    uiState.update { it.copy(buffering = false, errorMessage = "Drive session expired — sign in again from Drive settings.") }
                }
            }
        }
    }

    private fun nextDriveFileId(): String? {
        val cur = driveFileId ?: return null
        return resolvedDriveQueue.nextAfter(cur)?.fileId
            ?: driveQueue.indexOf(cur).takeIf { it >= 0 && it + 1 < driveQueue.size }?.let { driveQueue[it + 1] }
    }

    private fun endHoldBoostIfActive() {
        speedBeforeHold?.let { prev ->
            val restored = mpv.setSpeed(prev)
            speedBeforeHold = null
            uiState.update { it.copy(isHoldBoosting = false, speed = restored) }
        }
    }

    private fun resetPerVideoState() {
        endHoldBoostIfActive()
        if (::scrubExtractor.isInitialized) scrubExtractor.reset()
        loadJob?.cancel()
        loadGeneration++
        resumedPositionApplied = false
        pendingResumeHudMs = 0L
        appliedRememberedChoices = false
        sidecarsAttached = false
        tracksLoadedForCurrentUri = false
        fileLoadedForCurrentUri = false
        hasLoadFailed = false
        cancelledPromptForCurrent = false
        drivePromptStarted = false
        drivePromptDeadlineMs = 0L
        userTouchedThisEpisode = false
        if (::mpv.isInitialized && mpv.isReady) {
            mpv.setAudioDelay(0.0)
            mpv.setSubDelay(0.0)
            mpv.setZoom(1.0)
            mpv.setAbLoopPointA(null)
            mpv.setAbLoopPointB(null)
        }
        uiState.update {
            it.copy(
                positionSec = 0.0,
                durationSec = 0.0,
                cacheSec = 0.0,
                audioDelaySec = 0.0,
                subDelaySec = 0.0,
                zoom = 1.0,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                chapters = emptyList(),
                fileInfo = com.sunkensam.smoothplayer.player.FileMediaInfo(),
                abLoopASec = null,
                abLoopBSec = null,
                skipIntroEndSec = null,
                upNextPromptTitle = null,
                upNextPromptSubtitle = null,
                upNextPromptCountdownSec = null,
                showStillWatching = false,
                errorMessage = null,
                buffering = true,
            )
        }
    }

    private fun switchDriveFile(nextId: String) {
        savePositionNow()
        cancelAutoPlay()
        resetPerVideoState()
        driveFileId = nextId
        driveRetried401 = false
        currentUri = Uri.parse("drive:$nextId")
        val file = DriveGraph.get(this).library.index.value.firstOrNull { it.fileId == nextId }
        val title = file?.name ?: nextId
        app.appScope.launch {
            app.historyStore.recordPlayback("drive:$nextId", title, 0L, file?.durationMs ?: 0L,
                folder = currentDriveGroupKey.ifBlank { currentFolder }, isExternal = true)
        }
        uiState.update {
            it.copy(
                uriString = "drive:$nextId",
                cleanTitle = MediaFormat.cleanTitle(title),
                rawFileName = title,
                queueEntries = it.queueEntries.map { q -> q.copy(isCurrent = q.driveFileId == nextId) },
            )
        }
        loadCurrentIfReady(forceReload = true)
    }

    private fun switchToMediaItem(item: MediaItem) {
        savePositionNow()
        cancelAutoPlay()
        resetPerVideoState()
        driveFileId = null
        loadedDriveFileId = null
        driveQueue = emptyList()
        resolvedDriveQueue = com.sunkensam.smoothplayer.data.drive.ResolvedQueue(emptyList())
        currentDriveGroupKey = ""
        currentHeaders = null
        playingLocalDriveFile = false
        currentUri = item.uri
        currentFolder = item.folder
        currentDataPath = item.dataPath
        isVideo = item.isVideo
        forceStartFromBeginning = false
        uiState.update {
            it.copy(
                queueEntries = it.queueEntries.map { q -> q.copy(isCurrent = !q.isDrive && q.id == item.uriString) },
            )
        }
        app.appScope.launch {
            app.historyStore.recordPlayback(
                uri = item.uriString,
                title = item.title,
                positionMs = 0L,
                durationMs = item.durationMs,
                folder = item.folder,
                isExternal = false,
            )
        }
        uiState.update {
            it.copy(
                uriString = item.uriString,
                cleanTitle = item.cleanTitle,
                rawFileName = item.title,
                isVideo = item.isVideo,
                drawerYear = item.year,
                durationSec = item.durationMs / 1000.0,
                drawerPage = if (it.drawerPage == DrawerPage.UP_NEXT) DrawerPage.MAIN else it.drawerPage,
            )
        }
        loadFolderQueueAndThumb(item.uri)
        loadCurrentIfReady(forceReload = true)
    }

    private fun pollMpvState(forceUiSync: Boolean = false) {
        if (!::mpv.isInitialized || !mpv.isReady || mpv.loadedUri == null) return
        val cur = uiState.value
        val uiNeedsTimeline = forceUiSync || cur.controlsVisible || cur.drawerOpen
        val pos = mpv.getPositionSec()
        val dur = if (cur.durationSec > 0.0 && !uiNeedsTimeline) cur.durationSec else mpv.getDurationSec()
        val cache = if (uiNeedsTimeline) mpv.getCacheTimeSec() else cur.cacheSec
        val paused = mpv.isPaused()
        val buffering = mpv.isBuffering() || (!fileLoadedForCurrentUri && dur <= 0.0 && !hasLoadFailed)

        val shouldKeepOn = !paused && isVideo
        if (lastKeepScreenOn != shouldKeepOn) {
            lastKeepScreenOn = shouldKeepOn
            if (shouldKeepOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        // Apply resume + sidecars + remembered choices once duration is known
        if (dur > 0.0) {
            fileLoadedForCurrentUri = true
            if (!sidecarsAttached) {
                sidecarsAttached = true
                mpv.attachPendingSidecars()
            }
            if (!resumedPositionApplied) {
                resumedPositionApplied = true
                if (!forceStartFromBeginning) {
                    val savedMs = driveResumeOverrideMs
                        ?: app.historyStore.getResumePositionMs(currentUri?.toString().orEmpty(), (dur * 1000).toLong())
                    driveResumeOverrideMs = null
                    if (savedMs > 5_000L) {
                        mpv.seekFast(savedMs / 1000.0)
                        showHud("Resumed at ${MediaFormat.formatDuration(savedMs)}")
                    }
                }
                refreshTracksAndInfo()
                tracksLoadedForCurrentUri = true
            }
            if (!appliedRememberedChoices) {
                appliedRememberedChoices = true
                applyRememberedChoicesIfAny()
            }
        }

        // Sleep timer check
        val sleepRem = sleepDeadlineMs?.let { deadline ->
            val rem = ((deadline - System.currentTimeMillis()) / 1000L).toInt()
            if (rem <= 0) {
                sleepDeadlineMs = null
                mpv.setPaused(true)
                showHud("Sleep timer paused playback")
                null
            } else rem
        }

        // Skip intro detection (chapter named Intro/Opening, or per-season manual marker)
        val chapters = uiState.value.chapters
        val introEnd: Double? = run {
            if (dur <= 0.0) return@run null
            val idx = chapters.indexOfFirst {
                val t = it.title.lowercase()
                t.contains("intro") || t.contains("opening")
            }
            if (idx >= 0) {
                val chStart = chapters[idx].timeSec
                val chEnd = chapters.getOrNull(idx + 1)?.timeSec ?: (chStart + 90.0)
                if (pos >= chStart && pos < chEnd - 1.0) chEnd else null
            } else {
                val marker = currentDriveGroupKey.takeIf(String::isNotBlank)?.let {
                    DriveGraph.get(this).introMarkers.get(it)
                }
                if (marker != null && pos >= marker.startSec && pos < marker.endSec - 1.0) marker.endSec else null
            }
        }

        // Up next card during credits chapter or last 20 seconds (Drive queue)
        val curDrive = driveFileId
        val nextDrive = curDrive?.let { resolvedDriveQueue.nextAfter(it) }
        val inCredits = chapters.indexOfFirst {
            val t = it.title.lowercase()
            t.contains("credit") || t.contains("ending") || t.contains("outro")
        }.let { cIdx -> cIdx >= 0 && pos >= chapters[cIdx].timeSec }
        val inLast20 = dur > 30.0 && pos >= dur - 20.0
        var promptTitle: String? = null
        var promptSub: String? = null
        var promptCd: Int? = null
        if (!(inCredits || inLast20)) {
            drivePromptStarted = false
            drivePromptDeadlineMs = 0L
        } else if (nextDrive != null && !cancelledPromptForCurrent && !paused) {
            promptTitle = nextDrive.title
            promptSub = nextDrive.episodeLabel
            if (app.settingsStore.settings.value.autoPlayNext) {
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                if (!drivePromptStarted) {
                    drivePromptStarted = true
                    drivePromptDeadlineMs = nowElapsed + 10_000L
                }
                promptCd = ((drivePromptDeadlineMs - nowElapsed + 999L) / 1000L).toInt().coerceIn(0, 10)
            }
        }

        val showPos = uiNeedsTimeline && !isSeekingFromBar && cur.swipeSeekPreview == null
        val newPos = if (showPos) pos else cur.positionSec
        val newDur = if (dur > 0.0 && cur.durationSec <= 0.0) dur else if (showPos) dur else cur.durationSec
        val newCache = if (showPos) cache else cur.cacheSec
        val changed = kotlin.math.abs(newPos - cur.positionSec) >= 0.2 ||
            kotlin.math.abs(newDur - cur.durationSec) >= 0.2 ||
            kotlin.math.abs(newCache - cur.cacheSec) >= 0.5 ||
            paused != cur.paused ||
            buffering != cur.buffering ||
            sleepRem != cur.sleepTimerRemainingSec ||
            introEnd != cur.skipIntroEndSec ||
            promptTitle != cur.upNextPromptTitle ||
            promptSub != cur.upNextPromptSubtitle ||
            promptCd != cur.upNextPromptCountdownSec

        if (changed) {
            uiState.update {
                it.copy(
                    positionSec = newPos,
                    durationSec = newDur,
                    cacheSec = newCache,
                    paused = paused,
                    buffering = buffering,
                    sleepTimerRemainingSec = sleepRem,
                    skipIntroEndSec = introEnd,
                    upNextPromptTitle = promptTitle,
                    upNextPromptSubtitle = promptSub,
                    upNextPromptCountdownSec = promptCd,
                )
            }
        }

        val posWhole = pos.toLong()
        val playing = !paused
        val spd = uiState.value.speed
        if (lastSessionPlaying != playing ||
            kotlin.math.abs(lastSessionSpeed - spd) > 0.01 ||
            kotlin.math.abs(posWhole - lastSessionPosSec) >= 2L
        ) {
            lastSessionPlaying = playing
            lastSessionSpeed = spd
            lastSessionPosSec = posWhole
            audioHelper.updatePlaybackState(playing, (pos * 1000).toLong(), spd)
        }
        if (dur > 0.0 && !tracksLoadedForCurrentUri) {
            tracksLoadedForCurrentUri = true
            refreshTracksAndInfo()
        }
    }

    private fun refreshTracksAndInfo() {
        if (!::mpv.isInitialized || !mpv.isReady) return
        ioExec.execute {
            if (isFinishing || isDestroyed || !mpv.isReady) return@execute
            val audio = mpv.getTracks("audio")
            val subs = mpv.getTracks("sub")
            val chapters = mpv.getChapters()
            val info = mpv.getFileInfo()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                uiState.update {
                    it.copy(
                        audioTracks = audio,
                        subtitleTracks = subs,
                        chapters = chapters,
                        fileInfo = info,
                    )
                }
            }
        }
    }

    private fun applyRememberedChoicesIfAny() {
        val uriStr = currentUri?.toString().orEmpty()
        val folderKey = currentDriveGroupKey.ifBlank { currentFolder }
        val choice = app.historyStore.getRememberedChoice(uriStr, folderKey)
        choice.speed?.let { spd ->
            val actual = mpv.setSpeed(spd)
            uiState.update { it.copy(speed = actual) }
        }
        choice.audioTrackId?.let { aid ->
            val available = mpv.getTracks("audio")
            if (available.any { it.id == aid }) {
                mpv.selectAudioTrack(aid)
            }
        }
        if (choice.subDisabled) {
            mpv.selectSubtitleTrack(null)
        } else {
            choice.subTrackId?.let { sid ->
                val available = mpv.getTracks("sub")
                if (available.any { it.id == sid }) {
                    mpv.selectSubtitleTrack(sid)
                }
            }
        }
        refreshTracksAndInfo()
    }

    private fun persistChoice(speed: Double? = null, audioTrackId: Int? = null, subTrackId: Int? = null, subDisabled: Boolean? = null) {
        val uriStr = currentUri?.toString().orEmpty()
        val folderKey = currentDriveGroupKey.ifBlank { currentFolder }
        val scope = uiState.value.rememberScope
        if (scope == RememberScope.OFF) return
        app.appScope.launch {
            when (scope) {
                RememberScope.OFF -> Unit
                RememberScope.VIDEO -> app.historyStore.saveChoiceForVideo(uriStr, speed, audioTrackId, subTrackId, subDisabled)
                RememberScope.FOLDER -> {
                    app.historyStore.saveChoiceForVideo(uriStr, speed, audioTrackId, subTrackId, subDisabled)
                    if (folderKey.isNotBlank()) {
                        app.historyStore.saveChoiceForFolder(folderKey, speed, audioTrackId, subTrackId, subDisabled)
                    }
                }
            }
        }
    }

    // ---------- SurfaceHolder.Callback (B2: separate attach from load!) ----------
    override fun surfaceCreated(holder: SurfaceHolder) {
        if (!::mpv.isInitialized || !mpv.isReady) return
        val sv = surfaceView
        mpv.attachSurface(holder.surface, sv?.width ?: 0, sv?.height ?: 0)
        // B2: Only load if this URI hasn't already been loaded!
        if (mpv.loadedUri != currentUri?.toString()) {
            loadCurrentIfReady(forceReload = false)
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (!::mpv.isInitialized || !mpv.isReady) return
        mpv.updateSurfaceSize(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        savePositionNow()
        if (::mpv.isInitialized && mpv.isReady) {
            mpv.detachSurface()
        }
    }

    // ---------- MpvListener ----------
    override fun onMpvPropertyBoolean(name: String, value: Boolean) {
        runOnUiThread {
            when (name) {
                "pause" -> uiState.update { it.copy(paused = value) }
                "paused-for-cache" -> uiState.update { it.copy(buffering = value) }
            }
        }
    }

    override fun onMpvPropertyDouble(name: String, value: Double) {
        if (name == "speed") {
            runOnUiThread {
                uiState.update { it.copy(speed = value) }
            }
        }
    }

    override fun onMpvFileLoaded() {
        runOnUiThread {
            fileLoadedForCurrentUri = true
            hasLoadFailed = false
            driveRetried401 = false
            tracksLoadedForCurrentUri = false
            if (pendingResumeHudMs > 5_000L) {
                val ms = pendingResumeHudMs
                pendingResumeHudMs = 0L
                showHud("Resumed at ${MediaFormat.formatDuration(ms)}")
            }
            uiState.update { it.copy(buffering = false, errorMessage = null) }
            pollMpvState(forceUiSync = true)
        }
    }

    override fun onMpvEndFile(eofReached: Boolean) {
        runOnUiThread {
            if (eofReached) {
                if (uiState.value.sleepAtEndOfVideo) {
                    uiState.update { it.copy(sleepAtEndOfVideo = false, controlsVisible = true) }
                    showHud("Stopped — sleep timer")
                    return@runOnUiThread
                }
                val driveCur = driveFileId
                val driveNext = nextDriveFileId()
                if (driveCur != null) {
                    triggerSmartDownloadsAfterWatched(driveCur)
                }
                if (driveNext != null && !cancelledPromptForCurrent && app.settingsStore.settings.value.autoPlayNext) {
                    if (!userTouchedThisEpisode) consecutiveAutoPlays++ else consecutiveAutoPlays = 0
                    userTouchedThisEpisode = false
                    if (consecutiveAutoPlays >= 3) {
                        uiState.update { it.copy(showStillWatching = true, controlsVisible = true) }
                    } else {
                        switchDriveFile(driveNext)
                    }
                    return@runOnUiThread
                }
                val next = findNextInQueue()
                if (next != null && app.settingsStore.settings.value.autoPlayNext) {
                    autoPlayTarget = next
                    autoPlaySecondsLeft = 5
                    handler.removeCallbacks(autoPlayTickRunnable)
                    handler.post(autoPlayTickRunnable)
                } else {
                    showHud("Playback finished")
                    uiState.update { it.copy(controlsVisible = true) }
                }
            } else if (driveFileId != null && !playingLocalDriveFile && !driveRetried401) {
                retryDriveAfter401()
            } else if (!fileLoadedForCurrentUri && uiState.value.durationSec <= 0.0) {
                hasLoadFailed = true
                uiState.update {
                    it.copy(
                        buffering = false,
                        errorMessage = "The file could not be opened or the link may have expired.",
                    )
                }
            }
        }
    }

    private fun findNextInQueue(): MediaItem? {
        val list = uiState.value.upNextItems
        val cur = uiState.value.uriString
        val idx = list.indexOfFirst { it.uriString == cur }
        return if (idx >= 0 && idx + 1 < list.size) list[idx + 1] else null
    }

    private fun playNextInFolderIfAny() {
        val driveNext = nextDriveFileId()
        if (driveNext != null) {
            userTouchedThisEpisode = true
            switchDriveFile(driveNext)
            return
        }
        findNextInQueue()?.let { switchToMediaItem(it) }
    }

    private fun playPreviousInFolderIfAny() {
        val drivePrev = driveFileId?.let { cur ->
            resolvedDriveQueue.previousBefore(cur)?.fileId
                ?: driveQueue.indexOf(cur).takeIf { it > 0 }?.let { driveQueue[it - 1] }
        }
        if (drivePrev != null) {
            userTouchedThisEpisode = true
            switchDriveFile(drivePrev)
            return
        }
        val list = uiState.value.upNextItems
        val cur = uiState.value.uriString
        val idx = list.indexOfFirst { it.uriString == cur }
        if (idx > 0) switchToMediaItem(list[idx - 1])
    }

    private fun cancelAutoPlay() {
        autoPlayTarget = null
        handler.removeCallbacks(autoPlayTickRunnable)
        uiState.update { it.copy(autoPlayNextItem = null, autoPlayCountdownSec = null) }
    }

    private fun showHud(message: String, durationMs: Long = 1000L) {
        // P9: Cancel previous timer so messages never flicker
        handler.removeCallbacks(hudClearRunnable)
        uiState.update { it.copy(hudMessage = message) }
        handler.postDelayed(hudClearRunnable, durationMs)
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideRunnable)
        if (uiState.value.controlsVisible && !uiState.value.locked && !uiState.value.drawerOpen) {
            handler.postDelayed(hideRunnable, 3500)
        }
    }

    private fun seekBy(deltaSec: Double) {
        userTouchedThisEpisode = true
        mpv.seekRelative(deltaSec)
        val sign = if (deltaSec >= 0) "+" else ""
        showHud("$sign${deltaSec.toInt()}s")
        scheduleHide()
    }

    private fun savePositionNow() {
        if (!::mpv.isInitialized || !mpv.isReady) return
        val u = currentUri?.toString() ?: return
        val posMs = (mpv.getPositionSec() * 1000).toLong()
        val durMs = (mpv.getDurationSec() * 1000).toLong()
        if (posMs > 0L || durMs > 0L) {
            app.appScope.launch {
                app.historyStore.savePosition(u, posMs, durMs)
            }
        }
    }

    private fun enterPipNow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val w = uiState.value.fileInfo.width.takeIf { it > 0 } ?: 16
                val h = uiState.value.fileInfo.height.takeIf { it > 0 } ?: 9
                val clampedRatio = Rational(w, h).let {
                    val f = it.toFloat()
                    when {
                        f > 2.39f -> Rational(239, 100)
                        f < 0.42f -> Rational(42, 100)
                        else -> it
                    }
                }
                uiState.update { it.copy(drawerOpen = false, controlsVisible = false) }
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(clampedRatio).build())
            } catch (_: Exception) {
                toast("PiP unavailable on this device")
            }
        }
    }

    private fun toggleOrientation() {
        requestedOrientation =
            if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // B8 / Item 7: Back returns one drawer page, then closes drawer, else finishes (or warns when locked)
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val s = uiState.value
        when {
            s.locked -> showHud("Unlock first")
            s.drawerOpen && s.drawerPage != DrawerPage.MAIN -> {
                val parent = if (s.drawerPage == DrawerPage.SUBTITLE_STYLE) DrawerPage.SUBTITLES else DrawerPage.MAIN
                uiState.update { it.copy(drawerPage = parent) }
            }
            s.drawerOpen -> {
                uiState.update { it.copy(drawerOpen = false) }
                scheduleHide()
            }
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private val screenCallbacks = object : PlayerScreenCallbacks {
        override fun onSurfaceViewReady(surfaceView: SurfaceView) {
            this@PlayerActivity.surfaceView = surfaceView
            surfaceView.holder.addCallback(this@PlayerActivity)
            surfaceView.post {
                try {
                    if (surfaceView.holder.surface?.isValid == true) {
                        mpv.attachSurface(surfaceView.holder.surface, surfaceView.width, surfaceView.height)
                        if (mpv.loadedUri != currentUri?.toString()) {
                            loadCurrentIfReady(forceReload = false)
                        }
                    }
                } catch (t: Throwable) {
                    CrashStore.record(this@PlayerActivity, "onSurfaceViewReady", t)
                }
            }
        }

        override fun onBack() = finish()

        override fun onToggleControls() {
            userTouchedThisEpisode = true
            val next = !uiState.value.controlsVisible
            uiState.update { it.copy(controlsVisible = next) }
            if (next) {
                pollMpvState(forceUiSync = true)
                scheduleHide()
            } else {
                handler.removeCallbacks(hideRunnable)
            }
        }

        override fun onTogglePause() {
            userTouchedThisEpisode = true
            val paused = mpv.togglePause()
            uiState.update { it.copy(paused = paused) }
            scheduleHide()
        }

        override fun onSeekBy(deltaSec: Double) = seekBy(deltaSec)

        private fun chapterAt(sec: Double): String? {
            val chs = uiState.value.chapters
            if (chs.isEmpty()) return null
            return chs.lastOrNull { sec >= it.timeSec }?.title?.takeIf { it.isNotBlank() }
        }

        private fun updateScrubPreview(targetSec: Double, deltaSec: Double, fromBar: Boolean, fraction: Float) {
            val chapter = chapterAt(targetSec)
            uiState.update { cur ->
                cur.copy(
                    positionSec = if (fromBar) targetSec else cur.positionSec,
                    swipeSeekPreview = SwipeSeekPreview(
                        targetSec = targetSec,
                        deltaSec = deltaSec,
                        frame = cur.swipeSeekPreview?.frame,
                        fromBar = fromBar,
                        fraction = fraction.coerceIn(0f, 1f),
                        chapterTitle = chapter,
                    ),
                )
            }
            if (isVideo && ::scrubExtractor.isInitialized) {
                scrubExtractor.requestFrame(currentUri, currentDataPath, targetSec) { bmp ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        uiState.update { cur ->
                            val prev = cur.swipeSeekPreview ?: return@update cur
                            cur.copy(swipeSeekPreview = prev.copy(frame = bmp))
                        }
                    }
                }
            }
        }

        override fun onSeekBarChange(fraction: Float) {
            userTouchedThisEpisode = true
            if (!isSeekingFromBar) {
                isSeekingFromBar = true
                seekBarStartSec = uiState.value.positionSec
            }
            handler.removeCallbacks(hideRunnable)
            val dur = uiState.value.durationSec
            if (dur > 0.0) {
                val target = (dur * fraction).coerceIn(0.0, dur)
                updateScrubPreview(target, target - seekBarStartSec, fromBar = true, fraction = fraction)
            }
        }

        override fun onSeekBarFinished() {
            isSeekingFromBar = false
            val target = uiState.value.positionSec
            uiState.update { it.copy(swipeSeekPreview = null) }
            if (uiState.value.durationSec > 0.0) {
                mpv.seekExact(target)
            }
            scheduleHide()
        }

        override fun onSwipeSeekStart(): Double = mpv.getPositionSec()

        override fun onSwipeSeekUpdate(targetSec: Double, deltaSec: Double) {
            userTouchedThisEpisode = true
            handler.removeCallbacks(hideRunnable)
            val dur = uiState.value.durationSec
            val frac = if (dur > 0.0) (targetSec / dur).toFloat().coerceIn(0f, 1f) else 0f
            updateScrubPreview(targetSec, deltaSec, fromBar = false, fraction = frac)
        }

        override fun onSwipeSeekPreviewCommit(targetSec: Double) {
            mpv.seekPreview(targetSec)
        }

        override fun onSwipeSeekEnd(targetSec: Double) {
            mpv.seekExact(targetSec)
            uiState.update { it.copy(swipeSeekPreview = null, positionSec = targetSec) }
            scheduleHide()
        }

        override fun onDoubleTapSeek(isForward: Boolean) {
            userTouchedThisEpisode = true
            val skip = uiState.value.skipSeconds
            if (lastDoubleTapForward == isForward) {
                doubleTapAccum += skip
            } else {
                lastDoubleTapForward = isForward
                doubleTapAccum = skip
            }
            doubleTapSeq++
            mpv.seekRelative(if (isForward) skip.toDouble() else -skip.toDouble())
            handler.removeCallbacks(doubleTapClearRunnable)
            uiState.update {
                it.copy(doubleTapFeedback = DoubleTapFeedback(isForward, doubleTapAccum, doubleTapSeq))
            }
            handler.postDelayed(doubleTapClearRunnable, 750)
        }

        override fun onHoldBoostStart() {
            userTouchedThisEpisode = true
            if (speedBeforeHold == null) {
                speedBeforeHold = uiState.value.speed
                val boost = uiState.value.holdSpeed
                mpv.setSpeed(boost)
                uiState.update { it.copy(isHoldBoosting = true, speed = boost) }
            }
        }

        override fun onHoldBoostEnd() {
            endHoldBoostIfActive()
        }

        override fun onGetBrightness(): Float {
            val b = window.attributes.screenBrightness
            return if (b < 0f) 0.5f else b
        }

        override fun onAdjustBrightness(deltaFraction: Float, startFraction: Float): Float {
            val b = (startFraction + deltaFraction).coerceIn(0.01f, 1f)
            window.attributes = window.attributes.apply { screenBrightness = b }
            showHud("Brightness ${(b * 100).roundToInt()}%")
            return b
        }

        override fun onGetVolume(): Int = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        override fun onAdjustVolume(deltaFraction: Float, startVolume: Int): Int {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val vol = (startVolume + deltaFraction * max).roundToInt().coerceIn(0, max)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
            showHud("Volume ${(vol * 100 / max)}%")
            return vol
        }

        override fun onScaleZoom(factor: Float) {
            val next = (uiState.value.zoom * factor).coerceIn(0.5, 4.0)
            mpv.setZoom(next)
            uiState.update { it.copy(zoom = next) }
            showHud(String.format("Zoom %.2fx", next))
        }

        override fun onSetSpeed(speed: Double) {
            userTouchedThisEpisode = true
            speedBeforeHold = null
            val rounded = (speed.coerceIn(0.25, 4.0) * 100.0).roundToInt() / 100.0
            if (kotlin.math.abs(rounded - uiState.value.speed) < 0.001 && !uiState.value.isHoldBoosting) return
            val actual = mpv.setSpeed(rounded)
            uiState.update { it.copy(speed = actual, isHoldBoosting = false) }
            persistChoice(speed = actual)
            showHud(MediaFormat.formatSpeed(actual))
            scheduleHide()
        }

        override fun onToggleLock() {
            endHoldBoostIfActive()
            val next = !uiState.value.locked
            uiState.update {
                it.copy(
                    locked = next,
                    controlsVisible = !next,
                    drawerOpen = false,
                )
            }
            showHud(if (next) "Controls locked" else "Controls unlocked")
            if (!next) scheduleHide()
        }

        override fun onEnterPip() {
            endHoldBoostIfActive()
            enterPipNow()
        }
        override fun onToggleOrientation() = toggleOrientation()

        override fun onCycleAspect() {
            val modes = AspectMode.entries
            val next = modes[(uiState.value.aspectMode.ordinal + 1) % modes.size]
            mpv.setAspectMode(next)
            uiState.update { it.copy(aspectMode = next) }
            showHud("Aspect: ${next.label}")
            scheduleHide()
        }

        override fun onOpenDrawerPage(page: DrawerPage) {
            userTouchedThisEpisode = true
            endHoldBoostIfActive()
            refreshTracksAndInfo()
            handler.removeCallbacks(hideRunnable)
            uiState.update { it.copy(drawerOpen = true, drawerPage = page) }
        }

        override fun onPlayNextNow() {
            userTouchedThisEpisode = true
            val driveNext = nextDriveFileId()
            if (driveFileId != null && driveNext != null) {
                drivePromptStarted = false
                drivePromptDeadlineMs = 0L
                cancelledPromptForCurrent = false
                consecutiveAutoPlays = 0
                switchDriveFile(driveNext)
                return
            }
            val target = autoPlayTarget ?: return
            cancelAutoPlay()
            switchToMediaItem(target)
        }

        override fun onCancelAutoPlay() {
            userTouchedThisEpisode = true
            if (driveFileId != null) {
                cancelledPromptForCurrent = true
                drivePromptStarted = false
                drivePromptDeadlineMs = 0L
                uiState.update {
                    it.copy(
                        upNextPromptTitle = null,
                        upNextPromptSubtitle = null,
                        upNextPromptCountdownSec = null,
                    )
                }
            }
            cancelAutoPlay()
        }

        override fun onSkipIntro() {
            val end = uiState.value.skipIntroEndSec ?: return
            userTouchedThisEpisode = true
            mpv.seekExact(end)
            uiState.update { it.copy(skipIntroEndSec = null, positionSec = end) }
            showHud("Skipped intro")
        }

        override fun onContinueWatching() {
            consecutiveAutoPlays = 0
            userTouchedThisEpisode = true
            uiState.update { it.copy(showStillWatching = false) }
            val driveNext = nextDriveFileId()
            if (driveFileId != null && driveNext != null && mpv.isEofReached()) {
                switchDriveFile(driveNext)
            } else {
                mpv.setPaused(false)
                uiState.update { it.copy(paused = false) }
            }
        }

        override fun onStopWatching() {
            uiState.update { it.copy(showStillWatching = false) }
            finish()
        }

        override fun onPrevInQueue() = playPreviousInFolderIfAny()

        override fun onNextInQueue() = playNextInFolderIfAny()

        override fun onDismissError() = uiState.update { it.copy(errorMessage = null) }
    }

    private val drawerActions = object : PlayerDrawerActions {
        override fun onClose() {
            uiState.update { it.copy(drawerOpen = false) }
            scheduleHide()
        }

        override fun onBack() {
            val cur = uiState.value.drawerPage
            val parent = when (cur) {
                DrawerPage.MAIN -> {
                    onClose()
                    return
                }
                DrawerPage.SUBTITLE_STYLE -> DrawerPage.SUBTITLES
                else -> DrawerPage.MAIN
            }
            uiState.update { it.copy(drawerPage = parent) }
        }

        override fun onNavigate(page: DrawerPage) {
            refreshTracksAndInfo()
            uiState.update { it.copy(drawerPage = page) }
        }

        override fun onSetSpeed(speed: Double) {
            val actual = mpv.setSpeed(speed)
            uiState.update { it.copy(speed = actual) }
            persistChoice(speed = actual)
            // Item 8: keeps drawer open!
        }

        override fun onSetHoldSpeed(speed: Double) {
            app.settingsStore.setHoldSpeed(speed)
            uiState.update { it.copy(holdSpeed = speed) }
        }

        override fun onSelectAudioTrack(id: Int) {
            mpv.selectAudioTrack(id)
            refreshTracksAndInfo()
            persistChoice(audioTrackId = id)
        }

        override fun onSetAudioDelay(sec: Double) {
            val clamped = (sec.coerceIn(-5.0, 5.0) * 100.0).roundToInt() / 100.0
            mpv.setAudioDelay(clamped)
            uiState.update { it.copy(audioDelaySec = clamped) }
        }

        override fun onSetVolumeBoost(pct: Int) {
            val clamped = pct.coerceIn(0, 200)
            mpv.setVolumeBoost(clamped)
            uiState.update { it.copy(volumeBoostPct = clamped) }
        }

        override fun onSelectSubtitleTrack(id: Int?) {
            mpv.selectSubtitleTrack(id)
            refreshTracksAndInfo()
            if (id == null) {
                persistChoice(subDisabled = true)
            } else {
                persistChoice(subTrackId = id, subDisabled = false)
            }
        }

        override fun onSetSubDelay(sec: Double) {
            val clamped = (sec.coerceIn(-5.0, 5.0) * 100.0).roundToInt() / 100.0
            mpv.setSubDelay(clamped)
            uiState.update { it.copy(subDelaySec = clamped) }
        }

        override fun onLoadSubtitleFile() {
            subtitlePickerLauncher.launch(arrayOf("*/*"))
        }

        override fun onSetSubFontSize(size: Int) {
            app.settingsStore.setSubFontSize(size)
            val s = uiState.value.copy(subFontSize = size)
            mpv.applySubtitleStyle(s.subFontSize, s.subPos, s.subColor, s.subAssOverride.mpvValue)
            uiState.update { it.copy(subFontSize = size) }
        }

        override fun onSetSubPos(pos: Int) {
            app.settingsStore.setSubPos(pos)
            val s = uiState.value.copy(subPos = pos)
            mpv.applySubtitleStyle(s.subFontSize, s.subPos, s.subColor, s.subAssOverride.mpvValue)
            uiState.update { it.copy(subPos = pos) }
        }

        override fun onSetSubColor(hex: String) {
            app.settingsStore.setSubColor(hex)
            val s = uiState.value.copy(subColor = hex)
            mpv.applySubtitleStyle(s.subFontSize, s.subPos, s.subColor, s.subAssOverride.mpvValue)
            uiState.update { it.copy(subColor = hex) }
        }

        override fun onSetSubAssOverride(mode: SubAssOverrideMode) {
            app.settingsStore.setSubAssOverride(mode)
            val s = uiState.value.copy(subAssOverride = mode)
            mpv.applySubtitleStyle(s.subFontSize, s.subPos, s.subColor, mode.mpvValue)
            uiState.update { it.copy(subAssOverride = mode) }
        }

        override fun onResetSubStyle() {
            app.settingsStore.resetSubtitleStyle()
            val def = app.settingsStore.settings.value
            mpv.applySubtitleStyle(def.subFontSize, def.subPos, def.subColor, def.subAssOverride.mpvValue)
            uiState.update {
                it.copy(
                    subFontSize = def.subFontSize,
                    subPos = def.subPos,
                    subColor = def.subColor,
                    subAssOverride = def.subAssOverride,
                )
            }
        }

        override fun onSetRememberScope(scope: RememberScope) {
            app.settingsStore.setRememberScope(scope)
            uiState.update { it.copy(rememberScope = scope) }
        }

        override fun onSelectAspect(mode: AspectMode) {
            mpv.setAspectMode(mode)
            uiState.update { it.copy(aspectMode = mode) }
            // Item 8: keeps drawer open!
        }

        override fun onRotateScreen() = toggleOrientation()
        override fun onEnterPip() = enterPipNow()

        override fun onToggleLock(locked: Boolean) {
            uiState.update {
                it.copy(locked = locked, drawerOpen = false, controlsVisible = !locked)
            }
            showHud(if (locked) "Controls locked" else "Controls unlocked")
        }

        override fun onSetSleepTimer(minutes: Int?, endOfVideo: Boolean) {
            sleepDeadlineMs = minutes?.let { System.currentTimeMillis() + it * 60_000L }
            uiState.update {
                it.copy(
                    sleepAtEndOfVideo = endOfVideo,
                    sleepTimerRemainingSec = minutes?.let { m -> m * 60 },
                )
            }
            showHud(
                when {
                    endOfVideo -> "Sleep at end of video"
                    minutes != null -> "Sleep in ${minutes}m"
                    else -> "Sleep timer off"
                },
            )
        }

        override fun onPlayQueueItem(item: MediaItem) = switchToMediaItem(item)

        override fun onPlayQueueEntry(entry: PlayerQueueEntry) {
            if (entry.isCurrent) return
            userTouchedThisEpisode = true
            if (entry.isDrive && !entry.driveFileId.isNullOrBlank()) {
                switchDriveFile(entry.driveFileId)
            } else {
                entry.mediaItem?.let { switchToMediaItem(it) }
            }
        }

        override fun onToggleQueueEntryWatched(entry: PlayerQueueEntry) {
            val nextWatched = !entry.watched
            app.watchStateStore.markWatched(entry.id, nextWatched, entry.durationMs)
            uiState.update { s ->
                s.copy(
                    queueEntries = s.queueEntries.map { q ->
                        if (q.id == entry.id) q.copy(watched = nextWatched) else q
                    },
                )
            }
        }

        override fun onJumpToChapter(timeSec: Double) {
            mpv.seekExact(timeSec)
            uiState.update { it.copy(positionSec = timeSec) }
        }

        override fun onCycleAbLoop() {
            val s = uiState.value
            val pos = mpv.getPositionSec()
            when {
                s.abLoopASec == null -> {
                    mpv.setAbLoopPointA(pos)
                    uiState.update { it.copy(abLoopASec = pos, abLoopBSec = null) }
                    showHud("Loop A: ${MediaFormat.formatSeconds(pos)}")
                }
                s.abLoopBSec == null -> {
                    mpv.setAbLoopPointB(pos)
                    uiState.update { it.copy(abLoopBSec = pos) }
                    showHud("Loop B: ${MediaFormat.formatSeconds(pos)}")
                }
                else -> {
                    mpv.setAbLoopPointA(null)
                    mpv.setAbLoopPointB(null)
                    uiState.update { it.copy(abLoopASec = null, abLoopBSec = null) }
                    showHud("A-B loop cleared")
                }
            }
        }

        override fun onFrameStep(forward: Boolean) {
            mpv.frameStep(forward)
            uiState.update { it.copy(paused = true) }
        }

        override fun onTakeScreenshot() {
            val file = mpv.takeScreenshot()
            if (file != null) {
                lifecycleScope.launch(Dispatchers.IO) {
                    var ready = false
                    var lastSize = -1L
                    repeat(20) {
                        if (file.exists() && file.length() > 0L) {
                            val sz = file.length()
                            if (sz == lastSize) {
                                ready = true
                                return@repeat
                            }
                            lastSize = sz
                        }
                        kotlinx.coroutines.delay(100L)
                    }
                    withContext(Dispatchers.Main) {
                        if (!ready && !(file.exists() && file.length() > 0L)) {
                            toast("Screenshot failed")
                            return@withContext
                        }
                        showHud("Screenshot saved")
                        try {
                            val uri = FileProvider.getUriForFile(this@PlayerActivity, "${packageName}.fileprovider", file)
                            startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    },
                                    "Share screenshot",
                                ),
                            )
                        } catch (_: Exception) {}
                    }
                }
            } else {
                toast("Screenshot failed")
            }
        }

        override fun onFooterSeek(fraction: Float) {
            userTouchedThisEpisode = true
            isSeekingFromBar = true
            val dur = uiState.value.durationSec
            if (dur > 0.0) uiState.update { it.copy(positionSec = dur * fraction) }
        }

        override fun onFooterSeekFinished() {
            isSeekingFromBar = false
            if (uiState.value.durationSec > 0.0) {
                mpv.seekExact(uiState.value.positionSec)
            }
        }

        override suspend fun loadThumb(item: MediaItem): Bitmap? = app.thumbnailCache.getCardThumb(item)
    }

    override fun onPause() {
        super.onPause()
        try {
            endHoldBoostIfActive()
            savePositionNow()
            if (::mpv.isInitialized && mpv.isReady) {
                val keepAudioAlive = !isVideo && app.settingsStore.settings.value.backgroundAudio && !mpv.isPaused()
                if (keepAudioAlive) {
                    PlaybackService.update(this, uiState.value.cleanTitle, "Audio playing", true)
                } else if (!isInPictureInPictureMode) {
                    handler.removeCallbacks(pollRunnable)
                    mpv.setPaused(true)
                    if (::audioHelper.isInitialized) audioHelper.abandonAudioFocus()
                    uiState.update { it.copy(paused = true) }
                }
            }
        } catch (_: Throwable) {}
    }

    override fun onResume() {
        super.onResume()
        PlaybackService.stop(this)
        hideSystemUi()
        if (::audioHelper.isInitialized) audioHelper.requestAudioFocus()
        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
    }

    private fun triggerSmartDownloadsAfterWatched(watchedFileId: String) {
        val groupKey = currentDriveGroupKey
        if (groupKey.isBlank()) return
        val graph = DriveGraph.get(this)
        if (!graph.smartDownloads.isEnabled(groupKey)) return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val filesById = graph.library.index.value.associateBy { it.fileId }
                val existingIds = graph.downloads.downloads.value.map { it.fileId }.toSet()
                val nextId = resolvedDriveQueue.fileIds
                    .dropWhile { it != watchedFileId }
                    .drop(1)
                    .firstOrNull { it !in existingIds && !app.watchStateStore.isWatched(it) }
                var queuedNext = false
                if (nextId != null) {
                    val file = filesById[nextId]
                    val free = graph.downloads.availableStorageBytes
                    if (file != null && com.sunkensam.smoothplayer.data.drive.SmartDownloadPlanner
                            .canFitDownload(file.sizeBytes, free)
                    ) {
                        val wifiOnly = graph.settingsStore.settings.value.downloadsWifiOnly
                        graph.smartDownloads.markManaged(nextId)
                        graph.downloads.enqueue(file, wifiOnly)
                        queuedNext = true
                    }
                }
                if (com.sunkensam.smoothplayer.data.drive.SmartDownloadPlanner.shouldAutoDelete(
                        fileId = watchedFileId,
                        smartManagedIds = graph.smartDownloads.managedFiles.value,
                        keepIds = graph.smartDownloads.keepFiles.value,
                        nextQueuedSuccessfully = queuedNext,
                    )
                ) {
                    graph.smartDownloads.unmarkManaged(watchedFileId)
                    graph.downloads.delete(watchedFileId)
                }
            } catch (_: Throwable) {}
        }
    }

    override fun onDestroy() {
        try {
            savePositionNow()
            if (driveFileId != null && app.settingsStore.settings.value.driveSyncEnabled) {
                val sync = DriveGraph.get(this).watchSync
                app.appScope.launch { sync.syncNow() }
            }
        } catch (_: Throwable) {}
        if (noisyReceiverRegistered) {
            try { unregisterReceiver(noisyReceiver) } catch (_: Throwable) {}
            noisyReceiverRegistered = false
        }
        loadJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        PlaybackService.stop(this)
        try {
            if (::audioHelper.isInitialized) audioHelper.release()
        } catch (_: Throwable) {}
        try {
            if (::mpv.isInitialized) mpv.destroy()
        } catch (_: Throwable) {}
        if (::scrubExtractor.isInitialized) scrubExtractor.shutdown()
        ioExec.shutdownNow()
        super.onDestroy()
    }
}
