package com.sunkensam.smoothplayer.ui.drive

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.isDownloaded
import com.sunkensam.smoothplayer.data.drive.label
import com.sunkensam.smoothplayer.data.drive.progressFraction
import com.sunkensam.smoothplayer.data.drive.DriveHistoryEntry
import com.sunkensam.smoothplayer.data.drive.DriveScanPhase
import com.sunkensam.smoothplayer.data.drive.DriveScanState
import com.sunkensam.smoothplayer.data.drive.LibraryTitleGroup
import com.sunkensam.smoothplayer.data.drive.MatchSource
import com.sunkensam.smoothplayer.data.drive.MovieLibraryGroup
import com.sunkensam.smoothplayer.data.drive.ShowTitleGroup
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.TmdbMatch
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothChip
import com.sunkensam.smoothplayer.ui.components.SmoothTopBar
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

// ---------------------------------------------------------------------------
// Shared Drive UI helpers (same package; reused by the other Drive screens).
// ---------------------------------------------------------------------------

/** Process-wide bitmap cache backed by disk cache so posters survive restarts offline. */
private object TmdbBitmapCache {
    private const val MAX_ENTRIES = 96
    private val map = object : LinkedHashMap<String, Bitmap>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(key: String): Bitmap? = map[key]

    @Synchronized
    fun put(key: String, bitmap: Bitmap) {
        map[key] = bitmap
    }

    fun diskFile(cacheDir: java.io.File, url: String): java.io.File {
        val dir = java.io.File(cacheDir, "tmdb_art").apply { mkdirs() }
        val digest = java.security.MessageDigest.getInstance("SHA-1")
            .digest(url.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) } + ".img"
        return java.io.File(dir, name)
    }
}

private suspend fun fetchTmdbBitmap(
    url: String?,
    localPath: String?,
    cacheDir: java.io.File,
): Bitmap? = withContext(Dispatchers.IO) {
    val localKey = localPath?.takeIf { it.isNotBlank() }?.let { "file:$it" }
    if (localKey != null) {
        TmdbBitmapCache.get(localKey)?.let { return@withContext it }
        val f = java.io.File(localPath)
        if (f.exists() && f.length() > 0L) {
            val decoded = runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
            if (decoded != null) {
                TmdbBitmapCache.put(localKey, decoded)
                return@withContext decoded
            }
        }
    }
    if (url.isNullOrBlank()) return@withContext null
    TmdbBitmapCache.get(url)?.let { return@withContext it }
    val disk = runCatching { TmdbBitmapCache.diskFile(cacheDir, url) }.getOrNull()
    if (disk != null && disk.exists() && disk.length() > 0L) {
        val decoded = runCatching { BitmapFactory.decodeFile(disk.absolutePath) }.getOrNull()
        if (decoded != null) {
            TmdbBitmapCache.put(url, decoded)
            return@withContext decoded
        }
    }
    var connection: HttpURLConnection? = null
    try {
        connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "image/*")
        }
        if (connection.responseCode !in 200..299) return@withContext null
        val bytes = connection.inputStream.use { it.readBytes() }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
        TmdbBitmapCache.put(url, bitmap)
        if (disk != null) {
            runCatching {
                val tmp = java.io.File(disk.parentFile, disk.name + ".tmp")
                tmp.writeBytes(bytes)
                tmp.renameTo(disk)
            }
        }
        bitmap
    } catch (_: Exception) {
        null
    } finally {
        connection?.disconnect()
    }
}

/**
 * TMDB artwork without Coil: prefers [localPath] (offline sidecar), then disk cache,
 * then network fetch for [url]. Falls back to a placeholder (title initial + video icon).
 */
@Composable
internal fun TmdbArtwork(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    localPath: String? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val initial = remember(url, localPath) {
        localPath?.takeIf { it.isNotBlank() }?.let { TmdbBitmapCache.get("file:$it") }
            ?: url?.let { TmdbBitmapCache.get(it) }
    }
    val bitmap by produceState<Bitmap?>(
        initialValue = initial,
        key1 = url,
        key2 = localPath,
    ) {
        value = fetchTmdbBitmap(url, localPath, context.cacheDir)
    }
    Box(
        modifier = modifier.background(SmoothColors.CardElevated),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = title,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = SmoothIcons.Video,
                    contentDescription = null,
                    tint = SmoothColors.Accent.copy(alpha = 0.72f),
                    modifier = Modifier.size(30.dp),
                )
                val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString()
                if (!initial.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = initial,
                        color = SmoothColors.TextSecondary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun DriveBadge(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (accent) SmoothColors.Accent else SmoothColors.BadgeBg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = SmoothColors.TextMain,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun DrivePrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(if (enabled) SmoothColors.Accent else SmoothColors.GlassFillStrong)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = SmoothColors.TextMain, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = SmoothColors.TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
internal fun DriveSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(SmoothColors.GlassFill)
            .border(1.dp, SmoothColors.GlassBorder, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = SmoothColors.TextMain, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            label,
            color = if (enabled) SmoothColors.TextMain else SmoothColors.TextTertiary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun DriveProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(SmoothColors.TrackBg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(4.dp)
                .clip(CircleShape)
                .background(SmoothColors.Accent),
        )
    }
}

@Composable
internal fun DriveSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = SmoothColors.TextMain,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier,
    )
}

