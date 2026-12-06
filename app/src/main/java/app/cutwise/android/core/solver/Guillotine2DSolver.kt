package app.cutwise.android.core.solver

import app.cutwise.android.core.model.CutAxis
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutOrientationBias
import app.cutwise.android.core.model.CutStep
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.PlacedPart
import app.cutwise.android.core.model.Remnant
import app.cutwise.android.core.model.ScrapPolicy
import app.cutwise.android.core.model.SolutionSheet
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.core.model.UnplacedPart
import kotlin.math.min

internal enum class RectSelectRule(val label: String) {
    BAF("BAF"),
    BSSF("BSSF"),
    BLSF("BLSF"),
    WMF("WMF")
}

internal enum class SplitAxisRule(val label: String) {
    SAS("SAS"),
    LAS("LAS"),
    SLAS("SLAS"),
    LLAS("LLAS"),
    MINAS("MINAS"),
    MAXAS("MAXAS"),
    FORCE_RIP_FIRST("Rip-First"),
    FORCE_CROSSCUT_FIRST("Crosscut-First")
}

internal data class GuillotineStrategy(
    val sort: SortStrategy,
    val rectRule: RectSelectRule,
    val splitRule: SplitAxisRule,
    val singleSheetFill: Boolean,
    val scrapFirst: Boolean
) {
    val name: String get() = "Guillotine(${sort.label}, ${rectRule.label}, ${splitRule.label})"
}

internal data class RunOutput(
    val strategyName: String,
    val sheets: List<SolutionSheet>,
    val unplacedParts: List<UnplacedPart>,
    val totalCutCount: Int,
    val totalCutDistanceTicks: Long
)

/**
 * Exact 2D Guillotine Bin-Packing engine backed by a Binary Space Partition (BSP) Cut Tree.
 * Guarantees 100% edge-to-edge straight cuts, exact boundary-aware kerf, grain locks, and trim bounds.
 */
internal object Guillotine2DSolver {

    private sealed class BspNode(
        val x: Long,
        val y: Long,
        val w: Long,
        val h: Long
    ) {
        abstract fun containsAnyPart(): Boolean

        class Free(x: Long, y: Long, w: Long, h: Long) : BspNode(x, y, w, h) {
            override fun containsAnyPart(): Boolean = false
        }

        class PartLeaf(
            x: Long,
            y: Long,
            w: Long,
            h: Long,
            val placed: PlacedPart
        ) : BspNode(x, y, w, h) {
            override fun containsAnyPart(): Boolean = true
        }

        class Split(
            x: Long,
            y: Long,
            w: Long,
            h: Long,
            val axis: CutAxis,
            val cutOffset: Long, // distance from x (VERTICAL_RIP) or y (HORIZONTAL_CROSSCUT)
            var first: BspNode,
            var second: BspNode? // null if residual <= 0 after kerf
        ) : BspNode(x, y, w, h) {
            override fun containsAnyPart(): Boolean =
                first.containsAnyPart() || (second?.containsAnyPart() == true)
        }
    }

    private class OpenGuillotineSheet(
        val template: StockTemplate,
        var root: BspNode
    ) {
        val freeLeaves = mutableListOf<FreeLeafRef>()

        init {
            if (root is BspNode.Free && root.w > 0L && root.h > 0L) {
                freeLeaves.add(FreeLeafRef(root as BspNode.Free) { newNode -> root = newNode })
            }
        }
    }

    private class FreeLeafRef(
        val node: BspNode.Free,
        val replaceInParent: (BspNode) -> Unit
    )

