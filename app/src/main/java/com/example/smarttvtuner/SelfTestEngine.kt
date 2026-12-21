package com.example.smarttvtuner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Этап 4 стратегии: движок автоматической самопроверки New Smart (`SelfTestEngine`).
 *
 * Что делает:
 * 1. Тихий фоновый прогон 6 подсистем один раз после установки/обновления новой версии
 *    (без всплывающих окон, без мусорных файлов, без персональных данных):
 *    - Сеть и DNS
 *    - Готовность установщика APK (dry-run FileProvider + свободное место + разрешения + локальный ADB)
 *    - Голосовой тракт (SpeechRecognizer + RecognitionService + аудиовходы)
 *    - Главный экран (HOME-резолв + AccessibilityService)
 *    - Диплинки установленных кинотеатров
 *    - Дисплей (AFR режимы) и аппаратные видеокодеки (H.264/HEVC)
 * 2. Если все проверки зелёные — не отправляет ни одного отчёта (ноль шума).
 * 3. Если найдена критическая неисправность (`FAIL`) — отправляет единый `DeviceHealthPassport`
 *    в `DiagnosticsReporter` (Cloudflare Worker -> GitHub Issue -> Cloud AI Agent).
 * 4. После установки целевого `device_hotfix` проверяет целевой зонд и при успехе отправляет
 *    короткое подтверждение `fix_verified`, замыкая цикл самолечения.
 * 5. Пассивный страж повторного голосового запроса (`voice_second_query_stuck`).
 */
object SelfTestEngine {

    private const val TAG = "SELF_TEST"
    private const val PREFS_NAME = "selftest_prefs"
    private const val KEY_LAST_SELFTEST_CODE = "last_selftest_version_code"
    private const val KEY_LAST_SUMMARY = "last_selftest_summary"

    enum class CheckStatus { PASS, WARN, FAIL }

    data class SelfTestCheck(
        val id: String,
        val title: String,
        val status: CheckStatus,
        val detail: String
    )

    data class HealthPassport(
        val checks: List<SelfTestCheck>,
        val passedCount: Int,
        val warnCount: Int,
        val failCount: Int,
        val summaryBadge: String,
        val shouldReportAnomaly: Boolean,
        val primaryFailureCode: String
    )

    // ==================== Pure Logic (JVM unit-testable) ====================

    fun evaluateHealthPassport(checks: List<SelfTestCheck>): HealthPassport {
        val pass = checks.count { it.status == CheckStatus.PASS }
        val warn = checks.count { it.status == CheckStatus.WARN }
        val fail = checks.count { it.status == CheckStatus.FAIL }
        val firstFail = checks.firstOrNull { it.status == CheckStatus.FAIL }
        val badge = when {
            fail > 0 -> "$pass/${checks.size} OK · сбоев: $fail"
            warn > 0 -> "$pass/${checks.size} OK · заметок: $warn"
            else -> "$pass/${checks.size} систем OK"
        }
        return HealthPassport(
            checks = checks,
            passedCount = pass,
            warnCount = warn,
            failCount = fail,
            summaryBadge = badge,
            shouldReportAnomaly = fail > 0,
            primaryFailureCode = firstFail?.let { "selftest_fail_${it.id}" }.orEmpty()
        )
    }

    fun isHotfixProbeSatisfied(verifyProbe: String, passport: HealthPassport): Boolean {
        val probe = verifyProbe.trim().lowercase()
        if (probe.isEmpty() || probe == "all") {
            return passport.failCount == 0
        }
        val targetCheckId = when {
            probe.contains("wifi") || probe.contains("net") -> "network"
            probe.contains("voice") || probe.contains("mic") -> "voice"
            probe.contains("install") || probe.contains("apk") -> "apk_installer"
            probe.contains("home") || probe.contains("launch") -> "home_launcher"
            probe.contains("afr") || probe.contains("iptv") || probe.contains("media") -> "media_display"
            else -> probe
        }
        val check = passport.checks.firstOrNull { it.id == targetCheckId } ?: return passport.failCount == 0
        return check.status == CheckStatus.PASS
    }

