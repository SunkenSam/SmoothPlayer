package com.sunkensam.smoothplayer.ui.drive

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.sunkensam.smoothplayer.data.drive.DriveScanState
import com.sunkensam.smoothplayer.data.drive.LibraryTitleGroup
import com.sunkensam.smoothplayer.data.drive.MatchSource
import com.sunkensam.smoothplayer.data.drive.MovieLibraryGroup
import com.sunkensam.smoothplayer.data.drive.ShowTitleGroup
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.TmdbEpisodeMeta
import com.sunkensam.smoothplayer.data.drive.TmdbMatch
import com.sunkensam.smoothplayer.ui.components.MultiSelectAction
import com.sunkensam.smoothplayer.ui.components.MultiSelectFloatingBar
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SelectionCheckBadge
import com.sunkensam.smoothplayer.ui.components.SmoothChip
import com.sunkensam.smoothplayer.ui.components.SmoothSideRail
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

// ---------------------------------------------------------------------------
// Shared Drive UI helpers (same package; reused by the other Drive screens).
// ---------------------------------------------------------------------------

/** Process-wide byte-sized LRU bitmap cache backed by disk cache so posters survive restarts offline. */
private object TmdbBitmapCache {
    private const val MAX_DISK_FILES = 180
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(8 * 1024, 48 * 1024)
    private val lru = object : android.util.LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun get(key: String): Bitmap? = lru.get(key)

    fun put(key: String, bitmap: Bitmap) {
        lru.put(key, bitmap)
    }

    fun diskFile(cacheDir: java.io.File, url: String): java.io.File {
        val dir = java.io.File(cacheDir, "tmdb_art").apply { mkdirs() }
        val digest = java.security.MessageDigest.getInstance("SHA-1")
            .digest(url.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) } + ".img"
        return java.io.File(dir, name)
    }

    fun pruneDiskIfNeeded(dir: java.io.File?) {
        dir ?: return
        runCatching {
            val files = dir.listFiles()?.filter { it.name.endsWith(".img") }.orEmpty()
            if (files.size > MAX_DISK_FILES) {
                files.sortedBy { it.lastModified() }.take(files.size - MAX_DISK_FILES).forEach { it.delete() }
            }
        }
    }
}

private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int = 1080): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
    return runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}

