package com.waytrace.android.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PersonPinCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.data.OverallStats
import com.waytrace.android.data.StatsEngine
import com.waytrace.android.data.Store
import com.waytrace.android.data.TravellerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Milestone(
    val id: String,
    val icon: ImageVector,
    val tint: Color,
    val title: String,
    val detail: String,
    val progress: Float,
    val achieved: Boolean
)

/** 里程碑：与 iOS WayMilestonesDetailView 的分组徽章结构对齐。 */
@Composable
fun MilestonesScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var loaded by remember { mutableStateOf<Pair<OverallStats, TravellerProfile>?>(null) }

    LaunchedEffect(revision) {
        loaded = withContext(Dispatchers.IO) {
            val chunks = Store.allChunks()
            val stays = Store.allStays()
            val trips = Store.trips()
            StatsEngine.overall(chunks, stays, trips) to StatsEngine.profile(stays, chunks)
        }
    }

    val groups = remember(loaded) {
        val pair = loaded ?: return@remember emptyList()
        val (overall, profile) = pair
        val groundKm = overall.groundDistance / 1000.0
        listOf(
            "足迹" to listOf(
                Milestone("country1", Icons.Filled.Flag, Color(0xFFFF3B30), "第一个国家", "去过 1 个国家与地区", overall.countryCount / 1f, overall.countryCount >= 1),
                Milestone("country10", Icons.Filled.Public, Color(0xFF1D6FE0), "世界旅人", "去过 10 个国家与地区", overall.countryCount / 10f, overall.countryCount >= 10),
                Milestone("city10", Icons.Filled.LocationCity, Color(0xFF30B0C7), "城市收藏家", "去过 10 座城市", overall.cityCount / 10f, overall.cityCount >= 10),
                Milestone("day100", Icons.Filled.CalendarMonth, Color(0xFFFF9500), "百日足迹", "累计记录 100 天", overall.dayCount / 100f, overall.dayCount >= 100)
            ),
            "出行" to listOf(
                Milestone("walk100", Icons.Filled.Hiking, Color(0xFF34C759), "百公里徒步", "步行与跑步 100 km", (groundKm * profile.walkRatio / 100.0).toFloat(), groundKm * profile.walkRatio >= 100),
                Milestone("cycle50", Icons.Filled.DirectionsBike, Color(0xFF30B0C7), "骑行五十公里", "骑行 50 km", (groundKm * profile.cycleRatio / 50.0).toFloat(), groundKm * profile.cycleRatio >= 50),
                Milestone("km1000", Icons.Filled.Route, Color(0xFFD9820B), "千里之行", "地面里程 1000 km", (groundKm / 1000.0).toFloat(), groundKm >= 1000),
                Milestone("trip10", Icons.Filled.Luggage, Color(0xFF5856D6), "十段旅程", "记录 10 段旅程", overall.tripCount / 10f, overall.tripCount >= 10)
            ),
            "旅途性格" to listOf(
                Milestone("night", Icons.Filled.NightsStay, Color(0xFF5856D6), "夜行的散步者", "夜深时也在路上", profile.nightRatio / 0.25f, profile.nightRatio >= 0.25f),
                Milestone("explorer", Icons.Filled.Explore, Color(0xFF2E7D5B), "好奇的探索者", "近三个月常有新城市", profile.newPlaceRatio / 0.4f, profile.newPlaceRatio >= 0.4f),
                Milestone("home", Icons.Filled.Home, Color(0xFF1D6FE0), "恋家的人", "常常回到熟悉的地方", profile.homeRatio / 0.55f, profile.homeRatio >= 0.55f)
            )
        )
    }
    val achieved = groups.sumOf { group -> group.second.count { it.achieved } }
    val total = groups.sumOf { it.second.size }
    var selected by remember { mutableStateOf<Milestone?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader("里程碑", if (loaded == null) "正在计算…" else "$achieved / $total 已点亮", onBack = onBack)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF1C2B4A), Color(0xFF40688F))))
                    .padding(18.dp)
            ) {
                Text(if (achieved > 0) "最近获得" else "第一枚奖章就在前面", color = Color.White.copy(0.75f), fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text("$achieved / $total", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(
                    progress = { achieved.toFloat() / total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = Color(0xFFFFD166)
                )
            }
        }
        if (loaded == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("正在计算里程碑…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        groups.forEach { (name, list) ->
            item { SectionHeader(name) }
            items(list, key = { it.id }) { badge ->
                val iconTint = if (badge.achieved) badge.tint else MaterialTheme.colorScheme.onSurfaceVariant
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { selected = badge }
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(iconTint.copy(alpha = if (badge.achieved) 0.14f else 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (badge.achieved) badge.icon else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(badge.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(badge.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LinearProgressIndicator(
                                progress = { badge.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    selected?.let { badge ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(badge.title) },
            text = {
                Text(
                    if (badge.achieved) "这枚徽章已经点亮。${badge.detail}"
                    else "还差一点：${badge.detail}（${(badge.progress * 100).toInt()}%）"
                )
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("完成") } }
        )
    }
}

/** 旅人画像详情：iOS WayPortraitDetailSheet 的内容页。 */
@Composable
fun PortraitScreen(onBack: () -> Unit) {
    val revision by Store.revision.collectAsStateWithLifecycle()
    var profile by remember { mutableStateOf<TravellerProfile?>(null) }

    LaunchedEffect(revision) {
        profile = withContext(Dispatchers.IO) {
            val chunks = Store.allChunks()
            val stays = Store.allStays()
            StatsEngine.profile(stays, chunks)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader("旅人画像", "你的过去一年", onBack = onBack)
        }
        val data = profile
        if (data == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                    Text("正在生成画像…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF1C2B4A), Color(0xFF40688F))))
                        .padding(18.dp)
                ) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.PersonPinCircle,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(data.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(data.summary, color = Color.White.copy(0.75f), fontSize = 12.sp)
                }
            }
            item { SectionHeader("性格特质") }
            items(data.traits, key = { it.title }) { trait ->
                WayCard {
                    Column {
                        Text(trait.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(trait.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { SectionHeader("过去一年") }
            item {
                WayCard {
                    Column {
                        RatioRow("夜间出行", data.nightRatio)
                        RatioRow("清晨出发", data.earlyRatio)
                        RatioRow("步行", data.walkRatio)
                        RatioRow("骑行", data.cycleRatio)
                        RatioRow("乘车", data.autoRatio)
                        RatioRow("新地点", data.newPlaceRatio)
                        RatioRow("在家", data.homeRatio)
                    }
                }
            }
            item {
                Text(
                    "画像根据过去一年的轨迹和地点算出，只在你的手机上计算。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RatioRow(label: String, ratio: Float) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("${(ratio * 100).toInt()}%", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(
            progress = { ratio.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(0.5f).padding(start = 8.dp)
        )
    }
}
