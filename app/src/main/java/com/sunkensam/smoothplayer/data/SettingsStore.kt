package com.sunkensam.smoothplayer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val sortMode: SortMode = SortMode.DATE,
    val skipSeconds: Int = 10,
    val holdSpeed: Double = 2.0,
    val swipeSeekSeconds: Int = 90,
    val defaultAspect: AspectMode = AspectMode.FIT,
    val hwDecoder: HwDecoderMode = HwDecoderMode.AUTO_SAFE,
    val subAssOverride: SubAssOverrideMode = SubAssOverrideMode.NO,
    val subFontSize: Int = 55,
    val subPos: Int = 95,
    val subColor: String = "#FFFFFFFF",
    val showWhatsAppFolders: Boolean = false,
    val autoPlayNext: Boolean = true,
    val backgroundAudio: Boolean = true,
    val rememberScope: RememberScope = RememberScope.VIDEO,
    val lastSeenLibraryTimeSec: Long = 0L,
    val themePresetId: String = "white",
    val accentPresetId: String = "white",
    val glassStyleId: String = "frosted",
    val glassBlurDp: Int = 24,
    val glassTintPercent: Int = 16,
    val glassGlowPercent: Int = 52,
    val appIconId: String = "prism",
    val uiScalePercent: Int = 100,
    val driveSyncEnabled: Boolean = false,
    // Material You interface style (independent from Glass choices)
    val uiStyleId: String = "glass",
    val materialColorSourceId: String = "wallpaper",
    val materialPaletteId: String = "amber",
    val materialSeedThemeId: String = "vyse",
    val materialCustomHex: String = "#FFA53A",
    val materialVariantId: String = "tonal_spot",
    val materialModeId: String = "system",
    val materialAmoled: Boolean = false,
    val materialContrastId: String = "standard",
)

