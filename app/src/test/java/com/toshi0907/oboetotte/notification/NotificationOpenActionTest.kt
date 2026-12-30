package com.toshi0907.oboetotte.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationOpenActionTest {
    private val url = "https://example.com"

    @Test
    fun select_prefersLinkOverAttachment() {
        assertEquals(NotificationOpenAction.Link(url), NotificationOpenAction.select(url, 1L) { true })
        assertEquals(NotificationOpenAction.Link(url), NotificationOpenAction.select(url, 1L) { false })
    }

    @Test
    fun select_usesAttachmentWhenNoLink() {
        assertEquals(NotificationOpenAction.Attachment(1L), NotificationOpenAction.select(null, 1L) { true })
        assertEquals(NotificationOpenAction.Attachment(1L), NotificationOpenAction.select(" ", 1L) { true })
    }

    @Test
    fun select_returnsNullWhenNeitherExists() {
        assertNull(NotificationOpenAction.select(null, 1L) { false })
    }
}
