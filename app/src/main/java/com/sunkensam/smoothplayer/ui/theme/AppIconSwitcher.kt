package com.sunkensam.smoothplayer.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Selectable Glide launcher & in-app icon styles.
 * Each entry corresponds to an `<activity-alias>` in AndroidManifest.xml.
 */
enum class GlideAppIcon(
    val id: String,
    val label: String,
    val aliasClassName: String,
) {
    PRISM("prism", "Prism", "com.sunkensam.smoothplayer.LauncherPrism"),
    RIBBON("ribbon", "Ribbon", "com.sunkensam.smoothplayer.LauncherRibbon"),
    CHEVRON("chevron", "Chevron", "com.sunkensam.smoothplayer.LauncherChevron"),
    GPLAY("gplay", "G-Play", "com.sunkensam.smoothplayer.LauncherGPlay");

    companion object {
        fun fromId(id: String?): GlideAppIcon =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: PRISM
    }
}

object AppIconSwitcher {
    fun apply(context: Context, iconId: String) {
        val target = GlideAppIcon.fromId(iconId)
        val pm = context.packageManager
        val pkg = context.packageName
        // Enable target first so the launcher always sees at least one active entry.
        runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(pkg, target.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        GlideAppIcon.entries.forEach { entry ->
            if (entry != target) {
                runCatching {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, entry.aliasClassName),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }
    }
}
