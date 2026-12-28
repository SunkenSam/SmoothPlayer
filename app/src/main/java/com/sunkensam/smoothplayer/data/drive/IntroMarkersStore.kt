package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class IntroMarker(
    val startSec: Double,
    val endSec: Double,
)

/**
 * Stores per-season manual Intro start/end overrides (Plan 2, Phase 10).
 * Used when a video has no `Intro` / `Opening` chapter.
 */
class IntroMarkersStore(context: Context) {
    private val file = JsonFile(context.applicationContext, "intro_markers.json")
    private val map = LinkedHashMap<String, IntroMarker>()

    init { load() }

    private fun load() {
        val arr = file.readArray() ?: return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = o.optString("key")
            val start = o.optDouble("startSec", -1.0)
            val end = o.optDouble("endSec", -1.0)
            if (key.isNotBlank() && start >= 0.0 && end > start) {
                map[key] = IntroMarker(start, end)
            }
        }
    }

    private fun save() {
        val arr = JSONArray()
        map.forEach { (k, v) ->
            arr.put(JSONObject().apply {
                put("key", k)
                put("startSec", v.startSec)
                put("endSec", v.endSec)
            })
        }
        file.write(arr)
    }

    @Synchronized fun get(key: String): IntroMarker? = map[key]

    @Synchronized fun set(key: String, startSec: Double, endSec: Double) {
        if (key.isBlank() || startSec < 0.0 || endSec <= startSec) return
        map[key] = IntroMarker(startSec, endSec)
        save()
    }

    @Synchronized fun remove(key: String) {
        if (map.remove(key) != null) save()
    }
}
