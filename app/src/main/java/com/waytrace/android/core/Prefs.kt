package com.waytrace.android.core

import android.content.Context
import android.content.SharedPreferences

/**
 * 轻量偏好存储。键名与 iOS 对齐，方便以后做跨端配置对照。
 */
object Prefs {

    private const val NAME = "waytrace_prefs"

    const val KEY_ENABLED = "wt16.tracking.enabled"
    const val KEY_MODE = "wt16.tracking.mode"
    const val KEY_PAUSED_UNTIL = "wt16.tracking.pausedUntil"
    const val KEY_ON_THIS_DAY = "wt16.onThisDay.enabled"
    const val KEY_ACTIVE_TRIP = "wt16.trips.activeID"
    const val KEY_ACTIVE_TRIP_MODE = "wt16.trips.activeMode"
    const val KEY_PASSPORT_THEME = "wt16.passport.theme"
    const val KEY_NATIONALITY = "wt16.profile.nationality"
    const val KEY_PROFILE_NAME = "wt16.profile.name"
    const val KEY_PROFILE_SUBTITLE = "wt16.profile.subtitle"
    const val KEY_JOURNEY_ROUTE = "wt16.journey.route"
    const val KEY_PHOTOS_LOCATED_ONLY = "wt16.photos.locatedOnly"
    const val KEY_HAPTICS = "wt16.haptics.enabled"
    const val KEY_BLIND_BOX = "wt16.blindbox.saved"
    const val KEY_LANGUAGE = "wt16.language"
    const val KEY_NOTIFY_ARRIVAL = "wt16.notify.newPlace"
    const val KEY_NOTIFY_MILESTONE = "wt16.notify.milestone"
    const val KEY_NOTIFY_WEEKLY = "wt16.notify.weekly"
    const val KEY_STEP_BASELINE = "wt16.steps.baseline"
    const val KEY_STEP_BASELINE_DAY = "wt16.steps.baselineDay"

    // 日历导出（键名与 iOS CalendarExportService.Keys 对齐）
    const val KEY_CAL_MODE = "wt16.calendar.mode"
    const val KEY_CAL_DEFAULT = "wt16.calendar.defaultCalendarID"
    const val KEY_CAL_BY_CATEGORY = "wt16.calendar.byCategory"
    const val KEY_CAL_TITLE = "wt16.calendar.titleFormat"
    const val KEY_CAL_NOTES = "wt16.calendar.includeDetailsInNotes"
    const val KEY_CAL_UNLABELED = "wt16.calendar.includeUnlabeledStays"
    const val KEY_CAL_EXCLUDED = "wt16.calendar.excludedCategories"
    const val KEY_CAL_STAY_ACTION = "wt16.calendar.showActionInStayDetail"
    const val KEY_CAL_EXPORTED = "wt16.calendar.exportedStayIDs"

