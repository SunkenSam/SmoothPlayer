package com.sunkensam.smoothplayer.ui.home

import com.sunkensam.smoothplayer.data.HomeTab

/**
 * Single saveable navigation route for the whole app (Plan Phase 3).
 * Held as a back stack in [HomeViewModel] via `SavedStateHandle`.
 */
sealed interface AppRoute {
    data class Tab(val tab: HomeTab) : AppRoute
    data class Folder(val key: String) : AppRoute
    data class DriveDetail(val groupKey: String) : AppRoute
    data object DriveSettings : AppRoute
    data object FolderPicker : AppRoute
    data object Downloads : AppRoute
    data object StorageManager : AppRoute
    data object Search : AppRoute

    val saveKey: String get() = serialize()

    fun serialize(): String = when (this) {
        is Tab -> "tab:${tab.name}"
        is Folder -> "folder:$key"
        is DriveDetail -> "drive_detail:$groupKey"
        DriveSettings -> "drive_settings"
        FolderPicker -> "folder_picker"
        Downloads -> "downloads"
        StorageManager -> "storage_manager"
        Search -> "search"
    }

    companion object {
        fun deserialize(raw: String?): AppRoute? {
            if (raw.isNullOrBlank()) return null
            return when {
                raw == "drive_settings" -> DriveSettings
                raw == "folder_picker" -> FolderPicker
                raw == "downloads" -> Downloads
                raw == "storage_manager" -> StorageManager
                raw == "search" -> Search
                raw.startsWith("tab:") -> {
                    val name = raw.removePrefix("tab:")
                    HomeTab.entries.firstOrNull { it.name == name }?.let { Tab(it) }
                }
                raw.startsWith("folder:") -> {
                    val key = raw.removePrefix("folder:")
                    if (key.isNotBlank()) Folder(key) else null
                }
                raw.startsWith("drive_detail:") -> {
                    val key = raw.removePrefix("drive_detail:")
                    if (key.isNotBlank()) DriveDetail(key) else null
                }
                else -> null
            }
        }
    }
}

/**
 * Pure Kotlin back-stack operations so navigation behavior is easy to unit test.
 */
object AppBackStack {
    val root: List<AppRoute> = listOf(AppRoute.Tab(HomeTab.HOME))

    fun serialize(stack: List<AppRoute>): ArrayList<String> =
        ArrayList((if (stack.isEmpty()) root else stack).map { it.serialize() })

    fun deserialize(raw: List<String>?): List<AppRoute> {
        val parsed = raw?.mapNotNull { AppRoute.deserialize(it) }.orEmpty()
        return when {
            parsed.isEmpty() -> root
            parsed.first() != AppRoute.Tab(HomeTab.HOME) ->
                if (parsed.size == 1 && parsed.first() is AppRoute.Tab) parsed
                else listOf(AppRoute.Tab(HomeTab.HOME)) + parsed
            else -> parsed
        }
    }

    fun push(stack: List<AppRoute>, route: AppRoute): List<AppRoute> {
        val cur = if (stack.isEmpty()) root else stack
        if (cur.last() == route) return cur
        return cur + route
    }

    fun selectTab(stack: List<AppRoute>, tab: HomeTab): List<AppRoute> {
        val target = AppRoute.Tab(tab)
        val cur = if (stack.isEmpty()) root else stack
        if (cur.last() == target) return cur
        if (tab == HomeTab.HOME) {
            return root
        }
        val filtered = cur.filterIndexed { index, r -> index == 0 || r != target }
        return (filtered + target).takeLast(12).let { trimmed ->
            if (trimmed.first() == AppRoute.Tab(HomeTab.HOME)) trimmed
            else listOf(AppRoute.Tab(HomeTab.HOME)) + trimmed
        }
    }

    fun pop(stack: List<AppRoute>): List<AppRoute> {
        val cur = if (stack.isEmpty()) root else stack
        return if (cur.size > 1) cur.dropLast(1) else cur
    }

    fun replaceTop(stack: List<AppRoute>, route: AppRoute): List<AppRoute> {
        val cur = if (stack.isEmpty()) root else stack
        return cur.dropLast(1) + route
    }

    fun currentTab(stack: List<AppRoute>): HomeTab {
        val cur = if (stack.isEmpty()) root else stack
        return cur.asReversed().firstNotNullOfOrNull { r ->
            when (r) {
                is AppRoute.Tab -> r.tab
                is AppRoute.DriveDetail, AppRoute.DriveSettings, AppRoute.FolderPicker -> HomeTab.DRIVE
                is AppRoute.Folder -> HomeTab.FOLDERS
                AppRoute.Downloads, AppRoute.StorageManager, AppRoute.Search -> null
            }
        } ?: HomeTab.HOME
    }

    fun currentFolder(stack: List<AppRoute>): String? =
        (stack.lastOrNull() as? AppRoute.Folder)?.key
}
