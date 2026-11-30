package com.waytrace.android.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 时间与展示格式化工具（API 26 起可直接用 java.time，这里统一走 Calendar 更省心） */
object TimeX {

    fun dayStart(millis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun dayEnd(millis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = dayStart(millis)
        cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis - 1
    }

    fun time(millis: Long): String = format(millis, "HH:mm")

    fun timeWithSeconds(millis: Long): String = format(millis, "HH:mm:ss")

    fun date(millis: Long): String = format(millis, "yyyy-MM-dd")

    fun monthDay(millis: Long): String = format(millis, "M月d日")

    fun year(millis: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        return cal.get(Calendar.YEAR)
    }

    fun weekDay(millis: Long): String = format(millis, "EEEE")

    fun iso(millis: Long): String = format(millis, "yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US, utc = true)

    fun fileStamp(millis: Long): String = format(millis, "yyyy-MM-dd")

    private fun format(millis: Long, pattern: String, locale: Locale = Locale.CHINA, utc: Boolean = false): String {
        val formatter = SimpleDateFormat(pattern, locale)
        if (utc) formatter.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return formatter.format(Date(millis))
    }

    /** 1 小时 24 分 / 12 分钟 / 45 秒 */
    fun duration(millis: Long): String {
        val totalSeconds = (millis / 1000).coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours 小时 $minutes 分"
            hours > 0 -> "$hours 小时"
            minutes > 0 -> "$minutes 分钟"
            else -> "$seconds 秒"
        }
    }

    /** 距离展示：<1km 用米 */
    fun distance(meters: Double): String {
        return if (meters < 1000) {
            "${meters.toInt()} m"
        } else {
            String.format(Locale.CHINA, "%.1f km", meters / 1000.0)
        }
    }

    fun clock(millis: Long): String {
        val total = (millis / 1000).coerceAtLeast(0)
        val minutes = total / 60
        val seconds = total % 60
        return String.format(Locale.CHINA, "%02d:%02d", minutes, seconds)
    }
}
