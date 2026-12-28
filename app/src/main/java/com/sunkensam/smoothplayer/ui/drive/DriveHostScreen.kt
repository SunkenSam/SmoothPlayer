package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import com.sunkensam.smoothplayer.data.drive.TmdbMediaType
import com.sunkensam.smoothplayer.data.drive.TmdbSearchResult
import com.sunkensam.smoothplayer.data.drive.toDriveHistoryEntry
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface DriveRoute {
    data object Home : DriveRoute
    data object Picker : DriveRoute
    data object Settings : DriveRoute
    data object Downloads : DriveRoute
    data class Detail(val groupKey: String) : DriveRoute
}

/**
 * Integration host (Asterion): assembles parser + matcher over the landed
 * Drive data layer and routes Anvil's screens. Playback, downloads,
 * watch-later and mark-watched are wired to the real stores here.
 */
@Composable
fun DriveHostScreen(
    onPlayDriveFile: (fileId: String, title: String, episodeLabel: String, queueFileIds: List<String>) -> Unit,
    onExit: () -> Unit,
    onSelectTab: (HomeTab) -> Unit = {},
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

    var route by remember { mutableStateOf<DriveRoute>(DriveRoute.Home) }
    var groups by remember { mutableStateOf<List<LibraryTitleGroup>>(emptyList()) }
    var matches by remember { mutableStateOf<Map<String, TmdbMatch>>(emptyMap()) }
    var reMatchGroup by remember { mutableStateOf<LibraryTitleGroup?>(null) }
    var reMatchResults by remember { mutableStateOf<List<TmdbSearchResult>>(emptyList()) }
    var reMatchSearching by remember { mutableStateOf(false) }
    var availableFolders by remember { mutableStateOf<List<DriveFolderNode>>(emptyList()) }
    var matchTick by remember { mutableStateOf(0) }

    // Library assembly: parse on IO, match in background, refresh UI matches.
    LaunchedEffect(index, settings.selectedFolders, matchTick) {
        val parsed = withContext(Dispatchers.Default) {
            DriveParser.parse(index, settings.selectedFolders, graph.overrides.all())
        }
        groups = parsed.groups
        matches = withContext(Dispatchers.IO) { graph.matcher.matchesFor(parsed.groups) }
        if (parsed.groups.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                graph.matcher.matchLibrary(parsed.groups)
                val refreshed = graph.matcher.matchesFor(parsed.groups)
                withContext(Dispatchers.Main) { matches = refreshed }
            }
        }
    }

    // First entry: scan if signed in and folders selected but index empty/stale.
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
        // Stamp series/season grouping metadata at enqueue time so the
        // completed downloads club correctly on the Home page.
        val metaByFileId = com.sunkensam.smoothplayer.data.drive
            .downloadMetaByFileId(groups, matches)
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
            if (!watched) app.historyStore.savePosition(DriveHistory.uri(id), 0L, duration)
        }
    }

    fun loadFolders() {
        scope.launch(Dispatchers.IO) {
            try {
                val out = mutableListOf<DriveFolderNode>()
                // BFS from My Drive root, depth 3, capped — enough to pick
                // branch/show folders without walking the whole Drive.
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

    Box(modifier.fillMaxSize().background(SmoothColors.HomeBg)) {
        when (val r = route) {
            DriveRoute.Home -> DriveHomeScreen(
                groups = groups,
                matches = matches,
                downloads = downloads,
                history = driveHistory,
                scanState = scanState,
                onOpenGroup = { route = DriveRoute.Detail(it.groupKey) },
                onPlayFile = { fileId, title, label ->
                    play(fileId, title, label, groups.firstOrNull { g ->
                        queueFor(g).contains(fileId)
                    })
                },
                onOpenFolderPicker = { loadFolders(); route = DriveRoute.Picker },
                onOpenSettings = { route = DriveRoute.Settings },
                onOpenDownloads = { route = DriveRoute.Downloads },
                onSelectTab = onSelectTab,
            )
            DriveRoute.Downloads -> {
                // Host-joined library context for download rows: group
                // title + TMDB title cover per file, when known.
                val titleByFileId = remember(groups, matches) {
                    val out = mutableMapOf<String, String>()
                    groups.forEach { g ->
                        val title = matches[g.groupKey]?.title
                            ?.takeIf { it.isNotBlank() } ?: g.displayTitle
                        val ids = when (g) {
                            is ShowTitleGroup -> g.seasons.values.flatten()
                                .flatMap { listOf(it.primaryFileId) + it.variantFileIds } +
                                g.extraFileIds + g.movieFileIds + g.unclassifiedFileIds
                            is MovieLibraryGroup -> g.fileIdsInPlayOrder + g.variantFileIds
                        }
                        ids.forEach { out[it] = title }
                    }
                    out
                }
                val posterByFileId = remember(groups, matches) {
                    val out = mutableMapOf<String, String?>()
                    groups.forEach { g ->
                        val poster = matches[g.groupKey]?.posterPath
                        val ids = when (g) {
                            is ShowTitleGroup -> g.seasons.values.flatten()
                                .flatMap { listOf(it.primaryFileId) + it.variantFileIds } +
                                g.extraFileIds + g.movieFileIds + g.unclassifiedFileIds
                            is MovieLibraryGroup -> g.fileIdsInPlayOrder + g.variantFileIds
                        }
                        ids.forEach { out[it] = poster }
                    }
                    out
                }
                DownloadsScreen(
                    downloads = downloadsList,
                    titleByFileId = titleByFileId,
                    posterByFileId = posterByFileId,
                    onBack = { route = DriveRoute.Home },
                    onPlay = { record ->
                        // PlayerActivity prefers the local downloaded file
                        // for a Drive id, so this plays offline.
                        val queue = downloadsList
                            .filter { it.state == com.sunkensam.smoothplayer.data.drive.DownloadState.DONE }
                            .map { it.fileId }
                        onPlayDriveFile(
                            record.fileId,
                            titleByFileId[record.fileId] ?: record.name,
                            "",
                            queue.ifEmpty { listOf(record.fileId) },
                        )
                    },
                    onPause = { graph.downloads.pause(it) },
                    onResume = { graph.downloads.resume(it) },
                    onRetry = { graph.downloads.retry(it) },
                    onCancel = { graph.downloads.cancel(it) },
                    onDelete = { graph.downloads.delete(it) },
                )
            }
            DriveRoute.Picker -> FolderPickerScreen(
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
                    route = DriveRoute.Home
                    scope.launch(Dispatchers.IO) { graph.library.scan(force = true) }
                },
                onBack = { route = DriveRoute.Home },
            )
            DriveRoute.Settings -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                DriveSettingsSection(onOpenFolderPicker = {
                    loadFolders(); route = DriveRoute.Picker
                })
            }
            is DriveRoute.Detail -> {
                val group = groups.firstOrNull { it.groupKey == r.groupKey }
                if (group == null) {
                    LaunchedEffect(r.groupKey) { route = DriveRoute.Home }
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
                            onBack = { route = DriveRoute.Home },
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
                            onBack = { route = DriveRoute.Home },
                            onPlayFile = { id, t, l -> play(id, t, l, group) },
                            onDownloadFiles = { download(it) },
                            onToggleSaved = { app.historyStore.toggleWatchLater(savedKey) },
                            onReMatch = { reMatchGroup = group; reMatchResults = emptyList() },
                        )
                    }
                }
            }
        }
    }

    reMatchGroup?.let { group ->
        ReMatchSheet(
            group = group,
            currentMatch = matches[group.groupKey],
            results = reMatchResults,
            isSearching = reMatchSearching,
            onSearch = { query, mediaType ->
                reMatchSearching = true
                scope.launch(Dispatchers.IO) {
                    val results = graph.matcher.searchForRematch(query, mediaType)
                    withContext(Dispatchers.Main) {
                        reMatchResults = results
                        reMatchSearching = false
                    }
                }
            },
            onPick = { result ->
                scope.launch(Dispatchers.IO) {
                    graph.matcher.applyManualMatch(group, result)
                    withContext(Dispatchers.Main) {
                        reMatchGroup = null
                        matchTick++
                    }
                }
            },
            onSeasonOffset = { season, offset ->
                (group as? ShowTitleGroup)?.let {
                    graph.matcher.applySeasonOffset(it, season, offset)
                    matchTick++
                }
            },
            onDismiss = { reMatchGroup = null },
        )
    }
}
