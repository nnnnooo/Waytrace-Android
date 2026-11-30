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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.MovementMode
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.PassportStore
import com.waytrace.android.data.Store
import com.waytrace.android.data.WorldStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/** 年度足迹：iOS YearReportView 的 8 页故事，改为可前后翻页的深色全屏页。 */
@Composable
fun YearReportScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    val years = remember {
        val cal = Calendar.getInstance()
        val nowYear = cal.get(Calendar.YEAR)
        (nowYear downTo nowYear - 12).toList()
    }
    var year by remember { mutableStateOf(years.first()) }
    var page by remember { mutableStateOf(0) }
    var report by remember { mutableStateOf<ReportData?>(null) }

    LaunchedEffect(year, revision) {
        report = withContext(Dispatchers.IO) {
            val allStays = Store.allStays()
            val allChunks = Store.allChunks()
            val stays = allStays.filter { TimeX.year(it.arrival) == year }
            val chunks = allChunks.filter { TimeX.year(it.startDate) == year }
            val ground = chunks.filter { it.mode != MovementMode.FLYING }.sumOf { it.distance }
            val fly = chunks.filter { it.mode == MovementMode.FLYING }.sumOf { it.distance }
            val byDay = chunks.groupBy { TimeX.dayStart(it.startDate) }
            val longestDay = byDay.maxByOrNull { (_, list) -> list.sumOf { it.distance } }
            val passport = PassportStore.build(stays)
            val cities = stays.mapNotNull { it.city?.takeIf { c -> c.isNotBlank() } }.toSet()
            val countries = stays.mapNotNull { it.countryCode?.takeIf { c -> c.isNotBlank() } }.toSet()
            val provinces = stays.mapNotNull { it.region?.takeIf { r -> r.isNotBlank() } }.toSet()
            val firstCountries = stays.sortedBy { it.arrival }
                .groupBy { it.countryCode ?: "" }.values.map { it.first().arrival }
            val topPlace = stays.groupBy { it.displayName }
                .filterKeys { it != "未知地点" }.maxByOrNull { it.value.size }
            ReportData(
                ground = ground,
                fly = fly,
                countries = countries.size,
                cities = cities.size,
                provinces = provinces.size,
                firstCountries = firstCountries.size,
                stamps = passport.stamps.size + passport.provinces.size + passport.cities.size,
                entryStamps = passport.entryCount,
                longestDay = longestDay?.key,
                longestDistance = longestDay?.value?.sumOf { it.distance } ?: 0.0,
                topPlace = topPlace?.key,
                topCount = topPlace?.value?.size ?: 0,
                days = WorldStats.totalDays(stays)
            )
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF070A14), Color(0xFF111A30), Color(0xFF1D2B49))))
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
                }
                Spacer(Modifier.width(4.dp))
                Text("年度足迹", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("$year", color = Color(0xFFFFD166), fontSize = 14.sp, modifier = Modifier.clickable {
                    val idx = years.indexOf(year)
                    year = years[(idx + 1) % years.size]
                    page = 0
                })
            }
            Spacer(Modifier.height(10.dp))
            Row {
                repeat(8) { i ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(3.dp)
                            .padding(end = 2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (i <= page) Color(0xFFFFD166) else Color.White.copy(0.15f))
                    )
                }
            }

            Box(Modifier.weight(1f)) {
                val data = report
                if (data == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("正在整理 $year 年度足迹…", color = Color.White.copy(0.7f), fontSize = 14.sp)
                    }
                } else {
                    when (page) {
                        0 -> ReportPage("我的年度足迹", "$year，你走过的每一步都在这里。", "向右翻页查看")
                        1 -> ReportPage(
                            "这一年你移动了",
                            "${formatKm(data.ground)} 公里",
                            "地面 ${formatKm(data.ground)} km · 飞行 ${formatKm(data.fly)} km · 记录 ${data.days} 天"
                        )
                        2 -> ReportPage(
                            "这一年去过",
                            "${data.countries} 个国家 · ${data.cities} 座城市",
                            "${data.provinces} 个省份 · 新国家 ${data.firstCountries} 个"
                        )
                        3 -> ReportPage(
                            "今年的护照",
                            "${data.stamps} 枚印章",
                            "入境章 ${data.entryStamps} 枚 · 省印与城市章自动盖上"
                        )
                        4 -> ReportPage(
                            "移动最远的一天",
                            data.longestDay?.let { TimeX.date(it) } ?: "还没有记录",
                            "这一天走了 ${formatKm(data.longestDistance)} 公里"
                        )
                        5 -> ReportPage(
                            "除了家，你最常去",
                            data.topPlace ?: "还没有常去的地方",
                            "这一年在那里留下了 ${data.topCount} 次停留"
                        )
                        6 -> ReportPage(
                            "这一年留下的画面",
                            "${data.days} 天有足迹",
                            "带位置的照片可以在「足迹 → 相册导入」里补进来"
                        )
                        7 -> ReportPage(
                            "分享年度足迹",
                            "$year · ${formatKm(data.ground)} km",
                            "把这一页分享给朋友，或留给自己。"
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Surface(shape = RoundedCornerShape(18.dp), color = Color.White.copy(0.12f), onClick = {
                    page = (page - 1).coerceAtLeast(0)
                }) { Text("上一页", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFFFFD166), onClick = {
                    page = if (page >= 7) 0 else page + 1
                }) { Text(if (page >= 7) "回到封面" else "下一页", color = Color(0xFF2A2118), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            }
        }
    }
}

private data class ReportData(
    val ground: Double,
    val fly: Double,
    val countries: Int,
    val cities: Int,
    val provinces: Int,
    val firstCountries: Int,
    val stamps: Int,
    val entryStamps: Int,
    val longestDay: Long?,
    val longestDistance: Double,
    val topPlace: String?,
    val topCount: Int,
    val days: Int
)

@Composable
private fun ReportPage(title: String, hero: String, detail: String) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = Color.White.copy(0.65f), fontSize = 15.sp)
        Spacer(Modifier.height(18.dp))
        Text(
            hero,
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(detail, color = Color.White.copy(0.7f), fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

private fun formatKm(meters: Double): String =
    String.format(java.util.Locale.CHINA, "%.1f", meters / 1000.0)
