package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.ContactEntity
import com.example.ui.components.ContactAvatar
import com.example.ui.components.DialLinkFilterChip
import com.example.ui.components.EmptyStateCard
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldFavorite
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.viewmodel.ContactsFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val WhitespaceRegex = Regex("\\s+")
private data class DisplayContact(val entity: ContactEntity, val displayName: String)

@Composable
fun ContactsScreen(
    contacts: List<ContactEntity>,
    searchQuery: String,
    activeFilter: ContactsFilter,
    hasContactsPermission: Boolean,
    showPermissionBanner: Boolean,
    lastNameFirst: Boolean = false,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ContactsFilter) -> Unit,
    onToggleFavorite: (ContactEntity) -> Unit,
    onCallClick: (String, String?) -> Unit,
    onContactClick: (ContactEntity) -> Unit = { onCallClick(it.phoneNumber, it.name) },
    onRequestContactsPermission: () -> Unit,
    onSyncContacts: () -> Unit,
    onAddContact: (String, String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val groupedContacts by produceState<Map<String, List<DisplayContact>>>(
        initialValue = emptyMap(),
        contacts,
        lastNameFirst
    ) {
        value = withContext(Dispatchers.Default) {
            contacts
                .map { DisplayContact(it, displayContactName(it.name, lastNameFirst)) }
                .sortedBy { it.displayName.lowercase() }
                .groupBy { item ->
                    val first = item.displayName.trim().firstOrNull()?.uppercaseChar() ?: '#'
                    if (first.isLetter()) first.toString() else "#"
                }
                .toSortedMap()
        }
    }

    val alphabet = remember { ('A'..'Z').map { it.toString() } }
    val sectionIndexMap = remember(groupedContacts) {
        val map = mutableMapOf<String, Int>()
        var idx = 3 // Header items before grouped sections
        groupedContacts.forEach { (letter, list) ->
            map[letter] = idx
            idx += 1 + list.size
        }
        map
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(end = if (groupedContacts.isNotEmpty()) 22.dp else 0.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // Search Bar + Add Contact & Sync icons
            item(key = "contacts_search") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.search_contacts_hint),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("contacts_search_input")
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .testTag("add_contact_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PersonAdd,
                            contentDescription = stringResource(R.string.action_add_contact),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    if (hasContactsPermission) {
                        IconButton(
                            onClick = onSyncContacts,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .testTag("sync_contacts_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = "Sync phone contacts",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Filter Chips
            item(key = "contacts_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DialLinkFilterChip(
                        label = stringResource(R.string.filter_all),
                        selected = activeFilter == ContactsFilter.ALL,
                        onClick = { onFilterChange(ContactsFilter.ALL) },
                        testTag = "contacts_filter_all"
                    )
                    DialLinkFilterChip(
                        label = stringResource(R.string.filter_favorites),
                        selected = activeFilter == ContactsFilter.FAVORITES,
                        onClick = { onFilterChange(ContactsFilter.FAVORITES) },
                        leadingIcon = Icons.Filled.Star,
                        testTag = "contacts_filter_favorites"
                    )
                }
            }

            // Helper note (matches screenshot 4)
            item(key = "contacts_note") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.contacts_favorite_note),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    if (!hasContactsPermission && showPermissionBanner) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Contacts,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.contacts_permission_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = stringResource(R.string.contacts_permission_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                                Button(
                                    onClick = onRequestContactsPermission,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Text(stringResource(R.string.action_allow_contacts), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            if (groupedContacts.isEmpty()) {
                item(key = "contacts_empty") {
                    Spacer(modifier = Modifier.height(16.dp))
                    EmptyStateCard(
                        icon = Icons.Filled.Contacts,
                        title = stringResource(R.string.empty_contacts_title),
                        subtitle = stringResource(R.string.empty_contacts_subtitle),
                        primaryActionLabel = stringResource(R.string.action_add_contact),
                        onPrimaryAction = { showAddDialog = true },
                        secondaryActionLabel = if (!hasContactsPermission) "Import" else null,
                        onSecondaryAction = if (!hasContactsPermission) onRequestContactsPermission else null
                    )
                }
            } else {
                groupedContacts.forEach { (letter, list) ->
                    item(key = "sec_$letter", contentType = "header") {
                        Text(
                            text = letter,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 4.dp)
                        )
                    }
                    items(list, key = { it.entity.id }, contentType = { "contact" }) { item ->
                        val contact = item.entity
                        ContactListRow(
                            contact = contact,
                            displayName = item.displayName,
                            onToggleFavorite = { onToggleFavorite(contact) },
                            onRowClick = { onContactClick(contact) },
                            onCallClick = { onCallClick(contact.phoneNumber, contact.name) }
                        )
                    }
                }
            }
        }

        // Right-edge A–Z fast alphabet scroller (matches screenshot 4)
        if (groupedContacts.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 24.dp, horizontal = 2.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                alphabet.forEach { letter ->
                    val available = sectionIndexMap.containsKey(letter)
                    Text(
                        text = letter,
                        fontSize = 10.sp,
                        fontWeight = if (available) FontWeight.Bold else FontWeight.Normal,
                        color = if (available) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = available) {
                                sectionIndexMap[letter]?.let { targetIdx ->
                                    scope.launch { listState.scrollToItem(targetIdx) }
                                }
                            }
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddContactDialog(
            onDismiss = { showAddDialog = false },
            onSave = { name, number, isFav ->
                onAddContact(name, number, isFav)
                showAddDialog = false
            }
        )
    }
}

private fun displayContactName(name: String, lastNameFirst: Boolean): String {
    if (!lastNameFirst) return name
    val parts = name.trim().split(WhitespaceRegex).filter { it.isNotEmpty() }
    return if (parts.size >= 2) "${parts.last()}, ${parts.dropLast(1).joinToString(" ")}" else name
}

@Composable
private fun ContactListRow(
    contact: ContactEntity,
    displayName: String,
    onToggleFavorite: () -> Unit,
    onRowClick: () -> Unit,
    onCallClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRowClick)
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
            .testTag("contact_row_${contact.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(name = contact.name, size = 48.dp)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = contact.phoneNumber,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.testTag("contact_star_${contact.id}")
        ) {
            Icon(
                imageVector = if (contact.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = stringResource(R.string.cd_toggle_favorite),
                tint = if (contact.isFavorite) GoldFavorite else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        IconButton(
            onClick = onCallClick,
            modifier = Modifier.testTag("contact_call_${contact.id}")
        ) {
            Icon(
                imageVector = Icons.Filled.Call,
                contentDescription = "Call ${contact.name}",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun AddContactDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var isFavorite by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_add_contact)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone number or SIP extension") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isFavorite = !isFavorite }
                ) {
                    Checkbox(
                        checked = isFavorite,
                        onCheckedChange = { isFavorite = it }
                    )
                    Text("Add to Dial Sip favorites")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), phone.trim(), isFavorite) },
                enabled = phone.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
