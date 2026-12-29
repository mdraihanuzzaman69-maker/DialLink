package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import com.example.ui.components.CdrRecord
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

sealed class BalanceSyncResult {
    data class Success(
        val balance: Double,
        val rawText: String,
        val detectedRate: Double? = null,
        val detectedCurrency: String? = null
    ) : BalanceSyncResult()
    data class NeedsWebEngine(val reason: String) : BalanceSyncResult()
    data class Failure(val reason: String) : BalanceSyncResult()
}

/**
 * Fast HTTPS balance fetcher for any SIP provider web portal (supports standard PHP/HTML forms,
 * Laravel CSRF tokens, and common MagnusBilling/VoIP panel endpoints).
 * When the portal uses JavaScript/SPA rendering or session cookies that OkHttp cannot execute,
 * returns [BalanceSyncResult.NeedsWebEngine] so NxtSip seamlessly finishes syncing via Chromium WebView.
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
                return@withContext BalanceSyncResult.Failure("Add your SIP domain & password to auto-sync")
            }
            val host = com.example.data.local.extractPortalHost(baseUrl).ifBlank { "provider" }
            val origin = runCatching {
                val uri = URI(baseUrl)
                val portPart = if (uri.port != -1) ":${uri.port}" else ""
                "${uri.scheme}://${uri.host}$portPart"
            }.getOrDefault(baseUrl)
            val rootHost = host.replace(Regex("^(sip|voip|pbx|proxy|voice)\\."), "")
            val rootOrigin = if (rootHost != host && rootHost.contains('.')) "https://$rootHost" else null

            if (username.isBlank() || password.isBlank()) {
                return@withContext BalanceSyncResult.Failure("SIP username & password required")
            }

            runCatching {
                val client = createClient()
                val userAgent = "Mozilla/5.0 (Linux; Android 14; NxtSip) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

                val loginCandidates = buildList {
                    add(baseUrl)
                    if (baseUrl != origin) {
                        add("$baseUrl/")
                        add("$baseUrl/login")
                        add("$baseUrl/index.php")
                    }
                    add("$origin/login")
                    add("$origin/index.php")
                    add("$origin/user/login")
                    if (rootOrigin != null) {
                        add(rootOrigin)
                        add("$rootOrigin/login")
                        add("$rootOrigin/index.php")
                    }
                }.distinct()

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
                        val rate = extractRate(dashboardHtml)
                        val currency = detectCurrencySymbol(raw) ?: detectCurrencySymbol(dashboardHtml)
                        return@withContext BalanceSyncResult.Success(amount, raw, rate, currency)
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
                            val rate = extractRate(body)
                            val currency = detectCurrencySymbol(raw) ?: detectCurrencySymbol(body)
                            return@withContext BalanceSyncResult.Success(amount, raw, rate, currency)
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

        fun detectCurrencySymbol(text: String): String? {
            if (text.isBlank()) return null
            // Prefer explicit JSON currency fields when present
            Regex(
                "\"(?:currency|currency_code|currency_symbol)\"\\s*:\\s*\"([^\"]{1,10})\"",
                RegexOption.IGNORE_CASE
            ).find(text)?.groupValues?.getOrNull(1)?.let { rawCode ->
                mapCurrencyToken(rawCode)?.let { return it }
            }
            val clean = text.replace("&nbsp;", " ")
            // Strong currency symbols directly attached to amounts
            val checks = listOf(
                Regex("৳\\s*\\d|\\d\\s*৳") to "৳",
                Regex("\\b(?:bdt|taka)\\b|\\btk\\.?\\s*\\d|\\d\\s*tk\\b", RegexOption.IGNORE_CASE) to "৳",
                Regex("\\$\\s*\\d|\\d\\s*\\$") to "$",
                Regex("\\busd\\b", RegexOption.IGNORE_CASE) to "$",
                Regex("€\\s*\\d|\\d\\s*€") to "€",
                Regex("\\beur\\b", RegexOption.IGNORE_CASE) to "€",
                Regex("£\\s*\\d|\\d\\s*£") to "£",
                Regex("\\bgbp\\b", RegexOption.IGNORE_CASE) to "£",
                Regex("₹\\s*\\d|\\d\\s*₹") to "₹",
                Regex("\\binr\\b", RegexOption.IGNORE_CASE) to "₹"
            )
            for ((regex, symbol) in checks) {
                if (regex.containsMatchIn(clean)) return symbol
            }
            // Fallback single-token match for short snippets like "$12.50" or "€"
            return mapCurrencyToken(clean.trim())
        }

        private fun mapCurrencyToken(raw: String): String? {
            val t = raw.trim().lowercase()
            return when {
                t == "৳" || t == "bdt" || t == "tk" || t == "tk." || t == "taka" -> "৳"
                t == "$" || t == "usd" -> "$"
                t == "€" || t == "eur" -> "€"
                t == "£" || t == "gbp" -> "£"
                t == "₹" || t == "inr" -> "₹"
                t == "aed" -> "AED "
                t == "sar" -> "SAR "
                else -> null
            }
        }

        fun extractRateFromPlainText(text: String): Double? {
            if (text.isBlank()) return null
            val clean = text.replace("&nbsp;", " ").replace(Regex("\\s+"), " ")

            // Match explicit poisha/paisa/p per minute (e.g. "35 poisha/min", "45p/min", "40 paisa per minute")
            val poishaRegex = Regex(
                "(?:^|[\\s:\\-,;(])(\\d+(?:\\.\\d{1,2})?)\\s*(?:poisha|paisa|poysha|p)\\s*(?:/|per)\\s*(?:min|minute|m)\\b",
                RegexOption.IGNORE_CASE
            )
            poishaRegex.find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { p ->
                val rate = if (p >= 1.0) p / 100.0 else p
                if (rate in 0.001..50.0) return roundRate(rate)
            }

            // Match pulse notation like "pulse: 60/60 @ 0.35" or "1/1 @ 0.015"
            val pulseRegex = Regex(
                "\\b\\d{1,2}/\\d{1,2}\\s*@\\s*(?:৳|bdt\\.?|tk\\.?|\\$|€|£|₹|usd|eur|gbp|inr)?\\s*(\\d+(?:\\.\\d{1,4})?)",
                RegexOption.IGNORE_CASE
            )
            pulseRegex.find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { rate ->
                if (rate in 0.001..50.0) return roundRate(rate)
            }

            // Match labeled rate/tariff per minute (e.g. "Call Rate: ৳0.35/min", "Rate: 0.015 USD/min")
            val labeledRegex = Regex(
                "(?:call\\s*rate|current\\s*rate|tariff|pulse\\s*rate|price\\s*/?\\s*min|per\\s*min(?:ute)?\\s*rate|rate)\\s*[:\\-]?\\s*(?:৳|bdt\\.?|tk\\.?|\\$|€|£|₹|usd|eur|gbp|inr)?\\s*(\\d+(?:\\.\\d{1,4})?)\\s*(?:poisha|paisa|poysha|৳|bdt|tk\\.?|usd|eur|gbp|inr|p)?\\s*(?:(?:/|per)\\s*(?:min|minute|m))?",
                RegexOption.IGNORE_CASE
            )
            labeledRegex.findAll(clean).forEach { m ->
                val full = m.value.lowercase()
                val rawNum = m.groupValues[1].toDoubleOrNull() ?: return@forEach
                val isPoisha = full.contains("poisha") || full.contains("paisa") || full.contains("poysha") ||
                    Regex("\\d\\s*p\\s*(?:/|per)\\s*m").containsMatchIn(full)
                val rate = if (isPoisha && rawNum >= 1.0) rawNum / 100.0 else rawNum
                if (rate in 0.001..50.0) return roundRate(rate)
            }

            // Match currency-tagged per-minute expression (e.g. "৳0.35/min", "$0.015/min", "0.40 Tk per minute")
            val unitRegex = Regex(
                "(?:৳|bdt\\.?|tk\\.?|\\$|€|£|₹|usd|eur|gbp|inr)\\s*(\\d+(?:\\.\\d{1,4})?)\\s*(?:/|per)\\s*(?:min|minute|m)\\b",
                RegexOption.IGNORE_CASE
            )
            unitRegex.find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { rate ->
                if (rate in 0.001..50.0) return roundRate(rate)
            }
            val unitPostRegex = Regex(
                "(\\d+(?:\\.\\d{1,4})?)\\s*(?:৳|bdt|tk\\.?|usd|eur|gbp|inr)\\s*(?:/|per)\\s*(?:min|minute|m)\\b",
                RegexOption.IGNORE_CASE
            )
            unitPostRegex.find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { rate ->
                if (rate in 0.001..50.0) return roundRate(rate)
            }
            return null
        }

        fun deriveRateFromCdr(cdrRows: List<CdrRecord>): Double? {
            if (cdrRows.isEmpty()) return null
            val preferredRates = mutableListOf<Double>()
            val fallbackRates = mutableListOf<Double>()
            for (row in cdrRows) {
                val secs = parseDurationSeconds(row.duration)
                val cost = parseNumericCost(row.cost)
                if (secs <= 0 || cost <= 0.0) continue
                val perMin = cost / (secs / 60.0)
                if (perMin in 0.001..50.0) {
                    if (secs >= 10) preferredRates.add(perMin) else fallbackRates.add(perMin)
                }
            }
            val sample = if (preferredRates.isNotEmpty()) preferredRates else fallbackRates
            if (sample.isEmpty()) return null
            sample.sort()
            val mid = sample.size / 2
            val median = if (sample.size % 2 == 1) sample[mid] else (sample[mid - 1] + sample[mid]) / 2.0
            return roundRate(median)
        }

        private fun parseDurationSeconds(raw: String): Int {
            val s = raw.trim().lowercase()
            if (s.isEmpty() || s == "—" || s == "-") return 0
            // HH:MM:SS or MM:SS
            if (s.contains(':')) {
                val parts = s.split(':').mapNotNull { it.trim().toIntOrNull() }
                return when (parts.size) {
                    3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                    2 -> parts[0] * 60 + parts[1]
                    else -> 0
                }
            }
            // e.g. "2m 15s" or "45s"
            val minMatch = Regex("(\\d+)\\s*m").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val secMatch = Regex("(\\d+)\\s*s").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (minMatch > 0 || secMatch > 0) return minMatch * 60 + secMatch
            return s.filter { it.isDigit() }.toIntOrNull() ?: 0
        }

        private fun parseNumericCost(raw: String): Double {
            val match = Regex("(\\d+(?:,\\d{3})*(?:\\.\\d{1,6})?)").find(raw) ?: return 0.0
            return match.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0
        }

        private fun roundRate(value: Double): Double {
            return (value * 10000.0).roundToLong() / 10000.0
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

    private fun extractRate(html: String): Double? {
        if (html.isBlank()) return null
        val jsonRate = Regex(
            "\"(?:call_rate|rate_per_min(?:ute)?|price_per_min(?:ute)?|buy_rate|sell_rate|tariff|rate)\"\\s*:\\s*\"?(\\d+(?:\\.\\d{1,4})?)\"?",
            RegexOption.IGNORE_CASE
        ).find(html)
        jsonRate?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { v ->
            if (v in 0.001..50.0) return roundRate(v)
        }
        val plain = html
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
        return extractRateFromPlainText(plain)
    }
}
