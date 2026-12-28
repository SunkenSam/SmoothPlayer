package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import com.sunkensam.smoothplayer.data.HistoryStore

/** Merged history: Drive entries use uri "drive:fileId" in the existing
 *  HistoryStore, so Continue Watching is unified local + Drive. */
object DriveHistory {
    fun uri(fileId: String) = "drive:$fileId"
    fun fileId(uri: String): String? = uri.removePrefix("drive:").takeIf { uri.startsWith("drive:") && it.isNotBlank() }
    fun record(store: HistoryStore, file: DriveFileItem, positionMs: Long, durationMs: Long) =
        store.recordPlayback(uri(file.fileId), file.name, positionMs,
            if (durationMs > 0) durationMs else (file.durationMs ?: 0),
            folder = file.ancestorSegments.lastOrNull() ?: "", isExternal = true)
}

/** Single wiring point for my slice; Anvil's TMDB/UI consumes these. */
class DriveGraph(context: Context) {
    private val appContext = context.applicationContext
    val secure: SecureStore = KeystoreSecureStore(appContext)
    val auth = FolioAuth(appContext, secure)
    val settingsStore = DriveSettingsStoreImpl(appContext, secure, auth)
    val library: DriveLibrary = DriveLibrary(appContext, auth) { settingsStore.settings.value }
    val overrides: OverrideStore = FileOverrideStore(appContext)
    val tmdbCache: TmdbCacheStore = FileTmdbCacheStore(appContext)
    val downloads: DriveDownloadEngine = DriveDownloadEngine(
        appContext,
        library,
        maxParallelProvider = { settingsStore.settings.value.maxParallelDownloads },
    )
    val smartDownloads: SmartDownloadStore = SmartDownloadStore(appContext)
    val introMarkers: IntroMarkersStore = IntroMarkersStore(appContext)
    val watchSync: DriveWatchSync by lazy {
        val app = appContext as com.sunkensam.smoothplayer.SmoothPlayerApp
        DriveWatchSync(auth, app.watchStateStore)
    }
    val tmdbClient = TmdbClient(secure)
    val matcher = TmdbMatcher(tmdbClient, tmdbCache, overrides, JsonTmdbSeasonStore(appContext))
    companion object {
        @Volatile private var instance: DriveGraph? = null
        fun get(context: Context): DriveGraph = instance ?: synchronized(this) {
            instance ?: DriveGraph(context.applicationContext).also { instance = it } }
    }
}
