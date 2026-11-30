package com.waytrace.android.location

import android.content.Context
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TrackActivity
import com.waytrace.android.core.TrackPoint
import com.waytrace.android.core.TrackingMode
import com.waytrace.android.data.Store
import com.waytrace.android.data.Stay
import com.waytrace.android.data.TrackChunk
import kotlin.math.max

/**
 * 记录核心。逻辑 1:1 复刻 iOS `LocationEngine` 的关键判定：
 *
 * - 跳点过滤：瞬时位移速度远超上报速度且超过 75m/s 时丢弃（最多连续 3 次）
 * - 采样抽稀：按模式的最小步长 + 定位精度动态下限过滤
 * - 切片存盘：400 点 / 20 分钟，且需要总长度 > 15 米
 * - 停留聚合：120 米半径（被地点规则覆盖时用规则半径）、4 分钟确认、3 分钟以下丢弃、
 *   15 分钟内同位置重入自动合并
 */
class TrackingEngine(private val context: Context) {

    private data class Anchor(
        val lat: Double,
        val lon: Double,
        val since: Long,
        var latSum: Double,
        var lonSum: Double,
        var count: Int
    )

    private val pending = ArrayList<TrackPoint>()
    private var lastAccepted: TrackPoint? = null
    private var rejectedJumps = 0
    private var anchor: Anchor? = null
    private var openStay: Stay? = null
    private var lastClosed: Stay? = null

    companion object {
        private const val MAX_ACCURACY = 65.0
        private const val COARSE_ACCURACY = 300.0
        private const val STAY_RADIUS = 120.0
        private const val STAY_MIN_DWELL = 4 * 60 * 1000L
        private const val STAY_MIN_DURATION = 3 * 60 * 1000L
        private const val STAY_MERGE_GAP = 15 * 60 * 1000L
        private const val BALANCED_SETTLE_AFTER = 4 * 60 * 1000L
        private const val PRECISE_SETTLE_AFTER = 8 * 60 * 1000L
        private const val CHUNK_MAX_POINTS = 400
        private const val CHUNK_MAX_DURATION = 20 * 60 * 1000L
        private const val GAP_BREAK = 10 * 60 * 1000L
        private const val MAX_GROUND_SPEED = 75.0
        private const val SILENCE_CLOSE = 60 * 60 * 1000L

        /** 与 iOS `MotionClassifier.mode(forSpeed:)` 一致的阈值 */
        fun modeForSpeed(speed: Double): MovementMode = when {
            speed >= 60 -> MovementMode.FLYING
            speed >= 7 -> MovementMode.AUTOMOTIVE
            speed >= 2.6 -> MovementMode.CYCLING
            else -> MovementMode.WALKING
        }

        fun modeForPoints(points: List<TrackPoint>): MovementMode {
            val moving = points.map { it.speed }.filter { it > 0.3 }.sorted()
            if (moving.isEmpty()) return MovementMode.WALKING
            return modeForSpeed(moving[moving.size / 2])
        }
    }

    // ------------------------------------------------------------ 入口

    /** 进程重启时恢复数据库里已有的未闭合停留，并清理异常多开的旧停留，防止出现多个「停留中」 */
    fun restoreOpenStay() {
        val opens = Store.db().openStays()
        if (opens.isEmpty()) return
        // openStays() 已按 arrival DESC 排序：保留最新的一条作为当前停留，其余历史未闭合停留全部安全闭合
        openStay = opens.first()
        for (i in 1 until opens.size) {
            val stale = opens[i]
            val nextArrival = opens[i - 1].arrival
            val closedAt = maxOf(stale.arrival + STAY_MIN_DURATION, minOf(nextArrival, stale.arrival + 30 * 60 * 1000L))
            Store.saveStay(stale.copy(departure = closedAt))
        }
    }

    fun currentOpenStay(): Stay? = openStay

    /** 判断当前是否已进入稳定静止状态，可供服务关闭连续 GPS 切入低功耗休眠 */
    fun isStationaryForSleep(now: Long = System.currentTimeMillis()): Boolean {
        val stay = openStay ?: return false
        if (Prefs.activeTripId != null) return false
        val threshold = when (Prefs.mode()) {
            TrackingMode.PRECISE -> PRECISE_SETTLE_AFTER
            TrackingMode.BALANCED -> BALANCED_SETTLE_AFTER
            TrackingMode.BATTERY -> 0L
        }
        return now - stay.arrival >= threshold
    }

