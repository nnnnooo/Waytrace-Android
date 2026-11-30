package com.waytrace.android.export

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.TrackPoint
import com.waytrace.android.data.Store
import com.waytrace.android.data.Stay
import com.waytrace.android.data.TrackChunk
import com.waytrace.android.location.TrackingEngine
import org.xmlpull.v1.XmlPullParser
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * GPX 导入：流式解析 `<trkpt>` / `<rtept>` / `<wpt>`，再从纯轨迹里聚簇出停留点。
 *
 * 逻辑移植自 iOS `GPXImporter`：
 * - 同一 `trkseg` 内 ≤100m 且停留 ≥5 分钟视为一次停留；
 * - 段与段之间暂停后在同一地点恢复（≤120m，间隔 5 分钟 ~ 24 小时）也视为停留；
 * - 相邻停留间隔 <15 分钟且 ≤100m 自动合并；
 * - 轨迹与已有记录时间重叠 >80% 视为重复，跳过。
 */
object GpxCodec {

    data class RawWaypoint(val lat: Double, val lon: Double, val name: String?, val time: Long)

    data class Parsed(
        val segments: List<List<TrackPoint>>,
        val waypoints: List<RawWaypoint>,
        val totalPoints: Int,
        val error: String? = null
    )

    data class Summary(
        val addedChunks: Int = 0,
        val addedStays: Int = 0,
        val skipped: Int = 0,
        val totalPoints: Int = 0,
        val message: String
    )

    // ------------------------------------------------------------ 解析

