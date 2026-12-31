package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты строгой изоляции device-specific исправлений.
 * Гарантируют, что квирк для одного проблемного устройства НЕ активируется на других исправных устройствах.
 */
class DeviceQuirksTest {

    companion object {
        val XIAOMI_TV_STICK_4K = DeviceIdentity(
            manufacturer = "Xiaomi",
            model = "MiTV-AYFR0",
            device = "soul",
            apiLevel = 30,
            osKind = TvOsKind.ANDROID_TV
        )
        val XIAOMI_MI_BOX_4 = DeviceIdentity(
            manufacturer = "Xiaomi",
            model = "MIBOX4",
            device = "oneday",
            apiLevel = 28,
            osKind = TvOsKind.ANDROID_TV
        )
        val XIAOMI_MI_BOX_3 = DeviceIdentity(
            manufacturer = "Xiaomi",
            model = "MIBOX3",
            device = "once",
            apiLevel = 28,
            osKind = TvOsKind.ANDROID_TV
        )
        val XIAOMI_MI_BOX_S_2ND = DeviceIdentity(
            manufacturer = "Xiaomi",
            model = "MiTV-AFKR0",
            device = "jaws",
            apiLevel = 30,
            osKind = TvOsKind.GOOGLE_TV
        )
        val XIAOMI_TV_HYPEROS_14 = DeviceIdentity(
            manufacturer = "Xiaomi",
            model = "MiTV-MZTU0",
            device = "taro",
            apiLevel = 34,
            osKind = TvOsKind.GOOGLE_TV
        )
        val GENERIC_HEALTHY_SONY = DeviceIdentity(
            manufacturer = "Sony",
            model = "BRAVIA 4K VH2",
            device = "bravia",
            apiLevel = 31,
            osKind = TvOsKind.GOOGLE_TV
        )
        val TCL_55C645 = DeviceIdentity(
            manufacturer = "TCL",
            model = "TCL 55C645",
            device = "beyondtv",
            apiLevel = 30,
            osKind = TvOsKind.GOOGLE_TV
        )
        val TCL_ANDROID_TV_28 = DeviceIdentity(
            manufacturer = "TCL",
            model = "TCL 32F6",
            device = "tcl_beyond",
            apiLevel = 28,
            osKind = TvOsKind.ANDROID_TV
        )
        val W2_SLIMBOX_11 = DeviceIdentity(
            manufacturer = "Google",
            model = "W2",
            device = "p281",
            apiLevel = 30,
            osKind = TvOsKind.ANDROID_TV
        )
        val XIAOMI_TV_A2_L50M7_EAEU = DeviceIdentity(
            manufacturer = "Xiaomi",
            model = "L50M7-EAEU",
            device = "yoda",
            apiLevel = 30,
            osKind = TvOsKind.ANDROID_TV
        )
    }

    @Test
    fun emptyMatcher_neverMatchesAnyDevice() {
        val empty = DeviceMatcher()
        assertFalse(empty.matches(XIAOMI_TV_STICK_4K))
        assertFalse(empty.matches(XIAOMI_MI_BOX_4))
        assertFalse(empty.matches(XIAOMI_MI_BOX_S_2ND))
        assertFalse(empty.matches(XIAOMI_TV_HYPEROS_14))
        assertFalse(empty.matches(GENERIC_HEALTHY_SONY))
    }

