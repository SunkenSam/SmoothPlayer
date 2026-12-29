package com.sunkensam.smoothplayer.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Display-only title cleanup (Plan 2, Phase 8):
 * - Strips #hashtags from displayed titles without ever renaming files.
 * - Formats camera filenames such as `20251212_220906` or `VID_20251212_220906`
 *   into readable date and time (`12 Dec 2025, 10:09 PM`).
 */
object TitleCleaner {
    private val HASHTAG_REGEX = Regex("""(?<!\S)#[A-Za-z0-9_]+""")
    private val CAMERA_REGEX = Regex(
        """^(?:(?:VID|IMG|MOV|PXL|DSC|MP4|SCREEN|REC)[-_ ]?)?(\d{4})(\d{2})(\d{2})[-_ ](\d{2})(\d{2})(\d{2})(?:[-_ ].*)?$""",
        RegexOption.IGNORE_CASE,
    )

    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val DATE_FORMATTER = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US)
    }

    fun cleanForDisplay(raw: String): String {
        val trimmed = raw.trim()
        CAMERA_REGEX.matchEntire(trimmed)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            val day = m.groupValues[3].toIntOrNull() ?: return@let
            val hour = m.groupValues[4].toIntOrNull() ?: return@let
            val min = m.groupValues[5].toIntOrNull() ?: return@let
            val sec = m.groupValues[6].toIntOrNull() ?: return@let
            if (year in 1990..2100 && month in 1..12 && day in 1..31 &&
                hour in 0..23 && min in 0..59 && sec in 0..59
            ) {
                val cal = Calendar.getInstance().apply {
                    set(year, month - 1, day, hour, min, sec)
                    set(Calendar.MILLISECOND, 0)
                }
                return DATE_FORMATTER.get()!!.format(cal.time)
            }
        }
        val noTags = MULTI_SPACE_REGEX.replace(HASHTAG_REGEX.replace(trimmed, ""), " ").trim()
        return noTags.ifBlank { trimmed }
    }
}
