package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteQuirksManagerTest {

    private val miBox3 = DeviceIdentity("Xiaomi", "MIBOX3", "once", 28, TvOsKind.ANDROID_TV)
    private val stick4k = DeviceIdentity("Xiaomi", "MiTV-AYFR0", "soul", 30, TvOsKind.ANDROID_TV)
    private val miBox4 = DeviceIdentity("Xiaomi", "MIBOX4", "oneday", 28, TvOsKind.ANDROID_TV)
    private val genericTv = DeviceIdentity("Sony", "BRAVIA 4K", "bra4", 31, TvOsKind.GOOGLE_TV)

    @Test
    fun parseConfigJson_ignoresEmptyWildcardMatchersAndClampsDelay() {
        val json = """
            {
              "schema": 1,
              "revision": 7,
              "updated_utc": "2026-12-20T21:45:00Z",
              "overrides": [
                {
                  "id": "unsafe_empty_matcher",
                  "matchers": [ {} ],
                  "quirks": { "disableAutoPowerOffOnTvPanel": true }
                },
                {
                  "id": "mibox3_tuning",
                  "matchers": [
                    { "manufacturerContains": "Xiaomi", "modelContains": "MIBOX3", "maxApi": 29 }
                  ],
                  "quirks": {
                    "katnissReleaseDelayMs": 99999,
                    "bypassAccessibilityKeyFilterForRemote": true
                  },
                  "probes": {
                    "wifi_startup": true,
                    "install": false
                  }
                }
              ]
            }
        """.trimIndent()

        val cfg = RemoteQuirksManager.parseConfigJson(json)
        assertNotNull(cfg)
        assertEquals(7, cfg!!.revision)
        assertEquals(1, cfg.overrides.size)
        assertEquals("mibox3_tuning", cfg.overrides[0].id)
        assertEquals(1200L, cfg.overrides[0].katnissReleaseDelayMs)
    }

    @Test
    fun applyOverrides_isolatesToTargetDeviceOnly() {
        val json = """
            {
              "schema": 1,
              "revision": 2,
              "updated_utc": "2026-12-20T21:45:00Z",
              "overrides": [
                {
                  "id": "mibox3_voice_delay",
                  "matchers": [
                    { "manufacturerContains": "Xiaomi", "deviceExact": "once", "maxApi": 29 }
                  ],
                  "quirks": {
                    "katnissReleaseDelayMs": 450,
                    "recoverAudioFocusAndBackoffInIptv": true
                  }
                }
              ]
            }
        """.trimIndent()

        val cfg = RemoteQuirksManager.parseConfigJson(json)!!
        val miBox3Merged = RemoteQuirksManager.applyOverrides(DeviceQuirks.resolve(miBox3), miBox3, cfg)
        val stickMerged = RemoteQuirksManager.applyOverrides(DeviceQuirks.resolve(stick4k), stick4k, cfg)
        val miBox4Merged = RemoteQuirksManager.applyOverrides(DeviceQuirks.resolve(miBox4), miBox4, cfg)
        val genericMerged = RemoteQuirksManager.applyOverrides(DeviceQuirks.resolve(genericTv), genericTv, cfg)

        assertEquals(450L, miBox3Merged.katnissReleaseDelayMs)
        assertTrue(miBox3Merged.recoverAudioFocusAndBackoffInIptv)
        assertTrue(miBox3Merged.hasQuirk("remote:mibox3_voice_delay"))

        assertEquals(280L, stickMerged.katnissReleaseDelayMs)
        assertFalse(stickMerged.recoverAudioFocusAndBackoffInIptv)
        assertFalse(miBox4Merged.hasQuirk("remote:mibox3_voice_delay"))
        assertFalse(genericMerged.hasQuirk("remote:mibox3_voice_delay"))
    }

    @Test
    fun resolveProbeFlags_togglesProbesPerModel() {
        val json = """
            {
              "schema": 1,
              "revision": 3,
              "overrides": [
                {
                  "id": "mibox3_wifi_on",
                  "matchers": [ { "modelContains": "MIBOX3", "maxApi": 29 } ],
                  "probes": { "wifi_startup": true, "voice_onboarding": true }
                },
                {
                  "id": "stick_wifi_off",
                  "matchers": [ { "deviceExact": "soul" } ],
                  "probes": { "wifi_startup": false }
                }
              ]
            }
        """.trimIndent()

        val cfg = RemoteQuirksManager.parseConfigJson(json)!!
        val miBox3Flags = RemoteQuirksManager.resolveProbeFlags(miBox3, cfg)
        val stickFlags = RemoteQuirksManager.resolveProbeFlags(stick4k, cfg)
        val genericFlags = RemoteQuirksManager.resolveProbeFlags(genericTv, cfg)

        assertEquals(true, miBox3Flags.wifiStartupProbe)
        assertEquals(true, miBox3Flags.voiceOnboardingProbe)
        assertEquals(false, stickFlags.wifiStartupProbe)
        assertNull(genericFlags.wifiStartupProbe)
    }

    @Test
    fun verifySignature_acceptsValidHmacAndRejectsTamperedJson() {
        val secret = "test_secret_12345"
        val unsigned = """
            {
              "schema": 1,
              "revision": 4,
              "updated_utc": "2026-12-20T21:45:00Z",
              "overrides": []
            }
        """.trimIndent()
        val sig = RemoteQuirksManager.computeSignatureHex(unsigned, secret)
        val signed = """
            {
              "schema": 1,
              "revision": 4,
              "updated_utc": "2026-12-20T21:45:00Z",
              "signature": "$sig",
              "overrides": []
            }
        """.trimIndent()
        val tampered = signed.replace("\"revision\": 4", "\"revision\": 9")

        assertTrue(RemoteQuirksManager.verifySignature(signed, secret, requireSignature = true))
        assertFalse(RemoteQuirksManager.verifySignature(tampered, secret, requireSignature = true))
        assertFalse(RemoteQuirksManager.verifySignature(unsigned, secret, requireSignature = true))
    }
}