    fun solveSingleStrategy(
        group: MaterialGroup,
        parts: List<PartInstance>,
        invalidParts: List<Pair<app.cutwise.android.core.model.PartItem, String>>,
        templates: List<StockTemplate>,
        strategy: GuillotineStrategy,
        unitSystem: UnitSystem,
        imperialPrecision: ImperialPrecision
    ): RunOutput {
        val kerf = group.kerfTicks.coerceAtLeast(0L)
        val orderedParts = sortParts(parts, strategy.sort)
        val remainingCounts = templates.associate { it.templateKey to it.maxQuantity }.toMutableMap()
        val openSheets = mutableListOf<OpenGuillotineSheet>()
        val unplaced = mutableListOf<Pair<PartInstance, String>>()

        // Determine candidate stock opening order
        fun nextAvailableTemplate(part: PartInstance): StockTemplate? {
            val candidates = templates.filter { t ->
                val rem = remainingCounts[t.templateKey]
                val hasQty = rem == null || rem > 0
                hasQty && SolverHelpers.allowedOrientations(part, t.grainAxis).any { (w, h, _) ->
                    w <= t.usableWidth && h <= t.usableHeight
                }
            }
            if (candidates.isEmpty()) return null

            val offcuts = candidates.filter { it.isOffcut }
            val fulls = candidates.filter { !it.isOffcut }

            if (strategy.scrapFirst && offcuts.isNotEmpty()) {
                // Consume smallest fitting offcut first to save bigger scraps
                return offcuts.minByOrNull { it.usableArea }
            }
            // In MIN_TOTAL_WASTE, prefer offcuts that fit tightly, else cheapest/smallest full sheet
            if (!strategy.scrapFirst && offcuts.isNotEmpty()) {
                val tightOffcut = offcuts.minByOrNull { it.usableArea }
                if (tightOffcut != null) return tightOffcut
            }
            return fulls.minWithOrNull(
                compareBy<StockTemplate> { it.unitCostCents }
                    .thenBy { it.usableArea }
            ) ?: offcuts.minByOrNull { it.usableArea }
        }

        fun openNewSheet(template: StockTemplate): OpenGuillotineSheet {
            val rem = remainingCounts[template.templateKey]
            if (rem != null) {
                remainingCounts[template.templateKey] = rem - 1
            }
            val rootFree = BspNode.Free(
                x = template.trimLeft,
                y = template.trimTop,
                w = template.usableWidth,
                h = template.usableHeight
            )
            val sheet = OpenGuillotineSheet(template, rootFree)
            openSheets.add(sheet)
            return sheet
        }

        if (strategy.singleSheetFill) {
            // Single-Sheet-Fill: keep filling the current open sheet as densely as possible before opening a new one
            val queue = orderedParts.toMutableList()
            while (queue.isNotEmpty()) {
                // Try placing any remaining part into existing open sheets first
                var placedAny = false
                val iterator = queue.iterator()
                while (iterator.hasNext()) {
                    val part = iterator.next()
                    val best = findBestPlacement(part, openSheets, strategy.rectRule, kerf)
                    if (best != null) {
                        applyPlacement(best, part, strategy.splitRule, group.cutOrientationBias, kerf)
                        iterator.remove()
                        placedAny = true
                    }
                }
                if (!placedAny && queue.isNotEmpty()) {
                    val head = queue.first()
                    val template = nextAvailableTemplate(head)
                    if (template == null) {
                        queue.removeAt(0)
                        val reason = if (SolverHelpers.canFitInAnyStock2D(head, templates)) {
                            "Insufficient stock quantity"
                        } else {
                            "Exceeds available stock dimensions (check trim or grain lock)"
                        }
                        unplaced.add(head to reason)
                    } else {
                        openNewSheet(template)
                    }
                }
            }
        } else {
            // Global Multi-Bin Lookahead: place each part into the best-fitting open sheet before opening a new one
            for (part in orderedParts) {
                val bestOpen = findBestPlacement(part, openSheets, strategy.rectRule, kerf)
                if (bestOpen != null) {
                    applyPlacement(bestOpen, part, strategy.splitRule, group.cutOrientationBias, kerf)
                } else {
                    val template = nextAvailableTemplate(part)
                    if (template == null) {
                        val reason = if (SolverHelpers.canFitInAnyStock2D(part, templates)) {
                            "Insufficient stock quantity"
                        } else {
                            "Exceeds available stock dimensions (check trim or grain lock)"
                        }
                        unplaced.add(part to reason)
                    } else {
                        val newSheet = openNewSheet(template)
                        val placement = findBestPlacement(part, listOf(newSheet), strategy.rectRule, kerf)
                        if (placement != null) {
                            applyPlacement(placement, part, strategy.splitRule, group.cutOrientationBias, kerf)
                        } else {
                            unplaced.add(part to "Does not fit stock")
                        }
                    }
                }
            }
        }

        // Convert non-empty open sheets into immutable SolutionSheets with pruned cut trees
        val solutionSheets = mutableListOf<SolutionSheet>()
        var totalCuts = 0
        var totalCutDist = 0L

        openSheets
            .filter { it.root.containsAnyPart() }
            .forEachIndexed { sheetIdx, sheet ->
                val placedParts = mutableListOf<PlacedPart>()
                val cutSteps = mutableListOf<CutStep>()
                val remnants = mutableListOf<Remnant>()
                val stepCounter = intArrayOf(1)
                val remnantCounter = intArrayOf(1)

                emitTree(
                    node = sheet.root,
                    kerf = kerf,
                    group = group,
                    sheetIndex = sheetIdx,
                    unitSystem = unitSystem,
                    imperialPrecision = imperialPrecision,
                    placedOut = placedParts,
                    cutsOut = cutSteps,
                    remnantsOut = remnants,
                    stepCounter = stepCounter,
                    remnantCounter = remnantCounter
                )

                val consolidatedSteps = assignFenceGroups(cutSteps)
                totalCuts += consolidatedSteps.size
                totalCutDist += consolidatedSteps.sumOf { (it.endTicks - it.startTicks).coerceAtLeast(0L) }

                val t = sheet.template
                val totalAreaSqM = SolverHelpers.areaSqMeters(t.rawWidth, t.rawHeight)
                val usedAreaSqM = placedParts.sumOf { SolverHelpers.areaSqMeters(it.widthTicks, it.heightTicks) }
                val usableRemnantSqM = remnants.filter { it.isUsable }
                    .sumOf { SolverHelpers.areaSqMeters(it.widthTicks, it.heightTicks) }
                val kerfLossSqM = consolidatedSteps.sumOf { step ->
                    val len = (step.endTicks - step.startTicks).coerceAtLeast(0L)
                    SolverHelpers.areaSqMeters(len, kerf)
                }
                val yieldPct = if (totalAreaSqM > 0.0) (usedAreaSqM / totalAreaSqM * 100.0).coerceIn(0.0, 100.0) else 0.0
                val wastePct = (100.0 - yieldPct).coerceIn(0.0, 100.0)

                solutionSheets.add(
                    SolutionSheet(
                        sheetIndex = sheetIdx,
                        sourceName = t.sourceName,
                        isOffcut = t.isOffcut,
                        sourceStockId = t.sourceStockId,
                        sourceOffcutId = t.sourceOffcutId,
                        offcutCode = t.offcutCode,
                        cutMode = CutMode.SHEET_2D.name,
                        rawWidthTicks = t.rawWidth,
                        rawHeightTicks = t.rawHeight,
                        trimLeftTicks = t.trimLeft,
                        trimRightTicks = t.trimRight,
                        trimTopTicks = t.trimTop,
                        trimBottomTicks = t.trimBottom,
                        unitCostCents = t.unitCostCents,
                        grainAxis = t.grainAxis.name,
                        placedParts = placedParts,
                        cutSteps = consolidatedSteps,
                        remnants = remnants,
                        usedAreaSqMeters = usedAreaSqM,
                        totalAreaSqMeters = totalAreaSqM,
                        usableOffcutAreaSqMeters = usableRemnantSqM,
                        kerfLossSqMeters = kerfLossSqM,
                        wastePercent = wastePct,
                        yieldPercent = yieldPct
                    )
                )
            }

        // Aggregate unplaced parts cleanly
        val groupedUnplaced = mutableListOf<UnplacedPart>()
        invalidParts.forEach { (part, reason) ->
            groupedUnplaced.add(
                UnplacedPart(
                    partId = part.id,
                    label = part.label.ifBlank { "Part" },
                    widthTicks = part.widthTicks,
                    heightTicks = part.heightTicks,
                    count = part.quantity,
                    reason = reason
                )
            )
        }
        unplaced.groupBy { Triple(it.first.partId, it.first.label, it.second) }
            .forEach { (_, items) ->
                val sample = items.first().first
                groupedUnplaced.add(
                    UnplacedPart(
                        partId = sample.partId,
                        label = sample.label,
                        widthTicks = sample.finishedWidth,
                        heightTicks = sample.finishedHeight,
                        count = items.size,
                        reason = items.first().second
                    )
                )
            }

        return RunOutput(
            strategyName = strategy.name,
            sheets = solutionSheets,
            unplacedParts = groupedUnplaced,
            totalCutCount = totalCuts,
            totalCutDistanceTicks = totalCutDist
        )
    }