    fun parse(context: Context, uri: Uri, onProgress: ((Int) -> Unit)? = null): Parsed {
        val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: return Parsed(emptyList(), emptyList(), 0, "无法读取所选文件")
        return input.use { stream ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            runCatching { parser.setInput(stream, null) }.getOrElse {
                return Parsed(emptyList(), emptyList(), 0, "GPX 文件编码无法识别")
            }

            val segments = ArrayList<List<TrackPoint>>()
            val waypoints = ArrayList<RawWaypoint>()
            var current = ArrayList<TrackPoint>()
            var total = 0
            var event = parser.eventType
            var inSegment = false
            var inWaypoint = false
            // rtept 不在 trkseg 内，需要独立的「在某个点内部」标志来接 <time>
            var inPoint = false
            var lat = 0.0
            var lon = 0.0
            var ele = 0.0
            var time: Long? = null
            var name: String? = null
            var text = StringBuilder()
            var error: String? = null

            try {
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            text = StringBuilder()
                            when (parser.name?.lowercase()) {
                                "trkseg" -> {
                                    current = ArrayList()
                                    inSegment = true
                                }
                                "trkpt", "rtept" -> {
                                    inPoint = true
                                    lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                                    lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                                    ele = 0.0
                                    time = null
                                }
                                "wpt" -> {
                                    inWaypoint = true
                                    lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                                    lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                                    ele = 0.0
                                    time = null
                                    name = null
                                }
                            }
                        }
                        XmlPullParser.TEXT -> text.append(parser.text ?: "")
                        XmlPullParser.END_TAG -> {
                            when (parser.name?.lowercase()) {
                                "trkseg" -> {
                                    if (current.size >= 2) segments.add(current)
                                    current = ArrayList()
                                    inSegment = false
                                }
                                "trkpt", "rtept" -> {
                                    inPoint = false
                                    val stamp = time  // 不能用 text 兜底：它可能已被 <name> 等子元素覆盖
                                    val valid = (lat != 0.0 || lon != 0.0) &&
                                        lat in -90.0..90.0 && lon in -180.0..180.0
                                    if (valid) {
                                        val point = TrackPoint(
                                            lat = lat,
                                            lon = lon,
                                            altitude = ele,
                                            speed = 0.0,
                                            accuracy = 0.0,
                                            time = stamp ?: 0L
                                        )
                                        // 与 iOS 一致：时间倒退 / 断档 >20min / 跳点 >10km / >600 点都拆段，
                                        // 否则断档两点会被连成一条虚假直线
                                        if (current.isNotEmpty()) {
                                            val last = current.last()
                                            val jump = Geo.distance(
                                                LatLng(last.lat, last.lon), LatLng(point.lat, point.lon)
                                            )
                                            val badTime = stamp != null && last.time > 0 &&
                                                (stamp < last.time || stamp - last.time > 20 * 60_000L)
                                            if (badTime || jump > 10_000 || current.size >= 600) {
                                                if (current.size >= 2) segments.add(current)
                                                current = ArrayList()
                                            }
                                        }
                                        current.add(point)
                                        total++
                                        if (total % 500 == 0) onProgress?.invoke(total)
                                    }
                                }
                                "wpt" -> {
                                    if ((lat != 0.0 || lon != 0.0) &&
                                        lat in -90.0..90.0 && lon in -180.0..180.0
                                    ) {
                                        waypoints.add(
                                            RawWaypoint(
                                                lat = lat,
                                                lon = lon,
                                                name = name?.trim()?.takeIf { it.isNotEmpty() },
                                                time = time ?: System.currentTimeMillis()
                                            )
                                        )
                                    }
                                    inWaypoint = false
                                }
                                "ele" -> ele = text.toString().trim().toDoubleOrNull() ?: 0.0
                                "time" -> {
                                    if (inWaypoint || inPoint) time = parseTime(text.toString().trim())
                                }
                                "name" -> {
                                    if (inWaypoint) name = text.toString()
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
                if (current.size >= 2) segments.add(current)
            } catch (t: Throwable) {
                error = t.message ?: "GPX XML 解析失败"
            }

            // 没有显式 <time> 的点用顺序补时间，保证停留聚集不会全部塌缩到 0
            val normalized = segments.map { segment -> fillTimes(segment) }
            if (normalized.isEmpty() && waypoints.isEmpty()) {
                Parsed(emptyList(), emptyList(), total, error ?: "未在文件中找到有效的轨迹点（<trkpt>/<rtept>）或路点（<wpt>）")
            } else {
                Parsed(normalized, waypoints, total, null)
            }
        }
    }

    private fun fillTimes(points: List<TrackPoint>): List<TrackPoint> {
        if (points.isEmpty()) return points
        if (points.all { it.time > 0 }) return withSpeeds(points)
        val base = points.firstOrNull { it.time > 0 }?.time ?: System.currentTimeMillis()
        return withSpeeds(points.mapIndexed { index, point ->
            if (point.time > 0) point else point.copy(time = base + index * 30_000L)
        })
    }

    private fun withSpeeds(points: List<TrackPoint>): List<TrackPoint> {
        if (points.isEmpty()) return points
        val out = ArrayList<TrackPoint>(points.size)
        out.add(points.first())
        for (i in 1 until points.size) {
            val previous = points[i - 1]
            val current = points[i]
            val dt = (current.time - previous.time) / 1000.0
            val speed = if (dt > 0) {
                Geo.distance(LatLng(previous.lat, previous.lon), LatLng(current.lat, current.lon)) / dt
            } else 0.0
            out.add(current.copy(speed = speed))
        }
        return out
    }

    private fun parseTime(raw: String): Long? {
        if (raw.isEmpty()) return null
        runCatching { return Instant.parse(raw).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(raw, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli() }
        runCatching {
            val normalized = raw.replace(' ', 'T')
            return Instant.parse(normalized).toEpochMilli()
        }
        // iOS 的 fastParseISO8601 支持不带时区的 ISO 时间，按 UTC 解释
        runCatching {
            val normalized = raw.replace(' ', 'T').removeSuffix("Z")
            return LocalDateTime.parse(normalized, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                .toInstant(ZoneOffset.UTC).toEpochMilli()
        }
        return null
    }

    // ------------------------------------------------------------ 落库

    fun import(context: Context, uri: Uri, tripId: String? = null): Summary {
        val parsed = parse(context, uri)
        if (parsed.totalPoints == 0 && parsed.waypoints.isEmpty()) {
            return Summary(message = parsed.error ?: "文件中没有可导入的数据")
        }

        val existingChunks = Store.allChunks()
        val knownRanges = existingChunks.map { it.startDate to it.endDate }.toMutableList()
        val knownStays = Store.allStays()
            .map { Triple(it.arrival, it.departure ?: (it.arrival + 300_000L), it) }
            .toMutableList()

        var addedChunks = 0
        var addedStays = 0
        var skipped = 0

        for (segment in parsed.segments) {
            if (segment.size < 2) continue
            val start = segment.first().time
            val end = segment.last().time
            val duration = (end - start).coerceAtLeast(1L)
            val duplicate = knownRanges.any { (s, e) ->
                val overlap = minOf(e, end) - maxOf(s, start)
                overlap.toDouble() / duration > 0.8
            }
            if (duplicate) {
                skipped++
                continue
            }
            val mode = TrackingEngine.modeForPoints(segment)
            Store.db().insertChunk(TrackChunk.fromPoints(segment, mode, tripId))
            knownRanges.add(start to end)
            addedChunks++
        }

        fun duplicateStay(arrival: Long, departure: Long, lat: Double, lon: Double): Boolean {
            return knownStays.any { (s, e, stay) ->
                s - 300_000L <= departure && e + 300_000L >= arrival &&
                    Geo.distance(LatLng(stay.lat, stay.lon), LatLng(lat, lon)) < 150
            }
        }

        for (waypoint in parsed.waypoints) {
            val arrival = waypoint.time
            val departure = arrival + 300_000L
            if (duplicateStay(arrival, departure, waypoint.lat, waypoint.lon)) {
                skipped++
                continue
            }
            var stay = Stay(
                id = java.util.UUID.randomUUID().toString().uppercase(),
                arrival = arrival,
                departure = departure,
                lat = waypoint.lat,
                lon = waypoint.lon,
                sampleCount = 1,
                customName = waypoint.name,
                sourceRaw = "gpx"
            )
            stay = Store.applyKnownName(stay)
            Store.db().upsertStay(stay)
            knownStays.add(Triple(arrival, departure, stay))
            addedStays++
        }

        for (stay in extractStays(parsed.segments)) {
            val arrival = stay.arrival
            val departure = stay.departure ?: arrival + 300_000L
            if (duplicateStay(arrival, departure, stay.lat, stay.lon)) continue
            val named = Store.applyKnownName(stay.copy(sourceRaw = "gpx"))
            Store.db().upsertStay(named)
            knownStays.add(Triple(arrival, departure, named))
            addedStays++
        }

        Store.refresh()
        val message = when {
            addedChunks == 0 && addedStays == 0 && skipped > 0 -> "这段轨迹已经在记录里了（跳过 $skipped 段重复）"
            addedChunks == 0 && addedStays == 0 -> parsed.error ?: "没有可导入的有效数据"
            else -> "导入完成：新增 $addedChunks 段轨迹、$addedStays 个地点" +
                if (skipped > 0) "，跳过 $skipped 段重复" else ""
        }
        return Summary(addedChunks, addedStays, skipped, parsed.totalPoints, message)
    }

    // ------------------------------------------------------------ 停留聚簇

    fun extractStays(segments: List<List<TrackPoint>>): List<Stay> {
        val clusterRadius = 100.0
        val gapStayRadius = 120.0
        val minDuration = 5 * 60_000L
        val maxGap = 24 * 3600_000L
        val mergeGap = 15 * 60_000L
        val mergeRadius = 100.0

        class Candidate(
            var arrival: Long,
            var departure: Long,
            var latSum: Double,
            var lonSum: Double,
            var count: Int
        ) {
            val lat: Double get() = latSum / count.coerceAtLeast(1)
            val lon: Double get() = lonSum / count.coerceAtLeast(1)
        }

        val sorted = segments.filter { it.isNotEmpty() }
            .sortedBy { it.first().time }
        if (sorted.isEmpty()) return emptyList()

        val raw = ArrayList<Candidate>()
        var active: Candidate? = null

        fun flush() {
            val candidate = active ?: return
            if (candidate.departure - candidate.arrival >= minDuration) raw.add(candidate)
            active = null
        }

        for (segment in sorted) {
            for (point in segment) {
                val current = active
                if (current == null) {
                    active = Candidate(point.time, point.time, point.lat, point.lon, 1)
                    continue
                }
                val dt = point.time - current.departure
                val dist = Geo.distance(LatLng(current.lat, current.lon), LatLng(point.lat, point.lon))
                if (dt in 0..maxGap && (dist <= clusterRadius || (dt >= minDuration && dist <= gapStayRadius))) {
                    current.departure = point.time
                    current.latSum += point.lat
                    current.lonSum += point.lon
                    current.count += 1
                } else {
                    flush()
                    active = Candidate(point.time, point.time, point.lat, point.lon, 1)
                }
            }
        }
        flush()

        val merged = ArrayList<Candidate>()
        for (candidate in raw) {
            val last = merged.lastOrNull()
            if (last != null &&
                candidate.arrival - last.departure <= mergeGap &&
                Geo.distance(LatLng(last.lat, last.lon), LatLng(candidate.lat, candidate.lon)) <= mergeRadius
            ) {
                last.departure = maxOf(last.departure, candidate.departure)
                last.latSum += candidate.latSum
                last.lonSum += candidate.lonSum
                last.count += candidate.count
            } else {
                merged.add(candidate)
            }
        }

        return merged.map { candidate ->
            Stay(
                id = java.util.UUID.randomUUID().toString().uppercase(),
                arrival = candidate.arrival,
                departure = candidate.departure,
                lat = candidate.lat,
                lon = candidate.lon,
                sampleCount = candidate.count,
                sourceRaw = "gpx"
            )
        }
    }

    fun fileName(trip: String?, now: Long = System.currentTimeMillis()): String {
        val stamp = com.waytrace.android.core.TimeX.fileStamp(now)
        val prefix = trip?.takeIf { it.isNotBlank() }?.replace(Regex("[\\\\/:*?\"<>|]"), "-") ?: "Waytrace"
        return "$prefix-$stamp.gpx"
    }
}
