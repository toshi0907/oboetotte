package com.toshi0907.oboetotte.calendarsync

import com.toshi0907.oboetotte.data.CalendarSyncEvent
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskTag
import com.toshi0907.oboetotte.data.titleWithTags
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** 終日予定1日分の長さ(終日予定はUTCの0時〜翌日0時で表す)。 */
internal const val ALL_DAY_MILLIS = 24L * 60 * 60 * 1000

/** タスクから求めた、カレンダーにあるべき終日予定。[dtStart]は期限日のUTC 0時。 */
internal data class DesiredEvent(val taskId: Long, val title: String, val dtStart: Long)

/** カレンダーに現在ある、このアプリが作成した予定。 */
internal data class ExistingEvent(
    val eventId: Long,
    val calendarId: Long,
    val taskId: Long,
    val title: String?,
    val dtStart: Long?,
    val dtEnd: Long?,
    val isAllDay: Boolean,
    /** カレンダー側の編集で繰り返しの予定(またはその一部)に変えられているか。 */
    val isRecurring: Boolean,
    /** 「空き時間」扱いか。 */
    val isFree: Boolean = true,
    /** リマインダーが付いているか。 */
    val hasReminder: Boolean = false
) {
    // DTENDの代わりに長さで持つ同期アダプターがあっても毎回更新し続けないよう、DTENDが無い場合は一致とみなす。
    fun matches(desired: DesiredEvent): Boolean =
        title == desired.title && dtStart == desired.dtStart && isAllDay &&
            (dtEnd == null || dtEnd == desired.dtStart + ALL_DAY_MILLIS)

    /**
     * 書き直す必要が無いか。空き時間・リマインダーはカレンダー側の都合でも変わりうるため、作成元の確認
     * ([isSameAsWritten])に使う[matches]には含めず、ここでのみ確かめる。
     */
    fun isUpToDate(desired: DesiredEvent): Boolean = matches(desired) && isFree && !hasReminder
}

/** カレンダーを「あるべき状態」にするための操作。 */
internal data class CalendarSyncPlan(
    val deletes: List<ExistingEvent>,
    val updates: List<Pair<ExistingEvent, DesiredEvent>>,
    val unchanged: List<Pair<ExistingEvent, DesiredEvent>>,
    val inserts: List<DesiredEvent>
)

/**
 * カレンダーに書き込む予定の一覧。対象は未完了・期限ありの親タスクで、繰り返しタスクは現在の未完了分のみ。
 * タイトルは`15:00 [太郎] 買い物`の形式(タスク名・タグ名・時刻以外の情報は書き込まない)。
 */
internal fun desiredCalendarEvents(tasks: List<Task>, tags: List<TaskTag>, zone: ZoneId): List<DesiredEvent> =
    tasks.mapNotNull { task ->
        val dueAt = task.dueAt ?: return@mapNotNull null
        if (task.isDone || task.parentTaskId != null) return@mapNotNull null
        val due = Instant.ofEpochMilli(dueAt).atZone(zone)
        DesiredEvent(
            taskId = task.id,
            title = "%02d:%02d ".format(due.hour, due.minute) + task.titleWithTags(tags),
            dtStart = due.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
    }

/**
 * [existing](このアプリが作成した予定のみ)を[desired]に一致させる操作を求める。書き込み先
 * ([targetCalendarId])以外のカレンダーにある予定・対応するタスクが無い予定・重複した予定は削除する。
 */
internal fun planCalendarSync(
    desired: List<DesiredEvent>,
    existing: List<ExistingEvent>,
    targetCalendarId: Long?
): CalendarSyncPlan {
    val existingByTask = existing.groupBy { it.taskId }
    val updates = mutableListOf<Pair<ExistingEvent, DesiredEvent>>()
    val unchanged = mutableListOf<Pair<ExistingEvent, DesiredEvent>>()
    val inserts = mutableListOf<DesiredEvent>()
    val keptIds = mutableSetOf<Long>()
    for (event in desired) {
        // 繰り返しに変えられた予定は、日時の列の持ち方が異なり更新では戻せないため作り直す。
        val current = existingByTask[event.taskId].orEmpty()
            .filter { it.calendarId == targetCalendarId && !it.isRecurring }
            .sortedBy { it.eventId }
            .let { candidates -> candidates.firstOrNull { it.isUpToDate(event) } ?: candidates.firstOrNull() }
        when {
            current == null -> inserts += event
            current.isUpToDate(event) -> unchanged += current to event
            else -> updates += current to event
        }
        if (current != null) keptIds += current.eventId
    }
    return CalendarSyncPlan(
        deletes = existing.filter { it.eventId !in keptIds },
        updates = updates,
        unchanged = unchanged,
        inserts = inserts
    )
}

/**
 * アプリの目印が失われた(カレンダーの同期アダプターが列を保持しない等)[event]が、対応表の[record]で
 * 書き込んだ予定そのものと確かめられるか。書き込んだ内容から変わっていれば作成元を断定できないためfalse。
 */
internal fun isSameAsWritten(event: ExistingEvent, record: CalendarSyncEvent): Boolean =
    event.eventId == record.eventId && event.calendarId == record.calendarId && !event.isRecurring &&
        event.matches(DesiredEvent(record.taskId, record.title, record.dtStart))
