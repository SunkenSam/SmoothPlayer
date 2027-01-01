package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.SmoothPlayerApp
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.data.drive.DriveFolderNode
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import com.sunkensam.smoothplayer.data.drive.DriveHistory
import com.sunkensam.smoothplayer.data.drive.DriveParser
import com.sunkensam.smoothplayer.data.drive.LibraryTitleGroup
import com.sunkensam.smoothplayer.data.drive.MovieLibraryGroup
import com.sunkensam.smoothplayer.data.drive.SelectedFolder
import com.sunkensam.smoothplayer.data.drive.ShowTitleGroup
import com.sunkensam.smoothplayer.data.drive.TmdbMatch
import com.sunkensam.smoothplayer.data.drive.TmdbSearchResult
import com.sunkensam.smoothplayer.data.drive.downloadMetaByFileId
import com.sunkensam.smoothplayer.data.drive.toDriveHistoryEntry
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.home.AppRoute
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Integration host for the Drive tab screens. Navigation route is owned by
 * [com.sunkensam.smoothplayer.ui.home.HomeViewModel]'s saveable back stack
 * so Back and rotation preserve the exact Drive screen and season.
 * DownloadsScreen is hosted at top level in MainActivity.
 */
@Composable
fun DriveHostScreen(
    currentRoute: AppRoute,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    onReplaceTop: (AppRoute) -> Unit,
    onPlayDriveFile: (fileId: String, title: String, episodeLabel: String, queueFileIds: List<String>) -> Unit,
    onSelectTab: (HomeTab) -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    showBellBadge: Boolean = false,
    onBellClick: () -> Unit = {},
    activeDownloadCount: Int = 0,
    downloadProgress: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as SmoothPlayerApp
    val graph = remember { DriveGraph.get(context) }
    val scope = rememberCoroutineScope()

    val index by graph.library.index.collectAsStateWithLifecycle()
    val scanState by graph.library.scanState.collectAsStateWithLifecycle()
    val settings by graph.settingsStore.settings.collectAsStateWithLifecycle()
    val downloadsList by graph.downloads.downloads.collectAsStateWithLifecycle()
    val historyEntries by app.historyStore.entries.collectAsStateWithLifecycle()
    val watchLater by app.historyStore.watchLater.collectAsStateWithLifecycle()

    var groups by remember { mutableStateOf<List<LibraryTitleGroup>>(emptyList()) }
    var matches by remember { mutableStateOf<Map<String, TmdbMatch>>(emptyMap()) }
    var reMatchGroup by remember { mutableStateOf<LibraryTitleGroup?>(null) }
    var reMatchResults by remember { mutableStateOf<List<TmdbSearchResult>>(emptyList()) }
    var reMatchSearching by remember { mutableStateOf(false) }
    var reMatchSearchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var availableFolders by remember { mutableStateOf<List<DriveFolderNode>>(emptyList()) }
    var matchTick by remember { mutableStateOf(0) }

    // Library assembly: parse on IO, match in background, refresh UI matches.
    // Matching runs inside this effect (not a detached composition-scope
    // launch) so restarts cancel stale runs instead of racing them.
    LaunchedEffect(index, settings.selectedFolders, matchTick) {
        val parsed = withContext(Dispatchers.Default) {
            DriveParser.parse(index, settings.selectedFolders, graph.overrides.all())
        }
        groups = parsed.groups
        matches = withContext(Dispatchers.IO) { graph.matcher.matchesFor(parsed.groups) }
        if (parsed.groups.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                graph.matcher.matchLibrary(parsed.groups)
                val refreshed = graph.matcher.matchesFor(parsed.groups)
                withContext(Dispatchers.Main) { matches = refreshed }
            }
        }
    }

    // First entry: scan if signed in and folders selected.
    LaunchedEffect(Unit) {
        if (settings.selectedFolders.isNotEmpty()) {
            scope.launch(Dispatchers.IO) { graph.library.scan() }
        }
    }

    val filesById = remember(index) { index.associateBy { it.fileId } }
    val downloads = remember(downloadsList) { downloadsList.associateBy { it.fileId } }
    val driveHistory = remember(historyEntries, groups) {
        val groupByFile = mutableMapOf<String, String>()
        groups.forEach { g ->
            when (g) {
                is ShowTitleGroup -> g.seasons.values.flatten().forEach { slot ->
                    (listOf(slot.primaryFileId) + slot.variantFileIds).forEach { groupByFile[it] = g.groupKey }
                }
                is MovieLibraryGroup -> (g.fileIdsInPlayOrder + g.variantFileIds)
                    .forEach { groupByFile[it] = g.groupKey }
            }
        }
        historyEntries.mapNotNull { e ->
            val fid = DriveHistory.fileId(e.uri) ?: return@mapNotNull null
            e.toDriveHistoryEntry(groupKey = groupByFile[fid].orEmpty())
        }
    }
    val historyByFileId = remember(driveHistory) { driveHistory.associateBy { it.fileId } }

    fun queueFor(group: LibraryTitleGroup?): List<String> = when (group) {
        is ShowTitleGroup -> group.seasons.toSortedMap().values.flatten()
            .map { it.primaryFileId }
        is MovieLibraryGroup -> group.fileIdsInPlayOrder
        else -> emptyList()
    }

    fun play(fileId: String, title: String, label: String, group: LibraryTitleGroup?) {
        onPlayDriveFile(fileId, title, label, queueFor(group).ifEmpty { listOf(fileId) })
    }

    fun download(fileIds: List<String>) {
        // Stamp series/season grouping metadata (including backdropPath) at enqueue time.
        val metaByFileId = downloadMetaByFileId(groups, matches)
        fileIds.forEach { id ->
            filesById[id]?.let {
                graph.downloads.enqueue(it, settings.downloadsWifiOnly, metaByFileId[id])
            }
        }
    }

    fun markWatched(fileIds: List<String>, watched: Boolean) {
        fileIds.forEach { id ->
            val file = filesById[id] ?: return@forEach
            val duration = file.durationMs ?: 0L
            app.historyStore.recordPlayback(
                uri = DriveHistory.uri(id),
                title = file.name,
                positionMs = if (watched) duration else 0L,
                durationMs = duration,
                folder = file.ancestorSegments.lastOrNull().orEmpty(),
                isExternal = true,
            )
        }
    }

    fun loadFolders() {
        scope.launch(Dispatchers.IO) {
            try {
                val out = mutableListOf<DriveFolderNode>()
                var frontier = listOf("root" to emptyList<String>())
                var depth = 0
                while (frontier.isNotEmpty() && depth < 3 && out.size < 400) {
                    val next = mutableListOf<Pair<String, List<String>>>()
                    for ((parentId, ancestors) in frontier) {
                        val children = graph.library.listFolders(parentId, ancestors)
                        out += children
                        children.forEach { next += it.id to (ancestors + it.name) }
                        if (out.size >= 400) break
                    }
                    frontier = next
                    depth++
                }
                val deduped = out.distinctBy { it.id }
                withContext(Dispatchers.Main) { availableFolders = deduped }
            } catch (_: Exception) {
                // Picker shows its empty state; settings shows auth state.
            }
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute == AppRoute.FolderPicker && availableFolders.isEmpty()) {
            loadFolders()
        }
    }

    Box(modifier.fillMaxSize().then(if (SmoothColors.isMaterial) Modifier.background(SmoothColors.HomeBg) else Modifier)) {
        when (currentRoute) {
            AppRoute.FolderPicker -> FolderPickerScreen(
                availableFolders = availableFolders,
                selected = settings.selectedFolders,
                scanState = scanState,
                onToggleFolder = { node, checked ->
                    val current = settings.selectedFolders
                    val next = if (checked) {
                        (current + SelectedFolder(node.id, node.name, node.ancestorSegments))
                            .distinctBy { it.id }
                    } else {
                        current.filterNot { it.id == node.id }
                    }
                    graph.settingsStore.setSelectedFolders(next)
                },
                onDone = {
                    onBack()
                    scope.launch(Dispatchers.IO) { graph.library.scan(force = true) }
                },
                onBack = onBack,
            )
            AppRoute.DriveSettings -> Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIconAction(
                        icon = SmoothIcons.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        background = SmoothColors.GlassFill,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Drive Settings",
                        color = SmoothColors.TextMain,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                DriveSettingsSection(onOpenFolderPicker = {
                    loadFolders()
                    onNavigate(AppRoute.FolderPicker)
                })
            }
            is AppRoute.DriveDetail -> {
                val group = groups.firstOrNull { it.groupKey == currentRoute.groupKey }
                if (group == null) {
                    if (groups.isNotEmpty()) {
                        LaunchedEffect(currentRoute.groupKey, groups.size) {
                            onReplaceTop(AppRoute.Tab(HomeTab.DRIVE))
                        }
                    }
                } else {
                    val savedKey = "drive-group:${group.groupKey}"
                    when (group) {
                        is ShowTitleGroup -> SeriesDetailScreen(
                            group = group,
                            match = matches[group.groupKey],
                            seasonMeta = remember(group.groupKey, matchTick, matches) {
                                graph.matcher.seasonMeta(group)
                            },
                            filesById = filesById,
                            downloads = downloads,
                            historyByFileId = historyByFileId,
                            isSaved = savedKey in watchLater,
                            onBack = onBack,
                            onPlayFile = { id, t, l -> play(id, t, l, group) },
                            onDownloadFiles = { download(it) },
                            onMarkWatched = { ids, watched -> markWatched(ids, watched) },
                            onToggleSaved = { app.historyStore.toggleWatchLater(savedKey) },
                            onReMatch = { reMatchGroup = group; reMatchResults = emptyList() },
                        )
                        is MovieLibraryGroup -> MovieDetailScreen(
                            group = group,
                            match = matches[group.groupKey],
                            filesById = filesById,
                            downloads = downloads,
                            historyByFileId = historyByFileId,
                            isSaved = savedKey in watchLater,
                            onBack = onBack,
                            onPlayFile = { id, t, l -> play(id, t, l, group) },
                            onDownloadFiles = { download(it) },
                            onToggleSaved = { app.historyStore.toggleWatchLater(savedKey) },
                            onReMatch = { reMatchGroup = group; reMatchResults = emptyList() },
                        )
                    }
                }
            }
            else -> DriveHomeScreen(
                groups = groups,
                matches = matches,
                downloads = downloads,
                history = driveHistory,
                scanState = scanState,
                onOpenGroup = { onNavigate(AppRoute.DriveDetail(it.groupKey)) },
                onPlayFile = { fileId, title, label ->
                    play(fileId, title, label, groups.firstOrNull { g ->
                        queueFor(g).contains(fileId)
                    })
                },
                onOpenFolderPicker = {
                    loadFolders()
                    onNavigate(AppRoute.FolderPicker)
                },
                onOpenSettings = { onNavigate(AppRoute.DriveSettings) },
                onOpenDownloads = onOpenDownloads,
                onSelectTab = onSelectTab,
                showBellBadge = showBellBadge,
                onBellClick = onBellClick,
                activeDownloadCount = activeDownloadCount,
                downloadProgress = downloadProgress,
                episodeMeta = { groupKey, season, episode ->
                    graph.matcher.episodeMeta(groupKey, season, episode)
                },
                onPlayDriveQueue = { fileIds, title ->
                    val firstId = fileIds.firstOrNull() ?: return@DriveHomeScreen
                    onPlayDriveFile(firstId, title, "", fileIds)
                },
                onRemoveContinueWatching = { fileIds ->
                    app.historyStore.removeEntries(fileIds.map { DriveHistory.uri(it) })
                },
                onMarkWatchedFiles = { fileIds, watched ->
                    markWatched(fileIds, watched)
                },
                onDownloadFiles = { fileIds ->
                    download(fileIds)
                },
            )
        }
    }

    reMatchGroup?.let { group ->
        ReMatchSheet(
            group = group,
            currentMatch = matches[group.groupKey],
            results = reMatchResults,
            isSearching = reMatchSearching,
            onSearch = { query, mediaType ->
                reMatchSearchJob?.cancel()
                reMatchSearching = true
                reMatchSearchJob = scope.launch(Dispatchers.IO) {
                    val results = graph.matcher.searchForRematch(query, mediaType)
                    withContext(Dispatchers.Main) {
                        reMatchResults = results
                        reMatchSearching = false
                    }
                }
            },
            onPick = { result ->
                reMatchSearchJob?.cancel()
                reMatchSearching = false
                scope.launch(Dispatchers.IO) {
                    graph.matcher.applyManualMatch(group, result)
                    withContext(Dispatchers.Main) {
                        reMatchGroup = null
                        matchTick++
                    }
                }
            },
            onSeasonOffset = { season, offset ->
                (group as? ShowTitleGroup)?.let { show ->
                    scope.launch(Dispatchers.IO) {
                        graph.matcher.applySeasonOffset(show, season, offset)
                        withContext(Dispatchers.Main) { matchTick++ }
                    }
                }
            },
            onDismiss = {
                reMatchSearchJob?.cancel()
                reMatchSearching = false
                reMatchGroup = null
            },
        )
    }
}
