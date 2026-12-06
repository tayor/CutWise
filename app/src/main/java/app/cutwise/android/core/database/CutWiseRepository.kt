package app.cutwise.android.core.database

import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutTopology
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.MaterialGroupSolution
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.model.PartColorPalette
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.Remnant
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.core.preferences.WorkshopSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

data class ProjectSummaryItem(
    val project: Project,
    val groupCount: Int,
    val totalPartPieces: Int
)

enum class StarterTemplate(val title: String, val subtitle: String, val cutMode: CutMode) {
    BLANK_2D("Blank 2D Sheet Project", "Start fresh with 1 sheet material group", CutMode.SHEET_2D),
    BLANK_1D("Blank 1D Linear Project", "Start fresh with 1 linear stock group", CutMode.LINEAR_1D),
    CABINET_2D("Kitchen Base Cabinet", "18mm Birch Plywood + 6mm MDF Back (multi-material)", CutMode.SHEET_2D),
    SHELVING_1D("Workshop Lumber Frame", "2×4 SPF 2400mm linear framing pieces", CutMode.LINEAR_1D)
}

class CutWiseRepository(private val dao: CutWiseDao) {

    val projectSummaries: Flow<List<ProjectSummaryItem>> = dao.observeProjectSummaries().map { rows ->
        rows.map { row ->
            ProjectSummaryItem(
                project = Project(
                    id = row.id,
                    name = row.name,
                    notes = row.notes,
                    unitSystem = runCatching { UnitSystem.valueOf(row.unitSystem) }.getOrDefault(UnitSystem.MM),
                    imperialPrecision = runCatching { ImperialPrecision.valueOf(row.imperialPrecision) }.getOrDefault(ImperialPrecision.SIXTEENTH),
                    currencySymbol = row.currencySymbol,
                    taxPercent = row.taxPercent,
                    createdAt = row.createdAt,
                    updatedAt = row.updatedAt,
                    isArchived = row.isArchived,
                    isQuickCalc = row.isQuickCalc
                ),
                groupCount = row.groupCount,
                totalPartPieces = row.totalPartPieces
            )
        }
    }

    val allOffcuts: Flow<List<OffcutInventoryItem>> = dao.observeAllOffcuts().map { list ->
        list.map { it.toDomain() }
    }

    fun observeProject(projectId: Long): Flow<Project?> = dao.observeProject(projectId).map { it?.toDomain() }

    fun observeMaterialGroups(projectId: Long): Flow<List<MaterialGroup>> =
        dao.observeMaterialGroups(projectId).map { list -> list.map { it.toDomain() } }

    fun observeMaterialGroup(groupId: Long): Flow<MaterialGroup?> =
        dao.observeMaterialGroup(groupId).map { it?.toDomain() }

    fun observeParts(groupId: Long): Flow<List<PartItem>> =
        dao.observeParts(groupId).map { list -> list.map { it.toDomain() } }

    fun observePartsForProject(projectId: Long): Flow<Map<Long, List<PartItem>>> =
        dao.observePartsForProject(projectId).map { list ->
            list.map { it.toDomain() }.groupBy { it.materialGroupId }
        }

    fun observeStocks(groupId: Long): Flow<List<StockItem>> =
        dao.observeStocks(groupId).map { list -> list.map { it.toDomain() } }

    fun observeSolution(groupId: Long): Flow<MaterialGroupSolution?> =
        dao.observeSolution(groupId).map { entity ->
            entity?.let { runCatching { CutWiseJson.solutionAdapter.fromJson(it.solutionJson) }.getOrNull() }
        }

    fun observeSolutionsForProject(projectId: Long): Flow<Map<Long, MaterialGroupSolution>> =
        dao.observeSolutionsForProject(projectId).map { list ->
            list.mapNotNull { entity ->
                val sol = runCatching { CutWiseJson.solutionAdapter.fromJson(entity.solutionJson) }.getOrNull()
                if (sol != null) entity.materialGroupId to sol else null
            }.toMap()
        }

    // --- Project Lifecycle ---

