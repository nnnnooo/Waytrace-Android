package com.waytrace.android.export

import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.BackupState
import com.waytrace.android.data.Stay
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * 导出到 Android 系统日历（CalendarContract），配置项 1:1 复刻 iOS `CalendarExportService`。
 *
 * 日期一律写 Unix 毫秒 + 系统时区；地点写 `EVENT_LOCATION`，备注首行是心情 Emoji。
 * 已导出的 `stay.id` 同时写进 `app_backup_state.calendar_exported_ids`（JSON 字符串数组），
 * 与 iOS 完全同构，换机恢复后不会把同一批停留重复写进日历。
 */
object CalendarExport {

    enum class Mode(val raw: String, val title: String, val subtitle: String) {
        UNSYNCED("unsyncedOnly", "同步未导出的记录", "只挑从未写入过日历的停留"),
        DATE_RANGE("dateRange", "按时间范围导出", "指定起止时间，范围内逐个导出"),
        ALL("all", "全部导出", "所有已结束的停留，含已导出过的")
    }

    enum class CalendarMode(val raw: String, val title: String) {
        SINGLE("single", "单一日历"),
        BY_CATEGORY("byCategory", "按类型选择");

        companion object {
            fun of(raw: String?): CalendarMode = entries.firstOrNull { it.raw == raw } ?: SINGLE
        }
    }

    enum class TitleFormat(val raw: String, val title: String, val example: String) {
        CATEGORY_PLACE("categoryDashPlace", "类型 - 地点", "公司 - 青田县数字城管指挥中心"),
        PLACE_ONLY("placeOnly", "地点", "青田县数字城管指挥中心"),
        CATEGORY_PLACE_NOTE("categoryDashPlaceWithNote", "类型 - 地点 #备注", "餐厅 - 楼外楼 #和同事聚餐"),
        CATEGORY_DURATION("categoryDashDuration", "类型 - 停留时长", "商场 - 1小时30分钟"),
        CATEGORY_ONLY("categoryOnly", "类型", "家");

        companion object {
            fun of(raw: String?): TitleFormat = entries.firstOrNull { it.raw == raw } ?: CATEGORY_PLACE
        }
    }

    data class CalendarAccount(
        val id: Long,
        val displayName: String,
        val account: String,
        val primary: Boolean
    ) {
        val label: String
            get() = if (account.isBlank()) displayName else "$displayName · $account"
    }

    // ------------------------------------------------------------ 偏好

    var calendarMode: CalendarMode
        get() = CalendarMode.of(Prefs.calendarAccountMode)
        set(value) { Prefs.calendarAccountMode = value.raw }

    var defaultCalendarId: String
        get() = Prefs.calendarDefaultId
        set(value) { Prefs.calendarDefaultId = value }

    var calendarByCategory: Map<String, String>
        get() = runCatching {
            val raw = Prefs.calendarByCategoryJson
            if (raw.isBlank()) return@runCatching emptyMap()
            val obj = JSONObject(raw)
            val out = HashMap<String, String>()
            obj.keys().forEach { key -> out[key] = obj.optString(key, "") }
            out
        }.getOrDefault(emptyMap())
        set(value) {
            val obj = JSONObject()
            value.forEach { (k, v) -> if (v.isNotBlank()) obj.put(k, v) }
            Prefs.calendarByCategoryJson = obj.toString()
        }

    var titleFormat: TitleFormat
        get() = TitleFormat.of(Prefs.calendarTitleFormat)
        set(value) { Prefs.calendarTitleFormat = value.raw }

    var includeDetailsInNotes: Boolean
        get() = Prefs.calendarIncludeNotes
        set(value) { Prefs.calendarIncludeNotes = value }

    var includeUnlabeledStays: Boolean
        get() = Prefs.calendarIncludeUnlabeled
        set(value) { Prefs.calendarIncludeUnlabeled = value }

    var excludedCategories: Set<String>
        get() = Prefs.calendarExcluded
        set(value) { Prefs.calendarExcluded = value }

    var showActionInStayDetail: Boolean
        get() = Prefs.calendarShowActionInStayDetail
        set(value) { Prefs.calendarShowActionInStayDetail = value }

    var exportedStayIds: Set<String>
        get() = Prefs.calendarExportedIds
        private set(value) { Prefs.calendarExportedIds = value }

    fun setCalendar(calendarId: String, forCategoryRaw: String) {
        val map = calendarByCategory.toMutableMap()
        if (calendarId.isBlank()) map.remove(forCategoryRaw) else map[forCategoryRaw] = calendarId
        calendarByCategory = map
    }

    // ------------------------------------------------------------ 导出标记

    fun markExported(ids: Set<String>) {
        if (ids.isEmpty()) return
        val merged = exportedStayIds + ids
        exportedStayIds = merged
        syncToBackupState()
    }

    fun clearExportedMarkers() {
        exportedStayIds = emptySet()
        syncToBackupState()
    }

