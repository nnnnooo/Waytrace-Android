package com.waytrace.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.LatLng
import com.waytrace.android.data.Stay
import com.waytrace.android.data.Store
import com.waytrace.android.data.TrackChunk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 世界足迹全图：iOS WorldFootprintMapView 的「地点 / 路线」两段式。 */
@Composable
fun WorldMapScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var layer by remember { mutableStateOf(0) }
    var focusToken by remember { mutableStateOf(0) }
    var stays by remember { mutableStateOf<List<Stay>>(emptyList()) }
    var chunks by remember { mutableStateOf<List<TrackChunk>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(revision) {
        loading = true
        val (loadedStays, loadedChunks) = withContext(Dispatchers.IO) {
            Store.allStays() to Store.allChunks()
        }
        stays = loadedStays
        chunks = loadedChunks
        loading = false
    }

    val pins = remember(stays, layer) {
        if (layer == 0) {
            stays.map {
                MapPin(
                    pos = ChinaCoord.toMap(LatLng(it.lat, it.lon)),
                    colorArgb = placeTypeColor(it.category).toArgb(),
                    title = it.displayName
                )
            }
        } else emptyList()
    }
    val lines = remember(chunks, layer) {
        if (layer == 1) chunkMapLines(chunks, maxPoints = 500) else emptyList()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            Spacer(Modifier.width(4.dp))
            IosSegmentedControl(
                options = listOf("地点", "路线"),
                selectedIndex = layer,
                onSelect = { layer = it },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = { focusToken++ }) {
                Icon(Icons.Filled.MyLocation, contentDescription = "复位", modifier = Modifier.size(20.dp))
            }
        }
        Box(Modifier.fillMaxSize().weight(1f)) {
            OsmMapView(
                lines = lines,
                markers = emptyList(),
                pins = pins,
                modifier = Modifier.fillMaxSize(),
                focusToken = focusToken
            )
            Surface(
                modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Text(
                    when {
                        loading -> "正在加载足迹数据…"
                        layer == 0 -> "${stays.size} 个地点 · 点亮你到过的坐标"
                        else -> "${chunks.size} 段轨迹 · 飞行段不绘制"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}
