package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val minSupportedVersionCode: Int,
    val forceUpdate: Boolean,
    val message: String,
    val downloadUrl: String,
    val apkSizeBytes: Long = 0L
) {
    val isUpdateAvailable: Boolean
        get() = latestVersionCode > BuildConfig.VERSION_CODE

    val isMandatory: Boolean
        get() = isUpdateAvailable

    val isDirectApkUrl: Boolean
        get() = AppUpdateChecker.isDirectApkUrl(downloadUrl)

    val formattedSizeMb: String?
        get() = if (apkSizeBytes > 0L) {
            String.format(Locale.US, "%.2f MB", apkSizeBytes / 1_048_576.0)
        } else {
            null
        }
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersionName: String, val currentVersionCode: Int) : UpdateCheckResult()
    data class Error(val reason: String) : UpdateCheckResult()
}

/**
 * Checks the repository's lightweight version.json metadata over HTTPS (with GitHub Releases API
 * fallback) to guarantee real-time update notifications and direct Chrome APK downloads whenever
 * a new release goes live.
 */
object AppUpdateChecker {
    private const val PRIMARY_REPO_SLUG = "mdraihanuzzaman69-maker/DialLink"
    private const val LEGACY_REPO_SLUG = "mdraihanuzzaman69-maker/NxtSip"
    private val REPO_SLUGS = listOf(PRIMARY_REPO_SLUG, LEGACY_REPO_SLUG)
    const val DEFAULT_RELEASE_URL = "https://github.com/$PRIMARY_REPO_SLUG/releases/latest"
    const val CHROME_PACKAGE = "com.android.chrome"

    private const val PREFS_NAME = "diallink_update_prefs"
    private const val KEY_NOTIFIED_VERSION = "last_notified_version_code"
    private const val KEY_NOTIFIED_RELEASE_KEY = "last_notified_release_key"
    private const val RELEASE_API_MIN_INTERVAL_MS = 2 * 60_000L

    private val CANDIDATE_URLS = listOf(
        "https://raw.githubusercontent.com/$PRIMARY_REPO_SLUG/main/version.json",
        "https://raw.githubusercontent.com/$PRIMARY_REPO_SLUG/master/version.json",
        "https://raw.githubusercontent.com/$LEGACY_REPO_SLUG/main/version.json",
        "https://raw.githubusercontent.com/$LEGACY_REPO_SLUG/master/version.json"
    )

    private val VERSION_NAME_REGEX = Regex("""v?(\d+(?:\.\d+){1,3})""", RegexOption.IGNORE_CASE)

    @Volatile
    private var lastReleaseApiCheckMs: Long = 0L

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(forceReleaseApiCheck: Boolean = false): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cacheBuster = System.currentTimeMillis()
        var lastError = "Unable to check for updates"

        // Query all candidate version.json endpoints IN PARALLEL so a 404 on one repo slug
        // never blocks or times out reaching the active repository's version.json.
        val results = coroutineScope {
            CANDIDATE_URLS.map { baseUrl ->
                async {
                    val url = "$baseUrl?t=$cacheBuster"
                    runCatching {
                        val request = Request.Builder()
                            .url(url)
                            .header("Cache-Control", "no-cache, no-store, max-age=0")
                            .header("Pragma", "no-cache")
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
                }
            }.awaitAll()
        }

        val versionJsonResult = results
            .filterNotNull()
            .maxByOrNull { it.latestVersionCode }

        if (versionJsonResult != null && versionJsonResult.isUpdateAvailable) {
            val upgradedUrl = if (versionJsonResult.isDirectApkUrl) {
                versionJsonResult.downloadUrl
            } else {
                fetchDirectApkUrlFromReleaseApi(force = true) ?: versionJsonResult.downloadUrl
            }
            val resolvedSize = if (versionJsonResult.apkSizeBytes > 0L) {
                versionJsonResult.apkSizeBytes
            } else {
                fetchRemoteApkSizeBytes(upgradedUrl)
            }
            return@withContext UpdateCheckResult.UpdateAvailable(
                versionJsonResult.copy(
                    downloadUrl = upgradedUrl,
                    apkSizeBytes = resolvedSize
                )
            )
        }

        // Fallback: check GitHub Releases API (rate-limit friendly) in case a release was published
        // directly on GitHub before version.json updated or if raw CDN is momentarily cached.
        val releaseFallback = fetchUpdateFromReleaseApi(
            force = forceReleaseApiCheck || versionJsonResult == null
        )
        if (releaseFallback != null && releaseFallback.isUpdateAvailable) {
            return@withContext UpdateCheckResult.UpdateAvailable(releaseFallback)
        }

        if (versionJsonResult != null) {
            return@withContext UpdateCheckResult.UpToDate(
                currentVersionName = BuildConfig.VERSION_NAME,
                currentVersionCode = BuildConfig.VERSION_CODE
            )
        }

        UpdateCheckResult.Error(lastError)
    }

