package com.example.smarttvtuner

import com.example.smarttvtuner.model.ShelfType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopPersonalizationTest {

    @Test
    fun tileSizeMode_fromId_handlesUnknownAndCase() {
        assertEquals(TileSizeMode.COMPACT, TileSizeMode.fromId("COMPACT"))
        assertEquals(TileSizeMode.LARGE, TileSizeMode.fromId(" large "))
        assertEquals(TileSizeMode.STANDARD, TileSizeMode.fromId("unknown"))
        assertEquals(TileSizeMode.STANDARD, TileSizeMode.fromId(null))
    }

    @Test
    fun visibleLowerShelves_linksFocusChainCleanlyWhenShelvesDisabled() {
        val cfg = DesktopPersonalizationConfig(
            showRecommendationsShelf = false,
            showHistoryShelf = true,
            showContinueWatchingShelf = false,
            showMediaShelf = true
        )
        assertEquals(listOf(ShelfType.HISTORY, ShelfType.MEDIA, ShelfType.ALL), cfg.visibleLowerShelves())
        assertEquals(ShelfType.HISTORY, cfg.firstLowerShelf())
        assertNull(cfg.previousLowerShelf(ShelfType.HISTORY))
        assertEquals(ShelfType.MEDIA, cfg.nextLowerShelf(ShelfType.HISTORY))
        assertEquals(ShelfType.HISTORY, cfg.previousLowerShelf(ShelfType.MEDIA))
        assertEquals(ShelfType.ALL, cfg.nextLowerShelf(ShelfType.MEDIA))
        assertEquals(ShelfType.MEDIA, cfg.previousLowerShelf(ShelfType.ALL))
        assertNull(cfg.nextLowerShelf(ShelfType.ALL))
    }

    @Test
    fun visibleLowerShelves_alwaysKeepsAllAppsEvenIfAllOptionalShelvesHidden() {
        val cfg = DesktopPersonalizationConfig(
            showRecommendationsShelf = false,
            showHistoryShelf = false,
            showContinueWatchingShelf = false,
            showMediaShelf = false
        )
        assertEquals(listOf(ShelfType.ALL), cfg.visibleLowerShelves())
        assertEquals(ShelfType.ALL, cfg.firstLowerShelf())
        assertNull(cfg.previousLowerShelf(ShelfType.ALL))
        assertNull(cfg.nextLowerShelf(ShelfType.ALL))
    }

    @Test
    fun compactStringRoundTrip_preservesAllFieldsAndHiddenPackages() {
        val original = DesktopPersonalizationConfig(
            tileSizeMode = TileSizeMode.LARGE,
            showRecommendationsShelf = false,
            showHistoryShelf = true,
            showContinueWatchingShelf = false,
            showMediaShelf = true,
            hiddenPackages = setOf("com.example.a", "com.example.b")
        )
        val encoded = original.encodeToString()
        val parsed = DesktopPersonalizationConfig.decodeFromString(encoded)
        assertEquals(original, parsed)
        assertEquals(DesktopPersonalizationConfig(), DesktopPersonalizationConfig.decodeFromString("broken"))
    }

    @Test
    fun filterVisibleApps_neverReturnsEmptyListIfAllHidden() {
        val apps = listOf("pkg.one", "pkg.two", "pkg.three")
        assertEquals(
            listOf("pkg.one", "pkg.three"),
            DesktopPersonalizationPolicy.filterVisibleApps(apps, setOf("pkg.two")) { it }
        )
        // Safety fallback: if all packages are in hidden set, preserve list so focus isn't lost
        assertEquals(
            apps,
            DesktopPersonalizationPolicy.filterVisibleApps(apps, apps.toSet()) { it }
        )
    }

    @Test
    fun canHidePackage_blocksHidingLastRemainingApp() {
        val all = listOf("pkg.a", "pkg.b")
        assertTrue(DesktopPersonalizationPolicy.canHidePackage("pkg.a", all, emptySet()))
        assertFalse(DesktopPersonalizationPolicy.canHidePackage("pkg.b", all, setOf("pkg.a")))
    }
}
