package com.waytrace.android.export

import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.TimeX
import com.waytrace.android.core.TrackPoint
import com.waytrace.android.data.PrivacyZone
import com.waytrace.android.data.Stay
import com.waytrace.android.data.TrackChunk

/**
 * GPX 导出，规则与 iOS `GPXExporter` 保持一致：
 * - 跳过地铁段
 * - 跳过非飞行模式下「两点断档补线」（距离 ≥ 800m 或全点精度 ≥ 500）
 * - 飞行轨迹保留
 * - 每个有效 TrackChunk 输出为独立的 `<trkseg>`，共用一个 `<trk>`
 * - 坐标直接输出 WGS-84（数据库里就是原始坐标，不做 GCJ-02 纠偏）
 */
object GpxExporter {

    fun isExportable(chunk: TrackChunk): Boolean {
        val mode = chunk.mode
        if (mode == MovementMode.SUBWAY) return false
        if (mode == MovementMode.FLYING) return true
        if (chunk.pointCount > 2) return true
        if (chunk.distance >= 800) return false
        val points = chunk.points
        if (points.isNotEmpty() && points.all { it.accuracy >= 500 }) return false
        return true
    }

    fun exportable(chunks: List<TrackChunk>): List<TrackChunk> = chunks.filter { isExportable(it) }

    fun build(
        chunks: List<TrackChunk>,
        stays: List<Stay> = emptyList(),
        zones: List<PrivacyZone> = emptyList(),
        name: String? = null,
        description: String? = null,
        now: Long = System.currentTimeMillis()
    ): String {
        val builder = StringBuilder()
        builder.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        builder.append("<gpx version=\"1.1\" creator=\"Waytrace\" xmlns=\"http://www.topografix.com/GPX/1/1\">")
        if (!name.isNullOrBlank() || !description.isNullOrBlank()) {
            builder.append("\n  <metadata>")
            if (!name.isNullOrBlank()) builder.append("<name>").append(escape(name)).append("</name>")
            if (!description.isNullOrBlank()) builder.append("<desc>").append(escape(description)).append("</desc>")
            builder.append("<time>").append(TimeX.iso(now)).append("</time></metadata>")
        }

        for (stay in stays) {
            if (zones.any { it.contains(stay.lat, stay.lon) }) continue
            builder.append("\n  <wpt lat=\"")
                .append(stay.lat)
                .append("\" lon=\"")
                .append(stay.lon)
                .append("\"><time>")
                .append(TimeX.iso(stay.arrival))
                .append("</time><name>")
                .append(escape(stay.displayName))
                .append("</name></wpt>")
        }

        val segments = ArrayList<List<TrackPoint>>()
        for (chunk in exportable(chunks)) {
            segments.addAll(splitByPrivacy(chunk.points, zones))
        }
        if (segments.isNotEmpty()) {
            builder.append("\n  <trk>")
            if (!name.isNullOrBlank()) builder.append("<name>").append(escape(name)).append("</name>")
            if (!description.isNullOrBlank()) builder.append("<desc>").append(escape(description)).append("</desc>")
            for (segment in segments) {
                if (segment.size < 2) continue
                builder.append("\n    <trkseg>")
                for (point in segment) {
                    builder.append("\n      <trkpt lat=\"")
                        .append(point.lat)
                        .append("\" lon=\"")
                        .append(point.lon)
                        .append("\"><ele>")
                        .append(point.altitude)
                        .append("</ele><time>")
                        .append(TimeX.iso(point.time))
                        .append("</time></trkpt>")
                }
                builder.append("\n    </trkseg>")
            }
            builder.append("\n  </trk>")
        }

        builder.append("\n</gpx>\n")
        return builder.toString()
    }

    fun dayFileName(millis: Long, prefix: String = "Waytrace"): String {
        return "$prefix-${TimeX.fileStamp(millis)}.gpx"
    }

    private fun splitByPrivacy(points: List<TrackPoint>, zones: List<PrivacyZone>): List<List<TrackPoint>> {
        if (zones.isEmpty()) return listOf(points)
        val segments = ArrayList<List<TrackPoint>>()
        var current = ArrayList<TrackPoint>()
        for (point in points) {
            val inside = zones.any { it.contains(point.lat, point.lon) }
            if (inside) {
                if (current.size >= 2) segments.add(current)
                current = ArrayList()
            } else {
                current.add(point)
            }
        }
        if (current.size >= 2) segments.add(current)
        return segments
    }

    private fun escape(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
