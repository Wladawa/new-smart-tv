package com.example.smarttvtuner

import com.example.smarttvtuner.WifiStartupDiagnosticsProbe.WifiProbeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiStartupDiagnosticsProbeTest {

    @Test
    fun healthyFastReconnect_isNotReported() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 3,
            wifiState = "ENABLED",
            isWifiEnabled = true,
            supplicantState = "COMPLETED",
            hasActiveNetwork = true,
            isWifiTransport = true,
            hasInternetCap = true,
            hasValidatedCap = true,
            hasIpv4 = true,
            dnsServersCount = 1,
            settingWifiOn = 1
        )
        val verdict = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "cold_start",
            finalSnapshot = snap,
            recoveredAtSec = 3,
            dnsResolveOk = null,
            tcpReachableOk = null,
            userLeftLauncherDuringWindow = false
        )
        assertFalse(verdict.shouldReport)
    }

    @Test
    fun ethernetActive_isNotReported() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 0,
            isEthernet = true,
            hasActiveNetwork = true,
            hasInternetCap = true,
            hasValidatedCap = true
        )
        val verdict = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "boot_completed",
            finalSnapshot = snap,
            recoveredAtSec = null,
            dnsResolveOk = null,
            tcpReachableOk = null,
            userLeftLauncherDuringWindow = false
        )
        assertFalse(verdict.shouldReport)
    }

    @Test
    fun airplaneModeEnabled_isNotReported() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 30,
            settingAirplaneMode = 1,
            wifiState = "DISABLED",
            isWifiEnabled = false
        )
        val verdict = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "screen_wake",
            finalSnapshot = snap,
            recoveredAtSec = null,
            dnsResolveOk = false,
            tcpReachableOk = false,
            userLeftLauncherDuringWindow = false
        )
        assertFalse(verdict.shouldReport)
    }

    @Test
    fun radioDisabled_reportsRadioDisabled() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 30,
            wifiState = "DISABLED",
            isWifiEnabled = false,
            settingWifiOn = 0,
            settingWifiSleepPolicy = 2
        )
        val verdict = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "screen_wake",
            finalSnapshot = snap,
            recoveredAtSec = null,
            dnsResolveOk = false,
            tcpReachableOk = false,
            userLeftLauncherDuringWindow = false
        )
        assertTrue(verdict.shouldReport)
        assertEquals("wifi_startup_radio_disabled", verdict.code)
    }

    @Test
    fun supplicantStuck_reportsSupplicantStuck() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 30,
            wifiState = "ENABLED",
            isWifiEnabled = true,
            supplicantState = "DORMANT",
            hasSavedNetworkId = true,
            isDeviceIdleDoze = true,
            settingWifiOn = 1
        )
        val verdict = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "boot_completed",
            finalSnapshot = snap,
            recoveredAtSec = null,
            dnsResolveOk = false,
            tcpReachableOk = false,
            userLeftLauncherDuringWindow = false
        )
        assertTrue(verdict.shouldReport)
        assertEquals("wifi_startup_supplicant_stuck", verdict.code)
    }

    @Test
    fun connectedNoInternet_withTcpOkAndDnsFail_reportsDnsBroken() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 30,
            wifiState = "ENABLED",
            isWifiEnabled = true,
            supplicantState = "COMPLETED",
            hasActiveNetwork = true,
            isWifiTransport = true,
            hasInternetCap = true,
            hasValidatedCap = false,
            hasIpv4 = true,
            dnsServersCount = 0,
            settingWifiOn = 1
        )
        val verdict = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "cold_start",
            finalSnapshot = snap,
            recoveredAtSec = null,
            dnsResolveOk = false,
            tcpReachableOk = true,
            userLeftLauncherDuringWindow = false
        )
        assertTrue(verdict.shouldReport)
        assertEquals("wifi_startup_dns_broken", verdict.code)
    }

    @Test
    fun connectedNoInternet_withTcpFail_reportsConnectedNoInternet() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 30,
            wifiState = "ENABLED",
            isWifiEnabled = true,
            supplicantState = "COMPLETED",
            hasActiveNetwork = true,
            isWifiTransport = true,
            hasInternetCap = true,
            hasValidatedCap = false,
            hasIpv4 = true,
            dnsServersCount = 1,
            settingWifiOn = 1
        )
        val verdict = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "cold_start",
            finalSnapshot = snap,
            recoveredAtSec = null,
            dnsResolveOk = false,
            tcpReachableOk = false,
            userLeftLauncherDuringWindow = false
        )
        assertTrue(verdict.shouldReport)
        assertEquals("wifi_startup_connected_no_internet", verdict.code)
    }

    @Test
    fun slowReconnect_andManualReconnect_areDistinguished() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 22,
            wifiState = "ENABLED",
            isWifiEnabled = true,
            supplicantState = "COMPLETED",
            hasActiveNetwork = true,
            isWifiTransport = true,
            hasInternetCap = true,
            hasValidatedCap = true,
            settingWifiOn = 1
        )
        val slow = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "cold_start",
            finalSnapshot = snap,
            recoveredAtSec = 22,
            dnsResolveOk = null,
            tcpReachableOk = null,
            userLeftLauncherDuringWindow = false
        )
        assertTrue(slow.shouldReport)
        assertEquals("wifi_startup_slow_reconnect", slow.code)

        val manual = WifiStartupDiagnosticsProbe.classifyStartupOutcome(
            trigger = "cold_start",
            finalSnapshot = snap,
            recoveredAtSec = 22,
            dnsResolveOk = null,
            tcpReachableOk = null,
            userLeftLauncherDuringWindow = true
        )
        assertTrue(manual.shouldReport)
        assertEquals("wifi_startup_manual_reconnect_needed", manual.code)
    }

    @Test
    fun formatCheckpoint_andXiaomiFamilyDetection_workCorrectly() {
        val snap = WifiProbeSnapshot(
            elapsedSec = 8,
            wifiState = "ENABLED",
            isWifiEnabled = true,
            supplicantState = "DISCONNECTED",
            rssiDbm = -127,
            hasSavedNetworkId = true,
            isDeviceIdleDoze = true
        )
        val text = WifiStartupDiagnosticsProbe.formatCompactCheckpoint(snap)
        assertTrue(text.contains("t+8s"))
        assertTrue(text.contains("w=1/ENAB"))
        assertTrue(text.contains("sup=DISCON"))
        assertTrue(text.contains("DOZE"))
        assertTrue(text.contains("saved=1"))

        assertTrue(WifiStartupDiagnosticsProbe.isXiaomiFamily("Xiaomi", "MIBOX3", "once"))
        assertTrue(WifiStartupDiagnosticsProbe.isXiaomiFamily("Xiaomi", "MiTV-MZTU0", "mztu"))
        assertTrue(WifiStartupDiagnosticsProbe.isXiaomiFamily("Xiaomi", "L50MB-APEU", "unknown"))
        assertTrue(WifiStartupDiagnosticsProbe.isXiaomiFamily("Xiaomi", "MiTV-AYFR0", "soul"))
        assertTrue(WifiStartupDiagnosticsProbe.isXiaomiFamily("Xiaomi", "MIBOX4", "oneday"))
        assertFalse(WifiStartupDiagnosticsProbe.isXiaomiFamily("Samsung", "QN90B", "kant"))
        assertFalse(WifiStartupDiagnosticsProbe.isXiaomiFamily("Sony", "BRAVIA 4K UR3", "bra4"))
    }
}
