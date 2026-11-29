package com.waytrace.android.location

import android.content.Context
import android.location.Geocoder
import com.waytrace.android.core.TagState
import com.waytrace.android.data.Store
import com.waytrace.android.data.Stay
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 逆地理编码：优先系统 Geocoder（有网时返回街道/城市），失败则用离线国界兜底只补国家。
 * 全程在单线程池里跑，不阻塞定位回调。
 */
object ReverseGeocoder {

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "waytrace-geocode").apply { isDaemon = true }
    }

    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    fun enqueue(context: Context, stay: Stay) {
        if (!stay.placeName.isNullOrBlank()) return
        if (!inFlight.add(stay.id)) return
        val appContext = context.applicationContext
        executor.execute {
            try {
                val address = lookup(appContext, stay.lat, stay.lon)
                val current = Store.stay(stay.id) ?: return@execute
                if (!current.placeName.isNullOrBlank()) return@execute

                val countryCode = address?.countryCode?.takeIf { it.isNotBlank() }
                    ?: CountryBorders.countryCode(appContext, stay.lat, stay.lon)
                val countryName = address?.countryName?.takeIf { it.isNotBlank() }
                    ?: CountryBorders.displayName(countryCode)

                if (address == null && countryCode == null) {
                    Store.saveStay(current.copy(tagStateRaw = TagState.FAILED))
                    return@execute
                }

                val street = address?.street?.takeIf { it.isNotBlank() }
                val city = address?.city?.takeIf { it.isNotBlank() }
                val named = street ?: city
                val updated = current.copy(
                    placeName = current.placeName ?: named,
                    street = current.street ?: street,
                    city = current.city ?: city,
                    region = current.region ?: address?.region,
                    country = current.country ?: countryName,
                    countryCode = current.countryCode ?: countryCode,
                    isLandmark = false,
                    tagStateRaw = TagState.TAGGED
                )
                Store.saveStay(updated)
            } catch (t: Throwable) {
                // 逆地理失败不影响记录，保持 pending 状态下次再试
            } finally {
                inFlight.remove(stay.id)
            }
        }
    }

    private class Result(
        val street: String?,
        val city: String?,
        val region: String?,
        val countryName: String?,
        val countryCode: String?
    )

    @Suppress("DEPRECATION")
    private fun lookup(context: Context, lat: Double, lon: Double): Result? {
        if (!Geocoder.isPresent()) return null
        return try {
            val geocoder = Geocoder(context, Locale.getDefault())
            val list = geocoder.getFromLocation(lat, lon, 1)
            val address = list?.firstOrNull() ?: return null
            Result(
                street = address.thoroughfare ?: address.subThoroughfare,
                city = address.locality ?: address.subAdminArea,
                region = address.adminArea,
                countryName = address.countryName,
                countryCode = address.countryCode
            )
        } catch (t: Throwable) {
            null
        }
    }
}
