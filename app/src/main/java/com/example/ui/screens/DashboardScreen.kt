package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppLanguage
import com.example.data.ProfileMode
import com.example.data.RepeatMode as ScriptRepeatMode
import com.example.ui.AppStrings
import com.example.ui.MainUiState
import com.example.ui.theme.LocalTapFlowColors
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoMetricStyle
import java.util.Locale

@Composable
fun DashboardScreen(
    uiState: MainUiState,
    strings: AppStrings,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleExecution: () -> Unit,
    onLaunchQuickMode: (ProfileMode) -> Unit,
    onEditActiveProfile: (Long) -> Unit,
    onNavigateToScripts: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleHaptic: (Boolean) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalTapFlowColors.current
    var showLanguageDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                DashboardHeader(
                    strings = strings,
                    currentLanguage = uiState.settings.language,
                    isDarkTheme = uiState.settings.isDarkTheme,
                    hapticEnabled = uiState.settings.hapticFeedback,
                    onOpenLanguageDialog = { showLanguageDialog = true },
                    onToggleDarkTheme = onToggleDarkTheme,
                    onToggleHaptic = onToggleHaptic,
                )
            }

            item {
                ServiceStatusHeroCard(
                    strings = strings,
                    isConnected = uiState.isServiceConnected,
                    isOverlayVisible = uiState.isOverlayVisible,
                    isRunning = uiState.isRunning,
                    onOpenSettings = onOpenAccessibilitySettings,
                    onOpenAppInfo = onOpenAppInfoSettings,
                    onToggleOverlay = onToggleOverlay,
                    onToggleExecution = onToggleExecution,
                )
            }

            item {
                Text(
                    text = strings.quickLaunchTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    QuickModeCard(
                        title = strings.quickSingleTitle,
                        subtitle = strings.quickSingleSub,
                        icon = Icons.Rounded.RadioButtonChecked,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = { onLaunchQuickMode(ProfileMode.SINGLE_POINT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_single_mode_card"),
                    )
                    QuickModeCard(
                        title = strings.quickMultiTitle,
                        subtitle = strings.quickMultiSub,
                        icon = Icons.Rounded.Layers,
                        accentColor = ext.activeGreen,
                        onClick = { onLaunchQuickMode(ProfileMode.MULTI_SEQUENCE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_multi_mode_card"),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                QuickSimulationModeCard(
                    title = strings.quickSimulationTitle,
                    subtitle = strings.quickSimulationSub,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    onClick = { onLaunchQuickMode(ProfileMode.ACTION_SIMULATION) },
                    modifier = Modifier.testTag("quick_simulation_mode_card"),
                )
            }

            item {
                ActiveScriptSummaryCard(
                    uiState = uiState,
                    strings = strings,
                    onEditActiveProfile = onEditActiveProfile,
                    onNavigateToScripts = onNavigateToScripts,
                )
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            title = strings.chooseLanguageTitle,
            closeLabel = strings.btnClose,
            selectedLanguage = uiState.settings.language,
            onSelect = { lang ->
                onSelectLanguage(lang)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false },
        )
    }
}

@Composable
private fun DashboardHeader(
    strings: AppStrings,
    currentLanguage: AppLanguage,
    isDarkTheme: Boolean,
    hapticEnabled: Boolean,
    onOpenLanguageDialog: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleHaptic: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary,
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = "TapFlow",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = strings.appSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenLanguageDialog)
                    .testTag("language_selector_button"),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = strings.languageButtonDesc,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = currentLanguage.code.uppercase(),
                        style = MonoBadgeStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            IconButton(
                onClick = { onToggleHaptic(!hapticEnabled) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_haptic_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Vibration,
                    contentDescription = if (hapticEnabled) strings.toggleHapticOff else strings.toggleHapticOn,
                    tint = if (hapticEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(
                onClick = { onToggleDarkTheme(!isDarkTheme) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_theme_button"),
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (isDarkTheme) strings.toggleLightTheme else strings.toggleDarkTheme,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LanguagePickerDialog(
    title: String,
    closeLabel: String,
    selectedLanguage: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { lang ->
                    val isSelected = lang == selectedLanguage
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onSelect(lang) }
                            .testTag("lang_option_${lang.code}"),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelect(lang) },
                                )
                                Text(
                                    text = lang.nativeName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(closeLabel)
            }
        },
    )
}

@Composable
private fun ServiceStatusHeroCard(
    strings: AppStrings,
    isConnected: Boolean,
    isOverlayVisible: Boolean,
    isRunning: Boolean,
    onOpenSettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleExecution: () -> Unit,
) {
    val ext = LocalTapFlowColors.current
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isRunning) 1.24f else 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseScale",
    )

    val statusColor by animateColorAsState(
        targetValue = when {
            isRunning -> ext.activeGreen
            isConnected -> MaterialTheme.colorScheme.primary
            else -> ext.pauseAmber
        },
        label = "statusColor",
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, statusColor.copy(alpha = 0.55f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            statusColor.copy(alpha = 0.14f),
                            MaterialTheme.colorScheme.surface,
                        )
                    )
                )
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .scale(if (isConnected) pulseScale else 1f)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccessibilityNew,
                            contentDescription = strings.statusConnected,
                            tint = statusColor,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isRunning -> strings.statusRunning
                                isConnected -> strings.statusConnected
                                else -> strings.statusDisconnected
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = when {
                                isRunning -> strings.statusRunningDesc
                                isConnected -> strings.statusConnectedDesc
                                else -> strings.statusDisconnectedDesc
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!isConnected) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("open_accessibility_settings_button"),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccessibilityNew,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.btnEnableAccessibility,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = ext.pauseAmber,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = strings.restrictedSettingsHintTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Text(
                                    text = strings.restrictedSettingsHintBody,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(
                                    onClick = onOpenAppInfo,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("open_app_info_button"),
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Text(
                                        text = strings.btnOpenAppInfo,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onToggleOverlay,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("toggle_overlay_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isOverlayVisible) {
                                    MaterialTheme.colorScheme.surfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                contentColor = if (isOverlayVisible) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onPrimary
                                },
                            ),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(
                                imageVector = if (isOverlayVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isOverlayVisible) strings.btnHideOverlay else strings.btnShowOverlay,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (isOverlayVisible) {
                            FilledTonalButton(
                                onClick = onToggleExecution,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("dashboard_run_toggle_button"),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (isRunning) ext.pauseAmberContainer else ext.activeGreenContainer,
                                    contentColor = if (isRunning) ext.pauseAmber else ext.activeGreen,
                                ),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Icon(
                                    imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isRunning) strings.btnStop else strings.btnRun,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isRunning) strings.btnStop else strings.btnRun)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickModeCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalTapFlowColors.current
    Card(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickSimulationModeCard(
    title: String,
    subtitle: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalTapFlowColors.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.12f),
                            MaterialTheme.colorScheme.surface,
                        )
                    )
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.FiberManualRecord,
                    contentDescription = title,
                    tint = accentColor,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = ext.cardBorder,
            )
        }
    }
}

