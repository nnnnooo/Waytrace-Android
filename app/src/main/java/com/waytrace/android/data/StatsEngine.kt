package com.waytrace.android.data

import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.TimeX
import java.util.Calendar

data class ModeSlice(
    val mode: MovementMode,
    val distance: Double,
    val duration: Long,
    val count: Int,
    val ratio: Float
)

data class OverallStats(
    val totalDistance: Double = 0.0,
    val groundDistance: Double = 0.0,
    val flyDistance: Double = 0.0,
    val dayCount: Int = 0,
    val stayCount: Int = 0,
    val countryCount: Int = 0,
    val cityCount: Int = 0,
    val tripCount: Int = 0,
    val firstDay: Long? = null,
    val lastDay: Long? = null,
    val modes: List<ModeSlice> = emptyList()
)

data class TravellerTrait(val title: String, val emoji: String, val detail: String)

data class TravellerProfile(
    val title: String,
    val emoji: String,
    val summary: String,
    val traits: List<TravellerTrait>,
    val nightRatio: Float,
    val earlyRatio: Float,
    val walkRatio: Float,
    val cycleRatio: Float,
    val autoRatio: Float,
    val newPlaceRatio: Float,
    val homeRatio: Float
)

data class JourneyStation(val name: String, val km: Double, val note: String = "")

data class JourneyRoute(
    val id: String,
    val name: String,
    val emoji: String,
    val totalKm: Double,
    val blurb: String,
    val stations: List<JourneyStation>
) {
    fun reached(km: Double): List<JourneyStation> = stations.filter { it.km <= km }
    fun next(km: Double): JourneyStation? = stations.firstOrNull { it.km > km }
}

data class JourneyProgress(
    val route: JourneyRoute,
    val km: Double,
    val fraction: Float,
    val reached: List<JourneyStation>,
    val next: JourneyStation?
)

data class WayFirst(
    val id: String,
    val kind: FirstKind,
    val date: Long,
    val title: String,
    val place: String?,
    val lat: Double? = null,
    val lon: Double? = null,
    val countryCode: String? = null
)

enum class FirstKind(val label: String, val emoji: String) {
    BEGINNING("开始", "✨"),
    ABROAD("第一次出国", "✈️"),
    COUNTRY("新的国家", "🏳️"),
    CITY("新的城市", "🏙"),
    MUST_SEE("此生必去", "⭐")
}

data class ExtremePoint(val label: String, val name: String, val detail: String, val lat: Double, val lon: Double)

data class Extremes(
    val north: ExtremePoint? = null,
    val south: ExtremePoint? = null,
    val east: ExtremePoint? = null,
    val west: ExtremePoint? = null
)

data class FirstsResult(val firsts: List<WayFirst>, val extremes: Extremes)

/**
 * 统计口径集中在这里，UI 只负责展示。
 * 距离一律用 `track_chunks.distance`（米），飞行单独折算，不混入地面里程。
 */
object StatsEngine {

    fun overall(
        chunks: List<TrackChunk>,
        stays: List<Stay>,
        trips: List<Trip>
    ): OverallStats {
        var ground = 0.0
        var fly = 0.0
        val byMode = LinkedHashMap<MovementMode, Triple<Double, Long, Int>>()

        for (chunk in chunks) {
            val duration = (chunk.endDate - chunk.startDate).coerceAtLeast(0L)
            if (chunk.mode == MovementMode.FLYING) {
                fly += chunk.distance
            } else {
                ground += chunk.distance
            }
            val existing = byMode[chunk.mode] ?: Triple(0.0, 0L, 0)
            byMode[chunk.mode] = Triple(existing.first + chunk.distance, existing.second + duration, existing.third + 1)
        }

        val total = ground + fly
        val modes = byMode.entries
            .map { (mode, value) ->
                ModeSlice(
                    mode = mode,
                    distance = value.first,
                    duration = value.second,
                    count = value.third,
                    ratio = if (total > 0) (value.first / total).toFloat() else 0f
                )
            }
            .sortedByDescending { it.distance }

        val days = (stays.map { TimeX.dayStart(it.arrival) } + chunks.map { TimeX.dayStart(it.startDate) }).toSet().size
        val countries = stays.mapNotNull { it.countryCode?.uppercase()?.takeIf { c -> c.isNotBlank() } }.toSet().size
        val cities = stays.mapNotNull { it.city?.trim()?.takeIf { c -> c.isNotBlank() && !WorldStats.isProvinceOnlyName(c) } }.toSet().size

        return OverallStats(
            totalDistance = total,
            groundDistance = ground,
            flyDistance = fly,
            dayCount = days,
            stayCount = stays.size,
            countryCount = countries,
            cityCount = cities,
            tripCount = trips.size,
            firstDay = stays.minOfOrNull { it.arrival } ?: chunks.minOfOrNull { it.startDate },
            lastDay = stays.maxOfOrNull { it.departure ?: it.arrival } ?: chunks.maxOfOrNull { it.endDate },
            modes = modes
        )
    }

