package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class HolidayWallpaperPolicyTest {

    private val tz: TimeZone = TimeZone.getTimeZone("Europe/Kyiv")

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long {
        return Calendar.getInstance(tz).apply {
            set(year, month, day, hour, minute, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun beforeNewYearEvening_isInactive() {
        assertEquals(
            HolidayGreetingKind.NONE,
            HolidayWallpaperPolicy.activeHolidayGreeting(millis(2026, Calendar.DECEMBER, 31, 17, 59, 59), tz)
        )
    }

    @Test
    fun duringNewYearWindow_isActive() {
        assertTrue(HolidayWallpaperPolicy.isNewYear2027GreetingActive(millis(2026, Calendar.DECEMBER, 31, 18, 0, 0), tz))
        assertTrue(HolidayWallpaperPolicy.isNewYear2027GreetingActive(millis(2027, Calendar.JANUARY, 1, 0, 0, 1), tz))
        assertTrue(HolidayWallpaperPolicy.isNewYear2027GreetingActive(millis(2027, Calendar.JANUARY, 1, 23, 59, 59), tz))
    }

    @Test
    fun onJan2Midnight_newYearTurnsOffAutomatically() {
        assertEquals(
            HolidayGreetingKind.NONE,
            HolidayWallpaperPolicy.activeHolidayGreeting(millis(2027, Calendar.JANUARY, 2, 0, 0, 0), tz)
        )
    }

    @Test
    fun christmas2027Window_matchesExactSchedule() {
        assertFalse(HolidayWallpaperPolicy.isChristmas2027GreetingActive(millis(2027, Calendar.JANUARY, 6, 9, 59, 59), tz))
        assertTrue(HolidayWallpaperPolicy.isChristmas2027GreetingActive(millis(2027, Calendar.JANUARY, 6, 10, 0, 0), tz))
        assertTrue(HolidayWallpaperPolicy.isChristmas2027GreetingActive(millis(2027, Calendar.JANUARY, 7, 15, 30, 0), tz))
        assertTrue(HolidayWallpaperPolicy.isChristmas2027GreetingActive(millis(2027, Calendar.JANUARY, 7, 23, 59, 59), tz))
        assertFalse(HolidayWallpaperPolicy.isChristmas2027GreetingActive(millis(2027, Calendar.JANUARY, 8, 0, 0, 0), tz))
        assertEquals(
            HolidayGreetingKind.NONE,
            HolidayWallpaperPolicy.activeHolidayGreeting(millis(2027, Calendar.JANUARY, 8, 0, 0, 0), tz)
        )
    }
}
