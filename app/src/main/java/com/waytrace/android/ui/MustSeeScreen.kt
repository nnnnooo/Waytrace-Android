package com.waytrace.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.MustSeeCatalog
import com.waytrace.android.data.MustSeeKind
import com.waytrace.android.data.MustSeePlace
import com.waytrace.android.data.MustSeeStore
import com.waytrace.android.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos

private enum class MustSeeFilter(val title: String) { ALL("全部"), VISITED("已点亮"), WISH("想去"), TODO("未去") }

@Composable
fun MustSeeScreen(onBack: () -> Unit) {
    val storeRevision by Store.revision.collectAsStateWithLifecycle()
    val mustRevision by MustSeeStore.revision.collectAsStateWithLifecycle()

    var visited by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var typeChina by remember { mutableStateOf(true) }
    var filter by remember { mutableStateOf(MustSeeFilter.ALL) }
    var selected by remember { mutableStateOf<MustSeePlace?>(null) }

    LaunchedEffect(storeRevision, mustRevision) {
        val stays = withContext(Dispatchers.Default) { Store.allStays() }
        visited = withContext(Dispatchers.Default) { MustSeeStore.visitedMap(MustSeeCatalog.all, stays) }
    }

    val places = if (typeChina) MustSeeCatalog.china else MustSeeCatalog.world
    val wished = MustSeeStore.wishedIDs()
    val shown = remember(places, visited, wished, filter) {
        places.filter { place ->
            when (filter) {
                MustSeeFilter.ALL -> true
                MustSeeFilter.VISITED -> place.id in visited
                MustSeeFilter.WISH -> place.id in wished
                MustSeeFilter.TODO -> place.id !in visited
            }
        }
    }
    val litCount = places.count { it.id in visited }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 30.dp)
    ) {
        item { ScreenHeader(title = "此生必去", subtitle = "中国 100 处 · 世界 100 处", onBack = onBack) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowChip("中国 100 处", typeChina, Modifier.weight(1f)) { typeChina = true }
                FlowChip("世界 100 处", !typeChina, Modifier.weight(1f)) { typeChina = false }
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            wayProgressCard(places, visited, wished)
        }

        item {
            Spacer(Modifier.height(12.dp))
            NightSkyMap(
                places = places,
                visited = visited,
                wished = wished,
                onPick = { selected = it }
            )
        }

        item {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "点亮进度",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "$litCount / 100 · ${(litCount)}%",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            HundredGrid(places, visited, wished) { selected = it }
        }

        item {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MustSeeFilter.entries.forEach { item ->
                    FlowChip(item.title, filter == item) { filter = item }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        items(shown, key = { it.id }) { place ->
            MustSeeRow(place, visited[place.id], place.id in wished) { selected = place }
            Spacer(Modifier.height(8.dp))
        }
    }

    selected?.let { place ->
        MustSeeDetailDialog(
            place = place,
            visitedDate = visited[place.id],
            wished = place.id in wished,
            manual = MustSeeStore.isManualVisited(place.id),
            excluded = place.id in MustSeeStore.excludedIDs(),
            onToggleVisit = {
                when {
                    MustSeeStore.isManualVisited(place.id) -> MustSeeStore.clearManualVisit(place.id)
                    place.id in MustSeeStore.excludedIDs() -> MustSeeStore.setExcluded(place.id, false)
                    visited[place.id] != null -> MustSeeStore.setExcluded(place.id, true)
                    else -> MustSeeStore.toggleManualVisit(place.id)
                }
            },
            onToggleWish = { MustSeeStore.toggleWish(place.id) },
            onDismiss = { selected = null }
        )
    }
}

@Composable
private fun wayProgressCard(places: List<MustSeePlace>, visited: Map<String, Long>, wished: Set<String>) {
    val lit = places.count { it.id in visited }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(listOf(Color(0xFF101A33), Color(0xFF1D2B4D), Color(0xFF2A3B5E)))
            )
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$lit", color = Color(0xFFFFD479), fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("/ 100", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp, start = 4.dp))
            Spacer(Modifier.weight(1f))
            Text(
                "想去 ${places.count { it.id in wished }} 处",
                color = Color.White.copy(alpha = 0.75f),
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.15f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(lit / 100f)
                    .height(6.dp)
                    .background(Brush.horizontalGradient(listOf(Color(0xFFFFD479), Color(0xFFFFA94D))), RoundedCornerShape(3.dp))
            )
        }
    }
}

