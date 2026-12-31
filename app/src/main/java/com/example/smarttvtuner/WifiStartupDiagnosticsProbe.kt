package com.example.smarttvtuner

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ВРЕМЕННЫЙ диагностический модуль v1.9.1 для выявления причин, по которым Wi-Fi
 * не переподключается автоматически после включения/пробуждения на ТВ Xiaomi и Xiaomi Mi Box 3.
 *
 * Как удалить / отключить в следующем патче (v1.9.2):
 * 1. Поставить [PROBE_ENABLED] = false (мгновенный полный kill-switch), либо удалить вызовы
 *    в SmartTvApplication, BootLaunchReceiver, MainActivity и этот файл.
 * 2. Все собранные отчёты НЕ содержат SSID, BSSID, MAC или IP-адреса (только безопасные
 *    булевы признаки и системные состояния сети/Wi-Fi).
 * 3. Если во время окна наблюдения сети нет, отчёт сохраняется в очередь DiagnosticsReporter
 *    и автоматически отправляется в Cloudflare Worker -> GitHub Issues -> Cloud AI Agent
 *    через 2.5 секунды после появления рабочего подключения.
 */
object WifiStartupDiagnosticsProbe {

    const val PROBE_ENABLED: Boolean = false

    private const val TAG = "WIFI_PROBE"
    private const val PREFS_NAME = "wifi_probe_prefs"
    private const val REPORT_COOLDOWN_MS = 6L * 60L * 60L * 1000L // 6 часов на один код проблемы
    private const val WINDOW_DEDUPE_MS = 10_000L
    private const val MAX_EVENTS_LOG = 16
    private const val DNS_TEST_HOST = "connectivitycheck.gstatic.com"
    private const val TCP_TEST_IP = "1.1.1.1"
    private const val TCP_TEST_PORT = 53
    private const val PROBE_TIMEOUT_MS = 2500

    private val CHECKPOINT_SECONDS = intArrayOf(0, 3, 8, 15, 25, 30)

    data class WifiProbeSnapshot(
        val elapsedSec: Int = 0,
        val wifiState: String = "UNKNOWN",
        val isWifiEnabled: Boolean = false,
        val supplicantState: String = "UNKNOWN",
        val rssiDbm: Int = -127,
        val linkSpeedMbps: Int = -1,
        val freqMhz: Int = -1,
        val hasSavedNetworkId: Boolean = false,
        val hasSsidPresent: Boolean = false,
        val is5GhzSupported: Boolean? = null,
        val hasActiveNetwork: Boolean = false,
        val isEthernet: Boolean = false,
        val isWifiTransport: Boolean = false,
        val hasInternetCap: Boolean = false,
        val hasValidatedCap: Boolean = false,
        val hasNotSuspendedCap: Boolean? = null,
        val allNetworksCount: Int = 0,
        val ifaceName: String = "",
        val hasIpv4: Boolean = false,
        val hasIpv6: Boolean = false,
        val dnsServersCount: Int = 0,
        val hasDefaultRoute: Boolean = false,
        val httpProxySet: Boolean = false,
        val settingWifiOn: Int = -1,
        val settingWifiSleepPolicy: Int = -1,
        val settingWifiScanAlways: Int = -1,
        val settingWifiWakeup: Int = -1,
        val settingAirplaneMode: Int = -1,
        val settingStayOnPlugged: Int = -1,
        val settingAdbEnabled: Int = -1,
        val isDeviceIdleDoze: Boolean = false,
        val isPowerSaveMode: Boolean = false,
        val isInteractive: Boolean = true,
        val uptimeSinceBootSec: Long = 0L
    ) {
        val isUsableOnline: Boolean
            get() = isEthernet || (hasActiveNetwork && hasInternetCap && hasValidatedCap)

        val isBasicOnline: Boolean
            get() = isEthernet || (hasActiveNetwork && hasInternetCap)
    }

    data class WifiProbeVerdict(
        val shouldReport: Boolean,
        val code: String,
        val summaryRu: String
    )

