package com.example.data.remote

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class CallerInfoResult(
    val carrier: String,
    val countryName: String,
    val location: String,
    val lineType: String
) {
    fun toDisplayLabel(): String {
        val parts = listOfNotNull(
            carrier.takeIf { it.isNotBlank() },
            location.takeIf { it.isNotBlank() } ?: countryName.takeIf { it.isNotBlank() },
            lineType.replaceFirstChar { it.uppercase() }.takeIf { it.isNotBlank() }
        )
        return parts.joinToString(" • ")
    }
}

/**
 * Optional caller carrier/country/line-type lookup backed by Numverify (apilayer.net).
 * Reads [BuildConfig.NUMVERIFY_API_KEY] injected from `.env` / AI Studio Secrets.
 * Returns null gracefully when no valid API key is configured.
 */
object CallerInfoLookup {
    private val cache = ConcurrentHashMap<String, String>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean {
        val key = BuildConfig.NUMVERIFY_API_KEY.trim()
        return key.isNotEmpty() && !key.startsWith("YOUR_")
    }

    suspend fun lookupLabel(rawNumber: String): String? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val normalized = normalizeNumber(rawNumber) ?: return@withContext null
        cache[normalized]?.let { return@withContext it.takeIf(String::isNotBlank) }

        val key = BuildConfig.NUMVERIFY_API_KEY.trim()
        val encodedKey = URLEncoder.encode(key, "UTF-8")
        val encodedNum = URLEncoder.encode(normalized, "UTF-8")
        val url = "https://apilayer.net/api/validate?access_key=$encodedKey&number=$encodedNum&format=1"

        val label = runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                if (!json.optBoolean("valid", false)) return@use null
                val info = CallerInfoResult(
                    carrier = json.optString("carrier").trim(),
                    countryName = json.optString("country_name").trim(),
                    location = json.optString("location").trim(),
                    lineType = json.optString("line_type").trim()
                )
                info.toDisplayLabel().takeIf { it.isNotBlank() }
            }
        }.getOrNull()

        if (!label.isNullOrBlank()) {
            cache[normalized] = label
        }
        label
    }

    private fun normalizeNumber(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        if (digits.length < 7) return null
        return when {
            digits.startsWith("880") && digits.length >= 12 -> digits
            digits.startsWith("01") && digits.length == 11 -> "88$digits"
            else -> digits
        }
    }
}
