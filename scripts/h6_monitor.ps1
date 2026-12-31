param(
    [string]$H6Ip = "192.168.20.192",
    [int]$H6Port = 8090,
    [hashtable[]]$Clients = @(
        @{ Name = "MiStick4K"; Ip = "192.168.20.191:5555" },
        @{ Name = "W2";        Ip = "192.168.20.188:5555" }
    ),
    [int]$IntervalSeconds = 5,
    [int]$DurationMinutes = 0, # 0 = run indefinitely until stopped
    [string]$LogDir = "logs\h6_monitor"
)

$ErrorActionPreference = "Continue"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$root = (Resolve-Path (Split-Path -Parent $PSScriptRoot)).Path
$outDir = Join-Path $root $LogDir
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$eventsFile  = Join-Path $outDir "events.jsonl"
$freezesFile = Join-Path $outDir "freezes.log"
$summaryFile = Join-Path $outDir "summary.md"

# Pre-connect ADB targets
& $adb connect "${H6Ip}:5555" | Out-Null
foreach ($c in $Clients) {
    & $adb connect $c.Ip | Out-Null
}

$startTime = Get-Date
$endTime = if ($DurationMinutes -gt 0) { $startTime.AddMinutes($DurationMinutes) } else { [DateTime]::MaxValue }

$prevClientState = @{}
$freezeStats = @{}
foreach ($c in $Clients) {
    $freezeStats[$c.Name] = @{
        TotalFreezes   = 0
        TotalStallSec  = 0
        BufferingHits  = 0
        StallHits      = 0
        Causes         = @{}
        LastPosMs      = -1L
        LastSampleTime = $null
        InFreeze       = $false
    }
}

$h6Stats = @{
    Samples      = 0
    ApiErrors    = 0
    PidChanges   = 0
    LastPid      = ""
    MaxTempCpu   = 0
    MaxTempGpu   = 0
    MinFreeMemMb = 99999
    MaxRssMb     = 0
    MaxLoad1     = 0.0
    MaxSpeedMb   = 0.0
    LowBufAlerts = 0
}

$lastSysCheck = [DateTime]::MinValue
$cachedH6Sys = @{
    Pid        = ""
    RssMb      = 0
    TempCpu    = 0
    TempGpu    = 0
    FreeMemMb  = 0
    Load1      = 0.0
    Uptime     = ""
    EthRxErr   = 0
    EthTxErr   = 0
}

function Log-Freeze {
    param([string]$Line)
    $ts = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
    $entry = "[$ts] $Line"
    Add-Content -Path $freezesFile -Value $entry -Encoding UTF8
    Write-Output $entry
}

function Write-LiveSummary {
    $now = Get-Date
    $elapsedMin = [math]::Round(($now - $startTime).TotalMinutes, 1)
    $lines = @(
        "# Мониторинг H6 TorrServer и воспроизведения на приставках",
        "",
        "- **Старт:** $($startTime.ToString('yyyy-MM-dd HH:mm:ss')) · **Обновлено:** $($now.ToString('yyyy-MM-dd HH:mm:ss')) (**$elapsedMin мин**, замеров: $($h6Stats.Samples))",
        "- **Сервер H6:** http://${H6Ip}:${H6Port} · PID: $($cachedH6Sys.Pid) (перезапусков: $($h6Stats.PidChanges), ошибок API: $($h6Stats.ApiErrors))",
        "- **Температура H6 (тек / макс):** CPU $($cachedH6Sys.TempCpu)°C / $($h6Stats.MaxTempCpu)°C · GPU $($cachedH6Sys.TempGpu)°C / $($h6Stats.MaxTempGpu)°C",
        "- **Память H6:** мин. свободно+кэш **$($h6Stats.MinFreeMemMb) МБ** · макс. RSS TorrServer **$($h6Stats.MaxRssMb) МБ**",
        "- **Нагрузка H6:** макс. Load1 **$($h6Stats.MaxLoad1)** · пик скорости торрентов **$([math]::Round($h6Stats.MaxSpeedMb,2)) МБ/с** · алертов низкого буфера: **$($h6Stats.LowBufAlerts)**",
        "",
        "## Статистика фризов по приставкам",
        "| Устройство | Всего фризов | Суммарно в ступоре | Buffering | Зависание позиции | Основные причины |",
        "|---|---:|---:|---:|---:|---|"
    )
    foreach ($c in $Clients) {
        $st = $freezeStats[$c.Name]
        $causesStr = if ($st.Causes.Count -gt 0) {
            ($st.Causes.GetEnumerator() | Sort-Object Value -Descending | ForEach-Object { "$($_.Key): $($_.Value)" }) -join ", "
        } else { "нет" }
        $lines += "| **$($c.Name)** | $($st.TotalFreezes) | $($st.TotalStallSec) с | $($st.BufferingHits) | $($st.StallHits) | $causesStr |"
    }
    Set-Content -Path $summaryFile -Value $lines -Encoding UTF8
}

