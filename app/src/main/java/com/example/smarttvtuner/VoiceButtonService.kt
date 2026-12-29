package com.example.smarttvtuner

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

class VoiceButtonService : AccessibilityService() {

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        const val KEY_HOME_OVERRIDE_ENABLED = "home_override_enabled"
        private const val KEY_BYPASS_STOCK_UNTIL_MS = "bypass_stock_home_until_ms"
        const val EXTRA_REMOTE_ACTION = "extra_remote_action"

        @Volatile
        private var katnissSpeechBypassUntilElapsedMs: Long = 0L

        @Volatile
        private var directSpeechActive: Boolean = false

        @Volatile
        private var intentSpeechFallbackActive: Boolean = false

        @Volatile
        private var mainActivityResumed: Boolean = false

        @Volatile
        private var foregroundVoiceTrigger: (() -> Unit)? = null

        @Volatile
        private var foregroundRemoteActionHandler: ((String) -> Unit)? = null

        @Volatile
        private var keyCaptureListener: ((Int) -> Unit)? = null

        @Volatile
        private var explicitLaunchPkg: String? = null

        @Volatile
        private var explicitLaunchUntilElapsedMs: Long = 0L

        @Volatile
        private var instanceRef: WeakReference<VoiceButtonService>? = null

        fun allowKatnissSpeechTemporarily(durationMs: Long = 15_000L) {
            katnissSpeechBypassUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
        }

        /**
         * Отмечает намеренный запуск системного ACTION_RECOGNIZE_SPEECH (только для HyperOS TV квирка
         * или при отсутствии RECORD_AUDIO). Только в этом режиме окну Katniss разрешено оставаться на экране.
         */
        fun setIntentSpeechActive(active: Boolean) {
            intentSpeechFallbackActive = active
            val now = SystemClock.elapsedRealtime()
            katnissSpeechBypassUntilElapsedMs = if (active) {
                maxOf(katnissSpeechBypassUntilElapsedMs, now + 25_000L)
            } else {
                0L
            }
        }

        /**
         * Отмечает работу встроенного SpeechRecognizer внутри New Smart.
         * Прямой SpeechRecognizer работает через фоновый сервис и НЕ требует окна Google Assistant:
         * поэтому bypass для окна Katniss НЕ выставляем (иначе при повторном запросе проскакивает Google Assistant!).
         */
        fun setDirectSpeechActive(active: Boolean) {
            directSpeechActive = active
            if (!active && !intentSpeechFallbackActive) {
                katnissSpeechBypassUntilElapsedMs = 0L
            }
        }

        fun setMainActivityForeground(
            resumed: Boolean,
            onVoiceTrigger: (() -> Unit)? = null,
            onRemoteAction: ((String) -> Unit)? = null
        ) {
            mainActivityResumed = resumed
            foregroundVoiceTrigger = if (resumed) onVoiceTrigger else null
            foregroundRemoteActionHandler = if (resumed) onRemoteAction else null
        }

        fun setKeyCaptureListener(listener: ((Int) -> Unit)?) {
            keyCaptureListener = listener
        }

        /**
         * Помечает намеренный запуск приложения пользователем с плитки New Smart,
         * чтобы перехватчик брендовых кнопок пульта (Netflix/Prime/PatchWall) не закрывал его.
         */
        fun allowExplicitPackageLaunch(packageName: String, durationMs: Long = 8_000L) {
            explicitLaunchPkg = packageName.trim()
            explicitLaunchUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
        }

        fun performBackAction(): Boolean {
            val svc = instanceRef?.get() ?: return false
            return runCatching { svc.performGlobalAction(GLOBAL_ACTION_BACK) }.getOrDefault(false)
        }

