package com.waytrace.android.ui

import android.content.Context
import android.graphics.DashPathEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import com.waytrace.android.core.LatLng
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** 一条要画在地图上的折线 */
data class MapLine(
    val points: List<LatLng>,
    val colorArgb: Int,
    val dashed: Boolean = false,
    val widthDp: Float = 5f
)

/**
 * 高德标准瓦片（免 Key）。osmdroid 默认把 x/y/z 拼成路径，这里重写 URL 拼装，
 * 适配高德 `?x=&y=&z=` 的查询参数形式。
 */
class GaodeTileSource : OnlineTileSourceBase(
    "Gaode",
    3,
    19,
    256,
    "",
    arrayOf(
        "https://webrd01.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8",
        "https://webrd02.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8",
        "https://webrd03.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8",
        "https://webrd04.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8"
    )
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val zoom = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        return "${baseUrl}&x=$x&y=$y&z=$zoom"
    }
}

/**
 * 地图封装：以后要换成高德官方 SDK 时只改这个文件。
 *
 * @param lines 折线（已转成 GCJ-02）
 * @param markers 停留点（已转成 GCJ-02）
 * @param focusToken 变化时把视野拉回全部要素（用于「回到当天范围」按钮）
 */
@Composable
fun OsmMapView(
    lines: List<MapLine>,
    markers: List<LatLng>,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    singleTap: ((LatLng) -> Unit)? = null,
    focusToken: Int = 0
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val centered = remember { AtomicBoolean(false) }
    val lastFocus = remember { AtomicInteger(0) }
    val tapRef = remember { arrayOfNulls<((LatLng) -> Unit)>(1) }
    tapRef[0] = singleTap
    val mapRef = remember { arrayOfNulls<MapView>(1) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                mapRef[0] = this
                setTileSource(GaodeTileSource())
                setMultiTouchControls(interactive)
                setUseDataConnection(true)
                setTilesScaledToDpi(true)
                controller.setZoom(15.5)
                controller.setCenter(GeoPoint(39.9087, 116.3975))
                overlays.add(object : org.osmdroid.views.overlay.Overlay() {
                    override fun onSingleTapConfirmed(e: android.view.MotionEvent?, mapView: MapView?): Boolean {
                        val handler = tapRef[0] ?: return false
                        if (mapView == null || e == null) return false
                        val projection = mapView.projection
                        val geo = projection.fromPixels(e.x.toInt(), e.y.toInt())
                        handler(LatLng(geo.latitude, geo.longitude))
                        return true
                    }
                })
            }
        },
        update = { view ->
            view.setMultiTouchControls(interactive)
            // 先让旧 Overlay 走 onDetach 释放持有的 MapView 引用，再移除
            view.overlays.filter { it is Polyline || it is Marker }.forEach { it.onDetach(view) }
            view.overlays.removeAll { it is Polyline || it is Marker }
            for (line in lines) {
                if (line.points.size < 2) continue
                val polyline = Polyline(view)
                polyline.setPoints(line.points.map { GeoPoint(it.lat, it.lon) })
                polyline.outlinePaint.color = line.colorArgb
                polyline.outlinePaint.strokeWidth = line.widthDp * view.resources.displayMetrics.density
                polyline.outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                polyline.outlinePaint.strokeJoin = android.graphics.Paint.Join.ROUND
                if (line.dashed) {
                    polyline.outlinePaint.pathEffect = DashPathEffect(floatArrayOf(18f, 14f), 0f)
                }
                view.overlays.add(polyline)
            }
            for (point in markers) {
                val marker = Marker(view)
                marker.position = GeoPoint(point.lat, point.lon)
                marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                view.overlays.add(marker)
            }

            val allPoints = lines.flatMap { it.points } + markers
            if (allPoints.isNotEmpty() && (!centered.get() || focusToken != lastFocus.get())) {
                lastFocus.set(focusToken)
                centered.set(true)
                val north = allPoints.maxOf { it.lat }
                val south = allPoints.minOf { it.lat }
                val east = allPoints.maxOf { it.lon }
                val west = allPoints.minOf { it.lon }
                if (north - south < 0.0008 && east - west < 0.0008) {
                    view.controller.setZoom(17.0)
                    view.controller.setCenter(GeoPoint((north + south) / 2, (east + west) / 2))
                } else {
                    runCatching {
                        view.zoomToBoundingBox(
                            BoundingBox(north, east, south, west),
                            false,
                            90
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

/** 把 WGS-84 的轨迹段转成地图可渲染的折线（中国大陆自动纠偏到 GCJ-02） */
fun latLngToMap(points: List<LatLng>): List<LatLng> {
    return points.map { com.waytrace.android.core.ChinaCoord.toMap(it) }
}

fun Context.dp(value: Float): Float = value * resources.displayMetrics.density
