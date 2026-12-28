package com.sunkensam.smoothplayer.ui.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import com.sunkensam.smoothplayer.ui.components.NewFilesBottomSheet
import com.sunkensam.smoothplayer.ui.components.OpenStreamBottomSheet
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SettingsAndAboutBottomSheet
import com.sunkensam.smoothplayer.ui.components.SmoothLogoBadge
import com.sunkensam.smoothplayer.ui.components.SortBottomSheet
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens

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
) {
    var actionItem by remember { mutableStateOf<MediaItem?>(null) }
    var actionThumb by remember { mutableStateOf<Bitmap?>(null) }
    var detailsItem by remember { mutableStateOf<MediaItem?>(null) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showStreamSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showBellSheet by remember { mutableStateOf(false) }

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
        modifier = Modifier
            .fillMaxSize()
            .background(SmoothColors.HomeBg),
    ) {
        val widthDp = maxWidth
        val heightDp = maxHeight
        val isTablet = widthDp >= 900.dp
        val columns = when {
            widthDp >= 900.dp -> 4
            widthDp >= 600.dp -> 3
            else -> 2
        }
        val sidePad = if (isTablet) 36.dp else 16.dp
        val statusBarTop = with(LocalDensity.current) {
            WindowInsets.statusBars.getTop(this).toDp()
        }
        val heroHeight = (heightDp * if (isTablet) 0.56f else 0.48f)
            .coerceIn(300.dp, 520.dp)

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

        // Full scrollable page (Plan 2A: hero scrolls with the grid so nothing clips in landscape!)
        val showHero = state.selectedTab == HomeTab.HOME &&
            state.folderFilter == null &&
            state.searchQuery.isBlank() &&
            state.hero != null

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = if (showHero) 0.dp else statusBarTop + 76.dp,
                bottom = 104.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (showHero && state.hero != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "hero") {
                    HeroBanner(
                        hero = state.hero,
                        height = heroHeight,
                        sidePad = sidePad,
                        isTablet = isTablet,
                        viewModel = viewModel,
                        onResume = { onPlayHistory(state.hero.entry, false) },
                        onToggleWatchLater = { viewModel.toggleWatchLater(state.hero.entry.uri) },
                        onPlayUpNext = { next -> onPlayItem(next, false) },
                    )
                }
            }

            // Section header row
            item(span = { GridItemSpan(maxLineSpan) }, key = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePad)
                        .padding(top = if (showHero) 6.dp else 4.dp, bottom = 2.dp),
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
                        fontSize = 22.sp,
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
                                .clip(CircleShape)
                                .background(SmoothColors.GlassFill)
                                .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                                .clickable { showSortSheet = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(SmoothIcons.Sort, "Sort", tint = SmoothColors.Accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(state.settings.sortMode.label, fontSize = 12.sp, color = SmoothColors.TextMain)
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
                        subtitle = "Grant video and audio permission so Smooth Player can scan your library. You can also open a single file or stream anytime.",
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
                    items(filteredFolders, key = { "folder:${it.key}" }) { folder ->
                        FolderCard(
                            folder = folder,
                            viewModel = viewModel,
                            onClick = { viewModel.openFolder(folder.key) },
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    }
                }
            } else if (state.folderFilter == null && state.selectedTab == HomeTab.RECENT) {
                if (filteredHistory.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty_recent") {
                        EmptyStateCard(
                            icon = SmoothIcons.History,
                            title = "Nothing played yet",
                            subtitle = "Videos and streams you watch will appear here with resume progress.",
                            primaryLabel = "Open stream",
                            onPrimary = { showStreamSheet = true },
                            sidePad = sidePad,
                        )
                    }
                } else {
                    items(filteredHistory, key = { "hist:${it.uri}" }) { entry ->
                        val matched = allItems.firstOrNull { it.uriString == entry.uri }
                        HistoryCard(
                            entry = entry,
                            matched = matched,
                            viewModel = viewModel,
                            onClick = { onPlayHistory(entry, false) },
                            onMore = {
                                if (matched != null) openActionSheet(matched)
                                else onPlayHistory(entry, false)
                            },
                            modifier = Modifier.padding(horizontal = 2.dp),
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
                    items(displayed, key = { "item:${it.uriString}" }) { item ->
                        MediaCard(
                            item = item,
                            history = historyMap[item.uriString],
                            isWatchLater = item.uriString in state.watchLater,
                            viewModel = viewModel,
                            onClick = { onPlayItem(item, false) },
                            onMore = { openActionSheet(item) },
                            modifier = Modifier.padding(
                                start = if (columns == 2) 0.dp else 0.dp,
                            ),
                        )
                    }
                }
            }
        }

        // Single-row floating header OVER hero artwork (Plan 2A)
        HomeHeader(
            state = state,
            isTablet = isTablet,
            sidePad = sidePad,
            hasHeroBehind = showHero,
            onSelectTab = { viewModel.selectTab(it) },
            onToggleSearch = { viewModel.toggleSearchExpanded(it) },
            onSearchChange = { viewModel.setSearchQuery(it) },
            onBellClick = {
                showBellSheet = true
                viewModel.markNewFilesSeen()
            },
            onSettingsClick = { showSettingsSheet = true },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        )

        // Floating bottom navigation pill (synced with top pill tabs)
        FloatingBottomNav(
            selected = state.selectedTab,
            onSelect = { viewModel.selectTab(it) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp, start = 16.dp, end = 16.dp),
        )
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
        NewFilesBottomSheet(
            items = state.newFiles,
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
            onDismiss = { showSettingsSheet = false },
        )
    }
}

