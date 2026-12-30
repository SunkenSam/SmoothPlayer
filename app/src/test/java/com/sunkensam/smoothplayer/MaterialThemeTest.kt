package com.sunkensam.smoothplayer

import androidx.compose.ui.graphics.Color
import com.sunkensam.smoothplayer.ui.theme.CuratedPalette
import com.sunkensam.smoothplayer.ui.theme.MaterialColorEngine
import com.sunkensam.smoothplayer.ui.theme.MaterialColorSource
import com.sunkensam.smoothplayer.ui.theme.MaterialContrast
import com.sunkensam.smoothplayer.ui.theme.MaterialThemeMode
import com.sunkensam.smoothplayer.ui.theme.MaterialVariant
import com.sunkensam.smoothplayer.ui.theme.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialThemeTest {

    @Test
    fun androidBelow12FallsBackFromWallpaperToCurated() {
        assertEquals(MaterialColorSource.CURATED, MaterialColorSource.effectiveForSdk(MaterialColorSource.WALLPAPER, 26))
        assertEquals(MaterialColorSource.CURATED, MaterialColorSource.effectiveForSdk(MaterialColorSource.WALLPAPER, 30))
        assertEquals(MaterialColorSource.WALLPAPER, MaterialColorSource.effectiveForSdk(MaterialColorSource.WALLPAPER, 31))
        assertEquals(MaterialColorSource.WALLPAPER, MaterialColorSource.effectiveForSdk(MaterialColorSource.WALLPAPER, 35))
        assertEquals(MaterialColorSource.CUSTOM, MaterialColorSource.effectiveForSdk(MaterialColorSource.CUSTOM, 26))
    }

    @Test
    fun enumsDefaultSafelyOnUnknownIds() {
        assertEquals(UiStyle.GLASS, UiStyle.fromId(null))
        assertEquals(UiStyle.GLASS, UiStyle.fromId("unknown"))
        assertEquals(UiStyle.MATERIAL, UiStyle.fromId("material"))
        assertEquals(MaterialVariant.TONAL_SPOT, MaterialVariant.fromId("bad"))
        assertEquals(MaterialThemeMode.SYSTEM, MaterialThemeMode.fromId("bad"))
        assertEquals(MaterialContrast.STANDARD, MaterialContrast.fromId("bad"))
        assertEquals(CuratedPalette.AMBER, CuratedPalette.fromId("missing"))
    }

    @Test
    fun curatedPalettesMatchReferenceDarkTokensAndContrast() {
        for (pal in CuratedPalette.entries) {
            val dark = MaterialColorEngine.generate(
                seed = pal.seed,
                variant = pal.variant,
                isDark = true,
                curatedRef = pal,
            )
            assertEquals(pal.refDarkPrimary, dark.primary)
            assertEquals(pal.refDarkContainer, dark.primaryContainer)
            assertEquals(pal.refDarkSurface, dark.surface)
            assertTrue("Dark ${pal.id} primary contrast", MaterialColorEngine.contrastRatio(dark.primary, dark.onPrimary) >= 4.0)
            assertTrue("Dark ${pal.id} surface contrast", MaterialColorEngine.contrastRatio(dark.surface, dark.onSurface) >= 7.0)

            val light = MaterialColorEngine.generate(
                seed = pal.seed,
                variant = pal.variant,
                isDark = false,
                curatedRef = pal,
            )
            assertTrue("Light ${pal.id} primary contrast", MaterialColorEngine.contrastRatio(light.primary, light.onPrimary) >= 3.5)
            assertTrue("Light ${pal.id} surface contrast", MaterialColorEngine.contrastRatio(light.surface, light.onSurface) >= 7.0)
        }
    }

    @Test
    fun amoledDarkUsesTrueBlackBackgroundAndSurface() {
        val scheme = MaterialColorEngine.generate(
            seed = CuratedPalette.OCEAN.seed,
            variant = MaterialVariant.TONAL_SPOT,
            isDark = true,
            amoled = true,
        )
        assertEquals(Color.Black, scheme.background)
        assertEquals(Color.Black, scheme.surface)
        assertEquals(Color.Black, scheme.surfaceContainerLowest)
    }

    @Test
    fun allVariantsGenerateReadableSchemes() {
        for (variant in MaterialVariant.entries) {
            val dark = MaterialColorEngine.generate(Color(0xFF0284C7), variant = variant, isDark = true)
            val light = MaterialColorEngine.generate(Color(0xFF0284C7), variant = variant, isDark = false)
            assertTrue("Dark $variant surface", MaterialColorEngine.contrastRatio(dark.surface, dark.onSurface) >= 7.0)
            assertTrue("Light $variant surface", MaterialColorEngine.contrastRatio(light.surface, light.onSurface) >= 7.0)
        }
    }

    @Test
    fun highContrastIncreasesSurfaceContrast() {
        val std = MaterialColorEngine.generate(Color(0xFFFFA53A), isDark = true, contrast = MaterialContrast.STANDARD)
        val high = MaterialColorEngine.generate(Color(0xFFFFA53A), isDark = true, contrast = MaterialContrast.HIGH)
        assertTrue(
            MaterialColorEngine.contrastRatio(high.surface, high.onSurfaceVariant) >=
                MaterialColorEngine.contrastRatio(std.surface, std.onSurfaceVariant),
        )
    }

    @Test
    fun parseHexColorHandlesValidAndInvalidInputs() {
        assertNotNull(MaterialColorEngine.parseHexColor("#FFA53A"))
        assertNotNull(MaterialColorEngine.parseHexColor("0284C7"))
        assertNotNull(MaterialColorEngine.parseHexColor("#FF15803D"))
        assertNull(MaterialColorEngine.parseHexColor("#12"))
        assertNull(MaterialColorEngine.parseHexColor("not-a-color"))
        assertEquals("#FFA53A", MaterialColorEngine.formatHex(MaterialColorEngine.parseHexColor("#ffa53a")!!))
    }
}
