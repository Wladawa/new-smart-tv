# Полный технический отчёт по проекту New Smart (`SmartTVTuner`, v1.8.1)

**Редакция:** 3 (актуально на `v1.8.1`, `versionCode = 16`, 12 декабря 2026)  
**Application ID:** `com.example.smarttvtuner`  
**Репозиторий и OTA:** `https://github.com/Wladawa/new-smart-tv` (`releases/latest/download/New_Smart.apk`)  
**Облачный ретранслятор телеметрии:** `https://new-smart-telemetry.wladawas.workers.dev`  
**Релизный APK (R8 + shrinking):** `5.00 МБ` (`5 236 092` байт, снижен с `22.45 МБ` — **-77.7%**), подписан постоянным сертификатом `CN=New Smart, O=Wladawa`  
**Метрики кодовой базы:** `45` Kotlin-файлов (`23 146` строк кода), `5` наборов JVM юнит-тестов, `43` контрольных ZIP-бэкапа исходников.  
**Стек:** Kotlin (Coroutines, Flow, StateFlow), Jetpack Compose for TV (`androidx.tv.material3`), AndroidX Media3 (`ExoPlayer`), Coil (`RGB_565`), NanoHTTPD, ZXing, `dev.mobile:dadb:1.2.7`, Cloudflare Workers, GitHub Actions + Gemini API.

---

## 1. Проверенные устройства и профили работы

| Устройство | ОС / API | Железо | Автопрофиль | Активные квирки (`DeviceQuirks`) | Память / CPU в покое | Статус |
|---|---|---|---|---|---|---|
| **Xiaomi TV Stick 4K** (`MiTV-AYFR0`, `soul`) | Android TV 11 (API 30) | 2 ГБ ОЗУ, 1080p @ 320 dpi | `MID_RANGE` (`TV_STICK`) | `xiaomi_stick_4k_global_key_branded_apps` | ~72 МБ PSS / `0.0%` CPU | Проверено вживую (`v1.8.1`) |
| **Xiaomi Mi Box 4** (`MIBOX4`, `oneday`) | Android TV 9 (API 28) | Amlogic S905X, `armeabi-v7a`, 2 ГБ ОЗУ | `LOW_RAM` (`TV_BOX`) | `mibox_legacy_stream_music_volume` | ~42 МБ PSS / `0.0%` CPU | Проверено вживую, OTA готов |
| **Xiaomi TV Box S 2nd Gen** (`MiTV-AFKR0`, `jaws`) | Android TV 11 / Google TV (API 30) | 2 ГБ ОЗУ, `armeabi-v7a`, `launcherx` | `MID_RANGE` (`TV_BOX`) | `xiaomi_gtv11_setupwraith_home_hijack` | ~73 МБ PSS / `0.0%` CPU | Проверено вживую (`v1.6.0+`, OTA готов) |
| **Xiaomi TV `L50MB-APEU` / `MiTV-MZTU0`** | Google TV / HyperOS (Android 13/14) | Smart TV Panel, 2 ГБ ОЗУ, Zero-ADB | `LOW_RAM` (`SMART_TV_PANEL`) | `xiaomi_hyperos_tv_mic_release_delay` | Оптимизировано / `0.0%` CPU | Профиль и OTA готовы |

---

## 2. Полный реестр выявленных проблем и их инженерных решений

### 2.1. Установка приложений и системные ограничения Android TV / Google TV

1. **Зависание установки APK на Android TV 9 (`MIBOX4`)**
   - *Проблема:* `dadb.install()` зависал намертво из-за PTY-потока `cmd package install -S` на старом Android 9.
   - *Решение:* В `AdbManager.kt` полностью отказались от `dadb.install()`; тихая установка идёт строго через бинарный `dadb.push` в `/data/local/tmp/` → `pm install -r -g` → гарантированное удаление временного APK, под мьютексом `apkInstallMutex` и жёстким таймаутом `runDadbWithTimeout`.

2. **Сброс тумблера Accessibility на Google TV Android 13/14 (`toggle snap-off`)**
   - *Проблема:* При включении `VoiceButtonService` в Спец. возможностях Google TV мгновенно отключал службу либо блокировал тумблер политикой Restricted Settings.
   - *Решение:* Убран `flagRetrieveInteractiveWindows` из `res/xml/voice_service_config.xml`; добавлены grace-периоды в `VoiceButtonService.kt` (`3.5 с` после `onServiceConnected`, `1.5 с` после `Settings`, `6 с` при открытии настроек из `LauncherViewModel`); закреплён `targetSdk = 34`; добавлено автоснятие `appops set ... ACCESS_RESTRICTED_SETTINGS allow` по ADB и кнопка перехода в «О приложении» в `DefaultLauncherSetupOverlay` на API ≥ 33.

