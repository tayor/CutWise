package app.cutwise.android.core.solver

import app.cutwise.android.core.model.CutAxis
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutStep
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.PlacedPart
import app.cutwise.android.core.model.Remnant
import app.cutwise.android.core.model.SolutionSheet
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.core.model.UnplacedPart

/**
 * 1D Linear Cutting-Stock Solver.
 *
 * Exact 1D Kerf Invariant:
 * On a bar of trimmed length L, n placed pieces of lengths p_1..p_n satisfy:
 *   sum(p_i) + (n - 1) * K <= L
 * If leftover remnant exists (sum(p_i) + (n - 1) * K < L), an n-th cut separates the last piece
 * from the remnant, leaving remnant = max(0, L - sum(p_i) - n * K).
 */
internal object Linear1DSolver {

    private class OpenBar(val template: StockTemplate) {
        val pieces = mutableListOf<PartInstance>()

        fun occupiedLength(kerf: Long): Long {
            if (pieces.isEmpty()) return 0L
            return pieces.sumOf { it.cutWidth } + (pieces.size - 1L) * kerf
        }

        fun canFit(pieceLen: Long, kerf: Long): Boolean {
            val needed = if (pieces.isEmpty()) pieceLen else occupiedLength(kerf) + kerf + pieceLen
            return needed <= template.usableWidth
        }

        fun remainingBeforeNextPiece(kerf: Long): Long {
            val used = occupiedLength(kerf)
            return if (pieces.isEmpty()) template.usableWidth
            else (template.usableWidth - used - kerf).coerceAtLeast(0L)
        }

        fun remnantAfterLastCut(kerf: Long): Long {
            if (pieces.isEmpty()) return template.usableWidth
            val flushLen = occupiedLength(kerf)
            if (flushLen == template.usableWidth) return 0L
            return (template.usableWidth - flushLen - kerf).coerceAtLeast(0L)
        }
    }

    enum class LinearStrategy(val label: String) {
        BFD("1D Best-Fit Decreasing"),
        FFD("1D First-Fit Decreasing"),
        SUBSET_KNAPSACK("1D Exact Bar-Fill Knapsack")
    }

