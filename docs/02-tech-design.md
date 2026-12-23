# 02 · 技术方案

对应 v1.0.0。功能范围与待验收项目见[产品进度](01-product-plan.md)。最初的方案比较、地图选型与上架清单可在[旧版设计文档](https://github.com/Augists/bike-computer/blob/20e8634/docs/02-tech-design.md)中查阅。

## 工程与数据流

单个 Android 应用模块，Kotlin、协程和 Flow，UI 使用 Jetpack Compose、Material 3 和 Navigation Compose。最低 API 26，编译与目标 API 35。构建参数与签名条件见 [app/build.gradle.kts](../app/build.gradle.kts)。

```text
AndroidLocationSource ── 定位 ───┐
AndroidBarometerSource ─ 气压 ───┼→ RecordingController → RideRecorder
BleSensorManager ─────── 外设 ───┘          ├→ RouteTracker → 转向与偏航提示
                                           ├→ UiRideState → 骑行界面和通知
                                           └→ Room → 历史、统计、导出
```

- [RecordingService](../app/src/main/java/com/augists/bikecomputer/service/RecordingService.kt) 承载前台记录、常驻通知和唤醒锁。[RecordingController](../app/src/main/java/com/augists/bikecomputer/service/RecordingController.kt) 管理会话、定位预览、传感器、路线、语音、保存与恢复。
- [RideRecorder](../app/src/main/java/com/augists/bikecomputer/core/recorder/RideRecorder.kt) 接收单调时钟时间、定位和轮速，计算距离、用时、移动时间、计圈、坡度和能量估算。起始日期与轨迹时间戳另外保留系统时间。
- [SettingsRepository](../app/src/main/java/com/augists/bikecomputer/core/prefs/SettingsRepository.kt) 使用 Preferences DataStore，保存单位、主题、表盘字段、车辆、轮周长、心率参数、导航收藏及最近连接的外设。

## 记录与恢复

### 定位和轮速

[AndroidLocationSource](../app/src/main/java/com/augists/bikecomputer/core/location/AndroidLocationSource.kt) 使用 Android `LocationManager` 和 GNSS 状态回调。常规请求间隔 1 秒，省电模式 2 秒，实际频率受设备影响。

| 判断位置 | 默认条件 | 后果 |
|---|---|---|
| 定位来源 | GPS 来源且水平精度数值 ≤ 60 米 | 可更新 GPS 已定位状态。其他来源或更差的点只提供粗略位置 |
| 记录器 | 水平精度数值 ≤ 20 米，经纬度有限 | 进入速度和轨迹处理。即使界面已显示定位成功，也可能暂时没有合格轨迹点 |
| GPS 里程 | 相邻点间距 0.5 至 200 米 | 使用 Haversine 距离，范围外的单步不累计 |
| 轮速补距 | 近 3 秒无有效 GPS 点，有新鲜轮速 | 按速度积分，单步最多 3 秒。GPS 恢复时只计入相邻定位位移超出已补里程的部分 |

速度按最近 3 个样本平均。自动暂停默认低于 0.83 m/s 持续 5 秒，自动恢复默认高于 1.39 m/s 持续 3 秒。手动暂停只能手动恢复。暂停期间不生成新轨迹点，恢复后首点标记新分段。总用时包含暂停，移动时间只在记录状态累计。默认参数见 [RideConfig](../app/src/main/java/com/augists/bikecomputer/core/recorder/RideConfig.kt)。

### 海拔和爬升

有气压读数时，[BarometerAltimeter](../app/src/main/java/com/augists/bikecomputer/core/location/BarometerAltimeter.kt) 用合格 GPS 海拔校准气压高度。没有气压读数时沿用 GPS 海拔。三种显示值有不同用途。

- **实骑累计爬升和下降**由 [ElevationTracker](../app/src/main/java/com/augists/bikecomputer/core/recorder/ElevationTracker.kt) 先取 5 点中值，再按行进距离做两级低通平滑，每级尺度 45 米。累计变化达到 6 米才确认坡向，之后持续跟踪峰谷。暂停、超大位移或超过 20 秒的定位间隔会重建基线，保留累计量。短坡可能低估，已完成记录不自动重算。
- **表盘坡度**使用最近 100 米范围内的平滑海拔差和距离，跨度不足 10 米时返回零。
- **路线预计爬升**来自路线文件的海拔序列。[Route](../app/src/main/java/com/augists/bikecomputer/core/route/Route.kt) 按 3 米高差累计，[RouteTracker](../app/src/main/java/com/augists/bikecomputer/core/route/RouteTracker.kt) 从当前位置的投影点估算剩余爬升。规划值与实骑值可能不同。

### 存储与分段

[AppDatabase](../app/src/main/java/com/augists/bikecomputer/core/data/AppDatabase.kt) 使用 Room 2.6.1，数据库结构版本为 4，文件名 `bikecomputer.db`。实体见 [Entities.kt](../app/src/main/java/com/augists/bikecomputer/core/data/Entities.kt)，查询见 [RideDao.kt](../app/src/main/java/com/augists/bikecomputer/core/data/RideDao.kt)。

| 表 | 关键内容 |
|---|---|
| `rides` | 骑行 ID、名称、时间、累计统计、完成状态、保存时间与未结束圈的峰值 |
| `track_points` | 按骑行 ID 和序号记录位置、海拔、精度、速度、时间、心率、踏频和 `startsSegment` |
| `laps` | 各圈的时间、距离和速度 |
| `routes` | 路线 ID、名称、预计距离和爬升、创建时间、点序列及跟随状态 |

迁移 1→2 增加路线，2→3 增加心率和踏频，3→4 增加恢复字段与轨迹分段。约每 4 秒、积累 15 个点或收到保存请求时触发检查点。异常中断后可以沿用原骑行 ID 续骑。上次保存之后尚未落库的数据可能丢失。恢复时重建位置基准，地图和导出使用分段标记，避免跨中断连线。

## 路线与导航

1. GPX 导入使用 DOM 读取轨迹点或路线点。`RouteCodec` 以二进制保存经纬度和海拔，每点 3 个 Double。历史转存和在线规划生成的路线也写入 `routes`。
2. 切换跟随时，`setActiveRoute` 用一条 SQL 更新选中项和旧选中项。目标不存在时保留原选择。重命名只更新名称。`RouteEntity.equals` 比较名称、跟随状态等字段及点数组内容，避免 Compose 因 ID 相同漏掉刷新。
3. 开骑时载入当前选中路线。`RouteTracker` 将位置投影到附近路线段，计算进度、剩余里程和偏航距离。转向提示来自路线几何，可通过系统 TTS 播报。
4. 高德 Web 服务负责地点搜索与在线骑行规划。搜索结果转换为 WGS-84，处理缺失和重复的地点编号。配置路由服务时，默认偏离 60 米持续 10 秒可触发重算，冷却 30 秒。直线兜底只指示方向。
5. [BaseMap](../app/src/main/java/com/augists/bikecomputer/ui/map/BaseMap.kt) 通过 MapLibre 显示天地图标准或卫星底图，用 GeoJSON 叠加轨迹与路线。地图生命周期跟随页面，详情支持手势和全览。尚未实现区域离线下载。

## BLE 与导出

当前 [BLE 模块](../app/src/main/java/com/augists/bikecomputer/core/ble) 使用单个 GATT 连接。`GattSubscriptionQueue` 串行写入订阅描述符并等待回调。连接成功、已订阅和收到有效读数分别处理。速度和踏频各自 5 秒过期，心率 12 秒过期，按单调时钟判断。收到有效读数后才保存设备供下次连接。

心率与踏频随轨迹点落库。仅有外设数据时可显示实时值，尚无独立传感器时间序列表。详见[外设规划](01-product-plan.md#8-骑行外设接入规划)。

[导出模块](../app/src/main/java/com/augists/bikecomputer/core/export) 支持 GPX、保留计圈的 TCX 和分享海报。ZIP 逐条读取已完成骑行，写入 `gpx/`、`rides.csv` 和 `README.txt`。分享前注意文件可能包含精确位置和传感器数据。

## 权限与构建

- [Manifest](../app/src/main/AndroidManifest.xml) 声明位置、定位前台服务、通知、唤醒锁、联网和蓝牙权限。GPS 是必需硬件，BLE 可选。Android 12 起扫描和连接使用附近设备权限，旧系统另需定位授权。
- 仅 Debug 可将地图及在线规划密钥从本地配置或环境变量写入 BuildConfig。正式版两个字段固定为空。MapKeys 使用 Android Keystore 的 AES-GCM 密钥加密用户输入，将密文写入 noBackupFilesDir。地图、搜索和偏航重算读取运行时配置。应用内的诊断日志不会在正式版中输出定位点、导入文件头和 BLE 诊断详情。
- Debug 和 Release 使用不同包名。Release 启用 R8 和资源压缩，签名取决于本机配置。命令见[构建与安装](../README.md#本地构建与安装)。

## 同机迁移

DebugTransferProvider 只编译进开发版，校验调用方包名和正式签名证书的 SHA-256 指纹。首次安装正式版后，在设置中主动导入。RideTransfer 用本地管道传输四张表的数据，在接收端按本机列定义绑定参数。导入使用单个事务，目标已有数据、开发版存在未结束记录或传输中断时拒绝写入。开发版原库保留。更换正式签名时需同步复核提供方的证书绑定。

## 回归测试

| 改动 | 自动化检查 | 真机复核 |
|---|---|---|
| 路线状态与改名 | `RideDaoTest`、`RouteScreenTest` | 选中 A、切换 B、改名、取消、返回首页再进列表 |
| 暂停与里程 | `RideRecorderTest`、`SensorSpeedTest` | 手动暂停后移动、恢复、检查轨迹分段和峰值。另测轮速与 GPS 交接 |
| 传感器 | `BleSensorStateTest`、`GattSubscriptionQueueTest` | 等待首包、单项停发、恢复、断开重连 |
| 历史与统计 | `RideDaoTest`、`WeeklyStatsTest` | 有定位与纯轮速记录混合，检查筛选、单位切换和详情返回 |
| 搜索与收藏 | `AmapParserTest`、`NavPrefsCodecTest` | 改写搜索词，检查同名异地收藏 |
| 显示与定位 | `HudScreenshotTest`、`AndroidLocationSourceTest` | 日夜、锁屏、权限、关开定位与室外搜星 |

自动化测试使用示例数据。表中的真机复核项目是建议场景，已验证范围见[产品进度](01-product-plan.md#7-实现进度)。
