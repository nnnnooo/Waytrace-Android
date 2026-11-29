package com.waytrace.android.core

import kotlin.math.max
import kotlin.math.min

/**
 * 行政区多边形几何工具：Douglas-Peucker 轻度抽稀 + 射线法点在多边形内判定。
 *
 * 算法与 iOS `ChinaGeoLoader.simplifyCoords / pointInRing` 逐行对齐，
 * 保证同一份 GeoJSON 在两端抽稀后的轮廓与命中结果一致。
 */
object GeoPoly {

    /** 去重相邻重复点 */
    fun dedupe(raw: List<LatLng>): List<LatLng> {
        if (raw.isEmpty()) return raw
        val out = ArrayList<LatLng>(raw.size)
        var last: LatLng? = null
        for (p in raw) {
            if (last == null || p.lat != last.lat || p.lon != last.lon) {
                out.add(p)
                last = p
            }
        }
        return out
    }

    /**
     * 两级抽稀：先按径向距离快速抽稀，再跑迭代版 Douglas-Peucker。
     * tolerance 为经纬度单位（1e-3 约等于 100 米量级）。
     */
    fun simplify(coords: List<LatLng>, tolerance: Double): List<LatLng> {
        if (tolerance <= 0.0 || coords.size <= 6) return coords
        val tolSq = tolerance * tolerance

        // Step 1: 径向距离抽稀（阈值取 0.6 * tolerance）
        val filtered = ArrayList<LatLng>(coords.size / 3 + 2)
        filtered.add(coords[0])
        var prev = coords[0]
        for (i in 1 until coords.size - 1) {
            val p = coords[i]
            val dLat = p.lat - prev.lat
            val dLon = p.lon - prev.lon
            if (dLat * dLat + dLon * dLon >= tolSq * 0.36) {
                filtered.add(p)
                prev = p
            }
        }
        filtered.add(coords[coords.size - 1])
        if (filtered.size <= 6) return filtered

        // Step 2: 迭代 Douglas-Peucker（显式栈，避免深递归）
        val n = filtered.size
        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, n - 1))
        while (stack.isNotEmpty()) {
            val pair = stack.removeLast()
            val start = pair[0]
            val end = pair[1]
            if (end - start <= 1) continue
            val a = filtered[start]
            val b = filtered[end]
            var maxDistSq = 0.0
            var maxIdx = start
            for (i in start + 1 until end) {
                val dSq = perpendicularDistSq(filtered[i], a, b)
                if (dSq > maxDistSq) {
                    maxDistSq = dSq
                    maxIdx = i
                }
            }
            if (maxDistSq > tolSq) {
                keep[maxIdx] = true
                stack.addLast(intArrayOf(start, maxIdx))
                stack.addLast(intArrayOf(maxIdx, end))
            }
        }

        val simplified = ArrayList<LatLng>(n / 3 + 2)
        for (i in 0 until n) if (keep[i]) simplified.add(filtered[i])
        return if (simplified.size >= 3) simplified else filtered
    }

    private fun perpendicularDistSq(p: LatLng, a: LatLng, b: LatLng): Double {
        val dx = b.lon - a.lon
        val dy = b.lat - a.lat
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0.0) {
            val ex = p.lon - a.lon
            val ey = p.lat - a.lat
            return ex * ex + ey * ey
        }
        var t = ((p.lon - a.lon) * dx + (p.lat - a.lat) * dy) / lenSq
        t = t.coerceIn(0.0, 1.0)
        val ex = p.lon - (a.lon + t * dx)
        val ey = p.lat - (a.lat + t * dy)
        return ex * ex + ey * ey
    }

    /** 射线法：点是否落在环内 */
    fun pointInRing(point: LatLng, ring: List<LatLng>): Boolean {
        if (ring.size < 3) return false
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[j]
            if ((a.lat > point.lat) != (b.lat > point.lat)) {
                val x = (b.lon - a.lon) * (point.lat - a.lat) / (b.lat - a.lat) + a.lon
                if (point.lon < x) inside = !inside
            }
            j = i
        }
        return inside
    }

    /** 环的跨度（度），用于剔除 MultiPolygon 里的碎岛 */
    fun ringSpan(ring: List<LatLng>): Double {
        var minLat = 90.0
        var maxLat = -90.0
        var minLon = 180.0
        var maxLon = -180.0
        for (p in ring) {
            minLat = min(minLat, p.lat)
            maxLat = max(maxLat, p.lat)
            minLon = min(minLon, p.lon)
            maxLon = max(maxLon, p.lon)
        }
        return max(maxLat - minLat, maxLon - minLon)
    }
}
