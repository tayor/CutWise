package app.cutwise.android.core.pdf

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import app.cutwise.android.core.model.CutAxis
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.MaterialGroupSolution
import app.cutwise.android.core.model.PaperSize
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.ProjectCostSummary
import app.cutwise.android.core.model.SolutionSheet
import app.cutwise.android.core.model.UnitFormatter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

data class PdfExportOptions(
    val paperSize: PaperSize = PaperSize.A4,
    val inkSaver: Boolean = true,
    val includeSummary: Boolean = true,
    val includeDiagrams: Boolean = true,
    val includeCutTables: Boolean = true,
    val includePartsChecklist: Boolean = true
)

class WorkshopPdfGenerator {

    fun generateToStream(
        project: Project,
        groups: List<MaterialGroup>,
        partsByGroup: Map<Long, List<PartItem>>,
        solutionsByGroup: Map<Long, MaterialGroupSolution>,
        costSummary: ProjectCostSummary,
        options: PdfExportOptions,
        outputStream: OutputStream
    ) {
        val doc = buildPdfDocument(project, groups, partsByGroup, solutionsByGroup, costSummary, options)
        try {
            doc.writeTo(outputStream)
        } finally {
            doc.close()
        }
    }

    fun generateAndCreateShareIntent(
        context: Context,
        project: Project,
        groups: List<MaterialGroup>,
        partsByGroup: Map<Long, List<PartItem>>,
        solutionsByGroup: Map<Long, MaterialGroupSolution>,
        costSummary: ProjectCostSummary,
        options: PdfExportOptions
    ): Intent {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "CutWise_Plan" }
        val file = File(exportDir, "${safeName}_CutSheet.pdf")
        FileOutputStream(file).use { out ->
            generateToStream(project, groups, partsByGroup, solutionsByGroup, costSummary, options, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${project.name} — CutWise Workshop Plan")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildPdfDocument(
        project: Project,
        groups: List<MaterialGroup>,
        partsByGroup: Map<Long, List<PartItem>>,
        solutionsByGroup: Map<Long, MaterialGroupSolution>,
        costSummary: ProjectCostSummary,
        options: PdfExportOptions
    ): PdfDocument {
        val doc = PdfDocument()
        val pageW = options.paperSize.widthPt
        val pageH = options.paperSize.heightPt
        var pageNum = 1

        // Page 1: Cover, Shopping List, Edge Banding & Summary
        if (options.includeSummary) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create()
            val page = doc.startPage(pageInfo)
            drawSummaryPage(page.canvas, pageW.toFloat(), pageH.toFloat(), project, groups, solutionsByGroup, costSummary, options)
            doc.finishPage(page)
        }

        // Pages 2..N: Sheet Diagrams & Numbered Cut Tables
        if (options.includeDiagrams) {
            for (group in groups) {
                val cand = solutionsByGroup[group.id]?.activeCandidate ?: continue
                if (group.cutMode == CutMode.SHEET_2D) {
                    cand.sheets.forEach { sheet ->
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create()
                        val page = doc.startPage(pageInfo)
                        draw2DSheetPage(page.canvas, pageW.toFloat(), pageH.toFloat(), project, group, sheet, options)
                        doc.finishPage(page)
                    }
                } else {
                    // Group up to 5 linear bars per page
                    cand.sheets.chunked(5).forEachIndexed { chunkIdx, bars ->
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create()
                        val page = doc.startPage(pageInfo)
                        draw1DBarsPage(page.canvas, pageW.toFloat(), pageH.toFloat(), project, group, bars, chunkIdx + 1, options)
                        doc.finishPage(page)
                    }
                }
            }
        }

        // Parts Checklist Page(s)
        if (options.includePartsChecklist) {
            val allRows = groups.flatMap { g ->
                partsByGroup[g.id].orEmpty().filter { it.enabled }.map { g to it }
            }
            if (allRows.isNotEmpty()) {
                allRows.chunked(26).forEachIndexed { idx, chunk ->
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create()
                    val page = doc.startPage(pageInfo)
                    drawPartsChecklistPage(page.canvas, pageW.toFloat(), pageH.toFloat(), project, chunk, idx + 1, options)
                    doc.finishPage(page)
                }
            }
        }

        // Guarantee at least 1 page
        if (pageNum == 1) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
            val page = doc.startPage(pageInfo)
            drawSummaryPage(page.canvas, pageW.toFloat(), pageH.toFloat(), project, groups, solutionsByGroup, costSummary, options)
            doc.finishPage(page)
        }

