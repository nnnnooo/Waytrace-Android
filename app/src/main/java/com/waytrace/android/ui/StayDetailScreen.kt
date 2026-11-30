package com.waytrace.android.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.PlaceType
import com.waytrace.android.core.StayMood
import com.waytrace.android.core.TagState
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.Store
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun StayDetailScreen(stayId: String, onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    val stay = remember(stayId, revision) { Store.stay(stayId) }

    if (stay == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenHeader(title = "停留详情", onBack = onBack)
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "这条记录已不存在", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }

    var name by remember(stayId) { mutableStateOf(stay.customName ?: "") }
    var note by remember(stayId) { mutableStateOf(stay.note ?: "") }
    var startText by remember(stayId) { mutableStateOf(TimeX.time(stay.arrival)) }
    var endText by remember(stayId) { mutableStateOf(TimeX.time(stay.departure ?: stay.arrival)) }
    var category by remember(stayId) { mutableStateOf(stay.category) }
    var mood by remember(stayId) { mutableStateOf(stay.mood) }
    var showDelete by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stay.displayName,
            subtitle = "${TimeX.time(stay.arrival)} - " +
                (stay.departure?.let { TimeX.time(it) } ?: "现在") +
                " · ${TimeX.duration(stay.durationMillis)}",
            onBack = onBack,
            trailing = {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "更多操作",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (com.waytrace.android.export.CalendarExport.showActionInStayDetail) {
                            DropdownMenuItem(
                                text = { Text("导出到日历") },
                                leadingIcon = {
                                    Icon(Icons.Filled.DateRange, contentDescription = null)
                                },
                                onClick = {
                                    showMenu = false
                                    scope.launch {
                                        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            com.waytrace.android.export.CalendarExport.exportSingle(context, stay)
                                        }
                                        android.widget.Toast.makeText(
                                            context, result.second, android.widget.Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("删除停留", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                showMenu = false
                                showDelete = true
                            }
                        )
                    }
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("自定义名称") },
                placeholder = { Text(stay.placeName ?: "给这个地方起个名字") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))
            SectionHeader(title = "地点类型")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlaceType.entries.forEach { item ->
                    val selected = item == category
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surface
                            )
                            .clickable { category = item }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = item.emoji, fontSize = 14.sp)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "心情")
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MoodChip(label = "无", selected = mood == null) { mood = null }
                StayMood.entries.forEach { item ->
                    MoodChip(
                        label = item.emoji,
                        selected = mood == item,
                        onClick = { mood = item }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "时间")
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = startText,
                    onValueChange = { startText = it },
                    label = { Text("到达 HH:mm") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = endText,
                    onValueChange = { endText = it },
                    label = { Text("离开 HH:mm") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "备注")
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("记点什么…") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = {
                    // 编辑期间后台可能补全了逆地理/分类/心情，保存时以库里最新记录为底
                    val latest = Store.stay(stayId) ?: stay
                    val newArrival = applyTime(latest.arrival, startText) ?: latest.arrival
                    var newEnd = applyTime(latest.departure ?: latest.arrival, endText) ?: latest.departure
                    if (newEnd != null && newEnd <= newArrival) newEnd = newArrival + 60_000L
                    Store.saveStay(
                        latest.copy(
                            customName = name.trim().takeIf { it.isNotEmpty() },
                            categoryRaw = category.raw,
                            tagStateRaw = TagState.TAGGED,
                            moodRaw = mood?.raw,
                            note = note.trim().takeIf { it.isNotEmpty() },
                            arrival = newArrival,
                            departure = newEnd
                        )
                    )
                    onBack()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(text = "保存", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("删除这条停留？") },
            text = { Text("删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    Store.deleteStay(stay.id)
                    onBack()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun MoodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, fontSize = 18.sp)
    }
}

/** 把 "HH:mm" 应用到 base 所在的同一天 */
private fun applyTime(base: Long, text: String): Long? {
    val parts = text.trim().split(":")
    if (parts.size != 2) return null
    val hour = parts[0].trim().toIntOrNull() ?: return null
    val minute = parts[1].trim().toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    val calendar = Calendar.getInstance()
    calendar.timeInMillis = base
    calendar.set(Calendar.HOUR_OF_DAY, hour)
    calendar.set(Calendar.MINUTE, minute)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}
