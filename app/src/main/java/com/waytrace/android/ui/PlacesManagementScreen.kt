package com.waytrace.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.PlaceCategoryPrefs
import com.waytrace.android.data.PlaceEntry
import com.waytrace.android.data.PlaceIndex
import com.waytrace.android.data.PlaceRule
import com.waytrace.android.data.Store
import com.waytrace.android.core.PlaceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 地点列表筛选 */
enum class PlaceFilter(val title: String) {
    ALL("全部"),
    TAGGED("已标记"),
    UNTAGGED("未标记"),
    ACTIVE("活跃"),
    INACTIVE("不活跃")
}

/**
 * 「足迹 → 地点」管理页。
 *
 * 规则（PlaceRule）优先展示，其余历史停留按 75m / 同名 200m 聚类。
 */
@Composable
fun PlacesManagementScreen(
    onBack: () -> Unit,
    onOpenEditor: (PlaceEntry) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val revision by Store.revision.collectAsStateWithLifecycle()
    var entries by remember { mutableStateOf<List<PlaceEntry>>(emptyList()) }
    var rules by remember { mutableStateOf<List<PlaceRule>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PlaceFilter.ALL) }
    var showCategories by remember { mutableStateOf(false) }

    val pinned by PlaceCategoryPrefs.pinned.collectAsStateWithLifecycle()

    LaunchedEffect(revision) {
        loading = true
        val data = withContext(Dispatchers.Default) {
            val ruleList = Store.allRules()
            val stays = Store.allStays()
            ruleList to PlaceIndex.build(ruleList, stays)
        }
        rules = data.first
        entries = data.second
        loading = false
    }

    val activeRuleCount = rules.count { it.isActive }

    val filtered = remember(entries, query, filter) {
        val q = query.trim().lowercase()
        entries.filter { entry ->
            val matchesQuery = q.isEmpty() || entry.searchText.contains(q)
            val matchesFilter = when (filter) {
                PlaceFilter.ALL -> true
                PlaceFilter.TAGGED -> entry.hasExplicitCategory
                PlaceFilter.UNTAGGED -> !entry.hasExplicitCategory
                PlaceFilter.ACTIVE -> entry.isActiveRule
                PlaceFilter.INACTIVE -> entry.isRule && !entry.isActiveRule
            }
            matchesQuery && matchesFilter
        }
    }

    if (showCategories) {
        PlaceCategoryPreferencesScreen(onBack = { showCategories = false })
        return
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "地点", subtitle = "${entries.size} 个地点", onBack = onBack)

        Column(Modifier.padding(horizontal = 14.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索名称、城市、街道", fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "清空")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // 左：地点类型入口
                SummaryCard(
                    value = "${pinned.size}",
                    title = "地点类型",
                    icon = Icons.Filled.Tag,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showCategories = true
                    }
                )
                // 右：活跃地点筛选
                SummaryCard(
                    value = "$activeRuleCount",
                    title = "活跃地点",
                    icon = Icons.Filled.Place,
                    tint = Color(0xFF34C759),
                    selected = filter == PlaceFilter.ACTIVE,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        filter = if (filter == PlaceFilter.ACTIVE) PlaceFilter.ALL else PlaceFilter.ACTIVE
                    }
                )
            }

            Spacer(Modifier.height(12.dp))

            val filterScroll = rememberScrollState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(filterScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlaceFilter.entries.forEach { item ->
                    FilterPill(
                        title = item.title,
                        selected = filter == item,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            filter = item
                        }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在整理地点…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有符合条件的地点", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp, end = 14.dp, bottom = 24.dp
                )
            ) {
                items(filtered, key = { it.id }) { entry ->
                    PlaceRow(entry) { onOpenEditor(entry) }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    value: String,
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(88.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = if (selected) 4.dp else 1.dp,
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        onClick = onClick
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(value, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                Modifier
                    .size(40.dp)
                    .background(tint.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun FilterPill(title: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Text(
            title,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            fontSize = 13.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PlaceRow(entry: PlaceEntry, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(entry.category.emoji, fontSize = 17.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append(entry.category.title)
                        append(" · 到访 ")
                        append(entry.visitCount)
                        append(" 次")
                        if (entry.lastVisit > 0) {
                            append(" · 最近 ")
                            append(TimeX.monthDay(entry.lastVisit))
                        }
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                entry.isRule && !entry.isActiveRule -> Pill("不活跃", MaterialTheme.colorScheme.surfaceVariant)
                entry.isRule -> Pill("${entry.radius.toInt()} m", MaterialTheme.colorScheme.primaryContainer)
                else -> Unit
            }
        }
    }
}

@Composable
private fun Pill(text: String, background: Color) {
    Box(
        Modifier
            .background(background, RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
