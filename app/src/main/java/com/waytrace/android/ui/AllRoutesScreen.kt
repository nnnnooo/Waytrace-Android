package com.waytrace.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.Store
import com.waytrace.android.data.TrackChunk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class RoutePeriod(val title: String) { ALL("全部"), YEAR("今年"), MONTH("近 30 天") }

/** 全历史「走过的路」：可按时间与出行方式筛选 */
@Composable
fun AllRoutesScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var chunks by remember { mutableStateOf<List<TrackChunk>>(emptyList()) }
    var period by remember { mutableStateOf(RoutePeriod.ALL) }
    var modes by remember { mutableStateOf(setOf(MovementMode.WALKING, MovementMode.RUNNING, MovementMode.CYCLING, MovementMode.AUTOMOTIVE, MovementMode.SUBWAY)) }
    var focus by remember { mutableStateOf(0) }
    var lines by remember { mutableStateOf<List<MapLine>>(emptyList()) }

    LaunchedEffect(revision) {
        chunks = withContext(Dispatchers.Default) { Store.allChunks() }
    }

    val now = System.currentTimeMillis()
    val from = when (period) {
        RoutePeriod.ALL -> 0L
        RoutePeriod.YEAR -> java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.DAY_OF_YEAR, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        RoutePeriod.MONTH -> now - 30L * 86_400_000L
    }

    val filtered = remember(chunks, period, modes) {
        chunks.filter { it.startDate >= from && it.mode in modes }
    }
    LaunchedEffect(filtered) {
        lines = withContext(Dispatchers.Default) {
            chunkMapLines(filtered, 240).map { line -> line.copy(points = latLngToMap(line.points)) }
        }
    }
    val distance = filtered.sumOf { it.distance }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "走过的路",
            subtitle = "${TimeX.distance(distance)} · ${filtered.size} 段轨迹",
            onBack = onBack
        )

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RoutePeriod.entries.forEach { item ->
                FlowChip(item.title, period == item) {
                    period = item
                    focus++
                }
            }
            Spacer(Modifier.size(4.dp))
            MovementMode.entries.filter { it != MovementMode.UNKNOWN && it != MovementMode.FLYING }.forEach { mode ->
                FlowChip("${mode.emoji} ${mode.title}", mode in modes) {
                    modes = if (mode in modes) modes - mode else modes + mode
                    focus++
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (lines.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("这个筛选下还没有轨迹", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                OsmMapView(
                    lines = lines,
                    markers = emptyList(),
                    modifier = Modifier.fillMaxSize(),
                    interactive = true,
                    focusToken = focus
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            modes.forEach { mode ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(modeColors[mode] ?: Color.Gray)
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(mode.title, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.weight(1f))
            Text("双指缩放查看细节", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    "地图为高德瓦片，轨迹已按 GCJ-02 纠偏；导出 GPX 时仍使用原始 WGS-84。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "飞行段不在地图绘制，地面里程合计 ${TimeX.distance(filtered.filter { it.mode != MovementMode.FLYING }.sumOf { it.distance })}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
