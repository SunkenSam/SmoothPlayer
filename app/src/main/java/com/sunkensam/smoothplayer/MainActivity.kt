package com.sunkensam.smoothplayer

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var recentBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F14")) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(40), dp(24), dp(24))
        }
        root.addView(col)
        col.addView(text("▶  Smooth Player", 30f, Color.WHITE, true))
        col.addView(text("VLC-style player UI  •  MPV engine  •  smooth speed change", 14f, Color.parseColor("#9FB3C8")))
        col.addView(spacer(28))
        col.addView(button("📁  Open file") { openFile() })
        col.addView(spacer(12))
        col.addView(button("🌐  Open stream URL") { openUrlDialog() })
        col.addView(spacer(28))
        col.addView(text("Recent", 18f, Color.WHITE, true))
        recentBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(recentBox)
        col.addView(spacer(28))
        col.addView(text(
            "Tip: in File Manager+ (or any file manager), open a Google Drive video with “Open with → Smooth Player” to stream it without downloading.\n\n" +
            "Hold on the video to boost speed. The speed controller stays visible whenever the controls are shown.",
            14f, Color.parseColor("#9FB3C8")))
        col.addView(spacer(20))
        col.addView(button("About & licences") {
            AlertDialog.Builder(this).setTitle("Smooth Player")
                .setMessage("Personal open-source player.\n\nEngine: libmpv / MPV with FFmpeg (prebuilt AAR io.github.midasvo:libmpv, package dev.jdtech.mpv).\n\nMPV is LGPLv2.1+ (some builds GPL), FFmpeg is LGPL/GPL depending on build options; the distributed libmpv AAR is effectively GPL-3.0-or-later. This app's source is public to satisfy those terms.\n\nNot affiliated with VLC / VideoLAN or MPV.")
                .setPositiveButton("OK", null).show()
        })
        setContentView(root)
        refreshRecent()
    }

    override fun onResume() { super.onResume(); if (::recentBox.isInitialized) refreshRecent() }

    private fun refreshRecent() {
        recentBox.removeAllViews()
        val prefs = getSharedPreferences("smooth", MODE_PRIVATE)
        val items = prefs.getStringSet("recent", emptySet())?.toList()?.sortedDescending() ?: emptyList()
        if (items.isEmpty()) {
            recentBox.addView(text("Nothing played yet.", 14f, Color.parseColor("#64748B")))
            return
        }
        for (item in items.take(10)) {
            val parts = item.split("\n", limit = 2)
            val title = parts.getOrNull(0) ?: item
            val uri = parts.getOrNull(1) ?: continue
            recentBox.addView(button("🎬  $title") { play(Uri.parse(uri), title) })
            recentBox.addView(spacer(8))
        }
    }

    private fun openFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 42)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            play(uri, uri.lastPathSegment ?: "Video")
        }
    }

    private fun openUrlDialog() {
        val input = EditText(this).apply { hint = "https://…/video.mkv"; setTextColor(Color.BLACK) }
        AlertDialog.Builder(this).setTitle("Open stream URL").setView(input)
            .setPositiveButton("Play") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isNotEmpty()) play(Uri.parse(url), url.substringAfterLast('/').ifEmpty { "Stream" })
            }.setNegativeButton("Cancel", null).show()
    }

    private fun play(uri: Uri, title: String) {
        startActivity(Intent(this, PlayerActivity::class.java).apply {
            action = Intent.ACTION_VIEW; data = uri
            putExtra("title", title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun spacer(h: Int) = Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }
    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(4))
    }
    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 16f; gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#16202B"))
        setPadding(dp(18), dp(14), dp(18), dp(14))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        setOnClickListener { onClick() }
    }
}
