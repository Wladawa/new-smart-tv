package com.example.smarttvtuner

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Лёгкий модуль сбора логов неисправностей и отправки в облако (Cloudflare Worker -> GitHub Issues)
 * для автоматического анализа и выпуска фиксов облачным ИИ-агентом.
 *
 * Особенности под 2 ГБ ОЗУ ТВ-приставки:
 * - Кольцевой буфер на 50 событий (~8 КБ ОЗУ)
 * - Перехват UncaughtException с атомарной записью на диск и отправкой при следующем старте
 * - Дедупликация одинаковых ошибок (не чаще 1 раза в 6 часов на fingerprint, макс. 5 автоотчётов/сутки)
 * - Полная очистка секретов через DiagnosticsSanitizer (API-ключи и токены никогда не уходят в облако)
 * - В APK не хранятся токены GitHub — отправка идёт на Cloudflare Worker с HMAC-подписью.
 */
object DiagnosticsReporter {

    private const val TAG = "NewSmartDiag"
    private const val PREFS_NAME = "diagnostics_prefs"
    private const val KEY_AUTO_ENABLED = "auto_report_enabled"
    private const val KEY_CUSTOM_ENDPOINT = "custom_endpoint_url"
    private const val KEY_CUSTOM_SECRET = "custom_app_secret"
    private const val KEY_DAILY_COUNT = "daily_auto_count"
    private const val KEY_DAILY_WINDOW_START = "daily_window_start_ms"
    private const val KEY_LAST_UPLOAD_STATUS = "last_upload_status"

    private const val MAX_BREADCRUMBS = 50
    private const val MAX_KEY_EVENTS = 20
    private const val MAX_PENDING_FILES = 10
    private const val FINGERPRINT_COOLDOWN_MS = 6L * 60L * 60L * 1000L // 6 часов
    private const val MAX_AUTO_REPORTS_PER_DAY = 5

    private val installed = AtomicBoolean(false)
    private val uploading = AtomicBoolean(false)
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val breadcrumbsLock = Any()
    private val breadcrumbs = ArrayDeque<String>(MAX_BREADCRUMBS + 4)
    private val keyTraceLock = Any()
    private val keyTrace = ArrayDeque<String>(MAX_KEY_EVENTS + 4)

    @Volatile
    private var appContext: Context? = null

    private var previousExceptionHandler: Thread.UncaughtExceptionHandler? = null

