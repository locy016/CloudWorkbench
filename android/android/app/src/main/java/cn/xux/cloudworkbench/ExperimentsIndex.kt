package cn.xux.cloudworkbench

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable internal fun ExperimentMenuButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.padding(start = 10.dp, top = 7.dp).size(48.dp).testTag("menuToggle").drawBehind {
        drawCircle(Brush.radialGradient(listOf(Color(0x6654B9FF), Color(0x293390E9), Color.Transparent),
            center = center, radius = size.minDimension / 2))
    }) { Icon(Icons.Outlined.Menu, "打开菜单", Modifier.size(24.dp), tint = Color(0xE2C9ECFF)) }
}

@Composable internal fun ExperimentsIndex(openSearch: () -> Unit) {
    PageColumn {
        Panel(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .testTag("experimentSearchCard").clickable(role = Role.Button, onClick = openSearch)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = MaterialTheme.shapes.small, color = AccentSurface) {
                    Icon(Icons.Outlined.ManageSearch, null, Modifier.padding(10.dp).size(26.dp), tint = Accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("智能搜索", color = Ink, style = MaterialTheme.typography.titleMedium)
                    Text("联网检索，核对原文，继续追问。", color = Muted, style = MaterialTheme.typography.bodyMedium)
                }
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = Muted)
            }
        }
    }
}
