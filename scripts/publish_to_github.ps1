param(
    [Parameter(Mandatory = $true)]
    [string]$Token,
    [string]$Repo = "Wladawa/new-smart-tv",
    [string]$Tag = "v1.3.1",
    [string]$ReleaseName = "New Smart v1.3.1"
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$headers = @{
    "Authorization"        = "Bearer $Token"
    "Accept"               = "application/vnd.github+json"
    "User-Agent"           = "SmartTVTuner-Publisher"
    "X-GitHub-Api-Version" = "2022-11-28"
}

function Upload-RepoFile {
    param(
        [string]$LocalPath,
        [string]$RemotePath,
        [string]$CommitMessage
    )
    if (-not (Test-Path $LocalPath)) {
        throw "File not found: $LocalPath"
    }
    $bytes = [System.IO.File]::ReadAllBytes((Resolve-Path $LocalPath))
    $b64 = [Convert]::ToBase64String($bytes)

    $sha = $null
    try {
        $existing = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/contents/$RemotePath" -Headers $headers -Method Get
        $sha = $existing.sha
    } catch {
        # File does not exist yet
    }

    $payload = @{
        message = $CommitMessage
        content = $b64
        branch  = "main"
    }
    if ($sha) { $payload.sha = $sha }

    $jsonBytes = [System.Text.Encoding]::UTF8.GetBytes(($payload | ConvertTo-Json -Depth 5))
    Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/contents/$RemotePath" `
        -Headers $headers -Method Put -ContentType "application/json; charset=utf-8" -Body $jsonBytes | Out-Null
    Write-Output "OK file: $RemotePath"
}

$root = Split-Path -Parent $PSScriptRoot
Upload-RepoFile -LocalPath (Join-Path $root "README.md") -RemotePath "README.md" -CommitMessage "Update README.md for New Smart $Tag"
Upload-RepoFile -LocalPath (Join-Path $root "REPORT.md") -RemotePath "REPORT.md" -CommitMessage "Add full technical report (REPORT.md) for $Tag"
Upload-RepoFile -LocalPath (Join-Path $root "AGENTS.md") -RemotePath "AGENTS.md" -CommitMessage "Sync AGENTS.md knowledge base ($Tag)"
Upload-RepoFile -LocalPath (Join-Path $root "VERIFY_DEVICE_PROMPT.md") -RemotePath "VERIFY_DEVICE_PROMPT.md" -CommitMessage "Add full TV verification prompt for Antigravity"
Upload-RepoFile -LocalPath (Join-Path $root "docs\New_Smart_Technical_Report.docx") -RemotePath "docs/New_Smart_Technical_Report.docx" -CommitMessage "Upload DOCX technical report"
Upload-RepoFile -LocalPath (Join-Path $root "lampa_backup\settings.backup") -RemotePath "lampa_backup/settings.backup" -CommitMessage "Sync clean Lampa settings.backup preset"
Upload-RepoFile -LocalPath (Join-Path $root "lampa_backup\storage.backup") -RemotePath "lampa_backup/storage.backup" -CommitMessage "Sync clean Lampa storage.backup preset (plugins + jac.red)"
Upload-RepoFile -LocalPath (Join-Path $root "lampa_backup\version.txt") -RemotePath "lampa_backup/version.txt" -CommitMessage "Update Lampa preset version"

$releaseBody = @"
Единый релиз **New Smart $Tag** (`versionCode = 7`, ~4.93 МБ, R8 release, постоянный релизный ключ `CN=New Smart, O=Wladawa`) для Android TV и Google TV.

### Что исправлено и улучшено в $Tag
- **Исправлен голосовой ввод «через раз» на Xiaomi TV Android 14 (`MiTV-MZTU0`, HyperOS) и Google TV (`MiTV-AFKR0`):**
  - `SpeechRecognizer` теперь гарантированно освобождается сразу после каждого `onResults` и `onError` (с паузой на освобождение Bluetooth-микрофона/TTS, автоповтором при `ERROR_RECOGNIZER_BUSY`/`ERROR_AUDIO` и 15-секундным watchdog-таймером). Больше не нужно нажимать «Домой» после каждого запроса!
  - `GlassOverlayHost` (`Dialog`) перехватывает кнопки микрофона (`KEYCODE_ASSIST` / `VOICE_ASSIST` / `SEARCH`) напрямую поверх открытого ИИ-чата; `VoiceButtonService` поглощает и `ACTION_UP`, чтобы `PhoneWindowManager` Xiaomi не открывал системный Google Assistant при отпускании кнопки, и никогда не шлёт `GLOBAL_ACTION_BACK` поверх активного `SpeechRecognizer`.
  - Добавлен Android 14 BAL-безопасный запуск активности из `VoiceButtonService` и список исключений системных пакетов Xiaomi HyperOS (`com.xiaomi.gtv.settings`, `com.xiaomi.tvqs.overseas`, `com.xiaomi.tv.settings`, `com.xiaomi.tv.tvplayer`).
- **Исправлен перехват кнопки «Домой» на Google TV 11 (`MiTV-AFKR0`):** автоматическое отключение `com.google.android.tungsten.setupwraith/.RecoveryActivity` при закреплении New Smart через ADB (и восстановление при возврате к стоковому лаунчеру), плюс защита в `VoiceButtonService`.
- **Оптимизация под Android 14 Google TV с 2 ГБ ОЗУ (`MiTV-MZTU0`):** автоматическое распознавание ТВ-панелей `MiTV-MZ*` и экономный профиль памяти (`LOW_RAM`), чтобы система не выгружала `VoiceButtonService`.
- **Все функции v1.3 сохранены:** EPG в IPTV, автопрогрев TorrServe, QR-бэкап профиля `:8080`, пресет Lampa с GitHub, расширенные голосовые команды, постоянная релизная подпись `Wladawa` (обновление поверх `v1.3` без удаления!).

Документация и промпт автопроверки на ТВ: `README.md`, `REPORT.md`, `AGENTS.md`, `VERIFY_DEVICE_PROMPT.md`.
"@

$release = $null
try {
    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/tags/$Tag" -Headers $headers -Method Get
    Write-Output "Existing release found: $Tag (id=$($release.id))"
} catch {
    $relPayload = @{
        tag_name         = $Tag
        target_commitish = "main"
        name             = $ReleaseName
        body             = $releaseBody
        draft            = $false
        prerelease       = $false
    }
    $relBytes = [System.Text.Encoding]::UTF8.GetBytes(($relPayload | ConvertTo-Json -Depth 5))
    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases" `
        -Headers $headers -Method Post -ContentType "application/json; charset=utf-8" -Body $relBytes
    Write-Output "Created release: $Tag (id=$($release.id))"
}

# Remove existing New_Smart.apk asset on this release if re-uploading
foreach ($a in $release.assets) {
    if ($a.name -eq "New_Smart.apk") {
        Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/assets/$($a.id)" -Headers $headers -Method Delete | Out-Null
        Write-Output "Replaced old New_Smart.apk asset"
    }
}

$apkPath = Join-Path $root "release\New_Smart.apk"
$uploadUrl = ($release.upload_url -replace "\{\?name,label\}", "") + "?name=New_Smart.apk"
$uploadHeaders = $headers.Clone()
$uploadHeaders["Content-Type"] = "application/vnd.android.package-archive"
$apkBytes = [System.IO.File]::ReadAllBytes($apkPath)
$uploaded = Invoke-RestMethod -Uri $uploadUrl -Headers $uploadHeaders -Method Post -Body $apkBytes
Write-Output ("UPLOADED APK: " + $uploaded.browser_download_url + " (" + $uploaded.size + " bytes)")
