param(
    [string]$Token = "",
    [string]$Repo = "Wladawa/new-smart-tv",
    [string]$Branch = "main",
    [switch]$StatusOnly
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$root = (Resolve-Path (Split-Path -Parent $PSScriptRoot)).Path
$stateFile = Join-Path $root ".cloud_sync_state.json"
$reportFile = Join-Path $root "CLOUD_AGENT_STATE.md"

$headers = @{
    "Accept"               = "application/vnd.github+json"
    "User-Agent"           = "NewSmart-TwoWay-Sync"
    "X-GitHub-Api-Version" = "2022-11-28"
}
if (-not [string]::IsNullOrWhiteSpace($Token)) {
    $headers["Authorization"] = "Bearer $Token"
}

$lastSha = ""
if (Test-Path $stateFile) {
    try {
        $st = Get-Content $stateFile -Raw -Encoding UTF8 | ConvertFrom-Json
        $lastSha = [string]$st.lastSyncedSha
    } catch {}
}

$refResp = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/ref/heads/$Branch" -Headers $headers
$remoteSha = [string]$refResp.object.sha

$commits = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/commits?sha=$Branch&per_page=15" -Headers $headers
$newCommits = @()
foreach ($c in $commits) {
    if ($c.sha -eq $lastSha) { break }
    $newCommits += $c
}

$cloudCommits = @($newCommits | Where-Object {
    $_.commit.author.name -like "*Cloud Agent*" -or $_.commit.message -match "^(fix|feat)\(#\d+\):"
})

$downloadedFiles = New-Object System.Collections.ArrayList
if (-not $StatusOnly -and $lastSha -ne "" -and $remoteSha -ne $lastSha -and $newCommits.Count -gt 0) {
    Write-Output "Remote $Repo ($Branch) is ahead by $($newCommits.Count) commit(s) (Cloud Agent: $($cloudCommits.Count)). Syncing changed files..."
    $compare = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/compare/${lastSha}...${remoteSha}" -Headers $headers
    $ts = Get-Date -Format "yyyyMMdd_HHmmss"
    $backupDir = Join-Path $root "backups\pre_sync_$ts"

    foreach ($f in $compare.files) {
        $rel = [string]$f.filename
        if ($rel -match '^(local\.properties|keystore\.properties|signing/|backups/|release/|\.cloud_sync_state\.json)') {
            continue
        }
        $localPath = Join-Path $root ($rel.Replace('/', '\'))
        if ($f.status -eq "removed") {
            Write-Output "  [SKIP REMOVE] $rel (kept locally for safety)"
            continue
        }
        if (Test-Path $localPath) {
            $bkTarget = Join-Path $backupDir ($rel.Replace('/', '\'))
            New-Item -ItemType Directory -Path (Split-Path -Parent $bkTarget) -Force | Out-Null
            Copy-Item -Path $localPath -Destination $bkTarget -Force
        }
        New-Item -ItemType Directory -Path (Split-Path -Parent $localPath) -Force | Out-Null
        $contentMeta = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/contents/${rel}?ref=${remoteSha}" -Headers $headers
        $rawBytes = [Convert]::FromBase64String(($contentMeta.content -replace '\s', ''))
        [System.IO.File]::WriteAllBytes($localPath, $rawBytes)
        [void]$downloadedFiles.Add($rel)
        Write-Output "  [SYNCED] $rel ($($rawBytes.Length) bytes)"
    }
}

# Fetch latest OTA release and recent Issues so Antigravity sees the complete cloud picture
$latestReleaseTag = "unknown"
$latestReleaseDate = ""
try {
    $relObj = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" -Headers $headers
    $latestReleaseTag = $relObj.tag_name
    $latestReleaseDate = $relObj.published_at
} catch {}

$issues = @()
try {
    $issues = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/issues?state=all&per_page=10" -Headers $headers
} catch {}

$openIssues = @($issues | Where-Object { $_.state -eq "open" -and $null -eq $_.pull_request })
$awaitingApproval = @($openIssues | Where-Object { ($_.labels | ForEach-Object { $_.name }) -contains "awaiting-approval" })

$md = New-Object System.Text.StringBuilder
[void]$md.AppendLine("# Синхронизация с облачным ИИ-агентом New Smart")
[void]$md.AppendLine("")
[void]$md.AppendLine("- **Время синхронизации:** $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')")
[void]$md.AppendLine("- **GitHub HEAD (`$Branch`):** ``$($remoteSha.Substring(0,7))``")
[void]$md.AppendLine("- **Последний OTA-релиз:** ``$latestReleaseTag`` ($latestReleaseDate)")
[void]$md.AppendLine("- **Новых коммитов подтянуто:** $($newCommits.Count) (из них от Cloud Agent: $($cloudCommits.Count))")
if ($downloadedFiles.Count -gt 0) {
    [void]$md.AppendLine("- **Обновлённые локальные файлы:** $($downloadedFiles -join ', ')")
}
[void]$md.AppendLine("")
[void]$md.AppendLine("## Последние коммиты в GitHub (`main`)")
foreach ($c in ($commits | Select-Object -First 8)) {
    $firstLine = ($c.commit.message -split "`n")[0]
    $author = $c.commit.author.name
    $dt = $c.commit.author.date
    [void]$md.AppendLine("- ``$($c.sha.Substring(0,7))`` **$author** ($dt): $firstLine")
}
[void]$md.AppendLine("")
[void]$md.AppendLine("## Открытые Issues и пожелания на утверждении")
if ($openIssues.Count -eq 0) {
    [void]$md.AppendLine("- Нет открытых Issues.")
} else {
    foreach ($i in $openIssues) {
        $lbls = ($i.labels | ForEach-Object { $_.name }) -join ", "
        [void]$md.AppendLine("- **#$($i.number)** [$lbls] $($i.title)")
    }
}
if ($awaitingApproval.Count -gt 0) {
    [void]$md.AppendLine("")
    [void]$md.AppendLine("> **Ожидают утверждения владельца (`/approve` или метка `approved`):** $($awaitingApproval.Count) шт.")
}

[System.IO.File]::WriteAllText($reportFile, $md.ToString(), (New-Object System.Text.UTF8Encoding($false)))

if (-not $StatusOnly) {
    $stateObj = @{
        repo          = $Repo
        branch        = $Branch
        lastSyncedSha = $remoteSha
        syncedAt      = (Get-Date -Format "o")
        latestRelease = $latestReleaseTag
    } | ConvertTo-Json -Depth 3
    [System.IO.File]::WriteAllText($stateFile, $stateObj, (New-Object System.Text.UTF8Encoding($false)))
}

Write-Output "SYNC_OK HEAD=$($remoteSha.Substring(0,7)) LATEST_OTA=$latestReleaseTag NEW_COMMITS=$($newCommits.Count) CLOUD_COMMITS=$($cloudCommits.Count) UPDATED_FILES=$($downloadedFiles.Count) OPEN_ISSUES=$($openIssues.Count)"