    fun install(context: Context) {
        appContext = context.applicationContext
        if (!installed.compareAndSet(false, true)) return

        breadcrumb("APP", "DiagnosticsReporter installed v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")

        previousExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                persistFatalCrashSync(thread.name, throwable)
            } catch (_: Exception) {
            }
            previousExceptionHandler?.uncaughtException(thread, throwable)
        }

        // Отложенная отправка накопленных крэшей (через 14 с после старта, чтобы Wi-Fi успел подняться)
        ioScope.launch {
            delay(14_000L)
            flushPendingReports()
        }
    }

    fun isAutoReportEnabled(context: Context? = appContext): Boolean {
        val ctx = context ?: return true
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_ENABLED, true)
    }

    fun setAutoReportEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_ENABLED, enabled)
            .apply()
    }

    fun getEndpointUrl(context: Context? = appContext): String {
        val custom = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_CUSTOM_ENDPOINT, "")
            ?.trim()
            .orEmpty()
        return custom.ifBlank { BuildConfig.DIAGNOSTICS_ENDPOINT_URL.trim() }
    }

    fun getAppSecret(context: Context? = appContext): String {
        val custom = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_CUSTOM_SECRET, "")
            ?.trim()
            .orEmpty()
        return custom.ifBlank { BuildConfig.DIAGNOSTICS_APP_SECRET.trim() }
    }

    fun saveCloudConfig(context: Context, endpointUrl: String, appSecret: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_ENDPOINT, endpointUrl.trim())
            .putString(KEY_CUSTOM_SECRET, appSecret.trim())
            .apply()
    }

    fun getLastUploadStatus(context: Context? = appContext): String {
        return context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_LAST_UPLOAD_STATUS, "")
            .orEmpty()
    }

    private fun saveLastUploadStatus(status: String) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_LAST_UPLOAD_STATUS, status)
            ?.apply()
    }

    fun breadcrumb(tag: String, message: String) {
        val safeMsg = DiagnosticsSanitizer.redact(message, maxChars = 240)
            .replace("\n", " ")
            .trim()
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "$time [$tag] $safeMsg"
        synchronized(breadcrumbsLock) {
            if (breadcrumbs.size >= MAX_BREADCRUMBS) {
                breadcrumbs.removeFirst()
            }
            breadcrumbs.addLast(line)
        }
    }

    private fun snapshotBreadcrumbs(): List<String> {
        synchronized(breadcrumbsLock) {
            return breadcrumbs.toList()
        }
    }

    /**
     * Записывает аппаратный keyCode и контекст экрана в лёгкий кольцевой буфер (последние 20 нажатий),
     * чтобы при логическом сбое или жалобе пользователя облачный ИИ-агент видел точные коды клавиш пульта.
     */
    fun recordKeyTrace(keyCode: Int, screen: String, handledBy: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "$time key=$keyCode screen=$screen -> $handledBy"
        synchronized(keyTraceLock) {
            if (keyTrace.size >= MAX_KEY_EVENTS) {
                keyTrace.removeFirst()
            }
            keyTrace.addLast(line)
        }
    }

    private fun snapshotKeyTrace(): List<String> {
        synchronized(keyTraceLock) {
            return keyTrace.toList()
        }
    }

    /**
     * Фиксирует логическую аномалию: действие пользователя (нажатие кнопки, установка APK, громкость,
     * запуск приложения, голосовой ввод) не дало ожидаемого результата по логике приложения.
     */
    fun recordBehavioralAnomaly(
        code: String,
        expectedOutcome: String,
        actualOutcome: String,
        extra: Map<String, String> = emptyMap()
    ) {
        val ctx = appContext ?: return
        val fullMsg = "Ожидалось: $expectedOutcome | Фактически: $actualOutcome"
        breadcrumb("ANOMALY", "$code — $fullMsg")
        if (!isAutoReportEnabled(ctx)) return

        ioScope.launch {
            runCatching {
                val fingerprint = DiagnosticsSanitizer.computeFingerprint(
                    category = "anomaly",
                    code = code,
                    stackTraceOrMessage = "$code|$actualOutcome"
                )
                if (!allowAutoReportForFingerprint(ctx, fingerprint)) {
                    return@launch
                }
                val mergedExtra = LinkedHashMap<String, String>(extra).apply {
                    put("expected", expectedOutcome)
                    put("actual", actualOutcome)
                }
                val payload = buildReportJson(
                    ctx = ctx,
                    severity = "anomaly",
                    category = "behavioral_anomaly",
                    code = code,
                    message = fullMsg,
                    stackTrace = "",
                    fingerprint = fingerprint,
                    includeOwnLogcat = true,
                    extra = mergedExtra
                )
                writePendingReport(ctx, "anom_${System.currentTimeMillis()}_$fingerprint.json", payload)
                flushPendingReports()
            }
        }
    }

    /**
     * Отправляет осознанное описание неисправности от пользователя (голосом или текстом с ТВ / :8080)
     * с категорией user_report и уникальным fingerprint, чтобы облачный ИИ-агент сразу взял задачу в работу.
     */
    suspend fun sendUserBugReport(
        context: Context,
        userDescription: String,
        symptomTag: String = "general"
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanDesc = userDescription.trim().ifBlank { "Пользователь сообщил о неисправности без текста" }
        val safeTag = symptomTag.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9_-]"), "").ifBlank { "general" }
        // Уникальный fingerprint на каждую конкретную жалобу пользователя (по тексту + модели)
        val fingerprint = DiagnosticsSanitizer.computeFingerprint(
            category = "user_report",
            code = safeTag,
            stackTraceOrMessage = "${Build.MODEL}|$cleanDesc|${System.currentTimeMillis() / 600_000L}"
        )
        val payload = buildReportJson(
            ctx = context.applicationContext,
            severity = "user-bug",
            category = "user_report",
            code = "user_$safeTag",
            message = cleanDesc,
            stackTrace = "",
            fingerprint = fingerprint,
            includeOwnLogcat = true,
            extra = mapOf(
                "symptom_tag" to safeTag,
                "report_source" to "user_tv_ui"
            )
        )
        val jsonText = payload.toString(2)
        runCatching {
            File(context.filesDir, "last_diagnostics.json").writeText(jsonText, Charsets.UTF_8)
        }

        val endpoint = getEndpointUrl(context)
        if (endpoint.isBlank()) {
            saveLastUploadStatus("Сохранено локально (нет URL облака)")
            return@withContext false to "Описание сохранено локально (укажите URL Cloudflare Worker в :8080)."
        }

        val (ok, reply) = postJsonToCloud(endpoint, getAppSecret(context), jsonText)
        if (ok) {
            val status = if (reply.isNotBlank()) "Задача отправлена ИИ-агенту ($reply)" else "Задача отправлена ИИ-агенту"
            saveLastUploadStatus(status)
            true to "✅ $status"
        } else {
            // Если нет сети — сохраняем в очередь, чтобы отправить автоматически при появлении интернета
            writePendingReport(context.applicationContext, "user_${System.currentTimeMillis()}_$fingerprint.json", payload)
            val status = "Сохранено в очередь ($reply)"
            saveLastUploadStatus(status)
            false to "⚠️ Нет связи ($reply) — отчёт в очереди и уйдёт автоматически."
        }
    }

    /**
     * Отправляет пожелание / идею новой функции от пользователя-эксплуатанта на утверждение владельцу.
     * Облачный ИИ-агент подготовит ТЗ, а к разработке и выпуску OTA приступит ТОЛЬКО после утверждения владельцем.
     */
    suspend fun sendFeatureRequest(
        context: Context,
        ideaDescription: String,
        areaTag: String = "general"
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanIdea = DiagnosticsSanitizer.redact(ideaDescription.trim(), 1200)
            .ifBlank { "Пользователь предложил улучшение New Smart" }
        val safeArea = areaTag.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "").ifBlank { "general" }
        breadcrumb("USER_WISH", "[$safeArea] $cleanIdea")

        // Уникальный fingerprint для каждого пожелания, чтобы разные идеи не объединялись в один Issue
        val uniqueBucket = System.currentTimeMillis() / 60_000L
        val fingerprint = DiagnosticsSanitizer.computeFingerprint(
            category = "feature_request",
            code = "wish_$safeArea",
            stackTraceOrMessage = "$cleanIdea|$uniqueBucket"
        )
        val payload = buildReportJson(
            ctx = context.applicationContext,
            severity = "feature",
            category = "feature_request",
            code = "wish_$safeArea",
            message = cleanIdea,
            stackTrace = "",
            fingerprint = fingerprint,
            includeOwnLogcat = false,
            extra = mapOf(
                "request_type" to "feature_request",
                "feature_area" to safeArea,
                "user_wish" to cleanIdea,
                "approval_required" to "true"
            )
        )
        val jsonText = payload.toString(2)
        runCatching {
            File(context.filesDir, "last_diagnostics.json").writeText(jsonText, Charsets.UTF_8)
        }

        val endpoint = getEndpointUrl(context)
        if (endpoint.isBlank()) {
            saveLastUploadStatus("Идея сохранена локально (нет URL облака)")
            return@withContext false to "Идея сохранена локально (укажите URL Cloudflare Worker в :8080)."
        }

        val (ok, reply) = postJsonToCloud(endpoint, getAppSecret(context), jsonText)
        if (ok) {
            val status = if (reply.isNotBlank()) "Идея отправлена на утверждение ($reply)" else "Идея отправлена на утверждение"
            saveLastUploadStatus(status)
            true to "💡 $status"
        } else {
            writePendingReport(context.applicationContext, "wish_${System.currentTimeMillis()}_$fingerprint.json", payload)
            val status = "Идея в очереди ($reply)"
            saveLastUploadStatus(status)
            false to "⚠️ Нет связи ($reply) — идея в очереди и уйдёт автоматически."
        }
    }

    /**
     * Записывает нефатальную неисправность (ошибка голоса, IPTV, ADB, deep-link, Accessibility)
     * с защитой от спама (дедупликация 6ч + лимит 5/сутки).
     */
    fun recordNonFatal(
        category: String,
        code: String,
        message: String,
        throwable: Throwable? = null,
        extra: Map<String, String> = emptyMap()
    ) {
        val ctx = appContext ?: return
        breadcrumb("ERR:$category", "$code — $message")
        if (!isAutoReportEnabled(ctx)) return

        ioScope.launch {
            runCatching {
                val stackStr = throwable?.let { formatStackTrace(it) }.orEmpty()
                val fingerprint = DiagnosticsSanitizer.computeFingerprint(
                    category = category,
                    code = code,
                    stackTraceOrMessage = stackStr.ifBlank { message }
                )
                if (!allowAutoReportForFingerprint(ctx, fingerprint)) {
                    return@launch
                }
                val payload = buildReportJson(
                    ctx = ctx,
                    severity = "non-fatal",
                    category = category,
                    code = code,
                    message = message,
                    stackTrace = stackStr,
                    fingerprint = fingerprint,
                    includeOwnLogcat = true,
                    extra = extra
                )
                writePendingReport(ctx, "err_${System.currentTimeMillis()}_$fingerprint.json", payload)
                flushPendingReports()
            }
        }
    }

    /**
     * Синхронная запись фатального крэша в UncaughtExceptionHandler (без сети и без корутин).
     */
    private fun persistFatalCrashSync(threadName: String, throwable: Throwable) {
        val ctx = appContext ?: return
        if (!isAutoReportEnabled(ctx)) return
        val stackStr = formatStackTrace(throwable)
        val excName = throwable.javaClass.simpleName.ifBlank { "Crash" }
        val msg = throwable.message ?: excName
        val fingerprint = DiagnosticsSanitizer.computeFingerprint("crash", excName, stackStr)

        val payload = buildReportJson(
            ctx = ctx,
            severity = "fatal",
            category = "crash",
            code = excName,
            message = "Uncaught exception on thread '$threadName': $msg",
            stackTrace = stackStr,
            fingerprint = fingerprint,
            includeOwnLogcat = false, // В момент крэша не запускаем внешние процессы
            extra = mapOf("thread" to threadName)
        )
        writePendingReport(ctx, "crash_${System.currentTimeMillis()}_$fingerprint.json", payload)

        // Дублируем читаемый краш-лог локально и в /sdcard/Download (для диагностики Android 7 без ADB)
        val plainCrash = buildString {
            appendLine("=== NEW SMART CRASH ===")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("App: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Thread: $threadName")
            appendLine("Error: $excName: $msg")
            appendLine()
            appendLine(stackStr)
        }
        runCatching {
            File(ctx.filesDir, "last_crash.txt").writeText(plainCrash, Charsets.UTF_8)
        }
    }

    /**
     * Компактный текстовый снимок для локального GET /diag (порт :8080) — работает без ADB и без интернета.
     */
    fun buildLocalDiagText(context: Context): String {
        val ctx = context.applicationContext
        val lastCrashFile = File(ctx.filesDir, "last_crash.txt")
        val lastCrash = runCatching { if (lastCrashFile.exists()) lastCrashFile.readText(Charsets.UTF_8) else "" }.getOrDefault("")
        val pendingSummary = runCatching {
            pendingDir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(3)
                ?.joinToString("\n---\n") { f -> "${f.name}:\n${f.readText(Charsets.UTF_8).take(2500)}" }
                .orEmpty()
        }.getOrDefault("")
        val speechAvail = runCatching { android.speech.SpeechRecognizer.isRecognitionAvailable(ctx) }.getOrDefault(false)
        val recPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            ctx,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val lastStatus = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_UPLOAD_STATUS, "none")
            .orEmpty()
        val crumbs = synchronized(breadcrumbsLock) { breadcrumbs.toList().takeLast(25) }

        return buildString {
            appendLine("=== NEW SMART LOCAL DIAG ===")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ABIs=${Build.SUPPORTED_ABIS.joinToString(",")}")
            appendLine("App: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("SpeechRecognizer available: $speechAvail, RECORD_AUDIO granted: $recPerm")
            appendLine("Last cloud upload status: $lastStatus")
            appendLine()
            if (lastCrash.isNotBlank()) {
                appendLine("=== LAST CRASH ===")
                appendLine(lastCrash)
                appendLine()
            }
            if (pendingSummary.isNotBlank()) {
                appendLine("=== PENDING REPORTS ===")
                appendLine(pendingSummary)
                appendLine()
            }
            appendLine("=== RECENT BREADCRUMBS ===")
            crumbs.forEach { appendLine(it) }
        }
    }

    /**
     * Собирает свежий полный диагностический снимок устройства (включая собственный logcat PID)
     * в JSON для экспорта через :8080 или ручной отправки в облако.
     */
    fun buildManualDiagnosticJson(
        context: Context,
        note: String = "Ручная отправка диагностики с ТВ"
    ): String {
        val fingerprint = DiagnosticsSanitizer.computeFingerprint(
            category = "manual",
            code = Build.MODEL.ifBlank { "tv" },
            stackTraceOrMessage = "${Build.MODEL}_${Build.VERSION.SDK_INT}_${BuildConfig.VERSION_NAME}"
        )
        val payload = buildReportJson(
            ctx = context.applicationContext,
            severity = "manual",
            category = "diagnostic",
            code = "manual_snapshot",
            message = note,
            stackTrace = "",
            fingerprint = fingerprint,
            includeOwnLogcat = true,
            extra = emptyMap()
        )
        runCatching {
            File(context.filesDir, "last_diagnostics.json").writeText(payload.toString(2), Charsets.UTF_8)
        }
        return payload.toString(2)
    }

    /**
     * Ручная отправка полного диагностического отчёта в облако по кнопке в Настройках или с телефона.
     */
    suspend fun sendManualDiagnosticSnapshot(
        context: Context,
        note: String = "Ручная отправка диагностики с ТВ"
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val endpoint = getEndpointUrl(context)
        val jsonText = buildManualDiagnosticJson(context, note)
        if (endpoint.isBlank()) {
            val msg = "Отчёт сохранён локально (доступен через QR :8080). Для автоотправки укажите URL Cloudflare Worker."
            saveLastUploadStatus("Сохранено локально (нет URL облака)")
            return@withContext false to msg
        }

        val (ok, reply) = postJsonToCloud(endpoint, getAppSecret(context), jsonText)
        if (ok) {
            val status = if (reply.isNotBlank()) "Отправлено в облако ($reply)" else "Отправлено в облако"
            saveLastUploadStatus(status)
            true to "✅ $status"
        } else {
            val status = "Ошибка отправки: $reply"
            saveLastUploadStatus(status)
            false to "⚠️ $status"
        }
    }

    fun triggerFlushAsync() {
        ioScope.launch { flushPendingReports() }
    }

    suspend fun flushPendingReports() = withContext(Dispatchers.IO) {
        val ctx = appContext ?: return@withContext
        if (!isAutoReportEnabled(ctx)) return@withContext
        val endpoint = getEndpointUrl(ctx)
        if (endpoint.isBlank()) return@withContext
        if (!uploading.compareAndSet(false, true)) return@withContext

        try {
            val dir = pendingDir(ctx)
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.sortedBy { it.lastModified() }
                ?: return@withContext
            if (files.isEmpty()) return@withContext

            val secret = getAppSecret(ctx)
            for (file in files.take(5)) {
                val body = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                if (body.isNullOrBlank()) {
                    runCatching { file.delete() }
                    continue
                }
                val (ok, reply) = postJsonToCloud(endpoint, secret, body)
                if (ok) {
                    runCatching { file.delete() }
                    saveLastUploadStatus("Автоотчёт отправлен ($reply)")
                } else {
                    Log.w(TAG, "Pending fault upload deferred: $reply")
                    break // Нет сети или ошибка сервера — попробуем позже
                }
            }
        } finally {
            uploading.set(false)
        }
    }

    private fun postJsonToCloud(endpoint: String, secret: String, jsonBody: String): Pair<Boolean, String> {
        var conn: HttpURLConnection? = null
        return try {
            val ts = (System.currentTimeMillis() / 1000L).toString()
            val sig = DiagnosticsSanitizer.hmacSha256Hex(ts, jsonBody, secret)
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "NewSmartTV/${BuildConfig.VERSION_NAME}")
                setRequestProperty("X-NewSmart-Timestamp", ts)
                if (sig.isNotEmpty()) {
                    setRequestProperty("X-NewSmart-Signature", sig)
                }
            }
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = runCatching { stream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
            if (code in 200..299) {
                val issueRef = runCatching {
                    val obj = JSONObject(responseText)
                    val num = obj.optInt("issue_number", 0)
                    if (num > 0) "Issue #$num" else obj.optString("status", "OK")
                }.getOrDefault("OK")
                true to issueRef
            } else if (code == 502) {
                false to "HTTP 502 (требуется обновить GITHUB_TOKEN на сервере телеметрии)"
            } else {
                false to "HTTP $code"
            }
        } catch (e: Exception) {
            false to (e.message?.take(80) ?: "нет сети")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun buildReportJson(
        ctx: Context,
        severity: String,
        category: String,
        code: String,
        message: String,
        stackTrace: String,
        fingerprint: String,
        includeOwnLogcat: Boolean,
        extra: Map<String, String>
    ): JSONObject {
        val profile = runCatching { TvPlatformDetector.detect(ctx) }.getOrNull()
        val pm = ctx.packageManager
        val homePkg = runCatching {
            val hi = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.resolveActivity(hi, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName.orEmpty()
        }.getOrDefault("")

        val isoTime = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val deviceObj = JSONObject().apply {
            put("manufacturer", Build.MANUFACTURER)
            put("model", Build.MODEL)
            put("device", Build.DEVICE)
            put("api_level", Build.VERSION.SDK_INT)
            put("android_release", Build.VERSION.RELEASE)
            put("build_display", Build.DISPLAY)
            put("abis", Build.SUPPORTED_ABIS.joinToString(","))
            if (profile != null) {
                put("os_kind", profile.osKind.name)
                put("form_factor", profile.formFactor.name)
                put("hardware_tier", profile.tuning.tier.name)
                put("total_ram_mb", profile.totalRamMb)
                put("free_storage_mb", profile.freeStorageMb)
                put("usb_debugging", profile.isUsbDebuggingEnabled)
            }
            put("accessibility_enabled", runCatching { VoiceButtonService.isServiceEnabledInSystem(ctx) }.getOrDefault(false))
            put("home_override_enabled", runCatching { VoiceButtonService.isHomeOverrideEnabled(ctx) }.getOrDefault(false))
            put("resolved_home_pkg", homePkg)
            put("active_quirks", runCatching { DeviceQuirks.formatActiveQuirksSummary(ctx) }.getOrDefault("none"))
        }

        val extraObj = JSONObject()
        extra.forEach { (k, v) ->
            extraObj.put(k, DiagnosticsSanitizer.redact(v, 400))
        }

        val crumbsArr = JSONArray()
        snapshotBreadcrumbs().forEach { crumbsArr.put(it) }

        val keysArr = JSONArray()
        snapshotKeyTrace().forEach { keysArr.put(it) }

        return JSONObject().apply {
            put("schema", 2)
            put("timestamp_utc", isoTime)
            put("app_id", BuildConfig.APPLICATION_ID)
            put("app_version", BuildConfig.VERSION_NAME)
            put("version_code", BuildConfig.VERSION_CODE)
            put("severity", severity)
            put("category", category)
            put("code", code)
            put("fingerprint", fingerprint)
            put("message", DiagnosticsSanitizer.redact(message, 1500))
            if (stackTrace.isNotBlank()) {
                put("stack_trace", DiagnosticsSanitizer.redact(stackTrace, 8000))
            }
            put("device", deviceObj)
            put("breadcrumbs", crumbsArr)
            if (keysArr.length() > 0) {
                put("key_trace", keysArr)
            }
            if (extraObj.length() > 0) {
                put("extra", extraObj)
            }
            if (includeOwnLogcat) {
                val ownLogs = captureOwnPidLogcat()
                if (ownLogs.isNotBlank()) {
                    put("logcat_tail", DiagnosticsSanitizer.redact(ownLogs, 6000))
                }
            }
        }
    }

    /**
     * Читает последние 80 строк logcat ТОЛЬКО собственного PID приложения (работает на всех Android без ADB и root).
     */
    private fun captureOwnPidLogcat(): String {
        return runCatching {
            val pid = Process.myPid().toString()
            val proc = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "80", "--pid=$pid")
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            proc.waitFor()
            output.trim()
        }.getOrDefault("")
    }

    private fun allowAutoReportForFingerprint(ctx: Context, fingerprint: String): Boolean {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val fpKey = "fp_last_$fingerprint"
        val lastSent = prefs.getLong(fpKey, 0L)
        if (lastSent > 0L && (now - lastSent) < FINGERPRINT_COOLDOWN_MS) {
            return false
        }

        val winStart = prefs.getLong(KEY_DAILY_WINDOW_START, 0L)
        val curCount = if (now - winStart > 24L * 60L * 60L * 1000L) 0 else prefs.getInt(KEY_DAILY_COUNT, 0)
        if (curCount >= MAX_AUTO_REPORTS_PER_DAY) {
            return false
        }

        prefs.edit()
            .putLong(fpKey, now)
            .putLong(KEY_DAILY_WINDOW_START, if (curCount == 0) now else winStart)
            .putInt(KEY_DAILY_COUNT, curCount + 1)
            .apply()
        return true
    }

    private fun pendingDir(ctx: Context): File {
        return File(ctx.filesDir, "pending_faults").apply { mkdirs() }
    }

    private fun writePendingReport(ctx: Context, fileName: String, payload: JSONObject) {
        val dir = pendingDir(ctx)
        // Ограничиваем очередь на диске, чтобы не засорять /data на 5 ГБ приставках
        val existing = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
        if (existing.size >= MAX_PENDING_FILES) {
            existing.take(existing.size - MAX_PENDING_FILES + 1).forEach { runCatching { it.delete() } }
        }
        val tmp = File(dir, "$fileName.tmp")
        val target = File(dir, fileName)
        tmp.writeText(payload.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(payload.toString(), Charsets.UTF_8)
            runCatching { tmp.delete() }
        }
    }

    private fun formatStackTrace(t: Throwable): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString()
    }
}
