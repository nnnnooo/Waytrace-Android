package com.waytrace.android.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.waytrace.android.data.MustSeeCatalog
import com.waytrace.android.data.MustSeePlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 此生必去图片加载器。
 *
 * Android 9（API 28）起系统 `ImageDecoder` 原生支持 HEIC；API 26/27 没有解码器，
 * 直接展示分类渐变占位，不影响卡片布局与点击。
 */
object MustSeeImageCache {
    private val cache = LruCache<String, ImageBitmap>(48)

    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }
}

@Composable
fun MustSeeImage(
    place: MustSeePlace,
    modifier: Modifier = Modifier,
    small: Boolean = true,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val asset = if (small) place.smallAssetName else place.assetName
    val key = "$asset@${if (small) "s" else "l"}"
    var bitmap by remember(place.id, small) { mutableStateOf(MustSeeImageCache.get(key)) }

    LaunchedEffect(key) {
        if (bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { decodeAsset(context, asset, small) }
        if (loaded != null) {
            MustSeeImageCache.put(key, loaded)
            bitmap = loaded
        }
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = place.name,
            modifier = modifier,
            contentScale = contentScale
        )
    } else {
        Box(
            modifier = modifier.background(
                Brush.linearGradient(
                    listOf(place.kind.colorA(), place.kind.colorB())
                )
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(place.kind.emoji, fontSize = 26.sp, color = Color.White.copy(alpha = 0.9f))
        }
    }
}

private fun com.waytrace.android.data.MustSeeKind.colorA(): Color = when (this) {
    com.waytrace.android.data.MustSeeKind.HERITAGE -> Color(0xFF6B4F3A)
    com.waytrace.android.data.MustSeeKind.MOUNTAIN -> Color(0xFF2E4A55)
    com.waytrace.android.data.MustSeeKind.WATER -> Color(0xFF23506B)
    com.waytrace.android.data.MustSeeKind.CITY -> Color(0xFF3A3E52)
    com.waytrace.android.data.MustSeeKind.WILD -> Color(0xFF2F4A36)
}

private fun com.waytrace.android.data.MustSeeKind.colorB(): Color = when (this) {
    com.waytrace.android.data.MustSeeKind.HERITAGE -> Color(0xFFA87B4F)
    com.waytrace.android.data.MustSeeKind.MOUNTAIN -> Color(0xFF5E7F89)
    com.waytrace.android.data.MustSeeKind.WATER -> Color(0xFF4A89A8)
    com.waytrace.android.data.MustSeeKind.CITY -> Color(0xFF6C7191)
    com.waytrace.android.data.MustSeeKind.WILD -> Color(0xFF6A8F62)
}

private fun decodeAsset(context: android.content.Context, asset: String, small: Boolean): ImageBitmap? {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.assets, asset)
            val bitmap: Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.isMutableRequired = false
                if (small) {
                    val target = 480
                    val scale = maxOf(1, minOf(info.size.width, info.size.height) / target)
                    if (scale > 1) decoder.setTargetSampleSize(scale)
                }
            }
            bitmap.asImageBitmap()
        } else {
            context.assets.open(asset).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }
    }.getOrNull()
}

@Suppress("unused")
private fun prettyTitle(place: MustSeePlace): String = "${place.name} · ${place.region}"
