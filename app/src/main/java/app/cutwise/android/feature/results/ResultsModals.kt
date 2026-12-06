package app.cutwise.android.feature.results

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.PaperSize
import app.cutwise.android.core.model.PlacedPart
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.ProjectCostSummary
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.pdf.PdfExportOptions
import app.cutwise.android.ui.theme.MonoDimensionMedium
import app.cutwise.android.ui.theme.MonoDimensionSmall
import java.util.Locale

@Composable
fun PartInspectorDialog(
    part: PlacedPart,
    project: Project,
    cutMode: CutMode,
    totalCountOnPlan: Int,
    cutCountOnPlan: Int,
    onToggleCut: () -> Unit,
    onDismiss: () -> Unit
) {
    val cutDims = if (cutMode == CutMode.SHEET_2D) {
        UnitFormatter.formatDimensions2D(FixedLength(part.widthTicks), FixedLength(part.heightTicks), project.unitSystem, project.imperialPrecision)
    } else {
        UnitFormatter.format(FixedLength(part.widthTicks), project.unitSystem, project.imperialPrecision)
    }
    val finishedDims = if (cutMode == CutMode.SHEET_2D) {
        UnitFormatter.formatDimensions2D(FixedLength(part.finishedWidthTicks), FixedLength(part.finishedHeightTicks), project.unitSystem, project.imperialPrecision)
    } else cutDims

    val bandedEdges = buildList {
        if (part.bandTop) add("Top")
        if (part.bandBottom) add("Bottom")
        if (part.bandLeft) add("Left")
        if (part.bandRight) add("Right")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${part.label} (${part.partCode})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cut Size: $cutDims", style = MonoDimensionMedium)
                if (finishedDims != cutDims) {
                    Text("Finished Size (with banding): $finishedDims", style = MonoDimensionSmall)
                }
                Text("Progress: $cutCountOnPlan / $totalCountOnPlan cut", style = MonoDimensionSmall, color = MaterialTheme.colorScheme.primary)
                if (cutMode == CutMode.SHEET_2D) {
                    Text(
                        text = "Orientation: ${if (part.rotated) "Rotated 90°" else "Standard"}${if (part.grainLocked) " • Grain Locked" else ""}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (bandedEdges.isNotEmpty()) {
                        Text("Edge Banding: ${bandedEdges.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (part.angleNote.isNotBlank()) {
                    Text("End Angles: ${part.angleNote}", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onToggleCut()
                onDismiss()
            }) {
                Text(if (part.isCut) "Mark Uncut" else "Mark as Cut ✓")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun ShoppingListDialog(
    project: Project,
    summary: ProjectCostSummary,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Shopping List & Cost Summary") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (summary.shoppingLines.isEmpty()) {
                    Text("Optimize at least one material group to generate the shopping list.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Stock Required", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    summary.shoppingLines.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${if (line.isOffcutReused) "[Scrap] " else ""}${line.itemLabel}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${line.materialGroupName} • ${line.dimensionSummary} × ${line.quantity}",
                                    style = MonoDimensionSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = if (line.isOffcutReused) "Reused" else UnitFormatter.formatCurrency(line.totalCostCents, project.currencySymbol),
                                style = MonoDimensionSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (summary.edgeBandingLines.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text("Edge Banding", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    summary.edgeBandingLines.forEach { eb ->
                        val net = UnitFormatter.formatLinearTotal(FixedLength(eb.netLengthTicks), project.unitSystem)
                        val total = UnitFormatter.formatLinearTotal(FixedLength(eb.totalWithOverageTicks), project.unitSystem)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(eb.label, style = MaterialTheme.typography.bodyMedium)
                                Text("Net $net + ${eb.overagePercent}% = $total", style = MonoDimensionSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = UnitFormatter.formatCurrency(eb.estimatedCostCents, project.currencySymbol),
                                style = MonoDimensionSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Subtotal", style = MaterialTheme.typography.bodyMedium)
                    Text(UnitFormatter.formatCurrency(summary.subtotalCents, project.currencySymbol), style = MonoDimensionSmall)
                }
                if (summary.taxPercent > 0.0) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tax (${String.format(Locale.US, "%.1f", summary.taxPercent)}%)", style = MaterialTheme.typography.bodyMedium)
                        Text(UnitFormatter.formatCurrency(summary.taxCents, project.currencySymbol), style = MonoDimensionSmall)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Estimated Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = UnitFormatter.formatCurrency(summary.grandTotalCents, project.currencySymbol),
                        style = MonoDimensionMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfExportDialog(
    defaultPaperSize: PaperSize,
    defaultInkSaver: Boolean,
    onDismiss: () -> Unit,
    onSavePdf: (PdfExportOptions) -> Unit,
    onPrint: (PdfExportOptions) -> Unit,
    onShare: (PdfExportOptions) -> Unit
) {
    var paperSize by remember { mutableStateOf(defaultPaperSize) }
    var inkSaver by remember { mutableStateOf(defaultInkSaver) }
    var includeSummary by remember { mutableStateOf(true) }
    var includeDiagrams by remember { mutableStateOf(true) }
    var includeCutTables by remember { mutableStateOf(true) }
    var includeChecklist by remember { mutableStateOf(true) }

    fun currentOptions() = PdfExportOptions(
        paperSize = paperSize,
        inkSaver = inkSaver,
        includeSummary = includeSummary,
        includeDiagrams = includeDiagrams,
        includeCutTables = includeCutTables,
        includePartsChecklist = includeChecklist
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Workshop Vector PDF & Print") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Paper Size", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperSize.entries.forEach { size ->
                        FilterChip(
                            selected = paperSize == size,
                            onClick = { paperSize = size },
                            label = { Text(size.name.replace('_', ' ')) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ink-Saver B&W Blueprint", style = MaterialTheme.typography.bodyMedium)
                        Text("Monochrome crisp vector lines", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = inkSaver, onCheckedChange = { inkSaver = it })
                }

                Text("Included Sections", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeSummary, onCheckedChange = { includeSummary = it })
                    Text("Cover & Shopping List")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeDiagrams, onCheckedChange = { includeDiagrams = it })
                    Text("Sheet / Bar Diagrams")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeCutTables, onCheckedChange = { includeCutTables = it })
                    Text("Numbered Guillotine Cut Tables")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeChecklist, onCheckedChange = { includeChecklist = it })
                    Text("Printable Parts Checklist")
                }

                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { onSavePdf(currentOptions()) },
                    modifier = Modifier.fillMaxWidth().testTag("pdf_save_saf_button")
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Save PDF File")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onPrint(currentOptions()) },
                        modifier = Modifier.weight(1f).testTag("pdf_print_button")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Print")
                    }
                    OutlinedButton(
                        onClick = { onShare(currentOptions()) },
                        modifier = Modifier.weight(1f).testTag("pdf_share_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
