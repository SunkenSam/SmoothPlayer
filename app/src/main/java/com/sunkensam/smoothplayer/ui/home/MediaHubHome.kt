package com.sunkensam.smoothplayer.ui.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.drive.DownloadClub
import com.sunkensam.smoothplayer.data.drive.DownloadGroupMeta
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import com.sunkensam.smoothplayer.data.drive.DriveHistory
import com.sunkensam.smoothplayer.data.drive.DriveParser
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.clubDownloads
import com.sunkensam.smoothplayer.data.drive.downloadMetaByFileId
import com.sunkensam.smoothplayer.ui.components.BitmapOrPlaceholder
import com.sunkensam.smoothplayer.ui.components.MultiSelectAction
import com.sunkensam.smoothplayer.ui.components.MultiSelectFloatingBar
import com.sunkensam.smoothplayer.ui.components.SelectionCheckBadge
import com.sunkensam.smoothplayer.ui.components.SmoothSheetContainer
import com.sunkensam.smoothplayer.ui.drive.TmdbArtwork
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.frostedGlass
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Media Hub Home: hero + Your Library in the main column, frosted right-rail
 * panel (Continue Watching queue / Downloaded / Recently Added), floating
 * frosted filter dock, collapsible panel with a MENUS edge tab.
 */

private val Zinc300 get() = SmoothColors.TextSecondary
private val Zinc400 get() = SmoothColors.TextSecondary
private val Zinc500 get() = SmoothColors.TextTertiary
private val SkyBar get() = SmoothColors.Accent

private enum class DockFilter(val label: String) {
    ALL("All"), DRIVE("Drive"), LOCAL("Local Clips"), OFFLINE("Offline Ready"),
}

private sealed interface LibEntry {
    val key: String
    val title: String

    data class Local(val item: MediaItem) : LibEntry {
        override val key get() = "loc:${item.uriString}"
        override val title get() = item.cleanTitle
    }

    data class Club(val club: DownloadClub) : LibEntry {
        override val key get() = "club:${club.clubKey}"
        override val title get() = club.title
    }

    data class DriveHist(val entry: HistoryEntry, val art: DriveArtInfo?) : LibEntry {
        override val key get() = "dh:${entry.uri}"
        override val title get() = art?.title?.takeIf { it.isNotBlank() } ?: entry.cleanTitle
    }
}

private fun gbText(bytes: Long): String =
    if (bytes >= 100_000_000L) String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    else MediaFormat.formatSize(bytes).ifBlank { "0 GB" }

private fun epTagOf(entry: HistoryEntry): String? =
    Regex("""(?i)S(\d{1,2})\s*E(\d{1,3})""").find("${entry.folder} ${entry.title}")
        ?.let { "S${it.groupValues[1].padStart(2, '0')}:E${it.groupValues[2].padStart(2, '0')}" }