    fun isXiaomiFamily(manufacturer: String, model: String, device: String): Boolean {
        val mfg = manufacturer.lowercase(Locale.US)
        val mdl = model.lowercase(Locale.US)
        val dev = device.lowercase(Locale.US)
        if (mfg.contains("xiaomi") || mfg.contains("redmi") || mfg.contains("poco")) return true
        if (mdl.contains("mitv") || mdl.contains("mibox") || mdl.contains("mi box")) return true
        if (Regex("""^l(32|43|50|55|65|75)m""").containsMatchIn(mdl)) return true
        return dev in setOf("once", "oneday", "soul", "jaws", "queen", "croods", "aquaman", "matrix")
    }

    fun formatCompactCheckpoint(s: WifiProbeSnapshot): String {
        val flags = buildString {
            append("w=").append(if (s.isWifiEnabled) "1" else "0")
            append("/").append(s.wifiState.take(4))
            append(" sup=").append(s.supplicantState.take(6))
            append(" net=").append(
                when {
                    s.isEthernet -> "eth"
                    s.isWifiTransport -> "wifi"
                    s.hasActiveNetwork -> "other"
                    else -> "none"
                }
            )
            append(" int=").append(if (s.hasInternetCap) "1" else "0")
            append(" val=").append(if (s.hasValidatedCap) "1" else "0")
            append(" v4=").append(if (s.hasIpv4) "1" else "0")
            append(" dns=").append(s.dnsServersCount)
            append(" rssi=").append(s.rssiDbm)
            append(" saved=").append(if (s.hasSavedNetworkId) "1" else "0")
            if (s.isDeviceIdleDoze) append(" DOZE")
            if (s.isPowerSaveMode) append(" PS")
        }
        return "t+${s.elapsedSec}s [$flags]"
    }

    fun classifyStartupOutcome(
        trigger: String,
        finalSnapshot: WifiProbeSnapshot,
        recoveredAtSec: Int?,
        dnsResolveOk: Boolean?,
        tcpReachableOk: Boolean?,
        userLeftLauncherDuringWindow: Boolean
    ): WifiProbeVerdict {
        if (finalSnapshot.isEthernet) {
            return WifiProbeVerdict(false, "ethernet_active", "Активен Ethernet-кабель")
        }
        if (finalSnapshot.settingAirplaneMode == 1) {
            return WifiProbeVerdict(false, "airplane_mode", "Включён режим полёта")
        }
        if (recoveredAtSec != null && recoveredAtSec < 15 && !userLeftLauncherDuringWindow) {
            return WifiProbeVerdict(false, "healthy_fast_reconnect", "Wi-Fi подключился за ${recoveredAtSec} с")
        }
        if (recoveredAtSec != null) {
            return if (userLeftLauncherDuringWindow) {
                WifiProbeVerdict(
                    shouldReport = true,
                    code = "wifi_startup_manual_reconnect_needed",
                    summaryRu = "После $trigger сеть восстановилась на ${recoveredAtSec} с после выхода из лаунчера (вероятно, ручное переподключение в настройках)."
                )
            } else {
                WifiProbeVerdict(
                    shouldReport = true,
                    code = "wifi_startup_slow_reconnect",
                    summaryRu = "После $trigger Wi-Fi подключался слишком долго (${recoveredAtSec} с, supplicant=${finalSnapshot.supplicantState}, rssi=${finalSnapshot.rssiDbm})."
                )
            }
        }

        if (!finalSnapshot.isWifiEnabled ||
            finalSnapshot.settingWifiOn == 0 ||
            finalSnapshot.wifiState == "DISABLED" ||
            finalSnapshot.wifiState == "DISABLING"
        ) {
            return WifiProbeVerdict(
                shouldReport = true,
                code = "wifi_startup_radio_disabled",
                summaryRu = "После $trigger модуль Wi-Fi остался выключенным (wifiState=${finalSnapshot.wifiState}, settings.wifi_on=${finalSnapshot.settingWifiOn}, sleepPolicy=${finalSnapshot.settingWifiSleepPolicy})."
            )
        }

        if (finalSnapshot.isWifiTransport && finalSnapshot.hasInternetCap && !finalSnapshot.hasValidatedCap) {
            return if (tcpReachableOk == true && dnsResolveOk == false) {
                WifiProbeVerdict(
                    shouldReport = true,
                    code = "wifi_startup_dns_broken",
                    summaryRu = "После $trigger Wi-Fi подключён, TCP 1.1.1.1:53 доступен, но DNS не работает (dnsCount=${finalSnapshot.dnsServersCount}, ipv4=${finalSnapshot.hasIpv4})."
                )
            } else {
                WifiProbeVerdict(
                    shouldReport = true,
                    code = "wifi_startup_connected_no_internet",
                    summaryRu = "После $trigger Wi-Fi подключён без проверки интернета (validated=false, dnsOk=$dnsResolveOk, tcpOk=$tcpReachableOk, rssi=${finalSnapshot.rssiDbm})."
                )
            }
        }

        val stuckSupplicantStates = setOf(
            "DORMANT", "INACTIVE", "DISCONNECTED", "SCANNING", "INTERFACE_DISABLED"
        )
        if (finalSnapshot.supplicantState in stuckSupplicantStates) {
            return WifiProbeVerdict(
                shouldReport = true,
                code = "wifi_startup_supplicant_stuck",
                summaryRu = "После $trigger Wi-Fi застрял в состоянии ${finalSnapshot.supplicantState} (hasSavedNet=${finalSnapshot.hasSavedNetworkId}, doze=${finalSnapshot.isDeviceIdleDoze}, sleepPolicy=${finalSnapshot.settingWifiSleepPolicy})."
            )
        }

        return WifiProbeVerdict(
            shouldReport = true,
            code = "wifi_startup_offline_timeout",
            summaryRu = "После $trigger нет рабочей сети спустя 30 с (wifiState=${finalSnapshot.wifiState}, supplicant=${finalSnapshot.supplicantState}, activeNet=${finalSnapshot.hasActiveNetwork}, ipv4=${finalSnapshot.hasIpv4}, dns=${finalSnapshot.dnsServersCount})."
        )
    }

