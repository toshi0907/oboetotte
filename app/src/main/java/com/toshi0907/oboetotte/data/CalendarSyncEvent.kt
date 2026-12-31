package com.toshi0907.oboetotte.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * カレンダー同期([com.toshi0907.oboetotte.calendarsync.CalendarSync])で端末のカレンダーへ書き込んだ予定と
 * タスクの対応。[title]/[dtStart]は最後に書き込んだ内容で、予定からアプリの目印(CUSTOM_APP_URI)が
 * 失われた場合に、このアプリが作成した予定かどうかを確かめるために使う。[eventId]は端末固有の値のため、
 * [installId]が現在の端末のものと異なる行(自動バックアップで別端末から復元された行)は使わない。
 * ローカル/クラウドバックアップには含めない(詳細はdocs/architecture/calendar-sync.md)。
 */
@Entity(tableName = "calendar_sync_events")
data class CalendarSyncEvent(
    @PrimaryKey val taskId: Long,
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val dtStart: Long,
    val installId: String
)
