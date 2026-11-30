package com.waytrace.android.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.PlaceType
import com.waytrace.android.data.PlaceCategoryPrefs
import com.waytrace.android.data.PlaceEntry
import com.waytrace.android.data.PlaceRule
import com.waytrace.android.data.Store
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.util.UUID
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * 「调整地点选项」。
 *
 * 顶部地图用单个 Overlay 绘制半径圈（活跃蓝色实线 / 不活跃灰色虚线）、中心图钉，
 * 以及可切换的「原始坐标点」散点（周边 600m 内历史停留）。
 */
@Composable
fun PlaceRuleEditorScreen(
    entry: PlaceEntry,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val existingRule = remember(entry) { Store.allRules().firstOrNull { it.id == entry.ruleId } }

    var name by remember { mutableStateOf(entry.name) }
    var category by remember { mutableStateOf(entry.category) }
    var center by remember { mutableStateOf(LatLng(existingRule?.lat ?: entry.lat, existingRule?.lon ?: entry.lon)) }
    var radius by remember { mutableStateOf(existingRule?.radius?.toFloat() ?: entry.radius.toFloat()) }
    var isActive by remember { mutableStateOf(existingRule?.isActive ?: false) }
    var minDwell by remember { mutableStateOf(existingRule?.minDwellMinutes ?: 10) }
    var showRawPoints by remember { mutableStateOf(true) }
    var adjusting by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showMoreTypes by remember { mutableStateOf(false) }
    var showMerge by remember { mutableStateOf(false) }
    var showIgnore by remember { mutableStateOf(false) }

    // 周边 600m 内的历史停留（WGS-84），在后台线程筛选避免主线程扫全库
    var nearbyStays by remember { mutableStateOf<List<com.waytrace.android.data.Stay>>(emptyList()) }
    LaunchedEffect(entry.id, center) {
        val c = LatLng(center.lat, center.lon)
        nearbyStays = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Store.allStays().filter {
                Geo.distance(c, LatLng(it.lat, it.lon)) <= 600.0
            }
        }
    }

    val pinnedTypes by PlaceCategoryPrefs.pinned.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = if (existingRule != null) "调整地点" else "新建地点",
            subtitle = "半径 ${radius.roundToInt()} 米 · ${if (isActive) "活跃" else "不活跃"}",
            onBack = onBack,
            trailing = {
                Button(
                    onClick = {
                        val rule = PlaceRule(
                            id = existingRule?.id ?: UUID.randomUUID().toString().uppercase(),
                            name = name.trim().ifBlank { entry.name },
                            categoryRaw = category.raw,
                            lat = center.lat,
                            lon = center.lon,
                            isActive = isActive,
                            radius = radius.toDouble(),
                            minDwellMinutes = minDwell
                        )
                        Store.saveRule(rule)
                        if (entry.stayIds.isNotEmpty()) {
                            Store.renameStays(entry.stayIds, rule.name, category)
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onBack()
                    }
                ) { Text("保存") }
            }
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // 地图
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .padding(horizontal = 14.dp)
            ) {
                RadiusMap(
                    center = center,
                    radiusMeters = radius.toDouble(),
                    active = isActive,
                    showRawPoints = showRawPoints,
                    rawStays = nearbyStays,
                    onPick = { picked ->
                        center = picked
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // 右下角：原始坐标点切换
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = if (showRawPoints) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    onClick = {
                        showRawPoints = !showRawPoints
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                ) {
                    Text(
                        "原始坐标点",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        fontSize = 11.sp,
                        color = if (showRawPoints) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }

                if (adjusting) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(8.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.inverseSurface
                    ) {
                        Text(
                            "在地图上点选或长按，调整中心点",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.inverseOnSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 快捷操作
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickAction(Icons.Filled.Edit, "重命名", Modifier.weight(1f)) { showRename = true }
                QuickAction(
                    Icons.Filled.MyLocation,
                    if (adjusting) "结束调整" else "调整位置",
                    Modifier.weight(1f)
                ) { adjusting = !adjusting }
                QuickAction(Icons.Filled.CallMerge, "合并", Modifier.weight(1f)) { showMerge = true }
                QuickAction(Icons.Filled.Delete, "忽略", Modifier.weight(1f), tint = MaterialTheme.colorScheme.error) {
                    showIgnore = true
                }
            }

            Spacer(Modifier.height(16.dp))

            // 类型选择
            SectionHeader("地点类型", Modifier.padding(horizontal = 14.dp))
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pinnedTypes.forEach { type ->
                    TypeChip(type = type, selected = category == type) {
                        category = type
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                TypeChip(type = null, selected = false, label = "更多类型") { showMoreTypes = true }
            }

            Spacer(Modifier.height(18.dp))

            // 活跃开关
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("活跃地点", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "开启后进入该范围会自动套用名称与类型",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = isActive, onCheckedChange = { isActive = it })
            }

            Spacer(Modifier.height(14.dp))

            // 半径滑杆
            Column(Modifier.padding(horizontal = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("活跃范围", fontSize = 14.sp)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${radius.roundToInt()} 米",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = radius,
                    onValueChange = { value ->
                        val snapped = (value / 5f).roundToInt() * 5f
                        if (snapped != radius) {
                            radius = snapped.coerceIn(10f, 500f)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    valueRange = 10f..500f,
                    steps = 97
                )
            }

            Spacer(Modifier.height(10.dp))

            // 最短停留
            Column(Modifier.padding(horizontal = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("最短停留", fontSize = 14.sp)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "$minDwell 分钟",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = minDwell.toFloat(),
                    onValueChange = {
                        val v = it.roundToInt()
                        if (v != minDwell) {
                            minDwell = v
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    valueRange = 3f..60f,
                    steps = 56
                )
            }

            Spacer(Modifier.height(28.dp))
        }
    }

    if (showRename) {
        var draft by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("重命名地点") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    label = { Text("名称") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    name = draft.trim().ifBlank { name }
                    showRename = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("取消") } }
        )
    }

    if (showMoreTypes) {
        AlertDialog(
            onDismissRequest = { showMoreTypes = false },
            title = { Text("更多类型") },
            text = {
                Column(
                    Modifier
                        .height(320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    PlaceType.entries.forEach { type ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(type.emoji, fontSize = 18.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(type.title, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            if (category == type) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            } else {
                                TextButton(onClick = {
                                    category = type
                                    showMoreTypes = false
                                }) { Text("选择") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMoreTypes = false }) { Text("关闭") } }
        )
    }

    if (showMerge) {
        val candidates = remember { Store.allRules().filter { it.id != existingRule?.id } }
        AlertDialog(
            onDismissRequest = { showMerge = false },
            title = { Text("合并到其他地点") },
            text = {
                if (candidates.isEmpty()) {
                    Text("还没有其他地点规则可以作为合并目标。", fontSize = 13.sp)
                } else {
                    Column(
                        Modifier
                            .height(300.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        candidates.forEach { target ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(target.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${target.radius.toInt()} 米 · ${if (target.isActive) "活跃" else "不活跃"}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = {
                                    val merged = Store.mergePlace(
                                        target = target,
                                        sourceLat = center.lat,
                                        sourceLon = center.lon,
                                        sourceRadius = radius.toDouble()
                                    )
                                    existingRule?.let { Store.deleteRule(it.id) }
                                    showMerge = false
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (merged >= 0) onBack()
                                }) { Text("合并") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMerge = false }) { Text("取消") } }
        )
    }

    if (showIgnore) {
        AlertDialog(
            onDismissRequest = { showIgnore = false },
            title = { Text("忽略这个地点？") },
            text = {
                Text(
                    "会删除该地点的规则，并把范围内已修改的名称与类型恢复为原始数据。历史停留本身不会被删除。",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    existingRule?.let { Store.deleteRule(it.id) }
                    Store.ignorePlace(center.lat, center.lon, radius.toDouble())
                    showIgnore = false
                    onBack()
                }) { Text("忽略", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showIgnore = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun QuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: ComposeColor = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(62.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        onClick = onClick
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
            Spacer(Modifier.height(3.dp))
            Text(label, fontSize = 11.sp, color = tint, maxLines = 1)
        }
    }
}

@Composable
private fun TypeChip(
    type: PlaceType?,
    selected: Boolean,
    label: String? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (type != null) {
                Text(type.emoji, fontSize = 13.sp)
                Spacer(Modifier.width(5.dp))
            }
            Text(
                label ?: type?.title.orEmpty(),
                fontSize = 13.sp,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 半径圈 + 中心图钉 + 原始坐标散点地图 */
@Composable
private fun RadiusMap(
    center: LatLng,
    radiusMeters: Double,
    active: Boolean,
    showRawPoints: Boolean,
    rawStays: List<com.waytrace.android.data.Stay>,
    onPick: (LatLng) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val overlayRef = remember { arrayOfNulls<RadiusOverlay>(1) }

    val centerGcj = remember(center) { ChinaCoord.toMap(center) }
    val pointsGcj = remember(rawStays) {
        rawStays.map { ChinaCoord.toMap(LatLng(it.lat, it.lon)) }
    }

    LaunchedEffect(centerGcj) {
        val map = mapRef[0] ?: return@LaunchedEffect
        overlayRef[0]?.let { overlay ->
            overlay.centerGcj = centerGcj
            overlay.radiusMeters = radiusMeters
            overlay.active = active
            overlay.showPoints = showRawPoints
            overlay.points = pointsGcj
        }
        map.controller.setCenter(GeoPoint(centerGcj.lat, centerGcj.lon))
        map.invalidate()
    }

    LaunchedEffect(radiusMeters, active, showRawPoints, pointsGcj) {
        val overlay = overlayRef[0] ?: return@LaunchedEffect
        overlay.radiusMeters = radiusMeters
        overlay.active = active
        overlay.showPoints = showRawPoints
        overlay.points = pointsGcj
        mapRef[0]?.invalidate()
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                mapRef[0] = this
                setTileSource(GaodeTileSource())
                setMultiTouchControls(true)
                setUseDataConnection(true)
                setTilesScaledToDpi(true)
                controller.setZoom(16.5)
                controller.setCenter(GeoPoint(centerGcj.lat, centerGcj.lon))
                val overlay = RadiusOverlay(
                    centerGcj = centerGcj,
                    radiusMeters = radiusMeters,
                    active = active,
                    showPoints = showRawPoints,
                    points = pointsGcj,
                    onPickGcj = { gcj -> onPick(ChinaCoord.toGps(gcj)) }
                )
                overlays.add(overlay)
                overlayRef[0] = overlay
            }
        },
        update = { it.invalidate() }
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

private class RadiusOverlay(
    var centerGcj: LatLng,
    var radiusMeters: Double,
    var active: Boolean,
    var showPoints: Boolean,
    var points: List<LatLng>,
    private val onPickGcj: (LatLng) -> Unit
) : Overlay() {

    private val circlePaint = Paint().apply {
        style = Paint.Style.STROKE
        isAntiAlias = true
        color = Color.argb(235, 52, 120, 246)
        strokeWidth = 3.4f
    }
    private val circleFill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(38, 52, 120, 246)
    }
    private val pinPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(255, 26, 90, 220)
    }
    private val pinRing = Paint().apply {
        style = Paint.Style.STROKE
        isAntiAlias = true
        color = Color.WHITE
        strokeWidth = 2.6f
    }
    private val dotInside = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(255, 24, 74, 186)
    }
    private val dotOutside = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(120, 90, 150, 246)
    }
    private val dotRing = Paint().apply {
        style = Paint.Style.STROKE
        isAntiAlias = true
        color = Color.WHITE
        strokeWidth = 1.6f
    }

    private val screenCenter = Point()
    private val screenEdge = Point()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val projection = mapView.projection
        projection.toPixels(GeoPoint(centerGcj.lat, centerGcj.lon), screenCenter)

        // 用纬度方向的像素差换算半径，避免高纬度失真
        val deltaLat = radiusMeters / 111320.0
        projection.toPixels(GeoPoint(centerGcj.lat + deltaLat, centerGcj.lon), screenEdge)
        val radiusPx = kotlin.math.abs(screenEdge.y - screenCenter.y).toFloat().coerceAtLeast(6f)

        circlePaint.pathEffect = if (active) null else DashPathEffect(floatArrayOf(14f, 10f), 0f)
        canvas.drawCircle(screenCenter.x.toFloat(), screenCenter.y.toFloat(), radiusPx, circleFill)
        canvas.drawCircle(screenCenter.x.toFloat(), screenCenter.y.toFloat(), radiusPx, circlePaint)

        // 原始坐标散点
        if (showPoints) {
            for (p in points) {
                projection.toPixels(GeoPoint(p.lat, p.lon), screenEdge)
                val d = Geo.distance(p, centerGcj)
                val inside = d <= radiusMeters
                canvas.drawCircle(screenEdge.x.toFloat(), screenEdge.y.toFloat(), if (inside) 4.6f else 3.4f,
                    if (inside) dotInside else dotOutside)
                if (inside) {
                    canvas.drawCircle(screenEdge.x.toFloat(), screenEdge.y.toFloat(), 4.6f, dotRing)
                }
            }
        }

        // 中心图钉
        canvas.drawCircle(screenCenter.x.toFloat(), screenCenter.y.toFloat(), 7.5f, pinPaint)
        canvas.drawCircle(screenCenter.x.toFloat(), screenCenter.y.toFloat(), 7.5f, pinRing)
    }

    override fun onSingleTapConfirmed(e: android.view.MotionEvent?, mapView: MapView?): Boolean {
        if (e == null || mapView == null) return false
        val geo = mapView.projection.fromPixels(e.x.toInt(), e.y.toInt())
        onPickGcj(LatLng(geo.latitude, geo.longitude))
        return true
    }

    override fun onLongPress(e: android.view.MotionEvent?, mapView: MapView?): Boolean {
        if (e == null || mapView == null) return false
        val geo = mapView.projection.fromPixels(e.x.toInt(), e.y.toInt())
        onPickGcj(LatLng(geo.latitude, geo.longitude))
        return true
    }
}
