package com.shayor.anews.ui.kit

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/** The water of the menu, the ball in it, and what is written on them. */
internal object Sea {
    val Water get() = Tone.colours.sea[0]
    val Deep get() = lerp(Tone.colours.sea[0], Tone.colours.sea[1], 0.75f)
    val Foam get() = lerp(Tone.colours.light, Color.White, 0.55f)
    val Ball get() = Tone.colours.light
}

/**
 * A small pool that floats over the page, from [top] down, on a lip of [lip]. A ball lies at [x], and the water swells over the edge around it as far
 * as it is [out]; at 0 it is wholly under. The swell is painted once, and moving it is only a matter of sliding and pressing that picture.
 */
internal fun Modifier.pool(top: Dp, lip: Dp, x: (Float) -> Float, out: () -> Float): Modifier = drawWithCache {
    val edge = top.toPx()
    val foot = lip.toPx()
    val half = 35.dp.toPx()
    val high = top.toPx()
    val swell = ImageBitmap(ceil(half * 2).toInt().coerceAtLeast(1), ceil(high).toInt().coerceAtLeast(1), ImageBitmapConfig.Alpha8).also { picture ->
        Canvas(picture).drawPath(Path().apply {
            moveTo(0f, high)
            cubicTo(half * 0.42f, high, half * 0.38f, 0f, half, 0f)
            cubicTo(half * 1.62f, 0f, half * 1.58f, high, half * 2, high)
            close()
        }, Paint())
    }
    val scales = ShaderBrush(ImageShader(scales(13.dp.toPx().toInt().coerceAtLeast(4)), TileMode.Repeated, TileMode.Repeated))
    val round = CornerRadius(22.dp.toPx())
    val ball = 22.dp.toPx()
    val body = Size(size.width, size.height - edge - foot)
    onDrawBehind {
        val at = x(size.width)
        val t = out()
        drawRoundRect(Sea.Deep, Offset(0f, edge + foot), body, round)
        drawRoundRect(Sea.Water, Offset(0f, edge), body, round)
        translate(0f, edge) { drawRoundRect(scales, Offset.Zero, body, round, alpha = 0.08f) }
        // A hair lower than the edge, so that no seam shows.
        if (t > 0.01f) scale(1f, t, Offset(0f, edge + 1f)) { drawImage(swell, Offset(at - half, 1f), colorFilter = ColorFilter.tint(Sea.Water)) }
        val middle = Offset(at, edge + 4.dp.toPx() + (1f - t) * 22.dp.toPx())
        // It is pressed flat a little on its way.
        scale(1f + 0.12f * (1f - t), 1f - 0.3f * (1f - t), middle) { drawCircle(Sea.Ball, ball, middle) }
    }
}

/** One piece of the pattern of overlapping scales that stands for the sea, seigaiha, each of the radius [r]. */
private fun scales(r: Int): ImageBitmap = ImageBitmap(r * 2, r).also { picture ->
    val canvas = Canvas(picture)
    val line = Paint().apply { color = Color.White; style = PaintingStyle.Stroke; strokeWidth = r * 0.09f }
    val clear = Paint().apply { blendMode = BlendMode.Clear }
    // From the back row to the front one, each covering the feet of the one behind it.
    for (row in 0..3) {
        val y = r * (0.5f * row + 0.5f)
        for (i in -1..2) {
            val center = Offset(r * (2f * i + if (row % 2 == 0) 0f else 1f), y)
            canvas.drawCircle(center, r.toFloat(), clear)
            for (part in listOf(0.94f, 0.64f, 0.34f)) canvas.drawCircle(center, r * part, line)
        }
    }
}
