package com.waytrace.android.ui

import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.TrackPoint
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.hypot
import kotlin.math.max

/** 编辑器里的一个原始落点（已换算成 GCJ-02 地图坐标） */
data class EditPoint(
    val globalIndex: Int,
    val chunkIndex: Int,
    val chunkId: String,
    val pointIndex: Int,
    val point: TrackPoint,
    val mapLat: Double,
    val mapLon: Double,
    val mode: MovementMode
)

/**
 * 地图与 Compose 之间的桥：Compose 只改这里的字段并调用方法，Overlay 负责画与手势。
 * 拖动过程中的点位只存在 Overlay 里（避免每帧重组），松手才回调 Compose 落库。
 */
class TrackEditBridge {

    internal var overlay: TrackEditOverlay? = null

    internal var items: List<EditPoint> = emptyList()
    internal var runs: List<IntRange> = emptyList()
    internal var lines: List<Pair<List<LatLng>, Int>> = emptyList()
    internal var stayPoints: List<LatLng> = emptyList()

    var editable: Boolean = false
    var dragMode: Boolean = false
    var showsDots: Boolean = false
    var selectedIndex: Int? = null

    /** 取消区（MapView 本地像素，已外扩 10dp） */
    internal var cancelZone: RectF? = null

    var onSelect: ((Int) -> Unit)? = null
    /** 仅「轻点选区」触发，用于把地图偏移到 28% 位置；拖动开始不复位视野 */
    var onTapSelect: ((Int) -> Unit)? = null
    var onDragStarted: (() -> Unit)? = null
    /** 拖动结束（无论是否落库），用于复位「拖动中」的 UI 状态 */
    var onDragFinished: (() -> Unit)? = null
    var onDragEnded: ((Int, LatLng, Boolean) -> Unit)? = null
    var onOverCancel: ((Boolean) -> Unit)? = null

    internal fun map(): MapView? = overlay?.mapViewRef

    fun invalidate() {
        overlay?.mapViewRef?.invalidate()
    }

    /** 复位全景：把所有轨迹点与停留点框进视野 */
    fun fitAll() {
        val map = map() ?: return
        val pts = ArrayList<GeoPoint>(items.size + stayPoints.size)
        for (item in items) pts.add(GeoPoint(item.mapLat, item.mapLon))
        for (p in stayPoints) pts.add(GeoPoint(p.lat, p.lon))
        if (pts.isEmpty()) return

        val north = pts.maxOf { it.latitude }
        val south = pts.minOf { it.latitude }
        val east = pts.maxOf { it.longitude }
        val west = pts.minOf { it.longitude }
        if (north - south < 0.0008 && east - west < 0.0008) {
            map.controller.setZoom(17.0)
            map.controller.setCenter(GeoPoint((north + south) / 2, (east + west) / 2))
        } else {
            runCatching { map.zoomToBoundingBox(BoundingBox(north, east, south, west), false, 120) }
        }
    }

    /**
     * 聚焦到某个点。编辑态会把它放到「上方可见地图区域」的纵向中央（屏幕约 28% 处），
     * 避免被中部操作卡片和底部点列表遮住。
     */
    fun centerOn(index: Int, shiftUp: Boolean) {
        val map = map() ?: return
        val item = items.firstOrNull { it.globalIndex == index } ?: return
        val point = GeoPoint(item.mapLat, item.mapLon)
        map.controller.setCenter(point)
        if (!shiftUp) return
        val width = map.width
        val height = map.height
        if (width <= 0 || height <= 0) return
        val projection = map.projection
        // 中心点放低到 72% 高度处，使目标点正好落在 28% 位置
        val shifted = projection.fromPixels(width / 2, (height * 0.72f).toInt())
        map.controller.setCenter(GeoPoint(shifted.latitude, shifted.longitude))
    }

    // ------------------------------------------------------------ 摇杆微调

    fun beginJoystick(index: Int) {
        overlay?.beginPreviewAtPoint(index)
    }

    fun updateJoystick(dx: Float, dy: Float) {
        overlay?.updatePreviewByDelta(dx, dy)
    }

    fun endJoystick(cancelled: Boolean) {
        overlay?.endPreview(cancelled)
    }
}

/**
 * 单 overlay 自绘：折线 + 原始落点（屏幕像素抽稀）+ 选中点气泡。
 * 同时负责编辑态的点选与「地图直接拖动」。
 */
