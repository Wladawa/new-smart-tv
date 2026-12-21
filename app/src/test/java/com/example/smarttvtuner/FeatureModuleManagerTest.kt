package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureModuleManagerTest {

    @Test
    fun allowedPackUrlOnlyAcceptsOfficialGithubRepo() {
        assertTrue(
            FeatureModuleManager.isAllowedPackUrl(
                "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/feature_packs/extra_wallpapers_pack.json"
            )
        )
        assertFalse(FeatureModuleManager.isAllowedPackUrl("https://evil.example.com/pack.json"))
        assertFalse(FeatureModuleManager.isAllowedPackUrl("http://raw.githubusercontent.com/Wladawa/new-smart-tv/main/a.json"))
    }

    @Test
    fun parseFeaturePacksManifestFiltersUntrustedUrlsAndParsesValidPacks() {
        val json = """
            {
              "schema_version": 1,
              "packs": [
                {
                  "id": "extra_wallpapers",
                  "title": "Доп. обои",
                  "description": "Подборка 4K фонов",
                  "kind": "wallpaper_pack",
                  "version": 2,
                  "size_kb": 18,
                  "download_url": "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/feature_packs/extra_wallpapers.json"
                },
                {
                  "id": "malicious_pack",
                  "title": "Bad",
                  "description": "Untrusted host",
                  "download_url": "https://attacker.tld/bad.json"
                }
              ]
            }
        """.trimIndent()

        val packs = FeatureModuleManager.parseFeaturePacksManifest(json)
        assertEquals(1, packs.size)
        assertEquals("extra_wallpapers", packs[0].id)
        assertEquals("Доп. обои", packs[0].title)
        assertEquals(2, packs[0].version)
        assertEquals(18, packs[0].sizeKb)
    }

    @Test
    fun findIdleModulesToPurgeSelectsDisabledAndStaleModulesOnly() {
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 100L * dayMs
        val states = listOf(
            // Активный, использовался вчера -> НЕ трогать
            FeatureModuleState(FeatureModuleId.IPTV, enabled = true, lastUsedAtMs = now - 1 * dayMs, cacheBytes = 500_000L, isIdleStale = false),
            // Активный, но не открывался 15 дней -> ОЧИСТИТЬ
            FeatureModuleState(FeatureModuleId.LAMPA_RECS, enabled = true, lastUsedAtMs = now - 15 * dayMs, cacheBytes = 2_000_000L, isIdleStale = true),
            // Выключенный с остаточным кэшем -> ОЧИСТИТЬ
            FeatureModuleState(FeatureModuleId.LIVE_WALLPAPERS, enabled = false, lastUsedAtMs = now - 2 * dayMs, cacheBytes = 1_200_000L, isIdleStale = true),
            // Выключенный без кэша -> пропустить (0 байт)
            FeatureModuleState(FeatureModuleId.WEB_REMOTE, enabled = false, lastUsedAtMs = 0L, cacheBytes = 0L, isIdleStale = true)
        )

        val toPurge = FeatureModuleManager.findIdleModulesToPurge(states, nowMs = now, idleDays = 14)
        assertEquals(listOf(FeatureModuleId.LAMPA_RECS, FeatureModuleId.LIVE_WALLPAPERS), toPurge)
    }

    @Test
    fun formatBytesShortFormatsKbAndMbCleanly() {
        assertEquals("0 КБ", FeatureModuleManager.formatBytesShort(0L))
        assertEquals("1 КБ", FeatureModuleManager.formatBytesShort(512L))
        assertEquals("256 КБ", FeatureModuleManager.formatBytesShort(256L * 1024L))
        assertEquals("2.5 МБ", FeatureModuleManager.formatBytesShort((2.5 * 1024 * 1024).toLong()))
    }
}
