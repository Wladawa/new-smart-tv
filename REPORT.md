# Технический отчёт по проекту New Smart (`SmartTVTuner`, v1.3.1)

**Application ID:** `com.example.smarttvtuner`  
**Текущая версия:** `v1.3.1` (`versionCode = 7`, `minSdk = 23`, `targetSdk = 34`, `compileSdk = 37`, постоянный релизный сертификат `CN=New Smart, O=Wladawa`)  
**Размер release APK (R8 + resource shrinking):** `~4.93 МБ` (снижен с `22.45 МБ`, **-78.0%**)  
**Стек:** Kotlin (Coroutines, Flow, StateFlow), Jetpack Compose for TV (`androidx.tv.material3`), AndroidX Media3 (`ExoPlayer`), Coil (`RGB_565`), NanoHTTPD, ZXing, `dev.mobile:dadb:1.2.7`.

---

## 1. Поддерживаемые и проверенные устройства

| Устройство | ОС / API | Железо | Автопрофиль | Память (PSS) | CPU в покое | Статус |
|---|---|---|---|---|---|---|
| **Xiaomi Mi Box 4** (`MIBOX4`, `oneday`) | Android TV 9 (API 28) | Amlogic S905X, `armeabi-v7a`, 2 ГБ ОЗУ, 5 ГБ `/data` | `Экономный (LOW_RAM)` | **42 МБ** | **0.0%** | Полностью проверено |
| **Xiaomi TV Stick 4K** (`MiTV-AYFR0`, `soul`) | Android TV 11 (API 30) | 2 ГБ ОЗУ, 1920×1080 @ 320 dpi | `Сбалансированный (MID_RANGE)` | **72 МБ** (`5.1 МБ` Heap) | **0.0%** | Полностью проверено |
| **Xiaomi TV Box S 2nd Gen** (`MiTV-AFKR0`, `jaws`) | Android TV 11 / Google TV (API 30) | 2 ГБ ОЗУ, `armeabi-v7a`, `launcherx` | `Сбалансированный (MID_RANGE)` | **73 МБ** (`10.6 МБ` Heap) | **0.0%** | Полностью проверено (фикс `setupwraith` + 3 подряд голосовых) |
| **Xiaomi TV `L50MB-APEU` и `MiTV-MZTU0`** | Google TV / HyperOS (Android 13/14) | Smart TV Panel, 2 ГБ ОЗУ, Zero-ADB | `Google TV` Zero-ADB (`SMART_TV_PANEL`, `LOW_RAM` на API 34+) | Оптимизировано | **0.0%** | Профиль и Android 14 фиксы голоса/BAL готовы |

---

## 2. Архитектура и ключевые модули

1. **`TvPlatformDetector.kt` — автоопределение платформы и тюнинг:**
   - Определяет ОС (`GOOGLE_TV` / `ANDROID_TV` / `FIRE_TV` / `AOSP_TV`), форм-фактор (`SMART_TV_PANEL` / `TV_STICK` / `TV_BOX`) и класс памяти (`LOW_RAM` / `MID_RANGE` / `HIGH_END`).
   - Автоматически задаёт `DeviceTuningProfile`: лимиты кэша Coil, разрешение обоев (`720p` / `960p` / `1080p`), кэширование постеров, размер буфера IPTV, параметры AFR, таймер автосна и ускорение системных анимаций `0.5x` на 1–2 ГБ приставках.
2. **`SmartTvApplication.kt` — контроль памяти и Coil:**
   - Глобальная `ImageLoaderFactory` с `Bitmap.Config.RGB_565`, лимитом RAM 8–18%, дисковым кэшем 16–64 МБ и обработчиком `onTrimMemory`.
3. **`AdbManager.kt` — надёжная установка APK, Android 13/14 и OTA-обновления:**
   - Жёсткие таймауты (`runDadbWithTimeout`) и мьютекс `apkInstallMutex`.
   - **Тихая установка строго через бинарный `dadb.push` + `pm install -r -g` + удаление из `/data/local/tmp/`** (устранено зависание `dadb.install()` на Android 9).
   - Нативный `FileProvider`-фоллбэк с проверкой `canRequestPackageInstalls()` для устройств без ADB (Google TV).
   - На Android 13/14 автоматически снимает ограничение `appops set com.example.smarttvtuner ACCESS_RESTRICTED_SETTINGS allow` перед активацией `VoiceButtonService`.
   - **OTA-автообновление:** `checkSelfUpdateFromGithub()` и `downloadAndInstallSelfUpdate()` из `Wladawa/new-smart-tv/releases/latest` с семантическим сравнением версий, проверкой при включении ТВ (`init`), выходе из встроенного сна (`setSleepMode(false)`) и пробуждении экрана (`ACTION_SCREEN_ON`, не чаще 1 раза в 30 мин).
