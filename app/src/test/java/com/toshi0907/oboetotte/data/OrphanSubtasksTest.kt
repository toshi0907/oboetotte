package com.toshi0907.oboetotte.data

import org.junit.Assert.assertEquals
import org.junit.Test

class OrphanSubtasksTest {
    @Test
    fun keepsTasksAndSubtasksWhoseParentExists() {
        assertEquals(emptySet<Long>(), orphanSubtaskIds(mapOf(1L to null, 2L to 1L, 3L to 2L)))
    }

    @Test
    fun findsSubtasksOfDeletedParentWithDescendants() {
        // 9は削除済み。2・3は9の配下、5は残っている1の配下。
        val parents = mapOf(1L to null, 2L to 9L, 3L to 2L, 4L to 3L, 5L to 1L)
        assertEquals(setOf(2L, 3L, 4L), orphanSubtaskIds(parents))
    }

    @Test
    fun terminatesOnCircularReference() {
        assertEquals(emptySet<Long>(), orphanSubtaskIds(mapOf(1L to 2L, 2L to 1L)))
        assertEquals(emptySet<Long>(), orphanSubtaskIds(emptyMap()))
    }
}
