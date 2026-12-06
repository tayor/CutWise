package app.cutwise.android.core.model

import com.squareup.moshi.JsonClass

enum class CutMode(val label: String) {
    SHEET_2D("2D Sheet Goods"),
    LINEAR_1D("1D Linear Stock")
}

enum class GrainLock(val label: String) {
    NONE("Rotatable"),
    ALONG_HEIGHT("Lock Length (↕)"),
    ALONG_WIDTH("Lock Width (↔)")
}

enum class GrainAxis(val label: String) {
    NONE("No Grain"),
    ALONG_HEIGHT("Along Length (↕)"),
    ALONG_WIDTH("Along Width (↔)")
}

enum class CutTopology(val label: String, val subtitle: String) {
    GUILLOTINE("Guillotine (Saw)", "Edge-to-edge straight cuts for table, track & panel saws"),
    FREEFORM("Nested (CNC / Laser)", "MaxRects & Skyline non-guillotine dense packing")
}

enum class CutOrientationBias(val label: String) {
    AUTO("Auto (Lowest Waste)"),
    PREFER_RIP_FIRST("Prefer Rip Cuts First"),
    PREFER_CROSSCUT_FIRST("Prefer Crosscuts First")
}

enum class ScrapPolicy(val label: String, val description: String) {
    SCRAPS_FIRST("Scraps First", "Consume matching workshop offcuts before full stock"),
    MIN_TOTAL_WASTE("Min Total Waste", "Combine scraps & full stock for lowest overall waste")
}

enum class CutAxis(val label: String) {
    VERTICAL_RIP("Rip Cut"),
    HORIZONTAL_CROSSCUT("Crosscut"),
    LINEAR_CUT("Linear Cut")
}

enum class OptimizationGoal(val label: String, val shortLabel: String) {
    BALANCED_LOWEST_WASTE("Lowest Waste", "Lowest Waste"),
    FEWEST_CUTS("Fewest Cuts", "Simplest Cuts"),
    LARGEST_OFFCUT("Largest Offcut", "Best Remnant")
}

enum class BlueprintThemeMode(val label: String) {
    LIGHT_PAPER("Light Paper"),
    DARK_WORKSHOP("Dark Workshop"),
    HIGH_CONTRAST_BLUEPRINT("High-Contrast Blueprint")
}

enum class PaperSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4 (210 × 297 mm)", 595, 842),
    US_LETTER("US Letter (8.5 × 11 in)", 612, 792),
    A3("A3 (297 × 420 mm)", 842, 1191),
    TABLOID("Tabloid (11 × 17 in)", 792, 1224)
}

/**
 * Colorblind-safe Okabe-Ito-inspired muted pastel fills for parts on blueprint diagrams.
 * Chosen so dark ink labels and red/amber cut lines maintain >= 7:1 contrast.
 */
object PartColorPalette {
    val hexColors: List<String> = listOf(
        "#DCEBFA", // Blueprint Ice
        "#FCE7C8", // Warm Birch
        "#D5F0E3", // Workshop Mint
        "#F9DCE4", // Soft Rose
        "#E5E0FA", // Slate Lavender
        "#F5EEC2", // Pale Pine
        "#D4EFF2", // Drafting Cyan
        "#FADCC8"  // Light Cedar
    )

    fun colorForIndex(index: Int): String = hexColors[Math.floorMod(index, hexColors.size)]
}

data class Project(
    val id: Long = 0L,
    val name: String,
    val notes: String = "",
    val unitSystem: UnitSystem = UnitSystem.MM,
    val imperialPrecision: ImperialPrecision = ImperialPrecision.SIXTEENTH,
    val currencySymbol: String = "$",
    val taxPercent: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isArchived: Boolean = false,
    val isQuickCalc: Boolean = false
)

