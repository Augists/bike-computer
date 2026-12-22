# Bike Computer · 自行车码表

> 把 Android 手机变成一块**只管骑车**的码表。

---

## 设计原则

1. **开机即骑** —— 打开 app、搜星、开始记录，3 秒内完成。不登录、不选训练计划、不看首页推荐。
2. **零网可用** —— 没有网络也能完整记录、看地图、跟路线。联网只是加分项，不是前提。
3. **不做比做的重要** —— 无社交、无排行榜、无广告、无账号、无训练计划。

---

## 已确定的决策

| 决策点 | 结论 | 原因 |
|---|---|---|
| 目标平台 | Android 原生（Kotlin + Jetpack Compose） | 前台服务、定位、后续 BLE，原生最稳 |
| 骑行地区 | **以中国大陆为主**，兼顾海外 | 决定瓦片源、路由服务与合规路线 |
| 地图方案 | MapLibre 渲染 + **可插拔瓦片源** | 一套 UI 代码支撑国内/海外双上架 |
| 导航范围 | **v1 只做 GPX 路线跟随**；在线目的地规划后置 | 先让核心闭环完全离线可用 |
| 离线地图 | **按城市/区域手动下载** | 存储可控、实现简单 |
| 外设传感器 | 先支持标准 BLE 心率与速度/踏频，再扩展多设备和功率 | 复用现有的扫描、显示、记录和导出链路 |
| 数据归属 | **纯本地，手动导出 GPX/TCX** | 零账号、零云依赖，数据属于自己 |
| 发布路径 | 自测 → Google Play + 国内商店 | 需提前准备软著、App 备案（日历时间，尽早启动） |

---

## 版本范围速览

| 版本 | 内容 | 状态 |
|---|---|---|
| **v1.0** | 记录核心 + 可配置表盘 + 历史/详情 + 离线地图 + GPX 路线跟随 + 导出 | 规划完成 |
| **v1.1** | 目的地搜索 + 在线路由 + 转向语音播报 + 统计报表 | 规划中 |
| **后续** | Apple Watch 心率兼容、多 BLE 外设同时连接、功率计、离线路由和多车管理 | 外设已分阶段规划 |

---

## 文档

- **[01 产品规划](docs/01-product-plan.md)** —— 功能分层、界面与交互、里程碑、验收标准
- **[02 技术方案](docs/02-tech-design.md)** —— 架构、数据模型、关键实现、权限与合规

---

## 当前进度

**v1.0.0 · 公开发布就绪**（Alpine Precision 瑞士精密仪器风 + 夜间琥珀模式，Debug/Release R8 混淆与 Lint 全部通过）

已实现：