private fun decodeSampledFile(path: String, maxDim: Int = 1080): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
    return runCatching {
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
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
            val decoded = decodeSampledFile(f.absolutePath)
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
        val decoded = decodeSampledFile(disk.absolutePath)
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
        if (bytes.size > 12 * 1024 * 1024) return@withContext null
        val bitmap = decodeSampledBytes(bytes) ?: return@withContext null
        TmdbBitmapCache.put(url, bitmap)
        if (disk != null) {
            runCatching {
                val tmp = java.io.File(disk.parentFile, "${disk.name}.${System.nanoTime()}.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(disk)) tmp.delete()
                TmdbBitmapCache.pruneDiskIfNeeded(disk.parentFile)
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
            val imageBitmap = remember(loaded) { loaded.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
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
            .then(
                if (!accent) Modifier.border(0.75.dp, SmoothColors.GlassBorder, CircleShape)
                else Modifier,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = if (accent) SmoothColors.OnAccent else SmoothColors.TextMain,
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
    val contentColor = if (enabled) SmoothColors.OnAccent else SmoothColors.TextTertiary
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(if (enabled) SmoothColors.Accent else SmoothColors.GlassFill)
            .border(
                1.dp,
                if (enabled) SmoothColors.AccentBright.copy(alpha = 0.6f) else SmoothColors.GlassBorder,
                CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = contentColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
            .frostedGlass(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (enabled) SmoothColors.TextMain else SmoothColors.TextTertiary, modifier = Modifier.size(19.dp))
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
                .background(SmoothColors.progressBrush()),
        )
    }
}

@Composable
internal fun DriveSectionTitle(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(18.dp)
                .clip(CircleShape)
                .background(SmoothColors.Accent),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            color = SmoothColors.TextMain,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
    }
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
    episodeMeta: (groupKey: String, season: Int, episode: Int) -> TmdbEpisodeMeta? =
        { _, _, _ -> null },
    onPlayDriveQueue: (fileIds: List<String>, title: String) -> Unit = { _, _ -> },
    onRemoveContinueWatching: (fileIds: List<String>) -> Unit = {},
    onMarkWatchedFiles: (fileIds: List<String>, watched: Boolean) -> Unit = { _, _ -> },
    onDownloadFiles: (fileIds: List<String>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var sortName by rememberSaveable { mutableStateOf(DriveSort.AZ.name) }
    var branch by rememberSaveable { mutableStateOf("") }
    var selectedCwFileIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedGroupKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val cwSelectionMode = selectedCwFileIds.isNotEmpty()
    val groupSelectionMode = selectedGroupKeys.isNotEmpty()
    val anySelectionMode = cwSelectionMode || groupSelectionMode

    BackHandler(enabled = anySelectionMode) {
        selectedCwFileIds = emptySet()
        selectedGroupKeys = emptySet()
    }

    fun toggleCwSelect(fileId: String) {
        selectedGroupKeys = emptySet()
        selectedCwFileIds = if (fileId in selectedCwFileIds) selectedCwFileIds - fileId else selectedCwFileIds + fileId
    }

    fun toggleGroupSelect(groupKey: String) {
        selectedCwFileIds = emptySet()
        selectedGroupKeys = if (groupKey in selectedGroupKeys) selectedGroupKeys - groupKey else selectedGroupKeys + groupKey
    }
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
        val heroHeight = if (isTablet) 320.dp else 280.dp
        val statusTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
        Row(modifier = Modifier.fillMaxSize()) {
            SmoothSideRail(
                selectedTab = HomeTab.DRIVE,
                onSelectTab = onSelectTab,
                onSearchClick = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) query = ""
                },
                searchActive = searchExpanded,
                onBellClick = onBellClick,
                // Profile = Drive settings here, as the old top bar did.
                onSettingsClick = onOpenSettings,
                showBellBadge = showBellBadge,
                activeDownloadCount = displayedActiveCount,
                downloadProgress = computedProgress,
                onDownloadsClick = onOpenDownloads,
            )
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = sidePad,
                    end = sidePad,
                    top = statusTop + 12.dp,
                    bottom = if (branches.size > 1 || anySelectionMode) 108.dp else SmoothDimens.Space2xl,
                ),
                horizontalArrangement = Arrangement.spacedBy(SmoothDimens.SpaceMd),
                verticalArrangement = Arrangement.spacedBy(SmoothDimens.SpaceLg),
            ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Drive Library",
                        color = SmoothColors.TextMain,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    RoundIconAction(
                        icon = SmoothIcons.Folder,
                        contentDescription = "Choose folders",
                        onClick = onOpenFolderPicker,
                        modifier = Modifier.frostedGlass(CircleShape),
                    )
                }
                if (searchExpanded) {
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .frostedGlass(
                            shape = CircleShape,
                            elevated = true,
                            borderColor = if (SmoothColors.isMaterial) null else Color.White.copy(alpha = 0.16f),
                            borderWidth = 0.6.dp,
                        )
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            SmoothIcons.Search,
                            contentDescription = null,
                            tint = SmoothColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    "Search your library",
                                    color = SmoothColors.TextTertiary,
                                    fontSize = 14.sp,
                                )
                            }
                            androidx.compose.foundation.text.BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = SmoothColors.TextMain,
                                    fontSize = 14.sp,
                                ),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(
                                    SmoothColors.Accent,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        RoundIconAction(
                            icon = SmoothIcons.Close,
                            contentDescription = "Close search",
                            onClick = {
                                searchExpanded = false
                                query = ""
                            },
                            size = 32.dp,
                        )
                    }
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
                                val epNumbers = Regex("""(?i)S(\d{1,2})E(\d{1,3})""")
                                    .find(entry.episodeLabel)
                                val epMeta = if (epNumbers != null && entry.groupKey.isNotBlank()) {
                                    episodeMeta(
                                        entry.groupKey,
                                        epNumbers.groupValues[1].toInt(),
                                        epNumbers.groupValues[2].toInt(),
                                    )
                                } else {
                                    null
                                }
                                ContinueWatchingCard(
                                    entry = entry,
                                    episodeMeta = epMeta,
                                    artworkUrl = TmdbImages.stillUrl(epMeta?.stillPath)
                                        ?: TmdbImages.backdropUrl(match?.backdropPath)
                                        ?: TmdbImages.posterUrl(match?.posterPath),
                                    selectionMode = cwSelectionMode,
                                    selected = entry.fileId in selectedCwFileIds,
                                    onClick = {
                                        if (cwSelectionMode) toggleCwSelect(entry.fileId)
                                        else onPlayFile(entry.fileId, entry.title, entry.episodeLabel)
                                    },
                                    onLongClick = { toggleCwSelect(entry.fileId) },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DriveSectionTitle("Library", modifier = Modifier.weight(1f))
                    var sortMenuOpen by remember { mutableStateOf(false) }
                    Box {
                        Row(
                            modifier = Modifier
                                .frostedGlass(CircleShape)
                                .clickable { sortMenuOpen = true }
                                .padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(SmoothIcons.Sort, contentDescription = "Sort", tint = SmoothColors.Accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(sort.label, color = SmoothColors.TextMain, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                            containerColor = SmoothColors.SheetBgSolid,
                        ) {
                            DriveSort.values().forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            option.label,
                                            color = if (sort == option) SmoothColors.Accent else SmoothColors.TextMain,
                                            fontWeight = if (sort == option) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                    onClick = {
                                        sortName = option.name
                                        sortMenuOpen = false
                                    },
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
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = SmoothDimens.SpaceXl),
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
                        selectionMode = groupSelectionMode,
                        selected = group.groupKey in selectedGroupKeys,
                        onClick = {
                            if (groupSelectionMode) toggleGroupSelect(group.groupKey)
                            else onOpenGroup(group)
                        },
                        onLongClick = { toggleGroupSelect(group.groupKey) },
                    )
                }
            }
        }
        }
            if (branches.size > 1 && !anySelectionMode) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                        .frostedGlass(CircleShape, elevated = true)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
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
            if (cwSelectionMode) {
                val pickedCw = continueWatching.filter { it.fileId in selectedCwFileIds }
                MultiSelectFloatingBar(
                    visible = true,
                    selectedCount = selectedCwFileIds.size,
                    totalCount = continueWatching.size,
                    onSelectAll = { selectedCwFileIds = continueWatching.map { it.fileId }.toSet() },
                    onClearSelection = { selectedCwFileIds = emptySet() },
                    actions = buildList {
                        if (pickedCw.isNotEmpty()) {
                            add(
                                MultiSelectAction(
                                    label = "Queue",
                                    icon = SmoothIcons.Queue,
                                    accent = true,
                                    onClick = {
                                        onPlayDriveQueue(
                                            pickedCw.map { it.fileId },
                                            pickedCw.first().title,
                                        )
                                        selectedCwFileIds = emptySet()
                                    },
                                ),
                            )
                            add(
                                MultiSelectAction(
                                    label = "Watched",
                                    icon = SmoothIcons.CheckCircle,
                                    onClick = {
                                        onMarkWatchedFiles(pickedCw.map { it.fileId }, true)
                                        selectedCwFileIds = emptySet()
                                    },
                                ),
                            )
                            add(
                                MultiSelectAction(
                                    label = "Remove",
                                    icon = SmoothIcons.Delete,
                                    destructive = true,
                                    onClick = {
                                        onRemoveContinueWatching(pickedCw.map { it.fileId })
                                        selectedCwFileIds = emptySet()
                                    },
                                ),
                            )
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            } else if (groupSelectionMode) {
                val pickedGroups = visible.filter { it.groupKey in selectedGroupKeys }
                val pickedFileIds = pickedGroups.flatMap { g ->
                    when (g) {
                        is ShowTitleGroup -> g.seasons.toSortedMap().values.flatten().map { it.primaryFileId }
                        is MovieLibraryGroup -> g.fileIdsInPlayOrder
                        else -> emptyList()
                    }
                }.distinct()
                MultiSelectFloatingBar(
                    visible = true,
                    selectedCount = selectedGroupKeys.size,
                    totalCount = visible.size,
                    onSelectAll = { selectedGroupKeys = visible.map { it.groupKey }.toSet() },
                    onClearSelection = { selectedGroupKeys = emptySet() },
                    actions = buildList {
                        if (pickedFileIds.isNotEmpty()) {
                            add(
                                MultiSelectAction(
                                    label = "Queue",
                                    icon = SmoothIcons.Queue,
                                    accent = true,
                                    onClick = {
                                        val firstTitle = pickedGroups.firstOrNull()?.let {
                                            driveDisplayTitle(it, matches[it.groupKey])
                                        }.orEmpty()
                                        onPlayDriveQueue(pickedFileIds, firstTitle)
                                        selectedGroupKeys = emptySet()
                                    },
                                ),
                            )
                            add(
                                MultiSelectAction(
                                    label = "Download",
                                    icon = SmoothIcons.Download,
                                    onClick = {
                                        onDownloadFiles(pickedFileIds)
                                        selectedGroupKeys = emptySet()
                                    },
                                ),
                            )
                            add(
                                MultiSelectAction(
                                    label = "Watched",
                                    icon = SmoothIcons.CheckCircle,
                                    onClick = {
                                        onMarkWatchedFiles(pickedFileIds, true)
                                        selectedGroupKeys = emptySet()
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
            .heightIn(min = height)
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .clickable(onClick = onClick),
    ) {
        TmdbArtwork(
            url = TmdbImages.backdropUrl(match?.backdropPath)
                ?: TmdbImages.posterUrl(match?.posterPath),
            title = title,
            modifier = Modifier.matchParentSize(),
            alignment = Alignment.TopCenter,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to SmoothColors.HomeBg.copy(alpha = 0.58f),
                            0.50f to SmoothColors.HomeBg.copy(alpha = 0.24f),
                            0.88f to Color.Transparent,
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.58f to SmoothColors.HomeBg.copy(alpha = 0.14f),
                            1.0f to SmoothColors.HomeBg.copy(alpha = 0.68f),
                        ),
                    ),
                ),
        )
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(SmoothDimens.SpaceLg),
        ) {
            val wideHero = maxWidth >= 500.dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(if (wideHero) 132.dp else 86.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(12.dp)),
                ) {
                    TmdbArtwork(
                        url = TmdbImages.posterUrl(match?.posterPath),
                        title = title,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.width(if (wideHero) 24.dp else 14.dp))
                Column(modifier = Modifier.weight(1f).widthIn(max = 540.dp)) {
                    if (entry != null) {
                        Text(
                            text = "CONTINUE WATCHING",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = SmoothColors.Accent,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = title,
                        color = SmoothColors.TextMain,
                        fontSize = if (wideHero) 32.sp else 21.sp,
                        lineHeight = if (wideHero) 38.sp else 26.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        driveRatingText(match?.rating)?.let { rating ->
                            Text(
                                text = "★ $rating",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SmoothColors.Accent,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        val year = match?.year ?: (group as? MovieLibraryGroup)?.year
                        if (year != null) {
                            Text(year.toString(), fontSize = 12.sp, color = SmoothColors.TextSecondary)
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SmoothColors.BadgeBg)
                                .border(0.75.dp, SmoothColors.GlassBorder, CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = if (group is ShowTitleGroup) "Series" else "Movie",
                                fontSize = 10.sp,
                                color = SmoothColors.TextMain,
                            )
                        }
                        val genres = match?.genres?.take(2)?.joinToString(", ")
                        if (!genres.isNullOrBlank() && wideHero) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                genres,
                                fontSize = 12.sp,
                                color = SmoothColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                    match?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = overview,
                            color = SmoothColors.TextSecondary,
                            fontSize = if (wideHero) 14.sp else 12.sp,
                            lineHeight = if (wideHero) 20.sp else 17.sp,
                            maxLines = if (wideHero) 3 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(SmoothColors.Accent)
                                .border(1.dp, SmoothColors.AccentBright.copy(alpha = 0.6f), CircleShape)
                                .clickable(onClick = onClick)
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                SmoothIcons.Play,
                                contentDescription = null,
                                tint = SmoothColors.OnAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Play",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = SmoothColors.OnAccent,
                            )
                        }
                        if (onOpenDetails != null) {
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .frostedGlass(CircleShape)
                                    .clickable(onClick = onOpenDetails),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    SmoothIcons.Info,
                                    contentDescription = "Details",
                                    tint = SmoothColors.TextMain,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    if (entry != null) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.widthIn(max = 420.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                DriveProgressBar(fraction = entry.progressFraction)
                            }
                            Spacer(Modifier.width(10.dp))
                            val remaining = MediaFormat.formatDuration(entry.remainingMs)
                            Text(
                                text = listOfNotNull(
                                    entry.episodeLabel.takeIf { it.isNotBlank() },
                                    remaining.takeIf { it.isNotBlank() }?.let { "$it left" },
                                ).joinToString(" • "),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = SmoothColors.Accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueWatchingCard(
    entry: DriveHistoryEntry,
    episodeMeta: TmdbEpisodeMeta?,
    artworkUrl: String?,
    onClick: () -> Unit,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
) {
    val cardWidth = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 320.dp else 256.dp
    Column(
        modifier = Modifier
            .width(cardWidth)
            .frostedGlass(
                shape = RoundedCornerShape(SmoothDimens.CardRadius),
                borderColor = if (selected) SmoothColors.Accent else null,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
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
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, SmoothColors.GradientDark),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = entry.title.ifBlank { "Untitled" },
                    color = SmoothColors.TextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val episodeLine = listOfNotNull(
                        entry.episodeLabel.takeIf { it.isNotBlank() }
                            ?.replace(Regex("""(?i)S(\d{1,2})E(\d{1,3})""")) {
                                "S${it.groupValues[1].padStart(2, '0')}:E${it.groupValues[2].padStart(2, '0')}"
                            },
                        episodeMeta?.title?.takeIf { it.isNotBlank() },
                    ).joinToString("  ")
                    if (episodeLine.isNotBlank()) {
                        Text(
                            text = episodeLine,
                            color = SmoothColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    val remaining = MediaFormat.formatDuration(entry.remainingMs)
                    if (remaining.isNotBlank()) {
                        Text(
                            text = "$remaining left",
                            color = SmoothColors.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (selectionMode) {
                SelectionCheckBadge(
                    selected = selected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                )
            }
            if (entry.durationMs > 0L && !entry.finished) {
                DriveProgressBar(
                    fraction = entry.progressFraction,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterCard(
    group: LibraryTitleGroup,
    match: TmdbMatch?,
    downloaded: Boolean,
    needsMatch: Boolean,
    onClick: () -> Unit,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
) {
    val title = driveDisplayTitle(group, match)
    Column(
        modifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .frostedGlass(
                    shape = RoundedCornerShape(SmoothDimens.CardRadius),
                    borderColor = if (selected) SmoothColors.Accent else null,
                ),
        ) {
            TmdbArtwork(
                url = TmdbImages.posterUrl(match?.posterPath),
                title = title,
                modifier = Modifier.fillMaxSize(),
            )
            if (selectionMode) {
                SelectionCheckBadge(
                    selected = selected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                )
            }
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
                        .align(Alignment.BottomEnd)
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