data class MaterialGroup(
    val id: Long = 0L,
    val projectId: Long,
    val name: String,
    val materialKey: String = "Birch Plywood",
    val thicknessTicks: Long = FixedLength.fromMm(18).ticks,
    val cutMode: CutMode = CutMode.SHEET_2D,
    val kerfTicks: Long = FixedLength.fromMm(3.2).ticks,
    val trimLeftTicks: Long = FixedLength.fromMm(10).ticks,
    val trimRightTicks: Long = FixedLength.fromMm(10).ticks,
    val trimTopTicks: Long = FixedLength.fromMm(10).ticks,
    val trimBottomTicks: Long = FixedLength.fromMm(10).ticks,
    val topology: CutTopology = CutTopology.GUILLOTINE,
    val cutOrientationBias: CutOrientationBias = CutOrientationBias.AUTO,
    val useOffcutInventory: Boolean = true,
    val scrapPolicy: ScrapPolicy = ScrapPolicy.SCRAPS_FIRST,
    val minUsableOffcutWidthTicks: Long = FixedLength.fromMm(300).ticks,
    val minUsableOffcutHeightTicks: Long = FixedLength.fromMm(200).ticks,
    val deductEdgeBanding: Boolean = false,
    val edgeBandingThicknessTicks: Long = FixedLength.fromMm(2.0).ticks,
    val edgeBandingLabel: String = "2.0mm ABS",
    val edgeBandingCostPerMeterCents: Long = 150L,
    val edgeBandingOveragePercent: Int = 10,
    val inputsVersion: Long = 1L
) {
    val thickness: FixedLength get() = FixedLength(thicknessTicks)
    val kerf: FixedLength get() = FixedLength(kerfTicks)
    val trimLeft: FixedLength get() = FixedLength(trimLeftTicks)
    val trimRight: FixedLength get() = FixedLength(trimRightTicks)
    val trimTop: FixedLength get() = FixedLength(trimTopTicks)
    val trimBottom: FixedLength get() = FixedLength(trimBottomTicks)
    val minUsableOffcutWidth: FixedLength get() = FixedLength(minUsableOffcutWidthTicks)
    val minUsableOffcutHeight: FixedLength get() = FixedLength(minUsableOffcutHeightTicks)
    val edgeBandingThickness: FixedLength get() = FixedLength(edgeBandingThicknessTicks)
}

data class PartItem(
    val id: Long = 0L,
    val materialGroupId: Long,
    val label: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int = 1,
    val grainLock: GrainLock = GrainLock.NONE,
    val bandTop: Boolean = false,
    val bandBottom: Boolean = false,
    val bandLeft: Boolean = false,
    val bandRight: Boolean = false,
    val colorHex: String = PartColorPalette.hexColors.first(),
    val enabled: Boolean = true,
    val angleNote: String = ""
) {
    val width: FixedLength get() = FixedLength(widthTicks)
    val height: FixedLength get() = FixedLength(heightTicks)

    fun effectiveCutWidth(group: MaterialGroup): FixedLength {
        if (!group.deductEdgeBanding || group.cutMode == CutMode.LINEAR_1D) return width
        var deduction = 0L
        if (bandLeft) deduction += group.edgeBandingThicknessTicks
        if (bandRight) deduction += group.edgeBandingThicknessTicks
        return FixedLength(widthTicks - deduction)
    }

    fun effectiveCutHeight(group: MaterialGroup): FixedLength {
        if (!group.deductEdgeBanding || group.cutMode == CutMode.LINEAR_1D) return height
        var deduction = 0L
        if (bandTop) deduction += group.edgeBandingThicknessTicks
        if (bandBottom) deduction += group.edgeBandingThicknessTicks
        return FixedLength(heightTicks - deduction)
    }

    val bandedEdgeCount: Int
        get() = (if (bandTop) 1 else 0) +
            (if (bandBottom) 1 else 0) +
            (if (bandLeft) 1 else 0) +
            (if (bandRight) 1 else 0)
}

data class StockItem(
    val id: Long = 0L,
    val materialGroupId: Long,
    val label: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int? = null, // null == unlimited
    val unitCostCents: Long = 0L,
    val grainAxis: GrainAxis = GrainAxis.NONE,
    val applyTrim: Boolean = true
) {
    val width: FixedLength get() = FixedLength(widthTicks)
    val height: FixedLength get() = FixedLength(heightTicks)
}

