package com.waytrace.android.location

import android.content.Context
import com.waytrace.android.core.TrackPoint
import org.json.JSONArray
import org.json.JSONObject

/**
 * 未成段轨迹点的落盘兜底，对应 iOS 的 `PendingTrackStore`。
 * 进程被 ROM 强杀时 onDestroy 不保证执行，必须边记录边落盘。
 */
object PendingTrackStore {
    private const val NAME = "waytrace_pending_track"
    private const val KEY_POINTS = "points"

    fun save(context: Context, points: List<TrackPoint>) {
        val array = JSONArray()
        for (point in points) {
            array.put(
                JSONObject()
                    .put("lat", point.lat)
                    .put("lon", point.lon)
                    .put("alt", point.altitude)
                    .put("speed", point.speed)
                    .put("acc", point.accuracy)
                    .put("time", point.time)
            )
        }
        runCatching {
            context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_POINTS, array.toString())
                .apply()
        }
    }

    fun load(context: Context): List<TrackPoint> {
        val raw = runCatching {
            context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                .getString(KEY_POINTS, null)
        }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val obj = array.getJSONObject(i)
                TrackPoint(
                    lat = obj.getDouble("lat"),
                    lon = obj.getDouble("lon"),
                    altitude = obj.optDouble("alt", 0.0),
                    speed = obj.optDouble("speed", 0.0),
                    accuracy = obj.optDouble("acc", 0.0),
                    time = obj.getLong("time")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clear(context: Context) {
        runCatching {
            context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_POINTS)
                .apply()
        }
    }
}