Write-Output "H6 Monitor started -> $outDir (interval=${IntervalSeconds}s, duration=${DurationMinutes}m)"

while ((Get-Date) -lt $endTime) {
    $tickStart = Get-Date
    $h6Stats.Samples++

    # 1. Poll H6 TorrServer API (every tick)
    $torrentsList = @()
    $apiOk = $true
    $sumSpeedMb = 0.0
    $minBufMb = 99999.0
    $anyWorkingTorrent = $false

    try {
        $raw = Invoke-RestMethod -Uri "http://${H6Ip}:${H6Port}/torrents" -Method Post -ContentType "application/json" -Body '{"action":"list"}' -TimeoutSec 4
        foreach ($t in @($raw)) {
            $spdMb = [math]::Round(($t.download_speed / 1MB), 2)
            $bufMb = [math]::Round(($t.preloaded_bytes / 1MB), 1)
            $sumSpeedMb += $spdMb
            if ($t.stat_string -match "working|preload") {
                $anyWorkingTorrent = $true
                if ($bufMb -lt $minBufMb) { $minBufMb = $bufMb }
            }
            $torrentsList += @{
                title   = $t.title
                stat    = $t.stat_string
                spdMb   = $spdMb
                bufMb   = $bufMb
                peers   = $t.active_peers
                seeds   = $t.connected_seeders
            }
        }
        if ($sumSpeedMb -gt $h6Stats.MaxSpeedMb) { $h6Stats.MaxSpeedMb = $sumSpeedMb }
        if ($anyWorkingTorrent -and $minBufMb -lt 32.0) {
            $h6Stats.LowBufAlerts++
            Log-Freeze "H6_BUFFER_LOW: min_buf=${minBufMb}MB sum_spd=$([math]::Round($sumSpeedMb,2))MB/s"
        }
    } catch {
        $apiOk = $false
        $h6Stats.ApiErrors++
        Log-Freeze "H6_API_UNREACHABLE: $($_.Exception.Message)"
    }

    # 2. Poll H6 System Health via ADB every 30s
    if (((Get-Date) - $lastSysCheck).TotalSeconds -ge 30) {
        $lastSysCheck = Get-Date
        $sysOut = & $adb -s "${H6Ip}:5555" shell 'uptime; cat /sys/class/thermal/thermal_zone0/temp; cat /sys/class/thermal/thermal_zone1/temp; head -n 4 /proc/meminfo; ps | grep /data/torrserver_srv/torrserver' 2>$null
        if ($sysOut) {
            $joined = $sysOut -join "`n"
            if ($joined -match "load average:\s*([0-9\.]+)") {
                $cachedH6Sys.Load1 = [double]$Matches[1]
                if ($cachedH6Sys.Load1 -gt $h6Stats.MaxLoad1) { $h6Stats.MaxLoad1 = $cachedH6Sys.Load1 }
            }
            $temps = @($sysOut | Where-Object { $_ -match "^\d{2,5}$" })
            if ($temps.Count -ge 1) {
                $t0 = [int]$temps[0]; if ($t0 -gt 1000) { $t0 = [int]($t0 / 1000) }
                $cachedH6Sys.TempCpu = $t0
                if ($t0 -gt $h6Stats.MaxTempCpu) { $h6Stats.MaxTempCpu = $t0 }
            }
            if ($temps.Count -ge 2) {
                $t1 = [int]$temps[1]; if ($t1 -gt 1000) { $t1 = [int]($t1 / 1000) }
                $cachedH6Sys.TempGpu = $t1
                if ($t1 -gt $h6Stats.MaxTempGpu) { $h6Stats.MaxTempGpu = $t1 }
            }
            $mf = 0; $mc = 0
            if ($joined -match "MemFree:\s+(\d+)") { $mf = [int]([int]$Matches[1] / 1024) }
            if ($joined -match "Cached:\s+(\d+)")  { $mc = [int]([int]$Matches[1] / 1024) }
            $avail = $mf + $mc
            if ($avail -gt 0) {
                $cachedH6Sys.FreeMemMb = $avail
                if ($avail -lt $h6Stats.MinFreeMemMb) { $h6Stats.MinFreeMemMb = $avail }
            }
            if ($joined -match "root\s+(\d+)\s+\d+\s+\d+\s+(\d+).*torrserver") {
                $pidNow = $Matches[1]
                $rssMb = [int]([int]$Matches[2] / 1024)
                $cachedH6Sys.RssMb = $rssMb
                if ($rssMb -gt $h6Stats.MaxRssMb) { $h6Stats.MaxRssMb = $rssMb }
                if ($h6Stats.LastPid -ne "" -and $h6Stats.LastPid -ne $pidNow) {
                    $h6Stats.PidChanges++
                    Log-Freeze "H6_TORRSERVER_RESTARTED: old_pid=$($h6Stats.LastPid) new_pid=$pidNow"
                }
                $h6Stats.LastPid = $pidNow
                $cachedH6Sys.Pid = $pidNow
            }
        }
    }

    # 3. Poll Playback on every TV client (every tick)
    $clientSnapshots = @{}
    foreach ($c in $Clients) {
        $st = $freezeStats[$c.Name]
        $rawC = & $adb -s $c.Ip shell 'dumpsys media_session | grep state=PlaybackState | head -n 1; grep MemAvailable /proc/meminfo' 2>$null
        $state = -1; $posMs = -1L; $err = ""; $memMb = 0
        if ($rawC) {
            $j = $rawC -join " "
            if ($j -match "state=(\d+)") { $state = [int]$Matches[1] }
            if ($j -match "position=(-?\d+)") { $posMs = [long]$Matches[1] }
            if ($j -match "error=([^,\}]+)") { $err = $Matches[1].Trim() }
            if ($j -match "MemAvailable:\s+(\d+)") { $memMb = [int]([int]$Matches[1] / 1024) }
        }

        $isFreezeNow = $false
        $freezeType = ""
        if ($state -eq 6) {
            $isFreezeNow = $true
            $freezeType = "BUFFERING"
            $st.BufferingHits++
        } elseif ($state -eq 3 -and $st.LastPosMs -ge 0 -and $posMs -ge 0 -and $st.LastSampleTime -ne $null) {
            $dtSec = ((Get-Date) - $st.LastSampleTime).TotalSeconds
            $dPosMs = $posMs - $st.LastPosMs
            # If claiming PLAYING for >= 4s but playback position moved < 1200ms (and didn't seek backwards)
            if ($dtSec -ge 4.0 -and $dPosMs -ge 0 -and $dPosMs -lt 1200) {
                $isFreezeNow = $true
                $freezeType = "STALL_POS_STUCK"
                $st.StallHits++
            }
        }

        if ($isFreezeNow) {
            $st.TotalStallSec += $IntervalSeconds
            if (-not $st.InFreeze) {
                $st.TotalFreezes++
                $st.InFreeze = $true
                $cause = if (-not $apiOk) {
                    "H6_UNREACHABLE"
                } elseif ($anyWorkingTorrent -and $minBufMb -lt 32.0) {
                    "H6_TORRENT_BUFFER_EMPTY"
                } elseif ($sumSpeedMb -ge 8.5 -or $cachedH6Sys.Load1 -ge 4.5) {
                    "H6_100M_NET_OR_CPU_SATURATION"
                } else {
                    "TV_WIFI_OR_PLAYER_DECODER"
                }
                if (-not $st.Causes.ContainsKey($cause)) { $st.Causes[$cause] = 0 }
                $st.Causes[$cause]++
                $posSec = [int]($posMs / 1000)
                $posFmt = "{0:D2}:{1:D2}" -f [int]($posSec / 60), ($posSec % 60)
                Log-Freeze "FREEZE [$($c.Name)] type=$freezeType pos=$posFmt cause=$cause | h6_minBuf=${minBufMb}MB h6_spd=$([math]::Round($sumSpeedMb,2))MB/s h6_load=$($cachedH6Sys.Load1) h6_temp=$($cachedH6Sys.TempCpu)C tv_mem=${memMb}MB"
            }
        } else {
            if ($st.InFreeze) {
                Log-Freeze "RECOVERED [$($c.Name)] pos=${posMs}ms state=$state"
                $st.InFreeze = $false
            }
        }

        $st.LastPosMs = $posMs
        $st.LastSampleTime = Get-Date
        $clientSnapshots[$c.Name] = @{
            state  = $state
            posMs  = $posMs
            memMb  = $memMb
            freeze = $isFreezeNow
        }
    }

    # 4. Append JSONL event & refresh summary every 30s
    $eventObj = @{
        ts       = (Get-Date -Format "o")
        h6Ok     = $apiOk
        h6Sys    = $cachedH6Sys
        torrents = $torrentsList
        clients  = $clientSnapshots
    } | ConvertTo-Json -Depth 5 -Compress
    Add-Content -Path $eventsFile -Value $eventObj -Encoding UTF8

    if (($h6Stats.Samples % 6) -eq 1) {
        Write-LiveSummary
    }

    $sleepMs = ($IntervalSeconds * 1000) - [int](((Get-Date) - $tickStart).TotalMilliseconds)
    if ($sleepMs -gt 200) { Start-Sleep -Milliseconds $sleepMs }
}

Write-LiveSummary
Write-Output "H6 Monitor completed. Summary: $summaryFile"
