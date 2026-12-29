package com.sunkensam.smoothplayer.data.drive

// ---------------------------------------------------------------------------
// Rich parser output types. Distinct names: Asterion's landed contract
// (021ac46) already declares minimal ParsedEpisode/ParsedMovie/
// ParsedLibraryFile/LibraryTitleGroup/ShowTitleGroup/MovieLibraryGroup, which the UI
// slice does not use; these carry the full parser result.
// ---------------------------------------------------------------------------

enum class DriveParseKind { EPISODE, MOVIE, EXTRA, IGNORED, UNCLASSIFIED }

enum class ExtraCategory { EXTRAS, FEATURETTES, SPECIALS, TRAILERS, OVA, OTHER }

enum class ParseMethod {
    SXXEXX, SXXEXX_MULTI, NXNN, SEASON_SPACE_EPISODE, ABSOLUTE_DASH,
    ABSOLUTE_TRAILING, ABSOLUTE_TITLE_NUMBER_DASH, STANDALONE_EPISODE,
    MOVIES_BRANCH, MOVIE_IN_SHOW_FOLDER, EXTRA_FOLDER, EXTRA_FILENAME,
    SPLIT_PART, NONE,
}

enum class ParseConfidence { HIGH, MEDIUM, LOW }

enum class ParseFlag {
    DUPLICATE_VARIANT, SEASON_CONFLICT, POSSIBLE_MISFILE,
    POSSIBLE_SEPARATE_SERIES, POSSIBLE_ABSOLUTE_OFFSET, TITLE_FROM_FOLDER,
    SPLIT_PART, PART_FOLDER, NO_YEAR, FRANCHISE, SEASON_ZERO_SPECIALS,
    NEEDS_MANUAL_MATCH,
}

data class ParsedEpisodeInfo(
    val fileId: String,
    val showKey: String,
    val season: Int,
    val episode: Int,
    val episodeEnd: Int = episode,
    val parseMethod: ParseMethod = ParseMethod.SXXEXX,
    val confidence: ParseConfidence = ParseConfidence.HIGH,
    val flags: Set<ParseFlag> = emptySet(),
) {
    val episodeNumbers: IntRange get() = episode..episodeEnd
    val label: String
        get() = if (episodeEnd > episode) {
            "S%02dE%02d-E%02d".format(season, episode, episodeEnd)
        } else {
            "S%02dE%02d".format(season, episode)
        }
}

data class ParsedMovieInfo(
    val fileId: String,
    val title: String,
    val year: Int? = null,
    val partIndex: Int? = null,
    val confidence: ParseConfidence = ParseConfidence.HIGH,
    val flags: Set<ParseFlag> = emptySet(),
)

data class ParsedLibraryFile(
    val file: DriveFileItem,
    val kind: DriveParseKind,
    val groupKey: String = "",
    val branch: String = "",
    val displayTitle: String = "",
    val episode: ParsedEpisodeInfo? = null,
    val movie: ParsedMovieInfo? = null,
    val extraCategory: ExtraCategory? = null,
    val searchTitleCandidates: List<String> = emptyList(),
    val flags: Set<ParseFlag> = emptySet(),
    val confidence: ParseConfidence = ParseConfidence.HIGH,
    val collectionHint: String? = null,
)

data class EpisodeSlot(
    val season: Int,
    val episode: Int,
    val primaryFileId: String,
    val variantFileIds: List<String> = emptyList(),
    val flags: Set<ParseFlag> = emptySet(),
)

sealed interface LibraryTitleGroup {
    val groupKey: String
    val displayTitle: String
    val searchTitleCandidates: List<String>
    val branch: String
    val totalSizeBytes: Long
    val latestModifiedMs: Long
}

data class ShowTitleGroup(
    override val groupKey: String,
    override val displayTitle: String,
    override val searchTitleCandidates: List<String> = emptyList(),
    override val branch: String = "",
    override val totalSizeBytes: Long = 0L,
    override val latestModifiedMs: Long = 0L,
    val seasons: Map<Int, List<EpisodeSlot>> = emptyMap(),
    val extraFileIds: List<String> = emptyList(),
    val movieFileIds: List<String> = emptyList(),
    val unclassifiedFileIds: List<String> = emptyList(),
) : LibraryTitleGroup {
    val episodeCount: Int get() = seasons.values.sumOf { it.size }
    val seasonNumbers: List<Int> get() = seasons.keys.sorted()
}

data class MovieLibraryGroup(
    override val groupKey: String,
    override val displayTitle: String,
    override val searchTitleCandidates: List<String> = emptyList(),
    override val branch: String = "",
    override val totalSizeBytes: Long = 0L,
    override val latestModifiedMs: Long = 0L,
    val year: Int? = null,
    val fileIdsInPlayOrder: List<String> = emptyList(),
    val variantFileIds: List<String> = emptyList(),
    val collectionHint: String? = null,
) : LibraryTitleGroup

data class ParsedDriveLibrary(
    val parsedFiles: List<ParsedLibraryFile> = emptyList(),
    val groups: List<LibraryTitleGroup> = emptyList(),
    val needsReview: List<ParsedLibraryFile> = emptyList(),
    val subtitleSidecars: List<DriveFileItem> = emptyList(),
) {
    val shows: List<ShowTitleGroup> get() = groups.filterIsInstance<ShowTitleGroup>()
    val movies: List<MovieLibraryGroup> get() = groups.filterIsInstance<MovieLibraryGroup>()
}

/**
 * Drive library parser: faithful Kotlin port of parser-prototype.py
 * (rules in parser-report.md), generalised from the prototype's fixed
 * "Movies/TV" root to arbitrary user-selected roots.
 *
 * Input per file: name, mime, size, and the ancestor folder segment
 * list below the selected root (from Drive parent IDs — never a joined
 * path string, folder names can contain '/', e.g. "Series/TV shows").
 * Overlapping selections dedupe by Drive file ID.
 *
 * Effective segments: the prototype assumed segments below the root were
 * [branch, group, ...]. Here, if the selected root name is a known branch
 * (Movies/Sitcoms/Series/TV shows/Series/Anime/TV shows) it is prepended;
 * else if the first ancestor segment is a known branch the segments are
 * used as-is; else the root name is the branch and the first ancestor
 * segment is the group (or the root itself when the file sits at the
 * root, or directly under a season/extras/part subfolder of a directly
 * selected show folder).
 */
object DriveParser {

    // ------------------------------------------------------------------
    // Constants (ported verbatim from the prototype)
    // ------------------------------------------------------------------

    private val VIDEO_EXTS = setOf(
        ".mkv", ".mp4", ".m4v", ".avi", ".mov", ".webm", ".ts",
        ".m2ts", ".wmv", ".flv", ".mpg", ".mpeg",
    )
    private val SUBTITLE_EXTS = setOf(".srt", ".ass", ".ssa", ".vtt", ".sub", ".idx")
    private val AUDIO_EXTS = setOf(
        ".flac", ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".cue",
    )
    private val IMAGE_EXTS = setOf(".png", ".jpg", ".jpeg", ".webp", ".gif")