    // ==================== Runtime Observer ====================

    private val installed = AtomicBoolean(false)
    private val callbackRegistered = AtomicBoolean(false)
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val eventsLock = Any()
    private val callbackEvents = ArrayDeque<String>(MAX_EVENTS_LOG + 2)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var activeWindowJob: Job? = null

    @Volatile
    private var lastWindowStartElapsedMs: Long = 0L

    @Volatile
    private var monitoringWindowActive: Boolean = false

    @Volatile
    private var windowStartElapsedMs: Long = 0L

    @Volatile
    private var recoveredAtSecInWindow: Int? = null

    @Volatile
    private var userLeftLauncherDuringWindow: Boolean = false

    @Volatile
    private var flushDebounceJob: Job? = null

    @Volatile
    var onConnectivityChanged: (() -> Unit)? = null

    private fun isActiveFor(context: Context): Boolean {
        return RemoteQuirksManager.isProbeEnabled(
            context = context,
            probeName = "wifi_startup",
            defaultEnabled = PROBE_ENABLED
        )
    }

    fun install(context: Context) {
        if (!isActiveFor(context)) return
        val ctx = context.applicationContext
        appContext = ctx
        registerNetworkCallbackOnce(ctx)
        if (installed.compareAndSet(false, true)) {
            Log.i(TAG, "Temporary v1.9.1 Wi-Fi startup diagnostics probe installed")
            DiagnosticsReporter.breadcrumb(TAG, "Wi-Fi probe installed")
            startMonitoringWindow(ctx, "cold_start")
        }
    }

    fun onBootCompleted(context: Context) {
        if (!isActiveFor(context)) return
        install(context)
        startMonitoringWindow(context.applicationContext, "boot_completed")
    }

    fun onScreenWake(context: Context) {
        val ctx = context.applicationContext
        if (DeviceQuirks.isQuirkActive(ctx, DeviceQuirks.QUIRK_XIAOMI_HYPEROS_WIFI_RECONNECT)) {
            ioScope.launch {
                delay(2000)
                val wm = ctx.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return@launch
                val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val active = cm?.activeNetwork
                if (active == null && wm.isWifiEnabled) {
                    Log.i(TAG, "Quirk: Triggering WiFi reconnect on HyperOS wake")
                    wm.disconnect()
                    delay(500)
                    wm.reconnect()
                }
            }
        }
        if (!isActiveFor(ctx)) return
        install(ctx)
        startMonitoringWindow(ctx, "screen_wake")
    }

