package com.waytrace.android.data

import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.PlaceType
import com.waytrace.android.core.StayMood
import com.waytrace.android.core.TagState
import com.waytrace.android.core.TrackCodec
import com.waytrace.android.core.TrackPoint
import java.util.UUID

/** 轨迹切片。字段与 iOS `track_chunks` 表一一对应，时间单位毫秒（库内为秒）。 */
class TrackChunk(
    val id: String,
    val startDate: Long,
    val endDate: Long,
    val distance: Double,
    val pointCount: Int,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val modeRaw: String,
    val tripId: String?,
    val pointsData: ByteArray
) {
    val mode: MovementMode get() = MovementMode.of(modeRaw)
    val points: List<TrackPoint> get() = TrackCodec.decode(pointsData)
    val duration: Long get() = (endDate - startDate).coerceAtLeast(0L)

    /**
     * 用新的点列重建同一段轨迹：保留 id / 出行方式 / 旅程归属，
     * 重新算距离、包围盒与起止时间。轨迹点编辑器提交时用它落库。
     */
    fun withPoints(points: List<TrackPoint>): TrackChunk {
        var minLat = Double.MAX_VALUE
        var maxLat = -Double.MAX_VALUE
        var minLon = Double.MAX_VALUE
        var maxLon = -Double.MAX_VALUE
        var distance = 0.0
        for (i in points.indices) {
            val p = points[i]
            if (p.lat < minLat) minLat = p.lat
            if (p.lat > maxLat) maxLat = p.lat
            if (p.lon < minLon) minLon = p.lon
            if (p.lon > maxLon) maxLon = p.lon
            if (i > 0) distance += Geo.distance(points[i - 1].coord, p.coord)
        }
        if (points.isEmpty()) {
            minLat = 0.0; maxLat = 0.0; minLon = 0.0; maxLon = 0.0
        }
        return TrackChunk(
            id = id,
            startDate = points.firstOrNull()?.time ?: startDate,
            endDate = points.lastOrNull()?.time ?: endDate,
            distance = distance,
            pointCount = points.size,
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            modeRaw = modeRaw,
            tripId = tripId,
            pointsData = TrackCodec.encode(points)
        )
    }

    companion object {
        fun fromPoints(points: List<TrackPoint>, mode: MovementMode, tripId: String? = null): TrackChunk {
            var minLat = Double.MAX_VALUE
            var maxLat = -Double.MAX_VALUE
            var minLon = Double.MAX_VALUE
            var maxLon = -Double.MAX_VALUE
            for (p in points) {
                if (p.lat < minLat) minLat = p.lat
                if (p.lat > maxLat) maxLat = p.lat
                if (p.lon < minLon) minLon = p.lon
                if (p.lon > maxLon) maxLon = p.lon
            }
            if (points.isEmpty()) {
                minLat = 0.0; maxLat = 0.0; minLon = 0.0; maxLon = 0.0
            }
            var distance = 0.0
            for (i in 1 until points.size) {
                distance += Geo.distance(points[i - 1].coord, points[i].coord)
            }
            return TrackChunk(
                id = UUID.randomUUID().toString().uppercase(),
                startDate = points.firstOrNull()?.time ?: System.currentTimeMillis(),
                endDate = points.lastOrNull()?.time ?: System.currentTimeMillis(),
                distance = distance,
                pointCount = points.size,
                minLat = minLat,
                maxLat = maxLat,
                minLon = minLon,
                maxLon = maxLon,
                modeRaw = mode.raw,
                tripId = tripId,
                pointsData = TrackCodec.encode(points)
            )
        }
    }
}

/** 停留点。20 个字段与 iOS `stays` 表完全一致。 */
data class Stay(
    val id: String,
    val arrival: Long,
    val departure: Long?,
    val lat: Double,
    val lon: Double,
    val sampleCount: Int,
    val placeName: String? = null,
    val categoryRaw: String? = null,
    val street: String? = null,
    val city: String? = null,
    val region: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val isLandmark: Boolean = false,
    val tagStateRaw: Int = TagState.PENDING,
    val customName: String? = null,
    val note: String? = null,
    val sourceRaw: String? = null,
    val timeZoneId: String? = null,
    val moodRaw: String? = null
) {
    val displayName: String
        get() = customName?.takeIf { it.isNotBlank() }
            ?: placeName?.takeIf { it.isNotBlank() }
            ?: street?.takeIf { it.isNotBlank() }
            ?: city?.takeIf { it.isNotBlank() }
            ?: "未知地点"

    val category: PlaceType get() = PlaceType.of(categoryRaw)

    val mood: StayMood? get() = StayMood.of(moodRaw)

    val durationMillis: Long
        get() = ((departure ?: System.currentTimeMillis()) - arrival).coerceAtLeast(0L)
}

data class Trip(
    val id: String,
    val title: String,
    val startDate: Long,
    val endDate: Long?,
    val notes: String,
    val coverEmoji: String,
    val activityRaw: String?
)

data class PrivacyZone(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val radius: Double
) {
    fun contains(lat: Double, lon: Double): Boolean {
        val d = Geo.distance(
            LatLng(lat, lon),
            LatLng(this.lat, this.lon)
        )
        return d <= radius
    }
}

data class PlaceRule(
    val id: String,
    val name: String,
    val categoryRaw: String?,
    val lat: Double,
    val lon: Double,
    val isActive: Boolean,
    val radius: Double,
    val minDwellMinutes: Int
) {
    val minDwellMillis: Long get() = minDwellMinutes * 60_000L
}
