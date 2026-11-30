package com.waytrace.android.location

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TrackingMode

/** 记录开关 / 模式切换的统一入口，UI 与通知都用它 */
object TrackingController {

    fun setEnabled(context: Context, enabled: Boolean) {
        Prefs.enabled = enabled
        TrackingHub.setEnabled(enabled)
        if (enabled) {
            Prefs.pausedUntil = 0L
            // Android 12+ 后台启动前台服务会抛 IllegalStateException，不能让设置页崩掉
            if (!runCatching { LocationTrackingService.start(context) }.isSuccess) {
                Prefs.enabled = false
                TrackingHub.setEnabled(false)
            }
        } else {
            LocationTrackingService.stop(context)
        }
    }

    fun setMode(context: Context, mode: TrackingMode) {
        Prefs.modeKey = mode.key
        TrackingHub.setMode(mode)
        if (Prefs.enabled) {
            // 重新下发一次 onStartCommand，服务会用新的采样参数重开定位
            runCatching { LocationTrackingService.start(context) }
        }
    }

    fun pause(context: Context, minutes: Int) {
        val until = System.currentTimeMillis() + minutes * 60_000L
        Prefs.pausedUntil = until
        TrackingHub.setPaused(until)
        TrackingHub.setActivity(com.waytrace.android.core.TrackActivity.PAUSED)
        val intent = Intent(context, LocationTrackingService::class.java)
            .setAction(LocationTrackingService.ACTION_PAUSE)
        runCatching { context.startService(intent) }
    }

    fun resume(context: Context) {
        Prefs.pausedUntil = 0L
        TrackingHub.setPaused(0L)
        val intent = Intent(context, LocationTrackingService::class.java)
            .setAction(LocationTrackingService.ACTION_RESUME)
        runCatching { context.startService(intent) }
    }
}

object Permissions {

    fun hasForegroundLocation(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasBackgroundLocation(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasNotification(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasCalendar(context: Context): Boolean {
        val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        val write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        return read && write
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** 跳转系统「忽略电池优化」授权页 */
    fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** 应用详情页（权限被永久拒绝时的兜底出口） */
    fun openAppSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
