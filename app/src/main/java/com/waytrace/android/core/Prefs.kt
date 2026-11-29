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

    fun isPaused(): Boolean = pausedUntil > System.currentTimeMillis()

    fun mode(): TrackingMode = TrackingMode.of(modeKey)
}
