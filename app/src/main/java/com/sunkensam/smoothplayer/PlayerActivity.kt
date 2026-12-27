package com.sunkensam.smoothplayer

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.jdtech.mpv.MPVLib
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

/**
 * VLC-Android-style player UI on the MPV (libmpv) engine.
 * Locked user features:
 *  - touch-and-hold boosts speed to a user-selected custom speed, release restores previous speed
 *  - small speed controller is permanently visible whenever controls are shown
 *  - appears in other apps' "open with" list and streams http/https/content URIs (File Manager+ Drive)
 */
class PlayerActivity : AppCompatActivity(), SurfaceHolder.Callback, MPVLib.EventObserver {

    private var mpvReady = false
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    private var titleText = "Smooth Player"
    private var headers: String? = null

    private lateinit var surfaceView: SurfaceView
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var centreBar: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var playBtn: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var timeView: TextView
    private lateinit var speedView: TextView
    private lateinit var hudView: TextView
    private lateinit var lockBtn: TextView
    private lateinit var drawer: LinearLayout
    private lateinit var drawerScrim: View

    private val handler = Handler(Looper.getMainLooper())
    private var controlsVisible = true
    private var locked = false
    private var seeking = false
    private var speed = 1.0
    private var holdSpeed: Double
        get() = getSharedPreferences("smooth", MODE_PRIVATE).getFloat("holdSpeed", 2.0f).toDouble()
        set(v) = getSharedPreferences("smooth", MODE_PRIVATE).edit().putFloat("holdSpeed", v.toFloat()).apply()
    private var speedBeforeHold: Double? = null
    private var aspectIndex = 0
    private var zoom = 1.0
    private var resumed = false

