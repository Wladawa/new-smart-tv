package com.example.smarttvtuner

import java.util.Calendar
import java.util.TimeZone

enum class HolidayGreetingKind {
    NONE,
    NEW_YEAR_2027,
    CHRISTMAS_2027
}

/**
 * Праздничная политика сезонных заставок и обоев New Smart (по локальному времени устройства):
 * - Новый год 2027: с 31.12.2026 18:00:00 по 01.01.2027 23:59:59 (отключается 02.01.2027 00:00:00).
 * - Рождество 2027: с 06.01.2027 10:00:00 по 07.01.2027 23:59:59 (отключается 08.01.2027 00:00:00).
 */
object HolidayWallpaperPolicy {

    fun activeHolidayGreeting(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): HolidayGreetingKind {
        val nyStart = calMillis(timeZone, 2026, Calendar.DECEMBER, 31, 18, 0, 0)
        val nyEndExclusive = calMillis(timeZone, 2027, Calendar.JANUARY, 2, 0, 0, 0)
        if (nowMillis in nyStart until nyEndExclusive) {
            return HolidayGreetingKind.NEW_YEAR_2027
        }

        val xmasStart = calMillis(timeZone, 2027, Calendar.JANUARY, 6, 10, 0, 0)
        val xmasEndExclusive = calMillis(timeZone, 2027, Calendar.JANUARY, 8, 0, 0, 0)
        if (nowMillis in xmasStart until xmasEndExclusive) {
            return HolidayGreetingKind.CHRISTMAS_2027
        }

        return HolidayGreetingKind.NONE
    }

    fun isNewYear2027GreetingActive(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean = activeHolidayGreeting(nowMillis, timeZone) == HolidayGreetingKind.NEW_YEAR_2027

    fun isChristmas2027GreetingActive(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean = activeHolidayGreeting(nowMillis, timeZone) == HolidayGreetingKind.CHRISTMAS_2027

    private fun calMillis(
        tz: TimeZone,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): Long = Calendar.getInstance(tz).apply {
        set(year, month, day, hour, minute, second)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
