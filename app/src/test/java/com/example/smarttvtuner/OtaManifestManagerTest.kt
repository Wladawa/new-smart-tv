package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaManifestManagerTest {

    private val miBox3 = DeviceIdentity("Xiaomi", "MIBOX3", "once", 28, TvOsKind.ANDROID_TV)
    private val stick4k = DeviceIdentity("Xiaomi", "MiTV-AYFR0", "soul", 30, TvOsKind.ANDROID_TV)
    private val miBox4 = DeviceIdentity("Xiaomi", "MIBOX4", "oneday", 28, TvOsKind.ANDROID_TV)
    private val xiaomiTv = DeviceIdentity("Xiaomi", "MiTV-MZTU0", "mztu", 34, TvOsKind.GOOGLE_TV)
    private val genericTv = DeviceIdentity("Sony", "BRAVIA 4K", "bra4", 31, TvOsKind.GOOGLE_TV)

    private val sampleManifestJson = """
        {
          "schema": 1,
          "updated_utc": "2026-12-20T22:00:00Z",
          "stable": {
            "tag": "v1.9.1",
            "versionCode": 26,
            "apkUrl": "https://github.com/Wladawa/new-smart-tv/releases/download/v1.9.1/New_Smart.apk",
            "notes": "- **Стабильный релиз**: общие улучшения."
          },
          "device_hotfixes": [
            {
              "id": "hotfix_mibox3_wifi_v192",
              "enabled": true,
              "matchers": [
                { "manufacturerContains": "Xiaomi", "modelContains": "MIBOX3", "maxApi": 29 },
                { "manufacturerContains": "Xiaomi", "deviceExact": "once", "maxApi": 29 }
              ],
              "tag": "v1.9.2-mibox3",
              "versionCode": 27,
              "apkUrl": "https://github.com/Wladawa/new-smart-tv/releases/download/v1.9.2-mibox3/New_Smart.apk",
              "notes": "- **Точечный фикс Wi-Fi для Mi Box 3**: автоматическое переподключение после сна.",
              "verify_probe": "wifi_startup"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parseManifest_acceptsValidStableAndDeviceHotfix() {
        val manifest = OtaManifestManager.parseManifestJson(sampleManifestJson)
        assertNotNull(manifest)
        assertEquals("v1.9.1", manifest!!.stable?.tag)
        assertEquals(26, manifest.stable?.versionCode)
        assertEquals(1, manifest.deviceHotfixes.size)
        assertEquals("hotfix_mibox3_wifi_v192", manifest.deviceHotfixes[0].id)
        assertEquals("wifi_startup", manifest.deviceHotfixes[0].verifyProbe)
    }

    @Test
    fun parseManifest_rejectsUntrustedApkUrlsAndEmptyMatchers() {
        val evilJson = """
            {
              "schema": 1,
              "stable": {
                "tag": "v9.9.9",
                "versionCode": 999,
                "apkUrl": "https://evil.example.com/malware.apk"
              },
              "device_hotfixes": [
                {
                  "id": "bad_host",
                  "matchers": [ { "modelContains": "MIBOX3" } ],
                  "tag": "v1.9.9",
                  "versionCode": 99,
                  "apkUrl": "http://github.com/Wladawa/new-smart-tv/releases/download/v1/New_Smart.apk"
                },
                {
                  "id": "empty_matcher",
                  "matchers": [ {} ],
                  "tag": "v1.9.9",
                  "versionCode": 99,
                  "apkUrl": "https://github.com/Wladawa/new-smart-tv/releases/download/v1/New_Smart.apk"
                }
              ]
            }
        """.trimIndent()

        assertNull(OtaManifestManager.parseManifestJson(evilJson))
        assertFalse(OtaManifestManager.isAllowedApkUrl("https://github.com/OtherUser/other-repo/releases/download/v1/a.apk"))
        assertTrue(OtaManifestManager.isAllowedApkUrl("https://github.com/Wladawa/new-smart-tv/releases/download/v1.9.2/New_Smart.apk"))
    }

    @Test
    fun resolveBestUpdate_deliversDeviceHotfixOnlyToTargetModel() {
        val manifest = OtaManifestManager.parseManifestJson(sampleManifestJson)!!

        val forMiBox3 = OtaManifestManager.resolveBestUpdate(miBox3, 26, "1.9.1", manifest)
        assertNotNull(forMiBox3)
        assertTrue(forMiBox3!!.isDeviceHotfix)
        assertEquals("v1.9.2-mibox3", forMiBox3.tag)
        assertEquals("hotfix_mibox3_wifi_v192", forMiBox3.hotfixId)
        assertEquals("wifi_startup", forMiBox3.verifyProbe)

        // Остальные устройства на v1.9.1 (code 26) не получают чужой хотфикс!
        assertNull(OtaManifestManager.resolveBestUpdate(stick4k, 26, "1.9.1", manifest))
        assertNull(OtaManifestManager.resolveBestUpdate(miBox4, 26, "1.9.1", manifest))
        assertNull(OtaManifestManager.resolveBestUpdate(xiaomiTv, 26, "1.9.1", manifest))
        assertNull(OtaManifestManager.resolveBestUpdate(genericTv, 26, "1.9.1", manifest))
    }

    @Test
    fun resolveBestUpdate_prefersStableWhenStableSupersedesHotfix() {
        val promoted = sampleManifestJson
            .replace("\"tag\": \"v1.9.1\"", "\"tag\": \"v1.10.0\"")
            .replace("\"versionCode\": 26", "\"versionCode\": 28")
        val manifest = OtaManifestManager.parseManifestJson(promoted)!!

        val forMiBox3 = OtaManifestManager.resolveBestUpdate(miBox3, 26, "1.9.1", manifest)
        assertNotNull(forMiBox3)
        assertFalse(forMiBox3!!.isDeviceHotfix)
        assertEquals("v1.10.0", forMiBox3.tag)
        assertEquals(28, forMiBox3.versionCode)
    }

    @Test
    fun resolveBestUpdate_ignoresAlreadyInstalledHotfix() {
        val manifest = OtaManifestManager.parseManifestJson(sampleManifestJson)!!
        assertNull(OtaManifestManager.resolveBestUpdate(miBox3, 27, "1.9.2-mibox3", manifest))
    }

    @Test
    fun verifySignature_acceptsValidHmacAndRejectsTamper() {
        val secret = "ota_secret_xyz"
        val sig = OtaManifestManager.computeSignatureHex(sampleManifestJson, secret)
        val signed = sampleManifestJson.replace(
            "\"schema\": 1,",
            "\"schema\": 1,\n  \"signature\": \"$sig\","
        )
        val tampered = signed.replace("v1.9.2-mibox3", "v9.9.9-hacked")

        assertTrue(OtaManifestManager.verifySignature(signed, secret, requireSignature = true))
        assertFalse(OtaManifestManager.verifySignature(tampered, secret, requireSignature = true))
        assertFalse(OtaManifestManager.verifySignature(sampleManifestJson, secret, requireSignature = true))
    }
}
