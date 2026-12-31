package com.toshi0907.oboetotte.calendarsync

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import java.io.IOException

/**
 * 端末のカレンダー(CalendarContract)の読み書き。予定には、このアプリ・このインストール・タスクを表す目印
 * (CUSTOM_APP_PACKAGE / CUSTOM_APP_URI)を付け、作成元を判定できるようにする。
 */
internal class CalendarEventStore(private val context: Context, installId: String) {
    private val resolver = context.contentResolver
    private val markerPrefix = "oboetotte://calendar-sync/$installId/"

    /** このインストールの目印が付いた予定(カレンダー・タスクを問わず全件)。 */
    fun findMarked(): List<ExistingEvent> {
        val cursor = resolver.query(
            Events.CONTENT_URI,
            EVENT_PROJECTION,
            "${Events.CUSTOM_APP_PACKAGE} = ? AND ${Events.CUSTOM_APP_URI} LIKE ? AND ${Events.DELETED} = 0",
            arrayOf(context.packageName, "$markerPrefix%"),
            null
        ) ?: throw IOException("予定を読み込めませんでした")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    val taskId = it.getString(COL_APP_URI)?.removePrefix(markerPrefix)?.toLongOrNull() ?: continue
                    add(it.toExistingEvent(taskId))
                }
            }
        }
    }

    /** 予定[eventId]。存在しない・削除済み・何らかの目印が付いている場合はnull。 */
    fun findUnmarked(eventId: Long, taskId: Long): ExistingEvent? {
        val cursor = resolver.query(
            ContentUris.withAppendedId(Events.CONTENT_URI, eventId),
            EVENT_PROJECTION,
            "${Events.DELETED} = 0",
            null,
            null
        ) ?: throw IOException("予定を読み込めませんでした")
        return cursor.use {
            if (it.moveToFirst() && it.getString(COL_APP_URI).isNullOrEmpty()) it.toExistingEvent(taskId) else null
        }
    }

    fun insert(calendarId: Long, event: DesiredEvent): Long {
        val values = contentValues(event).apply {
            put(Events.CALENDAR_ID, calendarId)
        }
        val uri = resolver.insert(Events.CONTENT_URI, values) ?: throw IOException("予定を作成できませんでした")
        return ContentUris.parseId(uri)
    }

    fun update(eventId: Long, event: DesiredEvent) {
        resolver.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID} = ?", arrayOf(eventId.toString()))
        val rows = resolver.update(
            ContentUris.withAppendedId(Events.CONTENT_URI, eventId),
            // DTENDとDURATIONは同時に指定できないため、DURATIONで保持されていた場合に備えて消す。
            contentValues(event).apply { putNull(Events.DURATION) },
            null,
            null
        )
        if (rows == 0) throw IOException("予定を更新できませんでした")
    }

    fun delete(eventId: Long) {
        // 0件の場合は既に削除されているため、何もしなくてよい。
        resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
    }

    private fun contentValues(event: DesiredEvent) = ContentValues().apply {
        put(Events.TITLE, event.title)
        // 終日予定はUTCの0時で指定する決まり(CalendarContract.EventsColumns.ALL_DAY)。
        put(Events.ALL_DAY, 1)
        put(Events.DTSTART, event.dtStart)
        put(Events.DTEND, event.dtStart + ALL_DAY_MILLIS)
        put(Events.EVENT_TIMEZONE, "UTC")
        put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
        // リマインダーはアプリの通知と重複するため付けない。
        put(Events.HAS_ALARM, 0)
        put(Events.CUSTOM_APP_PACKAGE, context.packageName)
        put(Events.CUSTOM_APP_URI, markerPrefix + event.taskId)
    }

    private fun Cursor.toExistingEvent(taskId: Long) = ExistingEvent(
        eventId = getLong(COL_ID),
        calendarId = getLong(COL_CALENDAR_ID),
        taskId = taskId,
        title = getString(COL_TITLE),
        dtStart = if (isNull(COL_DTSTART)) null else getLong(COL_DTSTART),
        dtEnd = if (isNull(COL_DTEND)) null else getLong(COL_DTEND),
        isAllDay = getInt(COL_ALL_DAY) == 1,
        isRecurring = !getString(COL_RRULE).isNullOrEmpty() || !getString(COL_RDATE).isNullOrEmpty() ||
            !isNull(COL_ORIGINAL_ID),
        isFree = !isNull(COL_AVAILABILITY) && getInt(COL_AVAILABILITY) == Events.AVAILABILITY_FREE,
        hasReminder = getInt(COL_HAS_ALARM) == 1
    )

    companion object {
        private val EVENT_PROJECTION = arrayOf(
            Events._ID,
            Events.CALENDAR_ID,
            Events.TITLE,
            Events.DTSTART,
            Events.DTEND,
            Events.ALL_DAY,
            Events.RRULE,
            Events.RDATE,
            Events.ORIGINAL_ID,
            Events.CUSTOM_APP_URI,
            Events.AVAILABILITY,
            Events.HAS_ALARM
        )
        private const val COL_ID = 0
        private const val COL_CALENDAR_ID = 1
        private const val COL_TITLE = 2
        private const val COL_DTSTART = 3
        private const val COL_DTEND = 4
        private const val COL_ALL_DAY = 5
        private const val COL_RRULE = 6
        private const val COL_RDATE = 7
        private const val COL_ORIGINAL_ID = 8
        private const val COL_APP_URI = 9
        private const val COL_AVAILABILITY = 10
        private const val COL_HAS_ALARM = 11

        /** 予定を書き込めるカレンダーの一覧。 */
        fun writableCalendars(context: Context): List<WritableCalendar> {
            val cursor = context.contentResolver.query(
                Calendars.CONTENT_URI,
                arrayOf(
                    Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.OWNER_ACCOUNT
                ),
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
                arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
                "${Calendars.ACCOUNT_NAME} ASC, ${Calendars.CALENDAR_DISPLAY_NAME} ASC"
            ) ?: throw IOException("カレンダーを読み込めませんでした")
            return cursor.use {
                buildList {
                    while (it.moveToNext()) {
                        add(
                            WritableCalendar(
                                id = it.getLong(0),
                                name = it.getString(1).orEmpty(),
                                accountName = it.getString(2).orEmpty(),
                                ownerAccount = it.getString(3).orEmpty()
                            )
                        )
                    }
                }
            }
        }
    }
}
