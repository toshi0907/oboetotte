package com.toshi0907.oboetotte

import com.toshi0907.oboetotte.data.Task
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentlyCompletedTest {
    private val completedAt = 1_000_000_000L
    private val done = Task(id = 1, title = "完了", isDone = true, completedAt = completedAt)

    @Test
    fun visibleOnlyWithinWindow() {
        assertTrue(done.isRecentlyCompleted(completedAt, 10))
        assertTrue(done.isRecentlyCompleted(completedAt + 10 * 60_000L - 1, 10))
        assertFalse(done.isRecentlyCompleted(completedAt + 10 * 60_000L, 10))
    }

    @Test
    fun zeroMinutes_hidesImmediately() {
        assertFalse(done.isRecentlyCompleted(completedAt, 0))
    }

    @Test
    fun notDoneOrUnknownOrFutureCompletion_isNotRecent() {
        assertFalse(done.copy(isDone = false, completedAt = null).isRecentlyCompleted(completedAt, 10))
        assertFalse(done.copy(completedAt = null).isRecentlyCompleted(completedAt, 10))
        assertFalse(done.isRecentlyCompleted(completedAt - 1, 10))
    }
}
