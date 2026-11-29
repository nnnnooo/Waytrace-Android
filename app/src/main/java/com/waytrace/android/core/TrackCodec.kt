package com.waytrace.android.core

import org.radarbase.io.lzfse.LZFSEInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 一个 GPS 采样点。字段与 iOS `TrackPoint` 一一对应（时间统一用毫秒）。
 */
data class TrackPoint(
    val lat: Double,
    val lon: Double,
    val altitude: Double,
    val speed: Double,
    val accuracy: Double,
    val time: Long
) {
    val coord: LatLng get() = LatLng(lat, lon)
    val epochSeconds: Double get() = time / 1000.0
}

/**
 * `points_data` 编解码，1:1 兼容 iOS `TrackCodec`。
 *
 * 格式：1 字节版本号(1) + Float64 基准时间 + N × (Float64 lat, Float64 lon,
 * Float32 alt, Float32 speed, Float32 acc, Float32 dt)，全部小端。
 *
 * 写入侧不带 LZFSE 压缩（iOS 解码失败时会自动退回原始 blob，因此互通无损）；
 * 读取侧同时支持 iOS 写入的 bvx2 / bvx1 / bvxn / bvx- 四种 LZFSE 块。
 */
object TrackCodec {

    private const val VERSION: Byte = 1
    private const val HEADER_SIZE = 9
    private const val RECORD_SIZE = 32

    fun encode(points: List<TrackPoint>): ByteArray {
        if (points.isEmpty()) return byteArrayOf(VERSION)
        val buffer = ByteBuffer.allocate(HEADER_SIZE + points.size * RECORD_SIZE)
            .order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(VERSION)
        val base = points[0].epochSeconds
        buffer.putDouble(base)
        for (p in points) {
            buffer.putDouble(p.lat)
            buffer.putDouble(p.lon)
            buffer.putFloat(p.altitude.toFloat())
            buffer.putFloat(p.speed.toFloat())
            buffer.putFloat(p.accuracy.toFloat())
            buffer.putFloat((p.epochSeconds - base).toFloat())
        }
        return buffer.array()
    }

    fun decode(blob: ByteArray): List<TrackPoint> {
        val raw = decompressIfNeeded(blob)
        if (raw.size < HEADER_SIZE || raw[0] != VERSION) return emptyList()
        val buffer = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        buffer.get()
        if (buffer.remaining() < 8) return emptyList()
        val base = buffer.getDouble()
        val count = (raw.size - HEADER_SIZE) / RECORD_SIZE
        if (count <= 0) return emptyList()
        val out = ArrayList<TrackPoint>(count)
        for (i in 0 until count) {
            if (buffer.remaining() < RECORD_SIZE) break
            val lat = buffer.getDouble()
            val lon = buffer.getDouble()
            val alt = buffer.getFloat()
            val speed = buffer.getFloat()
            val acc = buffer.getFloat()
            val dt = buffer.getFloat()
            val seconds = base + dt.toDouble()
            out.add(
                TrackPoint(
                    lat = lat,
                    lon = lon,
                    altitude = alt.toDouble(),
                    speed = speed.toDouble(),
                    accuracy = acc.toDouble(),
                    time = Math.round(seconds * 1000.0)
                )
            )
        }
        return out
    }

    private fun decompressIfNeeded(blob: ByteArray): ByteArray {
        if (blob.size < 4) return blob
        val magic = String(blob, 0, 4, Charsets.US_ASCII)
        if (magic != "bvx2" && magic != "bvx1" && magic != "bvxn" && magic != "bvx-") return blob
        return try {
            LZFSEInputStream(ByteArrayInputStream(blob)).use { input ->
                val out = ByteArrayOutputStream(blob.size * 4)
                input.copyTo(out)
                out.toByteArray()
            }
        } catch (t: Throwable) {
            // 解压失败时退回原始数据，至少不会让整段轨迹消失
            blob
        }
    }
}
