# Журнал автономных изменений облачного ИИ-агента New Smart

Этот файл обновляется автоматически облачным агентом GitHub Actions (`cloud-ai-fixer.yml`) при каждом выпуске исправления или утверждённой фичи и подтягивается в локальный проект через `scripts\sync_from_github.ps1`.

## v1.8.2 (code 17) — Issue #4 (2026-12-12 10:24 UTC)
- **Тип:** `autofix_ready` (первый полностью автономный OTA-релиз облачного агента)
- **Описание:** По жалобе с `Xiaomi TV Stick 4K (MiTV-AYFR0 / soul)` агент добавил изолированный квирк `QUIRK_XIAOMI_STICK_4K_IDLE_SLEEP` (учтено при доработке предохранителя против placebo-квирков в `fix_issue.py` и заменено полноценным фиксом фонового таймера сна `onLauncherPaused()` + `QUIRK_XIAOMI_HYPEROS_TV_PANEL_POWER` в `v1.8.3`–`v1.8.4`).
## v1.8.6 (code 21) — Issue #9 (2026-12-14 21:53 UTC)
- **Тип:** autofix_ready
- **Описание:** Добавлен квирк QUIRK_TCL_GOOGLE_TV_AUDIO_FOCUS_RECOVERY для TCL Google TV (API 30+), методы экспоненциального
- **Release Notes:** - DeviceQuirks.kt: добавлен квирк QUIRK_TCL_GOOGLE_TV_AUDIO_FOCUS_RECOVERY под TCL Google TV API 30+ - DeviceQuirksTest.kt: тест на проверку срабатывания квирка только на TCL 55C645 и неактивности на других устройствах - IptvPlayerHelpers.kt: добавлены computeReconnectBackoffMs и shouldResetAudioFoc
- **Изменённые файлы:** app/build.gradle.kts,app/src/main/java/com/example/smarttvtuner/DeviceQuirks.kt,app/src/main/java/com/example/smarttvtuner/IptvPlayerHelpers.kt,app/src/main/java/com/example/smarttvtuner/model/LauncherModels.kt,app/src/main/java/com/example/smarttvtuner/ui/components/IptvPlayerOverlay.kt,app/src/test/java/com/example/smarttvtuner/DeviceQuirksTest.kt,app/src/test/java/com/example/smarttvtuner/IptvPlayerHelpersTest.kt,

## v1.8.7 (code 22) — Issue #10 (2026-12-15 05:06 UTC)
- **Тип:** feature_ready
- **Описание:** Реализовано получение почасового прогноза погоды через Open-Meteo API, добавлен новый оверлей HourlyWeatherOve
- **Release Notes:** Добавлен почасовой прогноз погоды на 12 часов. Теперь при нажатии на виджет погоды открывается детальный список с температурой и иконками по часам. Оптимизировано потребление памяти за счет использования RGB_565 и отсутствия тяжелых анимаций.
- **Изменённые файлы:** app/build.gradle.kts,app/src/main/java/com/example/smarttvtuner/MainActivity.kt,app/src/main/java/com/example/smarttvtuner/WallpaperAndWeatherManager.kt,app/src/main/java/com/example/smarttvtuner/model/LauncherModels.kt,app/src/main/java/com/example/smarttvtuner/ui/components/GlassOverlays.kt,app/src/main/java/com/example/smarttvtuner/viewmodel/LauncherViewModel.kt,

## v2.1.1 (code 31) — Issue #39 (2026-12-31 16:11 UTC)
- **Тип:** autofix_ready
- **Описание:** Добавлен квирк QUIRK_XIAOMI_HYPEROS_WIFI_RECONNECT для принудительного переподключения Wi-Fi при пробуждении э
- **Release Notes:** Исправлено автоматическое подключение Wi-Fi после включения ТВ на новых моделях Xiaomi (HyperOS).
- **Изменённые файлы:** app/build.gradle.kts,app/src/main/java/com/example/smarttvtuner/DeviceQuirks.kt,app/src/main/java/com/example/smarttvtuner/WifiStartupDiagnosticsProbe.kt,app/src/main/java/com/example/smarttvtuner/model/LauncherModels.kt,app/src/test/java/com/example/smarttvtuner/DeviceQuirksTest.kt,

## v2.1.2 (code 32) — Issue #40 (2026-12-31 18:33 UTC)
- **Тип:** autofix_ready
- **Описание:** Обновлен квирк QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY в DeviceQuirks.kt: установлен bleRemotePostKatnissDelayM
- **Release Notes:** - DeviceQuirks.kt: увеличен bleRemotePostKatnissDelayMs до 520 мс для QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY (Xiaomi TV Stick 4K). - DeviceQuirksTest.kt: актуализирован юнит-тест проверки задержки bleRemotePostKatnissDelayMs для Mi Stick 4K.
- **Изменённые файлы:** app/build.gradle.kts,app/src/main/java/com/example/smarttvtuner/DeviceQuirks.kt,app/src/main/java/com/example/smarttvtuner/model/LauncherModels.kt,app/src/test/java/com/example/smarttvtuner/DeviceQuirksTest.kt,