@Composable
private fun HomeHeader(
    state: HomeUiState,
    isTablet: Boolean,
    sidePad: Dp,
    hasHeroBehind: Boolean,
    onSelectTab: (HomeTab) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onBellClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgBrush = if (hasHeroBehind) {
        Brush.verticalGradient(listOf(SmoothColors.GradientDark.copy(alpha = 0.78f), Color.Transparent))
    } else {
        Brush.verticalGradient(listOf(SmoothColors.HomeBg, SmoothColors.HomeBg.copy(alpha = 0.92f)))
    }
    Row(
        modifier = modifier
            .background(bgBrush)
            .statusBarsPadding()
            .padding(horizontal = sidePad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmoothLogoBadge(size = 38.dp)
        if (!state.searchExpanded) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Smooth",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.TextMain,
            )
            if (isTablet) {
                Spacer(Modifier.weight(1f))
                // Centered pill tabs synced with bottom nav
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SmoothColors.NavPillBg.copy(alpha = 0.78f))
                        .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    HomeTab.entries.forEach { tab ->
                        val selected = state.selectedTab == tab
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) SmoothColors.Accent else Color.Transparent)
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = tab.label,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) SmoothColors.TextMain else SmoothColors.TextSecondary,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            RoundIconAction(
                icon = SmoothIcons.Search,
                contentDescription = "Search",
                onClick = { onToggleSearch(true) },
                background = SmoothColors.GlassFill,
                size = 40.dp,
            )
            Spacer(Modifier.width(8.dp))
            Box {
                RoundIconAction(
                    icon = SmoothIcons.Bell,
                    contentDescription = "New files",
                    onClick = onBellClick,
                    background = SmoothColors.GlassFill,
                    size = 40.dp,
                )
                if (state.hasNewFiles) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.Accent),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            RoundIconAction(
                icon = SmoothIcons.Person,
                contentDescription = "Settings and About",
                onClick = onSettingsClick,
                background = SmoothColors.GlassFill,
                size = 40.dp,
            )
        } else {
            Spacer(Modifier.width(12.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.Card.copy(alpha = 0.94f))
                    .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SmoothIcons.Search, null, tint = SmoothColors.TextSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text("Search videos, audio, folders…", color = SmoothColors.TextTertiary, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(color = SmoothColors.TextMain, fontSize = 14.sp),
                        cursorBrush = SolidColor(SmoothColors.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                RoundIconAction(
                    icon = SmoothIcons.Close,
                    contentDescription = "Close search",
                    onClick = { onToggleSearch(false) },
                    size = 32.dp,
                )
            }
        }
    }
}

