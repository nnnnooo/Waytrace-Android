package com.waytrace.android.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * WGS-84 坐标。数据库内唯一存储格式，与 iOS 完全一致。
 */
data class LatLng(val lat: Double, val lon: Double)

/**
 * WGS-84 <-> GCJ-02 转换，1:1 移植 iOS 的 ChinaCoordinates。
 *
 * 只有中国大陆（不含港澳台）才需要偏移；边界判断用与 iOS 同一份多边形 + 排除框。
 */
object ChinaCoord {

    private const val A = 6378245.0
    private const val EE = 0.006693421622965943

    /** 转成高德/腾讯等国内底图可用的 GCJ-02 */
    fun toMap(p: LatLng): LatLng = if (isInMainland(p)) gcj02(p) else p

    /** 底图上点选/拖动得到的坐标 -> 原始 GPS（迭代求逆，4 次足够收敛到厘米级） */
    fun toGps(p: LatLng): LatLng {
        if (!isInMainland(p)) return p
        var wgs = p
        repeat(4) {
            val gcj = gcj02(wgs)
            wgs = LatLng(
                wgs.lat + (p.lat - gcj.lat),
                wgs.lon + (p.lon - gcj.lon)
            )
        }
        return wgs
    }

    fun isInMainland(c: LatLng): Boolean {
        if (c.lat <= 17.8 || c.lat >= 53.6 || c.lon <= 73.4 || c.lon >= 135.1) return false
        if (!contains(MAINLAND, c.lon, c.lat)) return false
        for (box in EXCLUDED_BOXES) {
            if (c.lon >= box[0] && c.lon <= box[2] && c.lat >= box[1] && c.lat <= box[3]) return false
        }
        if (contains(HONG_KONG, c.lon, c.lat)) return false
        if (contains(MACAU, c.lon, c.lat)) return false
        return true
    }

