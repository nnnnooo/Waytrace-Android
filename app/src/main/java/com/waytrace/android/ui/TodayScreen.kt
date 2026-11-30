package com.waytrace.android.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.core.TrackActivity
import com.waytrace.android.core.TrackingMode
import com.waytrace.android.data.MemoriesEngine
import com.waytrace.android.data.Store
import com.waytrace.android.data.TrackChunk
import com.waytrace.android.export.GpxExporter
import com.waytrace.android.location.Permissions
import com.waytrace.android.location.TrackingController
import com.waytrace.android.location.TrackingHub
import java.io.File

@Composable
fun TodayScreen(
    onOpenMap: () -> Unit,
    onOpenStay: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val chunks by Store.todayChunks.collectAsStateWithLifecycle()
    val stays by Store.todayStays.collectAsStateWithLifecycle()
    val status by TrackingHub.status.collectAsStateWithLifecycle()

    var descending by remember { mutableStateOf(true) }
    var showModeMenu by remember { mutableStateOf(false) }
    var moveDialog by remember { mutableStateOf<Pair<List<String>, MovementMode>?>(null) }
    var hasLocationPermission by remember { mutableStateOf(Permissions.hasForegroundLocation(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        Store.refresh()
        hasLocationPermission = Permissions.hasForegroundLocation(context)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasLocationPermission = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (hasLocationPermission && Prefs.enabled) {
            TrackingController.setEnabled(context, true)
        }
    }

    val timeline = remember(chunks, stays, descending) { buildTimeline(chunks, stays, descending) }
    val totalDistance = chunks.sumOf { it.distance }

    val revision by Store.revision.collectAsStateWithLifecycle()
    var todayKey by remember { mutableStateOf(TimeX.date(System.currentTimeMillis())) }
    // App 在前台跨过零点后要刷新日期标题与回忆卡片
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        todayKey = TimeX.date(System.currentTimeMillis())
    }
    val allStays = remember(revision) { Store.allStays() }
    val onThisDay = remember(allStays, todayKey) {
        MemoriesEngine.onThisDay(System.currentTimeMillis(), allStays)
    }
    val reunion = remember(allStays, stays, todayKey) {
        MemoriesEngine.reunion(stays, allStays)
    }
    var dismissedReunion by remember { mutableStateOf(Prefs.dismissedReunionDay) }
    var showOnThisDay by remember { mutableStateOf(Prefs.showOnThisDay) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${TimeX.monthDay(System.currentTimeMillis())} ${TimeX.weekDay(System.currentTimeMillis())}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "今天走过的地方，都在这里",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "设置")
                }
            }
        }

        item {
            StatusCapsule(
                activity = status.activity,
                mode = status.mode,
                accuracy = status.accuracy,
                pausedUntil = status.pausedUntil,
                enabled = Prefs.enabled,
                onToggleModeMenu = { showModeMenu = true },
                showModeMenu = showModeMenu,
                onDismissModeMenu = { showModeMenu = false },
                onSelectMode = { mode ->
                    showModeMenu = false
                    TrackingController.setMode(context, mode)
                },
                onTogglePause = {
                    if (Prefs.isPaused()) {
                        TrackingController.resume(context)
                    } else {
                        TrackingController.pause(context, 30)
                    }
                }
            )
        }

        val reunionMoment = reunion
        if (reunionMoment != null && dismissedReunion != todayKey) {
            item {
                ReunionCard(
                    moment = reunionMoment,
                    onClose = {
                        dismissedReunion = todayKey
                        Prefs.dismissedReunionDay = todayKey
                    }
                )
            }
        }

        if (showOnThisDay && onThisDay.isNotEmpty()) {
            item {
                OnThisDaySection(
                    memories = onThisDay,
                    onClose = {
                        showOnThisDay = false
                        Prefs.showOnThisDay = false
                        Toast.makeText(
                            context,
                            "已关闭「那年今日」，可在设置中重新开启",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
        }

        if (!hasLocationPermission) {
            item {
                PermissionCard(
                    onGrant = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                )
            }
        }

        item {
            MapCard(chunks = chunks, stays = stays, onOpenFullScreen = onOpenMap)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    title = "移动距离",
                    value = if (totalDistance >= 1000) {
                        String.format(java.util.Locale.CHINA, "%.1f", totalDistance / 1000.0)
                    } else {
                        totalDistance.toInt().toString()
                    },
                    unit = if (totalDistance >= 1000) "km" else "m",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    title = "停留地点",
                    value = stays.size.toString(),
                    unit = "处",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    title = "行程段",
                    value = chunks.size.toString(),
                    unit = "段",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            SectionHeader(title = "时间线") {
                TextButton(onClick = { descending = !descending }) {
                    Icon(
                        imageVector = if (descending) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(text = if (descending) "最新在前" else "最早在前")
                }
            }
        }

        if (timeline.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "今天还没有行程记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(timeline, key = { keyOf(it) }) { entry ->
                TimelineRow(
                    entry = entry,
                    onStayClick = onOpenStay,
                    onMoveClick = { ids, mode -> moveDialog = ids to mode }
                )
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedAction(
                    text = "导出当天 GPX",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val message = exportGpx(context, chunks)
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    val dialog = moveDialog
    if (dialog != null) {
        MoveEditDialog(
            mode = dialog.second,
            onDismiss = { moveDialog = null },
            onPick = { newMode ->
                dialog.first.forEach { id -> Store.updateChunkMode(id, newMode.raw) }
                moveDialog = null
            },
            onDelete = {
                dialog.first.forEach { id -> Store.deleteChunk(id) }
                moveDialog = null
            }
        )
    }
}

@Composable
private fun ReunionCard(moment: MemoriesEngine.ReunionMoment, onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFFF9500).copy(alpha = 0.14f))
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text("✨", fontSize = 20.sp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "久别重逢 · ${moment.placeName}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "距离上次来到这里已经过去 ${moment.daysSinceLastVisit} 天" +
                    "（上次：${TimeX.monthDay(moment.lastVisitDate)}），这是第 ${moment.totalVisits} 次到访。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        CloseChip("关闭久别重逢提醒", onClose)
    }
}

@Composable
private fun OnThisDaySection(
    memories: List<MemoriesEngine.OnThisDayMemory>,
    onClose: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "那年今日",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CloseChip("关闭那年今日", onClose)
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(memories, key = { it.id }) { memory ->
                OnThisDayCard(memory)
            }
        }
    }
}

@Composable
private fun OnThisDayCard(memory: MemoriesEngine.OnThisDayMemory) {
    Column(
        modifier = Modifier
            .width(164.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${memory.yearsAgo} 年前",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${memory.year}",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            memory.stay.displayName,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${TimeX.monthDay(memory.stay.arrival)} ${TimeX.time(memory.stay.arrival)}" +
                " · ${TimeX.duration(memory.stay.durationMillis)}",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun CloseChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Close,
            contentDescription = label,
            modifier = Modifier.size(13.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun keyOf(entry: TimelineEntry): String = when (entry) {
    is TimelineEntry.StayEntry -> "stay-${entry.stay.id}"
    // ids.size 相同的两段轨迹会撞 key，导致 LazyColumn 抛 "Key was already used"
    is TimelineEntry.MoveEntry -> "move-${entry.ids.joinToString(",")}"
}

@Composable
private fun StatusCapsule(
    activity: TrackActivity,
    mode: TrackingMode,
    accuracy: Float,
    pausedUntil: Long,
    enabled: Boolean,
    showModeMenu: Boolean,
    onToggleModeMenu: () -> Unit,
    onDismissModeMenu: () -> Unit,
    onSelectMode: (TrackingMode) -> Unit,
    onTogglePause: () -> Unit
) {
    val activityColor = when (activity) {
        TrackActivity.MOVING -> MaterialTheme.colorScheme.primary
        TrackActivity.STATIONARY -> Color(0xFFFF9500)
        TrackActivity.PAUSED -> Color(0xFF8E8E93)
        TrackActivity.OFF -> Color(0xFF8E8E93)
        TrackActivity.STARTING -> Color(0xFF30B0C7)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color = activityColor, size = 9)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (pausedUntil > System.currentTimeMillis()) {
                    "已暂停，${TimeX.time(pausedUntil)} 自动恢复"
                } else {
                    activity.title
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )

            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { onToggleModeMenu() }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = mode.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = "切换精度模式",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(expanded = showModeMenu, onDismissRequest = onDismissModeMenu) {
                    TrackingMode.entries.forEach { item ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(text = item.title, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            trailingIcon = {
                                if (item == mode) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            },
                            onClick = { onSelectMode(item) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onTogglePause,
                enabled = enabled,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = if (pausedUntil > System.currentTimeMillis()) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = if (pausedUntil > System.currentTimeMillis()) "恢复记录" else "暂停记录",
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (accuracy > 0) "GPS 精度 ±${accuracy.toInt()}m" else "等待 GPS 定位",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = if (enabled) "后台常驻运行中" else "自动记录已关闭",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionCard(onGrant: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFFFF4E5))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "还没有定位权限",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF8A4B00)
            )
            Text(
                text = "授予「使用期间允许」后即可开始记录轨迹",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF8A4B00)
            )
        }
        TextButton(onClick = onGrant) {
            Text(text = "去授权", color = Color(0xFFB35C00))
        }
    }
}

@Composable
private fun OutlinedAction(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Filled.Download,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun MoveEditDialog(
    mode: MovementMode,
    onDismiss: () -> Unit,
    onPick: (MovementMode) -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这段行程？") },
            text = { Text("删除后不可恢复，但可以重新记录。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改出行方式") },
        text = {
            Column {
                MovementMode.entries.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPick(item) }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = item.emoji)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(text = item.title, modifier = Modifier.weight(1f))
                        if (item == mode) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { confirmDelete = true }
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                ) {
                    Text(text = "删除这段行程", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

/** 导出当天 GPX：写缓存文件后走系统分享 */
private fun exportGpx(context: Context, chunks: List<TrackChunk>): String {
    val exportable = GpxExporter.exportable(chunks)
    if (exportable.isEmpty()) return "当天暂无可导出的地面实测轨迹"
    return try {
        val content = GpxExporter.build(chunks)
        val file = File(context.cacheDir, GpxExporter.dayFileName(System.currentTimeMillis()))
        file.writeText(content)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "导出当天 GPX"))
        "已生成 ${file.name}"
    } catch (t: Throwable) {
        "导出失败：${t.message ?: "未知错误"}"
    }
}
