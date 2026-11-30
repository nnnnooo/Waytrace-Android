package com.waytrace.android.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import com.waytrace.android.data.PhotoMatcher
import com.waytrace.android.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect

/**
 * 相册导入：与 iOS PhotoImportSheet 一致，只读取本机照片的时间与 GPS，
 * 把带坐标的旧照片补成停留记录，照片本身不上传。
 */
@Composable
fun PhotoImportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(PhotoMatcher.hasPermission(context)) }
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(0) }
    var imported by remember { mutableStateOf(0) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader(title = "相册导入", subtitle = "从照片里找回带位置的旧足迹", onBack = onBack) }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialThemeColorSurface())
                    .padding(16.dp)
            ) {
                Text("只在本地读取", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "仅读取照片和视频的拍摄时间与 GPS 坐标，用来补全旧足迹。照片本身不会上传。",
                    fontSize = 12.sp,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            if (!hasPermission) {
                Button(onClick = { launcher.launch(PhotoMatcher.requiredPermission()) }, modifier = Modifier.fillMaxWidth()) {
                    Text("允许读取相册")
                }
            } else {
                Button(
                    onClick = {
                        scanning = true
                        Toast.makeText(context, "开始扫描照片…", Toast.LENGTH_SHORT).show()
                    },
                    enabled = !scanning,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (scanning) "正在扫描…" else "扫描并导入相册足迹") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoPill("扫描照片", "$scanned", Modifier.weight(1f))
                InfoPill("新增足迹", "$imported", Modifier.weight(1f))
            }
        }
        item {
            Text(
                "没有相册读取权限时，请到系统设置里允许「照片」访问；导入过程只写本机数据库。",
                fontSize = 11.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (scanning && hasPermission) {
        LaunchedEffect(Unit) {
            val result = withContext(Dispatchers.Default) {
                val photos = PhotoMatcher.loadIndex(context, 0L, System.currentTimeMillis())
                val existing = Store.allStays()
                var added = 0
                for (photo in photos) {
                    val lat = photo.lat ?: continue
                    val lon = photo.lon ?: continue
                    val point = LatLng(lat, lon)
                    val duplicate = existing.any { stay ->
                        kotlin.math.abs(stay.arrival - photo.date) <= 86_400_000L &&
                            Geo.distance(point, LatLng(stay.lat, stay.lon)) <= 200.0
                    }
                    if (duplicate) continue
                    var stay = Store.newStay(photo.date, lat, lon, 1)
                    stay = Store.applyKnownName(stay)
                    Store.saveStay(stay)
                    added++
                }
                photos.size to added
            }
            scanned = result.first
            imported = result.second
            scanning = false
            Toast.makeText(context, "扫描完成：新增 $imported 个足迹", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun MaterialThemeColorSurface() = androidx.compose.material3.MaterialTheme.colorScheme.surface

@Composable
private fun InfoPill(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 11.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
