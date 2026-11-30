package com.waytrace.android.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.Prefs
import com.waytrace.android.data.JourneyProgress
import com.waytrace.android.data.JourneyStation
import com.waytrace.android.data.StatsEngine
import com.waytrace.android.data.Store
import com.waytrace.android.data.UserPrefsBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.sin

/** 虚拟旅程：把地面总里程换算到一条经典路线上 */
@Composable
fun JourneyRouteScreen(onBack: () -> Unit) {
    var groundKm by remember { mutableStateOf(0.0) }
    var routeId by remember { mutableStateOf(Prefs.journeyRoute) }
    val revision by Store.revision.collectAsStateWithLifecycle()

    LaunchedEffect(revision) {
        val chunks = withContext(Dispatchers.Default) { Store.allChunks() }
        groundKm = chunks.filter { it.mode != MovementMode.FLYING }.sumOf { it.distance } / 1000.0
    }

    val progress = StatsEngine.journey(routeId, groundKm)
    val route = progress.route

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                title = "你的里程能走多远",
                subtitle = "地面总里程 ${String.format(Locale.CHINA, "%.1f", groundKm)} km",
                onBack = onBack
            )
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatsEngine.journeys.forEach { item ->
                    FlowChip(item.emoji + " " + item.name, routeId == item.id, Modifier.weight(1f)) {
                        routeId = item.id
                        Prefs.journeyRoute = item.id
                        UserPrefsBackup.syncToBackup()
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF2A2118), Color(0xFF4A3823), Color(0xFF6B4E2E))))
                    .padding(16.dp)
            ) {
                Text(route.blurb, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        String.format(Locale.CHINA, "%.1f", progress.km),
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        " / ${route.totalKm.toInt()} km",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${(progress.fraction * 100).toInt()}%",
                        color = Color(0xFFFFC96B),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(10.dp))
                RouteLineArtwork(progress, Modifier.fillMaxWidth().height(110.dp))
                Spacer(Modifier.height(6.dp))
                Text(
                    progress.next?.let { "下一站 ${it.name} · 还差 ${String.format(Locale.CHINA, "%.0f", (it.km - progress.km).coerceAtLeast(0.0))} km" }
                        ?: "已抵达终点 ${route.stations.lastOrNull()?.name ?: ""}，换一条路线继续吧",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp
                )
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            SectionTitle("沿途站点", "${progress.reached.size} / ${route.stations.size}")
            Spacer(Modifier.height(6.dp))
        }

        items(route.stations, key = { it.name + it.km }) { station ->
            val reached = station.km <= progress.km
            val isNext = progress.next?.name == station.name && progress.next?.km == station.km
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        when {
                            isNext -> MaterialTheme.colorScheme.primaryContainer
                            reached -> MaterialTheme.colorScheme.surface
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                reached -> Color(0xFFFFB300)
                                isNext -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outline
                            }
                        )
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        station.name,
                        fontSize = 14.sp,
                        fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal
                    )
                    if (station.note.isNotBlank()) {
                        Text(station.note, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "${station.km.toInt()} km",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (reached) {
                    Text("  已到达", fontSize = 10.sp, color = Color(0xFFB8860B))
                }
            }
        }
    }
}

@Composable
private fun RouteLineArtwork(progress: JourneyProgress, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val padX = 12.dp.toPx()
        val w = size.width - padX * 2
        val mid = size.height / 2
        val amp = size.height * 0.22f

        fun pointAt(fraction: Float): Offset {
            val x = padX + fraction.coerceIn(0f, 1f) * w
            val y = mid + sin(fraction * 7.2f) * amp
            return Offset(x, y)
        }

        val base = Path()
        val steps = 80
        for (i in 0..steps) {
            val p = pointAt(i / steps.toFloat())
            if (i == 0) base.moveTo(p.x, p.y) else base.lineTo(p.x, p.y)
        }
        drawPath(base, Color.White.copy(alpha = 0.18f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))

        val done = Path()
        val doneSteps = (steps * progress.fraction).toInt()
        for (i in 0..doneSteps) {
            val p = pointAt(i / steps.toFloat())
            if (i == 0) done.moveTo(p.x, p.y) else done.lineTo(p.x, p.y)
        }
        if (doneSteps > 0) {
            drawPath(done, Color(0xFFFFC96B), style = Stroke(3.4.dp.toPx(), cap = StrokeCap.Round))
        }

        for (station in progress.route.stations) {
            val p = pointAt((station.km / progress.route.totalKm).toFloat())
            val reached = station.km <= progress.km
            drawCircle(
                color = if (reached) Color(0xFFFFC96B) else Color.White.copy(alpha = 0.45f),
                radius = if (reached) 3.6.dp.toPx() else 2.4.dp.toPx(),
                center = p
            )
        }
    }
}