class TrackEditOverlay(private val bridge: TrackEditBridge) : Overlay() {

    var mapViewRef: MapView? = null

    private var previewIndex: Int = -1
    private var previewLat: Double = 0.0
    private var previewLon: Double = 0.0
    private var originLat: Double = 0.0
    private var originLon: Double = 0.0
    private var originScreenX: Float = 0f
    private var originScreenY: Float = 0f
    private var directDrag: Boolean = false
    private var lastOverCancel: Boolean = false

    private val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MAP_BLUE_ARGB
        style = Paint.Style.FILL
    }
    private val dotStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AColor.WHITE
        style = Paint.Style.STROKE
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val stayFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AColor.WHITE
        style = Paint.Style.FILL
    }
    private val stayStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MAP_BLUE_ARGB
        style = Paint.Style.STROKE
    }
    private val selectedFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AColor.WHITE
        style = Paint.Style.FILL
    }
    private val selectedStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AColor.BLACK
        style = Paint.Style.STROKE
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AColor.argb(214, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val bubbleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AColor.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private var bubbleTextValue: String = ""
    private var bubbleTextWidth: Float = 0f

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        mapViewRef = mapView
        if (shadow) return
        val density = mapView.resources.displayMetrics.density
        val projection = mapView.projection
        val point = Point()

        // ---------------- 折线
        linePaint.strokeWidth = 4.2f * density
        for ((points, color) in bridge.lines) {
            if (points.size < 2) continue
            val path = Path()
            var started = false
            // 屏幕外粗滤 + 超长段抽稀，保证滚动时不卡
            val step = max(1, points.size / 2400)
            var i = 0
            while (i < points.size) {
                projection.toPixels(GeoPoint(points[i].lat, points[i].lon), point)
                if (started) path.lineTo(point.x.toFloat(), point.y.toFloat())
                else { path.moveTo(point.x.toFloat(), point.y.toFloat()); started = true }
                i += step
            }
            if (started) {
                // 补上最后一个点，避免抽稀截断尾巴
                projection.toPixels(GeoPoint(points.last().lat, points.last().lon), point)
                path.lineTo(point.x.toFloat(), point.y.toFloat())
                linePaint.color = color
                canvas.drawPath(path, linePaint)
            }
        }

        // ---------------- 停留点
        stayStroke.strokeWidth = 2f * density
        for (p in bridge.stayPoints) {
            projection.toPixels(GeoPoint(p.lat, p.lon), point)
            canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 4.5f * density, stayFill)
            canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 4.5f * density, stayStroke)
        }

        // ---------------- 原始落点
        if (!(bridge.showsDots || bridge.editable)) return
        val radius = 3.4f * density
        dotStroke.strokeWidth = max(0.9f, 1.1f * density)
        val minGap = 10f * density

        val runs = if (bridge.runs.isEmpty() && bridge.items.isNotEmpty()) {
            listOf(0 until bridge.items.size)
        } else bridge.runs

        for (run in runs) {
            if (run.isEmpty()) continue
            val last = run.last
            var lastX = Float.NaN
            var lastY = Float.NaN
            for (i in run) {
                if (i < 0 || i >= bridge.items.size) continue
                val item = bridge.items[i]
                val lat = if (i == previewIndex) previewLat else item.mapLat
                val lon = if (i == previewIndex) previewLon else item.mapLon
                projection.toPixels(GeoPoint(lat, lon), point)
                val x = point.x.toFloat()
                val y = point.y.toFloat()
                if (x < -40 || y < -40 || x > mapView.width + 40 || y > mapView.height + 40) continue

                val isEdge = i == run.first || i == last
                val isSelected = i == bridge.selectedIndex || i == previewIndex
                if (!isEdge && !isSelected && !lastX.isNaN()) {
                    if (hypot(x - lastX, y - lastY) < minGap) continue
                }
                dotFill.color = modeDotColor(item.mode)
                canvas.drawCircle(x, y, radius, dotFill)
                canvas.drawCircle(x, y, radius, dotStroke)
                lastX = x
                lastY = y
            }
        }

        // ---------------- 选中点：黑边白心 + 时间气泡
        val selIndex = if (previewIndex >= 0) previewIndex else bridge.selectedIndex
        if (selIndex == null || selIndex < 0 || selIndex >= bridge.items.size) return
        val sel = bridge.items[selIndex]
        val lat = if (previewIndex >= 0) previewLat else sel.mapLat
        val lon = if (previewIndex >= 0) previewLon else sel.mapLon
        projection.toPixels(GeoPoint(lat, lon), point)
        val cx = point.x.toFloat()
        val cy = point.y.toFloat()

        selectedStroke.strokeWidth = 2.6f * density
        canvas.drawCircle(cx, cy, 6.2f * density, selectedFill)
        canvas.drawCircle(cx, cy, 6.2f * density, selectedStroke)

        val label = clockText(sel.point.time)
        if (label != bubbleTextValue) {
            bubbleTextValue = label
            bubbleText.textSize = 11f * density
            bubbleTextWidth = bubbleText.measureText(label)
        }
        bubbleText.textSize = 11f * density
        val padH = 7f * density
        val padV = 4f * density
        val bubbleW = bubbleTextWidth + padH * 2
        val bubbleH = 11f * density + padV * 2
        val bx = cx - bubbleW / 2
        val by = cy - 6.2f * density - bubbleH - 5f * density
        val rect = RectF(bx, by, bx + bubbleW, by + bubbleH)
        canvas.drawRoundRect(rect, 6f * density, 6f * density, bubblePaint)
        val baseline = by + bubbleH / 2 - (bubbleText.descent() + bubbleText.ascent()) / 2
        canvas.drawText(label, cx, baseline, bubbleText)
    }

    // ------------------------------------------------------------ 手势

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        if (!bridge.editable) return false
        val index = hitTest(e.x, e.y, mapView)
        if (index < 0) return false
        bridge.selectedIndex = index
        bridge.onTapSelect?.invoke(index)
        mapView.invalidate()
        return true
    }

    override fun onTouchEvent(event: MotionEvent, mapView: MapView): Boolean {
        if (!bridge.editable || !bridge.dragMode) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val index = hitTest(event.x, event.y, mapView)
                if (index < 0) return false
                bridge.selectedIndex = index
                bridge.onSelect?.invoke(index)
                startDirectDrag(index, event.x, event.y, mapView)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!directDrag) return false
                moveDirectDrag(event.x, event.y, mapView)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!directDrag) return false
                // 手指进入取消区时提示条已变红，松手必须真的取消，不能落库
                finishPreview(cancelled = lastOverCancel)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (!directDrag) return false
                finishPreview(cancelled = true)
                return true
            }
        }
        return false
    }

    private fun hitTest(x: Float, y: Float, mapView: MapView): Int {
        val threshold = 26f * mapView.resources.displayMetrics.density
        val projection = mapView.projection
        val point = Point()
        var best = -1
        var bestDist = Float.MAX_VALUE
        for (item in bridge.items) {
            projection.toPixels(GeoPoint(item.mapLat, item.mapLon), point)
            val d = hypot(x - point.x, y - point.y)
            if (d < threshold && d < bestDist) {
                bestDist = d
                best = item.globalIndex
            }
        }
        return best
    }

    private fun startDirectDrag(index: Int, x: Float, y: Float, mapView: MapView) {
        val item = bridge.items.firstOrNull { it.globalIndex == index } ?: return
        directDrag = true
        previewIndex = bridge.items.indexOf(item)
        previewLat = item.mapLat
        previewLon = item.mapLon
        originLat = item.mapLat
        originLon = item.mapLon
        originScreenX = x
        originScreenY = y
        lastOverCancel = false
        bridge.onDragStarted?.invoke()
        bridge.onOverCancel?.invoke(false)
        mapView.invalidate()
    }

    private fun moveDirectDrag(x: Float, y: Float, mapView: MapView) {
        val geo = mapView.projection.fromPixels(x.toInt(), y.toInt())
        previewLat = geo.latitude
        previewLon = geo.longitude
        val over = bridge.cancelZone?.contains(x, y) == true
        if (over != lastOverCancel) {
            lastOverCancel = over
            bridge.onOverCancel?.invoke(over)
        }
        mapView.invalidate()
    }

    // ------------------------------------------------------------ 摇杆

    fun beginPreviewAtPoint(index: Int) {
        val map = mapViewRef ?: return
        val pos = bridge.items.indexOfFirst { it.globalIndex == index }
        if (pos < 0) return
        val item = bridge.items[pos]
        previewIndex = pos
        previewLat = item.mapLat
        previewLon = item.mapLon
        originLat = item.mapLat
        originLon = item.mapLon
        directDrag = false
        lastOverCancel = false
        val point = Point()
        map.projection.toPixels(GeoPoint(item.mapLat, item.mapLon), point)
        originScreenX = point.x.toFloat()
        originScreenY = point.y.toFloat()
        map.invalidate()
    }

    fun updatePreviewByDelta(dx: Float, dy: Float) {
        val map = mapViewRef ?: return
        if (previewIndex < 0) return
        val geo = map.projection.fromPixels(
            (originScreenX + dx).toInt(),
            (originScreenY + dy).toInt()
        )
        previewLat = geo.latitude
        previewLon = geo.longitude
        map.invalidate()
    }

    fun endPreview(cancelled: Boolean) {
        val index = if (previewIndex in bridge.items.indices) bridge.items[previewIndex].globalIndex else -1
        if (cancelled || index < 0) {
            previewIndex = -1
            directDrag = false
            bridge.onOverCancel?.invoke(false)
            mapViewRef?.invalidate()
            // 系统打断（ACTION_CANCEL）也要复位「拖动中」，否则取消卡片会一直盖住操作栏
            bridge.onDragFinished?.invoke()
            return
        }
        val lat = previewLat
        val lon = previewLon
        val unmoved = Math.abs(lat - originLat) < 1e-9 && Math.abs(lon - originLon) < 1e-9
        previewIndex = -1
        directDrag = false
        bridge.onOverCancel?.invoke(false)
        mapViewRef?.invalidate()
        bridge.onDragFinished?.invoke()
        // 没真正挪动就不落库，也不压撤销栈
        if (!unmoved) bridge.onDragEnded?.invoke(index, LatLng(lat, lon), false)
    }

    private fun finishPreview(cancelled: Boolean) = endPreview(cancelled)
}

