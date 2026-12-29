package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Atomic JSON file persistence: write temp + rename, like a file-backed HistoryStore. */
class JsonFile(context: Context, name: String) {
    private val file = File(context.applicationContext.filesDir, name)
    @Synchronized fun readObject(): JSONObject? = try {
        if (file.exists()) JSONObject(file.readText()) else null
    } catch (_: Exception) { null }
    @Synchronized fun readArray(): JSONArray? = try {
        if (file.exists()) JSONArray(file.readText()) else null
    } catch (_: Exception) { null }
    @Synchronized fun write(text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        java.io.FileOutputStream(tmp).use { fos ->
            fos.write(text.toByteArray(Charsets.UTF_8))
            fos.flush()
            try { fos.fd.sync() } catch (_: Throwable) {}
        }
        if (!tmp.renameTo(file)) {
            java.io.FileOutputStream(file).use { fos ->
                fos.write(text.toByteArray(Charsets.UTF_8))
                fos.flush()
                try { fos.fd.sync() } catch (_: Throwable) {}
            }
            tmp.delete()
        }
    }
    fun write(obj: JSONObject) = write(obj.toString())
    fun write(arr: JSONArray) = write(arr.toString())
}
