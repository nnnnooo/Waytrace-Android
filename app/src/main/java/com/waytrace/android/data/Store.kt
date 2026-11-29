package com.waytrace.android.data

import android.content.Context
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.TagState
import com.waytrace.android.core.TimeX
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * 全局数据入口：包装 [WaytraceDb]，并把「今天」的数据以 StateFlow 暴露给 Compose。
 *
 * 定位服务与 UI 都只通过这里读写数据库，避免并发写两份缓存。
 */
object Store {

    private var dbRef: WaytraceDb? = null
    private var appContext: Context? = null

    private val _todayChunks = MutableStateFlow<List<TrackChunk>>(emptyList())
    val todayChunks: StateFlow<List<TrackChunk>> = _todayChunks.asStateFlow()

    private val _todayStays = MutableStateFlow<List<Stay>>(emptyList())
    val todayStays: StateFlow<List<Stay>> = _todayStays.asStateFlow()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private var currentDayStart: Long = 0L

    @Volatile
    private var rulesCache: List<PlaceRule> = emptyList()

    @Volatile
    private var rulesLoadedAt: Long = 0L

    @Synchronized
    fun init(context: Context) {
        if (dbRef == null) {
            appContext = context.applicationContext
            dbRef = WaytraceDb.get(context)
            refresh()
        }
    }

    fun db(): WaytraceDb = dbRef ?: throw IllegalStateException("Store 未初始化")

    fun context(): Context = appContext ?: throw IllegalStateException("Store 未初始化")

    // ------------------------------------------------------------ 读取

    fun chunksOfDay(dayMillis: Long): List<TrackChunk> =
        db().chunksBetween(TimeX.dayStart(dayMillis), TimeX.dayEnd(dayMillis))

    fun staysOfDay(dayMillis: Long): List<Stay> =
        db().staysBetween(TimeX.dayStart(dayMillis), TimeX.dayEnd(dayMillis))

    fun allChunks(): List<TrackChunk> = db().allChunks()

    fun allStays(): List<Stay> = db().allStays()

    fun privacyZones(): List<PrivacyZone> = db().privacyZones()

    fun stay(id: String): Stay? = db().allStays().firstOrNull { it.id == id }

    fun chunk(id: String): TrackChunk? = db().allChunks().firstOrNull { it.id == id }

    fun openStay(): Stay? = db().openStays().firstOrNull()

    // ------------------------------------------------------------ 刷新

    fun refresh(now: Long = System.currentTimeMillis()) {
        val dayStart = TimeX.dayStart(now)
        currentDayStart = dayStart
        val dayEnd = TimeX.dayEnd(now)
        _todayChunks.value = db().chunksBetween(dayStart, dayEnd)
        _todayStays.value = db().staysBetween(dayStart, dayEnd)
        _revision.value = _revision.value + 1
    }

    // ------------------------------------------------------------ 写入

    fun insertChunk(chunk: TrackChunk) {
        db().insertChunk(chunk)
        refresh()
    }

    fun deleteChunk(id: String) {
        db().deleteChunk(id)
        refresh()
    }

    fun updateChunkMode(id: String, modeRaw: String) {
        db().updateChunkMode(id, modeRaw)
        refresh()
    }

    fun saveStay(stay: Stay) {
        db().upsertStay(stay)
        refresh()
    }

    fun deleteStay(id: String) {
        db().deleteStay(id)
        refresh()
    }

    fun newStay(arrival: Long, lat: Double, lon: Double, sampleCount: Int): Stay {
        return Stay(
            id = UUID.randomUUID().toString().uppercase(),
            arrival = arrival,
            departure = null,
            lat = lat,
            lon = lon,
            sampleCount = sampleCount
        )
    }

    // ------------------------------------------------------------ 地点规则

    fun activeRules(): List<PlaceRule> {
        val now = System.currentTimeMillis()
        if (now - rulesLoadedAt > 60_000L) {
            rulesCache = db().activeRules()
            rulesLoadedAt = now
        }
        return rulesCache
    }

    fun invalidateRules() {
        rulesLoadedAt = 0L
    }

    /** 命中活跃地点规则则返回规则本身 */
    fun ruleAt(lat: Double, lon: Double): PlaceRule? {
        val point = LatLng(lat, lon)
        return activeRules().firstOrNull { rule ->
            Geo.distance(point, LatLng(rule.lat, rule.lon)) <= rule.radius
        }
    }

    /** 用已知地点（规则 / 历史停留）补全停留点名称与类型 */
    fun applyKnownName(stay: Stay): Stay {
        val rule = ruleAt(stay.lat, stay.lon)
        if (rule != null) {
            return stay.copy(
                placeName = rule.name,
                categoryRaw = rule.categoryRaw ?: stay.categoryRaw,
                tagStateRaw = TagState.TAGGED
            )
        }
        if (stay.placeName == null) {
            // 与 iOS 一致：附近 150 米内历史停留的名字可复用，避免重复逆地理
            val previous = allStays()
                .asReversed()
                .firstOrNull { it.id != stay.id && it.placeName != null }
            // 仅在非常接近时复用，这里只做同一点位（25 米内）匹配
            if (previous != null &&
                Geo.distance(LatLng(stay.lat, stay.lon), LatLng(previous.lat, previous.lon)) <= 25.0
            ) {
                return stay.copy(
                    placeName = previous.placeName,
                    categoryRaw = stay.categoryRaw ?: previous.categoryRaw,
                    street = previous.street,
                    city = previous.city,
                    region = previous.region,
                    country = previous.country,
                    countryCode = previous.countryCode
                )
            }
        }
        return stay
    }

    /** 停留样本收敛（只算不写，调用方按 10 个样本一批落盘，减少停留期写库次数） */
    fun refineStay(stay: Stay, lat: Double, lon: Double): Stay {
        val n = stay.sampleCount.toDouble()
        return stay.copy(
            lat = (stay.lat * n + lat) / (n + 1),
            lon = (stay.lon * n + lon) / (n + 1),
            sampleCount = stay.sampleCount + 1
        )
    }
}
