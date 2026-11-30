package com.waytrace.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.PlaceType
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.Stay
import com.waytrace.android.data.TrackChunk

sealed class TimelineEntry {
    abstract val startAt: Long
    abstract val endAt: Long

    data class StayEntry(val stay: Stay) : TimelineEntry() {
        override val startAt: Long get() = stay.arrival
        override val endAt: Long get() = stay.departure ?: System.currentTimeMillis()
    }

    data class MoveEntry(
        val ids: List<String>,
        val mode: MovementMode,
        val distance: Double,
        val chunkCount: Int,
        override val startAt: Long,
        override val endAt: Long
    ) : TimelineEntry()
}

/**
 * 时间线数据组装：停留按到达时间插入，相邻「同方式」移动段在 5 分钟内自动合并。
 */
fun buildTimeline(
    chunks: List<TrackChunk>,
    stays: List<Stay>,
    descending: Boolean
): List<TimelineEntry> {
    val entries = ArrayList<TimelineEntry>()
    stays.forEach { entries.add(TimelineEntry.StayEntry(it)) }

    val sorted = chunks.sortedBy { it.startDate }
    var group = ArrayList<TrackChunk>()

    fun flushGroup() {
        if (group.isEmpty()) return
        entries.add(
            TimelineEntry.MoveEntry(
                ids = group.map { it.id },
                mode = group.first().mode,
                distance = group.sumOf { it.distance },
                chunkCount = group.size,
                startAt = group.first().startDate,
                endAt = group.last().endDate
            )
        )
        group = ArrayList()
    }

    for (chunk in sorted) {
        if (group.isEmpty()) {
            group.add(chunk)
            continue
        }
        val last = group.last()
        val gap = chunk.startDate - last.endDate
        if (last.mode == chunk.mode && gap <= 5 * 60 * 1000L) {
            group.add(chunk)
        } else {
            flushGroup()
            group.add(chunk)
        }
    }
    flushGroup()

    return if (descending) entries.sortedByDescending { it.startAt } else entries.sortedBy { it.startAt }
}

fun placeTypeIcon(type: PlaceType): ImageVector = when (type) {
    PlaceType.HOME -> Icons.Filled.Home
    PlaceType.WORK -> Icons.Filled.Work
    PlaceType.SCHOOL -> Icons.Filled.School
    PlaceType.RESTAURANT -> Icons.Filled.Restaurant
    PlaceType.CAFE -> Icons.Filled.LocalCafe
    PlaceType.MALL -> Icons.Filled.ShoppingBag
    PlaceType.HOTEL -> Icons.Filled.Hotel
    PlaceType.SIGHT -> Icons.Filled.Landscape
    PlaceType.SUPERMARKET -> Icons.Filled.ShoppingCart
    PlaceType.HAIR_SALON -> Icons.Filled.ContentCut
    PlaceType.CAR_SERVICE -> Icons.Filled.Build
    PlaceType.EXPRESS -> Icons.Filled.Inventory2
    PlaceType.WELLNESS -> Icons.Filled.Spa
    PlaceType.ENTERTAINMENT -> Icons.Filled.SportsEsports
    PlaceType.OTHER -> Icons.Filled.LocationOn
}

fun placeTypeColor(type: PlaceType): Color = when (type) {
    PlaceType.HOME -> Color(0xFF007AFF)
    PlaceType.WORK -> Color(0xFF5856D6)
    PlaceType.SCHOOL -> Color(0xFFFF9500)
    PlaceType.RESTAURANT -> Color(0xFFFF3B30)
    PlaceType.CAFE -> Color(0xFFA2845E)
    PlaceType.MALL -> Color(0xFFFF2D55)
    PlaceType.HOTEL -> Color(0xFF30B0C7)
    PlaceType.SIGHT -> Color(0xFFFFCC00)
    PlaceType.SUPERMARKET -> Color(0xFF34C759)
    PlaceType.HAIR_SALON -> Color(0xFFFF2D55)
    PlaceType.CAR_SERVICE -> Color(0xFF30B0C7)
    PlaceType.EXPRESS -> Color(0xFFFF9500)
    PlaceType.WELLNESS -> Color(0xFF34C759)
    PlaceType.ENTERTAINMENT -> Color(0xFFAF52DE)
    PlaceType.OTHER -> Color(0xFF8E8E93)
}

fun movementModeIcon(mode: MovementMode): ImageVector = when (mode) {
    MovementMode.WALKING -> Icons.Filled.DirectionsWalk
    MovementMode.RUNNING -> Icons.Filled.DirectionsRun
    MovementMode.CYCLING -> Icons.Filled.DirectionsBike
    MovementMode.AUTOMOTIVE -> Icons.Filled.DirectionsCar
    MovementMode.SUBWAY -> Icons.Filled.Subway
    MovementMode.FLYING -> Icons.Filled.Flight
    MovementMode.UNKNOWN -> Icons.Filled.Timeline
}

