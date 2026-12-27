package com.sunkensam.smoothplayer

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * VLC-like library home: MediaStore scan into Videos / Audio / Folders tabs,
 * with thumbnails, search, sort and rescan. Open file / Open stream / Recents
 * stay reachable (menu + Recent tab). Tap plays in PlayerActivity.
 */
class MainActivity : AppCompatActivity() {

    data class MediaItem(
        val id: Long, val title: String, val uri: Uri, val isVideo: Boolean,
        val durationMs: Long, val sizeBytes: Long, val dateAddedSec: Long,
        val folder: String, val mime: String
    )

    private data class Row(val title: String, val subtitle: String,
                           val item: MediaItem? = null, val folder: String? = null,
                           val recentUri: String? = null)

    private enum class Tab { VIDEOS, AUDIO, FOLDERS, RECENT }
    private enum class Sort { NAME, DATE, SIZE, DURATION }

    private var tab = Tab.VIDEOS
    private var sort: Sort = Sort.DATE
    private var query = ""
    private var folderFilter: String? = null

    private var videos: List<MediaItem> = emptyList()
    private var audios: List<MediaItem> = emptyList()
    private var rows: List<Row> = emptyList()

    private lateinit var listView: GridView
    private lateinit var heroSection: LinearLayout
    private lateinit var heroRow: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var tabButtons: Map<Tab, Button>
    private lateinit var adapter: LibraryAdapter

