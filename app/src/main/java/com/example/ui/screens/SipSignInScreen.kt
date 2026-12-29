package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.derivePortalUrlFromDomain
import com.example.data.local.normalizePortalUrl
import com.example.data.local.parseSipUriInput
import com.example.ui.theme.EmeraldBadgeText
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.PlusJakartaSansFamily

/**
 * First-run full-screen SIP sign-in screen shown before entering the main app.
 * No runtime or special permissions are requested while this screen is active —
 * permissions and full auto-sync run immediately after the user signs in.
 */
@Composable
fun SipSignInScreen(
    defaultCurrency: String,
    onSignIn: (
        label: String,
        username: String,
        domain: String,
        port: Int,
        password: String,
        transport: String,
        codec: String,
        currencySymbol: String,
        portalUrl: String
    ) -> Unit
) {
    val focusManager = LocalFocusManager.current

    var label by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("5060") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var transport by remember { mutableStateOf("AUTO") }
    var codec by remember { mutableStateOf("AUTO") }
    var portalUrl by remember { mutableStateOf("") }
    var currencySymbol by remember { mutableStateOf(defaultCurrency) }
    var showMoreOptions by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val autoDetectedPortal = remember(domain, label) { derivePortalUrlFromDomain(domain, label) }
    val activePreset = when {
        domain.trim() == "103.170.231.10" || label.equals("AmarIP", ignoreCase = true) -> "AMARIP"
        label.equals("ICC Talk", ignoreCase = true) || portalUrl.contains("icc.com.bd", ignoreCase = true) -> "ICCTALK"
        else -> "ANY"
    }

    fun submit() {
        val parsedUser = if (username.contains("@") || username.startsWith("sip:", ignoreCase = true) || username.startsWith("sips:", ignoreCase = true)) {
            parseSipUriInput(username)
        } else null
        val parsedDomain = parseSipUriInput(domain)
        val cleanUser = (parsedUser?.username ?: parsedDomain?.username ?: username).trim()
        val cleanDomain = (parsedDomain?.domain ?: parsedUser?.domain ?: domain).trim()
        val cleanPort = (parsedDomain?.port ?: parsedUser?.port ?: portText.toIntOrNull() ?: 5060).coerceIn(1, 65535)

        if (cleanUser.isBlank() || cleanDomain.isBlank()) {
            errorMessage = "Enter your SIP username and server domain or IP"
            return
        }
        errorMessage = null
        isSubmitting = true
        onSignIn(
            label.trim(),
            cleanUser,
            cleanDomain,
            cleanPort,
            password,
            transport,
            codec,
            currencySymbol,
            normalizePortalUrl(portalUrl)
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sip_sign_in_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // App launcher emblem
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(24.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_background),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground),
                        contentDescription = stringResource(R.string.cd_brand_logo),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.sign_in_welcome),
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    letterSpacing = (-0.8).sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.sign_in_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(28.dp))

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(24.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Quick Setup preset chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple("ANY", "Any SIP", "signin_preset_any"),
                                Triple("AMARIP", "AmarIP", "signin_preset_amarip"),
                                Triple("ICCTALK", "ICC Talk", "signin_preset_icctalk")
                            ).forEach { (key, title, tag) ->
                                val selected = activePreset == key
                                Surface(
                                    onClick = {
                                        errorMessage = null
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
                                                portalUrl = "https://icc.com.bd"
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
                            value = username,
                            onValueChange = { raw ->
                                errorMessage = null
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
                            label = { Text("SIP Username / Extension") },
                            placeholder = { Text("1001 or sip:1001@server.com") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signin_username_input")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = domain,
                                onValueChange = { raw ->
                                    errorMessage = null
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
                                label = { Text("Domain / Server IP") },
                                placeholder = { Text("sip.example.com") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("signin_domain_input")
                            )
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(0.42f)
                            )
                        }

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("SIP Password") },
                            singleLine = true,
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                focusManager.clearFocus()
                                submit()
                            }),
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "Toggle password visibility"
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signin_password_input")
                        )

                        // Optional expandable advanced settings (kept collapsed for a clean Sign In view)
                        TextButton(
                            onClick = { showMoreOptions = !showMoreOptions },
                            modifier = Modifier
                                .align(Alignment.Start)
                                .testTag("signin_more_options_toggle")
                        ) {
                            Text(
                                text = "More options (auto-detected)",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (showMoreOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        AnimatedVisibility(visible = showMoreOptions) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = label,
                                    onValueChange = { label = it },
                                    label = { Text("Account Name (optional)") },
                                    placeholder = { Text("Auto-detected") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = portalUrl,
                                    onValueChange = { portalUrl = it },
                                    label = { Text("Portal / Billing URL (optional)") },
                                    placeholder = { Text(autoDetectedPortal.ifBlank { "Auto-detected from domain" }) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("AUTO" to "Auto", "UDP" to "UDP", "TCP" to "TCP").forEach { (value, title) ->
                                        val selected = transport.equals(value, ignoreCase = true)
                                        Surface(
                                            onClick = { transport = value },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text(
                                                text = title,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("AUTO" to "Auto Codec", "PCMU" to "PCMU", "PCMA" to "PCMA").forEach { (value, title) ->
                                        val selected = codec.equals(value, ignoreCase = true)
                                        Surface(
                                            onClick = { codec = value },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text(
                                                text = title,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                submit()
                            },
                            enabled = !isSubmitting && username.isNotBlank() && domain.isNotBlank(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("onboarding_sign_in_button")
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.2.dp,
                                    color = Color.White
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.action_sign_in),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.sign_in_privacy_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
