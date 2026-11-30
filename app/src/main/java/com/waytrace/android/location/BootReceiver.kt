package com.waytrace.android.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.waytrace.android.core.Prefs
import com.waytrace.android.data.Store

/** 开机 / 应用更新后自动恢复记录（用户开启过自动记录才会拉起） */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        Prefs.init(context)
        Store.init(context)
        if (!Prefs.enabled && Prefs.activeTripId == null) return

        runCatching { LocationTrackingService.start(context) }
    }
}
