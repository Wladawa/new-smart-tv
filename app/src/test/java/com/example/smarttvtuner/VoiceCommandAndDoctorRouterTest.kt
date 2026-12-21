package com.example.smarttvtuner

import com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom
import com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction
import com.example.smarttvtuner.VoiceCommandAndDoctorRouter.VolumeDirection
import com.example.smarttvtuner.ui.theme.UiThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandAndDoctorRouterTest {

    @Test
    fun matchLocalAction_handlesVolumeAndMuteWithoutStealingComplaints() {
        assertEquals(
            LocalVoiceAction.AdjustVolume(VolumeDirection.UP),
            VoiceCommandAndDoctorRouter.matchLocalAction("сделай громче")
        )
        assertEquals(
            LocalVoiceAction.AdjustVolume(VolumeDirection.DOWN),
            VoiceCommandAndDoctorRouter.matchLocalAction("потише пожалуйста")
        )
        assertEquals(
            LocalVoiceAction.AdjustVolume(VolumeDirection.MUTE),
            VoiceCommandAndDoctorRouter.matchLocalAction("выключи звук")
        )
        assertEquals(
            LocalVoiceAction.AdjustVolume(VolumeDirection.UNMUTE),
            VoiceCommandAndDoctorRouter.matchLocalAction("верни звук")
        )
        assertEquals(
            LocalVoiceAction.RunDoctorHeal(DoctorSymptom.NO_SOUND),
            VoiceCommandAndDoctorRouter.matchLocalAction("пропал звук на телевизоре")
        )
    }

    @Test
    fun matchLocalAction_handlesIptvGenres() {
        assertEquals(
            LocalVoiceAction.OpenIptvCategory("sport", "Спорт"),
            VoiceCommandAndDoctorRouter.matchLocalAction("включи спорт")
        )
        assertEquals(
            LocalVoiceAction.OpenIptvCategory("news", "Новости"),
            VoiceCommandAndDoctorRouter.matchLocalAction("покажи новости")
        )
        assertEquals(
            LocalVoiceAction.OpenIptvCategory("kids", "Детские"),
            VoiceCommandAndDoctorRouter.matchLocalAction("включи мультики")
        )
        assertEquals(
            LocalVoiceAction.OpenIptvCategory("ua", "Украина"),
            VoiceCommandAndDoctorRouter.matchLocalAction("открой украинские каналы")
        )
    }

    @Test
    fun matchLocalAction_handlesThemesMemorySelfTestAndCoreStack() {
        assertEquals(
            LocalVoiceAction.SwitchTheme(UiThemeStyle.WARM_CINEMA),
            VoiceCommandAndDoctorRouter.matchLocalAction("включи тему кинотеатр")
        )
        assertEquals(
            LocalVoiceAction.SwitchTheme(UiThemeStyle.DEEP_CYAN),
            VoiceCommandAndDoctorRouter.matchLocalAction("тема бирюзовая")
        )
        assertEquals(
            LocalVoiceAction.SwitchTheme(UiThemeStyle.OBSIDIAN_WHITE),
            VoiceCommandAndDoctorRouter.matchLocalAction("стиль google")
        )
        assertEquals(
            LocalVoiceAction.CycleTheme,
            VoiceCommandAndDoctorRouter.matchLocalAction("смени тему")
        )
        assertEquals(
            LocalVoiceAction.CleanMemoryAndCaches,
            VoiceCommandAndDoctorRouter.matchLocalAction("очисти память и кэш")
        )
        assertEquals(
            LocalVoiceAction.RunSelfTest,
            VoiceCommandAndDoctorRouter.matchLocalAction("проверь телевизор")
        )
        assertEquals(
            LocalVoiceAction.BootstrapCoreStack,
            VoiceCommandAndDoctorRouter.matchLocalAction("установи базу")
        )
        assertEquals(
            LocalVoiceAction.InstallCoreApp("torrserve", "TorrServe"),
            VoiceCommandAndDoctorRouter.matchLocalAction("установи торсерв")
        )
        assertEquals(
            LocalVoiceAction.SmartTubeGoogleSignInHelper,
            VoiceCommandAndDoctorRouter.matchLocalAction("войти в смарттуб")
        )
    }

    @Test
    fun matchLocalAction_routesComplaintsToDoctorSymptoms() {
        assertEquals(
            LocalVoiceAction.RunDoctorHeal(DoctorSymptom.LAMPA_ISSUE),
            VoiceCommandAndDoctorRouter.matchLocalAction("не грузится лампа")
        )
        assertEquals(
            LocalVoiceAction.RunDoctorHeal(DoctorSymptom.TORRSERVE_DOWN),
            VoiceCommandAndDoctorRouter.matchLocalAction("не работает торсерв")
        )
        assertEquals(
            LocalVoiceAction.RunDoctorHeal(DoctorSymptom.WIFI_ISSUE),
            VoiceCommandAndDoctorRouter.matchLocalAction("не находит вайфай")
        )
        assertEquals(
            LocalVoiceAction.RunDoctorHeal(DoctorSymptom.SLOW_MEMORY),
            VoiceCommandAndDoctorRouter.matchLocalAction("тормозит кино")
        )
    }

    @Test
    fun matchLocalAction_doesNotInterceptNormalMovieSearch() {
        assertNull(VoiceCommandAndDoctorRouter.matchLocalAction("найди фильм дюна"))
        assertNull(VoiceCommandAndDoctorRouter.matchLocalAction("посоветуй комедию"))
        assertTrue(VoiceCommandAndDoctorRouter.normalizeQuery("Ёлка,  привет!").contains("елка привет"))
    }
}
