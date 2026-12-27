package com.example.sip

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import com.example.data.local.SipAccountEntity
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class FcmPushConfig(
    val isFirebaseConfigured: Boolean = false,
    val pushEnabled: Boolean = true,
    val rfc8599Enabled: Boolean = false,
    val fcmToken: String = "",
    val proxyUrl: String = "",
    val proxySecret: String = "",
    val senderProjectId: String = "",
    val lastSyncStatus: String = "Not configured",
    val lastSyncAtMs: Long = 0L
)

/**
 * Manages Firebase Cloud Messaging (FCM) tokens, optional RFC 8599 SIP REGISTER Contact push
 * parameters, and authenticated token registration with a user-hosted SIP-to-FCM Push Proxy.
 *
 * Safe when app/google-services.json has not yet been added: Firebase calls are strictly guarded
 * so the app runs cleanly without crashing.
 */
object SipPushManager {
    private const val PREFS_NAME = "diallink_fcm_push"
    private const val KEY_FCM_TOKEN = "fcm_token"
    private const val KEY_PROXY_URL = "push_proxy_url"
    private const val KEY_PROXY_SECRET = "push_proxy_secret"
    private const val KEY_PUSH_ENABLED = "push_enabled"
    private const val KEY_RFC8599_ENABLED = "rfc8599_enabled"
    private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
    private const val KEY_LAST_SYNC_AT = "last_sync_at_ms"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val _config = MutableStateFlow(FcmPushConfig())
    val config: StateFlow<FcmPushConfig> = _config.asStateFlow()

    @Volatile
    private var loaded = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isFirebaseConfigured(context: Context): Boolean {
        val appCtx = context.applicationContext
        return runCatching {
            val resId = appCtx.resources.getIdentifier("google_app_id", "string", appCtx.packageName)
            if (resId == 0) return@runCatching false
            val appId = appCtx.getString(resId)
            if (appId.isBlank()) return@runCatching false
            FirebaseApp.getApps(appCtx).isNotEmpty() || FirebaseApp.initializeApp(appCtx) != null
        }.getOrDefault(false)
    }

    private fun resolveProjectId(context: Context): String {
        return runCatching {
            val appCtx = context.applicationContext
            val apps = FirebaseApp.getApps(appCtx)
            val app = apps.firstOrNull() ?: FirebaseApp.initializeApp(appCtx)
            app?.options?.projectId.orEmpty().ifBlank { app?.options?.gcmSenderId.orEmpty() }
        }.getOrDefault("")
    }

    fun ensureLoaded(context: Context): FcmPushConfig {
        val appCtx = context.applicationContext
        val p = prefs(appCtx)
        val firebaseReady = isFirebaseConfigured(appCtx)
        val projectId = if (firebaseReady) resolveProjectId(appCtx) else ""
        val defaultStatus = when {
            !firebaseReady -> "Needs app/google-services.json"
            p.getString(KEY_FCM_TOKEN, "").isNullOrBlank() -> "Waiting for FCM token…"
            p.getString(KEY_PROXY_URL, "").isNullOrBlank() -> "Token ready • Set Push Proxy URL"
            else -> p.getString(KEY_LAST_SYNC_STATUS, "Ready").orEmpty()
        }
        val state = FcmPushConfig(
            isFirebaseConfigured = firebaseReady,
            pushEnabled = p.getBoolean(KEY_PUSH_ENABLED, true),
            rfc8599Enabled = p.getBoolean(KEY_RFC8599_ENABLED, false),
            fcmToken = p.getString(KEY_FCM_TOKEN, "").orEmpty(),
            proxyUrl = p.getString(KEY_PROXY_URL, "").orEmpty(),
            proxySecret = p.getString(KEY_PROXY_SECRET, "").orEmpty(),
            senderProjectId = projectId,
            lastSyncStatus = p.getString(KEY_LAST_SYNC_STATUS, defaultStatus).orEmpty().ifBlank { defaultStatus },
            lastSyncAtMs = p.getLong(KEY_LAST_SYNC_AT, 0L)
        )
        _config.value = state
        loaded = true
        return state
    }