    suspend fun createProject(
        name: String,
        notes: String,
        template: StarterTemplate,
        settings: WorkshopSettings,
        isQuickCalc: Boolean = false
    ): Long {
        val now = System.currentTimeMillis()
        val projectId = dao.insertProject(
            ProjectEntity(
                name = name.ifBlank { if (isQuickCalc) "Quick Calc" else "Untitled Project" },
                notes = notes,
                unitSystem = settings.defaultUnitSystem.name,
                imperialPrecision = settings.defaultImperialPrecision.name,
                currencySymbol = settings.currencySymbol,
                taxPercent = settings.defaultTaxPercent,
                createdAt = now,
                updatedAt = now,
                isArchived = false,
                isQuickCalc = isQuickCalc
            )
        )

        when (template) {
            StarterTemplate.BLANK_2D -> {
                val gId = insertDefaultGroup(projectId, "Sheet Material", "Birch Plywood", CutMode.SHEET_2D, settings)
                val isImp = settings.defaultUnitSystem.isImperial
                dao.insertStock(
                    StockItem(
                        materialGroupId = gId,
                        label = if (isImp) "4' × 8' Plywood" else "2440 × 1220 Plywood",
                        widthTicks = if (isImp) FixedLength.fromInches(48.0).ticks else FixedLength.fromMm(1220).ticks,
                        heightTicks = if (isImp) FixedLength.fromInches(96.0).ticks else FixedLength.fromMm(2440).ticks,
                        quantity = null,
                        unitCostCents = 7500L,
                        grainAxis = GrainAxis.ALONG_HEIGHT,
                        applyTrim = true
                    ).toEntity()
                )
            }
            StarterTemplate.BLANK_1D -> {
                val gId = insertDefaultGroup(projectId, "Linear Stock", "SPF Lumber", CutMode.LINEAR_1D, settings)
                val isImp = settings.defaultUnitSystem.isImperial
                dao.insertStock(
                    StockItem(
                        materialGroupId = gId,
                        label = if (isImp) "8' 2×4 Lumber" else "2400 mm Timber",
                        widthTicks = if (isImp) FixedLength.fromFeet(8.0).ticks else FixedLength.fromMm(2400).ticks,
                        heightTicks = FixedLength.fromMm(100).ticks,
                        quantity = null,
                        unitCostCents = 850L,
                        applyTrim = true
                    ).toEntity()
                )
            }
            StarterTemplate.CABINET_2D -> {
                val g1 = insertDefaultGroup(projectId, "18mm Carcass", "Birch Plywood", CutMode.SHEET_2D, settings)
                dao.insertStock(
                    StockItem(
                        materialGroupId = g1,
                        label = "2440 × 1220 Birch 18mm",
                        widthTicks = FixedLength.fromMm(1220).ticks,
                        heightTicks = FixedLength.fromMm(2440).ticks,
                        quantity = null,
                        unitCostCents = 9200L,
                        grainAxis = GrainAxis.ALONG_HEIGHT,
                        applyTrim = true
                    ).toEntity()
                )
                val carcassParts = listOf(
                    PartItem(materialGroupId = g1, label = "Side Panel", widthTicks = FixedLength.fromMm(560).ticks, heightTicks = FixedLength.fromMm(720).ticks, quantity = 2, grainLock = GrainLock.ALONG_HEIGHT, bandLeft = true, colorHex = PartColorPalette.colorForIndex(0)),
                    PartItem(materialGroupId = g1, label = "Bottom Deck", widthTicks = FixedLength.fromMm(560).ticks, heightTicks = FixedLength.fromMm(764).ticks, quantity = 1, grainLock = GrainLock.NONE, bandLeft = true, colorHex = PartColorPalette.colorForIndex(1)),
                    PartItem(materialGroupId = g1, label = "Adjustable Shelf", widthTicks = FixedLength.fromMm(530).ticks, heightTicks = FixedLength.fromMm(760).ticks, quantity = 2, grainLock = GrainLock.NONE, bandLeft = true, colorHex = PartColorPalette.colorForIndex(2)),
                    PartItem(materialGroupId = g1, label = "Top Stretcher", widthTicks = FixedLength.fromMm(100).ticks, heightTicks = FixedLength.fromMm(764).ticks, quantity = 2, grainLock = GrainLock.NONE, colorHex = PartColorPalette.colorForIndex(3)),
                    PartItem(materialGroupId = g1, label = "Cabinet Door", widthTicks = FixedLength.fromMm(396).ticks, heightTicks = FixedLength.fromMm(715).ticks, quantity = 2, grainLock = GrainLock.ALONG_HEIGHT, bandTop = true, bandBottom = true, bandLeft = true, bandRight = true, colorHex = PartColorPalette.colorForIndex(4))
                )
                dao.insertParts(carcassParts.map { it.toEntity() })

                val g2 = insertDefaultGroup(projectId, "6mm Back Panel", "MDF", CutMode.SHEET_2D, settings, thicknessMm = 6.0)
                dao.insertStock(
                    StockItem(
                        materialGroupId = g2,
                        label = "2440 × 1220 MDF 6mm",
                        widthTicks = FixedLength.fromMm(1220).ticks,
                        heightTicks = FixedLength.fromMm(2440).ticks,
                        quantity = null,
                        unitCostCents = 2400L,
                        grainAxis = GrainAxis.NONE,
                        applyTrim = true
                    ).toEntity()
                )
                dao.insertPart(
                    PartItem(
                        materialGroupId = g2,
                        label = "Cabinet Back",
                        widthTicks = FixedLength.fromMm(716).ticks,
                        heightTicks = FixedLength.fromMm(796).ticks,
                        quantity = 1,
                        colorHex = PartColorPalette.colorForIndex(5)
                    ).toEntity()
                )
            }
            StarterTemplate.SHELVING_1D -> {
                val g1 = insertDefaultGroup(projectId, "2×4 Framing", "SPF Lumber", CutMode.LINEAR_1D, settings, thicknessMm = 38.0)
                dao.insertStock(
                    StockItem(
                        materialGroupId = g1,
                        label = "2400 mm 2×4 SPF",
                        widthTicks = FixedLength.fromMm(2400).ticks,
                        heightTicks = FixedLength.fromMm(89).ticks,
                        quantity = null,
                        unitCostCents = 750L,
                        applyTrim = true
                    ).toEntity()
                )
                val frameParts = listOf(
                    PartItem(materialGroupId = g1, label = "Upright Post", widthTicks = FixedLength.fromMm(1800).ticks, heightTicks = 1L, quantity = 4, colorHex = PartColorPalette.colorForIndex(0), angleNote = "90° / 90°"),
                    PartItem(materialGroupId = g1, label = "Long Rail", widthTicks = FixedLength.fromMm(1120).ticks, heightTicks = 1L, quantity = 8, colorHex = PartColorPalette.colorForIndex(1), angleNote = "90° / 90°"),
                    PartItem(materialGroupId = g1, label = "Cross Cleat", widthTicks = FixedLength.fromMm(450).ticks, heightTicks = 1L, quantity = 12, colorHex = PartColorPalette.colorForIndex(2), angleNote = "90° / 90°")
                )
                dao.insertParts(frameParts.map { it.toEntity() })
            }
        }

        return projectId
    }