    // Folder segment (below the group folder) that marks bonus content.
    // "+ Extras" inside a release-named season folder (Supernatural) is
    // stripped before matching.
    private val EXTRA_SEGMENT_RE = Regex(
        """(?i)(^|[\s._\-])(extras?|featurettes?|deleted\s+scenes|hidden\s+extras|""" +
            """trailers?|specials?|soundtracks?|scans|language\s+options|ovas?|nc|""" +
            """4-koma|outtakes|webisodes?|easter\s+eggs|behind\s+the\s+scenes|""" +
            """bonus|interviews?|gag\s+reel|subs|subtitles)([\s._\-]|$)""",
    )
    // Filename-level bonus markers (anime NCOP/NCED, OP/ED specials, trailers).
    private val EXTRA_FILENAME_RE = Regex(
        """(?i)\b(NCOP|NCED|NCOP\d*|NCED\d*|special\s+(OP|ED)|trailer|""" +
            """teaser|promo|sample)\b""",
    )
    private val PLUS_EXTRAS_RE = Regex("""(?i)\+\s*extras?\b""")

    // Release junk: everything from the first junk token to end-of-string
    // is cut.
    private val JUNK_RE = Regex(
        """(?i)\b(2160p|1440p|1080p|720p|480p|360p|4k|uhd|hdr10\+?|hdr|dv|dovi|sdr|""" +
            """bluray|blu-ray|brrip|bdrip|web-dl|webdl|webrip|hdtv|dvdrip|remux|""" +
            """x264|x265|h\.?264|h\.?265|hevc|av1|vp9|xvid|divx|10bit|8bit|""" +
            """aac|ac3|eac3|ddp?5\.?1|ddp?2\.?0|dts(?:-hd)?|truehd|atmos|flac|opus|""" +
            """proper|repack|extended|extented|unrated|theatrical|imax|hybrid|""" +
            """amzn|nf|hmax|pcok|cr|esubs?|msubs?|multi|dual|subbed|dubbed|""" +
            """hindi|tamil|telugu|kannada|malayalam|bengali|marathi|english|japanese|""" +
            """moviesmod|4khdhub|uhdmovies)\b.*$""",
    )
    private val YEAR_RE = Regex("""(?<!\d)((?:19|20)\d{2})(?!\d)""")
    private val PAREN_YEAR_RE = Regex("""\(((?:19|20)\d{2})\)""")

    // Episode patterns, tried in order. First match wins.
    private val EP_SXXEXX_RE = Regex(
        """(?i)(?<![A-Za-z0-9])S(\d{1,2})E(\d{1,3})((?:\s*[- ]?E\d{1,3})*)""",
    ) // S11E17E18 multi
    private val EP_MULTI_TAIL_RE = Regex("""(?i)E(\d{1,3})""")
    private val EP_NXNN_RE = Regex("""(?<![\dxX])(\d{1,2})x(\d{1,3})(?!\d)""") // 9x01
    private val EP_S_SPACE_N_RE = Regex(
        """(?i)(?<![A-Za-z0-9])S(\d{1,2})[\s._\-]+(\d{1,3})(?=[\s._\-(\[])""",
    ) // Frieren S2 37
    private val EP_DASH_N_RE = Regex("""\s-\s(\d{1,4})(?=\s-\s|\s\(|\s*$)""") // Name - 010 - Title
    private val EP_TITLE_N_DASH_RE = Regex("""[\s._](\d{1,3})\s-\s""") // Paranoia Agent 06 - Title
    private val EP_TRAILING_N_RE = Regex("""[\s._\-](\d{1,4})$""") // Serial Experiments Lain 01
    private val EP_EONLY_RE = Regex("""(?<![A-Za-z0-9])E(\d{1,3})(?![0-9A-Fa-f])""")

    // Season patterns for a folder segment, tried in order.
    private val SEASON_FOLDER_RES = listOf(
        Regex("""(?i)\bseason\s*(\d{1,2})\b"""), // Season 1, Season 5
        Regex("""(?i)(?<![A-Za-z0-9])S(\d{1,2})(?![A-Za-z0-9])"""), // S01, S11 (AMZN WEB-DL), Dexter S06
        Regex("""^(\d{1,2})$"""), // Vinland Saga /1, /2
    )
    private val PART_RE = Regex("""(?i)\bpart[\s\-]?(\d)\b""")
    private val SPLIT_PART_RE = Regex(
        """(?i)(?:video[\s._-]?part|cd|disc|part)[\s._-]?(\d{1,2})$""",
    )

    private val BRANCH_MOVIES = setOf("movies")
    private val BRANCH_SHOWS = setOf("sitcoms", "series/tv shows", "series", "anime", "tv shows")
    private val KNOWN_BRANCHES = BRANCH_MOVIES + BRANCH_SHOWS

    private val EXT_SUFFIX_RE = Regex("""\.([A-Za-z0-9]{2,5})$""")
    private val STEM_EXT_RE = Regex("""\.[A-Za-z0-9]{2,5}$""")
    private val COPY_OF_RE = Regex("""(?i)^copy of\s+""")
    private val LIST_NUMBERING_RE = Regex("""^\d{1,2}(?:\.\d)?[.)]\s*""")
    private val BRACKET_GROUP_RE = Regex("""\[[^\]]*\]""")
    private val PAREN_YEAR_TAIL_RE = Regex("""\((?:19|20)\d{2}.*\)""")
    private val DOT_UNDERSCORE_RE = Regex("""[._]+""")
    private val WHITESPACE_RE = Regex("""\s+""")
    private val NUMBER_DASH_RE = Regex("""\s+\d{1,2}\s+-\s+""")

    // Title cut markers, tried in order; title is whatever precedes the
    // first one that matches far enough into the string.
    private val TITLE_CUT_RES = listOf(
        EP_SXXEXX_RE,
        EP_NXNN_RE,
        Regex("""(?i)\bseason\s*\d{1,2}\b"""),
        Regex("""(?i)(?<![A-Za-z0-9])S\d{1,2}(?![A-Za-z0-9])"""),
        Regex("""\s-\s\d{1,4}(?=\s-\s|\s\()"""),
        Regex("""[\s._]\d{2,3}\s-\s"""), // zero-padded ep, not "Rings 1 - ..."
        Regex("""[\s._-]\d{1,4}$"""),
    )

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    fun parse(
        files: List<DriveFileItem>,
        roots: List<SelectedFolder>,
        overrides: List<TmdbOverride> = emptyList(),
    ): ParsedDriveLibrary {
        val rootsById = roots.associateBy { it.id }

        // Overlapping selections dedupe by Drive file ID (first wins).
        val seenIds = HashSet<String>()
        val deduped = files.filter { f ->
            f.fileId.isBlank() || seenIds.add(f.fileId)
        }

        val effs = deduped.map { effectiveSegments(it, rootsById) }

        // Pre-pass: video count per group folder (single-video folder
        // with no episode marker => movie living in a show folder).
        val groupVideoCount = HashMap<String, Int>()
        deduped.forEachIndexed { i, f ->
            val eff = effs[i]
            if (eff.groupFolder != null && isVideo(f)) {
                val key = showKeyCandidate(f, eff)
                groupVideoCount[key] = (groupVideoCount[key] ?: 0) + 1
            }
        }

        val works = deduped.mapIndexed { i, f ->
            classify(f, effs[i], groupVideoCount)
        }

        applyOverrides(works, overrides)

        // Grouping also flags duplicate variants (largest file primary),
        // so it runs before the parsed files are materialised.
        val groups = buildGroups(works)

        val parsedFiles = works.map { it.toParsedLibraryFile() }
        val needsReview = parsedFiles.filter { p ->
            p.confidence == ParseConfidence.LOW ||
                p.kind == DriveParseKind.UNCLASSIFIED ||
                p.flags.any {
                    it == ParseFlag.POSSIBLE_MISFILE ||
                        it == ParseFlag.POSSIBLE_SEPARATE_SERIES ||
                        it == ParseFlag.SEASON_CONFLICT ||
                        it == ParseFlag.POSSIBLE_ABSOLUTE_OFFSET
                }
        }
        val subtitleSidecars = deduped.filter { isSubtitleSidecar(it) }

        return ParsedDriveLibrary(
            parsedFiles = parsedFiles,
            groups = groups,
            needsReview = needsReview,
            subtitleSidecars = subtitleSidecars,
        )
    }

