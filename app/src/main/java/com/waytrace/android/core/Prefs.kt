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
        get() = require().getString(KEY_JOURNEY_ROUTE, "canal") ?: "grand-canal"
        set(value) = require().edit().putString(KEY_JOURNEY_ROUTE, value).apply()

    var photosLocatedOnly: Boolean
        get() = require().getBoolean(KEY_PHOTOS_LOCATED_ONLY, false)
        set(value) = require().edit().putBoolean(KEY_PHOTOS_LOCATED_ONLY, value).apply()

    /** iOS 的 `wt16.trips.dismissedDiscovered` 是字符串数组，Android 用 StringSet 存同样的 ID */
    var dismissedTrips: Set<String>
        get() = require().getStringSet("wt16.trips.dismissedDiscovered", emptySet())?.toSet() ?: emptySet()
        set(value) = require().edit().putStringSet("wt16.trips.dismissedDiscovered", value).apply()

    fun isPaused(): Boolean = pausedUntil > System.currentTimeMillis()

    fun mode(): TrackingMode = TrackingMode.of(modeKey)
}
