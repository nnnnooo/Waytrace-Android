package com.waytrace.android.data

import android.content.Context
import android.util.Base64
import com.waytrace.android.core.ChinaCoord
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.SecurePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/** 已点亮集合。区县键为 `名称|adcode`，省市为名称，直辖市单独一组（与 iOS 一致）。 */
data class ChinaVisited(
    val districts: Set<String> = emptySet(),
    val cities: Set<String> = emptySet(),
    val provinces: Set<String> = emptySet(),
    val municipalities: Set<String> = emptySet(),
    val removed: Set<String> = emptySet(),
    val syncing: Boolean = false,
    val message: String? = null,
    val error: String? = null
) {
    val provinceCount: Int get() = provinces.size
    val cityCount: Int get() = cities.size
    val districtCount: Int get() = districts.size

    /** 点亮统计条文案 */
    fun summary(): String = "${provinces.size + municipalities.size} 省 · ${cities.size} 市 · ${districts.size} 县"
}

/**
 * 省市县点亮状态：本地 JSON + SQLite 备份键 + GitHub 双向同步。
 *
 * 数据结构与 iOS `VisitedAreasPayload` / `MyTravelsChina/visited_areas.json` 1:1 兼容：
 * `{"_comment": "...", "district": ["长安区|130102"], "city": ["石家庄市"], "province": ["河北省"], "municipalities": ["北京市"]}`
 */
object ChinaRegionsStore {

    private const val FILE_NAME = "visited_areas.json"
    private const val BACKUP_KEY = "china_regions"
    private const val PREF_TOKEN = "waytrace.github.token"
    private const val PREF_REPO = "waytrace.github.repo"
    private const val PREF_BRANCH = "waytrace.github.branch"
    private const val API_BASE = "https://api.github.com/repos"
    private const val REMOTE_PATH = "visited_areas.json"
    private const val COMMENT = "足迹地图配置文件 - 漫迹 与 GitHub 双向同步"

    private val _state = MutableStateFlow(ChinaVisited())
    val state: StateFlow<ChinaVisited> = _state.asStateFlow()

    private var appContext: Context? = null

