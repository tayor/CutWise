package app.cutwise.android

import app.cutwise.android.core.model.CutAxis
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutTopology
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.OffcutInventoryItem
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.ScrapPolicy
import app.cutwise.android.core.model.SolutionSheet
import app.cutwise.android.core.model.StockItem
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.core.solver.CutWiseOptimizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Verifies all 6 mandatory mathematical invariants from PRD Section 11.1:
 * 1. Zero Overlap & Kerf Separation
 * 2. Bounds & Trim Containment
 * 3. Grain Orientation Lock Compliance
 * 4. Conservation of Parts
 * 5. Guillotine Cut-Tree Validity (no cut bisects a placed part)
 * 6. 1D Linear Capacity & Exact Kerf Invariant
 */
class CutWiseSolverInvariantTest {

    private val optimizer = CutWiseOptimizer()

    @Test
    fun exactFlushFitRequiresZeroOuterKerf() = runTest {
        val group = MaterialGroup(
            id = 1L,
            projectId = 1L,
            name = "Flush Test",
            cutMode = CutMode.SHEET_2D,
            kerfTicks = FixedLength.fromMm(3.2).ticks,
            trimLeftTicks = FixedLength.fromMm(10).ticks,
            trimRightTicks = FixedLength.fromMm(10).ticks,
            trimTopTicks = FixedLength.fromMm(10).ticks,
            trimBottomTicks = FixedLength.fromMm(10).ticks,
            topology = CutTopology.GUILLOTINE
        )
        // Trimmed usable area is 1200 x 2420 mm
        val stock = StockItem(
            id = 1L,
            materialGroupId = 1L,
            label = "Full Sheet",
            widthTicks = FixedLength.fromMm(1220).ticks,
            heightTicks = FixedLength.fromMm(2440).ticks,
            quantity = 1,
            applyTrim = true
        )
        val flushPart = PartItem(
            id = 1L,
            materialGroupId = 1L,
            label = "Exact Flush Panel",
            widthTicks = FixedLength.fromMm(1200).ticks,
            heightTicks = FixedLength.fromMm(2420).ticks,
            quantity = 1,
            grainLock = GrainLock.ALONG_HEIGHT
        )

        val sol = optimizer.optimize(group, listOf(flushPart), listOf(stock), emptyList(), UnitSystem.MM, ImperialPrecision.SIXTEENTH)
        val cand = sol.activeCandidate!!
        assertEquals(0, cand.unplacedParts.size)
        assertEquals(1, cand.sheets.size)
        assertEquals(1, cand.sheets.first().placedParts.size)
        assertEquals(0, cand.sheets.first().cutSteps.size) // Exact flush fit emits 0 internal cuts!
    }

    @Test
    fun scrapFirstPrioritizesMatchingWorkshopOffcuts() = runTest {
        val group = MaterialGroup(
            id = 2L,
            projectId = 1L,
            name = "Birch 18mm",
            materialKey = "Birch Plywood",
            cutMode = CutMode.SHEET_2D,
            kerfTicks = FixedLength.fromMm(3.0).ticks,
            useOffcutInventory = true,
            scrapPolicy = ScrapPolicy.SCRAPS_FIRST
        )
        val stock = StockItem(
            id = 1L, materialGroupId = 2L, label = "Full Sheet",
            widthTicks = FixedLength.fromMm(1220).ticks, heightTicks = FixedLength.fromMm(2440).ticks,
            quantity = null, unitCostCents = 9000L
        )
        val offcut = OffcutInventoryItem(
            id = 99L, code = "SCR-001", materialKey = "Birch Plywood",
            thicknessTicks = group.thicknessTicks, cutMode = CutMode.SHEET_2D,
            widthTicks = FixedLength.fromMm(650).ticks, heightTicks = FixedLength.fromMm(800).ticks,
            quantity = 1
        )
        val part = PartItem(
            id = 1L, materialGroupId = 2L, label = "Small Shelf",
            widthTicks = FixedLength.fromMm(500).ticks, heightTicks = FixedLength.fromMm(600).ticks,
            quantity = 1
        )

        val sol = optimizer.optimize(group, listOf(part), listOf(stock), listOf(offcut), UnitSystem.MM, ImperialPrecision.SIXTEENTH)
        val cand = sol.activeCandidate!!
        assertEquals(0, cand.totalFullSheets)
        assertEquals(1, cand.totalOffcutsUsed)
        assertTrue(cand.sheets.first().isOffcut)
        assertEquals("SCR-001", cand.sheets.first().offcutCode)
    }