    /**
     * Clean a folder/file name into a TMDB search title: strip emoji,
     * "Copy of", leading list numbering, bracket groups and "(year...)"
     * tails; cut at the first season/episode marker and at the first
     * release-junk token; strip a trailing year (kept separately via
     * [extractYear]).
     */
    fun cleanTitle(raw: String): String {
        var s = raw
        // Drop a known file extension only (a blind substringBeforeLast('.')
        // would mangle dotted release names less predictably).
        val extMatch = EXT_SUFFIX_RE.find(s)
        if (extMatch != null &&
            ("." + extMatch.groupValues[1].lowercase()) in VIDEO_EXTS + SUBTITLE_EXTS
        ) {
            s = s.substring(0, extMatch.range.first)
        }
        s = stripEmoji(s)
        s = COPY_OF_RE.replace(s.trim(), "")
        s = LIST_NUMBERING_RE.replace(s, "") // "1) Harry Potter", "7.5) ...", "2. Frieren"
        s = BRACKET_GROUP_RE.replace(s, " ") // [Org Hindi ...], [E69A35E1]
        s = PAREN_YEAR_TAIL_RE.replace(s, " ") // (2011) S03 ... bracket tail
        s = DOT_UNDERSCORE_RE.replace(s, " ")
        // Cut at episode/season marker: title is whatever precedes it.
        for (pat in TITLE_CUT_RES) {
            val m = pat.find(s)
            if (m != null && m.range.first >= 2) {
                s = s.substring(0, m.range.first)
                break
            }
        }
        s = JUNK_RE.replace(s, "")
        // Strip trailing year when a title remains before it (last year
        // token, so "2001 A Space Odyssey 1968" keeps its title year).
        val yearMatch = YEAR_RE.findAll(s).lastOrNull()
        if (yearMatch != null && yearMatch.range.first >= 3) {
            val before = s.substring(0, yearMatch.range.first).trim()
                .trimEnd('-', '(', '[')
            if (before.isNotEmpty()) s = before
        }
        s = NUMBER_DASH_RE.replace(s, " - ") // LOTR "1 - The Fellowship"
        s = WHITESPACE_RE.replace(s, " ").trim { it in " -–—·" }
        return s
    }

    /** Parenthesised year wins ("2001 A Space Odyssey (1968)"), else the
     * last year token in the string. */
    fun extractYear(raw: String): Int? {
        PAREN_YEAR_RE.find(raw)?.let { return it.groupValues[1].toInt() }
        return YEAR_RE.findAll(raw).lastOrNull()?.groupValues?.get(1)?.toInt()
    }

    // ------------------------------------------------------------------
    // Cleaning / parsing helpers
    // ------------------------------------------------------------------

