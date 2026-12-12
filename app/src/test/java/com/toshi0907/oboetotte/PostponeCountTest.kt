package com.toshi0907.oboetotte

import com.toshi0907.oboetotte.data.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostponeCountTest {
    private val task = Task(id = 1, title = "t", dueAt = 1_000L, postponeCount = 2)

    @Test
    fun later_increments() {
        assertEquals(3, task.postponeCountAfterDueChange(2_000L))
    }

    @Test
    fun earlierOrSame_doesNotIncrement() {
        assertEquals(2, task.postponeCountAfterDueChange(500L))
        assertEquals(2, task.postponeCountAfterDueChange(1_000L))
    }

    @Test
    fun addingOrRemovingDue_doesNotIncrement() {
        assertEquals(2, task.copy(dueAt = null).postponeCountAfterDueChange(2_000L))
        assertEquals(2, task.postponeCountAfterDueChange(null))
    }

    @Test
    fun doneTask_doesNotIncrement() {
        assertEquals(2, task.copy(isDone = true).postponeCountAfterDueChange(2_000L))
    }

    @Test
    fun label_hiddenWhenZero() {
        assertNull(task.copy(postponeCount = 0).postponeCountLabel())
        assertEquals("↷2", task.postponeCountLabel())
        assertNull(task.copy(dueAt = null).postponeCountLabel())
    }

    @Test
    fun highlight_atOrAboveThreshold() {
        assertFalse(task.isPostponeHighlighted(3))
        assertTrue(task.isPostponeHighlighted(2))
        assertTrue(task.isPostponeHighlighted(1))
        assertFalse(task.copy(postponeCount = 0).isPostponeHighlighted(1))
    }
}