    @Test
    fun setupWraithQuirk_activatesOnlyOnMiBoxS2ndGenGoogleTv11() {
        assertTrue(DeviceQuirks.resolve(XIAOMI_MI_BOX_S_2ND).disableSetupWraithOnHomePin)
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_STICK_4K).disableSetupWraithOnHomePin)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_4).disableSetupWraithOnHomePin)
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_HYPEROS_14).disableSetupWraithOnHomePin)
        assertFalse(DeviceQuirks.resolve(GENERIC_HEALTHY_SONY).disableSetupWraithOnHomePin)
    }

    @Test
    fun hyperOsMicReleaseDelay_activatesOnlyOnXiaomiHyperOsAndroid13Plus() {
        assertEquals(380L, DeviceQuirks.resolve(XIAOMI_TV_HYPEROS_14).katnissReleaseDelayMs)
        assertEquals(280L, DeviceQuirks.resolve(XIAOMI_TV_STICK_4K).katnissReleaseDelayMs)
        assertEquals(280L, DeviceQuirks.resolve(XIAOMI_MI_BOX_4).katnissReleaseDelayMs)
        assertEquals(280L, DeviceQuirks.resolve(XIAOMI_MI_BOX_S_2ND).katnissReleaseDelayMs)
        assertEquals(280L, DeviceQuirks.resolve(GENERIC_HEALTHY_SONY).katnissReleaseDelayMs)
    }

    @Test
    fun legacyMiBoxVolumeQuirk_activatesOnlyOnMiBox3And4() {
        assertTrue(DeviceQuirks.resolve(XIAOMI_MI_BOX_3).forceStreamMusicVolumeAdjust)
        assertTrue(DeviceQuirks.resolve(XIAOMI_MI_BOX_4).forceStreamMusicVolumeAdjust)
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_STICK_4K).forceStreamMusicVolumeAdjust)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_S_2ND).forceStreamMusicVolumeAdjust)
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_HYPEROS_14).forceStreamMusicVolumeAdjust)
        assertFalse(DeviceQuirks.resolve(GENERIC_HEALTHY_SONY).forceStreamMusicVolumeAdjust)
    }

    @Test
    fun miStick4kGlobalKeysQuirk_activatesOnlyOnXiaomiTvStick4k() {
        assertTrue(DeviceQuirks.resolve(XIAOMI_TV_STICK_4K).interceptBrandedGlobalKeyApps)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_3).interceptBrandedGlobalKeyApps)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_4).interceptBrandedGlobalKeyApps)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_S_2ND).interceptBrandedGlobalKeyApps)
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_HYPEROS_14).interceptBrandedGlobalKeyApps)
        assertFalse(DeviceQuirks.resolve(GENERIC_HEALTHY_SONY).interceptBrandedGlobalKeyApps)
    }

    @Test
    fun miStick4kBleMicRecoveryQuirk_activatesOnlyOnXiaomiTvStick4k() {
        val stick = DeviceQuirks.resolve(XIAOMI_TV_STICK_4K)
        assertEquals(520L, stick.bleRemotePostKatnissDelayMs)
        assertTrue(stick.retryZeroAudioBleMicOnce)
        assertFalse(stick.preferIntentSpeechForBleRemote)

        for (other in listOf(XIAOMI_MI_BOX_3, XIAOMI_MI_BOX_4, XIAOMI_MI_BOX_S_2ND, XIAOMI_TV_HYPEROS_14, GENERIC_HEALTHY_SONY)) {
            val profile = DeviceQuirks.resolve(other)
            assertEquals("bleRemotePostKatnissDelayMs must stay 340ms on ${other.model}", 340L, profile.bleRemotePostKatnissDelayMs)
            assertFalse("retryZeroAudioBleMicOnce must be false on ${other.model}", profile.retryZeroAudioBleMicOnce)
            assertFalse("preferIntentSpeechForBleRemote must be false on ${other.model}", profile.preferIntentSpeechForBleRemote)
        }
    }

    @Test
    fun hyperOsTvPanelPowerAndVoiceQuirks_activateOnlyOnXiaomiHyperOsAndroid13Plus() {
        val mztu0 = DeviceQuirks.resolve(XIAOMI_TV_HYPEROS_14)
        assertTrue(mztu0.disableAutoPowerOffOnTvPanel)
        assertFalse(mztu0.preferIntentSpeechOnHyperOsTv)

        for (other in listOf(XIAOMI_TV_STICK_4K, XIAOMI_MI_BOX_3, XIAOMI_MI_BOX_4, XIAOMI_MI_BOX_S_2ND, GENERIC_HEALTHY_SONY)) {
            val profile = DeviceQuirks.resolve(other)
            assertFalse("disableAutoPowerOffOnTvPanel must be false on ${other.model}", profile.disableAutoPowerOffOnTvPanel)
            assertFalse("preferIntentSpeechOnHyperOsTv must be false on ${other.model}", profile.preferIntentSpeechOnHyperOsTv)
        }
    }

    @Test
    fun afkrAndMiBox3RemotePassthrough_activatesOnlyOnTargetBoxes() {
        assertTrue(DeviceQuirks.resolve(XIAOMI_MI_BOX_S_2ND).bypassAccessibilityKeyFilterForRemote)
        assertTrue(DeviceQuirks.resolve(XIAOMI_MI_BOX_3).bypassAccessibilityKeyFilterForRemote)

        for (other in listOf(XIAOMI_TV_STICK_4K, XIAOMI_MI_BOX_4, XIAOMI_TV_HYPEROS_14, GENERIC_HEALTHY_SONY)) {
            assertFalse(
                "bypassAccessibilityKeyFilterForRemote must be false on ${other.model}",
                DeviceQuirks.resolve(other).bypassAccessibilityKeyFilterForRemote
            )
        }
    }

    @Test
    fun tclGtvAudioFocusRecoveryQuirk_activatesOnlyOnTclGoogleTvApi30Plus() {
        assertTrue(DeviceQuirks.resolve(TCL_55C645).recoverAudioFocusAndBackoffInIptv)
        assertFalse(DeviceQuirks.resolve(TCL_ANDROID_TV_28).recoverAudioFocusAndBackoffInIptv)
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_STICK_4K).recoverAudioFocusAndBackoffInIptv)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_4).recoverAudioFocusAndBackoffInIptv)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_3).recoverAudioFocusAndBackoffInIptv)
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_S_2ND).recoverAudioFocusAndBackoffInIptv)
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_HYPEROS_14).recoverAudioFocusAndBackoffInIptv)
        assertFalse(DeviceQuirks.resolve(GENERIC_HEALTHY_SONY).recoverAudioFocusAndBackoffInIptv)
    }

    @Test
    fun w2SlimboxFastMicQuirk_activatesOnlyOnW2p281() {
        val w2 = DeviceQuirks.resolve(W2_SLIMBOX_11)
        assertTrue(w2.fastDirectSpeechStart)
        assertEquals(120L, w2.katnissReleaseDelayMs)

        for (other in listOf(
            XIAOMI_TV_STICK_4K,
            XIAOMI_MI_BOX_4,
            XIAOMI_MI_BOX_3,
            XIAOMI_MI_BOX_S_2ND,
            XIAOMI_TV_HYPEROS_14,
            GENERIC_HEALTHY_SONY,
            TCL_55C645
        )) {
            assertFalse(
                "fastDirectSpeechStart must be false on ${other.model}",
                DeviceQuirks.resolve(other).fastDirectSpeechStart
            )
        }
    }

    @Test
    fun xiaomiTvA2L50M7EaeuQuirk_activatesOnlyOnXiaomiTvPanelsApi31OrLower() {
        val a2 = DeviceQuirks.resolve(XIAOMI_TV_A2_L50M7_EAEU)
        assertTrue(a2.hasQuirk(DeviceQuirks.QUIRK_XIAOMI_TV_A2_P1_BLE_MIC))
        assertEquals(480L, a2.bleRemotePostKatnissDelayMs)
        assertEquals(340L, a2.katnissReleaseDelayMs)
        assertTrue(a2.retryZeroAudioBleMicOnce)
        assertTrue(a2.disableAutoPowerOffOnTvPanel)
        assertFalse(a2.preferIntentSpeechForBleRemote)

        for (other in listOf(
            XIAOMI_TV_STICK_4K,
            XIAOMI_MI_BOX_4,
            XIAOMI_MI_BOX_3,
            XIAOMI_MI_BOX_S_2ND,
            XIAOMI_TV_HYPEROS_14,
            GENERIC_HEALTHY_SONY,
            TCL_55C645,
            W2_SLIMBOX_11
        )) {
            assertFalse(
                "QUIRK_XIAOMI_TV_A2_P1_BLE_MIC must not activate on ${other.model}",
                DeviceQuirks.resolve(other).hasQuirk(DeviceQuirks.QUIRK_XIAOMI_TV_A2_P1_BLE_MIC)
            )
        }
    }

    @Test
    fun xiaomiHyperOsWifiQuirk_activatesOnlyOnRiverApi34() {
        assertTrue(DeviceQuirks.resolve(XIAOMI_TV_HYPEROS_14).hasQuirk(DeviceQuirks.QUIRK_XIAOMI_HYPEROS_WIFI_RECONNECT))
        assertFalse(DeviceQuirks.resolve(XIAOMI_TV_STICK_4K).hasQuirk(DeviceQuirks.QUIRK_XIAOMI_HYPEROS_WIFI_RECONNECT))
        assertFalse(DeviceQuirks.resolve(XIAOMI_MI_BOX_S_2ND).hasQuirk(DeviceQuirks.QUIRK_XIAOMI_HYPEROS_WIFI_RECONNECT))
    }

    @Test
    fun healthyReferenceDevices_haveZeroUnexpectedQuirks() {
        assertTrue(DeviceQuirks.resolve(GENERIC_HEALTHY_SONY).activeQuirkIds.isEmpty())
    }
}
