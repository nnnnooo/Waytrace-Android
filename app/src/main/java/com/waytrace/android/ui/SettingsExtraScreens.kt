package com.waytrace.android.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.PrivacyZone
import com.waytrace.android.data.Store
import com.waytrace.android.location.Permissions
import com.waytrace.android.location.TrackingHub
import java.util.UUID

/** 护照上的个人信息编辑（iOS ProfileEditorSheet）。 */
@Composable
fun ProfileEditorScreen(onBack: () -> Unit) {
    var name by remember { mutableStateOf(Prefs.profileName) }
    var subtitle by remember { mutableStateOf(Prefs.profileSubtitle) }
    var nationality by remember { mutableStateOf(Prefs.nationalityCode) }
    val context = LocalContext.current

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenHeader("编辑识别数据", "用于护照页判断本国与出入境章。选择「自动」时按停留最久的国家计算。", onBack = onBack)
        }
        item {
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("昵称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = subtitle, onValueChange = { subtitle = it }, label = { Text("副标题") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nationality, onValueChange = { nationality = it.uppercase() }, label = { Text("国籍（ISO-2，留空为自动）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        item {
            Button(onClick = {
                Prefs.profileName = name.trim()
                Prefs.profileSubtitle = subtitle.trim()
                Prefs.nationalityCode = nationality.trim()
                Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                onBack()
            }, modifier = Modifier.fillMaxWidth()) { Text("完成") }
        }
    }
}

/** 隐私区域：在导出时把范围内的轨迹切开，不写进 GPX。 */
@Composable
fun PrivacyZonesScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    val zones = remember(revision) { Store.privacyZones() }
    val context = LocalContext.current
    var editing by remember { mutableStateOf<PrivacyZone?>(null) }
    var name by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf(300f) }
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader(
                "隐私区域",
                "范围内的轨迹不会写入 GPX 导出；本机数据库仍保留原始记录。",
                onBack = onBack,
                trailing = {
                    TextButton(onClick = {
                        editing = PrivacyZone(UUID.randomUUID().toString(), "", 0.0, 0.0, 300.0)
                        name = ""; radius = 300f; lat = ""; lon = ""
                    }) { Text("新增") }
                }
            )
        }
        items(zones, key = { it.id }) { zone ->
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(zone.name.ifBlank { "未命名区域" }, fontWeight = FontWeight.SemiBold)
                        Text("${String.format(java.util.Locale.CHINA, "%.5f", zone.lat)}, ${String.format(java.util.Locale.CHINA, "%.5f", zone.lon)} · ${zone.radius.toInt()} m", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        editing = zone; name = zone.name; radius = zone.radius.toFloat()
                        lat = zone.lat.toString(); lon = zone.lon.toString()
                    }) { Text("编辑") }
                    TextButton(onClick = { Store.deletePrivacyZone(zone.id) }) { Text("删除") }
                }
            }
        }
        if (zones.isEmpty()) {
            item { EmptyHint("🔒", "还没有隐私区域", "家、医院等不想出现在分享轨迹里的地方，可以圈起来。") }
        }
    }

    val target = editing
    if (target != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (zones.any { it.id == target.id }) "编辑隐私区域" else "新增隐私区域") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") }, singleLine = true)
                    OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("纬度") }, singleLine = true)
                    OutlinedTextField(value = lon, onValueChange = { lon = it }, label = { Text("经度") }, singleLine = true)
                    Text("半径 ${radius.toInt()} m", fontSize = 12.sp)
                    Slider(value = radius, onValueChange = { radius = it }, valueRange = 50f..2000f)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val latitude = lat.toDoubleOrNull()
                    val longitude = lon.toDoubleOrNull()
                    if (latitude == null || longitude == null) {
                        Toast.makeText(context, "请填写有效坐标", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    Store.savePrivacyZone(
                        PrivacyZone(target.id, name.trim(), latitude, longitude, radius.toDouble())
                    )
                    editing = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } }
        )
    }
}

/** 定位与耗电诊断：iOS LocationDiagnosticsView 的状态页。 */
@Composable
fun LocationDiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val status by TrackingHub.status.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader("定位与耗电诊断", "实时状态只保存在本机，不会上传", onBack = onBack)
        }
        item {
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow("记录状态", if (status.enabled) status.activity.title else "未开启")
                    InfoRow("记录模式", status.mode.title)
                    InfoRow("定位精度", if (status.accuracy > 0) "±${status.accuracy.toInt()} m" else "等待定位")
                    InfoRow("当前速度", "${String.format(java.util.Locale.CHINA, "%.1f", status.speed)} m/s")
                    InfoRow("未成段落点", "${status.pendingPoints} 个")
                    InfoRow("最近定位", if (status.lastFixAt > 0) TimeX.timeWithSeconds(status.lastFixAt) else "—")
                    InfoRow("后台权限", if (Permissions.hasBackgroundLocation(context)) "始终允许" else "仅使用期间")
                    InfoRow("精确位置", if (Permissions.hasForegroundLocation(context)) "已授予" else "未授予")
                    InfoRow("通知权限", if (Permissions.hasNotification(context)) "已授予" else "未授予")
                    if (status.lastError.isNotBlank()) InfoRow("最近错误", status.lastError)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { com.waytrace.android.location.TrackingController.ensureRunning(context) }, modifier = Modifier.weight(1f)) {
                    Text("唤醒定位")
                }
                Button(onClick = {
                    if (Prefs.enabled) com.waytrace.android.location.TrackingController.setEnabled(context, true)
                    else Toast.makeText(context, "自动记录未开启", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(1f)) { Text("立即检测") }
            }
        }
        item {
            Text("如果划走应用后停止记录，请确认「后台位置 = 始终允许」、通知开启、电池优化已忽略，并在系统设置里允许自启动。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
