package com.waytrace.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.CityStat
import com.waytrace.android.data.CountryNames
import com.waytrace.android.data.CountryStat
import com.waytrace.android.data.Store
import com.waytrace.android.data.WorldStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 足迹页列表维度 */
private enum class WorldListMode(val title: String) {
    COUNTRIES("国家与地区"),
    CITIES("城市")
}

/** 国家列表排序 */
private enum class WorldSort(val title: String) {
    DAYS("停留天数"),
    LATEST("最近到访"),
    EARLIEST("最早到访")
}

/**
 * 「足迹」首页：2×2 统计 + 国家/城市列表（大洲筛选、搜索、排序）。
 */
@Composable
fun WorldScreen(
    onOpenCountry: (String) -> Unit,
    onOpenCity: (String) -> Unit,
    onOpenProvince: (String) -> Unit,
    onOpenPlaces: () -> Unit,
    onOpenPassport: () -> Unit,
    onOpenMustSee: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val revision by Store.revision.collectAsStateWithLifecycle()

    var countries by remember { mutableStateOf<List<CountryStat>>(emptyList()) }
    var cities by remember { mutableStateOf<List<CityStat>>(emptyList()) }
    var totalDays by remember { mutableStateOf(0) }
    var placeCount by remember { mutableStateOf(0) }
    var provinces by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    var mode by remember { mutableStateOf(WorldListMode.COUNTRIES) }
    var continent by remember { mutableStateOf("全部") }
    var sort by remember { mutableStateOf(WorldSort.DAYS) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(revision) {
        loading = true
        val data = withContext(Dispatchers.Default) {
            val stays = Store.allStays()
            WorldData(
                countries = WorldStats.countryStats(stays),
                cities = WorldStats.cityStats(stays),
                totalDays = WorldStats.totalDays(stays),
                placeCount = WorldStats.placeCount(stays),
                provinces = stays.filter { it.countryCode?.equals("CN", ignoreCase = true) == true }
                    .mapNotNull { it.region?.takeIf { r -> r.isNotBlank() } }
                    .groupingBy { it }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
                    .map { it.key to it.value }
            )
        }
        countries = data.countries
        cities = data.cities
        totalDays = data.totalDays
        placeCount = data.placeCount
        provinces = data.provinces
        loading = false
    }

    val filteredCountries = remember(countries, continent, sort, query) {
        val q = query.trim()
        countries.filter { stat ->
            (continent == "全部" || stat.continent == continent) &&
                (q.isEmpty() || stat.name.contains(q, ignoreCase = true))
        }.let { list ->
            when (sort) {
                WorldSort.DAYS -> list.sortedByDescending { it.dayCount }
                WorldSort.LATEST -> list.sortedByDescending { it.lastVisit }
                WorldSort.EARLIEST -> list.sortedBy { it.firstVisit }
            }
        }
    }

    val filteredCities = remember(cities, sort, query) {
        val q = query.trim()
        cities.filter { q.isEmpty() || it.city.contains(q, ignoreCase = true) }
            .let { list ->
                when (sort) {
                    WorldSort.DAYS -> list.sortedByDescending { it.dayCount }
                    WorldSort.LATEST -> list.sortedByDescending { it.lastVisit }
                    WorldSort.EARLIEST -> list.sortedBy { it.firstVisit }
                }
            }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "足迹", subtitle = "把走过的城市与地点收进一张地图")

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, bottom = 28.dp
            )
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WorldMetric(
                        title = "国家与地区",
                        value = "${countries.size}",
                        icon = Icons.Filled.Flag,
                        tint = Color(0xFFFF3B30),
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        mode = WorldListMode.COUNTRIES
                        continent = "全部"
                    }
                    WorldMetric(
                        title = "城市",
                        value = "${cities.size}",
                        icon = Icons.Filled.LocationCity,
                        tint = Color(0xFF007AFF),
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        mode = WorldListMode.CITIES
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WorldMetric(
                        title = "地点",
                        value = "$placeCount",
                        icon = Icons.Filled.Place,
                        tint = Color(0xFF34C759),
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenPlaces()
                    }
                    WorldMetric(
                        title = "记录天数",
                        value = "$totalDays",
                        icon = Icons.Filled.Today,
                        tint = Color(0xFFFF9500),
                        modifier = Modifier.weight(1f)
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        sort = WorldSort.EARLIEST
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WorldFeature(
                        title = "护照与印章",
                        subtitle = "出入境章 · 省印 · 城市章",
                        emoji = "🛂",
                        tint = Color(0xFF8E4A3A),
                        modifier = Modifier.weight(1f)
                    ) { onOpenPassport() }
                    WorldFeature(
                        title = "此生必去",
                        subtitle = "中国 100 · 世界 100",
                        emoji = "🌌",
                        tint = Color(0xFF3B5B9A),
                        modifier = Modifier.weight(1f)
                    ) { onOpenMustSee() }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }

            // 搜索
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            if (mode == WorldListMode.COUNTRIES) "搜索国家与地区" else "搜索城市",
                            fontSize = 14.sp
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "清空")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            }

            item { Spacer(Modifier.height(10.dp)) }

            // 维度 + 排序
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WorldListMode.entries.forEach { item ->
                        MiniChip(item.title, mode == item) {
                            mode = item
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    WorldSort.entries.forEach { item ->
                        MiniChip(item.title, sort == item) {
                            sort = item
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
            }

            // 大洲筛选（仅国家维度）
            if (mode == WorldListMode.COUNTRIES) {
                item { Spacer(Modifier.height(8.dp)) }
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CountryNames.continents.forEach { name ->
                            MiniChip(name, continent == name) {
                                continent = name
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }

            if (mode == WorldListMode.COUNTRIES) {
                items(filteredCountries, key = { "c-${it.code}" }) { stat ->
                    CountryRow(stat) { onOpenCountry(stat.code) }
                    Spacer(Modifier.height(8.dp))
                }
                if (provinces.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        SectionHeader("中国的省级足迹")
                        Spacer(Modifier.height(8.dp))
                    }
                    items(provinces, key = { "p-${it.first}" }) { (name, count) ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenProvince(name) }
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(name, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                Text(
                                    "$count 次停留",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            } else {
                items(filteredCities, key = { "city-${it.city}" }) { stat ->
                    CityRow(stat) { onOpenCity(stat.city) }
                    Spacer(Modifier.height(8.dp))
                }
            }

            if (loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("正在统计…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private class WorldData(
    val countries: List<CountryStat>,
    val cities: List<CityStat>,
    val totalDays: Int,
    val placeCount: Int,
    val provinces: List<Pair<String, Int>>
)

@Composable
private fun WorldMetric(
    title: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(84.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        onClick = onClick
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(value, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text(title, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(
                Modifier
                    .size(36.dp)
                    .background(tint.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun MiniChip(title: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Text(
            title,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CountryRow(stat: CountryStat, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(flagEmoji(stat.code), fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stat.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${stat.dayCount} 天 · ${stat.cityCount} 座城市 · 最近 ${TimeX.date(stat.lastVisit)}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CityRow(stat: CityStat, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.LocationCity,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stat.city, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        if (stat.country.isNotBlank()) {
                            append(stat.country)
                            append(" · ")
                        }
                        append("${stat.dayCount} 天 · ${stat.stayCount} 次停留")
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WorldFeature(
    title: String,
    subtitle: String,
    emoji: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(78.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        onClick = onClick
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(tint.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) { Text(emoji, fontSize = 20.sp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    subtitle,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** ISO-2 → 国旗 Emoji（无对应时退回圆点） */
fun flagEmoji(code: String): String {
    if (code.length != 2) return "🌐"
    val upper = code.uppercase()
    val first = 0x1F1E6 - 'A'.code + upper[0].code
    val second = 0x1F1E6 - 'A'.code + upper[1].code
    return if (first in 0x1F1E6..0x1F1FF && second in 0x1F1E6..0x1F1FF) {
        String(Character.toChars(first)) + String(Character.toChars(second))
    } else "🌐"
}
