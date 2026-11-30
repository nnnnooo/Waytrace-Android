package com.waytrace.android.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.BorderStampRecord
import com.waytrace.android.data.CountryNames
import com.waytrace.android.data.PassportData
import com.waytrace.android.data.PassportSet
import com.waytrace.android.data.PassportStamp
import com.waytrace.android.data.PassportStampKind
import com.waytrace.android.data.PassportStore
import com.waytrace.android.data.PassportTheme
import com.waytrace.android.data.ProvinceSeal
import com.waytrace.android.data.Store
import com.waytrace.android.data.VisaRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.UUID

private enum class PassportTab(val title: String) {
    BORDER("出入境"), PROVINCE("省级印章"), CITY("城市纪念章"), SETS("套章"), VISA("签证与证件")
}

@Composable
fun PassportScreen(onBack: () -> Unit, onOpenVisaWallet: () -> Unit = {}) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    val passportRevision by PassportStore.revision.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var data by remember { mutableStateOf<PassportData?>(null) }
    var tab by remember { mutableStateOf(PassportTab.BORDER) }
    var theme by remember { mutableStateOf(PassportStore.theme()) }
    var detail by remember { mutableStateOf<PassportStamp?>(null) }
    var showManual by remember { mutableStateOf(false) }
    var showVisaEditor by remember { mutableStateOf<VisaRecord?>(null) }

    LaunchedEffect(revision, passportRevision) {
        data = withContext(Dispatchers.Default) { PassportStore.build(Store.allStays()) }
        theme = PassportStore.theme()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                title = "护照与印章",
                subtitle = "每一段国境线，都盖一枚章",
                onBack = onBack,
                trailing = { TextButton(onClick = onOpenVisaWallet) { Text("签证夹") } }
            )
        }

        item {
            PassportCover(
                theme = theme,
                name = Prefs.profileName.ifBlank { "漫迹旅行者" },
                subtitle = Prefs.profileSubtitle.ifBlank { "把走过的路收进一本护照" },
                home = data?.homeCountry ?: "CN",
                countryCount = data?.countryCount ?: 0,
                entryCount = data?.entryCount ?: 0
            )
        }

        item {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PassportTheme.entries.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(item.leather),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        onClick = {
                            PassportStore.setTheme(item)
                            theme = item
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                item.title,
                                color = Color(item.foil),
                                fontSize = 11.sp,
                                fontWeight = if (theme == item) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                MetricPair("国家", "${data?.countryCount ?: 0}", Modifier.weight(1f))
                MetricPair("出入境", "${data?.entryCount ?: 0}", Modifier.weight(1f))
                MetricPair("省级", "${data?.provinces?.size ?: 0}", Modifier.weight(1f))
                MetricPair("城市", "${data?.cities?.size ?: 0}", Modifier.weight(1f))
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PassportTab.entries.forEach { item ->
                    FlowChip(item.title, tab == item, Modifier.weight(1f)) { tab = item }
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }

        when (tab) {
            PassportTab.BORDER -> {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("出入境章", "${data?.stamps?.size ?: 0} 枚", onTrailing = { showManual = true })
                        TextButton(onClick = { showManual = true }) { Text("补录") }
                    }
                }
                val stamps = data?.stamps ?: emptyList()
                if (stamps.isEmpty()) {
                    item {
                        EmptyHint(
                            emoji = "🛂",
                            title = "还没有出入境记录",
                            detail = "当停留的国家与常住国不同时，这里会自动生成入境与出境章。"
                        )
                    }
                }
                items(stamps.chunked(2)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                        row.forEach { stamp ->
                            BorderStampView(stamp, Modifier.weight(1f)) { detail = stamp }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (PassportStore.hiddenCount() > 0) {
                    item {
                        TextButton(onClick = { PassportStore.restoreHidden() }) {
                            Text("恢复已隐藏的 ${PassportStore.hiddenCount()} 枚印章")
                        }
                    }
                }
            }

            PassportTab.PROVINCE -> {
                item { SectionTitle("中国 34 省朱砂印", "${data?.provinces?.size ?: 0} / 34") }
                val provinces = data?.provinces ?: emptyList()
                if (provinces.isEmpty()) {
                    item { EmptyHint("🀄", "还没有省级印章", "在国内停留并识别到省份后，会自动刻一枚朱砂印。") }
                }
                items(provinces.chunked(3)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                        row.forEach { seal -> ProvinceSealView(seal, Modifier.weight(1f)) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                item { MissingProvinces(data?.provinces ?: emptyList()) }
            }

            PassportTab.CITY -> {
                item { SectionTitle("城市纪念章", "${data?.cities?.size ?: 0} 座") }
                val cities = data?.cities ?: emptyList()
                if (cities.isEmpty()) {
                    item { EmptyHint("🏙", "还没有城市纪念章", "每到一个新城市，就会得到一枚刻着城市名的纪念章。") }
                }
                items(cities.chunked(2)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                        row.forEach { stamp -> CityStampView(stamp, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            PassportTab.SETS -> {
                item { SectionTitle("套章进度", "${data?.sets?.count { it.complete } ?: 0} 套完成") }
                val sets = data?.sets ?: emptyList()
                items(sets, key = { it.id }) { set -> SetCard(set) }
            }

            PassportTab.VISA -> {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("签证与证件", "${PassportStore.visas().size} 份")
                        TextButton(onClick = { showVisaEditor = VisaRecord.create() }) { Text("添加") }
                    }
                }
                val visas = PassportStore.visas()
                if (visas.isEmpty()) {
                    item { EmptyHint("🛂", "还没有签证记录", "把护照、签证、电子签的到期日记下来，出行前不再手忙脚乱。") }
                }
                items(visas, key = { it.id }) { visa ->
                    VisaCard(visa, onEdit = { showVisaEditor = visa }, onDelete = { PassportStore.deleteVisa(visa.id) })
                }
            }
        }
    }

    detail?.let { stamp ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(stamp.title) },
            text = {
                Column {
                    Text("${if (stamp.kind == PassportStampKind.ENTRY) "入境" else "出境"} · ${TimeX.date(stamp.date)}")
                    if (stamp.subtitle.isNotBlank()) Text("口岸 / 城市：${stamp.subtitle}")
                    if (stamp.days > 0) Text("停留：${stamp.days} 天")
                    Text(if (stamp.byAir) "方式：航空" else "方式：陆路 / 海路")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    PassportStore.hideAutoStamp(stamp.id, true)
                    detail = null
                }) { Text("隐藏此章", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { detail = null }) { Text("关闭") } }
        )
    }

    if (showManual) {
        ManualStampDialog(
            onDismiss = { showManual = false },
            onSave = { record ->
                PassportStore.addManualStamp(record)
                showManual = false
            }
        )
    }

    showVisaEditor?.let { record ->
        VisaEditorDialog(
            record = record,
            onDismiss = { showVisaEditor = null },
            onSave = {
                PassportStore.saveVisa(it)
                showVisaEditor = null
            }
        )
    }
}

@Composable
private fun PassportCover(
    theme: PassportTheme,
    name: String,
    subtitle: String,
    home: String,
    countryCount: Int,
    entryCount: Int
) {
    val measurer = rememberTextMeasurer()
    Box(
        Modifier
            .fillMaxWidth()
            .height(196.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(theme.leather), Color(theme.leather).copy(alpha = 0.82f), Color(theme.leather))
                )
            )
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val foil = Color(theme.foil)
            // 烫金细边框
            drawRoundRect(
                color = foil.copy(alpha = 0.55f),
                topLeft = Offset(14.dp.toPx(), 14.dp.toPx()),
                size = Size(size.width - 28.dp.toPx(), size.height - 28.dp.toPx()),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(1.4.dp.toPx())
            )
            // 防伪底纹
            val step = 12.dp.toPx()
            var x = 14.dp.toPx()
            while (x < size.width - 14.dp.toPx()) {
                drawLine(
                    color = foil.copy(alpha = 0.10f),
                    start = Offset(x, 24.dp.toPx()),
                    end = Offset(x + 26.dp.toPx(), size.height - 24.dp.toPx()),
                    strokeWidth = 0.8.dp.toPx()
                )
                x += step
            }
            // 地球徽记
            val cx = size.width / 2
            val cy = 68.dp.toPx()
            drawCircle(foil.copy(alpha = 0.9f), radius = 22.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.6.dp.toPx()))
            drawCircle(foil.copy(alpha = 0.55f), radius = 22.dp.toPx(), center = Offset(cx, cy), style = Stroke(0.8.dp.toPx()))
            drawLine(foil.copy(alpha = 0.6f), Offset(cx - 22.dp.toPx(), cy), Offset(cx + 22.dp.toPx(), cy), 1.dp.toPx())
            drawOval(
                foil.copy(alpha = 0.6f),
                topLeft = Offset(cx - 10.dp.toPx(), cy - 22.dp.toPx()),
                size = Size(20.dp.toPx(), 44.dp.toPx()),
                style = Stroke(0.9.dp.toPx())
            )
            drawLine(foil.copy(alpha = 0.7f), Offset(cx - 30.dp.toPx(), cy + 34.dp.toPx()), Offset(cx + 30.dp.toPx(), cy + 34.dp.toPx()), 0.9.dp.toPx())
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = 104.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "TRAVEL DOCUMENT",
                color = Color(theme.foil).copy(alpha = 0.9f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                name,
                color = Color(theme.foil),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(subtitle, color = Color(theme.foil).copy(alpha = 0.75f), fontSize = 10.sp, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            Text(
                "${CountryNames.name(home)} · $countryCount 国 · $entryCount 次出入境",
                color = Color(theme.foil).copy(alpha = 0.8f),
                fontSize = 10.sp
            )
        }
    }
}

