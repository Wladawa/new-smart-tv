package com.example.smarttvtuner

import com.example.smarttvtuner.SelfTestEngine.CheckStatus
import com.example.smarttvtuner.SelfTestEngine.SelfTestCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfTestEngineTest {

    @Test
    fun evaluateHealthPassport_allPassProducesNoAnomalyReport() {
        val checks = listOf(
            SelfTestCheck("network", "Сеть", CheckStatus.PASS, "ok"),
            SelfTestCheck("apk_installer", "Установщик", CheckStatus.PASS, "ok"),
            SelfTestCheck("voice", "Голос", CheckStatus.PASS, "ok")
        )
        val p = SelfTestEngine.evaluateHealthPassport(checks)
        assertEquals(3, p.passedCount)
        assertEquals(0, p.warnCount)
        assertEquals(0, p.failCount)
        assertFalse(p.shouldReportAnomaly)
        assertEquals("3/3 систем OK", p.summaryBadge)
    }

    @Test
    fun evaluateHealthPassport_warningsAloneDoNotSpamReports() {
        val checks = listOf(
            SelfTestCheck("network", "Сеть", CheckStatus.PASS, "ok"),
            SelfTestCheck("cinemas", "Кинотеатры", CheckStatus.WARN, "none_installed")
        )
        val p = SelfTestEngine.evaluateHealthPassport(checks)
        assertEquals(1, p.passedCount)
        assertEquals(1, p.warnCount)
        assertEquals(0, p.failCount)
        assertFalse(p.shouldReportAnomaly)
    }

    @Test
    fun evaluateHealthPassport_criticalFailTriggersAnomalyWithCode() {
        val checks = listOf(
            SelfTestCheck("network", "Сеть", CheckStatus.PASS, "ok"),
            SelfTestCheck("apk_installer", "Установщик", CheckStatus.FAIL, "free=40MB")
        )
        val p = SelfTestEngine.evaluateHealthPassport(checks)
        assertTrue(p.shouldReportAnomaly)
        assertEquals(1, p.failCount)
        assertEquals("selftest_fail_apk_installer", p.primaryFailureCode)
    }

    @Test
    fun isHotfixProbeSatisfied_matchesTargetedSubsystem() {
        val passWifiWarnCinema = SelfTestEngine.evaluateHealthPassport(
            listOf(
                SelfTestCheck("network", "Сеть", CheckStatus.PASS, "ok"),
                SelfTestCheck("voice", "Голос", CheckStatus.FAIL, "missing"),
                SelfTestCheck("cinemas", "Кинотеатры", CheckStatus.WARN, "none")
            )
        )
        assertTrue(SelfTestEngine.isHotfixProbeSatisfied("wifi_startup", passWifiWarnCinema))
        assertFalse(SelfTestEngine.isHotfixProbeSatisfied("voice", passWifiWarnCinema))
        assertFalse(SelfTestEngine.isHotfixProbeSatisfied("all", passWifiWarnCinema))
    }

    @Test
    fun shouldFlagSecondVoiceQueryStuck_onlyTriggersAfterPriorSuccessOnAudioBusyCodes() {
        // 1-й запрос не должен считаться багом 2-го запроса
        assertFalse(SelfTestEngine.shouldFlagSecondVoiceQueryStuck(false, false, 8))
        // После успешного 1-го запроса ERROR_RECOGNIZER_BUSY (8) и ERROR_AUDIO (3) — ловим!
        assertTrue(SelfTestEngine.shouldFlagSecondVoiceQueryStuck(true, false, 8))
        assertTrue(SelfTestEngine.shouldFlagSecondVoiceQueryStuck(true, false, 3))
        assertTrue(SelfTestEngine.shouldFlagSecondVoiceQueryStuck(true, false, 11))
        // Обычный NO_MATCH (7) — не баг зависания микрофона
        assertFalse(SelfTestEngine.shouldFlagSecondVoiceQueryStuck(true, false, 7))
        // Успешный 2-й запрос — не баг
        assertFalse(SelfTestEngine.shouldFlagSecondVoiceQueryStuck(true, true, 0))
    }

    @Test
    fun isZeroAudioBleMicFailure_distinguishesDeadBleMicFromSilentUser() {
        // 0 RMS + ERROR_NO_MATCH(7) или TIMEOUT(6) — аппаратный 0-байтный сбой BLE-микрофона
        assertTrue(SelfTestEngine.isZeroAudioBleMicFailure(errorCode = 7, rmsCallbacks = 0, gotSpeechActivity = false))
        assertTrue(SelfTestEngine.isZeroAudioBleMicFailure(errorCode = 6, rmsCallbacks = 1, gotSpeechActivity = false))
        // Если аудиопоток реально шёл (rmsCallbacks = 25), пользователь просто промолчал — НЕ сбой
        assertFalse(SelfTestEngine.isZeroAudioBleMicFailure(errorCode = 7, rmsCallbacks = 25, gotSpeechActivity = false))
        // Если речь начиналась — НЕ 0-байтный сбой
        assertFalse(SelfTestEngine.isZeroAudioBleMicFailure(errorCode = 7, rmsCallbacks = 0, gotSpeechActivity = true))
    }

    @Test
    fun shouldFlagIntermittentBleMic_catchesEveryOtherPressPattern() {
        // Одиночный первый сбой до первого успеха — пока не шумим
        assertFalse(SelfTestEngine.shouldFlagIntermittentBleMic(zeroAudioFailuresInSession = 1, hadSuccessEarlierInSession = false))
        // Два 0-RMS сбоя подряд — точно проблема BLE-микрофона
        assertTrue(SelfTestEngine.shouldFlagIntermittentBleMic(zeroAudioFailuresInSession = 2, hadSuccessEarlierInSession = false))
        // Успех -> 0-RMS сбой («работает через раз») — мгновенно ловим!
        assertTrue(SelfTestEngine.shouldFlagIntermittentBleMic(zeroAudioFailuresInSession = 1, hadSuccessEarlierInSession = true))
    }
}
