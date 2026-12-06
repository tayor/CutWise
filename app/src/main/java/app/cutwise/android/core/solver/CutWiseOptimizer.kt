package app.cutwise.android.core.solver

import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutOrientationBias
import app.cutwise.android.core.model.CutTopology
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.MaterialGroupSolution
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.model.OptimizationCandidate
import app.cutwise.android.core.model.OptimizationGoal
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.ScrapPolicy
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.util.Locale

/**
 * Multi-Heuristic Portfolio Optimizer for CutWise.
 * Runs asynchronously on Dispatchers.Default, reports live progress, supports cancellation,
 * and returns up to 3 distinct ranked candidates (Lowest Waste, Fewest Cuts, Largest Offcut).
 */
class CutWiseOptimizer {

    suspend fun optimize(
        group: MaterialGroup,
        parts: List<PartItem>,
        stocks: List<StockItem>,
        matchingOffcuts: List<OffcutInventoryItem>,
        unitSystem: UnitSystem,
        imperialPrecision: ImperialPrecision,
        onProgress: ((SolverProgress) -> Unit)? = null
    ): MaterialGroupSolution = withContext(Dispatchers.Default) {
        val startNs = System.nanoTime()
        val (expandedParts, invalidParts) = SolverHelpers.expandParts(group, parts)
        val templates = SolverHelpers.buildStockTemplates(group, stocks, matchingOffcuts)
        val scrapFirst = group.scrapPolicy == ScrapPolicy.SCRAPS_FIRST

        val allRuns = mutableListOf<RunOutput>()

        when (group.cutMode) {
            CutMode.LINEAR_1D -> {
                val strategies = listOf(
                    Linear1DSolver.LinearStrategy.BFD,
                    Linear1DSolver.LinearStrategy.FFD,
                    Linear1DSolver.LinearStrategy.SUBSET_KNAPSACK
                )
                strategies.forEachIndexed { idx, strat ->
                    coroutineContext.ensureActive()
                    val run = Linear1DSolver.solve(
                        group = group,
                        parts = expandedParts,
                        invalidParts = invalidParts,
                        templates = templates,
                        strategy = strat,
                        scrapFirst = scrapFirst,
                        unitSystem = unitSystem,
                        imperialPrecision = imperialPrecision
                    )
                    allRuns.add(run)
                    reportProgress(idx + 1, strategies.size, allRuns, onProgress)
                }
            }
            CutMode.SHEET_2D -> {
                if (group.topology == CutTopology.GUILLOTINE) {
                    val strategies = buildGuillotinePortfolio(group.cutOrientationBias, scrapFirst)
                    strategies.forEachIndexed { idx, strat ->
                        coroutineContext.ensureActive()
                        val run = Guillotine2DSolver.solveSingleStrategy(
                            group = group,
                            parts = expandedParts,
                            invalidParts = invalidParts,
                            templates = templates,
                            strategy = strat,
                            unitSystem = unitSystem,
                            imperialPrecision = imperialPrecision
                        )
                        allRuns.add(run)
                        reportProgress(idx + 1, strategies.size, allRuns, onProgress)
                    }
                } else {
                    val sorts = listOf(
                        SortStrategy.AREA_DESC,
                        SortStrategy.MAX_SIDE_DESC,
                        SortStrategy.PERIMETER_DESC,
                        SortStrategy.MIN_SIDE_DESC
                    )
                    val heuristics = listOf(
                        MaxRectsHeuristic.BSSF,
                        MaxRectsHeuristic.BAF,
                        MaxRectsHeuristic.CP
                    )
                    val total = sorts.size * heuristics.size + sorts.size
                    var step = 0
                    for (sort in sorts) {
                        for (h in heuristics) {
                            coroutineContext.ensureActive()
                            allRuns.add(
                                Freeform2DSolver.solveMaxRects(
                                    group, expandedParts, invalidParts, templates, sort, h, scrapFirst
                                )
                            )
                            step++
                            reportProgress(step, total, allRuns, onProgress)
                        }
                        coroutineContext.ensureActive()
                        allRuns.add(
                            Freeform2DSolver.solveSkyline(
                                group, expandedParts, invalidParts, templates, sort, scrapFirst
                            )
                        )
                        step++
                        reportProgress(step, total, allRuns, onProgress)
                    }
                }
            }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val candidates = selectTopCandidates(allRuns, elapsedMs, scrapFirst)

        MaterialGroupSolution(
            materialGroupId = group.id,
            inputsVersion = group.inputsVersion,
            topology = group.topology.name,
            selectedCandidateIndex = 0,
            candidates = candidates,
            isCommittedToInventory = false,
            generatedAt = System.currentTimeMillis()
        )
    }

    private fun buildGuillotinePortfolio(
        bias: CutOrientationBias,
        scrapFirst: Boolean
    ): List<GuillotineStrategy> {
        val splits = when (bias) {
            CutOrientationBias.PREFER_RIP_FIRST -> listOf(SplitAxisRule.FORCE_RIP_FIRST)
            CutOrientationBias.PREFER_CROSSCUT_FIRST -> listOf(SplitAxisRule.FORCE_CROSSCUT_FIRST)
            CutOrientationBias.AUTO -> listOf(
                SplitAxisRule.SAS,
                SplitAxisRule.LAS,
                SplitAxisRule.MAXAS,
                SplitAxisRule.MINAS,
                SplitAxisRule.SLAS,
                SplitAxisRule.LLAS
            )
        }
        val list = mutableListOf<GuillotineStrategy>()
        // Core balanced portfolio (16–20 crisp deterministic heuristics, completes in <150ms for typical jobs)
        val primarySorts = listOf(
            SortStrategy.AREA_DESC,
            SortStrategy.MAX_SIDE_DESC,
            SortStrategy.PERIMETER_DESC,
            SortStrategy.WIDTH_DESC,
            SortStrategy.HEIGHT_DESC,
            SortStrategy.ASPECT_GROUPED
        )
        for (sort in primarySorts) {
            list.add(GuillotineStrategy(sort, RectSelectRule.BAF, splits.first(), false, scrapFirst))
            list.add(GuillotineStrategy(sort, RectSelectRule.BSSF, splits[minOf(1, splits.lastIndex)], false, scrapFirst))
            list.add(GuillotineStrategy(sort, RectSelectRule.BAF, splits[minOf(2, splits.lastIndex)], true, scrapFirst))
        }
        if (splits.size > 3) {
            list.add(GuillotineStrategy(SortStrategy.AREA_DESC, RectSelectRule.BLSF, SplitAxisRule.MAXAS, false, scrapFirst))
            list.add(GuillotineStrategy(SortStrategy.MIN_SIDE_DESC, RectSelectRule.WMF, SplitAxisRule.MAXAS, false, scrapFirst))
            list.add(GuillotineStrategy(SortStrategy.MAX_SIDE_DESC, RectSelectRule.BSSF, SplitAxisRule.MINAS, true, scrapFirst))
        }
        return list
    }

    private fun reportProgress(
        step: Int,
        total: Int,
        runs: List<RunOutput>,
        onProgress: ((SolverProgress) -> Unit)?
    ) {
        if (onProgress == null || runs.isEmpty()) return
        val best = runs.minWithOrNull(wasteComparator(true)) ?: return
        val waste = computeWastePercent(best)
        onProgress(
            SolverProgress(
                completedSteps = step,
                totalSteps = total,
                bestSheets = best.sheets.size,
                bestWastePercent = waste,
                statusMessage = "Testing heuristic $step/$total — Best: ${best.sheets.size} sheets, ${String.format(Locale.US, "%.1f", waste)}% waste"
            )
        )
    }

    private fun selectTopCandidates(
        runs: List<RunOutput>,
        elapsedMs: Long,
        scrapFirst: Boolean
    ): List<OptimizationCandidate> {
        if (runs.isEmpty()) return emptyList()

        val bestWaste = runs.minWithOrNull(wasteComparator(scrapFirst)) ?: return emptyList()
        val bestFewestCuts = runs.minWithOrNull(fewestCutsComparator(scrapFirst)) ?: bestWaste
        val bestLargestOffcut = runs.minWithOrNull(largestOffcutComparator(scrapFirst)) ?: bestWaste

        val result = mutableListOf<OptimizationCandidate>()
        val seenSignatures = mutableSetOf<String>()

        fun addIfDistinct(run: RunOutput, goal: OptimizationGoal) {
            val cand = toCandidate(run, goal, elapsedMs)
            val sig = "${cand.totalFullSheets}_${cand.totalOffcutsUsed}_${cand.totalCutCount}_" +
                "${(cand.overallWastePercent * 10).toInt()}_${(cand.largestUsableOffcutAreaSqMeters * 100).toInt()}"
            if (result.isEmpty() || seenSignatures.add(sig)) {
                seenSignatures.add(sig)
                result.add(cand)
            }
        }

        addIfDistinct(bestWaste, OptimizationGoal.BALANCED_LOWEST_WASTE)
        addIfDistinct(bestFewestCuts, OptimizationGoal.FEWEST_CUTS)
        addIfDistinct(bestLargestOffcut, OptimizationGoal.LARGEST_OFFCUT)

        return result
    }

    private fun wasteComparator(scrapFirst: Boolean): Comparator<RunOutput> = compareBy<RunOutput>(
        { it.unplacedParts.sumOf { u -> u.count } },
        { it.sheets.count { s -> !s.isOffcut } },
        { if (scrapFirst) -it.sheets.count { s -> s.isOffcut } else 0 },
        { it.sheets.sumOf { s -> s.unitCostCents } },
        { computeWastePercent(it) },
        { it.totalCutCount }
    )

    private fun fewestCutsComparator(scrapFirst: Boolean): Comparator<RunOutput> = compareBy<RunOutput>(
        { it.unplacedParts.sumOf { u -> u.count } },
        { it.sheets.count { s -> !s.isOffcut } },
        { it.totalCutCount },
        { computeWastePercent(it) },
        { if (scrapFirst) -it.sheets.count { s -> s.isOffcut } else 0 }
    )

    private fun largestOffcutComparator(scrapFirst: Boolean): Comparator<RunOutput> = compareBy<RunOutput>(
        { it.unplacedParts.sumOf { u -> u.count } },
        { it.sheets.count { s -> !s.isOffcut } },
        { -largestUsableOffcut(it) },
        { computeWastePercent(it) },
        { if (scrapFirst) -it.sheets.count { s -> s.isOffcut } else 0 }
    )

    private fun computeWastePercent(run: RunOutput): Double {
        val totalArea = run.sheets.sumOf { it.totalAreaSqMeters }
        if (totalArea <= 0.0) return 0.0
        val usedArea = run.sheets.sumOf { it.usedAreaSqMeters }
        return ((1.0 - (usedArea / totalArea)) * 100.0).coerceIn(0.0, 100.0)
    }

    private fun largestUsableOffcut(run: RunOutput): Double {
        return run.sheets.flatMap { it.remnants }
            .filter { it.isUsable }
            .maxOfOrNull { rem ->
                if (rem.heightTicks <= 1L) app.cutwise.android.core.model.FixedLength(rem.widthTicks).toMeters()
                else SolverHelpers.areaSqMeters(rem.widthTicks, rem.heightTicks)
            } ?: 0.0
    }

    private fun toCandidate(
        run: RunOutput,
        goal: OptimizationGoal,
        elapsedMs: Long
    ): OptimizationCandidate {
        val totalArea = run.sheets.sumOf { it.totalAreaSqMeters }
        val usedArea = run.sheets.sumOf { it.usedAreaSqMeters }
        val yieldPct = if (totalArea > 0.0) (usedArea / totalArea * 100.0).coerceIn(0.0, 100.0) else 0.0
        val wastePct = (100.0 - yieldPct).coerceIn(0.0, 100.0)
        val totalUsableOffcut = run.sheets.sumOf { it.usableOffcutAreaSqMeters }

        return OptimizationCandidate(
            goal = goal.name,
            strategyName = run.strategyName,
            sheets = run.sheets,
            unplacedParts = run.unplacedParts,
            totalFullSheets = run.sheets.count { !it.isOffcut },
            totalOffcutsUsed = run.sheets.count { it.isOffcut },
            totalCutCount = run.totalCutCount,
            totalCutDistanceTicks = run.totalCutDistanceTicks,
            totalStockCostCents = run.sheets.sumOf { it.unitCostCents },
            overallYieldPercent = yieldPct,
            overallWastePercent = wastePct,
            totalUsableOffcutAreaSqMeters = totalUsableOffcut,
            largestUsableOffcutAreaSqMeters = largestUsableOffcut(run),
            solveTimeMs = elapsedMs
        )
    }
}
