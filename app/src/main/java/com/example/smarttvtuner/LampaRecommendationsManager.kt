package com.example.smarttvtuner

import android.content.Context
import com.example.smarttvtuner.model.LampaGenreTab
import com.example.smarttvtuner.model.MovieAggregatorApp
import com.example.smarttvtuner.model.MovieSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

class LampaRecommendationsManager(private val context: Context) {

    companion object {
        private const val PREFS_NAME = "lampa_recs_prefs"
        private const val KEY_LAST_GENRE = "last_genre_id"
        private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 часов
        private const val TMDB_API_KEY = "4ef0d7355d9ffb5151e987764708ce96"
        private const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"
        private const val POSTER_MIRROR_BASE = "https://imagetmdb.com/t/p/w342"
    }

    private data class GenreSpec(
        val tab: LampaGenreTab,
        val endpointPath: String,
        val defaultMediaType: String
    )

    private val specs: List<GenreSpec> = listOf(
        GenreSpec(
            tab = LampaGenreTab("trending", "В тренде", "🔥"),
            endpointPath = "trending/all/week?language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("scifi", "Фантастика", "🚀"),
            endpointPath = "discover/movie?with_genres=878&sort_by=popularity.desc&vote_count.gte=150&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("action", "Боевики", "💥"),
            endpointPath = "discover/movie?with_genres=28&sort_by=popularity.desc&vote_count.gte=150&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("comedy", "Комедии", "😂"),
            endpointPath = "discover/movie?with_genres=35&sort_by=popularity.desc&vote_count.gte=150&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("thriller", "Триллеры", "😱"),
            endpointPath = "discover/movie?with_genres=53&sort_by=popularity.desc&vote_count.gte=150&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("drama", "Драмы", "🎭"),
            endpointPath = "discover/movie?with_genres=18&sort_by=popularity.desc&vote_count.gte=200&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("horror", "Ужасы", "👻"),
            endpointPath = "discover/movie?with_genres=27&sort_by=popularity.desc&vote_count.gte=100&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("fantasy", "Фэнтези", "🧙"),
            endpointPath = "discover/movie?with_genres=14&sort_by=popularity.desc&vote_count.gte=150&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("mystery", "Детективы", "🕵️"),
            endpointPath = "discover/movie?with_genres=9648&sort_by=popularity.desc&vote_count.gte=100&language=ru-RU&page=1",
            defaultMediaType = "movie"
        ),
        GenreSpec(
            tab = LampaGenreTab("series", "Сериалы", "📺"),
            endpointPath = "trending/tv/week?language=ru-RU&page=1",
            defaultMediaType = "tv"
        ),
        GenreSpec(
            tab = LampaGenreTab("animation", "Мультфильмы", "🎨"),
            endpointPath = "discover/movie?with_genres=16&sort_by=popularity.desc&vote_count.gte=150&language=ru-RU&page=1",
            defaultMediaType = "movie"
        )
    )

    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val memoryCache = ConcurrentHashMap<String, List<MovieSearchResult>>()
    private val memoryCacheTs = ConcurrentHashMap<String, Long>()

    fun getGenres(): List<LampaGenreTab> = specs.map { it.tab }

    fun getLastSelectedGenreId(): String {
        val saved = prefs.getString(KEY_LAST_GENRE, "trending").orEmpty()
        return if (specs.any { it.tab.id == saved }) saved else "trending"
    }

    fun saveSelectedGenreId(genreId: String) {
        prefs.edit().putString(KEY_LAST_GENRE, genreId).apply()
    }

    fun getNextGenreId(currentGenreId: String): String {
        val idx = specs.indexOfFirst { it.tab.id == currentGenreId }
        val nextIdx = if (idx < 0) 0 else (idx + 1) % specs.size
        return specs[nextIdx].tab.id
    }

    fun getGenreById(genreId: String): LampaGenreTab {
        return specs.firstOrNull { it.tab.id == genreId }?.tab ?: specs.first().tab
    }

