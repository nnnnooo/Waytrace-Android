package com.waytrace.android.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.data.ChinaGeoRepository
import com.waytrace.android.data.ChinaLevel
import com.waytrace.android.data.ChinaRegion
import com.waytrace.android.data.ChinaRegionsStore
import com.waytrace.android.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/**
 * 省市县级别的点亮地图。
 *
 * 性能要点：只用一个 [Overlay] 自己做 Canvas 绘制（不给每个行政区建 `Polygon` 对象），
 * 并按当前视口 bbox 裁剪，全国视角下不会去画屏幕外的几千个县。
 */
@Composable
fun ChinaRegionsScreen(onOpenFullScreen: () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var level by remember { mutableStateOf(ChinaLevel.PROVINCE) }
    var regions by remember { mutableStateOf<List<ChinaRegion>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var autoMatching by remember { mutableStateOf(false) }
    var showSync by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var selectedRegion by remember { mutableStateOf<ChinaRegion?>(null) }

    val visited by ChinaRegionsStore.state.collectAsStateWithLifecycle()

    LaunchedEffect(level) {
        loading = true
        regions = withContext(Dispatchers.Default) {
            ChinaGeoRepository.load(context, level)
        }
        loading = false
    }

    // 首次进入且尚未点亮任何行政区时，自动根据已有足迹做一次静默匹配
    LaunchedEffect(Unit) {
        if (visited.provinces.isEmpty() && visited.cities.isEmpty() && visited.municipalities.isEmpty()) {
            val stays = withContext(Dispatchers.IO) { Store.allStays() }
            if (stays.isNotEmpty()) {
                ChinaRegionsStore.autoMatch(stays)
            }
        }
    }

    val litKeys = remember(level, visited) {
        when (level) {
            ChinaLevel.PROVINCE -> visited.provinces + visited.municipalities
            ChinaLevel.CITY -> visited.cities + visited.municipalities
            ChinaLevel.DISTRICT -> visited.districts
        }
    }

    fun toggleRegion(region: ChinaRegion) {
        val kind: Char
        val key: String
        when (region.level) {
            ChinaLevel.PROVINCE -> {
                if (ChinaGeoRepository.municipalityNames.contains(region.name)) {
                    kind = 'm'; key = region.name
                } else {
                    kind = 'p'; key = region.name
                }
            }
            ChinaLevel.CITY -> {
                if (ChinaGeoRepository.municipalityNames.contains(region.name)) {
                    kind = 'm'; key = region.name
                } else {
                    kind = 'c'; key = region.name
                }
            }
            ChinaLevel.DISTRICT -> {
                kind = 'd'; key = region.visitedKey
            }
        }
        ChinaRegionsStore.toggle(kind, key)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        hint = if (key in litKeys) "已取消点亮：${region.name}" else "已点亮：${region.name}"
    }

    Column(Modifier.fillMaxSize()) {
        // 顶部：统计 + 级别切换（抬高 zIndex，彻底避免被下方 MapView 遮挡）
        Surface(
            modifier = Modifier.fillMaxWidth().zIndex(2f),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        visited.summary(),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { onOpenFullScreen() }) { Text("全屏", fontSize = 13.sp) }
                    TextButton(onClick = { editing = !editing }) { Text(if (editing) "完成" else "编辑", fontSize = 13.sp) }
                }
                Row {
                    Text(
                        "共 ${regions.size} 个${level.title}级区划",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (editing) "点击区域点亮/取消" else "点选区域查看详情",
                        fontSize = 12.sp,
                        color = if (editing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChinaLevel.entries.forEach { item ->
                        LevelChip(
                            title = item.title,
                            selected = level == item,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (level != item) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                level = item
                            }
                        }
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            ChinaLightMap(
                regions = regions,
                litKeys = litKeys,
                level = level,
                onTapRegion = { region ->
                    selectedRegion = region
                    if (editing) region?.let { toggleRegion(it) }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(8.dp))
                        Text("正在加载${level.title}级边界…", fontSize = 12.sp)
                    }
                }
            }

            hint?.let { text ->
                LaunchedEffect(text) {
                    kotlinx.coroutines.delay(1800)
                    if (hint == text) hint = null
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 78.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    tonalElevation = 4.dp
                ) {
                    Text(
                        text,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        fontSize = 13.sp
                    )
                }
            }

            selectedRegion?.let { region ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    tonalElevation = 4.dp
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(region.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "${region.level.title} · ${if (region.visitedKey in litKeys) "已点亮" else "未点亮"}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (editing) {
                            TextButton(onClick = { toggleRegion(region) }) {
                                Text(if (region.visitedKey in litKeys) "取消点亮" else "点亮这里")
                            }
                        }
                    }
                }
            }

            // 底部操作条
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 6.dp
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!autoMatching) {
                                autoMatching = true
                                scope.launch {
                                    val stays = withContext(Dispatchers.IO) { Store.allStays() }
                                    val (p, c, d) = ChinaRegionsStore.autoMatch(stays)
                                    autoMatching = false
                                    hint = if (p + c + d == 0) "没有新增可点亮的行政区" else "自动点亮 +$p 省 · +$c 市 · +$d 县"
                                }
                            }
                        },
                        enabled = !autoMatching,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (autoMatching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (autoMatching) "匹配中…" else "从足迹自动点亮", fontSize = 13.sp)
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(44.dp),
                        onClick = { showSync = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Public,
                                contentDescription = "GitHub 同步",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSync) {
        GitHubSyncDialog(onDismiss = { showSync = false })
    }

    // 进后台释放县级缓存，避免被系统判定内存超标
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                ChinaGeoRepository.releaseMemoryCaches()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            ChinaGeoRepository.releaseMemoryCaches()
        }
    }
}

