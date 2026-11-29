package com.waytrace.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.MovementMode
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

@Composable
fun TimelineRow(
    entry: TimelineEntry,
    onStayClick: (String) -> Unit,
    onMoveClick: (List<String>, MovementMode) -> Unit
) {
    val title: String
    val subtitle: String
    val emoji: String
    val accent: Color

    if (entry is TimelineEntry.StayEntry) {
        val stay = entry.stay
        title = stay.displayName
        val durationText = TimeX.duration(entry.endAt - entry.startAt)
        val category = stay.category.title
        subtitle = if (stay.departure == null) {
            "$category · 停留中 · $durationText"
        } else {
            "$category · $durationText"
        }
        emoji = stay.mood?.emoji ?: stay.category.emoji
        accent = MaterialTheme.colorScheme.primary
    } else {
        val move = entry as TimelineEntry.MoveEntry
        title = move.mode.title
        val speed = if (move.endAt > move.startAt) {
            move.distance / ((move.endAt - move.startAt) / 1000.0)
        } else 0.0
        subtitle = buildString {
            append(TimeX.distance(move.distance))
            append(" · ")
            append(TimeX.duration(move.endAt - move.startAt))
            if (speed > 0.3) {
                append(" · ")
                append(String.format(java.util.Locale.CHINA, "%.0f km/h", speed * 3.6))
            }
        }
        emoji = move.mode.emoji
        accent = Color(move.mode.argb)
    }

    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.width(52.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = TimeX.time(entry.startAt),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = TimeX.time(entry.endAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            modifier = Modifier
                .width(24.dp)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Dot(color = accent, size = 9)
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable {
                    when (entry) {
                        is TimelineEntry.StayEntry -> onStayClick(entry.stay.id)
                        is TimelineEntry.MoveEntry -> onMoveClick(entry.ids, entry.mode)
                    }
                }
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = emoji, fontSize = 17.sp)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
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
    val markers = stays.map { ChinaCoord.toMap(com.waytrace.android.core.LatLng(it.lat, it.lon)) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (lines.isEmpty() && markers.isEmpty()) {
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
                markers = markers,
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
