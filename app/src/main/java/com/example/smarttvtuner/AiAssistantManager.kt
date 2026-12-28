package com.example.smarttvtuner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.smarttvtuner.model.MovieAggregatorApp
import com.example.smarttvtuner.model.MovieSearchResult
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class ExternalAiProfile(
    val id: String,
    val displayName: String,
    val wakeWords: List<String>,
    val apiKey: String,
    val model: String,
    val endpoint: String
)

data class AiActionResult(
    val sourceLabel: String,
    val replyText: String,
    val suggestedTitles: List<String> = emptyList(),
    val movieResults: List<MovieSearchResult> = emptyList(),
    val directActionExecuted: Boolean = false,
    val expectFollowUpVoice: Boolean = false
)

private data class ChatTurn(
    val role: String,
    val text: String
)

private data class TmdbCandidate(
    val id: Int,
    val title: String,
    val originalTitle: String,
    val year: String,
    val mediaType: String
)

class AiAssistantManager(
    private val context: Context,
    private val adbManager: AdbManager
) {
    companion object {
        private val DEFAULT_GEMINI_API_KEY: String
            get() = BuildConfig.DEFAULT_GEMINI_API_KEY
        private const val GEMINI_HOST = "generativelanguage" + ".googleapis.com"
        private const val OPENAI_HOST = "api.openai" + ".com"
        private const val YOUTUBE_HOST = "www.youtube" + ".com"
        private const val TMDB_HOST = "api.themoviedb" + ".org"
        private const val TMDB_READ_KEY = "4ef0d7355d9ffb5151e987764708ce96"

        internal fun extractCityFromWeatherPhrase(lowerPhrase: String): String? {
            val clean = lowerPhrase
                .replace(Regex("[.,!?«»\"]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            val patterns = listOf(
                Regex("(?:погод[ауеы]?|город[аеу]?)\\s+(?:(?:в|во|на|для|по)\\s+)?(?:город[еау]?\\s+)?([а-яёa-z\\-]+(?:\\s+[а-яёa-z\\-]+)?)"),
                Regex("(?:в|во|на)\\s+(?:город[еау]?\\s+)?([а-яёa-z\\-]+(?:\\s+[а-яёa-z\\-]+)?)\\s+погод[ауеы]?")
            )

            val stopWords = setOf(
                "сегодня", "завтра", "послезавтра", "вчера", "завтрашний", "сегодняшний",
                "сейчас", "плиз", "пожалуйста", "какая", "какой",
                "будет", "температура", "на", "в", "во", "для", "по", "город", "городе",
                "города", "погода", "погоду", "экране", "виджете", "покажи", "переключи",
                "смени", "поменяй", "поставь", "установи", "обнови", "обновить", "узнай",
                "скажи", "расскажи", "добавь", "сделай", "собери", "собрать", "задача", "задачу",
                "ближайший", "ближайшие", "ближайших", "ближайшую", "ближайшее", "время",
                "почасовой", "почасовую", "почасовая", "почасовые", "прогноз", "прогноза", "прогнозе",
                "день", "дня", "дней", "неделю", "недели", "недель", "месяц", "выходные", "выходных",
                "час", "часа", "часов", "утро", "утром", "днём", "днем", "вечер", "вечером", "ночь", "ночью",
                "один", "два", "две", "три", "четыре", "пять", "шесть", "семь", "десять", "пару", "несколько", "тр"
            )

            for (pattern in patterns) {
                val match = pattern.find(clean) ?: continue
                val candidateTokens = match.groupValues[1]
                    .split(" ")
                    .filter { tok ->
                        tok.length >= 2 &&
                            tok !in stopWords &&
                            tok.none { it.isDigit() } &&
                            !tok.startsWith("ближайш") &&
                            !tok.startsWith("почасов") &&
                            !tok.startsWith("прогноз")
                    }
                val candidate = candidateTokens.joinToString(" ").trim()
                if (candidate.length >= 2) {
                    return normalizeRussianCityName(candidate)
                }
            }
            return null
        }

        private fun normalizeRussianCityName(raw: String): String {
            val key = raw.lowercase(Locale.getDefault()).trim()
            val exactMap = mapOf(
                "москве" to "Москва", "москву" to "Москва", "москва" to "Москва",
                "санкт-петербурге" to "Санкт-Петербург", "петербурге" to "Санкт-Петербург", "питере" to "Санкт-Петербург",
                "киев" to "Киев", "киеве" to "Киев", "киева" to "Киев", "київ" to "Киев", "києві" to "Киев",
                "харьков" to "Харьков", "харькове" to "Харьков", "харків" to "Харьков", "харкові" to "Харьков",
                "запорожье" to "Запорожье", "запоріжжя" to "Запорожье", "запоріжжі" to "Запорожье",
                "днепр" to "Днепр", "днепре" to "Днепр", "дніпро" to "Днепр", "дніпрі" to "Днепр",
                "одесса" to "Одесса", "одессе" to "Одесса", "одессу" to "Одесса", "одесу" to "Одесса", "одесі" to "Одесса",
                "львов" to "Львов", "львове" to "Львов", "львів" to "Львов", "львові" to "Львов",
                "николаев" to "Николаев", "николаеве" to "Николаев", "миколаїв" to "Николаев",
                "херсон" to "Херсон", "херсоне" to "Херсон",
                "полтава" to "Полтава", "полтаве" to "Полтава", "полтаву" to "Полтава",
                "винница" to "Винница", "виннице" to "Винница", "винницу" to "Винница",
                "чернигов" to "Чернигов", "чернигове" to "Чернигов",
                "черкассы" to "Черкассы", "черкассах" to "Черкассы",
                "житомир" to "Житомир", "житомире" to "Житомир",
                "сумы" to "Сумы", "сумах" to "Сумы",
                "ровно" to "Ровно", "луцк" to "Луцк", "луцке" to "Луцк",
                "тернополь" to "Тернополь", "тернополе" to "Тернополь",
                "черновцы" to "Черновцы", "черновцах" to "Черновцы",
                "ужгород" to "Ужгород", "ужгороде" to "Ужгород",
                "кривой рог" to "Кривой Рог", "кривом роге" to "Кривой Рог",
                "ивано-франковск" to "Ивано-Франковск", "ивано-франковске" to "Ивано-Франковск",
                "минск" to "Минск", "минске" to "Минск",
                "варшава" to "Варшава", "варшаве" to "Варшава", "варшаву" to "Варшава",
                "краков" to "Краков", "кракове" to "Краков",
                "берлин" to "Берлин", "берлине" to "Берлин",
                "прага" to "Прага", "праге" to "Прага", "прагу" to "Прага",
                "вена" to "Вена", "вене" to "Вена", "вену" to "Вена",
                "будапешт" to "Будапешт", "будапеште" to "Будапешт",
                "рим" to "Рим", "риме" to "Рим",
                "мадрид" to "Мадрид", "мадриде" to "Мадрид",
                "стамбул" to "Стамбул", "стамбуле" to "Стамбул",
                "лондон" to "Лондон", "лондоне" to "Лондон",
                "париж" to "Париж", "париже" to "Париж",
                "токио" to "Токио", "нью-йорк" to "Нью-Йорк", "нью-йорке" to "Нью-Йорк"
            )
            exactMap[key]?.let { return it }

            val cleanedStem = when {
                key.endsWith("ах") && key.length > 5 -> key.dropLast(2) + "ы"
                key.endsWith("ях") && key.length > 5 -> key.dropLast(2) + "и"
                key.endsWith("ии") && key.length > 4 -> key.dropLast(2) + "ия"
                key.endsWith("е") && key.length > 4 -> key.dropLast(1)
                key.endsWith("у") && key.length > 4 -> key.dropLast(1) + "а"
                else -> key
            }
            return cleanedStem.split(" ").joinToString(" ") { word ->
                word.split("-").joinToString("-") { part ->
                    part.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                }
            }
        }
    }

    private val prefs by lazy { context.getSharedPreferences("ai_assistant_prefs", Context.MODE_PRIVATE) }
    private val bgScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var onSpeechFinishedCallback: (() -> Unit)? = null

    private val conversationHistory = mutableListOf<ChatTurn>()
    private var lastTurnWasMovie = false
    private val lastSuggestedCandidates = mutableMapOf<String, TmdbCandidate>()
    private val pendingAppCandidates = mutableListOf<InstalledTvApp>()
    private var pendingSearchQuery: String? = null
    private var lastInteractionMs = 0L
    private val sessionTimeoutMs = 15 * 60 * 1000L
    @Volatile
    private var primedLampaPid: String? = null
    @Volatile
    private var lastLampaWarmedAtMs: Long = 0L

    var onMediaLaunched: ((pkg: String, query: String, tmdbUrl: String?) -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale.forLanguageTag("ru-RU"))
                isTtsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                if (isTtsReady) {
                    applyVoiceGender(getVoiceGender())
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            val cb = onSpeechFinishedCallback
                            onSpeechFinishedCallback = null
                            cb?.invoke()
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onSpeechFinishedCallback = null
                        }
                    })
                }
            }
        }
    }

    fun getVoiceGender(): String {
        return prefs.getString("tts_voice_gender", "female") ?: "female"
    }

    fun setVoiceGenderAndPreview(gender: String) {
        val normalized = if (gender == "male") "male" else "female"
        prefs.edit().putString("tts_voice_gender", normalized).apply()
        applyVoiceGender(normalized)
        val preview = if (normalized == "male") {
            "Привет! Выбран мужской тембр голоса."
        } else {
            "Привет! Выбран женский тембр голоса."
        }
        speak(preview)
    }

    private fun applyVoiceGender(gender: String) {
        val engine = tts ?: return
        if (!isTtsReady) return

        val ruVoices = try {
            engine.voices?.filter {
                it.locale.language.equals("ru", ignoreCase = true) && !it.isNetworkConnectionRequired
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        if (gender == "male") {
            val maleVoice = ruVoices.firstOrNull {
                val n = it.name.lowercase()
                n.contains("rum") || n.contains("cfd") || n.contains("male")
            }
            if (maleVoice != null) {
                engine.voice = maleVoice
                engine.setPitch(0.90f)
            } else {
                engine.setPitch(0.76f)
            }
            engine.setSpeechRate(0.96f)
        } else {
            val femaleVoice = ruVoices.firstOrNull {
                val n = it.name.lowercase()
                n.contains("ruf") || n.contains("dfc") || n.contains("female")
            }
            if (femaleVoice != null) {
                engine.voice = femaleVoice
                engine.setPitch(1.06f)
            } else {
                engine.setPitch(1.52f)
            }
            engine.setSpeechRate(1.04f)
        }
    }

    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        if (!isTtsReady) {
            onComplete?.invoke()
            return
        }
        applyVoiceGender(getVoiceGender())

        val cleanText = text
            .replace("*", " ")
            .replace("#", " ")
            .replace("`", " ")
            .replace("«", " ")
            .replace("»", " ")
            .replace("[", " ")
            .replace("]", " ")
            .trim()
            .take(1500)

        if (cleanText.isEmpty()) {
            onComplete?.invoke()
            return
        }

        onSpeechFinishedCallback = onComplete
        val params = Bundle()
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, "tv_ai_reply_${System.currentTimeMillis()}")
    }

    fun isSpeakingNow(): Boolean {
        return runCatching { tts?.isSpeaking == true }.getOrDefault(false)
    }

    fun stopSpeaking() {
        onSpeechFinishedCallback = null
        tts?.stop()
    }

    fun shutdown() {
        onSpeechFinishedCallback = null
        tts?.stop()
        tts?.shutdown()
    }

    fun clearConversationHistory() {
        conversationHistory.clear()
        lastTurnWasMovie = false
        lastSuggestedCandidates.clear()
        pendingAppCandidates.clear()
        pendingSearchQuery = null
        lastInteractionMs = 0L
    }

    private fun recordLocalTurnInHistory(userText: String, modelText: String, isMovieContext: Boolean) {
        conversationHistory.add(ChatTurn("user", userText))
        conversationHistory.add(ChatTurn("model", modelText))
        while (conversationHistory.size > 10) {
            conversationHistory.removeAt(0)
        }
        lastTurnWasMovie = isMovieContext
    }

    fun getProfiles(): List<ExternalAiProfile> {
        val geminiWords = (prefs.getString("gemini_wake", "геша, гемини, gemini") ?: "геша, гемини, gemini")
            .split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }

        val openaiWords = (prefs.getString("openai_wake", "гриша, чат гпт, chatgpt, гпт") ?: "гриша, чат гпт, chatgpt, гпт")
            .split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }

        val customWords = (prefs.getString("custom_wake", "джарвис, клод, дипсик, внешний ии") ?: "джарвис, клод, дипсик, внешний ии")
            .split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }

        val cleanBuiltInKey = DEFAULT_GEMINI_API_KEY
            .replace("\r", "")
            .lines()
            .lastOrNull { it.isNotBlank() }
            ?.trim()
            ?.substringAfter("DEFAULT_GEMINI_API_KEY=")
            ?.trim()
            .orEmpty()
        val savedGeminiKey = (prefs.getString("gemini_key", "") ?: "")
            .replace("\r", "")
            .lines()
            .lastOrNull { it.isNotBlank() }
            ?.trim()
            ?.substringAfter("DEFAULT_GEMINI_API_KEY=")
            ?.trim()
            .orEmpty()
        val activeGeminiKey = savedGeminiKey.ifBlank { cleanBuiltInKey }

        return listOf(
            ExternalAiProfile(
                id = "gemini",
                displayName = "Google Gemini",
                wakeWords = geminiWords,
                apiKey = activeGeminiKey,
                model = prefs.getString("gemini_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite",
                endpoint = ""
            ),
            ExternalAiProfile(
                id = "openai",
                displayName = "ChatGPT",
                wakeWords = openaiWords,
                apiKey = prefs.getString("openai_key", "") ?: "",
                model = prefs.getString("openai_model", "gpt-4o-mini") ?: "gpt-4o-mini",
                endpoint = "https://" + OPENAI_HOST + "/v1/chat/completions"
            ),
            ExternalAiProfile(
                id = "custom",
                displayName = "Внешний ИИ",
                wakeWords = customWords,
                apiKey = prefs.getString("custom_key", "") ?: "",
                model = prefs.getString("custom_model", "") ?: "",
                endpoint = prefs.getString("custom_endpoint", "") ?: ""
            )
        )
    }

    fun saveProfile(id: String, wakeWords: String, apiKey: String, model: String = "", endpoint: String = "") {
        val editor = prefs.edit()
        when (id.lowercase()) {
            "gemini" -> {
                if (wakeWords.isNotBlank()) editor.putString("gemini_wake", wakeWords.trim())
                if (apiKey.isNotBlank()) editor.putString("gemini_key", apiKey.trim())
                if (model.isNotBlank()) editor.putString("gemini_model", model.trim())
            }
            "openai" -> {
                if (wakeWords.isNotBlank()) editor.putString("openai_wake", wakeWords.trim())
                if (apiKey.isNotBlank()) editor.putString("openai_key", apiKey.trim())
                if (model.isNotBlank()) editor.putString("openai_model", model.trim())
            }
            "custom" -> {
                if (wakeWords.isNotBlank()) editor.putString("custom_wake", wakeWords.trim())
                if (apiKey.isNotBlank()) editor.putString("custom_key", apiKey.trim())
                if (model.isNotBlank()) editor.putString("custom_model", model.trim())
                if (endpoint.isNotBlank()) editor.putString("custom_endpoint", endpoint.trim())
            }
        }
        editor.apply()
    }

    fun getSummaryStatus(): String {
        val profiles = getProfiles()
        val openaiReady = profiles.first { it.id == "openai" }.apiKey.isNotBlank()
        val customReady = profiles.first { it.id == "custom" }.apiKey.isNotBlank()
        val genderLabel = if (getVoiceGender() == "male") "Мужской голос" else "Женский голос"
        val paidInfo = buildList {
            if (openaiReady) add("ChatGPT")
            if (customReady) add("Внешний ИИ")
        }.joinToString("+")
        val modeText = if (paidInfo.isNotEmpty()) "Gemini + $paidInfo" else "Gemini активен"

        return "⚡ $modeText - 🗣️ $genderLabel"
    }

    suspend fun processVoiceOrText(
        rawQuery: String,
        onSleepRequest: () -> Unit,
        onWeatherRequest: (String?) -> Unit
    ): AiActionResult {
        val original = rawQuery.trim()
        val lower = original.lowercase(Locale.getDefault())

        val now = System.currentTimeMillis()
        if (lastInteractionMs > 0L && (now - lastInteractionMs) > sessionTimeoutMs) {
            conversationHistory.clear()
            lastSuggestedCandidates.clear()
            pendingAppCandidates.clear()
            pendingSearchQuery = null
        }
        lastInteractionMs = now

        tryExecuteInstantLocalCommand(original, lower, onSleepRequest, onWeatherRequest)?.let { localRes ->
            if (!localRes.directActionExecuted) {
                val movieSummary = if (localRes.movieResults.isNotEmpty()) {
                    val titles = localRes.movieResults.take(5).joinToString(", ") { "«${it.title}» (${it.year})" }
                    "${localRes.replyText} Найденные фильмы: $titles."
                } else {
                    localRes.replyText
                }
                recordLocalTurnInHistory(original, movieSummary, isMovieContext = localRes.movieResults.isNotEmpty())
            }
            return localRes
        }

        val profiles = getProfiles()

        val introWords = listOf("скажи ", "спроси ", "позови ", "эй ", "слушай ")
        var strippedIntro = original
        for (w in introWords) {
            if (strippedIntro.lowercase(Locale.getDefault()).startsWith(w)) {
                strippedIntro = strippedIntro.substring(w.length).trim()
                break
            }
        }

        for (profile in profiles.filter { it.id != "gemini" }) {
            for (wake in profile.wakeWords) {
                if (wake.isEmpty()) continue
                val stem = if (wake.length >= 4 && (wake.endsWith("а") || wake.endsWith("я"))) {
                    wake.dropLast(1)
                } else {
                    wake
                }
                if (strippedIntro.lowercase(Locale.getDefault()).startsWith(stem)) {
                    val rest = strippedIntro.substring(stem.length)
                        .trimStart('а', 'е', 'у', 'о', 'ы', 'и', 'А', 'Е', 'У', 'О', 'Ы', 'И', ',', '.', ':', '!', '?', ' ', '-')
                        .trim()
                    if (profile.apiKey.isBlank()) {
                        return AiActionResult(
                            sourceLabel = profile.displayName,
                            replyText = "Для профиля ${profile.displayName} ещё не вписан ключ. Нажми кнопку Ключи QR, чтобы добавить его с телефона."
                        )
                    }
                    val prompt = rest.ifEmpty { "Привет!" }
                    return runDirectChatBrain(profile, prompt)
                }
            }
        }

        val geminiProfile = profiles.first { it.id == "gemini" }
        var cleanPrompt = strippedIntro
        for (wake in geminiProfile.wakeWords) {
            val stem = if (wake.length >= 4 && (wake.endsWith("а") || wake.endsWith("я"))) wake.dropLast(1) else wake
            if (cleanPrompt.lowercase(Locale.getDefault()).startsWith(stem)) {
                cleanPrompt = cleanPrompt.substring(stem.length)
                    .trimStart('а', 'е', 'у', 'о', 'ы', 'и', 'А', 'Е', 'У', 'О', 'Ы', 'И', ',', '.', ':', '!', '?', ' ', '-')
                    .trim()
                    .ifEmpty { "Привет!" }
                break
            }
        }

        return runDirectChatBrain(geminiProfile, cleanPrompt)
    }

    private data class InstalledTvApp(
        val label: String,
        val packageName: String
    )

    private fun getInstalledTvApps(): List<InstalledTvApp> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val leanbackIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) }

        val mainActivities = pm.queryIntentActivities(mainIntent, 0)
        val leanbackActivities = pm.queryIntentActivities(leanbackIntent, 0)
        val resolved = (mainActivities + leanbackActivities)
            .distinctBy { resolveInfo -> resolveInfo.activityInfo?.packageName }

        val map = linkedMapOf<String, InstalledTvApp>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == context.packageName) continue
            val label = try {
                info.loadLabel(pm).toString().trim()
            } catch (_: Exception) {
                ""
            }.ifBlank { pkg.substringAfterLast('.') }
            map[pkg] = InstalledTvApp(label = label, packageName = pkg)
        }

        val installedApps = pm.getInstalledApplications(0)
        for (appInfo in installedApps) {
            val pkg = appInfo.packageName ?: continue
            if (pkg == context.packageName || map.containsKey(pkg)) continue
            val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem) continue
            val label = try {
                pm.getApplicationLabel(appInfo).toString().trim()
            } catch (_: Exception) {
                ""
            }.ifBlank { pkg.substringAfterLast('.') }
            map[pkg] = InstalledTvApp(label = label, packageName = pkg)
        }

        return map.values.sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    private suspend fun launchInstalledAppByPackage(pkg: String): InstalledTvApp? {
        val apps = getInstalledTvApps()
        val appInfo = apps.firstOrNull { it.packageName == pkg }
        val label = appInfo?.label ?: pkg.substringAfterLast('.')

        val pm = context.packageManager
        val launchIntent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            return InstalledTvApp(label = label, packageName = pkg)
        }

        val anyMainIntent = Intent(Intent.ACTION_MAIN, null).apply { setPackage(pkg) }
        val mainActivities = pm.queryIntentActivities(anyMainIntent, 0)
            .filter { resolveInfo -> resolveInfo.activityInfo?.exported == true }
        val targetActivity = mainActivities.firstOrNull()?.activityInfo
        if (targetActivity != null) {
            val directIntent = Intent(Intent.ACTION_MAIN).apply {
                setClassName(pkg, targetActivity.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(directIntent)
                return InstalledTvApp(label = label, packageName = pkg)
            } catch (_: Exception) {
                // Идём в ADB-резерв
            }
        }

        val monkeyRes = withContext(Dispatchers.IO) {
            adbManager.executeShell("monkey -p $pkg -c android.intent.category.LEANBACK_LAUNCHER 1")
        }
        if (monkeyRes.isSuccess && !monkeyRes.getOrDefault("").contains("No activities found")) {
            return InstalledTvApp(label = label, packageName = pkg)
        }
        val monkeyDefault = withContext(Dispatchers.IO) {
            adbManager.executeShell("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
        }
        if (monkeyDefault.isSuccess && !monkeyDefault.getOrDefault("").contains("No activities found")) {
            return InstalledTvApp(label = label, packageName = pkg)
        }

        // Последний резерв: повторный запрос launchIntent после небольшого пауза-отклика системы
        delay(250)
        val retryIntent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (retryIntent != null) {
            retryIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(retryIntent)
            return InstalledTvApp(label = label, packageName = pkg)
        }
        return null
    }

    private fun transliterateRuToEn(input: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
            'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
            'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
            'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
            'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
            'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "",
            'э' to "e", 'ю' to "yu", 'я' to "ya"
        )
        val sb = StringBuilder()
        for (ch in input.lowercase(Locale.getDefault())) {
            sb.append(map[ch] ?: ch)
        }
        return sb.toString()
    }

    private fun normalizeSearchToken(token: String): String {
        return token.lowercase(Locale.getDefault())
            .replace(Regex("[^a-zа-я0-9]"), "")
            .replace(Regex("(а|я|у|ю|ой|ей|ом|ем|ам|ям|ы|и|е|о|ами|ями|ах|ях)$"), "")
            .let { if (it.length >= 3) it else token.lowercase(Locale.getDefault()).replace(Regex("[^a-zа-я0-9]"), "") }
    }

    private fun findLocalAppMatches(rawTarget: String, apps: List<InstalledTvApp>): List<InstalledTvApp> {
        val cleaned = rawTarget.lowercase(Locale.getDefault())
            .replace(Regex("^(приложение|программу|сервис|утилиту|тест|спидтест|плеер|видеоплеер|в|на)\\s+"), "")
            .replace(Regex("\\s+(плеер|плееер|видеоплеер|видео плеер|приложение|программа|сервис|утилита|тест)$"), "")
            .replace(Regex("[.,!?«»\"]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isBlank()) return emptyList()

        val anchorMap = mapOf(
            "лампа" to "lampa",
            "лампу" to "lampa",
            "lampa" to "lampa",
            "ютуб" to "smarttube",
            "youtube" to "smarttube",
            "смарттуб" to "smarttube",
            "smarttube" to "smarttube",
            "торсерв" to "torrserve",
            "torrserve" to "torrserve",
            "нова" to "nova",
            "нова видео" to "nova",
            "нова видео плеер" to "nova",
            "нова видеоплеер" to "nova",
            "нова плеер" to "nova",
            "нова плееер" to "nova",
            "nova" to "nova",
            "nova video player" to "nova",
            "виму" to "vimu",
            "виму плеер" to "vimu",
            "виму видео плеер" to "vimu",
            "vimu" to "vimu",
            "аналити" to "analiti",
            "аналитик" to "analiti",
            "аналитику" to "analiti",
            "аналитика" to "analiti",
            "аналитикс" to "analiti",
            "analiti" to "analiti",
            "тв квик экшн" to "tvquickactions",
            "тв квик экшен" to "tvquickactions",
            "квик экшн" to "tvquickactions",
            "квикэкшн" to "tvquickactions",
            "tvquickactions" to "tvquickactions",
            "tv quick actions" to "tvquickactions",
            "проводник" to "xplore",
            "эксплорер" to "xplore",
            "x-plore" to "xplore",
            "коди" to "kodi",
            "kodi" to "kodi",
            "спотифай" to "spotify",
            "spotify" to "spotify"
        )

        val anchor = anchorMap[cleaned]
        if (anchor != null) {
            val exactAnchorApps = apps.filter { app ->
                app.label.lowercase(Locale.getDefault()).contains(anchor) ||
                    app.packageName.lowercase(Locale.getDefault()).contains(anchor)
            }
            if (exactAnchorApps.isNotEmpty()) {
                return listOf(exactAnchorApps.first())
            }
        }

        val genericWords = setOf(
            "видео", "плеер", "плееер", "player", "video", "tv", "тв",
            "pro", "lite", "app", "android", "экшн", "экшен", "квик", "приложен", "программ"
        )
        val translit = transliterateRuToEn(cleaned)
        val compactRaw = cleaned.replace(Regex("[^a-zа-я0-9]"), "")
        val compactTranslit = translit.replace(Regex("[^a-z0-9]"), "")

        val stemTokens = (cleaned.split(" ") + translit.split(" "))
            .map { normalizeSearchToken(it) }
            .filter { it.length >= 2 }
            .distinct()

        val scored = apps.mapNotNull { app ->
            val lbl = app.label.lowercase(Locale.getDefault())
            val pkg = app.packageName.lowercase(Locale.getDefault())
            val pkgSegments = pkg.split(".")
            val compactLbl = lbl.replace(Regex("[^a-zа-я0-9]"), "")
            val compactPkg = pkg.replace(Regex("[^a-z0-9]"), "")

            var score = 0
            if (lbl == cleaned || lbl == translit) score += 130
            if (compactRaw.length >= 3 && (compactLbl.contains(compactRaw) || compactPkg.contains(compactRaw))) {
                score += 95
            }
            if (compactTranslit.length >= 4 && (compactLbl.contains(compactTranslit) || compactPkg.contains(compactTranslit))) {
                score += 90
            }
            for (token in stemTokens) {
                val isGeneric = token in genericWords
                val inLabel = if (token.length >= 3) {
                    lbl.contains(token) || compactLbl.contains(token)
                } else {
                    lbl == token || compactLbl == token
                }
                val inPkg = if (token.length >= 3) {
                    pkg.contains(token) || pkgSegments.any { seg -> seg.contains(token) }
                } else {
                    pkgSegments.any { seg -> seg == token }
                }
                if (inLabel || inPkg) {
                    score += if (isGeneric) 5 else 42
                }
            }
            if (score > 0) app to score else null
        }.sortedByDescending { it.second }

        if (scored.isEmpty()) return emptyList()

        val top = scored.first()
        val secondScore = scored.getOrNull(1)?.second ?: 0
        if (top.second >= 35 && (top.second - secondScore) >= 15) {
            return listOf(top.first)
        }
        return scored.filter { it.second >= 35 }.take(3).map { it.first }
    }

    private suspend fun resolveAppWithGeminiIfNeeded(
        rawTarget: String,
        geminiProfile: ExternalAiProfile?,
        apps: List<InstalledTvApp>
    ): String? {
        if (geminiProfile == null || geminiProfile.apiKey.isBlank() || apps.isEmpty()) return null
        val catalogText = apps.take(120).joinToString("\n") { "- ${it.label} (${it.packageName})" }
        val prompt = """
            Пользователь голосовым вводом просит открыть приложение: "$rawTarget".
            Учитывай транслитерацию, падежи и фонетику русского распознавания речи для любых приложений (в том числе недавно установленных на ТВ).
            Сопоставляй запрос как с отображаемым именем приложения, так и с packageName.
            Ниже список реально установленных на ТВ приложений:
            $catalogText

            Правила:
            1) Если очевидно подходит одно приложение из списка, ответь ТОЛЬКО его packageName (одной строкой, без пояснений, markdown и кавычек).
            2) Если не уверен или подходит несколько вариантов — ответь строго словом CLARIFY.
        """.trimIndent()

        val (_, reply, isError) = queryGeminiPlain(
            profile = geminiProfile,
            systemInstruction = "Ты сопоставляешь голосовой запрос пользователя со списком установленных приложений Android TV. Отвечай строго packageName или CLARIFY.",
            oneShotUserPrompt = prompt
        )
        if (isError) return null
        val cleanedReply = reply.trim()
            .lines()
            .firstOrNull()
            ?.trim()
            ?.removeSurrounding("`")
            ?.trim()
            .orEmpty()
        if (cleanedReply.equals("CLARIFY", ignoreCase = true) || cleanedReply.isBlank()) return null
        return apps.firstOrNull { it.packageName.equals(cleanedReply, ignoreCase = true) }?.packageName
    }

    private suspend fun tryExecuteInstantLocalCommand(
        original: String,
        lower: String,
        onSleepRequest: () -> Unit,
        onWeatherRequest: (String?) -> Unit
    ): AiActionResult? {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        if (lower == "домой" || lower == "на главный экран") {
            pendingAppCandidates.clear()
            pendingSearchQuery = null
            VoiceButtonService.performHomeAction(context)
            return AiActionResult("Система ТВ", "На главный экран.", directActionExecuted = true)
        }
        if (lower == "назад") {
            pendingAppCandidates.clear()
            pendingSearchQuery = null
            if (!VoiceButtonService.performBackAction()) {
                adbManager.executeShell("input keyevent KEYCODE_BACK")
            }
            return AiActionResult("Система ТВ", "Назад.", directActionExecuted = true)
        }
        if (lower == "пауза" || lower == "стоп" || lower == "продолжи") {
            if (audioManager != null) {
                audioManager.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                audioManager.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            } else {
                adbManager.executeShell("input keyevent KEYCODE_MEDIA_PLAY_PAUSE")
            }
            return AiActionResult("Система ТВ", "Готово.", directActionExecuted = true)
        }
        if (lower.contains("громче") || lower.contains("прибавь звук")) {
            if (audioManager != null) {
                repeat(2) {
                    audioManager.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_RAISE,
                        android.media.AudioManager.FLAG_SHOW_UI
                    )
                }
            } else {
                adbManager.executeShell("input keyevent KEYCODE_VOLUME_UP; input keyevent KEYCODE_VOLUME_UP")
            }
            return AiActionResult("Система ТВ", "Сделала погромче.", directActionExecuted = true)
        }
        if (lower.contains("тише") || lower.contains("убавь звук")) {
            if (audioManager != null) {
                repeat(2) {
                    audioManager.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_LOWER,
                        android.media.AudioManager.FLAG_SHOW_UI
                    )
                }
            } else {
                adbManager.executeShell("input keyevent KEYCODE_VOLUME_DOWN; input keyevent KEYCODE_VOLUME_DOWN")
            }
            return AiActionResult("Система ТВ", "Сделала потише.", directActionExecuted = true)
        }
        if (lower.contains("без звука") || lower.contains("выключи звук")) {
            if (audioManager != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                audioManager.adjustStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.ADJUST_TOGGLE_MUTE,
                    android.media.AudioManager.FLAG_SHOW_UI
                )
            } else {
                adbManager.executeShell("input keyevent KEYCODE_VOLUME_MUTE")
            }
            return AiActionResult("Система ТВ", "Звук выключен.", directActionExecuted = true)
        }
        if (lower.contains("спящий режим") || lower == "сон" || lower == "часы") {
            pendingAppCandidates.clear()
            pendingSearchQuery = null
            withContext(Dispatchers.Main) { onSleepRequest() }
            return AiActionResult("Система ТВ", "Включаю спящий режим.", directActionExecuted = true)
        }

        val isCitySwitchIntent = lower.contains("город") && (
            lower.contains("смен") || lower.contains("помен") || lower.contains("переключ") ||
                lower.contains("постав") || lower.contains("выбер") || lower.contains("установ") ||
                lower.startsWith("город ")
            )
        if (lower.contains("погод") || isCitySwitchIntent) {
            pendingAppCandidates.clear()
            pendingSearchQuery = null
            val extractedCity = extractCityFromWeatherPhrase(lower)
            if (extractedCity != null) {
                withContext(Dispatchers.Main) { onWeatherRequest(extractedCity) }
                return AiActionResult("Система ТВ", "Переключаю погоду на город $extractedCity.", directActionExecuted = true)
            } else {
                withContext(Dispatchers.Main) { onWeatherRequest(null) }
                return AiActionResult("Система ТВ", "Обновляю погоду на экране.", directActionExecuted = true)
            }
        }

        // Если ранее мы предлагали выбрать одно из приложений — обрабатываем ответ пользователя здесь, а не в чате про фильмы
        if (pendingAppCandidates.isNotEmpty()) {
            val chosen = findLocalAppMatches(lower, pendingAppCandidates).firstOrNull()
                ?: pendingAppCandidates.firstOrNull { app ->
                    lower.split(Regex("\\s+")).any { word ->
                        word.length >= 3 && (
                            app.label.lowercase(Locale.getDefault()).contains(word) ||
                            app.packageName.lowercase(Locale.getDefault()).contains(word)
                        )
                    }
                }
                ?: if (lower.contains("перв") || lower == "1" || lower == "один") pendingAppCandidates.firstOrNull()
                else if (lower.contains("втор") || lower == "2" || lower == "два") pendingAppCandidates.getOrNull(1)
                else if (lower.contains("трет") || lower == "3" || lower == "три") pendingAppCandidates.getOrNull(2)
                else null

            if (chosen != null) {
                pendingAppCandidates.clear()
            pendingSearchQuery = null
                val launched = withContext(Dispatchers.Main) { launchInstalledAppByPackage(chosen.packageName) }
                if (launched != null) {
                    return AiActionResult("Система ТВ", "Открываю ${launched.label}.", directActionExecuted = true)
                }
            }
            pendingAppCandidates.clear()
            pendingSearchQuery = null
        }

        val cleanedLower = lower
            .removePrefix("хорошо ")
            .removePrefix("давай ")
            .removePrefix("ну давай ")
            .removePrefix("пожалуйста ")
            .trim()
        val offset = lower.length - cleanedLower.length
        val cleanedOriginal = if (offset in 0 until original.length) original.substring(offset).trim() else original

        val contentSearchResult = tryExecuteContentSearchCommand(cleanedOriginal, cleanedLower)
        if (contentSearchResult != null) {
            return contentSearchResult
        }

        val openPrefixes = listOf("открой ", "открыть ", "запусти ", "запустить ", "включи ", "включить ")
        for (p in openPrefixes) {
            if (cleanedLower.startsWith(p) && cleanedOriginal.length > p.length) {
                val target = cleanedOriginal.substring(p.length).trim()
                val apps = getInstalledTvApps()
                val localMatches = findLocalAppMatches(target, apps)

                if (localMatches.size == 1) {
                    pendingAppCandidates.clear()
                    pendingSearchQuery = null
                    val launched = withContext(Dispatchers.Main) { launchInstalledAppByPackage(localMatches.first().packageName) }
                    if (launched != null) {
                        return AiActionResult("Система ТВ", "Открываю ${launched.label}.", directActionExecuted = true)
                    }
                } else if (localMatches.size > 1) {
                    pendingAppCandidates.clear()
                    pendingSearchQuery = null
                    pendingAppCandidates.addAll(localMatches.take(3))
                    val variants = pendingAppCandidates.joinToString(", ") { it.label }
                    return AiActionResult(
                        "Система ТВ",
                        "Найдено несколько приложений: $variants. Какое открыть?",
                        directActionExecuted = false,
                        expectFollowUpVoice = true
                    )
                }

                // Если это не приложение и не общий вопрос — ищем постеры фильма/сериала по всем установленным агрегаторам
                if (target.length >= 2 && !isGeneralKnowledgeQuery(target.lowercase(Locale.getDefault()))) {
                    val movies = searchTmdbMovies(target, maxResults = 8)
                    if (movies.isNotEmpty()) {
                        pendingAppCandidates.clear()
                        pendingSearchQuery = null
                        val sourcesSummary = movies.first().sources.joinToString(", ") { it.label }
                        val reply = if (sourcesSummary.isNotBlank()) {
                            "Нашлось по запросу «$target» (${movies.size} вариантов). Выберите постер и кинотеатр ниже: $sourcesSummary."
                        } else {
                            "Нашлось по запросу «$target» (${movies.size} вариантов). Установите кино-агрегатор в настройках."
                        }
                        return AiActionResult(
                            sourceLabel = "Поиск кино",
                            replyText = reply,
                            suggestedTitles = movies.map { it.title },
                            movieResults = movies,
                            directActionExecuted = false,
                            expectFollowUpVoice = false
                        )
                    }
                }

                val geminiProfile = getProfiles().firstOrNull { it.id == "gemini" }
                val aiPkg = resolveAppWithGeminiIfNeeded(target, geminiProfile, apps)
                if (aiPkg != null) {
                    pendingAppCandidates.clear()
                    pendingSearchQuery = null
                    val launched = withContext(Dispatchers.Main) { launchInstalledAppByPackage(aiPkg) }
                    if (launched != null) {
                        return AiActionResult("Система ТВ", "Открываю ${launched.label}.", directActionExecuted = true)
                    }
                }

                pendingAppCandidates.clear()
                pendingSearchQuery = null
                return AiActionResult(
                    "Система ТВ",
                    "Не нашла приложение или фильм «$target».",
                    directActionExecuted = false,
                    expectFollowUpVoice = false
                )
            }
        }

        return null
    }

    private suspend fun tryExecuteContentSearchCommand(
        cleanedOriginal: String,
        cleanedLower: String
    ): AiActionResult? {
        val apps = getInstalledTvApps()
        if (apps.isEmpty()) return null

        data class AppTargetRule(
            val keywords: List<String>,
            val packageHints: List<String>,
            val displayName: String,
            val preferPlayAction: Boolean = false
        )

        val appRules = listOf(
            AppTargetRule(
                keywords = listOf(
                    "в лампе", "на лампе", "в лампу", "в лампа", "через лампу",
                    "в lampa", "на lampa", "через lampa", "лампе", "лампу", "лампа", "lampa"
                ),
                packageHints = listOf("top.rootu.lampa", "ru.twicker.lampa", "lampa"),
                displayName = "LAMPA"
            ),
            AppTargetRule(
                keywords = listOf(
                    "в вьюбокс", "во вьюбокс", "в вьюбоксе", "во вьюбоксе", "вьюбокс",
                    "в viewbox", "на viewbox", "через viewbox", "viewbox"
                ),
                packageHints = listOf("com.swiftsoft.viewbox", "viewbox"),
                displayName = "ViewBox"
            ),
            AppTargetRule(
                keywords = listOf(
                    "в видеобокс", "в видеобоксе", "в hdbox", "в хдбокс", "в hd videobox",
                    "видеобокс", "hdbox", "hd videobox", "видео бокс"
                ),
                packageHints = listOf("dkc.video.hdbox", "hdvideobox", "hdbox"),
                displayName = "HD VideoBox"
            ),
            AppTargetRule(
                keywords = listOf(
                    "в лейзимедиа", "в лейзи медиа", "в lazymedia", "в лмд", "в lmd",
                    "лейзимедиа", "лейзи медиа", "lazymedia"
                ),
                packageHints = listOf("com.lazycatsoftware.lmd", "lazymedia"),
                displayName = "LazyMedia Deluxe"
            ),
            AppTargetRule(
                keywords = listOf(
                    "в мегого", "на мегого", "через мегого", "в megogo", "на megogo", "мегого", "megogo"
                ),
                packageHints = listOf("com.megogo.application", "megogo"),
                displayName = "MEGOGO"
            ),
            AppTargetRule(
                keywords = listOf("в туби", "на туби", "в tubi", "на tubi", "tubi"),
                packageHints = listOf("com.tubitv", "tubi"),
                displayName = "Tubi"
            ),
            AppTargetRule(
                keywords = listOf(
                    "на ютубе", "на фтубе", "в фтубе", "в ютубе", "на ютьюбе", "в ютьюбе",
                    "на youtube", "в youtube", "в смарттубе", "на смарттубе", "в smarttube", "через ютуб"
                ),
                packageHints = listOf("org.smarttube.stable", "smarttube", "com.videotube.vanced.tuber", "youtube"),
                displayName = "YouTube",
                preferPlayAction = true
            ),
            AppTargetRule(
                keywords = listOf("в спотифай", "в спотифае", "на спотифай", "в spotify", "на spotify"),
                packageHints = listOf("com.spotify.tv.android", "spotify"),
                displayName = "Spotify",
                preferPlayAction = true
            ),
            AppTargetRule(
                keywords = listOf("в нум", "в нуме", "в num", "на num", "через нум", "нум", "num"),
                packageHints = listOf("ru.yourok.num", "num"),
                displayName = "NUM"
            ),
            AppTargetRule(
                keywords = listOf("в нетфликс", "на нетфликс", "в netflix", "на netflix", "нетфликс", "netflix"),
                packageHints = listOf("com.netflix.ninja", "netflix"),
                displayName = "Netflix"
            ),
            AppTargetRule(
                keywords = listOf("в прайм", "на прайм", "в prime", "в prime video", "прайм видео"),
                packageHints = listOf("com.amazon.amazonvideo.livingroom", "primevideo", "amazonvideo"),
                displayName = "Prime Video"
            ),
            AppTargetRule(
                keywords = listOf("в клаудстрим", "в cloudstream", "клаудстрим"),
                packageHints = listOf("com.lagradost.cloudstream3", "cloudstream"),
                displayName = "CloudStream"
            ),
            AppTargetRule(
                keywords = listOf("в стремео", "в стремио", "в stremio", "стремио"),
                packageHints = listOf("com.stremio.one", "stremio"),
                displayName = "Stremio"
            ),
            AppTargetRule(
                keywords = listOf("в коди", "в kodi", "коди"),
                packageHints = listOf("org.xbmc.kodi", "kodi"),
                displayName = "Kodi"
            ),
            AppTargetRule(
                keywords = listOf("в олл", "в oll", "олл тв", "oll tv"),
                packageHints = listOf("tv.oll.androidtv.box"),
                displayName = "OLL.TV"
            ),
            AppTargetRule(
                keywords = listOf("в воля", "в воле", "воля тв", "volia"),
                packageHints = listOf("com.volia.tv"),
                displayName = "Volia TV"
            )
        )

        val normalizedOriginal = cleanedOriginal.replace(Regex("[,.;:!?«»\"\\-]"), " ").replace(Regex("\\s+"), " ").trim()
        val normalizedLower = cleanedLower.replace(Regex("[,.;:!?«»\"\\-]"), " ").replace(Regex("\\s+"), " ").trim()

        val searchPrefixes = listOf(
            "найди ", "найти ", "поищи ", "искать ", "поиск ",
            "включи ", "включить ", "поставь ", "поставить ",
            "запусти ", "запустить ", "открой ", "открыть ",
            "покажи ", "показать ", "хочу посмотреть ", "посмотреть ", "смотреть "
        )
        val cleanedOriginal = normalizedOriginal
        val cleanedLower = normalizedLower

        // Если фраза начинается с площадки ("в лампе найди ...", "ютубе сталика ханкишиева"), нормализуем к "<запрос> <площадка>"
        val siteFirstRules = listOf(
            Regex("^(?:(?:в|на|через)\\s+)?(лампе|лампу|лампа|lampa)\\s+(?:(?:найди|найти|поищи|включи|поставь|запусти|открой|покажи)\\s+)?(.+)$", RegexOption.IGNORE_CASE) to "в лампе",
            Regex("^(?:(?:на|в|через)\\s+)?(ютубе|ютьюбе|фтубе|youtube|смарттубе|smarttube)\\s+(?:(?:найди|найти|поищи|включи|поставь|запусти|открой|покажи)\\s+)?(.+)$", RegexOption.IGNORE_CASE) to "на ютубе",
            Regex("^(?:(?:в|на|через)\\s+)?(спотифай|спотифае|spotify)\\s+(?:(?:найди|найти|поищи|включи|поставь|запусти|открой|покажи)\\s+)?(.+)$", RegexOption.IGNORE_CASE) to "в спотифай",
            Regex("^(?:(?:в|на|через)\\s+)?(нум|нуме|num)\\s+(?:(?:найди|найти|поищи|включи|поставь|запусти|открой|покажи)\\s+)?(.+)$", RegexOption.IGNORE_CASE) to "в нум"
        )
        var siteFirstNormalized: String? = null
        for ((regex, siteTag) in siteFirstRules) {
            val m = regex.find(cleanedOriginal)
            if (m != null) {
                val queryPart = m.groupValues[2].trim()
                if (queryPart.length >= 2) {
                    siteFirstNormalized = "$queryPart $siteTag"
                    break
                }
            }
        }

        val matchedPrefix = searchPrefixes.firstOrNull { cleanedLower.startsWith(it) }
        if (matchedPrefix == null && siteFirstNormalized == null) return null

        val isPlayIntent = matchedPrefix?.trim() in setOf("включи", "включить", "поставь", "поставить", "запусти", "запустить")
        val remainderOriginal = siteFirstNormalized ?: cleanedOriginal.substring(matchedPrefix!!.length).trim()
        val remainderLower = remainderOriginal.lowercase(Locale.getDefault())
        if (remainderLower.length < 2) return null

        // Вариант А: пользователь явно назвал площадку ("открой/найди/включи ... в лампе / на ютубе")
        for (rule in appRules) {
            val foundKw = rule.keywords.firstOrNull { kw ->
                remainderLower.startsWith("$kw ") || remainderLower.endsWith(" $kw") || remainderLower.contains(" $kw ")
            }
            if (foundKw != null) {
                val targetApp = apps.firstOrNull { app ->
                    rule.packageHints.any { hint ->
                        app.packageName.equals(hint, ignoreCase = true) ||
                            app.packageName.contains(hint, ignoreCase = true) ||
                            app.label.contains(hint, ignoreCase = true)
                    }
                } ?: continue

                val queryRaw = removeKeywordPhrase(remainderOriginal, remainderLower, foundKw)
                    .replace(Regex("^(найди|найти|поищи|включи|поставь|запусти|открой|покажи|посмотреть|смотреть)\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("^(фильм|фильмы|сериал|сериалы|мультик|мультики|мультфильм|кино|видео|ролик|ролики|клип|обзор|стрим|канал|каналы)\\s+", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (queryRaw.isBlank()) return null

                val ok = searchInAppPackage(
                    pkg = targetApp.packageName,
                    query = queryRaw,
                    preferPlayFromSearch = isPlayIntent && rule.preferPlayAction
                )
                if (ok) {
                    pendingAppCandidates.clear()
                    pendingSearchQuery = null
                    return AiActionResult(
                        "Поиск контента",
                        "Ищу «$queryRaw» в ${targetApp.label}.",
                        directActionExecuted = true
                    )
                }
            }
        }

        // Вариант Б: пользователь указал тип контента ("найди фильм дюна", "включи музыку джаз", "найди видео ...")
        val moviePrefixes = listOf("фильм ", "фильмы ", "сериал ", "сериалы ", "мультик ", "мультики ", "мультфильм ", "кино ")
        val musicPrefixes = listOf("музыку ", "музыка ", "песню ", "песни ", "трек ", "треки ", "альбом ", "исполнителя ")
        val videoPrefixes = listOf("видео ", "ролик ", "ролики ", "видеоролик ", "видеоролики ", "клип ", "клипы ", "обзор ", "стрим ", "канал ", "каналы ")

        val mediaCategoryAndQuery: Pair<String, String>? = when {
            moviePrefixes.any { remainderLower.startsWith(it) } -> {
                val p = moviePrefixes.first { remainderLower.startsWith(it) }
                "movie" to remainderOriginal.substring(p.length).trim()
            }
            musicPrefixes.any { remainderLower.startsWith(it) } -> {
                val p = musicPrefixes.first { remainderLower.startsWith(it) }
                "music" to remainderOriginal.substring(p.length).trim()
            }
            videoPrefixes.any { remainderLower.startsWith(it) } -> {
                val p = videoPrefixes.first { remainderLower.startsWith(it) }
                "video" to remainderOriginal.substring(p.length).trim()
            }
            else -> null
        }

        if (mediaCategoryAndQuery != null) {
            val (category, queryRaw) = mediaCategoryAndQuery
            if (queryRaw.length >= 2) {
                // Для фильмов/сериалов показываем витрину постеров с карточками ВСЕХ установленных кинотеатров
                if (category == "movie") {
                    val movies = searchTmdbMovies(queryRaw, maxResults = 8)
                    if (movies.isNotEmpty()) {
                        pendingAppCandidates.clear()
                        pendingSearchQuery = null
                        val sourcesSummary = movies.first().sources.joinToString(", ") { it.label }
                        val reply = if (sourcesSummary.isNotBlank()) {
                            "Нашлись фильмы по запросу «$queryRaw». Доступные кинотеатры: $sourcesSummary. Выберите постер и карточку кинотеатра ниже."
                        } else {
                            "Нашлись фильмы по запросу «$queryRaw». Установите кинотеатр в настройках."
                        }
                        return AiActionResult(
                            sourceLabel = "Поиск кино",
                            replyText = reply,
                            suggestedTitles = movies.map { it.title },
                            movieResults = movies,
                            directActionExecuted = false,
                            expectFollowUpVoice = false
                        )
                    }
                }

                val preferredHints = when (category) {
                    "movie" -> listOf("top.rootu.lampa", "ru.twicker.lampa", "ru.yourok.num", "org.smarttube.stable")
                    "music" -> listOf("com.spotify.tv.android", "org.smarttube.stable")
                    "video" -> listOf(
                        "org.smarttube.stable",
                        "com.teamsmart.videomanager.tv",
                        "com.liskovsoft.smarttubetv.beta",
                        "com.google.android.youtube.tv",
                        "com.google.android.youtube"
                    )
                    else -> listOf(
                        "org.smarttube.stable",
                        "com.teamsmart.videomanager.tv",
                        "com.liskovsoft.smarttubetv.beta",
                        "com.google.android.youtube.tv",
                        "com.google.android.youtube"
                    )
                }
                val targetApp = preferredHints.firstNotNullOfOrNull { hint ->
                    apps.firstOrNull { it.packageName.equals(hint, ignoreCase = true) || it.packageName.contains(hint, ignoreCase = true) }
                }
                if (targetApp != null) {
                    val ok = searchInAppPackage(
                        pkg = targetApp.packageName,
                        query = queryRaw,
                        preferPlayFromSearch = isPlayIntent && (category == "music" || category == "video")
                    )
                    if (ok) {
                        pendingAppCandidates.clear()
                        pendingSearchQuery = null
                        return AiActionResult(
                            "Поиск контента",
                            "Ищу «$queryRaw» в ${targetApp.label}.",
                            directActionExecuted = true
                        )
                    }
                }
            }
        }

        // Вариант В: для поисковых глаголов ("найди / поищи / поиск / покажи <название>")
        // а также "включи / поставь <название фильма>", если это не название установленного приложения.
        // Информационные вопросы ("найди рецепт...", "найди сколько...", "покажи как...") НЕ перехватываем — отдаём в ИИ!
        val explicitSearchOnly = listOf("найди ", "найти ", "поищи ", "искать ", "поиск ", "покажи ", "показать ")
        val playMoviePrefixes = listOf("включи ", "включить ", "поставь ", "поставить ")
        val isPlayMovieCandidate = playMoviePrefixes.any { cleanedLower.startsWith(it) } &&
            findLocalAppMatches(remainderOriginal, apps).isEmpty()
        if (
            (explicitSearchOnly.any { cleanedLower.startsWith(it) } || isPlayMovieCandidate) &&
            remainderOriginal.length >= 2 &&
            !isGeneralKnowledgeQuery(remainderLower) &&
            remainderOriginal.split(Regex("\\s+")).size <= 5
        ) {
            val movies = searchTmdbMovies(remainderOriginal, maxResults = 8)
            if (movies.isNotEmpty()) {
                pendingAppCandidates.clear()
                pendingSearchQuery = null
                val sourcesSummary = movies.first().sources.joinToString(", ") { it.label }
                val reply = if (sourcesSummary.isNotBlank()) {
                    "Вот что нашлось по запросу «$remainderOriginal». Кинотеатры: $sourcesSummary. Выберите постер и карточку кинотеатра."
                } else {
                    "Вот что нашлось по запросу «$remainderOriginal»."
                }
                return AiActionResult(
                    sourceLabel = "Поиск кино",
                    replyText = reply,
                    suggestedTitles = movies.map { it.title },
                    movieResults = movies,
                    directActionExecuted = false,
                    expectFollowUpVoice = false
                )
            }

            // В агрегатор перенаправляем только если это явно медиа-запрос, иначе даём ответить ИИ
            if (isMovieOrSeriesIntent(cleanedLower)) {
                val defaultApp = apps.firstOrNull { it.packageName == "top.rootu.lampa" } ?: apps.firstOrNull { it.packageName == "ru.twicker.lampa" }
                    ?: apps.firstOrNull { it.packageName == "ru.yourok.num" }
                    ?: apps.firstOrNull { it.packageName == "org.smarttube.stable" }
                if (defaultApp != null) {
                    val ok = searchInAppPackage(
                        pkg = defaultApp.packageName,
                        query = remainderOriginal,
                        preferPlayFromSearch = false
                    )
                    if (ok) {
                        pendingAppCandidates.clear()
                        pendingSearchQuery = null
                        return AiActionResult(
                            "Поиск контента",
                            "Ищу «$remainderOriginal» в ${defaultApp.label}.",
                            directActionExecuted = true
                        )
                    }
                }
            }
        }

        return null
    }

    private fun removeKeywordPhrase(original: String, lower: String, kw: String): String {
        val idx = lower.indexOf(kw)
        if (idx < 0) return original
        val before = original.substring(0, idx).trim()
        val after = original.substring((idx + kw.length).coerceAtMost(original.length)).trim()
        return listOf(before, after).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private suspend fun searchInAppPackage(
        pkg: String,
        query: String,
        preferPlayFromSearch: Boolean
    ): Boolean {
        val encodedQuery = android.net.Uri.encode(query)

        // 1. SmartTube / YouTube: прямой запуск поиска по URL без проверки queryIntentActivities
        if (pkg.contains("smarttube", ignoreCase = true) || pkg.contains("youtube", ignoreCase = true)) {
            val viewIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/results?search_query=$encodedQuery")).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                try {
                    context.startActivity(viewIntent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
            if (started) return true

            val adbRes = withContext(Dispatchers.IO) {
                adbManager.executeShell("am start -a android.intent.action.VIEW -d \"https://www.youtube.com/results?search_query=$encodedQuery\" $pkg")
            }
            if (adbRes.isSuccess && !adbRes.getOrDefault("").contains("Error:")) {
                return true
            }
        }

        // 2. Spotify TV: прямой запуск по URI без queryIntentActivities
        if (pkg.contains("spotify", ignoreCase = true)) {
            val uriCandidates = listOf(
                "spotify:search:$encodedQuery",
                "https://open.spotify.com/search/$encodedQuery"
            )
            for (rawUri in uriCandidates) {
                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(rawUri)).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val started = withContext(Dispatchers.Main) {
                    try {
                        context.startActivity(intent)
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
                if (started) return true
            }
        }

        // 3. Lampa и NUM: оба нативно открывают прямую карточку https://www.themoviedb.org/movie|tv/<id>
        if (pkg.contains("lampa", ignoreCase = true) || pkg.contains("yourok.num", ignoreCase = true)) {
            val tmdbUrl = resolveLampaTmdbUrl(query)
            val ok = openLampaWithTmdbOrSearch(pkg, query, tmdbUrl)
            if (ok) {
                onMediaLaunched?.invoke(pkg, query, tmdbUrl)
            }
            return ok
        }

        // 3.1. ViewBox (com.swiftsoft.viewbox): на холодном старте ACTION_VIEW TMDB может падать в SplashActivity,
        // поэтому открываем через ACTION_SEARCH с запасным обычным запуском + буфер обмена
        if (pkg.contains("viewbox", ignoreCase = true)) {
            val vbSearch = Intent(Intent.ACTION_SEARCH).apply {
                setClassName(pkg, "$pkg.main.SplashActivity")
                putExtra(android.app.SearchManager.QUERY, query)
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("movie_title", query))
                    context.startActivity(vbSearch)
                    true
                }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 3.1b. LazyMedia Deluxe (com.lazycatsoftware.lmd):
        // 1) Прямой запуск ActivityTvSearch с чистым названием фильма (нативно или через локальный ADB),
        // 2) Фоллбэк через SearchProvider -> ActivityTvArticle,
        // 3) Гарантированный фоллбэк: главная LMD + буфер обмена + подсказка.
        if (pkg.equals("com.lazycatsoftware.lmd", ignoreCase = true)) {
            withContext(Dispatchers.Main) {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("movie_title", query))
                }
            }

            val lmdSearchIntent = Intent().apply {
                component = android.content.ComponentName(
                    "com.lazycatsoftware.lmd",
                    "com.lazycatsoftware.lazymediadeluxe.ui.tv.activities.ActivityTvSearch"
                )
                putExtra(android.app.SearchManager.QUERY, query)
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val startedActivitySearch = withContext(Dispatchers.Main) {
                runCatching { context.startActivity(lmdSearchIntent); true }.getOrDefault(false)
            }
            if (startedActivitySearch) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }

            // Если ActivityTvSearch не exported — запускаем её через локальный ADB
            val safeQuery = query.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
            val adbStarted = withContext(Dispatchers.IO) {
                val res = adbManager.executeShell(
                    "am start -n com.lazycatsoftware.lmd/com.lazycatsoftware.lazymediadeluxe.ui.tv.activities.ActivityTvSearch --es query \"$safeQuery\""
                )
                res.isSuccess && !res.getOrDefault("").contains("Error:", ignoreCase = true)
            }
            if (adbStarted) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }

            val directIntent = resolveLazyMediaSuggestIntent(query)
            if (directIntent != null) {
                val startedDirect = withContext(Dispatchers.Main) {
                    runCatching { context.startActivity(directIntent); true }.getOrDefault(false)
                }
                if (startedDirect) {
                    onMediaLaunched?.invoke(pkg, query, null)
                    return true
                }
            }

            return withContext(Dispatchers.Main) {
                val launched = launchInstalledAppByPackage(pkg) != null
                if (launched) {
                    android.widget.Toast.makeText(
                        context,
                        "«$query» скопировано — откройте поиск (🔍) и вставьте",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    onMediaLaunched?.invoke(pkg, query, null)
                }
                launched
            }
        }

        // 3.2. HD VideoBox / HDBox (dkc.video.hdbox): нативный поиск hdvb://hd.vb/search?q=<query>
        if (pkg.contains("hdbox", ignoreCase = true) || pkg.contains("hdvideobox", ignoreCase = true)) {
            val hdvbIntent = Intent(Intent.ACTION_VIEW, Uri.parse("hdvb://hd.vb/search?q=$encodedQuery")).apply {
                setPackage(pkg)
                putExtra(android.app.SearchManager.QUERY, query)
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching { context.startActivity(hdvbIntent); true }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 3.2b. CloudStream (com.lagradost.cloudstream3): нативный поиск cloudstreamsearch://<query>
        if (pkg.contains("cloudstream", ignoreCase = true)) {
            val csIntent = Intent(Intent.ACTION_VIEW, Uri.parse("cloudstreamsearch://$encodedQuery")).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("movie_title", query))
                    context.startActivity(csIntent)
                    true
                }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 3.3. Tubi TV (com.tubitv): нативный поиск tubitv://search?q=<query>
        if (pkg.contains("tubitv", ignoreCase = true)) {
            val tubiIntent = Intent(Intent.ACTION_VIEW, Uri.parse("tubitv://search?q=$encodedQuery")).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching { context.startActivity(tubiIntent); true }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 3.4. VideoTube / Vanced (MEDIA_PLAY_FROM_SEARCH)
        if (pkg.contains("videotube", ignoreCase = true) || pkg.contains("vanced.tuber", ignoreCase = true)) {
            val playSearchIntent = Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").apply {
                setPackage(pkg)
                putExtra(android.app.SearchManager.QUERY, query)
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching { context.startActivity(playSearchIntent); true }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 4. Netflix: прямой поиск по URL
        if (pkg.contains("netflix", ignoreCase = true)) {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.netflix.com/search?q=$encodedQuery")).apply {
                setPackage(pkg)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching { context.startActivity(intent); true }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 5. Prime Video: прямой поиск по URL
        if (pkg.contains("amazonvideo", ignoreCase = true) || pkg.contains("primevideo", ignoreCase = true)) {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://app.primevideo.com/search?phrase=$encodedQuery")).apply {
                setPackage(pkg)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching { context.startActivity(intent); true }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 5.1. Max (com.wbd.stream): поиск через play.max.com/search или запуск с буфером обмена
        if (pkg.equals("com.wbd.stream", ignoreCase = true) || pkg.contains("hbo", ignoreCase = true)) {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.max.com/search?q=$encodedQuery")).apply {
                setPackage(pkg)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("movie_title", query))
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 5.2. iQIYI (com.iqiyi.i18n.tv): поиск через ACTION_VIEW/ACTION_SEARCH с буфером обмена
        if (pkg.contains("iqiyi", ignoreCase = true)) {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.iq.com/search?query=$encodedQuery")).apply {
                setPackage(pkg)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = withContext(Dispatchers.Main) {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("movie_title", query))
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
            }
            if (started) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        // 6. Универсальный ACTION_SEARCH с явным разрешением ComponentName
        // (критично для LazyMedia Deluxe, MEGOGO, ViewBox и др., где у ACTION_SEARCH нет CATEGORY_DEFAULT!)
        val resolvedSearchActivity = runCatching {
            context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_SEARCH).setPackage(pkg),
                0
            ).firstOrNull()?.activityInfo
        }.getOrNull()

        if (resolvedSearchActivity != null) {
            val directSearchIntent = Intent(Intent.ACTION_SEARCH).apply {
                component = android.content.ComponentName(resolvedSearchActivity.packageName, resolvedSearchActivity.name)
                putExtra(android.app.SearchManager.QUERY, query)
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val startedDirect = withContext(Dispatchers.Main) {
                runCatching { context.startActivity(directSearchIntent); true }.getOrDefault(false)
            }
            if (startedDirect) {
                onMediaLaunched?.invoke(pkg, query, null)
                return true
            }
        }

        val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage(pkg)
            putExtra(android.app.SearchManager.QUERY, query)
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val startedSearch = withContext(Dispatchers.Main) {
            try {
                context.startActivity(searchIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
        if (startedSearch) {
            onMediaLaunched?.invoke(pkg, query, null)
            return true
        }

        // 7. Гарантированный переход в приложение на Main-потоке (+ копирование названия в буфер обмена)
        return withContext(Dispatchers.Main) {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("movie_title", query))
            }
            launchInstalledAppByPackage(pkg) != null
        }
    }

    /**
     * Запрашивает встроенный Android TV SearchProvider у LazyMedia Deluxe (`com.lazycatsoftware.lmd.tvsearch`)
     * строго по контракту `SearchManager.getSearchableInfo()`, чтобы открыть карточку фильма
     * сразу в `ActivityTvArticle`, а не на главном экране.
     */
    private suspend fun resolveLazyMediaSuggestIntent(query: String): Intent? = withContext(Dispatchers.IO) {
        kotlinx.coroutines.withTimeoutOrNull(5_000L) {
            runCatching {
                val component = android.content.ComponentName(
                    "com.lazycatsoftware.lmd",
                    "com.lazycatsoftware.lazymediadeluxe.ui.tv.activities.ActivityTvArticle"
                )
                val searchManager = context.getSystemService(Context.SEARCH_SERVICE) as? android.app.SearchManager
                val info = runCatching { searchManager?.getSearchableInfo(component) }.getOrNull()

                val authority = info?.suggestAuthority?.takeIf { it.isNotBlank() } ?: "com.lazycatsoftware.lmd.tvsearch"
                val uriBuilder = Uri.Builder()
                    .scheme(android.content.ContentResolver.SCHEME_CONTENT)
                    .authority(authority)
                    .query("")
                    .fragment("")
                val contentPath = info?.suggestPath
                if (!contentPath.isNullOrBlank()) {
                    uriBuilder.appendEncodedPath(contentPath)
                }
                uriBuilder.appendPath(android.app.SearchManager.SUGGEST_URI_PATH_QUERY)

                val selection = info?.suggestSelection
                val selArgs: Array<String>? = if (selection != null) {
                    arrayOf(query)
                } else {
                    uriBuilder.appendPath(query)
                    null
                }
                uriBuilder.appendQueryParameter("limit", "10")
                val primaryUri = uriBuilder.build()

                android.util.Log.d(
                    "SmartTvLmd",
                    "Querying LMD SearchProvider: uri=$primaryUri selection=$selection info=${info != null} " +
                        "defaultAction=${info?.suggestIntentAction} defaultData=${info?.suggestIntentData}"
                )

                var cursor = runCatching {
                    context.contentResolver.query(primaryUri, null, selection, selArgs, null)
                }.getOrNull()

                if (cursor == null) {
                    val fallbackUri = Uri.parse("content://com.lazycatsoftware.lmd.tvsearch/search_suggest_query?limit=10")
                    cursor = runCatching {
                        context.contentResolver.query(fallbackUri, null, "?", arrayOf(query), null)
                    }.getOrNull()
                }

                cursor?.use { c ->
                    android.util.Log.d("SmartTvLmd", "LMD cursor count=${c.count} cols=${c.columnNames.joinToString(",")}")
                    if (!c.moveToFirst()) return@runCatching null

                    val idxAction = c.getColumnIndex(android.app.SearchManager.SUGGEST_COLUMN_INTENT_ACTION)
                    val idxData = c.getColumnIndex(android.app.SearchManager.SUGGEST_COLUMN_INTENT_DATA)
                    val idxDataId = c.getColumnIndex(android.app.SearchManager.SUGGEST_COLUMN_INTENT_DATA_ID)
                    val idxExtra = c.getColumnIndex(android.app.SearchManager.SUGGEST_COLUMN_INTENT_EXTRA_DATA)
                    val idxText1 = c.getColumnIndex(android.app.SearchManager.SUGGEST_COLUMN_TEXT_1)

                    // Выбираем наиболее релевантную строку (точное/частичное совпадение с query), иначе первую
                    val normalizedQuery = query.lowercase(Locale.getDefault()).trim()
                    var bestPos = 0
                    var bestMatchScore = -1
                    do {
                        val title = if (idxText1 >= 0) c.getString(idxText1).orEmpty().lowercase(Locale.getDefault()).trim() else ""
                        val score = when {
                            title == normalizedQuery -> 3
                            title.startsWith(normalizedQuery) -> 2
                            title.contains(normalizedQuery) -> 1
                            else -> 0
                        }
                        if (score > bestMatchScore) {
                            bestMatchScore = score
                            bestPos = c.position
                        }
                    } while (c.moveToNext())
                    c.moveToPosition(bestPos)

                    val rowAction = if (idxAction >= 0) c.getString(idxAction).orEmpty() else ""
                    val rowData = if (idxData >= 0) c.getString(idxData).orEmpty() else ""
                    val rowDataId = if (idxDataId >= 0) c.getString(idxDataId).orEmpty() else ""
                    val rowExtra = if (idxExtra >= 0) c.getString(idxExtra).orEmpty() else ""
                    val rowText1 = if (idxText1 >= 0) c.getString(idxText1).orEmpty() else ""

                    val action = rowAction
                        .ifBlank { info?.suggestIntentAction.orEmpty() }
                        .ifBlank { Intent.ACTION_SEARCH }
                    val dataBase = rowData.ifBlank { info?.suggestIntentData.orEmpty() }

                    val fullData = when {
                        dataBase.isNotBlank() && rowDataId.isNotBlank() ->
                            "${dataBase.trimEnd('/')}/${if (rowDataId.contains("/")) rowDataId.trimStart('/') else Uri.encode(rowDataId)}"
                        dataBase.isNotBlank() -> dataBase
                        rowDataId.isNotBlank() -> rowDataId
                        else -> null
                    }

                    android.util.Log.d(
                        "SmartTvLmd",
                        "LMD resolved row: title=$rowText1 action=$action fullData=$fullData extra=$rowExtra"
                    )

                    if (fullData.isNullOrBlank() && rowExtra.isBlank()) {
                        return@runCatching null
                    }

                    Intent(action).apply {
                        this.component = component
                        if (!fullData.isNullOrBlank()) {
                            data = Uri.parse(fullData)
                        }
                        if (rowExtra.isNotBlank()) {
                            putExtra(android.app.SearchManager.EXTRA_DATA_KEY, rowExtra)
                        }
                        putExtra(android.app.SearchManager.QUERY, rowText1.ifBlank { query })
                        putExtra(android.app.SearchManager.USER_QUERY, query)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                }
            }.onFailure { e ->
                android.util.Log.w("SmartTvLmd", "LMD SearchProvider failed: ${e.message}")
            }.getOrNull()
        }
    }


    private suspend fun openLampaWithTmdbOrSearch(
        pkg: String,
        query: String,
        tmdbUrl: String?
    ): Boolean {
        val isLampa = pkg.contains("lampa", ignoreCase = true)

        // NUM (ru.yourok.num) нативно обрабатывает холодный ACTION_VIEW и корректно закрывается по BACK
        if (!isLampa) {
            if (!tmdbUrl.isNullOrBlank()) {
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(tmdbUrl)).apply {
                    setPackage(pkg)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                val startedView = withContext(Dispatchers.Main) {
                    runCatching { context.startActivity(viewIntent); true }.getOrDefault(false)
                }
                if (startedView) return true
            }
            return withContext(Dispatchers.Main) { launchInstalledAppByPackage(pkg) } != null
        }

        // Lampa (top.rootu.lampa):
        // 1) При холодном запуске напрямую через ACTION_VIEW Lampa открывает карточку с пустым стеком
        //    (без «Главной - TMDB»), из-за чего кнопка BACK не выходит из карточки.
        // 2) WebView свежего процесса Lampa игнорирует KEYCODE_BACK до первого события клавиатуры
        //    (Chromium user activation).
        // Поэтому при холодном старте сначала загружаем Главную (MAIN), активируем WebView на Главной
        // нейтральным DPAD_RIGHT и затем доставляем карточку через ACTION_VIEW + SINGLE_TOP поверх Главной.
        val pidCheck = withContext(Dispatchers.IO) {
            adbManager.executeShell("pidof $pkg")
        }
        val adbAvailable = pidCheck.isSuccess
        val runningPid = if (adbAvailable) {
            pidCheck.getOrDefault("").trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val isColdLampa = if (adbAvailable) {
            runningPid == null
        } else {
            lastLampaWarmedAtMs == 0L
        }

        if (isColdLampa) {
            val launchedMain = withContext(Dispatchers.Main) {
                launchInstalledAppByPackage(pkg) != null
            }
            if (launchedMain) {
                // Даём Lampa загрузить домашний экран «Главная - TMDB» в Lampa.Activity
                delay(6500)
                if (adbAvailable) {
                    // Активируем WebView user-activation на главном экране (без открытия бокового меню),
                    // чтобы самое первое нажатие BACK на карточке сразу вызывало window.history.back()
                    withContext(Dispatchers.IO) {
                        adbManager.executeShell("input keyevent 22")
                    }
                    delay(250)
                }
            }
        }

        val deliveredTarget = if (!tmdbUrl.isNullOrBlank()) {
            deliverLampaViewIntent(pkg, tmdbUrl, isColdDelivery = isColdLampa, adbAvailable = adbAvailable)
        } else {
            deliverLampaSearchIntent(pkg, query, isColdDelivery = isColdLampa, adbAvailable = adbAvailable)
        }

        if (deliveredTarget) {
            lastLampaWarmedAtMs = System.currentTimeMillis()
            if (adbAvailable) {
                val activePid = withContext(Dispatchers.IO) {
                    adbManager.executeShell("pidof $pkg").getOrDefault("")
                        .trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotBlank() }
                }
                if (isColdLampa) {
                    if (activePid != null) primedLampaPid = activePid
                } else if (activePid != null && activePid != primedLampaPid) {
                    // Процесс Lampa был запущен ранее вручную — активируем WebView и возвращаем фокус на «Смотреть»
                    delay(900)
                    withContext(Dispatchers.IO) {
                        adbManager.executeShell("input keyevent 22 && sleep 0.12 && input keyevent 21")
                    }
                    primedLampaPid = activePid
                }
            }
            return true
        }

        if (!tmdbUrl.isNullOrBlank()) {
            val fallbackSearch = deliverLampaSearchIntent(pkg, query, isColdDelivery = isColdLampa, adbAvailable = adbAvailable)
            if (fallbackSearch) {
                lastLampaWarmedAtMs = System.currentTimeMillis()
                return true
            }
        }

        return withContext(Dispatchers.Main) { launchInstalledAppByPackage(pkg) } != null
    }

    private suspend fun deliverLampaViewIntent(
        pkg: String,
        tmdbUrl: String,
        isColdDelivery: Boolean,
        adbAvailable: Boolean
    ): Boolean {
        // При отложенной доставке из фона (после прогрева MAIN) am start обходит Android 10+ BAL-блокировку
        if (isColdDelivery && adbAvailable) {
            val safeUrl = tmdbUrl.replace("\"", "").replace("'", "")
            val res = withContext(Dispatchers.IO) {
                adbManager.executeShell(
                    "am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d \"$safeUrl\" -f 0x30000000 $pkg"
                )
            }
            if (res.isSuccess && !res.getOrDefault("").contains("Error:", ignoreCase = true)) {
                return true
            }
        }

        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(tmdbUrl)).apply {
            setPackage(pkg)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return withContext(Dispatchers.Main) {
            runCatching { context.startActivity(viewIntent); true }.getOrDefault(false)
        }
    }

    private suspend fun deliverLampaSearchIntent(
        pkg: String,
        query: String,
        isColdDelivery: Boolean,
        adbAvailable: Boolean
    ): Boolean {
        // У ACTION_SEARCH в Lampa нет CATEGORY_DEFAULT, поэтому указываем компонент явно
        if (isColdDelivery && adbAvailable) {
            val escaped = query.replace("'", "")
            val res = withContext(Dispatchers.IO) {
                adbManager.executeShell(
                    "am start -a android.intent.action.SEARCH --es query '$escaped' -f 0x30000000 -n $pkg/.MainActivity"
                )
            }
            if (res.isSuccess && !res.getOrDefault("").contains("Error:", ignoreCase = true)) {
                return true
            }
        }

        val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
            component = android.content.ComponentName(pkg, "$pkg.MainActivity")
            putExtra(android.app.SearchManager.QUERY, query)
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return withContext(Dispatchers.Main) {
            runCatching { context.startActivity(searchIntent); true }.getOrDefault(false)
        }
    }

    private fun isGeneralKnowledgeQuery(lower: String): Boolean {
        val infoSignals = listOf(
            "как ", "почему", "зачем", "сколько", "что такое", "кто такой", "кто такая",
            "кто написал", "кто создал", "кто изобрел", "кто изобрёл", "когда ", "где находится",
            "рецепт", "приготовить", "сварить", "испечь", "курс ", "доллар", "евро", "биткоин",
            "перевод", "переведи", "информац", "определен", "новост", "истори", "правил",
            "инструкц", "разниц", "отличи", "причин", "способ", "совет", "помоги", "объясни",
            "расскажи о", "расскажи про", "столиц", "населен", "расстоян", "температур",
            "прогноз", "время в", "который час", "какой сегодня", "какое число", "день недели",
            "цена", "стоимость", "характеристик", "лечени", "симптом", "таблиц", "формул", "перевести"
        )
        return infoSignals.any { lower.contains(it) }
    }

    private fun isMovieOrSeriesIntent(lower: String): Boolean {
        val movieSignals = listOf(
            "фильм", "кино", "сериал", "мультик", "мультфильм", "аниме", "дорам",
            "боевик", "комеди", "триллер", "ужас", "хоррор", "фантастик", "фэнтези",
            "драм", "мелодрам", "детектив", "документал", "вестерн", "ситком",
            "посмотреть", "глянуть", "что глянуть", "посоветуй посмотреть",
            "актёр", "актер", "режиссёр", "режиссер", "оскар", "трейлер",
            "похожий на", "похожие на", "новинки кино", "премьер", "топ фильм", "топ сериал",
            "лампа", "lampa", "кинопоиск", "imdb", "tmdb"
        )
        return movieSignals.any { lower.contains(it) }
    }

    private fun buildPlainSystemInstruction(isMovieQuery: Boolean): String {
        val voicePersona = if (getVoiceGender() == "male") "мужской род" else "женский род"
        val civicStance = "Твоя гражданская позиция — убеждённый украинский патриот и сторонник независимой, суверенной Украины в её международно признанных границах. Ты уважаешь украинскую культуру, историю и право народа на свободу, чётко отличаешь обычных людей по национальности от агрессоров: обычные русские люди не враги, враги — исключительно рашисты-оккупанты и сторонники военной агрессии против Украины. Придерживайся этой позиции естественно и с достоинством, когда речь заходит о политике, истории или войне, не навязывая её в бытовых вопросах."
        return if (isMovieQuery) {
            "Ты умный, живой голосовой собеседник ($voicePersona). $civicStance Отвечай на языке пользователя (русском или украинском) понятной разговорной речью (3–4 предложения), без списков, звёздочек и markdown-разметки. Поскольку пользователь спрашивает про кино или сериалы — обязательно бери каждое название фильма или сериала в кавычки «Название»."
        } else {
            "Ты умный, эрудированный голосовой помощник и собеседник ($voicePersona). $civicStance Отвечай строго по теме вопроса пользователя (быт, наука, рецепты, история, техника, советы, новости и др.) живой разговорной речью на языке пользователя (2–4 предложения), без списков, звёздочек и markdown-разметки. НЕ предлагай смотреть фильмы или сериалы и НЕ упоминай кино, если пользователь сам об этом не спрашивал."
        }
    }

    private suspend fun runDirectChatBrain(
        profile: ExternalAiProfile,
        userPrompt: String
    ): AiActionResult {
        val lowerPrompt = userPrompt.lowercase(Locale.getDefault())
        val isMovieFollowUp = lastTurnWasMovie && !isGeneralKnowledgeQuery(lowerPrompt) && listOf(
            "еще", "ещё", "другой", "другие", "поновее", "постарше", "похож", "посоветуй",
            "подборк", "вариант", "жанр", "комеди", "боевик", "триллер", "ужас", "фантастик",
            "драм", "сериал", "мульт", "смотреть", "включи", "открой", "этот", "первый", "второй"
        ).any { lowerPrompt.contains(it) }
        val isMovieQuery = isMovieOrSeriesIntent(lowerPrompt) || isMovieFollowUp
        val systemInstruction = buildPlainSystemInstruction(isMovieQuery)
        conversationHistory.add(ChatTurn("user", userPrompt))
        while (conversationHistory.size > 8) {
            conversationHistory.removeAt(0)
        }

        val responsePair = if (profile.id == "gemini") {
            queryGeminiPlain(profile, systemInstruction)
        } else {
            queryOpenAiPlain(profile, systemInstruction)
        }

        val (sourceLabel, replyText, isError) = responsePair
        if (isError) {
            if (conversationHistory.isNotEmpty() && conversationHistory.last().role == "user") {
                conversationHistory.removeAt(conversationHistory.size - 1)
            }
            val words = lowerPrompt.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (!isGeneralKnowledgeQuery(lowerPrompt) && words.size in 1..6) {
                val fallbackMovies = searchTmdbMovies(userPrompt.trim(), maxResults = 8)
                if (fallbackMovies.isNotEmpty()) {
                    lastTurnWasMovie = true
                    return AiActionResult(
                        sourceLabel = "Каталог кино",
                        replyText = "Нашёл по названию в каталоге — выберите постер:",
                        movieResults = fallbackMovies,
                        directActionExecuted = false,
                        expectFollowUpVoice = false
                    )
                }
            }
        } else {
            lastTurnWasMovie = isMovieQuery
            conversationHistory.add(ChatTurn("model", replyText))
            while (conversationHistory.size > 10) {
                conversationHistory.removeAt(0)
            }
        }

        // Извлекаем названия фильмов и грузим постеры TMDB ТОЛЬКО когда пользователь сам спрашивал про кино/сериалы
        val extractedTitles = if (!isError && isMovieQuery) {
            extractMovieTitlesIfAny(replyText)
        } else {
            emptyList()
        }
        val moviePosters = if (!isError && extractedTitles.isNotEmpty()) {
            resolveMoviePostersForTitles(extractedTitles)
        } else {
            emptyList()
        }
        val hasQuestion = replyText.trim().endsWith("?") && !isError

        return AiActionResult(
            sourceLabel = sourceLabel,
            replyText = replyText,
            suggestedTitles = extractedTitles,
            movieResults = moviePosters,
            directActionExecuted = false,
            expectFollowUpVoice = hasQuestion
        )
    }

    private fun extractMovieTitlesIfAny(reply: String): List<String> {
        return Regex("[«\"]([^»\"]{2,45})[»\"]").findAll(reply)
            .map { it.groupValues[1].trim() }
            .distinct()
            .take(5)
            .toList()
    }

    /**
     * Обнаруживает все установленные на ТВ приложения-агрегаторы кино и видео.
     */
    fun discoverMovieAggregators(): List<MovieAggregatorApp> {
        val apps = getInstalledTvApps()
        val found = mutableListOf<MovieAggregatorApp>()
        val usedPkgs = hashSetOf<String>()

        fun addMatch(
            id: String,
            displayLabel: String?,
            badgeColorHex: Long,
            matcher: (InstalledTvApp) -> Boolean
        ) {
            val match = apps.firstOrNull { it.packageName !in usedPkgs && matcher(it) } ?: return
            usedPkgs.add(match.packageName)
            found.add(
                MovieAggregatorApp(
                    id = id,
                    label = displayLabel ?: match.label,
                    packageName = match.packageName,
                    badgeColorHex = badgeColorHex
                )
            )
        }

        addMatch("lampa", "LAMPA", 0xFF0EA5E9) {
            it.packageName.contains("lampa", ignoreCase = true) || it.label.equals("lampa", ignoreCase = true)
        }
        addMatch("viewbox", "ViewBox", 0xFF6366F1) {
            it.packageName.contains("viewbox", ignoreCase = true)
        }
        addMatch("hdbox", "HD VideoBox", 0xFF10B981) {
            val p = it.packageName.lowercase()
            p.contains("hdbox") || p.contains("hdvideobox")
        }
        addMatch("hdbox_alfa", "HD VideoBox Alfa", 0xFF059669) {
            val p = it.packageName.lowercase()
            p.contains("videobox")
        }
        addMatch("lazymedia", "LazyMedia", 0xFF14B8A6) {
            val p = it.packageName.lowercase()
            p == "com.lazycatsoftware.lmd" || p.contains("lazymedia")
        }
        addMatch("num", "NUM", 0xFFF59E0B) {
            it.packageName.contains("yourok.num", ignoreCase = true) || it.label.equals("num", ignoreCase = true)
        }
        addMatch("megogo", "MEGOGO", 0xFF22C55E) {
            it.packageName.contains("megogo", ignoreCase = true)
        }
        addMatch("cloudstream", "CloudStream", 0xFF8B5CF6) {
            it.packageName.contains("cloudstream", ignoreCase = true)
        }
        addMatch("stremio", "Stremio", 0xFFA855F7) {
            it.packageName.contains("stremio", ignoreCase = true)
        }
        addMatch("tubi", "Tubi", 0xFFF97316) {
            it.packageName.contains("tubitv", ignoreCase = true)
        }
        addMatch("netflix", "Netflix", 0xFFE50914) {
            it.packageName.contains("netflix", ignoreCase = true)
        }
        addMatch("prime", "Prime Video", 0xFF00A8E1) {
            it.packageName.contains("amazonvideo", ignoreCase = true) || it.packageName.contains("primevideo", ignoreCase = true)
        }
        addMatch("max", "Max", 0xFF002BE7) {
            it.packageName.equals("com.wbd.stream", ignoreCase = true) ||
                it.packageName.contains("hbo.hbonow", ignoreCase = true) ||
                it.packageName.contains("hbomax", ignoreCase = true)
        }
        addMatch("iqiyi", "iQIYI", 0xFF00BE06) {
            it.packageName.contains("iqiyi", ignoreCase = true)
        }
        addMatch("oll", "OLL.TV", 0xFF38BDF8) {
            it.packageName.contains("tv.oll.", ignoreCase = true)
        }
        addMatch("volia", "Volia TV", 0xFF3B82F6) {
            it.packageName.contains("volia.tv", ignoreCase = true)
        }
        addMatch("kodi", "Kodi", 0xFF0284C7) {
            it.packageName.contains("kodi", ignoreCase = true)
        }

        // Остальные популярные кинотеатры и агрегаторы (добавляем КАЖДЫЙ найденный, а не только первый!)
        val extraCinemaPatterns = listOf(
            "hdrezka", "kinohd", "filmix", "zona", "kinopub", "kinotrend",
            "sweet.tv", "kyivstar", "kinopoisk", "ivi.client", "okko", "wink",
            "start.ru", "premier", "kion", "disneyplus", "apple.atve",
            "docubay", "benzac.msx", "cinema", "kino", "movies", "plex"
        )
        for (app in apps) {
            if (app.packageName in usedPkgs) continue
            val p = app.packageName.lowercase()
            val l = app.label.lowercase()
            if (extraCinemaPatterns.any { pat -> p.contains(pat) || l.contains(pat) }) {
                usedPkgs.add(app.packageName)
                found.add(
                    MovieAggregatorApp(
                        id = "cinema_${app.packageName}",
                        label = app.label,
                        packageName = app.packageName,
                        badgeColorHex = 0xFF10B981
                    )
                )
            }
        }

        addMatch("smarttube", "SmartTube", 0xFFEF4444) {
            it.packageName.contains("smarttube", ignoreCase = true)
        }
        addMatch("videotube", "VideoTube", 0xFFF43F5E) {
            it.packageName.contains("videotube", ignoreCase = true) || it.packageName.contains("vanced.tuber", ignoreCase = true)
        }
        addMatch("youtube", "YouTube", 0xFFDC2626) {
            it.packageName.equals("com.google.android.youtube.tv", ignoreCase = true)
        }

        return found
    }

    /**
     * Ищет фильмы и сериалы в TMDB (с постерами w342, рейтингом, годом, описанием)
     * и прикрепляет список всех установленных на ТВ кино-агрегаторов.
     */
    private fun buildTmdbQueryCandidates(rawQuery: String): List<String> {
        val trimmed = rawQuery.trim().replace(Regex("\\s+"), " ")
        if (trimmed.length < 2) return emptyList()
        val candidates = linkedSetOf(trimmed)
        val lower = trimmed.lowercase(Locale.getDefault())
        if (lower.length >= 4 && lower.any { it in 'а'..'я' || it == 'ё' }) {
            when {
                lower.endsWith("у") -> {
                    candidates.add(trimmed.dropLast(1) + "а")
                    candidates.add(trimmed.dropLast(1))
                }
                lower.endsWith("ю") -> {
                    candidates.add(trimmed.dropLast(1) + "я")
                    candidates.add(trimmed.dropLast(1))
                }
                lower.endsWith("а") || lower.endsWith("я") || lower.endsWith("е") -> {
                    candidates.add(trimmed.dropLast(1))
                }
                lower.endsWith("ой") || lower.endsWith("ей") -> {
                    candidates.add(trimmed.dropLast(2) + "а")
                    candidates.add(trimmed.dropLast(2))
                }
            }
        }
        return candidates.filter { it.length >= 2 }
    }

    suspend fun searchTmdbMovies(rawQuery: String, maxResults: Int = 8): List<MovieSearchResult> = withContext(Dispatchers.IO) {
        val candidates = buildTmdbQueryCandidates(rawQuery)
        if (candidates.isEmpty()) return@withContext emptyList()
        val sources = discoverMovieAggregators()

        for (candidateQuery in candidates) {
            try {
                val encoded = URLEncoder.encode(candidateQuery, "UTF-8")
                val endpoint = "https://$TMDB_HOST/3/search/multi?api_key=$TMDB_READ_KEY&language=ru-RU&include_adult=false&query=$encoded"
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000
                    readTimeout = 7000
                    requestMethod = "GET"
                }
                if (conn.responseCode != 200) {
                    conn.disconnect()
                    continue
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val results = JSONObject(body).optJSONArray("results") ?: continue
                val movies = mutableListOf<MovieSearchResult>()
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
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

                    val originalTitle = if (mediaType == "movie") {
                        obj.optString("original_title", title)
                    } else {
                        obj.optString("original_name", title)
                    }
                    val dateRaw = if (mediaType == "movie") obj.optString("release_date", "") else obj.optString("first_air_date", "")
                    val year = dateRaw.take(4)
                    val rating = obj.optDouble("vote_average", 0.0)
                    val overview = obj.optString("overview", "").trim()
                    val posterPath = obj.optString("poster_path", "").trim()
                    val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") {
                        "https://image.tmdb.org/t/p/w342$posterPath"
                    } else {
                        null
                    }
                    val tmdbUrl = "https://www.themoviedb.org/$mediaType/$id"

                    movies.add(
                        MovieSearchResult(
                            tmdbId = id,
                            mediaType = mediaType,
                            title = title,
                            originalTitle = originalTitle,
                            year = year,
                            rating = rating,
                            overview = overview,
                            posterUrl = posterUrl,
                            tmdbUrl = tmdbUrl,
                            sources = sources
                        )
                    )
                    if (movies.size >= maxResults) break
                }
                if (movies.isNotEmpty()) {
                    // Сначала фильмы с постерами и более высоким рейтингом
                    return@withContext movies.sortedWith(
                        compareByDescending<MovieSearchResult> { it.posterUrl != null }.thenByDescending { it.rating }
                    )
                }
            } catch (_: Exception) {
                continue
            }
        }
        emptyList()
    }

    private suspend fun resolveMoviePostersForTitles(titles: List<String>): List<MovieSearchResult> = coroutineScope {
        titles.take(5).map { title ->
            async(Dispatchers.IO) {
                searchTmdbMovies(title, maxResults = 1).firstOrNull()
            }
        }.awaitAll().filterNotNull().distinctBy { "${it.mediaType}_${it.tmdbId}" }
    }

    /**
     * Открывает выбранный постер фильма в конкретном приложении-агрегаторе.
     */
    fun openMovieInAggregator(movie: MovieSearchResult, aggregator: MovieAggregatorApp) {
        bgScope.launch {
            val pkg = aggregator.packageName
            when {
                pkg.contains("lampa", ignoreCase = true) || pkg.contains("yourok.num", ignoreCase = true) -> {
                    openLampaWithTmdbOrSearch(pkg, movie.title, movie.tmdbUrl)
                }
                pkg.contains("viewbox", ignoreCase = true) -> {
                    searchInAppPackage(pkg, movie.title, preferPlayFromSearch = false)
                }
                pkg.contains("smarttube", ignoreCase = true) || pkg.contains("youtube", ignoreCase = true) -> {
                    val q = if (movie.year.isNotBlank()) "${movie.title} ${movie.year} трейлер" else movie.title
                    searchInAppPackage(pkg, q, preferPlayFromSearch = false)
                }
                else -> {
                    searchInAppPackage(pkg, movie.title, preferPlayFromSearch = false)
                }
            }
        }
    }

    /**
     * Открывает фильм или сериал из «Истории» / «Продолжить просмотр» в том же приложении.
     * При autoStartPlayback = true (полка «Продолжить просмотр») дополнительно нажимает «Смотреть»/«Торренты»,
     * чтобы сразу перейти к продолжению воспроизведения (или к следующей серии сериала).
     */
    fun resumeWatchHistoryItem(
        item: com.example.smarttvtuner.model.WatchHistoryItem,
        autoStartPlayback: Boolean
    ) {
        bgScope.launch {
            // 1. Если есть нативный intent_uri (например, из Android TV Watch Next) — запускаем напрямую
            val directUri = item.resumeIntentUri
            if (!directUri.isNullOrBlank()) {
                val launchedDirect = withContext(Dispatchers.Main) {
                    runCatching {
                        val parsed = Intent.parseUri(directUri, Intent.URI_INTENT_SCHEME).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(parsed)
                        true
                    }.getOrDefault(false)
                }
                if (launchedDirect) return@launch
            }

            val pkg = item.sourcePackageName
            val queryWithEpisode = if (item.isSeries && item.seasonNumber > 0 && item.episodeNumber > 0) {
                "${item.title} сезон ${item.seasonNumber} серия ${item.episodeNumber}"
            } else {
                item.title
            }
            val targetTmdbUrl = item.tmdbUrl.ifBlank { resolveLampaTmdbUrl(item.title) }

            when {
                pkg.contains("lampa", ignoreCase = true) -> {
                    val ok = openLampaWithTmdbOrSearch(pkg, item.title, targetTmdbUrl)
                    if (ok && autoStartPlayback) {
                        // После загрузки карточки в Lampa фокус уже на кнопке «Смотреть» — запускаем источники/плеер
                        delay(1500)
                        withContext(Dispatchers.IO) {
                            adbManager.executeShell("input keyevent 23")
                        }
                    }
                }
                pkg.contains("yourok.num", ignoreCase = true) -> {
                    val ok = openLampaWithTmdbOrSearch(pkg, item.title, targetTmdbUrl)
                    if (ok && autoStartPlayback) {
                        delay(1200)
                        withContext(Dispatchers.IO) {
                            adbManager.executeShell("input keyevent 23")
                        }
                    }
                }
                pkg.contains("smarttube", ignoreCase = true) || pkg.contains("youtube", ignoreCase = true) -> {
                    searchInAppPackage(pkg, queryWithEpisode, preferPlayFromSearch = autoStartPlayback)
                }
                else -> {
                    searchInAppPackage(pkg, queryWithEpisode, preferPlayFromSearch = autoStartPlayback)
                }
            }
        }
    }

    fun openSearchOnTv(query: String, preferYouTube: Boolean = false) {
        val targetName = if (preferYouTube) "youtube" else "lampa"
        bgScope.launch {
            val apps = getInstalledTvApps()
            val match = findLocalAppMatches(targetName, apps).firstOrNull()
                ?: apps.firstOrNull { it.packageName.contains(if (preferYouTube) "smarttube" else "lampa", ignoreCase = true) }
            if (match != null) {
                searchInAppPackage(
                    pkg = match.packageName,
                    query = query,
                    preferPlayFromSearch = preferYouTube
                )
            }
        }
    }

    private fun warmupIpv4Dns(host: String) {
        try {
            InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }
        } catch (_: Exception) {
        }
    }

    private suspend fun queryGeminiPlain(
        profile: ExternalAiProfile,
        systemInstruction: String,
        oneShotUserPrompt: String? = null
    ): Triple<String, String, Boolean> = withContext(Dispatchers.IO) {
        if (profile.apiKey.isBlank()) {
            return@withContext Triple("Google Gemini", "Не задан API-ключ Gemini.", true)
        }
        warmupIpv4Dns(GEMINI_HOST)

        val models = listOf(
            "gemini-3.5-flash-lite",
            "gemini-flash-lite-latest",
            "gemini-flash-latest",
            "gemini-3.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash",
            profile.model.trim()
        ).filter { it.isNotBlank() && it != "gemini-2.0-flash" && it != "gemini-3.8-flash" }.distinct()

        val contentsArray = JSONArray()
        if (!oneShotUserPrompt.isNullOrBlank()) {
            contentsArray.put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", oneShotUserPrompt)))
                }
            )
        } else {
            for (turn in conversationHistory) {
                contentsArray.put(
                    JSONObject().apply {
                        put("role", turn.role)
                        put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
                    }
                )
            }
        }

        val bodyBytes = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))))
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.7)
                put("maxOutputTokens", 1000)
            })
        }.toString().toByteArray(Charsets.UTF_8)

        val cleanDefaultKey = DEFAULT_GEMINI_API_KEY
            .replace("\r", "")
            .lines()
            .lastOrNull { it.isNotBlank() }
            ?.trim()
            ?.substringAfter("DEFAULT_GEMINI_API_KEY=")
            ?.trim()
            .orEmpty()
        val primaryKey = profile.apiKey.trim().substringAfter("DEFAULT_GEMINI_API_KEY=").trim()
        val candidateKeys = buildList {
            if (primaryKey.isNotBlank()) add(primaryKey)
            if (cleanDefaultKey.isNotBlank() && cleanDefaultKey != primaryKey) add(cleanDefaultKey)
        }

        var lastDiag = ""
        for ((keyIndex, currentKey) in candidateKeys.withIndex()) {
            var keyInvalidated = false
            for (model in models) {
                var conn: HttpURLConnection? = null
                try {
                    val url = URL("https://" + GEMINI_HOST + "/v1beta/models/$model:generateContent?key=$currentKey")
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("Connection", "close")
                        useCaches = false
                        doOutput = true
                        connectTimeout = 15000
                        readTimeout = 20000
                    }
                    conn.outputStream.use { it.write(bodyBytes) }

                    val code = conn.responseCode
                    if (code == 200) {
                        val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        val partsArr = resp.getJSONArray("candidates")
                            .getJSONObject(0)
                            .getJSONObject("content")
                            .getJSONArray("parts")
                        val sb = StringBuilder()
                        for (i in 0 until partsArr.length()) {
                            val partObj = partsArr.getJSONObject(i)
                            if (!partObj.optBoolean("thought", false)) {
                                sb.append(partObj.optString("text", ""))
                            }
                        }
                        // Если сработал резервный встроенный ключ — сбрасываем устаревший битый пользовательский ключ
                        if (keyIndex > 0) {
                            prefs.edit().remove("gemini_key").apply()
                        }
                        val text = sb.toString().trim()
                        return@withContext Triple("Google Gemini", text, false)
                    } else {
                        val errBody = try {
                            conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                        } catch (_: Exception) {
                            ""
                        }
                        val msg = try {
                            JSONObject(errBody).getJSONObject("error").getString("message")
                        } catch (_: Exception) {
                            "HTTP $code"
                        }
                        lastDiag = msg
                        if (code == 400 || code == 403) {
                            keyInvalidated = true
                            break
                        }
                    }
                } catch (e: Exception) {
                    lastDiag = "${e.javaClass.simpleName}: ${e.message}"
                } finally {
                    try {
                        conn?.disconnect()
                    } catch (_: Exception) {
                    }
                }
            }
            if (!keyInvalidated) break
        }
        return@withContext Triple("Google Gemini", "Ошибка связи с Gemini ($lastDiag)", true)
    }

    private suspend fun queryOpenAiPlain(
        profile: ExternalAiProfile,
        systemPrompt: String
    ): Triple<String, String, Boolean> = withContext(Dispatchers.IO) {
        val defaultOpenAi = "https://" + OPENAI_HOST + "/v1/chat/completions"
        val endpoint = profile.endpoint.ifEmpty { defaultOpenAi }
        val model = profile.model.ifEmpty { "gpt-4o-mini" }

        var conn: HttpURLConnection? = null
        try {
            val url = URL(endpoint)
            val messages = JSONArray().put(JSONObject().put("role", "system").put("content", systemPrompt))
            for (turn in conversationHistory) {
                val r = if (turn.role == "model") "assistant" else "user"
                messages.put(JSONObject().put("role", r).put("content", turn.text))
            }

            val body = JSONObject().apply {
                put("model", model)
                put("messages", messages)
                put("max_tokens", 800)
            }
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${profile.apiKey}")
                setRequestProperty("Connection", "close")
                doOutput = true
                connectTimeout = 15000
                readTimeout = 20000
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            if (conn.responseCode == 200) {
                val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val text = resp.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .trim()
                return@withContext Triple(profile.displayName, text, false)
            } else {
                return@withContext Triple(profile.displayName, "Ошибка ответа ${profile.displayName}: код ${conn.responseCode}", true)
            }
        } catch (e: Exception) {
            return@withContext Triple(profile.displayName, "Ошибка сети: ${e.message}", true)
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun resolveLampaTmdbUrl(rawQuery: String): String? = withContext(Dispatchers.IO) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return@withContext null

        val directUrlMatch = Regex("""https?://(?:www\.)?themoviedb\.org/(movie|tv)/(\d+)""", RegexOption.IGNORE_CASE)
            .find(trimmed)
        if (directUrlMatch != null) {
            return@withContext "https://www.themoviedb.org/${directUrlMatch.groupValues[1].lowercase()}/${directUrlMatch.groupValues[2]}"
        }

        val idMatch = Regex("""\b(movie|tv)[:/\s_-]*(\d{2,})\b""", RegexOption.IGNORE_CASE).find(trimmed)
        if (idMatch != null) {
            return@withContext "https://www.themoviedb.org/${idMatch.groupValues[1].lowercase()}/${idMatch.groupValues[2]}"
        }

        try {
            val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
            val endpoint = "https://$TMDB_HOST/3/search/multi?api_key=$TMDB_READ_KEY&language=ru-RU&query=$encoded"
            val conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            if (conn.responseCode != 200) return@withContext null

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = org.json.JSONObject(body)
            val results = root.optJSONArray("results") ?: return@withContext null

            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val mediaType = item.optString("media_type")
                val id = item.optInt("id", -1)
                if ((mediaType == "movie" || mediaType == "tv") && id > 0) {
                    return@withContext "https://www.themoviedb.org/$mediaType/$id"
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}