internal fun driveEpisodeLabel(season: Int, episode: Int): String =
    String.format(Locale.US, "S%02dE%02d", season, episode)

internal fun driveRatingText(rating: Double?): String? =
    rating?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }

internal fun driveRuntimeText(minutes: Int?): String? =
    minutes?.takeIf { it > 0 }?.let { MediaFormat.formatDuration(it * 60_000L) }

internal fun driveMetaLine(parts: List<String?>): String =
    parts.filterNot { it.isNullOrBlank() }.joinToString("  •  ")

internal fun libraryGroupFileIds(group: LibraryTitleGroup): List<String> = when (group) {
    is ShowTitleGroup -> buildList {
        group.seasons.values.forEach { slots ->
            slots.forEach { slot ->
                add(slot.primaryFileId)
                addAll(slot.variantFileIds)
            }
        }
        addAll(group.extraFileIds)
        addAll(group.movieFileIds)
        addAll(group.unclassifiedFileIds)
    }
    is MovieLibraryGroup -> group.fileIdsInPlayOrder + group.variantFileIds
    else -> emptyList()
}

internal fun driveDisplayTitle(group: LibraryTitleGroup, match: TmdbMatch?): String =
    match?.title?.takeIf { it.isNotBlank() } ?: group.displayTitle

internal fun driveNeedsMatch(match: TmdbMatch?): Boolean =
    match == null || (match.tmdbId == null && match.source == MatchSource.AUTO)

@Composable
internal fun DriveScanBanner(scanState: DriveScanState, modifier: Modifier = Modifier) {
    when (scanState.phase) {
        DriveScanPhase.SCANNING -> Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SmoothDimens.CardRadius))
                .background(SmoothColors.AccentSoft)
                .border(1.dp, SmoothColors.AccentBorder, RoundedCornerShape(SmoothDimens.CardRadius))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                color = SmoothColors.Accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Scanning Drive… ${scanState.foldersScanned} folders, " +
                    "${scanState.filesFound} files found",
                color = SmoothColors.TextMain,
                fontSize = 13.sp,
            )
        }
        DriveScanPhase.ERROR -> Text(
            text = scanState.error ?: "Drive scan failed",
            color = SmoothColors.Danger,
            fontSize = 13.sp,
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SmoothDimens.CardRadius))
                .background(SmoothColors.Card)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
        DriveScanPhase.IDLE, DriveScanPhase.DONE -> Unit
    }
}

// ---------------------------------------------------------------------------
// Drive home
// ---------------------------------------------------------------------------

private enum class DriveSort(val label: String) {
    AZ("A-Z"),
    RECENT("Recently added"),
    YEAR("Year"),
    RATING("Rating"),
}

