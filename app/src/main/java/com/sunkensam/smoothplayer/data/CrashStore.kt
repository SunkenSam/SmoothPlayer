package com.sunkensam.smoothplayer.data

import android.content.Context
import android.os.Build
import com.sunkensam.smoothplayer.BuildConfig
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Captures uncaught exceptions and handled fatal errors synchronously so the
 * user can view/copy the exact stack trace on-screen instead of seeing a
 * silent crash back to the launcher.
 */
object CrashStore {

    private const val PREFS = "smooth_crash_log"
    private const val KEY_REPORT = "last_report"
    private const val KEY_PENDING = "pending_popup"

    fun install(context: Context) {
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                record(appCtx, "Uncaught on thread '${thread.name}'", throwable, markPending = true)
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun record(context: Context, label: String, throwable: Throwable, markPending: Boolean = true) {
        try {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val text = buildString {
                appendLine("Smooth Player v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine("Time: $ts")
                appendLine("Where: $label")
                appendLine()
                append(redact(sw.toString()).take(8000))
            }
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_REPORT, text)
                .putBoolean(KEY_PENDING, markPending)
                .commit()
        } catch (_: Throwable) {}
    }

    /** Never let credentials reach the shareable crash log. */
    private fun redact(text: String): String = text
        .replace(Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-]+"), "Bearer <redacted>")
        .replace(Regex("(?i)(Authorization\\s*[:=]\\s*)\\S+"), "$1<redacted>")
        .replace(Regex("(?i)(refreshSession[\"']?\\s*[:=]\\s*[\"']?)[^\"'\\s,}]+"), "$1<redacted>")
        .replace(Regex("(?i)(clientSecret[\"']?\\s*[:=]\\s*[\"']?)[^\"'\\s,}]+"), "$1<redacted>")
        .replace(Regex("GOCSPX-[A-Za-z0-9_\\-]+"), "GOCSPX-<redacted>")
        .replace(Regex("eyJ[A-Za-z0-9._\\-]{20,}"), "<redacted-token>")
        .replace(Regex("(?i)(accessToken[\"']?\\s*[:=]\\s*[\"']?)[^\"'\\s,}]+"), "$1<redacted>")
        .replace(Regex("(?i)(sealedClient[\"']?\\s*[:=]\\s*[\"']?)[^\"'\\s,}]+"), "$1<redacted>")
        .replace(Regex("(?i)([?&](?:sc|folio_drive)=)[^&\\s]+"), "$1<redacted>")
        .replace(Regex("(?i)(Cookie\\s*[:=]\\s*)\\S+"), "$1<redacted>")

    fun getLastReport(context: Context): String? {
        return try {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_REPORT, null)
                ?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun consumePendingReport(context: Context): String? {
        return try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val pending = prefs.getBoolean(KEY_PENDING, false)
            if (!pending) return null
            val report = prefs.getString(KEY_REPORT, null)?.takeIf { it.isNotBlank() }
            prefs.edit().putBoolean(KEY_PENDING, false).apply()
            report
        } catch (_: Throwable) {
            null
        }
    }

    fun clear(context: Context) {
        try {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        } catch (_: Throwable) {}
    }
}
