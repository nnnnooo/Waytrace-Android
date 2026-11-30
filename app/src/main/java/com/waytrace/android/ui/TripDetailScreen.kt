package com.waytrace.android.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.ActivityType
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.core.TrackingMode
import com.waytrace.android.data.Store
import com.waytrace.android.data.Stay
import com.waytrace.android.data.TrackChunk
import com.waytrace.android.data.Trip
import com.waytrace.android.export.GpxExporter
import com.waytrace.android.location.Permissions
import com.waytrace.android.location.TrackingController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 旅程详情：路线地图、停留地点、总里程/时长、备注、手动记录与 GPX 导出 */
@Composable
fun TripDetailScreen(tripId: String, onBack: () -> Unit, onOpenStay: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val revision by Store.revision.collectAsStateWithLifecycle()

    var trip by remember { mutableStateOf<Trip?>(null) }
    var chunks by remember { mutableStateOf<List<TrackChunk>>(emptyList()) }
    var stays by remember { mutableStateOf<List<Stay>>(emptyList()) }
    var showEditor by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showActivityPicker by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(Prefs.activeTripId == tripId) }

    LaunchedEffect(tripId, revision) {
        val loaded = Store.trip(tripId)
        trip = loaded
        if (loaded != null) {
            chunks = withContext(Dispatchers.Default) { Store.chunksForTrip(loaded) }
            stays = withContext(Dispatchers.Default) { Store.staysForTrip(loaded) }
        }
        recording = Prefs.activeTripId == tripId
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            Permissions.hasForegroundLocation(context)
        if (granted) {
            // 授权后重启定位请求，让高精度采样立即生效
            if (Prefs.activeTripId == tripId) TrackingController.setEnabled(context, true)
            Toast.makeText(context, "已开启高精度记录，尽量保持应用在后台运行", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, "没有定位权限，无法记录轨迹", Toast.LENGTH_SHORT).show()
        }
    }

    fun startRecording(activity: ActivityType) {
        val current = trip ?: return
        val updated = current.copy(
            endDate = null,
            activityRaw = activity.raw,
            coverEmoji = activity.emoji
        )
        Store.saveTrip(updated)
        Prefs.activeTripId = updated.id
        Prefs.activeTripMode = activity.raw
        TrackingController.setMode(context, TrackingMode.PRECISE)
        TrackingController.setEnabled(context, true)
        trip = updated
        recording = true
        if (!Permissions.hasForegroundLocation(context)) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            )
        }
    }

    fun stopRecording() {
        val current = trip ?: return
        val updated = current.copy(endDate = System.currentTimeMillis())
        Store.saveTrip(updated)
        Prefs.activeTripId = null
        Prefs.activeTripMode = null
        TrackingController.setMode(context, TrackingMode.BALANCED)
        trip = updated
        recording = false
        Store.refresh()
    }

    val distance = remember(chunks) { chunksDistance(chunks, includeFlight = false) }
    val duration = trip?.let { (it.endDate ?: System.currentTimeMillis()) - it.startDate } ?: 0L
    var lines by remember { mutableStateOf<List<MapLine>>(emptyList()) }
    var markers by remember { mutableStateOf<List<LatLng>>(emptyList()) }
    LaunchedEffect(chunks) {
        lines = withContext(Dispatchers.Default) {
            chunkMapLines(chunks, 300).map { line -> line.copy(points = latLngToMap(line.points)) }
        }
    }
    LaunchedEffect(stays) {
        markers = withContext(Dispatchers.Default) {
            latLngToMap(stays.take(80).map { LatLng(it.lat, it.lon) })
        }
    }

    val current = trip
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("旅程不存在或已删除", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                title = current.title.ifBlank { "未命名旅程" },
                subtitle = if (recording) "正在记录中 · 高精度模式" else "旅程详情",
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { showEditor = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "编辑")
                    }
                    IconButton(onClick = { showDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除")
                    }
                }
            )
        }

        item {
            Column(Modifier.padding(horizontal = 14.dp)) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(current.coverEmoji.ifBlank { "🧭" }, fontSize = 30.sp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${TimeX.date(current.startDate)} – " +
                                        (current.endDate?.let { TimeX.date(it) } ?: "现在"),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    buildString {
                                        // 与全局统计一致：按自然日去重，不按精确 24h 差
                                        val days = ((TimeX.dayStart(current.endDate ?: System.currentTimeMillis()) -
                                            TimeX.dayStart(current.startDate)) / 86_400_000L + 1).toInt()
                                        append("${days.coerceAtLeast(1)} 天")
                                        current.activityRaw?.let { activity ->
                                            ActivityType.of(activity)?.let { append(" · ${it.emoji} ${it.title}") }
                                        }
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row {
                            MetricPair("总里程", TimeX.distance(distance), Modifier.weight(1f))
                            MetricPair("停留地点", "${stays.size}", Modifier.weight(1f))
                            MetricPair("轨迹段", "${chunks.size}", Modifier.weight(1f))
                            MetricPair("总时长", TimeX.duration(duration), Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (recording) {
                        Button(
                            onClick = { stopRecording() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("结束记录")
                        }
                    } else {
                        Button(
                            onClick = { showActivityPicker = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("开始高精度记录")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    val zones = Store.privacyZones()
                                    val content = GpxExporter.build(
                                        chunks = chunks,
                                        stays = stays,
                                        zones = zones,
                                        name = current.title,
                                        description = current.notes
                                    )
                                    shareText(
                                        context,
                                        com.waytrace.android.export.GpxCodec.fileName(current.title),
                                        "application/gpx+xml",
                                        content,
                                        "导出旅程 GPX"
                                    )
                                }
                                Toast.makeText(context, result, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导出 GPX")
                    }
                }

                Spacer(Modifier.height(14.dp))
                if (lines.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .clip(RoundedCornerShape(18.dp))
                    ) {
                        OsmMapView(
                            lines = lines,
                            markers = markers,
                            modifier = Modifier.fillMaxSize(),
                            interactive = true
                        )
                    }
                } else {
                    EmptyHint(
                        emoji = "🗺",
                        title = "还没有轨迹",
                        detail = "点「开始高精度记录」走一段，或者从「旅程」页导入 GPX 文件。"
                    )
                }

                if (current.notes.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    WayCard {
                        Column {
                            Text("备注", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text(current.notes, fontSize = 14.sp)
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                SectionTitle("沿途停留", "${stays.size} 处")
                Spacer(Modifier.height(6.dp))
            }
        }

        items(stays, key = { it.id }) { stay ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stay.displayName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${TimeX.date(stay.arrival)} ${TimeX.time(stay.arrival)} · ${TimeX.duration(stay.durationMillis)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { onOpenStay(stay.id) }) { Text("详情") }
            }
        }

        if (stays.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    Text("这段旅程还没有停留记录", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showEditor) {
        TripEditorDialog(
            trip = current,
            onDismiss = { showEditor = false },
            onSave = { updated ->
                Store.saveTrip(updated)
                Store.attachChunks(updated)
                trip = updated
                showEditor = false
            }
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("删除这段旅程？") },
            text = { Text("只删除旅程本身，轨迹与停留记录会保留在「今天」里。") },
            confirmButton = {
                TextButton(onClick = {
                    if (Prefs.activeTripId == current.id) {
                        Prefs.activeTripId = null
                        Prefs.activeTripMode = null
                    }
                    Store.deleteTrip(current.id)
                    showDelete = false
                    onBack()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } }
        )
    }

    if (showActivityPicker) {
        AlertDialog(
            onDismissRequest = { showActivityPicker = false },
            title = { Text("选择出行方式") },
            text = {
                Column {
                    Text(
                        "将切到 5 米过滤的高精度定位，适合徒步、跑步与骑行。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    ActivityType.recordable.forEach { activity ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            onClick = {
                                showActivityPicker = false
                                startRecording(activity)
                            }
                        ) {
                            Text(
                                "${activity.emoji}  ${activity.title}",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showActivityPicker = false }) { Text("取消") } }
        )
    }
}