3. **Перехват кнопки «Домой» системным `setupwraith` на Xiaomi TV Box S 2nd Gen (`MiTV-AFKR0`)**
   - *Проблема:* После отключения `launcherx` перехват `HOME` забирал `com.google.android.tungsten.setupwraith/.RecoveryActivity` (`priority=1`), оставляя пустой фокус `mCurrentFocus=null`.
   - *Решение:* Автоотключение `setupwraith` в `AdbManager.setAsDefaultLauncher()`, добавление в `KNOWN_STOCK_HOME_PACKAGES` и изоляция квирком `xiaomi_gtv11_setupwraith_home_hijack` в `DeviceQuirks.kt`.

4. **Зацикливание «Разрешить установку из неизвестных источников» и ошибки каталога GitHub (Mi Box 3/4)**
   - *Проблема:* После выдачи разрешения `REQUEST_INSTALL_PACKAGES` скачивание/установка APK с GitHub не продолжалась автоматически; `TorrServe MatriX` не находился в `/releases/latest` (там был `Silo.2.Client`), а репозиторий `YouROK/NUM` отдавал `404`.
   - *Решение:* Добавлены `AdbManager.tryResumePendingSystemInstall()` (автопродолжение при возврате в `onLauncherResumed()`), переиспользование кэша скачанного APK, автовыдача `appops set ... REQUEST_INSTALL_PACKAGES allow` при доступном ADB и фоллбэк резолвера на `/releases?per_page=10`.

---

### 2.2. Пульт ДУ, голос и ИИ-ассистент

5. **Перехват кнопки микрофона (`com.google.android.katniss`) и работа голоса «через раз» (Android 9–14)**
   - *Проблема:* На Mi Box открывался системный Google Assistant вместо ИИ New Smart; на Xiaomi TV Android 14 второй голосовой запрос работал только после нажатия «Домой» (зависал BT-микрофон/Katniss).
   - *Решение:* В `MainActivity.kt` обязательный вызов `stopDirectSpeech()` в `onResults()` и `onError()`, выдержка освобождения аудиоканала (`280 мс` по умолчанию и `380 мс` изолированно для HyperOS Android 13/14 через `DeviceQuirks`), watchdog 15 с и 2 автоповтора при `ERROR_RECOGNIZER_BUSY`/`ERROR_AUDIO`/`ERROR_CLIENT`. В `VoiceButtonService.kt` запрещён `GLOBAL_ACTION_BACK` при активном `directSpeechActive`, поглощаются и `ACTION_DOWN`, и `ACTION_UP` для `KEYCODE_ASSIST`/`VOICE_ASSIST`/`SEARCH`; в `GlassOverlays.kt` и `IptvPlayerOverlay.kt` голосовой ключ перехватывается прямо внутри открытых диалогов и плеера.

6. **ИИ-ассистент предлагал фильмы на любые вопросы и не вёл диалог**
   - *Проблема:* На бытовые вопросы ИИ выдавал кино-подборки, забывал предыдущий контекст, знал не все установленные кинотеатры и не переходил в них из ответа.
   - *Решение:* В `AiAssistantManager.kt` введён строгий фильтр `isMovieOrSeriesIntent` / `isGeneralKnowledgeQuery`, приоритет быстрой модели `gemini-3.5-flash-lite` → `gemini-3.5-flash` → `gemini-2.5-flash`, многошаговый диалог (`aiDialogEntries` + `conversationHistory` + `lastDiscussedMovies`), автообнаружение 20+ кинотеатров (`LAMPA`, `ViewBox`, `HD VideoBox`, `HD VideoBox Alfa`, `LazyMedia`, `NUM`, `CloudStream`, `MEGOGO`, `Tubi`, `Netflix`, `Prime Video`, `Max`, `iQIYI`, `OLL.TV`, `Volia TV`, `SmartTube`, `YouTube` и др.) и кликабельные D-Pad карточки `▶` прямо под постером.

7. **Падения и сбои deep-links кинотеатров (`ViewBox`, `LazyMedia`, `HD VideoBox Alfa`) + пресет LAMPA**
   - *Проблема:* `ACTION_VIEW` с TMDB URL ронял `com.swiftsoft.viewbox` на холодном старте (`TvMainActivity.<init>`); часть приложений не поддерживала прямой поисковый Intent.
   - *Решение:* Для `ViewBox` строго `ACTION_SEARCH` на `SplashActivity` + буфер обмена; для `LazyMedia` и `HD VideoBox Alfa` — запуск на `Dispatchers.Main` + копирование названия фильма в буфер обмена. Реализована автосинхронизация и восстановление очищенного пресета/плагинов Lampa с GitHub (`Wladawa/new-smart-tv/lampa_backup/`).

