package app.cutwise.android.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.DimensionParser
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.PartColorPalette
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.StandardStockPresets
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.ui.components.DimensionTextField
import kotlin.math.roundToLong
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartEditorDialog(
    initial: PartItem?,
    group: MaterialGroup,
    unitSystem: UnitSystem,
    imperialPrecision: ImperialPrecision,
    nextColorIndex: Int,
    onDismiss: () -> Unit,
    onSave: (PartItem, Boolean) -> Unit // Boolean = addAnother
) {
    var label by remember(initial) { mutableStateOf(initial?.label ?: "") }
    var widthText by remember(initial) {
        mutableStateOf(initial?.let { UnitFormatter.format(it.width, unitSystem, imperialPrecision, false) } ?: "")
    }
    var heightText by remember(initial) {
        mutableStateOf(
            initial?.takeIf { group.cutMode == CutMode.SHEET_2D }?.let {
                UnitFormatter.format(it.height, unitSystem, imperialPrecision, false)
            } ?: ""
        )
    }
    var qtyText by remember(initial) { mutableStateOf((initial?.quantity ?: 1).toString()) }
    var grainLock by remember(initial) { mutableStateOf(initial?.grainLock ?: GrainLock.NONE) }
    var bandTop by remember(initial) { mutableStateOf(initial?.bandTop ?: false) }
    var bandBottom by remember(initial) { mutableStateOf(initial?.bandBottom ?: false) }
    var bandLeft by remember(initial) { mutableStateOf(initial?.bandLeft ?: false) }
    var bandRight by remember(initial) { mutableStateOf(initial?.bandRight ?: false) }
    var angleNote by remember(initial) { mutableStateOf(initial?.angleNote ?: "") }
    var colorCounter by remember { mutableStateOf(nextColorIndex) }

    val parsedW = DimensionParser.parseOrNull(widthText, unitSystem)
    val parsedH = if (group.cutMode == CutMode.LINEAR_1D) FixedLength.fromTicks(1) else DimensionParser.parseOrNull(heightText, unitSystem)

    val bandingError = remember(parsedW, parsedH, bandTop, bandBottom, bandLeft, bandRight, group.deductEdgeBanding) {
        if (!group.deductEdgeBanding || group.cutMode == CutMode.LINEAR_1D || parsedW == null || parsedH == null) null
        else {
            val wDed = (if (bandLeft) group.edgeBandingThicknessTicks else 0L) + (if (bandRight) group.edgeBandingThicknessTicks else 0L)
            val hDed = (if (bandTop) group.edgeBandingThicknessTicks else 0L) + (if (bandBottom) group.edgeBandingThicknessTicks else 0L)
            when {
                parsedW.ticks - wDed <= 0L -> "Edge-banding deduction exceeds part width"
                parsedH.ticks - hDed <= 0L -> "Edge-banding deduction exceeds part height"
                else -> null
            }
        }
    }

    val isValid = parsedW != null && parsedW.isPositive && parsedH != null && parsedH.isPositive && bandingError == null

    fun buildPart(): PartItem = PartItem(
        id = initial?.id ?: 0L,
        materialGroupId = group.id,
        label = label.ifBlank { "Part ${colorCounter + 1}" },
        widthTicks = parsedW!!.ticks,
        heightTicks = parsedH!!.ticks,
        quantity = qtyText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
        grainLock = if (group.cutMode == CutMode.SHEET_2D) grainLock else GrainLock.NONE,
        bandTop = bandTop,
        bandBottom = bandBottom,
        bandLeft = bandLeft,
        bandRight = bandRight,
        colorHex = initial?.colorHex ?: PartColorPalette.colorForIndex(colorCounter),
        enabled = initial?.enabled ?: true,
        angleNote = angleNote
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Part" else "Edit Part") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Part Name / Label") },
                    placeholder = { Text(if (group.cutMode == CutMode.SHEET_2D) "e.g. Left Side Panel" else "e.g. Upright Post") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("part_label_input")
                )
                DimensionTextField(
                    value = widthText,
                    onValueChange = { widthText = it },
                    label = if (group.cutMode == CutMode.SHEET_2D) "Width (X)" else "Length",
                    unitSystem = unitSystem,
                    imperialPrecision = imperialPrecision,
                    testTagName = "part_width_input"
                )
                if (group.cutMode == CutMode.SHEET_2D) {
                    DimensionTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = "Height / Length (Y)",
                        unitSystem = unitSystem,
                        imperialPrecision = imperialPrecision,
                        testTagName = "part_height_input"
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter(Char::isDigit) },
                        label = { Text("Quantity") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.45f)
                            .testTag("part_qty_input")
                    )
                    if (group.cutMode == CutMode.LINEAR_1D) {
                        OutlinedTextField(
                            value = angleNote,
                            onValueChange = { angleNote = it },
                            label = { Text("End Angles") },
                            placeholder = { Text("90° / 45°") },
                            singleLine = true,
                            modifier = Modifier.weight(0.55f)
                        )
                    }
                }

                if (group.cutMode == CutMode.SHEET_2D) {
                    Text("Grain Direction Lock", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        GrainLock.entries.forEach { g ->
                            FilterChip(
                                selected = grainLock == g,
                                onClick = { grainLock = g },
                                label = { Text(g.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Text("Edge Banding (4 Edges)", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = bandTop, onClick = { bandTop = !bandTop }, label = { Text("Top") })
                        FilterChip(selected = bandBottom, onClick = { bandBottom = !bandBottom }, label = { Text("Bot") })
                        FilterChip(selected = bandLeft, onClick = { bandLeft = !bandLeft }, label = { Text("Left") })
                        FilterChip(selected = bandRight, onClick = { bandRight = !bandRight }, label = { Text("Right") })
                    }
                    if (bandingError != null) {
                        Text(bandingError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (initial == null) {
                    OutlinedButton(
                        enabled = isValid,
                        onClick = {
                            onSave(buildPart(), true)
                            colorCounter++
                            label = ""
                            widthText = ""
                            heightText = ""
                            qtyText = "1"
                        },
                        modifier = Modifier.testTag("save_and_add_another_part")
                    ) {
                        Text("Save & Next")
                    }
                }
                TextButton(
                    enabled = isValid,
                    onClick = { onSave(buildPart(), false) },
                    modifier = Modifier.testTag("save_part_button")
                ) {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockEditorDialog(
    initial: StockItem?,
    group: MaterialGroup,
    unitSystem: UnitSystem,
    imperialPrecision: ImperialPrecision,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (StockItem) -> Unit
) {
    var label by remember(initial) { mutableStateOf(initial?.label ?: "") }
    var widthText by remember(initial) {
        mutableStateOf(initial?.let { UnitFormatter.format(it.width, unitSystem, imperialPrecision, false) } ?: "")
    }
    var heightText by remember(initial) {
        mutableStateOf(
            initial?.takeIf { group.cutMode == CutMode.SHEET_2D }?.let {
                UnitFormatter.format(it.height, unitSystem, imperialPrecision, false)
            } ?: ""
        )
    }
    var unlimited by remember(initial) { mutableStateOf(initial?.quantity == null) }
    var qtyText by remember(initial) { mutableStateOf((initial?.quantity ?: 2).toString()) }
    var priceText by remember(initial) {
        mutableStateOf(
            if (initial != null && initial.unitCostCents > 0L) String.format(Locale.US, "%.2f", initial.unitCostCents / 100.0) else ""
        )
    }
    var grainAxis by remember(initial) { mutableStateOf(initial?.grainAxis ?: GrainAxis.NONE) }
    var applyTrim by remember(initial) { mutableStateOf(initial?.applyTrim ?: true) }

    val presets = if (group.cutMode == CutMode.SHEET_2D) StandardStockPresets.sheet2DPresets else StandardStockPresets.linear1DPresets
    val parsedW = DimensionParser.parseOrNull(widthText, unitSystem)
    val parsedH = if (group.cutMode == CutMode.LINEAR_1D) FixedLength.fromMm(100) else DimensionParser.parseOrNull(heightText, unitSystem)
    val canSave = parsedW != null && parsedW.isPositive && parsedH != null && parsedH.isPositive

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Stock Source" else "Edit Stock") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Standard Regional Presets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                label = preset.name
                                widthText = UnitFormatter.format(FixedLength(preset.widthTicks), unitSystem, imperialPrecision, false)
                                if (group.cutMode == CutMode.SHEET_2D) {
                                    heightText = UnitFormatter.format(FixedLength(preset.heightTicks), unitSystem, imperialPrecision, false)
                                }
                            },
                            label = { Text(preset.name, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Stock Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DimensionTextField(
                    value = widthText,
                    onValueChange = { widthText = it },
                    label = if (group.cutMode == CutMode.SHEET_2D) "Sheet Width" else "Bar Length",
                    unitSystem = unitSystem,
                    imperialPrecision = imperialPrecision,
                    testTagName = "stock_width_input"
                )
                if (group.cutMode == CutMode.SHEET_2D) {
                    DimensionTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = "Sheet Height / Length",
                        unitSystem = unitSystem,
                        imperialPrecision = imperialPrecision,
                        testTagName = "stock_height_input"
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = unlimited, onCheckedChange = { unlimited = it })
                        Text("Unlimited Qty")
                    }
                    if (!unlimited) {
                        OutlinedTextField(
                            value = qtyText,
                            onValueChange = { qtyText = it.filter(Char::isDigit) },
                            label = { Text("Qty") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(0.45f)
                        )
                    }
                }

                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Unit Price ($currencySymbol)") },
                    placeholder = { Text("e.g. 85.00") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (group.cutMode == CutMode.SHEET_2D) {
                    Text("Stock Grain Axis", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GrainAxis.entries.forEach { g ->
                            FilterChip(
                                selected = grainAxis == g,
                                onClick = { grainAxis = g },
                                label = { Text(g.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Apply edge squaring trim", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = applyTrim, onCheckedChange = { applyTrim = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val costCents = ((priceText.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().coerceAtLeast(0L)
                    onSave(
                        StockItem(
                            id = initial?.id ?: 0L,
                            materialGroupId = group.id,
                            label = label.ifBlank { if (group.cutMode == CutMode.SHEET_2D) "Full Sheet" else "Full Bar" },
                            widthTicks = parsedW!!.ticks,
                            heightTicks = parsedH!!.ticks,
                            quantity = if (unlimited) null else qtyText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            unitCostCents = costCents,
                            grainAxis = if (group.cutMode == CutMode.SHEET_2D) grainAxis else GrainAxis.NONE,
                            applyTrim = applyTrim
                        )
                    )
                },
                modifier = Modifier.testTag("save_stock_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddMaterialGroupDialog(
    unitSystem: UnitSystem,
    imperialPrecision: ImperialPrecision,
    onDismiss: () -> Unit,
    onCreate: (String, String, Long, CutMode) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var materialKey by remember { mutableStateOf("Birch Plywood") }
    var thicknessText by remember {
        mutableStateOf(UnitFormatter.format(FixedLength.fromMm(18), unitSystem, imperialPrecision, false))
    }
    var cutMode by remember { mutableStateOf(CutMode.SHEET_2D) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Material Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CutMode.entries.forEach { m ->
                        FilterChip(
                            selected = cutMode == m,
                            onClick = { cutMode = m },
                            label = { Text(if (m == CutMode.SHEET_2D) "2D Sheets" else "1D Linear") }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group Name (e.g. 6mm MDF Backs)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = materialKey,
                    onValueChange = { materialKey = it },
                    label = { Text("Material Key (matches Offcut Inventory)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DimensionTextField(
                    value = thicknessText,
                    onValueChange = { thicknessText = it },
                    label = "Thickness",
                    unitSystem = unitSystem,
                    imperialPrecision = imperialPrecision
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val thick = DimensionParser.parseOrNull(thicknessText, unitSystem)?.ticks ?: FixedLength.fromMm(18).ticks
                    onCreate(name.ifBlank { materialKey }, materialKey, thick, cutMode)
                }
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
