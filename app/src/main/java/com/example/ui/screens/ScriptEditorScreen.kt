package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.ActionType
import com.example.data.AppLanguage
import com.example.data.AutomationProfileEntity
import com.example.data.AutomationProfileWithSteps
import com.example.data.AutomationStepEntity
import com.example.data.ProfileMode
import com.example.data.RepeatMode
import com.example.ui.AppStrings
import com.example.ui.theme.LocalTapFlowColors
import com.example.ui.theme.MonoBadgeStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScriptEditorScreen(
    profileWithSteps: AutomationProfileWithSteps?,
    isServiceConnected: Boolean,
    strings: AppStrings,
    onBack: () -> Unit,
    onSave: (AutomationProfileEntity, List<AutomationStepEntity>) -> Unit,
    onLoadToOverlay: (AutomationProfileEntity, List<AutomationStepEntity>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dm = context.resources.displayMetrics
    val screenW = dm.widthPixels.toFloat().coerceAtLeast(480f)
    val screenH = dm.heightPixels.toFloat().coerceAtLeast(480f)
    val ext = LocalTapFlowColors.current
    val lang = strings.language

    var profile by remember(profileWithSteps?.profile?.id) {
        mutableStateOf(
            profileWithSteps?.profile ?: AutomationProfileEntity(name = strings.btnCreateNew)
        )
    }
    var steps by remember(profileWithSteps?.profile?.id) {
        mutableStateOf(profileWithSteps?.steps.orEmpty())
    }
    var selectedStepIndex by remember { mutableIntStateOf(0) }
    var showKeyPickerDialog by remember { mutableStateOf(false) }
    var editingStepIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(profileWithSteps) {
        if (profileWithSteps != null && profile.id == 0L) {
            profile = profileWithSteps.profile
            steps = profileWithSteps.steps
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = strings.editorTitle,
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = strings.btnBack,
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            onSave(profile, steps)
                            onBack()
                        },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .height(48.dp)
                            .testTag("save_script_button"),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.btnSave)
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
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
                    OutlinedTextField(
                        value = profile.name,
                        onValueChange = { profile = profile.copy(name = it) },
                        label = { Text(strings.fieldScriptName) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_name_input"),
                    )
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
                            Text(
                                text = strings.loopAndAntiDetectTitle,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                RepeatMode.entries.forEach { rMode ->
                                    FilterChip(
                                        selected = profile.repeatMode == rMode,
                                        onClick = { profile = profile.copy(repeatMode = rMode) },
                                        label = { Text(rMode.localizedName(lang)) },
                                    )
                                }
                            }

                            if (profile.repeatMode == RepeatMode.COUNT) {
                                NumericStepperRow(
                                    label = strings.loopCountLabel,
                                    value = profile.repeatCount,
                                    unit = strings.loopCountUnit,
                                    step = 10,
                                    min = 1,
                                    max = 10000,
                                    onValueChange = { profile = profile.copy(repeatCount = it) },
                                )
                            } else if (profile.repeatMode == RepeatMode.DURATION_SECONDS) {
                                NumericStepperRow(
                                    label = strings.durationLabel,
                                    value = profile.durationSeconds,
                                    unit = strings.durationUnit,
                                    step = 15,
                                    min = 5,
                                    max = 36000,
                                    onValueChange = { profile = profile.copy(durationSeconds = it) },
                                )
                            }

                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(strings.randomDelayLabel, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "0 – ${profile.randomDelayMaxMs} ms",
                                        style = MonoBadgeStyle,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = profile.randomDelayMaxMs.toFloat(),
                                    onValueChange = {
                                        profile = profile.copy(randomDelayMaxMs = it.roundToInt())
                                    },
                                    valueRange = 0f..300f,
                                )
                            }

                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(strings.randomOffsetLabel, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "±${profile.randomOffsetPx} px",
                                        style = MonoBadgeStyle,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = profile.randomOffsetPx.toFloat(),
                                    onValueChange = {
                                        profile = profile.copy(randomOffsetPx = it.roundToInt())
                                    },
                                    valueRange = 0f..20f,
                                )
                            }
                        }
                    }
                }

                if (profile.mode == ProfileMode.ACTION_SIMULATION) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FiberManualRecord,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = strings.simulationHintTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(
                                    text = strings.simulationHintDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (isServiceConnected) {
                                    Button(
                                        onClick = { onLoadToOverlay(profile, steps) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("editor_open_record_overlay_button"),
                                        shape = MaterialTheme.shapes.small,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FiberManualRecord,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(strings.btnRecordOnOverlay)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    CoordinateMiniMapCard(
                        steps = steps,
                        selectedIndex = selectedStepIndex,
                        screenWidth = screenW,
                        screenHeight = screenH,
                        strings = strings,
                        onUpdateSelectedCoord = { newX, newY ->
                            val idx = selectedStepIndex
                            if (idx in steps.indices && steps[idx].actionType.isCoordinateAction) {
                                steps = steps.mapIndexed { i, step ->
                                    if (i == idx) step.shiftedTo(newX, newY) else step
                                }
                            }
                        },
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = strings.stepListTitle(steps.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (isServiceConnected) {
                            OutlinedButton(
                                onClick = { onLoadToOverlay(profile, steps) },
                                modifier = Modifier.height(48.dp),
                            ) {
                                Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.btnLoadOverlay)
                            }
                        }
                    }
                }

                itemsIndexed(steps) { index, step ->
                    StepEditorCard(
                        index = index,
                        total = steps.size,
                        step = step,
                        isSelected = index == selectedStepIndex,
                        strings = strings,
                        onSelect = { selectedStepIndex = index },
                        onEditDetails = { editingStepIndex = index },
                        onAdjustDelay = { delta ->
                            steps = steps.mapIndexed { i, s ->
                                if (i == index) {
                                    s.copy(delayAfterMs = (s.delayAfterMs + delta).coerceIn(30L, 60000L))
                                } else s
                            }
                        },
                        onAdjustDuration = { delta ->
                            steps = steps.mapIndexed { i, s ->
                                if (i == index) {
                                    val updated = s.withHoldDuration(s.holdDurationMs + delta)
                                    if (s.actionType == ActionType.TAP && updated.holdDurationMs >= 380L) {
                                        updated.copy(actionType = ActionType.LONG_PRESS)
                                    } else if (s.actionType == ActionType.LONG_PRESS && updated.holdDurationMs < 380L) {
                                        updated.copy(actionType = ActionType.TAP)
                                    } else {
                                        updated
                                    }
                                } else s
                            }
                        },
                        onMoveUp = {
                            if (index > 0) {
                                val mutable = steps.toMutableList()
                                val item = mutable.removeAt(index)
                                mutable.add(index - 1, item)
                                steps = mutable
                                selectedStepIndex = index - 1
                            }
                        },
                        onMoveDown = {
                            if (index < steps.lastIndex) {
                                val mutable = steps.toMutableList()
                                val item = mutable.removeAt(index)
                                mutable.add(index + 1, item)
                                steps = mutable
                                selectedStepIndex = index + 1
                            }
                        },
                        onDelete = {
                            steps = steps.filterIndexed { i, _ -> i != index }
                            selectedStepIndex = selectedStepIndex.coerceAtMost((steps.size - 1).coerceAtLeast(0))
                        },
                    )
                }

                item {
                    Text(
                        text = strings.addActionTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val newStep = AutomationStepEntity(
                                    profileId = profile.id,
                                    orderIndex = steps.size,
                                    actionType = ActionType.TAP,
                                    label = "Tap ${steps.size + 1}",
                                    x = screenW / 2f,
                                    y = screenH / 2f,
                                    holdDurationMs = 50L,
                                    delayAfterMs = 350L,
                                )
                                steps = steps + newStep
                                selectedStepIndex = steps.lastIndex
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("add_tap_step_button"),
                        ) {
                            Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.addTapBtn)
                        }

                        OutlinedButton(
                            onClick = {
                                val newStep = AutomationStepEntity(
                                    profileId = profile.id,
                                    orderIndex = steps.size,
                                    actionType = ActionType.LONG_PRESS,
                                    label = "Hold ${steps.size + 1}",
                                    x = screenW / 2f,
                                    y = screenH / 2f,
                                    holdDurationMs = 700L,
                                    delayAfterMs = 400L,
                                )
                                steps = steps + newStep
                                selectedStepIndex = steps.lastIndex
                            },
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.addHoldBtn)
                        }

                        OutlinedButton(
                            onClick = {
                                val newStep = AutomationStepEntity(
                                    profileId = profile.id,
                                    orderIndex = steps.size,
                                    actionType = ActionType.SWIPE,
                                    label = "Swipe ${steps.size + 1}",
                                    x = screenW / 2f,
                                    y = screenH * 0.65f,
                                    endX = screenW / 2f,
                                    endY = screenH * 0.35f,
                                    holdDurationMs = 350L,
                                    delayAfterMs = 450L,
                                )
                                steps = steps + newStep
                                selectedStepIndex = steps.lastIndex
                            },
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Rounded.Gesture, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.addSwipeBtn)
                        }

                        OutlinedButton(
                            onClick = { showKeyPickerDialog = true },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("add_key_step_button"),
                        ) {
                            Icon(Icons.Rounded.Keyboard, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.addKeyBtn)
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    if (showKeyPickerDialog) {
        val keyTypes = listOf(
            ActionType.KEY_BACK,
            ActionType.KEY_HOME,
            ActionType.KEY_RECENTS,
            ActionType.KEY_NOTIFICATIONS,
        )
        AlertDialog(
            onDismissRequest = { showKeyPickerDialog = false },
            title = { Text(strings.pickSystemKeyTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    keyTypes.forEach { keyType ->
                        OutlinedButton(
                            onClick = {
                                val newStep = AutomationStepEntity(
                                    profileId = profile.id,
                                    orderIndex = steps.size,
                                    actionType = keyType,
                                    label = keyType.localizedName(lang),
                                    delayAfterMs = 500L,
                                )
                                steps = steps + newStep
                                selectedStepIndex = steps.lastIndex
                                showKeyPickerDialog = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(keyType.localizedName(lang))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showKeyPickerDialog = false }) { Text(strings.btnClose) }
            },
        )
    }

    val editIdx = editingStepIndex
    if (editIdx != null && editIdx in steps.indices) {
        StepDetailEditDialog(
            step = steps[editIdx],
            strings = strings,
            onDismiss = { editingStepIndex = null },
            onApply = { updated ->
                steps = steps.mapIndexed { i, s -> if (i == editIdx) updated else s }
                editingStepIndex = null
            },
        )
    }
}

@Composable
private fun CoordinateMiniMapCard(
    steps: List<AutomationStepEntity>,
    selectedIndex: Int,
    screenWidth: Float,
    screenHeight: Float,
    strings: AppStrings,
    onUpdateSelectedCoord: (Float, Float) -> Unit,
) {
    val ext = LocalTapFlowColors.current
    val primary = MaterialTheme.colorScheme.primary
    val activeGreen = ext.activeGreen
    val gridColor = ext.gridLine
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.cardBorder),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val mapRatio = (screenWidth / screenHeight).coerceIn(0.45f, 2.2f)
            val mapWidth = if (mapRatio > 1.1f) 168.dp else 120.dp
            Box(
                modifier = Modifier
                    .width(mapWidth)
                    .aspectRatio(mapRatio)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(screenWidth, screenHeight) {
                        detectTapGestures { offset ->
                            if (canvasSize.width > 0 && canvasSize.height > 0) {
                                val mappedX = (offset.x / canvasSize.width) * screenWidth
                                val mappedY = (offset.y / canvasSize.height) * screenHeight
                                onUpdateSelectedCoord(mappedX, mappedY)
                            }
                        }
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cols = 4
                    val rows = 6
                    for (c in 1 until cols) {
                        val x = size.width * (c / cols.toFloat())
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                    for (r in 1 until rows) {
                        val y = size.height * (r / rows.toFloat())
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }

                    steps.forEachIndexed { idx, step ->
                        if (step.actionType.isCoordinateAction) {
                            val sx = (step.x / screenWidth) * size.width
                            val sy = (step.y / screenHeight) * size.height
                            val isSel = idx == selectedIndex
                            val dotColor = if (isSel) activeGreen else primary

                            if (step.actionType == ActionType.MULTI_TOUCH) {
                                step.decodeMultiStrokes().forEach { stroke ->
                                    val pts = stroke.points
                                    if (pts.size == 1) {
                                        val px = (pts[0].first / screenWidth) * size.width
                                        val py = (pts[0].second / screenHeight) * size.height
                                        drawCircle(
                                            color = dotColor,
                                            radius = 6f,
                                            center = Offset(px, py),
                                            style = Stroke(width = 2.5f),
                                        )
                                    } else if (pts.size >= 2) {
                                        val path = Path().apply {
                                            moveTo(
                                                (pts[0].first / screenWidth) * size.width,
                                                (pts[0].second / screenHeight) * size.height,
                                            )
                                            for (k in 1 until pts.size) {
                                                lineTo(
                                                    (pts[k].first / screenWidth) * size.width,
                                                    (pts[k].second / screenHeight) * size.height,
                                                )
                                            }
                                        }
                                        drawPath(
                                            path = path,
                                            color = dotColor,
                                            style = Stroke(
                                                width = 3f,
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)),
                                            ),
                                        )
                                        drawCircle(
                                            color = dotColor.copy(alpha = 0.55f),
                                            radius = 6f,
                                            center = Offset(
                                                (pts.last().first / screenWidth) * size.width,
                                                (pts.last().second / screenHeight) * size.height,
                                            ),
                                        )
                                    }
                                }
                            } else if (step.actionType.isSwipeAction) {
                                val poly = step.decodePathPoints()
                                val ex = (step.endX / screenWidth) * size.width
                                val ey = (step.endY / screenHeight) * size.height
                                if (poly.size >= 2) {
                                    val path = Path().apply {
                                        val firstX = (poly[0].first / screenWidth) * size.width
                                        val firstY = (poly[0].second / screenHeight) * size.height
                                        moveTo(firstX, firstY)
                                        for (k in 1 until poly.size) {
                                            lineTo(
                                                (poly[k].first / screenWidth) * size.width,
                                                (poly[k].second / screenHeight) * size.height,
                                            )
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = dotColor,
                                        style = Stroke(
                                            width = 3f,
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)),
                                        ),
                                    )
                                } else {
                                    drawLine(
                                        color = dotColor,
                                        start = Offset(sx, sy),
                                        end = Offset(ex, ey),
                                        strokeWidth = 3f,
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)),
                                    )
                                }
                                drawCircle(
                                    color = dotColor.copy(alpha = 0.5f),
                                    radius = 7f,
                                    center = Offset(ex, ey),
                                )
                            }

                            drawCircle(
                                color = dotColor.copy(alpha = 0.25f),
                                radius = if (isSel) 15f else 11f,
                                center = Offset(sx, sy),
                            )
                            drawCircle(
                                color = dotColor,
                                radius = if (isSel) 9f else 6f,
                                center = Offset(sx, sy),
                                style = Stroke(width = 3f),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = strings.miniMapTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = strings.miniMapDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val selected = steps.getOrNull(selectedIndex)
                if (selected != null && selected.actionType.isCoordinateAction) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = "#${selectedIndex + 1}: X=${selected.x.toInt()}, Y=${selected.y.toInt()}",
                            style = MonoBadgeStyle,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepEditorCard(
    index: Int,
    total: Int,
    step: AutomationStepEntity,
    isSelected: Boolean,
    strings: AppStrings,
    onSelect: () -> Unit,
    onEditDetails: () -> Unit,
    onAdjustDelay: (Long) -> Unit,
    onAdjustDuration: (Long) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = LocalTapFlowColors.current
    val lang = strings.language
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else ext.cardBorder

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onSelect),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MonoBadgeStyle,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = step.actionType.localizedName(lang),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val subtitle = when {
                        step.actionType == ActionType.MULTI_TOUCH -> {
                            val fingerCount = step.decodeMultiStrokes().size.coerceAtLeast(2)
                            val fingerWord = if (lang == AppLanguage.EN) "fingers" else "ngón"
                            "$fingerCount $fingerWord • ${step.holdDurationMs}ms"
                        }
                        step.actionType.isSwipeAction -> {
                            val polyCount = step.decodePathPoints().size
                            val ptsTag = if (polyCount >= 2) {
                                val ptsWord = if (lang == AppLanguage.EN) "pts" else "điểm"
                                " • $polyCount $ptsWord"
                            } else ""
                            "(${step.x.toInt()}, ${step.y.toInt()}) → (${step.endX.toInt()}, ${step.endY.toInt()})$ptsTag • ${step.holdDurationMs}ms"
                        }
                        step.actionType.isCoordinateAction ->
                            "X=${step.x.toInt()}, Y=${step.y.toInt()} • ${strings.holdShortPrefix} ${step.holdDurationMs}ms"
                        else -> strings.systemKeySub
                    }
                    Text(
                        text = subtitle,
                        style = MonoBadgeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = null)
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = index < total - 1,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = strings.deleteDesc, tint = ext.stopRed)
                }
            }

            if (step.actionType.isCoordinateAction) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${strings.actionDurationPrefix}: ${step.holdDurationMs} ms",
                        style = MonoBadgeStyle,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { onAdjustDuration(-50L) },
                            modifier = Modifier.height(48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) { Text("-50ms") }
                        OutlinedButton(
                            onClick = { onAdjustDuration(50L) },
                            modifier = Modifier.height(48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) { Text("+50ms") }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${strings.delayAfterPrefix}: ${step.delayAfterMs} ms",
                    style = MonoBadgeStyle,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onAdjustDelay(-50L) },
                        modifier = Modifier.height(48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                    ) { Text("-50ms") }
                    OutlinedButton(
                        onClick = { onAdjustDelay(50L) },
                        modifier = Modifier.height(48.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                    ) { Text("+50ms") }
                    TextButton(
                        onClick = onEditDetails,
                        modifier = Modifier.height(48.dp),
                    ) { Text(strings.btnDetails) }
                }
            }
        }
    }
}