8. **Открытие меню плитки по `KEYCODE_MENU` вместо голоса и неработающая громкость/микрофон в IPTV (Mi Box 3/4)**
   - *Проблема:* На Mi Box 3 при фокусе на плитке срабатывало контекстное меню; в IPTV-плеере кнопки громкости и микрофона не работали.
   - *Решение:* Удалён перехват `KEYCODE_MENU` на `AppTileCard.kt` (меню строго по долгому нажатию `OK`). В `MainActivity` и `IptvPlayerOverlay` задан `volumeControlStream = AudioManager.STREAM_MUSIC`, добавлена явная регулировка `AudioManager.adjustStreamVolume` (с защитой `!isVolumeFixed` для HDMI-CEC) и перехват `KEYCODE_ASSIST`/`VOICE_ASSIST`/`SEARCH` внутри IPTV-плеера.

9. **На Xiaomi TV Stick 4K (`MiTV-AYFR0 / soul`) кнопки Netflix / Prime Video / PatchWall запускали штатные приложения при попытке переназначения**
   - *Проблема:* Диагностика `dumpsys window` на стике показала, что `PhoneWindowManager` направляет `KEYCODE_BUTTON_3 (190)` в `com.droidlogic/.GlobalKeyReceiver` и `KEYCODE_BUTTON_12..15 (199..202)` в `com.xiaomi.android.tvsetup.partnercustomizer/.GlobalKeyReceiver` **до** вызова `AccessibilityService.onKeyEvent()`.
   - *Решение:* Добавлен строго изолированный квирк **`QUIRK_XIAOMI_STICK_4K_GLOBAL_KEYS`** (`DeviceQuirks.kt`, активируется ТОЛЬКО на `MiTV-AYFR* / soul`!). В `VoiceButtonService.onAccessibilityEvent()` перехватывается запуск `com.netflix.ninja` / `com.amazon.amazonvideo.livingroom` / `com.mitv.tvhome.mitvplus` / `com.mitv.tvhome.michannel` как в режиме захвата кнопки, так и при выполнении пользовательской привязки — с защитой `allowExplicitPackageLaunch()` (намеренный запуск с плитки на рабочем столе работает штатно). В меню «Кнопки пульта» также добавлены быстрые пресеты `🎬 Netflix`, `📦 Prime Video`, `📺 PatchWall`.

---

### 2.3. Производительность на слабом железе (1.5–2 ГБ ОЗУ)

10. **Высокая нагрузка CPU/GPU в покое (60 FPS) и перерасход RAM**
    - *Проблема:* Бесконечные Compose-анимации в часах и полноразмерные обои/постеры перегревали ТВ-стики.
    - *Решение:* Обновление часов в `TopBar.kt` и `SleepModeOverlay` строго на границе минуты (`0.0%` CPU в покое); глобальный `Coil ImageLoader` (`RGB_565`, лимиты 8–18% RAM и 16–64 МБ диска, `onTrimMemory`); автотюнинг `TvPlatformDetector.kt` (`LOW_RAM` / `MID_RANGE` / `HIGH_END`, ускорение системных анимаций `0.5x` на 2 ГБ боксах); Zero-Recomposition GPU-переключение полок через `graphicsLayer`; R8 + shrinking (APK сжат до `5.00 МБ`).

---

### 2.4. Облачная инфраструктура, автономный ИИ-агент и изоляция исправлений

11. **Скрытые логические сбои без крэша («кнопка не сработала — логов нет»)**
    - *Проблема:* Если действие не давало ожидаемого результата (громкость, установка APK, микрофон, петля «Домой»), крэш не происходил и агент ничего не получал.
    - *Решение:* В `DiagnosticsReporter.kt` (`schema = 2`) добавлены кольцевой буфер **20 последних нажатий пульта (`Key Trace`)**, автоматический детектор поведенческих аномалий (`recordBehavioralAnomaly`: громкость IPTV без эффекта, сбой/цикл установки с GitHub, ошибка запуска, 5 перехватов «Домой» за 8 сек) и D-Pad экран **«💡 Предложить идею / 🐞 Сообщить о сбое»** (голосом, текстом и с телефона `:8080`).

12. **Безопасная доставка логов без хранения токенов в APK**
    - *Проблема:* Нельзя зашивать GitHub-токен в клиентский APK.
    - *Решение:* Развёрнут Cloudflare Worker (`https://new-smart-telemetry.wladawas.workers.dev`) с проверкой подписи `HMAC-SHA256`, двойной санитизацией секретов (`DiagnosticsSanitizer.kt` + Worker), дедупликацией по `fingerprint` и зашифрованными `Secrets` (`GITHUB_TOKEN`, `APP_SHARED_SECRET`). Все 7 секретов сборки и подписи `Wladawa` хранятся в GitHub Actions Secrets.

