package app.cutwise.android.core.solver

import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.PlacedPart
import app.cutwise.android.core.model.Remnant
import app.cutwise.android.core.model.SolutionSheet
import app.cutwise.android.core.model.UnplacedPart
import kotlin.math.max
import kotlin.math.min

internal enum class MaxRectsHeuristic(val label: String) {
    BSSF("MaxRects-BSSF"),
    BLSF("MaxRects-BLSF"),
    BAF("MaxRects-BAF"),
    CP("MaxRects-CP")
}

/**
 * 2D Non-Guillotine (Freeform / CNC / Laser / Fabric) solver implementing MaxRects & Skyline
 * with exact boundary-aware kerf separation (flush outer borders allowed; >= kerf between any two parts).
 */
internal object Freeform2DSolver {

    private data class Rect(val x: Long, val y: Long, val w: Long, val h: Long) {
        val x2: Long get() = x + w
        val y2: Long get() = y + h
        fun contains(other: Rect): Boolean =
            other.x >= x && other.y >= y && other.x2 <= x2 && other.y2 <= y2
        fun intersects(other: Rect): Boolean =
            x < other.x2 && x2 > other.x && y < other.y2 && y2 > other.y
    }

    private class OpenMaxRectsSheet(val template: StockTemplate) {
        val bounds = Rect(template.trimLeft, template.trimTop, template.usableWidth, template.usableHeight)
        val freeRects = mutableListOf<Rect>().apply {
            if (bounds.w > 0L && bounds.h > 0L) add(bounds)
        }
        val placed = mutableListOf<PlacedPart>()
    }

    fun solveMaxRects(
        group: MaterialGroup,
        parts: List<PartInstance>,
        invalidParts: List<Pair<app.cutwise.android.core.model.PartItem, String>>,
        templates: List<StockTemplate>,
        sort: SortStrategy,
        heuristic: MaxRectsHeuristic,
        scrapFirst: Boolean
    ): RunOutput {
        val kerf = group.kerfTicks.coerceAtLeast(0L)
        val ordered = sortParts(parts, sort)
        val remainingCounts = templates.associate { it.templateKey to it.maxQuantity }.toMutableMap()
        val openSheets = mutableListOf<OpenMaxRectsSheet>()
        val unplaced = mutableListOf<Pair<PartInstance, String>>()

        fun nextTemplate(part: PartInstance): StockTemplate? {
            val cands = templates.filter { t ->
                val rem = remainingCounts[t.templateKey]
                (rem == null || rem > 0) && SolverHelpers.allowedOrientations(part, t.grainAxis)
                    .any { (w, h, _) -> w <= t.usableWidth && h <= t.usableHeight }
            }
            if (cands.isEmpty()) return null
            val offcuts = cands.filter { it.isOffcut }
            val fulls = cands.filter { !it.isOffcut }
            if (scrapFirst && offcuts.isNotEmpty()) return offcuts.minByOrNull { it.usableArea }
            if (!scrapFirst && offcuts.isNotEmpty()) return offcuts.minByOrNull { it.usableArea }
            return fulls.minWithOrNull(compareBy<StockTemplate> { it.unitCostCents }.thenBy { it.usableArea })
                ?: offcuts.minByOrNull { it.usableArea }
        }

        for (part in ordered) {
            var best = findBestMaxRectsPlacement(part, openSheets, heuristic)
            if (best == null) {
                val tpl = nextTemplate(part)
                if (tpl == null) {
                    val reason = if (SolverHelpers.canFitInAnyStock2D(part, templates)) {
                        "Insufficient stock quantity"
                    } else {
                        "Exceeds available stock dimensions"
                    }
                    unplaced.add(part to reason)
                    continue
                }
                val rem = remainingCounts[tpl.templateKey]
                if (rem != null) remainingCounts[tpl.templateKey] = rem - 1
                val sheet = OpenMaxRectsSheet(tpl)
                openSheets.add(sheet)
                best = findBestMaxRectsPlacement(part, listOf(sheet), heuristic)
            }
            if (best != null) {
                placeIntoMaxRectsSheet(best.sheet, part, best.x, best.y, best.w, best.h, best.rotated, kerf)
            } else {
                unplaced.add(part to "Does not fit stock")
            }
        }

        return buildOutput(
            strategyName = "${heuristic.label}(${sort.label})",
            group = group,
            openSheets = openSheets.map { it.template to Pair(it.placed.toList(), it.freeRects.toList()) },
            unplaced = unplaced,
            invalidParts = invalidParts,
            kerf = kerf
        )
    }

