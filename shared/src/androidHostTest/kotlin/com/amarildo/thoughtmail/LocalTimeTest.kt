package com.amarildo.thoughtmail

import java.util.Locale
import java.util.TimeZone
import kotlin.test.*

class LocalTimeTest {
    private val zone = TimeZone.getDefault()
    private val locale = Locale.getDefault()

    @AfterTest fun restore() {
        TimeZone.setDefault(zone)
        Locale.setDefault(locale)
    }

    @Test fun usesDeviceTimeZoneAndLanguage() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Rome"))
        Locale.setDefault(Locale.ITALY)
        assertEquals("1 gen, 00:30", localTime(1767223800000))
        assertEquals("1 lug, 01:30", localTime(1782862200000))
    }
}
