package com.example.smarttvtuner

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class WeatherInfo(
    val city: String,
    val temp: String,
    val icon: String,
    val conditionTag: String,
    val hourly: List<HourlyWeatherEntry> = emptyList()
)

data class HourlyWeatherEntry(
    val timeLabel: String,
    val temp: String,
    val icon: String,
    val conditionTag: String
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
        return WeatherInfo(city = city, temp = temp, icon = icon, conditionTag = tag)
    }

    private fun saveCachedWeather(info: WeatherInfo, lat: Double? = null, lon: Double? = null) {
        prefs.edit().apply {
            putString("cached_weather_city", info.city)
            putString("cached_weather_temp", info.temp)
            putString("cached_weather_icon", info.icon)
            putString("cached_weather_tag", info.conditionTag)
            putLong("cached_weather_ts", System.currentTimeMillis())
            if (lat != null && lon != null) {
                putString("cached_geo_city", info.city.lowercase())
                putString("cached_geo_lat", lat.toString())
                putString("cached_geo_lon", lon.toString())
            }
        }.apply()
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
                cached.city.equals(requestedCity, ignoreCase = true) &&
                (now - cachedTs) < 20L * 60_000L
            ) {
                return@withContext cached
            }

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
                runCatching {
                    val wUrl = URL("https://api.open-meteo.com/v1/forecast?latitude=$savedLat&longitude=$savedLon&current_weather=true")
                    val wConn = (wUrl.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 7000
                        readTimeout = 7000
                    }
                    val wText = try {
                        wConn.inputStream.bufferedReader().use { it.readText() }
                    } finally {
                        wConn.disconnect()
                    }
                    val root = JSONObject(wText)
                    val current = root.getJSONObject("current_weather")
                    val tempVal = Math.round(current.getDouble("temperature")).toInt()
                    val code = current.getInt("weathercode")
                    val hourlyData = root.optJSONObject("hourly")
                    val hourlyList = mutableListOf<HourlyWeatherEntry>()
                    if (hourlyData != null) {
                        val times = hourlyData.getJSONArray("time")
                        val temps = hourlyData.getJSONArray("temperature_2m")
                        val codes = hourlyData.getJSONArray("weathercode")
                        val nowTs = System.currentTimeMillis() / 1000
                        var count = 0
                        for (i in 0 until times.length()) {
                            val t = times.getLong(i)
                            if (t >= nowTs - 3600 && count < 12) {
                                val hTemp = Math.round(temps.getDouble(i)).toInt()
                                val hCode = codes.getInt(i)
                                val (hIcon, hTag) = mapWeatherCode(hCode)
                                val hTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(t * 1000))
                                hourlyList.add(HourlyWeatherEntry(hTime, "${if(hTemp>0)"+" else ""}$hTemp°C", hIcon, hTag))
                                count++
                            }
                        }
                    }
                    val sign = if (tempVal > 0) "+" else ""
                    val (icon, tag) = mapWeatherCode(code)
                    val info = WeatherInfo(
                        city = requestedCity,
                        temp = "$sign$tempVal°C",
                        icon = icon,
                        conditionTag = tag,
                        hourly = hourlyList
                    )
                    saveCachedWeather(info, savedLat, savedLon)
                    return@withContext info
                }
            }

            val candidates = buildCityGeocodeCandidates(requestedCity)
            for (candidate in candidates) {
                try {
                    val encodedCity = URLEncoder.encode(candidate, "UTF-8")
                    val geoUrl = URL("https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=3&language=ru&format=json")
                    val geoConn = (geoUrl.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 7000
                        readTimeout = 7000
                    }
                    val geoText = try {
                        geoConn.inputStream.bufferedReader().use { it.readText() }
                    } finally {
                        geoConn.disconnect()
                    }

                    val geoJson = JSONObject(geoText)
                    val results = geoJson.optJSONArray("results")
                    if (results != null && results.length() > 0) {
                        val loc = results.getJSONObject(0)
                        val lat = loc.getDouble("latitude")
                        val lon = loc.getDouble("longitude")
                        val displayCity = loc.optString("name", candidate).ifBlank { candidate }

                        val wUrl = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true&hourly=temperature_2m,weathercode&timeformat=unixtime")
                        val wConn = (wUrl.openConnection() as HttpURLConnection).apply {
                            connectTimeout = 7000
                            readTimeout = 7000
                        }
                        val wText = try {
                            wConn.inputStream.bufferedReader().use { it.readText() }
                        } finally {
                            wConn.disconnect()
                        }

                        val current = JSONObject(wText).getJSONObject("current_weather")
                        val tempVal = Math.round(current.getDouble("temperature")).toInt()
                        val code = current.getInt("weathercode")
                        val sign = if (tempVal > 0) "+" else ""
                        val (icon, tag) = mapWeatherCode(code)

                        // Сохраняем найденное каноническое имя города и координаты
                        setCity(displayCity)
                        val info = WeatherInfo(
                            city = displayCity,
                            temp = "$sign$tempVal°C",
                            icon = icon,
                            conditionTag = tag
                        )
                        saveCachedWeather(info, lat, lon)
                        return@withContext info
                    }
                } catch (_: Exception) {
                }
            }

            return@withContext cached ?: WeatherInfo(
                city = requestedCity,
                temp = "--°C",
                icon = "🌤️",
                conditionTag = "clear"
            )
        }

    private fun buildCityGeocodeCandidates(rawCity: String): List<String> {
        val cleaned = rawCity.trim()
            .replace(Regex("^(в|во|на|для|по|городе|город)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleaned.isEmpty()) return listOf("Kyiv")
        val lower = cleaned.lowercase()
        val list = linkedSetOf(cleaned)
        if (lower.length > 4) {
            when {
                lower.endsWith("ах") || lower.endsWith("ях") -> {
                    list.add(cleaned.dropLast(2) + "ы")
                    list.add(cleaned.dropLast(2) + "и")
                    list.add(cleaned.dropLast(2))
                }
                lower.endsWith("е") -> {
                    list.add(cleaned.dropLast(1))
                    list.add(cleaned.dropLast(1) + "а")
                    list.add(cleaned.dropLast(1) + "я")
                }
                lower.endsWith("у") || lower.endsWith("ю") || lower.endsWith("и") -> {
                    list.add(cleaned.dropLast(1) + "а")
                    list.add(cleaned.dropLast(1) + "я")
                    list.add(cleaned.dropLast(1))
                }
                lower.endsWith("а") -> {
                    list.add(cleaned.dropLast(1))
                }
            }
        }
        return list.filter { it.length >= 2 }
    }

    private fun mapWeatherCode(code: Int): Pair<String, String> {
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
}
