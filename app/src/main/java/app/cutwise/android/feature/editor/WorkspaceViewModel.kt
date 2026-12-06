package app.cutwise.android.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.cutwise.android.core.database.CsvPartsCodec
import app.cutwise.android.core.database.CutWiseRepository
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.MaterialGroupSolution
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.ProjectCostSummary
import app.cutwise.android.core.model.Remnant
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.core.preferences.WorkshopPreferencesRepository
import app.cutwise.android.core.preferences.WorkshopSettings
import app.cutwise.android.core.solver.CostCalculator
import app.cutwise.android.core.solver.CutWiseOptimizer
import app.cutwise.android.core.solver.SolverProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WorkspaceUiState(
    val project: Project? = null,
    val groups: List<MaterialGroup> = emptyList(),
    val selectedGroupId: Long? = null,
    val parts: List<PartItem> = emptyList(),
    val stocks: List<StockItem> = emptyList(),
    val allPartsByGroup: Map<Long, List<PartItem>> = emptyMap(),
    val allSolutionsByGroup: Map<Long, MaterialGroupSolution> = emptyMap(),
    val matchingOffcuts: List<OffcutInventoryItem> = emptyList(),
    val settings: WorkshopSettings = WorkshopSettings(),
    val isSolving: Boolean = false,
    val solverProgress: SolverProgress? = null,
    val message: String? = null
) {
    val selectedGroup: MaterialGroup?
        get() = groups.firstOrNull { it.id == selectedGroupId } ?: groups.firstOrNull()

    val activeSolution: MaterialGroupSolution?
        get() = selectedGroup?.let { allSolutionsByGroup[it.id] }

    val isSolutionStale: Boolean
        get() {
            val g = selectedGroup ?: return false
            val sol = activeSolution ?: return false
            return sol.inputsVersion != g.inputsVersion
        }

    val projectCostSummary: ProjectCostSummary?
        get() {
            val proj = project ?: return null
            return CostCalculator.calculateProjectSummary(proj, groups, allPartsByGroup, allSolutionsByGroup)
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WorkspaceViewModel(
    private val projectId: Long,
    private val repository: CutWiseRepository,
    private val preferences: WorkshopPreferencesRepository,
    private val optimizer: CutWiseOptimizer
) : ViewModel() {

    private val selectedGroupIdFlow = MutableStateFlow<Long?>(null)
    private val isSolvingFlow = MutableStateFlow(false)
    private val progressFlow = MutableStateFlow<SolverProgress?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)
    private var solveJob: Job? = null

    private val groupsFlow = repository.observeMaterialGroups(projectId)

    private val effectiveGroupIdFlow = combine(groupsFlow, selectedGroupIdFlow) { groups, chosen ->
        groups.firstOrNull { it.id == chosen }?.id ?: groups.firstOrNull()?.id
    }

    private val currentPartsFlow = effectiveGroupIdFlow.flatMapLatest { gId ->
        if (gId == null) flowOf(emptyList()) else repository.observeParts(gId)
    }

    private val currentStocksFlow = effectiveGroupIdFlow.flatMapLatest { gId ->
        if (gId == null) flowOf(emptyList()) else repository.observeStocks(gId)
    }

    private val coreDataFlow = combine(
        repository.observeProject(projectId),
        groupsFlow,
        effectiveGroupIdFlow,
        currentPartsFlow,
        currentStocksFlow
    ) { project, groups, effGroupId, parts, stocks ->
        CoreBundle(project, groups, effGroupId, parts, stocks)
    }

    private val auxDataFlow = combine(
        repository.observePartsForProject(projectId),
        repository.observeSolutionsForProject(projectId),
        repository.allOffcuts,
        preferences.settingsFlow
    ) { allParts, allSolutions, allOffcuts, settings ->
        AuxBundle(allParts, allSolutions, allOffcuts, settings)
    }

    private val solveStateFlow = combine(isSolvingFlow, progressFlow, messageFlow) { solving, prog, msg ->
        Triple(solving, prog, msg)
    }

    val uiState: StateFlow<WorkspaceUiState> = combine(
        coreDataFlow,
        auxDataFlow,
        solveStateFlow
    ) { core, aux, solveState ->
        val activeGroup = core.groups.firstOrNull { it.id == core.selectedGroupId } ?: core.groups.firstOrNull()
        val matchingOffcuts = if (activeGroup != null) {
            val key = activeGroup.materialKey.trim().lowercase()
            val tol = FixedLength.fromMm(1.0).ticks
            aux.allOffcuts.filter {
                it.quantity > 0 &&
                    it.cutMode == activeGroup.cutMode &&
                    it.materialKey.trim().lowercase() == key &&
                    kotlin.math.abs(it.thicknessTicks - activeGroup.thicknessTicks) <= tol
            }
        } else emptyList()

        WorkspaceUiState(
            project = core.project,
            groups = core.groups,
            selectedGroupId = core.selectedGroupId,
            parts = core.parts,
            stocks = core.stocks,
            allPartsByGroup = aux.allPartsByGroup,
            allSolutionsByGroup = aux.allSolutionsByGroup,
            matchingOffcuts = matchingOffcuts,
            settings = aux.settings,
            isSolving = solveState.first,
            solverProgress = solveState.second,
            message = solveState.third
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WorkspaceUiState())

    private data class CoreBundle(
        val project: Project?,
        val groups: List<MaterialGroup>,
        val selectedGroupId: Long?,
        val parts: List<PartItem>,
        val stocks: List<StockItem>
    )

    private data class AuxBundle(
        val allPartsByGroup: Map<Long, List<PartItem>>,
        val allSolutionsByGroup: Map<Long, MaterialGroupSolution>,
        val allOffcuts: List<OffcutInventoryItem>,
        val settings: WorkshopSettings
    )

    fun selectGroup(groupId: Long) {
        selectedGroupIdFlow.value = groupId
    }

    fun clearMessage() {
        messageFlow.value = null
    }

    fun notifyMessage(msg: String) {
        messageFlow.value = msg
    }

    fun promoteQuickCalc(name: String) {
        viewModelScope.launch {
            repository.promoteQuickCalcToProject(projectId, name)
            messageFlow.value = "Saved as project \"$name\""
        }
    }

    fun updateProjectUnit(unit: UnitSystem) {
        val proj = uiState.value.project ?: return
        viewModelScope.launch {
            repository.updateProject(proj.copy(unitSystem = unit))
        }
    }

    fun addMaterialGroup(name: String, materialKey: String, thicknessTicks: Long, cutMode: CutMode) {
        viewModelScope.launch {
            val settings = preferences.settingsFlow.first()
            val newId = repository.addMaterialGroup(projectId, name, materialKey, thicknessTicks, cutMode, settings)
            selectedGroupIdFlow.value = newId
        }
    }

    fun updateMaterialGroup(updated: MaterialGroup) {
        viewModelScope.launch { repository.updateMaterialGroup(updated) }
    }

    fun deleteMaterialGroup(group: MaterialGroup) {
        if (uiState.value.groups.size <= 1) {
            messageFlow.value = "A project requires at least one material group"
            return
        }
        viewModelScope.launch {
            repository.deleteMaterialGroup(group)
            selectedGroupIdFlow.value = null
        }
    }

    // --- Parts ---

    fun savePart(part: PartItem) {
        viewModelScope.launch { repository.upsertPart(part, projectId) }
    }

    fun togglePartEnabled(part: PartItem) {
        viewModelScope.launch { repository.upsertPart(part.copy(enabled = !part.enabled), projectId) }
    }

    fun duplicatePart(part: PartItem) {
        viewModelScope.launch { repository.duplicatePart(part, projectId) }
    }

    fun deletePart(part: PartItem) {
        viewModelScope.launch { repository.deletePart(part, projectId) }
    }

    fun importPartsCsv(csvText: String) {
        val state = uiState.value
        val group = state.selectedGroup ?: return
        val proj = state.project ?: return
        viewModelScope.launch {
            val imported = CsvPartsCodec.importCsv(csvText, group.id, group.cutMode, proj.unitSystem, state.parts.size)
            if (imported.isEmpty()) {
                messageFlow.value = "No valid part rows found in CSV"
            } else {
                repository.insertPartsBatch(imported, group.id, projectId)
                messageFlow.value = "Imported ${imported.size} part row(s)"
            }
        }
    }

    fun buildExportPartsCsv(): String? {
        val state = uiState.value
        val group = state.selectedGroup ?: return null
        val proj = state.project ?: return null
        return CsvPartsCodec.exportCsv(state.parts, group.cutMode, proj.unitSystem, proj.imperialPrecision)
    }

    // --- Stock ---

    fun saveStock(stock: StockItem) {
        viewModelScope.launch { repository.upsertStock(stock, projectId) }
    }

    fun deleteStock(stock: StockItem) {
        viewModelScope.launch { repository.deleteStock(stock, projectId) }
    }

    // --- Optimization ---

    fun runOptimization(onComplete: () -> Unit) {
        val state = uiState.value
        val proj = state.project ?: return
        val group = state.selectedGroup ?: return
        val enabledParts = state.parts.filter { it.enabled && it.quantity > 0 }
        if (enabledParts.isEmpty()) {
            messageFlow.value = "Add at least one enabled part before optimizing"
            return
        }
        if (state.stocks.isEmpty() && (!group.useOffcutInventory || state.matchingOffcuts.isEmpty())) {
            messageFlow.value = "Add at least one stock sheet/bar or matching offcut first"
            return
        }

        solveJob?.cancel()
        solveJob = viewModelScope.launch {
            isSolvingFlow.value = true
            progressFlow.value = SolverProgress(0, 1, 0, 0.0, "Initializing portfolio heuristics...")
            try {
                val solution = optimizer.optimize(
                    group = group,
                    parts = state.parts,
                    stocks = state.stocks,
                    matchingOffcuts = state.matchingOffcuts,
                    unitSystem = proj.unitSystem,
                    imperialPrecision = proj.imperialPrecision,
                    onProgress = { prog -> progressFlow.value = prog }
                )
                repository.saveSolution(solution)
                isSolvingFlow.value = false
                progressFlow.value = null
                onComplete()
            } catch (_: CancellationException) {
                isSolvingFlow.value = false
                progressFlow.value = null
                messageFlow.value = "Optimization canceled"
            } catch (e: Exception) {
                isSolvingFlow.value = false
                progressFlow.value = null
                messageFlow.value = "Optimization error: ${e.message}"
            }
        }
    }

    fun cancelOptimization() {
        solveJob?.cancel()
    }

    fun setAllStocksUnlimitedAndReoptimize(onComplete: () -> Unit) {
        val group = uiState.value.selectedGroup ?: return
        viewModelScope.launch {
            repository.setAllStocksUnlimited(group.id, projectId)
            // Brief wait for Room Flow update then run with fresh snapshot
            val updatedStocks = uiState.value.stocks.map { it.copy(quantity = null) }
            val proj = uiState.value.project ?: return@launch
            isSolvingFlow.value = true
            try {
                val sol = optimizer.optimize(
                    group = group.copy(inputsVersion = group.inputsVersion + 1),
                    parts = uiState.value.parts,
                    stocks = updatedStocks,
                    matchingOffcuts = uiState.value.matchingOffcuts,
                    unitSystem = proj.unitSystem,
                    imperialPrecision = proj.imperialPrecision
                )
                repository.saveSolution(sol)
                onComplete()
            } finally {
                isSolvingFlow.value = false
            }
        }
    }

    // --- Results & Cut Mode Mutations (Persisted in Room) ---

    fun selectCandidate(index: Int) {
        val sol = uiState.value.activeSolution ?: return
        if (index !in sol.candidates.indices) return
        viewModelScope.launch {
            repository.saveSolution(sol.copy(selectedCandidateIndex = index))
        }
    }

    fun togglePartCutStatus(sheetIndex: Int, instanceId: String) {
        val sol = uiState.value.activeSolution ?: return
        val activeIdx = sol.selectedCandidateIndex
        val updatedCandidates = sol.candidates.mapIndexed { cIdx, cand ->
            if (cIdx != activeIdx) cand
            else cand.copy(
                sheets = cand.sheets.map { s ->
                    if (s.sheetIndex != sheetIndex) s
                    else s.copy(
                        placedParts = s.placedParts.map { p ->
                            if (p.instanceId == instanceId) p.copy(isCut = !p.isCut) else p
                        }
                    )
                }
            )
        }
        viewModelScope.launch {
            repository.saveSolution(sol.copy(candidates = updatedCandidates))
        }
    }

    fun toggleCutStepDone(sheetIndex: Int, stepNumber: Int, markDone: Boolean? = null) {
        val sol = uiState.value.activeSolution ?: return
        val activeIdx = sol.selectedCandidateIndex
        val updatedCandidates = sol.candidates.mapIndexed { cIdx, cand ->
            if (cIdx != activeIdx) cand
            else cand.copy(
                sheets = cand.sheets.map { s ->
                    if (s.sheetIndex != sheetIndex) s
                    else s.copy(
                        cutSteps = s.cutSteps.map { step ->
                            if (step.stepNumber == stepNumber) {
                                step.copy(isDone = markDone ?: !step.isDone)
                            } else step
                        }
                    )
                }
            )
        }
        viewModelScope.launch {
            repository.saveSolution(sol.copy(candidates = updatedCandidates))
        }
    }

    fun commitCutsToInventory(
        selectedRemnants: List<Pair<Int, Remnant>>,
        locationNote: String,
        onDone: () -> Unit
    ) {
        val state = uiState.value
        val project = state.project ?: return
        val group = state.selectedGroup ?: return
        val solution = state.activeSolution ?: return

        viewModelScope.launch {
            val (decremented, added) = repository.commitCutsToInventory(
                project = project,
                group = group,
                solution = solution,
                selectedRemnantsToSave = selectedRemnants,
                locationNote = locationNote
            )
            messageFlow.value = "Inventory updated: $decremented offcut(s) used, $added remnant(s) saved"
            onDone()
        }
    }

    class Factory(
        private val projectId: Long,
        private val repository: CutWiseRepository,
        private val preferences: WorkshopPreferencesRepository,
        private val optimizer: CutWiseOptimizer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            WorkspaceViewModel(projectId, repository, preferences, optimizer) as T
    }
}