class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("smooth_settings_v2", Context.MODE_PRIVATE)
    private val legacyPrefs = context.applicationContext.getSharedPreferences("smooth", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun readSettings(): AppSettings {
        // One-time migration (v3.6.1): restore original White default if v3.6.0 auto-switched to Prism.
        if (!prefs.getBoolean("glide_restore_bg_v1", false)) {
            val edit = prefs.edit().putBoolean("glide_restore_bg_v1", true)
            if (prefs.getString("theme_preset_id", null) == "prism") {
                edit.putString("theme_preset_id", "white")
            }
            if (prefs.getString("accent_preset_id", null) == "prism") {
                edit.putString("accent_preset_id", "white")
            }
            edit.apply()
        }
        val storedTheme = prefs.getString("theme_preset_id", "white") ?: "white"
        val storedAccent = prefs.getString("accent_preset_id", storedTheme) ?: storedTheme
        val defaultSource = if (android.os.Build.VERSION.SDK_INT >= 31) "wallpaper" else "curated"
        val legacyHold = legacyPrefs.getFloat("holdSpeed", 2.0f).toDouble()
        val legacySort = legacyPrefs.getInt("lib_sort", SortMode.DATE.ordinal)
        return AppSettings(
            sortMode = SortMode.entries.getOrElse(prefs.getInt("sort_mode", legacySort)) { SortMode.DATE },
            skipSeconds = prefs.getInt("skip_seconds", 10),
            holdSpeed = prefs.getFloat("hold_speed", legacyHold.toFloat()).toDouble(),
            swipeSeekSeconds = prefs.getInt("swipe_seek_seconds", 90),
            defaultAspect = AspectMode.entries.getOrElse(prefs.getInt("default_aspect", 0)) { AspectMode.FIT },
            hwDecoder = HwDecoderMode.entries.getOrElse(
                prefs.getInt("hw_decoder", HwDecoderMode.AUTO_SAFE.ordinal)
            ) { HwDecoderMode.AUTO_SAFE },
            subAssOverride = SubAssOverrideMode.entries.getOrElse(prefs.getInt("sub_ass_override", 0)) { SubAssOverrideMode.NO },
            subFontSize = prefs.getInt("sub_font_size", 55),
            subPos = prefs.getInt("sub_pos", 95),
            subColor = prefs.getString("sub_color", "#FFFFFFFF") ?: "#FFFFFFFF",
            showWhatsAppFolders = prefs.getBoolean("show_whatsapp_folders", false),
            autoPlayNext = prefs.getBoolean("auto_play_next", true),
            backgroundAudio = prefs.getBoolean("background_audio", true),
            rememberScope = RememberScope.entries.getOrElse(prefs.getInt("remember_scope", RememberScope.VIDEO.ordinal)) { RememberScope.VIDEO },
            lastSeenLibraryTimeSec = prefs.getLong("last_seen_lib_sec", 0L),
            themePresetId = storedTheme,
            accentPresetId = storedAccent,
            glassStyleId = prefs.getString("glass_style_id", "frosted") ?: "frosted",
            glassBlurDp = prefs.getInt("glass_blur_dp", 24).coerceIn(0, 40),
            glassTintPercent = prefs.getInt("glass_tint_percent", 16).coerceIn(4, 78),
            glassGlowPercent = prefs.getInt("glass_glow_percent", 52).coerceIn(0, 100),
            appIconId = prefs.getString("app_icon_id", "prism") ?: "prism",
            uiScalePercent = prefs.getInt("ui_scale_percent", 100).coerceIn(75, 130),
            driveSyncEnabled = prefs.getBoolean("drive_sync_enabled", false),
            uiStyleId = prefs.getString("ui_style_id", "glass") ?: "glass",
            materialColorSourceId = prefs.getString("material_color_source_id", defaultSource) ?: defaultSource,
            materialPaletteId = prefs.getString("material_palette_id", "amber") ?: "amber",
            materialSeedThemeId = prefs.getString("material_seed_theme_id", "vyse") ?: "vyse",
            materialCustomHex = prefs.getString("material_custom_hex", "#FFA53A") ?: "#FFA53A",
            materialVariantId = prefs.getString("material_variant_id", "tonal_spot") ?: "tonal_spot",
            materialModeId = prefs.getString("material_mode_id", "system") ?: "system",
            materialAmoled = prefs.getBoolean("material_amoled", false),
            materialContrastId = prefs.getString("material_contrast_id", "standard") ?: "standard",
        )
    }

    private fun update(block: (AppSettings) -> AppSettings) {
        val next = block(_settings.value)
        _settings.value = next
        prefs.edit()
            .putInt("sort_mode", next.sortMode.ordinal)
            .putInt("skip_seconds", next.skipSeconds)
            .putFloat("hold_speed", next.holdSpeed.toFloat())
            .putInt("swipe_seek_seconds", next.swipeSeekSeconds)
            .putInt("default_aspect", next.defaultAspect.ordinal)
            .putInt("hw_decoder", next.hwDecoder.ordinal)
            .putInt("sub_ass_override", next.subAssOverride.ordinal)
            .putInt("sub_font_size", next.subFontSize)
            .putInt("sub_pos", next.subPos)
            .putString("sub_color", next.subColor)
            .putBoolean("show_whatsapp_folders", next.showWhatsAppFolders)
            .putBoolean("auto_play_next", next.autoPlayNext)
            .putBoolean("background_audio", next.backgroundAudio)
            .putInt("remember_scope", next.rememberScope.ordinal)
            .putLong("last_seen_lib_sec", next.lastSeenLibraryTimeSec)
            .putString("theme_preset_id", next.themePresetId)
            .putString("accent_preset_id", next.accentPresetId)
            .putString("glass_style_id", next.glassStyleId)
            .putInt("glass_blur_dp", next.glassBlurDp)
            .putInt("glass_tint_percent", next.glassTintPercent)
            .putInt("glass_glow_percent", next.glassGlowPercent)
            .putString("app_icon_id", next.appIconId)
            .putInt("ui_scale_percent", next.uiScalePercent)
            .putBoolean("drive_sync_enabled", next.driveSyncEnabled)
            .putString("ui_style_id", next.uiStyleId)
            .putString("material_color_source_id", next.materialColorSourceId)
            .putString("material_palette_id", next.materialPaletteId)
            .putString("material_seed_theme_id", next.materialSeedThemeId)
            .putString("material_custom_hex", next.materialCustomHex)
            .putString("material_variant_id", next.materialVariantId)
            .putString("material_mode_id", next.materialModeId)
            .putBoolean("material_amoled", next.materialAmoled)
            .putString("material_contrast_id", next.materialContrastId)
            .apply()
    }

    fun setSortMode(mode: SortMode) = update { it.copy(sortMode = mode) }
    fun setSkipSeconds(sec: Int) = update { it.copy(skipSeconds = sec.coerceIn(5, 60)) }
    fun setHoldSpeed(speed: Double) = update { it.copy(holdSpeed = speed.coerceIn(1.1, 4.0)) }
    fun setSwipeSeekSeconds(sec: Int) = update { it.copy(swipeSeekSeconds = sec.coerceIn(30, 300)) }
    fun setDefaultAspect(mode: AspectMode) = update { it.copy(defaultAspect = mode) }
    fun setHwDecoder(mode: HwDecoderMode) = update { it.copy(hwDecoder = mode) }
    fun setSubAssOverride(mode: SubAssOverrideMode) = update { it.copy(subAssOverride = mode) }
    fun setSubFontSize(size: Int) = update { it.copy(subFontSize = size.coerceIn(24, 110)) }
    fun setSubPos(pos: Int) = update { it.copy(subPos = pos.coerceIn(50, 100)) }
    fun setSubColor(hex: String) = update { it.copy(subColor = hex) }
    fun setShowWhatsAppFolders(show: Boolean) = update { it.copy(showWhatsAppFolders = show) }
    fun setAutoPlayNext(enabled: Boolean) = update { it.copy(autoPlayNext = enabled) }
    fun setBackgroundAudio(enabled: Boolean) = update { it.copy(backgroundAudio = enabled) }
    fun setRememberScope(scope: RememberScope) = update { it.copy(rememberScope = scope) }
    fun markLibrarySeen(sec: Long = System.currentTimeMillis() / 1000L) = update { it.copy(lastSeenLibraryTimeSec = sec) }
    fun setThemePresetId(id: String) = update { it.copy(themePresetId = id) }
    fun setAccentPresetId(id: String) = update { it.copy(accentPresetId = id) }
    fun setGlassStyleId(id: String) = update {
        val (blur, tint) = when (id.lowercase()) {
            "clear" -> 10 to 7
            "solid" -> 6 to 68
            else -> 24 to 16
        }
        it.copy(glassStyleId = id, glassBlurDp = blur, glassTintPercent = tint)
    }
    fun setGlassBlurDp(dp: Int) = update { it.copy(glassBlurDp = dp.coerceIn(0, 40)) }
    fun setGlassTintPercent(pct: Int) = update { it.copy(glassTintPercent = pct.coerceIn(4, 78)) }
    fun setGlassGlowPercent(pct: Int) = update { it.copy(glassGlowPercent = pct.coerceIn(0, 100)) }
    fun setAppIconId(id: String) = update { it.copy(appIconId = id) }
    fun setUiScalePercent(pct: Int) = update { it.copy(uiScalePercent = pct.coerceIn(75, 130)) }
    fun setDriveSyncEnabled(enabled: Boolean) = update { it.copy(driveSyncEnabled = enabled) }
    fun setUiStyleId(id: String) = update { it.copy(uiStyleId = id) }
    fun setMaterialColorSourceId(id: String) = update { it.copy(materialColorSourceId = id) }
    fun setMaterialPaletteId(id: String) = update { it.copy(materialPaletteId = id) }
    fun setMaterialSeedThemeId(id: String) = update { it.copy(materialSeedThemeId = id) }
    fun setMaterialCustomHex(hex: String) = update { it.copy(materialCustomHex = hex) }
    fun setMaterialVariantId(id: String) = update { it.copy(materialVariantId = id) }
    fun setMaterialModeId(id: String) = update { it.copy(materialModeId = id) }
    fun setMaterialAmoled(enabled: Boolean) = update { it.copy(materialAmoled = enabled) }
    fun setMaterialContrastId(id: String) = update { it.copy(materialContrastId = id) }

    fun resetSubtitleStyle() = update {
        it.copy(
            subFontSize = 55,
            subPos = 95,
            subColor = "#FFFFFFFF",
            subAssOverride = SubAssOverrideMode.NO,
        )
    }
}
