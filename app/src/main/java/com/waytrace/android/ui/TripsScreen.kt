package com.waytrace.android.ui

import android.app.DatePickerDialog
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.ActivityType
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.DiscoveredTrip
import com.waytrace.android.data.Store
import com.waytrace.android.data.Trip
import com.waytrace.android.data.TripFinder
import com.waytrace.android.data.UserPrefsBackup
import com.waytrace.android.export.GpxCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.UUID

private class TripRow(val trip: Trip, val distance: Double, val stayCount: Int, val chunkCount: Int)

/**
 * 「旅程」首页：自动发现的旅程、已保存旅程、手动新建与 GPX 导入。
 */
@Composable
fun TripsScreen(
    onOpenTrip: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val revision by Store.revision.collectAsStateWithLifecycle()

    var trips by remember { mutableStateOf<List<TripRow>>(emptyList()) }
    var discovered by remember { mutableStateOf<List<DiscoveredTrip>>(emptyList()) }
    var showEditor by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(Prefs.dismissedTrips) }
    var loading by remember { mutableStateOf(true) }
    var importBusy by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    var yearFilter by remember { mutableStateOf(0) }

    LaunchedEffect(revision, dismissed) {
        loading = true
        val data = withContext(Dispatchers.IO) {
            val allStays = Store.allStays()
            val saved = Store.trips()
            val found = TripFinder.discover(allStays, saved)
            val rows = saved.map { trip ->
                val chunks = Store.chunksForTrip(trip)
                TripRow(
                    trip = trip,
                    distance = chunksDistance(chunks, includeFlight = false),
                    stayCount = Store.staysForTrip(trip).size,
                    chunkCount = chunks.size
                )
            }
            Triple(found, rows, allStays.size)
        }
        discovered = data.first.filter { it.id !in dismissed }
        trips = data.second
        loading = false
    }

    val gpxImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importBusy = true
            val result = withContext(Dispatchers.IO) { GpxCodec.import(context, uri) }
            importBusy = false
            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            Store.refresh()
        }
    }

    fun saveDiscovered(item: DiscoveredTrip) {
        val trip = Trip(
            id = UUID.randomUUID().toString().uppercase(),
            title = item.title,
            startDate = item.startDate,
            endDate = item.endDate - 1,
            notes = item.cities.joinToString(" · "),
            coverEmoji = "🧳",
            activityRaw = null
        )
        scope.launch(Dispatchers.IO) {
            Store.saveTrip(trip)
            Store.attachChunks(trip)
            Store.refresh()
        }
    }

    fun dismiss(item: DiscoveredTrip) {
        dismissed = dismissed + item.id
        Prefs.dismissedTrips = dismissed
        UserPrefsBackup.syncToBackup()
    }

    val years = remember(trips) {
        trips.map { TimeX.year(it.trip.startDate) }.distinct().sortedDescending()
    }
    val visibleTrips = remember(trips, tab, yearFilter) {
        trips.filter { row ->
            val inTab = tab == 0 || row.trip.activityRaw != null
            val inYear = yearFilter == 0 || TimeX.year(row.trip.startDate) == yearFilter
            inTab && inYear
        }
    }
    val grouped = remember(visibleTrips) {
        visibleTrips.groupBy { row -> TimeX.year(row.trip.startDate) }
            .toSortedMap(compareByDescending { it })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(title = "旅程", subtitle = "旅程把几天的轨迹、地点和照片收在一起")
        }

        item {
            IosSegmentedControl(
                options = listOf(
                    "旅程 ${trips.count { it.trip.activityRaw == null }}",
                    "记录 ${trips.count { it.trip.activityRaw != null }}"
                ),
                selectedIndex = tab,
                onSelect = { tab = it }
            )
        }

        item { Spacer(Modifier.height(10.dp)) }

        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0 to "全部").plus(years.map { it to "$it" }).forEach { (value, label) ->
                    FlowChip(
                        "$label ${if (value == 0) visibleTrips.size else visibleTrips.count { TimeX.year(it.trip.startDate) == value }}",
                        yearFilter == value
                    ) {
                        yearFilter = value
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { showEditor = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新建旅程", fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { gpxImport.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    enabled = !importBusy,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        Icons.Filled.FileUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (importBusy) "导入中…" else "导入 GPX", fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }

        if (discovered.isNotEmpty() && tab == 0) {
            item { HSpacer(18) }
            item { SectionTitle("发现的旅程", "${discovered.size} 段") }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    items(discovered, key = { it.id }) { item ->
                        DiscoveredCard(
                            item = item,
                            onSave = { saveDiscovered(item) },
                            onDismiss = { dismiss(item) }
                        )
                    }
                }
            }
        }

        if (visibleTrips.isEmpty() && (tab != 0 || discovered.isEmpty()) && !loading) {
            item {
                HSpacer(20)
                EmptyHint(
                    icon = Icons.Filled.Luggage,
                    title = "还没有旅程",
                    detail = "当你离开常住地 80km 以上并停留多日，这里会自动发现旅程；也可以手动新建或导入 GPX。"
                )
            }
        }

        grouped.forEach { (year, list) ->
            item {
                HSpacer(18)
                SectionTitle("$year 年", "${list.size} 段")
                HSpacer(8)
            }
            items(list, key = { it.trip.id }) { row ->
                TripCard(row) { onOpenTrip(row.trip.id) }
                HSpacer(8)
            }
        }

        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("正在整理旅程…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showEditor) {
        TripEditorDialog(
            trip = null,
            onDismiss = { showEditor = false },
            onSave = { trip ->
                showEditor = false
                scope.launch(Dispatchers.IO) {
                    Store.saveTrip(trip)
                    Store.attachChunks(trip)
                }
            }
        )
    }
}

