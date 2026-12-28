package com.shayor.anews.ui.kit

import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Drawn once into a picture and shown from there, for what is costly to draw and seldom changes. Nothing may reach over its bounds. */
internal fun Modifier.baked(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

/** The ground of a screen: one calm colour, a touch lighter at the top. */
@Composable
fun Backdrop(modifier: Modifier = Modifier) = Spacer(modifier.fillMaxSize().drawWithCache {
    val ground = Brush.verticalGradient(0f to lerp(Tone.Base[1], Tone.Base[0], 0.4f), 0.5f to Tone.Base[1])
    onDrawBehind { drawRect(ground) }
})

/** The flat, solid ground of cards and panels, without any line around it. */
fun Modifier.card(shape: Shape = Shapes.Card): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    onDrawBehind { drawOutline(outline, Tone.Card) }
}

/** A frame around a picture that can be chosen. It takes on the accent as [at] goes to 1. */
fun Modifier.frame(shape: Shape, at: () -> Float): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    onDrawBehind {
        drawOutline(outline, Tone.Hair)
        if (at() > 0f) drawOutline(outline, Tone.Syrup, at().coerceAtMost(1f))
    }
}

fun Modifier.panel(shape: Shape = Shapes.Panel): Modifier = card(shape)

/** A solid piece that lies on the glass. */
@Composable
fun Modifier.tile(shape: Shape, lift: Dp = 5.dp, color: Color = Tone.Raised): Modifier =
    shadow(lift, shape, ambientColor = Tone.Shade.copy(alpha = 0.35f), spotColor = Tone.Shade.copy(alpha = 0.35f)).background(color, shape)

/** The surface of the bars that float over the page. */
@Composable
fun Modifier.floating(shape: Shape): Modifier =
    shadow(18.dp, shape, ambientColor = Tone.Shade.copy(alpha = 0.45f), spotColor = Tone.Shade.copy(alpha = 0.45f)).background(Tone.Card, shape)

/** Keeps the clock and battery readable over whatever scrolls beneath them. */
@Composable
fun TopFade(height: Dp) = Spacer(Modifier.fillMaxWidth().height(height).drawBehind {
    val color = Tone.Base[0]
    drawAcross(Brush.verticalGradient(0f to color.copy(alpha = 0.92f), 0.6f to color.copy(alpha = 0.7f), 1f to color.copy(alpha = 0f)))
})

/** On wide screens the page is a column in the middle, but what fades at its edge has to reach the sides of the screen. */
fun DrawScope.drawAcross(brush: Brush, alpha: Float = 1f) = drawRect(brush, Offset(-size.width, 0f), Size(size.width * 3, size.height), alpha)