    /**
     * Чистая логика пассивного стража повторного голосового запроса:
     * если 1-й голосовой запрос в сессии прошёл, а 2-й+ упал с кодом занятого/сломанного аудиоканала,
     * возвращаем true, чтобы мгновенно зафиксировать баг «голос работает только через раз».
     */
    fun shouldFlagSecondVoiceQueryStuck(
        hadSuccessEarlierInSession: Boolean,
        currentSuccess: Boolean,
        errorCode: Int
    ): Boolean {
        if (!hadSuccessEarlierInSession || currentSuccess) return false
        val stuckCodes = setOf(
            3,  // SpeechRecognizer.ERROR_AUDIO
            5,  // SpeechRecognizer.ERROR_CLIENT
            8,  // SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            11  // ERROR_SERVER_DISCONNECTED (API 31+)
        )
        return errorCode in stuckCodes
    }

    /**
     * Отличает «пользователь промолчал при рабочем микрофоне» (rmsCallbacks > 2)
     * от аппаратного 0-байтного сбоя BLE-микрофона (AtvRemote F04 / PTT race: ERROR_NO_MATCH(7) или TIMEOUT(6) при 0 RMS).
     */
    fun isZeroAudioBleMicFailure(
        errorCode: Int,
        rmsCallbacks: Int,
        gotSpeechActivity: Boolean
    ): Boolean {
        if (gotSpeechActivity) return false
        val isSilentTimeout = errorCode == 7 /* ERROR_NO_MATCH */ || errorCode == 6 /* ERROR_SPEECH_TIMEOUT */
        return isSilentTimeout && rmsCallbacks <= 2
    }

    /**
     * Фиксирует паттерн «микрофон работает через раз»:
     * срабатывает при 2+ нулевых (0-RMS) попытках за сессию ИЛИ если 0-RMS произошёл после успешного запроса.
     */
    fun shouldFlagIntermittentBleMic(
        zeroAudioFailuresInSession: Int,
        hadSuccessEarlierInSession: Boolean
    ): Boolean {
        return zeroAudioFailuresInSession >= 2 || (hadSuccessEarlierInSession && zeroAudioFailuresInSession >= 1)
    }

    // ==================== Passive Session Guard ====================

    @Volatile
    private var hadVoiceSuccessInSession: Boolean = false

    @Volatile
    private var reportedSecondQueryStuck: Boolean = false

    @Volatile
    private var zeroAudioFailuresInSession: Int = 0

    @Volatile
    private var reportedIntermittentBleMic: Boolean = false

    @Volatile
    private var reportedKatnissHijack: Boolean = false

    fun recordVoiceAttemptResult(
        success: Boolean,
        errorCode: Int = 0,
        rmsCallbacks: Int = -1,
        gotSpeechActivity: Boolean = success
    ) {
        if (success) {
            hadVoiceSuccessInSession = true
            return
        }
        if (rmsCallbacks >= 0 && isZeroAudioBleMicFailure(errorCode, rmsCallbacks, gotSpeechActivity)) {
            zeroAudioFailuresInSession += 1
            if (!reportedIntermittentBleMic &&
                shouldFlagIntermittentBleMic(zeroAudioFailuresInSession, hadVoiceSuccessInSession)
            ) {
                reportedIntermittentBleMic = true
                DiagnosticsReporter.recordBehavioralAnomaly(
                    code = "voice_ble_mic_intermittent",
                    expectedOutcome = "BLE-микрофон пульта должен передавать аудиопоток на каждом голосовом запросе без 0-байтных сбоев",
                    actualOutcome = "[${Build.MODEL} / API ${Build.VERSION.SDK_INT}] Обнаружен 0-байтный сбой BLE-микрофона (error=$errorCode, rms=$rmsCallbacks, zeroFailures=$zeroAudioFailuresInSession, hadPriorSuccess=$hadVoiceSuccessInSession)",
                    extra = mapOf(
                        "voice_error_code" to errorCode.toString(),
                        "rms_callbacks" to rmsCallbacks.toString(),
                        "zero_audio_failures" to zeroAudioFailuresInSession.toString(),
                        "had_prior_success" to hadVoiceSuccessInSession.toString()
                    )
                )
            }
        }
        if (!reportedSecondQueryStuck &&
            shouldFlagSecondVoiceQueryStuck(hadVoiceSuccessInSession, false, errorCode)
        ) {
            reportedSecondQueryStuck = true
            DiagnosticsReporter.recordBehavioralAnomaly(
                code = "voice_second_query_stuck",
                expectedOutcome = "Повторные голосовые запросы подряд должны работать без возврата на экран Домой",
                actualOutcome = "[${Build.MODEL} / API ${Build.VERSION.SDK_INT}] 2-й голосовой запрос подряд завершился ошибкой (code=$errorCode)",
                extra = mapOf(
                    "voice_error_code" to errorCode.toString(),
                    "had_prior_success" to "true"
                )
            )
        }
    }