@Composable
fun DriveHomeScreen(
    groups: List<LibraryTitleGroup>,
    matches: Map<String, TmdbMatch>,
    downloads: Map<String, DownloadRecord>,
    history: List<DriveHistoryEntry>,
    scanState: DriveScanState,
    onOpenGroup: (LibraryTitleGroup) -> Unit,
    onPlayFile: (fileId: String, title: String, episodeLabel: String) -> Unit,
    onOpenFolderPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    onSelectTab: (HomeTab) -> Unit = {},
    showBellBadge: Boolean = false,
    onBellClick: () -> Unit = {},
    activeDownloadCount: Int = 0,
    downloadProgress: Float = 0f,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var sortName by rememberSaveable { mutableStateOf(DriveSort.AZ.name) }
    var branch by rememberSaveable { mutableStateOf("") }
    val sort = remember(sortName) {
        DriveSort.values().firstOrNull { it.name == sortName } ?: DriveSort.AZ
    }

    val branches = remember(groups) {
        groups.map { it.branch }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val continueWatching = remember(history, groups) {
        val byGroup = LinkedHashMap<String, DriveHistoryEntry>()
        history.sortedByDescending { it.lastPlayedAtMs }.forEach { entry ->
            val gk = entry.groupKey.ifBlank { entry.fileId }
            if (gk in byGroup) return@forEach
            if (!entry.finished && entry.positionMs > 0L) {
                byGroup[gk] = entry
            } else if (entry.finished) {
                // If latest episode of this show was finished, point to the next episode.
                val show = groups.filterIsInstance<ShowTitleGroup>().firstOrNull { it.groupKey == entry.groupKey }
                if (show != null) {
                    val flat = show.seasons.toSortedMap().filterKeys { it != 0 }.values.flatten()
                    val idx = flat.indexOfFirst { it.primaryFileId == entry.fileId || entry.fileId in it.variantFileIds }
                    val next = if (idx >= 0 && idx + 1 < flat.size) flat[idx + 1] else null
                    if (next != null) {
                        byGroup[gk] = DriveHistoryEntry(
                            fileId = next.primaryFileId,
                            groupKey = show.groupKey,
                            title = show.displayTitle,
                            episodeLabel = driveEpisodeLabel(next.season, next.episode),
                            lastPlayedAtMs = entry.lastPlayedAtMs,
                        )
                    }
                }
            }
        }
        byGroup.values.toList()
    }
    // Hero shows exactly one title: the single most recent in-progress
    // (currently watching) Drive title.
    val heroEntry = remember(continueWatching, groups) {
        continueWatching.firstOrNull { entry ->
            groups.any { it.groupKey == entry.groupKey }
        }
    }
    val hero = remember(groups, matches, heroEntry) {
        heroEntry?.let { entry -> groups.firstOrNull { it.groupKey == entry.groupKey } }
            ?: groups.firstOrNull { !matches[it.groupKey]?.backdropPath.isNullOrBlank() }
            ?: groups.firstOrNull()
    }
    val activeDownloads = downloads.values.count { it.isActive }
    val displayedActiveCount = if (activeDownloadCount > 0) activeDownloadCount else activeDownloads
    val computedProgress = remember(downloads, downloadProgress) {
        if (downloadProgress > 0f) downloadProgress
        else {
            val active = downloads.values.filter { it.isActive }
            val total = active.sumOf { it.sizeBytes }
            val done = active.sumOf { it.downloadedBytes }
            if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
        }
    }
    val visible = remember(groups, matches, query, sort, branch) {
        val q = query.trim().lowercase(Locale.US)
        val filtered = groups.filter { group ->
            (branch.isBlank() || group.branch == branch) &&
                (q.isEmpty() ||
                    group.displayTitle.lowercase(Locale.US).contains(q) ||
                    matches[group.groupKey]?.title?.lowercase(Locale.US)?.contains(q) == true ||
                    group.searchTitleCandidates.any { it.lowercase(Locale.US).contains(q) })
        }
        when (sort) {
            DriveSort.AZ -> filtered.sortedBy {
                driveDisplayTitle(it, matches[it.groupKey]).lowercase(Locale.US)
            }
            DriveSort.RECENT -> filtered.sortedByDescending { it.latestModifiedMs }
            DriveSort.YEAR -> filtered.sortedByDescending { group ->
                matches[group.groupKey]?.year ?: (group as? MovieLibraryGroup)?.year ?: 0
            }
            DriveSort.RATING -> filtered.sortedByDescending {
                matches[it.groupKey]?.rating ?: 0.0
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val isWide = maxWidth >= 600.dp
        val isTablet = maxWidth >= 900.dp
        val sidePad = if (isTablet) 36.dp else 16.dp
        val heroHeight = if (isTablet) 180.dp else 160.dp
        com.sunkensam.smoothplayer.ui.components.CollapsingScaffold(
            resetKey = "drive",
            pinTopBar = searchExpanded,
            topBar = { solid ->
                SmoothTopBar(
                    selectedTab = HomeTab.DRIVE,
                    isTablet = isWide,
                    sidePad = sidePad,
                    hasHeroBehind = false,
                    solidBackground = solid,
                    searchExpanded = searchExpanded,
                    searchQuery = query,
                    searchPlaceholder = "Search your library",
                    showBellBadge = showBellBadge,
                    activeDownloadCount = displayedActiveCount,
                    downloadProgress = computedProgress,
                    onDownloadsClick = onOpenDownloads,
                    onSelectTab = onSelectTab,
                    onToggleSearch = { expanded ->
                        searchExpanded = expanded
                        if (!expanded) query = ""
                    },
                    onSearchChange = { query = it },
                    onBellClick = onBellClick,
                    onSettingsClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val statusTop = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density)
                .let { px -> with(density) { px.toDp() } }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = sidePad,
                    end = sidePad,
                    top = statusTop + 68.dp,
                    bottom = if (isWide) SmoothDimens.Space2xl else 96.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(SmoothDimens.SpaceMd),
                verticalArrangement = Arrangement.spacedBy(SmoothDimens.SpaceLg),
            ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Drive Library",
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                        color = SmoothColors.TextMain,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    RoundIconAction(
                        icon = SmoothIcons.Folder,
                        contentDescription = "Choose folders",
                        onClick = onOpenFolderPicker,
                        background = SmoothColors.GlassFill,
                    )
                    Spacer(Modifier.width(8.dp))
                    RoundIconAction(
                        icon = SmoothIcons.Settings,
                        contentDescription = "Drive settings",
                        onClick = onOpenSettings,
                        background = SmoothColors.GlassFill,
                    )
                }
                if (scanState.phase == DriveScanPhase.SCANNING || scanState.phase == DriveScanPhase.ERROR) {
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    DriveScanBanner(scanState)
                }
            }
        }

        if (groups.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = SmoothDimens.Space2xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        SmoothIcons.Folder,
                        contentDescription = null,
                        tint = SmoothColors.Accent,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    Text(
                        "No Drive titles yet",
                        color = SmoothColors.TextMain,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Choose the Drive folders that hold your shows and movies. " +
                            "Only content inside the folders you pick is shown.",
                        color = SmoothColors.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = SmoothDimens.SpaceLg),
                    )
                    Spacer(Modifier.height(SmoothDimens.SpaceLg))
                    DrivePrimaryButton(
                        label = "Choose folders",
                        icon = SmoothIcons.Folder,
                        onClick = onOpenFolderPicker,
                    )
                }
            }
        } else {
            if (hero != null) {
                item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                    DriveHero(
                        group = hero,
                        match = matches[hero.groupKey],
                        entry = heroEntry,
                        height = heroHeight,
                        onClick = {
                            val entry = heroEntry
                            if (entry != null) {
                                onPlayFile(entry.fileId, entry.title, entry.episodeLabel)
                            } else {
                                onOpenGroup(hero)
                            }
                        },
                        onOpenDetails = if (heroEntry != null) {
                            { onOpenGroup(hero) }
                        } else {
                            null
                        },
                    )
                }
            }

            if (continueWatching.isNotEmpty()) {
                item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        DriveSectionTitle("Continue Watching")
                        Spacer(Modifier.height(SmoothDimens.SpaceMd))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(SmoothDimens.SpaceMd)) {
                            items(continueWatching, key = { "cw-${it.fileId}" }) { entry ->
                                val group = groups.firstOrNull { it.groupKey == entry.groupKey }
                                val match = group?.let { matches[it.groupKey] }
                                ContinueWatchingCard(
                                    entry = entry,
                                    artworkUrl = TmdbImages.backdropUrl(match?.backdropPath)
                                        ?: TmdbImages.posterUrl(match?.posterPath),
                                    onClick = {
                                        onPlayFile(entry.fileId, entry.title, entry.episodeLabel)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DriveSort.values().forEach { option ->
                            SmoothChip(
                                label = option.label,
                                selected = sort == option,
                                onClick = { sortName = option.name },
                            )
                        }
                    }
                    if (branches.size > 1) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SmoothChip(
                                label = "All folders",
                                selected = branch.isBlank(),
                                onClick = { branch = "" },
                            )
                            branches.forEach { name ->
                                SmoothChip(
                                    label = name,
                                    selected = branch == name,
                                    onClick = { branch = name },
                                )
                            }
                        }
                    }
                }
            }

            if (visible.isEmpty()) {
                item(key = "no-results", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Nothing matches your search or filters.",
                        color = SmoothColors.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = SmoothDimens.SpaceXl),
                    )
                }
            } else {
                items(visible, key = { it.groupKey }) { group ->
                    val match = matches[group.groupKey]
                    val fileIds = remember(group) { libraryGroupFileIds(group) }
                    PosterCard(
                        group = group,
                        match = match,
                        downloaded = fileIds.any { downloads[it]?.isDownloaded == true },
                        needsMatch = driveNeedsMatch(match),
                        onClick = { onOpenGroup(group) },
                    )
                }
            }
        }
        }
    }
    }
}