    /** 进程被强杀后把未成段轨迹点接回来，避免“划走那段丢了” */
    fun restorePending() {
        if (pending.isNotEmpty()) return
        val restored = PendingTrackStore.load(context)
        if (restored.isEmpty()) return
        pending.addAll(restored)
        lastAccepted = restored.lastOrNull()
        TrackingHub.setPending(pending.size)
    }

    fun persistPending() {
        PendingTrackStore.save(context, pending)
    }

    fun onLocation(
        lat: Double,
        lon: Double,
        altitude: Double,
        speed: Float,
        accuracy: Float,
        timeMillis: Long
    ) {
        if (Prefs.isPaused()) {
            TrackingHub.setActivity(TrackActivity.PAUSED)
            TrackingHub.setPaused(Prefs.pausedUntil)
            return
        }
        TrackingHub.setPaused(0L)
        TrackingHub.onFix(accuracy, speed)

        val mode = Prefs.mode()
        val maxAccuracy = if (mode == TrackingMode.BATTERY) COARSE_ACCURACY else MAX_ACCURACY
        if (accuracy <= 0f || accuracy > maxAccuracy) return

        val point = TrackPoint(
            lat = lat,
            lon = lon,
            altitude = altitude,
            speed = max(speed, 0f).toDouble(),
            accuracy = accuracy.toDouble(),
            time = timeMillis
        )

        if (isJump(point)) return

        record(point)
        detectStay(point)

        TrackingHub.setActivity(if (openStay != null) TrackActivity.STATIONARY else TrackActivity.MOVING)
    }

    /** 服务每分钟调用一次：推进「只靠定时器才能确认的停留」 */
    fun onTick() {
        if (Prefs.isPaused()) {
            TrackingHub.setActivity(TrackActivity.PAUSED)
            return
        }
        if (openStay == null) {
            val current = anchor
            if (current != null && System.currentTimeMillis() - current.since >= STAY_MIN_DWELL) {
                beginStay(current)
            }
        }
        val stay = openStay ?: return
        val last = lastAccepted
        val reference = last?.time ?: stay.arrival
        if (System.currentTimeMillis() - reference > SILENCE_CLOSE) {
            closeStay(stay, reference + 60_000L)
        }
    }

    fun shutdown() {
        flushChunk(carryOver = false)
        persistPending()
        val stay = openStay
        if (stay != null) {
            val end = lastAccepted?.time ?: System.currentTimeMillis()
            closeStay(stay, end)
        }
        openStay = null
    }

    // ------------------------------------------------------------ 跳点 / 抽稀

    private fun isJump(point: TrackPoint): Boolean {
        val last = lastAccepted ?: return false
        val elapsed = (point.time - last.time) / 1000.0
        if (elapsed <= 0 || elapsed >= GAP_BREAK / 1000.0) {
            rejectedJumps = 0
            return false
        }
        val implied = Geo.distance(last.coord, point.coord) / elapsed
        val reported = max(point.speed, 0.0)
        if (reported <= 50 && implied > MAX_GROUND_SPEED && implied > reported * 3 + 10 && rejectedJumps < 3) {
            rejectedJumps += 1
            return true
        }
        rejectedJumps = 0
        return false
    }

    private fun minStepDistance(): Double = when (Prefs.mode()) {
        TrackingMode.PRECISE -> 5.0
        TrackingMode.BALANCED -> 15.0
        TrackingMode.BATTERY -> 80.0
    }

    private fun record(point: TrackPoint) {
        val last = lastAccepted
        if (last != null) {
            val gap = point.time - last.time
            if (gap > GAP_BREAK) flushChunk(carryOver = false)
            val step = Geo.distance(last.coord, point.coord)
            val minStep = max(minStepDistance(), point.accuracy * 0.45)
            if (step < minStep && gap <= GAP_BREAK) return
        }
        lastAccepted = point
        pending.add(point)
        TrackingHub.setPending(pending.size)
        // 每 10 点落盘一次；进程被直接杀掉时最多只丢 10 个点
        if (pending.size % 10 == 0) persistPending()

        val first = pending.firstOrNull()
        if (pending.size >= CHUNK_MAX_POINTS ||
            (first != null && point.time - first.time >= CHUNK_MAX_DURATION)
        ) {
            flushChunk(carryOver = true)
        }
    }

