package com.waytrace.android.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.waytrace.android.MainActivity
import com.waytrace.android.R
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TrackActivity
import com.waytrace.android.core.TrackingMode
import com.waytrace.android.data.Store

/**
 * 前台定位服务：常驻通知 + PARTIAL_WAKE_LOCK，尽量不被国产 ROM 后台清理。
 * 使用原生 LocationManager（GPS + Network），不依赖 GMS。
 */
class LocationTrackingService : Service() {

    private lateinit var engine: TrackingEngine
    private var locationManager: LocationManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private var listener: LocationListener? = null
    private var lastNotificationAt = 0L
    private var foregroundReady = false
    private var isSettled = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            // 暂停到期后自动恢复定位监听
            if (Prefs.pausedUntil in 1..now) {
                Prefs.pausedUntil = 0L
                TrackingHub.setPaused(0L)
                TrackingHub.setActivity(TrackActivity.STARTING)
                isSettled = false
                startLocationUpdates()
                refreshNotification(force = true)
            }
            if (!Prefs.isPaused()) {
                engine.onTick()
                engine.persistPending()
                // 静止满阈值后自动关连续 GPS 切入低功耗休眠，释放 WakeLock 让手机正常 Doze 省电
                if (!isSettled && engine.isStationaryForSleep(now)) {
                    enterSettledMode()
                } else if (!isSettled) {
                    val lastFix = TrackingHub.status.value.lastFixAt
                    if (lastFix > 0L && now - lastFix > 10 * 60 * 1000L) {
                        startLocationUpdates()
                    }
                }
            }
            refreshNotification(force = false)
            handler.postDelayed(this, 60_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Prefs.init(this)
        engine = TrackingEngine(this)
        engine.restoreOpenStay()
        engine.restorePending()
        ensureChannel()
        TrackingHub.setMode(Prefs.mode())
        TrackingHub.setEnabled(true)
        TrackingHub.setPermissions(Permissions.hasForegroundLocation(this), Permissions.hasBackgroundLocation(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }

        // 任何 action（含通知上的暂停/恢复）都必须先完成前台化，否则 5 秒内会被系统杀掉
        if (!foregroundReady && !startForegroundSafely()) {
            Prefs.enabled = false
            TrackingHub.setEnabled(false)
            engine.shutdown()
            stopLocationUpdates()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PAUSE -> {
                val until = Prefs.pausedUntil.takeIf { it > System.currentTimeMillis() }
                    ?: (System.currentTimeMillis() + 30 * 60 * 1000L)
                Prefs.pausedUntil = until
                isSettled = false
                stopLocationUpdates()
                releaseWakeLock()
                TrackingHub.setPaused(until)
                TrackingHub.setActivity(TrackActivity.PAUSED)
                refreshNotification(force = true)
                return START_STICKY
            }
            ACTION_RESUME -> {
                Prefs.pausedUntil = 0L
                isSettled = false
                TrackingHub.setPaused(0L)
                TrackingHub.setActivity(TrackActivity.STARTING)
                startLocationUpdates()
                refreshNotification(force = true)
                return START_STICKY
            }
        }

        if (Prefs.isPaused()) {
            stopLocationUpdates()
            releaseWakeLock()
        } else if (engine.isStationaryForSleep()) {
            enterSettledMode()
        } else {
            isSettled = false
            startLocationUpdates()
        }
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, 60_000L)
        TrackingHub.setEnabled(true)
        TrackingHub.setMode(Prefs.mode())
        if (Prefs.isPaused()) {
            TrackingHub.setActivity(TrackActivity.PAUSED)
            TrackingHub.setPaused(Prefs.pausedUntil)
        } else {
            TrackingHub.setActivity(TrackActivity.STARTING)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 用户从最近任务划走时立刻重新拉起，避免“划走即停”
        if (Prefs.enabled || Prefs.activeTripId != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(Intent(this, LocationTrackingService::class.java).setAction(ACTION_START))
                } else {
                    startService(Intent(this, LocationTrackingService::class.java).setAction(ACTION_START))
                }
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopLocationUpdates()
        engine.shutdown()
        TrackingHub.reset()
        releaseWakeLock()
        super.onDestroy()
    }

    // ------------------------------------------------------------ 前台通知

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_tracking),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_tracking_desc)
            setShowBadge(true)
            enableVibration(false)
            enableLights(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundSafely(): Boolean {
        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
            foregroundReady = true
            TrackingHub.setLastError("")
            true
        } catch (t: Throwable) {
            // 权限不足/后台启动被拒时不能留下“开关还开着但服务已死”的假状态
            val reason = when {
                !Permissions.hasForegroundLocation(this) -> "缺少定位权限，记录已停止"
                !Permissions.hasBackgroundLocation(this) -> "缺少后台定位权限，锁屏后可能停止"
                !Permissions.hasNotification(this) -> "缺少通知权限，前台服务无法常驻"
                else -> "系统拒绝后台定位服务：${t.javaClass.simpleName}"
            }
            TrackingHub.setLastError(reason)
            false
        }
    }

    private fun buildNotification(): Notification {
        val status = TrackingHub.status.value
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val paused = Prefs.isPaused()
        val title = when {
            paused -> "漫迹已暂停记录"
            status.activity == TrackActivity.STATIONARY -> "漫迹 · 静止停留中"
            else -> getString(R.string.notif_title)
        }

        val accuracyText = if (status.accuracy > 0) "±${status.accuracy.toInt()}m" else "等待定位"
        val text = "${status.mode.title} · $accuracyText · 已缓存 ${status.pendingPoints} 点"

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tracking)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentIntent)

        if (paused) {
            builder.addAction(0, "恢复记录", servicePendingIntent(ACTION_RESUME, 2))
        } else {
            builder.addAction(0, "暂停 30 分钟", servicePendingIntent(ACTION_PAUSE, 3))
        }
        builder.addAction(0, "停止", servicePendingIntent(ACTION_STOP, 4))
        return builder.build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, LocationTrackingService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun refreshNotification(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationAt < 20_000L) return
        lastNotificationAt = now
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    // ------------------------------------------------------------ 定位

    private fun startLocationUpdates() {
        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        locationManager = manager
        stopLocationUpdates()

        val callback = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                // 静止休眠态下：检测到离开停留点 > 150m 立刻唤醒连续 GPS
                if (isSettled) {
                    val stay = engine.currentOpenStay()
                    val movedAway = if (stay != null) {
                        val dist = com.waytrace.android.core.Geo.distance(
                            com.waytrace.android.core.LatLng(stay.lat, stay.lon),
                            com.waytrace.android.core.LatLng(location.latitude, location.longitude)
                        )
                        dist > 150.0 + minOf(location.accuracy.toDouble().coerceAtLeast(0.0), 40.0)
                    } else true
                    if (movedAway) {
                        isSettled = false
                        startLocationUpdates()
                    }
                }
                engine.onLocation(
                    lat = location.latitude,
                    lon = location.longitude,
                    altitude = if (location.hasAltitude()) location.altitude else 0.0,
                    speed = if (location.hasSpeed()) location.speed else 0f,
                    accuracy = if (location.hasAccuracy()) location.accuracy else -1f,
                    timeMillis = location.time
                )
                refreshNotification(force = false)
            }

            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {
                if (!Prefs.isPaused() && !isSettled) startLocationUpdates()
            }
            override fun onProviderDisabled(provider: String) {
                TrackingHub.setLastError("$provider 已关闭，已切到可用定位源")
                if (!Prefs.isPaused() && !isSettled) handler.post { startLocationUpdates() }
            }
        }
        listener = callback

        val mode = Prefs.mode()
        val (intervalMillis, minDistance) = if (isSettled) {
            180_000L to 150f
        } else when (mode) {
            TrackingMode.PRECISE -> 2_000L to 5f
            TrackingMode.BALANCED -> 5_000L to 20f
            TrackingMode.BATTERY -> 180_000L to 150f
        }

        if (!isSettled) {
            // 仅在主动启动时取一次最近 5 分钟内的新鲜位置，避免反复喂陈旧坐标
            runCatching {
                val now = System.currentTimeMillis()
                val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                val best = providers
                    .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                    .filter { now - it.time <= 5 * 60 * 1000L }
                    .maxByOrNull { it.time }
                if (best != null) callback.onLocationChanged(best)
            }
        }

        // 静止休眠或省电模式只监听低功耗网络定位（关闭高耗电 GPS 芯片）；移动时 GPS + Network 双源监听
        val providers = if (isSettled || mode == TrackingMode.BATTERY) {
            listOf(LocationManager.NETWORK_PROVIDER)
        } else {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        }
        for (provider in providers) {
            val enabled = runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
            if (!enabled) continue
            runCatching {
                manager.requestLocationUpdates(provider, intervalMillis, minDistance, callback, Looper.getMainLooper())
            }
        }
        if (isSettled || mode == TrackingMode.BATTERY) {
            releaseWakeLock()
        } else {
            // 仅在移动记录阶段申请短时限 WakeLock（最长 10 分钟），避免整夜锁死 CPU 无法休眠
            acquireTimedWakeLock(10 * 60 * 1000L)
        }
    }

    private fun enterSettledMode() {
        isSettled = true
        TrackingHub.setActivity(TrackActivity.STATIONARY)
        startLocationUpdates()
        refreshNotification(force = true)
    }

    private fun stopLocationUpdates() {
        val manager = locationManager ?: return
        val callback = listener ?: return
        runCatching { manager.removeUpdates(callback) }
        listener = null
    }

    // ------------------------------------------------------------ 其他

    private fun acquireTimedWakeLock(timeoutMillis: Long) {
        runCatching {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            val lock = wakeLock ?: power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "waytrace:tracking").also {
                it.setReferenceCounted(false)
                wakeLock = it
            }
            lock.acquire(timeoutMillis)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            val lock = wakeLock
            if (lock != null && lock.isHeld) lock.release()
        }
        wakeLock = null
    }

    private fun stopEverything() {
        Prefs.enabled = false
        stopLocationUpdates()
        engine.shutdown()
        TrackingHub.reset()
        handler.removeCallbacksAndMessages(null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "waytrace_tracking_v2"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.waytrace.android.action.START"
        const val ACTION_STOP = "com.waytrace.android.action.STOP"
        const val ACTION_PAUSE = "com.waytrace.android.action.PAUSE"
        const val ACTION_RESUME = "com.waytrace.android.action.RESUME"

        fun start(context: Context) {
            val intent = Intent(context, LocationTrackingService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            // 只发 ACTION_STOP，由 stopEverything() 统一清状态，避免与 stopService 竞态
            val intent = Intent(context, LocationTrackingService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
