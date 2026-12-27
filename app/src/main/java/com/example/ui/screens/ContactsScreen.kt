package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.ContactEntity
import com.example.ui.components.ContactAvatar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.groupCardShape
import com.example.viewmodel.ContactRowUi
import com.example.viewmodel.ContactsListItem
import com.example.viewmodel.ContactsListState
import kotlinx.coroutines.launch

private val AlphabetLetters = ('A'..'Z').map { it.toString() }

@Composable
fun ContactsScreen(
    listStateModel: ContactsListState,
    searchQuery: String,
    hasContactsPermission: Boolean,
    showPermissionBanner: Boolean,
    onSearchChange: (String) -> Unit,
    onCallClick: (String, String?) -> Unit,
    onContactClick: (ContactEntity) -> Unit = { onCallClick(it.phoneNumber, it.name) },
    onRequestContactsPermission: () -> Unit,
    onSyncContacts: () -> Unit,
    onOpenDrawer: () -> Unit = {},
    onOpenNewContact: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val items = listStateModel.items
    val sectionIndexMap = listStateModel.sectionIndexMap
    val bannerVisible = !hasContactsPermission && showPermissionBanner
    val bannerOffset = if (bannerVisible) 1 else 0

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(end = if (items.isNotEmpty()) 22.dp else 0.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item(key = "contacts_search", contentType = "search") {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .height(54.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("contacts_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                contentDescription = "Open menu",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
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
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else if (hasContactsPermission) {
                            IconButton(
                                onClick = onSyncContacts,
                                modifier = Modifier.testTag("sync_contacts_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Sync,
                                    contentDescription = "Sync phone contacts",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Full-width pill "Create new contact" button (matching reference)
            item(key = "create_new_contact_row", contentType = "action") {
                val isLight = MaterialTheme.colorScheme.background.red > 0.5f
                Surface(
                    onClick = onOpenNewContact,
                    shape = CircleShape,
                    color = if (isLight) com.example.ui.theme.LightCharcoalAccent else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (isLight) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .height(48.dp)
                        .testTag("add_contact_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PersonAdd,
                            contentDescription = stringResource(R.string.action_add_contact),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Create new contact",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.5.sp
                            )
                        )
                    }
                }
            }

            if (bannerVisible) {
                item(key = "contacts_permission_banner", contentType = "banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(20.dp),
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
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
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
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Button(
                                onClick = onRequestContactsPermission,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Text(stringResource(R.string.action_allow_contacts), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                item(key = "contacts_empty", contentType = "empty") {
                    Spacer(modifier = Modifier.height(18.dp))
                    EmptyStateCard(
                        icon = Icons.Filled.PersonAdd,
                        title = stringResource(R.string.empty_contacts_title),
                        subtitle = stringResource(R.string.empty_contacts_subtitle),
                        primaryActionLabel = stringResource(R.string.action_add_contact),
                        onPrimaryAction = onOpenNewContact,
                        secondaryActionLabel = if (!hasContactsPermission) "Import" else null,
                        onSecondaryAction = if (!hasContactsPermission) onRequestContactsPermission else null
                    )
                }
            } else {
                items(
                    items = items,
                    key = { it.stableKey },
                    contentType = { if (it is ContactsListItem.Header) "header" else "contact" }
                ) { entry ->
                    when (entry) {
                        is ContactsListItem.Header -> Text(
                            text = entry.letter,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.padding(start = 24.dp, top = 14.dp, bottom = 6.dp)
                        )
                        is ContactsListItem.Row -> ContactListRow(
                            row = entry.model,
                            onContactClick = onContactClick
                        )
                    }
                }
            }
        }

        if (items.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 24.dp, horizontal = 4.dp)
                    .pointerInput(sectionIndexMap, bannerOffset) {
                        fun jumpToOffsetY(y: Float) {
                            val totalH = size.height.coerceAtLeast(1)
                            val letterIdx = ((y / totalH) * AlphabetLetters.size)
                                .toInt()
                                .coerceIn(0, AlphabetLetters.lastIndex)
                            val target = sectionIndexMap[AlphabetLetters[letterIdx]]
                            if (target != null) {
                                scope.launch { listState.scrollToItem(target + bannerOffset) }
                            }
                        }
                        detectTapGestures { offset -> jumpToOffsetY(offset.y) }
                    }
                    .pointerInput(sectionIndexMap, bannerOffset) {
                        detectVerticalDragGestures { change, _ ->
                            change.consume()
                            val totalH = size.height.coerceAtLeast(1)
                            val letterIdx = ((change.position.y / totalH) * AlphabetLetters.size)
                                .toInt()
                                .coerceIn(0, AlphabetLetters.lastIndex)
                            val target = sectionIndexMap[AlphabetLetters[letterIdx]]
                            if (target != null) {
                                scope.launch { listState.scrollToItem(target + bannerOffset) }
                            }
                        }
                    },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AlphabetLetters.forEach { letter ->
                    val available = sectionIndexMap.containsKey(letter)
                    Text(
                        text = letter,
                        fontSize = 10.sp,
                        fontWeight = if (available) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (available) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactListRow(
    row: ContactRowUi,
    onContactClick: (ContactEntity) -> Unit
) {
    val contact = row.entity
    val shape = groupCardShape(row.isFirstInGroup, row.isLastInGroup)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { onContactClick(contact) }
            .padding(horizontal = 16.dp, vertical = 11.dp)
            .testTag("contact_row_${contact.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (row.startsWithLetter) {
            ContactAvatar(
                name = contact.name,
                size = 40.dp,
                precomputedInitial = row.avatarInitial,
                precomputedColor = row.avatarColor
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = row.displayName,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 15.5.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
