package app.cutwise.android.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutOrientationBias
import app.cutwise.android.core.model.CutTopology
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.ScrapPolicy
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitSystem

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val notes: String = "",
    val unitSystem: String = UnitSystem.MM.name,
    val imperialPrecision: String = ImperialPrecision.SIXTEENTH.name,
    val currencySymbol: String = "$",
    val taxPercent: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isArchived: Boolean = false,
    val isQuickCalc: Boolean = false
)

@Entity(
    tableName = "material_groups",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class MaterialGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectId: Long,
    val name: String,
    val materialKey: String,
    val thicknessTicks: Long,
    val cutMode: String,
    val kerfTicks: Long,
    val trimLeftTicks: Long,
    val trimRightTicks: Long,
    val trimTopTicks: Long,
    val trimBottomTicks: Long,
    val topology: String,
    val cutOrientationBias: String,
    val useOffcutInventory: Boolean,
    val scrapPolicy: String,
    val minUsableOffcutWidthTicks: Long,
    val minUsableOffcutHeightTicks: Long,
    val deductEdgeBanding: Boolean,
    val edgeBandingThicknessTicks: Long,
    val edgeBandingLabel: String,
    val edgeBandingCostPerMeterCents: Long,
    val edgeBandingOveragePercent: Int,
    val inputsVersion: Long
)

