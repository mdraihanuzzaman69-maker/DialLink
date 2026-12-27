package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AppPreferences
import com.example.data.local.CallLogEntity
import com.example.data.local.CallingCard
import com.example.data.local.CallingCardCodec
import com.example.data.local.ContactEntity
import com.example.data.local.ContactRingtone
import com.example.data.local.SipAccountEntity
import com.example.data.local.ThemeMode
import com.example.sip.AnnounceCallerMode
import com.example.ui.components.CallingCardImageHelper
import com.example.ui.components.CallingCardPhotoAvatar
import com.example.ui.components.CdrRecord
import com.example.ui.components.ContactAvatar
import com.example.ui.components.RecentCdrCard
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MissedRed

private val MissedReminderOptions = listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m")

private fun createRingtonePickerIntent(currentUri: String): Intent {
    val existingUri = currentUri.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
    return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
        putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        if (existingUri != null) {
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
        }
    }
}

private fun extractPickedRingtoneUri(data: Intent?): Uri? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
    }
}

@Composable
internal fun SoundsAndVibrationSubScreen(
    preferences: AppPreferences,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDtmfToggle: (Boolean) -> Unit,
    onCustomRingtoneChange: (String, String) -> Unit,
    onVibrateOnRingToggle: (Boolean) -> Unit,
    onFlashAlertToggle: (Boolean) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ringtoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = extractPickedRingtoneUri(result.data)
            if (uri == null) {
                onCustomRingtoneChange("", "Silent")
            } else {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom ringtone"
                onCustomRingtoneChange(uri.toString(), title)
            }
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsSectionLabel("Theme")
            Spacer(Modifier.height(6.dp))
            SettingsRadioCard(
                options = listOf(
                    ThemeMode.SYSTEM to "System default",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.DARK to "Dark"
                ),
                selected = preferences.themeMode,
                onSelect = onThemeModeChange
            )
        }
        item {
            Spacer(Modifier.height(2.dp))
            SettingsSectionLabel("Dialpad & Ringtone")
        }
        item {
            SettingsSwitchCard(
                title = "Dial pad tones",
                subtitle = "Play Google Phone DTMF keytones when dialing numbers.",
                checked = preferences.dtmfTonesEnabled,
                onCheckedChange = onDtmfToggle,
                testTag = "dialpad_tones_switch"
            )
        }
        item {
            Surface(
                onClick = {
                    runCatching {
                        ringtoneLauncher.launch(createRingtonePickerIntent(preferences.customRingtoneUri))
                    }.onFailure {
                        onNotify("Ringtone picker not available on this device")
                    }
                },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("phone_ringtone_picker_row")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phone ringtone", fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                        Text(
                            preferences.customRingtoneTitle.ifBlank { "System default" },
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            SettingsSwitchCard(
                title = "Vibrate on incoming call",
                subtitle = "Stops immediately when answered, rejected, or cancelled by caller.",
                checked = preferences.vibrateOnRing,
                onCheckedChange = onVibrateOnRingToggle,
                testTag = "vibrate_incoming_switch"
            )
        }
        item {
            SettingsSwitchCard(
                title = "Flash call alerts",
                subtitle = "Pulse camera flashlight on incoming SIP calls.",
                checked = preferences.flashOnIncomingCall,
                onCheckedChange = onFlashAlertToggle
            )
        }
    }
}

