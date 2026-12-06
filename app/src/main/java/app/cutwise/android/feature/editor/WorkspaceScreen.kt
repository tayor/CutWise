package app.cutwise.android.feature.editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cutwise.android.R
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutOrientationBias
import app.cutwise.android.core.model.CutTopology
import app.cutwise.android.core.model.DimensionParser
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.ScrapPolicy
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.core.solver.CostCalculator
import app.cutwise.android.ui.components.DimensionTextField
import app.cutwise.android.ui.theme.MonoDimensionMedium
import app.cutwise.android.ui.theme.MonoDimensionSmall
import kotlin.math.roundToLong
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkspaceScreen(
    viewModel: WorkspaceViewModel,
    onBack: () -> Unit,
    onOpenResults: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val project = state.project
    val group = state.selectedGroup
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var editingPart by remember { mutableStateOf<PartItem?>(null) }
    var showAddPart by remember { mutableStateOf(false) }
    var editingStock by remember { mutableStateOf<StockItem?>(null) }
    var showAddStock by remember { mutableStateOf(false) }
    var showAddGroup by remember { mutableStateOf(false) }
    var showSaveQuickCalcDialog by remember { mutableStateOf(false) }
    var unitMenuExpanded by remember { mutableStateOf(false) }
    var pendingCsvExport by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let(viewModel::importPartsCsv)
        }
    }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        val csv = pendingCsvExport
        pendingCsvExport = null
        if (uri != null && csv != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) }
            }.onSuccess { viewModel.notifyMessage("Parts CSV exported") }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("workspace_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = project?.name ?: "Workspace",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (group != null) {
                            Text(
                                text = "${group.materialKey} • ${group.cutMode.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (project?.isQuickCalc == true) {
                        IconButton(onClick = { showSaveQuickCalcDialog = true }) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = "Save Quick Calc as Project")
                        }
                    }
                    if (state.activeSolution != null) {
                        AssistChip(
                            onClick = onOpenResults,
                            label = { Text("Blueprint") },
                            leadingIcon = { Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .testTag("open_results_chip")
                        )
                    }
                    if (project != null) {
                        Box {
                            AssistChip(
                                onClick = { unitMenuExpanded = true },
                                label = { Text(project.unitSystem.shortLabel, style = MonoDimensionSmall) },
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            DropdownMenu(expanded = unitMenuExpanded, onDismissRequest = { unitMenuExpanded = false }) {
                                UnitSystem.entries.forEach { u ->
                                    DropdownMenuItem(
                                        text = { Text(u.displayName) },
                                        onClick = {
                                            unitMenuExpanded = false
                                            viewModel.updateProjectUnit(u)
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.runOptimization(onOpenResults) },
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                text = { Text(stringResource(R.string.action_optimize)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("optimize_fab")
            )
        }
    ) { innerPadding ->
        if (project == null || group == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("Loading project...")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Material Group Switcher Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.groups.forEach { g ->
                    FilterChip(
                        selected = g.id == group.id,
                        onClick = { viewModel.selectGroup(g.id) },
                        label = {
                            Text(
                                text = "${g.name} (${if (g.cutMode == CutMode.SHEET_2D) "2D" else "1D"})",
                                maxLines = 1
                            )
                        }
                    )
                }
                AssistChip(
                    onClick = { showAddGroup = true },
                    label = { Text("+ Material") },
                    modifier = Modifier.testTag("add_material_group_chip")
                )
            }

            // Staleness warning banner if inputs changed after last cut plan
            if (state.isSolutionStale) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Inputs modified since last cut plan",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.runOptimization(onOpenResults) }) {
                            Text("Re-optimize")
                        }
                    }
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Parts (${state.parts.sumOf { if (it.enabled) it.quantity else 0 }})") },
                    modifier = Modifier.testTag("tab_parts")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Stock (${state.stocks.size})") },
                    modifier = Modifier.testTag("tab_stock")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Options") },
                    modifier = Modifier.testTag("tab_options")
                )
            }

            when (selectedTab) {
                0 -> PartsTabContent(
                    project = project,
                    group = group,
                    parts = state.parts,
                    stocks = state.stocks,
                    matchingOffcuts = state.matchingOffcuts,
                    onAddPart = { showAddPart = true },
                    onEditPart = { editingPart = it },
                    onToggleEnabled = viewModel::togglePartEnabled,
                    onDuplicatePart = viewModel::duplicatePart,
                    onDeletePart = viewModel::deletePart,
                    onImportCsv = { csvImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*", "*/*")) },
                    onExportCsv = {
                        viewModel.buildExportPartsCsv()?.let { csv ->
                            pendingCsvExport = csv
                            csvExportLauncher.launch("${group.name.replace(' ', '_')}_parts.csv")
                        }
                    }
                )
                1 -> StockTabContent(
                    project = project,
                    group = group,
                    stocks = state.stocks,
                    matchingOffcuts = state.matchingOffcuts,
                    onAddStock = { showAddStock = true },
                    onEditStock = { editingStock = it },
                    onDeleteStock = viewModel::deleteStock,
                    onToggleUseOffcuts = { enabled ->
                        viewModel.updateMaterialGroup(group.copy(useOffcutInventory = enabled))
                    }
                )
                2 -> OptionsTabContent(
                    project = project,
                    group = group,
                    canDeleteGroup = state.groups.size > 1,
                    onUpdateGroup = viewModel::updateMaterialGroup,
                    onDeleteGroup = { viewModel.deleteMaterialGroup(group) }
                )
            }
        }
    }

    // Dialogs
    if (project != null && group != null) {
        if (showAddPart || editingPart != null) {
            PartEditorDialog(
                initial = editingPart,
                group = group,
                unitSystem = project.unitSystem,
                imperialPrecision = project.imperialPrecision,
                nextColorIndex = state.parts.size,
                onDismiss = {
                    showAddPart = false
                    editingPart = null
                },
                onSave = { part, addAnother ->
                    viewModel.savePart(part)
                    if (!addAnother) {
                        showAddPart = false
                        editingPart = null
                    }
                }
            )
        }

        if (showAddStock || editingStock != null) {
            StockEditorDialog(
                initial = editingStock,
                group = group,
                unitSystem = project.unitSystem,
                imperialPrecision = project.imperialPrecision,
                currencySymbol = project.currencySymbol,
                onDismiss = {
                    showAddStock = false
                    editingStock = null
                },
                onSave = { stock ->
                    viewModel.saveStock(stock)
                    showAddStock = false
                    editingStock = null
                }
            )
        }

        if (showAddGroup) {
            AddMaterialGroupDialog(
                unitSystem = project.unitSystem,
                imperialPrecision = project.imperialPrecision,
                onDismiss = { showAddGroup = false },
                onCreate = { name, matKey, thickTicks, mode ->
                    showAddGroup = false
                    viewModel.addMaterialGroup(name, matKey, thickTicks, mode)
                }
            )
        }
    }

    if (showSaveQuickCalcDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveQuickCalcDialog = false },
            title = { Text("Save Quick Calc as Project") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSaveQuickCalcDialog = false
                    viewModel.promoteQuickCalc(newName)
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveQuickCalcDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Live Asynchronous Optimization Progress Dialog
    if (state.isSolving) {
        val prog = state.solverProgress
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Optimizing Cut Layout") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (prog != null && prog.totalSteps > 0) {
                        LinearProgressIndicator(
                            progress = { (prog.completedSteps.toFloat() / prog.totalSteps.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(prog.statusMessage, style = MonoDimensionSmall)
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Evaluating heuristics...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::cancelOptimization) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PartsTabContent(
    project: Project,
    group: MaterialGroup,
    parts: List<PartItem>,
    stocks: List<StockItem>,
    matchingOffcuts: List<app.cutwise.android.core.model.OffcutInventoryItem>,
    onAddPart: () -> Unit,
    onEditPart: (PartItem) -> Unit,
    onToggleEnabled: (PartItem) -> Unit,
    onDuplicatePart: (PartItem) -> Unit,
    onDeletePart: (PartItem) -> Unit,
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onAddPart,
                modifier = Modifier
                    .weight(1f)
                    .testTag("add_part_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add Part")
            }
            OutlinedButton(onClick = onImportCsv, modifier = Modifier.testTag("import_csv_button")) {
                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("CSV")
            }
            if (parts.isNotEmpty()) {
                IconButton(onClick = onExportCsv) {
                    Icon(Icons.Default.FileUpload, contentDescription = "Export Parts CSV")
                }
            }
        }

        if (parts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Straighten, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("No parts added yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Tap Add Part or import a CSV cut list from SketchUp, FreeCAD, or a spreadsheet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(parts, key = { it.id }) { part ->
                    val warning = remember(part, group, stocks, matchingOffcuts) {
                        CostCalculator.getOversizedWarning(part, group, stocks, matchingOffcuts, project.unitSystem, project.imperialPrecision)
                    }
                    PartRowCard(
                        part = part,
                        group = group,
                        project = project,
                        warning = warning,
                        onClick = { onEditPart(part) },
                        onToggleEnabled = { onToggleEnabled(part) },
                        onDuplicate = { onDuplicatePart(part) },
                        onDelete = { onDeletePart(part) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PartRowCard(
    part: PartItem,
    group: MaterialGroup,
    project: Project,
    warning: String?,
    onClick: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val swatchColor = remember(part.colorHex) {
        runCatching { Color(android.graphics.Color.parseColor(part.colorHex)) }.getOrDefault(Color(0xFFDCEBFA))
    }
    val dimText = if (group.cutMode == CutMode.SHEET_2D) {
        UnitFormatter.formatDimensions2D(part.width, part.height, project.unitSystem, project.imperialPrecision)
    } else {
        UnitFormatter.format(part.width, project.unitSystem, project.imperialPrecision)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("part_card_${part.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (part.enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        border = BorderStroke(
            width = if (warning != null) 1.5.dp else 1.dp,
            color = if (warning != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = part.label,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = "×${part.quantity}",
                                style = MonoDimensionSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(text = dimText, style = MonoDimensionMedium)
                    val meta = buildList {
                        if (group.cutMode == CutMode.SHEET_2D && part.grainLock != GrainLock.NONE) add(part.grainLock.label)
                        if (group.cutMode == CutMode.SHEET_2D && part.bandedEdgeCount > 0) add("Band ${part.bandedEdgeCount}E")
                        if (group.cutMode == CutMode.LINEAR_1D && part.angleNote.isNotBlank()) add(part.angleNote)
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(checked = part.enabled, onCheckedChange = { onToggleEnabled() })
                IconButton(onClick = onDuplicate) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.cd_duplicate), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                }
            }
            if (warning != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun StockTabContent(
    project: Project,
    group: MaterialGroup,
    stocks: List<StockItem>,
    matchingOffcuts: List<app.cutwise.android.core.model.OffcutInventoryItem>,
    onAddStock: () -> Unit,
    onEditStock: (StockItem) -> Unit,
    onDeleteStock: (StockItem) -> Unit,
    onToggleUseOffcuts: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include Matching Workshop Offcuts", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${matchingOffcuts.sumOf { it.quantity }} matching ${group.materialKey} offcut(s) in Inventory",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = group.useOffcutInventory,
                        onCheckedChange = onToggleUseOffcuts,
                        modifier = Modifier.testTag("toggle_use_offcuts")
                    )
                }
            }
        }

        item {
            Button(
                onClick = onAddStock,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_stock_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (group.cutMode == CutMode.SHEET_2D) "Add Stock Sheet" else "Add Linear Stock Bar")
            }
        }

        items(stocks, key = { it.id }) { stock ->
            val dim = if (group.cutMode == CutMode.SHEET_2D) {
                UnitFormatter.formatDimensions2D(stock.width, stock.height, project.unitSystem, project.imperialPrecision)
            } else {
                UnitFormatter.format(stock.width, project.unitSystem, project.imperialPrecision)
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEditStock(stock) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stock.label, style = MaterialTheme.typography.titleSmall)
                        Text(dim, style = MonoDimensionMedium)
                        val qtyLabel = stock.quantity?.let { "Qty: $it" } ?: "Unlimited"
                        val priceLabel = if (stock.unitCostCents > 0L) {
                            " • ${UnitFormatter.formatCurrency(stock.unitCostCents, project.currencySymbol)} ea"
                        } else ""
                        Text(
                            text = "$qtyLabel$priceLabel${if (stock.applyTrim) " • Trimmed" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onDeleteStock(stock) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionsTabContent(
    project: Project,
    group: MaterialGroup,
    canDeleteGroup: Boolean,
    onUpdateGroup: (MaterialGroup) -> Unit,
    onDeleteGroup: () -> Unit
) {
    val unit = project.unitSystem
    val prec = project.imperialPrecision

    var kerfText by remember(group.id, unit) {
        mutableStateOf(UnitFormatter.format(group.kerf, unit, prec, false))
    }
    var trimText by remember(group.id, unit) {
        mutableStateOf(UnitFormatter.format(group.trimLeft, unit, prec, false))
    }
    var minOffWText by remember(group.id, unit) {
        mutableStateOf(UnitFormatter.format(group.minUsableOffcutWidth, unit, prec, false))
    }
    var minOffHText by remember(group.id, unit) {
        mutableStateOf(UnitFormatter.format(group.minUsableOffcutHeight, unit, prec, false))
    }
    var bandThickText by remember(group.id, unit) {
        mutableStateOf(UnitFormatter.format(group.edgeBandingThickness, unit, prec, false))
    }
    var bandCostText by remember(group.id) {
        mutableStateOf(String.format(Locale.US, "%.2f", group.edgeBandingCostPerMeterCents / 100.0))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Saw Blade & Squaring Trim", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                DimensionTextField(
                    value = kerfText,
                    onValueChange = {
                        kerfText = it
                        DimensionParser.parseOrNull(it, unit)?.let { parsed ->
                            if (parsed.isNonNegative) onUpdateGroup(group.copy(kerfTicks = parsed.ticks))
                        }
                    },
                    label = "Saw Blade Kerf",
                    unitSystem = unit,
                    imperialPrecision = prec,
                    allowZero = true,
                    testTagName = "options_kerf_input"
                )
                DimensionTextField(
                    value = trimText,
                    onValueChange = {
                        trimText = it
                        DimensionParser.parseOrNull(it, unit)?.let { parsed ->
                            if (parsed.isNonNegative) {
                                onUpdateGroup(
                                    group.copy(
                                        trimLeftTicks = parsed.ticks,
                                        trimRightTicks = parsed.ticks,
                                        trimTopTicks = if (group.cutMode == CutMode.SHEET_2D) parsed.ticks else 0L,
                                        trimBottomTicks = if (group.cutMode == CutMode.SHEET_2D) parsed.ticks else 0L
                                    )
                                )
                            }
                        }
                    },
                    label = if (group.cutMode == CutMode.SHEET_2D) "Edge Squaring Trim (All 4 Sides)" else "End Trim Allowance (Both Ends)",
                    unitSystem = unit,
                    imperialPrecision = prec,
                    allowZero = true,
                    testTagName = "options_trim_input"
                )
            }
        }

        if (group.cutMode == CutMode.SHEET_2D) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Cutting Topology", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    CutTopology.entries.forEach { topo ->
                        val selected = group.topology == topo
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onUpdateGroup(group.copy(topology = topo)) }
                                .testTag("topology_${topo.name.lowercase()}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(topo.label, style = MaterialTheme.typography.titleSmall)
                                Text(topo.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    if (group.topology == CutTopology.GUILLOTINE) {
                        Text("Guillotine Cut Orientation Bias", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CutOrientationBias.entries.forEach { b ->
                                FilterChip(
                                    selected = group.cutOrientationBias == b,
                                    onClick = { onUpdateGroup(group.copy(cutOrientationBias = b)) },
                                    label = { Text(b.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Offcut Policy & Remnant Threshold", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScrapPolicy.entries.forEach { pol ->
                        FilterChip(
                            selected = group.scrapPolicy == pol,
                            onClick = { onUpdateGroup(group.copy(scrapPolicy = pol)) },
                            label = { Text(pol.label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DimensionTextField(
                        value = minOffWText,
                        onValueChange = {
                            minOffWText = it
                            DimensionParser.parseOrNull(it, unit)?.let { p ->
                                if (p.isNonNegative) onUpdateGroup(group.copy(minUsableOffcutWidthTicks = p.ticks))
                            }
                        },
                        label = if (group.cutMode == CutMode.SHEET_2D) "Min Offcut W" else "Min Offcut Len",
                        unitSystem = unit,
                        imperialPrecision = prec,
                        allowZero = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (group.cutMode == CutMode.SHEET_2D) {
                        DimensionTextField(
                            value = minOffHText,
                            onValueChange = {
                                minOffHText = it
                                DimensionParser.parseOrNull(it, unit)?.let { p ->
                                    if (p.isNonNegative) onUpdateGroup(group.copy(minUsableOffcutHeightTicks = p.ticks))
                                }
                            },
                            label = "Min Offcut H",
                            unitSystem = unit,
                            imperialPrecision = prec,
                            allowZero = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (group.cutMode == CutMode.SHEET_2D) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Edge Banding & Auto-Deduction", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Deduct Banding Thickness from Cut Size", style = MaterialTheme.typography.bodyMedium)
                            Text("Computes smaller cut dimension while keeping finished size", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = group.deductEdgeBanding,
                            onCheckedChange = { onUpdateGroup(group.copy(deductEdgeBanding = it)) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DimensionTextField(
                            value = bandThickText,
                            onValueChange = {
                                bandThickText = it
                                DimensionParser.parseOrNull(it, unit)?.let { p ->
                                    if (p.isNonNegative) onUpdateGroup(group.copy(edgeBandingThicknessTicks = p.ticks))
                                }
                            },
                            label = "Banding Thick",
                            unitSystem = unit,
                            imperialPrecision = prec,
                            allowZero = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = bandCostText,
                            onValueChange = {
                                bandCostText = it
                                val cents = ((it.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().coerceAtLeast(0L)
                                onUpdateGroup(group.copy(edgeBandingCostPerMeterCents = cents))
                            },
                            label = { Text("Cost/m (${project.currencySymbol})") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (canDeleteGroup) {
            OutlinedButton(
                onClick = onDeleteGroup,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(6.dp))
                Text("Remove This Material Group", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
