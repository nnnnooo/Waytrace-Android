package com.waytrace.android.data

import android.content.Context
import com.waytrace.android.core.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 「此生必去」用户状态：想去 / 手动点亮 / 排除自动匹配。
 *
 * 备份结构 1:1 对齐 iOS `MustSeeUserStore.BackupSnapshot`：
 * `{"wishIDs": [...], "manualVisits": {"id": 2001起算秒}, "excludedAutoIDs": [...]}`。
 * 注意 manualVisits 在 iOS 里是 `timeIntervalSince1970`（Unix 秒），与 Date 的默认编码不同。
 */
object MustSeeStore {

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private var wishIDs: MutableSet<String> = mutableSetOf()
    private var manualVisits: MutableMap<String, Long> = mutableMapOf()
    private var excludedAutoIDs: MutableSet<String> = mutableSetOf()
    private var loaded = false

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        loaded = true
        load()
    }

    @Synchronized
    fun load() {
        wishIDs = mutableSetOf()
        manualVisits = mutableMapOf()
        excludedAutoIDs = mutableSetOf()

        val prefs = runCatching {
            Store.context().getSharedPreferences("waytrace_mustsee", Context.MODE_PRIVATE)
        }.getOrNull()
        val obj = BackupState.readJson(BackupState.KEY_MUST_SEE)
        if (obj != null) {
            wishIDs.addAll(BackupState.stringList(obj.optJSONArray("wishIDs")))
            excludedAutoIDs.addAll(BackupState.stringList(obj.optJSONArray("excludedAutoIDs")))
            val manual = obj.optJSONObject("manualVisits")
            if (manual != null) {
                val keys = manual.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val seconds = manual.optDouble(key, Double.NaN)
                    if (!seconds.isNaN()) manualVisits[key] = Math.round(seconds * 1000.0)
                }
            }
        } else if (prefs != null) {
            // 首次从旧版本升级：备份键还不存在时，退回本地缓存
            wishIDs.addAll(prefs.getStringSet("wish", emptySet()) ?: emptySet())
            excludedAutoIDs.addAll(prefs.getStringSet("excluded", emptySet()) ?: emptySet())
            for ((key, value) in prefs.all) {
                if (key.startsWith("manual.") && value is Long) manualVisits[key.removePrefix("manual.")] = value
            }
        }
        _revision.value += 1
    }

    fun isWished(id: String): Boolean = id in wishIDs
    fun isManualVisited(id: String): Boolean = id in manualVisits
    fun manualDate(id: String): Long? = manualVisits[id]
    fun wishedIDs(): Set<String> = wishIDs.toSet()
    fun manualMap(): Map<String, Long> = manualVisits.toMap()
    fun excludedIDs(): Set<String> = excludedAutoIDs.toSet()

    fun toggleWish(id: String) {
        if (!wishIDs.add(id)) wishIDs.remove(id)
        persist()
    }

    fun toggleManualVisit(id: String, date: Long = System.currentTimeMillis()) {
        if (manualVisits.remove(id) == null) {
            manualVisits[id] = date
            excludedAutoIDs.remove(id)
        }
        persist()
    }

    fun clearManualVisit(id: String) {
        manualVisits.remove(id)
        persist()
    }

    /** 隐藏 / 恢复某个地点由 stays 自动产生的到访 */
    fun setExcluded(id: String, excluded: Boolean) {
        if (excluded) excludedAutoIDs.add(id) else excludedAutoIDs.remove(id)
        persist()
    }

    /** 已到访：manual 与自动匹配取更早的时间 */
    fun visitedMap(places: List<MustSeePlace>, stays: List<Stay>): Map<String, Long> {
        val result = LinkedHashMap<String, Long>()
        val excluded = excludedAutoIDs
        for (place in places) {
            var earliest: Long? = manualVisits[place.id]
            if (place.id !in excluded) {
                val auto = if (place.countryCode != null) {
                    stays.filter { it.countryCode?.equals(place.countryCode, ignoreCase = true) == true }
                        .minOfOrNull { it.arrival }
                } else {
                    stays.asSequence()
                        .filter {
                            MustSeeCatalog.distanceMeters(it.lat, it.lon, place.lat, place.lon) <= place.radiusKm * 1000.0
                        }
                        .minOfOrNull { it.arrival }
                }
                if (auto != null) earliest = earliest?.let { minOf(it, auto) } ?: auto
            }
            if (earliest != null) result[place.id] = earliest
        }
        return result
    }

    private fun persist() {
        val obj = JSONObject().apply {
            put("wishIDs", JSONArray(wishIDs.sorted()))
            put("excludedAutoIDs", JSONArray(excludedAutoIDs.sorted()))
            put(
                "manualVisits",
                JSONObject().also { manual ->
                    manualVisits.forEach { (key, millis) -> manual.put(key, millis / 1000.0) }
                }
            )
        }
        BackupState.writeJson(BackupState.KEY_MUST_SEE, obj)
        runCatching {
            Store.context().getSharedPreferences("waytrace_mustsee", Context.MODE_PRIVATE).edit().apply {
                putStringSet("wish", wishIDs.toSet())
                putStringSet("excluded", excludedAutoIDs.toSet())
                for ((key, millis) in manualVisits) putLong("manual.$key", millis)
                apply()
            }
        }
        _revision.value += 1
    }
}
