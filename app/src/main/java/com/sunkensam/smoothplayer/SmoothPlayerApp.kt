package com.sunkensam.smoothplayer

import android.app.Application
import com.sunkensam.smoothplayer.data.CrashStore
import com.sunkensam.smoothplayer.data.HistoryStore
import com.sunkensam.smoothplayer.data.MediaRepository
import com.sunkensam.smoothplayer.data.SettingsStore
import com.sunkensam.smoothplayer.data.ThumbnailCache
import com.sunkensam.smoothplayer.data.WatchStateStore

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SmoothPlayerApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var historyStore: HistoryStore
        private set
    lateinit var watchStateStore: WatchStateStore
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var mediaRepository: MediaRepository
        private set
    lateinit var thumbnailCache: ThumbnailCache
        private set

    override fun onCreate() {
        super.onCreate()
        CrashStore.install(this)
        historyStore = HistoryStore(this)
        watchStateStore = WatchStateStore(this, historyStore)
        historyStore.attachWatchState(watchStateStore)
        settingsStore = SettingsStore(this)
        mediaRepository = MediaRepository(this)
        thumbnailCache = ThumbnailCache(this)
    }
}