    /** Remove emoji/symbols, ZWJ and variation selectors; keep letters,
     * digits, punctuation and CJK. */
    private fun stripEmoji(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val type = Character.getType(cp)
            val drop = cp == 0x200D || cp == 0xFE0F || cp == 0xFE0E ||
                type == Character.OTHER_SYMBOL.toInt() ||
                type == Character.MODIFIER_SYMBOL.toInt() ||
                cp >= 0x1F000
            if (!drop) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    /** Season number from one folder segment, or null. Release-named
     * season folders work because Sxx appears as a standalone token. */
    private fun seasonFromFolder(segment: String, allowBare: Boolean = true): Int? {
        val s = stripEmoji(segment).trim()
        // A bare number is a season only below the group folder (Vinland
        // /1); show folders like "86" / "91 Days" are never bare-parsed.
        for ((index, pat) in SEASON_FOLDER_RES.withIndex()) {
            if (!allowBare && index == SEASON_FOLDER_RES.lastIndex) continue
            pat.find(s)?.let { return it.groupValues[1].toInt() }
        }
        return null
    }

    private data class EpisodeParse(
        val season: Int,
        val episodes: List<Int>,
        val method: ParseMethod,
        val confidence: ParseConfidence,
    )

    /** Episode from filename, first pattern wins. [folderSeason] is the
     * nearest ancestor season (fallback for absolute numbering). */
    private fun parseEpisode(filename: String, folderSeason: Int?): EpisodeParse? {
        val stem = STEM_EXT_RE.replace(filename, "")
        EP_SXXEXX_RE.find(stem)?.let { m ->
            val eps = mutableListOf(m.groupValues[2].toInt())
            eps += EP_MULTI_TAIL_RE.findAll(m.groupValues[3])
                .map { it.groupValues[1].toInt() }
            return EpisodeParse(
                season = m.groupValues[1].toInt(),
                episodes = eps,
                method = if (eps.size > 1) ParseMethod.SXXEXX_MULTI else ParseMethod.SXXEXX,
                confidence = ParseConfidence.HIGH,
            )
        }
        EP_NXNN_RE.find(stem)?.let { m ->
            return EpisodeParse(
                m.groupValues[1].toInt(),
                listOf(m.groupValues[2].toInt()),
                ParseMethod.NXNN,
                ParseConfidence.HIGH,
            )
        }
        EP_S_SPACE_N_RE.find(stem)?.let { m ->
            // "Frieren S2 37": number may be absolute across seasons.
            return EpisodeParse(
                m.groupValues[1].toInt(),
                listOf(m.groupValues[2].toInt()),
                ParseMethod.SEASON_SPACE_EPISODE,
                ParseConfidence.MEDIUM,
            )
        }
        // Absolute numbering (anime): season from folder, else S01.
        val season = folderSeason ?: 1
        EP_DASH_N_RE.find(stem)?.let { m ->
            val n = m.groupValues[1].toInt()
            if (n <= 2000) {
                return EpisodeParse(season, listOf(n), ParseMethod.ABSOLUTE_DASH, ParseConfidence.MEDIUM)
            }
        }
        EP_TITLE_N_DASH_RE.find(stem)?.let { m ->
            if (hasAsciiLetter(stem.substring(0, m.range.first))) {
                return EpisodeParse(
                    season,
                    listOf(m.groupValues[1].toInt()),
                    ParseMethod.ABSOLUTE_TITLE_NUMBER_DASH,
                    ParseConfidence.MEDIUM,
                )
            }
        }
        EP_EONLY_RE.find(stem)?.let { m ->
            return EpisodeParse(
                season,
                listOf(m.groupValues[1].toInt()),
                ParseMethod.STANDALONE_EPISODE,
                ParseConfidence.MEDIUM,
            )
        }
        // Trailing number only if the stem has letters before it and the
        // number is not a year / resolution.
        val trimmedStem = stem.trim()
        EP_TRAILING_N_RE.find(trimmedStem)?.let { m ->
            if (hasAsciiLetter(trimmedStem.substring(0, m.range.first))) {
                val n = m.groupValues[1].toInt()
                if (n < 1900) {
                    return EpisodeParse(
                        season, listOf(n),
                        ParseMethod.ABSOLUTE_TRAILING, ParseConfidence.MEDIUM,
                    )
                }
            }
        }
        return null
    }

    private fun hasAsciiLetter(s: String): Boolean =
        s.any { it in 'a'..'z' || it in 'A'..'Z' }

    private fun extensionOf(name: String): String {
        val lower = name.lowercase()
        return if ('.' in lower) "." + lower.substringAfterLast('.') else ""
    }

    private fun isShortcut(file: DriveFileItem): Boolean =
        file.shortcutTargetId != null || "shortcut" in file.mime.lowercase()

    private fun isVideo(file: DriveFileItem): Boolean {
        if (isShortcut(file)) return false
        if (file.mime.lowercase().endsWith("folder")) return false
        val ext = extensionOf(file.name)
        if (ext in SUBTITLE_EXTS) return false // .sub reports video/mp2p: ext wins
        if (ext in VIDEO_EXTS) return true
        return file.mime.lowercase().startsWith("video/")
    }

    private fun isSubtitleSidecar(file: DriveFileItem): Boolean =
        !isShortcut(file) && extensionOf(file.name) in SUBTITLE_EXTS

    // ------------------------------------------------------------------
    // Effective segments / group keys
    // ------------------------------------------------------------------

    private data class EffectiveSegments(
        val branch: String,
        val branchNorm: String,
        val groupFolder: String?,
        val groupFolderId: String?,
        val belowGroup: List<String>,
        val rootId: String,
    ) {
        val isMoviesBranch: Boolean get() = branchNorm in BRANCH_MOVIES
    }

    private fun branchNorm(name: String): String =
        WHITESPACE_RE.replace(stripEmoji(name).trim().lowercase(), " ")

    /** A segment that can only sit below a show folder (season / extras /
     * part / movie subfolder), used to recognise a directly selected
     * show folder. Bare numbers are excluded: "86" is a show, not S86. */
    private fun looksLikeBelowGroupSegment(segment: String): Boolean {
        if (seasonFromFolder(segment, allowBare = false) != null) return true
        if (extraSegmentToken(segment) != null) return true
        if (PART_RE.containsMatchIn(segment)) return true
        val lower = segment.lowercase()
        return "the movie" in lower || segment.trim().lowercase() == "movie"
    }

    private fun effectiveSegments(
        file: DriveFileItem,
        rootsById: Map<String, SelectedFolder>,
    ): EffectiveSegments {
        val root = rootsById[file.selectedRootId]
        // Landed DriveLibrary semantics: ancestorSegments includes the
        // root's own ancestors + root name + folders below it, while
        // parentChainIds is [rootId, ...folders below root]. Strip the
        // root prefix so anc/ancIds are strictly below the selected root.
        val rootName = (root?.name ?: file.ancestorSegments.firstOrNull() ?: "").trim()
        val rootId = file.selectedRootId.ifBlank { root?.id ?: "" }
        val prefixSize = if (root != null) {
            (root.ancestorSegments.size + 1).coerceAtMost(file.ancestorSegments.size)
        } else {
            minOf(1, file.ancestorSegments.size)
        }
        val anc = file.ancestorSegments.drop(prefixSize)
        val ancIds = file.parentChainIds.drop(1)
        val rootNorm = branchNorm(rootName)
        val firstNorm = anc.firstOrNull()?.let { branchNorm(it) }

        return when {
            // Selected root is itself a branch ("Anime", "Movies", ...):
            // prepend it, group is the first ancestor segment.
            rootNorm in KNOWN_BRANCHES -> EffectiveSegments(
                branch = rootName,
                branchNorm = rootNorm,
                groupFolder = anc.getOrNull(0),
                groupFolderId = ancIds.getOrNull(0),
                belowGroup = anc.drop(1),
                rootId = rootId,
            )
            // First ancestor segment is a branch ("Movies/TV" selected,
            // segments [Anime, Frieren, ...]): use as-is.
            firstNorm != null && firstNorm in KNOWN_BRANCHES -> EffectiveSegments(
                branch = anc[0].trim(),
                branchNorm = firstNorm,
                groupFolder = anc.getOrNull(1),
                groupFolderId = ancIds.getOrNull(1),
                belowGroup = anc.drop(2),
                rootId = rootId,
            )
            // Arbitrary root: root name is the branch, first ancestor
            // segment is the group — unless there is none (file at the
            // root) or it is a season/extras subfolder of a directly
            // selected show folder, in which case the root is the group.
            anc.isEmpty() || looksLikeBelowGroupSegment(anc[0]) -> EffectiveSegments(
                branch = rootName,
                branchNorm = branchNorm(rootName),
                groupFolder = rootName.ifBlank { null },
                groupFolderId = rootId.ifBlank { null },
                belowGroup = anc,
                rootId = rootId,
            )
            else -> EffectiveSegments(
                branch = rootName,
                branchNorm = branchNorm(rootName),
                groupFolder = anc[0],
                groupFolderId = ancIds.getOrNull(0),
                belowGroup = anc.drop(1),
                rootId = rootId,
            )
        }
    }

    /** Lowercase, non-alphanumeric runs to '-', trimmed. Unicode letters
     * are kept so non-English titles still key distinctly. */
    private fun normalizeKey(raw: String): String =
        Regex("""[^\p{L}\p{N}]+""").replace(raw.lowercase(), "-").trim('-')

    private fun showKeyCandidate(file: DriveFileItem, eff: EffectiveSegments): String {
        val folderId = eff.groupFolderId?.takeIf { it.isNotBlank() }
        if (folderId != null) return "show:$folderId"
        val group = eff.groupFolder
            ?.let { cleanTitle(it).ifBlank { it } }
            ?: cleanTitle(file.name)
        return "show:${eff.rootId}:${normalizeKey(eff.branch)}/${normalizeKey(group)}"
    }

    private fun movieGroupKey(title: String, year: Int?): String =
        "movie:${normalizeKey(title)}:${year ?: ""}"

    // ------------------------------------------------------------------
    // Extras
    // ------------------------------------------------------------------

    /** Bonus-content token from one ancestor segment, after stripping a
     * "+ Extras" suffix phrase so season packs stay episodes. */
    private fun extraSegmentToken(segment: String): String? {
        val stripped = PLUS_EXTRAS_RE.replace(segment, "")
        val m = EXTRA_SEGMENT_RE.find(stripEmoji(stripped)) ?: return null
        return m.groupValues[2].lowercase().replace(' ', '-')
    }

    private fun extraCategoryForToken(token: String): ExtraCategory = when (token) {
        "extras", "hidden-extras", "bonus" -> ExtraCategory.EXTRAS
        "featurettes", "deleted-scenes", "behind-the-scenes",
        "interviews", "interview", "outtakes", "gag-reel", "easter-eggs",
        -> ExtraCategory.FEATURETTES
        "specials", "special", "webisodes", "webisode", "4-koma" ->
            ExtraCategory.SPECIALS
        "trailers", "trailer" -> ExtraCategory.TRAILERS
        "ovas", "ova" -> ExtraCategory.OVA
        // soundtracks, scans, language-options, nc, subs, subtitles
        else -> ExtraCategory.OTHER
    }

    /** Bonus-content category from ancestor segments below the group
     * folder, or filename markers. Extras are checked before episodes. */
    private fun extraCategory(
        belowGroup: List<String>,
        filename: String,
    ): Pair<ExtraCategory, ParseMethod>? {
        for (seg in belowGroup) {
            extraSegmentToken(seg)?.let { token ->
                return extraCategoryForToken(token) to ParseMethod.EXTRA_FOLDER
            }
        }
        EXTRA_FILENAME_RE.find(filename)?.let { m ->
            val token = m.groupValues[1].lowercase()
            val category = when {
                token.startsWith("trailer") || token.startsWith("teaser") ||
                    token.startsWith("promo") -> ExtraCategory.TRAILERS
                token.startsWith("special") -> ExtraCategory.SPECIALS
                else -> ExtraCategory.OTHER // NCOP/NCED/sample
            }
            return category to ParseMethod.EXTRA_FILENAME
        }
        return null
    }

    // ------------------------------------------------------------------
    // Classification (mutable work record, materialised at the end)
    // ------------------------------------------------------------------

    private class Work(
        val file: DriveFileItem,
        val branch: String,
        val showKeyCandidate: String,
    ) {
        var kind: DriveParseKind = DriveParseKind.UNCLASSIFIED
        var groupKey: String = showKeyCandidate
        var displayTitle: String = ""
        var confidence: ParseConfidence = ParseConfidence.LOW
        var method: ParseMethod = ParseMethod.NONE
        val flags: MutableSet<ParseFlag> = mutableSetOf()
        var searchTitleCandidates: MutableList<String> = mutableListOf()
        /** Filename-derived title, set only for the search-title-candidate
         * case; group search candidates put it first. */
        var filenameCandidate: String? = null
        var extraCategory: ExtraCategory? = null
        var collectionHint: String? = null
        /** True when this file belongs to a ShowTitleGroup (episodes, extras,
         * unclassified, movies inside a show folder). */
        var inShowTitleGroup: Boolean = true
        var belowGroup: List<String> = emptyList()

        var epSeason: Int? = null
        var epStart: Int? = null
        var epEnd: Int? = null
        var epMethod: ParseMethod = ParseMethod.NONE
        var epConfidence: ParseConfidence = ParseConfidence.HIGH

        var movieTitle: String? = null
        var movieYear: Int? = null
        var partIndex: Int? = null

        fun toParsedLibraryFile(): ParsedLibraryFile {
            val episode = if (epSeason != null &&
                (kind == DriveParseKind.EPISODE || kind == DriveParseKind.EXTRA)
            ) {
                ParsedEpisodeInfo(
                    fileId = file.fileId,
                    showKey = groupKey,
                    season = epSeason!!,
                    episode = epStart ?: 1,
                    episodeEnd = maxOf(epEnd ?: epStart ?: 1, epStart ?: 1),
                    parseMethod = epMethod,
                    confidence = if (kind == DriveParseKind.EPISODE) confidence else epConfidence,
                    flags = if (kind == DriveParseKind.EPISODE) flags.toSet() else emptySet(),
                )
            } else {
                null
            }
            val movie = if (kind == DriveParseKind.MOVIE) {
                ParsedMovieInfo(
                    fileId = file.fileId,
                    title = movieTitle ?: displayTitle,
                    year = movieYear,
                    partIndex = partIndex,
                    confidence = confidence,
                    flags = flags.toSet(),
                )
            } else {
                null
            }
            return ParsedLibraryFile(
                file = file,
                kind = kind,
                groupKey = groupKey,
                branch = branch,
                displayTitle = displayTitle,
                episode = episode,
                movie = movie,
                extraCategory = extraCategory,
                searchTitleCandidates = dedupeCandidates(searchTitleCandidates)
                    .ifEmpty { listOf(displayTitle) },
                flags = flags.toSet(),
                confidence = confidence,
                collectionHint = collectionHint,
            )
        }
    }

    private fun dedupeCandidates(candidates: List<String>): List<String> {
        val seen = HashSet<String>()
        return candidates.filter { c ->
            c.isNotBlank() && seen.add(normalizeKey(c).ifBlank { c.lowercase() })
        }
    }

    private fun classify(
        file: DriveFileItem,
        eff: EffectiveSegments,
        groupVideoCount: Map<String, Int>,
    ): Work {
        val work = Work(file, eff.branch, showKeyCandidate(file, eff))
        work.belowGroup = eff.belowGroup
        val name = file.name
        val year = extractYear(name)

        if (!isVideo(file)) {
            // Shortcuts, subtitle sidecars, audio, images, junk.
            work.kind = DriveParseKind.IGNORED
            work.method = ParseMethod.NONE
            work.confidence = ParseConfidence.HIGH
            work.inShowTitleGroup = false
            work.displayTitle = cleanTitle(name).ifBlank { name }
            work.searchTitleCandidates = mutableListOf(work.displayTitle)
            return work
        }

        val groupFolder = eff.groupFolder
        val belowGroup = eff.belowGroup

        // Nearest ancestor season (search from file upward, below the
        // group folder; also allow the group folder itself, e.g.
        // "Sonny Boy S01"). "Part N" is a flag, not a season.
        var folderSeason: Int? = null
        var part: Int? = null
        for (seg in belowGroup.asReversed()) {
            if (folderSeason == null) folderSeason = seasonFromFolder(seg)
            if (part == null) part = PART_RE.find(seg)?.groupValues?.get(1)?.toInt()
        }
        if (folderSeason == null && groupFolder != null) {
            folderSeason = seasonFromFolder(groupFolder, allowBare = false)
        }
        if (part != null) work.flags += ParseFlag.PART_FOLDER

        val extra = extraCategory(belowGroup, name)
        val ep = parseEpisode(name, folderSeason)

        if (eff.isMoviesBranch) {
            classifyMoviesBranch(work, eff, belowGroup, year)
            return work
        }

        // Show branches (and unknown branches: infer from episode marker;
        // no marker falls through to movie-in-show-folder/unclassified,
        // which is what makes arbitrary user-selected folders safe).
        val showTitle = groupFolder
            ?.let { cleanTitle(it).ifBlank { it.trim() } }
            ?: cleanTitle(name).ifBlank { STEM_EXT_RE.replace(name, "") }
        work.displayTitle = showTitle
        work.searchTitleCandidates = mutableListOf(showTitle)
        work.groupKey = work.showKeyCandidate
        work.inShowTitleGroup = true

        // Extras before episodes; they keep their parsed season/episode
        // (Specials => S00 candidates) but never enter episode lists.
        if (extra != null) {
            work.kind = DriveParseKind.EXTRA
            work.extraCategory = extra.first
            work.method = extra.second
            work.confidence = ParseConfidence.HIGH
            if (ep != null) work.setEpisode(ep)
            return work
        }

        val single = (groupVideoCount[work.showKeyCandidate] ?: 0) == 1
        val movieFolder = belowGroup.any {
            "the movie" in it.lowercase() || it.trim().lowercase() == "movie"
        }
        if (ep == null && (single || movieFolder ||
                (year != null && belowGroup.isEmpty()))
        ) {
            // Movie living inside a show/anime folder; it keeps the show
            // groupKey and lands in ShowTitleGroup.movieFileIds.
            var title = cleanTitle(name)
            if (title.lowercase() in setOf("your file name", "") || title.length < 3) {
                title = showTitle
                work.flags += ParseFlag.TITLE_FROM_FOLDER
            }
            work.kind = DriveParseKind.MOVIE
            work.method = ParseMethod.MOVIE_IN_SHOW_FOLDER
            work.confidence = ParseConfidence.MEDIUM
            work.displayTitle = title
            work.searchTitleCandidates = mutableListOf(title)
            work.movieTitle = title
            work.movieYear = year
            return work
        }

        if (ep != null) {
            work.kind = DriveParseKind.EPISODE
            work.method = ep.method
            work.confidence = ep.confidence
            work.setEpisode(ep)

            if (folderSeason != null &&
                (ep.method == ParseMethod.SXXEXX ||
                    ep.method == ParseMethod.SXXEXX_MULTI ||
                    ep.method == ParseMethod.NXNN) &&
                folderSeason != ep.season
            ) {
                // Keep the filename season, flag the conflict.
                work.flags += ParseFlag.SEASON_CONFLICT
                work.confidence = ParseConfidence.LOW
            }
            if (ep.season == 0) work.flags += ParseFlag.SEASON_ZERO_SPECIALS
            if (ep.method == ParseMethod.SEASON_SPACE_EPISODE &&
                ep.season > 1 && ep.episodes.first() > 20
            ) {
                work.flags += ParseFlag.POSSIBLE_ABSOLUTE_OFFSET
            }
            applyFilenameTitleLogic(work, name, showTitle, groupFolder)
            return work
        }

        work.kind = DriveParseKind.UNCLASSIFIED
        work.method = ParseMethod.NONE
        work.confidence = ParseConfidence.LOW
        work.flags += ParseFlag.NEEDS_MANUAL_MATCH
        return work
    }

    private fun Work.setEpisode(ep: EpisodeParse) {
        epSeason = ep.season
        epStart = ep.episodes.first()
        epEnd = ep.episodes.last()
        epMethod = ep.method
        epConfidence = ep.confidence
    }

    private fun classifyMoviesBranch(
        work: Work,
        eff: EffectiveSegments,
        belowGroup: List<String>,
        filenameYear: Int?,
    ) {
        val file = work.file
        val stem = STEM_EXT_RE.replace(file.name, "")
        val split = SPLIT_PART_RE.find(stem)
        work.kind = DriveParseKind.MOVIE
        work.inShowTitleGroup = false

        if (split != null && belowGroup.isNotEmpty()) {
            // Split file: real title/year live on the parent folder, which
            // may itself be named like a release file (LOTR .mkv/). Split
            // parts share the parent-title groupKey and play as one movie.
            val parent = belowGroup.last()
            val title = cleanTitle(parent).ifBlank { parent.trim() }
            val year = extractYear(parent)
            work.method = ParseMethod.SPLIT_PART
            work.confidence = ParseConfidence.MEDIUM
            work.flags += ParseFlag.SPLIT_PART
            work.partIndex = split.groupValues[1].toInt()
            work.movieTitle = title
            work.movieYear = year
            work.displayTitle = title
            work.searchTitleCandidates = mutableListOf(title)
            work.groupKey = movieGroupKey(title, year)
        } else {
            val title = cleanTitle(file.name)
                .ifBlank { STEM_EXT_RE.replace(file.name, "") }
            work.method = ParseMethod.MOVIES_BRANCH
            work.confidence = ParseConfidence.HIGH
            work.movieTitle = title
            work.movieYear = filenameYear
            work.displayTitle = title
            work.searchTitleCandidates = mutableListOf(title)
            work.groupKey = movieGroupKey(title, filenameYear)
        }

        if (eff.groupFolder?.trim()?.lowercase() == "franchise" &&
            belowGroup.isNotEmpty()
        ) {
            work.flags += ParseFlag.FRANCHISE
            work.collectionHint = cleanTitle(belowGroup[0])
                .ifBlank { belowGroup[0].trim() }
        }
        if (work.movieYear == null) work.flags += ParseFlag.NO_YEAR
    }

    /**
     * Misfile / separate-series / better-search-title detection: compare
     * the cleaned filename title against the group (show) title.
     */
    private fun applyFilenameTitleLogic(
        work: Work,
        filename: String,
        showTitle: String,
        groupFolder: String?,
    ) {
        val fileTitle = cleanTitle(filename)
        val startsWithSxxExx = EP_SXXEXX_RE.find(filename)?.range?.first == 0
        if (fileTitle.isEmpty() || startsWithSxxExx) return

        fun norm(t: String): String =
            Regex("""[^a-z0-9]""").replace(t.lowercase(), "")
        fun toks(t: String): Set<String> =
            Regex("""[a-z0-9]+""").findAll(t.lowercase())
                .map { it.value }.toSet()

        val normShow = norm(showTitle)
        val normFile = norm(fileTitle)
        if (normShow.isEmpty() || normFile.isEmpty() || normFile == normShow) return

        val a = toks(showTitle)
        val b = toks(fileTitle)
        val jaccard = (a intersect b).size.toDouble() /
            maxOf(1, (a union b).size)
        val acronym = fileTitle.lowercase().split(WHITESPACE_RE)
            .filter { w -> w.isNotEmpty() && w.all { it.isLetter() } }
            .joinToString("") { it.first().toString() } == normShow
        val extraToks = b - a
        val groupTrimmed = groupFolder?.trim() ?: ""
        val groupIsShortUppercase = groupTrimmed.length <= 6 &&
            groupTrimmed.any { it.isLetter() } &&
            groupTrimmed.filter { it.isLetter() }.all { it.isUpperCase() }

        when {
            // Filename title extends the group title with a number:
            // "Steins Gate 0" inside "Steins gate".
            normShow in normFile && extraToks.any { tok -> tok.all { it.isDigit() } } -> {
                work.flags += ParseFlag.POSSIBLE_SEPARATE_SERIES
                work.confidence = ParseConfidence.LOW
            }
            // Close enough that the filename title is probably the better
            // TMDB search title (folder "86" vs file "86 Eighty Six",
            // folder typo vs correct filename title, acronym folders).
            jaccard >= 0.34 || acronym ||
                (a.isNotEmpty() && a.all { tok -> tok.all { it.isDigit() } }) ||
                groupIsShortUppercase ||
                normShow in normFile || normFile in normShow -> {
                work.filenameCandidate = fileTitle
                work.searchTitleCandidates = mutableListOf(fileTitle, showTitle)
            }
            // No containment either way: "Silo" episodes inside the
            // "Severance" folder.
            else -> {
                work.flags += ParseFlag.POSSIBLE_MISFILE
                work.confidence = ParseConfidence.LOW
            }
        }
    }

    // ------------------------------------------------------------------
    // Overrides (applied after initial parse, before grouping)
    // ------------------------------------------------------------------

    /**
     * Landed TmdbOverride semantics (one record per groupKey):
     * - tmdbId/mediaType: matcher only, parser ignores.
     * - searchTitle: prepended search candidate (or no-match marker).
     * - splitKey = season number + episodeOffset/seasonOffset: shift that
     *   season's episodes (Frieren S2 absolute numbering).
     * - splitKey = sub-folder segment + searchTitle: split those files
     *   into "<groupKey>#<splitKey>" as their own series (Steins;Gate 0).
     * - fileExceptions fileId -> "ignore" | "movie" |
     *   "episode:<season>:<episode>" | "move:<targetGroupKey>" |
     *   "separate:<title>".
     */
    private fun applyOverrides(works: List<Work>, overrides: List<TmdbOverride>) {
        for (override in overrides) {
            val groupWorks = works.filter { it.groupKey == override.groupKey }
            // searchTitle candidate (skip split-series title / no-match).
            val searchTitle = override.searchTitle?.trim()?.takeIf { it.isNotEmpty() }
            val splitSeason = override.splitKey?.toIntOrNull()
            if (searchTitle != null && override.splitKey == null &&
                searchTitle != TmdbMatcher.NO_MATCH_MARKER
            ) {
                groupWorks.forEach { work ->
                    work.searchTitleCandidates =
                        (listOf(searchTitle) + work.searchTitleCandidates).toMutableList()
                }
            }
            // Season/episode offsets.
            if (override.episodeOffset != 0 || override.seasonOffset != 0) {
                for (work in groupWorks) {
                    if (work.epSeason == null) continue
                    if (splitSeason != null && work.epSeason != splitSeason) continue
                    work.epSeason = ((work.epSeason ?: 1) + override.seasonOffset).coerceAtLeast(0)
                    work.epStart = ((work.epStart ?: 1) + override.episodeOffset).coerceAtLeast(1)
                    work.epEnd = ((work.epEnd ?: work.epStart ?: 1) + override.episodeOffset).coerceAtLeast(work.epStart ?: 1)
                    work.flags -= ParseFlag.POSSIBLE_ABSOLUTE_OFFSET
                }
            }
            // Split sub-folder into its own series.
            val splitSegment = override.splitKey?.takeIf { splitSeason == null }
            if (splitSegment != null) {
                for (work in groupWorks) {
                    if (work.belowGroup.none { it.equals(splitSegment, ignoreCase = true) }) {
                        continue
                    }
                    work.groupKey = "${override.groupKey}#$splitSegment"
                    if (searchTitle != null && searchTitle != TmdbMatcher.NO_MATCH_MARKER) {
                        work.displayTitle = searchTitle
                        work.searchTitleCandidates = mutableListOf(searchTitle)
                        work.filenameCandidate = null
                    }
                    work.flags -= ParseFlag.POSSIBLE_SEPARATE_SERIES
                    work.flags -= ParseFlag.SEASON_CONFLICT
                    if (work.confidence == ParseConfidence.LOW) {
                        work.confidence = ParseConfidence.HIGH
                    }
                    work.inShowTitleGroup = true
                }
            }
            // Per-file exceptions.
            for ((fileId, action) in override.fileExceptions) {
                val work = works.firstOrNull { it.file.fileId == fileId } ?: continue
                applyFileException(work, action)
            }
        }
    }

    private fun applyFileException(work: Work, action: String) {
        when {
            action == "ignore" -> {
                work.kind = DriveParseKind.IGNORED
                work.method = ParseMethod.NONE
                work.confidence = ParseConfidence.HIGH
                work.flags.clear()
                work.extraCategory = null
                work.epSeason = null
                work.epStart = null
                work.epEnd = null
                work.movieTitle = null
                work.partIndex = null
                work.filenameCandidate = null
                work.inShowTitleGroup = false
            }
            action == "movie" -> {
                var title = work.movieTitle ?: work.filenameCandidate
                    ?: cleanTitle(work.file.name)
                if (title.lowercase() in setOf("your file name", "") || title.length < 3) {
                    title = work.displayTitle
                    work.flags += ParseFlag.TITLE_FROM_FOLDER
                }
                work.kind = DriveParseKind.MOVIE
                work.method = if (work.inShowTitleGroup) {
                    ParseMethod.MOVIE_IN_SHOW_FOLDER
                } else {
                    ParseMethod.MOVIES_BRANCH
                }
                work.confidence = ParseConfidence.HIGH
                work.flags -= ParseFlag.NEEDS_MANUAL_MATCH
                work.extraCategory = null
                work.epSeason = null
                work.epStart = null
                work.epEnd = null
                work.movieTitle = title
                if (work.movieYear == null) work.movieYear = extractYear(work.file.name)
                work.displayTitle = title
                work.searchTitleCandidates = mutableListOf(title)
                work.filenameCandidate = null
                if (!work.inShowTitleGroup) {
                    work.groupKey = movieGroupKey(title, work.movieYear)
                }
            }
            action.startsWith("episode:") -> {
                val parts = action.removePrefix("episode:").split(":")
                val season = parts.getOrNull(0)?.toIntOrNull() ?: work.epSeason ?: 1
                val episode = parts.getOrNull(1)?.toIntOrNull() ?: work.epStart ?: 1
                work.kind = DriveParseKind.EPISODE
                work.confidence = ParseConfidence.HIGH
                work.flags -= ParseFlag.NEEDS_MANUAL_MATCH
                work.flags -= ParseFlag.NO_YEAR
                work.flags -= ParseFlag.SPLIT_PART
                work.flags -= ParseFlag.FRANCHISE
                work.extraCategory = null
                work.epSeason = season
                work.epStart = episode
                work.epEnd = episode
                work.movieTitle = null
                work.partIndex = null
                work.inShowTitleGroup = true
                if (work.groupKey.startsWith("movie:")) {
                    work.groupKey = work.showKeyCandidate
                }
            }
            action.startsWith("move:") -> {
                val target = action.removePrefix("move:").trim()
                if (target.isEmpty()) return
                work.groupKey = target
                work.flags -= ParseFlag.POSSIBLE_MISFILE
                work.confidence = ParseConfidence.HIGH
                when {
                    target.startsWith("show:") -> work.inShowTitleGroup = true
                    target.startsWith("movie:") -> work.inShowTitleGroup = false
                }
            }
            action.startsWith("separate:") -> {
                val title = action.removePrefix("separate:").trim()
                work.groupKey = "show:file:${work.file.fileId}"
                if (title.isNotEmpty()) {
                    work.displayTitle = title
                    work.searchTitleCandidates = mutableListOf(title)
                    work.filenameCandidate = null
                }
                work.flags -= ParseFlag.POSSIBLE_SEPARATE_SERIES
                work.flags -= ParseFlag.SEASON_CONFLICT
                work.confidence = ParseConfidence.HIGH
                work.inShowTitleGroup = true
            }
            else -> Unit // unknown action: ignore, never crash parsing
        }
    }

    // ------------------------------------------------------------------
    // Grouping
    // ------------------------------------------------------------------

    private fun buildGroups(works: List<Work>): List<LibraryTitleGroup> {
        val showWorks = works.filter {
            it.kind == DriveParseKind.EPISODE || it.kind == DriveParseKind.EXTRA ||
                it.kind == DriveParseKind.UNCLASSIFIED ||
                (it.kind == DriveParseKind.MOVIE && it.inShowTitleGroup)
        }
        val movieWorks = works.filter {
            it.kind == DriveParseKind.MOVIE && !it.inShowTitleGroup
        }

        val groups = mutableListOf<LibraryTitleGroup>()
        for ((groupKey, members) in showWorks.groupBy { it.groupKey }) {
            groups += buildShowTitleGroup(groupKey, members)
        }
        for ((groupKey, members) in movieWorks.groupBy { it.groupKey }) {
            groups += buildMovieGroup(groupKey, members)
        }
        return groups.sortedWith(
            compareBy<LibraryTitleGroup> { it.branch.lowercase() }
                .thenBy { it.displayTitle.lowercase() }
                .thenBy { it.groupKey },
        )
    }

    private fun buildShowTitleGroup(groupKey: String, members: List<Work>): ShowTitleGroup {
        // Duplicate movie files inside the show folder (same title+year+
        // part): largest is primary, the rest are variants. All stay in
        // movieFileIds for a "versions" affordance.
        members.filter { it.kind == DriveParseKind.MOVIE }
            .groupBy {
                Triple(
                    normalizeKey(it.movieTitle ?: it.displayTitle),
                    it.movieYear,
                    it.partIndex,
                )
            }
            .values.forEach { dupes -> flagVariants(dupes) }

        // Episode slots: a multi-episode file fills each of its slots;
        // per slot the largest file is primary, the rest variants.
        val slotMembers = LinkedHashMap<Pair<Int, Int>, MutableList<Work>>()
        for (work in members) {
            if (work.kind != DriveParseKind.EPISODE || work.epSeason == null) continue
            val start = work.epStart ?: continue
            val end = maxOf(work.epEnd ?: start, start).coerceAtMost(start + 20)
            for (episode in start..end) {
                slotMembers.getOrPut(work.epSeason!! to episode) { mutableListOf() }
                    .add(work)
            }
        }
        val seasons = slotMembers.entries
            .groupBy({ it.key.first }, { it.key.second to it.value })
            .mapValues { (_, slots) ->
                slots.sortedBy { it.first }.map { (episode, slotWorks) ->
                    val primary = slotWorks.maxByOrNull { it.file.sizeBytes }!!
                    val variants = slotWorks.filter { it !== primary }
                        .sortedWith(
                            compareByDescending<Work> { it.file.sizeBytes }
                                .thenBy { it.file.name.lowercase() },
                        )
                    variants.forEach { it.flags += ParseFlag.DUPLICATE_VARIANT }
                    EpisodeSlot(
                        season = slotWorks.first().epSeason!!,
                        episode = episode,
                        primaryFileId = primary.file.fileId,
                        variantFileIds = variants.map { it.file.fileId },
                        flags = slotWorks.flatMap { it.flags }.toSet(),
                    )
                }
            }
            .toSortedMap()

        val displayTitle = modeTitle(members)
        return ShowTitleGroup(
            groupKey = groupKey,
            displayTitle = displayTitle,
            searchTitleCandidates = groupSearchCandidates(members, displayTitle),
            branch = modeBranch(members),
            totalSizeBytes = members.sumOf { it.file.sizeBytes },
            latestModifiedMs = members.maxOfOrNull { it.file.modifiedTimeMs } ?: 0L,
            seasons = seasons,
            extraFileIds = members.filter { it.kind == DriveParseKind.EXTRA }
                .map { it.file.fileId },
            movieFileIds = members.filter { it.kind == DriveParseKind.MOVIE }
                .map { it.file.fileId },
            unclassifiedFileIds = members
                .filter { it.kind == DriveParseKind.UNCLASSIFIED }
                .map { it.file.fileId },
        )
    }

    private fun buildMovieGroup(groupKey: String, members: List<Work>): MovieLibraryGroup {
        val parts = members.filter { it.partIndex != null }
        val playOrder: List<Work>
        val variants: List<Work>
        if (parts.isNotEmpty()) {
            // Split-part movie: one primary per part, parts in play
            // order; duplicate part copies and any whole-movie copy are
            // variants.
            val primaries = parts.groupBy { it.partIndex!! }
                .toSortedMap()
                .values.map { partWorks ->
                    partWorks.maxByOrNull { it.file.sizeBytes }!!
                }
            playOrder = primaries
            variants = members.filter { it !in primaries }
        } else {
            // Duplicate title+year: largest file is the movie, the rest
            // are variants.
            val primary = members.maxByOrNull { it.file.sizeBytes }!!
            playOrder = listOf(primary)
            variants = members.filter { it !== primary }
        }
        val sortedVariants = variants.sortedWith(
            compareByDescending<Work> { it.file.sizeBytes }
                .thenBy { it.file.name.lowercase() },
        )
        sortedVariants.forEach { it.flags += ParseFlag.DUPLICATE_VARIANT }

        val displayTitle = modeTitle(members)
        val year = playOrder.firstOrNull()?.movieYear
            ?: members.firstNotNullOfOrNull { it.movieYear }
        return MovieLibraryGroup(
            groupKey = groupKey,
            displayTitle = displayTitle,
            searchTitleCandidates = dedupeCandidates(
                listOf(displayTitle) +
                    members.mapNotNull { it.filenameCandidate },
            ).ifEmpty { listOf(displayTitle) },
            branch = modeBranch(members),
            totalSizeBytes = members.sumOf { it.file.sizeBytes },
            latestModifiedMs = members.maxOfOrNull { it.file.modifiedTimeMs } ?: 0L,
            year = year,
            fileIdsInPlayOrder = playOrder.map { it.file.fileId },
            variantFileIds = sortedVariants.map { it.file.fileId },
            collectionHint = members.firstNotNullOfOrNull { it.collectionHint },
        )
    }

    /** Largest file is primary; every other file in the set is flagged
     * as a duplicate variant. */
    private fun flagVariants(dupes: List<Work>) {
        if (dupes.size < 2) return
        val primary = dupes.maxByOrNull { it.file.sizeBytes }!!
        dupes.filter { it !== primary }
            .forEach { it.flags += ParseFlag.DUPLICATE_VARIANT }
    }

    /** Most common member display title (ties: earliest first seen), so a
     * single misfiled/moved file cannot rename the whole group. */
    private fun modeTitle(members: List<Work>): String {
        val counts = LinkedHashMap<String, Int>()
        for (m in members) {
            if (m.displayTitle.isNotBlank()) {
                counts[m.displayTitle] = (counts[m.displayTitle] ?: 0) + 1
            }
        }
        return counts.maxByOrNull { it.value }?.key
            ?: members.firstOrNull()?.file?.name
            ?: ""
    }

    private fun modeBranch(members: List<Work>): String {
        val counts = LinkedHashMap<String, Int>()
        for (m in members) {
            if (m.branch.isNotBlank()) {
                counts[m.branch] = (counts[m.branch] ?: 0) + 1
            }
        }
        return counts.maxByOrNull { it.value }?.key ?: ""
    }

    /** Filename-derived candidate first (most frequent wins), then the
     * group title, deduped. */
    private fun groupSearchCandidates(
        members: List<Work>,
        displayTitle: String,
    ): List<String> {
        val counts = LinkedHashMap<String, Int>()
        for (m in members) {
            m.filenameCandidate?.let { counts[it] = (counts[it] ?: 0) + 1 }
        }
        val filenameCandidates = counts.entries
            .sortedByDescending { it.value }
            .map { it.key }
        return dedupeCandidates(filenameCandidates + displayTitle)
            .ifEmpty { listOf(displayTitle) }
    }
}