    /** 「久别重逢」卡片当天关闭标记（值为 yyyy-MM-dd） */
    const val KEY_REUNION_DISMISSED = "wt16.onThisDay.dismissedReunionDay"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        }
    }

    private fun require(): SharedPreferences =
        prefs ?: throw IllegalStateException("Prefs not initialized")

    var enabled: Boolean
        get() = require().getBoolean(KEY_ENABLED, false)
        set(value) = require().edit().putBoolean(KEY_ENABLED, value).apply()

    var modeKey: String
        get() = require().getString(KEY_MODE, TrackingMode.BALANCED.key) ?: TrackingMode.BALANCED.key
        set(value) = require().edit().putString(KEY_MODE, value).apply()

    var pausedUntil: Long
        get() = require().getLong(KEY_PAUSED_UNTIL, 0L)
        set(value) = require().edit().putLong(KEY_PAUSED_UNTIL, value).apply()

    var showOnThisDay: Boolean
        get() = require().getBoolean(KEY_ON_THIS_DAY, true)
        set(value) = require().edit().putBoolean(KEY_ON_THIS_DAY, value).apply()

    /** 手动高精度记录中的旅程 ID；写入轨迹时会带上该值 */
    var activeTripId: String?
        get() = require().getString(KEY_ACTIVE_TRIP, null)
        set(value) = require().edit().putString(KEY_ACTIVE_TRIP, value).apply()

    /** 手动记录中的出行方式 raw（徒步/跑步/骑行），用于覆盖自动分类 */
    var activeTripMode: String?
        get() = require().getString(KEY_ACTIVE_TRIP_MODE, null)
        set(value) = require().edit().putString(KEY_ACTIVE_TRIP_MODE, value).apply()

    var passportTheme: String
        get() = require().getString(KEY_PASSPORT_THEME, "burgundy") ?: "burgundy"
        set(value) = require().edit().putString(KEY_PASSPORT_THEME, value).apply()

    var nationalityCode: String
        get() = require().getString(KEY_NATIONALITY, "") ?: ""
        set(value) = require().edit().putString(KEY_NATIONALITY, value).apply()

    var profileName: String
        get() = require().getString(KEY_PROFILE_NAME, "") ?: ""
        set(value) = require().edit().putString(KEY_PROFILE_NAME, value).apply()

    var profileSubtitle: String
        get() = require().getString(KEY_PROFILE_SUBTITLE, "") ?: ""
        set(value) = require().edit().putString(KEY_PROFILE_SUBTITLE, value).apply()

    var journeyRoute: String
        get() = require().getString(KEY_JOURNEY_ROUTE, "canal") ?: "canal"
        set(value) = require().edit().putString(KEY_JOURNEY_ROUTE, value).apply()

    var photosLocatedOnly: Boolean
        get() = require().getBoolean(KEY_PHOTOS_LOCATED_ONLY, false)
        set(value) = require().edit().putBoolean(KEY_PHOTOS_LOCATED_ONLY, value).apply()

    var hapticsEnabled: Boolean
        get() = require().getBoolean(KEY_HAPTICS, true)
        set(value) = require().edit().putBoolean(KEY_HAPTICS, value).apply()

    /** 旅行盲盒已保存的登机牌（JSON） */
    var blindBoxSaved: String
        get() = require().getString(KEY_BLIND_BOX, "") ?: ""
        set(value) = require().edit().putString(KEY_BLIND_BOX, value).apply()

    var language: String
        get() = require().getString(KEY_LANGUAGE, "system") ?: "system"
        set(value) = require().edit().putString(KEY_LANGUAGE, value).apply()

    var notifyNewPlace: Boolean
        get() = require().getBoolean(KEY_NOTIFY_ARRIVAL, true)
        set(value) = require().edit().putBoolean(KEY_NOTIFY_ARRIVAL, value).apply()

    var notifyMilestone: Boolean
        get() = require().getBoolean(KEY_NOTIFY_MILESTONE, true)
        set(value) = require().edit().putBoolean(KEY_NOTIFY_MILESTONE, value).apply()

    var notifyWeekly: Boolean
        get() = require().getBoolean(KEY_NOTIFY_WEEKLY, true)
        set(value) = require().edit().putBoolean(KEY_NOTIFY_WEEKLY, value).apply()

    var stepBaseline: Float
        get() = require().getFloat(KEY_STEP_BASELINE, -1f)
        set(value) = require().edit().putFloat(KEY_STEP_BASELINE, value).apply()

    var stepBaselineDay: String
        get() = require().getString(KEY_STEP_BASELINE_DAY, "") ?: ""
        set(value) = require().edit().putString(KEY_STEP_BASELINE_DAY, value).apply()

    // ------------------------------------------------------------ 日历导出偏好

    /** 单一日历 / 按类型选择（iOS 的 `wt16.calendar.mode`） */
    var calendarAccountMode: String
        get() = require().getString(KEY_CAL_MODE, "single") ?: "single"
        set(value) = require().edit().putString(KEY_CAL_MODE, value).apply()

    var calendarDefaultId: String
        get() = require().getString(KEY_CAL_DEFAULT, "") ?: ""
        set(value) = require().edit().putString(KEY_CAL_DEFAULT, value).apply()

    /** 类型 raw → 系统日历 ID（JSON 字符串，与 iOS 的 [String: String] 对应） */
    var calendarByCategoryJson: String
        get() = require().getString(KEY_CAL_BY_CATEGORY, "") ?: ""
        set(value) = require().edit().putString(KEY_CAL_BY_CATEGORY, value).apply()

    var calendarTitleFormat: String
        get() = require().getString(KEY_CAL_TITLE, "categoryDashPlace") ?: "categoryDashPlace"
        set(value) = require().edit().putString(KEY_CAL_TITLE, value).apply()

    var calendarIncludeNotes: Boolean
        get() = require().getBoolean(KEY_CAL_NOTES, true)
        set(value) = require().edit().putBoolean(KEY_CAL_NOTES, value).apply()

    var calendarIncludeUnlabeled: Boolean
        get() = require().getBoolean(KEY_CAL_UNLABELED, true)
        set(value) = require().edit().putBoolean(KEY_CAL_UNLABELED, value).apply()

    var calendarExcluded: Set<String>
        get() = require().getStringSet(KEY_CAL_EXCLUDED, emptySet())?.toSet() ?: emptySet()
        set(value) = require().edit().putStringSet(KEY_CAL_EXCLUDED, value).apply()

    var calendarShowActionInStayDetail: Boolean
        get() = require().getBoolean(KEY_CAL_STAY_ACTION, true)
        set(value) = require().edit().putBoolean(KEY_CAL_STAY_ACTION, value).apply()

    var calendarExportedIds: Set<String>
        get() = require().getStringSet(KEY_CAL_EXPORTED, emptySet())?.toSet() ?: emptySet()
        set(value) = require().edit().putStringSet(KEY_CAL_EXPORTED, value).apply()

    var dismissedReunionDay: String
        get() = require().getString(KEY_REUNION_DISMISSED, "") ?: ""
        set(value) = require().edit().putString(KEY_REUNION_DISMISSED, value).apply()

    /** iOS 的 `wt16.trips.dismissedDiscovered` 是字符串数组，Android 用 StringSet 存同样的 ID */
    var dismissedTrips: Set<String>
        get() = require().getStringSet("wt16.trips.dismissedDiscovered", emptySet())?.toSet() ?: emptySet()
        set(value) = require().edit().putStringSet("wt16.trips.dismissedDiscovered", value).apply()

    fun isPaused(): Boolean = pausedUntil > System.currentTimeMillis()

    fun mode(): TrackingMode = TrackingMode.of(modeKey)
}
