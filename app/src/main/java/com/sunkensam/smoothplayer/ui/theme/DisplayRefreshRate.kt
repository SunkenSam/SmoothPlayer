package com.sunkensam.smoothplayer.ui.theme

import android.app.Activity
import android.os.Build
import kotlin.math.abs

/**
 * Locks the Activity window to 90 Hz when the display supports a 90 Hz mode
 * at the current physical resolution (falling back cleanly to the closest
 * supported mode >= 60 Hz).
 */
object DisplayRefreshRate {
    private const val TARGET_HZ = 90f

    fun apply90Hz(activity: Activity) {
        runCatching {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            } ?: return

            val current = display.mode
            val sameResModes = display.supportedModes.filter {
                it.physicalWidth == current.physicalWidth &&
                    it.physicalHeight == current.physicalHeight &&
                    it.refreshRate >= 59f
            }
            if (sameResModes.isEmpty()) return

            // Prefer an exact ~90 Hz mode (88..92 Hz); otherwise closest to 90 Hz.
            val best = sameResModes
                .filter { it.refreshRate in 88f..92f }
                .minByOrNull { abs(it.refreshRate - TARGET_HZ) }
                ?: sameResModes.minByOrNull { abs(it.refreshRate - TARGET_HZ) }
                ?: return

            val lp = activity.window.attributes
            if (lp.preferredDisplayModeId != best.modeId) {
                lp.preferredDisplayModeId = best.modeId
                lp.preferredRefreshRate = best.refreshRate
                activity.window.attributes = lp
            }
        }
    }
}