private fun activityIcon(type: ActivityType?): ImageVector = when (type) {
    ActivityType.WALKING -> Icons.Filled.DirectionsWalk
    ActivityType.RUNNING -> Icons.Filled.DirectionsRun
    ActivityType.HIKING -> Icons.Filled.Hiking
    ActivityType.CYCLING -> Icons.Filled.DirectionsBike
    null -> Icons.Filled.Luggage
}

private fun activityTint(type: ActivityType?): Color = when (type) {
    ActivityType.WALKING -> Color(0xFF34C759)
    ActivityType.RUNNING -> Color(0xFFFF9500)
    ActivityType.HIKING -> Color(0xFF2E7D5B)
    ActivityType.CYCLING -> Color(0xFF30B0C7)
    null -> Color(0xFF1D6FE0)
}

@Composable
private fun TripCard(row: TripRow, onClick: () -> Unit) {
    val trip = row.trip
    val activity = ActivityType.of(trip.activityRaw)
    val useVectorIcon = activity != null || trip.coverEmoji.isBlank() || trip.coverEmoji == "🧭" || trip.coverEmoji == "🧳"
    val badgeTint = if (activity != null) activityTint(activity) else MaterialTheme.colorScheme.primary

    WayCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(badgeTint.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                if (useVectorIcon) {
                    Icon(
                        imageVector = if (activity != null) activityIcon(activity)
                        else if (trip.coverEmoji == "🧳") Icons.Filled.Luggage
                        else Icons.Filled.Explore,
                        contentDescription = null,
                        tint = badgeTint,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Text(trip.coverEmoji, fontSize = 22.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    trip.title.ifBlank { "未命名旅程" },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(TimeX.date(trip.startDate))
                        trip.endDate?.let { append(" – ").append(TimeX.date(it)) }
                        if (trip.endDate == null) append(" · 进行中")
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${TimeX.distance(row.distance)} · ${row.stayCount} 个地点" +
                        if (activity != null) " · ${activity.title}" else "",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiscoveredCard(item: DiscoveredTrip, onSave: () -> Unit, onDismiss: () -> Unit) {
    Column(
        Modifier
            .width(250.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1D3B6F), Color(0xFF3E6AA6), Color(0xFF7AA6C8))
                )
            )
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Luggage, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("发现的旅程", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            item.title,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            "${TimeX.date(item.startDate)} – ${TimeX.date(item.endDate - 1)}",
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "${item.days} 天 · ${item.stayCount} 个地点" +
                if (item.cities.isNotEmpty()) " · ${item.cities.take(3).joinToString("、")}" else "",
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                onClick = onSave
            ) {
                Text(
                    "收入旅程",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    fontSize = 12.sp,
                    color = Color(0xFF1D3B6F),
                    fontWeight = FontWeight.SemiBold
                )
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = 0.18f),
                onClick = onDismiss
            ) {
                Text(
                    "忽略",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    fontSize = 12.sp,
                    color = Color.White
                )
            }
        }
    }
}

/** 新建 / 编辑旅程；[trip] 为空表示新建 */
@Composable
fun TripEditorDialog(
    trip: Trip?,
    onDismiss: () -> Unit,
    onSave: (Trip) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(trip?.title ?: "") }
    var notes by remember { mutableStateOf(trip?.notes ?: "") }
    var emoji by remember { mutableStateOf(trip?.coverEmoji ?: "🧭") }
    var start by remember { mutableStateOf(trip?.startDate ?: System.currentTimeMillis()) }
    var end by remember { mutableStateOf(trip?.endDate) }
    var activity by remember { mutableStateOf(trip?.activityRaw) }

    fun pickDate(initial: Long, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = initial }
        DatePickerDialog(
            context,
            { _, y, m, d ->
                onPicked(
                    Calendar.getInstance().apply {
                        timeInMillis = initial
                        set(Calendar.YEAR, y)
                        set(Calendar.MONTH, m)
                        set(Calendar.DAY_OF_MONTH, d)
                    }.timeInMillis
                )
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (trip == null) "新建旅程" else "编辑旅程") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("旅程名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("封面", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Row(
                        Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("🧭", "🧳", "🏔", "🏖", "🚴", "🥾", "🚗", "✈️", "🌊", "🏕").forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (emoji == item) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                onClick = { emoji = item }
                            ) {
                                Text(item, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp), fontSize = 16.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = TimeX.date(start),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("开始") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = end?.let { TimeX.date(it) } ?: "进行中",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("结束") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { pickDate(start) { start = it } }) { Text("选开始日期") }
                    TextButton(onClick = { pickDate(end ?: start) { end = it } }) { Text("选结束日期") }
                    TextButton(onClick = { end = null }) { Text("进行中") }
                }
                Text(
                    "出行方式（用于手动高精度记录）",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ActivityType.recordable.forEach { item ->
                        FlowChip(item.title, activity == item.raw) {
                            activity = if (activity == item.raw) null else item.raw
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("备注") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val newTrip = Trip(
                    id = trip?.id ?: UUID.randomUUID().toString().uppercase(),
                    title = title.ifBlank { "未命名旅程" },
                    startDate = start,
                    // end 为 null 表示「进行中」，不能回退到旧结束日期
                    endDate = end,
                    notes = notes,
                    coverEmoji = emoji,
                    activityRaw = activity
                )
                onSave(newTrip)
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