    fun onActivityPaused() {
        if (!PROBE_ENABLED) return
        if (monitoringWindowActive && recoveredAtSecInWindow == null) {
            userLeftLauncherDuringWindow = true
            recordCallbackEvent("activity_paused_while_offline")
        }
    }

    fun onActivityResumed() {
        if (!PROBE_ENABLED) return
        if (monitoringWindowActive) {
            recordCallbackEvent("activity_resumed")
        }
    }

    private fun recordCallbackEvent(evt: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "$ts $evt"
        synchronized(eventsLock) {
            if (callbackEvents.size >= MAX_EVENTS_LOG) {
                callbackEvents.removeFirst()
            }
            callbackEvents.addLast(line)
        }
    }

    private fun snapshotCallbackEvents(): List<String> {
        synchronized(eventsLock) {
            return callbackEvents.toList()
        }
    }

    private fun scheduleDebouncedFlush(delayMs: Long = 2_500L) {
        flushDebounceJob?.cancel()
        flushDebounceJob = ioScope.launch {
            delay(delayMs)
            DiagnosticsReporter.flushPendingReports()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerNetworkCallbackOnce(ctx: Context) {
        if (!callbackRegistered.compareAndSet(false, true)) return
        runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    recordCallbackEvent("cb:onAvailable")
                    onConnectivityChanged?.invoke()
                    scheduleDebouncedFlush()
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    val isVal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val isEth = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    if (isEth || (hasNet && isVal)) {
                        if (monitoringWindowActive && recoveredAtSecInWindow == null) {
                            val sec = ((SystemClock.elapsedRealtime() - windowStartElapsedMs) / 1000L).toInt().coerceAtLeast(0)
                            recoveredAtSecInWindow = sec
                            recordCallbackEvent("cb:usable_t+${sec}s(wifi=$isWifi,eth=$isEth)")
                        }
                        scheduleDebouncedFlush()
                    }
                    onConnectivityChanged?.invoke()
                }

                override fun onLost(network: Network) {
                    recordCallbackEvent("cb:onLost")
                    onConnectivityChanged?.invoke()
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback)
            } else {
                val req = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(req, callback)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to register NetworkCallback: ${err.message}")
            callbackRegistered.set(false)
        }
    }

