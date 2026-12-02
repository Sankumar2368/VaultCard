package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldAccentDeep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Luxury banknote/notary-paper background combining fine currency guilloché wave ribbons,
 * subtle diagonal security micro-lattice, and symmetrical Mandana floral lotus medallions.
 * Paths are pre-built inside drawWithCache for smooth 60/120fps rendering.
 */
@Composable
fun CurrencyMandanaBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val primaryMotif = if (isDark) GoldAccent else GoldAccentDeep
    val secondaryMotif = if (isDark) EmeraldAccent else MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .drawWithCache {
                val width = size.width
                val height = size.height

                // Pre-calculate top & bottom currency guilloché intertwined sine waves
                val topGuillochePaths = buildGuillocheWaves(
                    width = width,
                    baseY = 58.dp.toPx(),
                    amplitude = 14.dp.toPx(),
                    waveCount = 4
                )
                val bottomGuillochePaths = buildGuillocheWaves(
                    width = width,
                    baseY = height - 64.dp.toPx(),
                    amplitude = 14.dp.toPx(),
                    waveCount = 4
                )

                // Pre-calculate tiled Mandana floral lotus medallions in staggered honeycombs
                val spacingX = 164.dp.toPx()
                val spacingY = 164.dp.toPx()
                val outerRadius = 44.dp.toPx()
                val innerRadius = 21.dp.toPx()
                val medallionCenters = mutableListOf<Offset>()
                var row = 0
                var y = spacingY * 0.65f
                while (y < height + outerRadius) {
                    val xOffset = if (row % 2 == 0) spacingX * 0.5f else 0f
                    var x = xOffset
                    while (x < width + outerRadius) {
                        medallionCenters.add(Offset(x, y))
                        x += spacingX
                    }
                    y += spacingY
                    row++
                }

                // Pre-build Mandana lotus petal paths around each center
                val mandanaOuterPaths = medallionCenters.map { center ->
                    buildMandanaFlowerPath(center, outerRadius, petals = 8, innerRatio = 0.42f)
                }
                val mandanaInnerPaths = medallionCenters.map { center ->
                    buildMandanaFlowerPath(
                        center,
                        innerRadius,
                        petals = 8,
                        innerRatio = 0.45f,
                        phaseOffset = (PI / 8.0)
                    )
                }

                // Pre-build subtle corner notary rosette filigree arcs
                val cornerCenters = listOf(
                    Offset(0f, 0f),
                    Offset(width, 0f),
                    Offset(0f, height),
                    Offset(width, height)
                )
                val cornerRosettes = cornerCenters.map { corner ->
                    buildMandanaFlowerPath(corner, 78.dp.toPx(), petals = 16, innerRatio = 0.62f)
                }

                val thinStroke = Stroke(width = 0.85.dp.toPx())
                val fineStroke = Stroke(width = 0.55.dp.toPx())
                val motifAlpha = if (isDark) 0.075f else 0.085f
                val waveAlpha = if (isDark) 0.09f else 0.095f
                val latticeAlpha = if (isDark) 0.032f else 0.038f

                onDrawBehind {
                    // Subtle parchment/obsidian radial vignette for depth
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryMotif.copy(alpha = if (isDark) 0.05f else 0.045f),
                                Color.Transparent
                            ),
                            center = Offset(width * 0.5f, height * 0.28f),
                            radius = maxOf(width, height) * 0.72f
                        )
                    )

                    // Diagonal bond-paper security micro-lattice
                    drawSecurityLattice(
                        stepPx = 38.dp.toPx(),
                        color = primaryMotif.copy(alpha = latticeAlpha),
                        strokeWidth = 0.5.dp.toPx()
                    )

                    // Currency guilloché wave ribbons (top & bottom)
                    topGuillochePaths.forEachIndexed { idx, path ->
                        val c = if (idx % 2 == 0) primaryMotif else secondaryMotif
                        drawPath(path = path, color = c.copy(alpha = waveAlpha), style = fineStroke)
                    }
                    bottomGuillochePaths.forEachIndexed { idx, path ->
                        val c = if (idx % 2 == 0) primaryMotif else secondaryMotif
                        drawPath(path = path, color = c.copy(alpha = waveAlpha), style = fineStroke)
                    }

                    // Mandana floral lotus medallions + concentric notary rings
                    medallionCenters.forEachIndexed { idx, center ->
                        drawPath(
                            path = mandanaOuterPaths[idx],
                            color = primaryMotif.copy(alpha = motifAlpha),
                            style = thinStroke
                        )
                        drawPath(
                            path = mandanaInnerPaths[idx],
                            color = secondaryMotif.copy(alpha = motifAlpha * 0.85f),
                            style = fineStroke
                        )
                        drawCircle(
                            color = primaryMotif.copy(alpha = motifAlpha * 0.7f),
                            radius = outerRadius * 1.12f,
                            center = center,
                            style = fineStroke
                        )
                        drawCircle(
                            color = primaryMotif.copy(alpha = motifAlpha * 1.1f),
                            radius = 3.dp.toPx(),
                            center = center
                        )
                    }

                    // Corner notary filigree rosettes
                    cornerRosettes.forEach { rosette ->
                        drawPath(
                            path = rosette,
                            color = primaryMotif.copy(alpha = motifAlpha * 1.25f),
                            style = thinStroke
                        )
                    }
                }
            },
        content = content
    )
}

