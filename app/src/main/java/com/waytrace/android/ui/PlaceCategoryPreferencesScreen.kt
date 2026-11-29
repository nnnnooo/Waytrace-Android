package com.waytrace.android.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.PlaceType
import com.waytrace.android.data.PlaceCategoryPrefs

/**
 * 自定义常用地点类型：勾选 / 排序 / 恢复默认。
 *
 * 这里决定「调整地点选项」第一层菜单显示哪些类型、按什么顺序；
 * 未勾选的类型收进「更多类型」分组。
 */
@Composable
fun PlaceCategoryPreferencesScreen(onBack: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val pinned by PlaceCategoryPrefs.pinned.collectAsStateWithLifecycle()
    val unpinned = PlaceType.entries.filterNot { type -> pinned.any { it == type } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "地点类型",
            subtitle = "常用类型排在最前，其余收进「更多类型」",
            onBack = onBack,
            trailing = {
                IconButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    PlaceCategoryPrefs.resetToDefault()
                }) {
                    Icon(Icons.Filled.Restore, contentDescription = "恢复默认")
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                SectionHeader("已置顶（${pinned.size}）", Modifier.padding(top = 4.dp, bottom = 2.dp))
            }
            items(pinned, key = { "pinned-${it.raw}" }) { type ->
                val index = pinned.indexOf(type)
                TypeRow(
                    type = type,
                    pinned = true,
                    canMoveUp = index > 0,
                    canMoveDown = index < pinned.size - 1,
                    onMoveUp = {
                        if (index > 0) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            PlaceCategoryPrefs.move(index, index - 1)
                        }
                    },
                    onMoveDown = {
                        if (index < pinned.size - 1) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            PlaceCategoryPrefs.move(index, index + 1)
                        }
                    },
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        PlaceCategoryPrefs.toggle(type)
                    }
                )
            }

            if (unpinned.isNotEmpty()) {
                item {
                    SectionHeader("更多类型", Modifier.padding(top = 12.dp, bottom = 2.dp))
                }
                items(unpinned, key = { "unpinned-${it.raw}" }) { type ->
                    TypeRow(
                        type = type,
                        pinned = false,
                        canMoveUp = false,
                        canMoveDown = false,
                        onMoveUp = {},
                        onMoveDown = {},
                        onToggle = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            PlaceCategoryPrefs.toggle(type)
                        }
                    )
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        PlaceCategoryPrefs.resetToDefault()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("恢复默认常用类型")
                }
            }
        }
    }
}

@Composable
private fun TypeRow(
    type: PlaceType,
    pinned: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(34.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(type.emoji, fontSize = 16.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(type.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                if (pinned) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(11.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "第一层菜单第 ${PlaceCategoryPrefs.pinned.value.indexOf(type) + 1} 位",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (pinned) {
                IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "上移", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Icon(Icons.Filled.ArrowDownward, contentDescription = "下移", modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onToggle) {
                Icon(
                    if (pinned) Icons.Filled.Close else Icons.Filled.Check,
                    contentDescription = if (pinned) "取消置顶" else "加入常用",
                    modifier = Modifier.size(18.dp),
                    tint = if (pinned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
