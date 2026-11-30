package com.waytrace.android

import android.app.Application
import android.content.Context
import com.waytrace.android.core.Prefs
import com.waytrace.android.data.ChinaRegionsStore
import com.waytrace.android.data.MustSeeStore
import com.waytrace.android.data.PassportStore
import com.waytrace.android.data.PlaceCategoryPrefs
import com.waytrace.android.data.Store
import com.waytrace.android.location.TrackingController
import org.osmdroid.config.Configuration

class WaytraceApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Store.init(this)
        ChinaRegionsStore.init(this)
        PlaceCategoryPrefs.init(this)
        MustSeeStore.init(this)
        PassportStore.init(this)

        // 进程冷启动时，若记录开关仍开着就把前台服务接回来
        TrackingController.ensureRunning(this)

        // osmdroid 需要在使用 MapView 前完成初始化（瓦片缓存目录 / User-Agent）
        runCatching {
            val configuration = Configuration.getInstance()
            configuration.load(this, getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
            configuration.userAgentValue = packageName
        }
    }
}
