package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

sealed class BalanceSyncResult {
    data class Success(val balance: Double, val rawText: String) : BalanceSyncResult()
    data class Failure(val reason: String) : BalanceSyncResult()
}

/**
 * Connects directly to https://amarip.net over HTTPS using an in-memory cookie jar,
 * discovers the login form fields dynamically, authenticates with the user's saved
 * SIP username & password, and parses the real account balance displayed on the dashboard.
 */
class AmarIpBalanceFetcher {
    private val baseUrl = "https://amarip.net"

    private fun createClient(): OkHttpClient {
        val cookieJar = object : CookieJar {
            private val store = mutableMapOf<String, MutableList<Cookie>>()

            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val hostCookies = store.getOrPut(url.host) { mutableListOf() }
                cookies.forEach { newCookie ->
                    hostCookies.removeAll { it.name == newCookie.name }
                    hostCookies.add(newCookie)
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                return store[url.host]?.filter { it.matches(url) }.orEmpty()
            }
        }

        return OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchBalance(username: String, password: String): BalanceSyncResult =
        withContext(Dispatchers.IO) {
            if (username.isBlank() || password.isBlank()) {
                return@withContext BalanceSyncResult.Failure("SIP username & password required")
            }

            runCatching {
                val client = createClient()
                val userAgent = "Mozilla/5.0 (Linux; Android 14; DialLink) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

                // Step 1: Load login page & discover form action, hidden inputs, and field names
                val getReq = Request.Builder()
                    .url(baseUrl)
                    .header("User-Agent", userAgent)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .get()
                    .build()

                val loginPageHtml = client.newCall(getReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext BalanceSyncResult.Failure("amarip.net returned HTTP ${resp.code}")
                    }
                    resp.body?.string().orEmpty()
                }

                // Check if page itself already embeds a captcha requirement
                val formInfo = parseLoginForm(loginPageHtml, baseUrl)
                val formBuilder = FormBody.Builder()

                // Preserve any hidden fields (CSRF token, etc.)
                formInfo.hiddenFields.forEach { (k, v) ->
                    formBuilder.add(k, v)
                }
                formBuilder.add(formInfo.userField, username.trim())
                formBuilder.add(formInfo.passField, password)

                val postUrl = formInfo.actionUrl.takeIf { it.startsWith("https://") } ?: "$baseUrl/login"
                val postReq = Request.Builder()
                    .url(postUrl)
                    .header("User-Agent", userAgent)
                    .header("Referer", baseUrl)
                    .header("Origin", baseUrl)
                    .post(formBuilder.build())
                    .build()

                var dashboardHtml = ""
                var finalUrl = postUrl
                client.newCall(postReq).execute().use { resp ->
                    finalUrl = resp.request.url.toString()
                    dashboardHtml = resp.body?.string().orEmpty()
                }

                // Step 2: Try parsing balance directly from post-login response
                extractBalance(dashboardHtml)?.let { (amount, raw) ->
                    return@withContext BalanceSyncResult.Success(amount, raw)
                }

                // Step 3: Follow common VoIP gateway dashboard endpoints if login returned a shell page
                val candidatePaths = listOf("/dashboard", "/home", "/user/dashboard", "/account", "/balance", "/index.php")
                for (path in candidatePaths) {
                    val req = Request.Builder()
                        .url("$baseUrl$path")
                        .header("User-Agent", userAgent)
                        .header("Referer", finalUrl)
                        .get()
                        .build()
                    val body = runCatching {
                        client.newCall(req).execute().use { r ->
                            if (r.isSuccessful) r.body?.string().orEmpty() else ""
                        }
                    }.getOrDefault("")
                    if (body.isNotBlank()) {
                        extractBalance(body)?.let { (amount, raw) ->
                            return@withContext BalanceSyncResult.Success(amount, raw)
                        }
                    }
                }

                // Honest diagnostic message when amarip.net blocks automated login or requires captcha/JS
                val lower = dashboardHtml.lowercase()
                when {
                    lower.contains("captcha") || lower.contains("recaptcha") || lower.contains("cf-turnstile") ->
                        BalanceSyncResult.Failure("amarip.net requires verification — please update balance manually")
                    lower.contains("invalid") || lower.contains("incorrect") || lower.contains("wrong password") ->
                        BalanceSyncResult.Failure("amarip.net login failed — check SIP ID & password")
                    else ->
                        BalanceSyncResult.Failure("Could not read balance automatically from amarip.net")
                }
            }.getOrElse { e ->
                BalanceSyncResult.Failure(
                    e.localizedMessage?.take(80) ?: "Unable to connect to amarip.net"
                )
            }
        }

