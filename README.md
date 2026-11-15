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
| 外设传感器 | v1 不接，接口预留 | 先验证"记录 + 显示"这个核心 |
| 数据归属 | **纯本地，手动导出 GPX/TCX** | 零账号、零云依赖，数据属于自己 |
| 发布路径 | 自测 → Google Play + 国内商店 | 需提前准备软著、App 备案（日历时间，尽早启动） |

---

## 版本范围速览

| 版本 | 内容 | 状态 |
|---|---|---|
| **v1.0** | 记录核心 + 可配置表盘 + 历史/详情 + 离线地图 + GPX 路线跟随 + 导出 | 规划完成 |
| **v1.1** | 目的地搜索 + 在线路由 + 转向语音播报 + 统计报表 | 规划中 |
| **v2** | 离线路由、BLE 心率/踏频/功率、多车管理 | 构思 |

---

## 文档

- **[01 产品规划](docs/01-product-plan.md)** —— 功能分层、界面与交互、里程碑、验收标准
- **[02 技术方案](docs/02-tech-design.md)** —— 架构、数据模型、关键实现、权限与合规

---

## 当前进度

**v0.1.0 · M0 + M1 已完成**（构建通过、191 个单元测试通过）

已实现：

- 骑行记录核心：1 Hz GPS 采集、距离、速度、移动时间、爬升、坡度、卡路里
- 自动暂停 / 自动恢复（带滞回，手动暂停不会被自动恢复）
- 计圈：手动计圈 + 按距离自动计圈
- 前台服务 + 通知栏控制（暂停 / 计圈 / 结束）
- 进程被杀后自动恢复上次骑行
- 表盘：两页可滑动、大字号等宽数字、GPS 信号格、锁屏防误触
- 历史列表 + 详情（地图轨迹、速度曲线、分段、统计）
- **骑行统计**：本周 / 本月 / 全部的距离、时间、爬升、次数，以及个人最佳
- **删除记录**：详情页可删除单条骑行（轨迹点、分段一并清理）
- **GPX 路线导入与跟随**：导入路线、选中后表盘多出"路线"页，实时显示剩余距离、剩余爬升、偏航距离和完成度
- **目的地导航**：搜索地点 → 高德 Web 服务规划自行车路线 → 路线预览 → 开始骑行；偏航超过 60 米持续 10 秒会自动重新规划
- **转向提示**：从路线几何推导转弯点，主表盘顶部常驻「前方 150 m 右转」条
- **定位状态说人话**：没权限 / 系统定位关闭 / 正在搜星 / 只有粗略定位 / 信号中断，各自给出可点的下一步，并显示真实卫星数与信噪比
- **不会白骑一趟**：骑行中定位异常时顶部横幅、通知栏、详情页都会说明"轨迹未记录"；历史列表给无轨迹的记录打标记
- **定位诊断**：设置页顶部直接显示可见卫星、参与定位、最强信号、定位精度，可一键重新定位或跳系统定位设置
- **上次骑行**：首页显示上次骑行摘要，点一下进详情
- **BLE 传感器**：速度/踏频（CSC）与心率，设置页扫描连接；**支持 Apple Watch 心率广播**（手表开「体能训练」+「广播心率」即可）；GPS 收不到信号时速度计照常记速度与距离；心率/踏频随轨迹点入库，详情页看平均/最高，导出的 GPX 带 gpxtpx:hr / gpxtpx:cad
- **数据备份**：一键把全部骑行打包成 zip（每条 GPX + 汇总 CSV + README），系统分享保存
- **离线兜底导航**：没网络时按直线方向生成路线（带「直线导航」标记），至少能看方向与剩余距离
- GPX 导出（系统分享，可直接导入 Strava）
- 设置：英制单位、体重、自动暂停、屏幕常亮、自动计圈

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

# 单元测试
./gradlew :app:testDebugUnitTest
```

`local.properties` 需要指向本机 SDK：

```properties
sdk.dir=C\:\\path\\to\\Android\\Sdk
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

