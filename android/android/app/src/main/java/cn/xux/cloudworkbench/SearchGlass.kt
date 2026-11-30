package cn.xux.cloudworkbench

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Path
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
    Canvas(modifier.onGloballyPositioned { backdrop.origin = it.positionInRoot() }.drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }) {
        val w = size.width
        val h = size.height
        drawRect(Brush.linearGradient(listOf(Color(0xFFD3E8FF), Color(0xFFEEF6FF), Color(0xFFD2E4FF))))
        drawRect(Brush.radialGradient(listOf(Color(0xFF91C7FF), Color.Transparent),
            center = Offset(w * .77f, h * .20f), radius = w * .54f))
        drawRect(Brush.radialGradient(listOf(Color(0xFFADCDFF), Color.Transparent),
            center = Offset(w * .13f, h * .72f), radius = w * .57f))
        // Closely spaced contour lines stay visible outside the frosted panes.
        for (i in 0..19) {
            val d = (i - 9) * 5.dp.toPx()
            val line = Path().apply {
                moveTo(-w * .15f, h * .63f + d)
                cubicTo(w * .24f, h * .98f + d, w * .60f, h * .13f - d, w * 1.12f, h * .48f + d)
            }
            drawPath(line, Color.White.copy(alpha = .54f), style = Stroke(.8.dp.toPx()))
        }
    }
}

@Composable internal fun FrostedPane(backdrop: SearchBackdrop, modifier: Modifier = Modifier,
    content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(23.dp)
    var position by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.onGloballyPositioned { position = it.positionInRoot() }
        .shadow(9.dp, shape, ambientColor = Accent, spotColor = Ink)
        .clip(shape).border(1.dp, Color.White.copy(alpha = .86f), shape)) {
        Canvas(Modifier.matchParentSize().blur(14.dp)) {
            val delta = backdrop.origin - position
            translate(delta.x, delta.y) { drawLayer(backdrop.layer) }
        }
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
            Color.White.copy(alpha = .78f), Color.White.copy(alpha = .53f)))))
        content()
    }
}

@Composable internal fun KeywordMap(topics: List<JSONObject>, selectedUrl: String?, onPick: (JSONObject) -> Unit,
    modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopStart) {
        val w = maxWidth
        val h = maxHeight
        val items = topics.take(5)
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
                drawLine(color.copy(alpha = .78f), center, end, 1.2.dp.toPx())
                drawCircle(color, 2.8.dp.toPx(), center + (end-center)*.65f)
            }
        }
        val chip = (w * .27f).coerceAtMost(142.dp)
        items.forEachIndexed { index, topic ->
            val pos = slots[index]
            Box(Modifier.offset(x = w*pos.x-chip/2, y = h*pos.y-24.dp).size(chip,48.dp)
                .clickable { onPick(topic) }, contentAlignment = Alignment.Center) {
                val picked = topic.optString("url") == selectedUrl
                Surface(color = if (picked) Accent else Color.White.copy(alpha = .85f),
                    shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White)) {
                    Text(topic.optString("keyword").ifBlank { topic.optString("category") },
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (picked) Color.White else Ink)
                }
            }
        }
        val width = (w*.35f).coerceAtMost(176.dp)
        Box(Modifier.offset(x=w*hub.x-width/2, y=h*hub.y-26.dp).size(width,52.dp)
            .background(Brush.horizontalGradient(listOf(Color(0xFF153969),Accent)), CircleShape), contentAlignment = Alignment.Center) {
            Text("智能搜索", color = Color.White, fontWeight = FontWeight.Bold, fontSize = if(w<360.dp) 19.sp else 24.sp)
        }
    }
}