    /**
     * Skyline Bottom-Left heuristic for dense roll/sheet nesting.
     */
    fun solveSkyline(
        group: MaterialGroup,
        parts: List<PartInstance>,
        invalidParts: List<Pair<app.cutwise.android.core.model.PartItem, String>>,
        templates: List<StockTemplate>,
        sort: SortStrategy,
        scrapFirst: Boolean
    ): RunOutput {
        val kerf = group.kerfTicks.coerceAtLeast(0L)
        val ordered = sortParts(parts, sort)
        val remainingCounts = templates.associate { it.templateKey to it.maxQuantity }.toMutableMap()

        data class SkyNode(var x: Long, var y: Long, var w: Long)
        class SkySheet(val template: StockTemplate) {
            val originX = template.trimLeft
            val originY = template.trimTop
            val maxX = template.trimLeft + template.usableWidth
            val maxY = template.trimTop + template.usableHeight
            val skyline = mutableListOf(SkyNode(originX, originY, template.usableWidth))
            val placed = mutableListOf<PlacedPart>()
        }

        val openSheets = mutableListOf<SkySheet>()
        val unplaced = mutableListOf<Pair<PartInstance, String>>()

        fun findSkyFit(sheet: SkySheet, w: Long, h: Long): Triple<Int, Long, Long>? {
            var bestIdx = -1
            var bestY = Long.MAX_VALUE
            var bestW = Long.MAX_VALUE
            val nodes = sheet.skyline
            for (i in nodes.indices) {
                val startX = nodes[i].x
                // If not flush against left edge, add kerf gap from neighbor on left?
                // Actually, we inflate placed width/height into skyline by +kerf so startX already includes kerf!
                if (startX + w > sheet.maxX) continue
                var widthLeft = w
                var j = i
                var maxY = nodes[i].y
                while (widthLeft > 0L && j < nodes.size) {
                    maxY = max(maxY, nodes[j].y)
                    if (maxY + h > sheet.maxY) break
                    widthLeft -= nodes[j].w
                    j++
                }
                if (widthLeft <= 0L && maxY + h <= sheet.maxY) {
                    if (maxY < bestY || (maxY == bestY && nodes[i].w < bestW)) {
                        bestIdx = i
                        bestY = maxY
                        bestW = nodes[i].w
                    }
                }
            }
            return if (bestIdx >= 0) Triple(bestIdx, nodes[bestIdx].x, bestY) else null
        }

        fun addToSkyline(sheet: SkySheet, idx: Int, x: Long, y: Long, w: Long, h: Long) {
            val occupiedW = min(w + kerf, sheet.maxX - x)
            val occupiedY = min(y + h + kerf, sheet.maxY)
            val newNode = SkyNode(x, occupiedY, occupiedW)
            sheet.skyline.add(idx, newNode)

            var i = idx + 1
            while (i < sheet.skyline.size) {
                val prev = sheet.skyline[i - 1]
                val curr = sheet.skyline[i]
                if (curr.x < prev.x + prev.w) {
                    val shrink = (prev.x + prev.w) - curr.x
                    curr.x += shrink
                    curr.w -= shrink
                    if (curr.w <= 0L) {
                        sheet.skyline.removeAt(i)
                        continue
                    } else {
                        break
                    }
                } else {
                    break
                }
            }
            // Merge adjacent equal-height skyline nodes
            var m = 0
            while (m < sheet.skyline.size - 1) {
                if (sheet.skyline[m].y == sheet.skyline[m + 1].y) {
                    sheet.skyline[m].w += sheet.skyline[m + 1].w
                    sheet.skyline.removeAt(m + 1)
                } else {
                    m++
                }
            }
        }

        fun nextTemplate(part: PartInstance): StockTemplate? {
            val cands = templates.filter { t ->
                val rem = remainingCounts[t.templateKey]
                (rem == null || rem > 0) && SolverHelpers.allowedOrientations(part, t.grainAxis)
                    .any { (w, h, _) -> w <= t.usableWidth && h <= t.usableHeight }
            }
            if (cands.isEmpty()) return null
            val offcuts = cands.filter { it.isOffcut }
            val fulls = cands.filter { !it.isOffcut }
            if (scrapFirst && offcuts.isNotEmpty()) return offcuts.minByOrNull { it.usableArea }
            if (!scrapFirst && offcuts.isNotEmpty()) return offcuts.minByOrNull { it.usableArea }
            return fulls.minWithOrNull(compareBy<StockTemplate> { it.unitCostCents }.thenBy { it.usableArea })
                ?: offcuts.minByOrNull { it.usableArea }
        }

        for (part in ordered) {
            var placedDone = false
            for (sheet in openSheets) {
                val bestOrient = SolverHelpers.allowedOrientations(part, sheet.template.grainAxis)
                    .mapNotNull { (pw, ph, rot) ->
                        findSkyFit(sheet, pw, ph)?.let { fit -> Pair(fit, Triple(pw, ph, rot)) }
                    }
                    .minByOrNull { it.first.third }
                if (bestOrient != null) {
                    val (fit, dim) = bestOrient
                    val (idx, px, py) = fit
                    val (pw, ph, rot) = dim
                    sheet.placed.add(makePlacedPart(part, px, py, pw, ph, rot))
                    addToSkyline(sheet, idx, px, py, pw, ph)
                    placedDone = true
                    break
                }
            }
            if (!placedDone) {
                val tpl = nextTemplate(part)
                if (tpl == null) {
                    val reason = if (SolverHelpers.canFitInAnyStock2D(part, templates)) {
                        "Insufficient stock quantity"
                    } else {
                        "Exceeds available stock dimensions"
                    }
                    unplaced.add(part to reason)
                    continue
                }
                val rem = remainingCounts[tpl.templateKey]
                if (rem != null) remainingCounts[tpl.templateKey] = rem - 1
                val sheet = SkySheet(tpl)
                openSheets.add(sheet)
                val bestOrient = SolverHelpers.allowedOrientations(part, sheet.template.grainAxis)
                    .mapNotNull { (pw, ph, rot) ->
                        findSkyFit(sheet, pw, ph)?.let { fit -> Pair(fit, Triple(pw, ph, rot)) }
                    }
                    .minByOrNull { it.first.third }
                if (bestOrient != null) {
                    val (fit, dim) = bestOrient
                    val (idx, px, py) = fit
                    val (pw, ph, rot) = dim
                    sheet.placed.add(makePlacedPart(part, px, py, pw, ph, rot))
                    addToSkyline(sheet, idx, px, py, pw, ph)
                } else {
                    unplaced.add(part to "Does not fit stock")
                }
            }
        }

        // Convert Skyline leftover space above highest skyline per segment into remnants
        val sheetData = openSheets.map { s ->
            val remnants = s.skyline.mapNotNull { node ->
                val remH = s.maxY - node.y
                if (node.w > 0L && remH > 0L) Rect(node.x, node.y, node.w, remH) else null
            }
            s.template to Pair(s.placed.toList(), remnants)
        }

        return buildOutput(
            strategyName = "Skyline(${sort.label})",
            group = group,
            openSheets = sheetData,
            unplaced = unplaced,
            invalidParts = invalidParts,
            kerf = kerf
        )
    }

