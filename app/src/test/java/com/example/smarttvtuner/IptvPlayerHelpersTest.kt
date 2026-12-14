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
}
