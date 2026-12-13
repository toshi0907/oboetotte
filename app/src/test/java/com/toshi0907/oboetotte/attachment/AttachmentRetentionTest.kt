package com.toshi0907.oboetotte.attachment

import com.toshi0907.oboetotte.data.TaskAttachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentRetentionTest {
    private fun attachment(id: Long, createdAt: Long) = TaskAttachment(
        id = id,
        taskId = 1,
        fileName = "f$id",
        storedFileName = "s$id",
        sizeBytes = 1,
        createdAt = createdAt
    )

    @Test
    fun normalizeKeepCount_keepsValidValueForRepeatingTask() {
        assertEquals(3, AttachmentRetention.normalizeKeepCount(3, "WEEKLY"))
        assertEquals(1, AttachmentRetention.normalizeKeepCount(1, "DAILY"))
        assertEquals(99, AttachmentRetention.normalizeKeepCount(99, "MONTHLY"))
    }

    @Test
    fun normalizeKeepCount_fallsBackToKeepAll() {
        assertNull(AttachmentRetention.normalizeKeepCount(3, null))
        assertNull(AttachmentRetention.normalizeKeepCount(0, "WEEKLY"))
        assertNull(AttachmentRetention.normalizeKeepCount(100, "WEEKLY"))
        assertNull(AttachmentRetention.normalizeKeepCount(null, "WEEKLY"))
    }

    @Test
    fun parseKeepCount() {
        assertEquals(5, AttachmentRetention.parseKeepCount(" 5 "))
        assertNull(AttachmentRetention.parseKeepCount(""))
        assertNull(AttachmentRetention.parseKeepCount("0"))
        assertNull(AttachmentRetention.parseKeepCount("100"))
        assertNull(AttachmentRetention.parseKeepCount("a"))
    }

    @Test
    fun attachmentsToPrune_removesOldestBeyondKeepCount() {
        val list = listOf(attachment(3, 300), attachment(1, 100), attachment(2, 200))
        assertEquals(listOf(1L, 2L), AttachmentRetention.attachmentsToPrune(list, 1).map { it.id })
        assertEquals(listOf(1L), AttachmentRetention.attachmentsToPrune(list, 2).map { it.id })
        assertTrue(AttachmentRetention.attachmentsToPrune(list, 3).isEmpty())
        assertTrue(AttachmentRetention.attachmentsToPrune(list, 5).isEmpty())
    }

    @Test
    fun attachmentsToPrune_usesIdNotCreatedAt() {
        // 時計の巻き戻し等で、新しく追加した添付(id大)の追加日時が古い添付より前になっていても残す。
        val list = listOf(attachment(5, 100), attachment(4, 900))
        assertEquals(listOf(4L), AttachmentRetention.attachmentsToPrune(list, 1).map { it.id })
    }

    @Test
    fun label() {
        assertEquals("すべて保持", AttachmentRetention.label(null))
        assertEquals("最新2件", AttachmentRetention.label(2))
    }
}
