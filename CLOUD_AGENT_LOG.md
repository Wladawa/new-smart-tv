# Журнал автономных изменений облачного ИИ-агента New Smart

Этот файл обновляется автоматически облачным агентом GitHub Actions (`cloud-ai-fixer.yml`) при каждом выпуске исправления или утверждённой фичи и подтягивается в локальный проект через `scripts\sync_from_github.ps1`.

## v1.8.2 (code 17) — Issue #4 (2026-12-12 10:24 UTC)
- **Тип:** `autofix_ready` (первый полностью автономный OTA-релиз облачного агента)
- **Описание:** По жалобе с `Xiaomi TV Stick 4K (MiTV-AYFR0 / soul)` агент добавил изолированный квирк `QUIRK_XIAOMI_STICK_4K_IDLE_SLEEP` (учтено при доработке предохранителя против placebo-квирков в `fix_issue.py` и заменено полноценным фиксом фонового таймера сна `onLauncherPaused()` + `QUIRK_XIAOMI_HYPEROS_TV_PANEL_POWER` в `v1.8.3`–`v1.8.4`).
