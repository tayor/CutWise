package app.cutwise.android.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.cutwise.android.R
import app.cutwise.android.core.model.BlueprintThemeMode
import app.cutwise.android.core.model.CutAxis
import app.cutwise.android.core.model.CutMode
import app.cutwise.android.core.model.CutStep
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.GrainAxis
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.PlacedPart
import app.cutwise.android.core.model.SolutionSheet
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.ui.theme.LocalBlueprintThemeMode
import app.cutwise.android.ui.theme.MonoDimensionSmall
import kotlin.math.min
import java.util.Locale

data class BlueprintOverlayState(
    val showLabelsAndDims: Boolean = true,
    val showGrainArrows: Boolean = true,
    val showEdgeBanding: Boolean = true,
    val showKerfAndTrim: Boolean = true,
    val showOffcutsAndWaste: Boolean = true,
    val showCutLines: Boolean = true
)

private data class CanvasPalette(
    val canvasBg: Color,
    val gridLine: Color,
    val sheetBg: Color,
    val sheetBorder: Color,
    val trimShade: Color,
    val partStroke: Color,
    val textInk: Color,
    val bandingColor: Color,
    val cutLineColor: Color,
    val activeCutColor: Color,
    val usableOffcutHatch: Color,
    val wasteHatch: Color,
    val cutDoneOverlay: Color,
    val activeSubPanelHighlight: Color,
    val dimMask: Color,
    val isHighContrastBlueprint: Boolean
)

/**
 * High-precision interactive Blueprint Canvas supporting both 2D Sheet Goods and 1D Linear Stock.
 * Features pinch-to-zoom (up to 10x), pan, double-tap zoom reset, part hit-testing,
 * toggleable workshop overlays, and active guillotine step highlighting for Cut Mode.
 */
