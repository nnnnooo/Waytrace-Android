package com.waytrace.android.data

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID
import kotlin.math.abs

/** 护照封面样式，raw 与 iOS `PassportTheme` 一致，并同步到 `user_prefs.passportTheme` */
enum class PassportTheme(
    val raw: String,
    val title: String,
    val leather: Long,
    val foil: Long,
    val paper: Long,
    val printed: Long
) {
    BURGUNDY("burgundy", "酒红", 0xFF5E1421, 0xFFE0BF70, 0xFFF6F1E4, 0xFF40384D),
    NAVY("navy", "藏青", 0xFF12214A, 0xFFD9E0EE, 0xFFEFF3F7, 0xFF243356),
    FOREST("forest", "墨绿", 0xFF173D2E, 0xFFE0BF70, 0xFFF2F3E9, 0xFF2A4235),
    OBSIDIAN("obsidian", "夜黑", 0xFF17171A, 0xFFE3CF9E, 0xFFF3F1EB, 0xFF2E2E33);

    companion object {
        fun of(raw: String?): PassportTheme = entries.firstOrNull { it.raw == raw } ?: BURGUNDY
    }
}

/** 出入境章记录，字段与 iOS `BorderStampRecord` 完全一致（date 为 2001 起算秒） */
data class BorderStampRecord(
    val id: String,
    val isEntry: Boolean,
    val countryCode: String,
    val date: Long,
    val port: String,
    val byAir: Boolean,
    val days: Int
) {
    companion object {
        fun fromJson(obj: JSONObject): BorderStampRecord = BorderStampRecord(
            id = obj.optString("id", UUID.randomUUID().toString().uppercase()),
            isEntry = obj.optBoolean("isEntry", true),
            countryCode = obj.optString("countryCode", "CN"),
            date = BackupState.optDate(obj, "date") ?: System.currentTimeMillis(),
            port = obj.optString("port", ""),
            byAir = obj.optBoolean("byAir", false),
            days = obj.optInt("days", 0)
        )
    }
}

/** `border_overrides` 载荷；editedAuto 保留原始 JSON，避免覆盖掉 iOS 端编辑过的字段 */
class BorderOverrides(
    val hiddenAutoIDs: MutableSet<String> = mutableSetOf(),
    val editedAuto: JSONObject = JSONObject(),
    val manualStamps: MutableList<BorderStampRecord> = mutableListOf()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("hiddenAutoIDs", JSONArray(hiddenAutoIDs.toList()))
        put("editedAuto", editedAuto)
        put("manualStamps", JSONArray().also { arr ->
            manualStamps.forEach { arr.put(it.toJson()) }
        })
    }

    companion object {
        fun fromJson(obj: JSONObject?): BorderOverrides {
            if (obj == null) return BorderOverrides()
            val hidden = BackupState.stringList(obj.optJSONArray("hiddenAutoIDs")).toMutableSet()
            val edited = obj.optJSONObject("editedAuto") ?: JSONObject()
            val manual = ArrayList<BorderStampRecord>()
            val arr = obj.optJSONArray("manualStamps")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { manual.add(BorderStampRecord.fromJson(it)) }
                }
            }
            return BorderOverrides(hidden, edited, manual)
        }
    }
}

fun BorderStampRecord.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("isEntry", isEntry)
    put("countryCode", countryCode)
    put("date", BackupState.encodeIosDate(date))
    put("port", port)
    put("byAir", byAir)
    put("days", days)
}

