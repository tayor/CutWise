package app.cutwise.android.core.database

import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.DimensionParser
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainLock
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.PartColorPalette
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@JsonClass(generateAdapter = true)
data class CutWiseBackupBundle(
    val formatVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val projects: List<BackupProject> = emptyList(),
    val offcuts: List<BackupOffcut> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackupProject(
    val name: String,
    val notes: String = "",
    val unitSystem: String,
    val imperialPrecision: String,
    val currencySymbol: String,
    val taxPercent: Double,
    val isArchived: Boolean = false,
    val groups: List<BackupMaterialGroup> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackupMaterialGroup(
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
    val parts: List<BackupPart> = emptyList(),
    val stocks: List<BackupStock> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackupPart(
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

@JsonClass(generateAdapter = true)
data class BackupStock(
    val label: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int?,
    val unitCostCents: Long,
    val grainAxis: String,
    val applyTrim: Boolean
)

@JsonClass(generateAdapter = true)
data class BackupOffcut(
    val code: String,
    val materialKey: String,
    val thicknessTicks: Long,
    val cutMode: String,
    val widthTicks: Long,
    val heightTicks: Long,
    val quantity: Int,
    val grainAxis: String,
    val locationNote: String
)

object CutWiseJson {
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    val backupAdapter = moshi.adapter(CutWiseBackupBundle::class.java).indent("  ")
    val solutionAdapter = moshi.adapter(app.cutwise.android.core.model.MaterialGroupSolution::class.java)
}

/**
 * Standard CSV codec for importing/exporting cut lists from spreadsheets, SketchUp CutList, or FreeCAD.
 * Columns: Label,Width,Height,Quantity,Grain,BandTop,BandBottom,BandLeft,BandRight
 */
object CsvPartsCodec {

    fun exportCsv(
        parts: List<PartItem>,
        cutMode: CutMode,
        unitSystem: UnitSystem,
        precision: ImperialPrecision
    ): String {
        val sb = StringBuilder()
        if (cutMode == CutMode.SHEET_2D) {
            sb.appendLine("Label,Width,Height,Quantity,Grain,BandTop,BandBottom,BandLeft,BandRight")
            parts.forEach { p ->
                val w = UnitFormatter.format(p.width, unitSystem, precision, includeUnitSuffix = false)
                val h = UnitFormatter.format(p.height, unitSystem, precision, includeUnitSuffix = false)
                sb.appendLine(
                    "${escapeCsv(p.label)},${escapeCsv(w)},${escapeCsv(h)},${p.quantity},${p.grainLock.name},${p.bandTop},${p.bandBottom},${p.bandLeft},${p.bandRight}"
                )
            }
        } else {
            sb.appendLine("Label,Length,Quantity,AngleNote")
            parts.forEach { p ->
                val len = UnitFormatter.format(p.width, unitSystem, precision, includeUnitSuffix = false)
                sb.appendLine("${escapeCsv(p.label)},${escapeCsv(len)},${p.quantity},${escapeCsv(p.angleNote)}")
            }
        }
        return sb.toString()
    }

    fun importCsv(
        csvText: String,
        materialGroupId: Long,
        cutMode: CutMode,
        defaultUnit: UnitSystem,
        existingCount: Int
    ): List<PartItem> {
        val lines = csvText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val imported = mutableListOf<PartItem>()
        var colorIdx = existingCount

        for ((lineIndex, line) in lines.withIndex()) {
            val cols = parseCsvLine(line)
            if (cols.size < 2) continue
            // Skip header row
            if (lineIndex == 0 && (cols[0].equals("label", true) || cols[0].equals("name", true) || cols[1].equals("width", true) || cols[1].equals("length", true))) {
                continue
            }

            if (cutMode == CutMode.SHEET_2D) {
                if (cols.size < 3) continue
                val label = cols[0].ifBlank { "Part ${colorIdx + 1}" }
                val w = DimensionParser.parseOrNull(cols[1], defaultUnit) ?: continue
                val h = DimensionParser.parseOrNull(cols[2], defaultUnit) ?: continue
                if (!w.isPositive || !h.isPositive) continue
                val qty = cols.getOrNull(3)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val grain = cols.getOrNull(4)?.trim()?.uppercase()?.let { raw ->
                    when {
                        raw.contains("HEIGHT") || raw.contains("LENGTH") || raw == "Y" || raw == "YES" || raw == "TRUE" -> GrainLock.ALONG_HEIGHT
                        raw.contains("WIDTH") || raw == "X" -> GrainLock.ALONG_WIDTH
                        else -> GrainLock.NONE
                    }
                } ?: GrainLock.NONE
                val bTop = cols.getOrNull(5).toCsvBool()
                val bBottom = cols.getOrNull(6).toCsvBool()
                val bLeft = cols.getOrNull(7).toCsvBool()
                val bRight = cols.getOrNull(8).toCsvBool()

                imported.add(
                    PartItem(
                        materialGroupId = materialGroupId,
                        label = label,
                        widthTicks = w.ticks,
                        heightTicks = h.ticks,
                        quantity = qty,
                        grainLock = grain,
                        bandTop = bTop,
                        bandBottom = bBottom,
                        bandLeft = bLeft,
                        bandRight = bRight,
                        colorHex = PartColorPalette.colorForIndex(colorIdx++),
                        enabled = true
                    )
                )
            } else {
                val label = cols[0].ifBlank { "Piece ${colorIdx + 1}" }
                val len = DimensionParser.parseOrNull(cols[1], defaultUnit) ?: continue
                if (!len.isPositive) continue
                val qty = cols.getOrNull(2)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val angle = cols.getOrNull(3)?.trim().orEmpty()
                imported.add(
                    PartItem(
                        materialGroupId = materialGroupId,
                        label = label,
                        widthTicks = len.ticks,
                        heightTicks = FixedLength.fromMm(100).ticks,
                        quantity = qty,
                        colorHex = PartColorPalette.colorForIndex(colorIdx++),
                        enabled = true,
                        angleNote = angle
                    )
                )
            }
        }
        return imported
    }

    private fun String?.toCsvBool(): Boolean {
        val v = this?.trim()?.lowercase() ?: return false
        return v == "true" || v == "1" || v == "yes" || v == "y"
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inQuotes) {
                if (c == '"' && i + 1 < line.length && line[i + 1] == '"') {
                    sb.append('"')
                    i++
                } else if (c == '"') {
                    inQuotes = false
                } else {
                    sb.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        result.add(sb.toString().trim())
                        sb.clear()
                    }
                    else -> sb.append(c)
                }
            }
            i++
        }
        result.add(sb.toString().trim())
        return result
    }
}