data class OffcutInventoryItem(
    val id: Long = 0L,
    val code: String,
    val materialKey: String,
    val thicknessTicks: Long,
    val cutMode: CutMode = CutMode.SHEET_2D,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int = 1,
    val grainAxis: GrainAxis = GrainAxis.NONE,
    val locationNote: String = "",
    val sourceProjectId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val width: FixedLength get() = FixedLength(widthTicks)
    val height: FixedLength get() = FixedLength(heightTicks)
    val thickness: FixedLength get() = FixedLength(thicknessTicks)
}

// --- Optimization Solution Models (JSON-serializable via Moshi) ---

@JsonClass(generateAdapter = true)
data class PlacedPart(
    val instanceId: String,
    val partId: Long,
    val partCode: String,
    val label: String,
    val xTicks: Long,
    val yTicks: Long,
    val widthTicks: Long,
    val heightTicks: Long,
    val finishedWidthTicks: Long,
    val finishedHeightTicks: Long,
    val rotated: Boolean,
    val grainLocked: Boolean,
    val grainAxis: String = GrainAxis.NONE.name,
    val bandTop: Boolean = false,
    val bandBottom: Boolean = false,
    val bandLeft: Boolean = false,
    val bandRight: Boolean = false,
    val colorHex: String = "#DCEBFA",
    val angleNote: String = "",
    val isCut: Boolean = false
)

@JsonClass(generateAdapter = true)
data class CutStep(
    val stepNumber: Int,
    val axis: String, // CutAxis.name
    val positionTicks: Long, // absolute coordinate on sheet
    val fenceMeasureTicks: Long, // measurement from active sub-panel reference edge
    val startTicks: Long,
    val endTicks: Long,
    val panelXTicks: Long,
    val panelYTicks: Long,
    val panelWidthTicks: Long,
    val panelHeightTicks: Long,
    val description: String,
    val fenceGroupKey: String = "",
    val isDone: Boolean = false
)

@JsonClass(generateAdapter = true)
data class Remnant(
    val id: String,
    val xTicks: Long,
    val yTicks: Long,
    val widthTicks: Long,
    val heightTicks: Long,
    val isUsable: Boolean,
    val savedToInventoryId: Long? = null
)

@JsonClass(generateAdapter = true)
data class SolutionSheet(
    val sheetIndex: Int,
    val sourceName: String,
    val isOffcut: Boolean,
    val sourceStockId: Long? = null,
    val sourceOffcutId: Long? = null,
    val offcutCode: String? = null,
    val cutMode: String, // CutMode.name
    val rawWidthTicks: Long,
    val rawHeightTicks: Long,
    val trimLeftTicks: Long,
    val trimRightTicks: Long,
    val trimTopTicks: Long,
    val trimBottomTicks: Long,
    val unitCostCents: Long,
    val grainAxis: String = GrainAxis.NONE.name,
    val placedParts: List<PlacedPart>,
    val cutSteps: List<CutStep>,
    val remnants: List<Remnant>,
    val usedAreaSqMeters: Double,
    val totalAreaSqMeters: Double,
    val usableOffcutAreaSqMeters: Double,
    val kerfLossSqMeters: Double,
    val wastePercent: Double,
    val yieldPercent: Double
)

@JsonClass(generateAdapter = true)
data class UnplacedPart(
    val partId: Long,
    val label: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val count: Int,
    val reason: String
)

@JsonClass(generateAdapter = true)
data class OptimizationCandidate(
    val goal: String, // OptimizationGoal.name
    val strategyName: String,
    val sheets: List<SolutionSheet>,
    val unplacedParts: List<UnplacedPart>,
    val totalFullSheets: Int,
    val totalOffcutsUsed: Int,
    val totalCutCount: Int,
    val totalCutDistanceTicks: Long,
    val totalStockCostCents: Long,
    val overallYieldPercent: Double,
    val overallWastePercent: Double,
    val totalUsableOffcutAreaSqMeters: Double,
    val largestUsableOffcutAreaSqMeters: Double,
    val solveTimeMs: Long
)

