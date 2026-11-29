package com.waytrace.android.data

import android.content.Context
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.GeoPoly
import com.waytrace.android.core.LatLng
import org.json.JSONArray
import org.json.JSONObject

/** 行政区层级 */
enum class ChinaLevel(val title: String) {
    PROVINCE("省"),
    CITY("市"),
    DISTRICT("县")
}

/**
 * 一个省 / 市 / 区县。
 *
 * 坐标一律为 **GCJ-02**（GeoJSON 原始数据即 GCJ-02，与高德底图天然对齐），
 * 只有在与 WGS-84 的停留点做命中判定前，才把停留点转成 GCJ-02。
 */
class ChinaRegion(
    val adcode: Int,
    val name: String,
    val level: ChinaLevel,
    val parentAdcode: Int?,
    val center: LatLng?,
    val rings: List<List<LatLng>>,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    /** visited_areas.json 里的键：区县 `名称|adcode`，省市只用名称 */
    val visitedKey: String
        get() = if (level == ChinaLevel.DISTRICT) "$name|$adcode" else name

    fun contains(point: LatLng): Boolean {
        if (point.lat < minLat || point.lat > maxLat || point.lon < minLon || point.lon > maxLon) return false
        for (ring in rings) {
            if (GeoPoly.pointInRing(point, ring)) return true
        }
        return false
    }
}

/**
 * 行政区 GeoJSON 仓库，与 iOS `ChinaGeoLoader` 对齐：
 * 省用 `100000_full`，市用 `100000_full_city`（剔除直辖市下辖区后追加 4 个直辖市级整体），
 * 县用各省 `*_full_district`（直辖市用 `*_full`）。
 */
object ChinaGeoRepository {

    val municipalityAdcodes = setOf(110000, 120000, 310000, 500000)
    val municipalityNames = setOf("北京市", "天津市", "上海市", "重庆市")

    private val provinceAdcodes = intArrayOf(
        110000, 120000, 130000, 140000, 150000,
        210000, 220000, 230000,
        310000, 320000, 330000, 340000, 350000, 360000, 370000,
        410000, 420000, 430000, 440000, 450000, 460000,
        500000, 510000, 520000, 530000, 540000,
        610000, 620000, 630000, 640000, 650000
    )

    private val lock = Any()
    private var provinceCache: List<ChinaRegion>? = null
    private var cityCache: List<ChinaRegion>? = null
    private var districtCache: List<ChinaRegion>? = null

    fun load(context: Context, level: ChinaLevel): List<ChinaRegion> = when (level) {
        ChinaLevel.PROVINCE -> loadProvinces(context)
        ChinaLevel.CITY -> loadCities(context)
        ChinaLevel.DISTRICT -> loadDistricts(context)
    }

    /** 进后台 / onTrimMemory 时释放，防止县级 2900 个多边形把进程撑爆 */
    fun releaseMemoryCaches() {
        synchronized(lock) {
            provinceCache = null
            cityCache = null
            districtCache = null
        }
    }

    fun loadProvinces(context: Context): List<ChinaRegion> {
        synchronized(lock) { provinceCache }?.let { return it }
        // 约 150m 精度：全国尺度肉眼无损，顶点数减少一个数量级
        val parsed = parseAsset(context, "100000_full", ChinaLevel.PROVINCE, 0.0018, 0.05)
        synchronized(lock) { provinceCache = parsed }
        return parsed
    }

    fun loadCities(context: Context): List<ChinaRegion> {
        synchronized(lock) { cityCache }?.let { return it }
        val raw = parseAsset(context, "100000_full_city", ChinaLevel.CITY, 0.0012, 0.02)
        val filtered = raw.filter { feat ->
            val provincePrefix = (feat.adcode / 10000) * 10000
            if (municipalityAdcodes.contains(provincePrefix) || municipalityAdcodes.contains(feat.adcode)) return@filter false
            val parent = feat.parentAdcode
            if (parent != null && municipalityAdcodes.contains(parent)) return@filter false
            true
        }.toMutableList()
        // 把 4 个直辖市整体作为市一级追加
        val wholeMunis = parseAsset(context, "100000_full", ChinaLevel.CITY, 0.0012, 0.02)
            .filter { municipalityAdcodes.contains(it.adcode) }
        filtered.addAll(wholeMunis)
        synchronized(lock) { cityCache = filtered }
        return filtered
    }

    fun loadDistricts(context: Context): List<ChinaRegion> {
        synchronized(lock) { districtCache }?.let { return it }
        val all = ArrayList<ChinaRegion>(3000)
        for (code in provinceAdcodes) {
            val fileName = if (municipalityAdcodes.contains(code)) "${code}_full" else "${code}_full_district"
            // 县级再粗一档（约 400m）：2900 个多边形同时上屏时，顶点数是帧率瓶颈
            all.addAll(parseAsset(context, fileName, ChinaLevel.DISTRICT, 0.004, 0.008))
        }
        synchronized(lock) { districtCache = all }
        return all
    }

