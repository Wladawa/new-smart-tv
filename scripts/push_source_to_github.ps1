param(
    [Parameter(Mandatory = $true)]
    [string]$Token,
    [string]$Repo = "Wladawa/new-smart-tv",
    [string]$Branch = "main",
    [string]$CommitMessage = "Sync full New Smart v1.4.0 source code, unit tests & cloud agent",
    [switch]$SkipWorkflows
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
$excludeDirs = @('.git', '.gradle', '.idea', 'build', 'app\build', 'signing', 'backups', 'release', 'captures', '.kotlin', 'tv_dump')
$excludeFiles = @('local.properties', 'keystore.properties', 'fixer_report.md', 'tv_ip.txt')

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

$refResp = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/git/ref/heads/$Branch" -Headers $headers -Method Get
$headCommitSha = $refResp.object.sha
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

Write-Output "SUCCESS! Commit $($newCommit.sha) pushed to $Repo ($Branch)"
