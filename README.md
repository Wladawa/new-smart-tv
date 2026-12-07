# New Smart (`SmartTVTuner`) — AI-лаунчер и медиацентр для Android TV / Google TV

**New Smart** (`com.example.smarttvtuner`) — лёгкий, быстрый и полностью адаптированный под пульт (10-Foot UI / D-Pad First) системный лаунчер на **Jetpack Compose for TV** с ИИ-ассистентом, мульти-поиском фильмов по всем установленным кинотеатрам, встроенным **Media3 ExoPlayer IPTV**, центром **Автофреймрейта (AFR)** и **OTA-автообновлением** с GitHub.

- **Последний релиз (`New_Smart.apk`):** [Скачать с GitHub Releases](https://github.com/Wladawa/new-smart-tv/releases/latest/download/New_Smart.apk)
- **Полный технический отчёт:** [REPORT.md](./REPORT.md) *(также DOCX-версия: `docs/New_Smart_Technical_Report.docx`)*
- **База знаний проекта (для Antigravity):** [AGENTS.md](./AGENTS.md)
- **Промпт-алгоритм полной проверки на любом ТВ (для другого Antigravity):** [VERIFY_DEVICE_PROMPT.md](./VERIFY_DEVICE_PROMPT.md)

---

## Ключевые возможности (`v1.2.2`)
- **Автосинхронизация пресета Lampa с GitHub (`lampa_backup/`):** очищенные настройки и 6 плагинов (`tracks`, `torrents_styles`, `ts-preload`, `NUMParser`, `BWA`, `MODS's` + парсер `jac.red`, без личных аккаунтов и токенов) автоматически загружаются в `/sdcard/Documents/LAMPA/` и применяются в Lampa при новой установке/обновлении или кнопкой «⚙️ ПРЕСЕТ LAMPA (GITHUB)».
- **Автопрофилировщик железа и ОС (`TvPlatformDetector`):** сам определяет Google TV / Android TV / Fire TV / AOSP, форм-фактор (ТВ-панель / стик / приставка) и класс памяти (`LOW_RAM` / `MID_RANGE` / `HIGH_END`), подстраивая Coil, обои, постеры, IPTV-буфер, AFR и режим сна без перегрузки меню.
- **Экстремальная лёгкость:** `4.90 МБ` R8 release APK, `0.0%` CPU в покое, `42 МБ` PSS на Mi Box 4 (Android TV 9) и `72 МБ` PSS на Xiaomi TV Stick 4K (Android TV 11).
- **ИИ-ассистент и мульти-поиск кино:** `gemini-3.5-flash-lite` → `gemini-3.5-flash` → `gemini-2.5-flash`, многошаговый диалог с памятью, строгий фильтр кино / общие вопросы, автообнаружение **всех** установленных кинотеатров (`LAMPA`, `NUM`, `ViewBox`, `HD VideoBox`, `HD VideoBox Alfa`, `LazyMedia`, `CloudStream`, `MEGOGO`, `Tubi`, `Netflix`, `Prime Video`, `Max`, `iQIYI`, `OLL.TV`, `Volia TV`, `SmartTube`, `YouTube` и др.), кликабельные D-Pad карточки `▶` прямо под постером и нативные deep-links.
- **Перехват кнопки «Домой» и микрофона:** работа без ADB на Google TV (Android 13/14, включая Xiaomi `L50MB-APEU`), автоснятие `ACCESS_RESTRICTED_SETTINGS allow` при наличии локального ADB, перехват Google Assistant (`katniss`) на Mi Box 4.
- **Полки и медиацентр:** `ИЗБРАННОЕ`, `РЕКОМЕНДАЦИИ LAMPA` (11 жанров по кнопке `◀`), `ИСТОРИЯ`, `ПРОДОЛЖИТЬ ПРОСМОТР`, встроенный **IPTV-плеер** с автосписками и **Центр AFR**.
- **OTA-автообновление:** автоматическая фоновая проверка релизов на `Wladawa/new-smart-tv` при включении ТВ и выходе из режима сна + ручная кнопка в Настройках.
