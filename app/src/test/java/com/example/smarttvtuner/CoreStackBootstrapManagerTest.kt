package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreStackBootstrapManagerTest {

    @Test
    fun recommendedTorrServeCacheMb_scalesByHardwareTier() {
        assertEquals(24, CoreStackBootstrapManager.recommendedTorrServeCacheMb(HardwareTier.LOW_RAM))
        assertEquals(32, CoreStackBootstrapManager.recommendedTorrServeCacheMb(HardwareTier.MID_RANGE))
        assertEquals(64, CoreStackBootstrapManager.recommendedTorrServeCacheMb(HardwareTier.HIGH_END))
    }

    @Test
    fun buildTorrServeSettingsPayload_usesSafeRamOnlyLimits() {
        val lowPayload = CoreStackBootstrapManager.buildTorrServeSettingsPayload(HardwareTier.LOW_RAM)
        assertTrue(lowPayload.contains("\"CacheSize\":25165824"))
        assertTrue(lowPayload.contains("\"PreloadCache\":20"))
        assertTrue(lowPayload.contains("\"UseDisk\":false"))

        val midPayload = CoreStackBootstrapManager.buildTorrServeSettingsPayload(HardwareTier.MID_RANGE)
        assertTrue(midPayload.contains("\"CacheSize\":33554432"))
        assertTrue(midPayload.contains("\"PreloadCache\":25"))

        val highPayload = CoreStackBootstrapManager.buildTorrServeSettingsPayload(HardwareTier.HIGH_END)
        assertTrue(highPayload.contains("\"CacheSize\":67108864"))
    }

    @Test
    fun ensureLampaStorageTorrServeUrl_fillsEmptySelfClosingTagAndAddsUseLink() {
        val raw = """
            <?xml version="1.0" encoding="utf-8" standalone="yes"?>
            <map>
                <string name="language">ru</string>
                <string name="torrserver_url" />
            </map>
        """.trimIndent()

        val patched = CoreStackBootstrapManager.ensureLampaStorageTorrServeUrl(raw)
        assertTrue(patched.contains("""<string name="torrserver_url">http://127.0.0.1:8090</string>"""))
        assertTrue(patched.contains("""<string name="torrserver_use_link">one</string>"""))
    }

    @Test
    fun ensureLampaStorageTorrServeUrl_preservesExistingCustomServerUrl() {
        val raw = """
            <map>
                <string name="torrserver_url">http://192.168.1.50:8090</string>
                <string name="torrserver_use_link">two</string>
            </map>
        """.trimIndent()

        val patched = CoreStackBootstrapManager.ensureLampaStorageTorrServeUrl(raw)
        assertTrue(patched.contains("""<string name="torrserver_url">http://192.168.1.50:8090</string>"""))
        assertTrue(patched.contains("""<string name="torrserver_use_link">two</string>"""))
    }

    @Test
    fun mergeVoiceAccessibilityService_preservesOtherServicesAndDeduplicates() {
        val shortComp = "com.example.smarttvtuner/.VoiceButtonService"
        val fullComp = "com.example.smarttvtuner/com.example.smarttvtuner.VoiceButtonService"

        assertEquals(
            shortComp,
            CoreStackBootstrapManager.mergeVoiceAccessibilityService("null", shortComp, fullComp)
        )
        assertEquals(
            "$shortComp:dev.vodik7.tvquickactions/.MyAccessibilityService",
            CoreStackBootstrapManager.mergeVoiceAccessibilityService(
                "dev.vodik7.tvquickactions/.MyAccessibilityService:$fullComp",
                shortComp,
                fullComp
            )
        )
    }

    @Test
    fun computeCoreStackStatus_countsAllFourCoreComponentsAccurately() {
        val empty = CoreStackBootstrapManager.computeCoreStackStatus(emptySet(), HardwareTier.LOW_RAM)
        assertEquals(1, empty.readyCount) // Встроенное IPTV всегда готово
        assertEquals(3, empty.missingCount)
        assertFalse(empty.isComplete)
        assertEquals("Готово 1 из 4", empty.summaryBadge)

        val full = CoreStackBootstrapManager.computeCoreStackStatus(
            setOf("top.rootu.lampa", "ru.yourok.torrserve", "org.smarttube.stable"),
            HardwareTier.MID_RANGE,
            torrServeTuned = true
        )
        assertEquals(4, full.readyCount)
        assertEquals(0, full.missingCount)
        assertTrue(full.isComplete)
        assertTrue(full.torrServeTuned)
        assertEquals(32, full.recommendedTorrServeCacheMb)
        assertEquals("База готова (4/4)", full.summaryBadge)
    }
}
