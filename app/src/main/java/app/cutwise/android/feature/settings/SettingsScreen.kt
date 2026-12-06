package app.cutwise.android.feature.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cutwise.android.core.model.BlueprintThemeMode
import app.cutwise.android.core.model.DimensionParser
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.PaperSize
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.cutwise.android.ui.components.DimensionTextField

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingExportJson by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val json = pendingExportJson
        pendingExportJson = null
        if (uri != null && json != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val out = context.contentResolver.openOutputStream(uri)
                            ?: error("Unable to open output stream")
                        out.bufferedWriter().use { it.write(json) }
                    }
                }
                result.onSuccess {
                    viewModel.notifyMessage("Backup saved successfully")
                }.onFailure {
                    viewModel.notifyMessage("Failed to write backup file")
                }
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val json = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (json != null) {
                    viewModel.importBackup(json)
                } else {
                    viewModel.notifyMessage("Unable to read selected backup file")
                }
            }
        }
    }

    var kerfText by remember(settings.defaultKerfTicks, settings.defaultUnitSystem) {
        mutableStateOf(UnitFormatter.format(FixedLength(settings.defaultKerfTicks), settings.defaultUnitSystem, settings.defaultImperialPrecision, false))
    }
    var trimText by remember(settings.defaultTrimTicks, settings.defaultUnitSystem) {
        mutableStateOf(UnitFormatter.format(FixedLength(settings.defaultTrimTicks), settings.defaultUnitSystem, settings.defaultImperialPrecision, false))
    }
    var currencyText by remember(settings.currencySymbol) { mutableStateOf(settings.currencySymbol) }
    var taxText by remember(settings.defaultTaxPercent) { mutableStateOf(if (settings.defaultTaxPercent == 0.0) "0" else settings.defaultTaxPercent.toString()) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Workshop Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Defaults, Themes & Local Backups", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                SettingsSectionCard("Blueprint & App Theme") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BlueprintThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.blueprintThemeMode == mode,
                                onClick = { viewModel.setBlueprintTheme(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            item {
                SettingsSectionCard("Default Measurement Units") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UnitSystem.entries.forEach { unit ->
                            FilterChip(
                                selected = settings.defaultUnitSystem == unit,
                                onClick = { viewModel.setUnitSystem(unit) },
                                label = { Text(unit.displayName) }
                            )
                        }
                    }
                    if (settings.defaultUnitSystem.isImperial) {
                        Spacer(Modifier.height(10.dp))
                        Text("Fractional Inch Precision", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImperialPrecision.entries.forEach { prec ->
                                FilterChip(
                                    selected = settings.defaultImperialPrecision == prec,
                                    onClick = { viewModel.setImperialPrecision(prec) },
                                    label = { Text(prec.label) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionCard("Default Saw & Stock Parameters") {
                    DimensionTextField(
                        value = kerfText,
                        onValueChange = {
                            kerfText = it
                            DimensionParser.parseOrNull(it, settings.defaultUnitSystem)?.let { parsed ->
                                if (parsed.isNonNegative) viewModel.setDefaultKerf(parsed.ticks)
                            }
                        },
                        label = "Default Saw Blade Kerf",
                        unitSystem = settings.defaultUnitSystem,
                        imperialPrecision = settings.defaultImperialPrecision,
                        allowZero = true,
                        testTagName = "settings_kerf_input"
                    )
                    Spacer(Modifier.height(8.dp))
                    DimensionTextField(
                        value = trimText,
                        onValueChange = {
                            trimText = it
                            DimensionParser.parseOrNull(it, settings.defaultUnitSystem)?.let { parsed ->
                                if (parsed.isNonNegative) viewModel.setDefaultTrim(parsed.ticks)
                            }
                        },
                        label = "Default Edge Squaring Trim",
                        unitSystem = settings.defaultUnitSystem,
                        imperialPrecision = settings.defaultImperialPrecision,
                        allowZero = true,
                        testTagName = "settings_trim_input"
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = currencyText,
                            onValueChange = {
                                currencyText = it.take(3)
                                viewModel.setCurrencyAndTax(currencyText, taxText.toDoubleOrNull() ?: 0.0)
                            },
                            label = { Text("Currency") },
                            singleLine = true,
                            modifier = Modifier.weight(0.45f)
                        )
                        OutlinedTextField(
                            value = taxText,
                            onValueChange = {
                                taxText = it
                                viewModel.setCurrencyAndTax(currencyText, it.toDoubleOrNull() ?: 0.0)
                            },
                            label = { Text("Local Tax %") },
                            singleLine = true,
                            modifier = Modifier.weight(0.55f)
                        )
                    }
                }
            }

            item {
                SettingsSectionCard("PDF & Cut Mode Defaults") {
                    Text("Default Paper Size", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaperSize.entries.forEach { size ->
                            FilterChip(
                                selected = settings.defaultPaperSize == size,
                                onClick = { viewModel.setPdfDefaults(size, settings.pdfInkSaver) },
                                label = { Text(size.name.replace('_', ' ')) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Ink-Saver B&W Blueprint PDF", style = MaterialTheme.typography.bodyLarge)
                            Text("Crisp black lines on white paper for shop printers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = settings.pdfInkSaver,
                            onCheckedChange = { viewModel.setPdfDefaults(settings.defaultPaperSize, it) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Keep Screen Awake in Cut Mode", style = MaterialTheme.typography.bodyLarge)
                            Text("Prevents screen sleep while standing at the saw", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = settings.keepScreenAwakeInCutMode,
                            onCheckedChange = viewModel::setKeepAwake
                        )
                    }
                }
            }

            item {
                SettingsSectionCard("Portable Backup & Restore (.cutwise.json)") {
                    Text(
                        text = "Export all projects and your workshop offcut inventory using Android Storage Access Framework — zero storage permissions required.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                viewModel.exportBackup { json ->
                                    pendingExportJson = json
                                    createBackupLauncher.launch("cutwise_backup.cutwise.json")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_backup_button")
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = { openBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("restore_backup_button")
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Restore JSON")
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("100% Offline-First & Zero Permissions", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "CutWise requests zero network or storage permissions. All optimization, PDF generation, and storage stay strictly on your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
