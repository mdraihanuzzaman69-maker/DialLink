package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.remote.AmarIpBalanceFetcher
import com.example.ui.theme.EmeraldPrimary
import com.example.data.local.extractPortalHost
import com.example.data.local.normalizePortalUrl
import org.json.JSONArray
import org.json.JSONObject

private const val EXTRACT_CDR_JS_SNIPPET = """
function expandCdrTableLength() {
    try {
        var selects = document.querySelectorAll('select[name$="_length"], select.form-select, select[aria-label*="entries"]');
        for (var i = 0; i < selects.length; i++) {
            var sel = selects[i];
            if (sel.dataset.dialExpanded === '1') continue;
            var bestVal = null;
            var bestNum = -1;
            for (var j = 0; j < sel.options.length; j++) {
                var opt = sel.options[j];
                var v = (opt.value || '').trim();
                var t = (opt.text || '').trim().toLowerCase();
                if (v === '-1' || t === 'all') {
                    bestVal = opt.value;
                    bestNum = 999999;
                    break;
                }
                var n = parseInt(v, 10);
                if (!isNaN(n) && n > bestNum) {
                    bestNum = n;
                    bestVal = opt.value;
                }
            }
            if (bestVal !== null && sel.value !== bestVal) {
                sel.dataset.dialExpanded = '1';
                sel.value = bestVal;
                sel.dispatchEvent(new Event('change', { bubbles: true }));
                return true;
            }
        }
    } catch (e) {}
    return false;
}

function extractCdrRows() {
    expandCdrTableLength();
    var result = [];
    var tables = document.querySelectorAll('table');
    for (var ti = 0; ti < tables.length; ti++) {
        var table = tables[ti];
        var ths = Array.prototype.slice.call(table.querySelectorAll('thead th, tr:first-child th'));
        if (ths.length < 3) continue;
        var headers = ths.map(function(h) { return (h.innerText || '').trim().toLowerCase(); });
        var dateIdx = headers.findIndex(function(h) { return h.indexOf('date') !== -1 || h.indexOf('time') !== -1; });
        var callerIdx = headers.findIndex(function(h) { return h.indexOf('caller') !== -1 || h.indexOf('src') !== -1 || h === 'from'; });
        var calleeIdx = headers.findIndex(function(h) { return h.indexOf('callee') !== -1 || h.indexOf('dst') !== -1 || h.indexOf('dest') !== -1 || h === 'to'; });
        var durIdx = headers.findIndex(function(h) { return h.indexOf('duration') !== -1 || h.indexOf('dur') !== -1; });
        var costIdx = headers.findIndex(function(h) { return h.indexOf('cost') !== -1 || h.indexOf('charge') !== -1 || h.indexOf('price') !== -1 || h.indexOf('amount') !== -1 || h.indexOf('bill') !== -1; });
        var statusIdx = headers.findIndex(function(h) { return h.indexOf('status') !== -1 || h.indexOf('disposition') !== -1 || h.indexOf('state') !== -1; });
        if (callerIdx === -1 && calleeIdx === -1) continue;
        var bodyRows = table.querySelectorAll('tbody tr');
        var rows = bodyRows.length > 0 ? bodyRows : table.querySelectorAll('tr');
        for (var ri = 0; ri < rows.length && result.length < 5000; ri++) {
            var tds = rows[ri].querySelectorAll('td');
            if (tds.length < 3) continue;
            function cell(idx) { return (idx >= 0 && idx < tds.length) ? (tds[idx].innerText || '').replace(/\s+/g, ' ').trim() : ''; }
            var rec = {
                date: cell(dateIdx),
                caller: cell(callerIdx),
                callee: cell(calleeIdx),
                duration: cell(durIdx),
                cost: cell(costIdx),
                status: cell(statusIdx)
            };
            if (rec.caller || rec.callee) {
                result.push(rec);
            }
        }
        if (result.length > 0) break;
    }
    return result;
}
"""