    fun refreshToken(context: Context, onToken: ((String) -> Unit)? = null) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        if (!isFirebaseConfigured(appCtx)) {
            updateSyncStatus(appCtx, "Needs app/google-services.json")
            return
        }
        runCatching {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token ->
                    if (!token.isNullOrBlank()) {
                        onNewToken(appCtx, token)
                        onToken?.invoke(token)
                    }
                }
                .addOnFailureListener { e ->
                    updateSyncStatus(appCtx, "FCM token error: ${e.localizedMessage ?: "failed"}")
                }
        }.onFailure { e ->
            updateSyncStatus(appCtx, "FCM unavailable: ${e.localizedMessage ?: "error"}")
        }
    }

    fun onNewToken(context: Context, token: String) {
        val appCtx = context.applicationContext
        val clean = token.trim()
        if (clean.isEmpty()) return
        val p = prefs(appCtx)
        val proxyUrl = p.getString(KEY_PROXY_URL, "").orEmpty()
        val nextStatus = if (proxyUrl.isBlank()) "Token ready • Set Push Proxy URL" else "Token updated • Syncing…"
        p.edit()
            .putString(KEY_FCM_TOKEN, clean)
            .putString(KEY_LAST_SYNC_STATUS, nextStatus)
            .apply()
        ensureLoaded(appCtx)
    }

    fun saveSettings(
        context: Context,
        pushEnabled: Boolean,
        rfc8599Enabled: Boolean,
        proxyUrl: String,
        proxySecret: String
    ) {
        val appCtx = context.applicationContext
        val normalizedUrl = proxyUrl.trim().trimEnd('/')
        prefs(appCtx).edit()
            .putBoolean(KEY_PUSH_ENABLED, pushEnabled)
            .putBoolean(KEY_RFC8599_ENABLED, rfc8599Enabled)
            .putString(KEY_PROXY_URL, normalizedUrl)
            .putString(KEY_PROXY_SECRET, proxySecret.trim())
            .apply()
        ensureLoaded(appCtx)
    }

    private fun updateSyncStatus(context: Context, status: String, timestampMs: Long? = null) {
        val edit = prefs(context.applicationContext).edit()
            .putString(KEY_LAST_SYNC_STATUS, status)
        if (timestampMs != null) {
            edit.putLong(KEY_LAST_SYNC_AT, timestampMs)
        }
        edit.apply()
        _config.value = _config.value.copy(
            lastSyncStatus = status,
            lastSyncAtMs = timestampMs ?: _config.value.lastSyncAtMs
        )
    }

    /**
     * Builds RFC 8599 push notification Contact header parameters for SIP REGISTER requests.
     * Disabled unless explicitly enabled so stock SIP servers (e.g. amarip.net directly) never
     * receive unexpected Contact parameters.
     */
    fun buildRfc8599ContactParams(context: Context): String {
        val cfg = if (loaded) _config.value else ensureLoaded(context)
        if (!cfg.pushEnabled || !cfg.rfc8599Enabled || cfg.fcmToken.isBlank()) return ""
        val encodedToken = runCatching { URLEncoder.encode(cfg.fcmToken, "UTF-8") }.getOrDefault(cfg.fcmToken)
        val pnParam = cfg.senderProjectId.trim().ifBlank { "default" }
        return ";pn-provider=fcm;pn-param=$pnParam;pn-prid=$encodedToken"
    }

    /**
     * POSTs the device's FCM token + active SIP identity to the user-configured push proxy server
     * (`/register-push`). Returns (success, message).
     */
    suspend fun syncTokenWithProxy(
        context: Context,
        account: SipAccountEntity?
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val cfg = ensureLoaded(appCtx)
        if (!cfg.pushEnabled) {
            updateSyncStatus(appCtx, "Push disabled")
            return@withContext false to "Push disabled"
        }
        if (!cfg.isFirebaseConfigured) {
            updateSyncStatus(appCtx, "Needs app/google-services.json")
            return@withContext false to "Add app/google-services.json from Firebase Console first"
        }
        if (cfg.fcmToken.isBlank()) {
            updateSyncStatus(appCtx, "Waiting for FCM token…")
            return@withContext false to "FCM token not ready yet"
        }
        val baseUrl = cfg.proxyUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            updateSyncStatus(appCtx, "Token ready • Set Push Proxy URL")
            return@withContext false to "Enter your Push Proxy URL"
        }
        if (!baseUrl.startsWith("https://", ignoreCase = true) && !baseUrl.startsWith("http://", ignoreCase = true)) {
            updateSyncStatus(appCtx, "Invalid URL (use https://)")
            return@withContext false to "Push Proxy URL must start with https://"
        }
        if (account == null || account.username.isBlank() || account.domain.isBlank()) {
            updateSyncStatus(appCtx, "No active SIP account")
            return@withContext false to "Configure an active SIP account first"
        }

        val endpoint = "$baseUrl/register-push"
        val payload = JSONObject().apply {
            put("sipUser", account.username.trim())
            put("sipDomain", account.domain.trim().lowercase())
            put("sipPort", account.port)
            put("fcmToken", cfg.fcmToken)
            put("platform", "android")
            put("appId", BuildConfig.APPLICATION_ID)
            put("appVersion", BuildConfig.VERSION_NAME)
        }.toString()

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toRequestBody(jsonMediaType))
            .header("Accept", "application/json")
        if (cfg.proxySecret.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${cfg.proxySecret}")
        }

        runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val now = System.currentTimeMillis()
                if (resp.isSuccessful) {
                    val msg = "Synced with push proxy (${resp.code})"
                    updateSyncStatus(appCtx, msg, timestampMs = now)
                    true to msg
                } else {
                    val msg = "Proxy rejected token (HTTP ${resp.code})"
                    updateSyncStatus(appCtx, msg, timestampMs = now)
                    false to msg
                }
            }
        }.getOrElse { e ->
            val msg = "Proxy sync failed: ${e.localizedMessage ?: "network error"}"
            updateSyncStatus(appCtx, msg)
            false to msg
        }
    }
}
