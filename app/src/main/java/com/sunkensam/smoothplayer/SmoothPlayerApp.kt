package com.sunkensam.smoothplayer

import android.app.Application
import com.sunkensam.smoothplayer.data.CrashStore
import com.sunkensam.smoothplayer.data.HistoryStore
import com.sunkensam.smoothplayer.data.MediaRepository
import com.sunkensam.smoothplayer.data.SettingsStore
import com.sunkensam.smoothplayer.data.ThumbnailCache

class SmoothPlayerApp : Application() {
    lateinit var historyStore: HistoryStore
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
        settingsStore = SettingsStore(this)
        mediaRepository = MediaRepository(this)
        thumbnailCache = ThumbnailCache(this)
    }
}