@Composable
private fun HeroBanner(
    hero: HeroState,
    height: Dp,
    sidePad: Dp,
    isTablet: Boolean,
    viewModel: HomeViewModel,
    onResume: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onPlayUpNext: (MediaItem) -> Unit,
) {
    var backdrop by remember(hero.entry.uri, hero.entry.positionMs / 30_000L) { mutableStateOf<Bitmap?>(null) }
    var upNextThumb by remember(hero.upNextItem?.uriString) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(hero.entry.uri, hero.entry.positionMs / 30_000L) {
        backdrop = viewModel.loadHeroFrame(
            uri = Uri.parse(hero.entry.uri),
            posMs = hero.entry.positionMs,
            durMs = hero.entry.durationMs,
            isVideo = hero.matchedItem?.isVideo ?: true,
        )
    }
    LaunchedEffect(hero.upNextItem?.uriString) {
        val next = hero.upNextItem
        upNextThumb = if (next != null) viewModel.loadCardThumb(next) else null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clickable(onClick = onResume),
    ) {
        BitmapOrPlaceholder(
            bitmap = backdrop,
            fallbackIcon = SmoothIcons.Video,
            modifier = Modifier.fillMaxSize(),
        )
        // Left gradient for text legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to SmoothColors.GradientDark,
                            0.45f to SmoothColors.GradientMid,
                            0.85f to Color.Transparent,
                        ),
                    ),
                ),
        )
        // Bottom gradient blending cleanly into page background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.55f to SmoothColors.HomeBg.copy(alpha = 0.25f),
                            1.0f to SmoothColors.HomeBg,
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = sidePad, vertical = 22.dp)
                .widthIn(max = if (isTablet) 540.dp else 360.dp),
        ) {
            Text(
                text = "CONTINUE WATCHING",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = SmoothColors.Accent,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = hero.entry.cleanTitle,
                fontSize = if (isTablet) 40.sp else 28.sp,
                lineHeight = if (isTablet) 46.sp else 33.sp,
                fontWeight = FontWeight.Bold,
                color = SmoothColors.TextMain,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            val meta = listOfNotNull(
                MediaFormat.formatDuration(hero.entry.durationMs).takeIf { it.isNotBlank() },
                hero.matchedItem?.resolutionLabel,
                hero.matchedItem?.year,
                hero.matchedItem?.folderDisplay?.takeIf { it.isNotBlank() },
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                Text(meta, fontSize = 13.sp, color = SmoothColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (hero.entry.isExternal) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Opened from another app — reopen there if link expired",
                    fontSize = 11.sp,
                    color = SmoothColors.Accent.copy(alpha = 0.9f),
                )
            }
            Spacer(Modifier.height(14.dp))
            // Thin 4dp progress bar + time left (B3 fixed!)
            if (hero.entry.durationMs > 0L) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.widthIn(max = 360.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.TrackBg),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(hero.entry.progressFraction)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    val label = if (hero.entry.finished) "Finished"
                    else "${MediaFormat.formatDuration(hero.entry.remainingMs)} left"
                    Text(label, fontSize = 12.sp, color = SmoothColors.TextSecondary, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(16.dp))
            }
            // Round orange play circle + Resume label + round + Watch Later button
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onResume)
                        .padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.Accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(SmoothIcons.Play, "Resume", tint = SmoothColors.TextMain, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (hero.entry.finished) "Watch again" else "Resume",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (hero.isWatchLater) SmoothColors.AccentSoft else SmoothColors.GlassFill)
                        .border(1.dp, if (hero.isWatchLater) SmoothColors.Accent else SmoothColors.GlassBorder, CircleShape)
                        .clickable(onClick = onToggleWatchLater),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (hero.isWatchLater) SmoothIcons.Check else SmoothIcons.Plus,
                        contentDescription = "Watch Later",
                        tint = if (hero.isWatchLater) SmoothColors.Accent else SmoothColors.TextMain,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // Glass Up Next card on tablet (Plan 2A / 4.6)
        val upNext = hero.upNextItem
        if (isTablet && upNext != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = sidePad, bottom = 24.dp)
                    .width(290.dp)
                    .clip(RoundedCornerShape(SmoothDimens.GlassRadius))
                    .background(SmoothColors.GlassFill)
                    .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(SmoothDimens.GlassRadius))
                    .clickable { onPlayUpNext(upNext) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp)),
                ) {
                    BitmapOrPlaceholder(
                        bitmap = upNextThumb,
                        fallbackIcon = if (upNext.isVideo) SmoothIcons.Video else SmoothIcons.Audio,
                        modifier = Modifier.fillMaxSize(),
                    )
                    val dur = MediaFormat.formatDuration(upNext.durationMs)
                    if (dur.isNotBlank()) {
                        Text(
                            text = dur,
                            fontSize = 10.sp,
                            color = SmoothColors.TextMain,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(SmoothColors.BadgeBg)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("UP NEXT", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = SmoothColors.Accent)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = upNext.cleanTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SmoothColors.TextMain,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SmoothIcons.Play, "Play next", tint = SmoothColors.TextMain, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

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
) {
    var thumb by remember(item.uriString) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uriString) {
        thumb = viewModel.loadCardThumb(item)
    }
    Column(
        modifier = modifier
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onMore,
            ),
    ) {
        // Edge-to-edge 16:9 image with no inner padding (Plan 2A)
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
            if (isWatchLater) {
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
                    Text("Watched", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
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
                        .clip(RoundedCornerShape(5.dp))
                        .background(SmoothColors.BadgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            // Resume progress line on card (F3)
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
                            .background(SmoothColors.Accent),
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
                size = 34.dp,
            )
        }
    }
}

@Composable
private fun FolderCard(
    folder: FolderSummary,
    viewModel: HomeViewModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var thumb by remember(folder.previewItem?.uriString) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(folder.previewItem?.uriString) {
        val prev = folder.previewItem
        thumb = if (prev != null) viewModel.loadCardThumb(prev) else null
    }
    Column(
        modifier = modifier
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .clickable(onClick = onClick),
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
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(SmoothColors.BadgeBg)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text("${folder.itemCount} items", fontSize = 11.sp, color = SmoothColors.TextMain, fontWeight = FontWeight.Medium)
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
                    "${folder.videoCount} videos".takeIf { folder.videoCount > 0 },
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
private fun HistoryCard(
    entry: HistoryEntry,
    matched: MediaItem?,
    viewModel: HomeViewModel,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var thumb by remember(entry.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.uri) {
        thumb = if (matched != null) viewModel.loadCardThumb(matched)
        else viewModel.loadHeroFrame(Uri.parse(entry.uri), entry.positionMs, entry.durationMs, true)
    }
    Column(
        modifier = modifier
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .combinedClickable(onClick = onClick, onLongClick = onMore),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            BitmapOrPlaceholder(bitmap = thumb, fallbackIcon = SmoothIcons.History, modifier = Modifier.fillMaxSize())
            if (entry.isExternal) {
                Text(
                    text = "External",
                    fontSize = 10.sp,
                    color = SmoothColors.TextMain,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(SmoothColors.BadgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (entry.durationMs > 0L) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(SmoothColors.TrackBg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(entry.progressFraction)
                            .height(3.dp)
                            .background(SmoothColors.Accent),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.cleanTitle, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = when {
                        entry.finished -> "Finished"
                        entry.positionMs > 0L && entry.durationMs > 0L ->
                            "${MediaFormat.formatDuration(entry.positionMs)} / ${MediaFormat.formatDuration(entry.durationMs)}"
                        entry.isExternal -> "Open again from source if expired"
                        else -> "Started"
                    },
                    fontSize = 12.sp,
                    color = SmoothColors.TextSecondary,
                    maxLines = 1,
                )
            }
            if (matched != null) {
                RoundIconAction(
                    icon = SmoothIcons.MoreHoriz,
                    contentDescription = "More",
                    onClick = onMore,
                    tint = SmoothColors.TextSecondary,
                    size = 34.dp,
                )
            }
        }
    }
}

@Composable
private fun FloatingBottomNav(
    selected: HomeTab,
    onSelect: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        Triple(HomeTab.HOME, "Home", SmoothIcons.Home),
        Triple(HomeTab.VIDEOS, "Videos", SmoothIcons.Video),
        Triple(HomeTab.AUDIO, "Audio", SmoothIcons.Audio),
        Triple(HomeTab.FOLDERS, "Folders", SmoothIcons.Folder),
        Triple(HomeTab.RECENT, "Recent", SmoothIcons.History),
        Triple(HomeTab.DRIVE, "Drive", SmoothIcons.Folder),
    )
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(SmoothColors.NavPillBg)
            .border(1.dp, SmoothColors.GlassBorder, CircleShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (tab, label, icon) ->
            val active = selected == tab
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (active) SmoothColors.AccentSoft else Color.Transparent)
                    .clickable { onSelect(tab) }
                    .padding(horizontal = if (active) 14.dp else 11.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) SmoothColors.Accent else SmoothColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                AnimatedVisibility(visible = active, enter = fadeIn(), exit = fadeOut()) {
                    Row {
                        Spacer(Modifier.width(6.dp))
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SmoothColors.Accent, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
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
            .clip(RoundedCornerShape(SmoothDimens.GlassRadius))
            .background(SmoothColors.Card)
            .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(SmoothDimens.GlassRadius))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(SmoothColors.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = SmoothColors.Accent, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, fontSize = 13.sp, color = SmoothColors.TextSecondary, lineHeight = 19.sp)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SmoothColors.Accent)
                    .clickable(onClick = onPrimary)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
            ) {
                Text(primaryLabel, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
            }
            if (secondaryLabel != null && onSecondary != null) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SmoothColors.GlassFill)
                        .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                        .clickable(onClick = onSecondary)
                        .padding(horizontal = 20.dp, vertical = 11.dp),
                ) {
                    Text(secondaryLabel, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain)
                }
            }
        }
    }
}