@Composable
private fun DriveHero(
    group: LibraryTitleGroup,
    match: TmdbMatch?,
    entry: DriveHistoryEntry?,
    height: Dp,
    onClick: () -> Unit,
    onOpenDetails: (() -> Unit)? = null,
) {
    val title = driveDisplayTitle(group, match)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(SmoothDimens.GlassRadius))
            .clickable(onClick = onClick),
    ) {
        TmdbArtwork(
            url = TmdbImages.backdropUrl(match?.backdropPath)
                ?: TmdbImages.posterUrl(match?.posterPath),
            title = title,
            modifier = Modifier.fillMaxSize(),
            // Short wide banner: crop from the top so faces/heads in the
            // backdrop are not cut off by a center crop.
            alignment = Alignment.TopCenter,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, SmoothColors.GradientMid, SmoothColors.GradientDark),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(SmoothDimens.SpaceLg),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (entry != null) {
                    DriveBadge("Continue Watching", accent = true)
                }
                DriveBadge(if (group is ShowTitleGroup) "Series" else "Movie", accent = entry == null)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                color = SmoothColors.TextMain,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = driveMetaLine(
                listOf(
                    entry?.episodeLabel?.takeIf { it.isNotBlank() },
                    entry?.let {
                        MediaFormat.formatDuration(it.remainingMs)
                            .takeIf { remaining -> remaining.isNotBlank() }
                            ?.let { remaining -> "$remaining left" }
                    },
                    match?.year?.toString() ?: (group as? MovieLibraryGroup)?.year?.toString(),
                    driveRatingText(match?.rating)?.let { "TMDB $it" },
                    match?.genres?.take(2)?.joinToString(", ")?.takeIf { it.isNotBlank() },
                ),
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, color = SmoothColors.TextSecondary, fontSize = 13.sp, maxLines = 1)
            }
            if (entry != null) {
                Spacer(Modifier.height(8.dp))
                DriveProgressBar(
                    fraction = entry.progressFraction,
                    modifier = Modifier.width(220.dp),
                )
            }
        }
        if (entry != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(SmoothDimens.SpaceLg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onOpenDetails != null) {
                    DriveSecondaryButton(label = "Details", onClick = onOpenDetails)
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(SmoothColors.Accent)
                        .clickable(onClick = onClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        SmoothIcons.Play,
                        contentDescription = "Resume $title",
                        tint = SmoothColors.TextMain,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: DriveHistoryEntry,
    artworkUrl: String?,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(SmoothColors.Card)
            .clickable(onClick = onClick),
    ) {
        Box {
            TmdbArtwork(
                url = artworkUrl,
                title = entry.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(SmoothColors.BadgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SmoothIcons.Play,
                    contentDescription = "Resume",
                    tint = SmoothColors.TextMain,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = entry.title.ifBlank { "Untitled" },
                color = SmoothColors.TextMain,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val remaining = MediaFormat.formatDuration(entry.remainingMs)
            val sub = driveMetaLine(
                listOf(
                    entry.episodeLabel.takeIf { it.isNotBlank() },
                    if (remaining.isNotBlank()) "$remaining left" else null,
                ),
            )
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(sub, color = SmoothColors.TextSecondary, fontSize = 12.sp, maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))
            DriveProgressBar(entry.progressFraction)
        }
    }
}

@Composable
private fun PosterCard(
    group: LibraryTitleGroup,
    match: TmdbMatch?,
    downloaded: Boolean,
    needsMatch: Boolean,
    onClick: () -> Unit,
) {
    val title = driveDisplayTitle(group, match)
    Column(modifier = Modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(SmoothDimens.CardRadius)),
        ) {
            TmdbArtwork(
                url = TmdbImages.posterUrl(match?.posterPath),
                title = title,
                modifier = Modifier.fillMaxSize(),
            )
            if (downloaded) {
                DriveBadge(
                    "Downloaded",
                    accent = true,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                )
            }
            if (needsMatch) {
                DriveBadge(
                    "Needs match",
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            color = SmoothColors.TextMain,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val year = match?.year ?: (group as? MovieLibraryGroup)?.year
        val meta = driveMetaLine(
            listOf(
                year?.toString(),
                if (group is ShowTitleGroup) "Series" else "Movie",
                driveRatingText(match?.rating)?.let { "TMDB $it" },
            ),
        )
        Spacer(Modifier.height(2.dp))
        Text(meta, color = SmoothColors.TextSecondary, fontSize = 12.sp, maxLines = 1)
    }
}