@Composable
private fun LevelChip(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 只用单个 Overlay 自绘行政区轮廓，按视口裁剪 */
@Composable
private fun ChinaLightMap(
    regions: List<ChinaRegion>,
    litKeys: Set<String>,
    level: ChinaLevel,
    onTapRegion: (ChinaRegion?) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val overlayRef = remember { arrayOfNulls<RegionOverlay>(1) }
    val regionsRef = remember { arrayOfNulls<List<ChinaRegion>>(1) }
    val litRef = remember { arrayOfNulls<Set<String>>(1) }
    val tapRef = remember { arrayOfNulls<((ChinaRegion?) -> Unit)>(1) }
    regionsRef[0] = regions
    litRef[0] = litKeys
    tapRef[0] = onTapRegion
    val levelRef = remember { arrayOfNulls<ChinaLevel>(1) }
    levelRef[0] = level

    AndroidView(
        modifier = modifier.clipToBounds(),
        factory = { ctx ->
            MapView(ctx).apply {
                mapRef[0] = this
                setTileSource(GaodeTileSource())
                setMultiTouchControls(true)
                setUseDataConnection(true)
                setTilesScaledToDpi(true)
                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                // 等 MapView 完成首次测量后再居中到中国全境，避免未测量时视口漂移到西伯利亚
                val chinaCenter = GeoPoint(35.8, 104.2)
                controller.setZoom(4.3)
                controller.setCenter(chinaCenter)
                post {
                    controller.setZoom(4.3)
                    controller.setCenter(chinaCenter)
                    invalidate()
                }
                val overlay = RegionOverlay(
                    onTap = { gcjLat, gcjLon ->
                        val list = regionsRef[0].orEmpty()
                        val lvl = levelRef[0] ?: ChinaLevel.PROVINCE
                        val hit = list.firstOrNull { it.contains(com.waytrace.android.core.LatLng(gcjLat, gcjLon)) }
                        tapRef[0]?.invoke(hit)
                    },
                    dataProvider = {
                        Triple(regionsRef[0].orEmpty(), litRef[0].orEmpty(), levelRef[0] ?: ChinaLevel.PROVINCE)
                    }
                )
                overlays.add(overlay)
                overlayRef[0] = overlay
            }
        },
        update = {
            it.invalidate()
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

/**
 * 行政区绘制 Overlay。填充与描边 Paint 只创建一次，绘制时复用 Path 对象。
 */
private class RegionOverlay(
    private val onTap: (lat: Double, lon: Double) -> Unit,
    private val dataProvider: () -> Triple<List<ChinaRegion>, Set<String>, ChinaLevel>
) : Overlay() {

    private val fillLit = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(140, 52, 120, 246)
    }
    private val fillPlain = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
        color = Color.argb(26, 120, 120, 128)
    }
    private val strokeLit = Paint().apply {
        style = Paint.Style.STROKE
        isAntiAlias = true
        color = Color.argb(235, 26, 90, 220)
        strokeWidth = 2.2f
    }
    private val strokePlain = Paint().apply {
        style = Paint.Style.STROKE
        isAntiAlias = true
        color = Color.argb(120, 90, 90, 96)
        strokeWidth = 1.1f
    }

    private val screenPoint = Point()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val (regions, lit, level) = dataProvider()
        if (regions.isEmpty()) return

        val projection = mapView.projection
        val box = mapView.boundingBox
        val zoom = mapView.zoomLevelDouble

        // 全国视角看县级会糊成一片，低于 7 级直接不画县
        if (level == ChinaLevel.DISTRICT && zoom < 7.0) return

        for (region in regions) {
            if (region.maxLat < box.latSouth || region.minLat > box.latNorth) continue
            if (region.maxLon < box.lonWest || region.minLon > box.lonEast) continue

            val isLit = region.visitedKey in lit
            val fill = if (isLit) fillLit else fillPlain
            val stroke = if (isLit) strokeLit else strokePlain

            for (ring in region.rings) {
                if (ring.size < 3) continue
                val path = Path()
                var started = false
                for (p in ring) {
                    projection.toPixels(GeoPoint(p.lat, p.lon), screenPoint)
                    if (!started) {
                        path.moveTo(screenPoint.x.toFloat(), screenPoint.y.toFloat())
                        started = true
                    } else {
                        path.lineTo(screenPoint.x.toFloat(), screenPoint.y.toFloat())
                    }
                }
                if (!started) continue
                path.close()
                canvas.drawPath(path, fill)
                canvas.drawPath(path, stroke)
            }
        }
    }

    override fun onSingleTapConfirmed(e: android.view.MotionEvent?, mapView: MapView?): Boolean {
        if (e == null || mapView == null) return false
        val geo = mapView.projection.fromPixels(e.x.toInt(), e.y.toInt())
        onTap(geo.latitude, geo.longitude)
        return true
    }
}

/** GitHub 同步配置弹窗 */
@Composable
private fun GitHubSyncDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by ChinaRegionsStore.state.collectAsStateWithLifecycle()
    var repo by remember { mutableStateOf(ChinaRegionsStore.repo) }
    var branch by remember { mutableStateOf(ChinaRegionsStore.branch) }
    var token by remember { mutableStateOf(ChinaRegionsStore.token) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GitHub 同步") },
        text = {
            Column {
                Text(
                    "仓库与 Token 仅保存在本机（加密存储），用于读写仓库根目录的 visited_areas.json。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = repo,
                    onValueChange = { repo = it },
                    label = { Text("仓库（用户名/仓库名）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text("分支") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Personal Access Token") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (com.waytrace.android.core.SecurePrefs.isFallback())
                        "当前设备不支持加密存储，凭据将以普通偏好保存。"
                    else "凭据已启用系统级加密存储。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                state.message?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !state.syncing,
                onClick = {
                    ChinaRegionsStore.repo = repo
                    ChinaRegionsStore.branch = branch
                    ChinaRegionsStore.token = token
                    scope.launch { ChinaRegionsStore.pushToGitHub() }
                }
            ) {
                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("推送")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    enabled = !state.syncing,
                    onClick = {
                        ChinaRegionsStore.repo = repo
                        ChinaRegionsStore.branch = branch
                        ChinaRegionsStore.token = token
                        scope.launch { ChinaRegionsStore.pullFromGitHub() }
                    }
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("拉取")
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )
}
