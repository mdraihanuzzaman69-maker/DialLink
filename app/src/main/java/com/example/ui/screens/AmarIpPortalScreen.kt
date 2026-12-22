package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.CallTransportType
import com.example.data.local.SipAccountEntity
import com.example.ui.components.ContactAvatar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.formatCurrency
import com.example.ui.components.formatDateGroupLabel
import com.example.ui.components.formatShortDuration
import com.example.ui.components.formatTimeOnly
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily
import org.json.JSONObject

private const val AMARIP_PORTAL_URL = "https://amarip.net"

private fun isAmarIpHost(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return scheme == "https" && (host == "amarip.net" || host.endsWith(".amarip.net"))
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AmarIpPortalScreen(
    accounts: List<SipAccountEntity>,
    callLogs: List<CallLogEntity>,
    currencySymbol: String,
    onUpdateAccountBalance: (Long, Double) -> Unit,
    onAddSipAccount: () -> Unit,
    onCallClick: (String, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Portal & Balance, 1 = SIP Call History
    var isLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showSyncDialog by remember { mutableStateOf(false) }

    val amarIpAccount = remember(accounts) {
        accounts.firstOrNull { it.domain.contains("amarip", ignoreCase = true) }
            ?: accounts.firstOrNull { it.isActive }
            ?: accounts.firstOrNull()
    }

    val sipLogs = remember(callLogs) {
        callLogs.filter { it.callTypeEnum == CallTransportType.SIP }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Section Toggle Bar: Balance Portal vs Call History (CDR)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = { selectedSection = 0 },
                shape = RoundedCornerShape(16.dp),
                color = if (selectedSection == 0) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("amarip_tab_portal")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        tint = if (selectedSection == 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Balance Portal",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selectedSection == 0) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            Surface(
                onClick = { selectedSection = 1 },
                shape = RoundedCornerShape(16.dp),
                color = if (selectedSection == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("amarip_tab_history")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = if (selectedSection == 1) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Call History (${sipLogs.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selectedSection == 1) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }

        if (selectedSection == 0) {
            // Live amarip.net Account Toolbar
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Public,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = amarIpAccount?.sipUri ?: "amarip.net",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (amarIpAccount != null) {
                                "Saved: ${formatCurrency(amarIpAccount.balance, amarIpAccount.currencySymbol)}"
                            } else {
                                "Log in with your SIP ID & password"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    if (amarIpAccount != null) {
                        Surface(
                            onClick = {
                                val view = webViewRef ?: return@Surface
                                if (isAmarIpHost(view.url)) {
                                    val safeUser = JSONObject.quote(amarIpAccount.username)
                                    val safePass = JSONObject.quote(amarIpAccount.password)
                                    val js = """
                                        (function() {
                                          var u = document.querySelector('input[type="text"], input[type="email"], input[name*="user" i], input[name*="login" i], input[name*="sip" i]');
                                          var p = document.querySelector('input[type="password"]');
                                          if (u) { u.value = $safeUser; u.dispatchEvent(new Event('input', {bubbles:true})); }
                                          if (p) { p.value = $safePass; p.dispatchEvent(new Event('input', {bubbles:true})); }
                                        })();
                                    """.trimIndent()
                                    view.evaluateJavascript(js, null)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Filled.Key, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                Text("Fill", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            }
                        }

                        Surface(
                            onClick = { showSyncDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldPrimary.copy(alpha = 0.14f),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Filled.Sync, null, tint = EmeraldPrimary, modifier = Modifier.size(14.dp))
                                Text("Set ৳", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = EmeraldPrimary)
                            }
                        }
                    }

                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Reload amarip.net",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AMARIP_PORTAL_URL)))
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open amarip.net in browser",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    color = EmeraldPrimary
                )
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(20.dp)),
                color = MaterialTheme.colorScheme.surface
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    isLoading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()
                                    if (isAmarIpHost(targetUrl)) {
                                        return false
                                    }
                                    if (!targetUrl.isNullOrBlank()) {
                                        runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                        }
                                    }
                                    return true
                                }
                            }
                            webViewRef = this
                            loadUrl(AMARIP_PORTAL_URL)
                        }
                    }
                )
            }
        } else {
            // Dedicated SIP Call History (CDR) View
            val totalTalkSeconds = remember(sipLogs) { sipLogs.sumOf { it.durationSeconds } }
            val totalCost = remember(sipLogs) { sipLogs.sumOf { it.cost } }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "cdr_summary") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SIP Call History (CDR)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                TextButton(onClick = { selectedSection = 0 }) {
                                    Text("Open amarip.net", fontSize = 12.sp)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                CdrMiniStat("Calls", sipLogs.size.toString(), MaterialTheme.colorScheme.primary)
                                CdrMiniStat("Duration", formatShortDuration(totalTalkSeconds), EmeraldPrimary)
                                CdrMiniStat("Est. Cost", formatCurrency(totalCost, currencySymbol), MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }

                if (sipLogs.isEmpty()) {
                    item(key = "cdr_empty") {
                        EmptyStateCard(
                            icon = Icons.Filled.History,
                            title = "No SIP call history yet",
                            subtitle = "Your completed SIP calls will appear here, or switch to Balance Portal to check full CDR on amarip.net.",
                            primaryActionLabel = if (amarIpAccount == null) "+ Add SIP Account" else "Open Portal",
                            onPrimaryAction = {
                                if (amarIpAccount == null) onAddSipAccount() else selectedSection = 0
                            },
                            modifier = Modifier.padding(horizontal = 0.dp)
                        )
                    }
                } else {
                    items(sipLogs, key = { "cdr_${it.id}" }) { log ->
                        val isMissed = log.directionEnum == CallDirection.MISSED
                        val icon = when (log.directionEnum) {
                            CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
                            CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
                            CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
                        }
                        val tint = when (log.directionEnum) {
                            CallDirection.INCOMING -> EmeraldPrimary
                            CallDirection.OUTGOING -> MaterialTheme.colorScheme.primary
                            CallDirection.MISSED -> MissedRed
                        }

                        Surface(
                            onClick = { onCallClick(log.phoneNumber, log.displayName) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(name = log.displayName.ifBlank { log.phoneNumber }, size = 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.displayName.ifBlank { log.phoneNumber },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isMissed) MissedRed else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(icon, null, tint = tint, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "${formatDateGroupLabel(log.timestamp)} • ${formatTimeOnly(log.timestamp)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = formatShortDuration(log.durationSeconds),
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (log.cost > 0.0) {
                                        Text(
                                            text = formatCurrency(log.cost, log.currencySymbol),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.5.sp,
                                            color = EmeraldPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSyncDialog && amarIpAccount != null) {
        var balanceInput by remember(amarIpAccount) { mutableStateOf(String.format("%.2f", amarIpAccount.balance)) }
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("Update Balance from amarip.net") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the exact balance shown on your amarip.net dashboard to sync the top live badge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = balanceInput,
                        onValueChange = { balanceInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Balance (${amarIpAccount.currencySymbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        balanceInput.toDoubleOrNull()?.let { value ->
                            onUpdateAccountBalance(amarIpAccount.id, value)
                        }
                        showSyncDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                ) {
                    Text("Sync Balance")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSyncDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CdrMiniStat(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            fontFamily = PlusJakartaSansFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = color
        )
    }
}