/** 签证 / 护照记录，字段与 iOS `VisaRecord` 对齐 */
data class VisaRecord(
    val id: String,
    val kind: String,
    val countryCode: String,
    val countryName: String,
    val visaType: String,
    val visaNumber: String,
    val holder: String,
    val issuingPost: String,
    val entries: String,
    val stayDays: Int?,
    val issuedDate: Long?,
    val expiryDate: Long,
    val addedDate: Long,
    val notes: String
) {
    val kindTitle: String
        get() = when (kind) {
            "passport" -> "护照"
            "eVisa" -> "电子签"
            else -> "签证"
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind)
        put("countryCode", countryCode)
        put("countryName", countryName)
        put("visaType", visaType)
        put("visaNumber", visaNumber)
        put("holder", holder)
        put("issuingPost", issuingPost)
        put("entries", entries)
        if (stayDays == null) put("stayDays", JSONObject.NULL) else put("stayDays", stayDays)
        if (issuedDate == null) put("issuedDate", JSONObject.NULL) else put("issuedDate", BackupState.encodeIosDate(issuedDate))
        put("expiryDate", BackupState.encodeIosDate(expiryDate))
        put("addedDate", BackupState.encodeIosDate(addedDate))
        put("notes", notes)
    }

    companion object {
        fun fromJson(obj: JSONObject): VisaRecord {
            val expiry = BackupState.optDate(obj, "expiryDate") ?: System.currentTimeMillis()
            val added = BackupState.optDate(obj, "addedDate") ?: System.currentTimeMillis()
            return VisaRecord(
                id = obj.optString("id", UUID.randomUUID().toString().uppercase()),
                kind = obj.optString("kind", "visa"),
                countryCode = obj.optString("countryCode", "US"),
                countryName = obj.optString("countryName", ""),
                visaType = obj.optString("visaType", ""),
                visaNumber = obj.optString("visaNumber", ""),
                holder = obj.optString("holder", ""),
                issuingPost = obj.optString("issuingPost", ""),
                entries = obj.optString("entries", "多次"),
                stayDays = if (obj.has("stayDays") && !obj.isNull("stayDays")) obj.optInt("stayDays") else obj.optInt("maxStayDays", 0).takeIf { it > 0 },
                issuedDate = BackupState.optDate(obj, "issuedDate") ?: BackupState.optDate(obj, "issueDate"),
                expiryDate = expiry,
                addedDate = added,
                notes = obj.optString("notes", "")
            )
        }

        fun create(): VisaRecord {
            val now = System.currentTimeMillis()
            val expiry = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.YEAR, 1)
            }.timeInMillis
            return VisaRecord(
                id = UUID.randomUUID().toString().uppercase(),
                kind = "visa",
                countryCode = "JP",
                countryName = "日本",
                visaType = "",
                visaNumber = "",
                holder = Prefs.profileName,
                issuingPost = "",
                entries = "多次",
                stayDays = null,
                issuedDate = now,
                expiryDate = expiry,
                addedDate = now,
                notes = ""
            )
        }
    }
}

enum class PassportStampKind { ENTRY, EXIT, PROVINCE, CITY }

/** 渲染用印章 */
data class PassportStamp(
    val id: String,
    val kind: PassportStampKind,
    val title: String,
    val subtitle: String,
    val date: Long,
    val countryCode: String? = null,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val byAir: Boolean = false,
    val days: Int = 0,
    val short: String = "",
    val count: Int = 1
)

data class ProvinceSeal(
    val name: String,
    val short: String,
    val firstVisit: Long,
    val visits: Int
)

data class PassportSet(
    val id: String,
    val name: String,
    val members: List<String>,
    val visited: List<String>
) {
    val progress: Float get() = if (members.isEmpty()) 0f else visited.size.toFloat() / members.size
    val complete: Boolean get() = visited.size == members.size
}

/** 中国 34 个省级行政区：长名 / 简称 / 常见别名 */
object ProvinceCatalog {

    data class Entry(val name: String, val short: String, val aliases: List<String>)

    val all: List<Entry> = listOf(
        Entry("北京市", "京", listOf("北京")),
        Entry("天津市", "津", listOf("天津")),
        Entry("河北省", "冀", listOf("河北")),
        Entry("山西省", "晋", listOf("山西")),
        Entry("内蒙古自治区", "蒙", listOf("内蒙古", "呼和浩特", "包头")),
        Entry("辽宁省", "辽", listOf("辽宁")),
        Entry("吉林省", "吉", listOf("吉林")),
        Entry("黑龙江省", "黑", listOf("黑龙江")),
        Entry("上海市", "沪", listOf("上海")),
        Entry("江苏省", "苏", listOf("江苏")),
        Entry("浙江省", "浙", listOf("浙江")),
        Entry("安徽省", "皖", listOf("安徽")),
        Entry("福建省", "闽", listOf("福建")),
        Entry("江西省", "赣", listOf("江西")),
        Entry("山东省", "鲁", listOf("山东")),
        Entry("河南省", "豫", listOf("河南")),
        Entry("湖北省", "鄂", listOf("湖北")),
        Entry("湖南省", "湘", listOf("湖南")),
        Entry("广东省", "粤", listOf("广东")),
        Entry("广西壮族自治区", "桂", listOf("广西")),
        Entry("海南省", "琼", listOf("海南")),
        Entry("重庆市", "渝", listOf("重庆")),
        Entry("四川省", "川", listOf("四川")),
        Entry("贵州省", "黔", listOf("贵州")),
        Entry("云南省", "滇", listOf("云南")),
        Entry("西藏自治区", "藏", listOf("西藏")),
        Entry("陕西省", "陕", listOf("陕西")),
        Entry("甘肃省", "甘", listOf("甘肃")),
        Entry("青海省", "青", listOf("青海")),
        Entry("宁夏回族自治区", "宁", listOf("宁夏")),
        Entry("新疆维吾尔自治区", "新", listOf("新疆")),
        Entry("香港特别行政区", "港", listOf("香港", "Hong Kong")),
        Entry("澳门特别行政区", "澳", listOf("澳门", "Macao", "Macau")),
        Entry("台湾省", "台", listOf("台湾", "Taiwan"))
    )

