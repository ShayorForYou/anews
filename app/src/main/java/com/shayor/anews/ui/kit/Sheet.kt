package com.shayor.anews.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * A sheet that comes up from the lower edge for as long as there is something to [show], and is pulled down, tapped away or left
 * with back. It keeps its last content while it goes. [name] is its heading.
 */
@Composable
fun <T : Any> BottomSheet(show: T?, name: (T) -> String, onClose: () -> Unit, content: @Composable ColumnScope.(T) -> Unit) {
    var kept by remember { mutableStateOf(show) }
    if (show != null) kept = show
    val up = remember { Animatable(0f) }
    var height by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(show != null) {
        if (show != null) up.animateTo(1f, spring(0.9f, 340f)) else {
            up.animateTo(0f, tween(240, easing = Motion.InOut))
            kept = null
        }
    }
    BackHandler(show != null, onClose)
    val page = kept ?: return
    Box(Modifier.fillMaxSize()) {
        Spacer(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF08050C), alpha = 0.5f * up.value.coerceIn(0f, 1f)) }.then(if (show != null) Modifier.pressableFlat("close", onClose) else Modifier))
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().statusBarsPadding().padding(top = 40.dp).onSizeChanged { height = it.height.coerceAtLeast(1) }
                .graphicsLayer { translationY = size.height * (1f - up.value) }
                .draggable(
                    rememberDraggableState { by -> scope.launch { up.snapTo((up.value - by / height).coerceIn(0f, 1f)) } }, Orientation.Vertical,
                    onDragStopped = { speed -> if (speed > 900f || up.value < 0.66f) onClose() else scope.launch { up.animateTo(1f, spring(0.9f, 340f)) } },
                )
                .pointerInput(Unit) { } // touches must not reach what lies below
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).drawBehind { drawRect(Tone.Card) }.semantics { paneTitle = name(page) },
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(40.dp, 5.dp).background(Tone.Hair, Shapes.Stroke))
            Label(name(page), Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp).semantics { heading() }, Type.Hero)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(bottom = 18.dp)) { content(page) }
        }
    }
}
