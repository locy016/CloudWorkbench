package cn.xux.cloudworkbench

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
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
    lightFrost: Boolean = false, focused: Boolean = false, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(23.dp)
    var position by remember { mutableStateOf(Offset.Zero) }
    val focus by animateFloatAsState(if (focused) 1f else 0f, tween(190), label = "搜索框聚焦")
    val rim = if (lightFrost) listOf(Color(0x77B7E7FF), Color(0x185C8BBB), Color(0x477EAACA))
        else listOf(Color(0xFFAAF5FF), Color(0xFF379DEC), Color(0xB0788BFF), Color(0xFF86E8FF))
    val tint = if (lightFrost) listOf(Color(0x24346B99), Color(0x160C2340), Color(0x34255076))
        else listOf(lerp(Color(0x24142D4D), Color(0xAA112D50), focus),
            lerp(Color(0x15163256), Color(0x97214069), focus))
    val halo = if (lightFrost) Modifier else Modifier.drawWithCache {
        val brush = Brush.horizontalGradient(rim)
        val radius = CornerRadius(23.dp.toPx())
        onDrawBehind {
            drawRoundRect(brush, cornerRadius = radius, style = Stroke(14.dp.toPx()), alpha = .035f + .025f * focus)
            drawRoundRect(brush, cornerRadius = radius, style = Stroke(8.dp.toPx()), alpha = .065f + .055f * focus)
            drawRoundRect(brush, cornerRadius = radius, style = Stroke(4.dp.toPx()), alpha = .12f + .10f * focus)
        }
    }
    Box(modifier.onGloballyPositioned { position = it.positionInRoot() }.then(halo)
        .clip(shape).border(if (lightFrost) .7.dp else (1.15f + focus * .45f).dp, Brush.linearGradient(rim), shape)) {
        Canvas(Modifier.matchParentSize().blur(if (lightFrost) 5.dp else (3f + 8f * focus).dp)) {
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