@Composable
fun BlueprintCanvas(
    sheet: SolutionSheet,
    unitSystem: UnitSystem,
    imperialPrecision: ImperialPrecision,
    overlays: BlueprintOverlayState,
    modifier: Modifier = Modifier,
    highlightedPartId: Long? = null,
    activeCutStep: CutStep? = null,
    onPartTapped: ((PlacedPart) -> Unit)? = null
) {
    val themeMode = LocalBlueprintThemeMode.current
    val palette = remember(themeMode) {
        when (themeMode) {
            BlueprintThemeMode.LIGHT_PAPER -> CanvasPalette(
                canvasBg = Color(0xFFEDEAE1),
                gridLine = Color(0xFFDCD7C9),
                sheetBg = Color(0xFFFFFFFF),
                sheetBorder = Color(0xFF0F172A),
                trimShade = Color(0x3394A3B8),
                partStroke = Color(0xFF1E293B),
                textInk = Color(0xFF0F172A),
                bandingColor = Color(0xFFD97706),
                cutLineColor = Color(0xFFDC2626),
                activeCutColor = Color(0xFFEF4444),
                usableOffcutHatch = Color(0xFF15803D),
                wasteHatch = Color(0xFF94A3B8),
                cutDoneOverlay = Color(0x6615803D),
                activeSubPanelHighlight = Color(0x28F59E0B),
                dimMask = Color(0x990F172A),
                isHighContrastBlueprint = false
            )
            BlueprintThemeMode.DARK_WORKSHOP -> CanvasPalette(
                canvasBg = Color(0xFF0C1117),
                gridLine = Color(0xFF1E293B),
                sheetBg = Color(0xFF1E293B),
                sheetBorder = Color(0xFFE2E8F0),
                trimShade = Color(0x4464748B),
                partStroke = Color(0xFF0F172A),
                textInk = Color(0xFF0F172A),
                bandingColor = Color(0xFFF59E0B),
                cutLineColor = Color(0xFFF87171),
                activeCutColor = Color(0xFFFBBF24),
                usableOffcutHatch = Color(0xFF4ADE80),
                wasteHatch = Color(0xFF64748B),
                cutDoneOverlay = Color(0x6622C55E),
                activeSubPanelHighlight = Color(0x33FBBF24),
                dimMask = Color(0xAA020617),
                isHighContrastBlueprint = false
            )
            BlueprintThemeMode.HIGH_CONTRAST_BLUEPRINT -> CanvasPalette(
                canvasBg = Color(0xFF061627),
                gridLine = Color(0xFF123456),
                sheetBg = Color(0xFF0C2744),
                sheetBorder = Color(0xFFFFFFFF),
                trimShade = Color(0x4438BDF8),
                partStroke = Color(0xFFBAE6FD),
                textInk = Color(0xFFFFFFFF),
                bandingColor = Color(0xFFFBBF24),
                cutLineColor = Color(0xFFFBBF24),
                activeCutColor = Color(0xFFFF4D4D),
                usableOffcutHatch = Color(0xFF34D399),
                wasteHatch = Color(0xFF38BDF8),
                cutDoneOverlay = Color(0x5534D399),
                activeSubPanelHighlight = Color(0x33FBBF24),
                dimMask = Color(0xAA030B14),
                isHighContrastBlueprint = true
            )
        }
    }

    var scale by remember(sheet.sheetIndex, sheet.rawWidthTicks, sheet.rawHeightTicks) { mutableFloatStateOf(1f) }
    var panOffset by remember(sheet.sheetIndex, sheet.rawWidthTicks, sheet.rawHeightTicks) { mutableStateOf(Offset.Zero) }
    var lastCanvasSize by remember { mutableStateOf(Size.Zero) }

    val is1D = sheet.cutMode == CutMode.LINEAR_1D.name

    // Helper to compute sheet transform in current viewport
    fun computeTransform(canvasSize: Size): Triple<Float, Float, Float> {
        val pad = 36f
        val availW = (canvasSize.width - pad * 2f).coerceAtLeast(10f)
        val availH = (canvasSize.height - pad * 2f).coerceAtLeast(10f)
        val rawW = sheet.rawWidthTicks.coerceAtLeast(1L).toFloat()
        val rawH = if (is1D) rawW * 0.14f else sheet.rawHeightTicks.coerceAtLeast(1L).toFloat()
        val baseScale = min(availW / rawW, availH / rawH)
        val effScale = baseScale * scale
        val drawW = rawW * effScale
        val drawH = rawH * effScale
        val ox = (canvasSize.width - drawW) / 2f + panOffset.x
        val oy = (canvasSize.height - drawH) / 2f + panOffset.y
        return Triple(effScale, ox, oy)
    }

    Box(
        modifier = modifier
            .background(palette.canvasBg)
            .testTag("blueprint_canvas")
            .pointerInput(sheet.sheetIndex, is1D) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val oldScale = scale
                    val newScale = (scale * zoom).coerceIn(1f, 10f)
                    val scaleRatio = newScale / oldScale
                    scale = newScale
                    if (newScale <= 1.01f) {
                        panOffset = Offset.Zero
                    } else {
                        val center = Offset(lastCanvasSize.width / 2f, lastCanvasSize.height / 2f)
                        val rel = centroid - center - panOffset
                        panOffset = panOffset + pan + rel * (1f - scaleRatio)
                    }
                }
            }
            .pointerInput(sheet.sheetIndex, sheet.placedParts, is1D, onPartTapped) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            panOffset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                    onTap = { tap ->
                        if (onPartTapped == null || lastCanvasSize == Size.Zero) return@detectTapGestures
                        val (effScale, ox, oy) = computeTransform(lastCanvasSize)
                        val rawW = sheet.rawWidthTicks.coerceAtLeast(1L).toFloat()
                        val barDrawH = rawW * 0.14f * effScale
                        val hit = sheet.placedParts.firstOrNull { p ->
                            val left = ox + p.xTicks * effScale
                            val right = left + p.widthTicks * effScale
                            val top = if (is1D) oy else oy + p.yTicks * effScale
                            val bottom = if (is1D) oy + barDrawH else top + p.heightTicks * effScale
                            tap.x in left..right && tap.y in top..bottom
                        }
                        if (hit != null) onPartTapped(hit)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            lastCanvasSize = size
            drawBlueprintGrid(palette.gridLine)

            val (effScale, ox, oy) = computeTransform(size)
            val rawW = sheet.rawWidthTicks.coerceAtLeast(1L).toFloat()
            val drawW = rawW * effScale
            val drawH = if (is1D) rawW * 0.14f * effScale else sheet.rawHeightTicks.coerceAtLeast(1L).toFloat() * effScale

            // 1. Sheet background
            drawRect(
                color = palette.sheetBg,
                topLeft = Offset(ox, oy),
                size = Size(drawW, drawH)
            )

            // 2. Trim zones overlay
            if (overlays.showKerfAndTrim) {
                val tL = sheet.trimLeftTicks * effScale
                val tR = sheet.trimRightTicks * effScale
                val tT = if (is1D) 0f else sheet.trimTopTicks * effScale
                val tB = if (is1D) 0f else sheet.trimBottomTicks * effScale
                if (tL > 0f) drawRect(palette.trimShade, Offset(ox, oy), Size(tL, drawH))
                if (tR > 0f) drawRect(palette.trimShade, Offset(ox + drawW - tR, oy), Size(tR, drawH))
                if (tT > 0f) drawRect(palette.trimShade, Offset(ox, oy), Size(drawW, tT))
                if (tB > 0f) drawRect(palette.trimShade, Offset(ox, oy + drawH - tB), Size(drawW, tB))
            }

            // 3. Remnants (Usable offcuts vs waste)
            if (overlays.showOffcutsAndWaste) {
                for (rem in sheet.remnants) {
                    val rx = ox + rem.xTicks * effScale
                    val ry = if (is1D) oy else oy + rem.yTicks * effScale
                    val rw = rem.widthTicks * effScale
                    val rh = if (is1D) drawH else rem.heightTicks * effScale
                    if (rw > 1f && rh > 1f) {
                        drawHatchedRect(
                            left = rx,
                            top = ry,
                            width = rw,
                            height = rh,
                            hatchColor = if (rem.isUsable) palette.usableOffcutHatch.copy(alpha = 0.45f)
                            else palette.wasteHatch.copy(alpha = 0.35f),
                            crossHatch = !rem.isUsable
                        )
                        if (rem.isUsable && rw > 56f && rh > 24f) {
                            val label = if (is1D) {
                                "OFFCUT ${UnitFormatter.formatCompact(FixedLength(rem.widthTicks), unitSystem, imperialPrecision)}"
                            } else {
                                "OFFCUT ${UnitFormatter.formatCompact(FixedLength(rem.widthTicks), unitSystem, imperialPrecision)}×${UnitFormatter.formatCompact(FixedLength(rem.heightTicks), unitSystem, imperialPrecision)}"
                            }
                            drawCenteredNativeText(
                                text = label,
                                cx = rx + rw / 2f,
                                cy = ry + rh / 2f,
                                color = palette.usableOffcutHatch,
                                textSizePx = (min(rw / 9f, 24f)).coerceIn(14f, 24f),
                                bold = true
                            )
                        }
                    }
                }
            }

            // 4. Placed Parts
            for (part in sheet.placedParts) {
                val px = ox + part.xTicks * effScale
                val py = if (is1D) oy else oy + part.yTicks * effScale
                val pw = part.widthTicks * effScale
                val ph = if (is1D) drawH else part.heightTicks * effScale

                val isHighlighted = highlightedPartId != null && part.partId == highlightedPartId
                val baseFill = if (palette.isHighContrastBlueprint) {
                    if (isHighlighted) Color(0xFF1D4ED8) else Color(0xFF133B63)
                } else {
                    val parsed = runCatching { Color(android.graphics.Color.parseColor(part.colorHex)) }
                        .getOrDefault(Color(0xFFDCEBFA))
                    if (isHighlighted) parsed.copy(alpha = 1f) else parsed
                }

                drawRect(color = baseFill, topLeft = Offset(px, py), size = Size(pw, ph))

                if (part.isCut) {
                    drawRect(color = palette.cutDoneOverlay, topLeft = Offset(px, py), size = Size(pw, ph))
                }

                drawRect(
                    color = if (isHighlighted) palette.bandingColor else palette.partStroke,
                    topLeft = Offset(px, py),
                    size = Size(pw, ph),
                    style = Stroke(width = if (isHighlighted) 4f else 1.8f)
                )

                // Edge banding indicators (dashed accent lines inside banded edges)
                if (overlays.showEdgeBanding && !is1D) {
                    val inset = min(5f, min(pw, ph) * 0.14f)
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
                    if (part.bandTop) {
                        drawLine(palette.bandingColor, Offset(px + inset, py + inset), Offset(px + pw - inset, py + inset), strokeWidth = 3.5f, pathEffect = dashEffect)
                    }
                    if (part.bandBottom) {
                        drawLine(palette.bandingColor, Offset(px + inset, py + ph - inset), Offset(px + pw - inset, py + ph - inset), strokeWidth = 3.5f, pathEffect = dashEffect)
                    }
                    if (part.bandLeft) {
                        drawLine(palette.bandingColor, Offset(px + inset, py + inset), Offset(px + inset, py + ph - inset), strokeWidth = 3.5f, pathEffect = dashEffect)
                    }
                    if (part.bandRight) {
                        drawLine(palette.bandingColor, Offset(px + pw - inset, py + inset), Offset(px + pw - inset, py + ph - inset), strokeWidth = 3.5f, pathEffect = dashEffect)
                    }
                }

                // Grain direction indicator arrow
                if (overlays.showGrainArrows && !is1D && part.grainLocked && pw > 30f && ph > 30f) {
                    val arrowChar = if (part.grainAxis == GrainAxis.ALONG_WIDTH.name) "↔" else "↕"
                    drawCenteredNativeText(
                        text = arrowChar,
                        cx = px + pw - 16f,
                        cy = py + 18f,
                        color = palette.textInk.copy(alpha = 0.65f),
                        textSizePx = 22f,
                        bold = true
                    )
                }

                // Part labels & dimensions (auto-clutter avoidance)
                if (overlays.showLabelsAndDims) {
                    val cx = px + pw / 2f
                    val cy = py + ph / 2f
                    val donePrefix = if (part.isCut) "✓ " else ""
                    if (pw > 78f && ph > 48f) {
                        val dimText = if (is1D) {
                            UnitFormatter.formatCompact(FixedLength(part.widthTicks), unitSystem, imperialPrecision)
                        } else {
                            UnitFormatter.formatCompact(FixedLength(part.widthTicks), unitSystem, imperialPrecision) +
                                " × " + UnitFormatter.formatCompact(FixedLength(part.heightTicks), unitSystem, imperialPrecision)
                        }
                        val labelPx = (min(pw / 8f, ph / 3.2f)).coerceIn(16f, 28f)
                        drawCenteredNativeText(
                            text = "$donePrefix${part.label.take(16)}",
                            cx = cx,
                            cy = cy - labelPx * 0.45f,
                            color = palette.textInk,
                            textSizePx = labelPx,
                            bold = true
                        )
                        drawCenteredNativeText(
                            text = dimText,
                            cx = cx,
                            cy = cy + labelPx * 0.65f,
                            color = palette.textInk.copy(alpha = 0.85f),
                            textSizePx = (labelPx * 0.85f).coerceIn(14f, 24f),
                            bold = false,
                            monospace = true
                        )
                    } else if (pw > 28f && ph > 18f) {
                        drawCenteredNativeText(
                            text = "$donePrefix${part.partCode}",
                            cx = cx,
                            cy = cy + 4f,
                            color = palette.textInk,
                            textSizePx = (min(pw, ph) * 0.45f).coerceIn(13f, 22f),
                            bold = true,
                            monospace = true
                        )
                    }
                }
            }

            // 5. Guillotine / Linear Cut Lines & Numbered Badges
            if (overlays.showCutLines && sheet.cutSteps.isNotEmpty()) {
                val dashCut = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                for (step in sheet.cutSteps) {
                    val isActive = activeCutStep?.stepNumber == step.stepNumber
                    if (activeCutStep != null && !isActive && step.isDone) continue

                    val isRip = step.axis == CutAxis.VERTICAL_RIP.name || step.axis == CutAxis.LINEAR_CUT.name
                    val x1 = if (isRip) ox + step.positionTicks * effScale else ox + step.startTicks * effScale
                    val y1 = if (isRip) (if (is1D) oy else oy + step.startTicks * effScale) else oy + step.positionTicks * effScale
                    val x2 = if (isRip) ox + step.positionTicks * effScale else ox + step.endTicks * effScale
                    val y2 = if (isRip) (if (is1D) oy + drawH else oy + step.endTicks * effScale) else oy + step.positionTicks * effScale

                    val lineColor = when {
                        isActive -> palette.activeCutColor
                        step.isDone -> palette.usableOffcutHatch.copy(alpha = 0.5f)
                        else -> palette.cutLineColor
                    }
                    drawLine(
                        color = lineColor,
                        start = Offset(x1, y1),
                        end = Offset(x2, y2),
                        strokeWidth = if (isActive) 5.5f else 2.2f,
                        pathEffect = if (isActive) null else dashCut
                    )

                    // Numbered cut badge
                    val mx = (x1 + x2) / 2f
                    val my = (y1 + y2) / 2f
                    val badgeRadius = if (isActive) 18f else 13f
                    drawCircle(color = lineColor, radius = badgeRadius, center = Offset(mx, my))
                    drawCenteredNativeText(
                        text = "${step.stepNumber}",
                        cx = mx,
                        cy = my + badgeRadius * 0.35f,
                        color = Color.White,
                        textSizePx = if (isActive) 22f else 16f,
                        bold = true,
                        monospace = true
                    )
                }
            }

            // 6. Active Cut Step Sub-Panel Highlight & Fence Dimension Callout (Workshop Cut Mode)
            if (activeCutStep != null) {
                val subX = ox + activeCutStep.panelXTicks * effScale
                val subY = if (is1D) oy else oy + activeCutStep.panelYTicks * effScale
                val subW = activeCutStep.panelWidthTicks * effScale
                val subH = if (is1D) drawH else activeCutStep.panelHeightTicks * effScale

                // Dim everything outside the active sub-panel
                if (subX > ox) drawRect(palette.dimMask, Offset(ox, oy), Size(subX - ox, drawH))
                if (subX + subW < ox + drawW) drawRect(palette.dimMask, Offset(subX + subW, oy), Size((ox + drawW) - (subX + subW), drawH))
                if (!is1D && subY > oy) drawRect(palette.dimMask, Offset(subX, oy), Size(subW, subY - oy))
                if (!is1D && subY + subH < oy + drawH) drawRect(palette.dimMask, Offset(subX, subY + subH), Size(subW, (oy + drawH) - (subY + subH)))

                // Active sub-panel golden border + highlight
                drawRect(palette.activeSubPanelHighlight, Offset(subX, subY), Size(subW, subH))
                drawRect(palette.activeCutColor, Offset(subX, subY), Size(subW, subH), style = Stroke(width = 4f))

                // Architectural fence arrow from reference edge to cut line
                val isRip = activeCutStep.axis == CutAxis.VERTICAL_RIP.name || activeCutStep.axis == CutAxis.LINEAR_CUT.name
                val fenceLabel = UnitFormatter.format(FixedLength(activeCutStep.fenceMeasureTicks), unitSystem, imperialPrecision)
                if (isRip) {
                    val cutX = ox + activeCutStep.positionTicks * effScale
                    val arrowY = subY + subH * 0.25f
                    drawLine(palette.activeCutColor, Offset(subX, arrowY), Offset(cutX, arrowY), strokeWidth = 4f)
                    drawCenteredNativeText(
                        text = "← $fenceLabel →",
                        cx = (subX + cutX) / 2f,
                        cy = arrowY - 12f,
                        color = palette.activeCutColor,
                        textSizePx = 24f,
                        bold = true,
                        monospace = true
                    )
                } else {
                    val cutY = oy + activeCutStep.positionTicks * effScale
                    val arrowX = subX + subW * 0.25f
                    drawLine(palette.activeCutColor, Offset(arrowX, subY), Offset(arrowX, cutY), strokeWidth = 4f)
                    drawCenteredNativeText(
                        text = "↕ $fenceLabel",
                        cx = arrowX + 46f,
                        cy = (subY + cutY) / 2f,
                        color = palette.activeCutColor,
                        textSizePx = 24f,
                        bold = true,
                        monospace = true
                    )
                }
            }

            // 7. Outer Sheet Border & Overall Dimension Callouts
            drawRect(
                color = palette.sheetBorder,
                topLeft = Offset(ox, oy),
                size = Size(drawW, drawH),
                style = Stroke(width = 3f)
            )
            val widthCallout = UnitFormatter.format(FixedLength(sheet.rawWidthTicks), unitSystem, imperialPrecision)
            drawCenteredNativeText(
                text = widthCallout,
                cx = ox + drawW / 2f,
                cy = oy - 12f,
                color = palette.sheetBorder,
                textSizePx = 24f,
                bold = true,
                monospace = true
            )
            if (!is1D) {
                val heightCallout = UnitFormatter.format(FixedLength(sheet.rawHeightTicks), unitSystem, imperialPrecision)
                drawCenteredNativeText(
                    text = heightCallout,
                    cx = ox + drawW / 2f,
                    cy = oy + drawH + 28f,
                    color = palette.sheetBorder.copy(alpha = 0.8f),
                    textSizePx = 22f,
                    bold = false,
                    monospace = true
                )
            }
        }

        // Zoom indicator & quick reset button
        if (scale > 1.05f) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                Text(
                    text = "${String.format(Locale.US, "%.1f", scale)}×",
                    style = MonoDimensionSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            FilledTonalIconButton(
                onClick = {
                    scale = 1f
                    panOffset = Offset.Zero
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .testTag("reset_zoom_button")
            ) {
                Icon(Icons.Default.CenterFocusStrong, contentDescription = stringResource(R.string.cd_reset_zoom))
            }
        }
    }
}