    private fun flushChunk(carryOver: Boolean) {
        val points = ArrayList(pending)
        pending.clear()
        if (carryOver && points.isNotEmpty()) pending.add(points[points.size - 1])
        if (!carryOver) lastAccepted = null
        TrackingHub.setPending(pending.size)
        persistPending()
        if (points.size < 2) return
        if (Geo.pathLength(points) <= 15.0) return
        // 手动高精度记录中：轨迹打上旅程 ID，并按用户选择的徒步/跑步/骑行覆盖自动分类
        val tripId = Prefs.activeTripId
        val tripActivity = com.waytrace.android.core.ActivityType.of(Prefs.activeTripMode)
        val mode = tripActivity?.movement ?: modeForPoints(points)
        Store.insertChunk(TrackChunk.fromPoints(points, mode, tripId))
    }

    // ------------------------------------------------------------ 停留

    private fun effectiveStayRadius(lat: Double, lon: Double): Double {
        return Store.ruleAt(lat, lon)?.radius ?: STAY_RADIUS
    }

    private fun effectiveMinDuration(lat: Double, lon: Double): Long {
        return Store.ruleAt(lat, lon)?.minDwellMillis ?: STAY_MIN_DURATION
    }

    private fun detectStay(point: TrackPoint) {
        val stay = openStay
        if (stay != null) {
            val radius = effectiveStayRadius(stay.lat, stay.lon)
            val distance = Geo.distance(LatLng(stay.lat, stay.lon), point.coord)
            if (distance <= radius + minOf(point.accuracy, 35.0)) {
                // 只收敛前 40 个高精度样本，且每 10 个落盘一次，避免停留期频繁写库
                if (point.accuracy <= 30 && stay.sampleCount < 40) {
                    val next = Store.refineStay(stay, point.lat, point.lon)
                    openStay = next
                    if (next.sampleCount % 10 == 0 || next.sampleCount == 40) {
                        Store.saveStay(next)
                    }
                }
            } else {
                closeStay(stay, point.time)
                setAnchor(point)
            }
            return
        }

        val current = anchor
        if (current == null || Geo.distance(LatLng(current.lat, current.lon), point.coord) > STAY_RADIUS) {
            setAnchor(point)
            return
        }
        current.latSum += point.lat
        current.lonSum += point.lon
        current.count += 1
        if (point.time - current.since >= STAY_MIN_DWELL) {
            beginStay(current)
        }
    }

    private fun setAnchor(point: TrackPoint) {
        anchor = Anchor(
            lat = point.lat,
            lon = point.lon,
            since = point.time,
            latSum = point.lat,
            lonSum = point.lon,
            count = 1
        )
    }

    private fun beginStay(current: Anchor) {
        val centerLat = current.latSum / current.count
        val centerLon = current.lonSum / current.count
        anchor = null
        flushChunk(carryOver = true)

        val previous = lastClosed
        if (previous != null && previous.departure != null &&
            current.since - previous.departure < STAY_MERGE_GAP &&
            Geo.distance(LatLng(previous.lat, previous.lon), LatLng(centerLat, centerLon)) < STAY_RADIUS
        ) {
            val reopened = previous.copy(departure = null)
            Store.saveStay(reopened)
            openStay = reopened
            return
        }

        var stay = Store.newStay(current.since, centerLat, centerLon, current.count)
        stay = Store.applyKnownName(stay)
        Store.saveStay(stay)
        openStay = stay
        ReverseGeocoder.enqueue(context, stay)
    }

    private fun closeStay(stay: Stay, at: Long) {
        openStay = null
        val minDuration = effectiveMinDuration(stay.lat, stay.lon)
        if (at - stay.arrival < minDuration) {
            Store.deleteStay(stay.id)
            return
        }
        val closed = stay.copy(departure = at)
        Store.saveStay(closed)
        lastClosed = closed
    }
}
