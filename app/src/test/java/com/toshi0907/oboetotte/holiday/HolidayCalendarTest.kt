package com.toshi0907.oboetotte.holiday

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HolidayCalendarTest {
    @Test
    fun parseApiResponse_extractsDateKeys() {
        val body = """{"2026-01-01":"元日","2026-01-12": "成人の日","bad-key":"x","2026-13-01":"不正"}"""
        assertEquals(
            setOf(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-12")),
            HolidayCalendar.parseApiResponse(body)
        )
    }

    @Test
    fun storedFormat_roundTrips() {
        val dates = setOf(LocalDate.parse("2026-05-05"), LocalDate.parse("2026-01-01"))
        val stored = HolidayCalendar.formatStored(dates)
        assertEquals("2026-01-01,2026-05-05", stored)
        assertEquals(dates, HolidayCalendar.parseStored(stored))
    }
}
