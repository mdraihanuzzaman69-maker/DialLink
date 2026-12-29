package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SipAccountEntity
import com.example.data.local.derivePortalUrlFromDomain
import com.example.data.local.normalizePortalUrl
import com.example.data.local.parseSipUriInput
import com.example.ui.theme.EmeraldBadgeText
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldPrimary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditSipAccountSheet(
    existingAccount: SipAccountEntity?,
    defaultCurrency: String,
    defaultCodec: String,
    onDismiss: () -> Unit,
    onSave: (
        existingId: Long,
        label: String,
        username: String,
        domain: String,
        port: Int,
        password: String,
        transport: String,
        codec: String,
        balance: Double,
        ratePerMinute: Double,
        currencySymbol: String,
        setActive: Boolean,
        portalUrl: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var label by remember(existingAccount) { mutableStateOf(existingAccount?.label.orEmpty()) }
    var username by remember(existingAccount) { mutableStateOf(existingAccount?.username.orEmpty()) }
    var domain by remember(existingAccount) { mutableStateOf(existingAccount?.domain.orEmpty()) }
    var portText by remember(existingAccount) { mutableStateOf((existingAccount?.port ?: 5060).toString()) }
    var password by remember(existingAccount) { mutableStateOf(existingAccount?.password.orEmpty()) }
    var passwordVisible by remember { mutableStateOf(false) }
    var transport by remember(existingAccount) { mutableStateOf(existingAccount?.transport ?: "AUTO") }
    var codec by remember(existingAccount) { mutableStateOf(existingAccount?.preferredCodec ?: "AUTO") }
    var balanceText by remember(existingAccount) {
        mutableStateOf(
            if (existingAccount != null && existingAccount.balance > 0.0) existingAccount.balance.toString() else ""
        )
    }
    var rateText by remember(existingAccount) {
        mutableStateOf(
            if (existingAccount != null && existingAccount.ratePerMinute > 0.0) existingAccount.ratePerMinute.toString() else ""
        )
    }
    var portalUrl by remember(existingAccount) { mutableStateOf(existingAccount?.portalUrl.orEmpty()) }
    var currencySymbol by remember(existingAccount) {
        mutableStateOf(existingAccount?.currencySymbol?.takeIf { it.isNotBlank() } ?: defaultCurrency)
    }
    var setActive by remember(existingAccount) { mutableStateOf(existingAccount?.isActive ?: true) }

    val autoDetectedPortal = remember(domain, label) { derivePortalUrlFromDomain(domain, label) }
    val canSave = username.isNotBlank() && domain.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (existingAccount == null) "Add SIP Account" else "Edit SIP Account",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Works with any VoIP SIP provider worldwide. Paste a SIP URI (user@server:port) or pick a quick preset — transport, codec, balance & call rate auto-detect.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Quick Setup presets (universal + verified regional providers)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val activePreset = when {
                    domain.trim() == "103.170.231.10" || label.equals("AmarIP", ignoreCase = true) -> "AMARIP"
                    label.equals("ICC Talk", ignoreCase = true) || portalUrl.contains("icctalk.com", ignoreCase = true) || portalUrl.contains("icc.com.bd", ignoreCase = true) -> "ICCTALK"
                    else -> "ANY"
                }
                listOf(
                    Triple("ANY", "Any SIP", "quick_setup_any"),
                    Triple("AMARIP", "AmarIP", "quick_setup_amarip"),
                    Triple("ICCTALK", "ICC Talk", "quick_setup_icctalk")
                ).forEach { (key, title, tag) ->
                    val selected = activePreset == key
                    Surface(
                        onClick = {
                            transport = "AUTO"
                            codec = "AUTO"
                            portText = "5060"
                            when (key) {
                                "AMARIP" -> {
                                    label = "AmarIP"
                                    domain = "103.170.231.10"
                                    portalUrl = "https://amarip.net"
                                    currencySymbol = "৳"
                                }
                                "ICCTALK" -> {
                                    label = "ICC Talk"
                                    if (domain.trim() == "103.170.231.10") domain = ""
                                    portalUrl = "https://icctalk.com/ICC/"
                                    currencySymbol = "৳"
                                }
                                else -> {
                                    if (label.equals("AmarIP", ignoreCase = true) || label.equals("ICC Talk", ignoreCase = true)) {
                                        label = ""
                                    }
                                    if (domain.trim() == "103.170.231.10") domain = ""
                                    portalUrl = ""
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) EmeraldContainerLight else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag(tag)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) EmeraldBadgeText else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Account Name (optional)") },
                placeholder = { Text("e.g. AmarIP, ICC Talk, Office PBX") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sip_label_input")
            )

            OutlinedTextField(
                value = username,
                onValueChange = { raw ->
                    if (raw.contains("@") || raw.startsWith("sip:", ignoreCase = true) || raw.startsWith("sips:", ignoreCase = true)) {
                        val parsed = parseSipUriInput(raw)
                        if (parsed != null && !parsed.username.isNullOrBlank()) {
                            username = parsed.username
                            domain = parsed.domain
                            parsed.port?.let { portText = it.toString() }
                            return@OutlinedTextField
                        }
                    }
                    username = raw
                },
                label = { Text("SIP Username / Extension *") },
                placeholder = { Text("1001 or sip:1001@server.com") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sip_username_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = domain,
                    onValueChange = { raw ->
                        if (raw.contains("@") || raw.startsWith("sip:", ignoreCase = true) || raw.startsWith("sips:", ignoreCase = true)) {
                            val parsed = parseSipUriInput(raw)
                            if (parsed != null) {
                                parsed.username?.let { if (username.isBlank()) username = it }
                                domain = parsed.domain
                                parsed.port?.let { portText = it.toString() }
                                return@OutlinedTextField
                            }
                        }
                        domain = raw
                    },
                    label = { Text("Domain / Server IP *") },
                    placeholder = { Text("sip.example.com") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sip_domain_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.45f)
                )
            }

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("SIP Password") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = "Toggle password visibility"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sip_password_input")
            )

            // Transport & Codec chips with Auto mode
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Transport",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("AUTO" to "Auto", "UDP" to "UDP", "TCP" to "TCP").forEach { (value, label) ->
                            val selected = transport.equals(value, ignoreCase = true)
                            Surface(
                                onClick = { transport = value },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("transport_chip_${value.lowercase()}")
                            ) {
                                Text(
                                    text = label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Codec",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("AUTO" to "Auto", "PCMU" to "PCMU", "PCMA" to "PCMA").forEach { (value, label) ->
                            val selected = codec.equals(value, ignoreCase = true)
                            Surface(
                                onClick = { codec = value },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("codec_chip_${value.lowercase()}")
                            ) {
                                Text(
                                    text = label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
            Text(
                text = "Auto mode selects the working UDP/TCP transport and server-accepted codec automatically so your account stays Online.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Balance ($currencySymbol)") },
                    placeholder = { Text("Auto") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Rate / min") },
                    placeholder = { Text("Auto") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = portalUrl,
                onValueChange = { portalUrl = it },
                label = { Text("Portal / Billing URL (optional)") },
                placeholder = { Text(autoDetectedPortal.ifBlank { "Auto-detected from SIP domain" }) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sip_portal_url_input")
            )
            Text(
                text = if (portalUrl.isNotBlank() || autoDetectedPortal.isNotBlank()) {
                    "Auto-sync source: ${normalizePortalUrl(portalUrl).ifBlank { autoDetectedPortal }}"
                } else {
                    "Leave Balance, Rate & Portal blank to auto-detect from any VoIP provider portal."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Use as active calling account", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = setActive,
                    onCheckedChange = { setActive = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    onSave(
                        existingAccount?.id ?: 0L,
                        label,
                        username,
                        domain,
                        portText.toIntOrNull() ?: 5060,
                        password,
                        transport,
                        codec,
                        balanceText.toDoubleOrNull() ?: 0.0,
                        rateText.toDoubleOrNull() ?: 0.0,
                        currencySymbol,
                        setActive,
                        normalizePortalUrl(portalUrl)
                    )
                },
                enabled = canSave,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_sip_account_button")
            ) {
                Text(stringResource(R.string.action_save), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
