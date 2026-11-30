package com.waytrace.android.data

import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.TimeX
import java.util.Calendar
import java.util.Locale

/** 国家维度统计 */
data class CountryStat(
    val code: String,
    val name: String,
    val continent: String,
    val stayCount: Int,
    val dayCount: Int,
    val cityCount: Int,
    val firstVisit: Long,
    val lastVisit: Long
)

/** 城市维度统计 */
data class CityStat(
    val city: String,
    val country: String,
    val stayCount: Int,
    val dayCount: Int,
    val firstVisit: Long,
    val lastVisit: Long
)

/** 一次「到访」：同一城市连续几天归为一段 */
data class CityStint(
    val id: String,
    val city: String,
    val start: Long,
    val end: Long,
    val days: Int,
    val stayCount: Int,
    val lat: Double,
    val lon: Double,
    val stayIds: List<String>
) {
    val isSingleDay: Boolean get() = days <= 1
}

/**
 * 足迹统计口径与 iOS `WorldView` / `RegionDetailViews` 一致：
 * 天数按「到达日」去重，城市按 `city` 字段去重，地点按展示名去重。
 */
object WorldStats {

    fun dayKey(millis: Long): Long = TimeX.dayStart(millis)

    fun totalDays(stays: List<Stay>): Int = stays.map { dayKey(it.arrival) }.toSet().size

    fun cityCount(stays: List<Stay>): Int =
        stays.mapNotNull { it.city?.takeIf { c -> c.isNotBlank() } }.toSet().size

    fun placeCount(stays: List<Stay>): Int =
        stays.map { it.displayName }.filter { it != "未知地点" }.toSet().size

    fun countryStats(stays: List<Stay>): List<CountryStat> {
        val grouped = stays
            .mapNotNull { stay -> stay.countryCode?.takeIf { it.isNotBlank() }?.let { it.uppercase() to stay } }
            .groupBy({ it.first }, { it.second })

        return grouped.map { (code, list) ->
            CountryStat(
                code = code,
                name = CountryNames.name(code),
                continent = CountryNames.continent(code),
                stayCount = list.size,
                dayCount = list.map { dayKey(it.arrival) }.toSet().size,
                cityCount = list.mapNotNull { it.city?.takeIf { c -> c.isNotBlank() } }.toSet().size,
                firstVisit = list.minOf { it.arrival },
                lastVisit = list.maxOf { it.arrival }
            )
        }.sortedByDescending { it.dayCount }
    }

    fun cityStats(stays: List<Stay>): List<CityStat> {
        return stays
            .filter { !it.city.isNullOrBlank() }
            .groupBy { it.city!!.trim() }
            .map { (city, list) ->
                CityStat(
                    city = city,
                    country = list.firstNotNullOfOrNull { it.country } ?: "",
                    stayCount = list.size,
                    dayCount = list.map { dayKey(it.arrival) }.toSet().size,
                    firstVisit = list.minOf { it.arrival },
                    lastVisit = list.maxOf { it.arrival }
                )
            }
            .sortedByDescending { it.dayCount }
    }

    /** 省级兜底名（Geocoder 只给到省时会出现「河北省」这种城市名）；与 iOS 完全一致 */
    fun isProvinceOnlyName(name: String): Boolean =
        name.endsWith("省") || name.endsWith("自治区") || name == "未知地点"

