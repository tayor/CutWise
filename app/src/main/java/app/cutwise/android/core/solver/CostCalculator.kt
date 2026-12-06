package app.cutwise.android.core.solver

import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.EdgeBandingSummary
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.MaterialGroupSolution
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.ProjectCostSummary
import app.cutwise.android.core.model.ShoppingListLine
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitFormatter
import kotlin.math.roundToLong

object CostCalculator {

    fun calculateEdgeBanding(group: MaterialGroup, parts: List<PartItem>): EdgeBandingSummary? {
        if (group.cutMode != CutMode.SHEET_2D) return null
        var totalTicks = 0L
        parts.filter { it.enabled && it.quantity > 0 }.forEach { part ->
            var perPart = 0L
            if (part.bandTop) perPart += part.widthTicks
            if (part.bandBottom) perPart += part.widthTicks
            if (part.bandLeft) perPart += part.heightTicks
            if (part.bandRight) perPart += part.heightTicks
            totalTicks += perPart * part.quantity
        }
        if (totalTicks <= 0L) return null

        val withOverage = (totalTicks.toDouble() * (1.0 + group.edgeBandingOveragePercent / 100.0)).roundToLong()
        val meters = FixedLength(withOverage).toMeters()
        val costCents = (meters * group.edgeBandingCostPerMeterCents).roundToLong()

        return EdgeBandingSummary(
            label = group.edgeBandingLabel.ifBlank { "Edge Banding" },
            netLengthTicks = totalTicks,
            overagePercent = group.edgeBandingOveragePercent,
            totalWithOverageTicks = withOverage,
            estimatedCostCents = costCents
        )
    }

    fun calculateProjectSummary(
        project: Project,
        groups: List<MaterialGroup>,
        partsByGroup: Map<Long, List<PartItem>>,
        solutionsByGroup: Map<Long, MaterialGroupSolution>
    ): ProjectCostSummary {
        val shoppingLines = mutableListOf<ShoppingListLine>()
        val edgeBandingLines = mutableListOf<EdgeBandingSummary>()
        var totalFull = 0
        var totalOffcuts = 0

        for (group in groups) {
            val sol = solutionsByGroup[group.id]?.activeCandidate
            if (sol != null) {
                // Group identical full sheets vs offcuts
                val groupedSheets = sol.sheets.groupBy { Triple(it.sourceName, it.isOffcut, it.rawWidthTicks to it.rawHeightTicks) }
                for ((key, sheetList) in groupedSheets) {
                    val (sourceName, isOffcut, dims) = key
                    val sample = sheetList.first()
                    val dimStr = if (group.cutMode == CutMode.SHEET_2D) {
                        UnitFormatter.formatDimensions2D(
                            FixedLength(dims.first),
                            FixedLength(dims.second),
                            project.unitSystem,
                            project.imperialPrecision
                        )
                    } else {
                        UnitFormatter.format(
                            FixedLength(dims.first),
                            project.unitSystem,
                            project.imperialPrecision
                        )
                    }
                    val qty = sheetList.size
                    if (isOffcut) totalOffcuts += qty else totalFull += qty

                    shoppingLines.add(
                        ShoppingListLine(
                            materialGroupName = group.name,
                            itemLabel = sourceName,
                            dimensionSummary = dimStr,
                            quantity = qty,
                            unitCostCents = sample.unitCostCents,
                            totalCostCents = sample.unitCostCents * qty,
                            isOffcutReused = isOffcut
                        )
                    )
                }
            }

            val groupParts = partsByGroup[group.id].orEmpty()
            calculateEdgeBanding(group, groupParts)?.let { eb ->
                edgeBandingLines.add(eb)
            }
        }

        val stockSubtotal = shoppingLines.sumOf { it.totalCostCents }
        val ebSubtotal = edgeBandingLines.sumOf { it.estimatedCostCents }
        val subtotal = stockSubtotal + ebSubtotal
        val taxCents = (subtotal.toDouble() * (project.taxPercent / 100.0)).roundToLong()

        return ProjectCostSummary(
            shoppingLines = shoppingLines.sortedBy { it.isOffcutReused },
            edgeBandingLines = edgeBandingLines,
            subtotalCents = subtotal,
            taxPercent = project.taxPercent,
            taxCents = taxCents,
            grandTotalCents = subtotal + taxCents,
            totalFullUnits = totalFull,
            totalOffcutsReused = totalOffcuts
        )
    }

    /**
     * Quick pre-solve validation warning for an individual part against available stock + offcuts.
     */
    fun getOversizedWarning(
        part: PartItem,
        group: MaterialGroup,
        stocks: List<StockItem>,
        matchingOffcuts: List<app.cutwise.android.core.model.OffcutInventoryItem>,
        unitSystem: app.cutwise.android.core.model.UnitSystem,
        precision: ImperialPrecision
    ): String? {
        if (!part.enabled) return null
        val cutW = part.effectiveCutWidth(group)
        val cutH = part.effectiveCutHeight(group)
        if (!cutW.isPositive || (group.cutMode == CutMode.SHEET_2D && !cutH.isPositive)) {
            return "Edge-banding deduction exceeds part size"
        }

        val templates = SolverHelpers.buildStockTemplates(group, stocks, matchingOffcuts)
        if (templates.isEmpty()) return "Add stock sheet or bar first"

        if (group.cutMode == CutMode.LINEAR_1D) {
            val maxLen = templates.maxOfOrNull { it.usableWidth } ?: 0L
            if (cutW.ticks > maxLen) {
                val excess = UnitFormatter.format(FixedLength(cutW.ticks - maxLen), unitSystem, precision)
                return "Exceeds longest stock by $excess"
            }
            return null
        }

        val instance = PartInstance(
            instanceId = "chk",
            partId = part.id,
            partCode = "P",
            label = part.label,
            cutWidth = cutW.ticks,
            cutHeight = cutH.ticks,
            finishedWidth = part.widthTicks,
            finishedHeight = part.heightTicks,
            grainLock = part.grainLock,
            bandTop = false, bandBottom = false, bandLeft = false, bandRight = false,
            colorHex = part.colorHex, angleNote = ""
        )
        if (!SolverHelpers.canFitInAnyStock2D(instance, templates)) {
            return if (part.grainLock != app.cutwise.android.core.model.GrainLock.NONE) {
                "Exceeds stock bounds (unlock grain or use larger stock)"
            } else {
                "Exceeds max trimmed stock dimensions"
            }
        }
        return null
    }
}
