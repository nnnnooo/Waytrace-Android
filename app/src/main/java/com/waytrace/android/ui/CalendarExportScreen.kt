package com.waytrace.android.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.PlaceType
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.Store
import com.waytrace.android.data.Stay
import com.waytrace.android.export.CalendarExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * 导出至系统日历（完整版），配置项与 iOS `CalendarExportView` 一一对应。
 */
@Composable
fun CalendarExportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val revision by Store.revision.collectAsStateWithLifecycle()
    var allStays by remember { mutableStateOf<List<Stay>>(emptyList()) }
    LaunchedEffect(revision) {
        allStays = withContext(Dispatchers.IO) { Store.allStays() }
    }

    var markerVersion by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(CalendarExport.Mode.UNSYNCED) }
    var rangeStart by remember { mutableStateOf(TimeX.dayStart(System.currentTimeMillis()) - 6 * 86_400_000L) }
    var rangeEnd by remember { mutableStateOf(TimeX.dayEnd(System.currentTimeMillis())) }

    var calendarMode by remember { mutableStateOf(CalendarExport.calendarMode) }
    var defaultCalendarId by remember { mutableStateOf(CalendarExport.defaultCalendarId) }
    var byCategory by remember { mutableStateOf(CalendarExport.calendarByCategory) }
    var titleFormat by remember { mutableStateOf(CalendarExport.titleFormat) }
    var includeNotes by remember { mutableStateOf(CalendarExport.includeDetailsInNotes) }
    var includeUnlabeled by remember { mutableStateOf(CalendarExport.includeUnlabeledStays) }
    var excluded by remember { mutableStateOf(CalendarExport.excludedCategories) }
    var showActionInDetail by remember { mutableStateOf(CalendarExport.showActionInStayDetail) }

    var calendars by remember { mutableStateOf<List<CalendarExport.CalendarAccount>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    /** 用户显式取消的 ID；后台定位刷新候选列表时不能被重置成全选 */
    var userDeselected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pickerTarget by remember { mutableStateOf<PickerTarget?>(null) }
    var showTitleDialog by remember { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(CalendarExport.hasPermission(context)) }
    var exporting by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionGranted = CalendarExport.hasPermission(context)
        calendars = if (permissionGranted) CalendarExport.writableCalendars(context) else emptyList()
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) calendars = withContext(Dispatchers.IO) { CalendarExport.writableCalendars(context) }
    }

    val candidates = remember(allStays, mode, rangeStart, rangeEnd, includeUnlabeled, excluded, markerVersion) {
        CalendarExport.candidateStays(
            allStays = allStays,
            mode = mode,
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            already = CalendarExport.exportedStayIds,
            excluded = excluded,
            requireLabel = !includeUnlabeled
        )
    }

    LaunchedEffect(candidates) {
        // 新增候选默认勾选，但保留用户手动取消的选择
        selectedIds = candidates.map { it.id }.toSet() - userDeselected
    }

    fun persistAndRefresh() {
        CalendarExport.calendarMode = calendarMode
        CalendarExport.defaultCalendarId = defaultCalendarId
        CalendarExport.calendarByCategory = byCategory
        CalendarExport.titleFormat = titleFormat
        CalendarExport.includeDetailsInNotes = includeNotes
        CalendarExport.includeUnlabeledStays = includeUnlabeled
        CalendarExport.excludedCategories = excluded
        CalendarExport.showActionInStayDetail = showActionInDetail
    }

    fun runExport() {
        val picked = candidates.filter { it.id in selectedIds }
        if (picked.isEmpty()) {
            toast(context, "没有勾选任何记录")
            return
        }
        if (!permissionGranted) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
            )
            return
        }
        persistAndRefresh()
        exporting = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { CalendarExport.export(context, picked) }
                markerVersion += 1
                val message = when {
                    result.exported == 0 -> result.message ?: "导出失败"
                    result.failed == 0 -> "已写入 ${result.exported} 条日程"
                    else -> "已写入 ${result.exported} 条，失败 ${result.failed} 条：${result.message ?: ""}"
                }
                toast(context, message)
            } catch (t: Throwable) {
                toast(context, "导出失败：${t.message ?: "未知错误"}")
            } finally {
                exporting = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "导出至日历",
            subtitle = "与系统日历双向互通，可换机恢复导出标记",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ExportSection(title = "导出范围") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalendarExport.Mode.entries.forEach { item ->
                            ModeChip(
                                text = item.title,
                                selected = mode == item,
                                modifier = Modifier.weight(1f)
                            ) {
                                mode = item
                            }
                        }
                    }
                    Text(
                        text = mode.subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )

                    if (mode == CalendarExport.Mode.DATE_RANGE) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            RangeField(
                                label = "开始时间",
                                value = CalendarExport.dateTimeText(rangeStart),
                                modifier = Modifier.weight(1f)
                            ) {
                                pickDateTime(context, rangeStart) { picked ->
                                    rangeStart = picked
                                    if (rangeEnd <= rangeStart) {
                                        rangeEnd = rangeStart + 86_400_000L
                                    }
                                }
                            }
                            RangeField(
                                label = "结束时间",
                                value = CalendarExport.dateTimeText(rangeEnd),
                                modifier = Modifier.weight(1f)
                            ) {
                                pickDateTime(context, rangeEnd) { picked ->
                                    rangeEnd = picked
                                    if (rangeEnd <= rangeStart) {
                                        rangeStart = rangeEnd - 86_400_000L
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "待导出（${candidates.size}）",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        val all = candidates.map { it.id }.toSet()
                        if (selectedIds.size == candidates.size) {
                            selectedIds = emptySet()
                            userDeselected = all
                        } else {
                            selectedIds = all
                            userDeselected = emptySet()
                        }
                    }) {
                        Text(if (selectedIds.size == candidates.size && candidates.isNotEmpty()) "取消全选" else "全选")
                    }
                }
            }

            if (candidates.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(vertical = 26.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "这个范围内没有可导出的停留",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(candidates, key = { it.id }) { stay ->
                    CandidateRow(
                        stay = stay,
                        checked = stay.id in selectedIds,
                        onToggle = {
                            if (stay.id in selectedIds) {
                                selectedIds -= stay.id
                                userDeselected += stay.id
                            } else {
                                selectedIds += stay.id
                                userDeselected -= stay.id
                            }
                        }
                    )
                }
            }

            item {
                Button(
                    onClick = { runExport() },
                    enabled = !exporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        if (exporting) "正在写入日历…" else "导出所选 ${selectedIds.size} 条",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            item {
                ExportSection(title = "默认日历") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalendarExport.CalendarMode.entries.forEach { item ->
                            ModeChip(
                                text = item.title,
                                selected = calendarMode == item,
                                modifier = Modifier.weight(1f)
                            ) { calendarMode = item }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (calendarMode == CalendarExport.CalendarMode.SINGLE) {
                        CalendarRow(
                            title = "写入到这个日历",
                            value = calendars.firstOrNull { it.id.toString() == defaultCalendarId }?.label
                                ?: (if (defaultCalendarId.isBlank()) "系统默认" else "已失效的日历"),
                            onClick = { pickerTarget = PickerTarget.Default }
                        )
                    } else {
                        PlaceType.entries.forEach { type ->
                            CalendarRow(
                                title = type.emoji + " " + type.title,
                                value = byCategory[type.raw]?.let { id ->
                                    calendars.firstOrNull { it.id.toString() == id }?.label
                                } ?: "跟随默认日历",
                                onClick = { pickerTarget = PickerTarget.Category(type.raw) }
                            )
                        }
                    }
                    if (!permissionGranted) {
                        TextButton(onClick = {
                            permissionLauncher.launch(
                                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                            )
                        }) { Text("授权读取系统日历") }
                    }
                }
            }

            item {
                ExportSection(title = "标题与备注") {
                    CalendarRow(
                        title = "标题格式",
                        value = titleFormat.title,
                        onClick = { showTitleDialog = true }
                    )
                    Text(
                        text = "示例：${titleFormat.example}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 6.dp)
                    )
                    ToggleRow(
                        title = "备注中包含地址、时段与心情",
                        subtitle = "心情只写 Emoji，不再出现「心情：开心」这类文字",
                        checked = includeNotes
                    ) { includeNotes = it }
                    ToggleRow(
                        title = "包含未标记类型的停留",
                        subtitle = "关闭后只导出已标记地点类型或地标的记录",
                        checked = includeUnlabeled
                    ) { includeUnlabeled = it }
                    ToggleRow(
                        title = "在停留详情中显示快捷导出",
                        subtitle = "详情页右上角菜单出现「导出到日历」",
                        checked = showActionInDetail
                    ) { showActionInDetail = it }
                }
            }

            item {
                ExportSection(title = "排除类型") {
                    Text(
                        "勾选的类型不会出现在待导出列表里",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlaceType.entries.forEach { type ->
                            val on = excluded.contains(type.raw)
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (on) MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .clickable {
                                        excluded = if (on) excluded - type.raw else excluded + type.raw
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(type.emoji, fontSize = 12.sp)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    type.title,
                                    fontSize = 11.sp,
                                    color = if (on) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "已导出标记：${CalendarExport.exportedStayIds.size} 条",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            CalendarExport.clearExportedMarkers()
                            markerVersion += 1
                            toast(context, "已清除导出标记，下次会重新导出全部记录")
                        }) { Text("清除标记") }
                    }
                }
            }

            item { Spacer(Modifier.height(28.dp)) }
        }
    }

    // 每次修改配置立刻持久化（与 iOS 一致，设置即生效）
    LaunchedEffect(
        calendarMode, defaultCalendarId, byCategory, titleFormat,
        includeNotes, includeUnlabeled, excluded, showActionInDetail
    ) {
        persistAndRefresh()
    }

    val target = pickerTarget
    if (target != null) {
        CalendarPickerDialog(
            calendars = calendars,
            allowDefault = target is PickerTarget.Category,
            onDismiss = { pickerTarget = null },
            onPick = { picked ->
                when (target) {
                    is PickerTarget.Default -> defaultCalendarId = picked?.id?.toString() ?: ""
                    is PickerTarget.Category -> {
                        byCategory = byCategory.toMutableMap().apply {
                            if (picked == null) remove(target.raw) else put(target.raw, picked.id.toString())
                        }
                    }
                }
                pickerTarget = null
            }
        )
    }

    if (showTitleDialog) {
        AlertDialog(
            onDismissRequest = { showTitleDialog = false },
            title = { Text("标题格式") },
            text = {
                Column {
                    CalendarExport.TitleFormat.entries.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    titleFormat = item
                                    showTitleDialog = false
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    item.example,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (titleFormat == item) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showTitleDialog = false }) { Text("关闭") } }
        )
    }
}