    /**
     * 把连续的同城停留合成一次「到访」。
     * 省级兜底名会用邻近 36 小时内、80km 内的正常城市名替换（与 iOS 一致）。
     */
    fun stints(stays: List<Stay>): List<CityStint> {
        val sorted = stays.sortedBy { it.arrival }
        if (sorted.isEmpty()) return emptyList()

        val names = sorted.map { it.city?.takeIf { c -> c.isNotBlank() } ?: it.displayName }.toMutableList()
        val maxWindow = 36 * 3600 * 1000L
        for (i in names.indices) {
            if (!isProvinceOnlyName(names[i])) continue
            val cur = sorted[i]
            var bestName: String? = null
            var bestDiff = Long.MAX_VALUE

            var j = i - 1
            while (j >= 0) {
                val dt = cur.arrival - sorted[j].arrival
                if (dt > maxWindow) break
                if (!isProvinceOnlyName(names[j]) && dt < bestDiff &&
                    Geo.distance(LatLng(cur.lat, cur.lon), LatLng(sorted[j].lat, sorted[j].lon)) < 80_000
                ) {
                    bestDiff = dt
                    bestName = names[j]
                }
                j--
            }
            j = i + 1
            while (j < sorted.size) {
                val dt = sorted[j].arrival - cur.arrival
                if (dt > maxWindow) break
                if (!isProvinceOnlyName(names[j]) && dt < bestDiff &&
                    Geo.distance(LatLng(cur.lat, cur.lon), LatLng(sorted[j].lat, sorted[j].lon)) < 80_000
                ) {
                    bestDiff = dt
                    bestName = names[j]
                }
                j++
            }
            if (bestName != null) names[i] = bestName
        }

        class Bucket(
            val city: String,
            var start: Long,
            var end: Long,
            var lastDay: Long,
            val days: MutableSet<Long>,
            var count: Int,
            var latSum: Double,
            var lonSum: Double,
            val stayIds: MutableList<String>
        )

        val buckets = ArrayList<Bucket>()
        for (index in sorted.indices) {
            val stay = sorted[index]
            val city = names[index]
            val stayStartDay = dayKey(stay.arrival)
            val stayEnd = maxOf(stay.departure ?: stay.arrival, stay.arrival)
            val stayEndDay = dayKey(stayEnd)

            val last = buckets.lastOrNull()
            if (last != null && last.city == city) {
                val gapDays = ((stayStartDay - last.lastDay) / 86_400_000L)
                if (gapDays <= 1) {
                    if (stayEnd > last.end) last.end = stayEnd
                    if (stayEndDay > last.lastDay) last.lastDay = stayEndDay
                    last.days.add(stayStartDay)
                    last.count += 1
                    last.latSum += stay.lat
                    last.lonSum += stay.lon
                    last.stayIds.add(stay.id)
                    continue
                }
            }
            buckets.add(
                Bucket(
                    city = city,
                    start = stay.arrival,
                    end = stayEnd,
                    lastDay = stayEndDay,
                    days = mutableSetOf(stayStartDay),
                    count = 1,
                    latSum = stay.lat,
                    lonSum = stay.lon,
                    stayIds = mutableListOf(stay.id)
                )
            )
        }

        return buckets.mapIndexed { index, b ->
            CityStint(
                id = "$index-${b.city}-${b.start}-${b.count}",
                city = b.city,
                start = b.start,
                end = b.end,
                days = maxOf(1, b.days.size),
                stayCount = b.count,
                lat = b.latSum / b.count,
                lon = b.lonSum / b.count,
                stayIds = b.stayIds.toList()
            )
        }.sortedByDescending { it.start }
    }

    /** 12 个月柱状图数据（按 arrival 落到月） */
    fun monthlyHistogram(stays: List<Stay>, year: Int?): IntArray {
        val result = IntArray(12)
        val cal = Calendar.getInstance(Locale.CHINA)
        for (stay in stays) {
            cal.timeInMillis = stay.arrival
            val y = cal.get(Calendar.YEAR)
            if (year != null && y != year) continue
            val month = cal.get(Calendar.MONTH)
            if (month in 0..11) result[month] += 1
        }
        return result
    }

    fun yearsOf(stays: List<Stay>): List<Int> {
        val cal = Calendar.getInstance(Locale.CHINA)
        return stays.map {
            cal.timeInMillis = it.arrival
            cal.get(Calendar.YEAR)
        }.distinct().sortedDescending()
    }
}

/** 国家码 → 中文名 / 大洲 */
object CountryNames {