    @Volatile
    private var ghSha: String? = null

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        loadLocalOrSeed()
    }

    private fun context(): Context = appContext ?: throw IllegalStateException("ChinaRegionsStore 未初始化")

    private fun localFile(): File = File(context().filesDir, FILE_NAME)

    // ------------------------------------------------------------ 本地读写

    fun loadLocalOrSeed() {
        val file = localFile()
        val data = if (file.exists()) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null
        val payload = data?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: runCatching {
                context().assets.open("ChinaGeoJSON/$FILE_NAME").use {
                    JSONObject(it.readBytes().toString(Charsets.UTF_8))
                }
            }.getOrNull()
        if (payload != null) applyPayload(payload)
        loadRemoved()
    }

    private fun loadRemoved() {
        val raw = runCatching {
            context().getSharedPreferences("waytrace_china", Context.MODE_PRIVATE)
                .getStringSet("removed", emptySet()) ?: emptySet()
        }.getOrDefault(emptySet())
        _state.value = _state.value.copy(removed = raw.toSet())
    }

    private fun saveRemoved() {
        runCatching {
            context().getSharedPreferences("waytrace_china", Context.MODE_PRIVATE)
                .edit().putStringSet("removed", _state.value.removed).apply()
        }
    }

    fun buildPayload(): JSONObject {
        val s = _state.value
        return JSONObject().apply {
            put("_comment", COMMENT)
            put("district", JSONArray(s.districts.sorted()))
            put("city", JSONArray(s.cities.sorted()))
            put("province", JSONArray(s.provinces.sorted()))
            put("municipalities", JSONArray(s.municipalities.sorted()))
        }
    }

    fun applyPayload(payload: JSONObject) {
        val current = _state.value
        _state.value = current.copy(
            districts = readSet(payload, "district"),
            cities = readSet(payload, "city"),
            provinces = readSet(payload, "province"),
            municipalities = readSet(payload, "municipalities")
        )
    }

    private fun readSet(payload: JSONObject, key: String): Set<String> {
        val arr = payload.optJSONArray(key) ?: return emptySet()
        val out = HashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optString(i, "")
            if (v.isNotEmpty()) out.add(v)
        }
        return out
    }

    fun persistLocal() {
        saveRemoved()
        runCatching { localFile().writeText(buildPayload().toString(2), Charsets.UTF_8) }
    }

    // ------------------------------------------------------------ 手动点亮 / 取消

    /**
     * 手动切换一个行政区。取消时写入 `removed`，之后自动匹配不会再把它点亮。
     * @param kind p=省 c=市 d=区县 m=直辖市
     */
    fun toggle(kind: Char, key: String) {
        val s = _state.value
        val removed = s.removed.toMutableSet()
        var provinces = s.provinces
        var cities = s.cities
        var districts = s.districts
        var munis = s.municipalities
        val removeTag = "$kind:$key"
        val wasLit = when (kind) {
            'p' -> key in provinces
            'c' -> key in cities
            'd' -> key in districts
            'm' -> key in munis
            else -> false
        }
        if (wasLit) {
            when (kind) {
                'p' -> provinces = provinces - key
                'c' -> cities = cities - key
                'd' -> districts = districts - key
                'm' -> munis = munis - key
            }
            removed.add(removeTag)
        } else {
            when (kind) {
                'p' -> provinces = provinces + key
                'c' -> cities = cities + key
                'd' -> districts = districts + key
                'm' -> munis = munis + key
            }
            removed.remove(removeTag)
        }
        _state.value = s.copy(
            provinces = provinces,
            cities = cities,
            districts = districts,
            municipalities = munis,
            removed = removed
        )
        persistLocal()
        writeToBackupState()
    }

    fun resetAll() {
        _state.value = ChinaVisited()
        persistLocal()
        writeToBackupState()
    }

    // ------------------------------------------------------------ 自动点亮

    /** 2km 网格去重后的停留点（WGS-84 → GCJ-02） */
    private fun dedupedGcjPoints(stays: List<Stay>): List<LatLng> {
        val out = ArrayList<LatLng>()
        val seen = HashSet<String>()
        for (stay in stays) {
            val lat = stay.lat
            val lon = stay.lon
            if (lat < 3.0 || lat > 54.0 || lon < 73.0 || lon > 136.0) continue
            val key = "${(lat * 50).roundToInt()}_${(lon * 50).roundToInt()}"
            if (seen.add(key)) out.add(ChinaCoord.toMap(LatLng(lat, lon)))
        }
        return out
    }

    /**
     * 从足迹自动点亮。返回新增的 (省, 市, 县) 数量。
     * 已在 `removed` 里的行政区跳过，符合 iOS 的「手动取消后不再自动点亮」。
     */
    suspend fun autoMatch(stays: List<Stay>, includeDistricts: Boolean = true): Triple<Int, Int, Int> =
        withContext(Dispatchers.Default) {
            val points = dedupedGcjPoints(stays)
            if (points.isEmpty()) return@withContext Triple(0, 0, 0)

            val ctx = context()
            val provinces = ChinaGeoRepository.loadProvinces(ctx)
            val cities = ChinaGeoRepository.loadCities(ctx)
            val districts = if (includeDistricts) ChinaGeoRepository.loadDistricts(ctx) else emptyList()

            val snapshot = _state.value
            val foundProv = HashSet<String>()
            val foundMuni = HashSet<String>()
            val foundCity = HashSet<String>()
            val foundDistrict = HashSet<String>()

            for (pt in points) {
                val p = ChinaGeoRepository.findRegion(provinces, pt)
                if (p != null) {
                    if (ChinaGeoRepository.municipalityNames.contains(p.name)) {
                        if (!snapshot.removed.contains("m:${p.name}")) foundMuni.add(p.name)
                    } else {
                        if (!snapshot.removed.contains("p:${p.name}")) foundProv.add(p.name)
                    }
                }
                val c = ChinaGeoRepository.findRegion(cities, pt)
                if (c != null) {
                    if (ChinaGeoRepository.municipalityNames.contains(c.name)) {
                        if (!snapshot.removed.contains("m:${c.name}")) foundMuni.add(c.name)
                    } else {
                        if (!snapshot.removed.contains("c:${c.name}")) foundCity.add(c.name)
                    }
                }
                if (includeDistricts) {
                    val d = ChinaGeoRepository.findRegion(districts, pt)
                    if (d != null && !snapshot.removed.contains("d:${d.visitedKey}")) {
                        foundDistrict.add(d.visitedKey)
                    }
                }
            }

            // 匹配耗时较长，期间用户可能手动点亮/取消；必须基于最新状态合并，不能用旧快照整体覆盖
            val current = _state.value
            fun visible(prefix: String, key: String) = "$prefix:$key" !in current.removed
            val finalProv = foundProv.filterTo(HashSet()) { visible("p", it) }
            val finalMuni = foundMuni.filterTo(HashSet()) { visible("m", it) }
            val finalCity = foundCity.filterTo(HashSet()) { visible("c", it) }
            val finalDistrict = foundDistrict.filterTo(HashSet()) { visible("d", it) }

            val addedP = (finalProv - current.provinces).size + (finalMuni - current.municipalities).size
            val addedC = (finalCity - current.cities).size
            val addedD = (finalDistrict - current.districts).size
            if (addedP > 0 || addedC > 0 || addedD > 0) {
                _state.value = current.copy(
                    provinces = current.provinces + finalProv,
                    municipalities = current.municipalities + finalMuni,
                    cities = current.cities + finalCity,
                    districts = current.districts + finalDistrict
                )
                persistLocal()
                writeToBackupState()
            }
            Triple(addedP, addedC, addedD)
        }

    // ------------------------------------------------------------ SQLite 备份键互通

    /** 写进 `app_backup_state.china_regions`，格式与 iOS `ChinaRegionsBackupPayload` 一致 */
    fun writeToBackupState() {
        runCatching {
            val payload = JSONObject().apply {
                put("areas", buildPayload())
                put("removed", JSONArray(_state.value.removed.sorted()))
            }
            Store.db().putBackupState(BACKUP_KEY, payload.toString().toByteArray(Charsets.UTF_8))
        }
    }

    /** 从备份库恢复；merge=true 时做并集 */
    fun restoreFromBackupState(merge: Boolean) {
        val blob = runCatching { Store.db().getBackupState(BACKUP_KEY) }.getOrNull() ?: return
        val root = runCatching { JSONObject(blob.toString(Charsets.UTF_8)) }.getOrNull() ?: return
        val areas = root.optJSONObject("areas") ?: return
        val incoming = ChinaVisited(
            districts = readSet(areas, "district"),
            cities = readSet(areas, "city"),
            provinces = readSet(areas, "province"),
            municipalities = readSet(areas, "municipalities"),
            removed = readSet(root, "removed")
        )
        val cur = _state.value
        _state.value = if (merge) {
            cur.copy(
                districts = cur.districts + incoming.districts,
                cities = cur.cities + incoming.cities,
                provinces = cur.provinces + incoming.provinces,
                municipalities = cur.municipalities + incoming.municipalities,
                removed = cur.removed + incoming.removed
            )
        } else {
            cur.copy(
                districts = incoming.districts,
                cities = incoming.cities,
                provinces = incoming.provinces,
                municipalities = incoming.municipalities,
                removed = incoming.removed
            )
        }
        persistLocal()
    }

    // ------------------------------------------------------------ GitHub 同步

    var repo: String
        get() = SecurePrefs.getString(context(), PREF_REPO)
        set(value) {
            SecurePrefs.putString(context(), PREF_REPO, value.trim())
            _state.value = _state.value.copy(error = null, message = null)
        }

    var branch: String
        get() = SecurePrefs.getString(context(), PREF_BRANCH, "main").ifBlank { "main" }
        set(value) = SecurePrefs.putString(context(), PREF_BRANCH, value.trim().ifBlank { "main" })

    var token: String
        get() = SecurePrefs.getString(context(), PREF_TOKEN)
        set(value) = SecurePrefs.putString(context(), PREF_TOKEN, value.trim())

    fun credentialsReady(): Boolean = repo.isNotBlank() && token.isNotBlank()

    suspend fun pullFromGitHub(): Boolean = withContext(Dispatchers.IO) {
        if (!credentialsReady()) {
            _state.value = _state.value.copy(error = "请先填写仓库（用户名/仓库名）与 Personal Access Token")
            return@withContext false
        }
        _state.value = _state.value.copy(syncing = true, error = null, message = null)
        try {
            val url = URL("$API_BASE/${repo.trim()}/contents/$REMOTE_PATH?ref=${branch.trim()}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "token ${token.trim()}")
                setRequestProperty("Accept", "application/vnd.github.v3+json")
                connectTimeout = 20000
                readTimeout = 20000
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val msg = when (code) {
                    404 -> "仓库中未找到 visited_areas.json（请检查仓库名或分支）"
                    401 -> "Token 无效或已过期"
                    else -> "拉取失败（HTTP $code）"
                }
                conn.disconnect()
                _state.value = _state.value.copy(syncing = false, error = msg)
                return@withContext false
            }
            val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            conn.disconnect()
            val obj = JSONObject(body)
            val sha = obj.optString("sha", "").ifBlank { null }
            val content = obj.optString("content", "").replace("\n", "").replace("\r", "")
            val decoded = Base64.decode(content, Base64.DEFAULT).toString(Charsets.UTF_8)
            val payload = JSONObject(decoded)
            applyPayload(payload)
            ghSha = sha
            persistLocal()
            writeToBackupState()
            val s = _state.value
            _state.value = s.copy(
                syncing = false,
                error = null,
                message = "已从 GitHub 拉取：${s.provinces.size + s.municipalities.size} 省 · ${s.cities.size} 市 · ${s.districts.size} 区县"
            )
            true
        } catch (t: Throwable) {
            _state.value = _state.value.copy(syncing = false, error = "拉取失败：${t.message ?: "网络异常"}")
            false
        }
    }

    suspend fun pushToGitHub(): Boolean = withContext(Dispatchers.IO) {
        if (!credentialsReady()) {
            _state.value = _state.value.copy(error = "请先填写仓库（用户名/仓库名）与 Personal Access Token")
            return@withContext false
        }
        _state.value = _state.value.copy(syncing = true, error = null, message = null)
        try {
            // 先拿最新 SHA，避免 409（其他人刚改过）
            var latestSha = ghSha
            runCatching {
                val getUrl = URL("$API_BASE/${repo.trim()}/contents/$REMOTE_PATH?ref=${branch.trim()}")
                val getConn = (getUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "token ${token.trim()}")
                    setRequestProperty("Accept", "application/vnd.github.v3+json")
                    connectTimeout = 20000
                    readTimeout = 20000
                }
                if (getConn.responseCode in 200..299) {
                    val text = getConn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    val sha = JSONObject(text).optString("sha", "")
                    if (sha.isNotEmpty()) latestSha = sha
                }
                getConn.disconnect()
            }

            val content = Base64.encodeToString(
                buildPayload().toString(2).toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            val body = JSONObject().apply {
                put("message", "🗺️ 在线更新访问地区配置")
                put("content", content)
                put("branch", branch.trim())
                latestSha?.let { put("sha", it) }
            }

            val putUrl = URL("$API_BASE/${repo.trim()}/contents/$REMOTE_PATH")
            val conn = (putUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                setRequestProperty("Authorization", "token ${token.trim()}")
                setRequestProperty("Accept", "application/vnd.github.v3+json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connectTimeout = 20000
                readTimeout = 20000
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code in 200..299) {
                val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                runCatching { ghSha = JSONObject(text).optJSONObject("content")?.optString("sha") }
                conn.disconnect()
                _state.value = _state.value.copy(syncing = false, error = null, message = "已推送到 GitHub")
                true
            } else {
                val err = conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                conn.disconnect()
                _state.value = _state.value.copy(
                    syncing = false,
                    error = "推送失败（HTTP $code）${err.take(120)}"
                )
                false
            }
        } catch (t: Throwable) {
            _state.value = _state.value.copy(syncing = false, error = "推送失败：${t.message ?: "网络异常"}")
            false
        }
    }

    /** 供 UI 展示的统计（不触发重算） */
    fun current(): ChinaVisited = _state.value

    /** 两点距离（米），供自动匹配的调试与网格说明使用 */
    fun distanceMeters(a: LatLng, b: LatLng): Double = Geo.distance(a, b)
}
