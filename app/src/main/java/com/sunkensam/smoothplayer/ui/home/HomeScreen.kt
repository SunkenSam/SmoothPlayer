package com.sunkensam.smoothplayer.ui.home

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.FolderSummary
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.ui.components.BitmapOrPlaceholder
import com.sunkensam.smoothplayer.ui.components.MediaActionBottomSheet
import com.sunkensam.smoothplayer.ui.components.MediaDetailsBottomSheet
import com.sunkensam.smoothplayer.ui.components.MultiSelectAction
import com.sunkensam.smoothplayer.ui.components.MultiSelectFloatingBar
import com.sunkensam.smoothplayer.ui.components.SelectionCheckBadge
import com.sunkensam.smoothplayer.ui.components.NotificationCenterBottomSheet
import com.sunkensam.smoothplayer.ui.components.OpenStreamBottomSheet
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SettingsAndAboutBottomSheet
import com.sunkensam.smoothplayer.ui.components.SmoothSideRail
import com.sunkensam.smoothplayer.ui.components.SortBottomSheet
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass

@Composable
fun HomeScreen(
    state: HomeUiState,
    viewModel: HomeViewModel,
    onPlayItem: (MediaItem, Boolean) -> Unit,
    onPlayHistory: (HistoryEntry, Boolean) -> Unit,
    onPlayStream: (String) -> Unit,
    onOpenFile: () -> Unit,
    onRequestPermission: () -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onDeleteItem: (MediaItem) -> Unit,
    onDeleteItems: (List<MediaItem>) -> Unit = {},
    onPlayLocalQueue: (List<MediaItem>) -> Unit = {},
    onPlayHistoryQueue: (List<HistoryEntry>) -> Unit = {},
    // Downloaded Drive clubs on Your Library play through the Drive
    // player path (local file preferred, so offline).
    onPlayDriveFile: (fileId: String, title: String, episodeLabel: String, queueFileIds: List<String>) -> Unit =
        { _, _, _, _ -> },
    activeDownloadCount: Int = 0,
    downloadProgress: Float = 0f,
    onOpenDownloads: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenDriveGroup: (String) -> Unit = {},
    driveScanState: com.sunkensam.smoothplayer.data.drive.DriveScanState =
        com.sunkensam.smoothplayer.data.drive.DriveScanState(),
    bellBadge: Boolean = false,
) {
    var actionItem by remember { mutableStateOf<MediaItem?>(null) }
    var actionThumb by remember { mutableStateOf<Bitmap?>(null) }
    var detailsItem by remember { mutableStateOf<MediaItem?>(null) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showStreamSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showBellSheet by remember { mutableStateOf(false) }
    var selectedMediaUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedFolderKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    val mediaSelectionMode = selectedMediaUris.isNotEmpty()
    val folderSelectionMode = selectedFolderKeys.isNotEmpty()

    LaunchedEffect(state.selectedTab, state.folderFilter) {
        selectedMediaUris = emptySet()
        selectedFolderKeys = emptySet()
    }

    BackHandler(enabled = mediaSelectionMode || folderSelectionMode) {
        selectedMediaUris = emptySet()
        selectedFolderKeys = emptySet()
    }

    fun toggleMediaSelect(uri: String) {
        selectedFolderKeys = emptySet()
        selectedMediaUris = if (uri in selectedMediaUris) selectedMediaUris - uri else selectedMediaUris + uri
    }

    fun toggleFolderSelect(key: String) {
        selectedMediaUris = emptySet()
        selectedFolderKeys = if (key in selectedFolderKeys) selectedFolderKeys - key else selectedFolderKeys + key
    }

    val openActionSheet: (MediaItem) -> Unit = { item ->
        actionItem = item
        actionThumb = null
    }

    LaunchedEffect(actionItem) {
        val it = actionItem
        if (it != null) {
            actionThumb = viewModel.loadCardThumb(it)
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
    ) {
        val widthDp = maxWidth
        val isWide = widthDp >= 600.dp
        val isTablet = widthDp >= 900.dp
        val columns = when {
            state.selectedTab == HomeTab.AUDIO && state.folderFilter == null -> if (isWide) 2 else 1
            widthDp >= 900.dp -> 4
            widthDp >= 600.dp -> 3
            else -> 2
        }
        val sidePad = if (isTablet) 36.dp else 16.dp
        val statusBarTop = with(LocalDensity.current) {
            WindowInsets.statusBars.getTop(this).toDp()
        }

        val historyMap = remember(state.history) {
            state.history.associateBy { it.uri }
        }
        val allItems = remember(state.videos, state.audios) {
            state.videos + state.audios
        }
        val activeItems = remember(
            state.selectedTab,
            state.folderFilter,
            state.videos,
            state.audios,
            state.searchQuery,
            state.settings.sortMode,
        ) {
            when {
                state.folderFilter != null -> viewModel.filteredSortedItems(
                    allItems.filter { it.folder.ifBlank { "Internal Storage" } == state.folderFilter },
                    state.searchQuery,
                    state.settings.sortMode,
                )
                state.selectedTab == HomeTab.HOME || state.selectedTab == HomeTab.VIDEOS ->
                    viewModel.filteredSortedItems(state.videos, state.searchQuery, state.settings.sortMode)
                state.selectedTab == HomeTab.AUDIO ->
                    viewModel.filteredSortedItems(state.audios, state.searchQuery, state.settings.sortMode)
                else -> emptyList()
            }
        }
        val filteredFolders = remember(state.folders, state.searchQuery) {
            val q = state.searchQuery.trim().lowercase()
            if (q.isEmpty()) state.folders else state.folders.filter {
                it.displayName.lowercase().contains(q) || it.fullPath.lowercase().contains(q)
            }
        }
        val filteredHistory = remember(state.history, state.searchQuery) {
            val q = state.searchQuery.trim().lowercase()
            if (q.isEmpty()) state.history else state.history.filter {
                it.cleanTitle.lowercase().contains(q) || it.title.lowercase().contains(q)
            }
        }

        // TMDB poster/backdrop + episode title/still joined once for all
        // Drive history entries (hero, Continue Watching, Recent cards),
        // so Recent no longer falls back to letter placeholders when a
        // match exists. Falls back to download-record art offline.
        val driveArtContext = androidx.compose.ui.platform.LocalContext.current
        var driveArt by remember { mutableStateOf<Map<String, DriveArtInfo>>(emptyMap()) }
        val driveIds = remember(state.history) {
            state.history.mapNotNullTo(linkedSetOf()) {
                com.sunkensam.smoothplayer.data.drive.DriveHistory.fileId(it.uri)
            }
        }
        LaunchedEffect(driveIds) {
            if (driveIds.isEmpty()) {
                driveArt = emptyMap()
                return@LaunchedEffect
            }
            val graph = com.sunkensam.smoothplayer.data.drive.DriveGraph.get(driveArtContext)
            val out = mutableMapOf<String, DriveArtInfo>()
            graph.downloads.downloads.value.forEach { rec ->
                if (rec.fileId in driveIds) {
                    out[rec.fileId] = DriveArtInfo(
                        groupKey = rec.groupKey,
                        title = rec.groupTitle,
                        posterPath = rec.posterPath,
                        backdropPath = rec.backdropPath,
                        localPosterPath = rec.localPosterPath,
                        localBackdropPath = rec.localBackdropPath,
                        isMovie = rec.isMovie,
                    )
                }
            }
            val index = graph.library.index.value
            if (index.isNotEmpty()) {
                val joined = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val parsed = com.sunkensam.smoothplayer.data.drive.DriveParser.parse(
                        index,
                        graph.settingsStore.settings.value.selectedFolders,
                        graph.overrides.all(),
                    )
                    val matches = graph.matcher.matchesFor(parsed.groups)
                    val meta = com.sunkensam.smoothplayer.data.drive
                        .downloadMetaByFileId(parsed.groups, matches)
                    driveIds.mapNotNull { fid ->
                        val m = meta[fid] ?: return@mapNotNull null
                        val match = matches[m.groupKey]
                        val ep = if (m.season != null && m.episode != null) {
                            graph.matcher.episodeMeta(m.groupKey, m.season, m.episode)
                        } else {
                            null
                        }
                        fid to DriveArtInfo(
                            groupKey = m.groupKey,
                            title = m.title,
                            posterPath = m.posterPath,
                            backdropPath = m.backdropPath,
                            rating = match?.rating,
                            year = match?.year,
                            overview = match?.overview.orEmpty(),
                            isMovie = m.isMovie,
                            episodeTitle = ep?.title.orEmpty(),
                            episodeStillPath = ep?.stillPath,
                        )
                    }.toMap()
                }
                joined.forEach { (fid, info) ->
                    val prev = out[fid]
                    out[fid] = info.copy(
                        localPosterPath = prev?.localPosterPath,
                        localBackdropPath = prev?.localBackdropPath,
                    )
                }
            }
            // Episode meta also for downloaded records not in the index join.
            driveIds.forEach { fid ->
                val info = out[fid] ?: return@forEach
                if (info.episodeStillPath == null && info.groupKey.isNotBlank()) {
                    val rec = graph.downloads.downloads.value.firstOrNull { it.fileId == fid }
                    if (rec?.season != null && rec.episode != null) {
                        val ep = graph.matcher.episodeMeta(info.groupKey, rec.season, rec.episode)
                        if (ep != null) {
                            out[fid] = info.copy(
                                episodeTitle = ep.title,
                                episodeStillPath = ep.stillPath,
                            )
                        }
                    }
                }
            }
            driveArt = out
        }

        Row(modifier = Modifier.fillMaxSize()) {
            SmoothSideRail(
                selectedTab = state.selectedTab,
                onSelectTab = { viewModel.selectTab(it) },
                onSearchClick = { onOpenSearch() },
                onBellClick = {
                    showBellSheet = true
                    viewModel.markNewFilesSeen()
                },
                onSettingsClick = { showSettingsSheet = true },
                showBellBadge = bellBadge || state.hasNewFiles,
                activeDownloadCount = activeDownloadCount,
                downloadProgress = downloadProgress,
                onDownloadsClick = onOpenDownloads,
            )
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            if (state.selectedTab == HomeTab.HOME && state.folderFilter == null) {
                MediaHubHome(
                    state = state,
                    viewModel = viewModel,
                    driveArt = driveArt,
                    onPlayItem = onPlayItem,
                    onPlayHistory = onPlayHistory,
                    onPlayDriveFile = onPlayDriveFile,
                    onOpenDriveGroup = onOpenDriveGroup,
                    onDetails = { detailsItem = it },
                    onMore = openActionSheet,
                    onDeleteItems = onDeleteItems,
                    onPlayLocalQueue = onPlayLocalQueue,
                    onPlayHistoryQueue = onPlayHistoryQueue,
                    onRequestPermission = onRequestPermission,
                    onOpenFile = onOpenFile,
                    onOpenStream = { showStreamSheet = true },
                )
            } else if (state.selectedTab == HomeTab.RECENT && state.folderFilter == null) {
                RecentHubScreen(
                    history = filteredHistory,
                    allItems = allItems,
                    driveArt = driveArt,
                    viewModel = viewModel,
                    onPlayHistory = onPlayHistory,
                    onMoreHistory = { entry, matched ->
                        if (matched != null) openActionSheet(matched)
                        else onPlayHistory(entry, false)
                    },
                    onPlayHistoryQueue = onPlayHistoryQueue,
                    onOpenStream = { showStreamSheet = true },
                )
            } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    top = statusBarTop + 12.dp,
                    bottom = if (mediaSelectionMode || folderSelectionMode) 108.dp else 36.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Section header row
                item(span = { GridItemSpan(maxLineSpan) }, key = "section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePad)
                            .padding(top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.folderFilter != null) {
                            RoundIconAction(
                                icon = SmoothIcons.ArrowBack,
                                contentDescription = "Back to folders",
                                onClick = { viewModel.clearFolderFilter() },
                                size = 38.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = when {
                                state.folderFilter != null -> state.folderFilter.substringAfterLast('/')
                                state.selectedTab == HomeTab.HOME -> "Your Library"
                                state.selectedTab == HomeTab.VIDEOS -> "Videos"
                                state.selectedTab == HomeTab.AUDIO -> "Audio"
                                state.selectedTab == HomeTab.FOLDERS -> "Folders"
                                state.selectedTab == HomeTab.DRIVE -> "Drive"
                                else -> "Recent"
                            },
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = SmoothColors.TextMain,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.selectedTab == HomeTab.HOME && state.folderFilter == null) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { viewModel.selectTab(HomeTab.VIDEOS) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("See all", fontSize = 13.sp, color = SmoothColors.Accent, fontWeight = FontWeight.SemiBold)
                                Icon(SmoothIcons.ChevronRight, null, tint = SmoothColors.Accent, modifier = Modifier.size(16.dp))
                            }
                        } else if (state.selectedTab in setOf(HomeTab.VIDEOS, HomeTab.AUDIO) || state.folderFilter != null) {
                            Row(
                                modifier = Modifier
                                    .frostedGlass(CircleShape)
                                    .clickable { showSortSheet = true }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(SmoothIcons.Sort, "Sort", tint = SmoothColors.Accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(state.settings.sortMode.label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = SmoothColors.TextMain)
                            }
                        }
                    }
                }

                // Permission / scanning / empty states
                if (!state.hasPermission && state.selectedTab != HomeTab.RECENT) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "no_permission") {
                        EmptyStateCard(
                            icon = SmoothIcons.Folder,
                            title = "Allow media access",
                            subtitle = "Grant video and audio permission so Glide can scan your library. You can also open a single file or stream anytime.",
                            primaryLabel = "Allow access",
                            onPrimary = onRequestPermission,
                            secondaryLabel = "Open file",
                            onSecondary = onOpenFile,
                            sidePad = sidePad,
                        )
                    }
                } else if (state.isScanning && allItems.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "scanning") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 56.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = SmoothColors.Accent, strokeWidth = 3.dp)
                                Spacer(Modifier.height(14.dp))
                                Text("Scanning library…", color = SmoothColors.TextSecondary, fontSize = 14.sp)
                            }
                        }
                    }
                } else if (state.folderFilter == null && state.selectedTab == HomeTab.FOLDERS) {
                    if (filteredFolders.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_folders") {
                            EmptyStateCard(
                                icon = SmoothIcons.Folder,
                                title = "No folders found",
                                subtitle = if (state.searchQuery.isNotBlank()) "Try a different search query." else "Add videos or audio files to your device.",
                                primaryLabel = "Rescan",
                                onPrimary = { viewModel.rescan() },
                                sidePad = sidePad,
                            )
                        }
                    } else {
                        itemsIndexed(filteredFolders, key = { _, f -> "folder:${f.key}" }) { idx, folder ->
                            FolderCard(
                                folder = folder,
                                viewModel = viewModel,
                                selectionMode = folderSelectionMode,
                                selected = folder.key in selectedFolderKeys,
                                onClick = {
                                    if (folderSelectionMode) toggleFolderSelect(folder.key)
                                    else viewModel.openFolder(folder.key)
                                },
                                onLongClick = { toggleFolderSelect(folder.key) },
                                modifier = Modifier.padding(
                                    start = if (idx % columns == 0) sidePad else 0.dp,
                                    end = if (idx % columns == columns - 1) sidePad else 0.dp,
                                ),
                            )
                        }
                    }
                } else if (state.folderFilter == null && state.selectedTab == HomeTab.AUDIO) {
                    if (activeItems.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_audio") {
                            EmptyStateCard(
                                icon = SmoothIcons.Audio,
                                title = "No audio files found",
                                subtitle = "Add music or podcasts to your device, or open a file directly.",
                                primaryLabel = "Open file",
                                onPrimary = onOpenFile,
                                sidePad = sidePad,
                            )
                        }
                    } else {
                        itemsIndexed(activeItems, key = { _, it -> "aud:${it.uriString}" }) { idx, item ->
                            CompactAudioRow(
                                item = item,
                                history = historyMap[item.uriString],
                                viewModel = viewModel,
                                selectionMode = mediaSelectionMode,
                                selected = item.uriString in selectedMediaUris,
                                onClick = {
                                    if (mediaSelectionMode) toggleMediaSelect(item.uriString)
                                    else onPlayItem(item, false)
                                },
                                onLongClick = { toggleMediaSelect(item.uriString) },
                                onMore = { openActionSheet(item) },
                                modifier = Modifier.padding(
                                    start = if (idx % columns == 0) sidePad else 0.dp,
                                    end = if (idx % columns == columns - 1) sidePad else 0.dp,
                                ),
                            )
                        }
                    }
                } else {
                    if (activeItems.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_items") {
                            EmptyStateCard(
                                icon = SmoothIcons.Video,
                                title = if (state.searchQuery.isNotBlank()) "No matches" else "Your library is empty",
                                subtitle = if (state.searchQuery.isNotBlank()) {
                                    "Nothing matched \"${state.searchQuery}\"."
                                } else {
                                    "Add videos to your device, open a file directly, or paste a stream URL."
                                },
                                primaryLabel = "Open file",
                                onPrimary = onOpenFile,
                                secondaryLabel = "Stream URL",
                                onSecondary = { showStreamSheet = true },
                                sidePad = sidePad,
                            )
                        }
                    } else {
                        val displayed = if (state.selectedTab == HomeTab.HOME && state.folderFilter == null && state.searchQuery.isBlank()) {
                            activeItems.take(columns * 3)
                        } else activeItems
                        itemsIndexed(displayed, key = { _, it -> "item:${it.uriString}" }) { idx, item ->
                            MediaCard(
                                item = item,
                                history = historyMap[item.uriString],
                                isWatchLater = item.uriString in state.watchLater,
                                viewModel = viewModel,
                                selectionMode = mediaSelectionMode,
                                selected = item.uriString in selectedMediaUris,
                                onClick = {
                                    if (mediaSelectionMode) toggleMediaSelect(item.uriString)
                                    else onPlayItem(item, false)
                                },
                                onLongClick = { toggleMediaSelect(item.uriString) },
                                onMore = { openActionSheet(item) },
                                modifier = Modifier.padding(
                                    start = if (idx % columns == 0) sidePad else 0.dp,
                                    end = if (idx % columns == columns - 1) sidePad else 0.dp,
                                ),
                            )
                        }
                    }
                }
            }
                if (folderSelectionMode) {
                    val pickedItems = allItems.filter {
                        it.folder.ifBlank { "Internal Storage" } in selectedFolderKeys
                    }
                    MultiSelectFloatingBar(
                        visible = true,
                        selectedCount = selectedFolderKeys.size,
                        totalCount = filteredFolders.size,
                        onSelectAll = { selectedFolderKeys = filteredFolders.map { it.key }.toSet() },
                        onClearSelection = { selectedFolderKeys = emptySet() },
                        actions = listOfNotNull(
                            if (pickedItems.isNotEmpty()) {
                                MultiSelectAction(
                                    label = "Play All",
                                    icon = SmoothIcons.Queue,
                                    accent = true,
                                    onClick = {
                                        onPlayLocalQueue(pickedItems)
                                        selectedFolderKeys = emptySet()
                                    },
                                )
                            } else null,
                            if (pickedItems.isNotEmpty()) {
                                MultiSelectAction(
                                    label = "Delete",
                                    icon = SmoothIcons.Delete,
                                    destructive = true,
                                    onClick = {
                                        onDeleteItems(pickedItems)
                                        selectedFolderKeys = emptySet()
                                    },
                                )
                            } else null,
                        ),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                } else if (mediaSelectionMode) {
                    val pickedItems = activeItems.filter { it.uriString in selectedMediaUris }
                    val isAudioOnlyTab = state.selectedTab == HomeTab.AUDIO && state.folderFilter == null
                    MultiSelectFloatingBar(
                        visible = true,
                        selectedCount = selectedMediaUris.size,
                        totalCount = activeItems.size,
                        onSelectAll = { selectedMediaUris = activeItems.map { it.uriString }.toSet() },
                        onClearSelection = { selectedMediaUris = emptySet() },
                        actions = buildList {
                            if (pickedItems.isNotEmpty()) {
                                add(
                                    MultiSelectAction(
                                        label = "Queue",
                                        icon = SmoothIcons.Queue,
                                        accent = true,
                                        onClick = {
                                            onPlayLocalQueue(pickedItems)
                                            selectedMediaUris = emptySet()
                                        },
                                    ),
                                )
                                add(
                                    MultiSelectAction(
                                        label = "Watchlist",
                                        icon = SmoothIcons.Bookmark,
                                        onClick = {
                                            viewModel.addToWatchLaterBatch(pickedItems.map { it.uriString })
                                            selectedMediaUris = emptySet()
                                        },
                                    ),
                                )
                                if (!isAudioOnlyTab) {
                                    add(
                                        MultiSelectAction(
                                            label = "Watched",
                                            icon = SmoothIcons.CheckCircle,
                                            onClick = {
                                                viewModel.markWatchedBatch(pickedItems.map { it.uriString to it.durationMs }, watched = true)
                                                selectedMediaUris = emptySet()
                                            },
                                        ),
                                    )
                                }
                                add(
                                    MultiSelectAction(
                                        label = "Delete",
                                        icon = SmoothIcons.Delete,
                                        destructive = true,
                                        onClick = {
                                            onDeleteItems(pickedItems)
                                            selectedMediaUris = emptySet()
                                        },
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
            }
        }
    }

    // Custom dark bottom sheets (NO AlertDialog / PopupMenu!)
    actionItem?.let { item ->
        val hist = state.history.firstOrNull { it.uri == item.uriString }
        MediaActionBottomSheet(
            item = item,
            thumbnail = actionThumb,
            isWatchLater = item.uriString in state.watchLater,
            hasSavedProgress = hist != null && hist.positionMs > 5_000L && !hist.finished,
            onPlay = { onPlayItem(item, false) },
            onPlayFromStart = { onPlayItem(item, true) },
            onToggleWatchLater = { viewModel.toggleWatchLater(item.uriString) },
            onDetails = { detailsItem = item },
            onShare = { onShareItem(item) },
            onDelete = { onDeleteItem(item) },
            onDismiss = { actionItem = null },
        )
    }

    detailsItem?.let { item ->
        MediaDetailsBottomSheet(
            item = item,
            onPlay = { onPlayItem(item, false) },
            onDismiss = { detailsItem = null },
        )
    }

    if (showSortSheet) {
        SortBottomSheet(
            current = state.settings.sortMode,
            onSelect = { viewModel.setSortMode(it) },
            onDismiss = { showSortSheet = false },
        )
    }

    if (showStreamSheet) {
        OpenStreamBottomSheet(
            onPlayUrl = onPlayStream,
            onDismiss = { showStreamSheet = false },
        )
    }

    if (showBellSheet) {
        NotificationCenterBottomSheet(
            items = state.newFiles,
            scanState = driveScanState,
            onOpenDrive = { viewModel.selectTab(HomeTab.DRIVE) },
            onPlay = { onPlayItem(it, false) },
            onDismiss = { showBellSheet = false },
        )
    }

    if (showSettingsSheet) {
        SettingsAndAboutBottomSheet(
            settings = state.settings,
            onSkipSeconds = viewModel::setSkipSeconds,
            onHoldSpeed = viewModel::setHoldSpeed,
            onSwipeSeekSeconds = viewModel::setSwipeSeekSeconds,
            onDefaultAspect = viewModel::setDefaultAspect,
            onHwDecoder = viewModel::setHwDecoder,
            onSubAssOverride = viewModel::setSubAssOverride,
            onRememberScope = viewModel::setRememberScope,
            onShowWhatsApp = viewModel::setShowWhatsAppFolders,
            onAutoPlayNext = viewModel::setAutoPlayNext,
            onBackgroundAudio = viewModel::setBackgroundAudio,
            onOpenFile = onOpenFile,
            onOpenStream = { showStreamSheet = true },
            onRescan = viewModel::rescan,
            onClearHistory = viewModel::clearHistory,
            onThemePreset = viewModel::setThemePresetId,
            onAccentPreset = viewModel::setAccentPresetId,
            onGlassStyle = viewModel::setGlassStyleId,
            onGlassBlurDp = viewModel::setGlassBlurDp,
            onGlassTintPercent = viewModel::setGlassTintPercent,
            onGlassGlowPercent = viewModel::setGlassGlowPercent,
            onAppIcon = viewModel::setAppIconId,
            onUiScale = viewModel::setUiScalePercent,
            onUiStyle = viewModel::setUiStyleId,
            onMaterialColorSource = viewModel::setMaterialColorSourceId,
            onMaterialPalette = viewModel::setMaterialPaletteId,
            onMaterialSeedTheme = viewModel::setMaterialSeedThemeId,
            onMaterialCustomHex = viewModel::setMaterialCustomHex,
            onMaterialVariant = viewModel::setMaterialVariantId,
            onMaterialMode = viewModel::setMaterialModeId,
            onMaterialAmoled = viewModel::setMaterialAmoled,
            onMaterialContrast = viewModel::setMaterialContrastId,
            onDismiss = { showSettingsSheet = false },
        )
    }
}

/** TMDB art/meta joined for one Drive history entry (poster, backdrop, episode). */
internal data class DriveArtInfo(
    val groupKey: String = "",
    val title: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val localPosterPath: String? = null,
    val localBackdropPath: String? = null,
    val rating: Double? = null,
    val year: Int? = null,
    val overview: String = "",
    val isMovie: Boolean = false,
    val episodeTitle: String = "",
    val episodeStillPath: String? = null,
)


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(
    item: MediaItem,
    history: HistoryEntry?,
    isWatchLater: Boolean,
    viewModel: HomeViewModel,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = onMore,
) {
    var thumb by remember(item.uriString) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uriString) {
        thumb = viewModel.loadCardThumb(item)
    }
    Column(
        modifier = modifier
            .frostedGlass(
                shape = RoundedCornerShape(SmoothDimens.CardRadius),
                borderColor = if (selected) SmoothColors.Accent else null,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            BitmapOrPlaceholder(
                bitmap = thumb,
                fallbackIcon = if (item.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                modifier = Modifier.fillMaxSize(),
            )
            if (selectionMode) {
                SelectionCheckBadge(
                    selected = selected,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                )
            } else if (isWatchLater) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.BadgeBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SmoothIcons.BookmarkFilled, null, tint = SmoothColors.Accent, modifier = Modifier.size(13.dp))
                }
            }
            if (history?.finished == true) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.Accent)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text("Watched", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SmoothColors.OnAccent)
                }
            }
            val dur = MediaFormat.formatDuration(item.durationMs)
            if (dur.isNotBlank()) {
                Text(
                    text = dur,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = SmoothColors.TextMain,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.BadgeBg)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            if (history != null && history.progressFraction > 0.02f && !history.finished) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(SmoothColors.TrackBg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(history.progressFraction)
                            .height(3.dp)
                            .background(SmoothColors.progressBrush()),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.cleanTitle,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SmoothColors.TextMain,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (item.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                        contentDescription = null,
                        tint = SmoothColors.TextTertiary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = listOfNotNull(
                            MediaFormat.formatDuration(item.durationMs).takeIf { it.isNotBlank() },
                            MediaFormat.formatSize(item.sizeBytes).takeIf { it.isNotBlank() },
                        ).joinToString(" • "),
                        fontSize = 12.sp,
                        color = SmoothColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            RoundIconAction(
                icon = SmoothIcons.MoreHoriz,
                contentDescription = "More options",
                onClick = onMore,
                tint = SmoothColors.TextSecondary,
                size = 38.dp,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(
    folder: FolderSummary,
    viewModel: HomeViewModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
) {
    var thumb by remember(folder.previewItem?.uriString) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(folder.previewItem?.uriString) {
        val prev = folder.previewItem
        thumb = if (prev != null) viewModel.loadCardThumb(prev) else null
    }
    Column(
        modifier = modifier
            .frostedGlass(
                shape = RoundedCornerShape(SmoothDimens.CardRadius),
                borderColor = if (selected) SmoothColors.Accent else null,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            BitmapOrPlaceholder(bitmap = thumb, fallbackIcon = SmoothIcons.Folder, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SmoothColors.OverlayDim),
            )
            if (selectionMode) {
                SelectionCheckBadge(
                    selected = selected,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(SmoothColors.BadgeBg)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(if (folder.itemCount == 1) "1 item" else "${folder.itemCount} items", fontSize = 11.sp, color = SmoothColors.TextMain, fontWeight = FontWeight.Medium)
            }
            Icon(
                imageVector = SmoothIcons.Folder,
                contentDescription = null,
                tint = SmoothColors.Accent,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp),
            )
        }
        Column(modifier = Modifier.padding(10.dp)) {
            Text(folder.displayName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(
                text = listOfNotNull(
                    (if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos").takeIf { folder.videoCount > 0 },
                    "${folder.audioCount} audio".takeIf { folder.audioCount > 0 },
                ).joinToString(" • "),
                fontSize = 12.sp,
                color = SmoothColors.TextSecondary,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactAudioRow(
    item: MediaItem,
    history: HistoryEntry?,
    viewModel: HomeViewModel,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = onMore,
) {
    var thumb by remember(item.uriString) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uriString) { thumb = viewModel.loadCardThumb(item) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .frostedGlass(
                shape = RoundedCornerShape(SmoothDimens.CardRadius),
                borderColor = if (selected) SmoothColors.Accent else null,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            SelectionCheckBadge(selected = selected)
            Spacer(Modifier.width(10.dp))
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            BitmapOrPlaceholder(bitmap = thumb, fallbackIcon = SmoothIcons.Audio, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.cleanTitle,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = SmoothColors.TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            val meta = listOfNotNull(
                MediaFormat.formatDuration(item.durationMs).takeIf { it.isNotBlank() },
                item.folderDisplay.takeIf { it.isNotBlank() },
                if (history?.finished == true) "Played" else null,
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                Text(meta, fontSize = 12.sp, color = SmoothColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (history != null && history.progressFraction > 0.02f && !history.finished) {
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.TrackBg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(history.progressFraction)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.progressBrush()),
                    )
                }
            }
        }
        RoundIconAction(
            icon = SmoothIcons.MoreHoriz,
            contentDescription = "More options",
            onClick = onMore,
            tint = SmoothColors.TextSecondary,
            size = 38.dp,
        )
    }
}


@Composable
internal fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    sidePad: Dp,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = sidePad, vertical = 28.dp)
            .frostedGlass(RoundedCornerShape(SmoothDimens.GlassRadius))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(SmoothColors.AccentSoft)
                .border(1.dp, SmoothColors.AccentBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = SmoothColors.Accent, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = SmoothColors.TextMain,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            fontSize = 13.sp,
            color = SmoothColors.TextSecondary,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SmoothColors.Accent)
                    .border(1.dp, SmoothColors.AccentBright.copy(alpha = 0.6f), CircleShape)
                    .clickable(onClick = onPrimary)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
            ) {
                Text(primaryLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SmoothColors.OnAccent)
            }
            if (secondaryLabel != null && onSecondary != null) {
                Box(
                    modifier = Modifier
                        .frostedGlass(CircleShape)
                        .clickable(onClick = onSecondary)
                        .padding(horizontal = 20.dp, vertical = 11.dp),
                ) {
                    Text(secondaryLabel, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain)
                }
            }
        }
    }
}