val MAP_BLUE_ARGB = 0xFF1D6FE0.toInt()

private fun modeDotColor(mode: MovementMode): Int = when (mode) {
    MovementMode.WALKING -> 0xFF34C759.toInt()
    MovementMode.RUNNING -> 0xFFFF9500.toInt()
    MovementMode.CYCLING -> 0xFF30B0C7.toInt()
    MovementMode.AUTOMOTIVE -> 0xFF0A84FF.toInt()
    MovementMode.SUBWAY -> 0xFF5856D6.toInt()
    MovementMode.FLYING -> 0xFFAF52DE.toInt()
    MovementMode.UNKNOWN -> 0xFF8E8E93.toInt()
}

private fun clockText(millis: Long): String {
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = millis
    return String.format(
        java.util.Locale.CHINA, "%02d:%02d:%02d",
        cal.get(java.util.Calendar.HOUR_OF_DAY),
        cal.get(java.util.Calendar.MINUTE),
        cal.get(java.util.Calendar.SECOND)
    )
}

/**
 * 可编辑地图。浏览态只读，编辑态支持点选 / 直接拖动 / 摇杆微调。
 */
@Composable
fun TrackEditMapView(
    bridge: TrackEditBridge,
    modifier: Modifier = Modifier,
    resetToken: Int = 0,
    focusToken: Int = 0,
    focusIndex: Int? = null
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapRef = remember { arrayOfNulls<MapView>(1) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                mapRef[0] = this
                setTileSource(GaodeTileSource())
                setMultiTouchControls(true)
                setUseDataConnection(true)
                setTilesScaledToDpi(true)
                controller.setZoom(15.5)
                controller.setCenter(GeoPoint(39.9087, 116.3975))
                val overlay = TrackEditOverlay(bridge)
                overlays.add(overlay)
                bridge.overlay = overlay
                post { bridge.fitAll() }
            }
        },
        update = { view ->
            bridge.overlay?.mapViewRef = view
            view.invalidate()
        }
    )

    LaunchedEffect(resetToken) {
        if (resetToken > 0) bridge.fitAll()
    }
    // 只认 focusToken：拖动按下时 onSelect 也会改 focusIndex，
    // 若把 focusIndex 当 key 会在拖拽刚开始时把地图挪走，导致点位跳变
    val currentFocusIndex by rememberUpdatedState(focusIndex)
    LaunchedEffect(focusToken) {
        val index = currentFocusIndex
        if (focusToken > 0 && index != null) bridge.centerOn(index, bridge.editable)
    }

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
