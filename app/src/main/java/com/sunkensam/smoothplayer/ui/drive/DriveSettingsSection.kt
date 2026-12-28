package com.sunkensam.smoothplayer.ui.drive

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.data.drive.DriveAuthState
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import kotlinx.coroutines.launch

/** Minimal Drive/TMDB settings (data-layer slice). Full Drive UI is Anvil's. */
@Composable
fun DriveSettingsSection() {
    val context = LocalContext.current
    val graph = remember { DriveGraph.get(context) }
    val settings by graph.settingsStore.settings.collectAsStateWithLifecycle()
    val auth by graph.auth.state.collectAsStateWithLifecycle()
    val scan by graph.library.scanState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var clientId by remember { mutableStateOf("") }
    var sealed by remember { mutableStateOf("") }
    var tmdb by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var folderId by remember { mutableStateOf("") }
    var folderName by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth()) {
        Text("GOOGLE DRIVE & TMDB", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SmoothColors.Accent)
        Spacer(Modifier.height(6.dp))
        Text(when (val a = auth) {
            is DriveAuthState.SignedIn -> "Signed in${a.email?.let { " as $it" } ?: ""}"
            DriveAuthState.AwaitingConnectionCode -> "Waiting for connection code — paste it below"
            DriveAuthState.RefreshFailed -> "Session refresh failed — check connection, will retry"
            DriveAuthState.Expired -> "Session expired — sign in again"
            is DriveAuthState.Error -> a.message
            else -> "Not signed in"
        }, fontSize = 13.sp, color = SmoothColors.TextSecondary)
        Text("Paste the same Client ID + sealed client from Folio Settings once. " +
            "TMDB token is write-only${if (settings.hasTmdbToken) " (saved)" else ""}.",
            fontSize = 11.sp, color = SmoothColors.TextTertiary)
        Spacer(Modifier.height(8.dp))
        Field("Google Client ID${if (settings.hasClientId) " (saved)" else ""}", clientId) { clientId = it }
        Field("Sealed client${if (settings.hasSealedClient) " (saved)" else ""}", sealed, secret = true) { sealed = it }
        Field("TMDB API token", tmdb, secret = true) { tmdb = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Save") {
                if (clientId.isNotBlank()) graph.settingsStore.setClientId(clientId)
                if (sealed.isNotBlank()) graph.settingsStore.setSealedClient(sealed)
                if (tmdb.isNotBlank()) graph.settingsStore.setTmdbToken(tmdb)
                clientId = ""; sealed = ""; tmdb = ""
            }
            Pill("Sign in with Google") {
                graph.auth.buildSignInUrl()?.let { url ->
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
            Pill("Sign out") { graph.auth.signOut() }
        }
        Spacer(Modifier.height(8.dp))
        Field("Connection code (if sign-in doesn't return automatically)", code) { code = it }
        Pill("Apply connection code") { scope.launch { if (graph.auth.applyConnectionCode(code)) code = "" } }
        Spacer(Modifier.height(10.dp))
        Text("Selected folders: ${settings.selectedFolders.joinToString { it.name }.ifBlank { "none yet" }}",
            fontSize = 12.sp, color = SmoothColors.TextSecondary)
        Field("Folder name", folderName) { folderName = it }
        Field("Folder ID (from Drive URL)", folderId) { folderId = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Add folder") {
                if (folderId.isNotBlank()) {
                    graph.settingsStore.setSelectedFolders(settings.selectedFolders +
                        com.sunkensam.smoothplayer.data.drive.SelectedFolder(folderId.trim(), folderName.ifBlank { folderId.trim() }))
                    folderId = ""; folderName = "" }
            }
            Pill("Scan Drive") { scope.launch { graph.library.scan(force = true) } }
        }
        Text("Scan: ${scan.phase} • ${scan.filesFound} files • ${scan.foldersScanned} folders" +
            (scan.error?.let { " • $it" } ?: ""), fontSize = 11.sp, color = SmoothColors.TextTertiary)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable private fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label, fontSize = 12.sp) },
        singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)
}
@Composable private fun Pill(text: String, onClick: () -> Unit) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = SmoothColors.TextMain,
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(SmoothColors.GlassFill)
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 9.dp))
}
