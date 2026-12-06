package app.cutwise.android.core.solver

import app.cutwise.android.core.model.CutOrientationBias
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.StockItem

data class SolverProgress(
    val completedSteps: Int,
    val totalSteps: Int,
    val bestSheets: Int,
    val bestWastePercent: Double,
    val statusMessage: String
)

internal data class PartInstance(
    val instanceId: String,
    val partId: Long,
    val partCode: String,
    val label: String,
    val cutWidth: Long,
    val cutHeight: Long,
    val finishedWidth: Long,
    val finishedHeight: Long,
    val grainLock: GrainLock,
    val bandTop: Boolean,
    val bandBottom: Boolean,
    val bandLeft: Boolean,
    val bandRight: Boolean,
    val colorHex: String,
    val angleNote: String
) {
    val area: Double get() = cutWidth.toDouble() * cutHeight.toDouble()
    val maxSide: Long get() = maxOf(cutWidth, cutHeight)
    val minSide: Long get() = minOf(cutWidth, cutHeight)
    val perimeter: Long get() = 2L * (cutWidth + cutHeight)
}

internal data class StockTemplate(
    val templateKey: String,
    val sourceName: String,
    val isOffcut: Boolean,
    val sourceStockId: Long?,
    val sourceOffcutId: Long?,
    val offcutCode: String?,
    val rawWidth: Long,
    val rawHeight: Long,
    val trimLeft: Long,
    val trimRight: Long,
    val trimTop: Long,
    val trimBottom: Long,
    val maxQuantity: Int?, // null = unlimited
    val unitCostCents: Long,
    val grainAxis: GrainAxis
) {
    val usableWidth: Long get() = (rawWidth - trimLeft - trimRight).coerceAtLeast(0L)
    val usableHeight: Long get() = (rawHeight - trimTop - trimBottom).coerceAtLeast(0L)
    val usableArea: Double get() = usableWidth.toDouble() * usableHeight.toDouble()
}

internal object SolverHelpers {

    fun expandParts(group: MaterialGroup, parts: List<PartItem>): Pair<List<PartInstance>, List<Pair<PartItem, String>>> {
        val valid = mutableListOf<PartInstance>()
        val invalid = mutableListOf<Pair<PartItem, String>>()

        parts.filter { it.enabled && it.quantity > 0 }.forEachIndexed { idx, part ->
            val cutW = part.effectiveCutWidth(group).ticks
            val cutH = part.effectiveCutHeight(group).ticks
            val code = "P${idx + 1}"

            if (cutW <= 0L || (group.cutMode.name == "SHEET_2D" && cutH <= 0L)) {
                invalid.add(part to "Edge-banding deduction leaves non-positive cut dimension")
            } else {
                for (q in 1..part.quantity) {
                    valid.add(
                        PartInstance(
                            instanceId = "${part.id}_${idx}_$q",
                            partId = part.id,
                            partCode = code,
                            label = part.label.ifBlank { code },
                            cutWidth = cutW,
                            cutHeight = if (group.cutMode.name == "LINEAR_1D") 1L else cutH,
                            finishedWidth = part.widthTicks,
                            finishedHeight = if (group.cutMode.name == "LINEAR_1D") 1L else part.heightTicks,
                            grainLock = part.grainLock,
                            bandTop = part.bandTop,
                            bandBottom = part.bandBottom,
                            bandLeft = part.bandLeft,
                            bandRight = part.bandRight,
                            colorHex = part.colorHex,
                            angleNote = part.angleNote
                        )
                    )
                }
            }
        }
        return valid to invalid
    }

    fun buildStockTemplates(
        group: MaterialGroup,
        stocks: List<StockItem>,
        matchingOffcuts: List<OffcutInventoryItem>
    ): List<StockTemplate> {
        val list = mutableListOf<StockTemplate>()
        if (group.useOffcutInventory) {
            matchingOffcuts
                .filter { it.quantity > 0 && it.cutMode == group.cutMode }
                .forEach { offcut ->
                    list.add(
                        StockTemplate(
                            templateKey = "offcut_${offcut.id}",
                            sourceName = "${offcut.code} (${offcut.materialKey})",
                            isOffcut = true,
                            sourceStockId = null,
                            sourceOffcutId = offcut.id,
                            offcutCode = offcut.code,
                            rawWidth = offcut.widthTicks,
                            rawHeight = if (group.cutMode.name == "LINEAR_1D") 1L else offcut.heightTicks,
                            trimLeft = 0L,
                            trimRight = 0L,
                            trimTop = 0L,
                            trimBottom = 0L,
                            maxQuantity = offcut.quantity,
                            unitCostCents = 0L,
                            grainAxis = offcut.grainAxis
                        )
                    )
                }
        }
        stocks.filter { it.quantity == null || it.quantity > 0 }.forEach { stock ->
            val tL = if (stock.applyTrim) group.trimLeftTicks else 0L
            val tR = if (stock.applyTrim) group.trimRightTicks else 0L
            val tT = if (stock.applyTrim && group.cutMode.name == "SHEET_2D") group.trimTopTicks else 0L
            val tB = if (stock.applyTrim && group.cutMode.name == "SHEET_2D") group.trimBottomTicks else 0L
            list.add(
                StockTemplate(
                    templateKey = "stock_${stock.id}",
                    sourceName = stock.label.ifBlank { "Stock Sheet" },
                    isOffcut = false,
                    sourceStockId = stock.id,
                    sourceOffcutId = null,
                    offcutCode = null,
                    rawWidth = stock.widthTicks,
                    rawHeight = if (group.cutMode.name == "LINEAR_1D") 1L else stock.heightTicks,
                    trimLeft = tL,
                    trimRight = tR,
                    trimTop = tT,
                    trimBottom = tB,
                    maxQuantity = stock.quantity,
                    unitCostCents = stock.unitCostCents,
                    grainAxis = stock.grainAxis
                )
            )
        }
        return list
    }

