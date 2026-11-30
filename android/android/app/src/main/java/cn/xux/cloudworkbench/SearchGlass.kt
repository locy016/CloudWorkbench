package cn.xux.cloudworkbench

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

internal class SearchBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable internal fun rememberSearchBackdrop(): SearchBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { SearchBackdrop(layer) }
}

@Composable internal fun SearchSky(backdrop: SearchBackdrop, modifier: Modifier) {
    Image(painterResource(R.drawable.search_optics), null, contentScale = ContentScale.Crop,
        modifier = modifier.onGloballyPositioned { backdrop.origin = it.positionInRoot() }.drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        })
}

@Composable internal fun FrostedPane(backdrop: SearchBackdrop, modifier: Modifier = Modifier,
    content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(23.dp)
    var position by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.onGloballyPositioned { position = it.positionInRoot() }
        .shadow(6.dp, shape, ambientColor = Accent, spotColor = Accent)
        .clip(shape).border(1.3.dp, Brush.linearGradient(listOf(Color.White, Color.White.copy(alpha=.34f),
            Color(0xFFB5E6FF), Color.White)), shape)) {
        Canvas(Modifier.matchParentSize().blur(12.dp)) {
            val delta = backdrop.origin - position
            translate(delta.x, delta.y) { drawLayer(backdrop.layer) }
        }
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
            Color.White.copy(alpha = .54f), Color(0xFFF0F9FF).copy(alpha = .31f)))))
        content()
    }
}

@Composable internal fun KeywordMap(topics: List<JSONObject>, selectedUrl: String?, searching: Boolean, onPick: (JSONObject) -> Unit,
    modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopStart) {
        val w = maxWidth
        val h = maxHeight
        val items = topics.take(5)
        val reveal = remember { Animatable(0f) }
        LaunchedEffect(items.map { it.optString("url") }) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(640, easing = FastOutSlowInEasing))
        }
        val progress = if (searching) {
            rememberInfiniteTransition(label = "联网检索").animateFloat(0f, 1f,
                infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "检索信号")
        } else null
        val hub = Offset(.5f,.55f)
        val slots = when (items.size) {
            1 -> listOf(Offset(.2f,.36f))
            2 -> listOf(Offset(.19f,.34f),Offset(.81f,.66f))
            3 -> listOf(Offset(.19f,.34f),Offset(.81f,.36f),Offset(.24f,.83f))
            else -> listOf(Offset(.18f,.31f),Offset(.82f,.36f),Offset(.22f,.80f),Offset(.78f,.83f),Offset(.50f,.16f))
        }
        Canvas(Modifier.fillMaxSize()) {
            fun point(p: Offset) = Offset(size.width * p.x, size.height * p.y)
            val center = point(hub)
            for (r in listOf(.27f, .39f)) drawCircle(Color.White.copy(alpha = .65f), size.height*r,
                center, style = Stroke(1.dp.toPx()))
            items.forEachIndexed { i, _ ->
                val end = point(slots[i])
                val color = if (items[i].optString("url") == selectedUrl) Accent else Color(0xFF729DD1)
                val length = (reveal.value * 1.35f - i * .08f).coerceIn(0f, 1f)
                val branch = end - center
                drawLine(Color.White.copy(alpha=.7f), center, center + branch * length, 3.dp.toPx())
                drawLine(color, center, center + branch * length, 1.dp.toPx())
                drawCircle(color, 2.4.dp.toPx(), center + branch * (.65f * length))
                progress?.let {
                    val phase = (it.value + i * .19f) % 1f
                    val signal = center + branch * (phase * length)
                    drawCircle(Accent.copy(alpha=.22f), 7.dp.toPx(), signal)
                    drawCircle(Color.White, 3.dp.toPx(), signal)
                }
            }
        }
        val chip = (w * .27f).coerceAtMost(142.dp)
        items.forEachIndexed { index, topic ->
            val pos = slots[index]
            val picked = topic.optString("url") == selectedUrl
            val lift by animateFloatAsState(if (picked) 1.06f else 1f, spring(dampingRatio=.72f), label="关键词选中")
            val tint by animateColorAsState(if (picked) Accent else Color.White.copy(alpha=.60f), label="节点颜色")
            Box(Modifier.offset(x = w*pos.x-chip/2, y = h*pos.y-24.dp).size(chip,48.dp)
                .graphicsLayer { scaleX=lift; scaleY=lift; alpha = (reveal.value * 1.55f - index * .10f).coerceIn(0f,1f) }
                .clickable(enabled = !searching) { onPick(topic) }, contentAlignment = Alignment.Center) {
                Surface(color = tint,
                    shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White)) {
                    Text(topic.optString("keyword").ifBlank { topic.optString("category") },
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (picked) Color.White else Ink)
                }
            }
        }
        val width = (w*.35f).coerceAtMost(176.dp)
        Box(Modifier.offset(x=w*hub.x-width/2, y=h*hub.y-26.dp).size(width,52.dp)
            .shadow(6.dp, CircleShape, spotColor=Accent)
            .background(Brush.linearGradient(listOf(Color(0xFF193F76), Accent, Color(0xFF488BDA))), CircleShape)
            .border(1.dp, Color(0xFFBDE7FF), CircleShape), contentAlignment = Alignment.Center) {
            Text("智能搜索", color = Color.White, fontWeight = FontWeight.Bold, fontSize = if(w<360.dp) 19.sp else 24.sp)
        }
    }
}
