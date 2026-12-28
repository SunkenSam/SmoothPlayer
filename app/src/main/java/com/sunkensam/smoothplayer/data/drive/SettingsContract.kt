package com.sunkensam.smoothplayer.data.drive

import kotlinx.coroutines.flow.StateFlow

object SecureKeys {
    const val TMDB_TOKEN = "tmdb_token"
    const val CLIENT_ID = "clientId"
    const val SEALED_CLIENT = "sealedClient"
    const val REFRESH_SESSION = "refreshSession"
    const val ACCESS_TOKEN = "accessToken"
}

interface SecureStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
    fun has(key: String): Boolean = !get(key).isNullOrBlank()
    fun clearAll()
}

sealed interface DriveAuthState {
    data object SignedOut : DriveAuthState
    data object SigningIn : DriveAuthState
    data object AwaitingConnectionCode : DriveAuthState
    data class SignedIn(val email: String?, val expiresAtMs: Long) : DriveAuthState
    data object RefreshFailed : DriveAuthState // transient/network: retry
    data object Expired : DriveAuthState       // refreshSession rejected: sign in again
    data class Error(val message: String) : DriveAuthState
}

data class DriveSettings(
    val selectedFolders: List<SelectedFolder> = emptyList(),
    val downloadsWifiOnly: Boolean = true,
    val maxParallelDownloads: Int = 2,
    val hasTmdbToken: Boolean = false, // write-only: token value never exposed to UI
    val hasClientId: Boolean = false,
    val hasSealedClient: Boolean = false,
)

interface DriveSettingsStore {
    val settings: StateFlow<DriveSettings>
    val authState: StateFlow<DriveAuthState>
    fun setSelectedFolders(folders: List<SelectedFolder>)
    fun setDownloadsWifiOnly(v: Boolean)
    fun setMaxParallelDownloads(count: Int)
    fun setTmdbToken(token: String?)       // write-only
    fun setClientId(id: String?)
    fun setSealedClient(sealed: String?)
}
