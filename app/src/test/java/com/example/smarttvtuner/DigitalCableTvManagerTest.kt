package com.example.smarttvtuner

import android.media.tv.TvInputInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitalCableTvManagerTest {

    @Test
    fun classifyTvInputType_identifiesHardwareTunerAndHdmi() {
        val (tunerLabel, isTuner) = DigitalCableTvManager.classifyTvInputType(TvInputInfo.TYPE_TUNER)
        assertTrue(isTuner)
        assertTrue(tunerLabel.contains("DVB-C"))

        val (hdmiLabel, isHdmiTuner) = DigitalCableTvManager.classifyTvInputType(TvInputInfo.TYPE_HDMI)
        assertFalse(isHdmiTuner)
        assertEquals("HDMI-вход", hdmiLabel)
    }

    @Test
    fun voiceIntentDetection_recognizesCableAndIgnoresIptv() {
        assertTrue(DigitalCableTvManager.isCableTvVoiceIntent("включи кабельное тв"))
        assertTrue(DigitalCableTvManager.isCableTvVoiceIntent("открой цифровое тв"))
        assertTrue(DigitalCableTvManager.isCableTvVoiceIntent("антенна"))
        assertTrue(DigitalCableTvManager.isCableTvVoiceIntent("переключи на dvb-c"))
        assertTrue(DigitalCableTvManager.isCableTvVoiceIntent("увімкни кабельне"))

        assertFalse(DigitalCableTvManager.isCableTvVoiceIntent("включи иптв"))
        assertFalse(DigitalCableTvManager.isCableTvVoiceIntent("открой iptv спорт"))
        assertFalse(DigitalCableTvManager.isCableTvVoiceIntent("открой дюну"))
    }

    @Test
    fun scanIntentDetection_matchesOnlyScanQueries() {
        assertTrue(DigitalCableTvManager.isCableTvScanVoiceIntent("настрой кабельные каналы"))
        assertTrue(DigitalCableTvManager.isCableTvScanVoiceIntent("поиск каналов цифрового тв"))
        assertTrue(DigitalCableTvManager.isCableTvScanVoiceIntent("сканируй антенну"))

        assertFalse(DigitalCableTvManager.isCableTvScanVoiceIntent("включи кабельное тв"))
        assertFalse(DigitalCableTvManager.isCableTvScanVoiceIntent("поиск фильма матрица"))
    }

    @Test
    fun virtualStreamingInputs_areNotHardwareTuners() {
        assertTrue(DigitalCableTvManager.isVirtualStreamingInput("com.mitv.tvhome.mitvplus"))
        assertTrue(DigitalCableTvManager.isVirtualStreamingInput("org.videolan.vlc"))
        assertFalse(DigitalCableTvManager.isVirtualStreamingInput("com.xiaomi.tv.tvplayer"))
        assertFalse(DigitalCableTvManager.isVirtualStreamingInput("com.mediatek.wwtv.tvcenter"))
        assertFalse(DigitalCableTvManager.isVirtualStreamingInput(null))
    }
}