private fun buildAutoLoginAndInspectJs(username: String, password: String): String {
    val safeUser = JSONObject.quote(username)
    val safePass = JSONObject.quote(password)
    return """
        (function() {
            try {
                $EXTRACT_CDR_JS_SNIPPET
                var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
                var lower = bodyText.toLowerCase();
                var passInput = document.querySelector('input[type="password"]');
                var hasLogout = lower.indexOf('logout') !== -1 || lower.indexOf('log out') !== -1 || lower.indexOf('sign out') !== -1;

                if (passInput && !hasLogout && !window.__dialLinkSubmitted) {
                    var inputs = Array.prototype.slice.call(document.querySelectorAll('input'));
                    var userInput = inputs.find(function(el) {
                        var t = (el.type || '').toLowerCase();
                        return (t === 'text' || t === 'email' || t === 'tel' || t === '') &&
                            el.offsetParent !== null &&
                            el !== passInput;
                    });
                    function setVal(el, val) {
                        var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                        if (setter && setter.set) { setter.set.call(el, val); } else { el.value = val; }
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                    if (userInput) setVal(userInput, $safeUser);
                    setVal(passInput, $safePass);

                    var hasCaptcha = !!document.querySelector('.g-recaptcha, .cf-turnstile, iframe[src*="captcha"], iframe[src*="recaptcha"]');
                    if (hasCaptcha) {
                        return JSON.stringify({ state: 'captcha', text: bodyText.slice(0, 600), cdr: [] });
                    }

                    window.__dialLinkSubmitted = true;
                    var btn = document.querySelector('button[type="submit"], input[type="submit"]') ||
                              Array.prototype.slice.call(document.querySelectorAll('button')).find(function(b) {
                                  var bt = (b.innerText || '').toLowerCase();
                                  return bt.indexOf('login') !== -1 || bt.indexOf('sign in') !== -1 || bt.indexOf('submit') !== -1;
                              });
                    if (btn) {
                        btn.click();
                    } else if (passInput.form) {
                        passInput.form.submit();
                    }
                    return JSON.stringify({ state: 'submitted', text: '', cdr: [] });
                }

                if (!passInput || hasLogout) {
                    return JSON.stringify({ state: 'ready', text: bodyText.slice(0, 4000), cdr: extractCdrRows() });
                }
                return JSON.stringify({ state: 'waiting', text: bodyText.slice(0, 600), cdr: [] });
            } catch (e) {
                return JSON.stringify({ state: 'error', text: String(e), cdr: [] });
            }
        })();
    """.trimIndent()
}

private fun parseCdrJsonArray(arr: JSONArray?): List<CdrRecord> {
    if (arr == null) return emptyList()
    val list = mutableListOf<CdrRecord>()
    for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val caller = obj.optString("caller").trim()
        val callee = obj.optString("callee").trim()
        if (caller.isEmpty() && callee.isEmpty()) continue
        list.add(
            CdrRecord(
                id = "remote_${i}_${obj.optString("date")}_${caller}_$callee",
                date = obj.optString("date").ifBlank { "—" },
                caller = caller.ifBlank { "—" },
                callee = callee.ifBlank { "—" },
                duration = obj.optString("duration").ifBlank { "00:00" },
                cost = obj.optString("cost").ifBlank { "—" },
                status = obj.optString("status").uppercase().ifBlank { "COMPLETED" },
                isRemote = true
            )
        )
    }
    return list
}

private fun decodeJsString(raw: String?): String {
    if (raw == null || raw == "null") return ""
    return runCatching {
        org.json.JSONTokener(raw).nextValue()?.toString().orEmpty()
    }.getOrDefault(raw)
}