- 骑行记录核心：1 Hz GPS 采集（省电模式降为 2s）、距离、速度、移动时间、爬升、坡度、卡路里
- 自动暂停 / 自动恢复（带滞回，手动暂停不会被自动恢复）
- 计圈：手动计圈 + 按距离自动计圈 + **音量键盲操计圈** + 3.5 秒计圈回执横幅
- 前台服务（Android 14+ 权限安全兜底 + `PARTIAL_WAKE_LOCK`）+ 通知栏控制（暂停 / 计圈 / 结束，支持英制单位）
- 进程被杀后自动恢复上次骑行 + 后台保活/电池优化体检入口
- 表盘：4 页切换（表盘 / 交互地图 / 详情 / 路线）、大字号等宽数字、日间/夜间琥珀双模式、实时时间与低电量预警、锁屏防误触与返回键防误退
- 历史列表（带迷你轨迹缩略图）+ 详情（交互地图轨迹、速度/海拔双曲线、分段、心率/踏频统计、重命名、删除）
- **骑行统计**：本周 / 本月 / 全部的距离、时间、爬升、次数，以及个人最佳
- **GPX 路线导入与跟随**：导入路线、列表预览、切换/取消跟随、删除确认；实时显示剩余距离、剩余爬升、偏航距离和完成度
- **目的地导航**：搜索地点 → 高德 Web 服务规划自行车路线 → 交互路线预览 → 开始骑行；偏航超过 60 米持续 10 秒会自动重新规划
- **转向提示**：从路线几何推导转弯点，主表盘顶部常驻「前方 150 m 右转」条 + 系统 TTS 语音播报
- **定位状态说人话**：没权限 / 系统定位关闭 / 正在搜星 / 只有粗略定位 / 信号中断，各自给出可点的下一步，并显示真实卫星数与信噪比
- **BLE 传感器**支持单个标准速度/踏频（CSC）或心率设备，设置页扫描在 15 秒后自动停止。GPS 收不到信号时，已连接的轮速计可继续记录速度与距离。Apple Watch 心率播发兼容、多设备同时连接和功率计见 [骑行外设接入规划](docs/01-product-plan.md#8-骑行外设接入规划)。
- **多格式导出与分享**：单条骑行支持 **GPX 1.1**、**TCX（保留分段 Lap）** 以及一键生成 **1080×1440 瑞士风骑行海报（日/夜双主题）**；设置页支持全量 ZIP 备份（GPX + CSV + README）
- **离线兜底导航**：没网络时按直线方向生成路线（带「直线导航」标记），至少能看方向与剩余距离
- **上架合规准备**：设置页内置天地图审图号与数据署名、完整隐私政策与权限说明正文
- 设置：日/夜显示模式、英制单位（全链路同步）、体重、自动暂停、屏幕常亮、省电模式、音量键计圈、语音提示、自动计圈

尚未实现：沿道路的离线路由（需接入 BRouter 路网数据）。见 [路线图](docs/01-product-plan.md#5-里程碑与验收标准)。

---

## 界面

> 以下截图由 `HudScreenshotTest` 在 JVM 上用 Robolectric 真实渲染 Compose 生成，
> 与真机渲染路径一致；跑 `./gradlew :app:testDebugUnitTest` 会重新产出到 `app/build/screenshots/`。

| 准备出发 | 骑行中 |
|---|---|
| <img src="docs/screenshots/01-idle.png" width="260"> | <img src="docs/screenshots/02-recording.png" width="260"> |

| 已暂停 | 已锁定（防误触） |
|---|---|
| <img src="docs/screenshots/03-paused.png" width="260"> | <img src="docs/screenshots/04-locked.png" width="260"> |

轨迹形状预览（详情页，不依赖任何地图 SDK，按经纬度等比投影，绿点起点、红点终点）：

<img src="docs/screenshots/05-track.png" width="420">

路线跟随页（导入 GPX 后，表盘第三页；灰色是全程、青色是已骑部分、实时显示偏航）：

<img src="docs/screenshots/06-route.png" width="300">

---

## 真机验证

以下截图来自 **Bigme HiBreak（Android 14）** 的真实运行：用 `adb` 安装，
再用系统 mock location 接口喂入轨迹模拟骑行。

| 骑行中 | 已暂停 |
|---|---|
| <img src="docs/screenshots/device/riding.png" width="280"> | <img src="docs/screenshots/device/paused.png" width="280"> |

| 骑行详情 | 历史 |
|---|---|
| <img src="docs/screenshots/device/detail.png" width="280"> | <img src="docs/screenshots/device/history.png" width="280"> |

路线跟随（主表盘顶部常驻转向条，第三页是路线页）：

| 转向提示 | 路线页 |
|---|---|
| <img src="docs/screenshots/device/turn-strip.png" width="280"> | <img src="docs/screenshots/device/route-page.png" width="280"> |

地图页（天地图底图 + 实时轨迹 + 当前位置）：

<img src="docs/screenshots/device/map-riding.png" width="300">

目的地导航（搜索 → 高德规划 → 路线预览 → 开骑）：

<img src="docs/screenshots/device/nav-preview.png" width="300">

在真机上验证通过的完整链路：

安装 → 权限授予 → 前台服务启动 → GPS 采集 → 表盘刷新 → 锁屏防误触 →
暂停/继续 → 计圈 → 结束确认 → 自动进详情 → 返回 → 历史列表 →
GPX 导出（文件写入 + 系统分享面板弹出）→ 导入路线 → 沿路线骑行 → 转向提示

**目的地导航**（高德 Web 服务 API）真机验证记录：

```
23:24:07  播报：前方 42 米右转        ← 高德规划出的第一个转向
23:24:31  播报：前方 260 米右转
23:24:42  播报：已重新规划路线        ← 偏离 300 米持续 10 秒后自动重算
23:24:43  播报：注意，前方 46 米右转   ← 新路线立刻给出新的转向
```

坐标系正确性由 instrumented 测试把守：读回数据库里由高德规划、
经 GCJ-02 → WGS-84 转换的路线，断言起点与 GPS 位置偏差 < 100 米。

路线跟随实测数据：导入 0.88 km 的 L 形路线，骑到 210 m 时表盘显示
「229 m 右转」，路线页显示剩余 0.67 km、剩余爬升 33 m、完成 23%。

真机测试抓出并修复了三个单测和渲染测试覆盖不到的问题：

1. **暂停时表盘仍显示骑行速度** —— 暂停了但速度还是 39 km/h，现在归零
2. **速度曲线时间轴错位** —— 用了系统开机时间（16:11）而不是骑行时长（0:38）
3. **结束后返回陷入死循环** —— 从详情页返回会立刻被自动跳回详情页，
   因为 `lastFinishedRideId` 一直留着；现在跳转后立即消费掉

---

## 构建

需要 JDK 17+ 与 Android SDK（compileSdk 35）。

```bash
# 调试包
./gradlew :app:assembleDebug
# 输出：app/build/outputs/apk/debug/app-debug.apk

# 发布包（已开启 R8 代码混淆与资源压缩）
./gradlew :app:assembleRelease
# 输出：app/build/outputs/apk/release/app-release.apk（未配置签名时为 app-release-unsigned.apk）

# 单元测试与 Lint 检查
./gradlew :app:testDebugUnitTest :app:lintDebug
```

`local.properties` 配置本机 SDK、地图密钥及可选 Release 签名（不进版本库）：

```properties
sdk.dir=C\:\\path\\to\\Android\\Sdk
tianditu.tk=你的天地图服务端key
amap.web.key=你的高德Web服务key

# 可选：正式发布签名配置（也支持同名环境变量 BIKE_KEYSTORE_PATH 等）
release.storeFile=release.keystore
release.storePassword=***
release.keyAlias=bike
release.keyPassword=***
```

## 安装到手机

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

首次启动需要授予定位权限；Android 13+ 还会请求通知权限（用于骑行中的常驻通知）。

## 定位（GPS）自检

"一直显示定位中"这类问题已有一套自动化验证，不需要人先去室外实测：

```bash
# 单元测试（含定位状态机、注册/补注册、权限/定位开关等 22 个定位用例）
./gradlew :app:testDebugUnitTest

# 真机端到端自检（需要手机连 adb、已安装 debug 包；跑完会自动清掉 mock 定位）
powershell -ExecutionPolicy Bypass -File scripts/verify-gps-e2e.ps1
```

排查记录、根因和验证结果见 [docs/03-gps-verification.md](docs/03-gps-verification.md)。

## 目录

```
app/src/main/java/com/augists/bikecomputer/
├── core/       模型、地理计算、记录引擎、数据库、导出（纯逻辑，可单元测试）
├── service/    前台服务与会话管理
└── ui/         表盘、历史、详情、设置
```

