package com.sunkensam.smoothplayer.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Uncapped persistent watch-state entry (Plan 2, Phase 7).
 * Keyed by Drive `fileId` for Drive items and content URI string for local items.
 * [deleted] marks removals as tombstones so Drive sync never resurrects them.
 */
data class WatchState(
    val itemId: String,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val watched: Boolean = false,
    val updatedAtMs: Long = 0L,
    val isDrive: Boolean = false,
    val deleted: Boolean = false,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Pure Kotlin watched-state threshold & sync merge rules so they are unit-testable.
 */
object WatchRules {
    /** Counted as watched at >= 90% OR within the last 2 minutes of an item >= 4 minutes long. */
    fun isWatched(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L || positionMs <= 0L) return false
        if (positionMs.toDouble() / durationMs.toDouble() >= 0.90) return true
        return durationMs >= 4 * 60_000L && positionMs >= durationMs - 2 * 60_000L
    }

    /**
     * Merge local and remote watch states item by item, keeping the newest [WatchState.updatedAtMs].
     * Tombstones ([WatchState.deleted] = true) win when newer so deleted entries never return.
     */
    fun merge(
        local: Map<String, WatchState>,
        remote: Map<String, WatchState>,
    ): Map<String, WatchState> {
        val out = LinkedHashMap<String, WatchState>(local)
        remote.forEach { (id, r) ->
            val cur = out[id]
            if (cur == null || r.updatedAtMs > cur.updatedAtMs) {
                out[id] = r
            }
        }
        return out
    }

    fun normalizeItemId(uriOrFileId: String): Pair<String, Boolean> {
        return if (uriOrFileId.startsWith("drive:")) {
            uriOrFileId.removePrefix("drive:") to true
        } else {
            uriOrFileId to false
        }
    }
}

/**
 * Unlimited SQLite-backed watch-state database (no 200-entry cap, zero Room/KSP bloat).
 * Migrates existing HistoryStore entries once on first launch.
 */