    private fun normalize(text: String): String = text
        .replace("特别行政区", "")
        .replace("维吾尔自治区", "")
        .replace("壮族自治区", "")
        .replace("回族自治区", "")
        .replace("自治区", "")
        .replace("省", "")
        .replace("市", "")
        .trim()

    fun match(region: String?, city: String?, countryCode: String?): Entry? {
        val code = countryCode?.uppercase()
        if (code != null && code != "CN" && code != "HK" && code != "MO" && code != "TW") return null
        val candidates = listOfNotNull(region, city).map { normalize(it) }.filter { it.isNotEmpty() }
        if (candidates.isEmpty()) {
            return when (code) {
                "HK" -> all[31]
                "MO" -> all[32]
                "TW" -> all[33]
                else -> null
            }
        }
        for (entry in all) {
            val names = (listOf(entry.name) + entry.aliases).map { normalize(it) }
            if (candidates.any { c -> names.any { it == c || it.contains(c) || c.contains(it) } }) return entry
        }
        return when (code) {
            "HK" -> all[31]
            "MO" -> all[32]
            "TW" -> all[33]
            else -> null
        }
    }
}

/**
 * 护照 / 签证 / 印章数据的唯一入口。
 *
 * - 印章本身由 stays 现算，用户的隐藏、手填记录存在 `border_overrides`；
 * - 签证列表存在 `visas`；
 * - 两者都以 iOS 的 JSON 结构落进 `app_backup_state`，跟着备份互通。
 */
