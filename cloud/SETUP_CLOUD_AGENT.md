# Облачная диагностика и автономный ИИ-агент обновлений New Smart

Эта система замыкает цикл **«ТВ → Облачный приёмник → GitHub Issue → ИИ-агент → Тесты и подпись → OTA-обновление на ТВ»** без хранения секретов в APK.

---

## Архитектура
1. **На телевизоре (`DiagnosticsReporter.kt` + `DiagnosticsSanitizer.kt`):**
   - Автоматически перехватывает фатальные крэши (`UncaughtException`) и нефатальные сбои (микрофон/голос, watchdog, Accessibility, ошибки запуска).
   - Вырезает все API-ключи, токены и email, ограничивает отправку (1 раз в 6 ч на один `fingerprint`, макс. 5/сутки).
   - Кнопка **«🛠️ Отправить логи неисправностей в облако»** в Настройках, голосовая команда **«отправь диагностику»** и веб-панель `:8080`.
2. **Приёмник в облаке (`cloud/telemetry-worker/` — Cloudflare Worker, бесплатно 100 000 запросов/день):**
   - Проверяет `HMAC-SHA256` подпись, повторно очищает секреты, дедуплицирует по `fingerprint` и создаёт Issue с меткой `auto-bug` в `Wladawa/new-smart-tv`.
3. **Облачный ИИ-агент (`.github/workflows/cloud-ai-fixer.yml` + `cloud/ai-fixer/fix_issue.py`):**
   - Автоматически запускается по метке `auto-bug` (или вручную через `Actions → Cloud AI Fixer`).
   - Анализирует отчёт с учётом `AGENTS.md`, точечно правит только безопасные `.kt`-файлы (не более 4 файлов / 250 строк), прогоняет `testDebugUnitTest`, `lintVitalRelease` и `assembleRelease`.
   - При высокой уверенности и зелёной сборке — поднимает `versionCode`/`versionName`, подписывает APK постоянным ключом `Wladawa` из GitHub Secrets и публикует новый релиз OTA!
   - Если баг неоднозначный или сборка не прошла — откатывает правки, пишет полный разбор в Issue и ставит метку `ai-needs-human`.

---

## Шаг 1. Настройка GitHub Secrets в `Wladawa/new-smart-tv`
Откройте `https://github.com/Wladawa/new-smart-tv/settings/secrets/actions` и добавьте 7 секретов:

| Secret | Значение |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | Base64 файла `signing\new_smart_release.jks` (команда ниже) |
| `KEYSTORE_PASSWORD` | `storePassword` из `keystore.properties` |
| `KEY_ALIAS` | `keyAlias` из `keystore.properties` |
| `KEY_PASSWORD` | `keyPassword` из `keystore.properties` |
| `DEFAULT_GEMINI_API_KEY` | Ваш ключ Gemini из `local.properties` (также используется ИИ-агентом) |
| `DIAGNOSTICS_ENDPOINT_URL` | URL вашего Cloudflare Worker, например `https://new-smart-telemetry.<account>.workers.dev/report` |
| `DIAGNOSTICS_APP_SECRET` | Придуманная длинная случайная строка (та же, что `APP_SHARED_SECRET` в Cloudflare Worker) |

Команда PowerShell для копирования `RELEASE_KEYSTORE_BASE64` в буфер обмена:
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("signing\new_smart_release.jks")) | Set-Clipboard
```

Также в `Settings → Actions → General → Workflow permissions` включите **Read and write permissions**.

---

## Шаг 2. Деплой бесплатного Cloudflare Worker (1 раз, ~2 минуты)
```powershell
cd cloud\telemetry-worker
npx wrangler login
npx wrangler secret put GITHUB_TOKEN
# Вставьте Fine-Grained PAT с правом Issues: Read & Write для Wladawa/new-smart-tv
npx wrangler secret put APP_SHARED_SECRET
# Вставьте ту же случайную строку, что и DIAGNOSTICS_APP_SECRET
npx wrangler deploy
```

После деплоя пропишите полученные значения в локальный `local.properties`:
```properties
DIAGNOSTICS_ENDPOINT_URL=https://new-smart-telemetry.<ваш-аккаунт>.workers.dev/report
DIAGNOSTICS_APP_SECRET=<ваша-случайная-строка>
```
(Или введите их прямо с телефона на `http://<IP_ТВ>:8080` в блоке «Облачная диагностика» без пересборки APK!)

---

## Шаг 3. Пуш исходного кода в `Wladawa/new-smart-tv`
Убедитесь, что `.gitignore` исключает `local.properties`, `keystore.properties`, `signing/`, `backups/` (уже настроено), и отправьте проект в `main` — после этого облачный агент и автосборка полностью активны!
