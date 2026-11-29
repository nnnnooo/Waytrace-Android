package com.waytrace.android.export

import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import com.waytrace.android.core.TimeX
import com.waytrace.android.data.Stay
import java.util.TimeZone

/**
 * 写入 Android 系统日历（CalendarContract），坐标直接写原始 WGS-84 到 DESCRIPTION。
 * 需要 READ_CALENDAR / WRITE_CALENDAR 权限。
 */
object CalendarExporter {

    data class Draft(
        val stay: Stay,
        val title: String,
        val startAt: Long,
        val endAt: Long,
        val notes: String
    )

    fun draftOf(stay: Stay): Draft {
        val start = stay.arrival
        val rawEnd = stay.departure ?: (start + 15 * 60 * 1000L)
        val end = if (rawEnd - start < 60_000L) start + 15 * 60 * 1000L else rawEnd
        val title = stay.displayName
        val builder = StringBuilder()
        stay.mood?.let { builder.append(it.emoji).append(" ") }
        builder.append(stay.category.emoji).append(" ").append(TimeX.duration(end - start))
        if (!stay.note.isNullOrBlank()) {
            builder.append("\n").append(stay.note.trim())
        }
        builder.append("\n坐标：").append(String.format(java.util.Locale.US, "%.6f, %.6f", stay.lat, stay.lon))
        return Draft(stay = stay, title = title, startAt = start, endAt = end, notes = builder.toString())
    }

    /** 找一个可写日历（优先主日历） */
    fun writableCalendarId(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.IS_PRIMARY
        )
        val cursor = runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                null
            )
        }.getOrNull() ?: return null

        var fallback: Long? = null
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val access = c.getInt(1)
                val primary = if (c.columnCount > 2) c.getInt(2) else 0
                if (access < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue
                if (primary == 1) return id
                if (fallback == null) fallback = id
            }
        }
        return fallback
    }

    fun insert(context: Context, stay: Stay): Boolean {
        val calendarId = writableCalendarId(context) ?: return false
        val draft = draftOf(stay)
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, draft.title)
            put(CalendarContract.Events.DESCRIPTION, draft.notes)
            put(CalendarContract.Events.EVENT_LOCATION, stay.displayName)
            put(CalendarContract.Events.DTSTART, draft.startAt)
            put(CalendarContract.Events.DTEND, draft.endAt)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 0)
        }
        val uri = runCatching {
            context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
        }.getOrNull()
        return uri != null
    }
}
