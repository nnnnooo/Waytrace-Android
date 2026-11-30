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

    private val tickRunnable = object : Runnable {
        override fun run() {
            engine.onTick()
            refreshNotification(force = false)
            // 系统可能回收 WakeLock，长距离记录要续期，否则后台定位会变稀疏
            val lock = wakeLock
            if (lock == null || !lock.isHeld) acquireWakeLock()
            handler.postDelayed(this, 60_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Prefs.init(this)
        engine = TrackingEngine(this)
        ensureChannel()
        acquireWakeLock()
        TrackingHub.setMode(Prefs.mode())
        TrackingHub.setEnabled(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                // 尊重 TrackingController.pause(minutes) 写入的时长，不要再硬编码覆盖成 30 分钟
                val until = Prefs.pausedUntil.takeIf { it > System.currentTimeMillis() }
                    ?: (System.currentTimeMillis() + 30 * 60 * 1000L)
                Prefs.pausedUntil = until
                TrackingHub.setPaused(until)
                TrackingHub.setActivity(TrackActivity.PAUSED)
                refreshNotification(force = true)
                return START_STICKY
            }
            ACTION_RESUME -> {
                Prefs.pausedUntil = 0L
                TrackingHub.setPaused(0L)
                TrackingHub.setActivity(TrackActivity.MOVING)
                refreshNotification(force = true)
                return START_STICKY
            }
        }

        val started = startForegroundSafely()
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        startLocationUpdates()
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
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.notif_channel_tracking_desc)
            setShowBadge(false)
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
            true
        } catch (t: Throwable) {
            // 没有定位/前台服务权限时直接退出，交由设置页引导用户授权
            TrackingHub.reset()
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
            .setPriority(NotificationCompat.PRIORITY_MIN)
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
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        listener = callback

        val mode = Prefs.mode()
        val (intervalMillis, minDistance) = when (mode) {
            TrackingMode.PRECISE -> 1_000L to 5f
            TrackingMode.BALANCED -> 5_000L to 20f
            TrackingMode.BATTERY -> 600_000L to 100f
        }

        // 先拿一次最后已知位置，避免长时间空白
        runCatching {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            val best = providers
                .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                .maxByOrNull { it.time }
            if (best != null) callback.onLocationChanged(best)
        }

        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            val enabled = runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
            if (!enabled) continue
            if (mode != TrackingMode.PRECISE && provider == LocationManager.NETWORK_PROVIDER && mode == TrackingMode.BALANCED) {
                // 均衡模式只用 GPS，省电靠降频
                continue
            }
            runCatching {
                manager.requestLocationUpdates(provider, intervalMillis, minDistance, callback, Looper.getMainLooper())
            }
        }
    }

    private fun stopLocationUpdates() {
        val manager = locationManager ?: return
        val callback = listener ?: return
        runCatching { manager.removeUpdates(callback) }
        listener = null
    }

    // ------------------------------------------------------------ 其他

    private fun acquireWakeLock() {
        runCatching {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "waytrace:tracking")
            lock.setReferenceCounted(false)
            lock.acquire()  // 无限期，由 tickRunnable 检查并续期
            wakeLock = lock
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
        const val CHANNEL_ID = "waytrace_tracking"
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
            val intent = Intent(context, LocationTrackingService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
            runCatching { context.stopService(Intent(context, LocationTrackingService::class.java)) }
        }
    }
}
