package com.sunkensam.smoothplayer

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.sunkensam.smoothplayer.data.CrashStore
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.drive.DownloadGroupMeta
import com.sunkensam.smoothplayer.data.drive.DownloadService
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import com.sunkensam.smoothplayer.data.drive.DriveParser
import com.sunkensam.smoothplayer.data.drive.downloadMetaByFileId
import com.sunkensam.smoothplayer.ui.components.NotificationCenterBottomSheet
import com.sunkensam.smoothplayer.ui.drive.DownloadsScreen
import com.sunkensam.smoothplayer.ui.drive.DriveHostScreen
import com.sunkensam.smoothplayer.ui.home.AppRoute
import com.sunkensam.smoothplayer.ui.home.HomeScreen
import com.sunkensam.smoothplayer.ui.home.HomeViewModel
import com.sunkensam.smoothplayer.ui.home.UnifiedSearchScreen
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.SmoothPlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()
    private var crashReportDialog by mutableStateOf<String?>(null)
    private var pendingDeleteItems: List<MediaItem> = emptyList()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val granted = hasMediaPermission()
        viewModel.setHasPermission(granted)
        if (granted) {
            viewModel.registerMediaObserver()
        } else {
            Toast.makeText(this, "Media permission denied — use Settings → Open file", Toast.LENGTH_SHORT).show()
        }
    }

    private val openFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        launchPlayer(uri, uri.lastPathSegment ?: "Video", folder = "", fromStart = false, isVideo = true)
    }

    private val deletePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val items = pendingDeleteItems
        pendingDeleteItems = emptyList()
        if (result.resultCode == Activity.RESULT_OK && items.isNotEmpty()) {
            viewModel.removeFromHistoryBatch(items.map { it.uriString })
            viewModel.rescan()
            val msg = if (items.size == 1) "Deleted ${items.first().cleanTitle}" else "Deleted ${items.size} items"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.sunkensam.smoothplayer.ui.theme.DisplayRefreshRate.apply90Hz(this)

        crashReportDialog = CrashStore.consumePendingReport(this)
        handleIncomingIntent(intent)

        val granted = hasMediaPermission()
        viewModel.setHasPermission(granted)
        if (granted) {
            viewModel.registerMediaObserver()
        } else {
            requestMediaPermissions()
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val s = state.settings
            val preset = com.sunkensam.smoothplayer.ui.theme.ThemePreset.fromId(s.themePresetId)
            val accentPreset = com.sunkensam.smoothplayer.ui.theme.ThemePreset.fromId(s.accentPresetId)
            val glassStyle = com.sunkensam.smoothplayer.ui.theme.GlassStyle.fromId(s.glassStyleId)
            val uiStyle = com.sunkensam.smoothplayer.ui.theme.UiStyle.fromId(s.uiStyleId)
            val matSource = com.sunkensam.smoothplayer.ui.theme.MaterialColorSource.fromId(s.materialColorSourceId)
            val matVariant = com.sunkensam.smoothplayer.ui.theme.MaterialVariant.fromId(s.materialVariantId)
            val matMode = com.sunkensam.smoothplayer.ui.theme.MaterialThemeMode.fromId(s.materialModeId)
            val matContrast = com.sunkensam.smoothplayer.ui.theme.MaterialContrast.fromId(s.materialContrastId)
            SmoothPlayerTheme(
                preset = preset,
                accentPreset = accentPreset,
                glassStyle = glassStyle,
                glassBlurDp = s.glassBlurDp,
                glassTintPercent = s.glassTintPercent,
                glassGlowPercent = s.glassGlowPercent,
                appIconId = s.appIconId,
                uiScalePercent = s.uiScalePercent,
                uiStyle = uiStyle,
                materialColorSource = matSource,
                materialPaletteId = s.materialPaletteId,
                materialSeedThemeId = s.materialSeedThemeId,
                materialCustomHex = s.materialCustomHex,
                materialVariant = matVariant,
                materialMode = matMode,
                materialAmoled = s.materialAmoled,
                materialContrast = matContrast,
            ) {
                com.sunkensam.smoothplayer.ui.theme.AmbientBackground {
                val backStack by viewModel.backStack.collectAsStateWithLifecycle()
                val currentRoute = backStack.lastOrNull() ?: AppRoute.Tab(HomeTab.HOME)
                val saveableHolder = rememberSaveableStateHolder()
                val graph = remember { DriveGraph.get(this@MainActivity) }
                val downloadsList by graph.downloads.downloads.collectAsStateWithLifecycle()
                val driveIndex by graph.library.index.collectAsStateWithLifecycle()
                val driveScanState by graph.library.scanState.collectAsStateWithLifecycle()
                val driveScanning = driveScanState.phase ==
                    com.sunkensam.smoothplayer.data.drive.DriveScanPhase.SCANNING
                val bellBadge = state.hasNewFiles || driveScanning ||
                    driveScanState.phase ==
                    com.sunkensam.smoothplayer.data.drive.DriveScanPhase.ERROR
                val driveSettings by graph.settingsStore.settings.collectAsStateWithLifecycle()
                val app = remember { application as SmoothPlayerApp }
                val watchStates by app.watchStateStore.states.collectAsStateWithLifecycle()
                val keepFiles by graph.smartDownloads.keepFiles.collectAsStateWithLifecycle()

                var showDriveBellSheet by remember { mutableStateOf(false) }
                var unifiedSearchQuery by remember { mutableStateOf("") }

                // Opt-in Drive watched sync on app launch
                LaunchedEffect(state.settings.driveSyncEnabled) {
                    if (state.settings.driveSyncEnabled) {
                        graph.watchSync.syncNow()
                    }
                }

                val activeItems = remember(downloadsList) {
                    downloadsList.filter { it.isActive }
                }
                val activeDownloadCount = activeItems.size
                // Quantised to whole percent so progress ticks don't
                // recompose the whole tree for sub-percent changes.
                val downloadProgress = remember(activeItems) {
                    val total = activeItems.sumOf { it.sizeBytes }
                    val done = activeItems.sumOf { it.downloadedBytes }
                    if (total > 0L) {
                        ((done * 100L / total).toFloat() / 100f).coerceIn(0f, 1f)
                    } else 0f
                }

                // YouTube-style download notification needs POST_NOTIFICATIONS
                // on Android 13+; it was declared but never requested, so the
                // notification was invisible. Ask once, when a download
                // first becomes active; denial never blocks downloads.
                var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { }
                LaunchedEffect(activeDownloadCount > 0, driveScanning) {
                    if ((activeDownloadCount > 0 || driveScanning) && !askedNotificationPermission &&
                        Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        askedNotificationPermission = true
                        notificationPermissionLauncher.launch(
                            Manifest.permission.POST_NOTIFICATIONS,
                        )
                    }
                }

                BackHandler(enabled = crashReportDialog != null) {
                    crashReportDialog = null
                }
                BackHandler(enabled = crashReportDialog == null && showDriveBellSheet) {
                    showDriveBellSheet = false
                }
                BackHandler(enabled = crashReportDialog == null && !showDriveBellSheet && state.searchExpanded) {
                    viewModel.toggleSearchExpanded(false)
                }
                BackHandler(enabled = crashReportDialog == null && !showDriveBellSheet && !state.searchExpanded && backStack.size > 1) {
                    viewModel.popRoute()
                }

                val stateKey = when (currentRoute) {
                    AppRoute.Downloads -> "downloads"
                    AppRoute.StorageManager -> "storage_manager"
                    AppRoute.Search -> "search"
                    // One key for every Drive route: changing the key
                    // disposed DriveHostScreen, cancelling scans/matching
                    // and forcing a full rescan on every return.
                    is AppRoute.DriveDetail, AppRoute.DriveSettings, AppRoute.FolderPicker -> "drive"
                    is AppRoute.Tab ->
                        if (currentRoute.tab == HomeTab.DRIVE) "drive" else currentRoute.tab.name
                    is AppRoute.Folder -> "folder:${currentRoute.key}"
                }

                saveableHolder.SaveableStateProvider(stateKey) {
                    when {
                        currentRoute == AppRoute.Search -> {
                            UnifiedSearchScreen(
                                query = unifiedSearchQuery,
                                onQueryChange = { unifiedSearchQuery = it },
                                downloads = downloadsList,
                                driveFiles = driveIndex,
                                localItems = state.videos + state.audios,
                                onBack = { viewModel.popRoute() },
                                onPlayDriveFile = { fid, title ->
                                    launchDrivePlayer(fid, title, "", emptyList())
                                },
                                onPlayLocal = { item ->
                                    launchPlayer(item.uri, item.title, item.folder, false, item.isVideo, item.dataPath)
                                },
                            )
                        }
                        currentRoute == AppRoute.StorageManager -> {
                            var libraryMeta by remember {
                                mutableStateOf<Map<String, DownloadGroupMeta>>(emptyMap())
                            }
                            LaunchedEffect(driveIndex, driveSettings.selectedFolders, downloadsList.size) {
                                if (driveIndex.isNotEmpty() && downloadsList.isNotEmpty()) {
                                    libraryMeta = withContext(Dispatchers.Default) {
                                        val parsed = DriveParser.parse(
                                            driveIndex,
                                            driveSettings.selectedFolders,
                                            graph.overrides.all(),
                                        )
                                        val matches = graph.matcher.matchesFor(parsed.groups)
                                        downloadMetaByFileId(parsed.groups, matches)
                                    }
                                }
                            }
                            com.sunkensam.smoothplayer.ui.drive.StorageManagerScreen(
                                downloads = downloadsList,
                                libraryMeta = libraryMeta,
                                watchStates = watchStates,
                                keepFileIds = keepFiles,
                                availableBytes = graph.downloads.availableStorageBytes,
                                onBack = { viewModel.popRoute() },
                                onDeleteMany = { graph.downloads.deleteMany(it) },
                            )
                        }
                        currentRoute == AppRoute.Downloads -> {
                            var libraryMeta by remember {
                                mutableStateOf<Map<String, DownloadGroupMeta>>(emptyMap())
                            }
                            LaunchedEffect(driveIndex, driveSettings.selectedFolders, downloadsList.size) {
                                if (driveIndex.isNotEmpty() && downloadsList.isNotEmpty()) {
                                    libraryMeta = withContext(Dispatchers.Default) {
                                        val parsed = DriveParser.parse(
                                            driveIndex,
                                            driveSettings.selectedFolders,
                                            graph.overrides.all(),
                                        )
                                        val matches = graph.matcher.matchesFor(parsed.groups)
                                        downloadMetaByFileId(parsed.groups, matches)
                                    }
                                }
                            }
                            DownloadsScreen(
                                downloads = downloadsList,
                                libraryMeta = libraryMeta,
                                availableBytes = graph.downloads.availableStorageBytes,
                                onBack = { viewModel.popRoute() },
                                onPlay = { record ->
                                    val queue = downloadsList
                                        .filter { it.state == DownloadState.DONE }
                                        .map { it.fileId }
                                    launchDrivePlayer(
                                        record.fileId,
                                        record.groupTitle.ifBlank { record.name },
                                        if (record.season != null && record.episode != null) {
                                            "S%02dE%02d".format(record.season, record.episode)
                                        } else "",
                                        queue.ifEmpty { listOf(record.fileId) },
                                    )
                                },
                                onPlayClub = { club, fileId ->
                                    val item = club.items.firstOrNull { it.record.fileId == fileId }
                                    launchDrivePlayer(
                                        fileId,
                                        club.title,
                                        item?.episodeLabel.orEmpty(),
                                        club.items.map { it.record.fileId },
                                    )
                                },
                                onPause = { graph.downloads.pause(it) },
                                onPauseAll = { graph.downloads.pauseAll() },
                                onResume = { graph.downloads.resume(it) },
                                onRetry = { graph.downloads.retry(it) },
                                onCancel = { graph.downloads.cancel(it) },
                                onDelete = { graph.downloads.delete(it) },
                                onDeleteMany = { graph.downloads.deleteMany(it) },
                                onOpenStorage = { viewModel.navigate(AppRoute.StorageManager) },
                                selectedTab = state.selectedTab,
                                onSelectTab = { viewModel.selectTab(it) },
                                onSearchClick = { viewModel.navigate(AppRoute.Search) },
                                onBellClick = {
                                    showDriveBellSheet = true
                                    viewModel.markNewFilesSeen()
                                },
                                onSettingsClick = { viewModel.navigate(AppRoute.DriveSettings) },
                                showBellBadge = bellBadge,
                                activeDownloadCount = activeDownloadCount,
                                downloadProgress = downloadProgress,
                            )
                        }
                        currentRoute == AppRoute.Tab(HomeTab.DRIVE) ||
                            currentRoute is AppRoute.DriveDetail ||
                            currentRoute == AppRoute.DriveSettings ||
                            currentRoute == AppRoute.FolderPicker -> {
                            DriveHostScreen(
                                currentRoute = currentRoute,
                                onNavigate = { viewModel.navigate(it) },
                                onBack = { viewModel.popRoute() },
                                onReplaceTop = { viewModel.replaceTop(it) },
                                onPlayDriveFile = { fileId, title, label, queue ->
                                    launchDrivePlayer(fileId, title, label, queue)
                                },
                                onSelectTab = { viewModel.selectTab(it) },
                                onOpenDownloads = { viewModel.openDownloads() },
                                showBellBadge = bellBadge,
                                onBellClick = {
                                    showDriveBellSheet = true
                                    viewModel.markNewFilesSeen()
                                },
                                activeDownloadCount = activeDownloadCount,
                                downloadProgress = downloadProgress,
                            )
                        }
                        else -> HomeScreen(
                            state = state,
                            viewModel = viewModel,
                            onPlayItem = { item, fromStart ->
                                launchPlayer(
                                    uri = item.uri,
                                    title = item.title,
                                    folder = item.folder,
                                    fromStart = fromStart,
                                    isVideo = item.isVideo,
                                    dataPath = item.dataPath,
                                )
                            },
                            onPlayHistory = { entry, fromStart ->
                                playHistoryEntry(entry, fromStart)
                            },
                            onPlayStream = { rawUrl ->
                                val uri = Uri.parse(rawUrl)
                                launchPlayer(
                                    uri = uri,
                                    title = uri.lastPathSegment?.ifBlank { "Stream" } ?: "Stream",
                                    folder = "",
                                    fromStart = false,
                                    isVideo = true,
                                )
                            },
                            onOpenFile = {
                                openFileLauncher.launch(arrayOf("video/*", "audio/*"))
                            },
                            onRequestPermission = { requestMediaPermissions() },
                            onShareItem = { shareMedia(it) },
                            onDeleteItem = { deleteMedia(it) },
                            onDeleteItems = { deleteMediaBatch(it) },
                            onPlayLocalQueue = { launchLocalQueue(it) },
                            onPlayHistoryQueue = { launchHistoryQueue(it) },
                            onPlayDriveFile = { fileId, title, label, queue ->
                                launchDrivePlayer(fileId, title, label, queue)
                            },
                            activeDownloadCount = activeDownloadCount,
                            downloadProgress = downloadProgress,
                            onOpenDownloads = { viewModel.openDownloads() },
                            onOpenSearch = { viewModel.navigate(AppRoute.Search) },
                            onOpenDriveGroup = { groupKey ->
                                viewModel.navigate(AppRoute.DriveDetail(groupKey))
                            },
                            driveScanState = driveScanState,
                            bellBadge = bellBadge,
                        )
                    }
                }

                if (showDriveBellSheet) {
                    NotificationCenterBottomSheet(
                        items = state.newFiles,
                        scanState = driveScanState,
                        onOpenDrive = { viewModel.selectTab(HomeTab.DRIVE) },
                        onPlay = { item ->
                            showDriveBellSheet = false
                            launchPlayer(
                                uri = item.uri,
                                title = item.title,
                                folder = item.folder,
                                fromStart = false,
                                isVideo = item.isVideo,
                                dataPath = item.dataPath,
                            )
                        },
                        onDismiss = { showDriveBellSheet = false },
                    )
                }
                }

                crashReportDialog?.let { report ->
                    Dialog(onDismissRequest = { crashReportDialog = null }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(SmoothDimens.GlassRadius))
                                .background(SmoothColors.DrawerBg)
                                .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(SmoothDimens.GlassRadius))
                                .padding(18.dp),
                        ) {
                            Text(
                                text = "Last crash details",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = SmoothColors.TextMain,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Copy and share this message so the exact bug can be fixed:",
                                fontSize = 12.sp,
                                color = SmoothColors.TextSecondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 280.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SmoothColors.HomeBg)
                                    .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = report,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = SmoothColors.TextMain,
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(SmoothColors.Accent)
                                        .clickable {
                                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Glide Crash", report))
                                            Toast.makeText(this@MainActivity, "Crash log copied", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Copy", color = SmoothColors.TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(SmoothColors.GlassFill)
                                        .clickable { crashReportDialog = null }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Dismiss", color = SmoothColors.TextMain, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(
                com.sunkensam.smoothplayer.data.drive.DriveScanNotification.EXTRA_OPEN_DRIVE, false,
            )
        ) {
            intent.removeExtra(
                com.sunkensam.smoothplayer.data.drive.DriveScanNotification.EXTRA_OPEN_DRIVE,
            )
            viewModel.selectTab(HomeTab.DRIVE)
            return
        }
        if (intent.getBooleanExtra(DownloadService.EXTRA_OPEN_DOWNLOADS, false)) {
            intent.removeExtra(DownloadService.EXTRA_OPEN_DOWNLOADS)
            viewModel.openDownloads()
        }
        val uri = intent.data ?: return
        if (uri.scheme == "smoothplayer" && uri.host == "auth") {
            // Consume once so returning from PlayerActivity or rotating never reapplies old tokens.
            intent.data = null
            lifecycleScope.launch { DriveGraph.get(this@MainActivity).auth.handleCallback(uri) }
        }
    }

    override fun onResume() {
        super.onResume()
        if (crashReportDialog == null) {
            crashReportDialog = CrashStore.consumePendingReport(this)
        }
        val granted = hasMediaPermission()
        if (granted && !viewModel.uiState.value.hasPermission) {
            viewModel.setHasPermission(true)
            viewModel.registerMediaObserver()
        }
        viewModel.onResume()
    }

    private fun neededPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun hasMediaPermission(): Boolean = neededPermissions().any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestMediaPermissions() {
        permissionLauncher.launch(neededPermissions())
    }

    private fun playHistoryEntry(entry: HistoryEntry, fromStart: Boolean) {
        if (entry.uri.startsWith("drive:")) {
            launchDrivePlayer(entry.uri.removePrefix("drive:"), entry.title, entry.folder, emptyList())
            return
        }
        val match = (viewModel.uiState.value.videos + viewModel.uiState.value.audios)
            .firstOrNull { it.uriString == entry.uri }
        launchPlayer(
            uri = Uri.parse(entry.uri),
            title = entry.title,
            folder = entry.folder.ifBlank { match?.folder.orEmpty() },
            fromStart = fromStart,
            isVideo = match?.isVideo ?: true,
            dataPath = match?.dataPath,
        )
    }

    private fun launchPlayer(
        uri: Uri,
        title: String,
        folder: String,
        fromStart: Boolean,
        isVideo: Boolean,
        dataPath: String? = null,
        localQueueUris: List<String> = emptyList(),
    ) {
        try {
            startActivity(
                Intent(this, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = uri
                    putExtra("title", title)
                    putExtra("folder", folder)
                    putExtra("from_start", fromStart)
                    putExtra("is_video", isVideo)
                    if (!dataPath.isNullOrBlank()) putExtra("data_path", dataPath)
                    if (localQueueUris.isNotEmpty()) {
                        putStringArrayListExtra("local_queue_uris", ArrayList(localQueueUris))
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
        } catch (t: Throwable) {
            CrashStore.record(this, "MainActivity.launchPlayer", t, markPending = false)
            crashReportDialog = CrashStore.getLastReport(this)
        }
    }

    private fun launchLocalQueue(items: List<MediaItem>) {
        val first = items.firstOrNull() ?: return
        launchPlayer(
            uri = first.uri,
            title = first.title,
            folder = first.folder,
            fromStart = false,
            isVideo = first.isVideo,
            dataPath = first.dataPath,
            localQueueUris = items.map { it.uriString },
        )
    }

    private fun launchHistoryQueue(entries: List<HistoryEntry>) {
        val first = entries.firstOrNull() ?: return
        val driveIds = entries.mapNotNull { it.uri.takeIf { u -> u.startsWith("drive:") }?.removePrefix("drive:") }
        if (first.uri.startsWith("drive:")) {
            launchDrivePlayer(
                first.uri.removePrefix("drive:"),
                first.title,
                first.folder,
                driveIds.ifEmpty { listOf(first.uri.removePrefix("drive:")) },
            )
            return
        }
        val allLocal = (viewModel.uiState.value.videos + viewModel.uiState.value.audios)
            .associateBy { it.uriString }
        val localItems = entries.mapNotNull { allLocal[it.uri] }
        if (localItems.isNotEmpty()) {
            launchLocalQueue(localItems)
        } else {
            playHistoryEntry(first, false)
        }
    }

    private fun launchDrivePlayer(fileId: String, title: String, label: String, queue: List<String>) {
        try {
            startActivity(
                Intent(this, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.parse("drive:$fileId")
                    putExtra("title", title)
                    putExtra("folder", label)
                    putExtra("is_video", true)
                    putExtra("drive_file_id", fileId)
                    putStringArrayListExtra("drive_queue", ArrayList(queue))
                },
            )
        } catch (t: Throwable) {
            CrashStore.record(this, "MainActivity.launchDrivePlayer", t, markPending = false)
            crashReportDialog = CrashStore.getLastReport(this)
        }
    }

    private fun shareMedia(item: MediaItem) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = item.mime.ifBlank { if (item.isVideo) "video/*" else "audio/*" }
                putExtra(Intent.EXTRA_STREAM, item.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share ${item.cleanTitle}"))
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot share: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun deleteMedia(item: MediaItem) = deleteMediaBatch(listOf(item))

    private fun deleteMediaBatch(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val contentItems = items.filter { it.uri.scheme == "content" }
        if (Build.VERSION.SDK_INT >= 30 && contentItems.isNotEmpty()) {
            try {
                pendingDeleteItems = contentItems
                val pi = MediaStore.createDeleteRequest(contentResolver, contentItems.map { it.uri })
                deletePermissionLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                return
            } catch (_: Exception) {
                pendingDeleteItems = emptyList()
            }
        }
        var deleted = 0
        val deletedUris = mutableListOf<String>()
        for (item in items) {
            try {
                val rows = contentResolver.delete(item.uri, null, null)
                if (rows > 0) {
                    deleted++
                    deletedUris += item.uriString
                }
            } catch (_: SecurityException) {
            } catch (_: Exception) {}
        }
        if (deleted > 0) {
            viewModel.removeFromHistoryBatch(deletedUris)
            viewModel.rescan()
            val msg = if (deleted == 1 && items.size == 1) "Deleted ${items.first().cleanTitle}" else "Deleted $deleted item(s)"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Could not delete selected file(s)", Toast.LENGTH_SHORT).show()
        }
    }
}

