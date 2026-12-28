package com.sunkensam.smoothplayer

import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.ui.home.AppBackStack
import com.sunkensam.smoothplayer.ui.home.AppRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBackStackTest {

    @Test
    fun serializationRoundTripPreservesFullStack() {
        val stack = listOf(
            AppRoute.Tab(HomeTab.HOME),
            AppRoute.Tab(HomeTab.DRIVE),
            AppRoute.DriveDetail("folder:abc123"),
            AppRoute.DriveSettings,
            AppRoute.FolderPicker,
            AppRoute.Downloads,
        )
        val encoded = AppBackStack.serialize(stack)
        val decoded = AppBackStack.deserialize(encoded)
        assertEquals(stack, decoded)
    }

    @Test
    fun popWalksBackThroughDriveScreensAndPreviousTab() {
        var stack = AppBackStack.root
        stack = AppBackStack.selectTab(stack, HomeTab.VIDEOS)
        stack = AppBackStack.selectTab(stack, HomeTab.DRIVE)
        stack = AppBackStack.push(stack, AppRoute.DriveDetail("show:1"))
        stack = AppBackStack.push(stack, AppRoute.Downloads)

        assertEquals(HomeTab.DRIVE, AppBackStack.currentTab(stack))
        stack = AppBackStack.pop(stack)
        assertEquals(AppRoute.DriveDetail("show:1"), stack.last())
        stack = AppBackStack.pop(stack)
        assertEquals(AppRoute.Tab(HomeTab.DRIVE), stack.last())
        stack = AppBackStack.pop(stack)
        assertEquals(AppRoute.Tab(HomeTab.VIDEOS), stack.last())
        stack = AppBackStack.pop(stack)
        assertEquals(AppRoute.Tab(HomeTab.HOME), stack.last())
        // Root does not pop past Home
        stack = AppBackStack.pop(stack)
        assertEquals(AppBackStack.root, stack)
    }

    @Test
    fun deserializeHandlesInvalidOrEmptySafely() {
        assertEquals(AppBackStack.root, AppBackStack.deserialize(null))
        assertEquals(AppBackStack.root, AppBackStack.deserialize(listOf("bogus", "tab:NOPE")))
        val restored = AppBackStack.deserialize(listOf("drive_settings"))
        assertTrue(restored.first() == AppRoute.Tab(HomeTab.HOME))
        assertEquals(AppRoute.DriveSettings, restored.last())
    }
}