    private data class MRPlacement(
        val sheet: OpenMaxRectsSheet,
        val x: Long,
        val y: Long,
        val w: Long,
        val h: Long,
        val rotated: Boolean,
        val score1: Double,
        val score2: Double
    )

    private fun findBestMaxRectsPlacement(
        part: PartInstance,
        sheets: List<OpenMaxRectsSheet>,
        heuristic: MaxRectsHeuristic
    ): MRPlacement? {
        var best: MRPlacement? = null
        for (sheet in sheets) {
            val orientations = SolverHelpers.allowedOrientations(part, sheet.template.grainAxis)
            for (free in sheet.freeRects) {
                for ((pw, ph, rot) in orientations) {
                    if (pw <= free.w && ph <= free.h) {
                        val leftX = free.x
                        val topY = free.y
                        val (s1, s2) = when (heuristic) {
                            MaxRectsHeuristic.BSSF -> {
                                val short = min(free.w - pw, free.h - ph).toDouble()
                                val long = max(free.w - pw, free.h - ph).toDouble()
                                short to long
                            }
                            MaxRectsHeuristic.BLSF -> {
                                val short = min(free.w - pw, free.h - ph).toDouble()
                                val long = max(free.w - pw, free.h - ph).toDouble()
                                long to short
                            }
                            MaxRectsHeuristic.BAF -> {
                                val areaFit = free.w.toDouble() * free.h.toDouble() - pw.toDouble() * ph.toDouble()
                                val short = min(free.w - pw, free.h - ph).toDouble()
                                areaFit to short
                            }
                            MaxRectsHeuristic.CP -> {
                                val cp = contactScore(sheet, leftX, topY, pw, ph)
                                (-cp) to (topY.toDouble() + leftX.toDouble())
                            }
                        }
                        if (best == null || s1 < best.score1 || (s1 == best.score1 && s2 < best.score2)) {
                            best = MRPlacement(sheet, leftX, topY, pw, ph, rot, s1, s2)
                        }
                    }
                }
            }
        }
        return best
    }

