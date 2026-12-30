package com.sunkensam.smoothplayer.ui.drive

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sunkensam.smoothplayer.data.MediaFormat
import com.sunkensam.smoothplayer.data.drive.DriveAuthState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import com.sunkensam.smoothplayer.data.drive.DriveSettings
import kotlinx.coroutines.launch
import com.sunkensam.smoothplayer.ui.components.SmoothToggle
import com.sunkensam.smoothplayer.ui.icons.SmoothIcons
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.frostedGlass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


/**
 * Landed entry point (MediaActionSheet calls this no-arg form), wired to
 * DriveGraph. Folder-picker navigation is supplied by the Drive tab
 * wiring; until then Choose is inert here.
 */
enum class DriveSettingsPart { ALL, DRIVE_TMDB, DOWNLOADS }

@Composable
fun DriveSettingsSection(
    onOpenFolderPicker: () -> Unit = {},
    part: DriveSettingsPart = DriveSettingsPart.ALL,
) {
    val context = LocalContext.current
    val graph = remember { DriveGraph.get(context) }
    val settings by graph.settingsStore.settings.collectAsStateWithLifecycle()
    val auth by graph.auth.state.collectAsStateWithLifecycle()
    val scan by graph.library.scanState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    DriveSettingsSectionContent(
        part = part,
        settings = settings,
        authState = auth,
        lastScanAtMs = scan.lastScanAtMs,
        storageUsedBytes = graph.downloads.storageUsedBytes,
        onSetClientId = { graph.settingsStore.setClientId(it) },
        onSetSealedClient = { graph.settingsStore.setSealedClient(it) },
        onSetTmdbToken = { graph.settingsStore.setTmdbToken(it) },
        onClearTmdbToken = { graph.settingsStore.setTmdbToken(null) },
        onWifiOnlyChange = { graph.settingsStore.setDownloadsWifiOnly(it) },
        onMaxParallelChange = { graph.settingsStore.setMaxParallelDownloads(it) },
        onOpenFolderPicker = onOpenFolderPicker,
        onSignIn = {
            scope.launch {
                if (graph.auth.ensureSealed()) graph.auth.buildSignInUrl()?.let { url ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
            }
        },
        onSubmitConnectionCode = { code ->
            scope.launch { graph.auth.applyConnectionCode(code) }
        },
        onSignOut = { graph.auth.signOut() },
    )
}

/**
 * Drive settings UI only: sign-in, token storage and scanning are owned by
 * the caller. The TMDB token field is write-only — it is never prefilled and
 * is cleared as soon as it is saved.
 */
@Composable
fun DriveSettingsSectionContent(
    part: DriveSettingsPart = DriveSettingsPart.ALL,
    settings: DriveSettings,
    authState: DriveAuthState,
    lastScanAtMs: Long = 0L,
    storageUsedBytes: Long = 0L,
    onSetClientId: (String) -> Unit = {},
    onSetSealedClient: (String) -> Unit = {},
    onSetTmdbToken: (String) -> Unit,
    onClearTmdbToken: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onMaxParallelChange: (Int) -> Unit = {},
    onOpenFolderPicker: () -> Unit,
    onSignIn: () -> Unit,
    onSubmitConnectionCode: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SmoothDimens.SpaceMd),
    ) {
        if (part != DriveSettingsPart.DOWNLOADS) {
        DriveSectionTitle("Google Drive")
        SettingsCard {
            AuthStateContent(
                authState = authState,
                onSignIn = onSignIn,
                onSubmitConnectionCode = onSubmitConnectionCode,
                onSignOut = onSignOut,
            )
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            SettingsDivider()
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            CredentialContent(
                hasClientId = settings.hasClientId,
                hasSealedClient = settings.hasSealedClient,
                onSetClientId = onSetClientId,
                onSetSealedClient = onSetSealedClient,
            )
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            SettingsDivider()
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Library folders",
                        color = SmoothColors.TextMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (settings.selectedFolders.isEmpty()) {
                            "No folders selected. Only folders you pick are scanned " +
                                "(recursively) and shown."
                        } else {
                            settings.selectedFolders.joinToString(", ") { it.name }
                        },
                        color = SmoothColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                DriveSecondaryButton(
                    label = "Choose",
                    icon = SmoothIcons.Folder,
                    onClick = onOpenFolderPicker,
                )
            }
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            DetailRow(
                label = "Last scan",
                value = if (lastScanAtMs > 0L) {
                    SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US)
                        .format(Date(lastScanAtMs))
                } else {
                    "Never"
                },
            )
        }

        DriveSectionTitle("TMDB artwork & metadata")
        SettingsCard {
            TmdbTokenContent(
                hasTmdbToken = settings.hasTmdbToken,
                onSetTmdbToken = onSetTmdbToken,
                onClearTmdbToken = onClearTmdbToken,
            )
        }

        }
        if (part != DriveSettingsPart.DRIVE_TMDB) {
        DriveSectionTitle("Downloads")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Wi-Fi only downloads",
                        color = SmoothColors.TextMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Pause offline downloads on mobile data. " +
                            "Streaming is unaffected.",
                        color = SmoothColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                SmoothToggle(
                    checked = settings.downloadsWifiOnly,
                    onCheckedChange = onWifiOnlyChange,
                )
            }
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            SettingsDivider()
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column {
                    Text(
                        text = "Parallel downloads",
                        color = SmoothColors.TextMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Files downloaded at the same time (rest stay queued).",
                        color = SmoothColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3).forEach { count ->
                        val selected = settings.maxParallelDownloads == count
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (selected) SmoothColors.Accent else SmoothColors.GlassFill)
                                .border(
                                    1.dp,
                                    if (selected) SmoothColors.AccentBright.copy(alpha = 0.6f) else SmoothColors.GlassBorder,
                                    CircleShape,
                                )
                                .clickable { onMaxParallelChange(count) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = count.toString(),
                                color = if (selected) SmoothColors.OnAccent else SmoothColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            SettingsDivider()
            Spacer(Modifier.height(SmoothDimens.SpaceMd))
            DetailRow(
                label = "Storage used",
                value = MediaFormat.formatSize(storageUsedBytes).ifBlank { "0 B" },
            )
        }

        }
        if (part != DriveSettingsPart.DOWNLOADS) {
        val ctx = LocalContext.current
        val app = remember(ctx) { ctx.applicationContext as com.sunkensam.smoothplayer.SmoothPlayerApp }
        val appSettings by app.settingsStore.settings.collectAsStateWithLifecycle()
        val syncGraph = remember(ctx) { DriveGraph.get(ctx) }
        val syncStatus by syncGraph.watchSync.status.collectAsStateWithLifecycle()

        DriveSectionTitle("Watched sync (beta)")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sync Drive progress",
                        color = SmoothColors.TextMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Stores watched state in Drive appDataFolder (requires drive.appdata scope in folio-auth).",
                        color = SmoothColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                SmoothToggle(
                    checked = appSettings.driveSyncEnabled,
                    onCheckedChange = { app.settingsStore.setDriveSyncEnabled(it) },
                )
            }
            if (appSettings.driveSyncEnabled) {
                Spacer(Modifier.height(SmoothDimens.SpaceMd))
                val statusText = when (val st = syncStatus) {
                    com.sunkensam.smoothplayer.data.drive.SyncStatus.Idle -> "Ready to sync."
                    com.sunkensam.smoothplayer.data.drive.SyncStatus.Syncing -> "Syncing…"
                    is com.sunkensam.smoothplayer.data.drive.SyncStatus.Ok -> "Synced ${st.count} item(s)."
                    is com.sunkensam.smoothplayer.data.drive.SyncStatus.NeedsScope -> st.message
                    is com.sunkensam.smoothplayer.data.drive.SyncStatus.Error -> st.message
                }
                Text(
                    text = statusText,
                    color = if (syncStatus is com.sunkensam.smoothplayer.data.drive.SyncStatus.NeedsScope ||
                        syncStatus is com.sunkensam.smoothplayer.data.drive.SyncStatus.Error
                    ) SmoothColors.Accent else SmoothColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                DriveSecondaryButton(
                    label = "Sync now",
                    icon = SmoothIcons.Refresh,
                    onClick = { app.appScope.launch { syncGraph.watchSync.syncNow() } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .frostedGlass(RoundedCornerShape(SmoothDimens.CardRadius))
            .padding(SmoothDimens.SpaceLg),
    ) {
        content()
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .background(SmoothColors.Divider),
    )
}

@Composable
private fun AuthStateContent(
    authState: DriveAuthState,
    onSignIn: () -> Unit,
    onSubmitConnectionCode: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    var connectionCode by remember { mutableStateOf("") }

    val (status, detail) = when (authState) {
        DriveAuthState.SignedOut ->
            "Not signed in" to "Sign in to browse and stream from your Drive folders."
        DriveAuthState.SigningIn ->
            "Waiting for sign-in" to "Finish signing in, then come back here."
        DriveAuthState.AwaitingConnectionCode ->
            "Enter connection code" to
                "Paste the connection code from the sign-in page to finish linking Drive."
        is DriveAuthState.SignedIn ->
            "Signed in" to "Drive is connected. Your selected folders stay in sync."
        DriveAuthState.Expired ->
            "Session expired" to
                "Sign in again to keep streaming. Downloads and your library stay available."
        DriveAuthState.RefreshFailed ->
            "Refresh failed" to "Check your connection — sign-in will retry automatically."
        is DriveAuthState.Error ->
            "Sign-in error" to authState.message
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    if (authState is DriveAuthState.SignedIn) {
                        SmoothColors.AccentSoft
                    } else {
                        SmoothColors.GlassFill
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (authState == DriveAuthState.SigningIn) {
                CircularProgressIndicator(
                    color = SmoothColors.Accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Icon(
                    imageVector = if (authState is DriveAuthState.SignedIn) {
                        SmoothIcons.Check
                    } else {
                        SmoothIcons.Person
                    },
                    contentDescription = null,
                    tint = if (authState is DriveAuthState.SignedIn) {
                        SmoothColors.Accent
                    } else {
                        SmoothColors.TextSecondary
                    },
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = status,
                color = SmoothColors.TextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = detail,
                color = SmoothColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
    }

    Spacer(Modifier.height(SmoothDimens.SpaceMd))
    when (authState) {
        DriveAuthState.SignedOut -> DrivePrimaryButton(
            label = "Sign in to Drive",
            onClick = onSignIn,
            modifier = Modifier.fillMaxWidth(),
        )
        DriveAuthState.SigningIn, DriveAuthState.AwaitingConnectionCode -> {
            OutlinedTextField(
                value = connectionCode,
                onValueChange = { connectionCode = it },
                placeholder = { Text("Paste connection code here", color = SmoothColors.TextTertiary) },
                singleLine = false,
                maxLines = 4,
                shape = RoundedCornerShape(SmoothDimens.CardRadius),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val code = connectionCode.trim()
                        if (code.isNotEmpty()) {
                            connectionCode = ""
                            onSubmitConnectionCode(code)
                        }
                    },
                ),
                colors = settingsFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            DrivePrimaryButton(
                label = "Connect",
                enabled = connectionCode.isNotBlank(),
                onClick = {
                    val code = connectionCode.trim()
                    if (code.isNotEmpty()) {
                        connectionCode = ""
                        onSubmitConnectionCode(code)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            DriveSecondaryButton(
                label = "Try sign-in again",
                icon = SmoothIcons.Refresh,
                onClick = onSignIn,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        is DriveAuthState.SignedIn -> DriveSecondaryButton(
            label = "Sign out",
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth(),
        )
        DriveAuthState.Expired -> {
            DrivePrimaryButton(
                label = "Sign in again",
                onClick = onSignIn,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            DriveSecondaryButton(
                label = "Sign out",
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        DriveAuthState.RefreshFailed, is DriveAuthState.Error -> DrivePrimaryButton(
            label = "Sign in to Drive",
            onClick = onSignIn,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CredentialContent(
    hasClientId: Boolean,
    hasSealedClient: Boolean,
    onSetClientId: (String) -> Unit,
    onSetSealedClient: (String) -> Unit,
) {
    // Same Client ID + sealed client as Folio Settings, pasted once.
    // Write-only fields, cleared on save; values live in SecureStore.
    var clientId by remember { mutableStateOf("") }
    var sealed by remember { mutableStateOf("") }
    Text(
        text = "Folio credentials" +
            if (hasClientId && hasSealedClient) " (saved)" else "",
        color = SmoothColors.TextMain,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(3.dp))
    Text(
        text = "Paste the same Client ID and client secret as Folio once — the secret is sealed automatically.",
        color = SmoothColors.TextSecondary,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = clientId,
        onValueChange = { clientId = it },
        placeholder = { Text("Google Client ID", color = SmoothColors.TextTertiary) },
        singleLine = true,
        shape = RoundedCornerShape(SmoothDimens.CardRadius),
        colors = settingsFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = sealed,
        onValueChange = { sealed = it },
        placeholder = { Text("Client secret (or sealed client)", color = SmoothColors.TextTertiary) },
        singleLine = true,
        shape = RoundedCornerShape(SmoothDimens.CardRadius),
        visualTransformation = PasswordVisualTransformation(),
        colors = settingsFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    DrivePrimaryButton(
        label = "Save credentials",
        enabled = clientId.isNotBlank() || sealed.isNotBlank(),
        onClick = {
            if (clientId.isNotBlank()) onSetClientId(clientId.trim())
            if (sealed.isNotBlank()) onSetSealedClient(sealed.trim())
            clientId = ""
            sealed = ""
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TmdbTokenContent(
    hasTmdbToken: Boolean,
    onSetTmdbToken: (String) -> Unit,
    onClearTmdbToken: () -> Unit,
) {
    // Write-only: never prefilled from storage, cleared on save.
    var tokenInput by remember { mutableStateOf("") }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = SmoothIcons.Lock,
            contentDescription = null,
            tint = if (hasTmdbToken) SmoothColors.Accent else SmoothColors.TextSecondary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (hasTmdbToken) "TMDB token saved" else "No TMDB token",
                color = SmoothColors.TextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (hasTmdbToken) {
                    "Posters, backdrops and episode details are on. " +
                        "Paste a new token below to replace it."
                } else {
                    "Add your TMDB read-access token for posters, backdrops " +
                        "and episode details. It is stored securely on this device."
                },
                color = SmoothColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        if (hasTmdbToken) {
            Spacer(Modifier.width(8.dp))
            DriveBadge("Saved", accent = true)
        }
    }
    Spacer(Modifier.height(SmoothDimens.SpaceMd))
    OutlinedTextField(
        value = tokenInput,
        onValueChange = { tokenInput = it },
        placeholder = {
            Text(
                if (hasTmdbToken) "Paste a new TMDB token" else "Paste TMDB read-access token",
                color = SmoothColors.TextTertiary,
            )
        },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        shape = RoundedCornerShape(SmoothDimens.CardRadius),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(
            onDone = {
                val token = tokenInput.trim()
                if (token.isNotEmpty()) {
                    tokenInput = ""
                    onSetTmdbToken(token)
                }
            },
        ),
        colors = settingsFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DrivePrimaryButton(
            label = "Save token",
            enabled = tokenInput.isNotBlank(),
            onClick = {
                val token = tokenInput.trim()
                if (token.isNotEmpty()) {
                    tokenInput = ""
                    onSetTmdbToken(token)
                }
            },
            modifier = Modifier.weight(1f),
        )
        if (hasTmdbToken) {
            DriveSecondaryButton(
                label = "Clear",
                icon = SmoothIcons.Delete,
                onClick = {
                    tokenInput = ""
                    onClearTmdbToken()
                },
            )
        }
    }
}

@Composable
private fun settingsFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = SmoothColors.TextMain,
    unfocusedTextColor = SmoothColors.TextMain,
    focusedBorderColor = SmoothColors.Accent,
    unfocusedBorderColor = SmoothColors.GlassBorder,
    focusedContainerColor = SmoothColors.HomeBg.copy(alpha = 0.45f),
    unfocusedContainerColor = SmoothColors.HomeBg.copy(alpha = 0.45f),
    cursorColor = SmoothColors.Accent,
)