    fun gcj02(wgs: LatLng): LatLng {
        val x = wgs.lon - 105.0
        val y = wgs.lat - 35.0

        var dLat = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        dLat += (20.0 * sin(6.0 * x * Math.PI) + 20.0 * sin(2.0 * x * Math.PI)) * 2.0 / 3.0
        dLat += (20.0 * sin(y * Math.PI) + 40.0 * sin(y / 3.0 * Math.PI)) * 2.0 / 3.0
        dLat += (160.0 * sin(y / 12.0 * Math.PI) + 320.0 * sin(y * Math.PI / 30.0)) * 2.0 / 3.0

        var dLon = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        dLon += (20.0 * sin(6.0 * x * Math.PI) + 20.0 * sin(2.0 * x * Math.PI)) * 2.0 / 3.0
        dLon += (20.0 * sin(x * Math.PI) + 40.0 * sin(x / 3.0 * Math.PI)) * 2.0 / 3.0
        dLon += (150.0 * sin(x / 12.0 * Math.PI) + 300.0 * sin(x / 30.0 * Math.PI)) * 2.0 / 3.0

        val radLat = wgs.lat / 180.0 * Math.PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        val outDLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * Math.PI)
        val outDLon = (dLon * 180.0) / (A / sqrtMagic * cos(radLat) * Math.PI)
        return LatLng(wgs.lat + outDLat, wgs.lon + outDLon)
    }

    /** 射线法判断点是否在多边形内；poly 为 [lon0, lat0, lon1, lat1, ...] */
    private fun contains(poly: DoubleArray, lon: Double, lat: Double): Boolean {
        var inside = false
        var j = poly.size - 2
        var i = 0
        while (i < poly.size) {
            val xi = poly[i]
            val yi = poly[i + 1]
            val xj = poly[j]
            val yj = poly[j + 1]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) {
                inside = !inside
            }
            j = i
            i += 2
        }
        return inside
    }

    private val EXCLUDED_BOXES = arrayOf(
        doubleArrayOf(119.30, 21.75, 122.50, 25.32),
        doubleArrayOf(118.21, 24.37, 118.50, 24.55),
        doubleArrayOf(119.90, 25.92, 120.55, 26.30),
        doubleArrayOf(120.45, 26.30, 120.53, 26.40)
    )

    private val MAINLAND = doubleArrayOf(
        121.2, 53.35, 122.6, 53.55, 124.0, 53.4, 125.6, 53.0, 126.6, 52.0, 127.3, 50.9, 127.6, 50.3,
        128.5, 49.6, 130.6, 48.9, 130.7, 48.5, 131.5, 47.75, 132.5, 47.75, 133.5, 48.1, 134.75, 48.4,
        134.3, 47.6, 133.75, 46.4, 133.1, 45.1, 132.0, 45.25, 131.0, 44.9, 131.3, 44.0, 130.9, 43.0,
        130.6, 42.45, 129.85, 42.95, 129.2, 42.42, 128.1, 42.0, 128.2, 41.45, 127.2, 41.5, 126.3, 41.2,
        125.5, 40.7, 124.8, 40.35, 124.35, 40.0, 122.8, 39.0, 121.5, 38.65, 122.75, 37.4, 120.5, 35.9,
        119.5, 34.6, 121.0, 32.6, 122.2, 31.4, 122.5, 30.0, 121.9, 28.8, 120.9, 27.5, 120.0, 26.6,
        119.9, 25.4, 119.0, 24.9, 118.5, 24.3, 117.5, 23.5, 116.6, 22.85, 115.2, 22.6, 114.6, 22.4,
        114.2, 22.1, 113.6, 21.95, 112.5, 21.6, 111.3, 21.3, 110.8, 20.4, 111.2, 19.9, 110.6, 18.1,
        109.3, 18.1, 108.55, 18.6, 108.6, 19.3, 109.6, 21.3, 108.6, 21.55, 108.0, 21.5, 107.4, 21.6,
        106.75, 22.0, 106.65, 22.85, 105.8, 23.0, 105.3, 23.3, 104.4, 22.8, 103.96, 22.5, 103.0, 22.6,
        102.1, 22.4, 101.85, 21.6, 101.7, 21.15, 101.15, 21.55, 100.2, 21.45, 99.95, 21.7, 99.5, 22.1,
        98.9, 23.2, 97.6, 23.9, 97.6, 24.8, 98.7, 26.0, 98.3, 27.5, 97.6, 28.4, 97.1, 28.3, 95.4, 29.0,
        94.0, 28.8, 92.1, 27.8, 91.6, 27.95, 90.5, 28.1, 89.6, 28.2, 89.2, 27.9, 88.9, 27.3, 88.6, 28.1,
        88.1, 27.9, 86.9, 28.0, 86.0, 28.05, 85.0, 28.6, 83.5, 29.3, 82.0, 30.2, 81.1, 30.1, 80.25, 30.4,
        79.5, 30.9, 79.0, 31.3, 78.4, 32.5, 78.8, 33.5, 78.0, 35.5, 76.5, 35.9, 75.4, 36.85, 74.85, 37.2,
        74.9, 38.4, 73.6, 39.5, 74.9, 40.5, 76.0, 40.5, 78.5, 41.5, 80.2, 42.1, 80.8, 43.2, 80.4, 44.9,
        82.5, 45.3, 82.3, 46.2, 83.0, 47.2, 85.5, 47.0, 85.7, 48.4, 87.3, 49.1, 87.8, 49.17, 90.0, 47.9,
        91.0, 46.6, 93.5, 44.9, 95.4, 44.3, 96.4, 42.7, 100.0, 42.6, 103.0, 41.9, 105.0, 41.6, 107.0, 42.2,
        110.0, 42.6, 111.9, 43.65, 113.0, 44.6, 115.5, 45.4, 117.4, 46.6, 119.7, 46.6, 119.9, 47.5,
        118.5, 48.0, 117.4, 47.7, 115.6, 47.9, 116.7, 49.8, 117.8, 49.55, 119.2, 50.3, 120.0, 51.6
    )

    private val HONG_KONG = doubleArrayOf(
        113.82, 22.13, 113.82, 22.19, 113.84, 22.37, 113.90, 22.43, 113.97, 22.47, 114.03, 22.498,
        114.06, 22.505, 114.09, 22.514, 114.10, 22.525, 114.12, 22.532, 114.15, 22.54, 114.22, 22.555,
        114.25, 22.56, 114.33, 22.53, 114.40, 22.42, 114.42, 22.13
    )

    private val MACAU = doubleArrayOf(
        113.528, 22.19, 113.528, 22.215, 113.555, 22.217, 113.565, 22.19, 113.60, 22.165, 113.60, 22.11,
        113.548, 22.11, 113.545, 22.15, 113.535, 22.18
    )
}