    private data class CandidatePlacement(
        val sheet: OpenGuillotineSheet,
        val leafRef: FreeLeafRef,
        val width: Long,
        val height: Long,
        val rotated: Boolean,
        val primaryScore: Double,
        val secondaryScore: Double
    )

    private fun findBestPlacement(
        part: PartInstance,
        sheets: List<OpenGuillotineSheet>,
        rule: RectSelectRule,
        kerf: Long
    ): CandidatePlacement? {
        var best: CandidatePlacement? = null

        for (sheet in sheets) {
            val orientations = SolverHelpers.allowedOrientations(part, sheet.template.grainAxis)
            for (leafRef in sheet.freeLeaves) {
                val rect = leafRef.node
                for ((pw, ph, rotated) in orientations) {
                    // Exact boundary-aware placement check: flush fit needs NO kerf!
                    if (pw <= rect.w && ph <= rect.h) {
                        val remW = rect.w - pw
                        val remH = rect.h - ph
                        val shortSide = min(remW, remH).toDouble()
                        val longSide = maxOf(remW, remH).toDouble()
                        val areaDiff = (rect.w.toDouble() * rect.h.toDouble()) - (pw.toDouble() * ph.toDouble())

                        // Slight bonus for exact flush matches (eliminates a saw cut!)
                        val flushBonus = when {
                            remW == 0L && remH == 0L -> -2.0
                            remW == 0L || remH == 0L -> -1.0
                            else -> 0.0
                        }

                        val (pScore, sScore) = when (rule) {
                            RectSelectRule.BAF -> areaDiff to shortSide
                            RectSelectRule.BSSF -> shortSide to longSide
                            RectSelectRule.BLSF -> longSide to shortSide
                            RectSelectRule.WMF -> {
                                // Prefer exact flush fits first, else largest area to consolidate scrap
                                if (flushBonus < 0.0) (flushBonus * 1e18 + areaDiff) to shortSide
                                else (-areaDiff) to shortSide
                            }
                        }

                        val adjustedPrimary = if (rule != RectSelectRule.WMF && flushBonus < 0.0) {
                            pScore * 0.92
                        } else {
                            pScore
                        }

                        if (best == null ||
                            adjustedPrimary < best.primaryScore ||
                            (adjustedPrimary == best.primaryScore && sScore < best.secondaryScore)
                        ) {
                            best = CandidatePlacement(
                                sheet = sheet,
                                leafRef = leafRef,
                                width = pw,
                                height = ph,
                                rotated = rotated,
                                primaryScore = adjustedPrimary,
                                secondaryScore = sScore
                            )
                        }
                    }
                }
            }
        }
        return best
    }

