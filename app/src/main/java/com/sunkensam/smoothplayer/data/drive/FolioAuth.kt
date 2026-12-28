package com.sunkensam.smoothplayer.data.drive

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * Same folio-auth procedure as Folio / Router Files: user pastes the same
 * Client ID + sealed client from Folio Settings once. Auth site validates
 * o against ALLOWED_ORIGINS, so o is the Folio origin; return is our deep link.
 * Automatic return may fall through to a copyable connection code (paste fallback).
 */
class FolioAuth(context: Context, private val secure: SecureStore) {
    private val prefs = context.applicationContext.getSharedPreferences("smooth_drive_v1", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<DriveAuthState>(initialState())
    val state: StateFlow<DriveAuthState> = _state.asStateFlow()
    // Pending sign-in state is persisted so process death during the
    // browser round-trip doesn't force accepting stateless callbacks.
    private var pendingState: String?
        get() = prefs.getString("drive_pending_state", null)
        set(value) {
            if (value == null) prefs.edit().remove("drive_pending_state")
                .remove("drive_pending_at").apply()
            else prefs.edit().putString("drive_pending_state", value)
                .putLong("drive_pending_at", System.currentTimeMillis()).apply()
        }
    private val refreshMutex = Mutex()
    @Volatile private var generation = 0

    private fun initialState(): DriveAuthState =
        if (secure.has(SecureKeys.REFRESH_SESSION) || secure.has(SecureKeys.ACCESS_TOKEN))
            DriveAuthState.SignedIn(prefs.getString("drive_email", null), prefs.getLong("drive_expires_at", 0))
        else DriveAuthState.SignedOut

    fun buildSignInUrl(hint: String? = null): String? {
        val raw = secure.get(SecureKeys.CLIENT_ID) ?: return null
        // Sanitise pasted values: extract the bare client ID if a URL/prefix was pasted.
        val cid = Regex("[A-Za-z0-9._-]+\\.apps\\.googleusercontent\\.com").find(raw)?.value
            ?: raw.trim().removePrefix("https://").removePrefix("http://").trim('/').trim()
        if (!cid.endsWith(".apps.googleusercontent.com")) {
            _state.value = DriveAuthState.Error("Client ID looks wrong — paste only the ID ending .apps.googleusercontent.com, no https://")
            return null
        }
        if (cid != raw) secure.put(SecureKeys.CLIENT_ID, cid)
        val st = UUID.randomUUID().toString(); pendingState = st
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val sb = StringBuilder("$AUTH_SITE/?o=${enc(ALLOWED_ORIGIN)}&cid=${enc(cid)}&state=${enc(st)}&r=${enc(RETURN_URL)}")
        secure.get(SecureKeys.SEALED_CLIENT)?.let { sb.append("&sc=${enc(it)}") }
        (hint ?: prefs.getString("drive_email", null))?.let { sb.append("&hint=${enc(it)}") }
        _state.value = DriveAuthState.SigningIn
        return sb.toString()
    }

    /** If user pasted raw client secret (GOCSPX-...), seal it via folio-auth like Folio does. */
    suspend fun ensureSealed(): Boolean = withContext(Dispatchers.IO) {
        val stored = secure.get(SecureKeys.SEALED_CLIENT)?.trim().orEmpty()
        if (stored.isBlank() || !stored.startsWith("GOCSPX-")) return@withContext true
        val raw = secure.get(SecureKeys.CLIENT_ID).orEmpty()
        val cid = Regex("[A-Za-z0-9._-]+\\.apps\\.googleusercontent\\.com").find(raw)?.value ?: raw.trim()
        try {
            val conn = (URL("$AUTH_SITE/api/seal-client").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 15000; readTimeout = 20000
                setRequestProperty("Content-Type", "application/json") }
            conn.outputStream.use { it.write(JSONObject().put("clientId", cid).put("clientSecret", stored).toString().toByteArray()) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            val sealedClient = JSONObject(body).optString("sealedClient")
            if (code in 200..299 && sealedClient.isNotBlank()) {
                secure.put(SecureKeys.SEALED_CLIENT, sealedClient); true
            } else {
                _state.value = DriveAuthState.Error("Could not seal client secret — check Client ID and secret match")
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.value = DriveAuthState.Error("Could not seal client secret — network error"); false
        }
    }

    fun markAwaitingConnectionCode() { _state.value = DriveAuthState.AwaitingConnectionCode }

    /** Handle smoothplayer://auth callback URI. Returns true if payload accepted. */
    suspend fun handleCallback(uri: Uri): Boolean {
        val payload = uri.getQueryParameter("folio_drive")
            ?: uri.fragment?.let { frag -> Uri.parse("x://x?$frag").getQueryParameter("folio_drive") }
            ?: return false.also { markAwaitingConnectionCode() }
        return applyPayload(payload, requireState = true)
    }

    /** Connection-code fallback: base64 JSON payload pasted from auth site. */
    suspend fun applyConnectionCode(code: String): Boolean {
        val json = try { String(Base64.decode(code.trim(), Base64.DEFAULT), Charsets.UTF_8) }
            catch (_: Exception) { code.trim() }
        // Paste-code is user-initiated, so it stays the no-state fallback.
        return applyPayload(json, requireState = false)
    }

    private suspend fun applyPayload(raw: String, requireState: Boolean): Boolean {
        val obj = try { JSONObject(raw) } catch (_: Exception) {
            _state.value = DriveAuthState.Error("Invalid connection code"); return false }
        val st = obj.optString("state")
        val pending = pendingState
        val pendingFresh = System.currentTimeMillis() -
            prefs.getLong("drive_pending_at", 0L) < 10 * 60 * 1000L
        if (requireState) {
            // Deep-link callbacks must prove they answer a sign-in we
            // started: any app/webpage can fire smoothplayer://auth, and
            // accepting a stateless payload would silently sign Rahul
            // into an attacker's Drive.
            if (pending.isNullOrBlank() || !pendingFresh || st != pending) {
                _state.value = DriveAuthState.Error(
                    "Sign-in link expired — start sign-in again, or paste the connection code",
                )
                return false
            }
        } else if (!pending.isNullOrBlank() && st.isNotBlank() && st != pending) {
            _state.value = DriveAuthState.Error("Sign-in state mismatch"); return false
        }
        val token = obj.optString("accessToken")
        if (token.isBlank()) { _state.value = DriveAuthState.Error("No access token in payload"); return false }
        generation++
        secure.put(SecureKeys.ACCESS_TOKEN, token)
        // Never keep a previous account's refresh session/email.
        secure.put(
            SecureKeys.REFRESH_SESSION,
            obj.optString("refreshSession").takeIf { it.isNotBlank() },
        )
        prefs.edit().remove("drive_email").apply()
        val issued = obj.optLong("issuedAt", System.currentTimeMillis())
        val expires = issued + obj.optLong("expiresIn", 3600) * 1000
        prefs.edit().putLong("drive_expires_at", expires).apply()
        pendingState = null
        val email = fetchEmail(token)
        if (email != null) prefs.edit().putString("drive_email", email).apply()
        _state.value = DriveAuthState.SignedIn(email ?: prefs.getString("drive_email", null), expires)
        return true
    }

    fun signOut() {
        generation++
        pendingState = null
        secure.put(SecureKeys.ACCESS_TOKEN, null); secure.put(SecureKeys.REFRESH_SESSION, null)
        prefs.edit().remove("drive_email").remove("drive_expires_at").apply()
        _state.value = DriveAuthState.SignedOut
    }

    /** Valid access token, refreshing proactively when <5 min left. */
    suspend fun accessToken(forceRefresh: Boolean = false): String? {
        val expires = prefs.getLong("drive_expires_at", 0)
        val cached = secure.get(SecureKeys.ACCESS_TOKEN)
        if (!forceRefresh && !cached.isNullOrBlank() && expires > System.currentTimeMillis() + 300_000) return cached
        return refresh(force = forceRefresh) ?: cached?.takeIf { expires > System.currentTimeMillis() }
    }

    @Volatile private var lastRefreshOkMs = 0L

    suspend fun refresh(force: Boolean = false): String? = refreshMutex.withLock {
        // Recheck inside the lock: concurrent callers (downloads, player
        // 401 retry, scan) must not each POST the same refreshSession —
        // with rotation, losers would 401 and mark the session Expired
        // even though the winner just saved a valid one.
        val expires = prefs.getLong("drive_expires_at", 0)
        val cached = secure.get(SecureKeys.ACCESS_TOKEN)
        // Non-forced: reuse a still-valid token. Forced (401): reuse only
        // if another caller just refreshed, so we don't re-POST rotation.
        if (!cached.isNullOrBlank() &&
            ((!force && expires > System.currentTimeMillis() + 300_000) ||
                (force && System.currentTimeMillis() - lastRefreshOkMs < 10_000L))
        ) {
            return@withLock cached
        }
        val gen = generation
        withContext(Dispatchers.IO) {
            val session = secure.get(SecureKeys.REFRESH_SESSION) ?: run {
                _state.value = DriveAuthState.Expired; return@withContext null
            }
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$AUTH_SITE/api/refresh").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; doOutput = true; connectTimeout = 15000; readTimeout = 20000
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use {
                    it.write(JSONObject().put("refreshSession", session).toString().toByteArray())
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (gen != generation) return@withContext null // signed out/in meanwhile
                if (code !in 200..299) {
                    _state.value = if (code == 401 || code == 403) {
                        DriveAuthState.Expired
                    } else DriveAuthState.RefreshFailed
                    return@withContext null
                }
                val obj = JSONObject(body); val token = obj.optString("accessToken")
                if (token.isBlank()) {
                    _state.value = DriveAuthState.RefreshFailed; return@withContext null
                }
                secure.put(SecureKeys.ACCESS_TOKEN, token)
                obj.optString("refreshSession").takeIf { it.isNotBlank() }
                    ?.let { secure.put(SecureKeys.REFRESH_SESSION, it) } // rotation saved
                val newExpires = obj.optLong("issuedAt", System.currentTimeMillis()) +
                    obj.optLong("expiresIn", 3600) * 1000
                prefs.edit().putLong("drive_expires_at", newExpires).apply()
                _state.value = DriveAuthState.SignedIn(prefs.getString("drive_email", null), newExpires)
                lastRefreshOkMs = System.currentTimeMillis()
                token
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (gen == generation) _state.value = DriveAuthState.RefreshFailed
                null
            } finally {
                try { conn?.disconnect() } catch (_: Throwable) {}
            }
        }
    }

    private suspend fun fetchEmail(token: String): String? = withContext(Dispatchers.IO) {
        try {
            val conn = (URL("https://www.googleapis.com/oauth2/v3/userinfo").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Bearer $token"); connectTimeout = 10000; readTimeout = 10000 }
            if (conn.responseCode in 200..299)
                JSONObject(conn.inputStream.bufferedReader().readText()).optString("email").takeIf { it.isNotBlank() }
            else null
        } catch (_: Exception) { null }
    }

    companion object {
        const val AUTH_SITE = "https://folio-auth.pages.dev"
        const val ALLOWED_ORIGIN = "https://folio-pwa.pages.dev"
        const val RETURN_URL = "smoothplayer://auth"
    }
}
