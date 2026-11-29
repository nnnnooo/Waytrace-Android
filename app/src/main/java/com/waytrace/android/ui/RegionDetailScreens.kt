package com.waytrace.android.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.CityStint
import com.waytrace.android.data.CountryNames
import com.waytrace.android.data.Stay
import com.waytrace.android.data.Store
import com.waytrace.android.data.WorldStats
import com.waytrace.android.location.CountryBorders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.util.Calendar
import java.util.Locale

// ---------------------------------------------------------------- 入口页

@Composable
fun CountryDetailScreen(countryCode: String, onBack: () -> Unit, onOpenStay: (String) -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var stays by remember { mutableStateOf<List<Stay>>(emptyList()) }
    LaunchedEffect(revision, countryCode) {
        stays = withContext(Dispatchers.Default) {
            Store.allStays().filter { it.countryCode?.equals(countryCode, ignoreCase = true) == true }
        }
    }
    RegionDetailScaffold(
        title = CountryNames.name(countryCode),
        subtitle = CountryNames.continent(countryCode),
        stays = stays,
        outlineCode = countryCode,
        thirdMetricTitle = "首次到访",
        fourthMetricTitle = "到访地点数",
        onBack = onBack,
        onOpenStay = onOpenStay
    )
}

@Composable
fun ProvinceDetailScreen(provinceName: String, onBack: () -> Unit, onOpenStay: (String) -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var stays by remember { mutableStateOf<List<Stay>>(emptyList()) }
    LaunchedEffect(revision, provinceName) {
        stays = withContext(Dispatchers.Default) {
            Store.allStays().filter { it.region == provinceName }
        }
    }
    RegionDetailScaffold(
        title = provinceName,
        subtitle = "中国省级足迹",
        stays = stays,
        outlineCode = null,
        thirdMetricTitle = "首次到访",
        fourthMetricTitle = "到访地点数",
        onBack = onBack,
        onOpenStay = onOpenStay
    )
}

@Composable
fun CityDetailScreen(cityName: String, onBack: () -> Unit, onOpenStay: (String) -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var stays by remember { mutableStateOf<List<Stay>>(emptyList()) }
    LaunchedEffect(revision, cityName) {
        stays = withContext(Dispatchers.Default) {
            Store.allStays().filter { it.city == cityName }
        }
    }
    RegionDetailScaffold(
        title = cityName,
        subtitle = "城市足迹",
        stays = stays,
        outlineCode = stays.firstOrNull { !it.countryCode.isNullOrBlank() }?.countryCode,
        thirdMetricTitle = "首次到访",
        fourthMetricTitle = "到访地点数",
        onBack = onBack,
        onOpenStay = onOpenStay
    )
}

// ---------------------------------------------------------------- 通用详情骨架