object PassportStore {

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private var overrides: BorderOverrides = BorderOverrides()
    private var visas: MutableList<VisaRecord> = mutableListOf()
    private var loaded = false

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        loaded = true
        load()
    }

    @Synchronized
    fun load() {
        overrides = BorderOverrides.fromJson(BackupState.readJson(BackupState.KEY_BORDER_OVERRIDES))
        val array = BackupState.readArray(BackupState.KEY_VISAS)
        visas = ArrayList()
        if (array != null) {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { visas.add(VisaRecord.fromJson(it)) }
            }
        }
        _revision.value += 1
    }

    fun theme(): PassportTheme = PassportTheme.of(Prefs.passportTheme)

    fun setTheme(theme: PassportTheme) {
        Prefs.passportTheme = theme.raw
        UserPrefsBackup.syncToBackup()
        _revision.value += 1
    }

    fun visas(): List<VisaRecord> = visas.sortedBy { it.expiryDate }

    fun saveVisa(record: VisaRecord) {
        val index = visas.indexOfFirst { it.id == record.id }
        if (index >= 0) visas[index] = record else visas.add(record)
        persistVisas()
        _revision.value += 1
    }

    fun deleteVisa(id: String) {
        visas.removeAll { it.id == id }
        persistVisas()
        _revision.value += 1
    }

    private fun persistVisas() {
        BackupState.writeArray(BackupState.KEY_VISAS, JSONArray().also { arr ->
            visas.forEach { arr.put(it.toJson()) }
        })
    }

    fun hiddenAutoIDs(): Set<String> = overrides.hiddenAutoIDs.toSet()

    fun hideAutoStamp(id: String, hidden: Boolean) {
        if (hidden) overrides.hiddenAutoIDs.add(id) else overrides.hiddenAutoIDs.remove(id)
        persistOverrides()
    }

    fun hiddenCount(): Int = overrides.hiddenAutoIDs.size

    fun restoreHidden() {
        overrides.hiddenAutoIDs.clear()
        persistOverrides()
    }

    fun manualStamps(): List<BorderStampRecord> = overrides.manualStamps.toList()

    fun addManualStamp(record: BorderStampRecord) {
        overrides.manualStamps.add(record)
        persistOverrides()
    }

    fun deleteManualStamp(id: String) {
        overrides.manualStamps.removeAll { it.id == id }
        persistOverrides()
    }

    private fun persistOverrides() {
        BackupState.writeJson(BackupState.KEY_BORDER_OVERRIDES, overrides.toJson())
        _revision.value += 1
    }

    // ------------------------------------------------------------ 印章生成

    fun build(stays: List<Stay>): PassportData {
        val ordered = stays.sortedBy { it.arrival }
        val home = homeCountry(ordered)
        val stamps = ArrayList<PassportStamp>()

        // 1) 出入境章：按国家分段，离开常住国记出境，进入记入境
        var currentCountry: String? = null
        var segmentStart = 0L
        var segmentPort = ""
        var segmentStartLat = 0.0
        var segmentStartLon = 0.0
        var segmentByAir = false
        var previousStay: Stay? = null

        fun JSONObject.optText(key: String): String? = optString(key, "").takeIf { it.isNotEmpty() }

        fun closeSegment(endMillis: Long, endPort: String) {
            val code = currentCountry ?: return
            if (code == home) return
            // iOS 按日历日首尾都算（startOfDay 差值 + 1），不能用 24h 整除截断
            val days = (((TimeX.dayStart(endMillis) - TimeX.dayStart(segmentStart)) / 86_400_000L) + 1)
                .toInt().coerceAtLeast(1)
            // ID 必须与 iOS 完全一致：exit 也取「开始时间」，否则跨端隐藏/编辑记录匹配不上
            val startSeconds = (segmentStart / 1000).toString()
            val entryId = "entry.$code.$startSeconds"
            val exitId = "exit.$code.$startSeconds"
            val entryEdit = overrides.editedAuto.optJSONObject(entryId)
            val exitEdit = overrides.editedAuto.optJSONObject(exitId)
            if (entryId !in overrides.hiddenAutoIDs) {
                stamps.add(
                    PassportStamp(
                        id = entryId,
                        kind = PassportStampKind.ENTRY,
                        title = CountryNames.name(code),
                        subtitle = entryEdit?.optText("port") ?: segmentPort,
                        date = entryEdit?.let { BackupState.optDate(it, "date") } ?: segmentStart,
                        countryCode = code,
                        lat = segmentStartLat,
                        lon = segmentStartLon,
                        byAir = entryEdit?.optBoolean("byAir") ?: segmentByAir,
                        days = entryEdit?.optInt("days") ?: 0
                    )
                )
            }
            if (exitId !in overrides.hiddenAutoIDs) {
                stamps.add(
                    PassportStamp(
                        id = exitId,
                        kind = PassportStampKind.EXIT,
                        title = CountryNames.name(code),
                        subtitle = exitEdit?.optText("port") ?: endPort,
                        date = exitEdit?.let { BackupState.optDate(it, "date") } ?: endMillis,
                        countryCode = code,
                        lat = segmentStartLat,
                        lon = segmentStartLon,
                        byAir = exitEdit?.optBoolean("byAir") ?: segmentByAir,
                        days = exitEdit?.optInt("days") ?: days
                    )
                )
            }
        }

        for (stay in ordered) {
            val code = stay.countryCode?.takeIf { it.isNotBlank() }?.uppercase() ?: continue
            if (currentCountry == null) {
                currentCountry = code
                segmentStart = stay.arrival
                segmentPort = stay.city ?: stay.displayName
                segmentStartLat = stay.lat
                segmentStartLon = stay.lon
                previousStay = stay
                continue
            }
            if (code != currentCountry) {
                val previous = previousStay
                val endTime = previous?.departure ?: previous?.arrival ?: stay.arrival
                closeSegment(endTime, previous?.city ?: previous?.displayName ?: "")
                currentCountry = code
                segmentStart = stay.arrival
                segmentPort = stay.city ?: stay.displayName
                segmentStartLat = stay.lat
                segmentStartLon = stay.lon
                segmentByAir = previous != null && isLikelyAir(previous, stay)
            }
            previousStay = stay
        }
        previousStay?.let { last ->
            closeSegment(last.departure ?: last.arrival, last.city ?: last.displayName)
        }

        // 手填的出入境记录
        for (record in overrides.manualStamps) {
            stamps.add(
                PassportStamp(
                    id = record.id,
                    kind = if (record.isEntry) PassportStampKind.ENTRY else PassportStampKind.EXIT,
                    title = CountryNames.name(record.countryCode),
                    subtitle = record.port,
                    date = record.date,
                    countryCode = record.countryCode,
                    byAir = record.byAir,
                    days = record.days
                )
            )
        }

        // 2) 省章（中国 34 个省级行政区）
        val provinceMap = LinkedHashMap<String, ProvinceSeal>()
        for (stay in ordered) {
            val entry = ProvinceCatalog.match(stay.region, stay.city, stay.countryCode) ?: continue
            val existing = provinceMap[entry.name]
            provinceMap[entry.name] = if (existing == null) {
                ProvinceSeal(entry.name, entry.short, stay.arrival, 1)
            } else {
                existing.copy(firstVisit = minOf(existing.firstVisit, stay.arrival), visits = existing.visits + 1)
            }
        }
        val provinces = provinceMap.values.sortedBy { it.firstVisit }

        // 3) 城市纪念章
        val cityMap = LinkedHashMap<String, Triple<Long, Int, Pair<Double, Double>>>()
        for (stay in ordered) {
            val city = stay.city?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (WorldStats.isProvinceOnlyName(city) || city == "未知地点") continue
            val key = "${stay.countryCode ?: ""}|$city"
            val existing = cityMap[key]
            cityMap[key] = if (existing == null) {
                Triple(stay.arrival, 1, stay.lat to stay.lon)
            } else {
                Triple(minOf(existing.first, stay.arrival), existing.second + 1, existing.third)
            }
        }
        val cities = cityMap.entries
            .sortedByDescending { it.value.second }
            .map { (key, value) ->
                PassportStamp(
                    id = "city-$key",
                    kind = PassportStampKind.CITY,
                    title = key.substringAfter("|"),
                    subtitle = CountryNames.name(key.substringBefore("|")),
                    date = value.first,
                    countryCode = key.substringBefore("|").takeIf { it.isNotEmpty() },
                    lat = value.third.first,
                    lon = value.third.second,
                    count = value.second
                )
            }

        // 4) 套章
        val visitedCities = cities.map { it.title }.toSet()
        val visitedProvinces = provinces.map { it.name }.toSet() + provinces.map { it.short }
        val sets = PassportSets.all.map { set ->
            val hit = set.members.filter { member ->
                member in visitedCities || visitedProvinces.any { it.contains(member) || member.contains(it) }
            }
            PassportSet(set.id, set.name, set.members, hit)
        }

        val sorted = stamps.sortedWith(compareByDescending<PassportStamp> { it.date })
        return PassportData(
            stamps = sorted,
            provinces = provinces,
            cities = cities,
            sets = sets,
            homeCountry = home,
            countryCount = ordered.mapNotNull { it.countryCode?.uppercase() }.toSet().size,
            entryCount = sorted.count { it.kind == PassportStampKind.ENTRY }
        )
    }

    fun homeCountry(stays: List<Stay>): String {
        val pref = Prefs.nationalityCode.trim().uppercase()
        if (pref.length == 2) return pref
        val counts = stays.mapNotNull { it.countryCode?.uppercase()?.takeIf { c -> c.isNotBlank() } }
            .groupingBy { it }.eachCount()
        return counts.maxByOrNull { it.value }?.key ?: "CN"
    }

    private fun isLikelyAir(from: Stay, to: Stay): Boolean {
        val distance = Geo.distance(LatLng(from.lat, from.lon), LatLng(to.lat, to.lon))
        val gap = (to.arrival - (from.departure ?: from.arrival)).coerceAtLeast(1L)
        return distance > 800_000 && gap < 12 * 3600_000L
    }
}

