package app.cutwise.android.feature.results

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cutwise.android.R
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.OptimizationGoal
import app.cutwise.android.core.model.PlacedPart
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.pdf.CutWisePrintAdapter
import app.cutwise.android.core.pdf.PdfExportOptions
import app.cutwise.android.core.pdf.WorkshopPdfGenerator
import app.cutwise.android.feature.editor.WorkspaceViewModel
import app.cutwise.android.ui.components.BlueprintCanvas
import app.cutwise.android.ui.components.BlueprintOverlayState
import app.cutwise.android.ui.theme.MonoDimensionMedium
import app.cutwise.android.ui.theme.MonoDimensionSmall
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(
    viewModel: WorkspaceViewModel,
    pdfGenerator: WorkshopPdfGenerator,
    onBack: () -> Unit,
    onStartCutMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val project = state.project
    val group = state.selectedGroup
    val solution = state.activeSolution
    val candidate = solution?.activeCandidate
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedSheetIndex by remember(solution?.selectedCandidateIndex, group?.id) { mutableIntStateOf(0) }
    var overlays by remember { mutableStateOf(BlueprintOverlayState()) }
    var inspectedPart by remember { mutableStateOf<PlacedPart?>(null) }
    var showShoppingDialog by remember { mutableStateOf(false) }
    var showPdfDialog by remember { mutableStateOf(false) }
    var pendingPdfOptions by remember { mutableStateOf<PdfExportOptions?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val opts = pendingPdfOptions
        pendingPdfOptions = null
        val summary = state.projectCostSummary
        if (uri != null && opts != null && project != null && summary != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    pdfGenerator.generateToStream(
                        project = project,
                        groups = state.groups,
                        partsByGroup = state.allPartsByGroup,
                        solutionsByGroup = state.allSolutionsByGroup,
                        costSummary = summary,
                        options = opts,
                        outputStream = out
                    )
                }
            }.onSuccess {
                viewModel.notifyMessage("Workshop PDF saved successfully")
            }.onFailure {
                viewModel.notifyMessage("PDF save failed: ${it.message}")
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("results_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                title = {
                    Column {
                        Text(group?.name ?: "Cut Blueprint", style = MaterialTheme.typography.titleLarge)
                        if (candidate != null) {
                            Text(
                                text = "${candidate.strategyName} • ${candidate.solveTimeMs} ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showShoppingDialog = true },
                        modifier = Modifier.testTag("shopping_list_button")
                    ) {
                        Icon(Icons.Default.ShoppingCart, contentDescription = "Shopping List & Cost")
                    }
                    IconButton(
                        onClick = { showPdfDialog = true },
                        modifier = Modifier.testTag("export_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = stringResource(R.string.action_export_pdf))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        if (project == null || group == null || solution == null || candidate == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("No optimization result available yet.")
            }
            return@Scaffold
        }

        val currentSheet = candidate.sheets.getOrNull(selectedSheetIndex) ?: candidate.sheets.firstOrNull()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // 1. Summary Metrics Strip
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricPill(
                        label = if (group.cutMode == CutMode.SHEET_2D) "Sheets" else "Bars",
                        value = if (candidate.totalOffcutsUsed > 0) {
                            "${candidate.totalFullSheets}+${candidate.totalOffcutsUsed}scr"
                        } else "${candidate.totalFullSheets}"
                    )
                    MetricPill("Yield", "${String.format(Locale.US, "%.1f", candidate.overallYieldPercent)}%", highlight = true)
                    MetricPill("Waste", "${String.format(Locale.US, "%.1f", candidate.overallWastePercent)}%")
                    MetricPill("Cuts", "${candidate.totalCutCount}")
                    MetricPill("Cost", UnitFormatter.formatCurrency(candidate.totalStockCostCents, project.currencySymbol))
                }
            }

            // 2. Unplaced Parts Alert Banner (if any)
            if (candidate.unplacedParts.isNotEmpty()) {
                val totalUnplaced = candidate.unplacedParts.sumOf { it.count }
                val hasQtyShortage = candidate.unplacedParts.any { it.reason.contains("quantity", ignoreCase = true) }
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$totalUnplaced part(s) could not be placed",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = candidate.unplacedParts.joinToString("; ") { "${it.label} ×${it.count} (${it.reason})" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        if (hasQtyShortage) {
                            TextButton(onClick = { viewModel.setAllStocksUnlimitedAndReoptimize { } }) {
                                Text("Set Unlimited")
                            }
                        }
                    }
                }
            }

            // 3. Candidate Strategy Switcher (Lowest Waste / Fewest Cuts / Largest Offcut)
            if (solution.candidates.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    solution.candidates.forEachIndexed { idx, cand ->
                        val goalLabel = runCatching { OptimizationGoal.valueOf(cand.goal).shortLabel }.getOrDefault(cand.goal)
                        FilterChip(
                            selected = idx == solution.selectedCandidateIndex,
                            onClick = { viewModel.selectCandidate(idx) },
                            label = {
                                Text(
                                    "$goalLabel (${String.format(Locale.US, "%.1f", cand.overallWastePercent)}% • ${cand.totalCutCount} cuts)",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }

            // 4. Sheet / Bar Pager Strip
            if (candidate.sheets.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    candidate.sheets.forEachIndexed { idx, s ->
                        val title = if (s.isOffcut) {
                            "${s.offcutCode ?: "Scrap"} (${String.format(Locale.US, "%.0f", s.yieldPercent)}%)"
                        } else {
                            val prefix = if (group.cutMode == CutMode.SHEET_2D) "Sheet" else "Bar"
                            "$prefix #${idx + 1} (${String.format(Locale.US, "%.0f", s.yieldPercent)}%)"
                        }
                        FilterChip(
                            selected = idx == selectedSheetIndex,
                            onClick = { selectedSheetIndex = idx },
                            label = { Text(title, style = MonoDimensionSmall) }
                        )
                    }
                }
            }

            // 5. Interactive Pinch-to-Zoom Blueprint Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (currentSheet != null) {
                    BlueprintCanvas(
                        sheet = currentSheet,
                        unitSystem = project.unitSystem,
                        imperialPrecision = project.imperialPrecision,
                        overlays = overlays,
                        highlightedPartId = inspectedPart?.partId,
                        onPartTapped = { tapped -> inspectedPart = tapped },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No parts placed on sheets.")
                    }
                }
            }

            // 6. Toggleable Visual Overlays Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = overlays.showLabelsAndDims,
                    onClick = { overlays = overlays.copy(showLabelsAndDims = !overlays.showLabelsAndDims) },
                    label = { Text("Labels", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = overlays.showCutLines,
                    onClick = { overlays = overlays.copy(showCutLines = !overlays.showCutLines) },
                    label = { Text("Cut Lines", style = MaterialTheme.typography.labelSmall) }
                )
                if (group.cutMode == CutMode.SHEET_2D) {
                    FilterChip(
                        selected = overlays.showEdgeBanding,
                        onClick = { overlays = overlays.copy(showEdgeBanding = !overlays.showEdgeBanding) },
                        label = { Text("Banding", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = overlays.showGrainArrows,
                        onClick = { overlays = overlays.copy(showGrainArrows = !overlays.showGrainArrows) },
                        label = { Text("Grain", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                FilterChip(
                    selected = overlays.showOffcutsAndWaste,
                    onClick = { overlays = overlays.copy(showOffcutsAndWaste = !overlays.showOffcutsAndWaste) },
                    label = { Text("Offcuts", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = overlays.showKerfAndTrim,
                    onClick = { overlays = overlays.copy(showKerfAndTrim = !overlays.showKerfAndTrim) },
                    label = { Text("Trim", style = MaterialTheme.typography.labelSmall) }
                )
            }

            // 7. Primary Bottom Action Bar: Start Cut Mode
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onStartCutMode,
                        enabled = candidate.sheets.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("start_cut_mode_button")
                    ) {
                        Icon(Icons.Default.Build, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_start_cut_mode), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Part Tap Inspector Dialog
        inspectedPart?.let { tapped ->
            val allSamePart = candidate.sheets.flatMap { it.placedParts }.filter { it.partId == tapped.partId }
            val sheetIdx = currentSheet?.sheetIndex ?: 0
            PartInspectorDialog(
                part = tapped,
                project = project,
                cutMode = group.cutMode,
                totalCountOnPlan = allSamePart.size,
                cutCountOnPlan = allSamePart.count { it.isCut },
                onToggleCut = { viewModel.togglePartCutStatus(sheetIdx, tapped.instanceId) },
                onDismiss = { inspectedPart = null }
            )
        }

        val costSummary = state.projectCostSummary
        if (showShoppingDialog && costSummary != null) {
            ShoppingListDialog(
                project = project,
                summary = costSummary,
                onDismiss = { showShoppingDialog = false }
            )
        }

        if (showPdfDialog && costSummary != null) {
            val summary = costSummary
            PdfExportDialog(
                defaultPaperSize = state.settings.defaultPaperSize,
                defaultInkSaver = state.settings.pdfInkSaver,
                onDismiss = { showPdfDialog = false },
                onSavePdf = { opts ->
                    showPdfDialog = false
                    pendingPdfOptions = opts
                    val safeName = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "CutWise" }
                    savePdfLauncher.launch("${safeName}_CutSheet.pdf")
                },
                onPrint = { opts ->
                    showPdfDialog = false
                    CutWisePrintAdapter.launchPrintJob(
                        context = context,
                        generator = pdfGenerator,
                        project = project,
                        groups = state.groups,
                        partsByGroup = state.allPartsByGroup,
                        solutionsByGroup = state.allSolutionsByGroup,
                        costSummary = summary,
                        options = opts
                    )
                },
                onShare = { opts ->
                    showPdfDialog = false
                    runCatching {
                        val intent = pdfGenerator.generateAndCreateShareIntent(
                            context = context,
                            project = project,
                            groups = state.groups,
                            partsByGroup = state.allPartsByGroup,
                            solutionsByGroup = state.allSolutionsByGroup,
                            costSummary = summary,
                            options = opts
                        )
                        context.startActivity(Intent.createChooser(intent, "Share Workshop PDF"))
                    }.onFailure {
                        viewModel.notifyMessage("Unable to share PDF: ${it.message}")
                    }
                }
            )
        }
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MonoDimensionMedium,
            fontWeight = FontWeight.Bold,
            color = if (highlight) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