@Composable
internal fun ContactRingtonesSubScreen(
    contacts: List<ContactEntity>,
    contactRingtones: Map<String, ContactRingtone>,
    onSetContactRingtone: (String, String, String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var pendingContactPhone by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val phone = pendingContactPhone ?: return@rememberLauncherForActivityResult
        pendingContactPhone = null
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = extractPickedRingtoneUri(result.data)
            if (uri == null) {
                onSetContactRingtone(phone, "", "")
            } else {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom ringtone"
                onSetContactRingtone(phone, uri.toString(), title)
            }
        }
    }

    val filtered = remember(contacts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) contacts else contacts.filter {
            it.name.lowercase().contains(q) || it.phoneNumber.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search contacts") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (filtered.isEmpty()) {
            item {
                SettingsCardBlock {
                    Text(
                        "No contacts available. Save a contact first to assign a custom ringtone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { contact ->
                val normKey = CallingCardCodec.normalizeCardKey(contact.phoneNumber)
                val custom = contactRingtones[normKey]
                Surface(
                    onClick = {
                        pendingContactPhone = contact.phoneNumber
                        runCatching {
                            launcher.launch(createRingtonePickerIntent(custom?.uri.orEmpty()))
                        }.onFailure {
                            pendingContactPhone = null
                            onNotify("Ringtone picker not available")
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ContactAvatar(name = contact.name, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contact.name, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = custom?.title?.ifBlank { "Default ringtone" } ?: "Default ringtone",
                                fontSize = 12.5.sp,
                                color = if (custom != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        if (custom != null) {
                            IconButton(onClick = { onSetContactRingtone(contact.phoneNumber, "", "") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Reset ringtone", tint = MissedRed)
                            }
                        } else {
                            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CallingCardSubScreen(
    preferences: AppPreferences,
    activeAccount: SipAccountEntity?,
    contacts: List<ContactEntity>,
    onOpenCallingCardSheet: (key: String, title: String, defaultName: String) -> Unit,
    onSaveCallingCard: (CallingCard) -> Unit,
    onDeleteCallingCard: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val myCard = preferences.callingCards[CallingCardCodec.MY_CARD_KEY]
    val myName = myCard?.displayName?.ifBlank { null } ?: activeAccount?.label?.ifBlank { null } ?: "Your Name"
    val contactCards = remember(preferences.callingCards) {
        preferences.callingCards.values.filter { it.key != CallingCardCodec.MY_CARD_KEY }
    }
    var showCreateDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSectionLabel("Your calling card")
            Text(
                text = "Personalize how your calling card appears on outgoing calls and previews.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (!myCard?.photoUri.isNullOrBlank()) {
                            CallingCardPhotoAvatar(
                                photoPath = myCard?.photoUri.orEmpty(),
                                fallbackName = myName,
                                size = 54.dp
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .background(SettingsBadgeBlue.copy(alpha = 0.28f), RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.PersonOutline, contentDescription = null, tint = Color(0xFF9EC5FF), modifier = Modifier.size(26.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(myName, fontSize = 16.5.sp, fontWeight = FontWeight.Medium)
                            Text("SIP Line", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "Visible to: Everyone you talk to",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onOpenCallingCardSheet(CallingCardCodec.MY_CARD_KEY, "My Calling Card", myName) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit")
                        }
                        Button(
                            onClick = { onOpenCallingCardSheet(CallingCardCodec.MY_CARD_KEY, "Preview Calling Card", myName) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Preview")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SettingsSectionLabel("Contact calling card")
                    Text(
                        text = "Customize full-screen photos & titles shown during calls with a contact.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { showCreateDialog = true },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("create_calling_card_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Create")
                }
            }
        }

        if (contactCards.isEmpty()) {
            item {
                SettingsCardBlock {
                    Text(
                        "No contact calling cards yet. Tap + Create to customize a caller screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        } else {
            items(contactCards, key = { it.key }) { card ->
                Surface(
                    onClick = { onOpenCallingCardSheet(card.key, "Edit Calling Card", card.displayName) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallingCardPhotoAvatar(
                            photoPath = card.photoUri,
                            fallbackName = card.displayName.ifBlank { card.key },
                            size = 44.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(card.displayName, fontWeight = FontWeight.Medium, fontSize = 15.5.sp)
                            Text(card.key, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDeleteCallingCard(card.key) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove card", tint = MissedRed)
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var photoPath by remember { mutableStateOf("") }
        val photoPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) {
                CallingCardImageHelper.copyPickedPhotoToInternal(context, uri)?.let { savedPath ->
                    photoPath = savedPath
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create calling card") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (contacts.isNotEmpty()) {
                        Text(
                            text = "Quick fill from contacts:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            contacts.take(10).forEach { contact ->
                                Surface(
                                    onClick = {
                                        name = contact.name
                                        phone = contact.phoneNumber
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = contact.name.ifBlank { contact.phoneNumber },
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Contact name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone or SIP number") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (photoPath.isNotBlank()) {
                            CallingCardPhotoAvatar(photoPath = photoPath, fallbackName = name.ifBlank { "?" }, size = 46.dp)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("?", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = CircleShape
                        ) {
                            Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (photoPath.isBlank()) "Choose photo" else "Change photo")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalizedKey = CallingCardCodec.normalizeCardKey(phone)
                        if (normalizedKey.isNotBlank()) {
                            onSaveCallingCard(
                                CallingCard(
                                    key = normalizedKey,
                                    displayName = name.trim().ifBlank { phone.trim() },
                                    photoUri = photoPath
                                )
                            )
                            showCreateDialog = false
                        }
                    },
                    enabled = phone.isNotBlank(),
                    shape = CircleShape
                ) { Text("Save Card") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
internal fun CallerIdAnnouncementSubScreen(
    preferences: AppPreferences,
    onAnnounceModeChange: (String) -> Unit,
    onAnnounceRepeatToggle: (Boolean) -> Unit,
    onAnnounceMissedToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsSectionLabel("Announce caller ID")
            Spacer(Modifier.height(6.dp))
            SettingsRadioCard(
                options = AnnounceCallerMode.entries.map { it.name to it.label },
                selected = AnnounceCallerMode.entries.firstOrNull {
                    it.name.equals(preferences.announceCallerMode, ignoreCase = true)
                }?.name ?: AnnounceCallerMode.OFF.name,
                onSelect = onAnnounceModeChange
            )
        }
        item {
            SettingsSwitchCard(
                title = "Repeat caller announcement",
                subtitle = "Repeat name while the phone keeps ringing",
                checked = preferences.announceRepeat,
                onCheckedChange = onAnnounceRepeatToggle
            )
        }
        item {
            SettingsSwitchCard(
                title = "Announce missed calls",
                subtitle = "Speak who called when an incoming call ends missed",
                checked = preferences.announceMissedCalls,
                onCheckedChange = onAnnounceMissedToggle
            )
        }
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Uses your phone's Text-to-Speech voice to read the caller's name or number aloud while ringing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun FlipToSilenceSubScreen(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF0D2D6B),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ScreenRotation,
                        contentDescription = null,
                        tint = Color(0xFF9AC2FF),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "To silence an incoming call, place your phone face down on a flat surface.",
                        fontSize = 13.sp,
                        color = Color(0xFFE3ECFF),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        item {
            SettingsSwitchCard(
                title = "Flip To Silence",
                subtitle = "Silences ringtone & vibration without declining the caller.",
                checked = enabled,
                onCheckedChange = onToggle,
                testTag = "flip_to_silence_switch"
            )
        }
    }
}

@Composable
internal fun LiveBalanceCdrSubScreen(
    preferences: AppPreferences,
    activeAccount: SipAccountEntity?,
    callLogs: List<CallLogEntity>,
    remoteCdrRows: List<CdrRecord>,
    isSyncing: Boolean,
    onSyncCdr: () -> Unit,
    onCdrRowClick: (CdrRecord) -> Unit,
    onMissedReminderMinutesChange: (Int) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (activeAccount != null) {
            item {
                RecentCdrCard(
                    remoteCdrRows = remoteCdrRows,
                    localCallLogs = callLogs,
                    activeAccount = activeAccount,
                    isSyncing = isSyncing,
                    onSyncClick = onSyncCdr,
                    onRowClick = onCdrRowClick
                )
            }
        } else {
            item {
                SettingsCardBlock {
                    Text(
                        "Add a SIP account on the Profile tab to sync live balance & CDR records.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
        item {
            SettingsCardBlock {
                Text("Missed call reminder", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MissedReminderOptions.forEach { (min, label) ->
                        val selected = preferences.missedCallReminderMinutes == min
                        Surface(
                            onClick = { onMissedReminderMinutesChange(min) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
        item {
            SettingsSectionLabel(stringResource(R.string.help_feedback_title))
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenExternalUrl("https://t.me/mdraihan_1490") }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.help_telegram_title), fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.help_telegram_subtitle), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenExternalUrl("https://t.me/dailsipapp") }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Forum, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.feedback_telegram_title), fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.feedback_telegram_subtitle), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
