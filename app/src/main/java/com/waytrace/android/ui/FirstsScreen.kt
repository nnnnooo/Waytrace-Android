package com.waytrace.android.ui

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.waytrace.android.core.Prefs
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.ExtremePoint
import com.waytrace.android.data.Extremes
import com.waytrace.android.data.FirstKind
import com.waytrace.android.data.FirstsResult
import com.waytrace.android.data.PhotoMatcher
import com.waytrace.android.data.StatsEngine
import com.waytrace.android.data.Store
import com.waytrace.android.data.UserPrefsBackup
import com.waytrace.android.data.WayFirst
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * 「第一次」时间线 + 天涯海角四至罗盘。
 *
 * 相册匹配严格遵守：日期优先 + 地理半径（城市 50km / 必去 15km / 国家 200km），
 * 无 GPS 照片仅 ±30 分钟，一张照片只给一条「第一次」使用。
 */
@Composable
fun FirstsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val revision by Store.revision.collectAsStateWithLifecycle()
    var result by remember { mutableStateOf<FirstsResult?>(null) }
    var photos by remember { mutableStateOf<List<PhotoMatcher.Photo>>(emptyList()) }
    var matched by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var permissionGranted by remember { mutableStateOf(PhotoMatcher.hasPermission(context)) }
    var locatedOnly by remember { mutableStateOf(Prefs.photosLocatedOnly) }
    var matching by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Android 14 可能只授予「所选照片」，以实际可查询状态为准
        permissionGranted = PhotoMatcher.hasPermission(context)
    }

    LaunchedEffect(revision) {
        result = withContext(Dispatchers.Default) {
            StatsEngine.firsts(Store.allStays())
        }
    }

    LaunchedEffect(result, permissionGranted, locatedOnly) {
        val data = result ?: return@LaunchedEffect
        if (!permissionGranted || data.firsts.isEmpty()) return@LaunchedEffect
        matching = true
        val pair = withContext(Dispatchers.IO) {
            val from = (data.firsts.minOfOrNull { it.date } ?: System.currentTimeMillis()) - 2 * 86_400_000L
            val index = PhotoMatcher.loadIndex(context, from, System.currentTimeMillis())
            val used = HashSet<Long>()
            val map = LinkedHashMap<String, Long>()
            // 半径小的先挑：必去 15km → 城市 50km → 国家 200km，
            // 否则同城的城市条目会先抢走本该给必去条目的精确照片
            val ordered = data.firsts.sortedBy { PhotoMatcher.radiusFor(it.kind) }
            for (first in ordered) {
                if (first.lat == null || first.lon == null) continue
                val id = PhotoMatcher.match(
                    index = index,
                    date = first.date,
                    lat = first.lat,
                    lon = first.lon,
                    radiusKm = PhotoMatcher.radiusFor(first.kind),
                    locatedOnly = locatedOnly,
                    used = used
                )
                if (id != null) map[first.id] = id
            }
            index to map
        }
        photos = pair.first
        matched = pair.second
        matching = false
    }

    val data = result
    val grouped = remember(data) {
        data?.firsts?.groupBy { first ->
            Calendar.getInstance().apply { timeInMillis = first.date }.get(Calendar.YEAR)
        }?.toSortedMap(compareByDescending { it })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                title = "第一次",
                subtitle = data?.let { "${it.firsts.size} 个值得记住的瞬间" } ?: "把人生里的第一次串成线",
                onBack = onBack
            )
        }

        item {
            data?.extremes?.let { CompassCard(it) }
        }

        item {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!permissionGranted) {
                    TextButton(onClick = { permissionLauncher.launch(PhotoMatcher.requiredPermission()) }) {
                        Text("开启相册匹配")
                    }
                } else {
                    FlowChip(if (locatedOnly) "仅带定位照片" else "允许无 GPS 照片", locatedOnly) {
                        locatedOnly = !locatedOnly
                        Prefs.photosLocatedOnly = locatedOnly
                        UserPrefsBackup.syncToBackup()
                    }
                }
                Spacer(Modifier.weight(1f))
                if (matching) {
                    Text("正在匹配照片…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (permissionGranted) {
                    Text("已匹配 ${matched.size} 张", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (data == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                    Text("正在整理…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            grouped?.forEach { (year, list) ->
                item {
                    Spacer(Modifier.height(14.dp))
                    SectionTitle("$year", "${list.size} 个")
                    Spacer(Modifier.height(4.dp))
                }
                items(list, key = { it.id }) { first ->
                    FirstRow(first, matched[first.id])
                }
            }

            if (data.firsts.isEmpty()) {
                item {
                    EmptyHint(
                        emoji = "✨",
                        title = "还没有第一次",
                        detail = "等有了一段停留记录，这里会自动整理出第一次到的国家和城市。"
                    )
                }
            }
        }
    }
}

@Composable
private fun FirstRow(first: WayFirst, photoId: Long?) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(first.kind.emoji, fontSize = 13.sp)
                Spacer(Modifier.width(5.dp))
                Text(
                    first.kind.label,
                    fontSize = 10.sp,
                    color = kindColor(first.kind)
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                first.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    append(TimeX.date(first.date))
                    first.place?.let { append(" · ").append(it) }
                },
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(kindColor(first.kind).copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            if (photoId != null) {
                PhotoThumb(photoId, Modifier.fillMaxSize())
            } else if (first.countryCode != null && (first.kind == FirstKind.COUNTRY || first.kind == FirstKind.ABROAD)) {
                Text(StatsEngine.flagEmojiOf(first.countryCode), fontSize = 26.sp)
            } else {
                Text(first.kind.emoji, fontSize = 22.sp)
            }
        }
    }
}

