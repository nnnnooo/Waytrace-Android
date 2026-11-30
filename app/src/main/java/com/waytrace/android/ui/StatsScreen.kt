package com.waytrace.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PersonPinCircle
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.JourneyProgress
import com.waytrace.android.data.ModeSlice
import com.waytrace.android.data.OverallStats
import com.waytrace.android.data.StatsEngine
import com.waytrace.android.data.Store
import com.waytrace.android.data.TrackChunk
import com.waytrace.android.data.TravellerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class StatsBundle(
    val overall: OverallStats,
    val profile: TravellerProfile,
    val journey: JourneyProgress,
    val chunks: List<TrackChunk>
)

@Composable
fun StatsScreen(
    onOpenRoutes: () -> Unit,
    onOpenYearReport: () -> Unit,
    onOpenJourney: () -> Unit,
    onOpenFirsts: () -> Unit,
    onOpenPortrait: () -> Unit,
    onOpenMilestones: () -> Unit
) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var bundle by remember { mutableStateOf<StatsBundle?>(null) }

    LaunchedEffect(revision) {
        bundle = withContext(Dispatchers.IO) {
            val chunks = Store.allChunks()
            val stays = Store.allStays()
            val trips = Store.trips()
            val overall = StatsEngine.overall(chunks, stays, trips)
            StatsBundle(
                overall = overall,
                profile = StatsEngine.profile(stays, chunks),
                journey = StatsEngine.journey(Prefs.journeyRoute, overall.groundDistance / 1000.0),
                chunks = chunks
            )
        }
    }

    val data = bundle
    val periodOptions = remember { listOf("周", "月", "年") }
    var periodIdx by remember { mutableStateOf(0) }
    val period = periodOptions[periodIdx]
    val periodChunks = remember(data, period) {
        val days = when (period) { "周" -> 7L; "月" -> 30L; else -> 365L }
        val from = System.currentTimeMillis() - days * 86_400_000L
        data?.chunks?.filter { it.startDate >= from } ?: emptyList()
    }
    val periodModes = remember(periodChunks) {
        StatsEngine.overall(periodChunks, emptyList(), emptyList()).modes
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 30.dp)
    ) {
        item { ScreenHeader(title = "统计", subtitle = "把里程、方式和故事摊开看看") }

        item {
            IosSegmentedControl(
                options = periodOptions,
                selectedIndex = periodIdx,
                onSelect = { periodIdx = it }
            )
        }

        item { Spacer(Modifier.height(12.dp)) }

        if (data == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                    Text("正在计算…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (data != null) {
            val o = data.overall
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF1C2B4A), Color(0xFF2A4670), Color(0xFF40688F))))
                        .padding(18.dp)
                ) {
                    Text("地面总里程", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            String.format(java.util.Locale.CHINA, "%.1f", o.groundDistance / 1000.0),
                            color = Color.White,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(" km", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Text(
                        "飞行 ${String.format(java.util.Locale.CHINA, "%.0f", o.flyDistance / 1000.0)} km · " +
                            "记录 ${o.dayCount} 天 · ${o.countryCount} 国 ${o.cityCount} 城",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp
                    )
                    o.firstDay?.let { first ->
                        Text(
                            "${TimeX.date(first)} 开始记录" + (o.lastDay?.let { " · 最近 ${TimeX.date(it)}" } ?: ""),
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMini("停留", "${o.stayCount}", "处", Modifier.weight(1f))
                    StatMini("旅程", "${o.tripCount}", "段", Modifier.weight(1f))
                    StatMini("城市", "${o.cityCount}", "座", Modifier.weight(1f))
                    StatMini("国家", "${o.countryCount}", "个", Modifier.weight(1f))
                }
            }

            item {
                Spacer(Modifier.height(12.dp))
                StatsEntryCard(
                    title = "走过的路",
                    subtitle = "今天、本周、本月、今年，所有轨迹叠在一张地图上",
                    icon = Icons.Filled.Map,
                    tint = Color(0xFF1D6FE0),
                    onClick = onOpenRoutes
                )
            }
            item {
                Spacer(Modifier.height(10.dp))
                StatsEntryCard(
                    title = "年度足迹",
                    subtitle = "这一年走了多远、去了哪里，可以分享",
                    icon = Icons.Filled.AutoStories,
                    tint = Color(0xFFC77A20),
                    onClick = onOpenYearReport
                )
            }

            item {
                Spacer(Modifier.height(14.dp))
                SectionTitle("出行方式分布")
                Spacer(Modifier.height(8.dp))
                WayCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModeDonut(periodModes, Modifier.size(132.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            periodModes.take(5).forEach { slice ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                    Dot(modeColors[slice.mode] ?: Color.Gray, 8)
                                    Spacer(Modifier.width(6.dp))
                                    Text(slice.mode.title, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text(
                                        "${(slice.ratio * 100).toInt()}%",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (periodModes.isEmpty()) Text("还没有轨迹数据", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                SectionTitle("走过的路", "全部路线", onTrailing = onOpenRoutes)
                Spacer(Modifier.height(8.dp))
                WayCard(onClick = onOpenRoutes) {
                    Column {
                        RouteArtwork(data.chunks, Modifier.fillMaxWidth().height(150.dp))
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${data.chunks.count { it.mode != MovementMode.FLYING }} 段轨迹 · ${o.cityCount} 座城市",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                SectionTitle("你的故事")
                Spacer(Modifier.height(8.dp))
                TravellerCard(data.profile, onOpenPortrait)
            }

            item {
                Spacer(Modifier.height(14.dp))
                SectionTitle("你的里程能走多远", "换一条路线", onTrailing = onOpenJourney)
                Spacer(Modifier.height(8.dp))
                JourneyCard(data.journey, onOpenJourney)
            }

            item {
                Spacer(Modifier.height(12.dp))
                StatsEntryCard(
                    title = "里程碑",
                    subtitle = "第一个国家、百公里徒步与更多徽章",
                    icon = Icons.Filled.EmojiEvents,
                    tint = Color(0xFFD9820B),
                    onClick = onOpenMilestones
                )
            }

            item {
                Spacer(Modifier.height(10.dp))
                StatsEntryCard(
                    title = "你的「第一次」",
                    subtitle = "第一次出国、新国家、新城市与天涯海角",
                    icon = Icons.Filled.AutoAwesome,
                    tint = Color(0xFFAF52DE),
                    onClick = onOpenFirsts
                )
            }
        }
    }
}

@Composable
private fun StatsEntryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    WayCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tint.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatMini(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f))
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("$label $unit", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ModeDonut(modes: List<ModeSlice>, modifier: Modifier = Modifier) {
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        val total = modes.sumOf { it.distance }
        val radius = size.minDimension / 2 - 4.dp.toPx()
        val center = Offset(size.width / 2, size.height / 2)
        if (total <= 0.0) {
            drawCircle(emptyColor, radius = radius, center = center, style = Stroke(16.dp.toPx()))
            return@Canvas
        }
        var start = -90f
        for (slice in modes) {
            val sweep = (slice.distance / total * 360.0).toFloat()
            drawArc(
                color = modeColors[slice.mode] ?: Color.Gray,
                startAngle = start,
                sweepAngle = (sweep - 1.2f).coerceAtLeast(0.4f),
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round)
            )
            start += sweep
        }
    }
}

@Composable
private fun TravellerCard(profile: TravellerProfile, onOpen: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    WayCard(onClick = onOpen) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PersonPinCircle,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(profile.summary, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            if (profile.traits.isNotEmpty()) {
                profile.traits.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 3.dp)) {
                        row.forEach { trait ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(Modifier.padding(9.dp)) {
                                    Text(trait.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(trait.detail, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            ProfileBar("夜间出行", profile.nightRatio)
            ProfileBar("清晨出发", profile.earlyRatio)
            ProfileBar("步行", profile.walkRatio)
            ProfileBar("骑行", profile.cycleRatio)
            ProfileBar("乘车", profile.autoRatio)
            ProfileBar("新地点", profile.newPlaceRatio)
            ProfileBar("在家", profile.homeRatio)
        }
    }
}

@Composable
private fun ProfileBar(label: String, ratio: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, fontSize = 10.sp, modifier = Modifier.width(56.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            Modifier
                .weight(1f)
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(ratio.coerceIn(0f, 1f))
                    .height(5.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
            )
        }
        Text("${(ratio * 100).toInt()}%", fontSize = 9.sp, modifier = Modifier.width(34.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun JourneyCard(progress: JourneyProgress, onOpen: () -> Unit) {
    val routeTint = Color(0xFFFF9500)
    WayCard(onClick = onOpen) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(routeTint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Route, contentDescription = null, tint = routeTint, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(progress.route.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(progress.route.blurb, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "${(progress.fraction * 100).toInt()}%",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.fraction)
                        .height(8.dp)
                        .background(Brush.horizontalGradient(listOf(Color(0xFFFFB300), Color(0xFFFF7A00))), RoundedCornerShape(4.dp))
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                progress.next?.let {
                    "已到 ${progress.reached.lastOrNull()?.name ?: "起点"}，下一站 ${it.name}（还差 ${String.format(java.util.Locale.CHINA, "%.0f", (it.km - progress.km).coerceAtLeast(0.0))} km）"
                } ?: "已经走完全程，抵达 ${progress.route.stations.lastOrNull()?.name ?: "终点"}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row {
                progress.reached.takeLast(4).forEach { station ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(
                            station.name,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

/** 全历史路线缩略图：按经纬度等距投影，画成暗底金色线 */
@Composable
fun RouteArtwork(chunks: List<TrackChunk>, modifier: Modifier = Modifier) {
    val polylines = remember(chunks) {
        val points = ArrayList<Pair<Float, Float>>()
        for (chunk in chunks.take(800)) {
            if (chunk.mode == MovementMode.FLYING) continue
            points.add(chunk.minLat.toFloat() to chunk.minLon.toFloat())
            points.add(chunk.maxLat.toFloat() to chunk.maxLon.toFloat())
        }
        val minLat = points.minOfOrNull { it.first } ?: 0f
        val maxLat = points.maxOfOrNull { it.first } ?: 1f
        val minLon = points.minOfOrNull { it.second } ?: 0f
        val maxLon = points.maxOfOrNull { it.second } ?: 1f
        val list = ArrayList<List<Offset>>()
        for (chunk in chunks.take(800)) {
            if (chunk.mode == MovementMode.FLYING) continue
            val pts = chunk.points
            if (pts.size < 2) continue
            val sampled = if (pts.size > 60) {
                (0 until 60).map { i -> pts[Math.round(i * (pts.size - 1) / 59.0).toInt().coerceIn(0, pts.size - 1)] }
            } else pts
            list.add(
                sampled.map { p ->
                    Offset(
                        ((p.lon.toFloat() - minLon) / (maxLon - minLon).coerceAtLeast(0.001f)).coerceIn(0f, 1f),
                        ((maxLat - p.lat.toFloat()) / (maxLat - minLat).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
                    )
                }
            )
        }
        list
    }

    Canvas(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF141D33))))
    ) {
        val pad = 10.dp.toPx()
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        for (line in polylines) {
            if (line.size < 2) continue
            val path = Path()
            line.forEachIndexed { index, point ->
                val x = pad + point.x * w
                val y = pad + point.y * h
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Color(0xFFFFC96B).copy(alpha = 0.72f), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        }
        if (polylines.isEmpty()) {
            drawCircle(Color(0xFFFFC96B).copy(alpha = 0.4f), radius = 2.dp.toPx(), center = Offset(size.width / 2, size.height / 2))
        }
    }
}
