# 定位（GPS）问题排查与自动化验证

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

   132 个用例全部通过，其中定位相关 22 个：

   - `GpsStatusTest`：五态状态机、超时判 STALE、文案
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
