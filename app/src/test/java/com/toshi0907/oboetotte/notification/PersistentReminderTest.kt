package com.toshi0907.oboetotte.notification

import com.toshi0907.oboetotte.data.Task
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentReminderTest {
    private val now = 1_000_000L
    private val task = Task(id = 1, title = "薬", dueAt = now, persistentNotification = true)

    @Test
    fun 期限到来済みの未完了タスクは表示する() {
        assertTrue(PersistentReminder.shouldShow(task, now))
        assertTrue(PersistentReminder.shouldShow(task.copy(dueAt = now - 1), now))
    }

    @Test
    fun 期限前や期限なしは表示しない() {
        assertFalse(PersistentReminder.shouldShow(task.copy(dueAt = now + 1), now))
        assertFalse(PersistentReminder.shouldShow(task.copy(dueAt = null), now))
    }

    @Test
    fun 完了済みは表示しない() {
        assertFalse(PersistentReminder.shouldShow(task.copy(isDone = true), now))
    }

    @Test
    fun 通常の通知や通知のみタスクは対象外() {
        assertFalse(PersistentReminder.shouldShow(task.copy(persistentNotification = false), now))
        assertFalse(PersistentReminder.shouldShow(task.copy(notifyOnlyMode = true), now))
    }
}
