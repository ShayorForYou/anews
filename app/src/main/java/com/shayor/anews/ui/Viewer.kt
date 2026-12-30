package com.shayor.anews.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.shayor.anews.AppModel
import com.shayor.anews.ui.kit.IconButton
import com.shayor.anews.ui.kit.Label
import com.shayor.anews.ui.kit.Line
import com.shayor.anews.ui.kit.Motion
import com.shayor.anews.ui.kit.Type
import kotlinx.coroutines.launch

/** A picture to look at closely: its address, what stands below it and what is on it. */
@Immutable
class Look(val url: String, val caption: String = "", val about: String? = null)

private const val NEAREST = 5f

/** A picture over the whole screen. Two fingers or a double tap bring it nearer; a tap, or going back, puts it away. */
@Composable
internal fun Viewer(model: AppModel) {
    val look = model.looking
    var kept by remember { mutableStateOf(look) }
    if (look != null) kept = look
    BackHandler(look != null) { model.looking = null }
    AnimatedVisibility(look != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) { kept?.let { Closely(it) { model.looking = null } } }
}

@Composable
private fun Closely(look: Look, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var near by remember(look) { mutableFloatStateOf(1f) }
    var at by remember(look) { mutableStateOf(Offset.Zero) }
    /** Keeps the picture from being pushed off the screen. */
    fun held(to: Offset, by: Float, room: Size) = Offset(to.x.coerceIn(-room.width * (by - 1) / 2, room.width * (by - 1) / 2), to.y.coerceIn(-room.height * (by - 1) / 2, room.height * (by - 1) / 2))
    val context = LocalContext.current
    // The reader has asked for this one, so it is loaded in full, also where pictures are otherwise saved.
    val request = remember(look) { ImageRequest.Builder(context).data(look.url).size(2400, 2400).crossfade(180).build() }
    Box(
        Modifier.fillMaxSize().background(Color(0xF508050C)).semantics { paneTitle = "Picture" }
            .pointerInput(look) {
                detectTapGestures(onTap = { onClose() }, onDoubleTap = { spot ->
                    val from = near
                    val to = if (from > 1.05f) 1f else 2.5f
                    val start = at
                    val end = if (to == 1f) Offset.Zero else held((size.toSize().center - spot) * (to - 1f), to, size.toSize())
                    scope.launch { Animatable(0f).animateTo(1f, tween(260, easing = Motion.Out)) { near = from + (to - from) * value; at = start + (end - start) * value } }
                })
            }
            .pointerInput(look) {
                detectTransformGestures { centre, pan, zoom, _ ->
                    val to = (near * zoom).coerceIn(1f, NEAREST)
                    // What lies between the fingers stays there.
                    val from = centre - size.toSize().center
                    at = held(from - (from - at) * (to / near) + pan, to, size.toSize())
                    near = to
                }
            },
    ) {
        AsyncImage(request, look.about ?: look.caption.ifEmpty { "Picture from the story" }, Modifier.fillMaxSize().graphicsLayer { scaleX = near; scaleY = near; translationX = at.x; translationY = at.y }, contentScale = ContentScale.Fit)
        IconButton(Line.Close, "Close", Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = statusBar() + 8.dp), Color(0x99201A28), Color.White, onClick = onClose)
        if (look.caption.isNotEmpty() && near < 1.05f) Label(look.caption, Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(24.dp), Type.Meta, Color.White.copy(alpha = 0.8f), TextAlign.Center, lines = 4)
    }
}
