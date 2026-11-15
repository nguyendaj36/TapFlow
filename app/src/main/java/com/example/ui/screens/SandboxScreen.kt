package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.AutomationProfileWithSteps
import com.example.ui.AppStrings
import com.example.ui.SandboxState
import com.example.ui.theme.LocalTapFlowColors
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoMetricStyle
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun SandboxScreen(
    sandboxState: SandboxState,
    activeProfile: AutomationProfileWithSteps?,
    isServiceConnected: Boolean,
    isOverlayVisible: Boolean,
    strings: AppStrings,
    onHitTarget: (String) -> Unit,
    onResetStats: () -> Unit,
    onToggleSimulation: () -> Unit,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalTapFlowColors.current
    var pulseTrigger by remember { mutableStateOf(false) }
    val targetScale by animateFloatAsState(
        targetValue = if (pulseTrigger) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 600f),
        label = "targetScale",
    )

    LaunchedEffect(sandboxState.mainTargetHits) {
        if (sandboxState.mainTargetHits > 0) {
            pulseTrigger = true
            delay(85L)
            pulseTrigger = false
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = strings.sandboxTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = strings.sandboxSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SandboxStatTile(
                        label = strings.statMain,
                        value = "${sandboxState.mainTargetHits}",
                        modifier = Modifier.weight(1f),
                    )
                    SandboxStatTile(
                        label = strings.statKeyA,
                        value = "${sandboxState.buttonAHits}",
                        modifier = Modifier.weight(1f),
                    )
                    SandboxStatTile(
                        label = strings.statKeyB,
                        value = "${sandboxState.buttonBHits}",
                        modifier = Modifier.weight(1f),
                    )
                    SandboxStatTile(
                        label = strings.statCps,
                        value = String.format(Locale.US, "%.1f", sandboxState.cps),
                        highlight = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                val primaryColor = MaterialTheme.colorScheme.primary
                val ringColor = if (sandboxState.isSimulating) ext.activeGreen else primaryColor

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(172.dp)
                                .drawBehind {
                                    drawCircle(
                                        color = ringColor.copy(alpha = 0.14f),
                                        radius = size.minDimension / 2f,
                                    )
                                    drawCircle(
                                        color = ringColor.copy(alpha = 0.4f),
                                        radius = size.minDimension / 2.3f,
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                }
                                .scale(targetScale)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            ringColor.copy(alpha = 0.35f),
                                            ringColor.copy(alpha = 0.12f),
                                        )
                                    )
                                )
                                .clickable { onHitTarget("MAIN") }
                                .testTag("sandbox_main_target"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = strings.targetMainLabel,
                                    tint = ringColor,
                                    modifier = Modifier.size(36.dp),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = strings.targetMainLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = strings.hitsSuffix(sandboxState.mainTargetHits),
                                    style = MonoBadgeStyle,
                                    color = ringColor,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = { onHitTarget("A") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .testTag("sandbox_button_a"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Text(strings.keyAButton(sandboxState.buttonAHits))
                            }

                            Button(
                                onClick = { onHitTarget("B") },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .testTag("sandbox_button_b"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Text(strings.keyBButton(sandboxState.buttonBHits))
                            }
                        }

                        Text(
                            text = sandboxState.lastHitLabel,
                            style = MonoBadgeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Swipe,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = strings.swipeTrackTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(12) { idx ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(
                                        text = strings.swipeCardItem(idx + 1),
                                        style = MonoBadgeStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onToggleSimulation,
                        enabled = (activeProfile?.steps?.isNotEmpty() == true),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("sandbox_simulate_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (sandboxState.isSimulating) {
                                ext.pauseAmber
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        ),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(
                            imageVector = if (sandboxState.isSimulating) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (sandboxState.isSimulating) strings.btnStopSim else strings.btnStartSim,
                        )
                    }

                    OutlinedButton(
                        onClick = onResetStats,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("sandbox_reset_button"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = strings.btnReset)
                        Spacer(Modifier.width(4.dp))
                        Text(strings.btnReset)
                    }
                }

                if (isServiceConnected) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onToggleOverlay,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sandbox_toggle_overlay_button"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            if (isOverlayVisible) strings.btnHideOverlaySandbox else strings.btnShowOverlaySandbox
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SandboxStatTile(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = if (highlight) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, LocalTapFlowColors.current.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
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
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