@Composable
private fun ActiveScriptSummaryCard(
    uiState: MainUiState,
    strings: AppStrings,
    onEditActiveProfile: (Long) -> Unit,
    onNavigateToScripts: () -> Unit,
) {
    val ext = LocalTapFlowColors.current
    val active = uiState.activeProfile
    val lang = strings.language

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.activeScriptLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = active?.profile?.name ?: strings.noScriptSelected,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (active != null && active.profile.id > 0L) {
                    OutlinedButton(
                        onClick = { onEditActiveProfile(active.profile.id) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_active_script_button"),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.btnEdit)
                    }
                } else {
                    OutlinedButton(
                        onClick = onNavigateToScripts,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("goto_scripts_button"),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(strings.btnChooseScript)
                    }
                }
            }

            val repeatSummary = when (active?.profile?.repeatMode) {
                ScriptRepeatMode.INFINITE -> "∞"
                ScriptRepeatMode.COUNT -> "${active.profile.repeatCount}"
                ScriptRepeatMode.DURATION_SECONDS -> "${active.profile.durationSeconds}s"
                null -> "—"
            }
            val repeatLabel = if (lang == AppLanguage.EN) "Repeat" else "Chế độ lặp"
            val cycleLabel = if (lang == AppLanguage.EN) "Cycle" else "Chu kỳ"

            val cycleMs = active?.estimatedCycleMs ?: 0L
            val cycleDisplay = if (cycleMs >= 1000L) {
                String.format(Locale.US, "%.1fs", cycleMs / 1000.0)
            } else {
                "${cycleMs}ms"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = strings.metricSteps,
                    value = "${active?.steps?.size ?: 0}",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = repeatLabel,
                    value = repeatSummary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = cycleLabel,
                    value = cycleDisplay,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MonoMetricStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