private fun DrawScope.drawBlueprintGrid(gridColor: Color) {
    val step = 48f
    var x = 0f
    while (x < size.width) {
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += step
    }
}

private fun DrawScope.drawHatchedRect(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    hatchColor: Color,
    crossHatch: Boolean
) {
    clipRect(left = left, top = top, right = left + width, bottom = top + height) {
        val step = if (crossHatch) 14f else 18f
        var d = -height
        while (d < width + height) {
            drawLine(
                color = hatchColor,
                start = Offset(left + d, top + height),
                end = Offset(left + d + height, top),
                strokeWidth = 1.6f
            )
            if (crossHatch) {
                drawLine(
                    color = hatchColor,
                    start = Offset(left + d, top),
                    end = Offset(left + d + height, top + height),
                    strokeWidth = 1.2f
                )
            }
            d += step
        }
    }
}

private fun DrawScope.drawCenteredNativeText(
    text: String,
    cx: Float,
    cy: Float,
    color: Color,
    textSizePx: Float,
    bold: Boolean,
    monospace: Boolean = false
) {
    drawIntoCanvas { canvas ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            this.textSize = textSizePx
            this.textAlign = Paint.Align.CENTER
            this.typeface = Typeface.create(
                if (monospace) Typeface.MONOSPACE else Typeface.SANS_SERIF,
                if (bold) Typeface.BOLD else Typeface.NORMAL
            )
        }
        canvas.nativeCanvas.drawText(text, cx, cy, paint)
    }
}