    private fun startMonitoringWindow(ctx: Context, trigger: String) {
        if (!PROBE_ENABLED) return
        val nowElapsed = SystemClock.elapsedRealtime()
        if (lastWindowStartElapsedMs > 0L && (nowElapsed - lastWindowStartElapsedMs) < WINDOW_DEDUPE_MS) {
            return
        }
        lastWindowStartElapsedMs = nowElapsed
        windowStartElapsedMs = nowElapsed
        recoveredAtSecInWindow = null
        userLeftLauncherDuringWindow = false
        monitoringWindowActive = true
        activeWindowJob?.cancel()

        recordCallbackEvent("window_start:$trigger")
        activeWindowJob = ioScope.launch {
            val timeline = mutableListOf<String>()
            var lastSnapshot = WifiProbeSnapshot()
            var prevSec = 0

            try {
                for (targetSec in CHECKPOINT_SECONDS) {
                    val waitMs = (targetSec - prevSec) * 1000L
                    if (waitMs > 0L) delay(waitMs)
                    prevSec = targetSec

                    val snap = captureSnapshot(ctx, targetSec)
                    lastSnapshot = snap
                    val cp = formatCompactCheckpoint(snap)
                    timeline.add(cp)
                    Log.d(TAG, "[$trigger] $cp")

                    if (snap.isEthernet || snap.settingAirplaneMode == 1) {
                        Log.i(TAG, "[$trigger] Exiting probe early (${if (snap.isEthernet) "ethernet" else "airplane"})")
                        return@launch
                    }

                    if (snap.isUsableOnline) {
                        val recSec = recoveredAtSecInWindow ?: targetSec
                        recoveredAtSecInWindow = recSec
                        val verdict = classifyStartupOutcome(
                            trigger = trigger,
                            finalSnapshot = snap,
                            recoveredAtSec = recSec,
                            dnsResolveOk = null,
                            tcpReachableOk = null,
                            userLeftLauncherDuringWindow = userLeftLauncherDuringWindow
                        )
                        if (verdict.shouldReport) {
                            submitReport(ctx, trigger, snap, verdict, timeline, null, null, recSec)
                        } else {
                            Log.i(TAG, "[$trigger] Healthy fast Wi-Fi reconnect (${recSec}s) — no report")
                        }
                        return@launch
                    }
                }

                // Спустя 30 с сеть всё ещё нерабочая — выполняем лёгкие DNS/TCP проверки
                val finalSnap = lastSnapshot
                val canProbeNet = finalSnap.isWifiTransport || finalSnap.hasActiveNetwork
                val dnsOk = if (canProbeNet) probeDnsResolve() else false
                val tcpOk = if (canProbeNet) probeTcpReachable() else false

                val verdict = classifyStartupOutcome(
                    trigger = trigger,
                    finalSnapshot = finalSnap,
                    recoveredAtSec = recoveredAtSecInWindow,
                    dnsResolveOk = dnsOk,
                    tcpReachableOk = tcpOk,
                    userLeftLauncherDuringWindow = userLeftLauncherDuringWindow
                )
                if (verdict.shouldReport) {
                    submitReport(ctx, trigger, finalSnap, verdict, timeline, dnsOk, tcpOk, recoveredAtSecInWindow)
                }
            } finally {
                monitoringWindowActive = false
            }
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun captureSnapshot(ctx: Context, elapsedSec: Int): WifiProbeSnapshot {
        var wifiState = "UNAVAILABLE"
        var isWifiEnabled = false
        var supplicantState = "UNKNOWN"
        var rssiDbm = -127
        var linkSpeedMbps = -1
        var freqMhz = -1
        var hasSavedNetId = false
        var hasSsid = false
        var is5Ghz: Boolean? = null

        runCatching {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null) {
                isWifiEnabled = wm.isWifiEnabled
                wifiState = when (wm.wifiState) {
                    WifiManager.WIFI_STATE_ENABLED -> "ENABLED"
                    WifiManager.WIFI_STATE_DISABLED -> "DISABLED"
                    WifiManager.WIFI_STATE_ENABLING -> "ENABLING"
                    WifiManager.WIFI_STATE_DISABLING -> "DISABLING"
                    else -> "UNKNOWN"
                }
                is5Ghz = wm.is5GHzBandSupported
                val info = wm.connectionInfo
                if (info != null) {
                    supplicantState = info.supplicantState?.name ?: "UNKNOWN"
                    rssiDbm = info.rssi
                    linkSpeedMbps = info.linkSpeed
                    freqMhz = info.frequency
                    hasSavedNetId = info.networkId >= 0
                    val rawSsid = info.ssid.orEmpty()
                    hasSsid = rawSsid.isNotBlank() &&
                        rawSsid != "<unknown ssid>" &&
                        rawSsid != "\"<unknown ssid>\""
                }
            }
        }

        var hasActiveNet = false
        var isEthernet = false
        var isWifiTransport = false
        var hasInternet = false
        var hasValidated = false
        var hasNotSuspended: Boolean? = null
        var allNetworksCount = 0
        var ifaceName = ""
        var hasIpv4 = false
        var hasIpv6 = false
        var dnsCount = 0
        var hasDefaultRoute = false
        var httpProxySet = false

        runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                allNetworksCount = runCatching { cm.allNetworks.size }.getOrDefault(0)
                val activeNet = cm.activeNetwork
                hasActiveNet = activeNet != null
                if (activeNet != null) {
                    val caps = cm.getNetworkCapabilities(activeNet)
                    if (caps != null) {
                        isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                        isWifiTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        hasValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            hasNotSuspended = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
                        }
                    }
                    val lp = cm.getLinkProperties(activeNet)
                    if (lp != null) {
                        ifaceName = lp.interfaceName.orEmpty().take(24)
                        hasIpv4 = lp.linkAddresses.any { it.address is java.net.Inet4Address }
                        hasIpv6 = lp.linkAddresses.any { it.address is java.net.Inet6Address }
                        dnsCount = lp.dnsServers.size
                        hasDefaultRoute = lp.routes.any { it.isDefaultRoute }
                        httpProxySet = lp.httpProxy != null
                    }
                }
            }
        }

        val cr = ctx.contentResolver
        val settingWifiOn = readGlobalInt(cr, Settings.Global.WIFI_ON)
        val settingSleepPolicy = readGlobalInt(cr, Settings.Global.WIFI_SLEEP_POLICY)
        val settingScanAlways = readGlobalInt(cr, "wifi_scan_always_enabled")
        val settingWifiWakeup = readGlobalInt(cr, "wifi_wakeup_enabled")
        val settingAirplane = readGlobalInt(cr, Settings.Global.AIRPLANE_MODE_ON)
        val settingStayOn = readGlobalInt(cr, Settings.Global.STAY_ON_WHILE_PLUGGED_IN)
        val settingAdb = readGlobalInt(cr, Settings.Global.ADB_ENABLED)

        var doze = false
        var powerSave = false
        var interactive = true
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) {
                doze = pm.isDeviceIdleMode
                powerSave = pm.isPowerSaveMode
                interactive = pm.isInteractive
            }
        }

        return WifiProbeSnapshot(
            elapsedSec = elapsedSec,
            wifiState = wifiState,
            isWifiEnabled = isWifiEnabled,
            supplicantState = supplicantState,
            rssiDbm = rssiDbm,
            linkSpeedMbps = linkSpeedMbps,
            freqMhz = freqMhz,
            hasSavedNetworkId = hasSavedNetId,
            hasSsidPresent = hasSsid,
            is5GhzSupported = is5Ghz,
            hasActiveNetwork = hasActiveNet,
            isEthernet = isEthernet,
            isWifiTransport = isWifiTransport,
            hasInternetCap = hasInternet,
            hasValidatedCap = hasValidated,
            hasNotSuspendedCap = hasNotSuspended,
            allNetworksCount = allNetworksCount,
            ifaceName = ifaceName,
            hasIpv4 = hasIpv4,
            hasIpv6 = hasIpv6,
            dnsServersCount = dnsCount,
            hasDefaultRoute = hasDefaultRoute,
            httpProxySet = httpProxySet,
            settingWifiOn = settingWifiOn,
            settingWifiSleepPolicy = settingSleepPolicy,
            settingWifiScanAlways = settingScanAlways,
            settingWifiWakeup = settingWifiWakeup,
            settingAirplaneMode = settingAirplane,
            settingStayOnPlugged = settingStayOn,
            settingAdbEnabled = settingAdb,
            isDeviceIdleDoze = doze,
            isPowerSaveMode = powerSave,
            isInteractive = interactive,
            uptimeSinceBootSec = SystemClock.elapsedRealtime() / 1000L
        )
    }

    private fun readGlobalInt(cr: android.content.ContentResolver, name: String): Int {
        return runCatching { Settings.Global.getInt(cr, name, -1) }.getOrDefault(-1)
    }

    private fun probeDnsResolve(): Boolean {
        return runCatching {
            val addr = InetAddress.getByName(DNS_TEST_HOST)
            addr.hostAddress?.isNotBlank() == true
        }.getOrDefault(false)
    }

    private fun probeTcpReachable(): Boolean {
        var socket: Socket? = null
        return try {
            socket = Socket()
            socket.connect(InetSocketAddress(TCP_TEST_IP, TCP_TEST_PORT), PROBE_TIMEOUT_MS)
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun allowLocalCooldown(ctx: Context, code: String): Boolean {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "last_$code"
        val now = System.currentTimeMillis()
        val prev = prefs.getLong(key, 0L)
        if (prev > 0L && (now - prev) < REPORT_COOLDOWN_MS) return false
        prefs.edit().putLong(key, now).apply()
        return true
    }

    private fun submitReport(
        ctx: Context,
        trigger: String,
        snap: WifiProbeSnapshot,
        verdict: WifiProbeVerdict,
        timeline: List<String>,
        dnsOk: Boolean?,
        tcpOk: Boolean?,
        recoveredAtSec: Int?
    ) {
        if (!allowLocalCooldown(ctx, verdict.code)) {
            Log.i(TAG, "[$trigger] Suppressed ${verdict.code} by 6h cooldown")
            return
        }
        val xiaomiFlag = isXiaomiFamily(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty(), Build.DEVICE.orEmpty())
        val extra = linkedMapOf(
            "probe_version" to "v1.9.1_temp",
            "trigger" to trigger,
            "is_xiaomi_family" to xiaomiFlag.toString(),
            "uptime_since_boot_sec" to snap.uptimeSinceBootSec.toString(),
            "wifi_state" to snap.wifiState,
            "is_wifi_enabled" to snap.isWifiEnabled.toString(),
            "supplicant_state" to snap.supplicantState,
            "rssi_dbm" to snap.rssiDbm.toString(),
            "link_speed_mbps" to snap.linkSpeedMbps.toString(),
            "freq_mhz" to snap.freqMhz.toString(),
            "has_saved_net_id" to snap.hasSavedNetworkId.toString(),
            "has_ssid" to snap.hasSsidPresent.toString(),
            "is_5ghz_supported" to (snap.is5GhzSupported?.toString() ?: "unknown"),
            "active_network" to snap.hasActiveNetwork.toString(),
            "wifi_transport" to snap.isWifiTransport.toString(),
            "cap_internet" to snap.hasInternetCap.toString(),
            "cap_validated" to snap.hasValidatedCap.toString(),
            "cap_not_suspended" to (snap.hasNotSuspendedCap?.toString() ?: "unknown"),
            "all_networks_count" to snap.allNetworksCount.toString(),
            "iface_name" to snap.ifaceName.ifBlank { "none" },
            "has_ipv4" to snap.hasIpv4.toString(),
            "has_ipv6" to snap.hasIpv6.toString(),
            "dns_count" to snap.dnsServersCount.toString(),
            "default_route" to snap.hasDefaultRoute.toString(),
            "http_proxy" to snap.httpProxySet.toString(),
            "setting_wifi_on" to snap.settingWifiOn.toString(),
            "setting_wifi_sleep_policy" to snap.settingWifiSleepPolicy.toString(),
            "setting_wifi_scan_always" to snap.settingWifiScanAlways.toString(),
            "setting_wifi_wakeup" to snap.settingWifiWakeup.toString(),
            "setting_stay_on_plugged" to snap.settingStayOnPlugged.toString(),
            "setting_adb_enabled" to snap.settingAdbEnabled.toString(),
            "doze_idle" to snap.isDeviceIdleDoze.toString(),
            "power_save" to snap.isPowerSaveMode.toString(),
            "interactive" to snap.isInteractive.toString(),
            "dns_probe_ok" to (dnsOk?.toString() ?: "skipped"),
            "tcp_1111_53_ok" to (tcpOk?.toString() ?: "skipped"),
            "user_left_launcher" to userLeftLauncherDuringWindow.toString(),
            "recovered_after_sec" to (recoveredAtSec?.toString() ?: "never_30s"),
            "timeline" to timeline.joinToString(" | "),
            "callback_events" to snapshotCallbackEvents().joinToString(" | "),
            "cloud_agent_instructions" to "Temporary v1.9.1 probe WifiStartupDiagnosticsProbe.kt. Fix root cause for this device model/API via DeviceQuirks.kt + DeviceQuirksTest.kt (ACCESS_WIFI_STATE and CHANGE_WIFI_STATE are already declared in AndroidManifest.xml), and disable temporary probe (set WifiStartupDiagnosticsProbe.PROBE_ENABLED = false) in the same fix patch."
        )
        Log.w(TAG, "[$trigger] Recording Wi-Fi startup anomaly: ${verdict.code} — ${verdict.summaryRu}")
        DiagnosticsReporter.recordBehavioralAnomaly(
            code = verdict.code,
            expectedOutcome = "После включения/пробуждения ТВ сеть Wi-Fi должна автоматически подключаться с доступом в интернет в течение 15 сек",
            actualOutcome = "[${Build.MODEL} / API ${Build.VERSION.SDK_INT}] ${verdict.summaryRu}",
            extra = extra
        )
    }
}