    private fun contactScore(sheet: OpenMaxRectsSheet, x: Long, y: Long, w: Long, h: Long): Double {
        var score = 0.0
        if (x == sheet.bounds.x || x + w == sheet.bounds.x2) score += h.toDouble()
        if (y == sheet.bounds.y || y + h == sheet.bounds.y2) score += w.toDouble()
        for (p in sheet.placed) {
            if (p.xTicks == x + w || p.xTicks + p.widthTicks == x) {
                val overlap = min(p.yTicks + p.heightTicks, y + h) - max(p.yTicks, y)
                if (overlap > 0L) score += overlap.toDouble()
            }
            if (p.yTicks == y + h || p.yTicks + p.heightTicks == y) {
                val overlap = min(p.xTicks + p.widthTicks, x + w) - max(p.xTicks, x)
                if (overlap > 0L) score += overlap.toDouble()
            }
        }
        return score
    }

    private fun placeIntoMaxRectsSheet(
        sheet: OpenMaxRectsSheet,
        part: PartInstance,
        x: Long,
        y: Long,
        w: Long,
        h: Long,
        rotated: Boolean,
        kerf: Long
    ) {
        sheet.placed.add(makePlacedPart(part, x, y, w, h, rotated))

        // Exclusion box expanded by +kerf on all 4 sides clipped to sheet bounds
        // guarantees >= kerf gap between any two placed parts while allowing flush outer placement!
        val exX1 = max(sheet.bounds.x, x - kerf)
        val exY1 = max(sheet.bounds.y, y - kerf)
        val exX2 = min(sheet.bounds.x2, x + w + kerf)
        val exY2 = min(sheet.bounds.y2, y + h + kerf)
        val exclusion = Rect(exX1, exY1, (exX2 - exX1).coerceAtLeast(0L), (exY2 - exY1).coerceAtLeast(0L))

        val newRects = mutableListOf<Rect>()
        val iter = sheet.freeRects.iterator()
        while (iter.hasNext()) {
            val free = iter.next()
            if (free.intersects(exclusion)) {
                iter.remove()
                // Split free rect around exclusion
                if (exclusion.x > free.x && exclusion.x < free.x2) {
                    newRects.add(Rect(free.x, free.y, exclusion.x - free.x, free.h))
                }
                if (exclusion.x2 < free.x2 && exclusion.x2 > free.x) {
                    newRects.add(Rect(exclusion.x2, free.y, free.x2 - exclusion.x2, free.h))
                }
                if (exclusion.y > free.y && exclusion.y < free.y2) {
                    newRects.add(Rect(free.x, free.y, free.w, exclusion.y - free.y))
                }
                if (exclusion.y2 < free.y2 && exclusion.y2 > free.y) {
                    newRects.add(Rect(free.x, exclusion.y2, free.w, free.y2 - exclusion.y2))
                }
            }
        }
        sheet.freeRects.addAll(newRects.filter { it.w > 0L && it.h > 0L })

        // Prune dominated free rectangles
        var i = 0
        while (i < sheet.freeRects.size) {
            var j = i + 1
            var iRemoved = false
            while (j < sheet.freeRects.size) {
                val a = sheet.freeRects[i]
                val b = sheet.freeRects[j]
                if (b.contains(a)) {
                    sheet.freeRects.removeAt(i)
                    iRemoved = true
                    break
                }
                if (a.contains(b)) {
                    sheet.freeRects.removeAt(j)
                } else {
                    j++
                }
            }
            if (!iRemoved) i++
        }
    }

