# GPS 定位链路真机端到端自检（不需要人站在室外）。
# 兼容 Windows PowerShell 5.1 / PowerShell 7。
<#
.SYNOPSIS
    GPS 定位链路真机端到端自检（不需要人站在室外）。

.DESCRIPTION
    专门覆盖 "打开 app 一直显示定位中" 这类问题的所有分支：

      用例 A  没有定位权限        -> 界面必须明确提示"需要定位权限"，并能一键去授权
      用例 A2 运行中补授权        -> 不重启 app 也要自动重新注册（watchdog 补注册）
      用例 B  系统定位开关关闭    -> 界面必须提示"系统定位已关闭"，打开后自动恢复注册
      用例 C  有定位              -> 界面变"GPS 已就绪"，开始骑行后能记录里程/时间
      用例 D  清理               -> 移除 mock provider，确认真实 GPS 能重新注册

    坐标是在最近一次真机位置（北京 39.9087,116.3975）附近用系统 test provider
    注入的模拟轨迹，只是为了让"定位成功"这条链路在不依赖室外信号的条件下可复现。
    脚本结束会移除 test provider，不会给手机留下 mock 定位。

.PARAMETER Serial
    adb 设备序列号。默认使用当前唯一在线的设备。

.PARAMETER Package
    应用包名。默认 debug 包。

.EXAMPLE
    pwsh -File scripts/verify-gps-e2e.ps1
#>
param(
    [string]$Serial = "",
    [string]$Package = "com.augists.bikecomputer.debug"
)

# adb 会把进度信息写到 stderr；Windows PowerShell 5.1 下 Stop 模式会把它当错误中断脚本，
# 所以这里用 Continue，真正的失败由 Assert-True / throw 负责。
$ErrorActionPreference = "Continue"

$root = Split-Path -Parent $PSScriptRoot
$adb = Join-Path $root ".tooling\android-sdk\platform-tools\adb.exe"
$outDir = Join-Path $root "artifacts\device\gps-e2e"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

if (-not (Test-Path $adb)) { throw "找不到 adb: $adb" }

# Windows 可能把 adb 默认端口 5037 划进保留区间（Hyper-V/WSL 会这么做），
# 表现是 WSAEACCES 10013、adb 起不来。这里自动换一个可用端口。
$script:AdbPort = $null
$probe = (& $adb devices 2>&1 | Out-String)
if ($probe -match "cannot connect to daemon" -or $probe -match "failed to start daemon") {
    foreach ($candidate in 15037, 25037, 35037, 45037) {
        & $adb -P $candidate start-server 2>&1 | Out-Null
        Start-Sleep -Milliseconds 500
        $out = (& $adb -P $candidate devices 2>&1 | Out-String)
        if ($out -match "\sdevice") { $script:AdbPort = $candidate; break }
    }
    if (-not $script:AdbPort) { throw "adb 服务起不来（端口被系统占用），请先执行 adb -P 15037 start-server" }
}

if (-not $Serial) {
    $Serial = ((& $adb @(if ($script:AdbPort) { @('-P', $script:AdbPort) }) devices |
        Select-String -Pattern "^(\S+)\s+device$" |
        ForEach-Object { $_.Matches[0].Groups[1].Value } |
        Select-Object -First 1))
}
if (-not $Serial) { throw "没有在线的 adb 设备" }

$script:failures = 0
$script:passed = 0

function Invoke-Adb {
    # 不声明参数：否则 -W / -c 这类 adb 参数会被 PowerShell 当成函数参数解析
    & $adb @(if ($script:AdbPort) { @('-P', $script:AdbPort) }) -s $Serial @args 2>&1
}

function Step {
    param([string]$Name)
    Write-Host ""
    Write-Host "=== $Name ===" -ForegroundColor Cyan
}

function Save-Ui {
    param([string]$Name)
    $remote = "/sdcard/gps-e2e-$Name.xml"
    Invoke-Adb shell uiautomator dump $remote | Out-Null
    $local = Join-Path $outDir "$Name.xml"
    Invoke-Adb pull $remote $local | Out-Null
    return $local
}

function Get-UiTexts {
    param([string]$Path)
    $raw = Get-Content $Path -Raw -Encoding UTF8
    return @([regex]::Matches($raw, 'text="([^"]+)"') | ForEach-Object { $_.Groups[1].Value })
}

function Test-UiText {
    param([string]$Path, [string]$Pattern)
    return @((Get-UiTexts $Path) | Where-Object { $_ -match $Pattern }).Count -gt 0
}

