package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin Smart Downloads selection helper (Plan 2, Phase 9):
 * Picks the next unwatched missing episode after a watched episode finishes,
 * and ensures only smart-managed (never manual or Keep-flagged) files are deleted.
 */
object SmartDownloadPlanner {
    const val MIN_FREE_BYTES_BUFFER: Long = 1_073_741_824L // 1 GB spare

    /** First N unwatched episodes in order that are not already downloaded or queued. */
    fun pickNextEpisodes(
        orderedFileIds: List<String>,
        watchedIds: Set<String>,
        existingDownloadIds: Set<String>,
        limit: Int = 5,
    ): List<String> = orderedFileIds
        .filter { it !in watchedIds && it !in existingDownloadIds }
        .take(limit)

    fun canFitDownload(
        totalBytesToDownload: Long,
        availableBytes: Long,
        spareBytes: Long = MIN_FREE_BYTES_BUFFER,
    ): Boolean {
        if (availableBytes == Long.MAX_VALUE) return true
        return availableBytes - totalBytesToDownload >= spareBytes
    }

    fun shouldAutoDelete(
        fileId: String,
        smartManagedIds: Set<String>,
        keepIds: Set<String>,
        nextQueuedSuccessfully: Boolean,
    ): Boolean = nextQueuedSuccessfully && fileId in smartManagedIds && fileId !in keepIds
}

/**
 * Persists per-show Smart Downloads toggle, Keep-pinned files, and smart-managed file IDs.
 */
class SmartDownloadStore(context: Context) {
    private val file = JsonFile(context.applicationContext, "smart_downloads.json")

    private val _enabledGroups = MutableStateFlow<Set<String>>(emptySet())
    val enabledGroups: StateFlow<Set<String>> = _enabledGroups.asStateFlow()

    private val _keepFiles = MutableStateFlow<Set<String>>(emptySet())
    val keepFiles: StateFlow<Set<String>> = _keepFiles.asStateFlow()

    private val _managedFiles = MutableStateFlow<Set<String>>(emptySet())
    val managedFiles: StateFlow<Set<String>> = _managedFiles.asStateFlow()

    init { load() }

    private fun load() {
        val obj = file.readArray()?.optJSONObject(0) ?: return
        fun readSet(k: String): Set<String> {
            val a = obj.optJSONArray(k) ?: return emptySet()
            return (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }.toSet()
        }
        _enabledGroups.value = readSet("enabledGroups")
        _keepFiles.value = readSet("keepFiles")
        _managedFiles.value = readSet("managedFiles")
    }

    private fun save() {
        val obj = JSONObject().apply {
            put("enabledGroups", JSONArray(_enabledGroups.value.toList()))
            put("keepFiles", JSONArray(_keepFiles.value.toList()))
            put("managedFiles", JSONArray(_managedFiles.value.toList()))
        }
        file.write(JSONArray().put(obj))
    }

    @Synchronized fun isEnabled(groupKey: String): Boolean = groupKey in _enabledGroups.value

    @Synchronized fun setEnabled(groupKey: String, enabled: Boolean) {
        _enabledGroups.value = if (enabled) _enabledGroups.value + groupKey else _enabledGroups.value - groupKey
        save()
    }

    @Synchronized fun isKept(fileId: String): Boolean = fileId in _keepFiles.value

    @Synchronized fun toggleKeep(fileId: String): Boolean {
        val next = _keepFiles.value.toMutableSet()
        val kept = if (fileId in next) { next.remove(fileId); false } else { next.add(fileId); true }
        _keepFiles.value = next
        save()
        return kept
    }

    @Synchronized fun markManaged(fileId: String) {
        _managedFiles.value = _managedFiles.value + fileId
        save()
    }

    @Synchronized fun unmarkManaged(fileId: String) {
        _managedFiles.value = _managedFiles.value - fileId
        save()
    }
}
