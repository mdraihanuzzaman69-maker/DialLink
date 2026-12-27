package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CallingCard
import com.example.data.local.CallingCardCodec
import com.example.data.local.CallingCardThemes
import com.example.ui.components.CallingCardImageHelper
import com.example.ui.components.CallingCardPhotoAvatar
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallingCardSheet(
    cardKey: String,
    title: String,
    defaultDisplayName: String,
    existingCard: CallingCard?,
    onDismiss: () -> Unit,
    onSave: (CallingCard) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var displayName by remember(cardKey) {
        mutableStateOf(existingCard?.displayName?.ifBlank { defaultDisplayName } ?: defaultDisplayName)
    }
    var subtitle by remember(cardKey) {
        mutableStateOf(existingCard?.subtitle.orEmpty())
    }
    var themeId by remember(cardKey) {
        mutableIntStateOf(existingCard?.themeId ?: 0)
    }
    var fontStyle by remember(cardKey) {
        mutableIntStateOf(existingCard?.fontStyle ?: 0)
    }
    var photoUri by remember(cardKey) {
        mutableStateOf(existingCard?.photoUri.orEmpty())
    }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { picked ->
        if (picked != null) {
            CallingCardImageHelper.copyPickedPhotoToInternal(context, picked)?.let { path ->
                photoUri = path
            }
        }
    }

    val previewTheme = CallingCardThemes.getOrElse(themeId) { CallingCardThemes.first() }
    val previewFont = if (fontStyle == 2) JetBrainsMonoFamily else PlusJakartaSansFamily
    val previewWeight = if (fontStyle == 1) FontWeight.Bold else FontWeight.Medium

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
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )

            // Live Full-Screen Calling Card Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(previewTheme.topColor, previewTheme.bottomColor, Color(0xFF141516))
                        )
                    )
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Incoming call",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.78f),
                        fontFamily = PlusJakartaSansFamily
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = displayName.ifBlank { "Your Name" },
                        fontFamily = previewFont,
                        fontWeight = previewWeight,
                        fontSize = 26.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = subtitle,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = previewTheme.accentColor,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    CallingCardPhotoAvatar(
                        photoPath = photoUri,
                        fallbackName = displayName.ifBlank { "D" },
                        size = 56.dp
                    )
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF434443).copy(alpha = 0.85f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            Text("Decline", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                            Box(
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(24.dp)
                                    .background(Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Call, null, tint = Color(0xFF34A853), modifier = Modifier.size(14.dp))
                            }
                            Text("Answer", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display name") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = { Text("Tagline or badge (e.g. Work, Family, VIP)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Theme color",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CallingCardThemes.forEach { theme ->
                    val selected = themeId == theme.id
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(theme.topColor, theme.bottomColor)))
                            .then(
                                if (selected) Modifier.border(2.5.dp, Color.White, CircleShape)
                                else Modifier
                            )
                            .clickable { themeId = theme.id },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(Icons.Filled.Check, theme.name, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            Text(
                text = "Font style",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Clean" to 0, "Bold" to 1, "Mono" to 2).forEach { (label, styleId) ->
                    val selected = fontStyle == styleId
                    Surface(
                        onClick = { fontStyle = styleId },
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = if (styleId == 2) JetBrainsMonoFamily else PlusJakartaSansFamily,
                                fontWeight = if (styleId == 1) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                    Text(if (photoUri.isBlank()) "Choose photo" else "Change photo")
                }
                if (photoUri.isNotBlank()) {
                    TextButton(onClick = { photoUri = "" }) {
                        Text("Remove photo", color = MissedRed)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existingCard != null && onDelete != null) {
                    TextButton(
                        onClick = {
                            onDelete()
                            onDismiss()
                        },
                        modifier = Modifier.height(50.dp)
                    ) {
                        Icon(Icons.Filled.Delete, null, tint = MissedRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove", color = MissedRed)
                    }
                }
                Button(
                    onClick = {
                        onSave(
                            CallingCard(
                                key = CallingCardCodec.normalizeCardKey(cardKey),
                                displayName = displayName.trim().ifBlank { defaultDisplayName },
                                subtitle = subtitle.trim(),
                                themeId = themeId,
                                fontStyle = fontStyle,
                                photoUri = photoUri
                            )
                        )
                        onDismiss()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("calling_card_save_button")
                ) {
                    Text("Save Calling Card", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