@Entity(
    tableName = "part_items",
    foreignKeys = [
        ForeignKey(
            entity = MaterialGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["materialGroupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("materialGroupId")]
)
data class PartItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val materialGroupId: Long,
    val label: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int,
    val grainLock: String,
    val bandTop: Boolean,
    val bandBottom: Boolean,
    val bandLeft: Boolean,
    val bandRight: Boolean,
    val colorHex: String,
    val enabled: Boolean,
    val angleNote: String
)

@Entity(
    tableName = "stock_items",
    foreignKeys = [
        ForeignKey(
            entity = MaterialGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["materialGroupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("materialGroupId")]
)
data class StockItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val materialGroupId: Long,
    val label: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int?,
    val unitCostCents: Long,
    val grainAxis: String,
    val applyTrim: Boolean
)

@Entity(
    tableName = "solutions",
    foreignKeys = [
        ForeignKey(
            entity = MaterialGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["materialGroupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("materialGroupId", unique = true)]
)
data class SolutionEntity(
    @PrimaryKey val materialGroupId: Long,
    val solutionJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "offcut_inventory")
data class OffcutInventoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val code: String,
    val materialKey: String,
    val thicknessTicks: Long,
    val cutMode: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int,
    val grainAxis: String,
    val locationNote: String,
    val sourceProjectId: Long?,
    val createdAt: Long
)

// --- Domain Mappers ---

fun ProjectEntity.toDomain(): Project = Project(
    id = id,
    name = name,
    notes = notes,
    unitSystem = runCatching { UnitSystem.valueOf(unitSystem) }.getOrDefault(UnitSystem.MM),
    imperialPrecision = runCatching { ImperialPrecision.valueOf(imperialPrecision) }.getOrDefault(ImperialPrecision.SIXTEENTH),
    currencySymbol = currencySymbol,
    taxPercent = taxPercent,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isArchived = isArchived,
    isQuickCalc = isQuickCalc
)

fun Project.toEntity(): ProjectEntity = ProjectEntity(
    id = id,
    name = name,
    notes = notes,
    unitSystem = unitSystem.name,
    imperialPrecision = imperialPrecision.name,
    currencySymbol = currencySymbol,
    taxPercent = taxPercent,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isArchived = isArchived,
    isQuickCalc = isQuickCalc
)

fun MaterialGroupEntity.toDomain(): MaterialGroup = MaterialGroup(
    id = id,
    projectId = projectId,
    name = name,
    materialKey = materialKey,
    thicknessTicks = thicknessTicks,
    cutMode = runCatching { CutMode.valueOf(cutMode) }.getOrDefault(CutMode.SHEET_2D),
    kerfTicks = kerfTicks,
    trimLeftTicks = trimLeftTicks,
    trimRightTicks = trimRightTicks,
    trimTopTicks = trimTopTicks,
    trimBottomTicks = trimBottomTicks,
    topology = runCatching { CutTopology.valueOf(topology) }.getOrDefault(CutTopology.GUILLOTINE),
    cutOrientationBias = runCatching { CutOrientationBias.valueOf(cutOrientationBias) }.getOrDefault(CutOrientationBias.AUTO),
    useOffcutInventory = useOffcutInventory,
    scrapPolicy = runCatching { ScrapPolicy.valueOf(scrapPolicy) }.getOrDefault(ScrapPolicy.SCRAPS_FIRST),
    minUsableOffcutWidthTicks = minUsableOffcutWidthTicks,
    minUsableOffcutHeightTicks = minUsableOffcutHeightTicks,
    deductEdgeBanding = deductEdgeBanding,
    edgeBandingThicknessTicks = edgeBandingThicknessTicks,
    edgeBandingLabel = edgeBandingLabel,
    edgeBandingCostPerMeterCents = edgeBandingCostPerMeterCents,
    edgeBandingOveragePercent = edgeBandingOveragePercent,
    inputsVersion = inputsVersion
)

fun MaterialGroup.toEntity(): MaterialGroupEntity = MaterialGroupEntity(
    id = id,
    projectId = projectId,
    name = name,
    materialKey = materialKey,
    thicknessTicks = thicknessTicks,
    cutMode = cutMode.name,
    kerfTicks = kerfTicks,
    trimLeftTicks = trimLeftTicks,
    trimRightTicks = trimRightTicks,
    trimTopTicks = trimTopTicks,
    trimBottomTicks = trimBottomTicks,
    topology = topology.name,
    cutOrientationBias = cutOrientationBias.name,
    useOffcutInventory = useOffcutInventory,
    scrapPolicy = scrapPolicy.name,
    minUsableOffcutWidthTicks = minUsableOffcutWidthTicks,
    minUsableOffcutHeightTicks = minUsableOffcutHeightTicks,
    deductEdgeBanding = deductEdgeBanding,
    edgeBandingThicknessTicks = edgeBandingThicknessTicks,
    edgeBandingLabel = edgeBandingLabel,
    edgeBandingCostPerMeterCents = edgeBandingCostPerMeterCents,
    edgeBandingOveragePercent = edgeBandingOveragePercent,
    inputsVersion = inputsVersion
)

fun PartItemEntity.toDomain(): PartItem = PartItem(
    id = id,
    materialGroupId = materialGroupId,
    label = label,
    widthTicks = widthTicks,
    heightTicks = heightTicks,
    quantity = quantity,
    grainLock = runCatching { GrainLock.valueOf(grainLock) }.getOrDefault(GrainLock.NONE),
    bandTop = bandTop,
    bandBottom = bandBottom,
    bandLeft = bandLeft,
    bandRight = bandRight,
    colorHex = colorHex,
    enabled = enabled,
    angleNote = angleNote
)

fun PartItem.toEntity(): PartItemEntity = PartItemEntity(
    id = id,
    materialGroupId = materialGroupId,
    label = label,
    widthTicks = widthTicks,
    heightTicks = heightTicks,
    quantity = quantity,
    grainLock = grainLock.name,
    bandTop = bandTop,
    bandBottom = bandBottom,
    bandLeft = bandLeft,
    bandRight = bandRight,
    colorHex = colorHex,
    enabled = enabled,
    angleNote = angleNote
)

fun StockItemEntity.toDomain(): StockItem = StockItem(
    id = id,
    materialGroupId = materialGroupId,
    label = label,
    widthTicks = widthTicks,
    heightTicks = heightTicks,
    quantity = quantity,
    unitCostCents = unitCostCents,
    grainAxis = runCatching { GrainAxis.valueOf(grainAxis) }.getOrDefault(GrainAxis.NONE),
    applyTrim = applyTrim
)

fun StockItem.toEntity(): StockItemEntity = StockItemEntity(
    id = id,
    materialGroupId = materialGroupId,
    label = label,
    widthTicks = widthTicks,
    heightTicks = heightTicks,
    quantity = quantity,
    unitCostCents = unitCostCents,
    grainAxis = grainAxis.name,
    applyTrim = applyTrim
)

fun OffcutInventoryEntity.toDomain(): OffcutInventoryItem = OffcutInventoryItem(
    id = id,
    code = code,
    materialKey = materialKey,
    thicknessTicks = thicknessTicks,
    cutMode = runCatching { CutMode.valueOf(cutMode) }.getOrDefault(CutMode.SHEET_2D),
    widthTicks = widthTicks,
    heightTicks = heightTicks,
    quantity = quantity,
    grainAxis = runCatching { GrainAxis.valueOf(grainAxis) }.getOrDefault(GrainAxis.NONE),
    locationNote = locationNote,
    sourceProjectId = sourceProjectId,
    createdAt = createdAt
)

fun OffcutInventoryItem.toEntity(): OffcutInventoryEntity = OffcutInventoryEntity(
    id = id,
    code = code,
    materialKey = materialKey,
    thicknessTicks = thicknessTicks,
    cutMode = cutMode.name,
    widthTicks = widthTicks,
    heightTicks = heightTicks,
    quantity = quantity,
    grainAxis = grainAxis.name,
    locationNote = locationNote,
    sourceProjectId = sourceProjectId,
    createdAt = createdAt
)
