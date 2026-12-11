package com.example.smarttvtuner

import android.content.Context
import android.net.Uri
import com.example.smarttvtuner.model.MovieAggregatorApp
import com.example.smarttvtuner.model.MovieSearchResult
import com.example.smarttvtuner.model.WatchHistoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class WatchHistoryManager(private val context: Context) {

    companion object {
        private const val PREFS_NAME = "smart_tv_watch_history"
        private const val KEY_ITEMS_JSON = "watch_history_items_v1"
        private const val MAX_HISTORY_ITEMS = 30
        private const val COMPLETION_THRESHOLD = 0.90f
        private const val MIN_ELAPSED_SYNC_MS = 60_000L
        private const val TMDB_HOST = "api.themoviedb.org"
        private const val TMDB_READ_KEY = "4ef0d7355d9ffb5151e987764708ce96"
    }

    private data class ActiveWatchSession(
        val itemId: String,
        val packageName: String,
        val startedAtMs: Long,
        val initialPositionMs: Long
    )

    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val lock = Any()
    private val items = mutableListOf<WatchHistoryItem>()

    @Volatile
    private var activeSession: ActiveWatchSession? = null

    init {
        loadFromPrefs()
    }

    fun getHistoryList(): List<WatchHistoryItem> = synchronized(lock) {
        items.sortedByDescending { it.lastWatchedAtMs }.take(20)
    }

    fun getContinueWatchingList(): List<WatchHistoryItem> = synchronized(lock) {
        items
            .filter { !it.isCompleted }
            .sortedByDescending { it.lastWatchedAtMs }
            .take(16)
    }

    fun recordOpenedMovie(
        movie: MovieSearchResult,
        source: MovieAggregatorApp
    ): WatchHistoryItem {
        val now = System.currentTimeMillis()
        val isSeries = movie.mediaType.equals("tv", ignoreCase = true)
        val itemId = if (movie.tmdbId > 0) {
            "tmdb_${movie.mediaType.lowercase()}_${movie.tmdbId}"
        } else {
            "title_${movie.title.lowercase().hashCode()}"
        }

        val updated = synchronized(lock) {
            val existing = items.firstOrNull { it.id == itemId }
            val nextItem = if (existing != null) {
                existing.copy(
                    title = movie.title.ifBlank { existing.title },
                    originalTitle = movie.originalTitle.ifBlank { existing.originalTitle },
                    year = movie.year.ifBlank { existing.year },
                    rating = if (movie.rating > 0.0) movie.rating else existing.rating,
                    overview = movie.overview.ifBlank { existing.overview },
                    posterUrl = movie.posterUrl ?: existing.posterUrl,
                    tmdbUrl = movie.tmdbUrl.ifBlank { existing.tmdbUrl },
                    sourceAppLabel = source.label,
                    sourcePackageName = source.packageName,
                    sourceBadgeColorHex = source.badgeColorHex,
                    lastWatchedAtMs = now,
                    isCompleted = false,
                    // Если серия уже была переключена на следующую и пользователь нажал продолжить — начинаем её просмотр
                    isNextEpisodeReady = false
                )
            } else {
                val defaultDuration = if (isSeries) 45 * 60_000L else 115 * 60_000L
                WatchHistoryItem(
                    id = itemId,
                    tmdbId = movie.tmdbId,
                    mediaType = movie.mediaType.ifBlank { "movie" },
                    title = movie.title,
                    originalTitle = movie.originalTitle,
                    year = movie.year,
                    rating = movie.rating,
                    overview = movie.overview,
                    posterUrl = movie.posterUrl,
                    tmdbUrl = movie.tmdbUrl,
                    sourceAppLabel = source.label,
                    sourcePackageName = source.packageName,
                    sourceBadgeColorHex = source.badgeColorHex,
                    lastWatchedAtMs = now,
                    isSeries = isSeries,
                    seasonNumber = if (isSeries) 1 else 0,
                    episodeNumber = if (isSeries) 1 else 0,
                    totalEpisodesInSeason = if (isSeries) 10 else 0,
                    totalSeasons = if (isSeries) 1 else 0,
                    positionMs = 0L,
                    durationMs = defaultDuration,
                    isCompleted = false,
                    isNextEpisodeReady = false
                )
            }
            upsertLocked(nextItem)
            saveToPrefsLocked()
            nextItem
        }

        activeSession = ActiveWatchSession(
            itemId = updated.id,
            packageName = source.packageName,
            startedAtMs = now,
            initialPositionMs = updated.positionMs
        )
        return updated
    }

    fun recordResumedItem(item: WatchHistoryItem): WatchHistoryItem {
        val now = System.currentTimeMillis()
        val updated = synchronized(lock) {
            val current = items.firstOrNull { it.id == item.id } ?: item
            // Если серия была завершена и стоит флаг перехода на следующую — сбрасываем позицию на начало новой серии
            val next = current.copy(
                lastWatchedAtMs = now,
                isCompleted = false,
                isNextEpisodeReady = false,
                positionMs = if (current.isNextEpisodeReady) 0L else current.positionMs
            )
            upsertLocked(next)
            saveToPrefsLocked()
            next
        }
        activeSession = ActiveWatchSession(
            itemId = updated.id,
            packageName = updated.sourcePackageName,
            startedAtMs = now,
            initialPositionMs = updated.positionMs
        )
        return updated
    }

    suspend fun recordByQueryAndPackage(
        rawQuery: String,
        packageName: String,
        sourceLabel: String,
        badgeColorHex: Long,
        tmdbUrl: String?
    ): WatchHistoryItem? = withContext(Dispatchers.IO) {
        val parsedTmdb = tmdbUrl?.let {
            Regex("""themoviedb\.org/(movie|tv)/(\d+)""", RegexOption.IGNORE_CASE).find(it)
        }
        val tmdbMedia = parsedTmdb?.groupValues?.getOrNull(1)?.lowercase()
        val tmdbId = parsedTmdb?.groupValues?.getOrNull(2)?.toIntOrNull() ?: -1

        val resolved = if (tmdbId > 0 && tmdbMedia != null) {
            fetchTmdbBasicItem(tmdbMedia, tmdbId)
        } else {
            searchFirstTmdbItem(rawQuery)
        }

        val source = MovieAggregatorApp(
            id = packageName.substringAfterLast('.'),
            label = sourceLabel,
            packageName = packageName,
            badgeColorHex = badgeColorHex
        )

        val movie = resolved ?: MovieSearchResult(
            tmdbId = tmdbId.coerceAtLeast(0),
            mediaType = tmdbMedia ?: "movie",
            title = rawQuery.trim(),
            originalTitle = rawQuery.trim(),
            year = "",
            rating = 0.0,
            overview = "",
            posterUrl = null,
            tmdbUrl = tmdbUrl.orEmpty(),
            sources = listOf(source)
        )

        val saved = recordOpenedMovie(movie, source)
        enrichItemFromTmdb(saved.id)
        synchronized(lock) { items.firstOrNull { it.id == saved.id } } ?: saved
    }

    /**
     * Обогащает запись реальными данными TMDB: длительность фильма, количество сезонов/серий
     * и название текущей серии для сериалов.
     */
    suspend fun enrichItemFromTmdb(itemId: String): Boolean = withContext(Dispatchers.IO) {
        val item = synchronized(lock) { items.firstOrNull { it.id == itemId } } ?: return@withContext false
        if (item.tmdbId <= 0) return@withContext false

        try {
            if (item.isSeries || item.mediaType == "tv") {
                val tvJson = fetchJson("https://$TMDB_HOST/3/tv/${item.tmdbId}?api_key=$TMDB_READ_KEY&language=ru-RU")
                    ?: return@withContext false
                val totalSeasons = tvJson.optInt("number_of_seasons", item.totalSeasons.coerceAtLeast(1)).coerceAtLeast(1)
                val targetSeason = item.seasonNumber.coerceIn(1, totalSeasons)
                val targetEpisode = item.episodeNumber.coerceAtLeast(1)

                var episodesInSeason = item.totalEpisodesInSeason.coerceAtLeast(1)
                val seasonsArr = tvJson.optJSONArray("seasons")
                if (seasonsArr != null) {
                    for (i in 0 until seasonsArr.length()) {
                        val sObj = seasonsArr.optJSONObject(i) ?: continue
                        if (sObj.optInt("season_number", -1) == targetSeason) {
                            episodesInSeason = sObj.optInt("episode_count", episodesInSeason).coerceAtLeast(1)
                            break
                        }
                    }
                }

                var epRuntimeMin = tvJson.optJSONArray("episode_run_time")?.optInt(0, 0) ?: 0
                var epTitle = item.episodeTitle
                val seasonJson = fetchJson("https://$TMDB_HOST/3/tv/${item.tmdbId}/season/$targetSeason?api_key=$TMDB_READ_KEY&language=ru-RU")
                val epsArr = seasonJson?.optJSONArray("episodes")
                if (epsArr != null) {
                    if (epsArr.length() > 0) {
                        episodesInSeason = epsArr.length()
                    }
                    for (i in 0 until epsArr.length()) {
                        val eObj = epsArr.optJSONObject(i) ?: continue
                        if (eObj.optInt("episode_number", -1) == targetEpisode) {
                            val name = eObj.optString("name", "").trim()
                            if (name.isNotBlank()) epTitle = name
                            val rt = eObj.optInt("runtime", 0)
                            if (rt > 0) epRuntimeMin = rt
                            break
                        }
                    }
                }

                val durationMs = if (epRuntimeMin > 0) epRuntimeMin * 60_000L else item.durationMs.coerceAtLeast(42 * 60_000L)
                val posterPath = tvJson.optString("poster_path", "").trim()
                val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") {
                    "https://image.tmdb.org/t/p/w342$posterPath"
                } else {
                    item.posterUrl
                }

                synchronized(lock) {
                    val cur = items.firstOrNull { it.id == itemId } ?: return@withContext false
                    upsertLocked(
                        cur.copy(
                            isSeries = true,
                            seasonNumber = targetSeason,
                            episodeNumber = targetEpisode.coerceAtMost(episodesInSeason),
                            totalSeasons = totalSeasons,
                            totalEpisodesInSeason = episodesInSeason,
                            episodeTitle = epTitle,
                            durationMs = durationMs,
                            posterUrl = posterUrl
                        )
                    )
                    saveToPrefsLocked()
                }
                true
            } else {
                val mvJson = fetchJson("https://$TMDB_HOST/3/movie/${item.tmdbId}?api_key=$TMDB_READ_KEY&language=ru-RU")
                    ?: return@withContext false
                val runtimeMin = mvJson.optInt("runtime", 0)
                val durationMs = if (runtimeMin > 0) runtimeMin * 60_000L else item.durationMs.coerceAtLeast(100 * 60_000L)
                val posterPath = mvJson.optString("poster_path", "").trim()
                val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") {
                    "https://image.tmdb.org/t/p/w342$posterPath"
                } else {
                    item.posterUrl
                }

                synchronized(lock) {
                    val cur = items.firstOrNull { it.id == itemId } ?: return@withContext false
                    upsertLocked(
                        cur.copy(
                            durationMs = durationMs,
                            posterUrl = posterUrl
                        )
                    )
                    saveToPrefsLocked()
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Синхронизирует прогресс просмотра при возврате в лаунчер:
     * 1) Читает системные MediaSession (dumpsys media_session) — извлекает позицию и метаданные.
     * 2) Учитывает время активного просмотра в целевом приложении.
     * 3) Если серия сериала завершена (>= 90%), автоматически переключает на следующую серию!
     * 4) Опционально подхватывает системный Android TV WatchNextProvider, если доступен.
     */
    suspend fun syncPlaybackOnResume(adbManager: AdbManager): Boolean = withContext(Dispatchers.IO) {
        var changed = false
        val session = activeSession
        activeSession = null

        val mediaSessions = parseMediaSessions(adbManager)

        // 1. Если была активная сессия просмотра из лаунчера — обновляем её прогресс
        if (session != null) {
            val currentItem = synchronized(lock) { items.firstOrNull { it.id == session.itemId } }
            if (currentItem != null) {
                val matchedMedia = mediaSessions.firstOrNull {
                    it.packageName.equals(session.packageName, ignoreCase = true) ||
                        (session.packageName.contains("lampa", true) && isExternalVideoPlayer(it.packageName)) ||
                        (session.packageName.contains("yourok.num", true) && isExternalVideoPlayer(it.packageName))
                }

                val elapsedMs = (System.currentTimeMillis() - session.startedAtMs).coerceAtLeast(0L)
                val knownDurationMs = when {
                    matchedMedia != null && matchedMedia.durationMs > 60_000L -> matchedMedia.durationMs
                    currentItem.durationMs > 60_000L -> currentItem.durationMs
                    currentItem.isSeries -> 45 * 60_000L
                    else -> 115 * 60_000L
                }

                val newPosMs = when {
                    matchedMedia != null && matchedMedia.positionMs > 10_000L -> matchedMedia.positionMs
                    elapsedMs >= MIN_ELAPSED_SYNC_MS -> (session.initialPositionMs + elapsedMs).coerceAtMost(knownDurationMs)
                    else -> currentItem.positionMs
                }

                // Если в метаданных плеера есть явный SxxExx — синхронизируем сезон/серию
                val parsedEp = matchedMedia?.description?.let { parseSeasonEpisodeFromText(it) }
                var updated = currentItem.copy(
                    positionMs = newPosMs,
                    durationMs = knownDurationMs,
                    seasonNumber = parsedEp?.first ?: currentItem.seasonNumber,
                    episodeNumber = parsedEp?.second ?: currentItem.episodeNumber,
                    lastWatchedAtMs = System.currentTimeMillis()
                )

                val ratio = if (knownDurationMs > 0L) newPosMs.toFloat() / knownDurationMs.toFloat() else 0f
                if (ratio >= COMPLETION_THRESHOLD) {
                    updated = applyCompletedLogic(updated)
                }

                synchronized(lock) {
                    upsertLocked(updated)
                    saveToPrefsLocked()
                }
                if (updated.isSeries && updated.episodeNumber != currentItem.episodeNumber) {
                    enrichItemFromTmdb(updated.id)
                }
                changed = true
            }
        }

        // 2. Подхватываем воспроизведение, запущенное вручную в кино-приложениях (SmartTube/Netflix/Nova/Vimu/Lampa)
        for (ms in mediaSessions) {
            if (!isTrackedVideoPackage(ms.packageName)) continue
            val desc = ms.description.trim()
            if (desc.length < 2) continue
            val primaryTitle = desc.substringBefore(",").trim()
            if (primaryTitle.length < 2) continue

            val alreadyExists = synchronized(lock) {
                items.any {
                    it.sourcePackageName.equals(ms.packageName, ignoreCase = true) &&
                        (it.title.equals(primaryTitle, ignoreCase = true) ||
                            it.originalTitle.equals(primaryTitle, ignoreCase = true))
                }
            }
            if (alreadyExists) {
                if (ms.positionMs > 10_000L) {
                    synchronized(lock) {
                        val idx = items.indexOfFirst {
                            it.sourcePackageName.equals(ms.packageName, ignoreCase = true) &&
                                (it.title.equals(primaryTitle, ignoreCase = true) ||
                                    it.originalTitle.equals(primaryTitle, ignoreCase = true))
                        }
                        if (idx >= 0) {
                            var cur = items[idx]
                            val dur = if (ms.durationMs > 60_000L) ms.durationMs else cur.durationMs
                            cur = cur.copy(
                                positionMs = ms.positionMs,
                                durationMs = dur,
                                lastWatchedAtMs = System.currentTimeMillis()
                            )
                            if (dur > 0L && (ms.positionMs.toFloat() / dur.toFloat()) >= COMPLETION_THRESHOLD) {
                                cur = applyCompletedLogic(cur)
                            }
                            items[idx] = cur
                            saveToPrefsLocked()
                            changed = true
                        }
                    }
                }
                continue
            }

            // Новый фильм/сериал из MediaSession -> обогащаем через TMDB
            val parsedEp = parseSeasonEpisodeFromText(desc)
            val cleanQuery = primaryTitle
                .replace(Regex("""(?i)\bS\d{1,2}\s*E\d{1,2}\b.*"""), "")
                .replace(Regex("""(?i)\b\d{1,2}x\d{1,2}\b.*"""), "")
                .trim()
            val tmdb = searchFirstTmdbItem(cleanQuery)
            val (label, badgeColor) = resolveSourceAppearance(ms.packageName)
            val isSeries = parsedEp != null || tmdb?.mediaType == "tv"
            val itemId = if (tmdb != null && tmdb.tmdbId > 0) {
                "tmdb_${tmdb.mediaType}_${tmdb.tmdbId}"
            } else {
                "ms_${ms.packageName}_${cleanQuery.lowercase().hashCode()}"
            }
            var newItem = WatchHistoryItem(
                id = itemId,
                tmdbId = tmdb?.tmdbId ?: 0,
                mediaType = if (isSeries) "tv" else "movie",
                title = tmdb?.title ?: cleanQuery,
                originalTitle = tmdb?.originalTitle ?: cleanQuery,
                year = tmdb?.year.orEmpty(),
                rating = tmdb?.rating ?: 0.0,
                overview = tmdb?.overview.orEmpty(),
                posterUrl = tmdb?.posterUrl,
                tmdbUrl = tmdb?.tmdbUrl.orEmpty(),
                sourceAppLabel = label,
                sourcePackageName = ms.packageName,
                sourceBadgeColorHex = badgeColor,
                lastWatchedAtMs = System.currentTimeMillis(),
                isSeries = isSeries,
                seasonNumber = parsedEp?.first ?: if (isSeries) 1 else 0,
                episodeNumber = parsedEp?.second ?: if (isSeries) 1 else 0,
                totalEpisodesInSeason = if (isSeries) 10 else 0,
                totalSeasons = if (isSeries) 1 else 0,
                positionMs = ms.positionMs,
                durationMs = if (ms.durationMs > 60_000L) ms.durationMs else if (isSeries) 45 * 60_000L else 110 * 60_000L,
                isCompleted = false
            )
            if (newItem.durationMs > 0L && (newItem.positionMs.toFloat() / newItem.durationMs.toFloat()) >= COMPLETION_THRESHOLD) {
                newItem = applyCompletedLogic(newItem)
            }
            synchronized(lock) {
                upsertLocked(newItem)
                saveToPrefsLocked()
            }
            if (newItem.tmdbId > 0) {
                enrichItemFromTmdb(newItem.id)
            }
            changed = true
        }

        // 3. Безопасная попытка чтения Android TV WatchNextProvider (если система выдаёт доступ)
        if (importAndroidTvWatchNextSafe()) {
            changed = true
        }

        changed
    }

    /**
     * Переключает сериал на следующую (+1) или предыдущую (-1) серию вручную или после окончания серии.
     */
    suspend fun shiftSeriesEpisode(itemId: String, delta: Int): WatchHistoryItem? {
        val updated = synchronized(lock) {
            val cur = items.firstOrNull { it.id == itemId } ?: return null
            if (!cur.isSeries) return cur
            val next = if (delta >= 0) {
                advanceOneEpisode(cur)
            } else {
                rewindOneEpisode(cur)
            }
            upsertLocked(next)
            saveToPrefsLocked()
            next
        }
        if (updated.tmdbId > 0 && !updated.isCompleted) {
            enrichItemFromTmdb(updated.id)
        }
        return synchronized(lock) { items.firstOrNull { it.id == itemId } } ?: updated
    }

    fun markCompleted(itemId: String) {
        synchronized(lock) {
            val cur = items.firstOrNull { it.id == itemId } ?: return
            val next = if (cur.isSeries) {
                // Для сериала «Серия просмотрена» переводит на следующую серию, пока сезон/сериал не закончится
                applyCompletedLogic(cur)
            } else {
                cur.copy(isCompleted = true, positionMs = cur.durationMs)
            }
            upsertLocked(next)
            saveToPrefsLocked()
        }
    }

    fun markFullyFinished(itemId: String) {
        synchronized(lock) {
            val cur = items.firstOrNull { it.id == itemId } ?: return
            upsertLocked(cur.copy(isCompleted = true, isNextEpisodeReady = false))
            saveToPrefsLocked()
        }
    }

    fun restoreToContinueWatching(itemId: String) {
        synchronized(lock) {
            val cur = items.firstOrNull { it.id == itemId } ?: return
            upsertLocked(cur.copy(isCompleted = false, lastWatchedAtMs = System.currentTimeMillis()))
            saveToPrefsLocked()
        }
    }

    fun removeFromHistory(itemId: String) {
        synchronized(lock) {
            items.removeAll { it.id == itemId }
            saveToPrefsLocked()
        }
    }

    private fun applyCompletedLogic(item: WatchHistoryItem): WatchHistoryItem {
        if (!item.isSeries) {
            return item.copy(
                isCompleted = true,
                isNextEpisodeReady = false,
                positionMs = item.durationMs
            )
        }
        return advanceOneEpisode(item)
    }

    private fun advanceOneEpisode(item: WatchHistoryItem): WatchHistoryItem {
        val maxEp = item.totalEpisodesInSeason.coerceAtLeast(1)
        val maxSeason = item.totalSeasons.coerceAtLeast(1)
        val curSeason = item.seasonNumber.coerceAtLeast(1)
        val curEp = item.episodeNumber.coerceAtLeast(1)

        return when {
            curEp < maxEp -> item.copy(
                seasonNumber = curSeason,
                episodeNumber = curEp + 1,
                episodeTitle = "",
                positionMs = 0L,
                isCompleted = false,
                isNextEpisodeReady = true,
                lastWatchedAtMs = System.currentTimeMillis()
            )
            curSeason < maxSeason -> item.copy(
                seasonNumber = curSeason + 1,
                episodeNumber = 1,
                episodeTitle = "",
                positionMs = 0L,
                isCompleted = false,
                isNextEpisodeReady = true,
                lastWatchedAtMs = System.currentTimeMillis()
            )
            else -> item.copy(
                isCompleted = true,
                isNextEpisodeReady = false,
                positionMs = item.durationMs
            )
        }
    }

    private fun rewindOneEpisode(item: WatchHistoryItem): WatchHistoryItem {
        val curSeason = item.seasonNumber.coerceAtLeast(1)
        val curEp = item.episodeNumber.coerceAtLeast(1)
        return when {
            curEp > 1 -> item.copy(
                episodeNumber = curEp - 1,
                episodeTitle = "",
                positionMs = 0L,
                isCompleted = false,
                isNextEpisodeReady = false,
                lastWatchedAtMs = System.currentTimeMillis()
            )
            curSeason > 1 -> item.copy(
                seasonNumber = curSeason - 1,
                episodeNumber = 1,
                episodeTitle = "",
                positionMs = 0L,
                isCompleted = false,
                isNextEpisodeReady = false,
                lastWatchedAtMs = System.currentTimeMillis()
            )
            else -> item.copy(positionMs = 0L, isNextEpisodeReady = false)
        }
    }

    private fun importAndroidTvWatchNextSafe(): Boolean {
        return try {
            val uri = Uri.parse("content://android.media.tv/watch_next_program")
            val projection = arrayOf(
                "package_name",
                "type",
                "title",
                "episode_title",
                "season_display_number",
                "episode_display_number",
                "last_playback_position_millis",
                "duration_millis",
                "poster_art_uri",
                "intent_uri",
                "last_engagement_time_utc_millis"
            )
            var imported = false
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val pkg = cursor.getString(0).orEmpty()
                    val type = cursor.getInt(1)
                    val title = cursor.getString(2).orEmpty().trim()
                    if (pkg.isBlank() || title.isBlank()) continue
                    val epTitle = cursor.getString(3).orEmpty().trim()
                    val season = cursor.getString(4)?.toIntOrNull() ?: 0
                    val episode = cursor.getString(5)?.toIntOrNull() ?: 0
                    val posMs = cursor.getLong(6).coerceAtLeast(0L)
                    val durMs = cursor.getLong(7).coerceAtLeast(0L)
                    val poster = cursor.getString(8)?.takeIf { it.isNotBlank() }
                    val intentUri = cursor.getString(9)?.takeIf { it.isNotBlank() }
                    val engagedMs = cursor.getLong(10).takeIf { it > 0L } ?: System.currentTimeMillis()

                    val isSeries = type == 1 || type == 2 || type == 3 || season > 0 || episode > 0
                    val (label, badgeColor) = resolveSourceAppearance(pkg)
                    val itemId = "wn_${pkg}_${title.lowercase().hashCode()}"
                    var entry = WatchHistoryItem(
                        id = itemId,
                        tmdbId = 0,
                        mediaType = if (isSeries) "tv" else "movie",
                        title = title,
                        originalTitle = title,
                        year = "",
                        rating = 0.0,
                        overview = "",
                        posterUrl = poster,
                        tmdbUrl = "",
                        sourceAppLabel = label,
                        sourcePackageName = pkg,
                        sourceBadgeColorHex = badgeColor,
                        lastWatchedAtMs = engagedMs,
                        isSeries = isSeries,
                        seasonNumber = if (isSeries) season.coerceAtLeast(1) else 0,
                        episodeNumber = if (isSeries) episode.coerceAtLeast(1) else 0,
                        episodeTitle = epTitle,
                        positionMs = posMs,
                        durationMs = durMs,
                        isCompleted = false,
                        resumeIntentUri = intentUri
                    )
                    if (durMs > 0L && (posMs.toFloat() / durMs.toFloat()) >= COMPLETION_THRESHOLD) {
                        entry = applyCompletedLogic(entry)
                    }
                    synchronized(lock) {
                        upsertLocked(entry)
                        saveToPrefsLocked()
                    }
                    imported = true
                }
            }
            imported
        } catch (_: Exception) {
            false
        }
    }

    private data class ParsedMediaSession(
        val packageName: String,
        val positionMs: Long,
        val durationMs: Long,
        val description: String
    )

    private suspend fun parseMediaSessions(adbManager: AdbManager): List<ParsedMediaSession> {
        val raw = adbManager.executeShell("dumpsys media_session").getOrNull() ?: return emptyList()
        val result = mutableListOf<ParsedMediaSession>()
        var currentPkg = ""
        var currentPos = 0L
        var currentDur = 0L
        var currentDesc = ""

        fun flush() {
            if (currentPkg.isNotBlank() && (currentDesc.isNotBlank() || currentPos > 0L)) {
                result.add(ParsedMediaSession(currentPkg, currentPos, currentDur, currentDesc))
            }
            currentPkg = ""
            currentPos = 0L
            currentDur = 0L
            currentDesc = ""
        }

        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("package=")) {
                if (currentPkg.isNotBlank()) flush()
                currentPkg = trimmed.removePrefix("package=").trim()
            } else if (trimmed.startsWith("state=PlaybackState")) {
                Regex("""position=(\d+)""").find(trimmed)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let {
                    currentPos = it
                }
            } else if (trimmed.startsWith("metadata:")) {
                val descIdx = trimmed.indexOf("description=")
                if (descIdx >= 0) {
                    currentDesc = trimmed.substring(descIdx + "description=".length).trim()
                }
                Regex("""duration=(\d+)""").find(trimmed)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let {
                    currentDur = it
                }
            }
        }
        flush()
        return result
    }

    private fun parseSeasonEpisodeFromText(text: String): Pair<Int, Int>? {
        Regex("""(?i)\bS(\d{1,2})\s*[\.\-_ ]*E(\d{1,3})\b""").find(text)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return null
            val e = m.groupValues[2].toIntOrNull() ?: return null
            return s to e
        }
        Regex("""(?i)\b(\d{1,2})x(\d{1,3})\b""").find(text)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return null
            val e = m.groupValues[2].toIntOrNull() ?: return null
            return s to e
        }
        Regex("""(?i)(?:сезон|season)\s*(\d{1,2})\D{1,12}(?:серия|эпизод|episode)\s*(\d{1,3})""").find(text)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return null
            val e = m.groupValues[2].toIntOrNull() ?: return null
            return s to e
        }
        return null
    }

    private fun isExternalVideoPlayer(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p.contains("nova") || p.contains("vimu") || p.contains("vlc") ||
            p.contains("mxtech") || p.contains("justplayer") || p.contains("mpv") || p.contains("kodi")
    }

    private fun isTrackedVideoPackage(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p.contains("lampa") || p.contains("yourok.num") || p.contains("cloudstream") ||
            p.contains("stremio") || p.contains("netflix") || p.contains("amazonvideo") ||
            p.contains("primevideo") || p.contains("smarttube") || p.contains("youtube.tv") ||
            isExternalVideoPlayer(p)
    }

    private fun resolveSourceAppearance(pkg: String): Pair<String, Long> {
        val p = pkg.lowercase()
        return when {
            p.contains("lampa") -> "LAMPA" to 0xFF0EA5E9
            p.contains("yourok.num") -> "NUM" to 0xFFF59E0B
            p.contains("cloudstream") -> "CloudStream" to 0xFF8B5CF6
            p.contains("stremio") -> "Stremio" to 0xFFA855F7
            p.contains("netflix") -> "Netflix" to 0xFFE50914
            p.contains("amazonvideo") || p.contains("primevideo") -> "Prime Video" to 0xFF00A8E1
            p.contains("smarttube") -> "SmartTube" to 0xFFEF4444
            p.contains("youtube") -> "YouTube" to 0xFFDC2626
            p.contains("nova") -> "Nova Player" to 0xFF38BDF8
            p.contains("vimu") -> "Vimu Player" to 0xFF22C55E
            p.contains("kodi") -> "Kodi" to 0xFF0284C7
            else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() } to 0xFF64748B
        }
    }

    private fun fetchJson(urlStr: String): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 6000
            }
            if (conn.responseCode != 200) return null
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (_: Exception) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun fetchTmdbBasicItem(mediaType: String, tmdbId: Int): MovieSearchResult? {
        val obj = fetchJson("https://$TMDB_HOST/3/$mediaType/$tmdbId?api_key=$TMDB_READ_KEY&language=ru-RU") ?: return null
        val title = if (mediaType == "movie") {
            obj.optString("title", "").ifBlank { obj.optString("original_title", "") }
        } else {
            obj.optString("name", "").ifBlank { obj.optString("original_name", "") }
        }.trim()
        if (title.isBlank()) return null
        val originalTitle = if (mediaType == "movie") obj.optString("original_title", title) else obj.optString("original_name", title)
        val dateRaw = if (mediaType == "movie") obj.optString("release_date", "") else obj.optString("first_air_date", "")
        val posterPath = obj.optString("poster_path", "").trim()
        val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") "https://image.tmdb.org/t/p/w342$posterPath" else null
        return MovieSearchResult(
            tmdbId = tmdbId,
            mediaType = mediaType,
            title = title,
            originalTitle = originalTitle,
            year = dateRaw.take(4),
            rating = obj.optDouble("vote_average", 0.0),
            overview = obj.optString("overview", "").trim(),
            posterUrl = posterUrl,
            tmdbUrl = "https://www.themoviedb.org/$mediaType/$tmdbId",
            sources = emptyList()
        )
    }

    private fun searchFirstTmdbItem(rawQuery: String): MovieSearchResult? {
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2) return null
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val root = fetchJson("https://$TMDB_HOST/3/search/multi?api_key=$TMDB_READ_KEY&language=ru-RU&include_adult=false&query=$encoded")
            ?: return null
        val arr = root.optJSONArray("results") ?: return null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val mediaType = obj.optString("media_type", "")
            if (mediaType != "movie" && mediaType != "tv") continue
            val id = obj.optInt("id", -1)
            if (id <= 0) continue
            val title = if (mediaType == "movie") {
                obj.optString("title", "").ifBlank { obj.optString("original_title", "") }
            } else {
                obj.optString("name", "").ifBlank { obj.optString("original_name", "") }
            }.trim()
            if (title.isBlank()) continue
            val originalTitle = if (mediaType == "movie") obj.optString("original_title", title) else obj.optString("original_name", title)
            val dateRaw = if (mediaType == "movie") obj.optString("release_date", "") else obj.optString("first_air_date", "")
            val posterPath = obj.optString("poster_path", "").trim()
            val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") "https://image.tmdb.org/t/p/w342$posterPath" else null
            return MovieSearchResult(
                tmdbId = id,
                mediaType = mediaType,
                title = title,
                originalTitle = originalTitle,
                year = dateRaw.take(4),
                rating = obj.optDouble("vote_average", 0.0),
                overview = obj.optString("overview", "").trim(),
                posterUrl = posterUrl,
                tmdbUrl = "https://www.themoviedb.org/$mediaType/$id",
                sources = emptyList()
            )
        }
        return null
    }

    private fun upsertLocked(item: WatchHistoryItem) {
        items.removeAll { it.id == item.id }
        items.add(0, item)
        if (items.size > MAX_HISTORY_ITEMS) {
            items.subList(MAX_HISTORY_ITEMS, items.size).clear()
        }
    }

    private fun loadFromPrefs() {
        val raw = prefs.getString(KEY_ITEMS_JSON, null) ?: return
        try {
            val arr = JSONArray(raw)
            synchronized(lock) {
                items.clear()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    val title = o.optString("title", "").trim()
                    if (id.isBlank() || title.isBlank()) continue
                    items.add(
                        WatchHistoryItem(
                            id = id,
                            tmdbId = o.optInt("tmdbId", 0),
                            mediaType = o.optString("mediaType", "movie"),
                            title = title,
                            originalTitle = o.optString("originalTitle", title),
                            year = o.optString("year", ""),
                            rating = o.optDouble("rating", 0.0),
                            overview = o.optString("overview", ""),
                            posterUrl = o.optString("posterUrl", "").takeIf { it.isNotBlank() },
                            tmdbUrl = o.optString("tmdbUrl", ""),
                            sourceAppLabel = o.optString("sourceAppLabel", "LAMPA"),
                            sourcePackageName = o.optString("sourcePackageName", "top.rootu.lampa"),
                            sourceBadgeColorHex = o.optLong("sourceBadgeColorHex", 0xFF0EA5E9),
                            lastWatchedAtMs = o.optLong("lastWatchedAtMs", System.currentTimeMillis()),
                            isSeries = o.optBoolean("isSeries", false),
                            seasonNumber = o.optInt("seasonNumber", 0),
                            episodeNumber = o.optInt("episodeNumber", 0),
                            totalEpisodesInSeason = o.optInt("totalEpisodesInSeason", 0),
                            totalSeasons = o.optInt("totalSeasons", 0),
                            episodeTitle = o.optString("episodeTitle", ""),
                            positionMs = o.optLong("positionMs", 0L),
                            durationMs = o.optLong("durationMs", 0L),
                            isCompleted = o.optBoolean("isCompleted", false),
                            isNextEpisodeReady = o.optBoolean("isNextEpisodeReady", false),
                            resumeIntentUri = o.optString("resumeIntentUri", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun saveToPrefsLocked() {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("tmdbId", item.tmdbId)
                    put("mediaType", item.mediaType)
                    put("title", item.title)
                    put("originalTitle", item.originalTitle)
                    put("year", item.year)
                    put("rating", item.rating)
                    put("overview", item.overview)
                    put("posterUrl", item.posterUrl.orEmpty())
                    put("tmdbUrl", item.tmdbUrl)
                    put("sourceAppLabel", item.sourceAppLabel)
                    put("sourcePackageName", item.sourcePackageName)
                    put("sourceBadgeColorHex", item.sourceBadgeColorHex)
                    put("lastWatchedAtMs", item.lastWatchedAtMs)
                    put("isSeries", item.isSeries)
                    put("seasonNumber", item.seasonNumber)
                    put("episodeNumber", item.episodeNumber)
                    put("totalEpisodesInSeason", item.totalEpisodesInSeason)
                    put("totalSeasons", item.totalSeasons)
                    put("episodeTitle", item.episodeTitle)
                    put("positionMs", item.positionMs)
                    put("durationMs", item.durationMs)
                    put("isCompleted", item.isCompleted)
                    put("isNextEpisodeReady", item.isNextEpisodeReady)
                    put("resumeIntentUri", item.resumeIntentUri.orEmpty())
                }
            )
        }
        prefs.edit().putString(KEY_ITEMS_JSON, arr.toString()).apply()
    }
}
