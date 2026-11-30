package com.waytrace.android.data

import com.waytrace.android.core.Prefs
import org.json.JSONArray
import org.json.JSONObject

/**
 * 轻量偏好快照，字段与 iOS `UserPrefsBackupPayload` 一一对应：
 * profileName / profileSubtitle / nationality / passportTheme / dismissedTrips /
 * photosLocatedOnly / journeyRoute / hapticsEnabled。
 *
 * 备份时写进 `app_backup_state.user_prefs`，iOS 恢复备份会读取同一把键。
 */
object UserPrefsBackup {

    fun syncToBackup() {
        val obj = JSONObject()
        obj.put("profileName", Prefs.profileName)
        obj.put("profileSubtitle", Prefs.profileSubtitle)
        obj.put("nationality", Prefs.nationalityCode)
        obj.put("passportTheme", Prefs.passportTheme)
        obj.put("dismissedTrips", JSONArray(Prefs.dismissedTrips.toList().sorted()))
        obj.put("photosLocatedOnly", Prefs.photosLocatedOnly)
        obj.put("journeyRoute", Prefs.journeyRoute)
        obj.put("hapticsEnabled", Prefs.hapticsEnabled)
        BackupState.writeJson(BackupState.KEY_USER_PREFS, obj)
    }

    /** 恢复备份后调用；只在字段存在时覆盖，避免把本机设置清空 */
    fun applyFromBackup() {
        val obj = BackupState.readJson(BackupState.KEY_USER_PREFS) ?: return
        runCatching {
            if (obj.has("profileName")) Prefs.profileName = obj.optString("profileName", "")
            if (obj.has("profileSubtitle")) Prefs.profileSubtitle = obj.optString("profileSubtitle", "")
            if (obj.has("nationality")) Prefs.nationalityCode = obj.optString("nationality", "")
            if (obj.has("passportTheme")) {
                val theme = obj.optString("passportTheme", "burgundy")
                if (theme in PassportTheme.entries.map { it.raw }) Prefs.passportTheme = theme
            }
            if (obj.has("dismissedTrips")) {
                val list = BackupState.stringList(obj.optJSONArray("dismissedTrips"))
                // 与 iOS 一致：以备份为准整体覆盖，否则 iOS 端已恢复的旅程在 Android 仍被隐藏
                Prefs.dismissedTrips = list.toSet()
            }
            if (obj.has("photosLocatedOnly")) Prefs.photosLocatedOnly = obj.optBoolean("photosLocatedOnly", false)
            if (obj.has("journeyRoute")) Prefs.journeyRoute = obj.optString("journeyRoute", "canal")
            if (obj.has("hapticsEnabled")) Prefs.hapticsEnabled = obj.optBoolean("hapticsEnabled", true)
        }
    }
}