    /** 写进 `app_backup_state.calendar_exported_ids`（JSON 字符串数组，与 iOS 同构） */
    fun syncToBackupState() {
        val array = JSONArray()
        exportedStayIds.sorted().forEach { array.put(it) }
        BackupState.writeArray("calendar_exported_ids", array)
    }

    /** 恢复备份后调用；只在存在该键时覆盖 */
    fun restoreFromBackupState(merge: Boolean) {
        val array = BackupState.readArray("calendar_exported_ids") ?: return
        val incoming = BackupState.stringList(array).toSet()
        exportedStayIds = if (merge) exportedStayIds + incoming else incoming
    }

    // ------------------------------------------------------------ 系统日历

    fun hasPermission(context: Context): Boolean {
        val read = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.READ_CALENDAR
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val write = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.WRITE_CALENDAR
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return read && write
    }

    fun writableCalendars(context: Context): List<CalendarAccount> {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.IS_PRIMARY
        )
        val cursor = runCatching {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)
        }.getOrNull() ?: return emptyList()

        val out = ArrayList<CalendarAccount>()
        cursor.use { c ->
            while (c.moveToNext()) {
                val access = c.getInt(3)
                if (access < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue
                out.add(
                    CalendarAccount(
                        id = c.getLong(0),
                        displayName = c.getString(1) ?: "日历",
                        account = c.getString(2) ?: "",
                        primary = c.getInt(4) == 1
                    )
                )
            }
        }
        return out.sortedWith(
            compareByDescending<CalendarAccount> { it.primary }
                .thenBy { it.displayName }
        )
    }

    fun targetCalendar(stay: Stay?, calendars: List<CalendarAccount>): CalendarAccount? {
        val list = calendars.ifEmpty { emptyList() }
        if (calendarMode == CalendarMode.BY_CATEGORY && stay != null) {
            val key = stay.categoryRaw ?: if (stay.isLandmark) "sight" else null
            if (key != null) {
                val id = calendarByCategory[key]
                if (!id.isNullOrBlank()) {
                    list.firstOrNull { it.id.toString() == id }?.let { return it }
                }
            }
        }
        if (defaultCalendarId.isNotBlank()) {
            list.firstOrNull { it.id.toString() == defaultCalendarId }?.let { return it }
        }
        return list.firstOrNull { it.primary } ?: list.firstOrNull()
    }

    // ------------------------------------------------------------ 候选

    fun candidateStays(
        allStays: List<Stay>,
        mode: Mode,
        rangeStart: Long? = null,
        rangeEnd: Long? = null,
        already: Set<String> = exportedStayIds,
        excluded: Set<String> = excludedCategories,
        requireLabel: Boolean = !includeUnlabeledStays
    ): List<Stay> {
        return allStays
            .asSequence()
            .filter { stay ->
                val departure = stay.departure ?: return@filter false
                if (departure - stay.arrival < 60_000L) return@filter false
                if (requireLabel) {
                    val explicit = stay.categoryRaw != null || stay.isLandmark
                    if (!explicit) return@filter false
                }
                val raw = stay.categoryRaw
                if (!raw.isNullOrBlank() && excluded.contains(raw)) return@filter false
                when (mode) {
                    Mode.UNSYNCED -> !already.contains(stay.id)
                    Mode.DATE_RANGE -> {
                        if (rangeStart == null || rangeEnd == null) true
                        else {
                            val inStart = stay.arrival in rangeStart..rangeEnd
                            val inEnd = departure in rangeStart..rangeEnd
                            val covers = stay.arrival <= rangeStart && departure >= rangeEnd
                            inStart || inEnd || covers
                        }
                    }
                    Mode.ALL -> true
                }
            }
            .sortedByDescending { it.arrival }
            .toList()
    }

    // ------------------------------------------------------------ 文案

    fun title(stay: Stay): String {
        val place = stay.displayName
        val hasCategory = stay.categoryRaw != null || stay.isLandmark
        val category = if (hasCategory) stay.category.title else null

        return when (titleFormat) {
            TitleFormat.CATEGORY_PLACE ->
                if (category != null && category != place) "$category - $place" else place
            TitleFormat.PLACE_ONLY -> place
            TitleFormat.CATEGORY_PLACE_NOTE -> {
                val base = if (category != null) "$category - $place" else place
                val note = stay.note?.trim().orEmpty()
                if (note.isEmpty()) base else "$base #$note"
            }
            TitleFormat.CATEGORY_DURATION -> {
                val seconds = ((stay.departure ?: System.currentTimeMillis()) - stay.arrival) / 1000.0
                "${category ?: "停留"} - ${durationText(seconds)}"
            }
            TitleFormat.CATEGORY_ONLY -> category ?: place
        }
    }

    fun notes(stay: Stay): String? {
        if (!includeDetailsInNotes) return null
        val lines = ArrayList<String>()

        val address = ArrayList<String>()
        stay.city?.trim()?.takeIf { it.isNotEmpty() }?.let { address.add(it) }
        stay.street?.trim()?.takeIf { it.isNotEmpty() && it !in address }?.let { address.add(it) }
        if (address.isNotEmpty()) lines.add("地址：${address.joinToString(" ")}")

        val departure = stay.departure
        if (departure != null) {
            lines.add(
                "停留：${dateTimeText(stay.arrival)} – ${dateTimeText(departure)}" +
                    "（${durationText((departure - stay.arrival) / 1000.0)}）"
            )
        }
        // 心情只写 Emoji，与 iOS 一致
        stay.mood?.let { lines.add(0, it.emoji) }
        stay.note?.trim()?.takeIf { it.isNotEmpty() }?.let { lines.add("备注：$it") }
        lines.add("由漫迹16导出")
        return lines.joinToString("\n")
    }

    fun draftOf(stay: Stay): Draft {
        val start = stay.arrival
        val rawEnd = stay.departure ?: (start + 15 * 60 * 1000L)
        val end = if (rawEnd - start < 60_000L) start + 60_000L else rawEnd
        return Draft(stay, title(stay), start, end, notes(stay).orEmpty())
    }

    data class Draft(
        val stay: Stay,
        val title: String,
        val startAt: Long,
        val endAt: Long,
        val notes: String
    )

    // ------------------------------------------------------------ 写入

    data class ExportResult(val exported: Int, val failed: Int, val message: String?)

    fun export(context: Context, stays: List<Stay>): ExportResult {
        if (stays.isEmpty()) return ExportResult(0, 0, null)
        if (!hasPermission(context)) {
            return ExportResult(0, stays.size, "未获得日历权限，请在系统设置中允许漫迹访问日历。")
        }
        val calendars = writableCalendars(context)
        if (calendars.isEmpty()) {
            return ExportResult(0, stays.size, "没有可写入的日历，请先在系统「日历」里创建一个可编辑的日历。")
        }

        var exported = 0
        var failed = 0
        var firstError: String? = null
        val newIds = HashSet<String>()

        for (stay in stays) {
            val calendar = targetCalendar(stay, calendars)
            if (calendar == null) {
                failed++
                if (firstError == null) firstError = "找不到可写入的日历"
                continue
            }
            val draft = draftOf(stay)
            val uri = runCatching { insert(context, draft, calendar.id) }.getOrNull()
            if (uri != null) {
                exported++
                newIds.add(stay.id)
            } else {
                failed++
                if (firstError == null) firstError = "写入日历失败"
            }
        }

        markExported(newIds)
        return ExportResult(exported, failed, firstError)
    }

    fun exportSingle(context: Context, stay: Stay): Pair<Boolean, String> {
        val departure = stay.departure ?: return false to "这条停留还没有结束，暂时不能导出。"
        if (departure - stay.arrival < 60_000L) return false to "停留时间不足 1 分钟，已跳过。"
        val result = export(context, listOf(stay))
        return if (result.exported > 0) {
            true to "「${title(stay)}」已导出到系统日历。"
        } else {
            false to (result.message ?: "导出失败，请稍后再试。")
        }
    }

    private fun insert(context: Context, draft: Draft, calendarId: Long): android.net.Uri? {
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, draft.title)
            put(CalendarContract.Events.DESCRIPTION, draft.notes)
            put(CalendarContract.Events.EVENT_LOCATION, draft.stay.displayName)
            // iOS 写 EKStructuredLocation.geoLocation；这里写 WGS-84 原始坐标，
            // 不能写 GCJ-02，否则日历地图会再偏移一次约 500m
            // EventsColumns 在 SDK 里是 protected，直接用官方列名
            put("latitude", draft.stay.lat)
            put("longitude", draft.stay.lon)
            put(CalendarContract.Events.DTSTART, draft.startAt)
            put(CalendarContract.Events.DTEND, draft.endAt)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 0)
        }
        return context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
    }

    // ------------------------------------------------------------ 文本

    fun dateTimeText(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(
            Locale.CHINA, "%d月%d日 %02d:%02d",
            cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)
        )
    }

    fun rangeText(arrival: Long, departure: Long): String {
        val a = Calendar.getInstance().apply { timeInMillis = arrival }
        val d = Calendar.getInstance().apply { timeInMillis = departure }
        val sameDay = a.get(Calendar.YEAR) == d.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) {
            "${dateTimeText(arrival)} – ${String.format(Locale.CHINA, "%02d:%02d", d.get(Calendar.HOUR_OF_DAY), d.get(Calendar.MINUTE))}"
        } else {
            "${dateTimeText(arrival)} – ${dateTimeText(departure)}"
        }
    }

    fun durationText(seconds: Double): String {
        val total = Math.max(0, Math.round(seconds)).toInt()
        val days = total / 86_400
        val hours = (total % 86_400) / 3_600
        val minutes = (total % 3_600) / 60
        return when {
            days > 0 -> if (hours > 0) "${days}天${hours}小时" else "${days}天"
            hours > 0 -> if (minutes > 0) "${hours}小时${minutes}分钟" else "${hours}小时"
            minutes > 0 -> "${minutes}分钟"
            else -> "不足 1 分钟"
        }
    }

    /** 供列表展示的短时长（复用 TimeX，保持步调一致） */
    fun shortDuration(millis: Long): String = TimeX.duration(millis)
}