    fun solve(
        group: MaterialGroup,
        parts: List<PartInstance>,
        invalidParts: List<Pair<app.cutwise.android.core.model.PartItem, String>>,
        templates: List<StockTemplate>,
        strategy: LinearStrategy,
        scrapFirst: Boolean,
        unitSystem: UnitSystem,
        imperialPrecision: ImperialPrecision
    ): RunOutput {
        val kerf = group.kerfTicks.coerceAtLeast(0L)
        val sorted = parts.sortedWith(compareByDescending<PartInstance> { it.cutWidth }.thenBy { it.partId })
        val remainingCounts = templates.associate { it.templateKey to it.maxQuantity }.toMutableMap()
        val bars = mutableListOf<OpenBar>()
        val unplaced = mutableListOf<Pair<PartInstance, String>>()

        fun nextTemplateFor(length: Long): StockTemplate? {
            val cands = templates.filter { t ->
                val rem = remainingCounts[t.templateKey]
                (rem == null || rem > 0) && length <= t.usableWidth
            }
            if (cands.isEmpty()) return null
            val offcuts = cands.filter { it.isOffcut }
            val fulls = cands.filter { !it.isOffcut }
            if (scrapFirst && offcuts.isNotEmpty()) {
                return offcuts.minByOrNull { it.usableWidth }
            }
            if (!scrapFirst && offcuts.isNotEmpty()) {
                return offcuts.minByOrNull { it.usableWidth }
            }
            // For linear stock, prefer longer or cheaper bars to allow tighter knapsack combinations
            return fulls.minWithOrNull(compareBy<StockTemplate> { it.unitCostCents }.thenByDescending { it.usableWidth })
                ?: offcuts.minByOrNull { it.usableWidth }
        }

        if (strategy == LinearStrategy.SUBSET_KNAPSACK) {
            val pool = sorted.toMutableList()
            while (pool.isNotEmpty()) {
                val head = pool.first()
                val tpl = nextTemplateFor(head.cutWidth)
                if (tpl == null) {
                    pool.removeAt(0)
                    val reason = if (templates.any { head.cutWidth <= it.usableWidth }) {
                        "Insufficient stock quantity"
                    } else {
                        "Exceeds longest available stock length"
                    }
                    unplaced.add(head to reason)
                    continue
                }
                val rem = remainingCounts[tpl.templateKey]
                if (rem != null) remainingCounts[tpl.templateKey] = rem - 1

                val bar = OpenBar(tpl)
                // Branch-and-bound / bounded exact fill to pack this bar as tightly as possible
                val chosen = findTightestBarSubset(pool, tpl.usableWidth, kerf)
                if (chosen.isEmpty()) {
                    // Fallback: place head directly
                    bar.pieces.add(head)
                    pool.removeAt(0)
                } else {
                    chosen.forEach { idx -> bar.pieces.add(pool[idx]) }
                    chosen.sortedDescending().forEach { idx -> pool.removeAt(idx) }
                }
                bars.add(bar)
            }
        } else {
            for (part in sorted) {
                val targetBar = when (strategy) {
                    LinearStrategy.FFD -> bars.firstOrNull { it.canFit(part.cutWidth, kerf) }
                    LinearStrategy.BFD -> bars.filter { it.canFit(part.cutWidth, kerf) }
                        .minByOrNull { it.remainingBeforeNextPiece(kerf) - part.cutWidth }
                    LinearStrategy.SUBSET_KNAPSACK -> null
                }

                if (targetBar != null) {
                    targetBar.pieces.add(part)
                } else {
                    val tpl = nextTemplateFor(part.cutWidth)
                    if (tpl == null) {
                        val reason = if (templates.any { part.cutWidth <= it.usableWidth }) {
                            "Insufficient stock quantity"
                        } else {
                            "Exceeds longest available stock length"
                        }
                        unplaced.add(part to reason)
                    } else {
                        val rem = remainingCounts[tpl.templateKey]
                        if (rem != null) remainingCounts[tpl.templateKey] = rem - 1
                        val newBar = OpenBar(tpl)
                        newBar.pieces.add(part)
                        bars.add(newBar)
                    }
                }
            }
        }

        // Local Search: Try 1-1 swaps & bar-elimination consolidation to improve waste / consolidate remnant
        localSearchConsolidate(bars, kerf)

        return buildLinearOutput(
            strategyName = strategy.label,
            group = group,
            bars = bars.filter { it.pieces.isNotEmpty() },
            unplaced = unplaced,
            invalidParts = invalidParts,
            kerf = kerf,
            unitSystem = unitSystem,
            imperialPrecision = imperialPrecision
        )
    }

    /**
     * Bounded branch-and-bound subset fill for a single linear bar (deterministic, fast).
     */
    private fun findTightestBarSubset(
        pool: List<PartInstance>,
        capacity: Long,
        kerf: Long
    ): List<Int> {
        val maxSearchPool = minOf(pool.size, 32)
        var bestFill = -1L
        var bestIndices = emptyList<Int>()
        val current = mutableListOf<Int>()
        var nodesVisited = 0
        val maxNodes = 4000

        // Precompute suffix sums for upper-bound pruning
        val suffixSum = LongArray(maxSearchPool + 1)
        for (i in maxSearchPool - 1 downTo 0) {
            suffixSum[i] = suffixSum[i + 1] + pool[i].cutWidth
        }

        fun dfs(idx: Int, currentSum: Long, count: Int) {
            if (nodesVisited >= maxNodes) return
            nodesVisited++

            val occupied = if (count == 0) 0L else currentSum + (count - 1L) * kerf
            if (occupied > bestFill) {
                bestFill = occupied
                bestIndices = current.toList()
                if (bestFill == capacity) {
                    nodesVisited = maxNodes // Exact 100% fill found!
                    return
                }
            }
            if (idx >= maxSearchPool) return
            // Upper bound check
            val optimisticMax = occupied + suffixSum[idx] + (maxSearchPool - idx) * kerf
            if (optimisticMax <= bestFill) return

            var lastSkippedLen = -1L
            for (i in idx until maxSearchPool) {
                val len = pool[i].cutWidth
                if (len == lastSkippedLen) continue // Symmetry breaking for identical lengths
                val nextOccupied = if (count == 0) len else occupied + kerf + len
                if (nextOccupied <= capacity) {
                    current.add(i)
                    dfs(i + 1, currentSum + len, count + 1)
                    current.removeAt(current.size - 1)
                    if (nodesVisited >= maxNodes) return
                }
                lastSkippedLen = len
            }
        }

        dfs(0, 0L, 0)
        return bestIndices
    }