private fun kindColor(kind: FirstKind): Color = when (kind) {
    FirstKind.BEGINNING -> Color(0xFFF2A93B)
    FirstKind.ABROAD, FirstKind.COUNTRY -> Color(0xFFE04B4B)
    FirstKind.CITY -> Color(0xFF5B5BD6)
    FirstKind.MUST_SEE -> Color(0xFFF08C2E)
}

@Composable
private fun PhotoThumb(id: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(id) {
        bitmap = withContext(Dispatchers.IO) { loadThumb(context, id) }
    }
    val current = bitmap
    if (current != null) {
        androidx.compose.foundation.Image(
            bitmap = current,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("🖼", fontSize = 18.sp)
        }
    }
}

private fun loadThumb(context: Context, id: Long): ImageBitmap? {
    return runCatching {
        val uri: Uri = PhotoMatcher.uriOf(id)
        val bitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(uri, Size(180, 180), null)
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Thumbnails.getThumbnail(
                context.contentResolver,
                id,
                MediaStore.Images.Thumbnails.MINI_KIND,
                null
            )
        }
        bitmap.asImageBitmap()
    }.getOrNull()
}

/** 四至罗盘：东南西北四个方向标注你到过的最远点 */
@Composable
private fun CompassCard(extremes: Extremes) {
    val measurer = rememberTextMeasurer()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF1A2138))))
            .padding(16.dp)
    ) {
        Text("你到过的天涯海角", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(210.dp)) {
            val cx = size.width / 2
            val cy = size.height / 2
            val radius = minOf(size.width, size.height) / 2 - 26.dp.toPx()
            val gold = Color(0xFFFFC96B)

            drawCircle(gold.copy(alpha = 0.18f), radius = radius, center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            drawCircle(gold.copy(alpha = 0.4f), radius = radius * 0.72f, center = Offset(cx, cy), style = Stroke(0.8.dp.toPx()))
            drawCircle(gold.copy(alpha = 0.22f), radius = radius * 0.42f, center = Offset(cx, cy), style = Stroke(0.8.dp.toPx()))
            // 十字与斜线
            for (i in 0 until 8) {
                val angle = Math.toRadians(i * 45.0)
                val inner = if (i % 2 == 0) radius * 0.82f else radius * 0.88f
                drawLine(
                    gold.copy(alpha = 0.5f),
                    Offset(cx + (Math.cos(angle) * radius).toFloat(), cy + (Math.sin(angle) * radius).toFloat()),
                    Offset(cx + (Math.cos(angle) * inner).toFloat(), cy + (Math.sin(angle) * inner).toFloat()),
                    1.2.dp.toPx()
                )
            }
            // 指针
            val arrow = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx, cy - radius * 0.62f)
                lineTo(cx - 7.dp.toPx(), cy + 6.dp.toPx())
                lineTo(cx, cy)
                lineTo(cx + 7.dp.toPx(), cy + 6.dp.toPx())
                close()
            }
            drawPath(arrow, gold)
            drawCircle(gold, radius = 3.dp.toPx(), center = Offset(cx, cy))

            fun label(text: String, x: Float, y: Float, size: Float = 11f) {
                val layout = measurer.measure(text, TextStyle(color = gold, fontSize = size.sp, fontWeight = FontWeight.Bold))
                drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f))
            }
            label("北", cx, cy - radius - 12.dp.toPx())
            label("南", cx, cy + radius + 12.dp.toPx())
            label("东", cx + radius + 14.dp.toPx(), cy)
            label("西", cx - radius - 14.dp.toPx(), cy)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExtremeCell(extremes.north, Modifier.weight(1f))
            ExtremeCell(extremes.south, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExtremeCell(extremes.west, Modifier.weight(1f))
            ExtremeCell(extremes.east, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ExtremeCell(point: ExtremePoint?, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(8.dp)
    ) {
        Text(point?.label ?: "—", color = Color(0xFFFFC96B), fontSize = 9.sp)
        Text(
            point?.name ?: "还没有记录",
            color = Color.White,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!point?.detail.isNullOrBlank()) {
            Text(point.detail, color = Color.White.copy(alpha = 0.6f), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