        fun performHomeAction(context: Context): Boolean {
            val homeIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_HOME)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            return runCatching { context.startActivity(homeIntent); true }.getOrDefault(false)
        }

        fun performLockScreenAction(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            val svc = instanceRef?.get() ?: return false
            return runCatching { svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
        }

        /**
         * Известные системные домашние экраны Google TV / Android TV / Xiaomi TV (включая L50MB-APEU и MiTV-MZTU0).
         */
        val KNOWN_STOCK_HOME_PACKAGES: Set<String> = setOf(
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.google.android.tungsten.setupwraith",
            "com.mitv.tvhome.atv",
            "com.mitv.tvhome.mitvplus",
            "com.mitv.tvhome",
            "com.xiaomi.tv.launcher",
            "com.xiaomi.mitv.tvhome",
            "com.xiaomi.tv.home"
        )

        /**
         * Критические пакеты, которые НИКОГДА нельзя перехватывать поверх (настройки, диалоги, установщик, Xiaomi HyperOS UI).
         */
        private val NEVER_HIJACK_PACKAGES: Set<String> = setOf(
            "com.android.tv.settings",
            "com.android.settings",
            "com.android.systemui",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.xiaomi.gtv.settings",
            "com.droidlogic.googletv.settings",
            "com.xiaomi.tvqs.overseas",
            "com.xiaomi.tv.settings",
            "com.mitv.settings",
            "com.xiaomi.mitv.tvsetting",
            "com.xiaomi.tv.tvplayer",
            "com.google.android.tv",
            "com.android.tv",
            "com.tcl.tv",
            "com.tcl.livetv",
            "com.sony.dtv.tvx",
            "org.droidtv.playtv",
            "com.hisense.tv.livetv",
            "com.jamdeo.tv.livetv",
            "com.mediatek.wwtv.tvcenter",
            "com.droidlogic.droidtv",
            "com.realtek.tv",
            "com.xiaomi.mitv.systemui",
            "com.google.android.inputmethod.latin",
            "com.google.android.tts"
        )

        private val ASSISTANT_HIJACK_PACKAGES: Set<String> = setOf(
            "com.google.android.katniss",
            "com.google.android.googlequicksearchbox",
            "com.ugoos.suggestions"
        )

        fun isHomeOverrideEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_HOME_OVERRIDE_ENABLED, true)
        }

        fun setHomeOverrideEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HOME_OVERRIDE_ENABLED, enabled)
                .apply()
        }

        fun allowStockHomeTemporarily(context: Context, durationMs: Long = 60_000L) {
            val until = System.currentTimeMillis() + durationMs
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_BYPASS_STOCK_UNTIL_MS, until)
                .apply()
        }

        fun clearStockHomeBypass(context: Context) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_BYPASS_STOCK_UNTIL_MS)
                .apply()
        }

        fun isServiceEnabledInSystem(context: Context): Boolean {
            val enabled = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull().orEmpty()
            val full = "${context.packageName}/${VoiceButtonService::class.java.name}"
            val shortName = "${context.packageName}/.VoiceButtonService"
            return enabled.split(":").any { entry ->
                entry.equals(full, ignoreCase = true) || entry.equals(shortName, ignoreCase = true)
            }
        }
    }

    private val servicePrefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var cachedStockHomePackages: Set<String> = KNOWN_STOCK_HOME_PACKAGES
    private var lastHomeRedirectElapsedMs: Long = 0L
    private var homeRedirectBurstCount: Int = 0
    private var homeRedirectBurstStartMs: Long = 0L
    private var lastVoiceRedirectElapsedMs: Long = 0L
    private var lastKatnissDismissElapsedMs: Long = 0L
    private var lastRemoteActionElapsedMs: Long = 0L
    private var serviceConnectedElapsedMs: Long = 0L
    private var lastSettingsWindowElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        runCatching {
            instanceRef = WeakReference(this)
            serviceConnectedElapsedMs = SystemClock.elapsedRealtime()
            lastSettingsWindowElapsedMs = serviceConnectedElapsedMs
            refreshDynamicHomePackages()
            RemoteButtonManager.ensureLoaded(this)
            // Изолированный квирк для Xiaomi MiTV-AFKR0 (jaws) и Mi Box 3 (once):
            // убираем FLAG_REQUEST_FILTER_KEY_EVENTS из живой службы, чтобы аппаратные кнопки
            // Volume +/- и Power пульта Xiaomi RC не проходили через AccessibilityInputFilter.
            // Перехват микрофона (katniss) и возврата на штатный экран продолжает работать через onAccessibilityEvent.
            if (DeviceQuirks.resolve(this).bypassAccessibilityKeyFilterForRemote) {
                runCatching {
                    val info = serviceInfo
                    if (info != null && (info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) != 0) {
                        info.flags = info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
                        serviceInfo = info
                        DiagnosticsReporter.breadcrumb("ACC", "Cleared FLAG_REQUEST_FILTER_KEY_EVENTS via DeviceQuirk")
                    }
                }
            }
            DiagnosticsReporter.breadcrumb("ACC", "VoiceButtonService connected")
        }.onFailure { err ->
            DiagnosticsReporter.recordNonFatal("accessibility", "service_connect_error", "onServiceConnected failed", err)
        }
    }

    override fun onDestroy() {
        instanceRef = null
        super.onDestroy()
    }

    private fun refreshDynamicHomePackages() {
        val discovered = mutableSetOf<String>()
        discovered.addAll(KNOWN_STOCK_HOME_PACKAGES)
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
            }
            val activities = packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            for (info in activities) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg != packageName && pkg !in NEVER_HIJACK_PACKAGES) {
                    discovered.add(pkg)
                }
            }
        }
        cachedStockHomePackages = discovered
    }

    private fun isStockBypassActive(): Boolean {
        val until = servicePrefs.getLong(KEY_BYPASS_STOCK_UNTIL_MS, 0L)
        return System.currentTimeMillis() < until
    }

    private fun startActivitySafe(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // На Android 14+ (Xiaomi HyperOS MiTV-MZTU0) обычный startActivity() из фоновой службы
            // молча блокируется BAL без исключения — используем PendingIntent с MODE_BACKGROUND_ACTIVITY_START_ALLOWED.
            val piOk = runCatching {
                val opts = ActivityOptions.makeBasic().apply {
                    pendingIntentBackgroundActivityStartMode =
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }
                val pi = PendingIntent.getActivity(
                    this,
                    (SystemClock.uptimeMillis() and 0x7FFF).toInt(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                pi.send(this, 0, null, null, null, null, opts.toBundle())
                true
            }.getOrDefault(false)
            if (piOk) return
        }
        runCatching { startActivity(intent) }
    }

    private fun launchNewSmartHome() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHomeRedirectElapsedMs < 350L) return
        lastHomeRedirectElapsedMs = now
        if (now - homeRedirectBurstStartMs > 8_000L) {
            homeRedirectBurstStartMs = now
            homeRedirectBurstCount = 1
        } else {
            homeRedirectBurstCount += 1
            if (homeRedirectBurstCount == 5) {
                DiagnosticsReporter.recordBehavioralAnomaly(
                    code = "home_redirect_loop",
                    expectedOutcome = "Однократный переход в New Smart по кнопке Домой",
                    actualOutcome = "5 подряд перехватов домашнего экрана за 8 секунд (возможен конфликт системного лаунчера/setupwraith)"
                )
            }
        }

        val homeIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_HOME)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        startActivitySafe(homeIntent)
    }

    private fun launchNewSmartVoiceAssistant(delayMs: Long = 0L) {
        val launcher = Runnable {
            // Если New Smart уже на экране (в т.ч. открыт ИИ-диалог), запускаем микрофон напрямую
            // без повторного Intent/onNewIntent — это устраняет гонку и «срабатывание через раз».
            val directTrigger = if (mainActivityResumed) foregroundVoiceTrigger else null
            if (directTrigger != null) {
                runCatching { directTrigger.invoke() }
                return@Runnable
            }
            val voiceIntent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VOICE_COMMAND
                putExtra("open_ai", true)
                putExtra("start_voice", true)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            startActivitySafe(voiceIntent)
        }
        if (delayMs > 0L) {
            mainHandler.postDelayed(launcher, delayMs)
        } else {
            mainHandler.post(launcher)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        runCatching {
            if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
            val now = SystemClock.elapsedRealtime()
            val pkg = event.packageName?.toString()?.trim().orEmpty()
            if (pkg.isEmpty()) return

            // Фиксируем активность системных настроек / диалогов, чтобы не перебивать включение службы
            if (pkg in NEVER_HIJACK_PACKAGES) {
                lastSettingsWindowElapsedMs = now
                return
            }

            if (!isHomeOverrideEnabled(this) || isStockBypassActive()) return
            if (pkg == packageName) return

            // Изолированный квирк для Xiaomi TV Stick 4K (MiTV-AYFR0 / soul):
            // системный GlobalKeyReceiver запускает Netflix/Prime/PatchWall напрямую до onKeyEvent.
            // Перехватываем их окно как в режиме захвата кнопки, так и при наличии привязки пользователя!
            if (DeviceQuirks.isQuirkActive(this, DeviceQuirks.QUIRK_XIAOMI_STICK_4K_GLOBAL_KEYS)) {
                val brandedKeyCode = RemoteButtonPolicy.keyCodeForBrandedPackage(pkg)
                if (brandedKeyCode != null) {
                    val isExplicitLaunch = explicitLaunchPkg == pkg && now < explicitLaunchUntilElapsedMs
                    val capture = keyCaptureListener
                    if (capture != null && !isExplicitLaunch) {
                        if (now - lastRemoteActionElapsedMs >= 500L) {
                            lastRemoteActionElapsedMs = now
                            DiagnosticsReporter.recordKeyTrace(brandedKeyCode, "RemoteCapture", "BrandedWindow:$pkg")
                            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
                            val returnIntent = Intent(this, MainActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                                )
                            }
                            startActivitySafe(returnIntent)
                            mainHandler.postDelayed({ runCatching { capture.invoke(brandedKeyCode) } }, 220L)
                        }
                        return
                    }
                    if (!isExplicitLaunch) {
                        val binding = RemoteButtonManager.getBinding(this, brandedKeyCode)
                        if (binding != null && now - lastRemoteActionElapsedMs >= 650L) {
                            lastRemoteActionElapsedMs = now
                            DiagnosticsReporter.recordKeyTrace(brandedKeyCode, "Global", "BrandedOverride:$pkg->${binding.actionId}")
                            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
                            mainHandler.postDelayed({ executeRemoteBinding(binding) }, 160L)
                            return
                        }
                    }
                }
            }

            // Защита 3.5 сек после включения службы в «Спец. возможностях»:
            // даём Google TV Settings спокойно сохранить тумблер без мгновенного переброса на New Smart!
            if (now - serviceConnectedElapsedMs < 3_500L) return

            // Перехват всплывающего Google Assistant (Katniss) при нажатии кнопки микрофона на пульте
            // (на Android TV 9/14 PhoneWindowManager / BLE-пульт может открыть Katniss ДО или ПАРАЛЛЕЛЬНО с onKeyEvent,
            // особенно на повторном голосовом запросе, когда Katniss уже прогрет в ОЗУ!).
            if (pkg in ASSISTANT_HIJACK_PACKAGES) {
                val eventCls = event.className?.toString().orEmpty()
                // Пропускаем VoiceInputActivity (ACTION_RECOGNIZE_SPEECH, запущенный самим New Smart для возврата текста).
                // А системный Google Assistant (VoicePlate / hyw) всегда перехватываем и закрываем!
                if (intentSpeechFallbackActive ||
                    now < katnissSpeechBypassUntilElapsedMs ||
                    eventCls.contains("VoiceInputActivity", ignoreCase = true)
                ) return
                if (now - lastSettingsWindowElapsedMs < 1_500L) return
                if (now - lastKatnissDismissElapsedMs < 450L) return
                lastKatnissDismissElapsedMs = now
                if (directSpeechActive) {
                    SelfTestEngine.recordKatnissHijackDuringVoice(pkg = pkg, duringDirectSpeech = true)
                }
                // Всегда мгновенно закрываем нежелательную полосу Google Assistant.
                runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
                // Если onKeyEvent НЕ запускал наш голосовой ввод в последние 950 мс — запускаем New Smart Voice
                // с учётом device-specific паузы освобождения BLE-пульта (850 мс на Mi Stick 4K, 340 мс по умолчанию).
                if (now - lastVoiceRedirectElapsedMs >= 950L) {
                    lastVoiceRedirectElapsedMs = now
                    val postDismissDelay = DeviceQuirks.resolve(this).bleRemotePostKatnissDelayMs
                    launchNewSmartVoiceAssistant(delayMs = postDismissDelay)
                }
                return
            }

            // Не перехватываем фоновый Google TV, если 1.5 сек назад поверх него были открыты Настройки
            if (now - lastSettingsWindowElapsedMs < 1_500L) return

            val cls = event.className?.toString().orEmpty()
            // Перехватываем только реальный экран домашнего лаунчера (не диалоги, не виджеты, не системные шторки)
            if (cls.contains("Dialog", ignoreCase = true) ||
                cls.contains("Settings", ignoreCase = true) ||
                cls.contains("InputMethod", ignoreCase = true) ||
                cls.contains("Volume", ignoreCase = true) ||
                cls.contains("Popup", ignoreCase = true) ||
                cls.contains("Toast", ignoreCase = true) ||
                cls.startsWith("android.widget.", ignoreCase = true)
            ) {
                return
            }

            if (pkg in cachedStockHomePackages) {
                launchNewSmartHome()
            }
        }
    }

    override fun onInterrupt() {
        // Не требуется
    }

    private fun executeRemoteBinding(binding: RemoteButtonBinding) {
        val actionId = binding.actionId
        DiagnosticsReporter.breadcrumb("REMOTE", "key=${binding.keyCode} -> $actionId")
        if (actionId == RemoteButtonPolicy.ACTION_LAUNCH_AI_VOICE) {
            launchNewSmartVoiceAssistant()
            return
        }
        if (actionId.startsWith(RemoteButtonPolicy.ACTION_OPEN_APP_PREFIX)) {
            val pkg = actionId.removePrefix(RemoteButtonPolicy.ACTION_OPEN_APP_PREFIX).trim()
            if (pkg.isNotEmpty()) {
                val launch = packageManager.getLeanbackLaunchIntentForPackage(pkg)
                    ?: packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    allowExplicitPackageLaunch(pkg, 8_000L)
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivitySafe(launch)
                    return
                }
            }
        }
        val fgHandler = if (mainActivityResumed) foregroundRemoteActionHandler else null
        if (fgHandler != null) {
            mainHandler.post { runCatching { fgHandler.invoke(actionId) } }
            return
        }
        val actionIntent = Intent(this, MainActivity::class.java).apply {
            action = "com.example.smarttvtuner.ACTION_REMOTE_SHORTCUT"
            putExtra(EXTRA_REMOTE_ACTION, actionId)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        startActivitySafe(actionIntent)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // Системные кнопки громкости и питания НИКОГДА не перехватываем — отдаём напрямую системе/HDMI-CEC
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE ||
            event.keyCode == KeyEvent.KEYCODE_POWER ||
            event.keyCode == KeyEvent.KEYCODE_SLEEP ||
            event.keyCode == KeyEvent.KEYCODE_WAKEUP
        ) {
            return false
        }

        // 1. Режим захвата кнопки пульта в экране «Кнопки пульта»
        val capture = keyCaptureListener
        if (capture != null && RemoteButtonPolicy.isRemappableKeyCode(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                mainHandler.post { runCatching { capture.invoke(event.keyCode) } }
            }
            return true
        }

        val isAssistKey = event.keyCode == KeyEvent.KEYCODE_ASSIST ||
            event.keyCode == KeyEvent.KEYCODE_VOICE_ASSIST ||
            event.keyCode == KeyEvent.KEYCODE_SEARCH

        if (isAssistKey) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                DiagnosticsReporter.recordKeyTrace(event.keyCode, "Global", "VoiceButtonService.assist")
                val now = SystemClock.elapsedRealtime()
                if (now - lastVoiceRedirectElapsedMs >= 550L) {
                    lastVoiceRedirectElapsedMs = now
                    launchNewSmartVoiceAssistant()
                }
            }
            // Поглощаем и ACTION_DOWN, и ACTION_UP, чтобы Xiaomi PhoneWindowManager
            // не открывал системный Google Assistant при отпускании кнопки микрофона!
            return true
        }

        if (event.keyCode == KeyEvent.KEYCODE_HOME && isHomeOverrideEnabled(this) && !isStockBypassActive()) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                launchNewSmartHome()
            }
            return true
        }

        // 2. Пользовательские переназначения кнопок пульта (Netflix, Prime, Live TV, цветные кнопки и т.д.)
        if (!isStockBypassActive() && RemoteButtonPolicy.isRemappableKeyCode(event.keyCode)) {
            val binding = RemoteButtonManager.getBinding(this, event.keyCode)
            if (binding != null) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastRemoteActionElapsedMs >= 450L) {
                        lastRemoteActionElapsedMs = now
                        executeRemoteBinding(binding)
                    }
                }
                return true
            }
        }

        return super.onKeyEvent(event)
    }
}
