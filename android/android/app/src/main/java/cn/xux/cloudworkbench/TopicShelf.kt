package cn.xux.cloudworkbench

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ice = Color(0xFF95DFFF)
private val secondary = Color(0xFFBED1E8)

@Composable
internal fun TopicShelf(backdrop: SearchBackdrop, topics: List<JSONObject>, status: String?, generated: Long, online: Boolean,
    compact: Boolean, modifier: Modifier, onOpen: (JSONObject) -> Unit) {
    val time = remember(generated) {
        if (generated > 0L) SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(generated)) else ""
    }
    val update = when {
        !online -> "离线"
        status == "unavailable" -> if (time.isNotEmpty()) "$time 缓存" else "更新暂不可用"
        time.isNotEmpty() -> "$time 更新"
        status == "refreshing" -> "更新中"
        else -> ""
    }
    val urls = topics.map { it.getString("url") }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(urls) {
        enter.snapTo(0f)
        enter.animateTo(1f, tween(740, easing = LinearOutSlowInEasing))
    }
    val haloRadius = with(LocalDensity.current) { 2.6.dp.toPx() }
    val glyphGlow = TextStyle(shadow = Shadow(Color(0xB855CFFF), Offset.Zero, haloRadius))
    FrostedPane(backdrop, modifier, lightFrost = true) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = if (compact) 4.dp else 6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("热点选题", Modifier.weight(1f), style = glyphGlow, fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 15.sp else 17.sp, color = Color.White)
                AnimatedContent(update, label = "话题更新状态") { value ->
                    if (value.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(13.dp), tint = secondary)
                        Text(value, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = secondary)
                    }
                }
            }
            Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
            HorizontalDivider(color = Color(0x5578B7DF), thickness = 0.7.dp)
            if (topics.isEmpty()) {
                Text(when {
                    !online -> "连接后可获取话题"
                    status == "unavailable" -> "暂未取得近期新闻"
                    status == "ready" -> "近期暂无热点"
                    else -> "正在获取近期新闻…"
                }, Modifier.padding(vertical = 12.dp), color = secondary)
                return@Column
            }
            key(urls) {
                val pager = rememberPagerState { topics.size }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val width = when {
                        topics.size == 1 -> maxWidth
                        maxWidth >= 780.dp -> maxWidth * .235f
                        maxWidth >= 520.dp -> maxWidth * .30f
                        else -> maxWidth * .55f
                    }
                    HorizontalPager(pager, pageSize = PageSize.Fixed(width), pageSpacing = 8.dp,
                        key = { urls[it] }, modifier = Modifier.fillMaxWidth()) { index ->
                        val topic = topics[index]
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val scale by animateFloatAsState(if (pressed) .965f else 1f, spring(), label = "选题按压")
                        Column(Modifier.fillMaxWidth().graphicsLayer {
                            val reveal = ((enter.value - .09f * index.coerceAtMost(3)) / .73f).coerceIn(0f, 1f)
                            alpha = reveal
                            translationY = (1f - reveal) * 15.dp.toPx()
                            scaleX = scale
                            scaleY = scale
                        }.clickable(interactionSource = interaction, indication = null) { onOpen(topic) }
                            .drawBehind {
                                drawLine(Color(0x447CB2D0), Offset(size.width, 12.dp.toPx()),
                                    Offset(size.width, size.height - 8.dp.toPx()), 1.dp.toPx())
                            }.padding(top = if (compact) 3.dp else 5.dp, end = 8.dp, bottom = 3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(5.dp).background(ice, CircleShape))
                                Text(topic.getString("category"), color = ice, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                                Text(topic.getString("url").toUri().host.orEmpty().removePrefix("www."),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = secondary,
                                    fontSize = 10.sp, lineHeight = 14.sp, fontFamily = FontFamily.Monospace)
                            }
                            Spacer(Modifier.height(if (compact) 1.dp else 3.dp))
                            Text(topic.getString("headline"), style = glyphGlow, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                fontSize = if (compact) 14.sp else 15.sp, lineHeight = if (compact) 18.sp else 20.sp,
                                fontWeight = FontWeight.Medium, color = Color.White)
                        }
                    }
                }
                if (topics.size > 1) Canvas(Modifier.align(Alignment.CenterHorizontally).padding(top = if (compact) 0.dp else 2.dp)
                    .width(56.dp).height(3.dp)) {
                    // Measure the last visible viewport rather than the last story on wide screens.
                    val info = pager.layoutInfo
                    val stride = info.pageSize + info.pageSpacing
                    if (stride > 0) {
                        val total = stride * topics.size - info.pageSpacing
                        val viewport = info.viewportSize.width
                        val range = (total - viewport).coerceAtLeast(1)
                        val thumb = size.width * (viewport.toFloat() / total).coerceAtMost(1f)
                        val left = ((pager.currentPage + pager.currentPageOffsetFraction) * stride / range)
                            .coerceIn(0f, 1f) * (size.width - thumb)
                        drawRoundRect(Color(0x447DA6C9))
                        drawRoundRect(ice, Offset(left, 0f), androidx.compose.ui.geometry.Size(thumb, size.height))
                    }
                }
            }
        }
    }
}