13. **Риск сломать исправные устройства правками под одну проблемную модель**
    - *Проблема:* Глобальная правка аппаратного поведения ради одной модели ТВ/приставки могла сломать другие устройства, где всё работало стабильно.
    - *Решение:* Создан единый реестр **`DeviceQuirks.kt`** (`DeviceIdentity` + `DeviceMatcher` с анти-глобальной защитой: пустой матчер всегда `false`) и регрессионный набор **`DeviceQuirksTest.kt`**, проверяющий изоляцию против всех эталонных устройств. В облачного ИИ-агента (`cloud/ai-fixer/fix_issue.py`) встроен жёсткий программный предохранитель **`validate_device_isolation()`**, который **блокирует** любые неизолированные глобальные правки аппаратно-зависимых файлов (`MainActivity.kt`, `VoiceButtonService.kt`, `IptvPlayerOverlay.kt`, `AdbManager.kt`, `AfrManager.kt`) без обёртки в `DeviceQuirks.kt` и юнит-теста.

14. **Откладывание живых жалоб пользователей из-за 2-часового cooldown (`Issue #2`, `#3`)**
    - *Проблема:* Голосовые жалобы с Mi Stick 4K (`Issue #2` и `#3`) дошли до GitHub, но были отложены 2-часовой защитой от цикла релизов из-за недавних ручных публикаций `v1.7.0` и `v1.7.1`.
    - *Решение:* В `.github/workflows/cloud-ai-fixer.yml` для живых пользовательских отчётов (`severity:user-bug`) и поведенческих аномалий (`severity:anomaly`) cooldown отключён — агент берёт их в работу немедленно; 30-минутный cooldown оставлен только для фоновых циклических крэшей.

---

## 3. Реализованный функционал по этапам (v1.4.0 → v1.8.1)

- **Этап 1–2 (v1.3.1 – v1.3.2):** Поддержка Android TV 9–14 / Google TV / HyperOS Zero-ADB, постоянный ключ подписи `Wladawa`, OTA-обновления с GitHub, пресет LAMPA, облачная телеметрия и автономный ИИ-агент.
- **Этап 3 (v1.4.0):** Переназначение аппаратных кнопок пульта (`RemoteButtonPolicy.kt`, `RemoteButtonManager.kt`, `RemoteButtonsOverlay`) и USB-монитор флешек с индикатором `💾 USB` в TopBar (`UsbStorageReceiver.kt`).
- **Этап 4 (v1.5.0 – v1.5.1):** Встроенный **IPTV Player Pro** — цифровой zapping `0–9`, 3-ступенчатое автопереподключение (`2.5 с → 4.5 с → 7.0 с`), меню `⚙ Настройки эфира` (зум/соотношение сторон, переключение аудиодорожек и субтитров через Media3 `TrackSelectionOverride`, AFR, избранное), D-Pad поиск каналов и фиксы громкости/микрофона.
- **v1.6.0:** Поведенческий детектор сбоев, трасса 20 нажатий пульта (`Key Trace`), интерактивная отправка багов голосом и текстом.
- **Этап 5 (v1.7.0 – v1.7.1):** **Персонализация рабочего стола и полок** (`DesktopPersonalization.kt`, `Stage5Overlays.kt`) — скрытие ненужных приложений и их возврат, включение/отключение отдельных полок с динамической перестройкой D-Pad фокуса, 3 размера плиток (`Компактные` / `Стандарт` / `Крупные`), быстрый доступ к **Wi-Fi и Bluetooth** (`QuickConnectivityHelper.kt`, иконка в TopBar) и архитектура строгой изоляции **`DeviceQuirks`**.
- **v1.8.0 – v1.8.1:** **Режим соразработчика с утверждением владельца** — любой эксплуатант может надиктовать голосом или написать в меню/веб-панели пожелание новой функции; облачный ИИ-архитектор за ~15 сек публикует понятное ТЗ в GitHub Issue с меткой `awaiting-approval` (не меняя код!), а после явного одобрения владельца `Wladawa` (комментарий `/approve` / `утверждаю` или метка `approved`) ИИ-разработчик реализует фичу, прогоняет юнит-тесты/линт/сборку и выпускает подписанный OTA-релиз. Также в `v1.8.1` изолированно решён перехват Netflix/Prime/PatchWall на Mi Stick 4K и устранён cooldown для `user-bug`.

---

## 4. Следующий шаг дорожной карты

- **Этап 6:** Детский режим и D-Pad PIN-защита выбранных приложений и системных настроек.
