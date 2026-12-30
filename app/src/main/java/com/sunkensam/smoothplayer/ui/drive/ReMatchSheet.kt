package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.drive.LibraryTitleGroup
import com.sunkensam.smoothplayer.data.drive.MovieLibraryGroup
import com.sunkensam.smoothplayer.data.drive.ShowTitleGroup
import com.sunkensam.smoothplayer.data.drive.TmdbImages
import com.sunkensam.smoothplayer.data.drive.TmdbMatch
import com.sunkensam.smoothplayer.data.drive.TmdbMediaType
import com.sunkensam.smoothplayer.data.drive.TmdbSearchResult
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.components.SmoothChip
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReMatchSheet(
    group: LibraryTitleGroup,
    currentMatch: TmdbMatch?,
    results: List<TmdbSearchResult>,
    isSearching: Boolean,
    onSearch: (query: String, mediaType: TmdbMediaType) -> Unit,
    onPick: (TmdbSearchResult?) -> Unit,
    onSeasonOffset: (season: Int, offset: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable(group.groupKey) {
        mutableStateOf(
            group.searchTitleCandidates.firstOrNull { it.isNotBlank() }
                ?: group.displayTitle,
        )
    }
    var mediaTypeName by rememberSaveable(group.groupKey) {
        mutableStateOf(
            (currentMatch?.mediaType
                ?: if (group is MovieLibraryGroup) TmdbMediaType.MOVIE else TmdbMediaType.TV).name,
        )
    }
    val mediaType = TmdbMediaType.values().firstOrNull { it.name == mediaTypeName }
        ?: TmdbMediaType.TV

    // Kick off a search for the initial candidate as soon as the sheet opens.
    LaunchedEffect(group.groupKey) {
        if (query.isNotBlank()) onSearch(query, mediaType)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SmoothColors.SheetBgSolid,
        contentColor = SmoothColors.TextMain,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.86f).dp)
                .padding(horizontal = SmoothDimens.SpaceLg),
        ) {
            item(key = "header") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Match on TMDB",
                                color = SmoothColors.TextMain,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = group.displayTitle,
                                color = SmoothColors.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        RoundIconAction(
                            icon = SmoothIcons.Close,
                            contentDescription = "Close",
                            onClick = onDismiss,
                            background = SmoothColors.GlassFill,
                        )
                    }
                    if (currentMatch != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (currentMatch.tmdbId != null) {
                                "Currently matched to ${currentMatch.title}" +
                                    (currentMatch.year?.let { " ($it)" } ?: "")
                            } else {
                                "Currently using the folder name (no TMDB match)."
                            },
                            color = SmoothColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmoothChip(
                            label = "TV series",
                            selected = mediaType == TmdbMediaType.TV,
                            onClick = {
                                mediaTypeName = TmdbMediaType.TV.name
                                if (query.isNotBlank()) onSearch(query, TmdbMediaType.TV)
                            },
                        )
                        SmoothChip(
                            label = "Movie",
                            selected = mediaType == TmdbMediaType.MOVIE,
                            onClick = {
                                mediaTypeName = TmdbMediaType.MOVIE.name
                                if (query.isNotBlank()) onSearch(query, TmdbMediaType.MOVIE)
                            },
                        )
                    }
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Title to search", color = SmoothColors.TextTertiary) },
                        leadingIcon = {
                            Icon(SmoothIcons.Search, contentDescription = null, tint = SmoothColors.Accent)
                        },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                RoundIconAction(
                                    icon = SmoothIcons.Close,
                                    contentDescription = "Clear search",
                                    onClick = { query = "" },
                                    size = 36.dp,
                                )
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        shape = CircleShape,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { if (query.isNotBlank()) onSearch(query, mediaType) },
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = SmoothColors.TextMain,
                            unfocusedTextColor = SmoothColors.TextMain,
                            focusedBorderColor = SmoothColors.Accent,
                            unfocusedBorderColor = SmoothColors.GlassBorder,
                            focusedContainerColor = SmoothColors.HomeBg.copy(alpha = 0.45f),
                            unfocusedContainerColor = SmoothColors.HomeBg.copy(alpha = 0.45f),
                            cursorColor = SmoothColors.Accent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                }
            }

            if (isSearching) {
                item(key = "searching") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = SmoothDimens.SpaceLg),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            color = SmoothColors.Accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Searching TMDB…", color = SmoothColors.TextSecondary, fontSize = 14.sp)
                    }
                }
            } else if (results.isEmpty()) {
                item(key = "no-results") {
                    Text(
                        text = "No results yet. Try a shorter title, or keep the folder name below.",
                        color = SmoothColors.TextSecondary,
                        fontSize = 14.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = SmoothDimens.SpaceLg),
                    )
                }
            } else {
                items(results, key = { "${it.mediaType}-${it.tmdbId}" }) { result ->
                    SearchResultRow(
                        result = result,
                        isCurrent = currentMatch?.tmdbId == result.tmdbId &&
                            currentMatch.mediaType == result.mediaType,
                        onClick = { onPick(result) },
                    )
                }
            }

            item(key = "no-match") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(SmoothDimens.CardRadius))
                        .background(SmoothColors.Card)
                        .border(1.dp, SmoothColors.Divider, RoundedCornerShape(SmoothDimens.CardRadius))
                        .clickable { onPick(null) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        SmoothIcons.Folder,
                        contentDescription = null,
                        tint = SmoothColors.TextSecondary,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "No match — keep folder name",
                            color = SmoothColors.TextMain,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Stops auto-matching from changing this title.",
                            color = SmoothColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            if (group is ShowTitleGroup && group.seasonNumbers.isNotEmpty()) {
                item(key = "season-offset") {
                    SeasonOffsetSection(
                        group = group,
                        onSeasonOffset = onSeasonOffset,
                    )
                }
            }

            item(key = "bottom-spacer") { Spacer(Modifier.height(SmoothDimens.Space2xl)) }
        }
    }
}

