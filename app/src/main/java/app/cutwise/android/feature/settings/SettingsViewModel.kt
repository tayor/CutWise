package app.cutwise.android.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.cutwise.android.core.database.CutWiseRepository
import app.cutwise.android.core.model.BlueprintThemeMode
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.PaperSize
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.core.preferences.WorkshopPreferencesRepository
import app.cutwise.android.core.preferences.WorkshopSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: WorkshopSettings = WorkshopSettings(),
    val message: String? = null
)

class SettingsViewModel(
    private val preferences: WorkshopPreferencesRepository,
    private val repository: CutWiseRepository
) : ViewModel() {

    private val statusMsg = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settingsFlow,
        statusMsg
    ) { settings, msg ->
        SettingsUiState(settings = settings, message = msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun clearMessage() { statusMsg.value = null }

    fun setUnitSystem(unit: UnitSystem) = viewModelScope.launch { preferences.updateUnitSystem(unit) }
    fun setImperialPrecision(p: ImperialPrecision) = viewModelScope.launch { preferences.updateImperialPrecision(p) }
    fun setBlueprintTheme(mode: BlueprintThemeMode) = viewModelScope.launch { preferences.updateBlueprintTheme(mode) }
    fun setDefaultKerf(ticks: Long) = viewModelScope.launch { preferences.updateDefaultKerf(ticks) }
    fun setDefaultTrim(ticks: Long) = viewModelScope.launch { preferences.updateDefaultTrim(ticks) }
    fun setDefaultMinOffcut(wTicks: Long, hTicks: Long) = viewModelScope.launch { preferences.updateDefaultMinOffcut(wTicks, hTicks) }
    fun setCurrencyAndTax(symbol: String, tax: Double) = viewModelScope.launch { preferences.updateCurrencyAndTax(symbol, tax) }
    fun setPdfDefaults(size: PaperSize, inkSaver: Boolean) = viewModelScope.launch { preferences.updatePdfDefaults(size, inkSaver) }
    fun setKeepAwake(enabled: Boolean) = viewModelScope.launch { preferences.updateKeepScreenAwake(enabled) }

    fun exportBackup(onReady: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.exportBackupJson() }
                .onSuccess(onReady)
                .onFailure { statusMsg.value = "Backup export failed: ${it.message}" }
        }
    }

    fun importBackup(json: String) {
        viewModelScope.launch {
            runCatching { repository.importBackupJson(json) }
                .onSuccess { (p, o) -> statusMsg.value = "Restored $p project(s) and $o offcut(s)" }
                .onFailure { statusMsg.value = "Restore failed: ${it.message ?: "Invalid file"}" }
        }
    }

    fun notifyMessage(text: String) {
        statusMsg.value = text
    }

    class Factory(
        private val preferences: WorkshopPreferencesRepository,
        private val repository: CutWiseRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SettingsViewModel(preferences, repository) as T
    }
}
