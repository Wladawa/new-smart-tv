package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesManagerTest {

    @Test
    fun decideStartupExperience_distinguishesFreshInstallUpgradeAndRepeatLaunch() {
        assertEquals(
            StartupExperience.WELCOME_WIZARD,
            ReleaseNotesManager.decideStartupExperience(
                hasExistingUserState = false,
                onboardingCompleted = false,
                lastSeenWhatsNewCode = 0,
                currentVersionCode = 25
            )
        )

        // Существующий пользователь обновился с до-1.9 версии (lastSeen=0, но есть favorite_packages)
        assertEquals(
            StartupExperience.WHATS_NEW,
            ReleaseNotesManager.decideStartupExperience(
                hasExistingUserState = true,
                onboardingCompleted = false,
                lastSeenWhatsNewCode = 0,
                currentVersionCode = 25
            )
        )

        // Обычное OTA-обновление 25 -> 26
        assertEquals(
            StartupExperience.WHATS_NEW,
            ReleaseNotesManager.decideStartupExperience(
                hasExistingUserState = true,
                onboardingCompleted = true,
                lastSeenWhatsNewCode = 25,
                currentVersionCode = 26
            )
        )

        // Повторный запуск на той же версии не показывает диалог
        assertEquals(
            StartupExperience.NONE,
            ReleaseNotesManager.decideStartupExperience(
                hasExistingUserState = true,
                onboardingCompleted = true,
                lastSeenWhatsNewCode = 25,
                currentVersionCode = 25
            )
        )
    }

    @Test
    fun parseReleaseNotesBullets_extractsTipsAndFiltersCiBoilerplate() {
        val md = """
            ### New Smart v1.9.0 (code 25)
            - **Почасовой прогноз**: раскрывается удобной лентой под погодой (Closes #10)
            - Автоматический пропуск нерабочих каналов IPTV через 5 секунд
            - `DeviceQuirks isolation` ✅ · `testDebugUnitTest` ✅
        """.trimIndent()

        val tips = ReleaseNotesManager.parseReleaseNotesBullets(md)
        assertEquals(2, tips.size)
        assertEquals("Почасовой прогноз", tips[0].title)
        assertTrue(tips[0].description.contains("раскрывается"))
        assertTrue(tips[0].howToUse.isNotBlank())
        assertTrue(tips[1].description.contains("IPTV"))
    }
}