    // ------------------------------------------------------------ 旅人画像

    fun profile(stays: List<Stay>, chunks: List<TrackChunk>, now: Long = System.currentTimeMillis()): TravellerProfile {
        val yearAgo = now - 365L * 86_400_000L
        val recentStays = stays.filter { it.arrival >= yearAgo }
        val recentChunks = chunks.filter { it.startDate >= yearAgo }

        var night = 0
        var early = 0
        for (stay in recentStays) {
            val cal = Calendar.getInstance().apply { timeInMillis = stay.arrival }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            if (hour in 0..4) night++
            if (hour in 5..7) early++
        }
        val stayBase = recentStays.size.coerceAtLeast(1)
        val nightRatio = night.toFloat() / stayBase
        val earlyRatio = early.toFloat() / stayBase

        val walk = recentChunks.filter { it.mode == MovementMode.WALKING || it.mode == MovementMode.RUNNING }.sumOf { it.distance }
        val cycle = recentChunks.filter { it.mode == MovementMode.CYCLING }.sumOf { it.distance }
        val auto = recentChunks.filter { it.mode == MovementMode.AUTOMOTIVE || it.mode == MovementMode.SUBWAY }.sumOf { it.distance }
        val base = (walk + cycle + auto).coerceAtLeast(1.0)
        val walkRatio = (walk / base).toFloat()
        val cycleRatio = (cycle / base).toFloat()
        val autoRatio = (auto / base).toFloat()

        // 新地点：近 90 天首次出现的城市 / 近 90 天去过的城市
        val ninetyAgo = now - 90L * 86_400_000L
        val allCityFirst = LinkedHashMap<String, Long>()
        for (stay in stays.sortedBy { it.arrival }) {
            val city = stay.city?.trim()?.takeIf { it.isNotEmpty() && !WorldStats.isProvinceOnlyName(it) } ?: continue
            allCityFirst.putIfAbsent(city, stay.arrival)
        }
        val recentCities = recentStays.mapNotNull { it.city?.trim()?.takeIf { c -> c.isNotEmpty() && !WorldStats.isProvinceOnlyName(c) } }.toSet()
        val newCities = allCityFirst.filter { it.value >= ninetyAgo && it.key in recentCities }.keys
        val newPlaceRatio = if (recentCities.isEmpty()) 0f else newCities.size.toFloat() / recentCities.size

        var homeMillis = recentStays.filter { it.category == com.waytrace.android.core.PlaceType.HOME }
            .sumOf { it.durationMillis }
        if (homeMillis == 0L && recentStays.isNotEmpty()) {
            // 没有手动标注「家」时，用出现频率最高的 1km 网格估计常住点
            val buckets = recentStays.groupBy { "${Math.round(it.lat * 100)}_${Math.round(it.lon * 100)}" }
            val top = buckets.values.maxByOrNull { list -> list.sumOf { it.durationMillis } }
            if (top != null) {
                val centerLat = top.sumOf { it.lat } / top.size
                val centerLon = top.sumOf { it.lon } / top.size
                homeMillis = recentStays.filter {
                    Geo.distance(LatLng(it.lat, it.lon), LatLng(centerLat, centerLon)) <= 500
                }.sumOf { it.durationMillis }
            }
        }
        val totalStayMillis = recentStays.sumOf { it.durationMillis }.coerceAtLeast(1L)
        val homeRatio = (homeMillis.toDouble() / totalStayMillis).toFloat()

        val traits = ArrayList<TravellerTrait>()
        if (nightRatio >= 0.25f) traits.add(TravellerTrait("夜行者", "🌙", "${(nightRatio * 100).toInt()}% 的到访发生在深夜"))
        if (earlyRatio >= 0.25f) traits.add(TravellerTrait("晨光旅人", "🌅", "${(earlyRatio * 100).toInt()}% 的出发在清晨"))
        if (walkRatio >= 0.30f) traits.add(TravellerTrait("徒步派", "🥾", "地面里程中 ${(walkRatio * 100).toInt()}% 靠双脚"))
        if (cycleRatio >= 0.15f) traits.add(TravellerTrait("骑行者", "🚴", "骑行占比 ${(cycleRatio * 100).toInt()}%"))
        if (autoRatio >= 0.45f) traits.add(TravellerTrait("公路客", "🚗", "乘车占比 ${(autoRatio * 100).toInt()}%"))
        if (newPlaceRatio >= 0.4f) traits.add(TravellerTrait("探索者", "🧭", "近三个月 ${(newPlaceRatio * 100).toInt()}% 的城市是第一次去"))
        if (homeRatio >= 0.55f) traits.add(TravellerTrait("恋家者", "🏠", "在家的时间占 ${(homeRatio * 100).toInt()}%"))

        val primary = when {
            traits.isEmpty() -> TravellerTrait("漫游者", "🌍", "还在慢慢积累你的第一手旅行数据")
            newPlaceRatio >= 0.55f -> traits.firstOrNull { it.title == "探索者" } ?: traits.first()
            walkRatio >= 0.42f -> traits.firstOrNull { it.title == "徒步派" } ?: traits.first()
            autoRatio >= 0.55f -> traits.firstOrNull { it.title == "公路客" } ?: traits.first()
            nightRatio >= 0.35f -> traits.firstOrNull { it.title == "夜行者" } ?: traits.first()
            homeRatio >= 0.65f -> traits.firstOrNull { it.title == "恋家者" } ?: traits.first()
            else -> traits.first()
        }

        val summary = when (primary.title) {
            "探索者" -> "你总在往没去过的地方跑，最近三个月有 ${(newPlaceRatio * 100).toInt()}% 是全新城市。"
            "徒步派" -> "比起坐车，你更愿意用脚步丈量城市，地面里程有 ${(walkRatio * 100).toInt()}% 是走出来的。"
            "公路客" -> "车轮是你最熟悉的旅伴，${(autoRatio * 100).toInt()}% 的地面里程发生在车里。"
            "夜行者" -> "你的故事多发生在深夜，${(nightRatio * 100).toInt()}% 的到访是在 0-5 点。"
            "恋家者" -> "你把大部分时间留在了熟悉的地方，偶尔出发就格外珍贵。"
            "晨光旅人" -> "你习惯早起出发，${(earlyRatio * 100).toInt()}% 的到访发生在清晨。"
            else -> "过去一年你走了 ${TimeX.distance(recentChunks.sumOf { it.distance })}，还在继续。"
        }

        return TravellerProfile(
            title = primary.title,
            emoji = primary.emoji,
            summary = summary,
            traits = traits.take(4),
            nightRatio = nightRatio,
            earlyRatio = earlyRatio,
            walkRatio = walkRatio,
            cycleRatio = cycleRatio,
            autoRatio = autoRatio,
            newPlaceRatio = newPlaceRatio,
            homeRatio = homeRatio
        )
    }