    private val scanExecutor = Executors.newSingleThreadExecutor()
    private val thumbExecutor = Executors.newFixedThreadPool(4)
    private val thumbCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sort = Sort.values().getOrElse(
            getSharedPreferences("smooth", MODE_PRIVATE).getInt("lib_sort", Sort.DATE.ordinal)
        ) { Sort.DATE }
        buildUi()
        if (hasPermission()) rescan() else requestPermission()
    }

    override fun onResume() {
        super.onResume()
        if (::listView.isInitialized && tab == Tab.RECENT) refreshRows()
    }

    override fun onDestroy() {
        scanExecutor.shutdownNow(); thumbExecutor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (folderFilter != null) { folderFilter = null; refreshRows() }
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------- UI ----------
    private fun buildUi() {
        val bg = Color.parseColor("#0B0F14")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
            val side = if (resources.displayMetrics.widthPixels / resources.displayMetrics.density > 900) dp(36) else dp(16)
            setPadding(side, dp(28), side, dp(8))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(text("▶  Smooth Player", 28f, Color.WHITE, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(iconButton("⟳") { if (hasPermission()) rescan() else requestPermission() })
        header.addView(iconButton("⋮") { showMenu(it) })
        root.addView(header)
        root.addView(text("Library  •  VLC-style UI  •  MPV engine", 13f, Color.parseColor("#9FB3C8")))

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }
        val search = EditText(this).apply {
            hint = "Search library…"; setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B")); textSize = 15f
            background = GradientDrawable().apply { setColor(Color.argb(220, 22, 32, 43)); cornerRadius = dp(14).toFloat() }
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim()?.lowercase() ?: ""; refreshRows() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        searchRow.addView(search)
        searchRow.addView(iconButton("⇅") { showSortDialog() })
        root.addView(searchRow)

        // Continue watching hero row (Home concept 4)
        heroSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        heroSection.addView(text("Continue watching", 17f, Color.WHITE, true))
        val heroScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        heroRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(10)) }
        heroScroll.addView(heroRow)
        heroSection.addView(heroScroll)
        root.addView(heroSection)

        val tabsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
        tabButtons = Tab.values().associateWith { t ->
            Button(this).apply {
                text = when (t) { Tab.VIDEOS -> "Videos"; Tab.AUDIO -> "Audio"; Tab.FOLDERS -> "Folders"; Tab.RECENT -> "Recent" }
                textSize = 14f; isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(dp(2), 0, dp(2), 0) }
                setOnClickListener { tab = t; folderFilter = null; paintTabs(); refreshRows() }
                tabsRow.addView(this)
            }
        }
        root.addView(tabsRow)

        statusView = text("", 13f, Color.parseColor("#9FB3C8"))
        root.addView(statusView)

        adapter = LibraryAdapter()
        listView = GridView(this).apply {
            setBackgroundColor(bg)
            val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
            numColumns = when { widthDp >= 1100 -> 3; widthDp >= 650 -> 2; else -> 1 }
            horizontalSpacing = dp(12); verticalSpacing = dp(12)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            adapter = this@MainActivity.adapter
            setOnItemClickListener { _, _, pos, _ -> onRowTap(rows.getOrNull(pos) ?: return@setOnItemClickListener) }
            setOnItemLongClickListener { _, _, pos, _ ->
                rows.getOrNull(pos)?.item?.let { showItemOptions(it); true } ?: false
            }
        }
        root.addView(listView)
        setContentView(root)
        paintTabs()
    }

    private fun paintTabs() {
        for ((t, b) in tabButtons) {
            val selected = t == tab
            b.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (selected) "#FF7A1A" else "#16202B")); cornerRadius = dp(12).toFloat()
            }
            b.setTextColor(if (selected) Color.WHITE else Color.parseColor("#9FB3C8"))
        }
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Open file"); menu.add("Open stream URL")
            menu.add("⟳  Rescan library"); menu.add("About & licences")
            setOnMenuItemClickListener {
                when (it.title.toString()) {
                    "Open file" -> openFile()
                    "Open stream URL" -> openUrlDialog()
                    "⟳  Rescan library" -> if (hasPermission()) rescan() else requestPermission()
                    else -> showAbout()
                }; true
            }
            show()
        }
    }

    private fun showSortDialog() {
        val labels = arrayOf("Name", "Date added", "Size", "Duration")
        AlertDialog.Builder(this).setTitle("Sort by")
            .setSingleChoiceItems(labels, sort.ordinal) { d, which ->
                sort = Sort.values()[which]
                getSharedPreferences("smooth", MODE_PRIVATE).edit().putInt("lib_sort", which).apply()
                d.dismiss(); refreshRows()
            }.show()
    }

    private fun showItemOptions(item: MediaItem) {
        AlertDialog.Builder(this).setTitle(item.title)
            .setItems(arrayOf("Play", "Details")) { _, which ->
                if (which == 0) play(item.uri, item.title) else showDetails(item)
            }.show()
    }

    private fun showDetails(item: MediaItem) {
        val date = SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault())
            .format(Date(item.dateAddedSec * 1000))
        AlertDialog.Builder(this).setTitle(item.title)
            .setMessage("Folder: ${item.folder.ifEmpty { "—" }}\n" +
                "Duration: ${fmtDuration(item.durationMs)}\nSize: ${fmtSize(item.sizeBytes)}\n" +
                "Added: $date\nType: ${item.mime.ifEmpty { if (item.isVideo) "video" else "audio" }}")
            .setPositiveButton("Play") { _, _ -> play(item.uri, item.title) }
            .setNegativeButton("Close", null).show()
    }

    // ---------- permission + scan ----------
    private fun neededPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33)
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun hasPermission() = neededPermissions().any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermission() {
        statusView.text = "Allow media access to scan your library…"
        ActivityCompat.requestPermissions(this, neededPermissions(), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7) {
            if (hasPermission()) rescan()
            else statusView.text = "Media permission denied — tap ⟳ to allow, or use ⋮ → Open file."
        }
    }

    private fun rescan() {
        statusView.text = "Scanning library…"
        scanExecutor.execute {
            val v = try { queryMedia(video = true) } catch (_: Exception) { emptyList() }
            val a = try { queryMedia(video = false) } catch (_: Exception) { emptyList() }
            runOnUiThread {
                videos = v; audios = a
                statusView.text = "${v.size} videos  •  ${a.size} audio"
                refreshRows()
            }
        }
    }

    private fun queryMedia(video: Boolean): List<MediaItem> {
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                         else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val modern = Build.VERSION.SDK_INT >= 29
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.MIME_TYPE
        )
        if (modern) {
            projection += MediaStore.MediaColumns.DURATION
            projection += MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION") projection += MediaStore.MediaColumns.DATA
        }
        val out = mutableListOf<MediaItem>()
        contentResolver.query(collection, projection.toTypedArray(), null, null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iSize = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val iDate = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
            val iMime = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val iDur = if (modern) c.getColumnIndex(MediaStore.MediaColumns.DURATION) else -1
            val iFolder = c.getColumnIndex(
                if (modern) MediaStore.MediaColumns.RELATIVE_PATH
                else @Suppress("DEPRECATION") MediaStore.MediaColumns.DATA)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val rawFolder = if (iFolder >= 0) c.getString(iFolder) ?: "" else ""
                val folder = if (modern) rawFolder.trim('/')
                    else rawFolder.substringBeforeLast('/').substringAfterLast('/')
                out += MediaItem(
                    id = id,
                    title = c.getString(iName) ?: "Untitled",
                    uri = ContentUris.withAppendedId(collection, id),
                    isVideo = video,
                    durationMs = if (iDur >= 0) c.getLong(iDur) else 0L,
                    sizeBytes = if (iSize >= 0) c.getLong(iSize) else 0L,
                    dateAddedSec = if (iDate >= 0) c.getLong(iDate) else 0L,
                    folder = folder,
                    mime = if (iMime >= 0) c.getString(iMime) ?: "" else ""
                )
            }
        }
        return out
    }

    // ---------- rows ----------
    private fun sorted(items: List<MediaItem>): List<MediaItem> = when (sort) {
        Sort.NAME -> items.sortedBy { it.title.lowercase() }
        Sort.DATE -> items.sortedByDescending { it.dateAddedSec }
        Sort.SIZE -> items.sortedByDescending { it.sizeBytes }
        Sort.DURATION -> items.sortedByDescending { it.durationMs }
    }

    private fun filtered(items: List<MediaItem>): List<MediaItem> =
        if (query.isEmpty()) items
        else items.filter { it.title.lowercase().contains(query) || it.folder.lowercase().contains(query) }

    private fun itemRow(item: MediaItem) = Row(
        title = item.title,
        subtitle = listOf(fmtDuration(item.durationMs), fmtSize(item.sizeBytes),
            item.folder.substringAfterLast('/')).filter { it.isNotEmpty() && it != "0:00" }
            .joinToString("  •  "),
        item = item
    )

    private fun refreshRows() {
        rows = when {
            folderFilter != null -> {
                statusView.text = "$folderFilter  (back to return)"
                sorted(filtered((videos + audios).filter { it.folder == folderFilter })).map(::itemRow)
            }
            tab == Tab.VIDEOS -> sorted(filtered(videos)).map(::itemRow)
            tab == Tab.AUDIO -> sorted(filtered(audios)).map(::itemRow)
            tab == Tab.FOLDERS -> {
                val groups = filtered(videos + audios).groupBy { it.folder.ifEmpty { "(root)" } }
                groups.entries.sortedBy { it.key.lowercase() }.map { (folder, items) ->
                    Row("${folder.substringAfterLast('/').ifEmpty { folder }}",
                        "$folder  •  ${items.size} items", folder = folder)
                }
            }
            else -> recentRows()
        }
        if (rows.isEmpty() && hasPermission() && folderFilter == null && tab != Tab.RECENT)
            statusView.text = if (query.isEmpty()) "Nothing found — tap ⟳ to rescan."
                              else "No matches for “$query”."
        else if (folderFilter == null && tab != Tab.RECENT && hasPermission())
            statusView.text = "${videos.size} videos  •  ${audios.size} audio"
        adapter.notifyDataSetChanged()
        refreshHero()
    }

    private fun refreshHero() {
        if (!::heroSection.isInitialized) return
        val prefs = getSharedPreferences("smooth", MODE_PRIVATE)
        val recents = prefs.getStringSet("recent", emptySet())?.toList()?.sortedDescending() ?: emptyList()
        val show = recents.isNotEmpty() && query.isEmpty() && folderFilter == null && tab == Tab.VIDEOS
        heroSection.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        heroRow.removeAllViews()
        for (entry in recents.take(8)) {
            val parts = entry.split("\n", limit = 2)
            val uri = parts.getOrNull(1) ?: continue
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.argb(225, 24, 34, 48)); cornerRadius = dp(16).toFloat()
                }
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = LinearLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(0, 0, dp(12), 0) }
                setOnClickListener { play(Uri.parse(uri), parts[0]) }
            }
            card.addView(text("▶", 22f, Color.parseColor("#FF7A1A"), true))
            card.addView(text(parts[0], 15f, Color.WHITE, true).apply { maxLines = 2 })
            val saved = prefs.getFloat("pos:${Uri.parse(uri).hashCode()}", 0f)
            card.addView(text(if (saved > 10) "Resume at ${fmtDuration((saved * 1000).toLong())}" else "Recently played",
                12f, Color.parseColor("#9FB3C8")))
            heroRow.addView(card)
        }
    }

    private fun recentRows(): List<Row> {
        val prefs = getSharedPreferences("smooth", MODE_PRIVATE)
        val items = prefs.getStringSet("recent", emptySet())?.toList()?.sortedDescending() ?: emptyList()
        if (items.isEmpty()) statusView.text = "Nothing played yet."
        else statusView.text = "Recently played"
        return items.take(30).mapNotNull { entry ->
            val parts = entry.split("\n", limit = 2)
            val uri = parts.getOrNull(1) ?: return@mapNotNull null
            Row(parts[0], uri, recentUri = uri)
        }
    }

    private fun onRowTap(row: Row) {
        when {
            row.item != null -> play(row.item.uri, row.item.title)
            row.folder != null -> { folderFilter = row.folder; refreshRows() }
            row.recentUri != null -> play(Uri.parse(row.recentUri),
                row.title)
        }
    }

    // ---------- adapter + thumbnails ----------
    private inner class LibraryAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(pos: Int) = rows[pos]
        override fun getItemId(pos: Int) = pos.toLong()

        override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[pos]
            val holder: ViewHolder
            val view: LinearLayout
            if (convertView == null) {
                view = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(Color.argb(225, 18, 26, 36)); cornerRadius = dp(16).toFloat()
                    }
                    setPadding(dp(10), dp(10), dp(10), dp(12))
                }
                val frame = FrameLayout(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(150))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#1C2836")); cornerRadius = dp(12).toFloat()
                    }
                    clipToOutline = true
                }
                val thumb = ImageView(this@MainActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
                val placeholder = TextView(this@MainActivity).apply {
                    textSize = 22f; gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
                frame.addView(placeholder); frame.addView(thumb)
                val texts = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(2), dp(10), dp(2), 0)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val title = TextView(this@MainActivity).apply {
                    textSize = 15f; setTextColor(Color.WHITE); maxLines = 2
                }
                val sub = TextView(this@MainActivity).apply {
                    textSize = 12f; setTextColor(Color.parseColor("#9FB3C8")); maxLines = 1
                }
                texts.addView(title); texts.addView(sub)
                view.addView(frame); view.addView(texts)
                holder = ViewHolder(thumb, placeholder, title, sub)
                view.tag = holder
            } else {
                view = convertView as LinearLayout
                holder = view.tag as ViewHolder
            }
            holder.title.text = row.title
            holder.sub.text = row.subtitle
            holder.placeholder.text = when {
                row.folder != null -> "▦"
                row.item?.isVideo == true -> "▶"
                row.item != null -> "♪"
                else -> "▶"
            }
            holder.placeholder.setTextColor(Color.parseColor("#FFB37A"))
            holder.thumb.setImageBitmap(null)
            holder.thumb.tag = null
            row.item?.let { loadThumb(it, holder.thumb) }
            return view
        }
    }

    private class ViewHolder(val thumb: ImageView, val placeholder: TextView,
                             val title: TextView, val sub: TextView)

    private fun loadThumb(item: MediaItem, into: ImageView) {
        val key = item.uri.toString()
        thumbCache.get(key)?.let { into.setImageBitmap(it); return }
        into.tag = key
        thumbExecutor.execute {
            val bmp = try {
                if (Build.VERSION.SDK_INT >= 29)
                    contentResolver.loadThumbnail(item.uri, Size(320, 180), null)
                else if (item.isVideo)
                    @Suppress("DEPRECATION") MediaStore.Video.Thumbnails.getThumbnail(
                        contentResolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
                else null
            } catch (_: Exception) { null }
            if (bmp != null) {
                thumbCache.put(key, bmp)
                runOnUiThread { if (into.tag == key) into.setImageBitmap(bmp) }
            }
        }
    }

    // ---------- open / play (v1.0.0 behaviour kept) ----------
    private fun openFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION") startActivityForResult(intent, 42)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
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

    private fun showAbout() {
        AlertDialog.Builder(this).setTitle("Smooth Player")
            .setMessage("Personal open-source player.\n\nEngine: libmpv / MPV with FFmpeg (prebuilt AAR dev.jdtech.mpv:libmpv:0.5.1).\n\nMPV is LGPLv2.1+ (some builds GPL), FFmpeg is LGPL/GPL depending on build options; the distributed libmpv AAR is effectively GPL-3.0-or-later. This app's source is public to satisfy those terms.\n\nNot affiliated with VLC / VideoLAN or MPV.")
            .setPositiveButton("OK", null).show()
    }

    private fun play(uri: Uri, title: String) {
        startActivity(Intent(this, PlayerActivity::class.java).apply {
            action = Intent.ACTION_VIEW; data = uri
            putExtra("title", title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    // ---------- helpers ----------
    private fun fmtDuration(ms: Long): String {
        if (ms <= 0) return ""
        val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    private fun fmtSize(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes >= 1_000_000_000 -> "%.2f GB".format(bytes / 1e9)
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1e6)
        bytes >= 1_000 -> "%.0f KB".format(bytes / 1e3)
        else -> "$bytes B"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(4))
    }
    private fun iconButton(label: String, onClick: (View) -> Unit) = Button(this).apply {
        text = label; textSize = 18f; setTextColor(Color.WHITE)
        setBackgroundColor(Color.parseColor("#16202B"))
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(44)).apply { setMargins(dp(4), 0, 0, 0) }
        setOnClickListener { onClick(it) }
    }
}
