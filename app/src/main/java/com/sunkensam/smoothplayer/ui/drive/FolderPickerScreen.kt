package com.sunkensam.smoothplayer.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.drive.DriveFolderNode
import com.sunkensam.smoothplayer.data.drive.DriveScanPhase
import com.sunkensam.smoothplayer.data.drive.DriveScanState
import com.sunkensam.smoothplayer.data.drive.SelectedFolder
import com.sunkensam.smoothplayer.ui.components.RoundIconAction
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import java.util.Locale

@Composable
fun FolderPickerScreen(
    availableFolders: List<DriveFolderNode>,
    selected: List<SelectedFolder>,
    scanState: DriveScanState,
    onToggleFolder: (DriveFolderNode, Boolean) -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selectedIds = remember(selected) { selected.map { it.id }.toSet() }
    val visible = remember(availableFolders, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            availableFolders
        } else {
            availableFolders.filter { folder ->
                folder.name.lowercase(Locale.US).contains(q) ||
                    folder.ancestorSegments.any { it.lowercase(Locale.US).contains(q) }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SmoothColors.HomeBg)
            .statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = SmoothDimens.SpaceLg,
            end = SmoothDimens.SpaceLg,
            top = SmoothDimens.SpaceMd,
            bottom = SmoothDimens.Space2xl,
        ),
    ) {
        item(key = "header") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundIconAction(
                        icon = SmoothIcons.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        background = SmoothColors.GlassFill,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Choose folders",
                            color = SmoothColors.TextMain,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (selected.isEmpty()) {
                                "Nothing selected yet"
                            } else {
                                "${selected.size} selected"
                            },
                            color = SmoothColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                    DrivePrimaryButton(label = "Done", onClick = onDone)
                }
                Spacer(Modifier.height(SmoothDimens.SpaceMd))
                Text(
                    text = "Pick every folder that holds shows or movies. Scanning is " +
                        "recursive, so subfolders are included automatically — and only " +
                        "content inside the folders you pick ever appears in your library.",
                    color = SmoothColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                if (scanState.phase == DriveScanPhase.SCANNING || scanState.phase == DriveScanPhase.ERROR) {
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    DriveScanBanner(scanState)
                }
                if (selected.isNotEmpty()) {
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(selected, key = { "selected-${it.id}" }) { folder ->
                            SelectedFolderChip(
                                folder = folder,
                                onRemove = {
                                    onToggleFolder(
                                        DriveFolderNode(
                                            id = folder.id,
                                            name = folder.name,
                                            ancestorSegments = folder.ancestorSegments,
                                            hasChildren = false,
                                            childCount = null,
                                        ),
                                        false,
                                    )
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(SmoothDimens.SpaceMd))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search folders", color = SmoothColors.TextTertiary) },
                    leadingIcon = {
                        Icon(SmoothIcons.Search, contentDescription = null, tint = SmoothColors.TextSecondary)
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = SmoothColors.TextMain,
                        unfocusedTextColor = SmoothColors.TextMain,
                        focusedBorderColor = SmoothColors.Accent,
                        unfocusedBorderColor = SmoothColors.GlassBorder,
                        focusedContainerColor = SmoothColors.Card,
                        unfocusedContainerColor = SmoothColors.Card,
                        cursorColor = SmoothColors.Accent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(SmoothDimens.SpaceMd))
            }
        }

        if (visible.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = SmoothDimens.Space2xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        SmoothIcons.Folder,
                        contentDescription = null,
                        tint = SmoothColors.TextTertiary,
                        modifier = Modifier.size(42.dp),
                    )
                    Spacer(Modifier.height(SmoothDimens.SpaceMd))
                    Text(
                        text = if (availableFolders.isEmpty()) {
                            "No folders to show yet. Sign in to Drive and let the first scan finish."
                        } else {
                            "No folders match your search."
                        },
                        color = SmoothColors.TextSecondary,
                        fontSize = 14.sp,
                    )
                }
            }
        } else {
            items(visible, key = { it.id }) { folder ->
                FolderRow(
                    folder = folder,
                    checked = folder.id in selectedIds,
                    onCheckedChange = { checked -> onToggleFolder(folder, checked) },
                )
            }
        }
    }
}

@Composable
private fun SelectedFolderChip(folder: SelectedFolder, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(SmoothColors.AccentSoft)
            .border(1.dp, SmoothColors.AccentBorder, CircleShape)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            SmoothIcons.Folder,
            contentDescription = null,
            tint = SmoothColors.Accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = folder.name,
            color = SmoothColors.TextMain,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        RoundIconAction(
            icon = SmoothIcons.Close,
            contentDescription = "Remove ${folder.name}",
            onClick = onRemove,
            size = 30.dp,
        )
    }
}

@Composable
private fun FolderRow(
    folder: DriveFolderNode,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(SmoothDimens.CardRadius))
            .background(if (checked) SmoothColors.AccentSoft else SmoothColors.Card)
            .border(
                1.dp,
                if (checked) SmoothColors.AccentBorder else SmoothColors.Divider,
                RoundedCornerShape(SmoothDimens.CardRadius),
            )
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = SmoothColors.Accent,
                checkmarkColor = SmoothColors.TextMain,
                uncheckedColor = SmoothColors.TextSecondary,
            ),
        )
        Icon(
            SmoothIcons.Folder,
            contentDescription = null,
            tint = if (checked) SmoothColors.Accent else SmoothColors.TextSecondary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                color = SmoothColors.TextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val path = folder.ancestorSegments
                .filter { it.isNotBlank() }
                .joinToString(" / ")
            val meta = driveMetaLine(
                listOf(
                    path.takeIf { it.isNotBlank() && it != folder.name },
                    folder.childCount?.let { count ->
                        if (count == 1) "1 subfolder" else "$count subfolders"
                    } ?: if (folder.hasChildren) "Has subfolders" else null,
                ),
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = meta,
                    color = SmoothColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (folder.hasChildren) {
            Icon(
                SmoothIcons.ChevronRight,
                contentDescription = null,
                tint = SmoothColors.TextTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
