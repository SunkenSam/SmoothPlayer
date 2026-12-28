package com.sunkensam.smoothplayer.data.drive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sunkensam.smoothplayer.MainActivity
import com.sunkensam.smoothplayer.R
import com.sunkensam.smoothplayer.data.MediaFormat

/**
 * YouTube-style download notification backed by a dataSync foreground service
 * on every API level (started from the foreground when a download is queued,
 * so FGS start restrictions are satisfied). Updates are throttled by the
 * engine (max ~1/sec and only on percent/state change) and applied with
 * NotificationManager.notify — the service is never re-started per tick.
 *
 * The previous Android 14+ path scheduled a user-initiated JobService on
 * every progress tick; scheduling the same job ID stops the running job,
 * whose onStopJob paused and immediately relaunched the downloads — a
 * ~1/sec stop/restart loop that re-hashed the whole .part file each cycle
 * and made the whole app lag. That job is gone; the FGS alone keeps
 * downloads alive while backgrounded.
 */
class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        running = true
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = try {
            DriveGraph.get(this).downloads
        } catch (_: Throwable) {
            null
        }
        when (intent?.action) {
            ACTION_PAUSE -> engine?.pauseAll()
            ACTION_RESUME -> engine?.resumeAll()
            ACTION_CANCEL -> {
                val fileId = intent.getStringExtra(EXTRA_FILE_ID)
                if (fileId.isNullOrBlank()) engine?.cancelAllActive() else engine?.cancel(fileId)
            }
            ACTION_RETRY -> intent.getStringExtra(EXTRA_FILE_ID)?.let { engine?.retry(it) }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                // ACTION_PROGRESS (or a bare start): must call startForeground
                // promptly or Android kills the app with
                // ForegroundServiceDidNotStartInTimeException.
                val notif = notificationFrom(intent)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notif)
                    }
                } catch (_: Throwable) {
                    // Never linger as a started-but-not-foreground service.
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 caps dataSync FGS at 6h/24h; pause cleanly instead of dying. */
    override fun onTimeout(startId: Int) {
        try {
            DriveGraph.get(this).downloads.pauseAll()
        } catch (_: Throwable) {}
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notificationFrom(intent: Intent?): Notification = buildNotification(
        context = this,
        activeCount = intent?.getIntExtra(EXTRA_ACTIVE, 1) ?: 1,
        title = intent?.getStringExtra(EXTRA_TITLE) ?: "Downloading…",
        percent = intent?.getIntExtra(EXTRA_PERCENT, 0) ?: 0,
        downloadedBytes = intent?.getLongExtra(EXTRA_DOWNLOADED, 0L) ?: 0L,
        totalBytes = intent?.getLongExtra(EXTRA_TOTAL, 0L) ?: 0L,
        speedBytesPerSec = intent?.getLongExtra(EXTRA_SPEED, 0L) ?: 0L,
        etaSeconds = intent?.getLongExtra(EXTRA_ETA, -1L) ?: -1L,
        paused = intent?.getBooleanExtra(EXTRA_PAUSED, false) ?: false,
        fileId = intent?.getStringExtra(EXTRA_FILE_ID),
    )

    companion object {
        const val CHANNEL_ID = "smooth_downloads"
        const val CHANNEL_DONE_ID = "smooth_downloads_done"
        const val NOTIFICATION_ID = 2001
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"

        private const val ACTION_PROGRESS = "com.sunkensam.smoothplayer.DL_PROGRESS"
        private const val ACTION_STOP = "com.sunkensam.smoothplayer.DL_STOP"
        private const val ACTION_PAUSE = "com.sunkensam.smoothplayer.DL_PAUSE"
        private const val ACTION_RESUME = "com.sunkensam.smoothplayer.DL_RESUME"
        private const val ACTION_CANCEL = "com.sunkensam.smoothplayer.DL_CANCEL"
        private const val ACTION_RETRY = "com.sunkensam.smoothplayer.DL_RETRY"
        private const val EXTRA_ACTIVE = "active"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PERCENT = "percent"
        private const val EXTRA_DOWNLOADED = "downloaded"
        private const val EXTRA_TOTAL = "total"
        private const val EXTRA_SPEED = "speed"
        private const val EXTRA_ETA = "eta"
        private const val EXTRA_PAUSED = "paused"
        private const val EXTRA_FILE_ID = "file_id"

        @Volatile
        private var running = false

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Downloads",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply { description = "Smooth Player Drive download progress" },
                )
            }
            if (nm.getNotificationChannel(CHANNEL_DONE_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_DONE_ID,
                        "Download finished",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply { description = "Smooth Player download complete / failed" },
                )
            }
        }

        private fun openDownloadsIntent(context: Context, requestCode: Int): PendingIntent {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_DOWNLOADS, true)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun actionIntent(
            context: Context,
            action: String,
            requestCode: Int,
            fileId: String? = null,
        ): PendingIntent {
            val intent = Intent(context, DownloadService::class.java).apply {
                this.action = action
                if (!fileId.isNullOrBlank()) putExtra(EXTRA_FILE_ID, fileId)
            }
            return PendingIntent.getService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun buildNotification(
            context: Context,
            activeCount: Int,
            title: String,
            percent: Int,
            downloadedBytes: Long = 0L,
            totalBytes: Long = 0L,
            speedBytesPerSec: Long = 0L,
            etaSeconds: Long = -1L,
            paused: Boolean = false,
            fileId: String? = null,
        ): Notification {
            ensureChannel(context)
            val pct = percent.coerceIn(0, 100)
            val parts = mutableListOf<String>()
            if (totalBytes > 0L) {
                parts += "${MediaFormat.formatSize(downloadedBytes)} of ${MediaFormat.formatSize(totalBytes)}"
            }
            parts += "$pct%"
            if (paused) {
                parts += "Paused"
            } else {
                if (speedBytesPerSec > 0L) parts += "${MediaFormat.formatSize(speedBytesPerSec)}/s"
                if (etaSeconds > 0L) parts += "${formatEta(etaSeconds)} left"
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(
                    when {
                        paused && activeCount <= 1 -> "Paused — $title"
                        activeCount > 1 -> "Downloading $activeCount files"
                        else -> title
                    },
                )
                .setContentText(parts.joinToString(" • "))
                .setProgress(100, pct, totalBytes <= 0L && !paused)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openDownloadsIntent(context, NOTIFICATION_ID))
                .setPriority(NotificationCompat.PRIORITY_LOW)
            if (paused) {
                builder.addAction(0, "Resume", actionIntent(context, ACTION_RESUME, 2102))
            } else {
                builder.addAction(0, "Pause", actionIntent(context, ACTION_PAUSE, 2101))
            }
            builder.addAction(
                0,
                "Cancel",
                actionIntent(context, ACTION_CANCEL, 2103, if (activeCount <= 1) fileId else null),
            )
            return builder.build()
        }

        private fun formatEta(seconds: Long): String = when {
            seconds < 60L -> "${seconds}s"
            seconds < 3600L -> "${seconds / 60L}m ${seconds % 60L}s"
            else -> "${seconds / 3600L}h ${(seconds % 3600L) / 60L}m"
        }

        /**
         * Show/refresh the ongoing notification. Starts the FGS once; later
         * calls only notify(). Safe when POST_NOTIFICATIONS is denied: the
         * FGS still runs, the notification is simply not shown by the system.
         */
        fun update(
            context: Context,
            activeCount: Int,
            title: String,
            percent: Int,
            downloadedBytes: Long,
            totalBytes: Long,
            speedBytesPerSec: Long,
            etaSeconds: Long,
            paused: Boolean,
            fileId: String?,
        ) {
            if (activeCount <= 0) {
                stop(context)
                return
            }
            try {
                if (running) {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
                        as? NotificationManager
                    nm?.notify(
                        NOTIFICATION_ID,
                        buildNotification(
                            context, activeCount, title, percent, downloadedBytes,
                            totalBytes, speedBytesPerSec, etaSeconds, paused, fileId,
                        ),
                    )
                } else {
                    val intent = Intent(context, DownloadService::class.java).apply {
                        action = ACTION_PROGRESS
                        putExtra(EXTRA_ACTIVE, activeCount)
                        putExtra(EXTRA_TITLE, title)
                        putExtra(EXTRA_PERCENT, percent)
                        putExtra(EXTRA_DOWNLOADED, downloadedBytes)
                        putExtra(EXTRA_TOTAL, totalBytes)
                        putExtra(EXTRA_SPEED, speedBytesPerSec)
                        putExtra(EXTRA_ETA, etaSeconds)
                        putExtra(EXTRA_PAUSED, paused)
                        putExtra(EXTRA_FILE_ID, fileId)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                }
            } catch (_: Throwable) {
                // FGS start can be refused from the background on Android 12+;
                // downloads continue in-process and the next foreground
                // enqueue retries the start.
            }
        }

        fun stop(context: Context) {
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
                context.stopService(Intent(context, DownloadService::class.java))
            } catch (_: Throwable) {}
        }

        /** Terminal notification: download finished. Tap opens Downloads. */
        fun notifyComplete(context: Context, fileId: String, title: String) {
            postTerminal(
                context = context,
                id = terminalId(fileId),
                title = "Download complete",
                text = title,
                actions = emptyList(),
            )
        }

        /** Terminal notification: download failed, with a Retry action. */
        fun notifyFailed(context: Context, fileId: String, title: String, reason: String?) {
            postTerminal(
                context = context,
                id = terminalId(fileId),
                title = "Download failed",
                text = if (reason.isNullOrBlank()) title else "$title — $reason",
                actions = listOf(
                    NotificationCompat.Action(
                        0,
                        "Retry",
                        actionIntent(context, ACTION_RETRY, 2200 + (fileId.hashCode() and 0x3FF), fileId),
                    ),
                ),
            )
        }

        private fun terminalId(fileId: String): Int = 3000 + (fileId.hashCode() and 0x3FF)

        private fun postTerminal(
            context: Context,
            id: Int,
            title: String,
            text: String,
            actions: List<NotificationCompat.Action>,
        ) {
            try {
                ensureChannel(context)
                if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
                val builder = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(openDownloadsIntent(context, id))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                actions.forEach { builder.addAction(it) }
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as? NotificationManager
                nm?.notify(id, builder.build())
            } catch (_: Throwable) {}
        }
    }
}