data class PassportData(
    val stamps: List<PassportStamp>,
    val provinces: List<ProvinceSeal>,
    val cities: List<PassportStamp>,
    val sets: List<PassportSet>,
    val homeCountry: String,
    val countryCount: Int,
    val entryCount: Int
)

object PassportSets {
    data class Definition(val id: String, val name: String, val members: List<String>)

    val all: List<Definition> = listOf(
        Definition("five-mountains", "五岳", listOf("泰山", "华山", "衡山", "恒山", "嵩山")),
        Definition("four-capitals", "四大古都", listOf("北京", "西安", "南京", "洛阳")),
        Definition("jiangnan", "江南水乡", listOf("苏州", "杭州", "无锡", "绍兴", "嘉兴", "湖州")),
        Definition("silk-road", "丝路名城", listOf("西安", "兰州", "敦煌", "吐鲁番", "乌鲁木齐", "喀什")),
        Definition("coastal", "沿海之城", listOf("大连", "青岛", "厦门", "深圳", "珠海", "三亚", "北海")),
        Definition("snow", "冰雪之城", listOf("哈尔滨", "长春", "沈阳", "呼和浩特", "乌鲁木齐")),
        Definition("world-capitals", "世界首都", listOf("东京", "伦敦", "巴黎", "罗马", "柏林", "莫斯科", "华盛顿", "首尔", "曼谷")),
        Definition("islands", "海岛清单", listOf("三亚", "厦门", "舟山", "北海", "济州", "普吉", "巴厘岛", "檀香山"))
    )
}

/** 只为避免 import 未使用告警的轻量工具 */
internal fun nearlyEqual(a: Double, b: Double): Boolean = abs(a - b) < 1e-9

@Suppress("unused")
private fun colorOf(value: Long): Color = Color(value)
