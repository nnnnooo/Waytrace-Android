package com.waytrace.android.data

import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.PlaceType

/**
 * 地点列表里的一行。
 *
 * 优先来自 `place_rules`（有明确名称 / 半径 / 活跃状态），
 * 其余历史停留按「75 米同点」或「同名 200 米」聚合成一个地点。
 */
data class PlaceEntry(
    val id: String,
    val ruleId: String?,
    val name: String,
    val category: PlaceType,
    val lat: Double,
    val lon: Double,
    val visitCount: Int,
    val lastVisit: Long,
    val hasExplicitCategory: Boolean,
    val isActiveRule: Boolean,
    val radius: Double,
    val stayIds: List<String>,
    /** 供搜索用的合并文本：名称 + 城市 + 街道 */
    val searchText: String = ""
) {
    val isRule: Boolean get() = ruleId != null
}

object PlaceIndex {

    /** 同点判定半径（米） */
    private const val SAME_SPOT_METERS = 75.0

    /** 同名地点合并半径（米） */
    private const val SAME_NAME_METERS = 200.0

    /**
     * 构建地点列表。
     * @param rules 全部地点规则（含不活跃）
     * @param stays 历史停留（按任意顺序传入，内部会自己排序）
     */
    fun build(rules: List<PlaceRule>, stays: List<Stay>): List<PlaceEntry> {
        val entries = ArrayList<PlaceEntry>(rules.size + stays.size / 4 + 8)
        val consumed = HashSet<String>(stays.size)

        // 1. 规则优先：把落在半径内的停留归到规则名下
        for (rule in rules) {
            val center = LatLng(rule.lat, rule.lon)
            var count = 0
            var last = 0L
            val ids = ArrayList<String>()
            for (stay in stays) {
                if (stay.id in consumed) continue
                if (Geo.distance(center, LatLng(stay.lat, stay.lon)) <= rule.radius) {
                    count++
                    ids.add(stay.id)
                    if (stay.arrival > last) last = stay.arrival
                }
            }
            ids.forEach { consumed.add(it) }
            entries.add(
                PlaceEntry(
                    id = "rule:${rule.id}",
                    ruleId = rule.id,
                    name = rule.name,
                    category = PlaceType.of(rule.categoryRaw),
                    lat = rule.lat,
                    lon = rule.lon,
                    visitCount = if (count > 0) count else 1,
                    lastVisit = if (last > 0) last else 0L,
                    hasExplicitCategory = !rule.categoryRaw.isNullOrBlank(),
                    isActiveRule = rule.isActive,
                    radius = rule.radius,
                    stayIds = ids,
                    searchText = rule.name.lowercase()
                )
            )
        }

        // 2. 其余停留做聚类：同点 75m 或同名 200m
        val clusters = ArrayList<MutableCluster>()
        val rest = stays.filterNot { it.id in consumed }.sortedByDescending { it.arrival }
        for (stay in rest) {
            val name = stay.displayName
            val point = LatLng(stay.lat, stay.lon)
            var hit: MutableCluster? = null
            for (cluster in clusters) {
                val d = Geo.distance(point, cluster.center)
                val sameSpot = d <= SAME_SPOT_METERS
                val sameName = cluster.name == name && d <= SAME_NAME_METERS
                if (sameSpot || sameName) {
                    hit = cluster
                    break
                }
            }
            if (hit == null) {
                clusters.add(
                    MutableCluster(
                        name = name,
                        center = point,
                        latSum = stay.lat,
                        lonSum = stay.lon,
                        count = 1,
                        lastVisit = stay.arrival,
                        stay = stay,
                        stayIds = mutableListOf(stay.id)
                    )
                )
            } else {
                hit.latSum += stay.lat
                hit.lonSum += stay.lon
                hit.count += 1
                hit.stayIds.add(stay.id)
                hit.center = LatLng(hit.latSum / hit.count, hit.lonSum / hit.count)
                if (stay.arrival > hit.lastVisit) {
                    hit.lastVisit = stay.arrival
                    hit.stay = stay
                }
                // 同点聚合时保留更「正式」的名字（自定义名 > 商户名）
                if (hit.stay.customName.isNullOrBlank() && !stay.customName.isNullOrBlank()) {
                    hit.name = name
                }
            }
        }

        for (cluster in clusters) {
            entries.add(
                PlaceEntry(
                    id = "cluster:${cluster.stay.id}",
                    ruleId = null,
                    name = cluster.name,
                    category = cluster.stay.category,
                    lat = cluster.latSum / cluster.count,
                    lon = cluster.lonSum / cluster.count,
                    visitCount = cluster.count,
                    lastVisit = cluster.lastVisit,
                    hasExplicitCategory = !cluster.stay.categoryRaw.isNullOrBlank(),
                    isActiveRule = false,
                    radius = SAME_SPOT_METERS,
                    stayIds = cluster.stayIds.toList(),
                    searchText = buildString {
                        append(cluster.name)
                        cluster.stay.city?.let { append(' ').append(it) }
                        cluster.stay.street?.let { append(' ').append(it) }
                    }.lowercase()
                )
            )
        }

        return entries.sortedWith(
            compareByDescending<PlaceEntry> { it.isRule }
                .thenByDescending { it.lastVisit }
        )
    }

    private class MutableCluster(
        var name: String,
        var center: LatLng,
        var latSum: Double,
        var lonSum: Double,
        var count: Int,
        var lastVisit: Long,
        var stay: Stay,
        val stayIds: MutableList<String>
    )
}