    // ------------------------------------------------------------ 虚拟旅程

    val journeys: List<JourneyRoute> = listOf(
        JourneyRoute(
            "canal", "京杭大运河", "🛶", 1794.0,
            "从北京到宁波，一条把中国南北缝在一起的水路。",
            listOf(
                JourneyStation("北京", 0.0, "起点·通州"), JourneyStation("天津", 130.0), JourneyStation("沧州", 230.0),
                JourneyStation("德州", 360.0), JourneyStation("聊城", 470.0), JourneyStation("济宁", 610.0),
                JourneyStation("徐州", 740.0), JourneyStation("淮安", 880.0, "运河之都"), JourneyStation("扬州", 1030.0),
                JourneyStation("镇江", 1140.0), JourneyStation("无锡", 1250.0), JourneyStation("苏州", 1360.0),
                JourneyStation("嘉兴", 1480.0), JourneyStation("杭州", 1650.0, "人间天堂"), JourneyStation("宁波", 1794.0, "入海")
            )
        ),
        JourneyRoute(
            "318", "318 国道", "🏔", 5476.0,
            "从上海人民广场到樟木口岸，中国人的景观大道。",
            listOf(
                JourneyStation("上海", 0.0, "起点"), JourneyStation("湖州", 180.0), JourneyStation("宣城", 330.0),
                JourneyStation("池州", 470.0), JourneyStation("安庆", 560.0), JourneyStation("武汉", 780.0),
                JourneyStation("荆州", 1000.0), JourneyStation("宜昌", 1130.0), JourneyStation("恩施", 1350.0),
                JourneyStation("重庆", 1700.0), JourneyStation("成都", 2100.0), JourneyStation("雅安", 2250.0),
                JourneyStation("康定", 2400.0), JourneyStation("理塘", 2700.0, "世界高城"), JourneyStation("巴塘", 2850.0),
                JourneyStation("芒康", 3000.0), JourneyStation("左贡", 3200.0), JourneyStation("八宿", 3350.0),
                JourneyStation("林芝", 3700.0), JourneyStation("拉萨", 4100.0), JourneyStation("日喀则", 4300.0),
                JourneyStation("珠峰", 4700.0, "世界之巅"), JourneyStation("樟木", 5476.0, "终点")
            )
        ),
        JourneyRoute(
            "silk", "丝绸之路", "🐫", 7000.0,
            "长安出发，穿过河西走廊与西域，一路向西。",
            listOf(
                JourneyStation("西安", 0.0, "长安"), JourneyStation("宝鸡", 180.0), JourneyStation("天水", 330.0),
                JourneyStation("兰州", 640.0), JourneyStation("武威", 900.0), JourneyStation("张掖", 1100.0),
                JourneyStation("酒泉", 1250.0), JourneyStation("嘉峪关", 1280.0), JourneyStation("敦煌", 1500.0),
                JourneyStation("哈密", 1900.0), JourneyStation("吐鲁番", 2100.0), JourneyStation("乌鲁木齐", 2300.0),
                JourneyStation("喀什", 3000.0), JourneyStation("撒马尔罕", 4200.0), JourneyStation("德黑兰", 5300.0),
                JourneyStation("伊斯坦布尔", 6500.0), JourneyStation("罗马", 7000.0, "终点")
            )
        ),
        JourneyRoute(
            "66", "66 号公路", "🛣", 3940.0,
            "从芝加哥到圣莫尼卡，一条写进美国流行文化的公路。",
            listOf(
                JourneyStation("芝加哥", 0.0, "起点"), JourneyStation("圣路易斯", 480.0), JourneyStation("斯普林菲尔德", 700.0),
                JourneyStation("塔尔萨", 1200.0), JourneyStation("俄克拉何马城", 1400.0), JourneyStation("阿马里洛", 1700.0),
                JourneyStation("阿尔伯克基", 2100.0), JourneyStation("弗拉格斯塔夫", 2500.0),
                JourneyStation("大峡谷", 2600.0), JourneyStation("金曼", 2900.0), JourneyStation("洛杉矶", 3700.0),
                JourneyStation("圣莫尼卡", 3940.0, "终点·太平洋")
            )
        )
    )