    private data class LoginFormInfo(
        val actionUrl: String,
        val userField: String,
        val passField: String,
        val hiddenFields: Map<String, String>
    )

    private fun parseLoginForm(html: String, baseUrl: String): LoginFormInfo {
        val formRegex = Regex("<form[^>]*>([\\s\\S]*?)</form>", RegexOption.IGNORE_CASE)
        val loginFormMatch = formRegex.findAll(html).firstOrNull {
            it.value.contains("type=\"password\"", ignoreCase = true) ||
                it.value.contains("type='password'", ignoreCase = true)
        }
        val formTag = loginFormMatch?.value.orEmpty()

        val actionAttr = Regex("action\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
            .find(formTag)?.groupValues?.get(1).orEmpty().trim()
        val actionUrl = resolveUrl(baseUrl, actionAttr)

        var userField = "username"
        var passField = "password"
        val hiddenFields = mutableMapOf<String, String>()

        val inputRegex = Regex("<input[^>]*>", RegexOption.IGNORE_CASE)
        val scope = loginFormMatch?.groupValues?.get(1) ?: html
        inputRegex.findAll(scope).forEach { m ->
            val tag = m.value
            val type = extractAttr(tag, "type")?.lowercase().orEmpty()
            val name = extractAttr(tag, "name")?.trim().orEmpty()
            val value = extractAttr(tag, "value").orEmpty()
            if (name.isEmpty()) return@forEach

            when (type) {
                "hidden" -> hiddenFields[name] = value
                "password" -> passField = name
                "text", "email", "tel", "" -> {
                    val lowerName = name.lowercase()
                    if (lowerName.contains("user") || lowerName.contains("login") ||
                        lowerName.contains("sip") || lowerName.contains("email") ||
                        lowerName.contains("phone") || lowerName.contains("account") ||
                        userField == "username"
                    ) {
                        userField = name
                    }
                }
            }
        }

        return LoginFormInfo(actionUrl, userField, passField, hiddenFields)
    }

    private fun extractAttr(tag: String, attr: String): String? {
        val regex = Regex("$attr\\s*=\\s*([\"'])(.*?)\\1", RegexOption.IGNORE_CASE)
        return regex.find(tag)?.groupValues?.get(2)
    }

    private fun resolveUrl(base: String, action: String): String {
        if (action.isBlank()) return base
        return runCatching {
            URI(base).resolve(action).toString()
        }.getOrDefault(base)
    }

    private fun extractBalance(html: String): Pair<Double, String>? {
        if (html.isBlank()) return null

        // JSON field match (e.g. "balance": 120.50 or "credit": "60.00")
        val jsonBalance = Regex(
            "\"(?:balance|credit|wallet|remaining_balance|available_balance|amount)\"\\s*:\\s*\"?(-?\\d+(?:\\.\\d{1,4})?)\"?",
            RegexOption.IGNORE_CASE
        ).find(html)
        if (jsonBalance != null) {
            val v = jsonBalance.groupValues[1].toDoubleOrNull()
            if (v != null && v >= 0.0 && v < 1_000_000.0) {
                return v to jsonBalance.value
            }
        }

        // Strip tags for clean label + amount scan
        val plain = html
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")

        val patterns = listOf(
            Regex("(?:balance|credit|available|wallet|remaining)\\s*[:\\-]?\\s*(?:৳|bdt|tk\\.?|\\$|€)?\\s*(\\d+(?:,\\d{3})*(?:\\.\\d{1,4})?)", RegexOption.IGNORE_CASE),
            Regex("(?:৳|bdt\\.?|tk\\.?)\\s*(\\d+(?:,\\d{3})*(?:\\.\\d{1,4})?)", RegexOption.IGNORE_CASE),
            Regex("(\\d+(?:,\\d{3})*(?:\\.\\d{1,4})?)\\s*(?:৳|bdt|tk\\.?)", RegexOption.IGNORE_CASE)
        )

        for (pattern in patterns) {
            val match = pattern.find(plain) ?: continue
            val cleanNum = match.groupValues[1].replace(",", "")
            val parsed = cleanNum.toDoubleOrNull()
            if (parsed != null && parsed >= 0.0 && parsed < 1_000_000.0) {
                return parsed to match.value.trim()
            }
        }

        return null
    }
}