    private fun makePlacedPart(
        part: PartInstance,
        x: Long,
        y: Long,
        w: Long,
        h: Long,
        rotated: Boolean
    ): PlacedPart {
        val banding = SolverHelpers.rotateBanding(part.bandTop, part.bandBottom, part.bandLeft, part.bandRight, rotated)
        val placedGrainAxis = when (part.grainLock) {
            GrainLock.NONE -> GrainAxis.NONE.name
            GrainLock.ALONG_HEIGHT -> if (rotated) GrainAxis.ALONG_WIDTH.name else GrainAxis.ALONG_HEIGHT.name
            GrainLock.ALONG_WIDTH -> if (rotated) GrainAxis.ALONG_HEIGHT.name else GrainAxis.ALONG_WIDTH.name
        }
        return PlacedPart(
            instanceId = part.instanceId,
            partId = part.partId,
            partCode = part.partCode,
            label = part.label,
            xTicks = x,
            yTicks = y,
            widthTicks = w,
            heightTicks = h,
            finishedWidthTicks = if (rotated) part.finishedHeight else part.finishedWidth,
            finishedHeightTicks = if (rotated) part.finishedWidth else part.finishedHeight,
            rotated = rotated,
            grainLocked = part.grainLock != GrainLock.NONE,
            grainAxis = placedGrainAxis,
            bandTop = banding.top,
            bandBottom = banding.bottom,
            bandLeft = banding.left,
            bandRight = banding.right,
            colorHex = part.colorHex,
            angleNote = part.angleNote
        )
    }

