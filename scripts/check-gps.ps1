# GPS 信号体检：一条命令判断"这台手机到底能不能收到卫星信号"。
# 兼容 Windows PowerShell 5.1 / PowerShell 7。
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File scripts/check-gps.ps1
#   powershell -ExecutionPolicy Bypass -File scripts/check-gps.ps1 -Seconds 120
#
# 建议：先在室内跑一次，再拿着手机到室外空旷处跑一次，对比结果。
#   - 室外能出点        -> GPS 正常，之前是室内收不到
#   - 室外信号仍是 0    -> 这台手机的 GPS 天线/硬件有问题，和 app 无关
param(
    [int]$Seconds = 60,
    [string]$Serial = "",
    [string]$Package = "com.augists.bikecomputer.debug"
)

$ErrorActionPreference = "Continue"

$root = Split-Path -Parent $PSScriptRoot
$adb = Join-Path $root ".tooling\android-sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { Write-Host "找不到 adb: $adb" -ForegroundColor Red; exit 2 }

# Windows 可能把 adb 默认端口 5037 划进保留区间（Hyper-V/WSL 会这么做），
# 表现是 WSAEACCES 10013、adb 起不来。这里自动换一个可用端口。
$adbPort = $null
$probe = (& $adb devices 2>&1 | Out-String)
if ($probe -notmatch "cannot connect to daemon" -and $probe -notmatch "failed to start daemon") {
    $adbPort = $null
} else {
    foreach ($candidate in 15037, 25037, 35037, 45037) {
        & $adb -P $candidate start-server 2>&1 | Out-Null
        Start-Sleep -Milliseconds 500
        $out = (& $adb -P $candidate devices 2>&1 | Out-String)
        if ($out -match "\sdevice$" -or $out -match "\sdevice\s") { $adbPort = $candidate; break }
    }
    if (-not $adbPort) {
        Write-Host "adb 服务起不来（端口被系统占用），请先执行：" -ForegroundColor Red
        Write-Host "  adb -P 15037 start-server" -ForegroundColor Yellow
        exit 2
    }
}
$script:AdbPort = $adbPort

if (-not $Serial) {
    $Serial = ((& $adb @(if ($adbPort) { @('-P', $adbPort) }) devices) |
        Select-String -Pattern "^(\S+)\s+device$" |
        ForEach-Object { $_.Matches[0].Groups[1].Value } |
        Select-Object -First 1)
}
if (-not $Serial) { Write-Host "没有在线的 adb 设备" -ForegroundColor Red; exit 2 }

function Adb {
    & $adb @(if ($script:AdbPort) { @('-P', $script:AdbPort) }) -s $Serial @args 2>&1
}

Write-Host "设备: $Serial" -ForegroundColor Cyan
Write-Host "采样 $Seconds 秒，请保持 app 在前台、屏幕亮着…" -ForegroundColor Cyan
Write-Host ""

Adb shell input keyevent KEYCODE_WAKEUP | Out-Null
Adb shell am force-stop $Package | Out-Null
Adb logcat -c | Out-Null
Adb shell am start -W -n "$Package/com.augists.bikecomputer.MainActivity" | Out-Null

$elapsed = 0
while ($elapsed -lt $Seconds) {
    Start-Sleep -Seconds 5
    $elapsed += 5
    $line = (Adb logcat -d -s LocSource:I | Select-String -Pattern "卫星 可见=" | Select-Object -Last 1)
    if ($line) {
        Write-Host ("  [{0,3}s] {1}" -f $elapsed, ($line.Line -replace ".*LocSource: ", ""))
    }
}

Write-Host ""
$log = (Adb logcat -d -s LocSource:I | Out-String)

$fixLines = @(($log -split "`n") | Where-Object { $_ -match "收到定位" })
$satLines = @(($log -split "`n") | Where-Object { $_ -match "卫星 可见=" })
$lastSat = if ($satLines.Count -gt 0) { $satLines[-1] } else { "" }

$visible = 0; $usedInFix = 0; $bestCn0 = 0.0
if ($lastSat -match "可见=(\d+)") { $visible = [int]$Matches[1] }
if ($lastSat -match "参与定位=(\d+)") { $usedInFix = [int]$Matches[1] }
if ($lastSat -match "最强信号=([0-9.]+)") { $bestCn0 = [double]$Matches[1] }

# 定位 provider 现状，排除"没权限 / 定位没开"这类配置问题
$locEnabled = ((Adb shell cmd location is-location-enabled) | Out-String).Trim()
$granted = ((Adb shell dumpsys package $Package | Select-String "ACCESS_FINE_LOCATION: granted=") |
    ForEach-Object { $_.Line.Trim() }) -join " "

Write-Host "──── 采集结果 ────"
Write-Host ("定位总开关        : {0}" -f $locEnabled)
Write-Host ("精确定位权限      : {0}" -f $granted)
Write-Host ("可见卫星          : {0}" -f $visible)
Write-Host ("参与定位卫星      : {0}" -f $usedInFix)
Write-Host ("最强信号强度      : {0} dB-Hz" -f $bestCn0)
Write-Host ("收到定位点次数    : {0}" -f $fixLines.Count)
Write-Host ""

if ($fixLines.Count -gt 0) {
    Write-Host "结论：GPS 正常工作 ✅" -ForegroundColor Green
    Write-Host "  能拿到定位点，可以开始骑行。"
    exit 0
}

if ($bestCn0 -gt 0) {
    Write-Host "结论：能收到卫星信号，但还没算出位置 ⏳" -ForegroundColor Yellow
    Write-Host "  信号 $bestCn0 dB-Hz。待在原地再等 30～60 秒，或者走到室外空旷处。"
    Write-Host "  如果信号长期低于 20 dB-Hz，基本就是室内/遮挡导致。"
    exit 1
}

Write-Host "结论：收不到任何卫星信号 ❌" -ForegroundColor Red
Write-Host "  可见 $visible 颗卫星，但信号强度全是 0 dB-Hz，参与定位 0 颗。"
Write-Host "  这说明 GNSS 接收机没有收到任何信号，常见原因按可能性排序："
Write-Host "    1. 在室内/车内/金属桌面上（最常见）—— 换到室外空旷处再跑一次本脚本"
Write-Host "    2. 手机保护壳/支架是金属的，或挡住了天线（一般在机身顶部）"
Write-Host "    3. 这台手机的 GPS 天线没接好或硬件异常 —— 同一位置用其它手机对比即可确认"
Write-Host ""
Write-Host "  请到室外空旷处再跑一次：powershell -ExecutionPolicy Bypass -File scripts/check-gps.ps1"
Write-Host "  如果室外结果仍是“信号强度 0 dB-Hz”，那就是这台机器的 GPS 硬件问题，与 app 无关。"
exit 3
