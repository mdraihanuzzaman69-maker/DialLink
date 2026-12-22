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
    data class NeedsWebEngine(val reason: String) : BalanceSyncResult()
    data class Failure(val reason: String) : BalanceSyncResult()
}

/**
 * Fast HTTPS balance fetcher for any SIP provider web portal (supports standard PHP/HTML forms,
 * Laravel CSRF tokens, and common MagnusBilling/VoIP panel endpoints).
 * When the portal uses JavaScript/SPA rendering or session cookies that OkHttp cannot execute,
 * returns [BalanceSyncResult.NeedsWebEngine] so Dial Sip seamlessly finishes syncing via Chromium WebView.
 */
class AmarIpBalanceFetcher {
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
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchBalance(
        username: String,
        password: String,
        portalUrl: String
    ): BalanceSyncResult =
        withContext(Dispatchers.IO) {
            val baseUrl = com.example.data.local.normalizePortalUrl(portalUrl)
            if (baseUrl.isBlank()) {
                return@withContext BalanceSyncResult.Failure("No provider website URL set")
            }
            val host = com.example.data.local.extractPortalHost(baseUrl).ifBlank { "provider" }
            val origin = runCatching {
                val uri = URI(baseUrl)
                val portPart = if (uri.port != -1) ":${uri.port}" else ""
                "${uri.scheme}://${uri.host}$portPart"
            }.getOrDefault(baseUrl)

            if (username.isBlank() || password.isBlank()) {
                return@withContext BalanceSyncResult.Failure("SIP username & password required")
            }

            runCatching {
                val client = createClient()
                val userAgent = "Mozilla/5.0 (Linux; Android 14; DialSip) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

                val loginCandidates = listOf(
                    baseUrl,
                    "$origin/login",
                    "$origin/index.php",
                    "$origin/user/login"
                ).distinct()

                var loginPageHtml = ""
                var pageUrl = baseUrl
                for (url in loginCandidates) {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", userAgent)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .get()
                        .build()
                    val result = runCatching {
                        client.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                resp.request.url.toString() to resp.body?.string().orEmpty()
                            } else null
                        }
                    }.getOrNull()
                    if (result != null && result.second.isNotBlank()) {
                        pageUrl = result.first
                        loginPageHtml = result.second
                        if (loginPageHtml.contains("password", ignoreCase = true)) break
                    }
                }

                if (loginPageHtml.isBlank()) {
                    return@withContext BalanceSyncResult.NeedsWebEngine("Connecting via $host browser engine…")
                }

                val csrfMeta = Regex("<meta[^>]+name=[\"']csrf-token[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                    .find(loginPageHtml)?.groupValues?.get(1)

                val formInfo = parseLoginForm(loginPageHtml, pageUrl)
                val formBuilder = FormBody.Builder()
                formInfo.hiddenFields.forEach { (k, v) -> formBuilder.add(k, v) }
                formBuilder.add(formInfo.userField, username.trim())
                formBuilder.add(formInfo.passField, password)

                val postUrl = formInfo.actionUrl.takeIf { it.startsWith("http") } ?: pageUrl
                val postBuilder = Request.Builder()
                    .url(postUrl)
                    .header("User-Agent", userAgent)
                    .header("Referer", pageUrl)
                    .header("Origin", origin)
                if (!csrfMeta.isNullOrBlank()) {
                    postBuilder.header("X-CSRF-TOKEN", csrfMeta)
                }

                var dashboardHtml = ""
                var finalUrl = postUrl
                client.newCall(postBuilder.post(formBuilder.build()).build()).execute().use { resp ->
                    finalUrl = resp.request.url.toString()
                    dashboardHtml = resp.body?.string().orEmpty()
                }

                if (!looksLikeLoginPage(dashboardHtml)) {
                    extractBalance(dashboardHtml)?.let { (amount, raw) ->
                        return@withContext BalanceSyncResult.Success(amount, raw)
                    }
                }

                val candidatePaths = listOf(
                    "/dashboard",
                    "/home",
                    "/user/dashboard",
                    "/account",
                    "/balance",
                    "/api/balance",
                    "/api/user",
                    "/mbilling/index.php/user/credit",
                    "/index.php"
                )
                for (path in candidatePaths) {
                    val req = Request.Builder()
                        .url("$origin$path")
                        .header("User-Agent", userAgent)
                        .header("Referer", finalUrl)
                        .get()
                        .build()
                    val body = runCatching {
                        client.newCall(req).execute().use { r ->
                            if (r.isSuccessful) r.body?.string().orEmpty() else ""
                        }
                    }.getOrDefault("")
                    if (body.isNotBlank() && !looksLikeLoginPage(body)) {
                        extractBalance(body)?.let { (amount, raw) ->
                            return@withContext BalanceSyncResult.Success(amount, raw)
                        }
                    }
                }

                val lower = dashboardHtml.lowercase()
                when {
                    lower.contains("captcha") || lower.contains("recaptcha") || lower.contains("cf-turnstile") ->
                        BalanceSyncResult.NeedsWebEngine("Verification required on $host")
                    lower.contains("invalid") || lower.contains("incorrect") || lower.contains("wrong password") ->
                        BalanceSyncResult.Failure("$host login failed — check SIP ID & password")
                    else ->
                        BalanceSyncResult.NeedsWebEngine("Loading $host balance…")
                }
            }.getOrElse {
                BalanceSyncResult.NeedsWebEngine("Retrying $host in background…")
            }
        }

    companion object {
        fun looksLikeLoginPage(text: String): Boolean {
            if (text.isBlank()) return true
            val lower = text.lowercase()
            val hasPasswordInput = lower.contains("type=\"password\"") || lower.contains("type='password'")
            val hasLogout = lower.contains("logout") || lower.contains("log out") || lower.contains("sign out")
            return hasPasswordInput && !hasLogout
        }

        fun extractBalanceFromPlainText(text: String): Pair<Double, String>? {
            if (text.isBlank()) return null
            val clean = text.replace("&nbsp;", " ").replace(Regex("\\s+"), " ")
            val patterns = listOf(
                Regex("(?:balance|credit|available|wallet|remaining|current\\s*balance|total\\s*balance)\\s*[:\\-]?\\s*(?:৳|bdt\\.?|tk\\.?|\\$|€|£|₹|usd|eur|inr)?\\s*(\\d+(?:,\\d{3})*(?:\\.\\d{1,4})?)", RegexOption.IGNORE_CASE),
                Regex("(?:৳|bdt\\.?|tk\\.?|\\$|€|£|₹)\\s*(\\d+(?:,\\d{3})*(?:\\.\\d{1,4})?)", RegexOption.IGNORE_CASE),
                Regex("(\\d+(?:,\\d{3})*(?:\\.\\d{1,4})?)\\s*(?:৳|bdt|tk\\.?|usd|eur|inr)", RegexOption.IGNORE_CASE)
            )
            for (pattern in patterns) {
                val match = pattern.find(clean) ?: continue
                val num = match.groupValues[1].replace(",", "").toDoubleOrNull()
                if (num != null && num >= 0.0 && num < 1_000_000.0) {
                    return num to match.value.trim()
                }
            }
            return null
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
            it.value.contains("password", ignoreCase = true)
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
                "text", "email", "tel", "number", "" -> {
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
        return runCatching { URI(base).resolve(action).toString() }.getOrDefault(base)
    }

    private fun extractBalance(html: String): Pair<Double, String>? {
        if (html.isBlank()) return null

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

        val plain = html
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
        return extractBalanceFromPlainText(plain)
    }
}