    private fun buildOutput(
        strategyName: String,
        group: MaterialGroup,
        openSheets: List<Pair<StockTemplate, Pair<List<PlacedPart>, List<Rect>>>>,
        unplaced: List<Pair<PartInstance, String>>,
        invalidParts: List<Pair<app.cutwise.android.core.model.PartItem, String>>,
        kerf: Long
    ): RunOutput {
        val sheets = mutableListOf<SolutionSheet>()
        var totalCutDist = 0L

        openSheets.filter { it.second.first.isNotEmpty() }.forEachIndexed { idx, (tpl, pair) ->
            val (placed, freeRects) = pair
            // Select non-overlapping largest usable remnants from freeRects
            val selectedRemnants = mutableListOf<Rect>()
            for (cand in freeRects.sortedByDescending { it.w.toDouble() * it.h.toDouble() }) {
                if (selectedRemnants.none { it.intersects(cand) }) {
                    selectedRemnants.add(cand)
                }
            }
            val remnants = selectedRemnants.mapIndexed { rIdx, r ->
                Remnant(
                    id = "rem_${idx}_${rIdx + 1}",
                    xTicks = r.x,
                    yTicks = r.y,
                    widthTicks = r.w,
                    heightTicks = r.h,
                    isUsable = SolverHelpers.isRemnantUsable2D(r.w, r.h, group)
                )
            }

            // Approximate perimeter cut distance for CNC/laser time estimation
            val perimeterDist = placed.sumOf { 2L * (it.widthTicks + it.heightTicks) }
            totalCutDist += perimeterDist

            val totalAreaSqM = SolverHelpers.areaSqMeters(tpl.rawWidth, tpl.rawHeight)
            val usedAreaSqM = placed.sumOf { SolverHelpers.areaSqMeters(it.widthTicks, it.heightTicks) }
            val usableRemSqM = remnants.filter { it.isUsable }.sumOf { SolverHelpers.areaSqMeters(it.widthTicks, it.heightTicks) }
            val kerfLossSqM = SolverHelpers.areaSqMeters(perimeterDist / 2L, kerf)
            val yieldPct = if (totalAreaSqM > 0.0) (usedAreaSqM / totalAreaSqM * 100.0).coerceIn(0.0, 100.0) else 0.0

            sheets.add(
                SolutionSheet(
                    sheetIndex = idx,
                    sourceName = tpl.sourceName,
                    isOffcut = tpl.isOffcut,
                    sourceStockId = tpl.sourceStockId,
                    sourceOffcutId = tpl.sourceOffcutId,
                    offcutCode = tpl.offcutCode,
                    cutMode = CutMode.SHEET_2D.name,
                    rawWidthTicks = tpl.rawWidth,
                    rawHeightTicks = tpl.rawHeight,
                    trimLeftTicks = tpl.trimLeft,
                    trimRightTicks = tpl.trimRight,
                    trimTopTicks = tpl.trimTop,
                    trimBottomTicks = tpl.trimBottom,
                    unitCostCents = tpl.unitCostCents,
                    grainAxis = tpl.grainAxis.name,
                    placedParts = placed,
                    cutSteps = emptyList(), // Nested mode has no guillotine straight cut tree
                    remnants = remnants,
                    usedAreaSqMeters = usedAreaSqM,
                    totalAreaSqMeters = totalAreaSqM,
                    usableOffcutAreaSqMeters = usableRemSqM,
                    kerfLossSqMeters = kerfLossSqM,
                    wastePercent = (100.0 - yieldPct).coerceIn(0.0, 100.0),
                    yieldPercent = yieldPct
                )
            )
        }

        val groupedUnplaced = mutableListOf<UnplacedPart>()
        invalidParts.forEach { (part, reason) ->
            groupedUnplaced.add(
                UnplacedPart(part.id, part.label.ifBlank { "Part" }, part.widthTicks, part.heightTicks, part.quantity, reason)
            )
        }
        unplaced.groupBy { Triple(it.first.partId, it.first.label, it.second) }.forEach { (_, items) ->
            val s = items.first().first
            groupedUnplaced.add(
                UnplacedPart(s.partId, s.label, s.finishedWidth, s.finishedHeight, items.size, items.first().second)
            )
        }

        return RunOutput(
            strategyName = strategyName,
            sheets = sheets,
            unplacedParts = groupedUnplaced,
            totalCutCount = sheets.sumOf { it.placedParts.size },
            totalCutDistanceTicks = totalCutDist
        )
    }
}