    fun getCachedInstant(genreId: String): List<MovieSearchResult>? {
        memoryCache[genreId]?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    suspend fun loadRecommendations(
        genreId: String,
        sources: List<MovieAggregatorApp>,
        forceRefresh: Boolean = false
    ): List<MovieSearchResult> = withContext(Dispatchers.IO) {
        val spec = specs.firstOrNull { it.tab.id == genreId } ?: specs.first()
        val now = System.currentTimeMillis()

        // 1. Быстрый кэш в ОЗУ
        if (!forceRefresh) {
            val cached = memoryCache[spec.tab.id]
            val ts = memoryCacheTs[spec.tab.id] ?: 0L
            if (!cached.isNullOrEmpty() && (now - ts) < CACHE_TTL_MS) {
                return@withContext cached
            }
        }

        // 2. Дисковый кэш (если свежий)
        val cacheFile = File(context.filesDir, "lampa_rec_${spec.tab.id}.json")
        var staleDiskItems: List<MovieSearchResult> = emptyList()
        if (cacheFile.exists()) {
            val parsed = runCatching {
                parseTmdbResponse(cacheFile.readText(), spec.defaultMediaType, sources, useMirrorPoster = false)
            }.getOrDefault(emptyList())
            staleDiskItems = parsed
            if (!forceRefresh && parsed.isNotEmpty() && (now - cacheFile.lastModified()) < CACHE_TTL_MS) {
                memoryCache[spec.tab.id] = parsed
                memoryCacheTs[spec.tab.id] = cacheFile.lastModified()
                return@withContext parsed
            }
        }

        // 3. Запрос к TMDB API (как в LAMPA) с автоматическим резервом на зеркало Lampa
        val hosts = listOf(
            "https://api.themoviedb.org/3/" to false,
            "https://apitmdb.cub.red/3/" to true
        )

        for ((baseUrl, useMirrorPoster) in hosts) {
            val sep = if (spec.endpointPath.contains("?")) "&" else "?"
            val fullUrl = "${baseUrl}${spec.endpointPath}${sep}api_key=$TMDB_API_KEY"
            val body = fetchUrlText(fullUrl)
            if (!body.isNullOrBlank()) {
                val items = parseTmdbResponse(body, spec.defaultMediaType, sources, useMirrorPoster)
                if (items.isNotEmpty()) {
                    memoryCache[spec.tab.id] = items
                    memoryCacheTs[spec.tab.id] = now
                    runCatching { cacheFile.writeText(body) }
                    return@withContext items
                }
            }
        }

        // 4. Офлайн-фоллбэк на устаревший дисковый кэш
        if (staleDiskItems.isNotEmpty()) {
            memoryCache[spec.tab.id] = staleDiskItems
            return@withContext staleDiskItems
        }

        emptyList()
    }

    suspend fun prefetchNextGenres(currentGenreId: String, sources: List<MovieAggregatorApp>) {
        val count = TvPlatformDetector.detect(context).tuning.lampaPrefetchCount.coerceIn(1, 2)
        val idx = specs.indexOfFirst { it.tab.id == currentGenreId }.coerceAtLeast(0)
        for (offset in 1..count) {
            val nextId = specs[(idx + offset) % specs.size].tab.id
            runCatching { loadRecommendations(nextId, sources, forceRefresh = false) }
        }
    }

    private fun fetchUrlText(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("User-Agent", "NewSmartTV/1.0")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTmdbResponse(
        rawJson: String,
        defaultMediaType: String,
        sources: List<MovieAggregatorApp>,
        useMirrorPoster: Boolean
    ): List<MovieSearchResult> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr: JSONArray = root.optJSONArray("results") ?: return emptyList()
        val posterPrefix = if (useMirrorPoster) POSTER_MIRROR_BASE else POSTER_BASE
        val out = ArrayList<MovieSearchResult>(20)

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val mediaTypeRaw = obj.optString("media_type", "").lowercase()
            if (mediaTypeRaw == "person") continue
            val mediaType = when (mediaTypeRaw) {
                "tv", "movie" -> mediaTypeRaw
                else -> defaultMediaType
            }

            val id = obj.optInt("id", -1)
            if (id <= 0) continue

            val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
            if (title.isBlank()) continue

            val originalTitle = obj.optString("original_title")
                .ifBlank { obj.optString("original_name") }
                .ifBlank { title }
                .trim()

            val posterPath = obj.optString("poster_path", "").trim()
            if (posterPath.isBlank() || posterPath == "null") continue

            val releaseDate = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }
            val year = if (releaseDate.length >= 4) releaseDate.substring(0, 4) else ""
            val rating = obj.optDouble("vote_average", 0.0)
            val overview = obj.optString("overview", "").trim()

            out.add(
                MovieSearchResult(
                    tmdbId = id,
                    mediaType = mediaType,
                    title = title,
                    originalTitle = originalTitle,
                    year = year,
                    rating = rating,
                    overview = overview,
                    posterUrl = "$posterPrefix$posterPath",
                    tmdbUrl = "https://www.themoviedb.org/$mediaType/$id",
                    sources = sources
                )
            )
            if (out.size >= 20) break
        }
        return out
    }
}
