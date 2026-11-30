package com.waytrace.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.LatLng
import com.waytrace.android.data.Store

/** 世界足迹全图：iOS WorldFootprintMapView 的「地点 / 路线」两段式。 */
@Composable
fun WorldMapScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var layer by remember { mutableStateOf(0) }
    var focusToken by remember { mutableStateOf(0) }
    val stays = remember(revision) { Store.allStays() }
    val chunks = remember(revision) { Store.allChunks() }

    val markers = remember(stays, layer) {
        if (layer == 0) stays.map { ChinaCoord.toMap(LatLng(it.lat, it.lon)) } else emptyList()
    }
    val lines = remember(chunks, layer) {
        if (layer == 1) chunkMapLines(chunks, maxPoints = 500) else emptyList()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = RoundedCornerShape(18.dp), onClick = onBack) {
                Text("关闭", fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(Modifier.padding(3.dp)) {
                    MiniTab("地点", layer == 0) { layer = 0 }
                    MiniTab("路线", layer == 1) { layer = 1 }
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(18.dp), onClick = { focusToken++ }) {
                Text("复位", fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        Box(Modifier.fillMaxSize().weight(1f)) {
            OsmMapView(lines = lines, markers = markers, modifier = Modifier.fillMaxSize(), focusToken = focusToken)
            Surface(
                modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
                shape = RoundedCornerShape(14.dp),
                color = androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
            ) {
                Text(
                    if (layer == 0) "${stays.size} 个地点 · 点亮你到过的坐标"
                    else "${chunks.size} 段轨迹 · 飞行段不绘制",
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun MiniTab(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(15.dp),
        color = if (selected) androidx.compose.material3.MaterialTheme.colorScheme.primary else androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = if (selected) androidx.compose.material3.MaterialTheme.colorScheme.onPrimary
            else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
        )
    }
}