// ------------------------------------------------------------ Canvas 印章

@Composable
private fun BorderStampView(stamp: PassportStamp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val measurer = rememberTextMeasurer()
    val ink = if (stamp.kind == PassportStampKind.ENTRY) Color(0xFF24527E) else Color(0xFF9A2F2F)
    val angle = if (stamp.byAir) -5f else 4f
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFF8F5EC),
        onClick = onClick
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(104.dp)
                .rotate(angle)
                .padding(8.dp)
        ) {
            val corner = CornerRadius(9.dp.toPx(), 9.dp.toPx())
            val w = size.width
            val h = size.height
            drawRoundRect(ink.copy(alpha = 0.82f), Offset.Zero, Size(w, h), corner, style = Stroke(2.6.dp.toPx()))
            drawRoundRect(
                ink.copy(alpha = 0.45f),
                Offset(4.dp.toPx(), 4.dp.toPx()),
                Size(w - 8.dp.toPx(), h - 8.dp.toPx()),
                corner,
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)))
            )
            // 顶部行：入境/出境 + 航空
            drawTextCentered(
                measurer, if (stamp.kind == PassportStampKind.ENTRY) "入 境" else "出 境",
                9.dp.toPx(), ink, 8.sp, true
            )
            drawTextCentered(measurer, stamp.title, h * 0.40f, ink, 15.sp, true)
            if (stamp.subtitle.isNotBlank()) {
                drawTextCentered(measurer, stamp.subtitle, h * 0.62f, ink.copy(alpha = 0.9f), 9.sp, false)
            }
            drawTextCentered(measurer, TimeX.date(stamp.date), h * 0.80f, ink.copy(alpha = 0.9f), 9.sp, false)
            if (stamp.byAir) {
                drawText(measurer, "✈", Offset(w - 22.dp.toPx(), 6.dp.toPx()), TextStyle(fontSize = 11.sp, color = ink))
            }
            drawLine(ink.copy(alpha = 0.5f), Offset(w * 0.22f, h * 0.30f), Offset(w * 0.78f, h * 0.30f), 1.dp.toPx())
        }
    }
}

