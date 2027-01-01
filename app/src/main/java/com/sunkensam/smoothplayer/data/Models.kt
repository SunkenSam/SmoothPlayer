package com.sunkensam.smoothplayer.data

import android.net.Uri
import java.util.Locale

data class MediaItem(
    val id: Long,
    val title: String,
    val cleanTitle: String,
    val uri: Uri,
    val isVideo: Boolean,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val folder: String,
    val folderDisplay: String,
    val mime: String,
    val width: Int = 0,
    val height: Int = 0,
    val year: String? = null,
    val dataPath: String? = null,
) {
    val resolutionLabel: String?
        get() = when {
            width >= 3800 || height >= 2000 -> "4K"
            width >= 2500 || height >= 1400 -> "1440p"
            width >= 1800 || height >= 1000 -> "1080p"
            width >= 1200 || height >= 700 -> "720p"
            height >= 480 -> "${height}p"
            else -> null
        }

    val uriString: String get() = uri.toString()
}

data class FolderSummary(
    val key: String,
    val displayName: String,
    val fullPath: String,
    val itemCount: Int,
    val videoCount: Int,
    val audioCount: Int,
    val previewItem: MediaItem?,
)

data class HistoryEntry(
    val uri: String,
    val title: String,
    val cleanTitle: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long,
    val finished: Boolean,
    val folder: String = "",
    val isExternal: Boolean = false,
    val audioTrackId: Int? = null,
    val subTrackId: Int? = null,
    val subDisabled: Boolean = false,
    val speed: Double? = null,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPermille: Int
        get() = if (durationMs > 0L) ((positionMs * 1000L) / durationMs).coerceIn(0L, 1000L).toInt() else 0

    val remainingMs: Long
        get() = (durationMs - positionMs).coerceAtLeast(0L)
}

data class RememberedChoice(
    val speed: Double? = null,
    val audioTrackId: Int? = null,
    val subTrackId: Int? = null,
    val subDisabled: Boolean = false,
)

enum class RememberScope(val label: String) {
    OFF("Don't remember"),
    VIDEO("This video"),
    FOLDER("This folder"),
}

enum class HomeTab(val label: String) {
    HOME("Home"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    FOLDERS("Folders"),
    RECENT("Recent"),
    DRIVE("Drive"),
}

enum class SortMode(val label: String) {
    DATE("Date added"),
    NAME("Name"),
    SIZE("Size"),
    DURATION("Duration"),
}

enum class AspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill (crop)"),
    STRETCH("Stretch"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3"),
}

enum class HwDecoderMode(val label: String, val mpvValue: String) {
    AUTO_COPY("Hardware (copy)", "mediacodec-copy"),
    AUTO_SAFE("Hardware (auto)", "mediacodec,mediacodec-copy"),
    SOFTWARE("Software", "no"),
    MEDIACODEC("Hardware (direct)", "mediacodec"),
}

enum class SubAssOverrideMode(val label: String, val mpvValue: String) {
    NO("Original style", "no"),
    SCALE("Scale only", "scale"),
    FORCE("Force style", "force"),
}

object MediaFormat {
    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return ""
        val totalSec = ms / 1000L
        return formatSeconds(totalSec)
    }

    fun formatSeconds(sec: Double): String {
        if (sec.isNaN() || sec.isInfinite() || sec < 0.0) return "0:00"
        return formatSeconds(sec.toLong())
    }

