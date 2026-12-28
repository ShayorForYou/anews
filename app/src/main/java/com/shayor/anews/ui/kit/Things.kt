package com.shayor.anews.ui.kit

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The things on the menu: solid and in two colours, without any outline. Each is a body with [marks] in the main colour on
 * it, on a grid of 32.
 */
enum class Thing(internal val body: Path, internal val marks: Path) {
    House(
        Path().apply { box(7.5f, 13f, 24.5f, 28f, 3f); roof() },
        Path().apply { roof(); box(13f, 19.5f, 19f, 28f, 2.4f, foot = 0.4f) },
    ),
    Calendar(
        Path().apply { box(4.5f, 6.5f, 27.5f, 28f, 5f); box(9.2f, 3.5f, 12.6f, 9f, 1.7f); box(19.4f, 3.5f, 22.8f, 9f, 1.7f) },
        Path().apply {
            box(4.5f, 9.5f, 27.5f, 14f, 0f)
            for (x in listOf(8.6f, 14.1f, 19.6f)) box(x, 17f, x + 3.8f, 20f, 1f)
            for (x in listOf(8.6f, 14.1f)) box(x, 22f, x + 3.8f, 25f, 1f)
        },
    ),
    Books(
        Path().apply { box(2.8f, 5f, 10.6f, 28f, 2f); box(12.4f, 8f, 19.4f, 28f, 2f); leaning(21.6f, 9.4f, 26.8f, 8f, 31f, 26.2f, 25.8f, 27.6f) },
        Path().apply { box(2.8f, 5f, 10.6f, 28f, 2f); box(12.4f, 11.5f, 19.4f, 14f, 0f); box(12.4f, 22.5f, 19.4f, 25f, 0f); leaning(21.6f, 12.7f, 28.3f, 10.9f, 29.2f, 14.8f, 22.5f, 16.6f) },
    ),
    Gear(
        Path().apply {
            // Eight blunt teeth around a wheel.
            for (i in 0 until 32) {
                val far = if (i % 4 < 2) 13f else 9.6f
                val a = (i + if (i % 4 == 0 || i % 4 == 2) 0.12f else -0.12f) * 2 * PI.toFloat() / 32 - 0.1f
                val x = 16f + cos(a) * far
                val y = 16f + sin(a) * far
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        },
        Path().apply { addOval(Rect(Offset(16f, 16f), 5f)) },
    ),
}

private fun Path.box(left: Float, top: Float, right: Float, bottom: Float, r: Float, foot: Float = r) =
    addRoundRect(RoundRect(Rect(left, top, right, bottom), CornerRadius(r), CornerRadius(r), CornerRadius(foot), CornerRadius(foot)))

private fun Path.roof() { moveTo(16f, 4f); lineTo(29.5f, 15.4f); lineTo(2.5f, 15.4f); close() }

private fun Path.leaning(vararg at: Float) { moveTo(at[0], at[1]); for (i in 2 until at.size step 2) lineTo(at[i], at[i + 1]); close() }

/** Draws [thing] in its colours as far as it is [lit], and with a [dot] on its corner for what is new. */
@Composable
internal fun MenuGlyph(thing: Thing, modifier: Modifier, lit: () -> Float, dot: () -> Float) = Spacer(modifier.drawWithCache {
    val soft = Stroke(1.2f, join = StrokeJoin.Round)
    onDrawBehind {
        val t = lit()
        // At rest they lie back in the water; the chosen one stands dark on the ball.
        val body = lerp(lerp(Color.White, Sea.Water, 0.28f), Sea.Water, t)
        val marks = lerp(lerp(Sea.Ball, Sea.Water, 0.36f), lerp(Sea.Water, Color.White, 0.42f), t)
        scale(size.minDimension / 32f, Offset.Zero) {
            drawPath(thing.body, body)
            drawPath(thing.body, body, style = soft) // rounds the corners off
            drawPath(thing.marks, marks)
            drawPath(thing.marks, marks, style = soft) // or the body would show as a line around them
            val shown = dot()
            if (shown > 0.01f) {
                drawCircle(Sea.Water, 6.6f * shown, Offset(27f, 5f))
                drawCircle(Sea.Foam, 4.4f * shown, Offset(27f, 5f))
            }
        }
    }
})
