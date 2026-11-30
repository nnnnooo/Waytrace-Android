package com.waytrace.android.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.TrackPoint
import com.waytrace.android.data.TrackChunk
import java.io.File

/** 出行方式配色（与 iOS 一致的色系） */
val modeColors: Map<MovementMode, Color> = mapOf(
    MovementMode.WALKING to Color(0xFF34C759),
    MovementMode.RUNNING to Color(0xFFFF9500),
    MovementMode.CYCLING to Color(0xFF30B0C7),
    MovementMode.AUTOMOTIVE to Color(0xFF007AFF),
    MovementMode.SUBWAY to Color(0xFF5856D6),
    MovementMode.FLYING to Color(0xFFAF52DE),
    MovementMode.UNKNOWN to Color(0xFF8E8E93)
)

/** 轨迹抽稀到最多 [maxPoints] 个点，地图上只保留形状 */
fun decimate(points: List<TrackPoint>, maxPoints: Int = 260): List<TrackPoint> {
    if (points.size <= maxPoints) return points
    val step = (points.size - 1).toDouble() / (maxPoints - 1)
    val out = ArrayList<TrackPoint>(maxPoints)
    for (i in 0 until maxPoints) {
        out.add(points[Math.round(i * step).toInt().coerceIn(0, points.size - 1)])
    }
    return out
}

fun chunkMapLines(chunks: List<TrackChunk>, maxPoints: Int = 260, singleColor: Int? = null): List<MapLine> {
    val lines = ArrayList<MapLine>()
    for (chunk in chunks) {
        if (chunk.mode == MovementMode.FLYING) continue
        val points = chunk.points
        if (points.size < 2) continue
        val color = singleColor ?: (modeColors[chunk.mode] ?: Color.Gray).toArgb()
        lines.add(
            MapLine(
                points = decimatePoints(points.map { com.waytrace.android.core.LatLng(it.lat, it.lon) }, maxPoints),
                colorArgb = color,
                widthDp = if (chunk.mode == MovementMode.WALKING) 3.5f else 4.5f
            )
        )
    }
    return lines
}

private fun decimatePoints(points: List<com.waytrace.android.core.LatLng>, maxPoints: Int): List<com.waytrace.android.core.LatLng> {
    if (points.size <= maxPoints) return points
    val step = (points.size - 1).toDouble() / (maxPoints - 1)
    val out = ArrayList<com.waytrace.android.core.LatLng>(maxPoints)
    for (i in 0 until maxPoints) out.add(points[Math.round(i * step).toInt().coerceIn(0, points.size - 1)])
    return out
}

fun chunksDistance(chunks: List<TrackChunk>, includeFlight: Boolean = true): Double =
    chunks.filter { includeFlight || it.mode != MovementMode.FLYING }.sumOf { it.distance }

/** 分享缓存文件（GPX / JSON），返回结果文案 */
fun shareText(context: Context, fileName: String, mime: String, content: String, title: String): String {
    return try {
        val file = File(context.cacheDir, fileName)
        file.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
        "已生成 ${file.name}"
    } catch (t: Throwable) {
        "生成失败：${t.message ?: "未知错误"}"
    }
}

@Composable
fun FlowChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        ),
        modifier = modifier,
        onClick = onClick
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** iOS 风格分段选择器（柔和浅灰轨道 + 纯白激活胶囊，避免过饱和蓝色块） */
@Composable
fun IosSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(Modifier.padding(3.dp)) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(11.dp),
                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    border = if (selected) BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)) else null,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    onClick = { onSelect(index) }
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 7.dp),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun WayCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f))
    if (onClick != null) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = border,
            onClick = onClick
        ) { Box(Modifier.padding(14.dp)) { content() } }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = border
        ) { Box(Modifier.padding(14.dp)) { content() } }
    }
}

@Composable
fun EmptyHint(emoji: String, title: String, detail: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(emoji, fontSize = 32.sp)
            Spacer(Modifier.height(8.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                detail,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun EmptyHint(
    icon: ImageVector,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(tint.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                detail,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun MetricPair(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun RowSpacer(width: Int) {
    Spacer(Modifier.width(width.dp))
}

@Composable
fun DotLine(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(color)
    )
}

@Composable
fun SectionTitle(text: String, trailing: String? = null, onTrailing: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                trailing,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .let { base -> if (onTrailing != null) base.clickable(onClick = onTrailing) else base }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun LocalText(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, fontSize = 12.sp, color = color)
}

@Composable
fun HSpacer(height: Int) {
    Spacer(Modifier.height(height.dp))
}

@Composable
fun ArrangementSpacer() {
    Spacer(Modifier.width(8.dp))
}

@Composable
fun rememberContextSafe(): Context = LocalContext.current
