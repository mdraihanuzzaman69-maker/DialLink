package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CallingCard
import com.example.data.local.CallingCardCodec
import com.example.data.local.CallingCardThemes
import com.example.data.local.GoogleContactsHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewContactSheet(
    prefillPhone: String = "",
    prefillName: String = "",
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, isFavorite: Boolean, card: CallingCard?, savedToLabel: String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val googleAccounts = remember { GoogleContactsHelper.findGoogleAccounts(context) }

    var name by remember { mutableStateOf(prefillName) }
    var phone by remember { mutableStateOf(prefillPhone) }
    var email by remember { mutableStateOf("") }
    var isFavorite by remember { mutableStateOf(false) }
    var selectedAccount by remember {
        mutableStateOf(googleAccounts.firstOrNull() ?: "")
    }
    var showAccountMenu by remember { mutableStateOf(false) }
    var saveToGoogle by remember { mutableStateOf(true) }
    var selectedCardTheme by remember { mutableIntStateOf(-1) } // -1 = none
    var cardSubtitle by remember { mutableStateOf("") }

    fun finishDirectSave(hasWritePerm: Boolean) {
        val cleanName = name.trim().ifBlank { phone.trim() }
        val cleanPhone = phone.trim()
        if (cleanPhone.isEmpty()) return

        var savedLabel = "Dial Sip"
        if (saveToGoogle && hasWritePerm) {
            val result = GoogleContactsHelper.insertContact(
                context = context,
                name = cleanName,
                phoneNumber = cleanPhone,
                email = email.trim(),
                accountName = selectedAccount.takeIf { it.isNotBlank() }
            )
            savedLabel = if (result.isSuccess) {
                if (selectedAccount.isNotBlank()) selectedAccount else "Google Contacts"
            } else {
                "Dial Sip"
            }
        } else if (saveToGoogle && !hasWritePerm) {
            GoogleContactsHelper.openSystemInsertContact(
                context = context,
                name = cleanName,
                phoneNumber = cleanPhone,
                email = email.trim()
            )
            savedLabel = "Google Contacts"
        }

        val card = if (selectedCardTheme >= 0) {
            CallingCard(
                key = CallingCardCodec.normalizeCardKey(cleanPhone),
                displayName = cleanName,
                subtitle = cardSubtitle.trim(),
                themeId = selectedCardTheme,
                fontStyle = 0
            )
        } else null

        onSave(cleanName, cleanPhone, isFavorite, card, savedLabel)
        onDismiss()
    }

    val writeContactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && saveToGoogle) {
            onNotify("Opening Google Contacts so you can save directly to your Gmail account")
        }
        finishDirectSave(hasWritePerm = granted)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "New contact",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = { isFavorite = !isFavorite },
                    modifier = Modifier.testTag("new_contact_fav_toggle")
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Favorite contact",
                        tint = if (isFavorite) Color(0xFFE3A008) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // "Save to Gmail / Google Account" selector card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAccountMenu = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("new_contact_account_picker"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (saveToGoogle) Icons.Filled.CloudDone else Icons.Filled.Smartphone,
                            contentDescription = null,
                            tint = if (saveToGoogle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Save to",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = when {
                                    !saveToGoogle -> "Dial Sip (local only)"
                                    selectedAccount.isNotBlank() -> selectedAccount
                                    else -> "Google Account (Gmail)"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Change",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    DropdownMenu(
                        expanded = showAccountMenu,
                        onDismissRequest = { showAccountMenu = false }
                    ) {
                        if (googleAccounts.isEmpty()) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Filled.AccountCircle, null) },
                                text = { Text("Google Account (choose in Contacts)") },
                                onClick = {
                                    saveToGoogle = true
                                    selectedAccount = ""
                                    showAccountMenu = false
                                }
                            )
                        } else {
                            googleAccounts.forEach { acc ->
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Filled.CloudDone, null) },
                                    text = { Text(acc) },
                                    trailingIcon = if (saveToGoogle && selectedAccount == acc) {
                                        { Icon(Icons.Filled.Check, null) }
                                    } else null,
                                    onClick = {
                                        saveToGoogle = true
                                        selectedAccount = acc
                                        showAccountMenu = false
                                    }
                                )
                            }
                        }
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Smartphone, null) },
                            text = { Text("Dial Sip only (device local)") },
                            trailingIcon = if (!saveToGoogle) {
                                { Icon(Icons.Filled.Check, null) }
                            } else null,
                            onClick = {
                                saveToGoogle = false
                                showAccountMenu = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                leadingIcon = { Icon(Icons.Filled.Person, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_contact_name_input")
            )

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone number or SIP extension") },
                leadingIcon = { Icon(Icons.Filled.Phone, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_contact_phone_input")
            )

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email (optional)") },
                leadingIcon = { Icon(Icons.Filled.Email, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Optional Calling Card theme strip
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Calling Card style (optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // None option
                    Surface(
                        onClick = { selectedCardTheme = -1 },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .size(48.dp)
                            .then(
                                if (selectedCardTheme == -1) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                } else Modifier
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Off", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    CallingCardThemes.forEach { theme ->
                        val selected = selectedCardTheme == theme.id
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(theme.topColor, theme.bottomColor)
                                    )
                                )
                                .then(
                                    if (selected) Modifier.border(2.5.dp, Color.White, CircleShape)
                                    else Modifier
                                )
                                .clickable { selectedCardTheme = theme.id },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = theme.name,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                if (selectedCardTheme >= 0) {
                    OutlinedTextField(
                        value = cardSubtitle,
                        onValueChange = { cardSubtitle = it },
                        label = { Text("Card label (e.g. Family, Work, VIP)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        GoogleContactsHelper.openSystemInsertContact(
                            context = context,
                            name = name,
                            phoneNumber = phone,
                            email = email
                        )
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Filled.OpenInNew, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Contacts app", fontSize = 13.sp, maxLines = 1)
                }
                Button(
                    onClick = {
                        if (saveToGoogle && !GoogleContactsHelper.hasWriteContactsPermission(context)) {
                            writeContactsLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                        } else {
                            finishDirectSave(GoogleContactsHelper.hasWriteContactsPermission(context))
                        }
                    },
                    enabled = phone.isNotBlank(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1.1f)
                        .height(50.dp)
                        .testTag("new_contact_save_button")
                ) {
                    Text(
                        text = if (saveToGoogle) "Save to Gmail" else "Save",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Cancel")
            }
        }
    }
}
