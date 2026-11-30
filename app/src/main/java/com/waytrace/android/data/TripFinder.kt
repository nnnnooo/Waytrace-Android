package com.waytrace.android.data

import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.TimeX
import java.util.Calendar

/** 自动发现的旅程（尚未入库） */
data class DiscoveredTrip(
    val id: String,
    val title: String,
    val startDate: Long,
    val endDate: Long,
    val cities: List<String>,
    val countries: List<String>,
    val stayCount: Int
) {
    val days: Int
        get() {
            val start = TimeX.dayStart(startDate)
            val end = TimeX.dayStart(endDate - 1)
            return ((end - start) / 86_400_000L).toInt().coerceAtLeast(1) + 1
        }
}

/**
 * 从历史停留里自动发现「离开常住地 80km 以上的连续多日行程」。
 *
 * 算法与 iOS `TripFinder.discover` 一致：
 * - 常住地 = 20km 网格内停留最多的格子中心；
 * - 离开常住地 ≥80km 的停留按时间排序，间隔 >36h 分成新的一段；
 * - 段内跨天 ≥2 天才算旅程；
 * - 与已保存旅程时间重叠的自动跳过。
 */
object TripFinder {

    fun discover(stays: List<Stay>, existingTrips: List<Trip>): List<DiscoveredTrip> {
        if (stays.size < 2) return emptyList()
        val home = estimateHome(stays) ?: return emptyList()
        val homePoint = LatLng(home.first, home.second)

        val away = stays
            .filter { Geo.distance(LatLng(it.lat, it.lon), homePoint) >= 80_000 }
            .sortedBy { it.arrival }
        if (away.isEmpty()) return emptyList()

        val groups = ArrayList<MutableList<Stay>>()
        var current = mutableListOf(away.first())
        for (stay in away.drop(1)) {
            val previous = current.last()
            val previousEnd = previous.departure ?: previous.arrival
            val gap = stay.arrival - previousEnd
            val distance = Geo.distance(LatLng(previous.lat, previous.lon), LatLng(stay.lat, stay.lon))
            if (gap <= 36 * 3600_000L && distance < 5_000_000) {
                current.add(stay)
            } else {
                groups.add(current)
                current = mutableListOf(stay)
            }
        }
        groups.add(current)

        val results = ArrayList<DiscoveredTrip>()
        for (group in groups) {
            val first = group.firstOrNull() ?: continue
            val last = group.last()
            val start = TimeX.dayStart(first.arrival)
            val rawEnd = last.departure ?: last.arrival
            val end = TimeX.dayStart(rawEnd) + 86_400_000L
            val daySpan = ((end - start) / 86_400_000L).toInt()
            if (daySpan < 2 && group.size < 2) continue

            val alreadySaved = existingTrips.any { trip ->
                trip.startDate <= end && (trip.endDate ?: System.currentTimeMillis()) >= start
            }
            if (alreadySaved) continue

            val cities = group.mapNotNull { it.city?.trim()?.takeIf { c -> c.isNotEmpty() } }.distinct()
            val countries = group.mapNotNull { it.country?.trim()?.takeIf { c -> c.isNotEmpty() } }.distinct()
            val title = when {
                cities.size == 1 -> "${cities.first()}之旅"
                cities.size > 1 -> cities.take(2).joinToString("·")
                countries.size == 1 -> "${countries.first()}之旅"
                else -> "${TimeX.monthDay(start)}出行"
            }
            results.add(
                DiscoveredTrip(
                    id = "${start / 1000}-${end / 1000}",
                    title = title.ifBlank { "一次远行" },
                    startDate = start,
                    endDate = end,
                    cities = cities,
                    countries = countries,
                    stayCount = group.size
                )
            )
        }
        return results.sortedByDescending { it.startDate }
    }

    /** 20km 网格取停留最多的格子，返回格子内平均坐标 */
    private fun estimateHome(stays: List<Stay>): Pair<Double, Double>? {
        val buckets = LinkedHashMap<String, MutableList<Stay>>()
        for (stay in stays) {
            val key = "${Math.round(stay.lat * 5)}_${Math.round(stay.lon * 5)}"
            buckets.getOrPut(key) { mutableListOf() }.add(stay)
        }
        val top = buckets.values.maxByOrNull { it.size } ?: return null
        if (top.isEmpty()) return null
        return top.sumOf { it.lat } / top.size to top.sumOf { it.lon } / top.size
    }

    /** 旅程区间内覆盖的日期数（含首尾） */
    fun daySpan(start: Long, end: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = TimeX.dayStart(start)
        var days = 1
        while (cal.timeInMillis + 86_400_000L <= TimeX.dayStart(end)) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            days++
            if (days > 400) break
        }
        return days
    }
}