@Composable
fun TimelineRow(
    entry: TimelineEntry,
    onStayClick: (String) -> Unit,
    onMoveClick: (List<String>, MovementMode) -> Unit,
    isFirst: Boolean = false,
    isLast: Boolean = false
) {
    val railColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)

    if (entry is TimelineEntry.StayEntry) {
        val stay = entry.stay
        val isHere = stay.departure == null
        val tint = placeTypeColor(stay.category)
        val durationText = TimeX.duration(entry.endAt - entry.startAt)
        val categoryLabel = if (stay.category == PlaceType.OTHER) "地点" else stay.category.title
        val subtitle = if (isHere) "$categoryLabel · 已停留 $durationText" else "$categoryLabel · $durationText"

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // 左侧时间：与 iOS 保持一致，离开时间 / 「现在」置顶加粗，到达时间置底灰字
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .padding(top = 10.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = if (isHere) "现在" else TimeX.time(entry.endAt),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = TimeX.time(entry.startAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 中间连续垂直轨道 + 圆形分类图标节点
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(modifier = Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(14.dp)
                            .background(if (isFirst) Color.Transparent else railColor)
                    )
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .weight(1f)
                            .background(if (isLast && !isHere) Color.Transparent else railColor)
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(tint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = placeTypeIcon(stay.category),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // 右侧 iOS 风格停留卡片：纯白底 + 6% 主题浅底色 + 细描边
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = if (isLast) 2.dp else 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .background(tint.copy(alpha = 0.06f))
                    .border(
                        BorderStroke(
                            width = if (isHere) 1.1.dp else 0.75.dp,
                            color = if (isHere) tint.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        RoundedCornerShape(18.dp)
                    )
                    .clickable { onStayClick(stay.id) }
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stay.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        stay.mood?.let { mood ->
                            Spacer(Modifier.width(6.dp))
                            Text(text = mood.emoji, fontSize = 15.sp)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (stay.category == PlaceType.OTHER) MaterialTheme.colorScheme.onSurfaceVariant else tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else {
        val move = entry as TimelineEntry.MoveEntry
        val accent = Color(move.mode.argb)
        val speed = if (move.endAt > move.startAt) {
            move.distance / ((move.endAt - move.startAt) / 1000.0)
        } else 0.0
        val detail = buildString {
            append(TimeX.distance(move.distance))
            append(" · ")
            append(TimeX.duration(move.endAt - move.startAt))
            if (speed > 0.3) {
                append(" · ")
                append(String.format(java.util.Locale.CHINA, "%.0f km/h", speed * 3.6))
            }
        }

        // 紧凑型移动轨道行（对齐 iOS TimelineMoveRow，无笨重大卡片，相邻段间距更克制）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clickable { onMoveClick(move.ids, move.mode) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.width(48.dp))
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(accent.copy(alpha = 0.78f))
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = movementModeIcon(move.mode),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = move.mode.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 当天所有轨迹转成地图折线（含 GCJ-02 纠偏） */
fun mapLinesOf(chunks: List<TrackChunk>): List<MapLine> {
    val lines = ArrayList<MapLine>()
    for (chunk in chunks) {
        val points = chunk.points
        if (points.size < 2) continue
        lines.add(
            MapLine(
                points = points.map { ChinaCoord.toMap(it.coord) },
                colorArgb = chunk.mode.argb,
                dashed = chunk.mode == MovementMode.SUBWAY || chunk.mode == MovementMode.FLYING
            )
        )
    }
    return lines
}

@Composable
fun MapCard(
    chunks: List<TrackChunk>,
    stays: List<Stay>,
    onOpenFullScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lines = mapLinesOf(chunks)
    val pins = stays.map {
        MapPin(
            pos = ChinaCoord.toMap(com.waytrace.android.core.LatLng(it.lat, it.lon)),
            colorArgb = placeTypeColor(it.category).toArgb(),
            title = it.displayName
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
    ) {
        if (lines.isEmpty() && pins.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "今天还没有轨迹", style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "开启自动记录后，路线会实时出现在这里",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            OsmMapView(
                lines = lines,
                markers = emptyList(),
                pins = pins,
                modifier = Modifier.fillMaxSize(),
                interactive = false
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable { onOpenFullScreen() }
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Fullscreen,
                    contentDescription = "全屏地图",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "全屏", color = Color.White, fontSize = 12.sp)
            }
        }

        // 点击整张卡片也能进全屏
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { onOpenFullScreen() }
        )
    }
}