@JsonClass(generateAdapter = true)
data class MaterialGroupSolution(
    val materialGroupId: Long,
    val inputsVersion: Long,
    val topology: String,
    val selectedCandidateIndex: Int = 0,
    val candidates: List<OptimizationCandidate>,
    val isCommittedToInventory: Boolean = false,
    val generatedAt: Long = System.currentTimeMillis()
) {
    val activeCandidate: OptimizationCandidate?
        get() = candidates.getOrNull(selectedCandidateIndex) ?: candidates.firstOrNull()
}

data class EdgeBandingSummary(
    val label: String,
    val netLengthTicks: Long,
    val overagePercent: Int,
    val totalWithOverageTicks: Long,
    val estimatedCostCents: Long
)

data class ShoppingListLine(
    val materialGroupName: String,
    val itemLabel: String,
    val dimensionSummary: String,
    val quantity: Int,
    val unitCostCents: Long,
    val totalCostCents: Long,
    val isOffcutReused: Boolean = false
)

data class ProjectCostSummary(
    val shoppingLines: List<ShoppingListLine>,
    val edgeBandingLines: List<EdgeBandingSummary>,
    val subtotalCents: Long,
    val taxPercent: Double,
    val taxCents: Long,
    val grandTotalCents: Long,
    val totalFullUnits: Int,
    val totalOffcutsReused: Int
)

data class StandardStockPreset(
    val name: String,
    val cutMode: CutMode,
    val widthTicks: Long,
    val heightTicks: Long,
    val regionTag: String
)

object StandardStockPresets {
    val sheet2DPresets = listOf(
        StandardStockPreset("2440 × 1220 mm (Standard 8×4)", CutMode.SHEET_2D, FixedLength.fromMm(1220).ticks, FixedLength.fromMm(2440).ticks, "Metric"),
        StandardStockPreset("2500 × 1250 mm (Euro Sheet)", CutMode.SHEET_2D, FixedLength.fromMm(1250).ticks, FixedLength.fromMm(2500).ticks, "EU"),
        StandardStockPreset("1525 × 1525 mm (Baltic Birch 5×5)", CutMode.SHEET_2D, FixedLength.fromMm(1525).ticks, FixedLength.fromMm(1525).ticks, "Metric"),
        StandardStockPreset("48\" × 96\" (4' × 8' Plywood)", CutMode.SHEET_2D, FixedLength.fromInches(48.0).ticks, FixedLength.fromInches(96.0).ticks, "US"),
        StandardStockPreset("60\" × 60\" (5' × 5' Baltic Birch)", CutMode.SHEET_2D, FixedLength.fromInches(60.0).ticks, FixedLength.fromInches(60.0).ticks, "US"),
        StandardStockPreset("600 × 900 mm (Laser Acrylic)", CutMode.SHEET_2D, FixedLength.fromMm(600).ticks, FixedLength.fromMm(900).ticks, "Laser")
    )

    val linear1DPresets = listOf(
        StandardStockPreset("2400 mm Lumber / Board", CutMode.LINEAR_1D, FixedLength.fromMm(2400).ticks, FixedLength.fromMm(100).ticks, "Metric"),
        StandardStockPreset("3000 mm Extrusion / Pipe", CutMode.LINEAR_1D, FixedLength.fromMm(3000).ticks, FixedLength.fromMm(100).ticks, "Metric"),
        StandardStockPreset("2000 mm 80/20 Aluminum", CutMode.LINEAR_1D, FixedLength.fromMm(2000).ticks, FixedLength.fromMm(100).ticks, "Metric"),
        StandardStockPreset("8' Lumber (96\")", CutMode.LINEAR_1D, FixedLength.fromFeet(8.0).ticks, FixedLength.fromInches(3.5).ticks, "US"),
        StandardStockPreset("10' Lumber (120\")", CutMode.LINEAR_1D, FixedLength.fromFeet(10.0).ticks, FixedLength.fromInches(3.5).ticks, "US"),
        StandardStockPreset("12' Lumber (144\")", CutMode.LINEAR_1D, FixedLength.fromFeet(12.0).ticks, FixedLength.fromInches(3.5).ticks, "US")
    )
}