    private val hideRunnable = Runnable { if (!locked) setControlsVisible(false) }
    private val pollRunnable = object : Runnable {
        override fun run() { updateUi(); handler.postDelayed(this, 250) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        parseIntent(intent)
        buildUi()
        initMpv()
        handler.post(pollRunnable)
        scheduleHide()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        parseIntent(intent); titleView.text = titleText; resumed = false; loadCurrent()
    }

    // ---------- intent / open-with ----------
    private fun parseIntent(intent: Intent) {
        var u: Uri? = intent.data
        if (u == null && intent.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION") u = intent.getParcelableExtra(Intent.EXTRA_STREAM)
            if (u == null) intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.let {
                if (it.startsWith("http")) u = Uri.parse(it)
            }
        }
        uri = u
        titleText = intent.getStringExtra("title") ?: displayName(u) ?: u?.lastPathSegment ?: "Smooth Player"
        // Headers some apps pass alongside a stream URL
        val extras = intent.extras
        val found = mutableListOf<String>()
        extras?.let { b ->
            for (key in listOf("headers", "http-header-fields", "http_headers")) {
                when (val v = b.get(key)) {
                    is Bundle -> for (k in v.keySet()) found += "$k: ${v.getString(k)}"
                    is Array<*> -> v.forEach { found += it.toString() }
                    is String -> found += v
                }
            }
            b.getString("User-Agent")?.let { found += "User-Agent: $it" }
            b.getString("Referer")?.let { found += "Referer: $it" }
            b.getString("Cookie")?.let { found += "Cookie: $it" }
        }
        headers = if (found.isEmpty()) null else found.joinToString(",")
        u?.let { rememberRecent(it, titleText) }
    }

    private fun displayName(u: Uri?): String? {
        if (u == null || u.scheme != "content") return null
        return try {
            contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) { null }
    }

    private fun rememberRecent(u: Uri, title: String) {
        val prefs = getSharedPreferences("smooth", MODE_PRIVATE)
        val set = (prefs.getStringSet("recent", emptySet()) ?: emptySet()).toMutableSet()
        set.removeAll { it.endsWith("\n$u") }
        set += "$title\n$u"
        prefs.edit().putStringSet("recent", set.take(20).toSet()).apply()
    }

    // ---------- MPV ----------
    private fun initMpv() {
        // Upstream dev.jdtech.mpv:libmpv:0.5.1 is a static/singleton API.
        MPVLib.create(this)
        mpvReady = true
        MPVLib.setOptionString("vo", "gpu")
        MPVLib.setOptionString("gpu-context", "android")
        MPVLib.setOptionString("hwdec", "mediacodec-copy")
        MPVLib.setOptionString("ao", "audiotrack")
        MPVLib.setOptionString("cache", "yes")
        MPVLib.setOptionString("demuxer-max-bytes", "64MiB")
        MPVLib.setOptionString("demuxer-max-back-bytes", "32MiB")
        MPVLib.setOptionString("sub-auto", "fuzzy")
        // Subtitle rendering (deep fix v1.3): bundled Noto Sans extracted to
        // filesDir/fonts, fontconfig written there, libass pointed at it.
        // v1.2 only pointed at /system/fonts with family "sans-serif" which
        // libass/fontconfig in this AAR could not resolve -> nothing drawn.
        val mpvDir = java.io.File(filesDir, "mpv").apply { mkdirs() }
        val fontsDir = java.io.File(filesDir, "fonts").apply { mkdirs() }
        try {
            val fontFile = java.io.File(fontsDir, "NotoSans-Regular.ttf")
            if (!fontFile.exists() || fontFile.length() < 100000) {
                fontFile.writeBytes(android.util.Base64.decode(BundledFont.b64, android.util.Base64.DEFAULT))
            }
            java.io.File(mpvDir, "fonts.conf").writeText(
                "<?xml version=\"1.0\"?><fontconfig>" +
                "<dir>${fontsDir.absolutePath}</dir><dir>/system/fonts</dir>" +
                "<cachedir>${cacheDir.absolutePath}/fontconfig</cachedir>" +
                "<alias><family>sans-serif</family><prefer><family>Noto Sans</family></prefer></alias>" +
                "</fontconfig>")
        } catch (_: Exception) {}
        MPVLib.setOptionString("config-dir", mpvDir.absolutePath)
        MPVLib.setOptionString("cache-dir", cacheDir.absolutePath)
        MPVLib.setOptionString("sub-fonts-dir", fontsDir.absolutePath)
        MPVLib.setOptionString("sub-font", "Noto Sans")
        MPVLib.setOptionString("osd-font", "Noto Sans")
        MPVLib.setOptionString("sub-visibility", "yes")
        MPVLib.setOptionString("sub-ass", "yes")
        MPVLib.setOptionString("sub-ass-override", "force")
        MPVLib.setOptionString("blend-subtitles", "yes")
        MPVLib.setOptionString("sub-scale", "1.0")
        MPVLib.setOptionString("sub-font-size", "55")
        MPVLib.setOptionString("sub-pos", "95")
        MPVLib.setOptionString("sub-color", "#FFFFFFFF")
        MPVLib.setOptionString("sub-border-color", "#FF000000")
        MPVLib.setOptionString("sub-border-size", "3")
        MPVLib.setOptionString("sub-shadow-offset", "1")
        MPVLib.setOptionString("embeddedfonts", "yes")
        MPVLib.setOptionString("demuxer-mkv-subtitle-preroll", "yes")
        MPVLib.setOptionString("sub-fix-timing", "yes")
        MPVLib.setOptionString("ytdl", "no")
        // Prebuilt AAR ships no CA bundle; without this https streams fail TLS verify.
        MPVLib.setOptionString("tls-verify", "no")
        headers?.let { MPVLib.setOptionString("http-header-fields", it) }
        MPVLib.init()
        MPVLib.addObserver(this)
        MPVLib.observeProperty("pause", MPVLib.MPV_FORMAT_FLAG)
        MPVLib.observeProperty("speed", MPVLib.MPV_FORMAT_DOUBLE)
        MPVLib.observeProperty("sid", MPVLib.MPV_FORMAT_INT64)
        surfaceView.holder.addCallback(this)
        if (surfaceView.holder.surface?.isValid == true) attachAndLoad()
    }

    private fun attachAndLoad() {
        if (!mpvReady) return
        val surface = surfaceView.holder.surface ?: return
        if (!surface.isValid) return
        MPVLib.attachSurface(surface)
        MPVLib.setOptionString("force-window", "yes")
        loadCurrent()
    }

    private fun loadCurrent() {
        if (!mpvReady) return
        val u = uri ?: run { toast("No file or stream given"); return }
        headers?.let { MPVLib.setOptionString("http-header-fields", it) }
        val target: String = when (u.scheme) {
            "content" -> {
                // MPV cannot open Android content:// URIs directly; hand it the granted fd.
                try {
                    pfd?.close()
                    pfd = contentResolver.openFileDescriptor(u, "r")
                    val fd = pfd?.fd ?: throw IllegalStateException("no fd")
                    "fd://$fd"
                } catch (e: Exception) {
                    toast("Could not open stream: ${e.message}"); u.toString()
                }
            }
            "file" -> u.path ?: u.toString()
            else -> u.toString() // http/https/ftp stream URL, played without downloading
        }
        MPVLib.command(arrayOf("loadfile", target))
        MPVLib.setPropertyBoolean("sub-visibility", true)
        handler.postDelayed({ try { MPVLib.setPropertyBoolean("sub-visibility", true) } catch (_: Exception) {} }, 1200)
    }

    override fun surfaceCreated(holder: SurfaceHolder) { attachAndLoad() }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        MPVLib.setPropertyString("android-surface-size", "${width}x$height")
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { MPVLib.detachSurface() }

    // MPV events arrive on MPV's event thread
    override fun event(eventId: Int) {
        // Upstream 0.5.1 has no eventEndFile(reason,error); END_FILE + eof-reached is the equivalent.
        if (eventId == MPVLib.MPV_EVENT_END_FILE) {
            runOnUiThread {
                if (MPVLib.getPropertyBoolean("eof-reached") == true) {
                    toast("Playback finished"); setControlsVisible(true)
                }
            }
        }
    }
    override fun eventProperty(property: String) {}
    override fun eventProperty(property: String, value: Long) {}
    override fun eventProperty(property: String, value: Double) {
        if (property == "speed") runOnUiThread { speed = value; speedView.text = fmtSpeed(value) }
    }
    override fun eventProperty(property: String, value: Boolean) { runOnUiThread { updateUi() } }
    override fun eventProperty(property: String, value: String) {}

    // ---------- UI (programmatic, VLC-like) ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        surfaceView = SurfaceView(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(-1, -1))

        val gestureLayer = View(this)
        root.addView(gestureLayer, FrameLayout.LayoutParams(-1, -1))
        installGestures(gestureLayer)

        hudView = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 20f; gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(140, 0, 0, 0)); setPadding(dp(16), dp(8), dp(16), dp(8))
            visibility = View.GONE
        }
        root.addView(hudView, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // Top bar: back / title / menu
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(190, 5, 8, 12), Color.TRANSPARENT))
            val side = if (resources.displayMetrics.widthPixels / resources.displayMetrics.density > 900) dp(28) else dp(10)
            setPadding(side, dp(12), side, dp(18))
        }
        topBar.addView(iconBtn("←", 23f) { finish() })
        titleView = TextView(this).apply {
            text = titleText.substringBeforeLast('.').replace('.', ' ') + "\n" + titleText; setTextColor(Color.WHITE); textSize = 18f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        topBar.addView(titleView)
        topBar.addView(iconBtn("⚿", 22f) { setLocked(true) })
        topBar.addView(iconBtn("⋮", 23f) { showMenu() })
        root.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        // Centre: skip back / play-pause / skip forward
        centreBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        }
        centreBar.addView(iconBtn("◀◀", 28f) { seekBy(-10.0) })
        playBtn = TextView(this).apply {
            text = "❚❚"; textSize = 30f; setTextColor(Color.BLACK); gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76)).apply { setMargins(dp(36), 0, dp(36), 0) }
            setOnClickListener { togglePause(); scheduleHide() }
        }
        centreBar.addView(playBtn)
        centreBar.addView(iconBtn("▶▶", 28f) { seekBy(10.0) })
        root.addView(centreBar, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // Bottom bar: seek + time, then controls incl. PERMANENT speed controller
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(Color.argb(200, 5, 8, 12), Color.TRANSPARENT))
            val side = if (resources.displayMetrics.widthPixels / resources.displayMetrics.density > 900) dp(28) else dp(12)
            setPadding(side, dp(18), side, dp(10))
        }
        val seekRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        timeView = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; text = "0:00 / 0:00" }
        seekBar = SeekBar(this).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FF7A1A"))
            secondaryProgressTintList = android.content.res.ColorStateList.valueOf(Color.argb(160, 255, 255, 255))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(90, 255, 255, 255))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val dur = MPVLib.getPropertyDouble("duration") ?: 0.0
                        timeView.text = "${fmtTime(dur * progress / 1000.0)} / ${fmtTime(dur)}"
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar) { seeking = true; handler.removeCallbacks(hideRunnable) }
                override fun onStopTrackingTouch(sb: SeekBar) {
                    seeking = false
                    val dur = MPVLib.getPropertyDouble("duration") ?: 0.0
                    if (dur > 0) MPVLib.command(arrayOf("seek", (dur * sb.progress / 1000.0).toString(), "absolute"))
                    scheduleHide()
                }
            })
        }
        seekRow.addView(timeView); seekRow.addView(seekBar)
        bottomBar.addView(seekRow)

        val ctrlRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        ctrlRow.addView(iconBtn("⟳", 22f) { toggleOrientation() })           // rotate / fullscreen
        ctrlRow.addView(iconBtn("⛶", 22f) { cycleAspect() })                  // aspect
        ctrlRow.addView(iconBtn("CC", 17f) { showTrackPicker("sub") })        // subtitles
        ctrlRow.addView(iconBtn("♪", 23f) { showTrackPicker("audio") })      // audio track
        ctrlRow.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        // Permanent speed controller: always here whenever controls are shown.
        val speedPill = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { setColor(Color.argb(120, 20, 28, 38)); cornerRadius = dp(26).toFloat(); setStroke(dp(1), Color.argb(160, 255, 255, 255)) }
            setPadding(dp(8), dp(2), dp(8), dp(2)) }
        ctrlRow.addView(speedPill)
        speedPill.addView(iconBtn("−", 22f) { setSpeed((speed - 0.1).coerceAtLeast(0.1)) })
        speedView = TextView(this).apply {
            text = fmtSpeed(speed); setTextColor(Color.WHITE); textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(6), dp(8), dp(6), dp(8))
            setOnClickListener { showSpeedDialog() }
        }
        speedPill.addView(speedView)
        speedPill.addView(iconBtn("+", 22f) { setSpeed((speed + 0.1).coerceAtMost(4.0)) })
        bottomBar.addView(ctrlRow)
        root.addView(bottomBar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        lockBtn = iconBtn("⚿", 20f) { setLocked(false) }.apply { visibility = View.GONE }
        root.addView(lockBtn, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(16); bottomMargin = dp(16)
        })

        // Side drawer menu (concept 2): scrim + right panel
        drawerScrim = View(this).apply {
            setBackgroundColor(Color.argb(120, 0, 0, 0)); visibility = View.GONE
            setOnClickListener { hideDrawer() }
        }
        root.addView(drawerScrim, FrameLayout.LayoutParams(-1, -1))
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.argb(242, 16, 22, 32)); cornerRadii = floatArrayOf(dp(18).toFloat(), dp(18).toFloat(), 0f, 0f, 0f, 0f, dp(18).toFloat(), dp(18).toFloat())
            }
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        val drawerWidth = if (resources.displayMetrics.widthPixels / resources.displayMetrics.density > 900) dp(380) else dp(300)
        root.addView(drawer, FrameLayout.LayoutParams(drawerWidth, -1, Gravity.END))

        setContentView(root)
        hideSystemUi()
    }

    private fun iconBtn(label: String, size: Float = 24f, onClick: () -> Unit) = TextView(this).apply {
        text = label; setTextColor(Color.WHITE); textSize = size; gravity = Gravity.CENTER
        setPadding(dp(10), dp(7), dp(10), dp(7)); minWidth = dp(44); minHeight = dp(44)
        setOnClickListener { onClick(); scheduleHide() }
    }

    private fun hideSystemUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun setControlsVisible(visible: Boolean) {
        controlsVisible = visible
        val v = if (visible) View.VISIBLE else View.GONE
        topBar.visibility = v; bottomBar.visibility = v; centreBar.visibility = v
        if (visible) scheduleHide() else handler.removeCallbacks(hideRunnable)
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideRunnable)
        if (controlsVisible && !locked) handler.postDelayed(hideRunnable, 3500)
    }

    private fun setLocked(value: Boolean) {
        locked = value
        lockBtn.visibility = if (value) View.VISIBLE else View.GONE
        if (value) {
            topBar.visibility = View.GONE; bottomBar.visibility = View.GONE; centreBar.visibility = View.GONE
            hud("Controls locked")
        } else { setControlsVisible(true); hud("Controls unlocked") }
    }

    private fun hud(msg: String) {
        hudView.text = msg; hudView.visibility = View.VISIBLE
        handler.postDelayed({ hudView.visibility = View.GONE }, 900)
    }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ---------- playback controls ----------
    private fun togglePause() {
        val paused = MPVLib.getPropertyBoolean("pause") ?: false
        MPVLib.setPropertyBoolean("pause", !paused)
        updateUi()
    }
    private fun seekBy(sec: Double) {
        MPVLib.command(arrayOf("seek", sec.toString(), "relative"))
        hud(if (sec > 0) "+${sec.toInt()}s" else "${sec.toInt()}s")
    }
    private fun setSpeed(v: Double) {
        speed = (v * 100).toInt() / 100.0
        MPVLib.setPropertyDouble("speed", speed)
        speedView.text = fmtSpeed(speed)
        hud(fmtSpeed(speed))
    }
    private fun fmtSpeed(v: Double) = String.format(Locale.US, "%.2fx", v)
    private fun fmtTime(sec: Double): String {
        if (sec.isNaN() || sec < 0) return "0:00"
        val s = sec.toInt(); val h = s / 3600; val m = (s % 3600) / 60; val ss = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, ss)
        else String.format(Locale.US, "%d:%02d", m, ss)
    }

    private fun updateUi() {
        if (!mpvReady) return
        try {
            val pos = MPVLib.getPropertyDouble("time-pos") ?: 0.0
            val dur = MPVLib.getPropertyDouble("duration") ?: 0.0
            val paused = MPVLib.getPropertyBoolean("pause") ?: false
            playBtn.text = if (paused) "▶" else "❚❚"
            if (!seeking) {
                if (dur > 0) {
                    seekBar.progress = (pos / dur * 1000).toInt()
                    val cacheEnd = MPVLib.getPropertyDouble("demuxer-cache-time") ?: pos
                    seekBar.secondaryProgress = (cacheEnd / dur * 1000).toInt().coerceIn(0, 1000)
                }
                timeView.text = "${fmtTime(pos)} / ${fmtTime(dur)}"
            }
            if (!resumed && dur > 0) {
                resumed = true
                val saved = getSharedPreferences("smooth", MODE_PRIVATE)
                    .getFloat("pos:${uri.hashCode()}", 0f).toDouble()
                if (saved > 10 && saved < dur - 10) {
                    MPVLib.command(arrayOf("seek", saved.toString(), "absolute"))
                    hud("Resumed at ${fmtTime(saved)}")
                }
            }
        } catch (_: Exception) {}
    }

    private fun showSpeedDialog() {
        val presets = doubleArrayOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0)
        val labels = presets.map { fmtSpeed(it) + if (it == speed) "  ✓" else "" }.toTypedArray() +
            arrayOf("Hold-to-boost speed: ${fmtSpeed(holdSpeed)}  (tap to change)")
        AlertDialog.Builder(this).setTitle("Playback speed")
            .setItems(labels) { _, which ->
                if (which < presets.size) setSpeed(presets[which]) else showHoldSpeedDialog()
            }.show()
    }

    private fun showHoldSpeedDialog() {
        val presets = doubleArrayOf(1.25, 1.5, 1.75, 2.0, 2.5, 3.0, 4.0)
        AlertDialog.Builder(this).setTitle("Touch-and-hold boost speed")
            .setItems(presets.map { fmtSpeed(it) + if (it == holdSpeed) "  ✓" else "" }.toTypedArray()) { _, which ->
                holdSpeed = presets[which]; hud("Hold speed ${fmtSpeed(holdSpeed)}")
            }.show()
    }

    private fun hideDrawer() { drawer.visibility = View.GONE; drawerScrim.visibility = View.GONE }

    private fun showMenu() {
        drawer.removeAllViews()
        // Header: logo + Smooth Player + close
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply { text = "▶"; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.parseColor("#FF7A1A")); cornerRadius = dp(9).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(0, 0, dp(10), 0) } })
        head.addView(TextView(this).apply { text = "Smooth Player"; textSize = 17f; setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        head.addView(iconBtn("✕", 18f) { hideDrawer() })
        drawer.addView(head)
        // Now playing card
        val np = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply { setColor(Color.argb(200, 24, 34, 48)); cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(16), 0, dp(6)) } }
        np.addView(TextView(this).apply { text = "▶"; textSize = 20f; setTextColor(Color.parseColor("#FFB37A")); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.parseColor("#1C2836")); cornerRadius = dp(10).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(52)).apply { setMargins(0, 0, dp(12), 0) } })
        val npCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        npCol.addView(TextView(this).apply { text = titleText.substringBeforeLast('.').replace('.', ' ')
            textSize = 15f; setTextColor(Color.WHITE); maxLines = 2; setTypeface(typeface, android.graphics.Typeface.BOLD) })
        val dur = try { MPVLib.getPropertyDouble("duration") ?: 0.0 } catch (_: Exception) { 0.0 }
        npCol.addView(TextView(this).apply { text = fmtTime(dur); textSize = 12f; setTextColor(Color.parseColor("#9FB3C8")) })
        np.addView(npCol); drawer.addView(np)
        drawer.addView(TextView(this).apply { text = "PLAYBACK MENU"; textSize = 11f
            setTextColor(Color.parseColor("#FF7A1A")); setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(2), dp(14), 0, dp(8)) })
        val group = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.argb(200, 20, 29, 41)); cornerRadius = dp(16).toFloat() }
            setPadding(dp(6), dp(6), dp(6), dp(6)) }
        drawer.addView(group)
        fun row(icon: String, label: String, value: String, pill: Boolean = false, action: () -> Unit) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(13), dp(10), dp(13)); setOnClickListener { hideDrawer(); action() } }
            r.addView(TextView(this).apply { text = icon; textSize = 15f; setTextColor(Color.parseColor("#FFB37A")); gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(Color.argb(180, 34, 46, 62)); cornerRadius = dp(9).toFloat() }
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { setMargins(0, 0, dp(12), 0) } })
            r.addView(TextView(this).apply { text = label; textSize = 15f; setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            if (value.isNotEmpty()) r.addView(TextView(this).apply { text = value; textSize = 13f
                setTextColor(if (pill) Color.parseColor("#FF7A1A") else Color.parseColor("#9FB3C8"))
                if (pill) { setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = GradientDrawable().apply { setColor(Color.argb(60, 255, 122, 26)); cornerRadius = dp(12).toFloat() } } })
            r.addView(TextView(this).apply { text = "  ›"; textSize = 16f; setTextColor(Color.parseColor("#64748B")) })
            group.addView(r)
            group.addView(View(this).apply { setBackgroundColor(Color.argb(50, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { setMargins(dp(60), 0, dp(10), 0) } })
        }
        val curAid = try { MPVLib.getPropertyInt("aid") } catch (_: Exception) { null }
        val curSid = try { MPVLib.getPropertyInt("sid") } catch (_: Exception) { null }
        row("◐", "Playback speed", fmtSpeed(speed), true) { showSpeedDialog() }
        row("⚡", "Hold-to-boost speed", fmtSpeed(holdSpeed), true) { showHoldSpeedDialog() }
        row("♪", "Audio track", curAid?.toString() ?: "") { showTrackPicker("audio") }
        row("CC", "Subtitles", curSid?.toString() ?: "Off") { showTrackPicker("sub") }
        row("⛶", "Aspect ratio", listOf("Fit", "Fill", "Stretch", "16:9", "4:3")[aspectIndex]) { cycleAspect() }
        row("⟳", "Rotate screen", if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) "Landscape" else "Portrait") { toggleOrientation() }
        // Lock row with switch
        val lockRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10)) }
        lockRow.addView(TextView(this).apply { text = "⚿"; textSize = 15f; setTextColor(Color.parseColor("#FFB37A")); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.argb(180, 34, 46, 62)); cornerRadius = dp(9).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { setMargins(0, 0, dp(12), 0) } })
        lockRow.addView(TextView(this).apply { text = "Lock controls"; textSize = 15f; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        lockRow.addView(Switch(this).apply { isChecked = locked
            setOnCheckedChangeListener { _, checked -> hideDrawer(); setLocked(checked) } })
        group.addView(lockRow)
        // Now playing progress footer
        drawer.addView(TextView(this).apply { text = "NOW PLAYING"; textSize = 11f
            setTextColor(Color.parseColor("#FF7A1A")); setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(2), dp(18), 0, dp(6)) })
        val pos = try { MPVLib.getPropertyDouble("time-pos") ?: 0.0 } catch (_: Exception) { 0.0 }
        drawer.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progress = if (dur > 0) (pos / dur * 1000).toInt() else 0
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FF7A1A"))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(80, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(-1, dp(6)) })
        drawer.addView(TextView(this).apply { text = "${fmtTime(pos)} / ${fmtTime(dur)}"; textSize = 12f
            setTextColor(Color.parseColor("#9FB3C8")); setPadding(0, dp(6), 0, 0) })
        drawerScrim.visibility = View.VISIBLE
        drawer.visibility = View.VISIBLE
        handler.removeCallbacks(hideRunnable)
    }

    private fun showTrackPicker(type: String) {
        if (!mpvReady) return
        val count = MPVLib.getPropertyInt("track-list/count") ?: 0
        data class Track(val id: Int, val label: String, val selected: Boolean)
        val tracks = mutableListOf<Track>()
        for (i in 0 until count) {
            if (MPVLib.getPropertyString("track-list/$i/type") != type) continue
            val id = MPVLib.getPropertyInt("track-list/$i/id") ?: continue
            val title = MPVLib.getPropertyString("track-list/$i/title")
            val lang = MPVLib.getPropertyString("track-list/$i/lang")
            val codec = MPVLib.getPropertyString("track-list/$i/codec")
            val selected = MPVLib.getPropertyBoolean("track-list/$i/selected") ?: false
            val label = listOfNotNull(title, lang, codec).joinToString(" • ")
                .ifEmpty { "${if (type == "audio") "Audio" else "Subtitle"} $id" } + if (selected) "  ✓" else ""
            tracks += Track(id, label, selected)
        }
        if (tracks.isEmpty()) { toast(if (type == "audio") "No audio tracks" else "No subtitle tracks"); return }
        val labels = (if (type == "sub") listOf("Off") else emptyList()) + tracks.map { it.label }
        AlertDialog.Builder(this)
            .setTitle(if (type == "audio") "Audio track" else "Subtitles")
            .setItems(labels.toTypedArray()) { _, which ->
                if (type == "sub" && which == 0) {
                    MPVLib.setPropertyString("sid", "no")
                    MPVLib.setPropertyBoolean("sub-visibility", false)
                } else {
                    val track = tracks[if (type == "sub") which - 1 else which]
                    MPVLib.setPropertyInt(if (type == "audio") "aid" else "sid", track.id)
                    if (type == "sub") {
                        MPVLib.setPropertyBoolean("sub-visibility", true)
                        val nowSid = MPVLib.getPropertyInt("sid")
                        hud("Subtitles on (sid=$nowSid)")
                        android.util.Log.i("SmoothPlayer", "subtitle selected id=${track.id} sid=$nowSid label=${track.label}")
                    }
                }
            }.show()
    }

    private fun cycleAspect() {
        val names = listOf("Fit", "Fill (crop)", "Stretch", "16:9", "4:3")
        aspectIndex = (aspectIndex + 1) % names.size
        if (!mpvReady) return
        when (aspectIndex) {
            0 -> { MPVLib.setPropertyDouble("panscan", 0.0); MPVLib.setPropertyString("video-aspect-override", "-1") }
            1 -> { MPVLib.setPropertyDouble("panscan", 1.0); MPVLib.setPropertyString("video-aspect-override", "-1") }
            2 -> {
                MPVLib.setPropertyDouble("panscan", 0.0)
                val w = surfaceView.width.coerceAtLeast(1); val h = surfaceView.height.coerceAtLeast(1)
                MPVLib.setPropertyString("video-aspect-override", (w.toDouble() / h).toString())
            }
            3 -> { MPVLib.setPropertyDouble("panscan", 0.0); MPVLib.setPropertyString("video-aspect-override", "16:9") }
            4 -> { MPVLib.setPropertyDouble("panscan", 0.0); MPVLib.setPropertyString("video-aspect-override", "4:3") }
        }
        hud("Aspect: ${names[aspectIndex]}")
    }

    private fun toggleOrientation() {
        requestedOrientation =
            if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }

    // ---------- gestures ----------
    private fun installGestures(layer: View) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        var downX = 0f; var downY = 0f; var startBrightness = -1f; var startVolume = 0
        var gestureMode = 0 // 0 none, 1 brightness, 2 volume

        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoom = (zoom * detector.scaleFactor).coerceIn(0.5, 4.0)
                MPVLib.setPropertyDouble("video-zoom", log2(zoom))
                hud("Zoom ${String.format(Locale.US, "%.2fx", zoom)}")
                return true
            }
        })

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!locked) setControlsVisible(!controlsVisible)
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (locked) return true
                if (e.x < layer.width / 2) seekBy(-10.0) else seekBy(10.0)
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (locked) return
                // Touch-and-hold: boost to the user-selected custom speed until release.
                if (speedBeforeHold == null) {
                    speedBeforeHold = speed
                    setSpeed(holdSpeed)
                    hud("▶▶ ${fmtSpeed(holdSpeed)}")
                }
            }
        })

        layer.setOnTouchListener { v, event ->
            scaleDetector.onTouchEvent(event)
            detector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x; downY = event.y; gestureMode = 0
                    startBrightness = window.attributes.screenBrightness
                    if (startBrightness < 0) startBrightness = 0.5f
                    startVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!locked && event.pointerCount == 1 && speedBeforeHold == null) {
                        val dx = event.x - downX; val dy = event.y - downY
                        if (gestureMode == 0 && abs(dy) > dp(40) && abs(dy) > abs(dx) * 1.5) {
                            gestureMode = if (downX < v.width / 2) 1 else 2
                        }
                        if (gestureMode == 1) {
                            val b = (startBrightness - dy / v.height).coerceIn(0.01f, 1f)
                            window.attributes = window.attributes.apply { screenBrightness = b }
                            hud("Brightness ${(b * 100).toInt()}%")
                        } else if (gestureMode == 2) {
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val vol = (startVolume - dy / v.height * max).toInt().coerceIn(0, max)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
                            hud("Volume ${(vol * 100 / max.coerceAtLeast(1))}%")
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // Release after hold: restore the speed from before the boost.
                    speedBeforeHold?.let { setSpeed(it); speedBeforeHold = null }
                    gestureMode = 0
                }
            }
            true
        }
    }

    // ---------- lifecycle ----------
    override fun onPause() {
        super.onPause()
        try {
            val pos = MPVLib.getPropertyDouble("time-pos") ?: 0.0
            if (pos > 0) getSharedPreferences("smooth", MODE_PRIVATE).edit()
                .putFloat("pos:${uri.hashCode()}", pos.toFloat()).apply()
            if (!isInPictureInPictureMode) MPVLib.setPropertyBoolean("pause", true)
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { MPVLib.removeObserver(this); MPVLib.destroy() } catch (_: Exception) {}
        mpvReady = false
        try { pfd?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
