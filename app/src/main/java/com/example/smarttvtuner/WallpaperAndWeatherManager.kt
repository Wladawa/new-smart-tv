package com.example.smarttvtuner

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

@Immutable
data class HourlyWeatherEntry(
    val timeLabel: String,
    val temp: String,
    val icon: String,
    val conditionTag: String,
    val epochSec: Long = 0L,
    val precipitationProb: Int? = null
)

@Immutable
data class WeatherInfo(
    val city: String,
    val temp: String,
    val icon: String,
    val conditionTag: String,
    val hourly: List<HourlyWeatherEntry> = emptyList(),
    val errorDetail: String? = null
)

data class WallpaperEntry(
    val url: String,
    val title: String
)

data class ResolvedWallpaper(
    val url: String?,
    val index: Int,
    val total: Int,
    val title: String,
    val categoryLabel: String
)

class WallpaperAndWeatherManager(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences("wallpaper_weather_prefs", Context.MODE_PRIVATE)
    }

    @Volatile
    private var bingDailyCache: List<WallpaperEntry> = emptyList()

    @Volatile
    private var bingCacheTimestampMs: Long = 0L

    fun getCity(): String {
        return prefs.getString("weather_city", "Kyiv")?.trim().takeIf { !it.isNullOrEmpty() } ?: "Kyiv"
    }

    fun setCity(city: String) {
        if (city.isNotBlank()) {
            prefs.edit().putString("weather_city", city.trim()).apply()
        }
    }

    fun setCustomWallpaperUrl(tag: String, url: String) {
        prefs.edit().putString("wallpaper_$tag", url.trim()).apply()
    }

    fun getWallpaperMode(): String {
        val raw = prefs.getString("wallpaper_mode", "glass") ?: "glass"
        return when (raw.lowercase()) {
            "auto" -> "weather"
            "misc" -> "glass"
            "weather", "bing", "glass", "landscapes", "space", "dark", "custom" -> raw.lowercase()
            else -> "glass"
        }
    }

    fun setWallpaperMode(mode: String) {
        val normalized = when (mode.lowercase()) {
            "auto" -> "weather"
            "misc" -> "glass"
            "weather", "bing", "glass", "landscapes", "space", "dark", "custom" -> mode.lowercase()
            else -> "glass"
        }
        prefs.edit()
            .putString("wallpaper_mode", normalized)
            .putInt("wallpaper_manual_offset", 0)
            .apply()
    }

    fun getWallpaperModeLabel(): String {
        return when (getWallpaperMode()) {
            "glass" -> "Атмосфера и Стекло (HD)"
            "bing" -> "Фото дня Bing (HD)"
            "landscapes" -> "Природа и пейзажи (HD)"
            "space" -> "Космос и неон (HD)"
            "weather" -> "Погода и сезон (HD)"
            "dark" -> "Тёмный фон"
            "custom" -> "Свой URL"
            else -> "Атмосфера и Стекло (HD)"
        }
    }

    fun isRotatingMode(): Boolean {
        val mode = getWallpaperMode()
        return mode == "glass" || mode == "bing" || mode == "landscapes" || mode == "space"
    }

    fun stepWallpaperOffset(delta: Int): Int {
        val next = prefs.getInt("wallpaper_manual_offset", 0) + delta
        prefs.edit().putInt("wallpaper_manual_offset", next).apply()
        return next
    }

    private fun getManualOffset(): Int = prefs.getInt("wallpaper_manual_offset", 0)

    /**
     * Загружает свежую бесплатную подборку Bing Daily HD (до 16 обоев 1920×1080 без API-ключа).
     * Если текущий режим не "bing" и force == false, сетевые запросы пропускаются.
     */
    suspend fun refreshDynamicFeedsIfNeeded(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!force && getWallpaperMode() != "bing") return@withContext
        val now = System.currentTimeMillis()
        val cacheFresh = bingDailyCache.isNotEmpty() && (now - bingCacheTimestampMs) < 3_600_000L
        if (cacheFresh && !force) return@withContext

        val fetched = mutableListOf<WallpaperEntry>()
        for (startIdx in listOf(0, 8)) {
            runCatching {
                val apiUrl = URL("https://www.bing.com/HPImageArchive.aspx?format=js&idx=$startIdx&n=8&mkt=en-US")
                val conn = (apiUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "SmartTVTuner/1.0")
                }
                val jsonText = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val images = JSONObject(jsonText).optJSONArray("images") ?: return@runCatching
                for (i in 0 until images.length()) {
                    val obj = images.getJSONObject(i)
                    val urlBase = obj.optString("urlbase", "")
                    val rawUrl = obj.optString("url", "")
                    val fullUrl = when {
                        urlBase.isNotBlank() -> "https://www.bing.com${urlBase}_1920x1080.jpg"
                        rawUrl.startsWith("http") -> rawUrl
                        rawUrl.isNotBlank() -> "https://www.bing.com$rawUrl"
                        else -> ""
                    }
                    if (fullUrl.isNotBlank()) {
                        val title = obj.optString("title", "").ifBlank {
                            obj.optString("copyright", "Bing Daily HD").substringBefore("(").trim()
                        }
                        fetched.add(WallpaperEntry(url = fullUrl, title = title))
                    }
                }
            }
        }

        if (fetched.isNotEmpty()) {
            bingDailyCache = fetched.distinctBy { it.url }
            bingCacheTimestampMs = now
        }
    }

    fun resolveWallpaperUrl(conditionTag: String): String? {
        return resolveWallpaper(conditionTag).url
    }

    fun resolveWallpaper(conditionTag: String): ResolvedWallpaper {
        val mode = getWallpaperMode()
        val label = getWallpaperModeLabel()
        if (mode == "dark") {
            return ResolvedWallpaper(null, 0, 0, "Тёмный фон", label)
        }

        if (mode == "custom") {
            val customOnly = prefs.getString("wallpaper_default", "") ?: ""
            return ResolvedWallpaper(
                url = customOnly.ifBlank { null },
                index = 1,
                total = 1,
                title = "Свой URL",
                categoryLabel = label
            )
        }

        val pool: List<WallpaperEntry> = when (mode) {
            "bing" -> bingDailyCache.ifEmpty { landscapeWallpapers() }
            "glass" -> glassStyleWallpapers()
            "landscapes" -> landscapeWallpapers()
            "space" -> spaceAndNeonWallpapers()
            else -> {
                val customTag = prefs.getString("wallpaper_$conditionTag", "") ?: ""
                val savedDefault = prefs.getString("wallpaper_default", "") ?: ""
                when {
                    customTag.isNotBlank() -> listOf(WallpaperEntry(customTag, "Пользовательские обои"))
                    savedDefault.isNotBlank() -> listOf(WallpaperEntry(savedDefault, "Пользовательские обои"))
                    else -> weatherSeasonalPool(conditionTag)
                }
            }
        }

        if (pool.isEmpty()) {
            return ResolvedWallpaper(null, 0, 0, "Тёмный фон", label)
        }

        val timeSlot = if (isRotatingMode()) {
            (System.currentTimeMillis() / 300_000L).toInt().coerceAtLeast(0)
        } else {
            0
        }
        val rawIndex = timeSlot + getManualOffset()
        val safeIdx = ((rawIndex % pool.size) + pool.size) % pool.size
        val chosen = pool[safeIdx]
        return ResolvedWallpaper(
            url = chosen.url,
            index = safeIdx + 1,
            total = pool.size,
            title = chosen.title,
            categoryLabel = label
        )
    }

    private fun weatherSeasonalPool(tag: String): List<WallpaperEntry> {
        val cal = Calendar.getInstance()
        val month = cal.get(Calendar.MONTH) + 1
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val isNight = hour < 6 || hour >= 20

        val season = when (month) {
            12, 1, 2 -> "winter"
            3, 4, 5 -> "spring"
            6, 7, 8 -> "summer"
            else -> "autumn"
        }

        val normTag = when (tag.lowercase()) {
            "clouds" -> "cloudy"
            "thunderstorm" -> "storm"
            else -> tag.lowercase()
        }

        if (isNight) {
            return when (normTag) {
                "rain", "storm" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1501999635878-71d53768275b?auto=format&fit=crop&w=1600&q=85", "Ночной дождь"),
                    WallpaperEntry("https://images.pexels.com/photos/1529360/pexels-photo-1529360.jpeg?auto=compress&cs=tinysrgb&w=1600", "Огни под дождём"),
                    WallpaperEntry("https://images.unsplash.com/photo-1519692933481-e162a57d6721?auto=format&fit=crop&w=1600&q=85", "Вечерний ливень")
                )
                "snow" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1478265409131-1f65c88f965c?auto=format&fit=crop&w=1600&q=85", "Зимняя ночь"),
                    WallpaperEntry("https://images.unsplash.com/photo-1519681393784-d120267933ba?auto=format&fit=crop&w=1600&q=85", "Звёзды над снежными вершинами"),
                    WallpaperEntry("https://images.pexels.com/photos/773594/pexels-photo-773594.jpeg?auto=compress&cs=tinysrgb&w=1600", "Тихий снегопад")
                )
                "fog" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1519681393784-d120267933ba?auto=format&fit=crop&w=1600&q=85", "Ночной туман в горах"),
                    WallpaperEntry("https://images.unsplash.com/photo-1485236715568-ddc5ee6ca227?auto=format&fit=crop&w=1600&q=85", "Туманный лес")
                )
                else -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1507400492013-162fe065c8d8?auto=format&fit=crop&w=1600&q=85", "Ясное ночное небо"),
                    WallpaperEntry("https://images.unsplash.com/photo-1531366936337-7c912a4589a7?auto=format&fit=crop&w=1600&q=85", "Северное сияние"),
                    WallpaperEntry("https://images.pexels.com/photos/1252890/pexels-photo-1252890.jpeg?auto=compress&cs=tinysrgb&w=1600", "Млечный Путь")
                )
            }
        }

        return when (normTag) {
            "snow" -> listOf(
                WallpaperEntry("https://images.unsplash.com/photo-1491002052546-bf38f186af56?auto=format&fit=crop&w=1600&q=85", "Снежный пейзаж"),
                WallpaperEntry("https://images.unsplash.com/photo-1483664852095-d6cc6870702d?auto=format&fit=crop&w=1600&q=85", "Заснеженный лес"),
                WallpaperEntry("https://images.pexels.com/photos/688660/pexels-photo-688660.jpeg?auto=compress&cs=tinysrgb&w=1600", "Зимние горы")
            )
            "rain" -> listOf(
                WallpaperEntry("https://images.unsplash.com/photo-1515694346937-94d85e41e6f0?auto=format&fit=crop&w=1600&q=85", "Капли дождя"),
                WallpaperEntry("https://images.pexels.com/photos/1529360/pexels-photo-1529360.jpeg?auto=compress&cs=tinysrgb&w=1600", "Дождливый вечер"),
                WallpaperEntry("https://images.unsplash.com/photo-1428592953211-077101b2021b?auto=format&fit=crop&w=1600&q=85", "Уютный дождь")
            )
            "storm" -> listOf(
                WallpaperEntry("https://images.unsplash.com/photo-1461511669078-d46bf351cd6e?auto=format&fit=crop&w=1600&q=85", "Грозовой фронт"),
                WallpaperEntry("https://images.unsplash.com/photo-1605727216801-e27ce1d0cc28?auto=format&fit=crop&w=1600&q=85", "Молния в небе")
            )
            "fog" -> listOf(
                WallpaperEntry("https://images.unsplash.com/photo-1485236715568-ddc5ee6ca227?auto=format&fit=crop&w=1600&q=85", "Утренний туман"),
                WallpaperEntry("https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=1600&q=85", "Облака в долине")
            )
            "cloudy" -> when (season) {
                "autumn" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=1600&q=85", "Осенние горы"),
                    WallpaperEntry("https://images.unsplash.com/photo-1507041957456-9c397ce39c97?auto=format&fit=crop&w=1600&q=85", "Осенний лес")
                )
                "winter" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1483664852095-d6cc6870702d?auto=format&fit=crop&w=1600&q=85", "Зимние облака"),
                    WallpaperEntry("https://images.unsplash.com/photo-1517299321609-52687d1bc55a?auto=format&fit=crop&w=1600&q=85", "Альпийская зима")
                )
                else -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1501785888041-af3ef285b470?auto=format&fit=crop&w=1600&q=85", "Облака над озером"),
                    WallpaperEntry("https://images.unsplash.com/photo-1534088568595-a066f410bcda?auto=format&fit=crop&w=1600&q=85", "Драматичное небо")
                )
            }
            else -> when (season) {
                "winter" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1517299321609-52687d1bc55a?auto=format&fit=crop&w=1600&q=85", "Ясная зима"),
                    WallpaperEntry("https://images.unsplash.com/photo-1491002052546-bf38f186af56?auto=format&fit=crop&w=1600&q=85", "Морозное солнце")
                )
                "spring" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1490750967868-88aa4486c946?auto=format&fit=crop&w=1600&q=85", "Весеннее цветение"),
                    WallpaperEntry("https://images.unsplash.com/photo-1441974231531-c6227db76b6e?auto=format&fit=crop&w=1600&q=85", "Солнечный лес")
                )
                "summer" -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=1600&q=85", "Летний океан"),
                    WallpaperEntry("https://images.unsplash.com/photo-1506744038136-46273834b3fb?auto=format&fit=crop&w=1600&q=85", "Солнечная долина")
                )
                else -> listOf(
                    WallpaperEntry("https://images.unsplash.com/photo-1506744038136-46273834b3fb?auto=format&fit=crop&w=1600&q=85", "Золотая осень"),
                    WallpaperEntry("https://images.unsplash.com/photo-1500530855697-b586d89ba3ee?auto=format&fit=crop&w=1600&q=85", "Вечерняя дорога")
                )
            }
        }
    }

    /**
     * Тематическая HD-коллекция под тёмно-стеклянный стиль SmartTVTuner (Unsplash + Pexels).
     */
    private fun glassStyleWallpapers(): List<WallpaperEntry> = listOf(
        WallpaperEntry("https://images.unsplash.com/photo-1531366936337-7c912a4589a7?auto=format&fit=crop&w=1600&q=85", "Северное сияние"),
        WallpaperEntry("https://images.unsplash.com/photo-1519681393784-d120267933ba?auto=format&fit=crop&w=1600&q=85", "Звёздные вершины"),
        WallpaperEntry("https://images.pexels.com/photos/315938/pexels-photo-315938.jpeg?auto=compress&cs=tinysrgb&w=1600", "Огни ночного мегаполиса"),
        WallpaperEntry("https://images.unsplash.com/photo-1451187580459-43490279c0fa?auto=format&fit=crop&w=1600&q=85", "Земля с орбиты"),
        WallpaperEntry("https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?auto=format&fit=crop&w=1600&q=85", "Тёплая студия"),
        WallpaperEntry("https://images.pexels.com/photos/1366957/pexels-photo-1366957.jpeg?auto=compress&cs=tinysrgb&w=1600", "Неоновый горизонт"),
        WallpaperEntry("https://images.unsplash.com/photo-1518770660439-4636190af475?auto=format&fit=crop&w=1600&q=85", "Глубокий техно-макро"),
        WallpaperEntry("https://images.unsplash.com/photo-1477959858617-67f85cf4f1df?auto=format&fit=crop&w=1600&q=85", "Вечерний город"),
        WallpaperEntry("https://images.pexels.com/photos/1624496/pexels-photo-1624496.jpeg?auto=compress&cs=tinysrgb&w=1600", "Ночной хребет"),
        WallpaperEntry("https://images.unsplash.com/photo-1505506874110-6a7a69069a08?auto=format&fit=crop&w=1600&q=85", "Глубокий космос"),
        WallpaperEntry("https://images.unsplash.com/photo-1514525253161-7a46d19cd819?auto=format&fit=crop&w=1600&q=85", "Киноатмосфера"),
        WallpaperEntry("https://images.pexels.com/photos/2387793/pexels-photo-2387793.jpeg?auto=compress&cs=tinysrgb&w=1600", "Тёмный минимализм")
    )

    private fun landscapeWallpapers(): List<WallpaperEntry> = listOf(
        WallpaperEntry("https://images.unsplash.com/photo-1506744038136-46273834b3fb?auto=format&fit=crop&w=1600&q=85", "Горное озеро на закате"),
        WallpaperEntry("https://images.unsplash.com/photo-1464822759023-fed622ff2c3b?auto=format&fit=crop&w=1600&q=85", "Высокогорный хребет"),
        WallpaperEntry("https://images.pexels.com/photos/3225517/pexels-photo-3225517.jpeg?auto=compress&cs=tinysrgb&w=1600", "Лесная тропа"),
        WallpaperEntry("https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=1600&q=85", "Туман над вершинами"),
        WallpaperEntry("https://images.unsplash.com/photo-1441974231531-c6227db76b6e?auto=format&fit=crop&w=1600&q=85", "Лучи в хвойном лесу"),
        WallpaperEntry("https://images.pexels.com/photos/1287145/pexels-photo-1287145.jpeg?auto=compress&cs=tinysrgb&w=1600", "Снежные Альпы"),
        WallpaperEntry("https://images.unsplash.com/photo-1501785888041-af3ef285b470?auto=format&fit=crop&w=1600&q=85", "Доломитовое озеро"),
        WallpaperEntry("https://images.unsplash.com/photo-1433086966358-54859d0ed716?auto=format&fit=crop&w=1600&q=85", "Водопад и мост"),
        WallpaperEntry("https://images.pexels.com/photos/1323550/pexels-photo-1323550.jpeg?auto=compress&cs=tinysrgb&w=1600", "Закат в горах"),
        WallpaperEntry("https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=1600&q=85", "Океанский берег")
    )

    private fun spaceAndNeonWallpapers(): List<WallpaperEntry> = listOf(
        WallpaperEntry("https://images.unsplash.com/photo-1462331940025-496dfbfc7564?auto=format&fit=crop&w=1600&q=85", "Туманность Ориона"),
        WallpaperEntry("https://images.unsplash.com/photo-1451187580459-43490279c0fa?auto=format&fit=crop&w=1600&q=85", "Орбита Земли"),
        WallpaperEntry("https://images.pexels.com/photos/1252890/pexels-photo-1252890.jpeg?auto=compress&cs=tinysrgb&w=1600", "Галактика Млечный Путь"),
        WallpaperEntry("https://images.unsplash.com/photo-1534796636912-3b95b3ab5986?auto=format&fit=crop&w=1600&q=85", "Звёздная бездна"),
        WallpaperEntry("https://images.pexels.com/photos/2150/sky-space-dark-galaxy.jpg?auto=compress&cs=tinysrgb&w=1600", "Тёмная галактика"),
        WallpaperEntry("https://images.unsplash.com/photo-1550684848-fac1c5b4e853?auto=format&fit=crop&w=1600&q=85", "Неоновая абстракция"),
        WallpaperEntry("https://images.unsplash.com/photo-1557672172-298e090bd0f1?auto=format&fit=crop&w=1600&q=85", "Стеклянные волны"),
        WallpaperEntry("https://images.pexels.com/photos/3075993/pexels-photo-3075993.jpeg?auto=compress&cs=tinysrgb&w=1600", "Ночной неон")
    )

    fun getCachedWeather(): WeatherInfo? {
        val temp = prefs.getString("cached_weather_temp", null)?.takeIf { it.isNotBlank() } ?: return null
        val city = prefs.getString("cached_weather_city", null)?.takeIf { it.isNotBlank() } ?: getCity()
        val tag = prefs.getString("cached_weather_tag", "clear").orEmpty().ifBlank { "clear" }
        val icon = prefs.getString("cached_weather_icon", "🌤️").orEmpty().ifBlank { "🌤️" }
        val hourly = deserializeHourlyCache(prefs.getString("cached_weather_hourly", null))
        return WeatherInfo(city = city, temp = temp, icon = icon, conditionTag = tag, hourly = hourly)
    }

    private fun saveCachedWeather(info: WeatherInfo, lat: Double? = null, lon: Double? = null) {
        prefs.edit().apply {
            putString("cached_weather_city", info.city)
            putString("cached_weather_temp", info.temp)
            putString("cached_weather_icon", info.icon)
            putString("cached_weather_tag", info.conditionTag)
            putString("cached_weather_hourly", serializeHourlyCache(info.hourly))
            putLong("cached_weather_ts", System.currentTimeMillis())
            if (lat != null && lon != null) {
                putString("cached_geo_city", info.city.lowercase())
                putString("cached_geo_lat", lat.toString())
                putString("cached_geo_lon", lon.toString())
            }
        }.apply()
    }

    private fun readHttpText(urlStr: String): String {
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            setRequestProperty("User-Agent", "SmartTVTuner/1.0")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val errSnippet = runCatching {
                    conn.errorStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull().orEmpty().take(120)
                throw IOException("HTTP $code: $errSnippet")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchForecastForCoords(cityName: String, lat: Double, lon: Double): WeatherInfo {
        val wText = readHttpText(buildForecastUrl(lat, lon))
        return parseForecastJson(wText, cityName)
    }

    private fun geocodeAndFetch(city: String): Pair<WeatherInfo?, String> {
        val candidates = buildCityGeocodeCandidates(city)
        var lastDiag = "geo_empty($city)"
        var hadException = false
        for (candidate in candidates) {
            try {
                val encodedCity = URLEncoder.encode(candidate, "UTF-8")
                val geoText = readHttpText("https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=3&language=ru&format=json")

                val geoJson = JSONObject(geoText)
                val results = geoJson.optJSONArray("results")
                if (results != null && results.length() > 0) {
                    val loc = results.getJSONObject(0)
                    val lat = loc.getDouble("latitude")
                    val lon = loc.getDouble("longitude")
                    val displayCity = loc.optString("name", candidate).ifBlank { candidate }

                    val info = fetchForecastForCoords(displayCity, lat, lon)
                    // Сохраняем найденное каноническое имя города и координаты
                    setCity(displayCity)
                    saveCachedWeather(info, lat, lon)
                    return info to "ok"
                } else {
                    lastDiag = "geo_empty($candidate,len=${geoText.length})"
                }
            } catch (e: Exception) {
                hadException = true
                lastDiag = "${e.javaClass.simpleName}: ${e.message?.take(100)}"
                runCatching { android.util.Log.e("WeatherManager", "Geocode/forecast failed for $candidate: $lastDiag", e) }
            }
        }
        return null to lastDiag
    }

    suspend fun fetchWeather(cityOverride: String? = null, forceRefresh: Boolean = false): WeatherInfo =
        withContext(Dispatchers.IO) {
            val requestedCity = cityOverride?.trim()?.takeIf { it.isNotEmpty() } ?: getCity()
            val now = System.currentTimeMillis()
            val cachedTs = prefs.getLong("cached_weather_ts", 0L)
            val cached = getCachedWeather()
            if (
                !forceRefresh &&
                cityOverride == null &&
                cached != null &&
                cached.hourly.isNotEmpty() &&
                cached.city.equals(requestedCity, ignoreCase = true) &&
                (now - cachedTs) < 20L * 60_000L
            ) {
                return@withContext cached
            }

            var lastDiag = "city=$requestedCity"

            // Быстрый путь: используем кэшированные координаты того же города без лишнего geocode-запроса
            val savedGeoCity = prefs.getString("cached_geo_city", null)
            val savedLat = prefs.getString("cached_geo_lat", null)?.toDoubleOrNull()
            val savedLon = prefs.getString("cached_geo_lon", null)?.toDoubleOrNull()
            if (
                savedGeoCity != null &&
                savedLat != null &&
                savedLon != null &&
                savedGeoCity.equals(requestedCity, ignoreCase = true)
            ) {
                try {
                    val info = fetchForecastForCoords(requestedCity, savedLat, savedLon)
                    saveCachedWeather(info, savedLat, savedLon)
                    return@withContext info
                } catch (e: Exception) {
                    lastDiag = "fast:${e.javaClass.simpleName}: ${e.message?.take(100)}"
                    runCatching { android.util.Log.e("WeatherManager", lastDiag, e) }
                }
            }

            val (fetched, geoDiag) = geocodeAndFetch(requestedCity)
            if (fetched != null) {
                return@withContext fetched
            }
            lastDiag = geoDiag

            // Самовосстановление: если сохранённый weather_city был повреждён голосовой фразой (geo_empty),
            // возвращаемся к валидному кэшированному городу/координатам и перезаписываем weather_city.
            if (cityOverride == null && geoDiag.startsWith("geo_empty(")) {
                if (
                    savedGeoCity != null &&
                    savedLat != null &&
                    savedLon != null &&
                    !savedGeoCity.equals(requestedCity, ignoreCase = true)
                ) {
                    try {
                        val healedName = cached?.city?.takeIf { it.isNotBlank() } ?: savedGeoCity
                        val healedInfo = fetchForecastForCoords(healedName, savedLat, savedLon)
                        setCity(healedInfo.city)
                        saveCachedWeather(healedInfo, savedLat, savedLon)
                        return@withContext healedInfo
                    } catch (e: Exception) {
                        runCatching { android.util.Log.e("WeatherManager", "Auto-heal fast-path failed: ${e.message}", e) }
                    }
                }
                if (
                    cached != null &&
                    cached.city.isNotBlank() &&
                    !cached.city.equals(requestedCity, ignoreCase = true)
                ) {
                    val (healedInfo, _) = geocodeAndFetch(cached.city)
                    if (healedInfo != null) {
                        return@withContext healedInfo
                    }
                }
            }

            return@withContext cached?.copy(errorDetail = lastDiag) ?: WeatherInfo(
                city = requestedCity,
                temp = "--°C",
                icon = "🌤️",
                conditionTag = "clear",
                errorDetail = lastDiag
            )
        }

    companion object {
        internal fun buildCityGeocodeCandidates(rawCity: String): List<String> {
            val baseNoRegion = rawCity.trim()
                .replace(Regex("\\([^)]*\\)"), " ")
                .substringBefore(',')
                .replace(Regex("^(в|во|на|для|по|городе|город)\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            val cleaned = rawCity.trim()
                .replace(Regex("^(в|во|на|для|по|городе|город)\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (baseNoRegion.isEmpty() && cleaned.isEmpty()) return listOf("Kyiv")
            val primary = baseNoRegion.ifEmpty { cleaned }
            val lower = primary.lowercase()
            val list = linkedSetOf(primary)
            if (cleaned.isNotEmpty()) list.add(cleaned)
            if (lower.length > 4) {
                when {
                    lower.endsWith("ах") || lower.endsWith("ях") -> {
                        list.add(primary.dropLast(2) + "ы")
                        list.add(primary.dropLast(2) + "и")
                        list.add(primary.dropLast(2))
                    }
                    lower.endsWith("е") -> {
                        list.add(primary.dropLast(1))
                        list.add(primary.dropLast(1) + "а")
                        list.add(primary.dropLast(1) + "я")
                    }
                    lower.endsWith("у") || lower.endsWith("ю") || lower.endsWith("и") -> {
                        list.add(primary.dropLast(1) + "а")
                        list.add(primary.dropLast(1) + "я")
                        list.add(primary.dropLast(1))
                    }
                    lower.endsWith("а") -> {
                        list.add(primary.dropLast(1))
                    }
                }
            }
            return list.filter { it.length >= 2 }
        }

        fun buildForecastUrl(lat: Double, lon: Double): String {
            return "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current_weather=true&hourly=temperature_2m,weathercode,precipitation_probability" +
                "&timeformat=unixtime&forecast_days=2"
        }

        fun formatTemp(tempC: Double): String {
            val rounded = tempC.roundToInt()
            val sign = if (rounded > 0) "+" else ""
            return "$sign$rounded°C"
        }

        fun parseForecastJson(
            jsonText: String,
            cityName: String,
            nowEpochSec: Long? = null,
            maxHours: Int = 12,
            timeZone: TimeZone = TimeZone.getDefault()
        ): WeatherInfo {
            val currentBlock = extractJsonObject(jsonText, "current_weather")
                ?: error("Missing current_weather object in Open-Meteo response")
            val curTemp = extractDoubleField(currentBlock, "temperature") ?: 0.0
            val curCode = extractDoubleField(currentBlock, "weathercode")?.toInt() ?: 0
            val anchorEpochSec = nowEpochSec
                ?: extractDoubleField(currentBlock, "time")?.toLong()
                ?: (System.currentTimeMillis() / 1000L)
            val (curIcon, curTag) = mapWeatherCode(curCode)

            val hourlyBlock = extractJsonObject(jsonText, "hourly")
            val hourlyList = mutableListOf<HourlyWeatherEntry>()
            if (hourlyBlock != null) {
                val times = extractNumberArray(hourlyBlock, "time")
                val temps = extractNumberArray(hourlyBlock, "temperature_2m")
                val codes = extractNumberArray(hourlyBlock, "weathercode")
                val pops = extractNumberArray(hourlyBlock, "precipitation_probability")
                val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
                    this.timeZone = timeZone
                }
                val countMax = minOf(times.size, temps.size, codes.size)
                for (i in 0 until countMax) {
                    val epochSec = times[i]?.toLong() ?: continue
                    val tempVal = temps[i] ?: continue
                    val codeVal = codes[i]?.toInt() ?: 0
                    if (epochSec >= anchorEpochSec - 1800L) {
                        val (hIcon, hTag) = mapWeatherCode(codeVal)
                        val label = timeFormat.format(Date(epochSec * 1000L))
                        val pop = pops.getOrNull(i)?.toInt()?.coerceIn(0, 100)
                        hourlyList.add(
                            HourlyWeatherEntry(
                                timeLabel = label,
                                temp = formatTemp(tempVal),
                                icon = hIcon,
                                conditionTag = hTag,
                                epochSec = epochSec,
                                precipitationProb = pop
                            )
                        )
                        if (hourlyList.size >= maxHours) break
                    }
                }
            }

            return WeatherInfo(
                city = cityName,
                temp = formatTemp(curTemp),
                icon = curIcon,
                conditionTag = curTag,
                hourly = hourlyList
            )
        }

        fun serializeHourlyCache(entries: List<HourlyWeatherEntry>): String {
            return entries.take(12).joinToString("\n") { e ->
                listOf(
                    e.epochSec.toString(),
                    e.timeLabel.replace("|", ""),
                    e.temp.replace("|", ""),
                    e.icon.replace("|", ""),
                    e.conditionTag.replace("|", ""),
                    e.precipitationProb?.toString() ?: ""
                ).joinToString("|")
            }
        }

        fun deserializeHourlyCache(raw: String?): List<HourlyWeatherEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.lineSequence()
                .mapNotNull { line ->
                    val parts = line.split("|")
                    if (parts.size < 5) return@mapNotNull null
                    val epoch = parts[0].toLongOrNull() ?: 0L
                    val label = parts[1].trim()
                    val temp = parts[2].trim()
                    val icon = parts[3].trim()
                    val tag = parts[4].trim()
                    val pop = parts.getOrNull(5)?.trim()?.toIntOrNull()
                    if (label.isEmpty() || temp.isEmpty() || tag.isEmpty()) return@mapNotNull null
                    HourlyWeatherEntry(
                        timeLabel = label,
                        temp = temp,
                        icon = icon.ifEmpty { "🌤️" },
                        conditionTag = tag,
                        epochSec = epoch,
                        precipitationProb = pop
                    )
                }
                .take(12)
                .toList()
        }

        fun mapWeatherCode(code: Int): Pair<String, String> {
            return when (code) {
                0 -> "☀️" to "clear"
                1, 2 -> "⛅" to "cloudy"
                3 -> "☁️" to "overcast"
                45, 48 -> "🌫️" to "fog"
                51, 53, 55, 61, 63, 65, 80, 81, 82 -> "🌧️" to "rain"
                71, 73, 75, 77, 85, 86 -> "❄️" to "snow"
                95, 96, 99 -> "⛈️" to "storm"
                else -> "🌤️" to "clear"
            }
        }

        private fun findJsonKeyValueStart(json: String, key: String): Int {
            val token = "\"$key\""
            var searchFrom = 0
            while (searchFrom < json.length) {
                val idx = json.indexOf(token, searchFrom)
                if (idx < 0) return -1
                if (idx > 0 && json[idx - 1] == '\\') {
                    searchFrom = idx + token.length
                    continue
                }
                var p = idx + token.length
                while (p < json.length && json[p].isWhitespace()) p++
                if (p < json.length && json[p] == ':') {
                    p++
                    while (p < json.length && json[p].isWhitespace()) p++
                    return if (p < json.length) p else -1
                }
                searchFrom = idx + token.length
            }
            return -1
        }

        private fun extractJsonObject(json: String, key: String): String? {
            val start = findJsonKeyValueStart(json, key)
            if (start < 0 || json[start] != '{') return null
            var depth = 0
            var inString = false
            var escaped = false
            for (i in start until json.length) {
                val ch = json[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (ch == '\\' && inString) {
                    escaped = true
                    continue
                }
                if (ch == '"') {
                    inString = !inString
                    continue
                }
                if (!inString) {
                    if (ch == '{') depth++
                    else if (ch == '}') {
                        depth--
                        if (depth == 0) return json.substring(start, i + 1)
                    }
                }
            }
            return null
        }

        private fun extractDoubleField(objText: String, field: String): Double? {
            val start = findJsonKeyValueStart(objText, field)
            if (start < 0) return null
            var end = start
            while (end < objText.length) {
                val ch = objText[end]
                if (ch.isDigit() || ch == '-' || ch == '+' || ch == '.' || ch == 'e' || ch == 'E') {
                    end++
                } else {
                    break
                }
            }
            return if (end > start) objText.substring(start, end).toDoubleOrNull() else null
        }

        private fun extractNumberArray(objText: String, field: String): List<Double?> {
            val start = findJsonKeyValueStart(objText, field)
            if (start < 0 || objText[start] != '[') return emptyList()
            val closeIdx = objText.indexOf(']', start + 1)
            if (closeIdx <= start + 1) return emptyList()
            val body = objText.substring(start + 1, closeIdx).trim()
            if (body.isEmpty()) return emptyList()
            return body.split(',').map { token ->
                val t = token.trim()
                if (t == "null") null else t.toDoubleOrNull()
            }
        }
    }
}
