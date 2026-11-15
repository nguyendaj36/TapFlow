package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppLanguage
import com.example.data.AutomationProfileWithSteps
import com.example.data.ProfileMode
import com.example.data.RepeatMode
import com.example.ui.AppStrings
import com.example.ui.theme.LocalTapFlowColors
import com.example.ui.theme.MonoBadgeStyle

@Composable
fun ScriptsScreen(
    profiles: List<AutomationProfileWithSteps>,
    activeProfileId: Long?,
    isServiceConnected: Boolean,
    strings: AppStrings,
    onCreateProfile: (String, ProfileMode) -> Unit,
    onSelectProfile: (AutomationProfileWithSteps) -> Unit,
    onEditProfile: (Long) -> Unit,
    onLoadToOverlay: (AutomationProfileWithSteps) -> Unit,
    onDuplicateProfile: (AutomationProfileWithSteps) -> Unit,
    onDeleteProfile: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = strings.scriptsLibraryTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = strings.scriptsSavedCount(profiles.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("create_script_button"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.btnCreateNew)
                }
            }

            if (profiles.isEmpty()) {
                EmptyScriptsView(
                    strings = strings,
                    onCreateSingle = {
                        onCreateProfile(strings.quickSingleTitle, ProfileMode.SINGLE_POINT)
                    },
                    onCreateMulti = {
                        onCreateProfile(strings.quickMultiTitle, ProfileMode.MULTI_SEQUENCE)
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(profiles, key = { it.profile.id }) { item ->
                        ScriptProfileCard(
                            item = item,
                            isActive = item.profile.id == activeProfileId,
                            isServiceConnected = isServiceConnected,
                            strings = strings,
                            onSelect = { onSelectProfile(item) },
                            onEdit = { onEditProfile(item.profile.id) },
                            onLoadToOverlay = { onLoadToOverlay(item) },
                            onDuplicate = { onDuplicateProfile(item) },
                            onDelete = { onDeleteProfile(item.profile.id) },
                        )
                    }
                }
            }
        }

        if (profiles.isNotEmpty()) {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("fab_create_script"),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = strings.btnCreateScript,
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateScriptDialog(
            strings = strings,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, mode ->
                showCreateDialog = false
                onCreateProfile(name, mode)
            },
        )
    }
}

@Composable
private fun EmptyScriptsView(
    strings: AppStrings,
    onCreateSingle: () -> Unit,
    onCreateMulti: () -> Unit,
) {
    val ext = LocalTapFlowColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, ext.cardBorder),
            shape = MaterialTheme.shapes.large,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp),
                    )
                }
                Text(
                    text = strings.emptyScriptsTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = strings.emptyScriptsDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onCreateMulti,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("empty_create_multi_button"),
                    ) {
                        Icon(Icons.Rounded.Layers, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.btnCreateMultiTemplate)
                    }
                    OutlinedButton(
                        onClick = onCreateSingle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("empty_create_single_button"),
                    ) {
                        Icon(Icons.Rounded.TouchApp, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.btnCreateSingleTemplate)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScriptProfileCard(
    item: AutomationProfileWithSteps,
    isActive: Boolean,
    isServiceConnected: Boolean,
    strings: AppStrings,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onLoadToOverlay: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = LocalTapFlowColors.current
    val lang = strings.language
    val borderColor = if (isActive) MaterialTheme.colorScheme.primary else ext.cardBorder

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onSelect),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = item.profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isActive) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = strings.badgeSelected,
                                    style = MonoBadgeStyle,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    val repeatText = when (item.profile.repeatMode) {
                        RepeatMode.INFINITE -> RepeatMode.INFINITE.localizedName(lang)
                        RepeatMode.COUNT -> "${item.profile.repeatCount} ${strings.loopCountUnit}"
                        RepeatMode.DURATION_SECONDS -> "${item.profile.durationSeconds} ${strings.durationUnit}"
                    }
                    val stepsWord = if (lang == AppLanguage.EN) "steps" else "bước"
                    Text(
                        text = "${item.profile.mode.localizedName(lang)} • ${item.steps.size} $stepsWord • $repeatText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row {
                    IconButton(
                        onClick = onDuplicate,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = strings.duplicateDesc,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = strings.deleteDesc,
                            tint = ext.stopRed,
                        )
                    }
                }
            }

            if (item.steps.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item.steps.take(6).forEachIndexed { idx, step ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = "${idx + 1}.${step.actionType.localizedShortCode(lang)}",
                                style = MonoBadgeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (item.steps.size > 6) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = "+${item.steps.size - 6}",
                                style = MonoBadgeStyle,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.btnEdit)
                }
                Button(
                    onClick = onLoadToOverlay,
                    enabled = isServiceConnected,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isServiceConnected) strings.btnLoadOverlay else strings.btnNeedAccessibility)
                }
            }
        }
    }
}

@Composable
private fun CreateScriptDialog(
    strings: AppStrings,
    onDismiss: () -> Unit,
    onConfirm: (String, ProfileMode) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(ProfileMode.MULTI_SEQUENCE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = strings.dialogCreateTitle,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.fieldScriptName) },
                    placeholder = { Text(strings.fieldScriptPlaceholder) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_script_name_input"),
                )
                Text(
                    text = strings.fieldModeLabel,
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.localizedName(strings.language)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, selectedMode) },
                modifier = Modifier.testTag("confirm_create_script_button"),
            ) {
                Text(strings.btnCreateAndOpen)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.btnCancel)
            }
        },
    )
}