/**
 * Tiny invisible Chromium WebView mounted while syncing balance and Recent CDR rows
 * from the active SIP provider's website after plain OkHttp couldn't execute the portal's JavaScript/AJAX flow.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HiddenAmarIpWebSync(
    portalUrl: String,
    username: String,
    password: String,
    onBalanceFound: (Double, String, List<CdrRecord>, Double?, String?) -> Unit,
    onNeedsManualVerify: (String) -> Unit
) {
    val cleanUrl = remember(portalUrl) { normalizePortalUrl(portalUrl) }
    val host = remember(cleanUrl) { extractPortalHost(cleanUrl).ifBlank { "provider" } }
    var finished by remember(cleanUrl, username, password) { mutableStateOf(false) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(cleanUrl, username, password) {
        if (cleanUrl.isBlank()) {
            finished = true
            onNeedsManualVerify("Add your SIP domain & password to sync")
        }
        val timeoutRunnable = Runnable {
            if (!finished) {
                finished = true
                onNeedsManualVerify("Could not auto-sync $host right now — tap Sync to retry")
            }
        }
        handler.postDelayed(timeoutRunnable, 18_000L)
        onDispose {
            handler.removeCallbacksAndMessages(null)
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    val fallbackRootUrl = remember(host) {
        val stripped = host.replace(Regex("^(sip|voip|pbx|proxy|voice)\\."), "")
        if (stripped != host && stripped.contains('.')) "https://$stripped" else ""
    }
    var triedRootFallback by remember(cleanUrl, username, password) { mutableStateOf(false) }

    if (cleanUrl.isBlank()) return

    AndroidView(
        modifier = Modifier
            .size(1.dp)
            .alpha(0f),
        factory = { ctx ->
            WebView(ctx).apply {
                webViewRef = this
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(this, true)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    cacheMode = WebSettings.LOAD_DEFAULT
                    userAgentString = settings.userAgentString
                }
                webChromeClient = WebChromeClient()

                fun inspectPage(view: WebView, attempt: Int) {
                    if (finished) return
                    val js = buildAutoLoginAndInspectJs(username, password)
                    view.evaluateJavascript(js) { raw ->
                        if (finished) return@evaluateJavascript
                        val decoded = decodeJsString(raw)
                        val obj = runCatching { JSONObject(decoded) }.getOrNull()
                        val state = obj?.optString("state").orEmpty()
                        val text = obj?.optString("text").orEmpty()
                        val cdrRows = parseCdrJsonArray(obj?.optJSONArray("cdr"))

                        when (state) {
                            "captcha" -> {
                                finished = true
                                onNeedsManualVerify("$host blocked auto-sync temporarily — tap Sync to retry")
                            }
                            "ready" -> {
                                val found = AmarIpBalanceFetcher.extractBalanceFromPlainText(text)
                                if (found != null) {
                                    // Give table an extra brief tick to hydrate if balance appeared before CDR rows
                                    if ((cdrRows.isEmpty() && attempt < 2) || (attempt == 0 && cdrRows.isNotEmpty())) {
                                        handler.postDelayed({ inspectPage(view, attempt + 1) }, 1100L)
                                    } else {
                                        finished = true
                                        cm.flush()
                                        val detectedRate = AmarIpBalanceFetcher.extractRateFromPlainText(text)
                                            ?: AmarIpBalanceFetcher.deriveRateFromCdr(cdrRows)
                                        val detectedCurrency = AmarIpBalanceFetcher.detectCurrencySymbol(found.second)
                                            ?: AmarIpBalanceFetcher.detectCurrencySymbol(text)
                                        onBalanceFound(found.first, found.second, cdrRows, detectedRate, detectedCurrency)
                                    }
                                } else if (attempt < 10) {
                                    handler.postDelayed({ inspectPage(view, attempt + 1) }, 1200L)
                                } else if (fallbackRootUrl.isNotBlank() && !triedRootFallback) {
                                    triedRootFallback = true
                                    view.loadUrl(fallbackRootUrl)
                                } else {
                                    finished = true
                                    onNeedsManualVerify("Auto-sync will retry later — tap Sync anytime")
                                }
                            }
                            "submitted", "waiting" -> {
                                if (attempt < 12) {
                                    handler.postDelayed({ inspectPage(view, attempt + 1) }, 1300L)
                                } else {
                                    finished = true
                                    onNeedsManualVerify("Could not reach $host — check internet & tap Sync")
                                }
                            }
                            else -> {
                                if (attempt < 6) {
                                    handler.postDelayed({ inspectPage(view, attempt + 1) }, 1200L)
                                } else if (fallbackRootUrl.isNotBlank() && !triedRootFallback) {
                                    triedRootFallback = true
                                    view.loadUrl(fallbackRootUrl)
                                } else {
                                    finished = true
                                    onNeedsManualVerify("Could not auto-sync $host — tap Sync to retry")
                                }
                            }
                        }
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (view != null && !finished) {
                            handler.postDelayed({ inspectPage(view, 0) }, 900L)
                        }
                    }
                }
                loadUrl(cleanUrl)
            }
        }
    )
}

/**
 * On-demand verification sheet shown only when the user taps "Verify" on the Profile card.
 * Cookies are persisted in CookieManager so future background balance & CDR syncs run automatically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AmarIpVerifySheet(
    portalUrl: String,
    username: String,
    password: String,
    onBalanceFound: (Double, String, List<CdrRecord>) -> Unit,
    onDismiss: () -> Unit
) {
    val cleanUrl = remember(portalUrl) { normalizePortalUrl(portalUrl) }
    val host = remember(cleanUrl) { extractPortalHost(cleanUrl).ifBlank { "provider" } }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var statusText by remember(host) { mutableStateOf("Sign in to $host once to sync balance & CDR") }
    var synced by remember { mutableStateOf(false) }

    fun scanBalanceAndCdr(view: WebView?) {
        if (view == null || synced) return
        val js = """
            (function(){
                $EXTRACT_CDR_JS_SNIPPET
                var text = (document.body && document.body.innerText) ? document.body.innerText.slice(0,4000) : '';
                return JSON.stringify({ text: text, cdr: extractCdrRows() });
            })();
        """.trimIndent()
        view.evaluateJavascript(js) { raw ->
            val obj = runCatching { JSONObject(decodeJsString(raw)) }.getOrNull() ?: return@evaluateJavascript
            val text = obj.optString("text")
            val cdrRows = parseCdrJsonArray(obj.optJSONArray("cdr"))
            val found = AmarIpBalanceFetcher.extractBalanceFromPlainText(text)
            val lower = text.lowercase()
            val loggedIn = lower.contains("logout") || lower.contains("log out") || lower.contains("dashboard") || !lower.contains("password")
            if (found != null && loggedIn) {
                synced = true
                CookieManager.getInstance().flush()
                statusText = "Balance synced: ${found.second}"
                onBalanceFound(found.first, found.second, cdrRows)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verify $host",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scanBalanceAndCdr(webViewRef) }) {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp), tint = EmeraldPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Read", color = EmeraldPrimary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }
            }

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = EmeraldPrimary
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(520.dp)
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                builtInZoomControls = true
                                displayZoomControls = false
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    view?.evaluateJavascript(
                                        """
                                        (function() {
                                            var pass = document.querySelector('input[type="password"]');
                                            if (pass && !pass.value) {
                                                var inputs = Array.prototype.slice.call(document.querySelectorAll('input'));
                                                var user = inputs.find(function(el) {
                                                    var t = (el.type || '').toLowerCase();
                                                    return (t === 'text' || t === 'email' || t === 'tel' || t === '') && el.offsetParent !== null && el !== pass;
                                                });
                                                if (user && !user.value) {
                                                    user.value = ${JSONObject.quote(username)};
                                                    user.dispatchEvent(new Event('input', { bubbles: true }));
                                                }
                                                pass.value = ${JSONObject.quote(password)};
                                                pass.dispatchEvent(new Event('input', { bubbles: true }));
                                            }
                                        })();
                                        """.trimIndent(),
                                        null
                                    )
                                    scanBalanceAndCdr(view)
                                }
                            }
                            loadUrl(cleanUrl)
                        }
                    }
                )
            }
        }
    }
}
