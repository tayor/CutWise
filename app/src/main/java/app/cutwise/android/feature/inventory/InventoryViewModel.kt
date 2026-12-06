package app.cutwise.android.feature.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.cutwise.android.core.database.CutWiseRepository
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.preferences.WorkshopPreferencesRepository
import app.cutwise.android.core.preferences.WorkshopSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InventoryUiState(
    val offcuts: List<OffcutInventoryItem> = emptyList(),
    val settings: WorkshopSettings = WorkshopSettings()
)

class InventoryViewModel(
    private val repository: CutWiseRepository,
    preferences: WorkshopPreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<InventoryUiState> = combine(
        repository.allOffcuts,
        preferences.settingsFlow
    ) { offcuts, settings ->
        InventoryUiState(offcuts = offcuts, settings = settings)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InventoryUiState())

    fun saveOffcut(
        id: Long,
        existingCode: String,
        materialKey: String,
        thicknessTicks: Long,
        cutMode: CutMode,
        widthTicks: Long,
        heightTicks: Long,
        quantity: Int,
        grainAxis: GrainAxis,
        locationNote: String
    ) {
        viewModelScope.launch {
            repository.upsertOffcut(
                OffcutInventoryItem(
                    id = id,
                    code = existingCode,
                    materialKey = materialKey.ifBlank { "Birch Plywood" },
                    thicknessTicks = thicknessTicks,
                    cutMode = cutMode,
                    widthTicks = widthTicks,
                    heightTicks = if (cutMode == CutMode.LINEAR_1D) 1L else heightTicks,
                    quantity = quantity.coerceAtLeast(1),
                    grainAxis = grainAxis,
                    locationNote = locationNote
                )
            )
        }
    }

    fun adjustQuantity(item: OffcutInventoryItem, delta: Int) {
        viewModelScope.launch {
            val newQty = item.quantity + delta
            if (newQty <= 0) {
                repository.deleteOffcut(item.id)
            } else {
                repository.upsertOffcut(item.copy(quantity = newQty))
            }
        }
    }

    fun deleteOffcut(id: Long) {
        viewModelScope.launch { repository.deleteOffcut(id) }
    }

    class Factory(
        private val repository: CutWiseRepository,
        private val preferences: WorkshopPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            InventoryViewModel(repository, preferences) as T
    }
}