@Composable
private fun NumericStepperRow(
    label: String,
    value: Int,
    unit: String,
    step: Int,
    min: Int,
    max: Int,
    onValueChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = "$label: $value $unit", style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { onValueChange((value - step).coerceAtLeast(min)) },
                modifier = Modifier.height(48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) { Text("-$step") }
            OutlinedButton(
                onClick = { onValueChange((value + step).coerceAtMost(max)) },
                modifier = Modifier.height(48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) { Text("+$step") }
        }
    }
}

@Composable
private fun StepDetailEditDialog(
    step: AutomationStepEntity,
    strings: AppStrings,
    onDismiss: () -> Unit,
    onApply: (AutomationStepEntity) -> Unit,
) {
    var delayText by remember { mutableStateOf(step.delayAfterMs.toString()) }
    var holdText by remember { mutableStateOf(step.holdDurationMs.toString()) }
    var xText by remember { mutableStateOf(step.x.toInt().toString()) }
    var yText by remember { mutableStateOf(step.y.toInt().toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.stepDetailTitle(step.actionType.localizedName(strings.language))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = delayText,
                    onValueChange = { delayText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(strings.fieldDelayAfterMs) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                if (step.actionType.isCoordinateAction) {
                    OutlinedTextField(
                        value = holdText,
                        onValueChange = { holdText = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.fieldHoldDurationMs) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = xText,
                            onValueChange = { xText = it.filter { ch -> ch.isDigit() } },
                            label = { Text(strings.fieldCoordX) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = yText,
                            onValueChange = { yText = it.filter { ch -> ch.isDigit() } },
                            label = { Text(strings.fieldCoordY) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val delayVal = (delayText.toLongOrNull() ?: step.delayAfterMs).coerceIn(30L, 60000L)
                    val holdVal = (holdText.toLongOrNull() ?: step.holdDurationMs).coerceIn(20L, 60000L)
                    val xVal = (xText.toFloatOrNull() ?: step.x).coerceAtLeast(1f)
                    val yVal = (yText.toFloatOrNull() ?: step.y).coerceAtLeast(1f)
                    onApply(
                        step.shiftedTo(xVal, yVal)
                            .withHoldDuration(holdVal)
                            .copy(delayAfterMs = delayVal)
                    )
                },
            ) { Text(strings.btnApply) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.btnCancel) }
        },
    )
}
