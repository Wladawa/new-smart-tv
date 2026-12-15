package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun parseForecastJson_handlesRealOpenMeteoResponseWithUnitsAndServerTimeAnchor() {
        val realJson = """
            {"latitude":47.848026,"longitude":35.060448,"generationtime_ms":0.16,"utc_offset_seconds":0,"timezone":"GMT","timezone_abbreviation":"GMT","elevation":63.0,"current_weather_units":{"time":"unixtime","interval":"seconds","temperature":"°C","windspeed":"km/h","winddirection":"°","is_day":"","weathercode":"wmo code"},"current_weather":{"time":1797362100,"interval":900,"temperature":-3.3,"windspeed":6.6,"winddirection":315,"is_day":0,"weathercode":1},"hourly_units":{"time":"unixtime","temperature_2m":"°C","weathercode":"wmo code","precipitation_probability":"%"},"hourly":{"time":[1797354000,1797357600,1797361200,1797364800,1797368400,1797372000,1797375600,1797379200,1797382800,1797386400,1797390000,1797393600,1797397200,1797400800,1797404400],"temperature_2m":[-2.4,-2.2,-2.0,-1.9,-2.3,-2.5,-2.3,-2.6,-2.8,-3.0,-3.3,-3.6,-3.7,-3.8,-3.7],"weathercode":[71,3,3,3,2,3,3,3,3,3,3,3,3,3,71],"precipitation_probability":[3,5,3,3,0,0,0,0,0,0,0,0,0,20,58]}}
        """.trimIndent()

        val info = WallpaperAndWeatherManager.parseForecastJson(
            jsonText = realJson,
            cityName = "Запорожье",
            nowEpochSec = null,
            maxHours = 12,
            timeZone = TimeZone.getTimeZone("Europe/Kyiv")
        )
        assertEquals("Запорожье", info.city)
        assertEquals("-3°C", info.temp)
        assertEquals("cloudy", info.conditionTag)
        assertEquals(12, info.hourly.size)
        // current_weather.time=1797362100 -> anchor-1800=1797360300 -> первый слот 1797361200
        assertEquals(1797361200L, info.hourly.first().epochSec)
        assertEquals("-2°C", info.hourly.first().temp)
    }

    @Test
    fun buildCityGeocodeCandidates_stripsRegionAndCountrySuffix() {
        val candidates = WallpaperAndWeatherManager.buildCityGeocodeCandidates("Запорожье, Украина")
        assertEquals("Запорожье", candidates.first())
        assertTrue(candidates.contains("Запорожье"))
    }

    @Test
    fun extractCityFromWeatherPhrase_ignoresForecastHorizonsAndExtractsRealCities() {
        assertNull(AiAssistantManager.extractCityFromWeatherPhrase("покажи погоду на ближайшие три дня"))
        assertNull(AiAssistantManager.extractCityFromWeatherPhrase("погода на ближайшие тр"))
        assertNull(AiAssistantManager.extractCityFromWeatherPhrase("собрать почасовой прогноз погоды"))
        assertNull(AiAssistantManager.extractCityFromWeatherPhrase("погода на неделю"))
        assertNull(AiAssistantManager.extractCityFromWeatherPhrase("погода на завтра"))

        assertEquals("Запорожье", AiAssistantManager.extractCityFromWeatherPhrase("погода в запорожье"))
        assertEquals("Киев", AiAssistantManager.extractCityFromWeatherPhrase("покажи погоду в киеве"))
        assertEquals("Львов", AiAssistantManager.extractCityFromWeatherPhrase("смени город на львов"))
        assertEquals("Кривой Рог", AiAssistantManager.extractCityFromWeatherPhrase("какая погода в кривом роге"))
    }
}
