package com.waytrace.android.location

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader

/**
 * 离线国界兜底：当系统 Geocoder 不可用（无 GMS、无网络）时，至少能判出国家。
 * 数据来自 iOS 同一份 `CountryBorders.json`（ISO-2 -> 多边形数组，坐标顺序 lon,lat）。
 */
object CountryBorders {

    private class Entry(val code: String, val bbox: DoubleArray, val rings: List<DoubleArray>)

    private var loaded = false
    private var entries: List<Entry> = emptyList()

    private val names: Map<String, String> = mapOf(
        "CN" to "中国", "HK" to "中国香港", "MO" to "中国澳门", "TW" to "中国台湾",
        "JP" to "日本", "KR" to "韩国", "SG" to "新加坡", "MY" to "马来西亚", "TH" to "泰国",
        "VN" to "越南", "PH" to "菲律宾", "ID" to "印度尼西亚", "IN" to "印度", "AE" to "阿联酋",
        "US" to "美国", "CA" to "加拿大", "MX" to "墨西哥", "BR" to "巴西", "AR" to "阿根廷",
        "GB" to "英国", "FR" to "法国", "DE" to "德国", "IT" to "意大利", "ES" to "西班牙",
        "PT" to "葡萄牙", "NL" to "荷兰", "BE" to "比利时", "CH" to "瑞士", "AT" to "奥地利",
        "SE" to "瑞典", "NO" to "挪威", "DK" to "丹麦", "FI" to "芬兰", "IS" to "冰岛",
        "RU" to "俄罗斯", "TR" to "土耳其", "GR" to "希腊", "CZ" to "捷克", "PL" to "波兰",
        "HU" to "匈牙利", "IE" to "爱尔兰", "NZ" to "新西兰", "AU" to "澳大利亚",
        "ZA" to "南非", "EG" to "埃及", "MA" to "摩洛哥", "KE" to "肯尼亚", "ET" to "埃塞俄比亚"
    )

    fun displayName(code: String?): String? {
        if (code == null) return null
        return names[code.uppercase()]
    }

    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        entries = try {
            val text = context.assets.open("CountryBorders.json").bufferedReader().use(BufferedReader::readText)
            val root = JSONObject(text)
            val result = ArrayList<Entry>(root.length())
            val keys = root.keys()
            while (keys.hasNext()) {
                val code = keys.next()
                val shapes = root.optJSONArray(code) ?: continue
                val rings = ArrayList<DoubleArray>()
                var minLon = Double.MAX_VALUE
                var minLat = Double.MAX_VALUE
                var maxLon = -Double.MAX_VALUE
                var maxLat = -Double.MAX_VALUE
                for (i in 0 until shapes.length()) {
                    val ring = shapes.optJSONArray(i) ?: continue
                    val flat = DoubleArray(ring.length() * 2)
                    for (j in 0 until ring.length()) {
                        val pair = ring.optJSONArray(j) ?: continue
                        val lon = pair.optDouble(0, Double.NaN)
                        val lat = pair.optDouble(1, Double.NaN)
                        if (lon.isNaN() || lat.isNaN()) continue
                        flat[j * 2] = lon
                        flat[j * 2 + 1] = lat
                        if (lon < minLon) minLon = lon
                        if (lon > maxLon) maxLon = lon
                        if (lat < minLat) minLat = lat
                        if (lat > maxLat) maxLat = lat
                    }
                    if (flat.isNotEmpty()) rings.add(flat)
                }
                if (rings.isEmpty()) continue
                result.add(Entry(code, doubleArrayOf(minLon, minLat, maxLon, maxLat), rings))
            }
            result
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun countryCode(context: Context, lat: Double, lon: Double): String? {
        ensureLoaded(context)
        for (entry in entries) {
            val box = entry.bbox
            if (lon < box[0] || lon > box[2] || lat < box[1] || lat > box[3]) continue
            for (ring in entry.rings) {
                if (contains(ring, lon, lat)) return entry.code
            }
        }
        return null
    }

    /** 国界轮廓（用于详情页绘制光点地图）。坐标为 WGS-84。 */
    fun outline(context: Context, code: String): List<List<com.waytrace.android.core.LatLng>> {
        ensureLoaded(context)
        val entry = entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: return emptyList()
        return entry.rings.map { flat ->
            val points = ArrayList<com.waytrace.android.core.LatLng>(flat.size / 2)
            var i = 0
            while (i + 1 < flat.size) {
                points.add(com.waytrace.android.core.LatLng(flat[i + 1], flat[i]))
                i += 2
            }
            points
        }
    }

    private fun contains(ring: DoubleArray, lon: Double, lat: Double): Boolean {
        if (ring.size < 6) return false
        var inside = false
        var j = ring.size - 2
        var i = 0
        while (i < ring.size) {
            val xi = ring[i]
            val yi = ring[i + 1]
            val xj = ring[j]
            val yj = ring[j + 1]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) {
                inside = !inside
            }
            j = i
            i += 2
        }
        return inside
    }
}