private sealed interface PickerTarget {
    data object Default : PickerTarget
    data class Category(val raw: String) : PickerTarget
}

@Composable
private fun ExportSection(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp)
    ) {
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        content()
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun RangeField(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CalendarRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 9.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(
            value,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.width(4.dp))
        Text("›", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp)
            Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CandidateRow(stay: Stay, checked: Boolean, onToggle: () -> Unit) {
    val remaining = (stay.departure ?: stay.arrival) - stay.arrival
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onToggle() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (checked) MaterialTheme.colorScheme.primary else Color.Transparent)
                .border(
                    1.dp,
                    if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(6.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(stay.category.emoji, fontSize = 16.sp)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stay.displayName,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Text(
                CalendarExport.rangeText(stay.arrival, stay.departure ?: stay.arrival),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            TimeX.duration(remaining),
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun CalendarPickerDialog(
    calendars: List<CalendarExport.CalendarAccount>,
    allowDefault: Boolean,
    onDismiss: () -> Unit,
    onPick: (CalendarExport.CalendarAccount?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择日历") },
        text = {
            Column {
                if (allowDefault) {
                    Text(
                        "跟随默认日历",
                        fontSize = 13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPick(null) }
                            .padding(vertical = 9.dp)
                    )
                }
                if (calendars.isEmpty()) {
                    Text(
                        "没有可写入的日历，请先在系统「日历」中创建",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    calendars.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(item) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.displayName, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            if (item.primary) {
                                Text(
                                    "默认",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** iOS 原生的日期 + 时间两步选择；开始时间晚于结束时间时自动顺延 */
private fun pickDateTime(context: Context, initial: Long, onPicked: (Long) -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = initial }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    cal.set(year, month, day, hour, minute, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    onPicked(cal.timeInMillis)
                },
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                true
            ).show()
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