    private fun localSearchConsolidate(bars: MutableList<OpenBar>, kerf: Long) {
        if (bars.size < 2) return
        // Try moving pieces off the least-filled bar into earlier bars
        var improved = true
        var passes = 0
        while (improved && passes < 5 && bars.size >= 2) {
            improved = false
            passes++
            val lastIdx = bars.indices.minByOrNull { bars[it].occupiedLength(kerf) } ?: break
            val donor = bars[lastIdx]
            if (donor.pieces.isEmpty()) {
                bars.removeAt(lastIdx)
                improved = true
                continue
            }
            // Attempt direct transfers from donor to other bars
            val remaining = mutableListOf<PartInstance>()
            for (p in donor.pieces) {
                val target = bars.indices
                    .filter { it != lastIdx && bars[it].canFit(p.cutWidth, kerf) }
                    .minByOrNull { bars[it].remainingBeforeNextPiece(kerf) - p.cutWidth }
                if (target != null) {
                    bars[target].pieces.add(p)
                    improved = true
                } else {
                    remaining.add(p)
                }
            }
            donor.pieces.clear()
            donor.pieces.addAll(remaining)
            if (donor.pieces.isEmpty()) {
                bars.removeAt(lastIdx)
            }
        }
    }

    private fun buildLinearOutput(
        strategyName: String,
        group: MaterialGroup,
        bars: List<OpenBar>,
        unplaced: List<Pair<PartInstance, String>>,
        invalidParts: List<Pair<app.cutwise.android.core.model.PartItem, String>>,
        kerf: Long,
        unitSystem: UnitSystem,
        imperialPrecision: ImperialPrecision
    ): RunOutput {
        val sheets = mutableListOf<SolutionSheet>()
        var totalCuts = 0
        var totalCutDist = 0L

        bars.forEachIndexed { barIdx, bar ->
            val t = bar.template
            val placed = mutableListOf<PlacedPart>()
            val cuts = mutableListOf<CutStep>()
            var cursor = t.trimLeft
            val usableEnd = t.trimLeft + t.usableWidth
            var stepNo = 1

            bar.pieces.forEachIndexed { pieceIdx, piece ->
                val px = cursor
                placed.add(
                    PlacedPart(
                        instanceId = piece.instanceId,
                        partId = piece.partId,
                        partCode = piece.partCode,
                        label = piece.label,
                        xTicks = px,
                        yTicks = 0L,
                        widthTicks = piece.cutWidth,
                        heightTicks = 1L,
                        finishedWidthTicks = piece.finishedWidth,
                        finishedHeightTicks = 1L,
                        rotated = false,
                        grainLocked = false,
                        colorHex = piece.colorHex,
                        angleNote = piece.angleNote,
                        isCut = false
                    )
                )

                val cutPos = px + piece.cutWidth
                val isFlushEnd = (pieceIdx == bar.pieces.lastIndex && cutPos == usableEnd)
                if (!isFlushEnd) {
                    val lenStr = UnitFormatter.format(FixedLength(piece.cutWidth), unitSystem, imperialPrecision)
                    cuts.add(
                        CutStep(
                            stepNumber = stepNo++,
                            axis = CutAxis.LINEAR_CUT.name,
                            positionTicks = cutPos,
                            fenceMeasureTicks = piece.cutWidth,
                            startTicks = 0L,
                            endTicks = FixedLength.fromMm(100).ticks, // Nominal visual cut width
                            panelXTicks = px,
                            panelYTicks = 0L,
                            panelWidthTicks = usableEnd - px,
                            panelHeightTicks = 1L,
                            description = "Cut #${stepNo - 1} — Measure $lenStr (${piece.label})",
                            fenceGroupKey = "LINEAR:${piece.cutWidth}"
                        )
                    )
                }
                cursor = cutPos + kerf
            }

            val remnants = mutableListOf<Remnant>()
            val remLen = bar.remnantAfterLastCut(kerf)
            if (remLen > 0L) {
                val remStart = usableEnd - remLen
                remnants.add(
                    Remnant(
                        id = "rem1d_${barIdx}_1",
                        xTicks = remStart,
                        yTicks = 0L,
                        widthTicks = remLen,
                        heightTicks = 1L,
                        isUsable = remLen >= group.minUsableOffcutWidthTicks
                    )
                )
            }

            // Re-tag fence groups if repeated
            val freq = cuts.groupingBy { it.fenceGroupKey }.eachCount()
            val finalCuts = cuts.map { c -> if ((freq[c.fenceGroupKey] ?: 1) > 1) c else c.copy(fenceGroupKey = "") }

            totalCuts += finalCuts.size
            totalCutDist += finalCuts.size.toLong() * FixedLength.fromMm(100).ticks

            val totalMeters = FixedLength(t.rawWidth).toMeters()
            val usedMeters = placed.sumOf { FixedLength(it.widthTicks).toMeters() }
            val usableRemMeters = remnants.filter { it.isUsable }.sumOf { FixedLength(it.widthTicks).toMeters() }
            val kerfLossMeters = FixedLength(finalCuts.size.toLong() * kerf).toMeters()
            val yieldPct = if (totalMeters > 0.0) (usedMeters / totalMeters * 100.0).coerceIn(0.0, 100.0) else 0.0

            sheets.add(
                SolutionSheet(
                    sheetIndex = barIdx,
                    sourceName = t.sourceName,
                    isOffcut = t.isOffcut,
                    sourceStockId = t.sourceStockId,
                    sourceOffcutId = t.sourceOffcutId,
                    offcutCode = t.offcutCode,
                    cutMode = CutMode.LINEAR_1D.name,
                    rawWidthTicks = t.rawWidth,
                    rawHeightTicks = FixedLength.fromMm(100).ticks,
                    trimLeftTicks = t.trimLeft,
                    trimRightTicks = t.trimRight,
                    trimTopTicks = 0L,
                    trimBottomTicks = 0L,
                    unitCostCents = t.unitCostCents,
                    placedParts = placed,
                    cutSteps = finalCuts,
                    remnants = remnants,
                    usedAreaSqMeters = usedMeters, // Linear meters for 1D mode
                    totalAreaSqMeters = totalMeters,
                    usableOffcutAreaSqMeters = usableRemMeters,
                    kerfLossSqMeters = kerfLossMeters,
                    wastePercent = (100.0 - yieldPct).coerceIn(0.0, 100.0),
                    yieldPercent = yieldPct
                )
            )
        }

        val groupedUnplaced = mutableListOf<UnplacedPart>()
        invalidParts.forEach { (part, reason) ->
            groupedUnplaced.add(
                UnplacedPart(part.id, part.label.ifBlank { "Piece" }, part.widthTicks, 1L, part.quantity, reason)
            )
        }
        unplaced.groupBy { Triple(it.first.partId, it.first.label, it.second) }.forEach { (_, items) ->
            val s = items.first().first
            groupedUnplaced.add(
                UnplacedPart(s.partId, s.label, s.finishedWidth, 1L, items.size, items.first().second)
            )
        }

        return RunOutput(
            strategyName = strategyName,
            sheets = sheets,
            unplacedParts = groupedUnplaced,
            totalCutCount = totalCuts,
            totalCutDistanceTicks = totalCutDist
        )
    }
}
