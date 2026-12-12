package com.toshi0907.oboetotte

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RepeatRuleTest {
    private val tokyo = ZoneId.of("Asia/Tokyo")

    private fun millis(dateTime: String, zone: ZoneId = tokyo): Long =
        LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun afterCompletion_usesCompletionDateAndKeepsDueTime() {
        val next = RepeatRule.nextDueAtAfterCompletion(
            currentDueAt = millis("2026-01-10T09:00"),
            completedAt = millis("2026-01-05T22:30"),
            intervalDays = 30,
            zone = tokyo
        )
        assertEquals(millis("2026-02-04T09:00"), next)
    }

    @Test
    fun afterCompletion_completedAfterDue_startsFromActualCompletionDate() {
        val next = RepeatRule.nextDueAtAfterCompletion(
            currentDueAt = millis("2026-01-10T09:00"),
            completedAt = millis("2026-01-20T15:00"),
            intervalDays = 30,
            zone = tokyo
        )
        assertEquals(millis("2026-02-19T09:00"), next)
    }

    @Test
    fun afterCompletion_keepsLocalTimeAcrossDstChange() {
        val newYork = ZoneId.of("America/New_York")
        val next = RepeatRule.nextDueAtAfterCompletion(
            currentDueAt = millis("2026-03-01T09:00", newYork),
            completedAt = millis("2026-03-01T10:00", newYork),
            intervalDays = 14,
            zone = newYork
        )
        assertEquals(millis("2026-03-15T09:00", newYork), next)
    }

    private fun dates(vararg values: String): List<LocalDate> = values.map { LocalDate.parse(it) }

    @Test
    fun parseDates_sortsDedupesAndDropsInvalid() {
        assertEquals(
            dates("2026-12-01", "2026-12-15"),
            RepeatRule.parseDates("2026-12-15, 2026-12-01,invalid,2026-12-15,2026-13-40")
        )
        assertEquals(emptyList<LocalDate>(), RepeatRule.parseDates(null))
        assertEquals(emptyList<LocalDate>(), RepeatRule.parseDates(""))
    }

    @Test
    fun formatDates_roundTripsAndReturnsNullWhenEmpty() {
        assertEquals("2026-12-01,2026-12-15", RepeatRule.formatDates(dates("2026-12-15", "2026-12-01")))
        assertNull(RepeatRule.formatDates(emptyList()))
    }

    @Test
    fun customDates_nextIsNearestLaterDateWithSameTime() {
        val next = RepeatRule.nextDueAtCustomDates(
            current = millis("2026-12-01T09:30"),
            dates = dates("2026-11-20", "2026-12-01", "2026-12-24", "2026-12-10"),
            zone = tokyo
        )
        assertEquals(millis("2026-12-10T09:30"), next)
    }

    @Test
    fun customDates_returnsNullAfterLastDate() {
        val next = RepeatRule.nextDueAtCustomDates(
            current = millis("2026-12-24T09:30"),
            dates = dates("2026-12-01", "2026-12-24"),
            zone = tokyo
        )
        assertNull(next)
    }

    @Test
    fun nextDueAt_customDatesReturnsCurrentWhenNoneLeft() {
        val current = millis("2026-12-24T09:30")
        assertEquals(current, RepeatRule.nextDueAt(current, RepeatRule.CUSTOM_DATES, emptySet(), dates("2026-12-01")))
    }

    @Test
    fun alignCustomDates_dropsPastDatesAndAlignsDueToEarliest() {
        val aligned = RepeatRule.alignCustomDates(
            dueAt = millis("2026-11-25T18:00"),
            dates = setOf(LocalDate.parse("2026-12-05"), LocalDate.parse("2026-11-20"), LocalDate.parse("2026-11-21")),
            today = LocalDate.parse("2026-11-21"),
            zone = tokyo
        )
        assertEquals(millis("2026-11-21T18:00") to dates("2026-11-21", "2026-12-05"), aligned)
    }

    @Test
    fun alignCustomDates_returnsNullWhenOnlyPastDates() {
        val aligned = RepeatRule.alignCustomDates(
            dueAt = millis("2026-11-25T18:00"),
            dates = dates("2026-11-01"),
            today = LocalDate.parse("2026-11-21"),
            zone = tokyo
        )
        assertNull(aligned)
    }

    @Test
    fun alignCustomDates_capsAtMaxCount() {
        val start = LocalDate.parse("2027-01-01")
        val many = (0 until 150).map { start.plusDays(it.toLong()) }
        val aligned = RepeatRule.alignCustomDates(millis("2026-11-25T18:00"), many, LocalDate.parse("2026-11-21"), tokyo)
        assertEquals(RepeatRule.MAX_CUSTOM_DATES, aligned?.second?.size)
    }

    // ---- 祝日スキップ・一時停止期間(skipToValid) ----

    private fun date(value: String): LocalDate = LocalDate.parse(value)

    @Test
    fun skipToValid_noSkipSettings_returnsCandidate() {
        val candidate = millis("2026-01-12T09:00")
        assertEquals(candidate, RepeatRule.skipToValid(candidate, RepeatRule.DAILY, emptySet(), SkipSettings(), tokyo))
    }

    @Test
    fun skipToValid_weeklyDaysOnHoliday_movesToNextSelectedDay() {
        // 2026-01-12(月)は成人の日。月・水・金の繰り返しなら水曜(1/14)へ進める。
        val next = RepeatRule.skipToValid(
            millis("2026-01-12T09:00"),
            RepeatRule.WEEKLY_DAYS,
            setOf(1, 3, 5),
            SkipSettings(holidays = setOf(date("2026-01-12"))),
            tokyo
        )
        assertEquals(millis("2026-01-14T09:00"), next)
    }

    @Test
    fun skipToValid_weeklyOnHoliday_skipsToFollowingWeek() {
        val next = RepeatRule.skipToValid(
            millis("2026-01-12T09:00"),
            RepeatRule.WEEKLY,
            emptySet(),
            SkipSettings(holidays = setOf(date("2026-01-12"))),
            tokyo
        )
        assertEquals(millis("2026-01-19T09:00"), next)
    }

    @Test
    fun skipToValid_dailyWithPause_skipsWholePeriodInclusive() {
        val next = RepeatRule.skipToValid(
            millis("2026-12-28T07:30"),
            RepeatRule.DAILY,
            emptySet(),
            SkipSettings(pauseStart = date("2026-12-28"), pauseEnd = date("2027-01-03")),
            tokyo
        )
        assertEquals(millis("2027-01-04T07:30"), next)
    }

    @Test
    fun skipToValid_pauseAndHolidayCombined() {
        // 一時停止の翌日(1/4)が祝日扱いなら、さらに次の日へ進める。
        val next = RepeatRule.skipToValid(
            millis("2027-01-01T08:00"),
            RepeatRule.DAILY,
            emptySet(),
            SkipSettings(
                holidays = setOf(date("2027-01-04")),
                pauseStart = date("2027-01-01"),
                pauseEnd = date("2027-01-03")
            ),
            tokyo
        )
        assertEquals(millis("2027-01-05T08:00"), next)
    }

    @Test
    fun skipToValid_afterCompletion_advancesOneDayAtATime() {
        val next = RepeatRule.skipToValid(
            millis("2026-05-03T10:00"),
            RepeatRule.AFTER_COMPLETION,
            emptySet(),
            SkipSettings(holidays = setOf(date("2026-05-03"), date("2026-05-04"), date("2026-05-05"), date("2026-05-06"))),
            tokyo
        )
        assertEquals(millis("2026-05-07T10:00"), next)
    }

    @Test
    fun skipToValid_customDates_notSupported() {
        val candidate = millis("2026-01-12T09:00")
        val next = RepeatRule.skipToValid(
            candidate,
            RepeatRule.CUSTOM_DATES,
            emptySet(),
            SkipSettings(holidays = setOf(date("2026-01-12"))),
            tokyo
        )
        assertEquals(candidate, next)
    }

    @Test
    fun skipSettings_invalidPause_isIgnored() {
        val skip = SkipSettings(pauseStart = date("2026-02-10"), pauseEnd = date("2026-02-01"))
        assertEquals(true, skip.isEmpty)
        assertEquals(false, skip.isSkipped(date("2026-02-05")))
    }

    @Test
    fun supportsSkip_onlyKnownNonCustomRules() {
        assertEquals(true, RepeatRule.supportsSkip(RepeatRule.WEEKLY_DAYS))
        assertEquals(true, RepeatRule.supportsSkip(RepeatRule.AFTER_COMPLETION))
        assertEquals(false, RepeatRule.supportsSkip(RepeatRule.CUSTOM_DATES))
        assertEquals(false, RepeatRule.supportsSkip("FOO"))
        assertEquals(false, RepeatRule.supportsSkip(null))
    }

    @Test
    fun isValidPause_limitsLengthAndYears() {
        assertEquals(true, RepeatRule.isValidPause(date("2026-12-28"), date("2027-01-03")))
        assertEquals(true, RepeatRule.isValidPause(date("2027-01-01"), date("2028-01-01")))
        assertEquals(false, RepeatRule.isValidPause(date("2027-01-01"), date("2028-01-02")))
        assertEquals(false, RepeatRule.isValidPause(date("2027-01-02"), date("2027-01-01")))
        assertEquals(false, RepeatRule.isValidPause(LocalDate.MAX, LocalDate.MAX))
    }

    @Test
    fun skipToValid_dailyWithLongestPause_leavesPause() {
        val next = RepeatRule.skipToValid(
            millis("2027-01-01T09:00"),
            RepeatRule.DAILY,
            emptySet(),
            SkipSettings(pauseStart = date("2027-01-01"), pauseEnd = date("2028-01-01")),
            tokyo
        )
        assertEquals(millis("2028-01-02T09:00"), next)
    }
}
