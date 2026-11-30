package com.waytrace.android.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.waytrace.android.core.Geo
import com.waytrace.android.core.LatLng
import kotlin.math.abs

/**
 * 本地相册索引，只用于给「第一次」配缩略图。
 *
 * 匹配规则（与需求一致，避免同一天多座城市重复贴同一张照片）：
 * 1. 必须先按日期筛选，再看坐标；
 * 2. 有 GPS：照片落在地理半径内才可用（城市 50km / 必去 15km / 国家 200km）；
 * 3. 无 GPS：只允许日期在 ±30 分钟内；
 * 4. 一张照片只能被一条「第一次」使用，调用方传入 `used` 集合去重；
 * 5. 找不到就不贴图，展示默认图标。
 */
object PhotoMatcher {

    data class Photo(
        val id: Long,
        val date: Long,
        val lat: Double?,
        val lon: Double?
    )

    fun hasPermission(context: Context): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) return true
        // Android 14 的「仅选择部分照片」：READ_MEDIA_IMAGES 被拒，但用户已授权所选照片
        if (Build.VERSION.SDK_INT >= 34) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED
        }
        return false
    }

    fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    /** 读取 [from, to] 区间内的照片索引；调用方保证已授权 */
    fun loadIndex(context: Context, from: Long, to: Long): List<Photo> {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.LATITUDE,
            MediaStore.Images.Media.LONGITUDE,
            MediaStore.Images.Media.MIME_TYPE
        )
        // DATE_TAKEN 是毫秒、DATE_ADDED 是秒；两边都查，避免旧照片后导入时被 SQL 阶段漏掉
        val selection = "(${MediaStore.Images.Media.DATE_TAKEN} >= ? AND ${MediaStore.Images.Media.DATE_TAKEN} <= ?) " +
            "OR (${MediaStore.Images.Media.DATE_ADDED} >= ? AND ${MediaStore.Images.Media.DATE_ADDED} <= ?)"
        val args = arrayOf(
            (from - 86_400_000L).toString(), (to + 86_400_000L).toString(),
            (from / 1000 - 86_400).toString(), (to / 1000 + 86_400).toString()
        )
        val out = ArrayList<Photo>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val addedCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                val latCol = cursor.getColumnIndex(MediaStore.Images.Media.LATITUDE)
                val lonCol = cursor.getColumnIndex(MediaStore.Images.Media.LONGITUDE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                while (cursor.moveToNext() && out.size < 30_000) {
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    if (mime != null && !mime.startsWith("image/")) continue
                    val taken = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                    val added = if (addedCol >= 0) cursor.getLong(addedCol) * 1000L else 0L
                    val date = if (taken > 0) taken else added
                    // 最终时间以 DATE_TAKEN 优先，SQL 是宽松预筛，这里再按实际日期收一次
                    if (date <= 0 || date < from - 86_400_000L || date > to + 86_400_000L) continue
                    val rawLat = if (latCol >= 0 && !cursor.isNull(latCol)) cursor.getDouble(latCol) else Double.NaN
                    val rawLon = if (lonCol >= 0 && !cursor.isNull(lonCol)) cursor.getDouble(lonCol) else Double.NaN
                    val hasLocation = !rawLat.isNaN() && !rawLon.isNaN() && (rawLat != 0.0 || rawLon != 0.0)
                    out.add(
                        Photo(
                            id = cursor.getLong(idCol),
                            date = date,
                            lat = if (hasLocation) rawLat else null,
                            lon = if (hasLocation) rawLon else null
                        )
                    )
                }
            }
        }
        return out
    }

    fun uriOf(id: Long): Uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())

    /**
     * 为一条「第一次」找照片。
     * @param date 事件时间
     * @param lat/lon 事件坐标（可空）
     * @param radiusKm 该类型允许的地理半径
     * @param locatedOnly 是否只使用带 GPS 的照片（用户设置）
     * @param used 已被其它「第一次」占用的照片 ID，命中后会写入新 ID
     */
    fun match(
        index: List<Photo>,
        date: Long,
        lat: Double?,
        lon: Double?,
        radiusKm: Double,
        locatedOnly: Boolean,
        used: MutableSet<Long>
    ): Long? {
        var best: Photo? = null
        var bestScore = Double.MAX_VALUE
        for (photo in index) {
            if (photo.id in used) continue
            val dt = abs(photo.date - date)
            val hasGeo = photo.lat != null && photo.lon != null
            if (hasGeo) {
                // 必须先日期接近，再判断坐标，防止「同一趟行程」被贴到别的城市
                // 按日期匹配：跨天（>24h）的照片不算同一天
                if (dt > 24 * 3600_000L) continue
                if (lat == null || lon == null) continue
                val distance = Geo.distance(LatLng(lat, lon), LatLng(photo.lat!!, photo.lon!!))
                if (distance > radiusKm * 1000.0) continue
                val score = dt / 3_600_000.0 + distance / 10_000.0
                if (score < bestScore) {
                    bestScore = score
                    best = photo
                }
            } else {
                if (locatedOnly) continue
                // 无 GPS：只认 ±30 分钟，且事件必须有坐标（避免国家/必去被随便一张近时照片占用）
                if (dt > 30 * 60_000L) continue
                if (lat == null || lon == null) continue
                val score = dt / 60_000.0 + 1000.0
                if (score < bestScore) {
                    bestScore = score
                    best = photo
                }
            }
        }
        val id = best?.id
        if (id != null) used.add(id)
        return id
    }

    fun radiusFor(kind: FirstKind): Double = when (kind) {
        FirstKind.MUST_SEE -> 15.0
        FirstKind.COUNTRY, FirstKind.ABROAD -> 200.0
        else -> 50.0
    }
}
