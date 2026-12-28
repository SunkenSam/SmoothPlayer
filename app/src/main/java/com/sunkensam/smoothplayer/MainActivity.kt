package com.sunkensam.smoothplayer

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.data.CrashStore
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.data.drive.DriveGraph
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.sunkensam.smoothplayer.data.HomeTab
import com.sunkensam.smoothplayer.ui.drive.DriveHostScreen
import com.sunkensam.smoothplayer.ui.home.HomeScreen
import com.sunkensam.smoothplayer.ui.home.HomeViewModel
import com.sunkensam.smoothplayer.ui.theme.SmoothColors
import com.sunkensam.smoothplayer.ui.theme.SmoothDimens
import com.sunkensam.smoothplayer.ui.theme.SmoothPlayerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()
    private var crashReportDialog by mutableStateOf<String?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val granted = hasMediaPermission()
        viewModel.setHasPermission(granted)
        if (granted) {
            viewModel.registerMediaObserver()
        } else {
            Toast.makeText(this, "Media permission denied — use Settings → Open file", Toast.LENGTH_SHORT).show()
        }
    }

    private val openFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        launchPlayer(uri, uri.lastPathSegment ?: "Video", folder = "", fromStart = false, isVideo = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        crashReportDialog = CrashStore.consumePendingReport(this)
        handleDriveAuthIntent(intent)

        val granted = hasMediaPermission()
        viewModel.setHasPermission(granted)
        if (granted) {
            viewModel.registerMediaObserver()
        } else {
            requestMediaPermissions()
        }

        setContent {
            SmoothPlayerTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                if (state.selectedTab == HomeTab.DRIVE) {
                    DriveHostScreen(
                        onPlayDriveFile = { fileId, title, label, queue ->
                            launchDrivePlayer(fileId, title, label, queue)
                        },
                        onExit = { viewModel.selectTab(HomeTab.HOME) },
                        onSelectTab = { viewModel.selectTab(it) },
                    )
                } else HomeScreen(
                    state = state,
                    viewModel = viewModel,
                    onPlayItem = { item, fromStart ->
                        launchPlayer(
                            uri = item.uri,
                            title = item.title,
                            folder = item.folder,
                            fromStart = fromStart,
                            isVideo = item.isVideo,
                            dataPath = item.dataPath,
                        )
                    },
                    onPlayHistory = { entry, fromStart ->
                        playHistoryEntry(entry, fromStart)
                    },
                    onPlayStream = { rawUrl ->
                        val uri = Uri.parse(rawUrl)
                        launchPlayer(
                            uri = uri,
                            title = uri.lastPathSegment?.ifBlank { "Stream" } ?: "Stream",
                            folder = "",
                            fromStart = false,
                            isVideo = true,
                        )
                    },
                    onOpenFile = {
                        openFileLauncher.launch(arrayOf("video/*", "audio/*"))
                    },
                    onRequestPermission = { requestMediaPermissions() },
                    onShareItem = { shareMedia(it) },
                    onDeleteItem = { deleteMedia(it) },
                    onPlayDriveFile = { fileId, title, label, queue ->
                        launchDrivePlayer(fileId, title, label, queue)
                    },
                )

                crashReportDialog?.let { report ->
                    Dialog(onDismissRequest = { crashReportDialog = null }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(SmoothDimens.GlassRadius))
                                .background(SmoothColors.DrawerBg)
                                .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(SmoothDimens.GlassRadius))
                                .padding(18.dp),
                        ) {
                            Text(
                                text = "Last crash details",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = SmoothColors.TextMain,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Copy and share this message so the exact bug can be fixed:",
                                fontSize = 12.sp,
                                color = SmoothColors.TextSecondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 280.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SmoothColors.HomeBg)
                                    .border(1.dp, SmoothColors.GlassBorder, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = report,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = SmoothColors.TextMain,
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(SmoothColors.Accent)
                                        .clickable {
                                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("SmoothPlayer Crash", report))
                                            Toast.makeText(this@MainActivity, "Crash log copied", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Copy", color = SmoothColors.TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(SmoothColors.GlassFill)
                                        .clickable { crashReportDialog = null }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Dismiss", color = SmoothColors.TextMain, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleDriveAuthIntent(intent) }
    private fun handleDriveAuthIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "smoothplayer" && uri.host == "auth") {
            lifecycleScope.launch { DriveGraph.get(this@MainActivity).auth.handleCallback(uri) }
        }
    }
    override fun onResume() {
        super.onResume()
        if (crashReportDialog == null) {
            crashReportDialog = CrashStore.consumePendingReport(this)
        handleDriveAuthIntent(intent)
        }
        val granted = hasMediaPermission()
        if (granted && !viewModel.uiState.value.hasPermission) {
            viewModel.setHasPermission(true)
            viewModel.registerMediaObserver()
        }
        viewModel.onResume()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val state = viewModel.uiState.value
        when {
            crashReportDialog != null -> crashReportDialog = null
            state.searchExpanded -> viewModel.toggleSearchExpanded(false)
            state.selectedTab == HomeTab.DRIVE -> viewModel.selectTab(HomeTab.HOME)
            state.folderFilter != null -> viewModel.clearFolderFilter()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun neededPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun hasMediaPermission(): Boolean = neededPermissions().any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestMediaPermissions() {
        permissionLauncher.launch(neededPermissions())
    }

    private fun playHistoryEntry(entry: HistoryEntry, fromStart: Boolean) {
        if (entry.uri.startsWith("drive:")) {
            launchDrivePlayer(entry.uri.removePrefix("drive:"), entry.title, entry.folder, emptyList())
            return
        }
        val match = (viewModel.uiState.value.videos + viewModel.uiState.value.audios)
            .firstOrNull { it.uriString == entry.uri }
        launchPlayer(
            uri = Uri.parse(entry.uri),
            title = entry.title,
            folder = entry.folder.ifBlank { match?.folder.orEmpty() },
            fromStart = fromStart,
            isVideo = match?.isVideo ?: true,
            dataPath = match?.dataPath,
        )
    }

    private fun launchPlayer(
        uri: Uri,
        title: String,
        folder: String,
        fromStart: Boolean,
        isVideo: Boolean,
        dataPath: String? = null,
    ) {
        try {
            startActivity(
                Intent(this, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = uri
                    putExtra("title", title)
                    putExtra("folder", folder)
                    putExtra("from_start", fromStart)
                    putExtra("is_video", isVideo)
                    if (!dataPath.isNullOrBlank()) putExtra("data_path", dataPath)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
        } catch (t: Throwable) {
            CrashStore.record(this, "MainActivity.launchPlayer", t, markPending = false)
            crashReportDialog = CrashStore.getLastReport(this)
        }
    }

    private fun launchDrivePlayer(fileId: String, title: String, label: String, queue: List<String>) {
        try {
            startActivity(
                Intent(this, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.parse("drive:$fileId")
                    putExtra("title", title)
                    putExtra("folder", label)
                    putExtra("is_video", true)
                    putExtra("drive_file_id", fileId)
                    putStringArrayListExtra("drive_queue", ArrayList(queue))
                },
            )
        } catch (t: Throwable) {
            CrashStore.record(this, "MainActivity.launchDrivePlayer", t, markPending = false)
            crashReportDialog = CrashStore.getLastReport(this)
        }
    }

    private fun shareMedia(item: MediaItem) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = item.mime.ifBlank { if (item.isVideo) "video/*" else "audio/*" }
                putExtra(Intent.EXTRA_STREAM, item.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share ${item.cleanTitle}"))
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot share: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun deleteMedia(item: MediaItem) {
        try {
            val rows = contentResolver.delete(item.uri, null, null)
            if (rows > 0) {
                viewModel.removeFromHistory(item.uriString)
                viewModel.rescan()
                Toast.makeText(this, "Deleted ${item.cleanTitle}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Could not delete file", Toast.LENGTH_SHORT).show()
            }
        } catch (e: SecurityException) {
            Toast.makeText(this, "Android blocked deleting this file outside app storage", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Delete failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
