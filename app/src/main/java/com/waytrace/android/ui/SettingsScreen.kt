package com.waytrace.android.ui

import android.Manifest
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.BuildConfig
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TrackingMode
import com.waytrace.android.data.BackupManager
import com.waytrace.android.data.Store
import com.waytrace.android.export.GpxExporter
import com.waytrace.android.location.Permissions
import com.waytrace.android.location.TrackingController
import com.waytrace.android.location.TrackingHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenCalendarExport: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenPrivacyZones: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPhotoImport: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val status by TrackingHub.status.collectAsStateWithLifecycle()

    var enabled by remember { mutableStateOf(Prefs.enabled) }
    var mode by remember { mutableStateOf(Prefs.mode()) }
    var batteryIgnored by remember { mutableStateOf(Permissions.isIgnoringBatteryOptimizations(context)) }
    var foregroundGranted by remember { mutableStateOf(Permissions.hasForegroundLocation(context)) }
    var backgroundGranted by remember { mutableStateOf(Permissions.hasBackgroundLocation(context)) }
    var notificationGranted by remember { mutableStateOf(Permissions.hasNotification(context)) }
    var calendarGranted by remember { mutableStateOf(Permissions.hasCalendar(context)) }
    var showImportDialog by remember { mutableStateOf(false) }
    var pendingMerge by remember { mutableStateOf(false) }
    var showOnThisDay by remember { mutableStateOf(Prefs.showOnThisDay) }
    var haptics by remember { mutableStateOf(Prefs.hapticsEnabled) }
    var notifyArrival by remember { mutableStateOf(Prefs.notifyNewPlace) }
    var notifyMilestone by remember { mutableStateOf(Prefs.notifyMilestone) }
    var notifyWeekly by remember { mutableStateOf(Prefs.notifyWeekly) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun refreshPermissionStates() {
        batteryIgnored = Permissions.isIgnoringBatteryOptimizations(context)
        foregroundGranted = Permissions.hasForegroundLocation(context)
        backgroundGranted = Permissions.hasBackgroundLocation(context)
        notificationGranted = Permissions.hasNotification(context)
        calendarGranted = Permissions.hasCalendar(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshPermissionStates() }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionStates()
        if (Permissions.hasForegroundLocation(context) && Prefs.enabled) {
            TrackingController.setEnabled(context, true)
        }
    }

    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshPermissionStates() }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshPermissionStates() }

    val calendarLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshPermissionStates() }

    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { BackupManager.export(context, uri) }
            toast(context, result.message)
        }
    }

    val openBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val merge = pendingMerge
        scope.launch {
            val result = withContext(Dispatchers.IO) { BackupManager.import(context, uri, merge) }
            toast(context, result.message)
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("恢复备份") },
            text = { Text("「合并」只补缺失的记录，不覆盖已有数据；「覆盖」会先清空本机全部轨迹与停留。") },
            confirmButton = {
                TextButton(onClick = {
                    showImportDialog = false
                    pendingMerge = true
                    openBackup.launch(arrayOf("*/*"))
                }) { Text("合并恢复") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showImportDialog = false
                    pendingMerge = false
                    openBackup.launch(arrayOf("*/*"))
                }) { Text("覆盖恢复") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除所有数据？") },
            text = { Text("所有轨迹、地点、旅程和隐私区域都会从这台设备永久删除。建议先导出备份。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    Store.deleteAllData()
                    toast(context, "已删除本机全部足迹数据")
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = "设置", onBack = onBack)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionCard(title = "账户") {
                    ActionRow(text = if (Prefs.profileName.isBlank()) "编辑护照个人信息" else "护照姓名：${Prefs.profileName}") {
                        onOpenProfile()
                    }
                }
            }

            item {
                SectionCard(title = "语言与触感") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("语言", fontWeight = FontWeight.Medium)
                            Text("跟随系统 / 简体中文（界面文案）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            Prefs.language = if (Prefs.language == "system") "zh" else "system"
                            toast(context, "已切换语言偏好，界面文案仍为简体中文")
                        }) { Text(if (Prefs.language == "system") "跟随系统" else "简体中文") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("触感反馈", fontWeight = FontWeight.Medium)
                            Text("切换页面与按钮时轻微震动", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = haptics, onCheckedChange = { haptics = it; Prefs.hapticsEnabled = it })
                    }
                }
            }

            item {
                SectionCard(title = "自动记录") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "开启自动记录", fontWeight = FontWeight.Medium)
                            Text(
                                text = "后台常驻前台服务，持续记录轨迹与停留",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { checked ->
                                if (checked && !Permissions.hasForegroundLocation(context)) {
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                    return@Switch
                                }
                                enabled = checked
                                TrackingController.setEnabled(context, checked)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    TrackingMode.entries.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    mode = item
                                    TrackingController.setMode(context, item)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = item.title, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (mode == item) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (Prefs.isPaused()) "已暂停，将于 ${com.waytrace.android.core.TimeX.time(Prefs.pausedUntil)} 恢复"
                            else "当前状态：${status.activity.title}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            if (Prefs.isPaused()) {
                                TrackingController.resume(context)
                            } else {
                                TrackingController.pause(context, 30)
                            }
                        }) {
                            Text(text = if (Prefs.isPaused()) "恢复" else "暂停 30 分钟")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    ActionRow(text = "定位与耗电诊断") { onOpenDiagnostics() }
                }
            }

            item {
                SectionCard(title = "权限与后台保活") {
                    PermissionRow(
                        title = "精确位置",
                        granted = foregroundGranted,
                        actionText = if (foregroundGranted) "" else "授权",
                        onAction = {
                            locationLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    )
                    PermissionRow(
                        title = "后台位置（始终允许）",
                        granted = backgroundGranted,
                        actionText = if (backgroundGranted) "" else "授权",
                        onAction = {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            } else {
                                Permissions.openAppSettings(context)
                            }
                        }
                    )
                    PermissionRow(
                        title = "通知（常驻提醒）",
                        granted = notificationGranted,
                        actionText = if (notificationGranted) "" else "授权",
                        onAction = {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                Permissions.openAppSettings(context)
                            }
                        }
                    )
                    PermissionRow(
                        title = "忽略电池优化",
                        granted = batteryIgnored,
                        actionText = if (batteryIgnored) "" else "去设置",
                        onAction = {
                            val ok = Permissions.requestIgnoreBatteryOptimizations(context)
                            if (!ok) Permissions.openAppSettings(context)
                        }
                    )
                }
            }

            item {
                SectionCard(title = "通知") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("第一次到达新地方", fontWeight = FontWeight.Medium)
                            Text("只在手机上生成通知，不经过服务器", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = notifyArrival, onCheckedChange = { notifyArrival = it; Prefs.notifyNewPlace = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("达成里程碑") }
                        Switch(checked = notifyMilestone, onCheckedChange = { notifyMilestone = it; Prefs.notifyMilestone = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("每周一回顾上周") }
                        Switch(checked = notifyWeekly, onCheckedChange = { notifyWeekly = it; Prefs.notifyWeekly = it })
                    }
                }
            }

            item {
                SectionCard(title = "照片") {
                    ActionRow(text = "从相册导入历史足迹") { onOpenPhotoImport() }
                    Text(
                        "仅在本机读取拍摄时间与 GPS；照片不会上传。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SectionCard(title = "隐私区域") {
                    ActionRow(text = "管理隐私区域") { onOpenPrivacyZones() }
                    Text(
                        "隐私区域内的轨迹会从 GPX 导出中切开。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SectionCard(title = "数据备份") {
                    Text(
                        text = "导出的 .sqlite 与 iPhone 版备份格式完全一致，可直接互相恢复。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ActionRow(text = "导出备份（.sqlite）") {
                        createBackup.launch("Waytrace16-Backup.sqlite")
                    }
                    ActionRow(text = "从备份恢复") { showImportDialog = true }
                    ActionRow(text = "导出全部轨迹（GPX）") {
                        val gpx = GpxExporter.build(
                            chunks = Store.allChunks(),
                            stays = Store.allStays(),
                            zones = Store.privacyZones(),
                            name = "Waytrace-All"
                        )
                        toast(context, shareText(context, "Waytrace-All.gpx", "application/gpx+xml", gpx, "导出全部轨迹"))
                    }
                    ActionRow(text = "删除所有数据") { showDeleteConfirm = true }
                }
            }

            item {
                SectionCard(title = "导出至日历") {
                    Text(
                        text = "完整版导出：范围选择、待导出预览、按类型写入不同日历、5 种标题格式与备注开关。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ActionRow(
                        text = if (calendarGranted) "打开完整版导出" else "授权日历并打开导出"
                    ) {
                        if (!calendarGranted) {
                            calendarLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CALENDAR,
                                    Manifest.permission.WRITE_CALENDAR
                                )
                            )
                        }
                        onOpenCalendarExport()
                    }
                }
            }

            item {
                SectionCard(title = "回忆") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "显示「那年今日」", fontWeight = FontWeight.Medium)
                            Text(
                                text = "在今天页展示往年同一天的停留卡片",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = showOnThisDay,
                            onCheckedChange = {
                                showOnThisDay = it
                                Prefs.showOnThisDay = it
                            }
                        )
                    }
                }
            }

            item {
                SectionCard(title = "关于") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = "版本", modifier = Modifier.weight(1f))
                        Text(
                            text = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "漫迹 Waytrace · 数据库与坐标（WGS-84）与 iOS 版 100% 互通。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        content()
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    actionText: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Dot(
            color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            size = 8
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (granted) {
            Text(
                text = "已授权",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            TextButton(onClick = onAction) { Text(text = actionText) }
        }
    }
}

@Composable
private fun ActionRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            text = "›",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