    @Test
    fun fuzzTest2DGuillotineAndFreeformInvariants() = runTest {
        val rng = Random(20261202)
        val kerfOptions = listOf(0.0, 0.15, 3.2, 6.0)

        for (trial in 1..40) {
            val topology = if (trial % 3 == 0) CutTopology.FREEFORM else CutTopology.GUILLOTINE
            val kerfMm = kerfOptions[trial % kerfOptions.size]
            val trimMm = if (trial % 2 == 0) 10.0 else 0.0
            val kerfTicks = FixedLength.fromMm(kerfMm).ticks
            val trimTicks = FixedLength.fromMm(trimMm).ticks

            val group = MaterialGroup(
                id = trial.toLong(),
                projectId = 1L,
                name = "Fuzz $trial",
                cutMode = CutMode.SHEET_2D,
                kerfTicks = kerfTicks,
                trimLeftTicks = trimTicks,
                trimRightTicks = trimTicks,
                trimTopTicks = trimTicks,
                trimBottomTicks = trimTicks,
                topology = topology
            )
            val stock = StockItem(
                id = 1L,
                materialGroupId = group.id,
                label = "Sheet",
                widthTicks = FixedLength.fromMm(1220).ticks,
                heightTicks = FixedLength.fromMm(2440).ticks,
                quantity = null,
                grainAxis = if (trial % 2 == 0) GrainAxis.ALONG_HEIGHT else GrainAxis.NONE,
                applyTrim = true
            )

            val partCount = rng.nextInt(5, 18)
            val parts = (1..partCount).map { idx ->
                val grain = when (idx % 4) {
                    0 -> GrainLock.ALONG_HEIGHT
                    1 -> GrainLock.ALONG_WIDTH
                    else -> GrainLock.NONE
                }
                PartItem(
                    id = idx.toLong(),
                    materialGroupId = group.id,
                    label = "P$idx",
                    widthTicks = FixedLength.fromMm(rng.nextInt(80, 620)).ticks,
                    heightTicks = FixedLength.fromMm(rng.nextInt(80, 900)).ticks,
                    quantity = rng.nextInt(1, 4),
                    grainLock = grain
                )
            }

            val sol = optimizer.optimize(group, parts, listOf(stock), emptyList(), UnitSystem.MM, ImperialPrecision.SIXTEENTH)
            val cand = sol.activeCandidate!!

            // Invariant 4: Conservation of parts
            val requestedTotal = parts.sumOf { it.quantity }
            val placedTotal = cand.sheets.sumOf { it.placedParts.size }
            val unplacedTotal = cand.unplacedParts.sumOf { it.count }
            assertEquals("Conservation failed on trial $trial", requestedTotal, placedTotal + unplacedTotal)

            val partsById = parts.associateBy { it.id }

            for (sheet in cand.sheets) {
                assert2DSheetInvariants(sheet, kerfTicks, partsById, topology == CutTopology.GUILLOTINE)
            }
        }
    }

    @Test
    fun fuzzTest1DLinearCapacityAndKerfInvariants() = runTest {
        val rng = Random(998877)
        val kerfs = listOf(0.0, 2.2, 3.2)

        for (trial in 1..30) {
            val kerfTicks = FixedLength.fromMm(kerfs[trial % kerfs.size]).ticks
            val trimTicks = FixedLength.fromMm(15).ticks
            val group = MaterialGroup(
                id = trial.toLong(),
                projectId = 1L,
                name = "Linear $trial",
                cutMode = CutMode.LINEAR_1D,
                kerfTicks = kerfTicks,
                trimLeftTicks = trimTicks,
                trimRightTicks = trimTicks
            )
            val stock = StockItem(
                id = 1L, materialGroupId = group.id, label = "2400mm Bar",
                widthTicks = FixedLength.fromMm(2400).ticks, heightTicks = 1L,
                quantity = null, applyTrim = true
            )
            val parts = (1..rng.nextInt(4, 14)).map { idx ->
                PartItem(
                    id = idx.toLong(),
                    materialGroupId = group.id,
                    label = "BarPart $idx",
                    widthTicks = FixedLength.fromMm(rng.nextInt(150, 1400)).ticks,
                    heightTicks = 1L,
                    quantity = rng.nextInt(1, 5)
                )
            }

            val sol = optimizer.optimize(group, parts, listOf(stock), emptyList(), UnitSystem.MM, ImperialPrecision.SIXTEENTH)
            val cand = sol.activeCandidate!!

            val requested = parts.sumOf { it.quantity }
            val placed = cand.sheets.sumOf { it.placedParts.size }
            val unplaced = cand.unplacedParts.sumOf { it.count }
            assertEquals(requested, placed + unplaced)

            for (bar in cand.sheets) {
                val usableLen = bar.rawWidthTicks - bar.trimLeftTicks - bar.trimRightTicks
                val n = bar.placedParts.size
                val sumPieces = bar.placedParts.sumOf { it.widthTicks }
                val minOccupied = sumPieces + (n - 1L).coerceAtLeast(0L) * kerfTicks
                assertTrue("1D capacity exceeded", minOccupied <= usableLen)

                // Check ordering, bounds, and kerf separation between consecutive pieces
                val sortedPieces = bar.placedParts.sortedBy { it.xTicks }
                for (i in sortedPieces.indices) {
                    val p = sortedPieces[i]
                    assertTrue(p.xTicks >= bar.trimLeftTicks)
                    assertTrue(p.xTicks + p.widthTicks <= bar.rawWidthTicks - bar.trimRightTicks)
                    if (i > 0) {
                        val prev = sortedPieces[i - 1]
                        assertTrue(prev.xTicks + prev.widthTicks + kerfTicks <= p.xTicks)
                    }
                }
            }
        }
    }