4. **`AiAssistantManager.kt` + `MovieSearchOverlays.kt` + `GlassOverlays.kt` + `LauncherViewModel.kt`:**
   - Приоритет быстрой модели: `gemini-3.5-flash-lite` (~1.2 с) → `gemini-3.5-flash` → `gemini-2.5-flash`.
   - Строгое разделение кино-запросов и общих вопросов (`isMovieOrSeriesIntent` / `isGeneralKnowledgeQuery`) — ассистент больше не предлагает фильмы на обычные вопросы.
   - **Многошаговый диалог:** лента `aiDialogEntries` с разделителями и сохранением контекста в `conversationHistory` + память последнего найденного фильма `lastDiscussedMovies`.
   - **Автообнаружение всех кинотеатров:** `LAMPA`, `ViewBox`, `HD VideoBox`, `HD VideoBox Alfa`, `LazyMedia`, `NUM`, `CloudStream`, `MEGOGO`, `Tubi`, `Netflix`, `Prime Video`, `Max`, `iQIYI`, `OLL.TV`, `Volia TV`, `DOCUBAY`, `Media Station X`, `VideoTube`, `SmartTube`, `YouTube`, `Stremio`, `Kodi` и др.
   - **Кликабельные карточки `▶` прямо под постером** и проверенные deep-links (`hdvb://`, `cloudstreamsearch://`, `tubitv://`, TMDB `ACTION_VIEW` для `LAMPA`/`NUM`, `ACTION_SEARCH` с явным `ComponentName` для `MEGOGO`/`ViewBox`, запуск на `Dispatchers.Main` + буфер обмена для `LazyMedia`/`HD VideoBox Alfa`).
5. **`VoiceButtonService.kt` + `MainActivity.kt` + `BootLaunchReceiver.kt`:**
   - Перехват кнопки «Домой» на Google TV / Fire TV без ADB, grace-периоды против сброса тумблера Accessibility на Android 13/14.
   - Перехват системного микрофона Google Assistant (`com.google.android.katniss`) на Mi Box 4 (`GLOBAL_ACTION_BACK` + 220 мс + `ACTION_VOICE_COMMAND`) + автоповтор при `ERROR_RECOGNIZER_BUSY`.
6. **`LampaRecommendationsManager.kt`, `WatchHistoryManager.kt`, `ShelvesDrawer.kt`:**
   - Полки `ИЗБРАННОЕ`, `РЕКОМЕНДАЦИИ LAMPA` (11 жанров по кнопке `◀`), `ИСТОРИЯ`, `ПРОДОЛЖИТЬ ПРОСМОТР`, `МЕДИА`, `ВСЕ ПРИЛОЖЕНИЯ`.
   - Zero-Recomposition GPU-переключение шторки (`graphicsLayer`).
7. **`IptvManager.kt`, `IptvPlayerOverlay.kt`, `AfrManager.kt`, `AfrSettingsOverlay.kt`:**
   - Встроенный Media3 ExoPlayer IPTV с автообновляемыми плейлистами, избранными каналами и нативным AFR.
   - Центр AFR для сторонних плееров (Vimu, SmartTube, Nova, Kodi, VLC).
8. **`LocalWebServer.kt`, `WallpaperAndWeatherManager.kt`:**
   - Локальная панель управления `:8080` по QR-коду (ввод API-ключей, M3U-плейлиста, пульт и API `/api/ai_prompt`).
   - Динамические обои, погода по IP/городу, ночные часы сна без 60 FPS тиков в покое.

---

## 3. Ключевые решённые проблемы (инварианты)

1. **Google TV Accessibility toggle snap-off (Android 13/14):** не добавлять `flagRetrieveInteractiveWindows` в `voice_service_config.xml`; сохранять grace-периоды в `VoiceButtonService.kt` и `targetSdk = 34`.
2. **Зависание установки APK на Android TV 9:** запрещено использовать `dadb.install()` — только `dadb.push` + `pm install -r -g`.
3. **Падение `com.swiftsoft.viewbox` на холодном `ACTION_VIEW` TMDB URL:** маршрутизировать ViewBox только через `ACTION_SEARCH` на `SplashActivity` + буфер обмена.
4. **Нагрузка 60 FPS в покое:** в `TopBar.kt` и `SleepModeOverlay` обновление часов строго на границе минуты (без `rememberInfiniteTransition`).
5. **Единая подпись для OTA-обновлений:** `app/build.gradle.kts` поддерживает `keystore.properties` в корне проекта — все релизы, предназначенные для бесшовного OTA-обновления на одном устройстве, должны подписываться одним и тем же ключом.
