package com.toshi0907.oboetotte.data

import com.toshi0907.oboetotte.TaskViewModel
import com.toshi0907.oboetotte.matchesTagFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskTagsTest {
    private val tags = listOf(TaskTag(id = 1, name = "太郎"), TaskTag(id = 2, name = "花子"))

    @Test
    fun parse_ignoresInvalidValuesAndSorts() {
        assertEquals(listOf(1L, 3L), TaskTags.parse("3, x,1,,-2,3"))
        assertEquals(emptyList<Long>(), TaskTags.parse(null))
        assertEquals(emptyList<Long>(), TaskTags.parse(" "))
    }

    @Test
    fun format_returnsNullForEmpty() {
        assertNull(TaskTags.format(emptyList()))
        assertEquals("1,2", TaskTags.format(listOf(2L, 1L, 2L)))
    }

    @Test
    fun titleWithTags_prefixesTagNamesInTagOrder() {
        val task = Task(title = "買い物", tagIds = "2,1")
        assertEquals("[太郎][花子] 買い物", task.titleWithTags(tags))
    }

    @Test
    fun titleWithTags_ignoresUnknownTags() {
        assertEquals("買い物", Task(title = "買い物", tagIds = "9").titleWithTags(tags))
        assertEquals("買い物", Task(title = "買い物").titleWithTags(tags))
    }

    @Test
    fun matchesTagFilter() {
        val tagged = Task(title = "a", tagIds = "1,2")
        val untagged = Task(title = "b")
        assertTrue(tagged.matchesTagFilter(null))
        assertTrue(tagged.matchesTagFilter(2L))
        assertFalse(tagged.matchesTagFilter(3L))
        assertFalse(tagged.matchesTagFilter(TaskViewModel.UNASSIGNED_TAG_ID))
        assertTrue(untagged.matchesTagFilter(TaskViewModel.UNASSIGNED_TAG_ID))
        assertFalse(untagged.matchesTagFilter(1L))
    }
}
