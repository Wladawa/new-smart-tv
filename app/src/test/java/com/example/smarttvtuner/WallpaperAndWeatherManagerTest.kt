package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class WallpaperAndWeatherManagerTest {

    @Test
    fun buildForecastUrl_includesHourlyAndCompactDays() {
        val url = WallpaperAndWeatherManager.buildForecastUrl(50.45, 30.52)
        assertTrue(url.contains("current_weather=true"))
        assertTrue(url.contains("hourly=temperature_2m,weathercode,precipitation_probability"))
        assertTrue(url.contains("timeformat=unixtime"))
        assertTrue(url.contains("forecast_days=2"))
    }

    @Test
    fun parseForecastJson_slicesNext12HoursAcrossMidnightAndFormatsSigns() {
        val baseUtc = 1_734_210_000L // 2024-12-14 21:00:00 UTC (23:00 UTC+2)
        val times = (0 until 18).map { baseUtc + (it - 3) * 3600L }
        val temps = listOf(-4.2, -2.0, -0.4, 0.2, 0.6, 1.4, -1.2, -3.5, 2.0, 5.4, 8.1, 10.6, 11.0, 9.2, 7.5, 4.0, 1.0, -2.5)
        val codes = listOf(0, 1, 3, 61, 73, 95, 0, 2, 45, 80, 0, 1, 3, 61, 0, 0, 2, 71)
        val pops = listOf(0, 10, 15, 65, 80, 90, 5, 20, 30, 55, 10, 5, 0, 40, 10, 5, 15, 70)

        val json = """
            {
              "latitude": 50.45,
              "longitude": 30.52,
              "current_weather": {
                "temperature": 4.6,
                "weathercode": 61
              },
              "hourly": {
                "time": [${times.joinToString(",")}],
                "temperature_2m": [${temps.joinToString(",")}],
                "weathercode": [${codes.joinToString(",")}],
                "precipitation_probability": [${pops.joinToString(",")}]
              }
            }
        """.trimIndent()

        val info = WallpaperAndWeatherManager.parseForecastJson(
            jsonText = json,
            cityName = "Киев",
            nowEpochSec = baseUtc,
            maxHours = 12,
            timeZone = TimeZone.getTimeZone("UTC")
        )

        assertEquals("Киев", info.city)
        assertEquals("+5°C", info.temp)
        assertEquals("rain", info.conditionTag)
        assertEquals(12, info.hourly.size)

        // Первый слот должен быть не старее baseUtc - 1800, т.е. ровно i=3 (epoch == baseUtc -> 21:00 UTC)
        assertEquals(baseUtc, info.hourly.first().epochSec)
        assertEquals("21:00", info.hourly.first().timeLabel)
        assertEquals("0°C", info.hourly.first().temp)
        assertEquals("rain", info.hourly.first().conditionTag)
        assertEquals(65, info.hourly.first().precipitationProb)

        // Переход через полночь (i=6 -> 00:00 UTC)
        assertEquals("00:00", info.hourly[3].timeLabel)
        assertEquals("-1°C", info.hourly[3].temp)
        assertEquals("clear", info.hourly[3].conditionTag)
        assertEquals("08:00", info.hourly.last().timeLabel)
    }

    @Test
    fun serializeAndDeserializeHourlyCache_roundTripsAndHandlesCorruptInput() {
        val sample = listOf(
            HourlyWeatherEntry("14:00", "+6°C", "☀️", "clear", 1_734_271_200L, 10),
            HourlyWeatherEntry("15:00", "0°C", "🌧️", "rain", 1_734_274_800L, 75),
            HourlyWeatherEntry("16:00", "-2°C", "❄️", "snow", 1_734_278_400L, null)
        )
        val encoded = WallpaperAndWeatherManager.serializeHourlyCache(sample)
        val decoded = WallpaperAndWeatherManager.deserializeHourlyCache(encoded)
        assertEquals(sample, decoded)

        assertTrue(WallpaperAndWeatherManager.deserializeHourlyCache(null).isEmpty())
        assertTrue(WallpaperAndWeatherManager.deserializeHourlyCache("").isEmpty())
        assertTrue(WallpaperAndWeatherManager.deserializeHourlyCache("broken|line").isEmpty())
    }
}
