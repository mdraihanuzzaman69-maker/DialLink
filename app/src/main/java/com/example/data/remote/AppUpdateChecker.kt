package com.example.data.remote

import android.content.Context
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val minSupportedVersionCode: Int,
    val forceUpdate: Boolean,
    val message: String,
    val downloadUrl: String
) {
    val isUpdateAvailable: Boolean
        get() = latestVersionCode > BuildConfig.VERSION_CODE

    val isMandatory: Boolean
        get() = isUpdateAvailable
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersionName: String, val currentVersionCode: Int) : UpdateCheckResult()
    data class Error(val reason: String) : UpdateCheckResult()
}

/**
 * Checks the repository's lightweight version.json metadata over HTTPS (no silent APK execution).
 * When an update is detected, the app notifies the user and opens the official GitHub Release URL
 * in the system browser.
 */
object AppUpdateChecker {
    private const val REPO_SLUG = "mdraihanuzzaman69-maker/DialLink"
    private const val DEFAULT_RELEASE_URL = "https://github.com/$REPO_SLUG/releases/latest"
    private const val PREFS_NAME = "diallink_update_prefs"
    private const val KEY_NOTIFIED_VERSION = "last_notified_version_code"

    private val CANDIDATE_URLS = listOf(
        "https://raw.githubusercontent.com/$REPO_SLUG/main/version.json",
        "https://raw.githubusercontent.com/$REPO_SLUG/master/version.json"
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cacheBuster = System.currentTimeMillis()
        var lastError = "Unable to check for updates"

        for (baseUrl in CANDIDATE_URLS) {
            val url = "$baseUrl?t=$cacheBuster"
            val result = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("Cache-Control", "no-cache")
                    .header("Accept", "application/json")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        lastError = "HTTP ${response.code}"
                        return@use null
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return@use null
                    parseUpdateInfo(body)
                }
            }.onFailure { err ->
                lastError = err.localizedMessage ?: lastError
            }.getOrNull()

            if (result != null) {
                return@withContext if (result.isUpdateAvailable) {
                    UpdateCheckResult.UpdateAvailable(result)
                } else {
                    UpdateCheckResult.UpToDate(
                        currentVersionName = BuildConfig.VERSION_NAME,
                        currentVersionCode = BuildConfig.VERSION_CODE
                    )
                }
            }
        }

        UpdateCheckResult.Error(lastError)
    }

    private fun parseUpdateInfo(json: String): AppUpdateInfo? {
        return runCatching {
            val obj = JSONObject(json)
            val latestCode = obj.optInt("latestVersionCode", BuildConfig.VERSION_CODE)
            val latestName = obj.optString("latestVersionName", BuildConfig.VERSION_NAME)
                .ifBlank { latestCode.toString() }
            val minSupported = obj.optInt("minSupportedVersionCode", 1)
            val force = obj.optBoolean("forceUpdate", false)
            val message = obj.optString(
                "message",
                "A new version of Dial Sip is available with bug fixes and improvements."
            ).ifBlank {
                "A new version of Dial Sip is available with bug fixes and improvements."
            }
            val rawUrl = obj.optString("downloadUrl", DEFAULT_RELEASE_URL).trim()
            val safeUrl = if (rawUrl.startsWith("https://", ignoreCase = true)) {
                rawUrl
            } else {
                DEFAULT_RELEASE_URL
            }
            AppUpdateInfo(
                latestVersionCode = latestCode,
                latestVersionName = latestName,
                minSupportedVersionCode = minSupported,
                forceUpdate = force,
                message = message,
                downloadUrl = safeUrl
            )
        }.getOrNull()
    }

    fun shouldNotifyForVersion(context: Context, versionCode: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_NOTIFIED_VERSION, 0) < versionCode
    }

    fun markVersionNotified(context: Context, versionCode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_NOTIFIED_VERSION, versionCode).apply()
    }

    /**
     * Returns a one-time confirmation message right after the user installs a newer version.
     */
    fun consumeJustUpdatedMessage(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = prefs.getInt("last_seen_version_code", -1)
        val current = BuildConfig.VERSION_CODE
        prefs.edit().putInt("last_seen_version_code", current).apply()
        return if (previous in 1 until current) {
            "Updated to Dial Sip v${BuildConfig.VERSION_NAME} (Build $current)"
        } else {
            null
        }
    }
}
