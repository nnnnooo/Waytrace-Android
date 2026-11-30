package com.waytrace.android.ui

import android.Manifest
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.widget.Toast
import java.util.Calendar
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import android.content.pm.PackageManager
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
    onOpenMap: (Long) -> Unit,
    onOpenStay: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val revision by Store.revision.collectAsStateWithLifecycle()
    val status by TrackingHub.status.collectAsStateWithLifecycle()
    var selectedDay by remember { mutableStateOf(TimeX.dayStart(System.currentTimeMillis())) }
    val chunks = remember(revision, selectedDay) { Store.chunksOfDay(selectedDay) }
    val stays = remember(revision, selectedDay) { Store.staysOfDay(selectedDay) }
    val isToday = selectedDay == TimeX.dayStart(System.currentTimeMillis())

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

    var todayKey by remember { mutableStateOf(TimeX.date(System.currentTimeMillis())) }
    // App 在前台跨过零点后要刷新日期标题与回忆卡片
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        todayKey = TimeX.date(System.currentTimeMillis())
    }
    // 异步在后台读取全量停留，避免每次定位刷新在主线程扫全库掉帧
    var allStays by remember { mutableStateOf<List<com.waytrace.android.data.Stay>>(emptyList()) }
    LaunchedEffect(revision) {
        allStays = withContext(Dispatchers.IO) { Store.allStays() }
    }
    val onThisDay = remember(allStays, selectedDay) {
        MemoriesEngine.onThisDay(selectedDay, allStays)
    }
    val reunion = remember(allStays, stays, selectedDay) {
        if (isToday) MemoriesEngine.reunion(stays, allStays) else null
    }
    var dismissedReunion by remember { mutableStateOf(Prefs.dismissedReunionDay) }
    var showOnThisDay by remember { mutableStateOf(Prefs.showOnThisDay) }
    var steps by remember { mutableStateOf<Int?>(null) }
    var stepPermissionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val stepLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        stepPermissionGranted = it
    }

    DisposableEffect(stepPermissionGranted, isToday, todayKey) {
        if (!stepPermissionGranted || !isToday) {
            steps = null
            onDispose { }
        } else {
            val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = manager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            if (sensor == null || manager == null) {
                steps = null
                onDispose { }
            } else {
                val listener = object : SensorEventListener {
                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                    override fun onSensorChanged(event: SensorEvent?) {
                        val value = event?.values?.firstOrNull() ?: return
                        if (Prefs.stepBaselineDay != todayKey) {
                            Prefs.stepBaseline = value
                            Prefs.stepBaselineDay = todayKey
                        } else if (value < Prefs.stepBaseline) {
                            // 手机重启后计步传感器归零，重置基准避免全天卡在 0 步
                            Prefs.stepBaseline = 0f
                        }
                        val base = Prefs.stepBaseline
                        steps = if (base >= 0f && value >= base) (value - base).toInt() else value.toInt()
                    }
                }
                manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                onDispose { manager.unregisterListener(listener) }
            }
        }
    }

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
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    val cal = Calendar.getInstance().apply { timeInMillis = selectedDay }
                    cal.add(Calendar.DAY_OF_MONTH, -1)
                    selectedDay = TimeX.dayStart(cal.timeInMillis)
                }) { Icon(Icons.Filled.ChevronLeft, contentDescription = "前一天") }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${TimeX.monthDay(selectedDay)} ${TimeX.weekDay(selectedDay)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isToday) "今天走过的地方，都在这里" else "这一天的足迹",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    val cal = Calendar.getInstance().apply { timeInMillis = selectedDay }
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                    val next = TimeX.dayStart(cal.timeInMillis)
                    if (next <= TimeX.dayStart(System.currentTimeMillis())) selectedDay = next
                }, enabled = !isToday) { Icon(Icons.Filled.ChevronRight, contentDescription = "后一天") }
                IconButton(onClick = {
                    val cal = Calendar.getInstance().apply { timeInMillis = selectedDay }
                    DatePickerDialog(
                        context,
                        { _, year, month, day ->
                            val picked = Calendar.getInstance().apply {
                                set(year, month, day, 0, 0, 0)
                            }.timeInMillis
                            if (picked <= System.currentTimeMillis()) selectedDay = TimeX.dayStart(picked)
                        },
                        cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                    ).show()
                }) { Icon(Icons.Filled.CalendarMonth, contentDescription = "选择日期", tint = MaterialTheme.colorScheme.primary) }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "设置")
                }
            }
        }

        if (isToday) {
            item {
                IosTrackingStatusCard(
                    activity = status.activity,
                    mode = status.mode,
                    accuracy = status.accuracy,
                    pausedUntil = status.pausedUntil,
                    enabled = Prefs.enabled,
                    activeTripId = Prefs.activeTripId,
                    lastError = status.lastError,
                    hasBackground = Permissions.hasBackgroundLocation(context),
                    showModeMenu = showModeMenu,
                    onOpenModeMenu = { showModeMenu = true },
                    onDismissModeMenu = { showModeMenu = false },
                    onSelectMode = { mode ->
                        showModeMenu = false
                        TrackingController.setMode(context, mode)
                    },
                    onEnableAllDay = { TrackingController.setEnabled(context, true) },
                    onPause = { minutes -> TrackingController.pause(context, minutes) },
                    onResume = { TrackingController.resume(context) },
                    onRequestBackground = { Permissions.openAppSettings(context) },
                    onOpenDiagnostics = onOpenSettings
                )
            }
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

        if (isToday && showOnThisDay && onThisDay.isNotEmpty()) {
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

        if (isToday && !hasLocationPermission) {
            item {
                PermissionCard(
                    onGrant = { Permissions.openAppSettings(context) }
                )
            }
        }

        item {
            MapCard(chunks = chunks, stays = stays, onOpenFullScreen = { onOpenMap(selectedDay) })
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (steps == null && isToday && !stepPermissionGranted) {
                    StatTile(
                        title = "步数（点按授权）",
                        value = "—",
                        unit = "",
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (Build.VERSION.SDK_INT >= 29) {
                                    stepLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                }
                            }
                    )
                } else if (steps != null) {
                    StatTile(title = "步", value = steps.toString(), unit = "", modifier = Modifier.weight(1f))
                }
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
            // 放在同一 Column 里让相邻时间线轨道无断层连贯衔接
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    timeline.forEachIndexed { index, entry ->
                        TimelineRow(
                            entry = entry,
                            onStayClick = onOpenStay,
                            onMoveClick = { ids, mode -> moveDialog = ids to mode },
                            isFirst = index == 0,
                            isLast = index == timeline.lastIndex
                        )
                    }
                }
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
                    text = "分享今日卡片",
                    icon = Icons.Filled.Share,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val cities = stays.mapNotNull { it.city }.distinct().joinToString("、")
                        val card = buildString {
                            appendLine("漫迹 · ${TimeX.monthDay(selectedDay)} ${TimeX.weekDay(selectedDay)}")
                            appendLine("移动 ${String.format(java.util.Locale.CHINA, "%.1f", totalDistance / 1000.0)} km")
                            appendLine("到访 ${stays.size} 个地点${if (cities.isBlank()) "" else "：$cities"}")
                        }
                        Toast.makeText(
                            context,
                            shareText(context, "waytrace-day.txt", "text/plain", card, "分享今日足迹"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
                OutlinedAction(
                    text = "导出当天 GPX",
                    icon = Icons.Filled.Download,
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
private fun IosTrackingStatusCard(
    activity: TrackActivity,
    mode: TrackingMode,
    accuracy: Float,
    pausedUntil: Long,
    enabled: Boolean,
    activeTripId: String?,
    lastError: String,
    hasBackground: Boolean,
    showModeMenu: Boolean,
    onOpenModeMenu: () -> Unit,
    onDismissModeMenu: () -> Unit,
    onSelectMode: (TrackingMode) -> Unit,
    onEnableAllDay: () -> Unit,
    onPause: (Int) -> Unit,
    onResume: () -> Unit,
    onRequestBackground: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val context = LocalContext.current
    var showPauseMenu by remember { mutableStateOf(false) }
    val paused = pausedUntil > System.currentTimeMillis()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            when {
                activeTripId != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(Color(0xFFFF9500), 9)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("正在记录 · 高精度旅程", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("徒步、跑步或骑行结束后可回到日常记录", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            Prefs.activeTripId = null
                            Prefs.activeTripMode = null
                            TrackingController.setEnabled(context, true)
                        }) { Text("结束", color = Color(0xFFFF9500)) }
                    }
                }

                paused -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.PauseCircle, contentDescription = null, tint = Color(0xFFFF9500), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("已暂停记录", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                if (pausedUntil == Long.MAX_VALUE) "不记录，也不使用定位。想继续时点“继续”。"
                                else "将在 ${TimeX.time(pausedUntil)} 自动恢复。",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onResume) { Text("继续") }
                    }
                }

                !enabled -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.RadioButtonUnchecked, contentDescription = null, tint = Color(0xFFFF3B30), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("想记录时再记录", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("现在没有在记录，也不会使用你的位置。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onEnableAllDay,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFFF9500))
                        ) { Text("开始记录", color = Color.White, modifier = Modifier.padding(vertical = 4.dp)) }
                        TextButton(
                            onClick = onEnableAllDay,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) { Text("全天自动", modifier = Modifier.padding(vertical = 4.dp)) }
                    }
                }

                !hasBackground -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("仅在使用时记录", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("建议选「始终允许」，锁屏和划走后也能完整记录。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = onRequestBackground) { Text("更改") }
                    }
                }

                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (activity == TrackActivity.STATIONARY) Color(0xFFFF9500) else Color(0xFF34C759), 9)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (activity) {
                                TrackActivity.MOVING -> "正在记录 · 移动中"
                                TrackActivity.STATIONARY -> "正在记录 · 静止休眠"
                                else -> "正在记录"
                            },
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Box {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                onClick = onOpenModeMenu
                            ) { Text(mode.title, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                            DropdownMenu(expanded = showModeMenu, onDismissRequest = onDismissModeMenu) {
                                TrackingMode.entries.forEach { item ->
                                    DropdownMenuItem(
                                        text = { Column { Text(item.title); Text(item.subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                                        trailingIcon = { if (item == mode) Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) },
                                        onClick = { onDismissModeMenu(); onSelectMode(item) }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (accuracy > 0) "±${accuracy.toInt()}m" else "等待定位",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box {
                            IconButton(onClick = { showPauseMenu = true }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Filled.Pause, contentDescription = "暂停记录", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(expanded = showPauseMenu, onDismissRequest = { showPauseMenu = false }) {
                                DropdownMenuItem(text = { Text("暂停，直到我继续") }, onClick = {
                                    showPauseMenu = false
                                    com.waytrace.android.location.TrackingController.pauseUntil(context, Long.MAX_VALUE)
                                })
                                DropdownMenuItem(text = { Text("暂停 1 小时") }, onClick = { showPauseMenu = false; onPause(60) })
                                DropdownMenuItem(text = { Text("暂停 3 小时") }, onClick = { showPauseMenu = false; onPause(180) })
                                DropdownMenuItem(text = { Text("暂停到明天早上") }, onClick = {
                                    showPauseMenu = false
                                    val cal = Calendar.getInstance().apply {
                                        add(Calendar.DAY_OF_MONTH, 1)
                                        set(Calendar.HOUR_OF_DAY, 7)
                                        set(Calendar.MINUTE, 0)
                                        set(Calendar.SECOND, 0)
                                    }
                                    com.waytrace.android.location.TrackingController.pauseUntil(context, cal.timeInMillis)
                                })
                            }
                        }
                    }
                }
            }
            if (lastError.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(lastError, fontSize = 10.sp, color = Color(0xFFC0392B))
            }
            if (enabled) {
                Spacer(Modifier.height(6.dp))
                Text(
                    if (hasBackground) "后台常驻运行中" else "仅使用期间运行 · 点上方更改权限",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { onOpenDiagnostics() }
                )
            }
        }
    }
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
                text = "需要「始终允许」定位 + 通知；再到设置里关闭电池优化，划走后才会继续记录",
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
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Filled.Download,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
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
