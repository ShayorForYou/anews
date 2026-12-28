package com.shayor.anews.ui.kit

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Makes this path a body of liquid from its surface at [y] down to [bottom]. The surface is a wave of the height [swell] that
 * moves with [phase]. Something that floats at [weightAt] presses it down by [dip].
 */
internal fun Path.pour(width: Float, bottom: Float, y: Float, swell: Float, length: Float, phase: Float, weightAt: Float = 0f, dip: Float = 0f, spread: Float = 1f) {
    rewind()
    val steps = (width / 9f).toInt().coerceIn(12, 260)
    moveTo(0f, bottom)
    for (i in 0..steps) {
        val x = width * i / steps
        val away = (x - weightAt) / spread
        lineTo(x, y + swell * sin(x / length * 2 * PI.toFloat() + phase) + if (dip == 0f) 0f else dip * exp(-away * away))
    }
    lineTo(width, bottom)
    close()
}

/**
 * A vessel of [shape] that is filled up to [level], from nothing to one. All three are read while drawing, so a level can rise
 * without anything being composed or laid out.
 */
fun Modifier.soda(shape: Shape, glass: () -> Color, liquid: () -> Brush, phase: () -> Float = { 0f }, level: () -> Float): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val inside = Path().apply { addOutline(outline) }
    val wave = Path()
    val swell = (size.height * 0.05f).coerceAtMost(5.dp.toPx())
    onDrawBehind {
        val t = level()
        if (t >= 1f) return@onDrawBehind drawOutline(outline, liquid())
        drawOutline(outline, glass())
        if (t <= 0f) return@onDrawBehind
        wave.pour(size.width, size.height, size.height * (1 - t), swell, size.width.coerceAtMost(180.dp.toPx()), phase())
        clipPath(inside) { drawPath(wave, liquid()) }
    }
}