@Composable
private fun SearchResultRow(
    result: TmdbSearchResult,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(if (isCurrent) SmoothColors.AccentSoft else SmoothColors.Card)
            .border(
                1.dp,
                if (isCurrent) SmoothColors.AccentBorder else SmoothColors.Divider,
                RoundedCornerShape(SmoothDimens.CardRadius),
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        TmdbArtwork(
            url = TmdbImages.posterUrl(result.posterPath),
            title = result.title,
            modifier = Modifier
                .width(54.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.title,
                color = SmoothColors.TextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = driveMetaLine(
                listOf(
                    result.year?.toString(),
                    if (result.mediaType == TmdbMediaType.TV) "TV series" else "Movie",
                    driveRatingText(result.rating)?.let { "TMDB $it" },
                    result.voteCount?.takeIf { it > 0 }?.let { "$it votes" },
                ),
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(meta, color = SmoothColors.TextSecondary, fontSize = 12.sp)
            }
            if (result.overview.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = result.overview,
                    color = SmoothColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isCurrent) {
            Spacer(Modifier.width(8.dp))
            DriveBadge("Current", accent = true)
        }
    }
}

@Composable
private fun SeasonOffsetSection(
    group: ShowTitleGroup,
    onSeasonOffset: (season: Int, offset: Int) -> Unit,
) {
    var season by rememberSaveable(group.groupKey) {
        mutableIntStateOf(group.seasonNumbers.firstOrNull() ?: 1)
    }
    var offset by rememberSaveable(group.groupKey) { mutableIntStateOf(0) }
    val effectiveSeason = if (season in group.seasonNumbers) {
        season
    } else {
        group.seasonNumbers.firstOrNull() ?: season
    }

    Column(modifier = Modifier.padding(top = SmoothDimens.SpaceLg)) {
        DriveSectionTitle("Episode numbering")
        Spacer(Modifier.height(6.dp))
        Text(
            text = "If a season uses absolute episode numbers (for example 29–38 " +
                "instead of 1–10), shift them so they line up with TMDB.",
            color = SmoothColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        Spacer(Modifier.height(SmoothDimens.SpaceMd))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            group.seasonNumbers.forEach { number ->
                SmoothChip(
                    label = if (number == 0) "Specials" else "Season $number",
                    selected = effectiveSeason == number,
                    onClick = { season = number },
                )
            }
        }
        Spacer(Modifier.height(SmoothDimens.SpaceMd))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Offset",
                color = SmoothColors.TextMain,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            RoundIconAction(
                icon = SmoothIcons.Minus,
                contentDescription = "Decrease offset",
                onClick = { offset -= 1 },
                background = SmoothColors.GlassFill,
                size = 40.dp,
            )
            Text(
                text = if (offset > 0) "+$offset" else offset.toString(),
                color = SmoothColors.TextMain,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
            RoundIconAction(
                icon = SmoothIcons.Plus,
                contentDescription = "Increase offset",
                onClick = { offset += 1 },
                background = SmoothColors.GlassFill,
                size = 40.dp,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Episode 1 in this season will be treated as episode ${1 + offset} " +
                "on TMDB. Use a negative offset for absolute numbering.",
            color = SmoothColors.TextTertiary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(SmoothDimens.SpaceMd))
        DrivePrimaryButton(
            label = "Apply offset",
            enabled = offset != 0,
            onClick = { onSeasonOffset(effectiveSeason, offset) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