function Get-UiCenter {
    param([string]$Path, [string]$Text)
    $raw = Get-Content $Path -Raw -Encoding UTF8
    $m = [regex]::Match(
        $raw,
        '<node[^>]*text="' + [regex]::Escape($Text) + '"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'
    )
    if (-not $m.Success) { throw "UI 里找不到 '$Text' 的可点击区域" }
    # 注意优先级：PowerShell 里逗号的优先级高于除法，必须先把每个坐标算完再组合
    $cx = [int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2)
    $cy = [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)
    return $cx, $cy
}

function Assert-True {
    param([string]$Description, [bool]$Condition, [string]$Detail = "")
    if ($Condition) {
        $script:passed++
        Write-Host "  PASS  $Description" -ForegroundColor Green
    } else {
        $script:failures++
        Write-Host "  FAIL  $Description  $Detail" -ForegroundColor Red
    }
}

function Wait-Seconds {
    param([double]$Seconds)
    Start-Sleep -Milliseconds ([int]($Seconds * 1000))
}

function Get-LocSourceLog {
    return (Invoke-Adb logcat -d -s "LocSource:*" | Out-String)
}

function Start-App {
    Invoke-Adb shell input keyevent KEYCODE_WAKEUP | Out-Null
    Invoke-Adb shell am force-stop $Package | Out-Null
    Invoke-Adb logcat -c | Out-Null
    Invoke-Adb shell am start -W -n "$Package/com.augists.bikecomputer.MainActivity" | Out-Null
}

function Invoke-MockLocation {
    param([double]$Lat, [double]$Lon)
    Invoke-Adb shell cmd location providers set-test-provider-location gps --location "$Lat,$Lon" --accuracy 5 | Out-Null
}

# ── 前置清理：去掉上次遗留的 mock，恢复定位开关 ─────────────────────────
Step "0. 清理前置状态"
Invoke-Adb shell cmd location providers remove-test-provider gps | Out-Null
Invoke-Adb shell cmd location set-location-enabled true | Out-Null
Invoke-Adb shell pm grant $Package android.permission.ACCESS_COARSE_LOCATION | Out-Null
Invoke-Adb shell pm grant $Package android.permission.POST_NOTIFICATIONS | Out-Null
Wait-Seconds 1

# ── 用例 A：没有定位权限 ────────────────────────────────────────────────
Step "A. 没有定位权限"
Invoke-Adb shell pm revoke $Package android.permission.ACCESS_FINE_LOCATION | Out-Null
Invoke-Adb shell pm revoke $Package android.permission.ACCESS_COARSE_LOCATION | Out-Null
Start-App
Wait-Seconds 4
$ui = Save-Ui "a-nopermission"
Assert-True "无权限时提示'需要定位权限'" (Test-UiText $ui "需要定位权限")
Assert-True "无权限时给出'去开启权限'入口" (Test-UiText $ui "去开启权限")

# ── 用例 A2：不重启 app，直接补授权，watchdog 必须补注册 ────────────────
Step "A2. 运行中补授权（不重启 app）"
Invoke-Adb shell pm grant $Package android.permission.ACCESS_FINE_LOCATION | Out-Null
Invoke-Adb shell pm grant $Package android.permission.ACCESS_COARSE_LOCATION | Out-Null
Wait-Seconds 7
$ui = Save-Ui "a2-after-grant"
$log = Get-LocSourceLog
Assert-True "授权后自动补注册（watchdog 补注册）" ($log -match "补注册")
Assert-True "授权后不再显示'需要定位权限'" (-not (Test-UiText $ui "需要定位权限"))
Assert-True "进入搜星/就绪状态，而不是停在旧文案" (Test-UiText $ui "正在搜星|GPS 已就绪|粗略定位|没有收到任何卫星信号")
Assert-True "真实 GPS 已注册（logcat 有 已注册）" ($log -match "已注册 provider=gps")

# ── 用例 B：系统定位开关关闭 -> 打开 ────────────────────────────────────
Step "B. 系统定位开关关闭后重新打开"
Invoke-Adb shell cmd location set-location-enabled false | Out-Null
Start-App
Wait-Seconds 5
$ui = Save-Ui "b-disabled"
Assert-True "定位关闭时提示'系统定位已关闭'" (Test-UiText $ui "系统定位已关闭")
Assert-True "定位关闭时给出'去开启定位'入口" (Test-UiText $ui "去开启定位")

Invoke-Adb shell cmd location set-location-enabled true | Out-Null
Wait-Seconds 8
$ui = Save-Ui "b-reenabled"
$log = Get-LocSourceLog
Assert-True "重新打开定位后自动补注册" ($log -match "补注册")
Assert-True "不再显示'系统定位已关闭'" (-not (Test-UiText $ui "系统定位已关闭"))
Assert-True "恢复为搜星/就绪状态" (Test-UiText $ui "正在搜星|GPS 已就绪|粗略定位|没有收到任何卫星信号")

