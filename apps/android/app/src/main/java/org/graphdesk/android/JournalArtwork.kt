package org.graphdesk.android

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Exact date-card artwork geometry and palette from
 * design/journal-prototype/original/app.js (art()).
 * Hue-rotated variants are cached because past date cards reuse a small set of hue angles.
 */
private val JournalDateArtVectors = HashMap<Int, ImageVector>()

private fun journalDateArtVector(hueDegrees: Float): ImageVector {
    val key = (((hueDegrees % 360f) + 360f) % 360f).roundToInt() % 360
    synchronized(JournalDateArtVectors) {
        JournalDateArtVectors[key]?.let { return it }
    }
    fun tint(argb: Long) = SolidColor(journalHueRotate(Color(argb), hueDegrees))
    val builder = ImageVector.Builder(
        defaultWidth = 430.dp,
        defaultHeight = 100.dp,
        viewportWidth = 430f,
        viewportHeight = 100f,
    )
    builder.addPath(
        pathData = addPathNodes("M293,39 a23,23 0 1 1 46,0 a23,23 0 1 1 -46,0 Z"),
        fill = tint(0xFFFFCE80),
    )
    builder.addPath(
        pathData = addPathNodes(
            "M175,32 q8,-5 15,-3 q12,-19 26,-2 q10,-2 18,5 " +
                "M346,19 q8,-6 14,-4 q9,-14 21,-1 q8,-2 14,5",
        ),
        fill = tint(0xFFF3FBEC),
    )
    builder.addPath(
        pathData = addPathNodes("M0,100 Q85,79 175,66 L239,36 265,47 278,44 322,60 383,25 430,39 V100 Z"),
        fill = tint(0xFFB5DFCD),
    )
    builder.addPath(
        pathData = addPathNodes("M65,100 L177,56 258,72 298,55 326,58 392,36 430,52 V100 Z"),
        fill = tint(0xFF8DCAB6),
    )
    builder.addPath(
        pathData = addPathNodes("M80,100 Q165,54 244,78 T430,44 V100 Z"),
        fill = tint(0xFF5CAF9D),
    )
    builder.addPath(
        pathData = addPathNodes("M106,100 Q258,96 320,73 T430,53 V100 Z"),
        fill = tint(0xFF309184),
    )
    for (i in 0 until 41) {
        val x = 160.0 + i * 7.0
        val y = 102.0 - (x - 160.0) * 0.098 + 6.0 * sin(x / 37.0)
        val height = (10.0 + 16.0 * sin(i * 9.0).pow(2)) * (x / 290.0)
        val scale = (height / 30.0).toFloat()
        builder.addGroup(
            scaleX = scale,
            scaleY = scale,
            translationX = x.toFloat(),
            translationY = y.toFloat(),
        )
        builder.addPath(
            pathData = addPathNodes("M0,-30 l-5,13 h2 l-5,10 h3 l-5,8 H10 L5,-7 h3 l-5,-10 h2 Z"),
            fill = tint(0xFF176E65),
        )
        builder.clearGroup()
    }
    builder.addPath(
        pathData = addPathNodes("M125,100 Q360,90 430,62 V100 Z"),
        fill = tint(0xFF176E65),
    )
    builder.addPath(
        pathData = addPathNodes(
            "M248,18 q5,0 7,4 q2,-5 7,-6 M273,29 q4,0 5,3 q2,-4 6,-4 M222,13 q4,0 5,3 q1,-4 5,-4",
        ),
        fill = null,
        stroke = tint(0xFF246559),
        strokeLineWidth = 1.6f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
    val vector = builder.build()
    synchronized(JournalDateArtVectors) { JournalDateArtVectors[key] = vector }
    return vector
}

@Composable
internal fun JournalDateArtwork(
    modifier: Modifier = Modifier,
    mobile: Boolean = false,
    hueDegrees: Float = 0f,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val hueKey = (((hueDegrees % 360f) + 360f) % 360f).roundToInt() % 360
    val vector = remember(hueKey) { journalDateArtVector(hueDegrees) }
    val painter = rememberVectorPainter(vector)
    Image(
        painter = painter,
        contentDescription = null,
        modifier = modifier
            .graphicsLayer {
                scaleX = if (rtl) -1f else 1f
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val mask = Brush.horizontalGradient(
                    (if (mobile) 0.04f else 0f) to Color.Transparent,
                    (if (mobile) 0.46f else 0.36f) to Color.Black,
                    1f to Color.Black,
                    startX = 0f,
                    endX = size.width,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = mask, blendMode = BlendMode.DstIn)
                }
            },
        contentScale = ContentScale.Crop,
        // SVG preserveAspectRatio="xMaxYMid": anchor to the right before the RTL mirror above.
        alignment = BiasAbsoluteAlignment(1f, 0f),
    )
}
