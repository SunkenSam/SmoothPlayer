package com.sunkensam.smoothplayer

import android.Manifest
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
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sunkensam.smoothplayer.data.HistoryEntry
import com.sunkensam.smoothplayer.data.MediaItem
import com.sunkensam.smoothplayer.ui.home.HomeScreen
import com.sunkensam.smoothplayer.ui.home.HomeViewModel
import com.sunkensam.smoothplayer.ui.theme.SmoothPlayerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()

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
                HomeScreen(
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
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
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
            state.searchExpanded -> viewModel.toggleSearchExpanded(false)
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