    private fun applyPlacement(
        placement: CandidatePlacement,
        part: PartInstance,
        splitRule: SplitAxisRule,
        bias: CutOrientationBias,
        kerf: Long
    ) {
        val sheet = placement.sheet
        val rect = placement.leafRef.node
        sheet.freeLeaves.remove(placement.leafRef)

        val pw = placement.width
        val ph = placement.height
        val banding = SolverHelpers.rotateBanding(
            top = part.bandTop,
            bottom = part.bandBottom,
            left = part.bandLeft,
            right = part.bandRight,
            rotated = placement.rotated
        )
        val placedGrainAxis = when (part.grainLock) {
            GrainLock.NONE -> GrainAxis.NONE.name
            GrainLock.ALONG_HEIGHT -> if (placement.rotated) GrainAxis.ALONG_WIDTH.name else GrainAxis.ALONG_HEIGHT.name
            GrainLock.ALONG_WIDTH -> if (placement.rotated) GrainAxis.ALONG_HEIGHT.name else GrainAxis.ALONG_WIDTH.name
        }

        val placedPart = PlacedPart(
            instanceId = part.instanceId,
            partId = part.partId,
            partCode = part.partCode,
            label = part.label,
            xTicks = rect.x,
            yTicks = rect.y,
            widthTicks = pw,
            heightTicks = ph,
            finishedWidthTicks = if (placement.rotated) part.finishedHeight else part.finishedWidth,
            finishedHeightTicks = if (placement.rotated) part.finishedWidth else part.finishedHeight,
            rotated = placement.rotated,
            grainLocked = part.grainLock != GrainLock.NONE,
            grainAxis = placedGrainAxis,
            bandTop = banding.top,
            bandBottom = banding.bottom,
            bandLeft = banding.left,
            bandRight = banding.right,
            colorHex = part.colorHex,
            angleNote = part.angleNote,
            isCut = false
        )

        val partLeaf = BspNode.PartLeaf(rect.x, rect.y, pw, ph, placedPart)

        val needsRightCut = pw < rect.w
        val needsBottomCut = ph < rect.h

        if (!needsRightCut && !needsBottomCut) {
            // Exact flush fit: 0 cuts!
            placement.leafRef.replaceInParent(partLeaf)
            return
        }

        val rw = if (needsRightCut) (rect.w - pw - kerf).coerceAtLeast(0L) else 0L
        val rh = if (needsBottomCut) (rect.h - ph - kerf).coerceAtLeast(0L) else 0L

        if (!needsRightCut && needsBottomCut) {
            // Single horizontal crosscut
            val bottomFree = if (rh > 0L) BspNode.Free(rect.x, rect.y + ph + kerf, rect.w, rh) else null
            val split = BspNode.Split(
                x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                axis = CutAxis.HORIZONTAL_CROSSCUT,
                cutOffset = ph,
                first = partLeaf,
                second = bottomFree
            )
            placement.leafRef.replaceInParent(split)
            if (bottomFree != null) {
                sheet.freeLeaves.add(FreeLeafRef(bottomFree) { split.second = it })
            }
            return
        }

        if (needsRightCut && !needsBottomCut) {
            // Single vertical rip cut
            val rightFree = if (rw > 0L) BspNode.Free(rect.x + pw + kerf, rect.y, rw, rect.h) else null
            val split = BspNode.Split(
                x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                axis = CutAxis.VERTICAL_RIP,
                cutOffset = pw,
                first = partLeaf,
                second = rightFree
            )
            placement.leafRef.replaceInParent(split)
            if (rightFree != null) {
                sheet.freeLeaves.add(FreeLeafRef(rightFree) { split.second = it })
            }
            return
        }

        // Both right and bottom cuts needed -> decide Vertical-first (Rip) vs Horizontal-first (Crosscut)
        val verticalFirst = chooseVerticalFirst(rect.w, rect.h, pw, ph, rw, rh, splitRule, bias)

        if (verticalFirst) {
            // Outer cut: VERTICAL_RIP at x + pw across full rect.h
            val rightFree = if (rw > 0L) BspNode.Free(rect.x + pw + kerf, rect.y, rw, rect.h) else null
            val bottomFree = if (rh > 0L) BspNode.Free(rect.x, rect.y + ph + kerf, pw, rh) else null

            val innerSplit = BspNode.Split(
                x = rect.x, y = rect.y, w = pw, h = rect.h,
                axis = CutAxis.HORIZONTAL_CROSSCUT,
                cutOffset = ph,
                first = partLeaf,
                second = bottomFree
            )
            val outerSplit = BspNode.Split(
                x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                axis = CutAxis.VERTICAL_RIP,
                cutOffset = pw,
                first = innerSplit,
                second = rightFree
            )
            placement.leafRef.replaceInParent(outerSplit)
            if (rightFree != null) {
                sheet.freeLeaves.add(FreeLeafRef(rightFree) { outerSplit.second = it })
            }
            if (bottomFree != null) {
                sheet.freeLeaves.add(FreeLeafRef(bottomFree) { innerSplit.second = it })
            }
        } else {
            // Outer cut: HORIZONTAL_CROSSCUT at y + ph across full rect.w
            val bottomFree = if (rh > 0L) BspNode.Free(rect.x, rect.y + ph + kerf, rect.w, rh) else null
            val rightFree = if (rw > 0L) BspNode.Free(rect.x + pw + kerf, rect.y, rw, ph) else null

            val innerSplit = BspNode.Split(
                x = rect.x, y = rect.y, w = rect.w, h = ph,
                axis = CutAxis.VERTICAL_RIP,
                cutOffset = pw,
                first = partLeaf,
                second = rightFree
            )
            val outerSplit = BspNode.Split(
                x = rect.x, y = rect.y, w = rect.w, h = rect.h,
                axis = CutAxis.HORIZONTAL_CROSSCUT,
                cutOffset = ph,
                first = innerSplit,
                second = bottomFree
            )
            placement.leafRef.replaceInParent(outerSplit)
            if (bottomFree != null) {
                sheet.freeLeaves.add(FreeLeafRef(bottomFree) { outerSplit.second = it })
            }
            if (rightFree != null) {
                sheet.freeLeaves.add(FreeLeafRef(rightFree) { innerSplit.second = it })
            }
        }
    }

