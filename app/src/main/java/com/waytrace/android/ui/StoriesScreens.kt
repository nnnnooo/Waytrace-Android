package com.waytrace.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.waytrace.android.data.StatsEngine
import com.waytrace.android.data.Store

data class Milestone(
    val id: String,
    val emoji: String,
    val title: String,
    val detail: String,
    val progress: Float,
    val achieved: Boolean
)

/** 里程碑：与 iOS WayMilestonesDetailView 的分组徽章结构对齐。 */
@Composable
fun MilestonesScreen(onBack: () -> Unit) {
    val chunks = remember { Store.allChunks() }
    val stays = remember { Store.allStays() }
    val trips = remember { Store.trips() }
    val overall = remember { StatsEngine.overall(chunks, stays, trips) }
    val profile = remember { StatsEngine.profile(stays, chunks) }

    val groups = remember(overall, profile) {
        val groundKm = overall.groundDistance / 1000.0
        listOf(
            "足迹" to listOf(
                Milestone("country1", "🏳️", "第一个国家", "去过 1 个国家与地区", overall.countryCount / 1f, overall.countryCount >= 1),
                Milestone("country10", "🌍", "世界旅人", "去过 10 个国家与地区", overall.countryCount / 10f, overall.countryCount >= 10),
                Milestone("city10", "🏙", "城市收藏家", "去过 10 座城市", overall.cityCount / 10f, overall.cityCount >= 10),
                Milestone("day100", "📅", "百日足迹", "累计记录 100 天", overall.dayCount / 100f, overall.dayCount >= 100)
            ),
            "出行" to listOf(
                Milestone("walk100", "🥾", "百公里徒步", "步行与跑步 100 km", (groundKm * profile.walkRatio / 100.0).toFloat(), groundKm * profile.walkRatio >= 100),
                Milestone("cycle50", "🚴", "骑行五十公里", "骑行 50 km", (groundKm * profile.cycleRatio / 50.0).toFloat(), groundKm * profile.cycleRatio >= 50),
                Milestone("km1000", "🛤", "千里之行", "地面里程 1000 km", (groundKm / 1000.0).toFloat(), groundKm >= 1000),
                Milestone("trip10", "🧳", "十段旅程", "记录 10 段旅程", overall.tripCount / 10f, overall.tripCount >= 10)
            ),
            "旅途性格" to listOf(
                Milestone("night", "🌙", "夜行的散步者", "夜深时也在路上", profile.nightRatio / 0.25f, profile.nightRatio >= 0.25f),
                Milestone("explorer", "🧭", "好奇的探索者", "近三个月常有新城市", profile.newPlaceRatio / 0.4f, profile.newPlaceRatio >= 0.4f),
                Milestone("home", "🏠", "恋家的人", "常常回到熟悉的地方", profile.homeRatio / 0.55f, profile.homeRatio >= 0.55f)
            )
        )
    }
    val achieved = groups.sumOf { group -> group.second.count { it.achieved } }
    val total = groups.sumOf { it.second.size }
    var selected by remember { mutableStateOf<Milestone?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader("里程碑", "最近获得 / $achieved of $total", onBack = onBack)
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
        groups.forEach { (name, list) ->
            item { SectionHeader(name) }
            items(list, key = { it.id }) { badge ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { selected = badge }
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (badge.achieved) badge.emoji else "🔒", fontSize = 24.sp)
                        Spacer(Modifier.width(10.dp))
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
            title = { Text("${badge.emoji} ${badge.title}") },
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
    val chunks = remember { Store.allChunks() }
    val stays = remember { Store.allStays() }
    val profile = remember { StatsEngine.profile(stays, chunks) }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenHeader("旅人画像", "你的过去一年", onBack = onBack)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF1C2B4A), Color(0xFF40688F))))
                    .padding(18.dp)
            ) {
                Text(profile.emoji, fontSize = 36.sp)
                Spacer(Modifier.height(8.dp))
                Text(profile.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(profile.summary, color = Color.White.copy(0.75f), fontSize = 12.sp)
            }
        }
        item { SectionHeader("性格特质") }
        items(profile.traits, key = { it.title }) { trait ->
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.padding(12.dp)) {
                    Text(trait.emoji, fontSize = 20.sp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("${trait.title} · ${trait.detail}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        item { SectionHeader("过去一年") }
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(14.dp)) {
                    RatioRow("夜间出行", profile.nightRatio)
                    RatioRow("清晨出发", profile.earlyRatio)
                    RatioRow("步行", profile.walkRatio)
                    RatioRow("骑行", profile.cycleRatio)
                    RatioRow("乘车", profile.autoRatio)
                    RatioRow("新地点", profile.newPlaceRatio)
                    RatioRow("在家", profile.homeRatio)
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