        return doc
    }

    private fun drawSummaryPage(
        canvas: Canvas,
        w: Float,
        h: Float,
        project: Project,
        groups: List<MaterialGroup>,
        solutionsByGroup: Map<Long, MaterialGroupSolution>,
        costSummary: ProjectCostSummary,
        options: PdfExportOptions
    ) {
        val margin = 36f
        var y = margin + 16f
        val ink = Color.parseColor("#111827")
        val muted = Color.parseColor("#4B5563")
        val accent = if (options.inkSaver) ink else Color.parseColor("#0F3D66")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 10f
            typeface = Typeface.SANS_SERIF
        }
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 9.5f
            typeface = Typeface.SANS_SERIF
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 0.8f
        }

        // Header
        canvas.drawText(project.name, margin, y, titlePaint)
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val rightMeta = "CutWise Workshop Plan  |  $dateStr  |  Units: ${project.unitSystem.shortLabel}"
        canvas.drawText(rightMeta, margin, y + 16f, subPaint)
        y += 28f
        canvas.drawLine(margin, y, w - margin, y, Paint().apply { color = accent; strokeWidth = 1.6f })
        y += 22f

        // Material Group Efficiency Overview
        canvas.drawText("MATERIAL SUMMARY", margin, y, headPaint)
        y += 16f
        for (g in groups) {
            val cand = solutionsByGroup[g.id]?.activeCandidate
            val summaryText = if (cand != null) {
                "${g.name} (${g.materialKey}, ${UnitFormatter.format(g.thickness, project.unitSystem, project.imperialPrecision)}) — " +
                    "${cand.totalFullSheets} full, ${cand.totalOffcutsUsed} offcuts | " +
                    "Yield ${String.format(Locale.US, "%.1f", cand.overallYieldPercent)}% | Waste ${String.format(Locale.US, "%.1f", cand.overallWastePercent)}% | ${cand.totalCutCount} cuts"
            } else {
                "${g.name} — Not optimized yet"
            }
            canvas.drawText(summaryText, margin, y, bodyPaint)
            y += 15f
        }

        y += 14f
        canvas.drawText("SHOPPING LIST & STOCK REQUIREMENTS", margin, y, headPaint)
        y += 14f

        // Table header
        canvas.drawLine(margin, y, w - margin, y, linePaint)
        y += 13f
        canvas.drawText("Material / Item", margin, y, headPaint.apply { textSize = 9f })
        canvas.drawText("Dimensions", margin + 210f, y, headPaint)
        canvas.drawText("Qty", margin + 350f, y, headPaint)
        canvas.drawText("Unit", margin + 395f, y, headPaint)
        canvas.drawText("Total", margin + 455f, y, headPaint)
        y += 6f
        canvas.drawLine(margin, y, w - margin, y, linePaint)
        y += 14f

        if (costSummary.shoppingLines.isEmpty()) {
            canvas.drawText("Run optimization to populate stock requirements.", margin, y, subPaint)
            y += 16f
        } else {
            for (line in costSummary.shoppingLines) {
                val tag = if (line.isOffcutReused) "[OFFCUT] " else ""
                canvas.drawText("$tag${line.itemLabel}".take(34), margin, y, bodyPaint)
                canvas.drawText(line.dimensionSummary, margin + 210f, y, monoPaint)
                canvas.drawText("${line.quantity}", margin + 350f, y, monoPaint)
                canvas.drawText(
                    if (line.isOffcutReused) "Scrap" else UnitFormatter.formatCurrency(line.unitCostCents, project.currencySymbol),
                    margin + 395f, y, monoPaint
                )
                canvas.drawText(
                    UnitFormatter.formatCurrency(line.totalCostCents, project.currencySymbol),
                    margin + 455f, y, monoPaint
                )
                y += 15f
            }
        }

        if (costSummary.edgeBandingLines.isNotEmpty()) {
            y += 12f
            canvas.drawText("EDGE BANDING TOTALS", margin, y, headPaint.apply { textSize = 11f })
            y += 15f
            for (eb in costSummary.edgeBandingLines) {
                val netStr = UnitFormatter.formatLinearTotal(FixedLength(eb.netLengthTicks), project.unitSystem)
                val totalStr = UnitFormatter.formatLinearTotal(FixedLength(eb.totalWithOverageTicks), project.unitSystem)
                val costStr = UnitFormatter.formatCurrency(eb.estimatedCostCents, project.currencySymbol)
                canvas.drawText(
                    "${eb.label}: Net $netStr + ${eb.overagePercent}% overage = $totalStr ($costStr)",
                    margin, y, bodyPaint
                )
                y += 15f
            }
        }

        y += 16f
        canvas.drawLine(margin, y, w - margin, y, linePaint)
        y += 16f
        canvas.drawText("Subtotal: ${UnitFormatter.formatCurrency(costSummary.subtotalCents, project.currencySymbol)}", margin + 320f, y, monoPaint)
        if (costSummary.taxPercent > 0.0) {
            y += 14f
            canvas.drawText("Tax (${String.format(Locale.US, "%.1f", costSummary.taxPercent)}%): ${UnitFormatter.formatCurrency(costSummary.taxCents, project.currencySymbol)}", margin + 320f, y, monoPaint)
        }
        y += 18f
        canvas.drawText(
            "Estimated Total: ${UnitFormatter.formatCurrency(costSummary.grandTotalCents, project.currencySymbol)}",
            margin + 320f, y,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                textSize = 12f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
        )

        // Footer
        canvas.drawText("Generated offline by CutWise — Zero-telemetry workshop cut optimizer", margin, h - 22f, subPaint)
    }

    private fun draw2DSheetPage(
        canvas: Canvas,
        w: Float,
        h: Float,
        project: Project,
        group: MaterialGroup,
        sheet: SolutionSheet,
        options: PdfExportOptions
    ) {
        val margin = 32f
        val ink = Color.parseColor("#111827")
        val accent = if (options.inkSaver) ink else Color.parseColor("#0F3D66")
        val cutColor = if (options.inkSaver) Color.parseColor("#111827") else Color.parseColor("#DC2626")

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 8.5f
            typeface = Typeface.MONOSPACE
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4B5563")
            textSize = 9f
        }

        val sheetDims = UnitFormatter.formatDimensions2D(
            FixedLength(sheet.rawWidthTicks),
            FixedLength(sheet.rawHeightTicks),
            project.unitSystem,
            project.imperialPrecision
        )
        val badge = if (sheet.isOffcut) "[OFFCUT ${sheet.offcutCode.orEmpty()}]" else "Sheet #${sheet.sheetIndex + 1}"
        canvas.drawText("${group.name} — $badge: ${sheet.sourceName}", margin, margin + 12f, headPaint)
        canvas.drawText(
            "Size: $sheetDims  |  Kerf: ${UnitFormatter.format(group.kerf, project.unitSystem, project.imperialPrecision)}  |  Yield: ${String.format(Locale.US, "%.1f", sheet.yieldPercent)}%  |  Parts: ${sheet.placedParts.size}",
            margin, margin + 26f, subPaint
        )

        // Reserve diagram box (top ~55% of page if cut table included, else ~82%)
        val hasCutTable = options.includeCutTables && sheet.cutSteps.isNotEmpty()
        val diagramTop = margin + 40f
        val diagramHeight = if (hasCutTable) (h - diagramTop - margin) * 0.56f else (h - diagramTop - margin - 24f)
        val diagramWidth = w - 2f * margin

        val scaleX = diagramWidth / sheet.rawWidthTicks.coerceAtLeast(1L).toFloat()
        val scaleY = diagramHeight / sheet.rawHeightTicks.coerceAtLeast(1L).toFloat()
        val scale = min(scaleX, scaleY)

        val drawW = sheet.rawWidthTicks * scale
        val drawH = sheet.rawHeightTicks * scale
        val ox = margin + (diagramWidth - drawW) / 2f
        val oy = diagramTop + (diagramHeight - drawH) / 2f

        // Outer sheet background & border
        val sheetRect = RectF(ox, oy, ox + drawW, oy + drawH)
        canvas.drawRect(sheetRect, Paint().apply {
            color = if (options.inkSaver) Color.WHITE else Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        })
        canvas.drawRect(sheetRect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        })

        // Draw remnants (diagonal hatch for usable offcuts)
        val hatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 0.6f
        }
        for (rem in sheet.remnants) {
            val rLeft = ox + rem.xTicks * scale
            val rTop = oy + rem.yTicks * scale
            val rRight = rLeft + rem.widthTicks * scale
            val rBottom = rTop + rem.heightTicks * scale
            val remRect = RectF(rLeft, rTop, rRight, rBottom)

            canvas.save()
            canvas.clipRect(remRect)
            val step = if (rem.isUsable) 8f else 5f
            var d = -remRect.height()
            while (d < remRect.width() + remRect.height()) {
                canvas.drawLine(rLeft + d, rBottom, rLeft + d + remRect.height(), rTop, hatchPaint)
                d += step
            }
            canvas.restore()

            if (rem.isUsable && remRect.width() > 42f && remRect.height() > 18f) {
                val dimStr = UnitFormatter.formatCompact(FixedLength(rem.widthTicks), project.unitSystem, project.imperialPrecision) +
                    "×" + UnitFormatter.formatCompact(FixedLength(rem.heightTicks), project.unitSystem, project.imperialPrecision)
                canvas.drawText("OFFCUT $dimStr", rLeft + 3f, rTop + 11f, Paint(monoPaint).apply { textSize = 6.5f; color = Color.parseColor("#475569") })
            }
        }

        // Draw placed parts
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val bandingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (options.inkSaver) ink else Color.parseColor("#D97706")
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            pathEffect = DashPathEffect(floatArrayOf(4f, 2.5f), 0f)
        }

        for (part in sheet.placedParts) {
            val left = ox + part.xTicks * scale
            val top = oy + part.yTicks * scale
            val right = left + part.widthTicks * scale
            val bottom = top + part.heightTicks * scale
            val rect = RectF(left, top, right, bottom)

            val fillColor = if (options.inkSaver) Color.parseColor("#F3F4F6")
            else runCatching { Color.parseColor(part.colorHex) }.getOrDefault(Color.parseColor("#DCEBFA"))

            canvas.drawRect(rect, Paint().apply { color = fillColor; style = Paint.Style.FILL })
            canvas.drawRect(rect, borderPaint)

            // Edge banding markers inset by 2.5pt
            val inset = 2.5f
            if (part.bandTop) canvas.drawLine(left + inset, top + inset, right - inset, top + inset, bandingPaint)
            if (part.bandBottom) canvas.drawLine(left + inset, bottom - inset, right - inset, bottom - inset, bandingPaint)
            if (part.bandLeft) canvas.drawLine(left + inset, top + inset, left + inset, bottom - inset, bandingPaint)
            if (part.bandRight) canvas.drawLine(right - inset, top + inset, right - inset, bottom - inset, bandingPaint)

            // Labels inside part if readable
            val pw = rect.width()
            val ph = rect.height()
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink
                textAlign = Paint.Align.CENTER
                textSize = when {
                    pw > 70f && ph > 30f -> 8.5f
                    pw > 40f && ph > 18f -> 7f
                    else -> 5.5f
                }
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val cx = rect.centerX()
            val cy = rect.centerY()
            if (pw > 38f && ph > 24f) {
                val title = part.label.take(14)
                val dimStr = UnitFormatter.formatCompact(FixedLength(part.widthTicks), project.unitSystem, project.imperialPrecision) +
                    "×" + UnitFormatter.formatCompact(FixedLength(part.heightTicks), project.unitSystem, project.imperialPrecision)
                canvas.drawText(title, cx, cy - 1f, labelPaint)
                canvas.drawText(dimStr, cx, cy + 9f, Paint(monoPaint).apply { textAlign = Paint.Align.CENTER; textSize = (labelPaint.textSize - 1f).coerceAtLeast(5.5f) })
            } else if (pw > 16f && ph > 10f) {
                canvas.drawText(part.partCode, cx, cy + 2f, labelPaint)
            }
        }

        // Draw numbered guillotine cut lines
        val cutLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cutColor
            strokeWidth = 1.0f
            pathEffect = DashPathEffect(floatArrayOf(5f, 3f), 0f)
        }
        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cutColor; style = Paint.Style.FILL }
        val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 6.5f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        for (step in sheet.cutSteps) {
            val isRip = step.axis == CutAxis.VERTICAL_RIP.name
            val x1 = if (isRip) ox + step.positionTicks * scale else ox + step.startTicks * scale
            val y1 = if (isRip) oy + step.startTicks * scale else oy + step.positionTicks * scale
            val x2 = if (isRip) ox + step.positionTicks * scale else ox + step.endTicks * scale
            val y2 = if (isRip) oy + step.endTicks * scale else oy + step.positionTicks * scale
            canvas.drawLine(x1, y1, x2, y2, cutLinePaint)

            val mx = (x1 + x2) / 2f
            val my = (y1 + y2) / 2f
            canvas.drawCircle(mx, my, 6f, badgeBg)
            canvas.drawText("${step.stepNumber}", mx, my + 2.3f, badgeText)
        }

        // Step-by-Step Cut Sequence Table below diagram
        if (hasCutTable) {
            var ty = diagramTop + diagramHeight + 22f
            canvas.drawText("STEP-BY-STEP GUILLOTINE CUT SEQUENCE", margin, ty, Paint(headPaint).apply { textSize = 10f })
            ty += 12f
            val colHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                textSize = 8f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText("#", margin, ty, colHeader)
            canvas.drawText("Cut Type", margin + 28f, ty, colHeader)
            canvas.drawText("Sub-Panel Size", margin + 110f, ty, colHeader)
            canvas.drawText("Fence Measure", margin + 235f, ty, colHeader)
            canvas.drawText("Instruction", margin + 335f, ty, colHeader)
            ty += 4f
            canvas.drawLine(margin, ty, w - margin, ty, Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 0.7f })
            ty += 11f

            val rowPaint = Paint(monoPaint).apply { textSize = 7.8f }
            val maxRows = ((h - margin - 18f - ty) / 12.5f).toInt().coerceAtLeast(1)
            sheet.cutSteps.take(maxRows).forEach { step ->
                val axisName = if (step.axis == CutAxis.VERTICAL_RIP.name) "Rip (|)" else "Crosscut (—)"
                val subDim = UnitFormatter.formatCompact(FixedLength(step.panelWidthTicks), project.unitSystem, project.imperialPrecision) +
                    " × " + UnitFormatter.formatCompact(FixedLength(step.panelHeightTicks), project.unitSystem, project.imperialPrecision)
                val fenceStr = UnitFormatter.format(FixedLength(step.fenceMeasureTicks), project.unitSystem, project.imperialPrecision)
                canvas.drawText("${step.stepNumber}", margin, ty, rowPaint)
                canvas.drawText(axisName, margin + 28f, ty, rowPaint)
                canvas.drawText(subDim, margin + 110f, ty, rowPaint)
                canvas.drawText(fenceStr, margin + 235f, ty, rowPaint)
                canvas.drawText(step.description.take(36), margin + 335f, ty, Paint(subPaint).apply { textSize = 7.8f; color = ink })
                ty += 12.5f
            }
            if (sheet.cutSteps.size > maxRows) {
                canvas.drawText("... +${sheet.cutSteps.size - maxRows} additional cuts (view full interactive sequence in CutWise Cut Mode)", margin, ty + 2f, subPaint)
            }
        }

        // Legend footer
        canvas.drawText("Legend: Dashed interior border = Edge Banding  |  Diagonal hatch = Reusable Offcut", margin, h - 16f, subPaint)
    }

    private fun draw1DBarsPage(
        canvas: Canvas,
        w: Float,
        h: Float,
        project: Project,
        group: MaterialGroup,
        bars: List<SolutionSheet>,
        pageIndex: Int,
        options: PdfExportOptions
    ) {
        val margin = 34f
        val ink = Color.parseColor("#111827")
        val accent = if (options.inkSaver) ink else Color.parseColor("#0F3D66")
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 8.5f
            typeface = Typeface.MONOSPACE
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4B5563")
            textSize = 9f
        }

        var y = margin + 14f
        canvas.drawText("${group.name} — 1D Linear Cut Plan (Page $pageIndex)", margin, y, headPaint)
        y += 16f
        canvas.drawText("Kerf: ${UnitFormatter.format(group.kerf, project.unitSystem, project.imperialPrecision)}", margin, y, subPaint)
        y += 24f

        val barDrawWidth = w - 2f * margin
        val barH = 38f

        for (bar in bars) {
            val totalLenStr = UnitFormatter.format(FixedLength(bar.rawWidthTicks), project.unitSystem, project.imperialPrecision)
            val tag = if (bar.isOffcut) "[OFFCUT ${bar.offcutCode.orEmpty()}]" else "Bar #${bar.sheetIndex + 1}"
            canvas.drawText("$tag: ${bar.sourceName} ($totalLenStr) — Yield ${String.format(Locale.US, "%.1f", bar.yieldPercent)}%", margin, y, Paint(headPaint).apply { textSize = 10f })
            y += 10f

            val scale = barDrawWidth / bar.rawWidthTicks.coerceAtLeast(1L).toFloat()
            canvas.drawRect(margin, y, margin + barDrawWidth, y + barH, Paint().apply { color = Color.parseColor("#F1F5F9"); style = Paint.Style.FILL })
            canvas.drawRect(margin, y, margin + barDrawWidth, y + barH, Paint().apply { color = ink; style = Paint.Style.STROKE; strokeWidth = 1.1f })

            for (piece in bar.placedParts) {
                val left = margin + piece.xTicks * scale
                val right = left + piece.widthTicks * scale
                val fill = if (options.inkSaver) Color.parseColor("#E5E7EB")
                else runCatching { Color.parseColor(piece.colorHex) }.getOrDefault(Color.parseColor("#DCEBFA"))
                canvas.drawRect(left, y, right, y + barH, Paint().apply { color = fill; style = Paint.Style.FILL })
                canvas.drawRect(left, y, right, y + barH, Paint().apply { color = ink; style = Paint.Style.STROKE; strokeWidth = 0.8f })

                if (right - left > 32f) {
                    val cx = (left + right) / 2f
                    val lenLabel = UnitFormatter.formatCompact(FixedLength(piece.widthTicks), project.unitSystem, project.imperialPrecision)
                    canvas.drawText(piece.label.take(10), cx, y + 16f, Paint(monoPaint).apply { textAlign = Paint.Align.CENTER; textSize = 7.5f })
                    canvas.drawText(lenLabel, cx, y + 29f, Paint(monoPaint).apply { textAlign = Paint.Align.CENTER; textSize = 7.5f; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) })
                }
            }

            // Remnant label
            bar.remnants.firstOrNull()?.let { rem ->
                val rl = margin + rem.xTicks * scale
                val rr = rl + rem.widthTicks * scale
                if (rr - rl > 28f) {
                    val remStr = UnitFormatter.formatCompact(FixedLength(rem.widthTicks), project.unitSystem, project.imperialPrecision)
                    canvas.drawText(
                        if (rem.isUsable) "Offcut $remStr" else remStr,
                        (rl + rr) / 2f, y + 22f,
                        Paint(subPaint).apply { textAlign = Paint.Align.CENTER; textSize = 7f }
                    )
                }
            }

            y += barH + 14f
            // Compact piece sequence text below bar
            val seq = bar.placedParts.joinToString("  |  ") { p ->
                "${p.label}: ${UnitFormatter.formatCompact(FixedLength(p.widthTicks), project.unitSystem, project.imperialPrecision)}"
            }
            canvas.drawText(seq.take(105), margin, y, Paint(monoPaint).apply { textSize = 7.5f })
            y += 28f
        }
    }

    private fun drawPartsChecklistPage(
        canvas: Canvas,
        w: Float,
        h: Float,
        project: Project,
        rows: List<Pair<MaterialGroup, PartItem>>,
        pageIndex: Int,
        options: PdfExportOptions
    ) {
        val margin = 34f
        val ink = Color.parseColor("#111827")
        val accent = if (options.inkSaver) ink else Color.parseColor("#0F3D66")
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 8.5f
            typeface = Typeface.MONOSPACE
        }

        var y = margin + 14f
        canvas.drawText("${project.name} — Workshop Parts Checklist (Page $pageIndex)", margin, y, headPaint)
        y += 20f

        val colPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("[ ]", margin, y, colPaint)
        canvas.drawText("Material", margin + 26f, y, colPaint)
        canvas.drawText("Part Label", margin + 130f, y, colPaint)
        canvas.drawText("Cut Size", margin + 270f, y, colPaint)
        canvas.drawText("Qty", margin + 395f, y, colPaint)
        canvas.drawText("Notes / Banding", margin + 430f, y, colPaint)
        y += 5f
        canvas.drawLine(margin, y, w - margin, y, Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 0.8f })
        y += 16f

        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.STROKE; strokeWidth = 0.9f }
        for ((group, part) in rows) {
            canvas.drawRect(margin + 2f, y - 8f, margin + 11f, y + 1f, boxPaint)
            canvas.drawText(group.name.take(16), margin + 26f, y, monoPaint)
            canvas.drawText(part.label.take(22), margin + 130f, y, monoPaint)
            val dim = if (group.cutMode == CutMode.SHEET_2D) {
                UnitFormatter.formatDimensions2D(
                    part.effectiveCutWidth(group),
                    part.effectiveCutHeight(group),
                    project.unitSystem,
                    project.imperialPrecision
                )
            } else {
                UnitFormatter.format(part.width, project.unitSystem, project.imperialPrecision)
            }
            canvas.drawText(dim, margin + 270f, y, monoPaint)
            canvas.drawText("${part.quantity}", margin + 395f, y, monoPaint)
            val notes = buildString {
                if (part.bandedEdgeCount > 0) append("Band:${part.bandedEdgeCount}E ")
                if (part.grainLock.name != "NONE") append("GrainLock ")
                if (part.angleNote.isNotBlank()) append(part.angleNote)
            }.trim()
            canvas.drawText(notes.take(22), margin + 430f, y, monoPaint)
            y += 22f
        }
    }
}