    private suspend fun fetchDirectApkUrlFromReleaseApi(force: Boolean): String? {
        val body = fetchLatestReleaseJson(force = force) ?: return null
        return resolveDirectApkUrlFromReleaseJson(body)
    }

    private suspend fun fetchUpdateFromReleaseApi(force: Boolean): AppUpdateInfo? {
        val body = fetchLatestReleaseJson(force = force) ?: return null
        return parseReleaseApiUpdateInfo(
            json = body,
            currentVersionCode = BuildConfig.VERSION_CODE,
            currentVersionName = BuildConfig.VERSION_NAME
        )
    }

    private suspend fun fetchLatestReleaseJson(force: Boolean): String? = coroutineScope {
        val now = System.currentTimeMillis()
        if (!force && (now - lastReleaseApiCheckMs) < RELEASE_API_MIN_INTERVAL_MS) {
            return@coroutineScope null
        }
        lastReleaseApiCheckMs = now
        val responses = REPO_SLUGS.map { slug ->
            async(Dispatchers.IO) {
                val apiUrl = "https://api.github.com/repos/$slug/releases/latest?t=$now"
                runCatching {
                    val request = Request.Builder()
                        .url(apiUrl)
                        .header("Accept", "application/vnd.github+json")
                        .header("Cache-Control", "no-cache, no-store, max-age=0")
                        .header("Pragma", "no-cache")
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        response.body?.string()?.takeIf { it.isNotBlank() }
                    }
                }.getOrNull()
            }
        }.awaitAll()
        responses.firstOrNull { it != null }
    }

    internal fun isDirectApkUrl(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val pathOnly = url.substringBefore('?').substringBefore('#')
        return pathOnly.endsWith(".apk", ignoreCase = true)
    }

    internal fun parseUpdateInfo(
        json: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): AppUpdateInfo? {
        return runCatching {
            val obj = JSONObject(json)
            val latestCode = obj.optInt("latestVersionCode", currentVersionCode)
            val latestName = obj.optString("latestVersionName", currentVersionName)
                .ifBlank { latestCode.toString() }
            val minSupported = obj.optInt("minSupportedVersionCode", 1)
            val force = obj.optBoolean("forceUpdate", false)
            val message = obj.optString(
                "message",
                "A new version of NxtSip is available with bug fixes and improvements."
            ).ifBlank {
                "A new version of NxtSip is available with bug fixes and improvements."
            }
            val rawUrl = obj.optString("downloadUrl", DEFAULT_RELEASE_URL).trim()
            val safeUrl = sanitizeDownloadUrl(rawUrl)
            val apkSizeBytes = obj.optLong("apkSizeBytes", 0L).coerceAtLeast(0L)
            AppUpdateInfo(
                latestVersionCode = latestCode,
                latestVersionName = latestName,
                minSupportedVersionCode = minSupported,
                forceUpdate = force,
                message = message,
                downloadUrl = safeUrl,
                apkSizeBytes = apkSizeBytes
            )
        }.getOrNull()
    }

    internal fun resolveDirectApkAssetFromReleaseJson(json: String): Pair<String, Long>? {
        return runCatching {
            val obj = JSONObject(json)
            val assets = obj.optJSONArray("assets") ?: return@runCatching null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val url = asset.optString("browser_download_url", "").trim()
                val name = asset.optString("name", "").trim()
                val sizeBytes = asset.optLong("size", 0L).coerceAtLeast(0L)
                if (url.startsWith("https://", ignoreCase = true) &&
                    (isDirectApkUrl(url) || name.endsWith(".apk", ignoreCase = true))
                ) {
                    return@runCatching url to sizeBytes
                }
            }
            null
        }.getOrNull()
    }

    internal fun resolveDirectApkUrlFromReleaseJson(json: String): String? {
        return resolveDirectApkAssetFromReleaseJson(json)?.first
    }

    private fun fetchRemoteApkSizeBytes(url: String): Long {
        if (!isDirectApkUrl(url)) return 0L
        return runCatching {
            val headClient = client.newBuilder()
                .connectTimeout(2500, TimeUnit.MILLISECONDS)
                .readTimeout(2500, TimeUnit.MILLISECONDS)
                .build()
            val request = Request.Builder()
                .url(url)
                .head()
                .build()
            headClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use 0L
                response.header("Content-Length")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            }
        }.getOrDefault(0L)
    }

    internal fun parseReleaseApiUpdateInfo(
        json: String,
        currentVersionCode: Int,
        currentVersionName: String
    ): AppUpdateInfo? {
        return runCatching {
            val obj = JSONObject(json)
            if (obj.optBoolean("draft", false)) return@runCatching null
            val (directApkUrl, apkSizeBytes) = resolveDirectApkAssetFromReleaseJson(json) ?: return@runCatching null
            val releaseName = obj.optString("name", "")
            val tagName = obj.optString("tag_name", "")
            val apkFilename = directApkUrl.substringAfterLast('/')
            val remoteVersionName = extractVersionName(apkFilename)
                ?: extractVersionName(releaseName)
                ?: extractVersionName(tagName)
                ?: return@runCatching null

            if (compareVersionNames(remoteVersionName, currentVersionName) <= 0) {
                return@runCatching null
            }

            val derivedCode = maxOf(
                currentVersionCode + 1,
                versionNameToCode(remoteVersionName)
            )
            val bodyMsg = obj.optString("body", "")
                .replace(Regex("[#*`]+"), "")
                .trim()
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString(" ")
                .ifBlank { "NxtSip v$remoteVersionName is ready! Tap Update Now to download directly via Chrome." }

            AppUpdateInfo(
                latestVersionCode = derivedCode,
                latestVersionName = remoteVersionName,
                minSupportedVersionCode = derivedCode,
                forceUpdate = true,
                message = bodyMsg,
                downloadUrl = sanitizeDownloadUrl(directApkUrl),
                apkSizeBytes = apkSizeBytes
            )
        }.getOrNull()
    }

    internal fun extractVersionName(text: String): String? {
        val match = VERSION_NAME_REGEX.find(text) ?: return null
        return match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    internal fun compareVersionNames(remote: String, current: String): Int {
        val remoteParts = remote.split('.').mapNotNull { it.trim().toIntOrNull() }
        val currentParts = current.split('.').mapNotNull { it.trim().toIntOrNull() }
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return 0
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    internal fun versionNameToCode(versionName: String): Int {
        val parts = versionName.split('.').mapNotNull { it.trim().toIntOrNull() }
        val major = parts.getOrElse(0) { 1 }
        val minor = parts.getOrElse(1) { 0 }.coerceIn(0, 9)
        val patch = parts.getOrElse(2) { 0 }.coerceIn(0, 99)
        return (major * 100) + (minor * 10) + patch
    }

    internal fun sanitizeDownloadUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            DEFAULT_RELEASE_URL
        }
    }

    fun buildDownloadIntent(context: Context, url: String): Intent {
        val safeUrl = sanitizeDownloadUrl(url)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val chromeAvailable = runCatching {
            context.packageManager.getApplicationInfo(CHROME_PACKAGE, 0).enabled
        }.getOrDefault(false)
        if (chromeAvailable) {
            intent.setPackage(CHROME_PACKAGE)
            if (intent.resolveActivity(context.packageManager) == null) {
                intent.`package` = null
            }
        }
        return intent
    }

    fun openUpdateDownloadInBrowser(context: Context, url: String) {
        val safeUrl = sanitizeDownloadUrl(url)
        val chromeFirst = buildDownloadIntent(context, safeUrl)
        val launched = runCatching {
            context.startActivity(chromeFirst)
        }.isSuccess
        if (!launched) {
            runCatching {
                val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
                context.startActivity(fallback)
            }
        }
    }

    internal fun releaseNotificationKey(info: AppUpdateInfo): String {
        return "${info.latestVersionCode}|${info.latestVersionName}|${info.downloadUrl}|${info.apkSizeBytes}"
    }

    fun shouldNotifyForUpdate(context: Context, info: AppUpdateInfo): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastCode = prefs.getInt(KEY_NOTIFIED_VERSION, 0)
        val lastKey = prefs.getString(KEY_NOTIFIED_RELEASE_KEY, null)
        return lastCode < info.latestVersionCode || lastKey != releaseNotificationKey(info)
    }

    fun markUpdateNotified(context: Context, info: AppUpdateInfo) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt(KEY_NOTIFIED_VERSION, info.latestVersionCode)
            .putString(KEY_NOTIFIED_RELEASE_KEY, releaseNotificationKey(info))
            .apply()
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
        val editor = prefs.edit().putInt("last_seen_version_code", current)
        if (previous in 1 until current) {
            // Reset notified state cleanly up to the installed version so the very next release always alerts.
            editor.putInt(KEY_NOTIFIED_VERSION, current)
            editor.remove(KEY_NOTIFIED_RELEASE_KEY)
        }
        editor.apply()
        return if (previous in 1 until current) {
            "Updated to NxtSip v${BuildConfig.VERSION_NAME}"
        } else {
            null
        }
    }
}