# ── 用例 C：可以拿到定位 -> 开始骑行 -> 有里程 -> 结束 ──────────────────
Step "C. 拿到定位后开始骑行"
Invoke-Adb shell am force-stop $Package | Out-Null
Invoke-Adb shell cmd location providers add-test-provider gps --accuracy 1 --supportsSpeed --supportsBearing --supportsAltitude | Out-Null
Invoke-MockLocation 39.908692 116.397477
Start-App
Wait-Seconds 6
$ui = Save-Ui "c-ready"
Assert-True "有定位后界面显示'GPS 已就绪'" (Test-UiText $ui "GPS 已就绪")

$point = Get-UiCenter -Path $ui -Text "开始骑行"
Invoke-Adb shell input tap $point[0] $point[1] | Out-Null
Wait-Seconds 4
$ui = Save-Ui "c-recording"
Assert-True "开始骑行后进入'记录中'" (Test-UiText $ui "记录中")
$durationBefore = @((Get-UiTexts $ui) | Where-Object { $_ -match '^\d+:\d{2}$' }) | Select-Object -First 1

# 约 10 m/s（36 km/h）的移动轨迹，每次间隔略大于 1 秒，避免被当成 GPS 尖刺丢掉
$lat = 39.908692
$lon = 116.397477
for ($i = 1; $i -le 15; $i++) {
    $lat += 0.00009
    Invoke-MockLocation $lat $lon
    Wait-Seconds 1.1
}
Wait-Seconds 2
$ui = Save-Ui "c-moved"
$texts = Get-UiTexts $ui
$distanceValues = @($texts | Where-Object { $_ -match '^\d+\.\d{2}$' } | ForEach-Object { [double]$_ })
$distance = ($distanceValues | Measure-Object -Maximum).Maximum
Assert-True "骑行中里程随定位增加（>0.10 km）" ($distance -ge 0.10) "实际=$distance"
$durationAfter = @($texts | Where-Object { $_ -match '^\d+:\d{2}$' }) | Select-Object -First 1
Assert-True "骑行计时在走" ($durationAfter -ne $durationBefore) "$durationBefore -> $durationAfter"

# 骑行界面默认锁屏（防误触），长按解锁后才能点按钮
Invoke-Adb shell input swipe 400 800 400 800 1200 | Out-Null
Wait-Seconds 2
$ui = Save-Ui "c-unlocked"
Assert-True "长按后解锁，按钮可操作" (-not (Test-UiText $ui "已锁定"))

# 结束骑行
$stopPoint = Get-UiCenter -Path $ui -Text "结束"
Invoke-Adb shell input tap $stopPoint[0] $stopPoint[1] | Out-Null
Wait-Seconds 2
$ui = Save-Ui "c-confirm"
Assert-True "结束前弹出确认对话框" (Test-UiText $ui "结束本次骑行")
$confirm = Get-UiCenter -Path $ui -Text "确定"
Invoke-Adb shell input tap $confirm[0] $confirm[1] | Out-Null
Wait-Seconds 4
$ui = Save-Ui "c-finished"
Assert-True "结束后离开骑行界面（回到首页/详情）" (-not (Test-UiText $ui "记录中"))

# ── 用例 D：清理 mock，确认真实 GPS 恢复 ────────────────────────────────
Step "D. 清理 mock 定位并确认真实 GPS 恢复"
Invoke-Adb shell cmd location providers remove-test-provider gps | Out-Null
Invoke-Adb shell am force-stop $Package | Out-Null
Invoke-Adb logcat -c | Out-Null
Invoke-Adb shell am start -W -n "$Package/com.augists.bikecomputer.MainActivity" | Out-Null
Wait-Seconds 6
$ui = Save-Ui "d-real-gps"
$log = Get-LocSourceLog
$dump = (Invoke-Adb shell dumpsys location | Out-String)
Assert-True "mock provider 已移除（dumpsys 里没有 [mock]）" (-not ($dump -match "gps provider \[mock\]"))
Assert-True "真实 GPS 注册成功" ($log -match "已注册 provider=gps")
Assert-True "真实 GPS 下界面是搜星/就绪（不是报错态）" (Test-UiText $ui "正在搜星|GPS 已就绪|信号丢失|粗略定位|没有收到任何卫星信号")
Invoke-Adb shell am force-stop $Package | Out-Null

# ── 汇总 ────────────────────────────────────────────────────────────────
Write-Host ""
Write-Host ("=" * 56)
if ($script:failures -eq 0) {
    Write-Host "全部通过：$($script:passed) 项检查" -ForegroundColor Green
    exit 0
} else {
    Write-Host "失败 $($script:failures) 项 / 通过 $($script:passed) 项" -ForegroundColor Red
    Write-Host "UI dump 和日志都在 $outDir"
    exit 1
}