    // ------------------------------------------------------------ 解析

    private fun parseAsset(
        context: Context,
        name: String,
        level: ChinaLevel,
        detailTolerance: Double,
        minKeepSpan: Double
    ): List<ChinaRegion> {
        val text = runCatching {
            context.assets.open("ChinaGeoJSON/$name.json").use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return emptyList()

        val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val features = root.optJSONArray("features") ?: return emptyList()
        val out = ArrayList<ChinaRegion>(features.length())

        for (i in 0 until features.length()) {
            val feat = features.optJSONObject(i) ?: continue
            val props = feat.optJSONObject("properties") ?: continue
            val rawName = props.optString("name", "").trim()
            if (rawName.isEmpty()) continue
            val adcode = props.optInt("adcode", -1)
            if (adcode <= 0 || adcode == 100000) continue

            val geom = feat.optJSONObject("geometry") ?: continue
            val geomType = geom.optString("type", "")

            val parentAdcode: Int? = props.optJSONObject("parent")?.optInt("adcode", 0)?.takeIf { it > 0 }

            var center: LatLng? = null
            (props.optJSONArray("center") ?: props.optJSONArray("centroid"))?.let { arr ->
                if (arr.length() >= 2) center = LatLng(arr.optDouble(1, 0.0), arr.optDouble(0, 0.0))
            }

            val rings = ArrayList<List<LatLng>>(2)
            when (geomType) {
                "Polygon" -> {
                    val coords = geom.optJSONArray("coordinates") ?: continue
                    if (coords.length() > 0) {
                        val detail = GeoPoly.simplify(ringOf(coords.optJSONArray(0)), detailTolerance)
                        if (detail.size >= 3) rings.add(detail)
                    }
                }
                "MultiPolygon" -> {
                    val polys = geom.optJSONArray("coordinates") ?: continue
                    val candidates = ArrayList<Pair<List<LatLng>, Double>>(polys.length())
                    for (p in 0 until polys.length()) {
                        val poly = polys.optJSONArray(p) ?: continue
                        if (poly.length() == 0) continue
                        val detail = GeoPoly.simplify(ringOf(poly.optJSONArray(0)), detailTolerance)
                        if (detail.size >= 3) candidates.add(detail to GeoPoly.ringSpan(detail))
                    }
                    val maxSpan = candidates.maxOfOrNull { it.second } ?: 0.0
                    for ((detail, span) in candidates) {
                        // 只保留主体与较大的岛屿，避免上千个碎岛拖慢绘制
                        if (span >= minKeepSpan || span == maxSpan) rings.add(detail)
                    }
                }
                else -> continue
            }
            if (rings.isEmpty()) continue

            var minLat = 90.0
            var maxLat = -90.0
            var minLon = 180.0
            var maxLon = -180.0
            for (ring in rings) {
                for (pt in ring) {
                    if (pt.lat < minLat) minLat = pt.lat
                    if (pt.lat > maxLat) maxLat = pt.lat
                    if (pt.lon < minLon) minLon = pt.lon
                    if (pt.lon > maxLon) maxLon = pt.lon
                }
            }

            out.add(
                ChinaRegion(
                    adcode = adcode,
                    name = rawName,
                    level = level,
                    parentAdcode = parentAdcode,
                    center = center ?: LatLng((minLat + maxLat) / 2, (minLon + maxLon) / 2),
                    rings = rings,
                    minLat = minLat,
                    maxLat = maxLat,
                    minLon = minLon,
                    maxLon = maxLon
                )
            )
        }
        return out
    }

    /** GeoJSON 的坐标数组是 [lon, lat] */
    private fun ringOf(arr: JSONArray?): List<LatLng> {
        if (arr == null) return emptyList()
        val raw = ArrayList<LatLng>(arr.length())
        for (i in 0 until arr.length()) {
            val pt = arr.optJSONArray(i) ?: continue
            if (pt.length() < 2) continue
            raw.add(LatLng(pt.optDouble(1, 0.0), pt.optDouble(0, 0.0)))
        }
        return GeoPoly.dedupe(raw)
    }

    // ------------------------------------------------------------ 命中判定

    /**
     * 找出包含该点的行政区。传入的必须是 **GCJ-02** 坐标。
     * 先用 bbox 过滤，再逐个做射线法，2900 个区县也能在几十毫秒内完成。
     */
    fun findRegion(regions: List<ChinaRegion>, gcjPoint: LatLng): ChinaRegion? {
        for (region in regions) {
            if (region.contains(gcjPoint)) return region
        }
        return null
    }

    /** WGS-84 → GCJ-02 后查找 */
    fun findRegionByWgs(regions: List<ChinaRegion>, wgs: LatLng): ChinaRegion? =
        findRegion(regions, ChinaCoord.toMap(wgs))
}
