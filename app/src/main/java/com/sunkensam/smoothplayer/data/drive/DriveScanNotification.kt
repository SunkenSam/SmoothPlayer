package com.sunkensam.smoothplayer.data.drive

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sunkensam.smoothplayer.MainActivity
import com.sunkensam.smoothplayer.R

/**
 * Active (ongoing) Android notification while a Drive scan runs, locked
 * 2026-12-29: the in-page "Scanning Drive…" banner is gone; scan status
 * lives in the in-app notification center (bell) and here. Updates are
 * throttled to ~1/sec; missing POST_NOTIFICATIONS permission is graceful
 * (scan continues, notification simply does not show). Tap opens Drive.
 */
object DriveScanNotification {
    const val EXTRA_OPEN_DRIVE = "open_drive"
    private const val CHANNEL_ID = "smooth_drive_scan"
    private const val CHANNEL_DONE_ID = "smooth_drive_scan_done"
    private const val ID_SCANNING = 2002
    private const val ID_DONE = 2003

    @Volatile private var lastShownMs = 0L
    @Volatile private var lastText = ""

    private fun canPost(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return true
    }

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Drive scanning", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Smooth Player Google Drive scan progress" },
            )
        }
        if (nm.getNotificationChannel(CHANNEL_DONE_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_DONE_ID, "Drive scan finished", NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "Smooth Player Drive scan complete / failed" },
            )
        }
    }

    private fun openDriveIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DRIVE, true)
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showScanning(context: Context, foldersScanned: Int, filesFound: Int) {
        val text = "$foldersScanned folders, $filesFound files found"
        val now = System.currentTimeMillis()
        if (text == lastText) return
        if (now - lastShownMs < 1_000L && lastShownMs != 0L) return
        if (!canPost(context)) return
        lastShownMs = now
        lastText = text
        ensureChannels(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Scanning Drive…")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .setContentIntent(openDriveIntent(context, 2002))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_SCANNING, notif) }
    }

    fun showDone(context: Context, foldersScanned: Int, filesFound: Int) {
        cancelScanning(context)
        if (!canPost(context)) return
        ensureChannels(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Drive scan complete")
            .setContentText("$foldersScanned folders, $filesFound files in your library")
            .setAutoCancel(true)
            .setContentIntent(openDriveIntent(context, 2003))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_DONE, notif) }
    }

    fun showError(context: Context, message: String?) {
        cancelScanning(context)
        if (!canPost(context)) return
        ensureChannels(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Drive scan failed")
            .setContentText(message ?: "Drive scan failed")
            .setAutoCancel(true)
            .setContentIntent(openDriveIntent(context, 2004))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_DONE, notif) }
    }

    fun cancelScanning(context: Context) {
        lastShownMs = 0L
        lastText = ""
        runCatching { NotificationManagerCompat.from(context).cancel(ID_SCANNING) }
    }
}
