param(
    [Parameter(Mandatory = $true)]
    [string]$Token,
    [string]$Repo = "Wladawa/new-smart-tv",
    [string]$Branch = "main",
    [string]$CommitMessage = "Sync full New Smart source code, unit tests & cloud agent",
    [switch]$SkipWorkflows,
    [switch]$ForceOverwrite
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$headers = @{
    "Authorization"        = "Bearer $Token"
    "Accept"               = "application/vnd.github+json"
    "User-Agent"           = "NewSmart-Atomic-Pusher"
    "X-GitHub-Api-Version" = "2022-11-28"
}

$root = (Resolve-Path (Split-Path -Parent $PSScriptRoot)).Path
$stateFile = Join-Path $root ".cloud_sync_state.json"

$refResp = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/ref/heads/$Branch" -Headers $headers -Method Get
$headCommitSha = [string]$refResp.object.sha

# Защита от случайной перезаписи коммитов облачного ИИ-агента!
if (-not $ForceOverwrite -and (Test-Path $stateFile)) {
    try {
        $st = Get-Content $stateFile -Raw -Encoding UTF8 | ConvertFrom-Json
        $lastSynced = [string]$st.lastSyncedSha
        if (-not [string]::IsNullOrWhiteSpace($lastSynced) -and $lastSynced -ne $headCommitSha) {
            Write-Error "STOP! GitHub ($Branch) продвинулся вперёд (remote=$($headCommitSha.Substring(0,7)) != local_synced=$($lastSynced.Substring(0,7))). Возможно, облачный ИИ-агент внёс исправления! Сначала запустите: powershell -ExecutionPolicy Bypass -File scripts\sync_from_github.ps1 (или передайте -ForceOverwrite, если перезапись намеренна)."
            exit 2
        }
    } catch {
        if ($_.Exception.Message -like "STOP!*") { throw }
    }
}

$excludeDirs = @('.git', '.gradle', '.idea', 'build', 'app\build', 'signing', 'backups', 'release', 'captures', '.kotlin', 'tv_dump')
$excludeFiles = @('local.properties', 'keystore.properties', 'fixer_report.md', 'tv_ip.txt', '.cloud_sync_state.json', 'CLOUD_AGENT_STATE.md')

$files = Get-ChildItem -Path $root -Recurse -File | Where-Object {
    $rel = $_.FullName.Substring($root.Length + 1)
    foreach ($d in $excludeDirs) {
        if ($rel -eq $d -or $rel.StartsWith($d + '\')) { return $false }
    }
    if ($excludeFiles -contains $_.Name) { return $false }
    if ($_.Name -like '*.bak*') { return $false }
    if ($_.Extension -in @('.jks', '.keystore', '.apk', '.iml', '.zip')) { return $false }
    if ($SkipWorkflows -and $rel.StartsWith('.github\workflows\')) { return $false }
    return $true
} | Sort-Object FullName

Write-Output "Preparing atomic push of $($files.Count) clean files to $Repo ($Branch)..."

$commitResp = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/commits/$headCommitSha" -Headers $headers -Method Get
$baseTreeSha = $commitResp.tree.sha

$treeItems = New-Object System.Collections.ArrayList
$idx = 0
foreach ($f in $files) {
    $idx++
    $relUnix = $f.FullName.Substring($root.Length + 1).Replace('\', '/')
    $bytes = [System.IO.File]::ReadAllBytes($f.FullName)
    $b64 = [Convert]::ToBase64String($bytes)

    $blobPayload = @{
        content  = $b64
        encoding = "base64"
    } | ConvertTo-Json -Compress
    $blobBytes = [System.Text.Encoding]::UTF8.GetBytes($blobPayload)
    $blobResp = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/blobs" `
        -Headers $headers -Method Post -ContentType "application/json; charset=utf-8" -Body $blobBytes

    $mode = if ($relUnix -eq "gradlew") { "100755" } else { "100644" }
    [void]$treeItems.Add(@{
        path = $relUnix
        mode = $mode
        type = "blob"
        sha  = $blobResp.sha
    })
    if ($idx % 20 -eq 0 -or $idx -eq $files.Count) {
        Write-Output "Uploaded blobs: $idx / $($files.Count)"
    }
}

$treeBody = @{
    base_tree = $baseTreeSha
    tree      = $treeItems
} | ConvertTo-Json -Depth 6
$treeBytes = [System.Text.Encoding]::UTF8.GetBytes($treeBody)
$newTree = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/trees" `
    -Headers $headers -Method Post -ContentType "application/json; charset=utf-8" -Body $treeBytes

$newCommitBody = @{
    message = $CommitMessage
    tree    = $newTree.sha
    parents = @($headCommitSha)
} | ConvertTo-Json -Depth 4
$newCommitBytes = [System.Text.Encoding]::UTF8.GetBytes($newCommitBody)
$newCommit = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/commits" `
    -Headers $headers -Method Post -ContentType "application/json; charset=utf-8" -Body $newCommitBytes

$updateRefBody = @{
    sha   = $newCommit.sha
    force = $false
} | ConvertTo-Json -Compress
$updateRefBytes = [System.Text.Encoding]::UTF8.GetBytes($updateRefBody)
Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/refs/heads/$Branch" `
    -Headers $headers -Method Patch -ContentType "application/json; charset=utf-8" -Body $updateRefBytes | Out-Null

# Обновляем локальный маркер синхронизации после успешного пуша
$stateObj = @{
    repo          = $Repo
    branch        = $Branch
    lastSyncedSha = $newCommit.sha
    syncedAt      = (Get-Date -Format "o")
} | ConvertTo-Json -Depth 3
[System.IO.File]::WriteAllText($stateFile, $stateObj, (New-Object System.Text.UTF8Encoding($false)))

Write-Output "SUCCESS! Commit $($newCommit.sha) pushed to $Repo ($Branch)"
