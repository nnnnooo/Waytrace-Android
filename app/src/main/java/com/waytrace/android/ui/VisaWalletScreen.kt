package com.waytrace.android.ui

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.CountryNames
import com.waytrace.android.data.PassportStore
import com.waytrace.android.data.VisaRecord
import java.text.SimpleDateFormat
import java.util.Locale

/** 签证夹：iOS VisaWalletView 的卡片叠放 + 手动添加/编辑/删除。 */
@Composable
fun VisaWalletScreen(onBack: () -> Unit) {
    val revision by PassportStore.revision.collectAsStateWithLifecycle()
    val visas = remember(revision) { PassportStore.visas() }
    var selected by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<VisaRecord?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader(
                "签证夹",
                "签证信息仅保存在本机，不会上传",
                onBack = onBack,
                trailing = {
                    TextButton(onClick = { editing = VisaRecord.create() }) { Text("添加") }
                }
            )
        }

        if (visas.isEmpty()) {
            item {
                EmptyHint("🛂", "还没有签证记录", "可以扫描签证页、从照片识别，或手动添加签证 / 电子签 / 护照。")
            }
        } else {
            item {
                val idx = selected.coerceIn(0, visas.lastIndex)
                VisaCardFace(visas[idx])
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { editing = visas[idx] }) { Text("编辑") }
                    TextButton(onClick = { PassportStore.deleteVisa(visas[idx].id) }) { Text("删除") }
                }
            }
            item { SectionHeader("全部证件 · ${visas.size}") }
            itemsIndexed(visas) { index, visa ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (index == selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { selected = index }
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(visa.kindTitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Text("${flagEmoji(visa.countryCode)} ${CountryNames.name(visa.countryCode)}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("剩余 ${daysLeft(visa.expiryDate)} 天", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    val target = editing
    if (target != null) {
        VisaEditDialog(
            record = target,
            onDismiss = { editing = null },
            onSave = { PassportStore.saveVisa(it); editing = null }
        )
    }
}

@Composable
private fun VisaCardFace(visa: VisaRecord) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF1D3B6F), Color(0xFF3E6AA6), Color(0xFF7AA6C8))))
            .padding(18.dp)
    ) {
        Row {
            Text(visa.kindTitle.uppercase(), color = Color.White.copy(0.7f), fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text(flagEmoji(visa.countryCode), fontSize = 22.sp)
        }
        Spacer(Modifier.height(12.dp))
        Text(CountryNames.name(visa.countryCode), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(visa.visaType.ifBlank { "旅行证件" }, color = Color.White.copy(0.75f), fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Row {
            Column(Modifier.weight(1f)) {
                Text("持照人", color = Color.White.copy(0.6f), fontSize = 10.sp)
                Text(visa.holder.ifBlank { Prefs.profileName.ifBlank { "漫迹旅行者" } }, color = Color.White, fontSize = 13.sp)
            }
            Column {
                Text("有效期至", color = Color.White.copy(0.6f), fontSize = 10.sp)
                Text(TimeX.date(visa.expiryDate), color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun VisaEditDialog(record: VisaRecord, onDismiss: () -> Unit, onSave: (VisaRecord) -> Unit) {
    var kind by remember { mutableStateOf(record.kind) }
    var code by remember { mutableStateOf(record.countryCode) }
    var name by remember { mutableStateOf(record.countryName) }
    var type by remember { mutableStateOf(record.visaType) }
    var number by remember { mutableStateOf(record.visaNumber) }
    var holder by remember { mutableStateOf(record.holder) }
    var entries by remember { mutableStateOf(record.entries) }
    var expiry by remember { mutableStateOf(TimeX.date(record.expiryDate)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (record.id.isEmpty()) "添加证件" else "编辑证件") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row {
                    listOf("visa" to "签证", "passport" to "护照", "eVisa" to "电子签").forEach { (value, label) ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (kind == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f).padding(end = 4.dp),
                            onClick = { kind = value }
                        ) {
                            Text(
                                label, fontSize = 11.sp,
                                color = if (kind == value) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 6.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
                OutlinedTextField(value = code, onValueChange = { code = it.uppercase() }, label = { Text("国家代码 ISO-2") }, singleLine = true)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("国家 / 地区") }, singleLine = true)
                OutlinedTextField(value = type, onValueChange = { type = it }, label = { Text("类型") }, singleLine = true)
                OutlinedTextField(value = number, onValueChange = { number = it }, label = { Text("证件号") }, singleLine = true)
                OutlinedTextField(value = holder, onValueChange = { holder = it }, label = { Text("持照人") }, singleLine = true)
                OutlinedTextField(value = entries, onValueChange = { entries = it }, label = { Text("入境次数") }, singleLine = true)
                OutlinedTextField(value = expiry, onValueChange = { expiry = it }, label = { Text("有效期 yyyy-MM-dd") }, singleLine = true)
                Text("识别在手机上完成，画面和照片不会保存或上传。", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).parse(expiry)?.time }.getOrNull()
                if (code.isBlank() || parsed == null) return@TextButton
                onSave(
                    record.copy(
                        id = record.id.ifBlank { java.util.UUID.randomUUID().toString().uppercase() },
                        kind = kind,
                        countryCode = code.trim().uppercase(),
                        countryName = name.trim().ifBlank { CountryNames.name(code.trim()) },
                        visaType = type.trim(),
                        visaNumber = number.trim(),
                        holder = holder.trim(),
                        entries = entries.trim().ifBlank { "多次" },
                        expiryDate = parsed,
                        addedDate = if (record.addedDate > 0) record.addedDate else System.currentTimeMillis()
                    )
                )
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private fun daysLeft(expiry: Long): Int =
    ((expiry - System.currentTimeMillis()) / 86_400_000L).toInt()
