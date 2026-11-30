package com.waytrace.android.data

import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.PlaceType
import java.util.Calendar

/**
 * 「那年今日」与「久别重逢」的计算，规则与 iOS `MemoriesEngine` 一致：
 * - 那年今日：往年的同月同日挑一条（同一天多条取停留时间最长的），按年份倒序；
 * - 久别重逢：今天回到一个 ≥365 天没去过、200 米内的非家/公司地点。
 */
object MemoriesEngine {

    data class OnThisDayMemory(
        val id: String,
        val yearsAgo: Int,
        val year: Int,
        val stay: Stay
    )

    data class ReunionMoment(
        val id: String,
        val placeName: String,
        val lastVisitDate: Long,
        val daysSinceLastVisit: Int,
        val totalVisits: Int
    )

    fun onThisDay(dayMillis: Long, stays: List<Stay>): List<OnThisDayMemory> {
        val cal = Calendar.getInstance()
        cal.timeInMillis = dayMillis
        val curYear = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val day = cal.get(Calendar.DAY_OF_MONTH)

        val byYear = HashMap<Int, Stay>()
        val c = Calendar.getInstance()
        for (stay in stays) {
            c.timeInMillis = stay.arrival
            val year = c.get(Calendar.YEAR)
            if (year >= curYear) continue
            if (c.get(Calendar.MONTH) != month || c.get(Calendar.DAY_OF_MONTH) != day) continue
            val existing = byYear[year]
            if (existing == null || stay.durationMillis > existing.durationMillis) {
                byYear[year] = stay
            }
        }

        return byYear.map { (year, stay) ->
            OnThisDayMemory(id = stay.id, yearsAgo = curYear - year, year = year, stay = stay)
        }.sortedByDescending { it.year }
    }

    fun reunion(todayStays: List<Stay>, allStays: List<Stay>): ReunionMoment? {
        val dayMs = 86_400_000L
        for (todayStay in todayStays.asReversed()) {
            if (todayStay.category == PlaceType.HOME || todayStay.category == PlaceType.WORK) continue
            val here = LatLng(todayStay.lat, todayStay.lon)
            val earlier = allStays
                .filter { other ->
                    other.id != todayStay.id &&
                        other.arrival < todayStay.arrival - dayMs &&
                        Geo.distance(here, LatLng(other.lat, other.lon)) <= 200.0
                }
                .sortedByDescending { it.arrival }
            val last = earlier.firstOrNull() ?: continue
            val daysGap = ((todayStay.arrival - last.arrival) / dayMs).toInt()
            if (daysGap >= 365) {
                return ReunionMoment(
                    id = todayStay.id,
                    placeName = todayStay.displayName,
                    lastVisitDate = last.arrival,
                    daysSinceLastVisit = daysGap,
                    totalVisits = earlier.size + 1
                )
            }
        }
        return null
    }
}