/** 夜空星图：坐标等距投影，已点亮连成金色星座 */
@Composable
private fun NightSkyMap(
    places: List<MustSeePlace>,
    visited: Map<String, Long>,
    wished: Set<String>,
    onPick: (MustSeePlace) -> Unit
) {
    val geo = remember(places) { GeoBox.of(places) }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF070B18), Color(0xFF101A33), Color(0xFF18233F))))
            .pointerInput(places) {
                detectTapGestures { offset ->
                    var best: MustSeePlace? = null
                    var bestDistance = 40f
                    for (place in places) {
                        val point = geo.project(place, size.width.toFloat(), size.height.toFloat())
                        val distance = abs(point.x - offset.x) + abs(point.y - offset.y)
                        if (distance < bestDistance) {
                            bestDistance = distance
                            best = place
                        }
                    }
                    best?.let(onPick)
                }
            }
    ) {
        // 背景细星
        var seed = 7L
        repeat(90) {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val x = ((seed ushr 16) % 10000) / 10000f * size.width
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val y = ((seed ushr 16) % 10000) / 10000f * size.height
            drawCircle(Color.White.copy(alpha = 0.18f), radius = 0.8.dp.toPx(), center = Offset(x, y))
        }

        val lit = places.filter { it.id in visited }.sortedBy { visited[it.id] }
        for (i in 1 until lit.size) {
            val a = geo.project(lit[i - 1], size.width, size.height)
            val b = geo.project(lit[i], size.width, size.height)
            drawLine(Color(0xFFFFD479).copy(alpha = 0.35f), a, b, strokeWidth = 1.dp.toPx())
        }

        for (place in places) {
            val point = geo.project(place, size.width, size.height)
            val isVisited = place.id in visited
            val isWished = place.id in wished
            when {
                isVisited -> {
                    drawCircle(Color(0xFFFFD479).copy(alpha = 0.16f), radius = 9.dp.toPx(), center = point)
                    drawCircle(Color(0xFFFFD479), radius = 3.dp.toPx(), center = point)
                }
                isWished -> {
                    drawCircle(Color(0xFF7FB6FF).copy(alpha = 0.9f), radius = 3.4.dp.toPx(), center = point, style = Stroke(1.2.dp.toPx()))
                }
                else -> drawCircle(Color.White.copy(alpha = 0.45f), radius = 1.6.dp.toPx(), center = point)
            }
        }
    }
}

private class GeoBox(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    fun project(place: MustSeePlace, width: Float, height: Float): Offset {
        val padX = width * 0.05f
        val padY = height * 0.08f
        val x = ((place.lon - minLon) / (maxLon - minLon).coerceAtLeast(0.001)).toFloat()
        val y = ((maxLat - place.lat) / (maxLat - minLat).coerceAtLeast(0.001)).toFloat()
        return Offset(padX + x * (width - padX * 2), padY + y * (height - padY * 2))
    }

    companion object {
        fun of(places: List<MustSeePlace>): GeoBox {
            if (places.isEmpty()) return GeoBox(-60.0, 75.0, -180.0, 180.0)
            return GeoBox(
                minLat = places.minOf { it.lat } - 2,
                maxLat = places.maxOf { it.lat } + 2,
                minLon = places.minOf { it.lon } - 2,
                maxLon = places.maxOf { it.lon } + 2
            )
        }
    }
}

@Composable
private fun HundredGrid(
    places: List<MustSeePlace>,
    visited: Map<String, Long>,
    wished: Set<String>,
    onPick: (MustSeePlace) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        for (row in 0 until 10) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 10) {
                    val index = row * 10 + col
                    val place = places.getOrNull(index)
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                when {
                                    place == null -> Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                    place.id in visited -> Brush.linearGradient(listOf(Color(0xFFFFD479), Color(0xFFFF9F43)))
                                    place.id in wished -> Brush.linearGradient(listOf(Color(0xFF2F4A78), Color(0xFF3E5F94)))
                                    else -> Brush.linearGradient(listOf(Color(0xFF20293D), Color(0xFF283349)))
                                }
                            )
                            .pointerInput(place) {
                                detectTapGestures { place?.let(onPick) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (place != null) {
                            Text(
                                if (place.id in visited) "★" else place.kind.emoji,
                                fontSize = 10.sp,
                                color = if (place.id in visited) Color(0xFF3B2A00) else Color.White.copy(alpha = 0.55f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MustSeeRow(place: MustSeePlace, visitedAt: Long?, wished: Boolean, onClick: () -> Unit) {
    WayCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MustSeeImage(
                place = place,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        place.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (wished && visitedAt == null) {
                        Text(" 想去", fontSize = 10.sp, color = Color(0xFF2F6FE0))
                    }
                }
                Text(
                    "${place.region} · ${place.kind.title}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    visitedAt?.let { "点亮于 ${TimeX.date(it)}" } ?: place.nameEn,
                    fontSize = 11.sp,
                    color = if (visitedAt != null) Color(0xFFB8860B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(if (visitedAt != null) "★" else "☆", fontSize = 20.sp, color = if (visitedAt != null) Color(0xFFFFB300) else MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun MustSeeDetailDialog(
    place: MustSeePlace,
    visitedDate: Long?,
    wished: Boolean,
    manual: Boolean,
    excluded: Boolean,
    onToggleVisit: () -> Unit,
    onToggleWish: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(place.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MustSeeImage(
                    place = place,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    small = false
                )
                Spacer(Modifier.height(10.dp))
                Text("${place.nameEn} · ${place.region}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("${place.kind.emoji} ${place.kind.title} · 半径 ${place.radiusKm.toInt()} km", fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    visitedDate?.let { "已于 ${TimeX.date(it)} 点亮" } ?: "还没到过这里",
                    fontSize = 13.sp,
                    color = if (visitedDate != null) Color(0xFFB8860B) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onToggleVisit() }) {
                Text(
                    when {
                        manual -> "取消手动点亮"
                        excluded -> "恢复自动点亮"
                        visitedDate != null -> "隐藏自动点亮"
                        else -> "点亮"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { onToggleWish(); onDismiss() }) {
                Text(if (wished) "移出想去" else "想去")
            }
        }
    )
}