    fun journey(id: String, groundKm: Double): JourneyProgress {
        val route = journeys.firstOrNull { it.id == id } ?: journeys.first()
        val km = groundKm.coerceAtLeast(0.0)
        return JourneyProgress(
            route = route,
            km = km,
            fraction = (km / route.totalKm).toFloat().coerceIn(0f, 1f),
            reached = route.reached(km),
            next = route.next(km)
        )
    }

    // ------------------------------------------------------------ 第一次

    fun firsts(stays: List<Stay>, now: Long = System.currentTimeMillis()): FirstsResult {
        val ordered = stays.sortedBy { it.arrival }
        var extremes = Extremes()
        if (ordered.isEmpty()) return FirstsResult(emptyList(), extremes)

        val list = ArrayList<WayFirst>()
        val first = ordered.first()
        list.add(
            WayFirst(
                id = "begin-${first.id}",
                kind = FirstKind.BEGINNING,
                date = first.arrival,
                title = "故事从这里开始",
                place = listOfNotNull(first.displayName, first.city).distinct().joinToString(" · "),
                lat = first.lat,
                lon = first.lon,
                countryCode = first.countryCode
            )
        )

        val homeCountry = PassportStore.homeCountry(ordered)
        val seenCountries = HashSet<String>()
        val seenCities = HashSet<String>()
        var wentAbroad = false

        for (stay in ordered) {
            val code = stay.countryCode?.uppercase()?.takeIf { it.isNotBlank() }
            if (code != null && code != homeCountry && seenCountries.add(code)) {
                val name = CountryNames.name(code)
                list.add(
                    WayFirst(
                        id = "country-$code",
                        kind = if (wentAbroad) FirstKind.COUNTRY else FirstKind.ABROAD,
                        date = stay.arrival,
                        title = if (wentAbroad) "第一次到$name" else "第一次出国，去了$name",
                        place = stay.city,
                        lat = stay.lat,
                        lon = stay.lon,
                        countryCode = code
                    )
                )
                wentAbroad = true
            }

            val city = prepareCityName(stay.city)
            if (city != null) {
                val key = "${code ?: ""}|$city"
                if (seenCities.add(key)) {
                    list.add(
                        WayFirst(
                            id = "city-$key",
                            kind = FirstKind.CITY,
                            date = stay.arrival,
                            title = "第一次到$city",
                            place = null,
                            lat = stay.lat,
                            lon = stay.lon,
                            countryCode = code
                        )
                    )
                }
            }
        }

        // 此生必去：只取首次到访，避免和城市/国家条目重复同一天同一地
        val places = MustSeeCatalog.all
        val visited = MustSeeStore.visitedMap(places, ordered)
        for (place in places) {
            val date = visited[place.id] ?: continue
            list.add(
                WayFirst(
                    id = "mustsee-${place.id}",
                    kind = FirstKind.MUST_SEE,
                    date = date,
                    title = "第一次到${place.name}",
                    place = place.region,
                    lat = place.lat,
                    lon = place.lon
                )
            )
        }

        fun extreme(stay: Stay, label: String): ExtremePoint {
            val name = (if (stay.isLandmark) stay.placeName else null)
                ?: stay.customName
                ?: stay.city
                ?: stay.displayName
            val detail = buildString {
                stay.countryCode?.let { append(flagEmojiOf(it)).append(' ') }
                append(stay.countryCode?.let { CountryNames.name(it) } ?: stay.country ?: "")
            }.trim()
            return ExtremePoint(label, name, detail, stay.lat, stay.lon)
        }

        extremes = Extremes(
            north = extreme(ordered.maxByOrNull { it.lat }!!, "最北"),
            south = extreme(ordered.minByOrNull { it.lat }!!, "最南"),
            east = extreme(ordered.maxByOrNull { it.lon }!!, "最东"),
            west = extreme(ordered.minByOrNull { it.lon }!!, "最西")
        )

        return FirstsResult(list.sortedByDescending { it.date }, extremes)
    }

    /**
     * 「新的城市」去噪：
     * - 过滤以「省」「自治区」结尾的兜底名称，以及「未知地点」；
     * - 直辖市与港澳台保留（「北京市」等不会被过滤）。
     */
    fun prepareCityName(raw: String?): String? {
        val city = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (city == "未知地点") return null
        if (city.endsWith("省") || city.endsWith("自治区")) return null
        if (WorldStats.isProvinceOnlyName(city)) {
            // isProvinceOnlyName 还覆盖「特别行政区」，但港澳台需要保留
            if (!city.endsWith("特别行政区")) return null
        }
        return city
    }

    fun flagEmojiOf(code: String): String {
        val upper = code.uppercase()
        if (upper.length != 2) return "🏳️"
        val first = 0x1F1E6 - 'A'.code + upper[0].code
        val second = 0x1F1E6 - 'A'.code + upper[1].code
        return if (first in 0x1F1E6..0x1F1FF && second in 0x1F1E6..0x1F1FF) {
            String(Character.toChars(first)) + String(Character.toChars(second))
        } else "🏳️"
    }
}