    private suspend fun insertDefaultGroup(
        projectId: Long,
        name: String,
        materialKey: String,
        cutMode: CutMode,
        settings: WorkshopSettings,
        thicknessMm: Double = 18.0
    ): Long {
        val trim = settings.defaultTrimTicks
        return dao.insertMaterialGroup(
            MaterialGroup(
                projectId = projectId,
                name = name,
                materialKey = materialKey,
                thicknessTicks = FixedLength.fromMm(thicknessMm).ticks,
                cutMode = cutMode,
                kerfTicks = settings.defaultKerfTicks,
                trimLeftTicks = trim,
                trimRightTicks = trim,
                trimTopTicks = if (cutMode == CutMode.SHEET_2D) trim else 0L,
                trimBottomTicks = if (cutMode == CutMode.SHEET_2D) trim else 0L,
                topology = CutTopology.GUILLOTINE,
                minUsableOffcutWidthTicks = settings.defaultMinOffcutWidthTicks,
                minUsableOffcutHeightTicks = settings.defaultMinOffcutHeightTicks
            ).toEntity()
        )
    }

    suspend fun promoteQuickCalcToProject(projectId: Long, newName: String) {
        val existing = dao.getProjectById(projectId) ?: return
        dao.updateProject(
            existing.copy(
                name = newName.ifBlank { "Saved Workshop Plan" },
                isQuickCalc = false,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateProject(project: Project) {
        dao.updateProject(project.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun toggleArchiveProject(project: Project) {
        dao.updateProject(project.copy(isArchived = !project.isArchived, updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun duplicateProject(projectId: Long): Long? {
        val src = dao.getProjectById(projectId) ?: return null
        val now = System.currentTimeMillis()
        val newProjId = dao.insertProject(
            src.copy(
                id = 0L,
                name = "${src.name} (Copy)",
                createdAt = now,
                updatedAt = now,
                isArchived = false,
                isQuickCalc = false
            )
        )
        val groups = dao.getMaterialGroupsSnapshot(projectId)
        for (g in groups) {
            val newGId = dao.insertMaterialGroup(g.copy(id = 0L, projectId = newProjId))
            val parts = dao.getPartsSnapshot(g.id)
            dao.insertParts(parts.map { it.copy(id = 0L, materialGroupId = newGId) })
            val stocks = dao.getStocksSnapshot(g.id)
            stocks.forEach { dao.insertStock(it.copy(id = 0L, materialGroupId = newGId)) }
        }
        return newProjId
    }

    suspend fun deleteProject(projectId: Long) = dao.deleteProjectById(projectId)

    // --- Material Groups ---

    suspend fun addMaterialGroup(
        projectId: Long,
        name: String,
        materialKey: String,
        thicknessTicks: Long,
        cutMode: CutMode,
        settings: WorkshopSettings
    ): Long {
        val gId = dao.insertMaterialGroup(
            MaterialGroup(
                projectId = projectId,
                name = name.ifBlank { "Material" },
                materialKey = materialKey.ifBlank { "Plywood" },
                thicknessTicks = thicknessTicks,
                cutMode = cutMode,
                kerfTicks = settings.defaultKerfTicks,
                trimLeftTicks = settings.defaultTrimTicks,
                trimRightTicks = settings.defaultTrimTicks,
                trimTopTicks = if (cutMode == CutMode.SHEET_2D) settings.defaultTrimTicks else 0L,
                trimBottomTicks = if (cutMode == CutMode.SHEET_2D) settings.defaultTrimTicks else 0L,
                minUsableOffcutWidthTicks = settings.defaultMinOffcutWidthTicks,
                minUsableOffcutHeightTicks = settings.defaultMinOffcutHeightTicks
            ).toEntity()
        )
        dao.touchProject(projectId)
        return gId
    }

    suspend fun updateMaterialGroup(group: MaterialGroup) {
        dao.updateMaterialGroup(group.copy(inputsVersion = group.inputsVersion + 1).toEntity())
        dao.touchProject(group.projectId)
    }

    suspend fun deleteMaterialGroup(group: MaterialGroup) {
        dao.deleteMaterialGroupById(group.id)
        dao.touchProject(group.projectId)
    }

    // --- Parts ---

    suspend fun upsertPart(part: PartItem, projectId: Long): Long {
        val id = dao.insertPart(part.toEntity())
        dao.bumpGroupInputsVersion(part.materialGroupId)
        dao.touchProject(projectId)
        return id
    }

    suspend fun insertPartsBatch(parts: List<PartItem>, groupId: Long, projectId: Long) {
        if (parts.isEmpty()) return
        dao.insertParts(parts.map { it.toEntity() })
        dao.bumpGroupInputsVersion(groupId)
        dao.touchProject(projectId)
    }

    suspend fun duplicatePart(part: PartItem, projectId: Long) {
        dao.insertPart(part.copy(id = 0L, label = "${part.label} (Copy)").toEntity())
        dao.bumpGroupInputsVersion(part.materialGroupId)
        dao.touchProject(projectId)
    }

    suspend fun deletePart(part: PartItem, projectId: Long) {
        dao.deletePartById(part.id)
        dao.bumpGroupInputsVersion(part.materialGroupId)
        dao.touchProject(projectId)
    }

    // --- Stock ---

    suspend fun upsertStock(stock: StockItem, projectId: Long): Long {
        val id = dao.insertStock(stock.toEntity())
        dao.bumpGroupInputsVersion(stock.materialGroupId)
        dao.touchProject(projectId)
        return id
    }

    suspend fun deleteStock(stock: StockItem, projectId: Long) {
        dao.deleteStockById(stock.id)
        dao.bumpGroupInputsVersion(stock.materialGroupId)
        dao.touchProject(projectId)
    }

    suspend fun setAllStocksUnlimited(groupId: Long, projectId: Long) {
        val stocks = dao.getStocksSnapshot(groupId)
        stocks.forEach { s -> dao.updateStock(s.copy(quantity = null)) }
        dao.bumpGroupInputsVersion(groupId)
        dao.touchProject(projectId)
    }

    // --- Solutions & Cut Check-Off Persistence ---

    suspend fun saveSolution(solution: MaterialGroupSolution) {
        val json = CutWiseJson.solutionAdapter.toJson(solution)
        dao.upsertSolution(SolutionEntity(solution.materialGroupId, json, System.currentTimeMillis()))
    }

    suspend fun getSolutionSnapshot(groupId: Long): MaterialGroupSolution? {
        val entity = dao.getSolutionSnapshot(groupId) ?: return null
        return runCatching { CutWiseJson.solutionAdapter.fromJson(entity.solutionJson) }.getOrNull()
    }

    // --- Offcut Inventory & Closed-Loop Commit ---

    suspend fun getNextOffcutCode(): String {
        val count = dao.getTotalOffcutCount() + 1
        return String.format(Locale.US, "SCR-%03d", count)
    }

    suspend fun upsertOffcut(item: OffcutInventoryItem): Long {
        val code = item.code.ifBlank { getNextOffcutCode() }
        return dao.insertOffcut(item.copy(code = code).toEntity())
    }

    suspend fun deleteOffcut(offcutId: Long) = dao.deleteOffcutById(offcutId)

    suspend fun getMatchingOffcuts(group: MaterialGroup): List<OffcutInventoryItem> {
        val all = dao.getAllOffcutsSnapshot().map { it.toDomain() }
        val key = group.materialKey.trim().lowercase()
        val thicknessTol = FixedLength.fromMm(1.0).ticks
        return all.filter { item ->
            item.quantity > 0 &&
                item.cutMode == group.cutMode &&
                item.materialKey.trim().lowercase() == key &&
                kotlin.math.abs(item.thicknessTicks - group.thicknessTicks) <= thicknessTol
        }
    }

    /**
     * Closed-loop workshop commit:
     * 1) Decrements consumed inventory offcuts.
     * 2) Inserts newly selected usable remnants into the global Offcut Inventory.
     * 3) Marks the solution committed so it isn't double-committed.
     */
    suspend fun commitCutsToInventory(
        project: Project,
        group: MaterialGroup,
        solution: MaterialGroupSolution,
        selectedRemnantsToSave: List<Pair<Int, Remnant>>, // (sheetIndex, remnant)
        locationNote: String
    ): Pair<Int, Int> {
        val candidate = solution.activeCandidate ?: return 0 to 0

        // 1. Decrement consumed offcuts
        var decrementedCount = 0
        val consumedById = candidate.sheets
            .mapNotNull { if (it.isOffcut) it.sourceOffcutId else null }
            .groupingBy { it }
            .eachCount()

        for ((offcutId, usedQty) in consumedById) {
            val existing = dao.getOffcutById(offcutId) ?: continue
            val newQty = (existing.quantity - usedQty).coerceAtLeast(0)
            if (newQty == 0) {
                dao.deleteOffcutById(offcutId)
            } else {
                dao.updateOffcut(existing.copy(quantity = newQty))
            }
            decrementedCount += usedQty
        }

        // 2. Insert selected usable remnants into Offcut Inventory
        val savedIds = mutableMapOf<String, Long>()
        var addedCount = 0
        for ((sheetIdx, remnant) in selectedRemnantsToSave) {
            val sheet = candidate.sheets.getOrNull(sheetIdx)
            val code = getNextOffcutCode()
            val newId = dao.insertOffcut(
                OffcutInventoryEntity(
                    code = code,
                    materialKey = group.materialKey,
                    thicknessTicks = group.thicknessTicks,
                    cutMode = group.cutMode.name,
                    widthTicks = remnant.widthTicks,
                    heightTicks = remnant.heightTicks,
                    quantity = 1,
                    grainAxis = sheet?.grainAxis ?: GrainAxis.NONE.name,
                    locationNote = locationNote.ifBlank { "From ${project.name}" },
                    sourceProjectId = project.id,
                    createdAt = System.currentTimeMillis()
                )
            )
            savedIds[remnant.id] = newId
            addedCount++
        }

        // 3. Mark solution committed & attach savedToInventoryId to remnants
        val updatedCandidates = solution.candidates.mapIndexed { cIdx, cand ->
            if (cIdx != solution.selectedCandidateIndex) cand
            else cand.copy(
                sheets = cand.sheets.map { s ->
                    s.copy(
                        remnants = s.remnants.map { r ->
                            savedIds[r.id]?.let { r.copy(savedToInventoryId = it) } ?: r
                        }
                    )
                }
            )
        }
        saveSolution(solution.copy(candidates = updatedCandidates, isCommittedToInventory = true))

        return decrementedCount to addedCount
    }

    // --- Full JSON Backup & Restore ---

    suspend fun exportBackupJson(): String {
        val projects = dao.getAllProjectsSnapshot().filter { !it.isQuickCalc }
        val backupProjects = projects.map { p ->
            val groups = dao.getMaterialGroupsSnapshot(p.id).map { g ->
                val parts = dao.getPartsSnapshot(g.id).map { pt ->
                    BackupPart(
                        label = pt.label, widthTicks = pt.widthTicks, heightTicks = pt.heightTicks,
                        quantity = pt.quantity, grainLock = pt.grainLock, bandTop = pt.bandTop,
                        bandBottom = pt.bandBottom, bandLeft = pt.bandLeft, bandRight = pt.bandRight,
                        colorHex = pt.colorHex, enabled = pt.enabled, angleNote = pt.angleNote
                    )
                }
                val stocks = dao.getStocksSnapshot(g.id).map { st ->
                    BackupStock(
                        label = st.label, widthTicks = st.widthTicks, heightTicks = st.heightTicks,
                        quantity = st.quantity, unitCostCents = st.unitCostCents,
                        grainAxis = st.grainAxis, applyTrim = st.applyTrim
                    )
                }
                BackupMaterialGroup(
                    name = g.name, materialKey = g.materialKey, thicknessTicks = g.thicknessTicks,
                    cutMode = g.cutMode, kerfTicks = g.kerfTicks, trimLeftTicks = g.trimLeftTicks,
                    trimRightTicks = g.trimRightTicks, trimTopTicks = g.trimTopTicks,
                    trimBottomTicks = g.trimBottomTicks, topology = g.topology,
                    cutOrientationBias = g.cutOrientationBias, useOffcutInventory = g.useOffcutInventory,
                    scrapPolicy = g.scrapPolicy, minUsableOffcutWidthTicks = g.minUsableOffcutWidthTicks,
                    minUsableOffcutHeightTicks = g.minUsableOffcutHeightTicks,
                    deductEdgeBanding = g.deductEdgeBanding,
                    edgeBandingThicknessTicks = g.edgeBandingThicknessTicks,
                    edgeBandingLabel = g.edgeBandingLabel,
                    edgeBandingCostPerMeterCents = g.edgeBandingCostPerMeterCents,
                    edgeBandingOveragePercent = g.edgeBandingOveragePercent,
                    parts = parts, stocks = stocks
                )
            }
            BackupProject(
                name = p.name, notes = p.notes, unitSystem = p.unitSystem,
                imperialPrecision = p.imperialPrecision, currencySymbol = p.currencySymbol,
                taxPercent = p.taxPercent, isArchived = p.isArchived, groups = groups
            )
        }
        val offcuts = dao.getAllOffcutsSnapshot().map { o ->
            BackupOffcut(
                code = o.code, materialKey = o.materialKey, thicknessTicks = o.thicknessTicks,
                cutMode = o.cutMode, widthTicks = o.widthTicks, heightTicks = o.heightTicks,
                quantity = o.quantity, grainAxis = o.grainAxis, locationNote = o.locationNote
            )
        }
        return CutWiseJson.backupAdapter.toJson(
            CutWiseBackupBundle(projects = backupProjects, offcuts = offcuts)
        )
    }

    suspend fun importBackupJson(json: String): Pair<Int, Int> {
        val bundle = CutWiseJson.backupAdapter.fromJson(json)
            ?: throw IllegalArgumentException("Invalid CutWise backup file")
        val now = System.currentTimeMillis()
        var projCount = 0
        var offcutCount = 0

        for (bp in bundle.projects) {
            val pId = dao.insertProject(
                ProjectEntity(
                    name = bp.name, notes = bp.notes, unitSystem = bp.unitSystem,
                    imperialPrecision = bp.imperialPrecision, currencySymbol = bp.currencySymbol,
                    taxPercent = bp.taxPercent, createdAt = now, updatedAt = now,
                    isArchived = bp.isArchived, isQuickCalc = false
                )
            )
            projCount++
            for (bg in bp.groups) {
                val gId = dao.insertMaterialGroup(
                    MaterialGroupEntity(
                        projectId = pId, name = bg.name, materialKey = bg.materialKey,
                        thicknessTicks = bg.thicknessTicks, cutMode = bg.cutMode,
                        kerfTicks = bg.kerfTicks, trimLeftTicks = bg.trimLeftTicks,
                        trimRightTicks = bg.trimRightTicks, trimTopTicks = bg.trimTopTicks,
                        trimBottomTicks = bg.trimBottomTicks, topology = bg.topology,
                        cutOrientationBias = bg.cutOrientationBias,
                        useOffcutInventory = bg.useOffcutInventory, scrapPolicy = bg.scrapPolicy,
                        minUsableOffcutWidthTicks = bg.minUsableOffcutWidthTicks,
                        minUsableOffcutHeightTicks = bg.minUsableOffcutHeightTicks,
                        deductEdgeBanding = bg.deductEdgeBanding,
                        edgeBandingThicknessTicks = bg.edgeBandingThicknessTicks,
                        edgeBandingLabel = bg.edgeBandingLabel,
                        edgeBandingCostPerMeterCents = bg.edgeBandingCostPerMeterCents,
                        edgeBandingOveragePercent = bg.edgeBandingOveragePercent,
                        inputsVersion = 1L
                    )
                )
                dao.insertParts(
                    bg.parts.map { pt ->
                        PartItemEntity(
                            materialGroupId = gId, label = pt.label, widthTicks = pt.widthTicks,
                            heightTicks = pt.heightTicks, quantity = pt.quantity, grainLock = pt.grainLock,
                            bandTop = pt.bandTop, bandBottom = pt.bandBottom, bandLeft = pt.bandLeft,
                            bandRight = pt.bandRight, colorHex = pt.colorHex, enabled = pt.enabled,
                            angleNote = pt.angleNote
                        )
                    }
                )
                bg.stocks.forEach { st ->
                    dao.insertStock(
                        StockItemEntity(
                            materialGroupId = gId, label = st.label, widthTicks = st.widthTicks,
                            heightTicks = st.heightTicks, quantity = st.quantity,
                            unitCostCents = st.unitCostCents, grainAxis = st.grainAxis,
                            applyTrim = st.applyTrim
                        )
                    )
                }
            }
        }

        for (bo in bundle.offcuts) {
            dao.insertOffcut(
                OffcutInventoryEntity(
                    code = bo.code.ifBlank { getNextOffcutCode() },
                    materialKey = bo.materialKey,
                    thicknessTicks = bo.thicknessTicks,
                    cutMode = bo.cutMode,
                    widthTicks = bo.widthTicks,
                    heightTicks = bo.heightTicks,
                    quantity = bo.quantity,
                    grainAxis = bo.grainAxis,
                    locationNote = bo.locationNote,
                    sourceProjectId = null,
                    createdAt = now
                )
            )
            offcutCount++
        }
        return projCount to offcutCount
    }
}
