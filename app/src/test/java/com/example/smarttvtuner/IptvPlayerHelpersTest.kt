package com.example.smarttvtuner

import com.example.smarttvtuner.model.IptvChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IptvPlayerHelpersTest {

    @Test
    fun keyCodeToDigitMapsStandardAndNumpadDigits() {
        assertEquals(0, IptvPlayerHelpers.keyCodeToDigit(7))
        assertEquals(9, IptvPlayerHelpers.keyCodeToDigit(16))
        assertEquals(0, IptvPlayerHelpers.keyCodeToDigit(144))
        assertEquals(5, IptvPlayerHelpers.keyCodeToDigit(149))
        assertEquals(9, IptvPlayerHelpers.keyCodeToDigit(153))
        assertNull(IptvPlayerHelpers.keyCodeToDigit(23)) // DPAD_CENTER
        assertNull(IptvPlayerHelpers.keyCodeToDigit(4))  // BACK
    }

    @Test
    fun resolveChannelIndexHandlesBounds() {
        assertEquals(0, IptvPlayerHelpers.resolveChannelIndexByNumber(50, "1"))
        assertEquals(11, IptvPlayerHelpers.resolveChannelIndexByNumber(50, "12"))
        assertEquals(49, IptvPlayerHelpers.resolveChannelIndexByNumber(50, "50"))
        assertNull(IptvPlayerHelpers.resolveChannelIndexByNumber(50, "0"))
        assertNull(IptvPlayerHelpers.resolveChannelIndexByNumber(50, "51"))
        assertNull(IptvPlayerHelpers.resolveChannelIndexByNumber(0, "1"))
    }

    @Test
    fun filterChannelsMatchesNameGroupAndNumber() {
        val list = listOf(
            IptvChannel("1", "1+1 Україна", "https://a", logoUrl = null, group = "Новини", categoryId = "ua"),
            IptvChannel("2", "Setanta Sports HD", "https://b", logoUrl = null, group = "Спорт", categoryId = "sport"),
            IptvChannel("3", "Кинохит", "https://c", logoUrl = null, group = "Кино", categoryId = "movies")
        )
        val byName = IptvPlayerHelpers.filterChannelsIndexed(list, "setanta")
        assertEquals(1, byName.size)
        assertEquals(2, byName[0].first)

        val byGroup = IptvPlayerHelpers.filterChannelsIndexed(list, "кино")
        assertEquals(1, byGroup.size)
        assertEquals("Кинохит", byGroup[0].second.name)

        val byNum = IptvPlayerHelpers.filterChannelsIndexed(list, "3")
        assertEquals(1, byNum.size)
        assertEquals("Кинохит", byNum[0].second.name)
    }

    @Test
    fun aspectModeCyclesAllFourModes() {
        assertEquals(IptvAspectMode.FILL_16_9, IptvAspectMode.FIT.next())
        assertEquals(IptvAspectMode.ZOOM_CINEMA, IptvAspectMode.FILL_16_9.next())
        assertEquals(IptvAspectMode.RATIO_4_3, IptvAspectMode.ZOOM_CINEMA.next())
        assertEquals(IptvAspectMode.FIT, IptvAspectMode.RATIO_4_3.next())
    }

    @Test
    fun formatTrackLabelProducesReadableRussianNames() {
        assertEquals("Русский 5.1", IptvPlayerHelpers.formatTrackLabel("ru", null, 6, 1))
        assertEquals("Українська 2.0", IptvPlayerHelpers.formatTrackLabel("uk", "", 2, 1))
        assertEquals("Дорожка #2", IptvPlayerHelpers.formatTrackLabel("und", null, 0, 2))
    }

    @Test
    fun computeReconnectBackoffMsHandlesAttemptLimitsAndLowRam() {
        assertEquals(1000L, IptvPlayerHelpers.computeReconnectBackoffMs(0, false))
        assertEquals(1500L, IptvPlayerHelpers.computeReconnectBackoffMs(-1, true))
        assertEquals(1000L, IptvPlayerHelpers.computeReconnectBackoffMs(1, false))
        assertEquals(2000L, IptvPlayerHelpers.computeReconnectBackoffMs(2, false))
        assertEquals(4000L, IptvPlayerHelpers.computeReconnectBackoffMs(3, false))
        assertEquals(1500L, IptvPlayerHelpers.computeReconnectBackoffMs(1, true))
        assertEquals(3000L, IptvPlayerHelpers.computeReconnectBackoffMs(2, true))
        assertEquals(15_000L, IptvPlayerHelpers.computeReconnectBackoffMs(10, false))
    }

    @Test
    fun shouldResetAudioFocusOnChannelSwitchChecksQuirkAndConsecutiveErrors() {
        assertTrue(IptvPlayerHelpers.shouldResetAudioFocusOnChannelSwitch(true, 1))
        assertTrue(IptvPlayerHelpers.shouldResetAudioFocusOnChannelSwitch(true, 3))
        assertFalse(IptvPlayerHelpers.shouldResetAudioFocusOnChannelSwitch(false, 1))
        assertFalse(IptvPlayerHelpers.shouldResetAudioFocusOnChannelSwitch(true, 0))
    }

    @Test
    fun isRussianChannelBlocksRussianStreamsAndPreservesUkrainianAndWorld() {
        // Блокируются российские каналы по домену, tvg-id, группе, категории и названию
        assertTrue(IptvPlayerHelpers.isRussianChannel("Первый канал", "https://cdn.example.com/1tv.m3u8"))
        assertTrue(IptvPlayerHelpers.isRussianChannel("Россия 24", "https://stream.smotrim.ru/live.m3u8"))
        assertTrue(IptvPlayerHelpers.isRussianChannel("News HD", "https://example.net/live.m3u8", tvgId = "NTV.ru"))
        assertTrue(IptvPlayerHelpers.isRussianChannel("RT News", "https://rt-glb.rttv.com/live/rtnews/playlist.m3u8"))
        assertTrue(IptvPlayerHelpers.isRussianChannel("Any", "https://cdn.example.com/ch.m3u8", group = "Russia News"))
        assertTrue(IptvPlayerHelpers.isRussianChannel("Any", "https://cdn.example.com/ch.m3u8", categoryId = "rus"))
        assertTrue(IptvPlayerHelpers.isRussianChannel("ТНТ HD", "https://cdn.example.com/tnt.m3u8"))
        assertTrue(IptvPlayerHelpers.isRussianChannel("Матч ТВ", "https://cdn.example.com/match.m3u8"))

        // Украинские и мировые каналы НЕ затрагиваются
        assertFalse(IptvPlayerHelpers.isRussianChannel("1+1 Україна", "https://stream.1plus1.ua/live.m3u8", group = "Ukraine", tvgId = "1plus1.ua", categoryId = "ua"))
        assertFalse(IptvPlayerHelpers.isRussianChannel("ICTV", "https://cdn.starlight.media/ictv.m3u8", group = "General", tvgId = "ICTV.ua", categoryId = "ua"))
        assertFalse(IptvPlayerHelpers.isRussianChannel("Euronews", "https://euronews.com/live.m3u8", group = "News", tvgId = "Euronews.fr", categoryId = "news"))
        assertFalse(IptvPlayerHelpers.isRussianChannel("Setanta Sports", "https://setanta.com/stream.m3u8", group = "Sports", categoryId = "sports"))
        assertFalse(IptvPlayerHelpers.isRussianChannel("Cartoon Network", "https://cdn.world.tv/cn.m3u8", group = "Kids", categoryId = "kids"))
    }

    @Test
    fun stepCategoryIndexWrapsAndSkipsEmptyFavoritesInFullscreen() {
        val cats = listOf("favorites", "ua", "movies", "sports")
        assertEquals(2, IptvPlayerHelpers.stepCategoryIndex(cats, "ua", +1))
        assertEquals(0, IptvPlayerHelpers.stepCategoryIndex(cats, "ua", -1))
        assertEquals(3, IptvPlayerHelpers.stepCategoryIndex(cats, "ua", -1, skipFavoritesIfEmpty = true, favoritesEmpty = true))
        assertEquals(1, IptvPlayerHelpers.stepCategoryIndex(cats, "sports", +1, skipFavoritesIfEmpty = true, favoritesEmpty = true))
        assertEquals(0, IptvPlayerHelpers.stepCategoryIndex(cats, "sports", +1, skipFavoritesIfEmpty = true, favoritesEmpty = false))
    }
}
