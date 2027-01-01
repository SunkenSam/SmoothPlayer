package com.sunkensam.smoothplayer.ui.home

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.sunkensam.smoothplayer.SmoothPlayerApp
import com.sunkensam.smoothplayer.data.AppSettings
import com.sunkensam.smoothplayer.data.AspectMode
import com.sunkensam.smoothplayer.data.FolderSummary
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.data.HwDecoderMode
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.RememberScope
import com.sunkensam.smoothplayer.data.SortMode
import com.sunkensam.smoothplayer.data.SubAssOverrideMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HeroState(
    val entry: HistoryEntry,
    val matchedItem: MediaItem?,
    val upNextItem: MediaItem?,
    val isWatchLater: Boolean,
)

data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.HOME,
    val hasPermission: Boolean = false,
    val isScanning: Boolean = false,
    val searchExpanded: Boolean = false,
    val searchQuery: String = "",
    val folderFilter: String? = null,
    val showWatchLaterOnly: Boolean = false,
    val videos: List<MediaItem> = emptyList(),
    val audios: List<MediaItem> = emptyList(),
    val folders: List<FolderSummary> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val watchLater: Set<String> = emptySet(),
    val newFiles: List<MediaItem> = emptyList(),
    val hero: HeroState? = null,
    val settings: AppSettings = AppSettings(),
) {
    val hasNewFiles: Boolean get() = newFiles.isNotEmpty()
}

class HomeViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    private val app = application as SmoothPlayerApp
    private val historyStore = app.historyStore
    private val settingsStore = app.settingsStore
    private val mediaRepo = app.mediaRepository
    val thumbCache = app.thumbnailCache

    private val initialStack: List<AppRoute> =
        AppBackStack.deserialize(savedStateHandle.get<ArrayList<String>>(KEY_BACK_STACK))

    private val _backStack = MutableStateFlow(initialStack)
    val backStack: StateFlow<List<AppRoute>> = _backStack.asStateFlow()

    private val _uiState = MutableStateFlow(
        HomeUiState(
            selectedTab = AppBackStack.currentTab(initialStack),
            folderFilter = AppBackStack.currentFolder(initialStack),
            settings = settingsStore.settings.value,
        ),
    )
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                historyStore.entries,
                historyStore.watchLater,
                settingsStore.settings,
            ) { entries, watchLater, settings ->
                Triple(entries, watchLater, settings)
            }.collect { (entries, watchLater, settings) ->
                _uiState.update { cur ->
                    val allItems = cur.videos + cur.audios
                    val hero = computeHero(entries, allItems, watchLater)
                    val newFiles = if (settings.lastSeenLibraryTimeSec > 0L) {
                        allItems.filter { it.dateAddedSec > settings.lastSeenLibraryTimeSec }
                            .sortedByDescending { it.dateAddedSec }
                    } else emptyList()
                    cur.copy(
                        history = entries,
                        watchLater = watchLater,
                        settings = settings,
                        hero = hero,
                        newFiles = newFiles,
                    )
                }
            }
        }
    }

    private fun updateStack(next: List<AppRoute>) {
        _backStack.value = next
        savedStateHandle[KEY_BACK_STACK] = AppBackStack.serialize(next)
        _uiState.update {
            it.copy(
                selectedTab = AppBackStack.currentTab(next),
                folderFilter = AppBackStack.currentFolder(next),
                showWatchLaterOnly = false,
            )
        }
    }

    fun setHasPermission(granted: Boolean) {
        _uiState.update { it.copy(hasPermission = granted) }
        if (granted) rescan()
    }

    fun onResume() {
        // B4: Always refresh history & hero when returning from player, regardless of tab.
        historyStore.refreshFromDisk()
        if (_uiState.value.hasPermission && _uiState.value.videos.isEmpty() && _uiState.value.audios.isEmpty()) {
            rescan()
        }
    }

    private var scanJob: kotlinx.coroutines.Job? = null

    fun rescan() {
        if (!_uiState.value.hasPermission) return
        scanJob?.cancel()
        _uiState.update { it.copy(isScanning = true) }
        scanJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val showWa = settingsStore.settings.value.showWhatsAppFolders
                val (videos, audios) = mediaRepo.scanAll(showWa)
                val allItems = videos + audios
                val folders = allItems.groupBy { it.folder.ifBlank { "Internal Storage" } }
                    .entries
                    .sortedBy { it.key.lowercase() }
                    .map { (key, list) ->
                        FolderSummary(
                            key = key,
                            displayName = key.substringAfterLast('/').ifBlank { key },
                            fullPath = key,
                            itemCount = list.size,
                            videoCount = list.count { it.isVideo },
                            audioCount = list.count { !it.isVideo },
                            previewItem = list.firstOrNull { it.isVideo } ?: list.firstOrNull(),
                        )
                    }
                val currentSettings = settingsStore.settings.value
                val newFiles = if (currentSettings.lastSeenLibraryTimeSec > 0L) {
                    allItems.filter { it.dateAddedSec > currentSettings.lastSeenLibraryTimeSec }
                        .sortedByDescending { it.dateAddedSec }
                } else emptyList()

                _uiState.update { cur ->
                    cur.copy(
                        isScanning = false,
                        videos = videos,
                        audios = audios,
                        folders = folders,
                        newFiles = newFiles,
                        hero = computeHero(cur.history, allItems, cur.watchLater),
                    )
                }
            } finally {
                _uiState.update { if (it.isScanning) it.copy(isScanning = false) else it }
            }
        }
    }

    private fun computeHero(
        history: List<HistoryEntry>,
        allItems: List<MediaItem>,
        watchLater: Set<String>,
    ): HeroState? {
        val newest = history.firstOrNull() ?: return null
        val matched = allItems.firstOrNull { it.uriString == newest.uri }
        // Never suggest short clips (e.g. 5s sound effects) as Up Next.
        fun isUpNextCandidate(item: MediaItem?): MediaItem? =
            item?.takeIf { it.durationMs == 0L || it.durationMs >= 60_000L }
        val upNext = isUpNextCandidate(mediaRepo.findNextInFolder(matched, allItems))
            ?: allItems.firstOrNull {
                it.uriString in watchLater && it.uriString != newest.uri &&
                    (it.durationMs == 0L || it.durationMs >= 60_000L)
            }
            ?: isUpNextCandidate(
                history.getOrNull(1)?.let { h -> allItems.firstOrNull { it.uriString == h.uri } }
            )
        return HeroState(
            entry = newest,
            matchedItem = matched,
            upNextItem = upNext,
            isWatchLater = newest.uri in watchLater,
        )
    }

    fun selectTab(tab: HomeTab) {
        updateStack(AppBackStack.selectTab(_backStack.value, tab))
    }

    fun navigate(route: AppRoute) {
        updateStack(AppBackStack.push(_backStack.value, route))
    }

    fun replaceTop(route: AppRoute) {
        updateStack(AppBackStack.replaceTop(_backStack.value, route))
    }

    fun popRoute(): Boolean {
        val cur = _backStack.value
        if (cur.size <= 1) return false
        updateStack(AppBackStack.pop(cur))
        return true
    }

    fun openDownloads() {
        navigate(AppRoute.Downloads)
    }

    fun openFolder(folderKey: String) {
        navigate(AppRoute.Folder(folderKey))
    }

    fun clearFolderFilter() {
        if (_backStack.value.lastOrNull() is AppRoute.Folder) {
            popRoute()
        } else {
            _uiState.update { it.copy(folderFilter = null) }
        }
    }

    fun toggleSearchExpanded(expanded: Boolean) {
        _uiState.update {
            it.copy(
                searchExpanded = expanded,
                searchQuery = if (expanded) it.searchQuery else "",
            )
        }
    }

    fun setSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun toggleWatchLater(uri: String) {
        historyStore.toggleWatchLater(uri)
    }

    fun markNewFilesSeen() {
        settingsStore.markLibrarySeen()
        _uiState.update { it.copy(newFiles = emptyList()) }
    }

    fun removeFromHistory(uri: String) {
        historyStore.removeEntry(uri)
    }

    fun removeFromHistoryBatch(uris: Collection<String>) {
        historyStore.removeEntries(uris)
    }

    fun addToWatchLaterBatch(uris: Collection<String>) {
        historyStore.addWatchLaterAll(uris)
    }

    fun markWatchedBatch(items: Collection<Pair<String, Long>>, watched: Boolean) {
        items.forEach { (uri, durMs) ->
            app.watchStateStore.markWatched(uri, watched, durMs)
        }
    }

    fun clearHistory() {
        historyStore.clearHistory()
    }

    fun setSortMode(mode: SortMode) = settingsStore.setSortMode(mode)
    fun setSkipSeconds(sec: Int) = settingsStore.setSkipSeconds(sec)
    fun setHoldSpeed(speed: Double) = settingsStore.setHoldSpeed(speed)
    fun setSwipeSeekSeconds(sec: Int) = settingsStore.setSwipeSeekSeconds(sec)
    fun setDefaultAspect(mode: AspectMode) = settingsStore.setDefaultAspect(mode)
    fun setHwDecoder(mode: HwDecoderMode) = settingsStore.setHwDecoder(mode)
    fun setSubAssOverride(mode: SubAssOverrideMode) = settingsStore.setSubAssOverride(mode)
    fun setRememberScope(scope: RememberScope) = settingsStore.setRememberScope(scope)
    fun setAutoPlayNext(enabled: Boolean) = settingsStore.setAutoPlayNext(enabled)
    fun setBackgroundAudio(enabled: Boolean) = settingsStore.setBackgroundAudio(enabled)
    fun setThemePresetId(id: String) = settingsStore.setThemePresetId(id)
    fun setAccentPresetId(id: String) = settingsStore.setAccentPresetId(id)
    fun setGlassStyleId(id: String) = settingsStore.setGlassStyleId(id)
    fun setGlassBlurDp(dp: Int) = settingsStore.setGlassBlurDp(dp)
    fun setGlassTintPercent(pct: Int) = settingsStore.setGlassTintPercent(pct)
    fun setGlassGlowPercent(pct: Int) = settingsStore.setGlassGlowPercent(pct)
    fun setAppIconId(id: String) {
        settingsStore.setAppIconId(id)
        com.sunkensam.smoothplayer.ui.theme.AppIconSwitcher.apply(app, id)
    }
    fun setUiScalePercent(pct: Int) = settingsStore.setUiScalePercent(pct)
    fun setUiStyleId(id: String) = settingsStore.setUiStyleId(id)
    fun setMaterialColorSourceId(id: String) = settingsStore.setMaterialColorSourceId(id)
    fun setMaterialPaletteId(id: String) = settingsStore.setMaterialPaletteId(id)
    fun setMaterialSeedThemeId(id: String) = settingsStore.setMaterialSeedThemeId(id)
    fun setMaterialCustomHex(hex: String) = settingsStore.setMaterialCustomHex(hex)
    fun setMaterialVariantId(id: String) = settingsStore.setMaterialVariantId(id)
    fun setMaterialModeId(id: String) = settingsStore.setMaterialModeId(id)
    fun setMaterialAmoled(enabled: Boolean) = settingsStore.setMaterialAmoled(enabled)
    fun setMaterialContrastId(id: String) = settingsStore.setMaterialContrastId(id)
    fun setDriveSyncEnabled(enabled: Boolean) = settingsStore.setDriveSyncEnabled(enabled)
    fun markWatched(uri: String, watched: Boolean, durationMs: Long = 0L) =
        app.watchStateStore.markWatched(uri, watched, durationMs)
    fun setShowWhatsAppFolders(show: Boolean) {
        settingsStore.setShowWhatsAppFolders(show)
        rescan()
    }

    fun filteredSortedItems(items: List<MediaItem>, query: String, sort: SortMode): List<MediaItem> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) items else {
            items.filter {
                it.title.lowercase().contains(q) ||
                    it.cleanTitle.lowercase().contains(q) ||
                    it.folderDisplay.lowercase().contains(q)
            }
        }
        return when (sort) {
            SortMode.DATE -> filtered.sortedByDescending { it.dateAddedSec }
            SortMode.NAME -> filtered.sortedBy { it.cleanTitle.lowercase() }
            SortMode.SIZE -> filtered.sortedByDescending { it.sizeBytes }
            SortMode.DURATION -> filtered.sortedByDescending { it.durationMs }
        }
    }

    suspend fun loadCardThumb(item: MediaItem): Bitmap? = thumbCache.getCardThumb(item)
    suspend fun loadHeroFrame(uri: Uri, posMs: Long, durMs: Long, isVideo: Boolean): Bitmap? =
        thumbCache.getHeroFrame(uri, posMs, durMs, isVideo)

    fun registerMediaObserver() {
        mediaRepo.registerObserver { rescan() }
    }

    override fun onCleared() {
        mediaRepo.unregisterObserver()
        super.onCleared()
    }

    companion object {
        private const val KEY_BACK_STACK = "app_back_stack"
    }
}