@Composable
private fun RegionDetailScaffold(
    title: String,
    subtitle: String,
    stays: List<Stay>,
    outlineCode: String?,
    thirdMetricTitle: String,
    fourthMetricTitle: String,
    onBack: () -> Unit,
    onOpenStay: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val days = remember(stays) { WorldStats.totalDays(stays) }
    val cityCount = remember(stays) { WorldStats.cityCount(stays) }
    val firstVisit = remember(stays) { stays.minOfOrNull { it.arrival } ?: 0L }
    val placeCount = remember(stays) { WorldStats.placeCount(stays) }
    val stints = remember(stays) { WorldStats.stints(stays) }

    val years = remember(stays) { WorldStats.yearsOf(stays) }
    var year by remember(stays) { mutableStateOf<Int?>(years.firstOrNull()) }
    var month by remember(stays) { mutableStateOf<Int?>(null) }
    var expandStint by remember { mutableStateOf<CityStint?>(null) }

    val histogram = remember(stays, year) { WorldStats.monthlyHistogram(stays, year) }

    val visibleStints = remember(stints, year, month) {
        val cal = Calendar.getInstance(Locale.CHINA)
        stints.filter { stint ->
            cal.timeInMillis = stint.start
            val y = cal.get(Calendar.YEAR)
            val m = cal.get(Calendar.MONTH)
            (year == null || y == year) && (month == null || m == month)
        }
    }

    val outline = remember(outlineCode) {
        if (outlineCode == null) emptyList() else CountryBorders.outline(context, outlineCode)
    }

    val spots = remember(stints) {
        stints.groupBy { it.city }.map { (city, list) ->
            Triple(
                LatLng(list.first().lat, list.first().lon),
                list.sumOf { it.days },
                city
            )
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = title, subtitle = subtitle, onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, bottom = 28.dp
            )
        ) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                ) {
                    RegionGlowMap(
                        outline = outline,
                        spots = spots,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (spots.isEmpty() && outline.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("暂无地图数据", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricBox("停留天数", "$days", "天", Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                    MetricBox("城市数", "$cityCount", "座", Modifier.weight(1f), ComposeColor(0xFF007AFF))
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricBox(
                        thirdMetricTitle,
                        if (firstVisit > 0) TimeX.date(firstVisit) else "—",
                        "",
                        Modifier.weight(1f),
                        ComposeColor(0xFF34C759)
                    )
                    MetricBox(fourthMetricTitle, "$placeCount", "处", Modifier.weight(1f), ComposeColor(0xFFFF9500))
                }
            }

            item { Spacer(Modifier.height(18.dp)) }
            item { SectionHeader("每一次到访") }
            item { Spacer(Modifier.height(8.dp)) }

            // 年份标签 + 12 个月柱状图
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SmallChip("全部", year == null) {
                        year = null
                        month = null
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    years.forEach { y ->
                        SmallChip("$y", year == y) {
                            year = y
                            month = null
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(10.dp)) }

            item {
                val maxValue = (histogram.maxOrNull() ?: 0).coerceAtLeast(1)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    histogram.forEachIndexed { index, value ->
                        val selected = month == index
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable {
                                    month = if (selected) null else index
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height((6 + 44 * (value.toFloat() / maxValue)).dp)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.primary.copy(alpha = if (value > 0) 0.35f else 0.12f),
                                        RoundedCornerShape(3.dp)
                                    )
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "${index + 1}",
                                fontSize = 9.sp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }

            if (visibleStints.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("这个时间段没有到访记录", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(visibleStints, key = { it.id }) { stint ->
                    StintRow(stint) {
                        if (stint.isSingleDay) {
                            stint.stayIds.firstOrNull()?.let(onOpenStay)
                        } else {
                            expandStint = stint
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    expandStint?.let { stint ->
        val dayStays = remember(stint.id) {
            val ids = stint.stayIds.toSet()
            stays.filter { it.id in ids }.sortedByDescending { it.arrival }
        }
        AlertDialog(
            onDismissRequest = { expandStint = null },
            title = { Text("${stint.city} · ${stint.days} 天") },
            text = {
                Column(
                    Modifier
                        .height(320.dp)
                        .fillMaxWidth()
                ) {
                    LazyColumn {
                        items(dayStays, key = { it.id }) { stay ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        TimeX.date(stay.arrival),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        stay.displayName,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(onClick = {
                                    expandStint = null
                                    onOpenStay(stay.id)
                                }) { Text("查看") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { expandStint = null }) { Text("关闭") } }
        )
    }
}

@Composable
private fun MetricBox(
    title: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    tint: ComposeColor
) {
    Surface(
        modifier = modifier.height(74.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = tint)
                if (unit.isNotEmpty()) {
                    Text(" $unit", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SmallChip(title: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Text(
            title,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StintRow(stint: CityStint, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("${stint.days}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stint.city,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(TimeX.date(stint.start))
                        if (!stint.isSingleDay) {
                            append(" → ")
                            append(TimeX.date(stint.end))
                        }
                        append(" · ")
                        append("${stint.days} 天 · ${stint.stayCount} 次停留")
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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

// ---------------------------------------------------------------- 光点地图

@Composable
private fun RegionGlowMap(
    outline: List<List<LatLng>>,
    spots: List<Triple<LatLng, Int, String>>,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val overlayRef = remember { arrayOfNulls<GlowOverlay>(1) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                mapRef[0] = this
                setTileSource(GaodeTileSource())
                setMultiTouchControls(true)
                setUseDataConnection(true)
                setTilesScaledToDpi(true)
                controller.setZoom(4.0)
                controller.setCenter(GeoPoint(30.0, 110.0))
                val overlay = GlowOverlay(outline, spots)
                overlays.add(overlay)
                overlayRef[0] = overlay
            }
        },
        update = { view ->
            val overlay = overlayRef[0] ?: return@AndroidView
            overlay.outline = outline
            overlay.spots = spots
            // 把视野收到有数据的范围
            val points = outline.flatten() + spots.map { it.first }
            if (points.isNotEmpty()) {
                val north = points.maxOf { it.lat }
                val south = points.minOf { it.lat }
                val east = points.maxOf { it.lon }
                val west = points.minOf { it.lon }
                if (north - south > 1e-6 || east - west > 1e-6) {
                    runCatching {
                        view.zoomToBoundingBox(
                            org.osmdroid.util.BoundingBox(north, east, south, west),
                            false,
                            48
                        )
                    }
                }
            }
            view.invalidate()
        }
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapRef[0]?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapRef[0]?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        mapRef[0]?.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapRef[0]?.onDetach()
            mapRef[0] = null
        }
    }
}

private class GlowOverlay(
    var outline: List<List<LatLng>>,
    var spots: List<Triple<LatLng, Int, String>>
) : Overlay() {

    private val stroke = Paint().apply {
        style = Paint.Style.STROKE
        isAntiAlias = true
        color = Color.argb(150, 110, 110, 120)
        strokeWidth = 1.4f
    }
    private val dotFill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(210, 52, 120, 246)
    }
    private val dotGlow = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(50, 52, 120, 246)
    }

    private val point = Point()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val projection = mapView.projection

        // 国界轮廓
        for (ring in outline) {
            if (ring.size < 3) continue
            val path = Path()
            var started = false
            for (p in ring) {
                val gcj = ChinaCoord.toMap(p)
                projection.toPixels(GeoPoint(gcj.lat, gcj.lon), point)
                if (!started) {
                    path.moveTo(point.x.toFloat(), point.y.toFloat())
                    started = true
                } else {
                    path.lineTo(point.x.toFloat(), point.y.toFloat())
                }
            }
            if (started) canvas.drawPath(path, stroke)
        }

        // 城市光点：按累计天数放大
        for ((latLng, days, _) in spots) {
            val gcj = ChinaCoord.toMap(latLng)
            projection.toPixels(GeoPoint(gcj.lat, gcj.lon), point)
            val radius = (5f + (days.coerceAtMost(60) * 0.22f)).coerceAtMost(16f)
            canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), radius * 2.0f, dotGlow)
            canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), radius, dotFill)
        }
    }
}
