package com.sunkensam.smoothplayer.data.drive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.sunkensam.smoothplayer.MainActivity
import com.sunkensam.smoothplayer.R
import com.sunkensam.smoothplayer.data.MediaFormat

/**
 * Background transfer protection (Phase 1):
 * - Android 8–13: dataSync foreground service with progress notification.
 * - Android 14+: user-initiated data transfer JobService helper + notification.
 * Tapping the notification always opens the Downloads screen.
 */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PROGRESS -> {
                val activeCount = intent.getIntExtra(EXTRA_ACTIVE, 0)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Downloading…"
                val percent = intent.getIntExtra(EXTRA_PERCENT, 0)
                val speed = intent.getLongExtra(EXTRA_SPEED, 0L)
                val notif = buildNotification(this, activeCount, title, percent, speed)
                try {
                    startForeground(NOTIFICATION_ID, notif)
                } catch (_: Throwable) {
                    // Android 14/15 may disallow FGS in rare background cases; keep engine running.
                }
            }
        }
        return START_NOT_STICKY
    }

    companion object {
        const val CHANNEL_ID = "smooth_downloads"
        const val NOTIFICATION_ID = 2001
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"

        private const val ACTION_PROGRESS = "com.sunkensam.smoothplayer.DL_PROGRESS"
        private const val ACTION_STOP = "com.sunkensam.smoothplayer.DL_STOP"
        private const val EXTRA_ACTIVE = "active"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PERCENT = "percent"
        private const val EXTRA_SPEED = "speed"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            "Downloads",
                            NotificationManager.IMPORTANCE_LOW,
                        ).apply { description = "Smooth Player Drive download progress" },
                    )
                }
            }
        }

        fun buildNotification(
            context: Context,
            activeCount: Int,
            title: String,
            percent: Int,
            speedBytesPerSec: Long,
        ): Notification {
            ensureChannel(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_DOWNLOADS, true)
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val speedStr = if (speedBytesPerSec > 0L) {
                " • ${MediaFormat.formatSize(speedBytesPerSec)}/s"
            } else ""
            val contentText = if (activeCount > 1) {
                "$activeCount active • $percent%$speedStr"
            } else {
                "$percent%$speedStr"
            }
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(if (activeCount > 1) "Downloading $activeCount files" else title)
                .setContentText(contentText)
                .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        fun update(context: Context, activeCount: Int, title: String, percent: Int, speedBytesPerSec: Long) {
            if (activeCount <= 0) {
                stop(context)
                return
            }
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    // Android 14+ uses DownloadTransferJobService + notification update
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, buildNotification(context, activeCount, title, percent, speedBytesPerSec))
                } else {
                    val intent = Intent(context, DownloadService::class.java).apply {
                        action = ACTION_PROGRESS
                        putExtra(EXTRA_ACTIVE, activeCount)
                        putExtra(EXTRA_TITLE, title)
                        putExtra(EXTRA_PERCENT, percent)
                        putExtra(EXTRA_SPEED, speedBytesPerSec)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                }
            } catch (_: Throwable) {}
        }

        fun stop(context: Context) {
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
                context.stopService(Intent(context, DownloadService::class.java))
            } catch (_: Throwable) {}
        }
    }
}

@RequiresApi(34)
class DownloadTransferJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val manager = DriveGraph.get(this).downloads
        manager.kickQueue()
        val active = manager.downloads.value.count { it.isActive }
        if (active > 0) {
            val first = manager.downloads.value.firstOrNull { it.state == DownloadState.DOWNLOADING }
            val pct = if (first != null && first.sizeBytes > 0L) {
                ((first.downloadedBytes * 100L) / first.sizeBytes).toInt()
            } else 0
            setNotification(
                params,
                DownloadService.NOTIFICATION_ID,
                DownloadService.buildNotification(this, active, first?.name ?: "Downloading…", pct, first?.speedBytesPerSec ?: 0L),
                JOB_END_NOTIFICATION_POLICY_REMOVE,
            )
            return true
        }
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean {
        DriveGraph.get(this).downloads.pauseAllForSystem()
        return true
    }
}
