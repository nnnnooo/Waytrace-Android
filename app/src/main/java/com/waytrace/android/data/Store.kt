package com.waytrace.android.data

import android.content.Context
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.PlaceType
import com.waytrace.android.core.Prefs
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

    // ------------------------------------------------------------ 轨迹点编辑

    /** 用新的点列覆盖某段轨迹（轨迹点编辑器提交时调用） */
    fun updateChunkPoints(chunk: TrackChunk, points: List<com.waytrace.android.core.TrackPoint>) {
        db().insertChunk(chunk.withPoints(points))
        refresh()
    }

    fun deleteChunks(ids: Collection<String>) {
        if (ids.isEmpty()) return
        for (id in ids) db().deleteChunk(id)
        refresh()
    }

    /**
     * 撤销：把整段轨迹快照写回，并删掉快照里已经不存在的新增段。
     * 与 iOS 的 `undo()` 行为一致（先删差集，再批量回写）。
     */
    fun restoreChunkSnapshot(snapshot: List<TrackChunk>, deleteIds: Collection<String>) {
        for (id in deleteIds) db().deleteChunk(id)
        for (chunk in snapshot) db().insertChunk(chunk)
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

    // ------------------------------------------------------------ 旅程

    fun trips(): List<Trip> = db().allTrips()

    fun trip(id: String): Trip? = db().allTrips().firstOrNull { it.id == id }

    fun saveTrip(trip: Trip): Trip {
        db().upsertTrip(trip)
        refresh()
        return trip
    }

    fun deleteTrip(id: String) {
        if (Prefs.activeTripId == id) {
            Prefs.activeTripId = null
            Prefs.activeTripMode = null
        }
        db().deleteTrip(id)
        refresh()
    }

    /** 旅程区间内的轨迹：优先取 trip_id 关联，其次按时间重叠兜底（兼容 iOS 老数据） */
    fun chunksForTrip(trip: Trip): List<TrackChunk> {
        val tagged = db().chunksForTrip(trip.id)
        if (tagged.isNotEmpty()) return tagged
        val end = trip.endDate ?: Long.MAX_VALUE
        return db().chunksBetween(trip.startDate, end)
    }

    fun staysForTrip(trip: Trip): List<Stay> {
        val end = trip.endDate ?: Long.MAX_VALUE
        return db().staysBetween(trip.startDate, end)
    }

    /** 保存旅程时把区间内尚未归属的轨迹挂到该旅程，iOS 端按 trip_id 也能读到 */
    fun attachChunks(trip: Trip) {
        val end = trip.endDate ?: System.currentTimeMillis()
        for (chunk in db().chunksBetween(trip.startDate, end)) {
            if (chunk.tripId == null) db().updateChunkTrip(chunk.id, trip.id)
        }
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

    // ------------------------------------------------------------ 地点管理

    fun allRules(): List<PlaceRule> = db().allRules()

    /**
     * 保存规则并做同名重叠去重：同名且圆心距小于两者较大半径时，删掉旧的那条，
     * 避免同一家店反复调整后堆出多条围栏抢定位名额。
     */
    fun saveRule(rule: PlaceRule): PlaceRule {
        val rules = db().allRules()
        for (existing in rules) {
            if (existing.id == rule.id) continue
            if (existing.name != rule.name) continue
            val distance = Geo.distance(
                LatLng(rule.lat, rule.lon),
                LatLng(existing.lat, existing.lon)
            )
            if (distance < maxOf(existing.radius, rule.radius)) {
                db().deleteRule(existing.id)
            }
        }
        db().upsertRule(rule)
        invalidateRules()
        refresh()
        return rule
    }

    fun deleteRule(id: String) {
        db().deleteRule(id)
        invalidateRules()
        refresh()
    }

    /** 忽略地点：删掉规则，并把范围内的自定义名称 / 类型恢复成原始数据 */
    fun ignorePlace(lat: Double, lon: Double, radius: Double): Int {
        val center = LatLng(lat, lon)
        var changed = 0
        for (stay in db().allStays()) {
            if (Geo.distance(center, LatLng(stay.lat, stay.lon)) > radius) continue
            if (stay.customName == null && stay.categoryRaw == null) continue
            db().upsertStay(stay.copy(customName = null, categoryRaw = null))
            changed++
        }
        invalidateRules()
        refresh()
        return changed
    }

    /** 合并地点：把源规则与范围内的停留并入目标地点（名称 + 类型） */
    fun mergePlace(target: PlaceRule, sourceLat: Double, sourceLon: Double, sourceRadius: Double): Int {
        val center = LatLng(sourceLat, sourceLon)
        var changed = 0
        for (stay in db().allStays()) {
            if (Geo.distance(center, LatLng(stay.lat, stay.lon)) > sourceRadius) continue
            db().upsertStay(
                stay.copy(
                    customName = target.name,
                    placeName = target.name,
                    categoryRaw = target.categoryRaw ?: stay.categoryRaw,
                    tagStateRaw = TagState.TAGGED
                )
            )
            changed++
        }
        invalidateRules()
        refresh()
        return changed
    }

    /** 重命名范围内所有停留 */
    fun renameStays(stayIds: List<String>, name: String, category: PlaceType?): Int {
        var changed = 0
        for (id in stayIds) {
            val stay = db().allStays().firstOrNull { it.id == id } ?: continue
            db().upsertStay(
                stay.copy(
                    customName = name,
                    placeName = name,
                    categoryRaw = category?.raw ?: stay.categoryRaw,
                    tagStateRaw = TagState.TAGGED
                )
            )
            changed++
        }
        refresh()
        return changed
    }
}