@Composable
internal fun MediaHubHome(
    state: HomeUiState,
    viewModel: HomeViewModel,
    driveArt: Map<String, DriveArtInfo>,
    onPlayItem: (MediaItem, Boolean) -> Unit,
    onPlayHistory: (HistoryEntry, Boolean) -> Unit,
    onPlayDriveFile: (fileId: String, title: String, episodeLabel: String, queueFileIds: List<String>) -> Unit,
    onOpenDriveGroup: (String) -> Unit,
    onDetails: (MediaItem) -> Unit,
    onMore: (MediaItem) -> Unit,
    onDeleteItems: (List<MediaItem>) -> Unit = {},
    onPlayLocalQueue: (List<MediaItem>) -> Unit = {},
    onPlayHistoryQueue: (List<HistoryEntry>) -> Unit = {},
    onRequestPermission: () -> Unit,
    onOpenFile: () -> Unit,
    onOpenStream: () -> Unit,
) {
    var dockName by rememberSaveable { mutableStateOf(DockFilter.ALL.name) }
    val dock = DockFilter.entries.firstOrNull { it.name == dockName } ?: DockFilter.ALL
    var query by rememberSaveable { mutableStateOf("") }
    var gridMode by rememberSaveable { mutableStateOf(true) }
    var panelOpen by rememberSaveable { mutableStateOf(true) }
    var recentUnwatched by rememberSaveable { mutableStateOf(false) }
    var selectedHeroUri by rememberSaveable { mutableStateOf<String?>(null) }
    var activeClubFlyout by remember { mutableStateOf<DownloadClub?>(null) }
    var selectedLibKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedCwUris by remember { mutableStateOf<Set<String>>(emptySet()) }

    val libSelectionMode = selectedLibKeys.isNotEmpty()
    val cwSelectionMode = selectedCwUris.isNotEmpty()
    val anySelectionMode = libSelectionMode || cwSelectionMode

    BackHandler(enabled = anySelectionMode) {
        selectedLibKeys = emptySet()
        selectedCwUris = emptySet()
    }

    fun toggleLibSelect(key: String) {
        selectedCwUris = emptySet()
        selectedLibKeys = if (key in selectedLibKeys) selectedLibKeys - key else selectedLibKeys + key
    }

    fun toggleCwSelect(uri: String) {
        selectedLibKeys = emptySet()
        selectedCwUris = if (uri in selectedCwUris) selectedCwUris - uri else selectedCwUris + uri
    }

    // Downloaded clubs (same join/backfill the old Home section used).
    val context = LocalContext.current
    val graph = remember { DriveGraph.get(context) }
    val downloadsList by graph.downloads.downloads.collectAsStateWithLifecycle()
    val driveIndex by graph.library.index.collectAsStateWithLifecycle()
    val driveSettings by graph.settingsStore.settings.collectAsStateWithLifecycle()
    var libraryMeta by remember { mutableStateOf<Map<String, DownloadGroupMeta>>(emptyMap()) }
    var lastBackfillSig by remember { mutableStateOf("") }
    val missingIds = remember(downloadsList) {
        downloadsList.filter {
            it.state == DownloadState.DONE &&
                (it.groupKey.isBlank() || it.groupTitle.isBlank() || it.backdropPath == null)
        }.map { it.fileId }.sorted()
    }
    val backfillSig = remember(driveIndex.size, driveSettings.selectedFolders.size, missingIds) {
        "${driveIndex.size}:${driveSettings.selectedFolders.size}:${missingIds.joinToString(",")}"
    }
    LaunchedEffect(backfillSig) {
        if (missingIds.isEmpty() || driveIndex.isEmpty() || backfillSig == lastBackfillSig) {
            return@LaunchedEffect
        }
        lastBackfillSig = backfillSig
        val meta = withContext(Dispatchers.Default) {
            val parsed = DriveParser.parse(driveIndex, driveSettings.selectedFolders, graph.overrides.all())
            val matches = graph.matcher.matchesFor(parsed.groups)
            downloadMetaByFileId(parsed.groups, matches)
        }
        libraryMeta = meta
        if (meta.isNotEmpty()) graph.downloads.persistBackfill(meta)
    }
    val clubs = remember(downloadsList, libraryMeta) { clubDownloads(downloadsList, libraryMeta) }
    val downloadedFileIds = remember(clubs) {
        clubs.flatMap { c -> c.items.map { it.record.fileId } }.toSet()
    }

    val historyMap = remember(state.history) { state.history.associateBy { it.uri } }
    val historyByDriveId = remember(state.history) {
        state.history.mapNotNull { e -> DriveHistory.fileId(e.uri)?.let { it to e } }.toMap()
    }
    val allItems = remember(state.videos, state.audios) { state.videos + state.audios }

    fun isDrive(entry: HistoryEntry) = DriveHistory.fileId(entry.uri) != null

    val showHero = dock == DockFilter.ALL || dock == DockFilter.DRIVE
    val showCw = showHero
    val showDownloaded = dock != DockFilter.LOCAL
    val showRecent = dock != DockFilter.OFFLINE

    val cwEntries = remember(state.history, dock, driveArt) {
        val base = when (dock) {
            DockFilter.DRIVE -> state.history.filter { isDrive(it) }
            else -> state.history
        }.sortedByDescending { it.lastPlayedAt }
        val episodeSuffix = Regex("""(?i)\s*[-–—.]*\s*(S\d{1,2}\s*E\d{1,3}(?:\s*[-–]E?\d{1,3})?|\b\d{1,2}x\d{1,3}\b|\bEpisode\s*\d+\b|\bEp\.?\s*\d+\b|\bPart\s*\d+\b).*$""")
        val seen = HashSet<String>()
        buildList {
            for (entry in base) {
                val fid = DriveHistory.fileId(entry.uri)
                val art = fid?.let { driveArt[it] }
                val seriesKey = when {
                    art != null && art.groupKey.isNotBlank() -> "grp:${art.groupKey.lowercase(Locale.US)}"
                    art != null && art.title.isNotBlank() -> "title:${art.title.trim().lowercase(Locale.US)}"
                    else -> {
                        val stripped = entry.cleanTitle.replace(episodeSuffix, "").trim().lowercase(Locale.US)
                        if (stripped.length >= 2 && stripped != entry.cleanTitle.trim().lowercase(Locale.US)) {
                            "show:$stripped"
                        } else {
                            "uri:${entry.uri}"
                        }
                    }
                }
                if (seen.add(seriesKey)) add(entry)
                if (size >= 5) break
            }
        }
    }
    val heroEntry = cwEntries.firstOrNull { it.uri == selectedHeroUri } ?: cwEntries.firstOrNull()

    val library = remember(state.videos, clubs, state.history, driveArt, dock, query, state.settings.sortMode) {
        val q = query.trim().lowercase()
        fun matches(t: String) = q.isEmpty() || t.lowercase().contains(q)
        val locals = viewModel.filteredSortedItems(state.videos, query, state.settings.sortMode)
            .map { LibEntry.Local(it) }
        val clubEntries = clubs.filter { matches(it.title) }.map { LibEntry.Club(it) }
        val driveHist = state.history
            .filter { e ->
                val fid = DriveHistory.fileId(e.uri)
                fid != null && fid !in downloadedFileIds
            }
            .map { e -> LibEntry.DriveHist(e, DriveHistory.fileId(e.uri)?.let { driveArt[it] }) }
            .filter { matches(it.title) }
        when (dock) {
            DockFilter.ALL -> locals + clubEntries
            DockFilter.DRIVE -> clubEntries + driveHist
            DockFilter.LOCAL -> locals
            DockFilter.OFFLINE -> clubEntries
        }
    }

    val recentLocal = remember(state.videos, recentUnwatched, historyMap) {
        state.videos.sortedByDescending { it.dateAddedSec }
            .filter { !recentUnwatched || historyMap[it.uriString]?.finished != true }
            .take(8)
    }
    val recentDrive = remember(state.history, recentUnwatched) {
        state.history.filter { isDrive(it) && (!recentUnwatched || !it.finished) }.take(8)
    }

    fun playClub(club: DownloadClub) {
        val next = club.items.firstOrNull { historyByDriveId[it.record.fileId]?.finished != true }
            ?: club.items.firstOrNull() ?: return
        onPlayDriveFile(
            next.record.fileId,
            club.title,
            next.episodeLabel.orEmpty(),
            club.items.map { it.record.fileId },
        )
    }

    fun openOrPlayClub(club: DownloadClub) {
        if (!club.isMovie || club.items.size > 1) {
            activeClubFlyout = club
        } else {
            playClub(club)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val width = maxWidth
        val wide = width >= 1024.dp
        val panelWidth = if (width >= 1280.dp) 368.dp else 345.dp
        val columns = if (panelOpen) {
            when {
                width >= 1280.dp -> 3
                width >= 640.dp -> 2
                else -> 1
            }
        } else {
            when {
                width >= 1024.dp -> 4
                width >= 768.dp -> 3
                width >= 640.dp -> 2
                else -> 1
            }
        }
        val statusTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }

        @Composable
        fun Hero() {
            val entry = heroEntry ?: return
            val art = DriveHistory.fileId(entry.uri)?.let { driveArt[it] }
            val matched = allItems.firstOrNull { it.uriString == entry.uri }
            MediaHubHero(
                entry = entry,
                art = art,
                matched = matched,
                isWatchLater = entry.uri in state.watchLater,
                contentWidth = width,
                viewModel = viewModel,
                onPlay = { onPlayHistory(entry, false) },
                onToggleWatchLater = { viewModel.toggleWatchLater(entry.uri) },
                onInfo = art?.groupKey?.takeIf { it.isNotBlank() }
                    ?.let { gk -> ({ onOpenDriveGroup(gk) }) }
                    ?: matched?.let { m -> ({ onDetails(m) }) },
            )
        }

        @Composable
        fun LibraryHeader() {
            val compactHeader = width < 640.dp
            @Composable
            fun Controls(fillSearch: Boolean) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (fillSearch) Modifier.fillMaxWidth() else Modifier,
                ) {
                    Row(
                        modifier = (if (fillSearch) Modifier.weight(1f) else Modifier.width(208.dp))
                            .height(38.dp)
                            .frostedGlass(CircleShape)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(SmoothIcons.Search, null, tint = SmoothColors.Accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = SmoothColors.TextMain, fontSize = 13.sp),
                            cursorBrush = SolidColor(SmoothColors.Accent),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (query.isEmpty()) {
                                    Text("Filter library…", fontSize = 13.sp, color = Zinc500, maxLines = 1)
                                }
                                inner()
                            },
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Row(
                        modifier = Modifier
                            .frostedGlass(CircleShape)
                            .padding(3.dp),
                    ) {
                        listOf(true to SmoothIcons.Grid, false to SmoothIcons.List).forEach { (isGrid, icon) ->
                            val active = gridMode == isGrid
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (active) SmoothColors.Accent else Color.Transparent)
                                    .clickable { gridMode = isGrid },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = if (isGrid) "Grid view" else "List view",
                                    tint = if (active) SmoothColors.OnAccent else Zinc400,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (compactHeader) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Your Library",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = SmoothColors.TextMain,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("${library.size}", fontSize = 13.sp, color = Zinc500)
                    }
                    Controls(fillSearch = true)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Your Library",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("${library.size}", fontSize = 13.sp, color = Zinc500)
                    Spacer(Modifier.weight(1f))
                    Controls(fillSearch = false)
                }
            }
        }

        @Composable
        fun LibCard(entry: LibEntry, modifier: Modifier = Modifier) {
            val isSelected = entry.key in selectedLibKeys
            MediaHubLibCard(
                entry = entry,
                history = when (entry) {
                    is LibEntry.Local -> historyMap[entry.item.uriString]
                    is LibEntry.DriveHist -> entry.entry
                    is LibEntry.Club -> null
                },
                isWatchLater = entry is LibEntry.Local && entry.item.uriString in state.watchLater,
                selectionMode = libSelectionMode,
                isSelected = isSelected,
                viewModel = viewModel,
                modifier = modifier,
                onClick = {
                    if (libSelectionMode) {
                        toggleLibSelect(entry.key)
                    } else {
                        when (entry) {
                            is LibEntry.Local -> onPlayItem(entry.item, false)
                            is LibEntry.Club -> openOrPlayClub(entry.club)
                            is LibEntry.DriveHist -> onPlayHistory(entry.entry, false)
                        }
                    }
                },
                onLongClick = { toggleLibSelect(entry.key) },
                onMore = {
                    if (libSelectionMode) {
                        toggleLibSelect(entry.key)
                    } else {
                        when (entry) {
                            is LibEntry.Local -> onMore(entry.item)
                            is LibEntry.Club -> openOrPlayClub(entry.club)
                            is LibEntry.DriveHist -> {
                                val gk = entry.art?.groupKey.orEmpty()
                                if (gk.isNotBlank()) onOpenDriveGroup(gk)
                                else onPlayHistory(entry.entry, false)
                            }
                        }
                    }
                },
            )
        }

        @Composable
        fun LibListRow(entry: LibEntry, modifier: Modifier = Modifier) {
            val isSelected = entry.key in selectedLibKeys
            MediaHubLibCard(
                entry = entry,
                history = when (entry) {
                    is LibEntry.Local -> historyMap[entry.item.uriString]
                    is LibEntry.DriveHist -> entry.entry
                    is LibEntry.Club -> null
                },
                isWatchLater = entry is LibEntry.Local && entry.item.uriString in state.watchLater,
                selectionMode = libSelectionMode,
                isSelected = isSelected,
                viewModel = viewModel,
                modifier = modifier,
                listMode = true,
                onClick = {
                    if (libSelectionMode) {
                        toggleLibSelect(entry.key)
                    } else {
                        when (entry) {
                            is LibEntry.Local -> onPlayItem(entry.item, false)
                            is LibEntry.Club -> openOrPlayClub(entry.club)
                            is LibEntry.DriveHist -> onPlayHistory(entry.entry, false)
                        }
                    }
                },
                onLongClick = { toggleLibSelect(entry.key) },
                onMore = {
                    if (libSelectionMode) {
                        toggleLibSelect(entry.key)
                    } else {
                        when (entry) {
                            is LibEntry.Local -> onMore(entry.item)
                            is LibEntry.Club -> openOrPlayClub(entry.club)
                            is LibEntry.DriveHist -> {
                                val gk = entry.art?.groupKey.orEmpty()
                                if (gk.isNotBlank()) onOpenDriveGroup(gk)
                                else onPlayHistory(entry.entry, false)
                            }
                        }
                    }
                },
            )
        }

        @Composable
        fun Panel(modifier: Modifier = Modifier) {
            MediaHubPanel(
                modifier = modifier,
                showCw = showCw,
                showDownloaded = showDownloaded,
                showRecent = showRecent,
                cwEntries = cwEntries,
                selectedHeroUri = heroEntry?.uri,
                clubs = clubs,
                historyByDriveId = historyByDriveId,
                historyMap = historyMap,
                driveArt = driveArt,
                allItems = allItems,
                recentLocal = recentLocal,
                recentDrive = recentDrive,
                useDriveRecent = dock == DockFilter.DRIVE,
                recentUnwatched = recentUnwatched,
                onRecentTab = { recentUnwatched = it },
                viewModel = viewModel,
                onCollapse = { panelOpen = false },
                cwSelectionMode = cwSelectionMode,
                selectedCwUris = selectedCwUris,
                onToggleCwSelect = { toggleCwSelect(it.uri) },
                onSelectHero = { selectedHeroUri = it.uri },
                onPlayHistory = { onPlayHistory(it, false) },
                onPlayClub = { openOrPlayClub(it) },
                onPlayItem = { onPlayItem(it, false) },
                onDetails = onDetails,
                onOpenDriveGroup = onOpenDriveGroup,
            )
        }

        if (wide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(top = statusTop + 10.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "home_title") {
                        Text(
                            "Home",
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = SmoothColors.TextMain,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                    if (showHero && heroEntry != null) {
                        item(key = "hero") { Hero() }
                    }
                    item(key = "lib_header") {
                        Spacer(Modifier.height(if (showHero && heroEntry != null) 8.dp else 0.dp))
                        LibraryHeader()
                    }
                    libraryItems(
                        library = library,
                        gridMode = gridMode,
                        columns = columns,
                        hasPermission = state.hasPermission,
                        isScanning = state.isScanning,
                        dock = dock,
                        query = query,
                        onRequestPermission = onRequestPermission,
                        onOpenFile = onOpenFile,
                        onOpenStream = onOpenStream,
                        card = { e, m -> LibCard(e, m) },
                        listCard = { e, m -> LibListRow(e, m) },
                    )
                }
                if (panelOpen) {
                    Column(
                        modifier = Modifier
                            .width(panelWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(top = statusTop + 46.dp, bottom = 96.dp),
                    ) { Panel() }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = statusTop + 10.dp,
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "home_title") {
                    Text(
                        "Home",
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                if (showHero && heroEntry != null) {
                    item(key = "hero") { Hero() }
                }
                item(key = "lib_header") {
                    Spacer(Modifier.height(if (showHero && heroEntry != null) 8.dp else 0.dp))
                    LibraryHeader()
                }
                libraryItems(
                    library = library,
                    gridMode = gridMode,
                    columns = columns,
                    hasPermission = state.hasPermission,
                    isScanning = state.isScanning,
                    dock = dock,
                    query = query,
                    onRequestPermission = onRequestPermission,
                    onOpenFile = onOpenFile,
                    onOpenStream = onOpenStream,
                    card = { e, m -> LibCard(e, m) },
                    listCard = { e, m -> LibListRow(e, m) },
                )
                if (panelOpen) {
                    item(key = "panel") {
                        Spacer(Modifier.height(8.dp))
                        Panel()
                    }
                }
            }
        }

        // Bottom-center floating filter pill bar + separate permanent side-rail toggle circle button
        if (!anySelectionMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .frostedGlass(
                            shape = CircleShape,
                            elevated = true,
                            borderColor = if (SmoothColors.isMaterial) null else Color.White.copy(alpha = 0.16f),
                            borderWidth = 0.6.dp,
                        )
                        .horizontalScroll(rememberScrollState())
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    DockFilter.entries.forEach { f ->
                        val active = dock == f
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) SmoothColors.Accent else Color.Transparent)
                                .clickable { dockName = f.name }
                                .padding(
                                    horizontal = if (width >= 640.dp) 18.dp else 13.dp,
                                    vertical = 9.dp,
                                ),
                        ) {
                            Text(
                                if (width < 420.dp && f == DockFilter.OFFLINE) "Offline"
                                else if (width < 420.dp && f == DockFilter.LOCAL) "Local"
                                else f.label,
                                fontSize = if (width >= 640.dp) 13.sp else 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                // Permanent separate circular side-rail toggle button
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .frostedGlass(
                            shape = CircleShape,
                            elevated = true,
                            accent = panelOpen,
                            borderColor = when {
                                panelOpen -> SmoothColors.AccentBorder
                                SmoothColors.isMaterial -> null
                                else -> Color.White.copy(alpha = 0.16f)
                            },
                            borderWidth = if (panelOpen) 0.9.dp else 0.6.dp,
                        )
                        .clickable { panelOpen = !panelOpen },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SmoothIcons.PanelRight,
                        contentDescription = if (panelOpen) "Close side rail" else "Open side rail",
                        tint = if (panelOpen) SmoothColors.AccentBright else SmoothColors.TextMain,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Smart contextual multi-select bar for Home Library or Continue Watching
        MultiSelectFloatingBar(
            visible = libSelectionMode,
            selectedCount = selectedLibKeys.size,
            totalCount = library.size,
            onSelectAll = { selectedLibKeys = library.map { it.key }.toSet() },
            onClearSelection = { selectedLibKeys = emptySet() },
            actions = remember(selectedLibKeys, library) {
                val chosen = library.filter { it.key in selectedLibKeys }
                val localChosen = chosen.filterIsInstance<LibEntry.Local>().map { it.item }
                val clubChosen = chosen.filterIsInstance<LibEntry.Club>().map { it.club }
                val driveHistChosen = chosen.filterIsInstance<LibEntry.DriveHist>().map { it.entry }
                buildList {
                    add(
                        MultiSelectAction(
                            label = "Queue",
                            icon = SmoothIcons.Queue,
                            accent = true,
                            onClick = {
                                when {
                                    localChosen.isNotEmpty() -> onPlayLocalQueue(localChosen)
                                    clubChosen.isNotEmpty() -> {
                                        val allIds = clubChosen.flatMap { c -> c.items.map { it.record.fileId } }
                                        val firstClub = clubChosen.first()
                                        val firstItem = firstClub.items.firstOrNull()
                                        if (firstItem != null && allIds.isNotEmpty()) {
                                            onPlayDriveFile(firstItem.record.fileId, firstClub.title, firstItem.episodeLabel.orEmpty(), allIds)
                                        }
                                    }
                                    driveHistChosen.isNotEmpty() -> onPlayHistoryQueue(driveHistChosen)
                                }
                                selectedLibKeys = emptySet()
                            },
                        ),
                    )
                    if (localChosen.isNotEmpty() || driveHistChosen.isNotEmpty()) {
                        add(
                            MultiSelectAction(
                                label = "Watchlist",
                                icon = SmoothIcons.BookmarkFilled,
                                onClick = {
                                    val uris = localChosen.map { it.uriString } + driveHistChosen.map { it.uri }
                                    viewModel.addToWatchLaterBatch(uris)
                                    selectedLibKeys = emptySet()
                                },
                            ),
                        )
                    }
                    if (localChosen.isNotEmpty() || clubChosen.isNotEmpty()) {
                        add(
                            MultiSelectAction(
                                label = "Delete",
                                icon = SmoothIcons.Delete,
                                destructive = true,
                                onClick = {
                                    if (localChosen.isNotEmpty()) onDeleteItems(localChosen)
                                    if (clubChosen.isNotEmpty()) {
                                        val ids = clubChosen.flatMap { c -> c.items.map { it.record.fileId } }
                                        graph.downloads.deleteMany(ids)
                                    }
                                    selectedLibKeys = emptySet()
                                },
                            ),
                        )
                    }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        MultiSelectFloatingBar(
            visible = cwSelectionMode,
            selectedCount = selectedCwUris.size,
            totalCount = cwEntries.size,
            onSelectAll = { selectedCwUris = cwEntries.map { it.uri }.toSet() },
            onClearSelection = { selectedCwUris = emptySet() },
            actions = remember(selectedCwUris, cwEntries) {
                val chosen = cwEntries.filter { it.uri in selectedCwUris }
                listOf(
                    MultiSelectAction(
                        label = "Queue",
                        icon = SmoothIcons.Queue,
                        accent = true,
                        onClick = {
                            onPlayHistoryQueue(chosen)
                            selectedCwUris = emptySet()
                        },
                    ),
                    MultiSelectAction(
                        label = "Watchlist",
                        icon = SmoothIcons.BookmarkFilled,
                        onClick = {
                            viewModel.addToWatchLaterBatch(selectedCwUris)
                            selectedCwUris = emptySet()
                        },
                    ),
                    MultiSelectAction(
                        label = "Remove",
                        icon = SmoothIcons.Delete,
                        destructive = true,
                        onClick = {
                            viewModel.removeFromHistoryBatch(selectedCwUris)
                            selectedCwUris = emptySet()
                        },
                    ),
                )
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Item 4: Dynamic, scrollable Downloaded Episodes flyout sheet (styled like Settings modal)
        activeClubFlyout?.let { club ->
            DownloadedEpisodesFlyoutSheet(
                club = club,
                historyByDriveId = historyByDriveId,
                driveArt = driveArt,
                onPlayEpisode = { item ->
                    activeClubFlyout = null
                    onPlayDriveFile(
                        item.record.fileId,
                        club.title,
                        item.episodeLabel.orEmpty(),
                        club.items.map { it.record.fileId },
                    )
                },
                onPlayNext = {
                    activeClubFlyout = null
                    playClub(club)
                },
                onOpenSeriesPage = club.items.firstOrNull()?.record?.groupKey?.takeIf { it.isNotBlank() }?.let { gk ->
                    {
                        activeClubFlyout = null
                        onOpenDriveGroup(gk)
                    }
                },
                onDismiss = { activeClubFlyout = null },
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.libraryItems(
    library: List<LibEntry>,
    gridMode: Boolean,
    columns: Int,
    hasPermission: Boolean,
    isScanning: Boolean,
    dock: DockFilter,
    query: String,
    onRequestPermission: () -> Unit,
    onOpenFile: () -> Unit,
    onOpenStream: () -> Unit,
    card: @Composable (LibEntry, Modifier) -> Unit,
    listCard: @Composable (LibEntry, Modifier) -> Unit,
) {
    if (library.isEmpty()) {
        item(key = "lib_empty") {
            when {
                !hasPermission && (dock == DockFilter.ALL || dock == DockFilter.LOCAL) ->
                    EmptyStateCard(
                        icon = SmoothIcons.Folder,
                        title = "Allow media access",
                        subtitle = "Grant video and audio permission so Glide can scan your library. You can also open a single file or stream anytime.",
                        primaryLabel = "Allow access",
                        onPrimary = onRequestPermission,
                        secondaryLabel = "Open file",
                        onSecondary = onOpenFile,
                        sidePad = 0.dp,
                    )
                isScanning -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = SmoothColors.Accent, strokeWidth = 3.dp)
                        Spacer(Modifier.height(14.dp))
                        Text("Scanning library…", color = Zinc400, fontSize = 14.sp)
                    }
                }
                else -> EmptyStateCard(
                    icon = SmoothIcons.Video,
                    title = if (query.isNotBlank()) "No matches" else "Nothing here yet",
                    subtitle = when {
                        query.isNotBlank() -> "Nothing matched \"$query\"."
                        dock == DockFilter.OFFLINE -> "Downloaded Drive titles will appear here for offline playback."
                        dock == DockFilter.DRIVE -> "Drive titles you watch or download will appear here."
                        else -> "Add videos to your device, open a file directly, or paste a stream URL."
                    },
                    primaryLabel = "Open file",
                    onPrimary = onOpenFile,
                    secondaryLabel = "Stream URL",
                    onSecondary = onOpenStream,
                    sidePad = 0.dp,
                )
            }
        }
        return
    }
    if (gridMode) {
        val rows = library.chunked(columns.coerceAtLeast(1))
        items(rows, key = { "row:${it.first().key}" }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { entry -> card(entry, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    } else {
        items(library, key = { "list:${it.key}" }) { entry ->
            listCard(entry, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MediaHubHero(
    entry: HistoryEntry,
    art: DriveArtInfo?,
    matched: MediaItem?,
    isWatchLater: Boolean,
    contentWidth: Dp,
    viewModel: HomeViewModel,
    onPlay: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onInfo: (() -> Unit)?,
) {
    val driveId = remember(entry.uri) { DriveHistory.fileId(entry.uri) }
    var localFrame by remember(entry.uri, entry.positionMs / 30_000L) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.uri, entry.positionMs / 30_000L) {
        if (driveId == null) {
            localFrame = viewModel.loadHeroFrame(
                uri = Uri.parse(entry.uri),
                posMs = entry.positionMs,
                durMs = entry.durationMs,
                isVideo = matched?.isVideo ?: true,
            )
        }
    }
    val title = art?.title?.takeIf { it.isNotBlank() } ?: entry.cleanTitle
    val posterUrl = TmdbImages.posterUrl(art?.posterPath)
    val backdropUrl = TmdbImages.backdropUrl(art?.backdropPath) ?: posterUrl
    val large = contentWidth >= 640.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (large) 316.dp else 292.dp)
            .frostedGlass(RoundedCornerShape(com.sunkensam.smoothplayer.ui.theme.SmoothDimens.HeroRadius)),
    ) {
        // Backdrop, crop anchored right.
        if (driveId != null) {
            TmdbArtwork(
                url = backdropUrl,
                localPath = art?.localBackdropPath ?: art?.localPosterPath,
                title = title,
                modifier = Modifier.matchParentSize(),
                alignment = Alignment.CenterEnd,
            )
        } else {
            BitmapOrPlaceholder(
                bitmap = localFrame,
                fallbackIcon = SmoothIcons.Video,
                modifier = Modifier.matchParentSize(),
            )
        }
        // Clear, balanced scrim so hero photo remains crisp and vibrant while keeping text readable.
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.62f),
                    0.50f to Color.Black.copy(alpha = 0.30f),
                    1f to Color.Black.copy(alpha = 0.04f),
                ),
            ),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.06f),
                    0.55f to Color.Black.copy(alpha = 0.16f),
                    1f to Color.Black.copy(alpha = 0.66f),
                ),
            ),
        )

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = if (large) 28.dp else 20.dp,
                    end = if (large) 28.dp else 20.dp,
                    top = 28.dp,
                    bottom = 24.dp,
                ),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (large) {
                Box(
                    modifier = Modifier
                        .width(if (contentWidth >= 1024.dp) 148.dp else 132.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(16.dp)),
                ) {
                    if (driveId != null) {
                        TmdbArtwork(
                            url = posterUrl,
                            localPath = art?.localPosterPath,
                            title = title,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        BitmapOrPlaceholder(
                            bitmap = localFrame,
                            fallbackIcon = SmoothIcons.Video,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.width(24.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "CONTINUE WATCHING",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.54.sp,
                    color = SmoothColors.AccentBright,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    title,
                    fontSize = if (large) 36.sp else 24.sp,
                    lineHeight = if (large) 40.sp else 29.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val rating = art?.rating?.takeIf { it > 0.0 }
                    if (rating != null) {
                        Icon(SmoothIcons.Star, null, tint = SmoothColors.Accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            String.format(Locale.US, "%.1f", rating),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SmoothColors.Accent,
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    val year = art?.year?.toString() ?: matched?.year
                    if (year != null) {
                        Text(year, fontSize = 13.sp, color = Zinc400)
                        Spacer(Modifier.width(12.dp))
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            when {
                                driveId != null && art?.isMovie == true -> "Movie"
                                driveId != null -> "Series"
                                entry.isExternal -> "External"
                                else -> "Local"
                            },
                            fontSize = 11.sp,
                            color = Zinc300,
                        )
                    }
                    val ep = listOfNotNull(epTagOf(entry), art?.episodeTitle?.takeIf { it.isNotBlank() })
                        .joinToString("  ")
                    if (ep.isNotBlank()) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            ep,
                            fontSize = 12.sp,
                            color = Zinc400,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val overview = art?.overview?.takeIf { it.isNotBlank() }
                if (overview != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        overview,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = Zinc300,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 560.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(SmoothColors.Accent)
                            .border(1.dp, SmoothColors.AccentBright.copy(alpha = 0.6f), CircleShape)
                            .clickable(onClick = onPlay)
                            .padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(SmoothIcons.Play, null, tint = SmoothColors.OnAccent, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (entry.finished) "Watch again" else "Play",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = SmoothColors.OnAccent,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    HeroCircle(
                        icon = if (isWatchLater) SmoothIcons.BookmarkFilled else SmoothIcons.Plus,
                        desc = if (isWatchLater) "Saved to watchlist" else "Add to watchlist",
                        active = isWatchLater,
                        onClick = onToggleWatchLater,
                    )
                    if (onInfo != null) {
                        Spacer(Modifier.width(10.dp))
                        HeroCircle(SmoothIcons.Info, "Details", active = false, onClick = onInfo)
                    }
                }
                if (entry.durationMs > 0L) {
                    Spacer(Modifier.height(18.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.widthIn(max = 448.dp),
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
                                    .fillMaxWidth(entry.progressFraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(SmoothColors.progressBrush()),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (entry.finished) "Finished"
                            else "${MediaFormat.formatDuration(entry.remainingMs)} left",
                            fontSize = 12.sp,
                            color = Zinc400,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .frostedGlass(
                shape = CircleShape,
                accent = active,
                borderColor = if (active) SmoothColors.AccentBorder else null,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = if (active) SmoothColors.AccentBright else SmoothColors.TextMain,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun LibThumb(
    entry: LibEntry,
    viewModel: HomeViewModel,
    modifier: Modifier = Modifier,
) {
    var thumb by remember(entry.key) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.key) {
        thumb = when (entry) {
            is LibEntry.Local -> viewModel.loadCardThumb(entry.item)
            else -> null
        }
    }
    Box(modifier = modifier.background(Color.Black.copy(alpha = 0.35f))) {
        when (entry) {
            is LibEntry.Local -> BitmapOrPlaceholder(
                bitmap = thumb,
                fallbackIcon = SmoothIcons.Video,
                modifier = Modifier.fillMaxSize(),
            )
            is LibEntry.Club -> TmdbArtwork(
                url = TmdbImages.backdropUrl(entry.club.backdropPath)
                    ?: TmdbImages.posterUrl(entry.club.posterPath),
                localPath = entry.club.localBackdropPath ?: entry.club.localPosterPath,
                title = entry.club.title,
                modifier = Modifier.fillMaxSize(),
            )
            is LibEntry.DriveHist -> TmdbArtwork(
                url = TmdbImages.stillUrl(entry.art?.episodeStillPath)
                    ?: TmdbImages.backdropUrl(entry.art?.backdropPath)
                    ?: TmdbImages.posterUrl(entry.art?.posterPath),
                localPath = entry.art?.localBackdropPath ?: entry.art?.localPosterPath,
                title = entry.title,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun BadgePill(text: String, accent: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (accent) SmoothColors.Accent else Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (accent) SmoothColors.OnAccent else Color.White,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaHubLibCard(
    entry: LibEntry,
    history: HistoryEntry?,
    isWatchLater: Boolean,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    viewModel: HomeViewModel,
    modifier: Modifier = Modifier,
    listMode: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onMore: () -> Unit,
) {
    val durationMs = when (entry) {
        is LibEntry.Local -> entry.item.durationMs
        is LibEntry.DriveHist -> entry.entry.durationMs
        is LibEntry.Club -> 0L
    }
    val meta = when (entry) {
        is LibEntry.Local -> listOfNotNull(
            MediaFormat.formatDuration(entry.item.durationMs).takeIf { it.isNotBlank() },
            MediaFormat.formatSize(entry.item.sizeBytes).takeIf { it.isNotBlank() },
        ).joinToString(" • ")
        is LibEntry.Club -> listOfNotNull(
            entry.club.seasonLabel,
            MediaFormat.formatSize(entry.club.totalSizeBytes).takeIf { it.isNotBlank() },
        ).joinToString(" • ")
        is LibEntry.DriveHist -> listOfNotNull(
            epTagOf(entry.entry),
            MediaFormat.formatDuration(entry.entry.durationMs).takeIf { it.isNotBlank() },
        ).joinToString(" • ")
    }
    val shape = RoundedCornerShape(16.dp)
    if (listMode) {
        Row(
            modifier = modifier
                .frostedGlass(
                    shape = shape,
                    accent = isSelected,
                    borderColor = if (isSelected) SmoothColors.Accent else null,
                    borderWidth = if (isSelected) 1.5.dp else 1.dp,
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                SelectionCheckBadge(selected = isSelected)
                Spacer(Modifier.width(10.dp))
            }
            Box {
                LibThumb(
                    entry,
                    viewModel,
                    Modifier.width(64.dp).height(40.dp).clip(RoundedCornerShape(10.dp)),
                )
                if (history?.finished == true) {
                    Box(Modifier.align(Alignment.TopStart).padding(4.dp)) { BadgePill("Watched", accent = true) }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SmoothColors.TextMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(SmoothIcons.Tv, null, tint = Zinc500, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(meta, fontSize = 12.sp, color = Zinc400, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SmoothIcons.MoreHoriz, "More options", tint = Zinc400, modifier = Modifier.size(20.dp))
            }
        }
        return
    }
    Column(
        modifier = modifier
            .frostedGlass(
                shape = shape,
                accent = isSelected,
                borderColor = if (isSelected) SmoothColors.Accent else null,
                borderWidth = if (isSelected) 1.5.dp else 1.dp,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            LibThumb(entry, viewModel, Modifier.fillMaxSize())
            if (selectionMode) {
                SelectionCheckBadge(
                    selected = isSelected,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
            } else if (history?.finished == true) {
                Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { BadgePill("Watched", accent = true) }
            } else if (entry is LibEntry.Club) {
                Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { BadgePill(entry.club.countLabel, accent = true) }
            }
            if (isWatchLater) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SmoothIcons.BookmarkFilled, null, tint = SmoothColors.AccentBright, modifier = Modifier.size(13.dp))
                }
            }
            val dur = MediaFormat.formatDuration(durationMs)
            if (dur.isNotBlank()) {
                Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) { BadgePill(dur) }
            }
            if (history != null && history.progressFraction > 0.02f && !history.finished) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(history.progressFraction)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(listOf(SmoothColors.BarFrom, SmoothColors.BarTo)),
                            ),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SmoothColors.TextMain,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(SmoothIcons.Tv, null, tint = Zinc500, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(meta, fontSize = 12.sp, color = Zinc400, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SmoothIcons.MoreHoriz, "More options", tint = Zinc400, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun PanelSectionHeader(
    title: String,
    trailing: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(SmoothColors.Accent),
        )
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SmoothColors.TextMain)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun CollapsePill(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .frostedGlass(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text("Collapse", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SmoothColors.TextMain)
    }
}

@Composable
private fun PanelDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .background(SmoothColors.Divider),
    )
}

@Composable
private fun HistoryThumb(
    entry: HistoryEntry,
    art: DriveArtInfo?,
    matched: MediaItem?,
    viewModel: HomeViewModel,
    modifier: Modifier = Modifier,
) {
    val driveId = remember(entry.uri) { DriveHistory.fileId(entry.uri) }
    var thumb by remember(entry.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.uri) {
        if (driveId == null) {
            thumb = if (matched != null) viewModel.loadCardThumb(matched)
            else viewModel.loadHeroFrame(Uri.parse(entry.uri), entry.positionMs, entry.durationMs, true)
        }
    }
    Box(modifier = modifier.background(SmoothColors.CardElevated)) {
        if (driveId != null) {
            TmdbArtwork(
                url = TmdbImages.stillUrl(art?.episodeStillPath)
                    ?: TmdbImages.backdropUrl(art?.backdropPath)
                    ?: TmdbImages.posterUrl(art?.posterPath),
                localPath = art?.localBackdropPath ?: art?.localPosterPath,
                title = art?.title?.takeIf { it.isNotBlank() } ?: entry.cleanTitle,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            BitmapOrPlaceholder(
                bitmap = thumb,
                fallbackIcon = SmoothIcons.Video,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaHubPanel(
    modifier: Modifier = Modifier,
    showCw: Boolean,
    showDownloaded: Boolean,
    showRecent: Boolean,
    cwEntries: List<HistoryEntry>,
    selectedHeroUri: String?,
    clubs: List<DownloadClub>,
    historyByDriveId: Map<String, HistoryEntry>,
    historyMap: Map<String, HistoryEntry>,
    driveArt: Map<String, DriveArtInfo>,
    allItems: List<MediaItem>,
    recentLocal: List<MediaItem>,
    recentDrive: List<HistoryEntry>,
    useDriveRecent: Boolean,
    recentUnwatched: Boolean,
    onRecentTab: (Boolean) -> Unit,
    viewModel: HomeViewModel,
    onCollapse: () -> Unit,
    cwSelectionMode: Boolean = false,
    selectedCwUris: Set<String> = emptySet(),
    onToggleCwSelect: (HistoryEntry) -> Unit = {},
    onSelectHero: (HistoryEntry) -> Unit,
    onPlayHistory: (HistoryEntry) -> Unit,
    onPlayClub: (DownloadClub) -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onDetails: (MediaItem) -> Unit,
    onOpenDriveGroup: (String) -> Unit,
) {
    val shape = RoundedCornerShape(if (SmoothColors.isMaterial) 24.dp else 22.dp)
    var firstSection = true
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (SmoothColors.isMaterial) {
                    Modifier.clip(shape).background(SmoothColors.PanelBg, shape)
                } else {
                    Modifier.frostedGlass(shape, elevated = false)
                },
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (showCw) {
            firstSection = false
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelSectionHeader("Continue Watching") {
                    val active = cwEntries.count { !it.finished }
                    Text(
                        "$active active",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SmoothColors.AccentBright,
                    )
                    Spacer(Modifier.width(8.dp))
                    CollapsePill(onCollapse)
                }
                if (cwEntries.isEmpty()) {
                    Text("Nothing in progress yet.", fontSize = 12.sp, color = Zinc500)
                }
                cwEntries.take(5).forEach { entry ->
                    val art = DriveHistory.fileId(entry.uri)?.let { driveArt[it] }
                    val isCwSelected = entry.uri in selectedCwUris
                    val selected = if (cwSelectionMode) isCwSelected else entry.uri == selectedHeroUri
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) SmoothColors.AccentSoft else Color.Transparent,
                            )
                            .border(
                                if (isCwSelected) 1.5.dp else 1.dp,
                                if (isCwSelected) SmoothColors.Accent
                                else if (selected) SmoothColors.AccentBorder
                                else Color.Transparent,
                                RoundedCornerShape(16.dp),
                            )
                            .combinedClickable(
                                onClick = {
                                    if (cwSelectionMode) onToggleCwSelect(entry)
                                    else onSelectHero(entry)
                                },
                                onLongClick = { onToggleCwSelect(entry) },
                            )
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (cwSelectionMode) {
                            SelectionCheckBadge(selected = isCwSelected)
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(
                            modifier = Modifier
                                .width(96.dp)
                                .height(56.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        ) {
                            HistoryThumb(
                                entry = entry,
                                art = art,
                                matched = allItems.firstOrNull { it.uriString == entry.uri },
                                viewModel = viewModel,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (entry.durationMs > 0L && !entry.finished) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .background(Color.White.copy(alpha = 0.15f)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(entry.progressFraction)
                                            .fillMaxHeight()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(SmoothColors.BarFrom, SmoothColors.BarTo),
                                                ),
                                            ),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                art?.title?.takeIf { it.isNotBlank() } ?: entry.cleanTitle,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SmoothColors.TextMain,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                listOfNotNull(
                                    epTagOf(entry),
                                    art?.episodeTitle?.takeIf { it.isNotBlank() },
                                    when {
                                        entry.finished -> "Watched"
                                        entry.durationMs > 0L ->
                                            "${MediaFormat.formatDuration(entry.remainingMs)} left"
                                        else -> null
                                    },
                                ).joinToString("  •  ").ifBlank { "Started" },
                                fontSize = 11.sp,
                                color = Zinc400,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent)
                                .clickable { onPlayHistory(entry) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                SmoothIcons.Play,
                                contentDescription = "Play",
                                tint = SmoothColors.OnAccent,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showDownloaded) {
            if (!firstSection) PanelDivider()
            val collapseHere = firstSection
            firstSection = false
            val moviesBytes = clubs.filter { it.isMovie }.sumOf { it.totalSizeBytes }
            val seriesBytes = clubs.filter { !it.isMovie }.sumOf { it.totalSizeBytes }
            val totalBytes = moviesBytes + seriesBytes
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PanelSectionHeader("Downloaded") {
                    Text(
                        gbText(totalBytes),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.AccentBright,
                    )
                    if (collapseHere) {
                        Spacer(Modifier.width(8.dp))
                        CollapsePill(onCollapse)
                    }
                }
                // Storage mix: Movies (theme gradient) vs Series (sky).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape).background(
                            Brush.horizontalGradient(listOf(SmoothColors.BarFrom, SmoothColors.BarTo)),
                        ),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Movies ${gbText(moviesBytes)}", fontSize = 11.sp, color = Zinc400)
                    Spacer(Modifier.width(14.dp))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(SkyBar))
                    Spacer(Modifier.width(6.dp))
                    Text("Series ${gbText(seriesBytes)}", fontSize = 11.sp, color = Zinc400)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.TrackBg),
                ) {
                    if (totalBytes > 0L) {
                        Row(Modifier.fillMaxSize()) {
                            if (moviesBytes > 0L) {
                                Box(
                                    Modifier
                                        .weight(moviesBytes.toFloat())
                                        .fillMaxHeight()
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(SmoothColors.BarFrom, SmoothColors.BarTo),
                                            ),
                                        ),
                                )
                            }
                            if (seriesBytes > 0L) {
                                Box(
                                    Modifier
                                        .weight(seriesBytes.toFloat())
                                        .fillMaxHeight()
                                        .background(SkyBar),
                                )
                            }
                        }
                    }
                }
                if (clubs.isEmpty()) {
                    Text("No downloads yet.", fontSize = 12.sp, color = Zinc500)
                }
                clubs.take(10).forEach { club ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onPlayClub(club) }
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(64.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        ) {
                            TmdbArtwork(
                                url = TmdbImages.posterUrl(club.posterPath),
                                localPath = club.localPosterPath,
                                title = club.title,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                club.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SmoothColors.TextMain,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                listOfNotNull(
                                    club.seasonLabel.takeIf { !club.isMovie },
                                    MediaFormat.formatSize(club.totalSizeBytes)
                                        .takeIf { it.isNotBlank() },
                                ).joinToString(" • "),
                                fontSize = 11.sp,
                                color = Zinc400,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(SmoothColors.AccentSoft)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    club.countLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SmoothColors.AccentBright,
                                    maxLines = 1,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent)
                                .clickable { onPlayClub(club) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                SmoothIcons.Play,
                                contentDescription = "Play offline",
                                tint = SmoothColors.OnAccent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showRecent) {
            if (!firstSection) PanelDivider()
            val collapseHere = firstSection
            firstSection = false
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelSectionHeader("Recently Added") {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SmoothColors.TrackBg)
                            .border(1.dp, SmoothColors.GlassBorder, CircleShape)
                            .padding(3.dp),
                    ) {
                        listOf(false to "All", true to "Unwatched").forEach { (unwatched, label) ->
                            val active = recentUnwatched == unwatched
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (active) SmoothColors.Accent else Color.Transparent,
                                    )
                                    .clickable { onRecentTab(unwatched) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                                )
                            }
                        }
                    }
                    if (collapseHere) {
                        Spacer(Modifier.width(8.dp))
                        CollapsePill(onCollapse)
                    }
                }
                if (useDriveRecent) {
                    if (recentDrive.isEmpty()) {
                        Text("No Drive titles yet.", fontSize = 12.sp, color = Zinc500)
                    }
                    recentDrive.forEach { entry ->
                        val art = DriveHistory.fileId(entry.uri)?.let { driveArt[it] }
                        RecentRow(
                            title = art?.title?.takeIf { it.isNotBlank() } ?: entry.cleanTitle,
                            durationMs = entry.durationMs,
                            watched = entry.finished,
                            meta = listOfNotNull(
                                epTagOf(entry),
                                MediaFormat.formatDuration(entry.durationMs)
                                    .takeIf { it.isNotBlank() },
                            ).joinToString(" • "),
                            thumb = { m ->
                                HistoryThumb(entry, art, null, viewModel, m)
                            },
                            onClick = { onPlayHistory(entry) },
                            onMore = {
                                val gk = art?.groupKey.orEmpty()
                                if (gk.isNotBlank()) onOpenDriveGroup(gk) else onPlayHistory(entry)
                            },
                        )
                    }
                } else {
                    if (recentLocal.isEmpty()) {
                        Text("No local videos yet.", fontSize = 12.sp, color = Zinc500)
                    }
                    recentLocal.forEach { item ->
                        RecentRow(
                            title = item.cleanTitle,
                            durationMs = item.durationMs,
                            watched = historyMap[item.uriString]?.finished == true,
                            meta = listOfNotNull(
                                MediaFormat.formatDuration(item.durationMs)
                                    .takeIf { it.isNotBlank() },
                                MediaFormat.formatSize(item.sizeBytes).takeIf { it.isNotBlank() },
                            ).joinToString(" • "),
                            thumb = { m ->
                                var thumb by remember(item.uriString) {
                                    mutableStateOf<Bitmap?>(null)
                                }
                                LaunchedEffect(item.uriString) {
                                    thumb = viewModel.loadCardThumb(item)
                                }
                                BitmapOrPlaceholder(
                                    bitmap = thumb,
                                    fallbackIcon = SmoothIcons.Video,
                                    modifier = m,
                                )
                            },
                            onClick = { onPlayItem(item) },
                            onMore = { onDetails(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentRow(
    title: String,
    durationMs: Long,
    watched: Boolean,
    meta: String,
    thumb: @Composable (Modifier) -> Unit,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(96.dp)
                .height(56.dp)
                .clip(RoundedCornerShape(12.dp)),
        ) {
            thumb(Modifier.fillMaxSize())
            val dur = MediaFormat.formatDuration(durationMs)
            if (dur.isNotBlank()) {
                Box(Modifier.align(Alignment.BottomEnd).padding(5.dp)) { BadgePill(dur) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = SmoothColors.TextMain,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (watched) {
                    BadgePill("Watched", accent = true)
                    Spacer(Modifier.width(6.dp))
                }
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        fontSize = 11.sp,
                        color = Zinc400,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Box(
            modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onMore),
            contentAlignment = Alignment.Center,
        ) {
            Icon(SmoothIcons.MoreVert, "Details", tint = Zinc400, modifier = Modifier.size(18.dp))
        }
    }
}


/**
 * Dynamic, scrollable flyout sheet (matching the Settings modal style) shown when
 * tapping a downloaded series card (e.g. The Office) on the Home screen.
 * Lists every downloaded episode with its file size, watched progress bar, and play button.
 */
@Composable
private fun DownloadedEpisodesFlyoutSheet(
    club: DownloadClub,
    historyByDriveId: Map<String, HistoryEntry>,
    driveArt: Map<String, DriveArtInfo>,
    onPlayEpisode: (com.sunkensam.smoothplayer.data.drive.DownloadedItem) -> Unit,
    onPlayNext: () -> Unit,
    onOpenSeriesPage: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.56f).dp.coerceIn(220.dp, 520.dp)
    SmoothSheetContainer(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            // Header: Show poster + title + season/episode count/total size + Play Next button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(78.dp)
                        .clip(RoundedCornerShape(12.dp)),
                ) {
                    TmdbArtwork(
                        url = TmdbImages.posterUrl(club.posterPath) ?: TmdbImages.backdropUrl(club.backdropPath),
                        localPath = club.localPosterPath ?: club.localBackdropPath,
                        title = club.title,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = club.title,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = SmoothColors.TextMain,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = listOfNotNull(
                            club.seasonLabel,
                            club.countLabel,
                            MediaFormat.formatSize(club.totalSizeBytes).takeIf { it.isNotBlank() },
                        ).joinToString(" • "),
                        fontSize = 12.sp,
                        color = SmoothColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SmoothColors.Accent)
                                .clickable(onClick = onPlayNext)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(SmoothIcons.Play, null, tint = SmoothColors.OnAccent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Play next", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SmoothColors.OnAccent)
                        }
                        if (onOpenSeriesPage != null) {
                            Box(
                                modifier = Modifier
                                    .frostedGlass(CircleShape)
                                    .clickable(onClick = onOpenSeriesPage)
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text("Series details", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = SmoothColors.TextMain)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(SmoothColors.Divider),
            )
            Spacer(Modifier.height(12.dp))

            // Dynamic height, scrollable episode list
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxListHeight),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(club.items, key = { "dl_ep:${it.record.fileId}" }) { item ->
                    val hist = historyByDriveId[item.record.fileId]
                    val art = driveArt[item.record.fileId]
                    val epLabel = item.episodeLabel
                    val epName = art?.episodeTitle?.takeIf { it.isNotBlank() }
                        ?: MediaFormat.cleanTitle(item.record.name)
                    val displayTitle = if (!epLabel.isNullOrBlank() && !epName.contains(epLabel, ignoreCase = true)) {
                        "$epLabel • $epName"
                    } else {
                        epName
                    }
                    val sizeText = MediaFormat.formatSize(item.record.sizeBytes)
                    val progress = when {
                        hist?.finished == true -> 1f
                        hist != null && hist.durationMs > 0L -> hist.progressFraction
                        else -> 0f
                    }
                    val statusText = when {
                        hist?.finished == true -> "Watched"
                        hist != null && hist.durationMs > 0L && hist.positionMs > 5_000L ->
                            "${MediaFormat.formatDuration(hist.remainingMs)} left"
                        else -> "Unwatched"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlass(RoundedCornerShape(16.dp), elevated = true)
                            .clickable { onPlayEpisode(item) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayTitle,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SmoothColors.TextMain,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (sizeText.isNotBlank()) {
                                    Text(sizeText, fontSize = 11.sp, color = SmoothColors.TextSecondary)
                                    Text(" • ", fontSize = 11.sp, color = SmoothColors.TextTertiary)
                                }
                                Text(
                                    text = statusText,
                                    fontSize = 11.sp,
                                    fontWeight = if (hist?.finished == true) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (hist?.finished == true) SmoothColors.AccentBright else SmoothColors.TextSecondary,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            // Episode playback progress bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(SmoothColors.TrackBg),
                            ) {
                                if (progress > 0.005f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(SmoothColors.progressBrush()),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent)
                                .clickable { onPlayEpisode(item) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = SmoothIcons.Play,
                                contentDescription = "Play $displayTitle",
                                tint = SmoothColors.OnAccent,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
