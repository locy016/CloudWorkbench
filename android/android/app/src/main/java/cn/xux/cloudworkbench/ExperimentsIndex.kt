package cn.xux.cloudworkbench

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun ExperimentMenuButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.padding(start = 10.dp, top = 7.dp).size(48.dp).testTag("menuToggle").drawBehind {
        drawCircle(Brush.radialGradient(listOf(Color(0x6654B9FF), Color(0x293390E9), Color.Transparent),
            center = center, radius = size.minDimension / 2))
    }) { Icon(Icons.Outlined.Menu, "打开菜单", Modifier.size(24.dp), tint = Color(0xE2C9ECFF)) }
}

@Composable internal fun ExperimentsIndex(openMenu: () -> Unit, openSearch: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
        Color(0xFF071729), Color(0xFF112A46), Color(0xFF081420))))) {
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 920.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 78.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Text("实验", Modifier.semantics { heading() }, color = Color.White,
                fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Surface(onClick = openSearch, modifier = Modifier.fillMaxWidth().testTag("experimentSearchCard"),
                shape = RoundedCornerShape(24.dp), color = Color(0xFF112743),
                border = BorderStroke(1.dp, Color(0x668BBBE2))) {
                BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 175.dp)) {
                    val previewWidth = maxWidth * .55f
                    Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                        SearchSky(rememberSearchBackdrop(), Modifier.width(previewWidth).fillMaxHeight())
                    }
                    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                        0f to Color(0xFF102740), .45f to Color(0xFF102740), .75f to Color(0x10102740),
                        1f to Color.Transparent)))
                    Column(Modifier.align(Alignment.CenterStart).widthIn(max = maxWidth * .68f).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("智能搜索", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("联网检索，核对原文，继续追问。", color = Color(0xFFCBDEEF),
                            style = MaterialTheme.typography.bodyMedium)
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = Color(0xFF8CDBFF), modifier = Modifier.size(23.dp))
                    }
                }
            }
        }
        ExperimentMenuButton(openMenu, Modifier.align(Alignment.TopStart))
    }
}