    private fun chooseVerticalFirst(
        fw: Long,
        fh: Long,
        pw: Long,
        ph: Long,
        rw: Long,
        rh: Long,
        rule: SplitAxisRule,
        bias: CutOrientationBias
    ): Boolean {
        if (bias == CutOrientationBias.PREFER_RIP_FIRST) return true
        if (bias == CutOrientationBias.PREFER_CROSSCUT_FIRST) return false

        return when (rule) {
            SplitAxisRule.FORCE_RIP_FIRST -> true
            SplitAxisRule.FORCE_CROSSCUT_FIRST -> false
            SplitAxisRule.SAS -> fw >= fh // shorter cut line is vertical if fh <= fw -> verticalFirst when fh < fw, Wait: vertical cut length is fh, horizontal is fw. Shorter axis split splits along shorter axis (vertical if fh < fw)
            SplitAxisRule.LAS -> fh >= fw
            SplitAxisRule.SLAS -> rw >= rh
            SplitAxisRule.LLAS -> rh >= rw
            SplitAxisRule.MINAS -> {
                // Vertical-first creates areas: (rw * fh) and (pw * rh)
                // Horizontal-first creates areas: (fw * rh) and (rw * ph)
                val vMin = min(rw.toDouble() * fh.toDouble(), pw.toDouble() * rh.toDouble())
                val hMin = min(fw.toDouble() * rh.toDouble(), rw.toDouble() * ph.toDouble())
                vMin <= hMin
            }
            SplitAxisRule.MAXAS -> {
                // Maximize largest single remnant area!
                val vMax = maxOf(rw.toDouble() * fh.toDouble(), pw.toDouble() * rh.toDouble())
                val hMax = maxOf(fw.toDouble() * rh.toDouble(), rw.toDouble() * ph.toDouble())
                vMax >= hMax
            }
        }
    }