    private val zhNames = mapOf(
        "CN" to "中国", "HK" to "中国香港", "MO" to "中国澳门", "TW" to "中国台湾",
        "JP" to "日本", "KR" to "韩国", "KP" to "朝鲜", "MN" to "蒙古",
        "SG" to "新加坡", "MY" to "马来西亚", "TH" to "泰国", "VN" to "越南",
        "PH" to "菲律宾", "ID" to "印度尼西亚", "IN" to "印度", "AE" to "阿联酋",
        "SA" to "沙特阿拉伯", "QA" to "卡塔尔", "IL" to "以色列", "TR" to "土耳其",
        "KZ" to "哈萨克斯坦", "UZ" to "乌兹别克斯坦", "PK" to "巴基斯坦", "BD" to "孟加拉国",
        "LK" to "斯里兰卡", "NP" to "尼泊尔", "MM" to "缅甸", "KH" to "柬埔寨",
        "LA" to "老挝", "BN" to "文莱", "IR" to "伊朗", "IQ" to "伊拉克",
        "US" to "美国", "CA" to "加拿大", "MX" to "墨西哥", "CU" to "古巴",
        "BR" to "巴西", "AR" to "阿根廷", "CL" to "智利", "PE" to "秘鲁",
        "CO" to "哥伦比亚", "VE" to "委内瑞拉", "EC" to "厄瓜多尔", "BO" to "玻利维亚",
        "UY" to "乌拉圭", "PY" to "巴拉圭",
        "GB" to "英国", "FR" to "法国", "DE" to "德国", "IT" to "意大利",
        "ES" to "西班牙", "PT" to "葡萄牙", "NL" to "荷兰", "BE" to "比利时",
        "CH" to "瑞士", "AT" to "奥地利", "SE" to "瑞典", "NO" to "挪威",
        "DK" to "丹麦", "FI" to "芬兰", "IS" to "冰岛", "IE" to "爱尔兰",
        "RU" to "俄罗斯", "GR" to "希腊", "CZ" to "捷克", "PL" to "波兰",
        "HU" to "匈牙利", "RO" to "罗马尼亚", "BG" to "保加利亚", "HR" to "克罗地亚",
        "SI" to "斯洛文尼亚", "SK" to "斯洛伐克", "RS" to "塞尔维亚", "UA" to "乌克兰",
        "EE" to "爱沙尼亚", "LV" to "拉脱维亚", "LT" to "立陶宛", "LU" to "卢森堡",
        "MT" to "马耳他", "CY" to "塞浦路斯",
        "AU" to "澳大利亚", "NZ" to "新西兰", "FJ" to "斐济", "PG" to "巴布亚新几内亚",
        "ZA" to "南非", "EG" to "埃及", "MA" to "摩洛哥", "KE" to "肯尼亚",
        "ET" to "埃塞俄比亚", "TZ" to "坦桑尼亚", "NG" to "尼日利亚", "GH" to "加纳",
        "TN" to "突尼斯", "DZ" to "阿尔及利亚", "MU" to "毛里求斯", "SC" to "塞舌尔"
    )

    private val asia = setOf(
        "CN", "HK", "MO", "TW", "JP", "KR", "KP", "MN", "SG", "MY", "TH", "VN", "PH", "ID",
        "IN", "AE", "SA", "QA", "IL", "TR", "KZ", "UZ", "PK", "BD", "LK", "NP", "MM", "KH",
        "LA", "BN", "IR", "IQ"
    )
    private val europe = setOf(
        "GB", "FR", "DE", "IT", "ES", "PT", "NL", "BE", "CH", "AT", "SE", "NO", "DK", "FI",
        "IS", "IE", "RU", "GR", "CZ", "PL", "HU", "RO", "BG", "HR", "SI", "SK", "RS", "UA",
        "EE", "LV", "LT", "LU", "MT", "CY"
    )
    private val northAmerica = setOf("US", "CA", "MX", "CU", "GT", "CR", "PA", "DO", "JM")
    private val southAmerica = setOf("BR", "AR", "CL", "PE", "CO", "VE", "EC", "BO", "UY", "PY")
    private val oceania = setOf("AU", "NZ", "FJ", "PG")
    private val africa = setOf(
        "ZA", "EG", "MA", "KE", "ET", "TZ", "NG", "GH", "TN", "DZ", "MU", "SC"
    )

    val continents = listOf("全部", "亚洲", "欧洲", "北美洲", "南美洲", "大洋洲", "非洲")

    fun name(code: String): String {
        val key = code.uppercase()
        zhNames[key]?.let { return it }
        // 兜底：系统 Locale 的中文国家名
        return runCatching {
            val locale = Locale.Builder().setRegion(key).build()
            locale.getDisplayCountry(Locale.SIMPLIFIED_CHINESE).ifBlank { key }
        }.getOrDefault(key)
    }

    fun continent(code: String): String {
        val key = code.uppercase()
        return when {
            key in asia -> "亚洲"
            key in europe -> "欧洲"
            key in northAmerica -> "北美洲"
            key in southAmerica -> "南美洲"
            key in oceania -> "大洋洲"
            key in africa -> "非洲"
            else -> "其他"
        }
    }
}
