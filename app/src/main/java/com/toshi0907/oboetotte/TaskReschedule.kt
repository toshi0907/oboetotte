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
 * リスケボタンを出せるタスクか。不定期([RepeatRule.CUSTOM_DATES])は期限の日付が予定日リストに含まれ、
 * 期限を後ろへずらすと間の予定日が飛ばされて消えてしまうため対象外とする。
 */
fun Task.canReschedule(): Boolean = dueAt != null && repeatRule != RepeatRule.CUSTOM_DATES

/** [task]を[option]でリスケした結果(期限のみ変更)。リスケ対象外([canReschedule]がfalse)ならnull。 */
fun Task.rescheduled(option: RescheduleOption, zone: ZoneId = ZoneId.systemDefault()): Task? {
    if (!canReschedule()) return null
    val oldDueAt = dueAt ?: return null
    return copy(dueAt = rescheduledDueAt(oldDueAt, option, zone))
}

/**
 * 通知のスヌーズ画面・詳細画面からのワンタップ延期の選択肢(Issue #157)。リスケ([RescheduleOption])と異なり
 * **タップ時点の現在日時**を基準に、設定画面「期限のクイック選択」の時刻([DueTimePresetSettings])へ期限を移す。
 */
enum class PostponeOption(val label: String) {
    /** タップ時点の当日の「夜」の時刻。既に過ぎていれば選べない。 */
    TONIGHT("今夜"),

    /** タップ時点の翌日の「朝」の時刻。 */
    TOMORROW_MORNING("明日の朝");

    /**
     * [now]を基準にしたこの選択肢の延期先(epoch millis)。[minutesOfDay]は[DueTimePresetSettings.getAll]の値
     * (欠けている時間帯は既定値)。延期先が[now]以前(「今夜」の時刻を既に過ぎた場合)、または[currentDueAt]
     * (現在の期限)以前になる場合(延期のつもりが前倒しになってしまうため)はnull。
     */
    fun targetAt(
        now: Long,
        minutesOfDay: Map<DueTimeSlot, Int>,
        currentDueAt: Long? = null,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val target = when (this) {
            TONIGHT -> todayAtMinuteOfDay(
                now,
                minutesOfDay[DueTimeSlot.NIGHT] ?: DueTimeSlot.NIGHT.defaultMinuteOfDay,
                zone
            )
            TOMORROW_MORNING -> tomorrowAtMinuteOfDay(
                now,
                minutesOfDay[DueTimeSlot.MORNING] ?: DueTimeSlot.MORNING.defaultMinuteOfDay,
                zone
            )
        }
        return target.takeIf { it > now && (currentDueAt == null || it > currentDueAt) }
    }
}
