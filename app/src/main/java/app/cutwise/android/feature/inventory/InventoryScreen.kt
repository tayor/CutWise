package app.cutwise.android.feature.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cutwise.android.R
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.DimensionParser
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.preferences.WorkshopSettings
import app.cutwise.android.ui.components.DimensionTextField
import app.cutwise.android.ui.theme.MonoDimensionMedium
import app.cutwise.android.ui.theme.MonoDimensionSmall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    viewModel: InventoryViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editingItem by remember { mutableStateOf<OffcutInventoryItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val grouped = remember(state.offcuts) {
        state.offcuts.groupBy { "${it.materialKey} • ${UnitFormatter.format(it.thickness, state.settings.defaultUnitSystem, state.settings.defaultImperialPrecision)}" }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Offcut Inventory", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${state.offcuts.sumOf { it.quantity }} scrap piece(s) ready to reuse",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add Offcut") },
                modifier = Modifier.testTag("add_offcut_fab")
            )
        }
    ) { innerPadding ->
        if (state.offcuts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Inventory2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Text("No garage offcuts logged yet", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Add leftover sheet or lumber scraps here. CutWise prioritizes matching offcuts first before buying full stock.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                grouped.forEach { (header, items) ->
                    item(key = "header_$header") {
                        Text(
                            text = header,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(items, key = { it.id }) { offcut ->
                        OffcutCard(
                            item = offcut,
                            settings = state.settings,
                            onEdit = { editingItem = offcut },
                            onIncrement = { viewModel.adjustQuantity(offcut, +1) },
                            onDecrement = { viewModel.adjustQuantity(offcut, -1) },
                            onDelete = { viewModel.deleteOffcut(offcut.id) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog || editingItem != null) {
        OffcutEditorDialog(
            initial = editingItem,
            settings = state.settings,
            onDismiss = {
                showAddDialog = false
                editingItem = null
            },
            onSave = { matKey, thickTicks, mode, wTicks, hTicks, qty, grain, loc ->
                val cur = editingItem
                viewModel.saveOffcut(
                    id = cur?.id ?: 0L,
                    existingCode = cur?.code.orEmpty(),
                    materialKey = matKey,
                    thicknessTicks = thickTicks,
                    cutMode = mode,
                    widthTicks = wTicks,
                    heightTicks = hTicks,
                    quantity = qty,
                    grainAxis = grain,
                    locationNote = loc
                )
                showAddDialog = false
                editingItem = null
            }
        )
    }
}

@Composable
private fun OffcutCard(
    item: OffcutInventoryItem,
    settings: WorkshopSettings,
    onEdit: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onDelete: () -> Unit
) {
    val dims = if (item.cutMode == CutMode.SHEET_2D) {
        UnitFormatter.formatDimensions2D(item.width, item.height, settings.defaultUnitSystem, settings.defaultImperialPrecision)
    } else {
        UnitFormatter.format(item.width, settings.defaultUnitSystem, settings.defaultImperialPrecision)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = item.code,
                            style = MonoDimensionSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = if (item.cutMode == CutMode.SHEET_2D) "2D Sheet" else "1D Bar",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(text = dims, style = MonoDimensionMedium)
                if (item.locationNote.isNotBlank()) {
                    Text(
                        text = "Location: ${item.locationNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDecrement) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease quantity")
                }
                Text(
                    text = "${item.quantity}",
                    style = MonoDimensionMedium,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                IconButton(onClick = onIncrement) {
                    Icon(Icons.Default.Add, contentDescription = "Increase quantity")
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit offcut")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun OffcutEditorDialog(
    initial: OffcutInventoryItem?,
    settings: WorkshopSettings,
    onDismiss: () -> Unit,
    onSave: (String, Long, CutMode, Long, Long, Int, GrainAxis, String) -> Unit
) {
    val unit = settings.defaultUnitSystem
    val prec = settings.defaultImperialPrecision
    var cutMode by remember { mutableStateOf(initial?.cutMode ?: CutMode.SHEET_2D) }
    var materialKey by remember { mutableStateOf(initial?.materialKey ?: "Birch Plywood") }
    var thicknessText by remember {
        mutableStateOf(
            UnitFormatter.format(initial?.thickness ?: FixedLength.fromMm(18), unit, prec, includeUnitSuffix = false)
        )
    }
    var widthText by remember {
        mutableStateOf(
            initial?.let { UnitFormatter.format(it.width, unit, prec, includeUnitSuffix = false) } ?: ""
        )
    }
    var heightText by remember {
        mutableStateOf(
            initial?.takeIf { it.cutMode == CutMode.SHEET_2D }?.let {
                UnitFormatter.format(it.height, unit, prec, includeUnitSuffix = false)
            } ?: ""
        )
    }
    var qtyText by remember { mutableStateOf((initial?.quantity ?: 1).toString()) }
    var grainAxis by remember { mutableStateOf(initial?.grainAxis ?: GrainAxis.NONE) }
    var location by remember { mutableStateOf(initial?.locationNote ?: "") }

    val parsedW = DimensionParser.parseOrNull(widthText, unit)
    val parsedH = if (cutMode == CutMode.LINEAR_1D) FixedLength.fromTicks(1) else DimensionParser.parseOrNull(heightText, unit)
    val parsedThick = DimensionParser.parseOrNull(thicknessText, unit) ?: FixedLength.fromMm(18)
    val canSave = parsedW != null && parsedW.isPositive && parsedH != null && parsedH.isPositive

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Workshop Offcut" else "Edit ${initial.code}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CutMode.entries.forEach { mode ->
                        FilterChip(
                            selected = cutMode == mode,
                            onClick = { cutMode = mode },
                            label = { Text(if (mode == CutMode.SHEET_2D) "2D Sheet" else "1D Linear") }
                        )
                    }
                }
                OutlinedTextField(
                    value = materialKey,
                    onValueChange = { materialKey = it },
                    label = { Text("Material (e.g. Birch Plywood, MDF)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DimensionTextField(
                    value = thicknessText,
                    onValueChange = { thicknessText = it },
                    label = "Thickness",
                    unitSystem = unit,
                    imperialPrecision = prec,
                    testTagName = "offcut_thickness_input"
                )
                DimensionTextField(
                    value = widthText,
                    onValueChange = { widthText = it },
                    label = if (cutMode == CutMode.SHEET_2D) "Width" else "Length",
                    unitSystem = unit,
                    imperialPrecision = prec,
                    testTagName = "offcut_width_input"
                )
                if (cutMode == CutMode.SHEET_2D) {
                    DimensionTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = "Height / Length",
                        unitSystem = unit,
                        imperialPrecision = prec,
                        testTagName = "offcut_height_input"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter(Char::isDigit) },
                        label = { Text("Qty") },
                        singleLine = true,
                        modifier = Modifier.weight(0.4f)
                    )
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Location (e.g. Rack B)") },
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }
                if (cutMode == CutMode.SHEET_2D) {
                    Text("Grain Direction", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GrainAxis.entries.forEach { g ->
                            FilterChip(
                                selected = grainAxis == g,
                                onClick = { grainAxis = g },
                                label = { Text(g.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        materialKey,
                        parsedThick.ticks,
                        cutMode,
                        parsedW!!.ticks,
                        parsedH!!.ticks,
                        qtyText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                        grainAxis,
                        location
                    )
                },
                modifier = Modifier.testTag("save_offcut_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