    fun formatSeconds(totalSec: Long): String {
        val s = totalSec.coerceAtLeast(0L)
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        val ss = s % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, ss)
        } else {
            String.format(Locale.US, "%d:%02d", m, ss)
        }
    }

    fun formatSignedDelta(deltaSec: Double): String {
        val sign = if (deltaSec >= 0) "+" else "-"
        return "$sign${formatSeconds(kotlin.math.abs(deltaSec))}"
    }

    fun formatSize(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes >= 1_000_000_000L -> String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
        bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
        else -> "$bytes B"
    }

    fun formatSpeed(speed: Double): String {
        val rounded = kotlin.math.round(speed * 100.0) / 100.0
        return String.format(Locale.US, "%.2fx", rounded)
    }

    fun formatSpeedChip(speed: Double): String {
        return when {
            speed == speed.toInt().toDouble() -> "${speed.toInt()}x"
            (speed * 10.0) == (speed * 10.0).toInt().toDouble() -> String.format(Locale.US, "%.1fx", speed)
            else -> String.format(Locale.US, "%.2fx", speed)
        }
    }

    private val JUNK_TOKENS = Regex(
        """(?i)\b(2160p|1440p|1080p|720p|480p|360p|4k|uhd|hdr10\+?|hdr|dv|dovi|sdr|""" +
            """bluray|blu-ray|brrip|bdrip|web-dl|webdl|webrip|hdtv|dvdrip|remux|""" +
            """x264|x265|h\.?264|h\.?265|hevc|av1|vp9|xvid|divx|10bit|8bit|""" +
            """aac|ac3|eac3|ddp?5\.?1|dts(?:-hd)?|truehd|atmos|flac|opus|""" +
            """proper|repack|extended|unrated|directors\.cut|multi|dual|subbed|dubbed)\b.*$"""
    )

    private val YEAR_REGEX = Regex("""(?<!\d)((?:19|20)\d{2})(?!\d)""")
    private val SEPARATORS_REGEX = Regex("""[._]+""")
    private val BRACKETS_REGEX = Regex("""\[[^\]]*]""")
    private val PAREN_YEAR_REGEX = Regex("""\((?:19|20)\d{2}.*?\)""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun cleanTitle(raw: String): String {
        val noExt = raw.substringBeforeLast('.')
            .ifBlank { raw }
        var s = noExt
            .let { SEPARATORS_REGEX.replace(it, " ") }
            .let { BRACKETS_REGEX.replace(it, " ") }
            .let { PAREN_YEAR_REGEX.replace(it, " ") }
            .trim()
        s = JUNK_TOKENS.replace(s, "").trim()
        // Strip trailing standalone year if something remains before it
        val yearMatch = YEAR_REGEX.find(s)
        if (yearMatch != null && yearMatch.range.first >= 3) {
            val before = s.substring(0, yearMatch.range.first).trim().trimEnd('-', '(', '[')
            if (before.isNotBlank()) s = before
        }
        val base = MULTI_SPACE_REGEX.replace(s, " ").trim().ifBlank {
            noExt.replace('.', ' ').replace('_', ' ').trim().ifBlank { raw }
        }
        return TitleCleaner.cleanForDisplay(base)
    }

    fun extractYear(raw: String): String? {
        return YEAR_REGEX.find(raw)?.groupValues?.getOrNull(1)
    }

    fun languageDisplayName(code: String?): String? {
        if (code.isNullOrBlank()) return null
        val trimmed = code.trim()
        val loc = Locale.forLanguageTag(trimmed.replace('_', '-'))
        val name = loc.getDisplayLanguage(Locale.ENGLISH)
        return when {
            name.isNotBlank() && !name.equals(trimmed, ignoreCase = true) -> name.replaceFirstChar { it.uppercase() }
            trimmed.equals("eng", true) || trimmed.equals("en", true) -> "English"
            trimmed.equals("jpn", true) || trimmed.equals("ja", true) -> "Japanese"
            trimmed.equals("hin", true) || trimmed.equals("hi", true) -> "Hindi"
            trimmed.equals("spa", true) || trimmed.equals("es", true) -> "Spanish"
            trimmed.equals("fra", true) || trimmed.equals("fr", true) -> "French"
            trimmed.equals("deu", true) || trimmed.equals("de", true) -> "German"
            trimmed.equals("kor", true) || trimmed.equals("ko", true) -> "Korean"
            trimmed.equals("zho", true) || trimmed.equals("chi", true) || trimmed.equals("zh", true) -> "Chinese"
            trimmed.equals("ita", true) || trimmed.equals("it", true) -> "Italian"
            trimmed.equals("por", true) || trimmed.equals("pt", true) -> "Portuguese"
            trimmed.equals("rus", true) || trimmed.equals("ru", true) -> "Russian"
            trimmed.equals("ara", true) || trimmed.equals("ar", true) -> "Arabic"
            trimmed.equals("tam", true) || trimmed.equals("ta", true) -> "Tamil"
            trimmed.equals("tel", true) || trimmed.equals("te", true) -> "Telugu"
            trimmed.equals("mal", true) || trimmed.equals("ml", true) -> "Malayalam"
            trimmed.equals("kan", true) || trimmed.equals("kn", true) -> "Kannada"
            trimmed.equals("und", true) -> "Unknown"
            else -> trimmed.uppercase(Locale.US)
        }
    }

    /** Natural comparator so S01E2 comes before S01E10. */
    val naturalOrder: Comparator<String> = Comparator { a, b ->
        var ia = 0
        var ib = 0
        while (ia < a.length && ib < b.length) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isDigit() && cb.isDigit()) {
                var ea = ia
                while (ea < a.length && a[ea].isDigit()) ea++
                var eb = ib
                while (eb < b.length && b[eb].isDigit()) eb++
                val na = a.substring(ia, ea).trimStart('0').ifEmpty { "0" }
                val nb = b.substring(ib, eb).trimStart('0').ifEmpty { "0" }
                if (na.length != nb.length) return@Comparator na.length.compareTo(nb.length)
                val cmp = na.compareTo(nb)
                if (cmp != 0) return@Comparator cmp
                ia = ea
                ib = eb
            } else {
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return@Comparator cmp
                ia++
                ib++
            }
        }
        a.length.compareTo(b.length)
    }
}
