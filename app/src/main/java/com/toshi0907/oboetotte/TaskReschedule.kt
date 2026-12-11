package com.toshi0907.oboetotte

import com.toshi0907.oboetotte.data.Task
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 期限切れタスクのリスケ(リスケジュール)の選択肢。元の期限の日付に加算し、時刻は元の期限のまま引き継ぐ
 * (詳細はdocs/architecture/task-reschedule.md)。
 */
enum class RescheduleOption(val label: String) {
    ONE_DAY("1日後"),
    ONE_WEEK("1週間後"),
    ONE_MONTH("1ヶ月後");

    /** [date]にこの選択肢の期間を加えた日付。1ヶ月後で該当日が無い月は月末に丸める(java.timeの挙動)。 */
    fun apply(date: LocalDate): LocalDate = when (this) {
        ONE_DAY -> date.plusDays(1)
        ONE_WEEK -> date.plusWeeks(1)
        ONE_MONTH -> date.plusMonths(1)
    }
}

/**
 * [dueAt]の日付(ローカルタイムゾーン)を[option]の分だけ進めた期限。時刻(時・分・秒)は元の期限のまま。
 * 夏時間の切り替え等で元の時刻が存在しない日は[java.time.ZonedDateTime]の規則で補正される。
 */
fun rescheduledDueAt(dueAt: Long, option: RescheduleOption, zone: ZoneId = ZoneId.systemDefault()): Long {
    val dateTime = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDateTime()
    return option.apply(dateTime.toLocalDate())
        .atTime(dateTime.toLocalTime())
        .atZone(zone)
        .toInstant()
        .toEpochMilli()
}

/**
 * 不定期([RepeatRule.CUSTOM_DATES])タスクをリスケした際の日付リスト。元の期限の日付を新しい期限の日付に
 * 置き換える(既に含まれていれば統合)。元の期限の日付がリストに無かった場合も新しい期限の日付は追加し、
 * 期限と日付リストが食い違わないようにする。
 */
fun rescheduledRepeatDates(
    repeatDates: String?,
    oldDueAt: Long,
    newDueAt: Long,
    zone: ZoneId = ZoneId.systemDefault()
): String? {
    val oldDate = Instant.ofEpochMilli(oldDueAt).atZone(zone).toLocalDate()
    val newDate = Instant.ofEpochMilli(newDueAt).atZone(zone).toLocalDate()
    return RepeatRule.formatDates(RepeatRule.parseDates(repeatDates).filter { it != oldDate } + newDate)
}

/** [task]を[option]でリスケした結果。期限が無いタスクはnull。 */
fun Task.rescheduled(option: RescheduleOption, zone: ZoneId = ZoneId.systemDefault()): Task? {
    val oldDueAt = dueAt ?: return null
    val newDueAt = rescheduledDueAt(oldDueAt, option, zone)
    return copy(
        dueAt = newDueAt,
        repeatDates = if (repeatRule == RepeatRule.CUSTOM_DATES) {
            rescheduledRepeatDates(repeatDates, oldDueAt, newDueAt, zone)
        } else {
            repeatDates
        }
    )
}
