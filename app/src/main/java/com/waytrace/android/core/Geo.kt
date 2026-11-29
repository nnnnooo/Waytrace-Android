package com.waytrace.android.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {

    private const val EARTH_RADIUS = 6371008.8

    /** 球面距离（米） */
    fun distance(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS * asin(min(1.0, sqrt(h)))
    }

    /** 折线总长（米） */
    fun pathLength(points: List<TrackPoint>): Double {
        if (points.size < 2) return 0.0
        var sum = 0.0
        var previous = points[0]
        for (i in 1 until points.size) {
            val current = points[i]
            sum += distance(LatLng(previous.lat, previous.lon), LatLng(current.lat, current.lon))
            previous = current
        }
        return sum
    }

    /** 点到线段的距离（米），用于轨迹抽稀 / 断点判断 */
    fun distanceToSegmentMeters(p: LatLng, a: LatLng, b: LatLng): Double {
        val metersPerDegLat = 111320.0
        val metersPerDegLon = 111320.0 * cos(Math.toRadians(a.lat))
        val ax = 0.0
        val ay = 0.0
        val bx = (b.lon - a.lon) * metersPerDegLon
        val by = (b.lat - a.lat) * metersPerDegLat
        val px = (p.lon - a.lon) * metersPerDegLon
        val py = (p.lat - a.lat) * metersPerDegLat
        val dx = bx - ax
        val dy = by - ay
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared < 1e-6) return sqrt(px * px + py * py)
        var t = (px * dx + py * dy) / lengthSquared
        if (t < 0.0) t = 0.0
        if (t > 1.0) t = 1.0
        val qx = dx * t
        val qy = dy * t
        return sqrt((px - qx) * (px - qx) + (py - qy) * (py - qy))
    }
}
