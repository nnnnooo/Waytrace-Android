package com.waytrace.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.PlaceType
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.CityStat
import com.waytrace.android.data.CountryNames
import com.waytrace.android.data.CountryStat
import com.waytrace.android.data.MustSeeCatalog
import com.waytrace.android.data.MustSeeStore
import com.waytrace.android.data.PassportStore
import com.waytrace.android.data.Stay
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

private data class FrequentPlace(
    val name: String,
    val visits: Int,
    val latest: Long,
    val city: String?,
    val category: PlaceType
)

/**
 * 「足迹」首页：与 iOS WorldView 一致的四宫格 + 卡片入口 + 国家/城市列表。
 */
@Composable
fun WorldScreen(
    onOpenCountry: (String) -> Unit,
    onOpenCity: (String) -> Unit,
    onOpenProvince: (String) -> Unit,
    onOpenPlaces: () -> Unit,
    onOpenPassport: () -> Unit,
    onOpenMustSee: () -> Unit,
    onOpenBlindBox: () -> Unit,
    onOpenWorldMap: () -> Unit,
    onOpenPhotoImport: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val revision by Store.revision.collectAsStateWithLifecycle()

    var countries by remember { mutableStateOf<List<CountryStat>>(emptyList()) }
    var cities by remember { mutableStateOf<List<CityStat>>(emptyList()) }
    var totalDays by remember { mutableStateOf(0) }
    var placeCount by remember { mutableStateOf(0) }
    var provinces by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var allStays by remember { mutableStateOf<List<Stay>>(emptyList()) }
    var frequent by remember { mutableStateOf<List<FrequentPlace>>(emptyList()) }
    var passportCounts by remember { mutableStateOf(Triple(0, 0, 0)) }
    var mustSeeCounts by remember { mutableStateOf(Pair(0, 0)) }
    var loading by remember { mutableStateOf(true) }

    var mode by remember { mutableStateOf(WorldListMode.COUNTRIES) }
    var continent by remember { mutableStateOf("全部") }
    var sort by remember { mutableStateOf(WorldSort.DAYS) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(revision) {
        loading = true
        val data = withContext(Dispatchers.IO) {
            val stays = Store.allStays()
            val passport = PassportStore.build(stays)
            val chinaLit = MustSeeStore.visitedMap(MustSeeCatalog.china, stays).size
            val worldLit = MustSeeStore.visitedMap(MustSeeCatalog.world, stays).size
            val freq = stays
                .filter { it.displayName != "未知地点" }
                .groupBy { it.displayName }
                .map { (name, list) ->
                    val latestStay = list.maxByOrNull { it.arrival }
                    FrequentPlace(
                        name = name,
                        visits = list.size,
                        latest = latestStay?.arrival ?: 0L,
                        city = latestStay?.city,
                        category = latestStay?.category ?: PlaceType.OTHER
                    )
                }
                .filter { it.visits >= 2 }
                .sortedByDescending { it.visits }
                .take(30)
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
                    .map { it.key to it.value },
                stays = stays,
                frequent = freq,
                passportCounts = Triple(passport.entryCount, passport.provinces.size, passport.cities.size),
                mustSeeCounts = chinaLit to worldLit
            )
        }
        countries = data.countries
        cities = data.cities
        totalDays = data.totalDays
        placeCount = data.placeCount
        provinces = data.provinces
        allStays = data.stays
        frequent = data.frequent
        passportCounts = data.passportCounts
        mustSeeCounts = data.mustSeeCounts
        loading = false
    }

    val searchResults = remember(allStays, query) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else allStays.filter { stay ->
            stay.displayName.contains(q, true) ||
                stay.city?.contains(q, true) == true ||
                stay.country?.contains(q, true) == true ||
                stay.street?.contains(q, true) == true
        }.sortedByDescending { it.arrival }.take(50)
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
        ScreenHeader(
            title = "足迹",
            subtitle = "把走过的城市与地点收进一张地图",
            trailing = {
                IconButton(onClick = onOpenPhotoImport) {
                    Icon(
                        Icons.Filled.PhotoLibrary,
                        contentDescription = "相册导入",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "设置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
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

            if (query.isNotBlank()) {
                item {
                    SectionHeader("搜索结果 · ${searchResults.size}")
                    Spacer(Modifier.height(8.dp))
                }
                if (searchResults.isEmpty()) {
                    item {
                        EmptyHint(
                            icon = Icons.Filled.SearchOff,
                            title = "没有找到相关足迹",
                            detail = "支持地点名称、城市、国家或街道。",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(searchResults, key = { "search-${it.id}" }) { stay ->
                        val tint = placeTypeColor(stay.category)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenCity(stay.city ?: "未知地点") }
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .background(tint.copy(alpha = 0.14f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        placeTypeIcon(stay.category),
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stay.displayName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        listOfNotNull(stay.city, stay.country, TimeX.date(stay.arrival)).joinToString(" · "),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }

            item {
                WorldFeatureRow(
                    title = "护照与印章",
                    subtitle = "入境 ${passportCounts.first} · 省份 ${passportCounts.second} · 城市 ${passportCounts.third}",
                    footnote = "出入境章 · 34 省朱砂印 · 城市章",
                    icon = Icons.Filled.MenuBook,
                    tint = Color(0xFF8E4A3A)
                ) { onOpenPassport() }
            }
            item { Spacer(Modifier.height(10.dp)) }
            item {
                WorldFeatureRow(
                    title = "此生必去",
                    subtitle = "中国与世界，各一百处值得一去的地方",
                    footnote = "已点亮 中国 ${mustSeeCounts.first} · 世界 ${mustSeeCounts.second}",
                    icon = Icons.Filled.Public,
                    tint = Color(0xFF3B5B9A)
                ) { onOpenMustSee() }
            }
            item { Spacer(Modifier.height(10.dp)) }
            item {
                WorldFeatureRow(
                    title = "旅行盲盒",
                    subtitle = "不知道去哪儿？这次让它替你选。",
                    footnote = "按时间与心情，抽一张目的地登机牌",
                    icon = Icons.Filled.CardGiftcard,
                    tint = Color(0xFF7A4FA3)
                ) { onOpenBlindBox() }
            }
            item { Spacer(Modifier.height(10.dp)) }
            item {
                WorldFeatureRow(
                    title = "足迹地图",
                    subtitle = "地点与路线，在一张地图上重看走过的路",
                    footnote = "地图里的轨迹已按 GCJ-02 纠偏",
                    icon = Icons.Filled.Map,
                    tint = Color(0xFF2E7D5B)
                ) { onOpenWorldMap() }
            }
            item { Spacer(Modifier.height(10.dp)) }
            item {
                WorldFeatureRow(
                    title = "相册导入",
                    subtitle = "从本地照片里找回带位置的旧足迹",
                    footnote = "只在本地读取拍摄时间与 GPS，照片不会上传",
                    icon = Icons.Filled.PhotoLibrary,
                    tint = Color(0xFFC77A20)
                ) { onOpenPhotoImport() }
            }

            item { Spacer(Modifier.height(16.dp)) }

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
                        FlowChip(item.title, mode == item) {
                            mode = item
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    WorldSort.entries.forEach { item ->
                        FlowChip(item.title, sort == item) {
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
                            FlowChip(name, continent == name) {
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
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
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
                                Spacer(Modifier.width(4.dp))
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

            if (frequent.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    SectionHeader("常去的地方")
                    Spacer(Modifier.height(8.dp))
                }
                items(frequent.take(10), key = { "freq-${it.name}" }) { place ->
                    val tint = placeTypeColor(place.category)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { place.city?.let(onOpenCity) ?: onOpenPlaces() }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .background(tint.copy(alpha = 0.14f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    placeTypeIcon(place.category),
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    place.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${place.visits} 次到访 · 最近 ${TimeX.date(place.latest)}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
    val provinces: List<Pair<String, Int>>,
    val stays: List<Stay>,
    val frequent: List<FrequentPlace>,
    val passportCounts: Triple<Int, Int, Int>,
    val mustSeeCounts: Pair<Int, Int>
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
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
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
private fun CountryRow(stat: CountryStat, onClick: () -> Unit) {
    val flag = flagEmoji(stat.code)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (flag == "🌐") {
                    Icon(
                        Icons.Filled.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(flag, fontSize = 18.sp)
                }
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
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), CircleShape),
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
private fun WorldFeatureRow(
    title: String,
    subtitle: String,
    footnote: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
        onClick = onClick
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tint.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(footnote, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** ISO-2 → 国旗 Emoji（无对应时退回地球标识） */
fun flagEmoji(code: String): String {
    if (code.length != 2) return "🌐"
    val upper = code.uppercase()
    val first = 0x1F1E6 - 'A'.code + upper[0].code
    val second = 0x1F1E6 - 'A'.code + upper[1].code
    return if (first in 0x1F1E6..0x1F1FF && second in 0x1F1E6..0x1F1FF) {
        String(Character.toChars(first)) + String(Character.toChars(second))
    } else "🌐"
}
