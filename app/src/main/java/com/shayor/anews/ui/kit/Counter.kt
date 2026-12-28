package com.shayor.anews.ui.kit

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay

/** Where a held button goes from [from] on its [beat]th beat. The longer the story and the longer the hold, the wider the steps, which then land on round numbers. */
internal fun leap(from: Int, beat: Int, way: Int, most: Int): Int {
    val wide = when {
        most <= 60 || beat < 12 -> 1
        beat < 24 || most <= 200 -> 5
        beat < 40 -> 10
        else -> 50
    }
    val next = if (way > 0) (from / wide + 1) * wide else ((from + wide - 1) / wide - 1) * wide
    return next.coerceIn(0, most)
}

/** A number that is being changed. It shows at once, and is kept only when the reader has come to rest. */
@Stable
class Counter internal constructor(value: Int, most: Int) {
    internal var value by mutableIntStateOf(value)
    internal var most by mutableIntStateOf(most)
    internal var draft by mutableStateOf<Int?>(null)
    internal var held by mutableStateOf(false)
    val shown get() = draft ?: value
    /** Nothing further has come out. */
    val full get() = shown >= most

    /** False if there is no further to go. */
    internal fun to(next: Int): Boolean {
        val end = next.coerceIn(0, most)
        if (end == shown) return false
        draft = end
        return true
    }
}

@Composable
fun rememberCounter(value: Int, most: Int, onChange: (Int) -> Unit): Counter {
    val counter = remember { Counter(value, most) }
    counter.value = value
    counter.most = most
    val keep by rememberUpdatedState(onChange)
    LaunchedEffect(counter.draft, counter.held) {
        val draft = counter.draft
        if (draft == null || counter.held) return@LaunchedEffect
        delay(420)
        if (draft != counter.value) keep(draft)
        delay(500) // until the list has it
        counter.draft = null
    }
    // Leaving in the middle of it loses nothing.
    DisposableEffect(counter) { onDispose { counter.draft?.let { if (it != counter.value) keep(it) } } }
    return counter
}

/** Takes a [counter] one step [way], or runs on for as long as it is held. */
@Composable
fun StepButton(icon: String, description: String, counter: Counter, way: Int, modifier: Modifier = Modifier, color: Color = Tone.Groove, ink: Color = Color.Unspecified) {
    val haptic = LocalHapticFeedback.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val ran = remember { booleanArrayOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        ran[0] = false
        delay(360)
        ran[0] = true
        counter.held = true
        try {
            var beat = 0
            while (counter.to(leap(counter.shown, beat, way, counter.most))) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                delay(if (beat++ < 12) 100 else 70)
            }
        } finally {
            counter.held = false
        }
    }
    val spent = if (way > 0) counter.full else counter.shown == 0
    IconButton(icon, description, modifier, if (spent) Tone.Groove else color, if (spent) Tone.Faint else ink, Shapes.Slip, touch) {
        if (!ran[0] && counter.to(counter.shown + way)) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        ran[0] = false
    }
}