    private fun assert2DSheetInvariants(
        sheet: SolutionSheet,
        kerf: Long,
        partsById: Map<Long, PartItem>,
        verifyGuillotineCuts: Boolean
    ) {
        val minX = sheet.trimLeftTicks
        val maxX = sheet.rawWidthTicks - sheet.trimRightTicks
        val minY = sheet.trimTopTicks
        val maxY = sheet.rawHeightTicks - sheet.trimBottomTicks

        // Invariant 2 & 3: Bounds & Grain Orientation
        for (p in sheet.placedParts) {
            assertTrue("Left bound violated", p.xTicks >= minX)
            assertTrue("Top bound violated", p.yTicks >= minY)
            assertTrue("Right bound violated", p.xTicks + p.widthTicks <= maxX)
            assertTrue("Bottom bound violated", p.yTicks + p.heightTicks <= maxY)

            val orig = partsById[p.partId]
            if (orig != null && orig.grainLock != GrainLock.NONE) {
                val stockGrain = GrainAxis.valueOf(sheet.grainAxis)
                val expectRotated = when (orig.grainLock) {
                    GrainLock.ALONG_HEIGHT -> stockGrain == GrainAxis.ALONG_WIDTH
                    GrainLock.ALONG_WIDTH -> stockGrain == GrainAxis.ALONG_HEIGHT
                    GrainLock.NONE -> p.rotated
                }
                assertEquals("Grain orientation violated for ${p.label}", expectRotated, p.rotated)
            }
        }

        // Invariant 1: Zero Overlap & Kerf Separation between every pair of placed parts
        val list = sheet.placedParts
        for (i in list.indices) {
            for (j in i + 1 until list.size) {
                val a = list[i]
                val b = list[j]
                val sepLeft = a.xTicks + a.widthTicks + kerf <= b.xTicks
                val sepRight = b.xTicks + b.widthTicks + kerf <= a.xTicks
                val sepTop = a.yTicks + a.heightTicks + kerf <= b.yTicks
                val sepBottom = b.yTicks + b.heightTicks + kerf <= a.yTicks
                assertTrue(
                    "Overlap or missing kerf between ${a.instanceId} and ${b.instanceId}",
                    sepLeft || sepRight || sepTop || sepBottom
                )
            }
        }

        // Invariant 5: No Guillotine Cut Line ever bisects a placed part
        if (verifyGuillotineCuts) {
            for (step in sheet.cutSteps) {
                val isRip = step.axis == CutAxis.VERTICAL_RIP.name
                for (p in sheet.placedParts) {
                    if (isRip) {
                        val cutX = step.positionTicks
                        val yOverlap = p.yTicks < step.endTicks && (p.yTicks + p.heightTicks) > step.startTicks
                        if (yOverlap) {
                            val bisects = cutX > p.xTicks && cutX < p.xTicks + p.widthTicks
                            assertTrue("Rip cut #${step.stepNumber} bisects part ${p.label}", !bisects)
                        }
                    } else {
                        val cutY = step.positionTicks
                        val xOverlap = p.xTicks < step.endTicks && (p.xTicks + p.widthTicks) > step.startTicks
                        if (xOverlap) {
                            val bisects = cutY > p.yTicks && cutY < p.yTicks + p.heightTicks
                            assertTrue("Crosscut #${step.stepNumber} bisects part ${p.label}", !bisects)
                        }
                    }
                }
            }
        }
    }
}