    /**
     * Фиксирует случай, когда системный Google Assistant (Katniss) всплыл поверх уже работающего голосового ввода New Smart.
     */
    fun recordKatnissHijackDuringVoice(pkg: String, duringDirectSpeech: Boolean) {
        if (!duringDirectSpeech || reportedKatnissHijack) return
        reportedKatnissHijack = true
        DiagnosticsReporter.recordBehavioralAnomaly(
            code = "voice_katniss_hijack_during_speech",
            expectedOutcome = "Во время голосового ввода New Smart системный Google Assistant не должен перехватывать экран и микрофон",
            actualOutcome = "[${Build.MODEL} / API ${Build.VERSION.SDK_INT}] Пакет $pkg появился поверх активной голосовой сессии New Smart",
            extra = mapOf("hijack_pkg" to pkg)
        )
    }

    // ==================== Runtime Self-Test Execution ====================

    fun getLastSummary(context: Context): String {
        return runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAST_SUMMARY, "")
                .orEmpty()
        }.getOrDefault("")
    }

    fun shouldRunAutomaticForCurrentVersion(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastCode = prefs.getInt(KEY_LAST_SELFTEST_CODE, 0)
        val hasPendingHotfix = OtaManifestManager.getPendingHotfixVerification(context) != null
        return lastCode < BuildConfig.VERSION_CODE || hasPendingHotfix
    }

    suspend fun runSelfTest(
        context: Context,
        trigger: String = "post_install",
        force: Boolean = false
    ): HealthPassport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!force && !shouldRunAutomaticForCurrentVersion(appCtx)) {
            val cached = getLastSummary(appCtx).ifBlank { "6/6 систем OK" }
            return@withContext HealthPassport(emptyList(), 6, 0, 0, cached, false, "")
        }

        val checks = listOf(
            checkNetworkAndDns(appCtx),
            checkApkInstallerDryRun(appCtx),
            checkVoicePipelineReadiness(appCtx),
            checkHomeAndAccessibility(appCtx),
            checkCinemaAggregators(appCtx),
            checkMediaAndDisplay(appCtx)
        )

        val passport = evaluateHealthPassport(checks)
        prefs.edit()
            .putInt(KEY_LAST_SELFTEST_CODE, BuildConfig.VERSION_CODE)
            .putString(KEY_LAST_SUMMARY, passport.summaryBadge)
            .apply()

        val checksBrief = checks.joinToString(" | ") { "${it.id}=${it.status.name}(${it.detail})" }
        Log.i(TAG, "[$trigger] ${passport.summaryBadge} :: $checksBrief")
        DiagnosticsReporter.breadcrumb(TAG, "[$trigger] ${passport.summaryBadge}")

        // 1. Проверяем, ожидал ли целевой device_hotfix подтверждения `fix_verified`
        val pendingHotfix = OtaManifestManager.getPendingHotfixVerification(appCtx)
        if (pendingHotfix != null) {
            val satisfied = isHotfixProbeSatisfied(pendingHotfix.verifyProbe, passport)
            OtaManifestManager.clearPendingHotfixVerification(appCtx)
            if (satisfied) {
                DiagnosticsReporter.recordNonFatal(
                    category = "hotfix_verified",
                    code = "fix_verified_${pendingHotfix.hotfixId}",
                    message = "[${Build.MODEL} / API ${Build.VERSION.SDK_INT}] Хотфикс ${pendingHotfix.hotfixId} (${pendingHotfix.targetTag}) подтверждён самопроверкой (${passport.summaryBadge})",
                    extra = mapOf(
                        "hotfix_id" to pendingHotfix.hotfixId,
                        "hotfix_tag" to pendingHotfix.targetTag,
                        "verify_probe" to pendingHotfix.verifyProbe.ifBlank { "all" },
                        "checks" to checksBrief
                    )
                )
            }
        }

        // 2. Отправляем отчёт в облако ТОЛЬКО если выявлен реальный критический FAIL
        if (passport.shouldReportAnomaly) {
            val failedDetails = checks.filter { it.status == CheckStatus.FAIL }
                .joinToString("; ") { "${it.title}: ${it.detail}" }
            DiagnosticsReporter.recordBehavioralAnomaly(
                code = passport.primaryFailureCode,
                expectedOutcome = "После установки/обновления все ключевые подсистемы New Smart должны пройти самопроверку без критических сбоев",
                actualOutcome = "[${Build.MODEL} / API ${Build.VERSION.SDK_INT}] $failedDetails",
                extra = mapOf(
                    "selftest_trigger" to trigger,
                    "selftest_summary" to passport.summaryBadge,
                    "selftest_checks" to checksBrief
                )
            )
        }

        passport
    }

    private fun checkNetworkAndDns(ctx: Context): SelfTestCheck {
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val net = cm?.activeNetwork
            val caps = if (net != null) cm.getNetworkCapabilities(net) else null
            val hasInt = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val hasVal = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val dnsOk = if (hasInt) {
                runCatching { InetAddress.getByName("api.github.com").hostAddress?.isNotBlank() == true }.getOrDefault(false)
            } else {
                false
            }
            when {
                hasInt && hasVal && dnsOk -> SelfTestCheck("network", "Сеть и DNS", CheckStatus.PASS, "online+validated+dns")
                hasInt && dnsOk -> SelfTestCheck("network", "Сеть и DNS", CheckStatus.PASS, "online+dns")
                hasInt -> SelfTestCheck("network", "Сеть и DNS", CheckStatus.WARN, "wifi_connected_no_dns")
                else -> SelfTestCheck("network", "Сеть и DNS", CheckStatus.WARN, "offline_at_selftest")
            }
        }.getOrElse {
            SelfTestCheck("network", "Сеть и DNS", CheckStatus.WARN, "check_err")
        }
    }

    private fun checkApkInstallerDryRun(ctx: Context): SelfTestCheck {
        var tempFile: File? = null
        return try {
            val freeMb = runCatching {
                val stat = StatFs(ctx.filesDir.absolutePath)
                (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
            }.getOrDefault(512L)

            val canInstallUnknown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { ctx.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
            } else {
                true
            }

            // Безопасная эмуляция FileProvider + резолв системного установщика APK без показа окон
            val probeDir = File(ctx.cacheDir, "apks").apply { mkdirs() }
            tempFile = File(probeDir, "selftest_probe.apk").apply { writeBytes(ByteArray(32)) }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", tempFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val installerResolved = ctx.packageManager.resolveActivity(installIntent, 0) != null

            val adbEnabled = runCatching {
                Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
            }.getOrDefault(false)
            val localAdbOpen = if (adbEnabled) {
                runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress("127.0.0.1", 5555), 500)
                        true
                    }
                }.getOrDefault(false)
            } else {
                false
            }

            val detail = "free=${freeMb}MB,fp=$installerResolved,unk=$canInstallUnknown,adb=$localAdbOpen"
            when {
                !installerResolved && !localAdbOpen ->
                    SelfTestCheck("apk_installer", "Установщик APK", CheckStatus.FAIL, detail)
                freeMb < 80L ->
                    SelfTestCheck("apk_installer", "Установщик APK", CheckStatus.FAIL, detail)
                !canInstallUnknown && !localAdbOpen ->
                    SelfTestCheck("apk_installer", "Установщик APK", CheckStatus.WARN, detail)
                else ->
                    SelfTestCheck("apk_installer", "Установщик APK", CheckStatus.PASS, detail)
            }
        } catch (e: Exception) {
            SelfTestCheck("apk_installer", "Установщик APK", CheckStatus.FAIL, "dryrun_err:${e.javaClass.simpleName}")
        } finally {
            runCatching { tempFile?.delete() }
        }
    }

    private fun checkVoicePipelineReadiness(ctx: Context): SelfTestCheck {
        return runCatching {
            val recAvail = SpeechRecognizer.isRecognitionAvailable(ctx)
            val intentResolved = ctx.packageManager.resolveActivity(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
                0
            ) != null
            val hasPerm = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val micInputs = runCatching {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && am != null) {
                    am.getDevices(AudioManager.GET_DEVICES_INPUTS).size
                } else {
                    1
                }
            }.getOrDefault(0)

            val accOn = VoiceButtonService.isServiceEnabledInSystem(ctx)
            val detail = "rec=$recAvail,intent=$intentResolved,perm=$hasPerm,mics=$micInputs,acc=$accOn"
            when {
                !recAvail && !intentResolved ->
                    SelfTestCheck("voice", "Голосовой ввод", CheckStatus.FAIL, detail)
                !hasPerm ->
                    SelfTestCheck("voice", "Голосовой ввод", CheckStatus.WARN, detail)
                else ->
                    SelfTestCheck("voice", "Голосовой ввод", CheckStatus.PASS, detail)
            }
        }.getOrElse {
            SelfTestCheck("voice", "Голосовой ввод", CheckStatus.WARN, "check_err")
        }
    }

    private fun checkHomeAndAccessibility(ctx: Context): SelfTestCheck {
        return runCatching {
            val hi = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val homePkg = ctx.packageManager.resolveActivity(hi, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName.orEmpty()
            val accOn = VoiceButtonService.isServiceEnabledInSystem(ctx)
            val detail = "home=$homePkg,acc=$accOn"
            when {
                homePkg.contains("setupwraith", ignoreCase = true) ->
                    SelfTestCheck("home_launcher", "Главный экран", CheckStatus.FAIL, detail)
                homePkg == ctx.packageName || accOn ->
                    SelfTestCheck("home_launcher", "Главный экран", CheckStatus.PASS, detail)
                else ->
                    SelfTestCheck("home_launcher", "Главный экран", CheckStatus.WARN, detail)
            }
        }.getOrElse {
            SelfTestCheck("home_launcher", "Главный экран", CheckStatus.WARN, "check_err")
        }
    }

    private fun checkCinemaAggregators(ctx: Context): SelfTestCheck {
        return runCatching {
            val known = listOf(
                "top.rootu.lampa", "ru.yourok.lampa", "com.lampa.app",
                "com.liskovsoft.smarttubetv.beta", "com.teamsmart.videomanager.tv",
                "com.swiftsoft.viewbox", "com.hd.videobox", "com.lazycatsoftware.lmd"
            )
            val pm = ctx.packageManager
            val found = known.count { pkg ->
                runCatching { pm.getLaunchIntentForPackage(pkg) != null || pm.getLeanbackLaunchIntentForPackage(pkg) != null }
                    .getOrDefault(false)
            }
            if (found > 0) {
                SelfTestCheck("cinemas", "Кинотеатры", CheckStatus.PASS, "installed=$found")
            } else {
                SelfTestCheck("cinemas", "Кинотеатры", CheckStatus.WARN, "none_installed")
            }
        }.getOrElse {
            SelfTestCheck("cinemas", "Кинотеатры", CheckStatus.WARN, "check_err")
        }
    }

    private fun checkMediaAndDisplay(ctx: Context): SelfTestCheck {
        return runCatching {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val modesCount = dm?.displays?.firstOrNull()?.supportedModes?.size ?: 0
            val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            val hasAvc = codecs.any { !it.isEncoder && it.supportedTypes.any { t -> t.equals("video/avc", true) } }
            val hasHevc = codecs.any { !it.isEncoder && it.supportedTypes.any { t -> t.equals("video/hevc", true) } }
            val detail = "modes=$modesCount,avc=$hasAvc,hevc=$hasHevc"
            if (hasAvc) {
                SelfTestCheck("media_display", "Видео и AFR", CheckStatus.PASS, detail)
            } else {
                SelfTestCheck("media_display", "Видео и AFR", CheckStatus.FAIL, detail)
            }
        }.getOrElse {
            SelfTestCheck("media_display", "Видео и AFR", CheckStatus.WARN, "check_err")
        }
    }
}
