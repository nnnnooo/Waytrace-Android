package com.waytrace.android.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.MustSeeCatalog
import com.waytrace.android.data.MustSeePlace
import com.waytrace.android.data.MustSeeStore
import com.waytrace.android.data.Store
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

private data class BoardingPass(
    val id: String,
    val name: String,
    val region: String,
    val lat: Double,
    val lon: Double,
    val date: Long,
    val mood: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("region", region)
        .put("lat", lat).put("lon", lon).put("date", date).put("mood", mood)

    companion object {
        fun fromJson(o: JSONObject) = BoardingPass(
            id = o.optString("id"),
            name = o.optString("name"),
            region = o.optString("region"),
            lat = o.optDouble("lat"),
            lon = o.optDouble("lon"),
            date = o.optLong("date"),
            mood = o.optString("mood")
        )
    }
}

/**
 * 旅行盲盒：与 iOS BlindBoxView 的结构一致——问候 / 包裹 / 选择器 / 登机牌 / 已存登机牌。
 */
@Composable
fun BlindBoxScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hours = listOf("周末", "小长假", "说走就走", "慢慢走")
    val moods = listOf("自然", "人文", "海边", "山野", "城市")
    var time by remember { mutableStateOf(hours[0]) }
    var mood by remember { mutableStateOf(moods[0]) }
    var unvisitedOnly by remember { mutableStateOf(true) }
    var opened by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<MustSeePlace?>(null) }
    var saved by remember { mutableStateOf(loadBoardingPasses()) }

    val candidates = remember(time, mood, unvisitedOnly) {
        val visited = if (unvisitedOnly) {
            MustSeeStore.visitedMap(
                MustSeeCatalog.china + MustSeeCatalog.world,
                Store.allStays()
            ).keys
        } else emptySet()
        val catalog = MustSeeCatalog.china + MustSeeCatalog.world
        val filtered = catalog.filter { it.id !in visited && matchesMood(it, mood) }
        (filtered.ifEmpty { catalog.filter { it.id !in visited } }).ifEmpty { catalog }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF070B18), Color(0xFF111C35), Color(0xFF1B2B4A))))
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 16.dp, 16.dp, 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("‹", color = Color.White, fontSize = 30.sp, modifier = Modifier.clickable { onBack() })
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("旅行盲盒", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(greeting(), color = Color.White.copy(0.6f), fontSize = 12.sp)
                    }
                }
            }

            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF9B6A3C), Color(0xFFD8B27A), Color(0xFF8A5A31))))
                        .clickable {
                            picked = candidates[Random.nextInt(candidates.size)]
                            opened = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🎁", fontSize = 66.sp)
                        Spacer(Modifier.height(12.dp))
                        Text(if (opened) "再拆一个" else "长按或轻点拆开", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        if (opened) {
                            Spacer(Modifier.height(4.dp))
                            Text(picked?.name ?: "", color = Color.White.copy(0.85f), fontSize = 13.sp)
                        }
                    }
                }
            }

            item {
                StarSection("你有多少时间") {
                    hours.forEach { StarChip(it, time == it) { time = it } }
                }
            }
            item {
                StarSection("想要什么感觉") {
                    moods.forEach { StarChip(it, mood == it) { mood = it } }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (unvisitedOnly) Color(0xFFFFD166) else Color.Transparent)
                            .clickable { unvisitedOnly = !unvisitedOnly }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("只抽你还没去过的地方", color = Color.White.copy(0.85f), fontSize = 13.sp)
                }
            }

            if (picked != null) {
                item {
                    val place = picked!!
                    val pass = BoardingPass(
                        id = place.id,
                        name = place.name,
                        region = place.region,
                        lat = place.lat,
                        lon = place.lon,
                        date = System.currentTimeMillis(),
                        mood = "$time · $mood"
                    )
                    BoardingPassCard(pass, onSave = {
                        val next = listOf(pass) + saved.filterNot { it.id == pass.id }
                        saved = next
                        Prefs.blindBoxSaved = JSONArray(next.map { it.toJson() }).toString()
                    }, onNavigate = {
                        val uri = Uri.parse("geo:${place.lat},${place.lon}?q=${Uri.encode(place.name)}")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    })
                }
            }

            item {
                Text(
                    "你的登机牌在等你 ${saved.size}",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            if (saved.isEmpty()) {
                item {
                    Text("拆开一个盲盒，把想去的地方收成登机牌。", color = Color.White.copy(0.55f), fontSize = 12.sp)
                }
            } else {
                items(saved, key = { "${it.id}-${it.date}" }) { pass ->
                    SmallBoardingPass(pass) { id ->
                        val next = saved.filterNot { "${it.id}-${it.date}" == id }
                        saved = next
                        Prefs.blindBoxSaved = JSONArray(next.map { it.toJson() }).toString()
                    }
                }
            }
        }
    }
}

private fun greeting(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        h < 6 -> "夜深了，看看远方"
        h < 12 -> "早上好，今天去哪儿"
        h < 18 -> "下午好，给自己一点期待"
        else -> "晚上好，收藏下一个目的地"
    }
}

private fun matchesMood(place: MustSeePlace, mood: String): Boolean = when (mood) {
    "自然" -> place.name.any { it in "山海湖川林原峡岛" } || place.region.any { it in "山海川云贵青新" }
    "人文" -> place.kind.emoji in listOf("🏛", "⛩", "🕌")
    "海边" -> place.name.any { it in "海岛湾滩海岸" }
    "山野" -> place.name.any { it in "山峰岭原谷林" }
    else -> place.kind.title == "城市地标"
}

@Composable
private fun StarSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, color = Color.White.copy(0.7f), fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun StarChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color(0xFFFFD166) else Color.White.copy(0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) { Text(text, color = if (selected) Color(0xFF30230C) else Color.White, fontSize = 12.sp) }
}

@Composable
private fun BoardingPassCard(pass: BoardingPass, onSave: () -> Unit, onNavigate: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFF5EFE3))
            .padding(16.dp)
    ) {
        Text("WAYTRACE BOARDING PASS", color = Color(0xFF8A5A31), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(pass.name, color = Color(0xFF2A2118), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(pass.region, color = Color(0xFF6B5845), fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Row {
            Text("${TimeX.date(pass.date)} · ${pass.mood}", color = Color(0xFF6B5845), fontSize = 11.sp, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("收藏登机牌", color = Color(0xFF8A5A31), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFE9D8B8))
                    .clickable(onClick = onSave)
                    .padding(horizontal = 12.dp, vertical = 8.dp))
            Text("在地图中查看", color = Color(0xFF8A5A31), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFE9D8B8))
                    .clickable(onClick = onNavigate)
                    .padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun SmallBoardingPass(pass: BoardingPass, onDelete: (String) -> Unit) {
    val key = "${pass.id}-${pass.date}"
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(0.08f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(pass.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("${pass.region} · ${TimeX.date(pass.date)} 拆出", color = Color.White.copy(0.55f), fontSize = 11.sp)
        }
        Text("删除", color = Color.White.copy(0.5f), fontSize = 11.sp, modifier = Modifier.clickable { onDelete(key) })
    }
}

private fun loadBoardingPasses(): List<BoardingPass> = runCatching {
    val raw = Prefs.blindBoxSaved
    if (raw.isBlank()) return emptyList()
    val array = JSONArray(raw)
    (0 until array.length()).map { BoardingPass.fromJson(array.getJSONObject(it)) }
}.getOrDefault(emptyList())
