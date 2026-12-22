# 定位（GPS）问题排查与自动化验证

## 当前版本自检

先检查系统定位和应用的精确位置权限，再到室外开阔处看卫星参与定位数。若首页已显示 GPS 就绪但轨迹缺点，请对照水平精度判断。

| 观察到的现象 | 当前处理 |
|---|---|
| 地图有位置，但仍在等 GPS | 网络或融合位置可更新地图，不能写入精确轨迹 |
| GPS 来源，水平精度数值大于 20 米且不超过 60 米 | 可显示已定位，记录器仍会忽略该点 |
| 精度满足记录条件，里程没变 | 检查是否暂停，或单步距离小于 0.5 米、超过 200 米 |
| 轮速计有速度和里程，但没有轨迹 | 轮速只能补距离。GPS 恢复后会扣除这段时间已累计的轮速里程 |

定位状态和骑行轨迹分开验证。自动化测试覆盖权限、定位注册、暂停和补距逻辑。真实搜星和外设交接仍需户外验证。参考[技术方案](02-tech-design.md#定位和轮速)。

## 历史排查记录

以下保留当时的故障、测试数量和设备日志。当前构建与测试结果见 [README](../README.md#测试与文档)。

> 对应故障：打开 app 后一直显示"定位中"，从来没有定位成功过。

## 现象

用户反馈：装上 app、授权定位后，表盘一直显示"定位中"，从来没有变成
"GPS 已就绪"；也没有任何提示告诉用户该怎么办。

## 根因（几个问题叠加）

1. **手机里残留了 mock 的 gps provider**
   调试时用 `adb shell cmd location providers add-test-provider gps`
   给真机注入模拟定位，之后没有移除。mock provider 会覆盖真实 GPS：
   卫星照常可见，但真实定位点永远收不到。这是用户那台机器"从来没定位成功"的
   直接原因。
2. **定时重新注册把 GNSS 引擎按死了**
   旧代码每 15 秒 `removeUpdates + requestLocationUpdates` 一次。每次重新注册
   都会让 GNSS 重新冷启动，TTFF 永远等不到，表现就是"一直定位中"。
3. **启动时注册了两套监听**，互相干扰。
4. **UI 只有"定位中/已就绪"两态**
   没权限、系统定位关闭、搜星中、信号丢失全被画成同一句话，用户无法判断是
   环境问题还是权限问题。

## 修复

- 删除每 15 秒的自动重注册；watchdog 只在"确实没有有效注册"时补注册
  （权限刚给、定位刚打开、provider 被系统重置），不会打扰正在工作的 GNSS。
- `onProviderEnabled` 无条件重建注册；`onProviderDisabled` 清掉当前 provider，
  重开定位后能自动恢复。
- GNSS 卫星状态回调不再清除已经建立的定位（`usedInFix` 抖动会让界面闪回搜星）。
- 新增 `GpsUiState`（NO_PERMISSION / LOCATION_DISABLED / SEARCHING / FIXED / STALE），
  每种状态都给出可点的下一步：去开启权限、去开启定位、重新定位。
- 权限回调改成回查真实权限：之前只缺通知权限时，点"开始骑行"会完全没反应。
- 不再拿 `getLastKnownLocation` 的缓存位置冒充"已定位"：缓存可能是几十分钟前、
  甚至别的城市，显示成"GPS 已就绪"比一直显示"正在搜星"更容易误导用户。
- 只允许"大致位置"时单独提示"需要精确位置"，并说明去系统设置里改。
- 骑行中的状态栏也会显示"正在搜星…/系统定位已关闭/信号丢失"，点一下即可重试或
  去开定位，不用结束骑行回首页。
- 真机上残留的 mock provider 已移除，`dumpsys location` 中 `gps provider` 不再带 `[mock]`。

## 自动化验证

1. **单元 / Robolectric 测试**（`./gradlew :app:testDebugUnitTest`）

   当时 132 个用例全部通过，其中定位相关 22 个：

   - `GpsStatusTest`：定位状态机、超时判 STALE、文案
   - `AndroidLocationSourceTest`：无权限、定位关闭、只给大致位置、注册数量、
     授权后 watchdog 补注册、打开定位后补注册、缓存位置不冒充已定位、停止后注销监听

2. **状态渲染测试**（`HudScreenshotTest`，JVM 上真实渲染 Compose）

   `app/build/screenshots/07-gps-no-permission.png`、`08-gps-disabled.png`、
   `09-gps-searching.png`、`10-gps-stale.png`、`11-gps-coarse-only.png`、
   `12-riding-gps-disabled.png` 覆盖各种定位异常状态，防止 UI 回退成单一"定位中"。

3. **真机端到端自检**（`scripts/verify-gps-e2e.ps1`，21 项检查全部通过）

   ```text
   === A. 没有定位权限
     PASS  无权限时提示'需要定位权限'
     PASS  无权限时给出'去开启权限'入口
   === A2. 运行中补授权（不重启 app）
     PASS  授权后自动补注册（watchdog 补注册）
     PASS  进入搜星/就绪状态，而不是停在旧文案
   === B. 系统定位开关关闭后重新打开
     PASS  定位关闭时提示'系统定位已关闭'
     PASS  重新打开定位后自动补注册
   === C. 拿到定位后开始骑行
     PASS  有定位后界面显示'GPS 已就绪'
     PASS  开始骑行后进入'记录中'
     PASS  骑行中里程随定位增加（0.14 km）
     PASS  结束前弹出确认对话框，结束后自动进详情
   === D. 清理 mock 定位并确认真实 GPS 恢复
     PASS  mock provider 已移除（dumpsys 里没有 [mock]）
     PASS  真实 GPS 注册成功
   全部通过：21 项检查
   ```

   脚本会在结束时移除 test provider，不会给手机留下 mock 定位。

## 复跑方式

脚本使用仓库下的 `.tooling/android-sdk/platform-tools/adb.exe` 和已安装的 Debug 包。请在没有骑行任务的测试机上运行。脚本会强停应用、调整定位权限和系统定位开关、注入模拟位置，并可能生成测试骑行记录。正常完成会移除模拟定位，异常中断后需核对设备状态。

```powershell
# 手机连上 adb、装好 debug 包后
powershell -ExecutionPolicy Bypass -File scripts/verify-gps-e2e.ps1
```

覆盖：无权限提示 → 补授权自动恢复 → 定位开关关闭提示 → 打开自动恢复 →
mock 定位出点 → 开始骑行 → 里程/计时 → 结束进详情 → 清理并确认真实 GPS 注册。

## 用户侧如何判断

- "正在搜星…"且能看到卫星数：**室内正常现象**，走到室外空旷处等待
  10～60 秒即可；看到卫星但参与定位为 0 说明还差信号质量。
- "需要定位权限" / "系统定位已关闭"：按提示点一下对应入口即可，改完回到 app
  会自动恢复，不需要重启。
- "信号丢失"：超过 20 秒没有新定位（隧道、地库），点"重新定位"或到空旷处即可。
- "GPS 已就绪"：可以开始骑行，轨迹会正常记录。
- **"已经 N 秒没有收到任何卫星信号（信号强度 0 dB-Hz）"**：这不是 app 在偷懒，
  而是接收机确实没收到信号。App 现在会直接这么说，并给出三步排查建议。

## 收不到卫星信号时的诊断（信号强度 0 dB-Hz）

现象：界面显示"正在搜星…已看到 42 颗卫星"，但永远不变成"GPS 已就绪"。

App 会把 GNSS 的原始数据打出来（`adb logcat -s LocSource`）：

```text
卫星 可见=42 参与定位=0 最强信号=0.0dB-Hz 最强基带=0.0dB-Hz 强信号数=0
星座={GPS=11, GLO=8, BDS=19, QZSS=4}
明细=[GPS8 c/n0=0.0 baseband=0.0 仰角=71 方位=351] ...
```

怎么读：

| 字段 | 含义 |
|---|---|
| 可见 | 接收机认为"天上有"的卫星数（有历书就能算出来） |
| 参与定位 | 真正被用来解算位置的卫星数，>0 才可能出点 |
| 最强信号 / 最强基带 | 实测信噪比；正常室外 30+，室内靠窗 20～30，**0 表示没收到信号** |
| 仰角/方位 | 缓慢变化说明是历书推算的星历表，不是实测 |

判定规则：

- **信号 > 0 但参与定位 = 0** → 在等信号变好，去室外即可。
- **信号 = 0（且基带也是 0）** → 接收机没有任何信号输入。按可能性排查：
  1. 室内 / 车内 / 金属桌面（最常见）
  2. 金属保护壳、磁吸支架挡住天线（一般在机身顶部）
  3. 机器 GPS 天线/硬件异常 —— 同一地点换一台手机对比即可确认

一条命令复现（室内外各跑一次对比）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/check-gps.ps1
powershell -ExecutionPolicy Bypass -File scripts/check-gps.ps1 -Seconds 120
```

脚本会打印逐秒的卫星/信号采样、provider 状态，并给出三种结论之一：
GPS 正常 / 有信号但没定位 / 收不到任何卫星信号。

补充：这台机器上 `network provider` 被系统禁用（`enabled=false allowed=false`），
`fused provider` 虽启用以太依赖网络定位，Wi-Fi/基站兜底定位在这台机器上不可用，
所以无法用"粗定位"代替 GPS。

## 为什么"高德能导航，我们的 app 一直搜星"（2026-11-15 实测）

用户反馈高德地图能正常导航，怀疑是 app 的问题。做了一次对照实测：

1. 让高德在前台跑满 4 分 29 秒，再读 `dumpsys location` 的 LP 统计：

   ```text
   10203/com.autonavi.minimap: ... passive ... locations = 2
   10203/com.autonavi.minimap: ... 0s/1s ... locations = 0     ← 它的 gps 监听
   ```

   **高德自己从 gps provider 拿到 0 个点**，只有 2 个被动（融合/网络）定位点。

2. 同一时刻 `gps provider` 的 KPI：`Number of location reports: 0`、
   `Total sv status messages processed, where sv is used in fix: 0`。

3. 我们的 app 把 GNSS 原始数据打出来：可见 42 颗星，
   **上报信噪比和基带信噪比都是 0.0 dB-Hz**，仰角/方位只是历书推算值。

结论：这台机器在该次测试时确实收不到卫星信号（高德也收不到），
高德"能导航"是因为它用的是 **fused/网络定位**，不是 GPS。

真正的 app 侧缺陷也找到了：旧实现**只监听 gps provider**，
没有用融合/网络定位，所以高德能显示位置、我们只会"正在搜星"。

修复：
- 同时监听 gps + fused + network + passive，谁能出点就用谁
- 融合/网络给的是"粗略定位"：单独标成 `COARSE`（文案"粗略定位（等 GPS）"），
  只用于地图定位点，**不进骑行轨迹**（几十米抖动会把速度和距离带偏）
- 模拟定位（mock）在 release 包一律丢弃，debug 包放行（真机自动化测试靠它注入轨迹）
