package com.shayor.anews.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import com.shayor.anews.R
import kotlin.math.PI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

/** How a refresh went, in a few words. */
data class Refreshed(val text: String, val ok: Boolean = true)

/**
 * The whole course of one pull, from the finger to the page sliding back. A single coroutine runs it from start to end, so
 * the page always returns, however long loading takes and whatever comes of it.
 */
@Stable
private class Puller(private val limit: Float, private val rest: Float, private val scope: CoroutineScope, private val haptic: HapticFeedback, private val load: suspend () -> Refreshed) : NestedScrollConnection {
    var pull by mutableFloatStateOf(0f)
        private set
    private val settle = Animatable(0f)
    var loading by mutableStateOf(false)
        private set
    /** Set while the outcome is shown. */
    var outcome by mutableStateOf<Refreshed?>(null)
        private set
    private var armed = false
    private var running = false

    val shift get() = maxOf(pull, settle.value)
    /** How far the pull has come towards letting go. */
    val drawn get() = if (loading || outcome != null) 1f else (shift / limit).coerceIn(0f, 1f)
    val shown get() = (shift / rest).coerceIn(0f, 1f)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (pull <= 0f || available.y >= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
        val used = available.y.coerceAtLeast(-pull)
        pull += used
        arm()
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0 || source != NestedScrollSource.UserInput || running) return Offset.Zero
        pull += available.y * 0.5f / (1 + pull / limit)
        arm()
        return Offset(0f, available.y)
    }

    private fun arm() {
        if (pull >= limit == armed) return
        armed = !armed
        if (armed) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull <= 0f) return Velocity.Zero
        val from = pull
        val go = armed
        armed = false
        if (go) running = true
        scope.launch {
            settle.snapTo(from)
            pull = 0f
            if (go) refresh() else settle.animateTo(0f, Motion.settle())
        }
        return available
    }

    private suspend fun refresh() {
        try {
            loading = true
            scope.launch { settle.animateTo(rest, Motion.soft()) }
            val began = System.nanoTime()
            val result = load()
            delay(900 - (System.nanoTime() - began) / 1_000_000) // a flicker would look like a fault
            outcome = result
            loading = false
            haptic.performHapticFeedback(if (result.ok) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            delay(1300)
            settle.animateTo(0f, Motion.settle())
        } finally {
            loading = false
            outcome = null
            running = false
        }
    }
}

/**
 * Pulling the page down lets the fox of the app look out from behind it. It rises with the finger, glances about while loading, and
 * its face tells how it went, beside a few words. The page is only moved on its layer, never laid out again, so it follows the
 * finger exactly. [content] is told how far it has been moved, in pixels, to be read while drawing.
 */
@Composable
fun PullToRefresh(onRefresh: suspend () -> Refreshed, top: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.(shift: () -> Float) -> Unit) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val load by rememberUpdatedState(onRefresh)
    // The page rests below the clock and the whole of the fox.
    val puller = remember(density, top) { with(density) { Puller((top + 72.dp).toPx(), (top + FOX + 10.dp).toPx(), scope, haptic) { load() } } }
    val shift = remember(puller) { { puller.shift } }
    val away by remember(puller) { derivedStateOf { puller.shift <= 0f && puller.outcome == null } }
    Box(modifier.nestedScroll(puller)) {
        // Below the page, and cut off where the page begins.
        if (!away) Box(Modifier.matchParentSize().drawWithContent { clipRect(bottom = puller.shift) { this@drawWithContent.drawContent() } }, Alignment.TopCenter) {
            Fox(puller, Modifier.graphicsLayer { translationY = puller.shift - size.height - 4.dp.toPx() * puller.shown })
        }
        Box(Modifier.graphicsLayer { translationY = puller.shift }) { content(shift) }
    }
}

private val FOX = 46.dp

@Composable
private fun Fox(puller: Puller, modifier: Modifier) {
    val time = remember { mutableFloatStateOf(0f) } // seconds spent loading
    val hop = remember { Animatable(0f) }
    LaunchedEffect(puller.loading) {
        if (!puller.loading) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time.floatValue = (it - start) / 1e9f }
    }
    val outcome = puller.outcome
    LaunchedEffect(outcome) {
        if (outcome == null) return@LaunchedEffect
        hop.animateTo(1f, tween(110, easing = Motion.Out))
        hop.animateTo(0f, spring(0.42f, 520f))
    }
    Row(
        modifier.height(FOX).semantics {
            liveRegion = LiveRegionMode.Polite
            if (puller.loading) contentDescription = "Refreshing"
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(FOX).drawBehind {
                // While it looks, short strokes run away from it on both sides.
                val t = time.floatValue
                if (!puller.loading || t <= 0f) return@drawBehind
                for (side in listOf(-1f, 1f)) for (i in 0..2) {
                    val go = (t * 1.5f + i * 0.33f) % 1f
                    val x = size.width / 2 + side * (24 + 22 * go).dp.toPx()
                    val y = size.height * (0.3f + 0.2f * i)
                    val long = (5 + 7 * sin(go * PI.toFloat())).dp.toPx()
                    drawLine(Tone.SyrupLine, Offset(x, y), Offset(x + side * long, y), 2.4f.dp.toPx(), StrokeCap.Round, alpha = sin(go * PI.toFloat()) * (t * 4f).coerceAtMost(1f))
                }
            }.graphicsLayer {
                val t = if (puller.loading) time.floatValue else 0f
                transformOrigin = TransformOrigin(0.5f, 1f)
                rotationZ = 5f * sin(t * 5f)
                translationY = -hop.value * 5.dp.toPx()
                scaleY = 1f + 0.08f * hop.value
                scaleX = 1f - 0.05f * hop.value
            },
        ) {
            // The mask fills only the middle of its drawing.
            val whole = Modifier.fillMaxSize().graphicsLayer { scaleX = MASK; scaleY = MASK; translationY = 1.5f.dp.toPx() }
            Image(painterResource(R.drawable.mark_face), null, whole)
            if (outcome == null) Image(painterResource(R.drawable.mark_eyes), null, whole.graphicsLayer {
                // It looks down at the finger, and then from side to side. Now and then it blinks.
                val t = if (puller.loading) time.floatValue else 0f
                translationX = 0.8f.dp.toPx() * sin(t * 5f)
                translationY = if (t == 0f) 0.7f.dp.toPx() * puller.drawn else 0f
                if (t % 1.3f > 1.18f) scaleY = 0.15f
            }) else Spacer(whole.drawBehind { eyes(if (outcome.ok) Mood.Sleep else Mood.Shock, glad = outcome.ok) })
        }
        AnimatedVisibility(outcome != null, enter = expandHorizontally(Motion.soft(), Alignment.Start) + fadeIn(tween(220, 90))) {
            Label(outcome?.text.orEmpty(), Modifier.padding(start = 8.dp, end = 4.dp), Type.Head)
        }
    }
}

private const val MASK = 1.85f