    private fun emitTree(
        node: BspNode,
        kerf: Long,
        group: MaterialGroup,
        sheetIndex: Int,
        unitSystem: UnitSystem,
        imperialPrecision: ImperialPrecision,
        placedOut: MutableList<PlacedPart>,
        cutsOut: MutableList<CutStep>,
        remnantsOut: MutableList<Remnant>,
        stepCounter: IntArray,
        remnantCounter: IntArray
    ) {
        when (node) {
            is BspNode.PartLeaf -> {
                placedOut.add(node.placed)
            }
            is BspNode.Free -> {
                if (node.w > 0L && node.h > 0L) {
                    remnantsOut.add(
                        Remnant(
                            id = "rem_${sheetIndex}_${remnantCounter[0]++}",
                            xTicks = node.x,
                            yTicks = node.y,
                            widthTicks = node.w,
                            heightTicks = node.h,
                            isUsable = SolverHelpers.isRemnantUsable2D(node.w, node.h, group)
                        )
                    )
                }
            }
            is BspNode.Split -> {
                // Prune empty subtrees: if neither child has a part, emit the entire region as one clean remnant!
                if (!node.containsAnyPart()) {
                    if (node.w > 0L && node.h > 0L) {
                        remnantsOut.add(
                            Remnant(
                                id = "rem_${sheetIndex}_${remnantCounter[0]++}",
                                xTicks = node.x,
                                yTicks = node.y,
                                widthTicks = node.w,
                                heightTicks = node.h,
                                isUsable = SolverHelpers.isRemnantUsable2D(node.w, node.h, group)
                            )
                        )
                    }
                    return
                }

                // Emit this straight edge-to-edge guillotine cut
                val stepNo = stepCounter[0]++
                val isRip = node.axis == CutAxis.VERTICAL_RIP
                val absPos = if (isRip) node.x + node.cutOffset else node.y + node.cutOffset
                val startCoord = if (isRip) node.y else node.x
                val endCoord = if (isRip) node.y + node.h else node.x + node.w
                val measureStr = UnitFormatter.format(
                    FixedLength(node.cutOffset),
                    unitSystem,
                    imperialPrecision
                )
                val desc = if (isRip) {
                    "Rip at $measureStr from left edge"
                } else {
                    "Crosscut at $measureStr from top edge"
                }

                cutsOut.add(
                    CutStep(
                        stepNumber = stepNo,
                        axis = node.axis.name,
                        positionTicks = absPos,
                        fenceMeasureTicks = node.cutOffset,
                        startTicks = startCoord,
                        endTicks = endCoord,
                        panelXTicks = node.x,
                        panelYTicks = node.y,
                        panelWidthTicks = node.w,
                        panelHeightTicks = node.h,
                        description = desc,
                        fenceGroupKey = "${node.axis.name}:${node.cutOffset}"
                    )
                )

                // Traverse children (process part-bearing branches consistently)
                emitTree(
                    node = node.first,
                    kerf = kerf,
                    group = group,
                    sheetIndex = sheetIndex,
                    unitSystem = unitSystem,
                    imperialPrecision = imperialPrecision,
                    placedOut = placedOut,
                    cutsOut = cutsOut,
                    remnantsOut = remnantsOut,
                    stepCounter = stepCounter,
                    remnantCounter = remnantCounter
                )
                node.second?.let { secondChild ->
                    emitTree(
                        node = secondChild,
                        kerf = kerf,
                        group = group,
                        sheetIndex = sheetIndex,
                        unitSystem = unitSystem,
                        imperialPrecision = imperialPrecision,
                        placedOut = placedOut,
                        cutsOut = cutsOut,
                        remnantsOut = remnantsOut,
                        stepCounter = stepCounter,
                        remnantCounter = remnantCounter
                    )
                }
            }
        }
    }

    private fun assignFenceGroups(steps: List<CutStep>): List<CutStep> {
        // Count frequency of identical (axis, fenceMeasure) settings to tag repeated fence cuts
        val counts = steps.groupingBy { it.fenceGroupKey }.eachCount()
        return steps.map { step ->
            val count = counts[step.fenceGroupKey] ?: 1
            if (count > 1) step else step.copy(fenceGroupKey = "")
        }
    }
}
