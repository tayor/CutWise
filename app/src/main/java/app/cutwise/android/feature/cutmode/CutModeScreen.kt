package app.cutwise.android.feature.cutmode

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cutwise.android.R
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutStep
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.Remnant
import app.cutwise.android.core.model.SolutionSheet
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.feature.editor.WorkspaceViewModel
import app.cutwise.android.ui.components.BlueprintCanvas
import app.cutwise.android.ui.components.BlueprintOverlayState
import app.cutwise.android.ui.theme.MonoDimensionLarge
import app.cutwise.android.ui.theme.MonoDimensionMedium
import app.cutwise.android.ui.theme.MonoDimensionSmall

/**
 * Full-screen Workshop Execution ("Cut Mode") screen designed for standing at the saw.
 * Features FLAG_KEEP_SCREEN_ON wake-lock, step-by-step guillotine cut highlighter,
 * identical fence-setting grouping badges, tap-to-check-off cuts & parts persisted in Room,
 * and closed-loop Commit Cuts & Update Offcut Inventory workflow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CutModeScreen(
    viewModel: WorkspaceViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val project = state.project
    val group = state.selectedGroup
    val solution = state.activeSolution
    val candidate = solution?.activeCandidate
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var keepAwake by remember(state.settings.keepScreenAwakeInCutMode) {
        mutableStateOf(state.settings.keepScreenAwakeInCutMode)
    }
    var selectedSheetIdx by remember { mutableIntStateOf(0) }
    var activeStepIdx by remember(selectedSheetIdx) { mutableIntStateOf(0) }
    var showPartsChecklistTab by remember { mutableStateOf(false) }
    var showCommitDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    // Apply FLAG_KEEP_SCREEN_ON cleanly while Cut Mode is open
    DisposableEffect(keepAwake) {
        val window = (context as? Activity)?.window
        if (keepAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("cutmode_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                title = {
                    Column {
                        Text("Workshop Cut Mode", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (candidate != null) {
                            val totalParts = candidate.sheets.sumOf { it.placedParts.size }
                            val doneParts = candidate.sheets.sumOf { s -> s.placedParts.count { it.isCut } }
                            Text(
                                text = "$doneParts / $totalParts parts cut",
                                style = MonoDimensionSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                },
                actions = {
                    IconToggleButton(
                        checked = keepAwake,
                        onCheckedChange = { keepAwake = it },
                        modifier = Modifier.testTag("wake_lock_toggle")
                    ) {
                        Icon(
                            Icons.Default.WbSunny,
                            contentDescription = stringResource(R.string.cd_wake_lock),
                            tint = if (keepAwake) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { showCommitDialog = true },
                        modifier = Modifier.testTag("commit_inventory_button")
                    ) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (solution?.isCommittedToInventory == true) "Committed" else "Finish")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        if (project == null || group == null || candidate == null || candidate.sheets.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("No cuts to execute.")
            }
            return@Scaffold
        }

        val currentSheet = candidate.sheets.getOrNull(selectedSheetIdx) ?: candidate.sheets.first()
        val steps = currentSheet.cutSteps
        val safeStepIdx = if (steps.isEmpty()) 0 else activeStepIdx.coerceIn(0, steps.lastIndex)
        val activeStep: CutStep? = if (!showPartsChecklistTab && steps.isNotEmpty()) steps[safeStepIdx] else null

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideScreen = maxWidth >= 720.dp

            if (isWideScreen) {
                // Adaptive Tablet Dual-Pane Layout: Blueprint left, Cut Navigator right
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.weight(1.2f).fillMaxHeight()) {
                        SheetSelectorRow(candidate.sheets, selectedSheetIdx, group.cutMode) {
                            selectedSheetIdx = it
                        }
                        BlueprintCanvas(
                            sheet = currentSheet,
                            unitSystem = project.unitSystem,
                            imperialPrecision = project.imperialPrecision,
                            overlays = BlueprintOverlayState(),
                            activeCutStep = activeStep,
                            onPartTapped = { p -> viewModel.togglePartCutStatus(currentSheet.sheetIndex, p.instanceId) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Surface(
                        tonalElevation = 2.dp,
                        modifier = Modifier.weight(0.8f).fillMaxHeight()
                    ) {
                        CutControlPanel(
                            project = project,
                            sheet = currentSheet,
                            safeStepIdx = safeStepIdx,
                            showPartsTab = showPartsChecklistTab,
                            onToggleTab = { showPartsChecklistTab = it },
                            onSelectStep = { activeStepIdx = it },
                            onToggleCutStep = { stepNo, done -> viewModel.toggleCutStepDone(currentSheet.sheetIndex, stepNo, done) },
                            onTogglePartCut = { instId -> viewModel.togglePartCutStatus(currentSheet.sheetIndex, instId) }
                        )
                    }
                }
            } else {
                // Handheld Phone Layout: Blueprint top, Active Cut Banner + Controls bottom
                Column(modifier = Modifier.fillMaxSize()) {
                    SheetSelectorRow(candidate.sheets, selectedSheetIdx, group.cutMode) {
                        selectedSheetIdx = it
                    }
                    BlueprintCanvas(
                        sheet = currentSheet,
                        unitSystem = project.unitSystem,
                        imperialPrecision = project.imperialPrecision,
                        overlays = BlueprintOverlayState(),
                        activeCutStep = activeStep,
                        onPartTapped = { p -> viewModel.togglePartCutStatus(currentSheet.sheetIndex, p.instanceId) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.54f)
                    )
                    Surface(
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.46f)
                    ) {
                        CutControlPanel(
                            project = project,
                            sheet = currentSheet,
                            safeStepIdx = safeStepIdx,
                            showPartsTab = showPartsChecklistTab,
                            onToggleTab = { showPartsChecklistTab = it },
                            onSelectStep = { activeStepIdx = it },
                            onToggleCutStep = { stepNo, done -> viewModel.toggleCutStepDone(currentSheet.sheetIndex, stepNo, done) },
                            onTogglePartCut = { instId -> viewModel.togglePartCutStatus(currentSheet.sheetIndex, instId) }
                        )
                    }
                }
            }
        }

        if (showCommitDialog) {
            CommitInventoryDialog(
                project = project,
                cutMode = group.cutMode,
                sheets = candidate.sheets,
                alreadyCommitted = solution.isCommittedToInventory,
                onDismiss = { showCommitDialog = false },
                onCommit = { selectedRemnants, location ->
                    showCommitDialog = false
                    viewModel.commitCutsToInventory(selectedRemnants, location) { }
                }
            )
        }
    }
}

@Composable
private fun SheetSelectorRow(
    sheets: List<SolutionSheet>,
    selectedIdx: Int,
    cutMode: CutMode,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        sheets.forEachIndexed { idx, s ->
            val cutParts = s.placedParts.count { it.isCut }
            val prefix = if (s.isOffcut) s.offcutCode ?: "Scrap" else if (cutMode == CutMode.SHEET_2D) "Sheet #${idx + 1}" else "Bar #${idx + 1}"
            FilterChip(
                selected = idx == selectedIdx,
                onClick = { onSelect(idx) },
                label = { Text("$prefix ($cutParts/${s.placedParts.size})", style = MonoDimensionSmall) }
            )
        }
    }
}

@Composable
private fun CutControlPanel(
    project: Project,
    sheet: SolutionSheet,
    safeStepIdx: Int,
    showPartsTab: Boolean,
    onToggleTab: (Boolean) -> Unit,
    onSelectStep: (Int) -> Unit,
    onToggleCutStep: (Int, Boolean?) -> Unit,
    onTogglePartCut: (String) -> Unit
) {
    val steps = sheet.cutSteps
    val activeStep = steps.getOrNull(safeStepIdx)

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showPartsTab,
                onClick = { onToggleTab(false) },
                label = { Text("Cut Steps (${steps.count { it.isDone }}/${steps.size})") }
            )
            FilterChip(
                selected = showPartsTab,
                onClick = { onToggleTab(true) },
                label = { Text("Parts Check-Off (${sheet.placedParts.count { it.isCut }}/${sheet.placedParts.size})") }
            )
        }

        Spacer(Modifier.height(8.dp))

        if (!showPartsTab && activeStep != null) {
            // Active Cut Callout Card
            val fenceGroupCount = if (activeStep.fenceGroupKey.isNotBlank()) {
                steps.count { it.fenceGroupKey == activeStep.fenceGroupKey }
            } else 1
            val fenceStr = UnitFormatter.format(FixedLength(activeStep.fenceMeasureTicks), project.unitSystem, project.imperialPrecision)

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CUT #${activeStep.stepNumber} of ${steps.size}",
                            style = MonoDimensionSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (fenceGroupCount > 1) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondary,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "Keep fence at $fenceStr — $fenceGroupCount cuts",
                                    style = MonoDimensionSmall,
                                    color = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = activeStep.description,
                        style = MonoDimensionLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Large glove-friendly Prev / Done & Next / Next Controls (>= 48dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = safeStepIdx > 0,
                    onClick = { onSelectStep(safeStepIdx - 1) },
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous cut")
                }
                Button(
                    onClick = {
                        onToggleCutStep(activeStep.stepNumber, true)
                        if (safeStepIdx < steps.lastIndex) onSelectStep(safeStepIdx + 1)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("mark_cut_done_next_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (safeStepIdx < steps.lastIndex) "Done & Next Cut" else "Mark Final Cut Done")
                }
                OutlinedButton(
                    enabled = safeStepIdx < steps.lastIndex,
                    onClick = { onSelectStep(safeStepIdx + 1) },
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next cut")
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(steps, key = { it.stepNumber }) { step ->
                    val isSelected = step.stepNumber == activeStep.stepNumber
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectStep(steps.indexOf(step)) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onToggleCutStep(step.stepNumber, null) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (step.isDone) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = "Toggle cut step done",
                                    tint = if (step.isDone) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "#${step.stepNumber}  ${step.description}",
                                style = MonoDimensionSmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        } else {
            // Parts Check-Off List (also used in Nested Freeform mode where there are no guillotine cuts)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(sheet.placedParts, key = { it.instanceId }) { part ->
                    val dims = if (sheet.cutMode == CutMode.SHEET_2D.name) {
                        UnitFormatter.formatDimensions2D(FixedLength(part.widthTicks), FixedLength(part.heightTicks), project.unitSystem, project.imperialPrecision)
                    } else {
                        UnitFormatter.format(FixedLength(part.widthTicks), project.unitSystem, project.imperialPrecision)
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (part.isCut) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onTogglePartCut(part.instanceId) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (part.isCut) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (part.isCut) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${part.label} (${part.partCode})", style = MaterialTheme.typography.titleSmall)
                                Text(dims, style = MonoDimensionSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommitInventoryDialog(
    project: Project,
    cutMode: CutMode,
    sheets: List<SolutionSheet>,
    alreadyCommitted: Boolean,
    onDismiss: () -> Unit,
    onCommit: (List<Pair<Int, Remnant>>, String) -> Unit
) {
    val consumedOffcuts = remember(sheets) { sheets.filter { it.isOffcut } }
    val usableRemnants = remember(sheets) {
        sheets.flatMap { s -> s.remnants.filter { it.isUsable && it.savedToInventoryId == null }.map { s.sheetIndex to it } }
    }
    val selectedMap = remember(usableRemnants) {
        mutableStateMapOf<String, Boolean>().apply {
            usableRemnants.forEach { (_, r) -> put(r.id, true) }
        }
    }
    var locationNote by remember { mutableStateOf("From ${project.name}") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Finish & Update Offcut Inventory") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (alreadyCommitted) {
                    Text(
                        text = "This cut plan was already committed to your Offcut Inventory.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    if (consumedOffcuts.isNotEmpty()) {
                        Text(
                            text = "Offcuts to Decrement (${consumedOffcuts.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        consumedOffcuts.forEach { s ->
                            Text("• ${s.sourceName}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (usableRemnants.isNotEmpty()) {
                        Text(
                            text = "Save Reusable Remnants (${usableRemnants.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        usableRemnants.forEach { (sheetIdx, rem) ->
                            val dims = if (cutMode == CutMode.SHEET_2D) {
                                UnitFormatter.formatDimensions2D(FixedLength(rem.widthTicks), FixedLength(rem.heightTicks), project.unitSystem, project.imperialPrecision)
                            } else {
                                UnitFormatter.format(FixedLength(rem.widthTicks), project.unitSystem, project.imperialPrecision)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedMap[rem.id] = !(selectedMap[rem.id] ?: false) }
                            ) {
                                Checkbox(
                                    checked = selectedMap[rem.id] ?: false,
                                    onCheckedChange = { selectedMap[rem.id] = it }
                                )
                                Column {
                                    Text(dims, style = MonoDimensionMedium)
                                    Text("From Sheet #${sheetIdx + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = locationNote,
                            onValueChange = { locationNote = it },
                            label = { Text("Storage Location Note") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (consumedOffcuts.isEmpty()) {
                        Text(
                            text = "No reusable remnants met the minimum offcut threshold and no inventory scraps were consumed.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!alreadyCommitted) {
                Button(
                    onClick = {
                        val chosen = usableRemnants.filter { (_, r) -> selectedMap[r.id] == true }
                        onCommit(chosen, locationNote)
                    },
                    modifier = Modifier.testTag("confirm_commit_inventory_button")
                ) {
                    Text("Commit to Inventory")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