    /**
     * Returns allowed orientations for placing [part] onto a sheet with [stockGrain].
     * Each entry is (placedWidth, placedHeight, rotated).
     */
    fun allowedOrientations(part: PartInstance, stockGrain: GrainAxis): List<Triple<Long, Long, Boolean>> {
        val unrotated = Triple(part.cutWidth, part.cutHeight, false)
        val rotated = Triple(part.cutHeight, part.cutWidth, true)

        return when (part.grainLock) {
            GrainLock.NONE -> {
                if (part.cutWidth == part.cutHeight) listOf(unrotated)
                else listOf(unrotated, rotated)
            }
            GrainLock.ALONG_HEIGHT -> {
                if (stockGrain == GrainAxis.ALONG_WIDTH) listOf(rotated) else listOf(unrotated)
            }
            GrainLock.ALONG_WIDTH -> {
                if (stockGrain == GrainAxis.ALONG_HEIGHT) listOf(rotated) else listOf(unrotated)
            }
        }
    }

    fun canFitInAnyStock2D(part: PartInstance, templates: List<StockTemplate>): Boolean {
        return templates.any { t ->
            allowedOrientations(part, t.grainAxis).any { (w, h, _) ->
                w <= t.usableWidth && h <= t.usableHeight
            }
        }
    }

    fun isRemnantUsable2D(w: Long, h: Long, group: MaterialGroup): Boolean {
        val minW = group.minUsableOffcutWidthTicks
        val minH = group.minUsableOffcutHeightTicks
        return (w >= minW && h >= minH) || (w >= minH && h >= minW)
    }

    fun areaSqMeters(wTicks: Long, hTicks: Long): Double {
        return FixedLength(wTicks).areaSqMeters(FixedLength(hTicks))
    }

    fun rotateBanding(
        top: Boolean,
        bottom: Boolean,
        left: Boolean,
        right: Boolean,
        rotated: Boolean
    ): QuadBool {
        if (!rotated) return QuadBool(top, bottom, left, right)
        // 90 deg clockwise rotation: Top->Right, Right->Bottom, Bottom->Left, Left->Top
        return QuadBool(top = left, bottom = right, left = bottom, right = top)
    }
}

internal data class QuadBool(
    val top: Boolean,
    val bottom: Boolean,
    val left: Boolean,
    val right: Boolean
)

internal enum class SortStrategy(val label: String) {
    AREA_DESC("Area Desc"),
    MAX_SIDE_DESC("Longest Side"),
    PERIMETER_DESC("Perimeter"),
    MIN_SIDE_DESC("Shortest Side"),
    WIDTH_DESC("Width Strips"),
    HEIGHT_DESC("Height Strips"),
    ASPECT_GROUPED("Aspect Ratio")
}

internal fun sortParts(parts: List<PartInstance>, strategy: SortStrategy): List<PartInstance> {
    return when (strategy) {
        SortStrategy.AREA_DESC -> parts.sortedWith(
            compareByDescending<PartInstance> { it.area }
                .thenByDescending { it.maxSide }
                .thenBy { it.partId }
        )
        SortStrategy.MAX_SIDE_DESC -> parts.sortedWith(
            compareByDescending<PartInstance> { it.maxSide }
                .thenByDescending { it.minSide }
                .thenBy { it.partId }
        )
        SortStrategy.PERIMETER_DESC -> parts.sortedWith(
            compareByDescending<PartInstance> { it.perimeter }
                .thenByDescending { it.area }
                .thenBy { it.partId }
        )
        SortStrategy.MIN_SIDE_DESC -> parts.sortedWith(
            compareByDescending<PartInstance> { it.minSide }
                .thenByDescending { it.maxSide }
                .thenBy { it.partId }
        )
        SortStrategy.WIDTH_DESC -> parts.sortedWith(
            compareByDescending<PartInstance> { it.cutWidth }
                .thenByDescending { it.cutHeight }
                .thenBy { it.partId }
        )
        SortStrategy.HEIGHT_DESC -> parts.sortedWith(
            compareByDescending<PartInstance> { it.cutHeight }
                .thenByDescending { it.cutWidth }
                .thenBy { it.partId }
        )
        SortStrategy.ASPECT_GROUPED -> parts.sortedWith(
            compareByDescending<PartInstance> {
                val ratio = it.maxSide.toDouble() / it.minSide.coerceAtLeast(1L).toDouble()
                if (ratio >= 2.5) 1 else 0
            }.thenByDescending { it.area }.thenBy { it.partId }
        )
    }
}