class WatchStateStore(context: Context, historyStore: HistoryStore) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val prefs = context.applicationContext.getSharedPreferences("smooth_watch_meta_v1", Context.MODE_PRIVATE)
    private val _states = MutableStateFlow<Map<String, WatchState>>(emptyMap())
    val states: StateFlow<Map<String, WatchState>> = _states.asStateFlow()

    init {
        migrateFromHistoryIfNeeded(historyStore)
        reloadAll()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS watch_state (
                item_id TEXT PRIMARY KEY NOT NULL,
                position_ms INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                watched INTEGER NOT NULL DEFAULT 0,
                updated_at_ms INTEGER NOT NULL DEFAULT 0,
                is_drive INTEGER NOT NULL DEFAULT 0,
                deleted INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_watch_drive ON watch_state (is_drive, updated_at_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    private fun migrateFromHistoryIfNeeded(historyStore: HistoryStore) {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            historyStore.entries.value.forEach { entry ->
                val (id, isDrive) = WatchRules.normalizeItemId(entry.uri)
                if (id.isBlank()) return@forEach
                val watched = entry.finished || WatchRules.isWatched(entry.positionMs, entry.durationMs)
                val values = ContentValues().apply {
                    put("item_id", id)
                    put("position_ms", entry.positionMs)
                    put("duration_ms", entry.durationMs)
                    put("watched", if (watched) 1 else 0)
                    put("updated_at_ms", entry.lastPlayedAt)
                    put("is_drive", if (isDrive) 1 else 0)
                    put("deleted", 0)
                }
                db.insertWithOnConflict("watch_state", null, values, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        prefs.edit().putBoolean(KEY_MIGRATED, true).apply()
    }

    @Synchronized
    private fun reloadAll() {
        val map = LinkedHashMap<String, WatchState>()
        readableDatabase.rawQuery(
            "SELECT item_id, position_ms, duration_ms, watched, updated_at_ms, is_drive, deleted FROM watch_state",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                map[id] = WatchState(
                    itemId = id,
                    positionMs = c.getLong(1),
                    durationMs = c.getLong(2),
                    watched = c.getInt(3) != 0,
                    updatedAtMs = c.getLong(4),
                    isDrive = c.getInt(5) != 0,
                    deleted = c.getInt(6) != 0,
                )
            }
        }
        _states.value = map
    }

    @Synchronized
    fun recordProgress(
        uriOrFileId: String,
        positionMs: Long,
        durationMs: Long,
        forceWatched: Boolean? = null,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        val (id, isDrive) = WatchRules.normalizeItemId(uriOrFileId)
        if (id.isBlank()) return
        val existing = _states.value[id]
        val effDur = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L)
        val safePos = positionMs.coerceAtLeast(0L)
        val watched = forceWatched ?: (
            (existing?.watched == true && effDur > 0L && safePos >= effDur * 0.90) ||
                WatchRules.isWatched(safePos, effDur)
            )
        val next = WatchState(
            itemId = id,
            positionMs = if (watched && forceWatched == true && effDur > 0L) effDur else safePos,
            durationMs = effDur,
            watched = watched,
            updatedAtMs = updatedAtMs,
            isDrive = isDrive || (existing?.isDrive == true),
            deleted = false,
        )
        upsertRow(next)
        _states.value = _states.value + (id to next)
    }

    @Synchronized
    fun markWatched(uriOrFileId: String, watched: Boolean, durationMs: Long = 0L) {
        val (id, isDrive) = WatchRules.normalizeItemId(uriOrFileId)
        if (id.isBlank()) return
        val existing = _states.value[id]
        val effDur = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L)
        val next = WatchState(
            itemId = id,
            positionMs = if (watched) effDur else 0L,
            durationMs = effDur,
            watched = watched,
            updatedAtMs = System.currentTimeMillis(),
            isDrive = isDrive || (existing?.isDrive == true),
            deleted = false,
        )
        upsertRow(next)
        _states.value = _states.value + (id to next)
    }

    @Synchronized
    fun markDeleted(uriOrFileId: String) {
        val (id, isDrive) = WatchRules.normalizeItemId(uriOrFileId)
        if (id.isBlank()) return
        val existing = _states.value[id]
        val next = WatchState(
            itemId = id,
            positionMs = 0L,
            durationMs = existing?.durationMs ?: 0L,
            watched = false,
            updatedAtMs = System.currentTimeMillis(),
            isDrive = isDrive || (existing?.isDrive == true),
            deleted = true,
        )
        upsertRow(next)
        _states.value = _states.value + (id to next)
    }

    @Synchronized
    fun applyMerged(merged: Map<String, WatchState>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            merged.values.forEach { state ->
                val cur = _states.value[state.itemId]
                if (cur == null || state.updatedAtMs > cur.updatedAtMs) {
                    upsertRowInternal(db, state)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        _states.value = WatchRules.merge(_states.value, merged)
    }

    fun get(uriOrFileId: String): WatchState? {
        val (id, _) = WatchRules.normalizeItemId(uriOrFileId)
        return _states.value[id]?.takeIf { !it.deleted }
    }

    fun isWatched(uriOrFileId: String): Boolean = get(uriOrFileId)?.watched == true

    fun driveEntriesForSync(): Map<String, WatchState> =
        _states.value.filterValues { it.isDrive }

    private fun upsertRow(state: WatchState) {
        upsertRowInternal(writableDatabase, state)
    }

    private fun upsertRowInternal(db: SQLiteDatabase, state: WatchState) {
        val values = ContentValues().apply {
            put("item_id", state.itemId)
            put("position_ms", state.positionMs)
            put("duration_ms", state.durationMs)
            put("watched", if (state.watched) 1 else 0)
            put("updated_at_ms", state.updatedAtMs)
            put("is_drive", if (state.isDrive) 1 else 0)
            put("deleted", if (state.deleted) 1 else 0)
        }
        db.insertWithOnConflict("watch_state", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        private const val DB_NAME = "smooth_watch_state.db"
        private const val DB_VERSION = 1
        private const val KEY_MIGRATED = "migrated_from_history_v1"
    }
}
