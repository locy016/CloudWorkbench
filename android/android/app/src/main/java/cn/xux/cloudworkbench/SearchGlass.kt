package cn.xux.cloudworkbench

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

internal class SearchBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable internal fun rememberSearchBackdrop(): SearchBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { SearchBackdrop(layer) }
}

@Composable internal fun FrostedPane(backdrop: SearchBackdrop, modifier: Modifier = Modifier,
    lightFrost: Boolean = false, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(23.dp)
    var position by remember { mutableStateOf(Offset.Zero) }
    val rim = if (lightFrost) listOf(Color(0x77B7E7FF), Color(0x185C8BBB), Color(0x477EAACA))
        else listOf(Color.White, Color.White.copy(alpha=.34f), Color(0xFFB5E6FF), Color.White)
    val tint = if (lightFrost) listOf(Color(0x24346B99), Color(0x160C2340), Color(0x34255076))
        else listOf(Color(0x87153054), Color(0x7A1E4777))
    Box(modifier.onGloballyPositioned { position = it.positionInRoot() }
        .then(if (lightFrost) Modifier else Modifier.shadow(6.dp, shape, ambientColor = Accent, spotColor = Accent))
        .clip(shape).border(if (lightFrost) .7.dp else 1.3.dp, Brush.linearGradient(rim), shape)) {
        Canvas(Modifier.matchParentSize().blur(if (lightFrost) 5.dp else 12.dp)) {
            val delta = backdrop.origin - position
            translate(delta.x, delta.y) { drawLayer(backdrop.layer) }
        }
        Box(Modifier.matchParentSize().background(Brush.linearGradient(tint)))
        CompositionLocalProvider(LocalContentColor provides Color.White) { content() }
    }
}

internal fun Modifier.captureForReport(backdrop: SearchBackdrop, active: Boolean): Modifier =
    if (!active) this else onGloballyPositioned { backdrop.origin = it.localToScreen(Offset.Zero) }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

@Composable internal fun SampledScene(backdrop: SearchBackdrop, modifier: Modifier) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    Canvas(modifier.onGloballyPositioned { origin = it.localToScreen(Offset.Zero) }) {
        val delta = backdrop.origin - origin
        translate(delta.x, delta.y) { drawLayer(backdrop.layer) }
    }
}

@Composable internal fun ReportGlass(backdrop: SearchBackdrop, modifier: Modifier) {
    Box(modifier) {
        SampledScene(backdrop, Modifier.matchParentSize().blur(16.dp))
        val wash = Brush.linearGradient(listOf(Color(0xBFEFFDFF), Color(0x94E4F1FF), Color(0xB4DBE9FF)))
        Box(Modifier.matchParentSize().background(wash))
    }
}
