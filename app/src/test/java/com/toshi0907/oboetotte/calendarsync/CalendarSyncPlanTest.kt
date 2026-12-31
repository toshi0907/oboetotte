package com.toshi0907.oboetotte.calendarsync

import com.toshi0907.oboetotte.data.CalendarSyncEvent
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskTag
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarSyncPlanTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val dayStart = Instant.parse("2026-01-10T00:00:00Z").toEpochMilli()
    private val desired = DesiredEvent(taskId = 1, title = "15:00 買い物", dtStart = dayStart)

    private fun existing(
        eventId: Long = 100,
        calendarId: Long = 5,
        taskId: Long = 1,
        title: String? = "15:00 買い物",
        dtStart: Long? = dayStart,
        dtEnd: Long? = dayStart + ALL_DAY_MILLIS,
        isAllDay: Boolean = true,
        isRecurring: Boolean = false
    ) = ExistingEvent(eventId, calendarId, taskId, title, dtStart, dtEnd, isAllDay, isRecurring)

    private fun due(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun titleHasTimeAndTagsAndDateIsLocal() {
        // JSTでは1/10 00:05(UTCでは前日)。
        val task = Task(id = 1, title = "買い物", dueAt = due("2026-01-09T15:05:00Z"), tagIds = "3")
        assertEquals(
            listOf(DesiredEvent(1, "00:05 [太郎] 買い物", dayStart)),
            desiredCalendarEvents(listOf(task), listOf(TaskTag(id = 3, name = "太郎")), zone)
        )
    }

    @Test
    fun excludesDoneSubtaskAndNoDue() {
        val dueAt = due("2026-01-10T06:00:00Z")
        val tasks = listOf(
            Task(id = 1, title = "完了", dueAt = dueAt, isDone = true),
            Task(id = 2, title = "サブ", dueAt = dueAt, parentTaskId = 9),
            Task(id = 3, title = "期限なし"),
            Task(id = 4, title = "対象", dueAt = dueAt, repeatRule = "DAILY")
        )
        assertEquals(listOf(4L), desiredCalendarEvents(tasks, emptyList(), zone).map { it.taskId })
    }

    @Test
    fun insertsWhenMissingAndKeepsWhenSame() {
        assertEquals(listOf(desired), planCalendarSync(listOf(desired), emptyList(), 5).inserts)
        val plan = planCalendarSync(listOf(desired), listOf(existing()), 5)
        assertEquals(listOf(existing() to desired), plan.unchanged)
        assertTrue(plan.inserts.isEmpty() && plan.updates.isEmpty() && plan.deletes.isEmpty())
    }

    @Test
    fun revertsEditsMadeInCalendar() {
        listOf(
            existing(title = "変更"),
            existing(dtStart = dayStart + ALL_DAY_MILLIS),
            existing(dtEnd = dayStart + 2 * ALL_DAY_MILLIS),
            existing(isAllDay = false),
            existing().copy(isFree = false),
            existing().copy(hasReminder = true)
        ).forEach {
            assertEquals(listOf(it to desired), planCalendarSync(listOf(desired), listOf(it), 5).updates)
        }
    }

    @Test
    fun recreatesEventTurnedIntoRecurring() {
        val event = existing(isRecurring = true)
        val plan = planCalendarSync(listOf(desired), listOf(event), 5)
        assertEquals(listOf(event), plan.deletes)
        assertEquals(listOf(desired), plan.inserts)
    }

    @Test
    fun movesToNewCalendar() {
        val old = existing(calendarId = 4)
        val plan = planCalendarSync(listOf(desired), listOf(old), 5)
        assertEquals(listOf(old), plan.deletes)
        assertEquals(listOf(desired), plan.inserts)
    }

    @Test
    fun deletesOrphansAndDuplicates() {
        val edited = existing(eventId = 99, title = "変更")
        val same = existing(eventId = 100)
        val orphan = existing(eventId = 101, taskId = 2)
        val plan = planCalendarSync(listOf(desired), listOf(edited, same, orphan), 5)
        assertEquals(listOf(same to desired), plan.unchanged)
        assertEquals(listOf(edited, orphan), plan.deletes)
    }

    @Test
    fun deletesAllWhenDisabled() {
        val plan = planCalendarSync(emptyList(), listOf(existing()), null)
        assertEquals(listOf(existing()), plan.deletes)
    }

    @Test
    fun unmarkedEventIsOwnedOnlyWhenContentIsAsWritten() {
        val record = CalendarSyncEvent(1, 100, 5, "15:00 買い物", dayStart, "id")
        assertTrue(isSameAsWritten(existing(), record))
        assertTrue(isSameAsWritten(existing().copy(isFree = false, hasReminder = true), record))
        assertFalse(isSameAsWritten(existing(title = "会議"), record))
        assertFalse(isSameAsWritten(existing(calendarId = 6), record))
        assertFalse(isSameAsWritten(existing(isRecurring = true), record))
    }
}