private fun DrawScope.drawSecurityLattice(
    stepPx: Float,
    color: Color,
    strokeWidth: Float
) {
    val maxDim = size.width + size.height
    var offset = -size.height
    while (offset < maxDim) {
        drawLine(
            color = color,
            start = Offset(offset, 0f),
            end = Offset(offset + size.height, size.height),
            strokeWidth = strokeWidth
        )
        drawLine(
            color = color,
            start = Offset(offset, size.height),
            end = Offset(offset + size.height, 0f),
            strokeWidth = strokeWidth
        )
        offset += stepPx
    }
}

private fun buildGuillocheWaves(
    width: Float,
    baseY: Float,
    amplitude: Float,
    waveCount: Int
): List<Path> {
    if (width <= 0f) return emptyList()
    val step = 6f
    return (0 until waveCount).map { index ->
        val phase = index * (PI / waveCount.toDouble())
        val freq = (2.0 * PI) / (width * 0.42)
        val verticalShift = (index - waveCount / 2f) * (amplitude * 0.24f)
        Path().apply {
            var x = 0f
            var started = false
            while (x <= width + step) {
                val primaryWave = sin(x * freq + phase) * amplitude
                val harmonic = cos(x * freq * 2.5 - phase) * (amplitude * 0.28)
                val y = (baseY + verticalShift + primaryWave + harmonic).toFloat()
                if (!started) {
                    moveTo(x, y)
                    started = true
                } else {
                    lineTo(x, y)
                }
                x += step
            }
        }
    }
}

/**
 * Generates a symmetrical Mandana floral lotus rosette with curved pointed petals
 * inspired by traditional bond-paper medallions and Rajasthani Mandana geometry.
 */
private fun buildMandanaFlowerPath(
    center: Offset,
    radius: Float,
    petals: Int,
    innerRatio: Float,
    phaseOffset: Double = 0.0
): Path {
    val path = Path()
    val step = (2.0 * PI) / petals
    val innerR = radius * innerRatio

    for (i in 0 until petals) {
        val startAngle = i * step + phaseOffset
        val midAngle = startAngle + step * 0.5
        val endAngle = startAngle + step

        val pStart = Offset(
            x = center.x + (cos(startAngle) * innerR).toFloat(),
            y = center.y + (sin(startAngle) * innerR).toFloat()
        )
        val pTip = Offset(
            x = center.x + (cos(midAngle) * radius).toFloat(),
            y = center.y + (sin(midAngle) * radius).toFloat()
        )
        val pEnd = Offset(
            x = center.x + (cos(endAngle) * innerR).toFloat(),
            y = center.y + (sin(endAngle) * innerR).toFloat()
        )

        val ctrl1Angle = startAngle + step * 0.22
        val ctrl2Angle = startAngle + step * 0.78
        val ctrlR = radius * 0.92f
        val ctrl1 = Offset(
            x = center.x + (cos(ctrl1Angle) * ctrlR).toFloat(),
            y = center.y + (sin(ctrl1Angle) * ctrlR).toFloat()
        )
        val ctrl2 = Offset(
            x = center.x + (cos(ctrl2Angle) * ctrlR).toFloat(),
            y = center.y + (sin(ctrl2Angle) * ctrlR).toFloat()
        )

        if (i == 0) {
            path.moveTo(pStart.x, pStart.y)
        }
        path.quadraticTo(ctrl1.x, ctrl1.y, pTip.x, pTip.y)
        path.quadraticTo(ctrl2.x, ctrl2.y, pEnd.x, pEnd.y)
    }
    path.close()
    return path
}
