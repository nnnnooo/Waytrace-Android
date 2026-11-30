package com.waytrace.android.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * `app_backup_state` 读写工具。
 *
 * iOS 用 `JSONEncoder()` 默认策略写这些键，因此：
 * - `Date` 会被编码成 **2001-01-01 起算的秒数**（不是 Unix 秒），这里统一换算；
 * - `Data` 会被编码成 base64 字符串；
 * - 顶层对象字段名区分大小写，必须逐字对齐。
 */
object BackupState {

    const val KEY_USER_PREFS = "user_prefs"
    const val KEY_MUST_SEE = "must_see"
    const val KEY_BORDER_OVERRIDES = "border_overrides"
    const val KEY_VISAS = "visas"

    /** 2001-01-01T00:00:00Z 的 Unix 毫秒 */
    const val APPLE_EPOCH_MILLIS = 978307200000L

    fun readJson(key: String): JSONObject? {
        val bytes = runCatching { Store.db().getBackupState(key) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        return runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
    }

    fun readArray(key: String): JSONArray? {
        val bytes = runCatching { Store.db().getBackupState(key) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        return runCatching { JSONArray(String(bytes, Charsets.UTF_8)) }.getOrNull()
    }

    fun writeJson(key: String, value: JSONObject) {
        runCatching { Store.db().putBackupState(key, value.toString().toByteArray(Charsets.UTF_8)) }
    }

    fun writeArray(key: String, value: JSONArray) {
        runCatching { Store.db().putBackupState(key, value.toString().toByteArray(Charsets.UTF_8)) }
    }

    // ------------------------------------------------------------ iOS Date

    fun decodeIosDate(secondsSince2001: Double): Long =
        APPLE_EPOCH_MILLIS + Math.round(secondsSince2001 * 1000.0)

    fun encodeIosDate(millis: Long): Double =
        (millis - APPLE_EPOCH_MILLIS) / 1000.0

    fun putDate(obj: JSONObject, key: String, millis: Long) {
        obj.put(key, encodeIosDate(millis))
    }

    fun optDate(obj: JSONObject?, key: String): Long? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        val value = obj.optDouble(key, Double.NaN)
        if (value.isNaN()) return null
        return decodeIosDate(value)
    }

    fun stringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.optString(i, "")
            if (value.isNotEmpty()) out.add(value)
        }
        return out
    }
}
