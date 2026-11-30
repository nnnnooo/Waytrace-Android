package com.waytrace.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.waytrace.android.data.Store
import com.waytrace.android.location.TrackingController
import com.waytrace.android.ui.RootScreen
import com.waytrace.android.ui.theme.WaytraceTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        TrackingController.ensureRunning(this)
        setContent {
            WaytraceTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RootScreen()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 从后台回到前台：如果服务被 ROM 清掉但开关还开着，立刻补拉
        TrackingController.ensureRunning(this)
    }
}