private fun DrawScope.drawTextCentered(
    measurer: TextMeasurer,
    text: String,
    y: Float,
    color: Color,
    size: androidx.compose.ui.unit.TextUnit,
    bold: Boolean
) {
    val layout = measurer.measure(
        text = text,
        style = TextStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    )
    drawText(layout, topLeft = Offset((this.size.width - layout.size.width) / 2f, y))
}

@Composable
private fun ProvinceSealView(seal: ProvinceSeal, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val cinnabar = Color(0xFFB03A2E)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(86.dp)) {
            val inset = 5.dp.toPx()
            drawRoundRect(
                cinnabar.copy(alpha = 0.9f),
                Offset(inset, inset),
                Size(size.width - inset * 2, size.height - inset * 2),
                CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                style = Stroke(4.5.dp.toPx())
            )
            drawRoundRect(
                cinnabar.copy(alpha = 0.55f),
                Offset(inset + 4.dp.toPx(), inset + 4.dp.toPx()),
                Size(size.width - (inset + 4.dp.toPx()) * 2, size.height - (inset + 4.dp.toPx()) * 2),
                CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(1.dp.toPx())
            )
            drawTextCentered(measurer, seal.short, size.height * 0.36f, cinnabar, 30.sp, true)
            val shortName = seal.name
                .replace("维吾尔自治区", "")
                .replace("壮族自治区", "")
                .replace("回族自治区", "")
                .replace("特别行政区", "")
                .replace("自治区", "")
                .replace("省", "")
                .replace("市", "")
            drawTextCentered(measurer, shortName.take(4), size.height * 0.68f, cinnabar.copy(alpha = 0.9f), 8.sp, true)
        }
        Text("${seal.visits} 次", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CityStampView(stamp: PassportStamp, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val ink = Color(0xFF4A5A4A)
    val angle = ((stamp.title.hashCode() % 9) - 4).toFloat()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(108.dp)
                .rotate(angle)
        ) {
            drawCircle(ink.copy(alpha = 0.72f), radius = size.minDimension / 2 - 3.dp.toPx(), style = Stroke(2.4.dp.toPx()))
            drawCircle(ink.copy(alpha = 0.4f), radius = size.minDimension / 2 - 8.dp.toPx(), style = Stroke(0.9.dp.toPx()))
            drawTextCentered(measurer, stamp.title.take(5), size.height * 0.33f, ink, 14.sp, true)
            drawTextCentered(measurer, stamp.subtitle.take(8), size.height * 0.50f, ink.copy(alpha = 0.9f), 8.sp, false)
            drawTextCentered(measurer, TimeX.date(stamp.date), size.height * 0.63f, ink.copy(alpha = 0.9f), 8.sp, false)
            drawLine(ink.copy(alpha = 0.5f), Offset(size.width * 0.24f, size.height * 0.58f), Offset(size.width * 0.76f, size.height * 0.58f), 0.8.dp.toPx())
        }
        Text("${stamp.count} 次到访", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SetCard(set: PassportSet) {
    val measurer = rememberTextMeasurer()
    WayCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(46.dp)) {
                    val ink = if (set.complete) Color(0xFFB03A2E) else Color(0xFF5B6270)
                    drawCircle(ink.copy(alpha = 0.18f), radius = size.minDimension / 2 - 3.dp.toPx())
                    drawArc(
                        color = ink,
                        startAngle = -90f,
                        sweepAngle = 360f * set.progress,
                        useCenter = false,
                        style = Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
                        topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                        size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx())
                    )
                    drawTextCentered(
                        measurer,
                        "${set.visited.size}",
                        size.height * 0.32f,
                        ink,
                        13.sp,
                        true
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(set.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (set.complete) "已集齐" else "${set.visited.size}/${set.members.size}",
                        fontSize = 11.sp,
                        color = if (set.complete) Color(0xFF34C759) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(set.progress)
                        .height(6.dp)
                        .background(if (set.complete) Color(0xFF34C759) else MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                set.members.joinToString(" · ") { if (it in set.visited) "✓$it" else it },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun MissingProvinces(visited: List<ProvinceSeal>) {
    val names = visited.map { it.name }.toSet()
    val missing = com.waytrace.android.data.ProvinceCatalog.all.map { it.name }.filter { it !in names }
    if (missing.isEmpty()) return
    Column(Modifier.padding(top = 14.dp)) {
        Text("还没去过", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Text(
            missing.joinToString("、") { it.replace("省", "").replace("市", "").replace("特别行政区", "").replace("自治区", "") },
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun VisaCard(visa: VisaRecord, onEdit: () -> Unit, onDelete: () -> Unit) {
    val daysLeft = ((visa.expiryDate - System.currentTimeMillis()) / 86_400_000L).toInt()
    WayCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(StatsEngineFlag(visa.countryCode), fontSize = 20.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${visa.countryName.ifBlank { CountryNames.name(visa.countryCode) }} · ${visa.kindTitle}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${visa.entries} · 到期 ${TimeX.date(visa.expiryDate)}" +
                        when {
                            daysLeft < 0 -> " · 已过期"
                            daysLeft <= 90 -> " · 还剩 $daysLeft 天"
                            else -> ""
                        },
                    fontSize = 11.sp,
                    color = when {
                        daysLeft < 0 -> MaterialTheme.colorScheme.error
                        daysLeft <= 30 -> Color(0xFFFF9500)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            TextButton(onClick = onDelete) { Text("删除", fontSize = 11.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
    Spacer(Modifier.height(8.dp))
}

private fun StatsEngineFlag(code: String): String {
    val upper = code.uppercase()
    if (upper.length != 2) return "🌐"
    val first = 0x1F1E6 - 'A'.code + upper[0].code
    val second = 0x1F1E6 - 'A'.code + upper[1].code
    return if (first in 0x1F1E6..0x1F1FF && second in 0x1F1E6..0x1F1FF) {
        String(Character.toChars(first)) + String(Character.toChars(second))
    } else "🌐"
}

@Composable
private fun ManualStampDialog(onDismiss: () -> Unit, onSave: (BorderStampRecord) -> Unit) {
    val context = LocalContext.current
    var isEntry by remember { mutableStateOf(true) }
    var code by remember { mutableStateOf("JP") }
    var port by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(System.currentTimeMillis()) }
    var byAir by remember { mutableStateOf(true) }
    var days by remember { mutableStateOf("7") }

    fun pickDate() {
        val cal = Calendar.getInstance().apply { timeInMillis = date }
        DatePickerDialog(
            context,
            { _, y, m, d ->
                date = Calendar.getInstance().apply {
                    timeInMillis = date
                    set(Calendar.YEAR, y)
                    set(Calendar.MONTH, m)
                    set(Calendar.DAY_OF_MONTH, d)
                }.timeInMillis
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("补录出入境章") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowChip("入境", isEntry) { isEntry = true }
                    FlowChip("出境", !isEntry) { isEntry = false }
                    FlowChip("航空", byAir) { byAir = !byAir }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(code, { code = it.uppercase().take(2) }, label = { Text("国家代码（ISO-2）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(port, { port = it }, label = { Text("口岸 / 城市") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(days, { days = it.filter { c -> c.isDigit() } }, label = { Text("停留天数（出境时）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { pickDate() }, modifier = Modifier.fillMaxWidth()) {
                    Text("日期：${TimeX.date(date)}")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (code.length == 2) {
                    onSave(
                        BorderStampRecord(
                            id = UUID.randomUUID().toString().uppercase(),
                            isEntry = isEntry,
                            countryCode = code,
                            date = date,
                            port = port,
                            byAir = byAir,
                            days = days.toIntOrNull() ?: 0
                        )
                    )
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun VisaEditorDialog(record: VisaRecord, onDismiss: () -> Unit, onSave: (VisaRecord) -> Unit) {
    val context = LocalContext.current
    var country by remember { mutableStateOf(record.countryName) }
    var code by remember { mutableStateOf(record.countryCode) }
    var type by remember { mutableStateOf(record.visaType) }
    var number by remember { mutableStateOf(record.visaNumber) }
    var entries by remember { mutableStateOf(record.entries) }
    var expiry by remember { mutableStateOf(record.expiryDate) }
    var kind by remember { mutableStateOf(record.kind) }
    var notes by remember { mutableStateOf(record.notes) }

    fun pickExpiry() {
        val cal = Calendar.getInstance().apply { timeInMillis = expiry }
        DatePickerDialog(
            context,
            { _, y, m, d ->
                expiry = Calendar.getInstance().apply {
                    timeInMillis = expiry
                    set(Calendar.YEAR, y)
                    set(Calendar.MONTH, m)
                    set(Calendar.DAY_OF_MONTH, d)
                }.timeInMillis
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("签证 / 证件") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("passport" to "护照", "visa" to "签证", "eVisa" to "电子签").forEach { (raw, title) ->
                        FlowChip(title, kind == raw) { kind = raw }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = it.uppercase().take(2) }, label = { Text("代码") }, singleLine = true, modifier = Modifier.width(90.dp))
                    OutlinedTextField(country, { country = it }, label = { Text("国家 / 地区") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(type, { type = it }, label = { Text("类型（旅游/商务…）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(number, { number = it }, label = { Text("证件号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("一次", "两次", "多次").forEach { item ->
                        FlowChip(item, entries == item) { entries = item }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { pickExpiry() }, modifier = Modifier.fillMaxWidth()) {
                    Text("到期：${TimeX.date(expiry)}")
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(notes, { notes = it }, label = { Text("备注") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (code.length == 2) {
                    onSave(
                        record.copy(
                            kind = kind,
                            countryCode = code,
                            countryName = country,
                            visaType = type,
                            visaNumber = number,
                            entries = entries,
                            expiryDate = expiry,
                            notes = notes
                        )
                    )
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
