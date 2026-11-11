# 02 · 技术方案

## 1. 技术栈

| 层 | 选型 | 说明 |
|---|---|---|
| 语言 | Kotlin 2.x | 协程 + Flow |
| UI | Jetpack Compose + Material3 | 表盘用 Compose，1Hz 刷新完全够 |
| 导航 | Navigation-Compose | 页面少，不需要复杂路由 |
| 持久化 | Room | 活动/轨迹/分段 |
| 设置 | DataStore (Proto/Preferences) | 轻量键值 |
| 定位 | FusedLocationProvider + GnssStatus | 抽象成接口，可换 raw GNSS |
| 地图 | **MapLibre Native Android** | BSD 协议，可深度定制，支持离线 |
| GPX 解析 | XmlPullParser | 不引第三方，几十行够用 |
| 语音 | 系统 `TextToSpeech` | 离线引擎可用性差异大，需降级方案 |
| 依赖注入 | 手动构造（暂不引 Hilt） | 小项目别过度设计 |
| minSdk / targetSdk | 26 / 35 | Android 8 起，覆盖面够 |

---

## 2. 工程结构

起步 **单 module 按 feature 分包**，M2 之后如果编译变慢再拆 module。

```
app/
├── core/
│   ├── model/          RideSession, TrackPoint, Lap, Maneuver...
│   ├── location/       LocationSource, GnssMonitor
│   ├── geo/            距离、方位角、坐标转换(WGS84/GCJ02)、折线投影
│   ├── data/           Room DAO/Entity、DataStore、仓库
│   └── format/         单位换算、速度/距离/时间格式化
├── feature/
│   ├── record/         RecordingService、状态机、表盘 UI
│   ├── history/        列表、详情、图表
│   ├── navigation/     路线导入、跟随、偏航检测
│   ├── map/            MapLibre 封装、离线区域管理
│   └── settings/       设置页
└── provider/
    ├── tiles/          cn: 天地图 / global: Protomaps
    └── routing/        v1 空实现，v1.1 接在线路由
```

---

## 3. 骑行状态机

`RecordingService` 是唯一状态持有者，UI 只观察 `StateFlow`。

```
Idle ──开始──→ Acquiring ──首点稳定──→ Recording ⇄ Paused
                    │                      │
                    └──超时──→ Idle        └──结束──→ Finishing ──→ Idle
```

规则：

- **Acquiring**：需要 `accuracy < 30m` 且连续 3 个有效点才进入 Recording，避免起点漂移。
- **自动暂停**：速度 < 3 km/h 持续 5s → Paused；速度 > 5 km/h 持续 3s → Recording。**必须做滞回**，否则红灯口会反复跳。
- **恢复**：Service 启动时查 `status = RECORDING` 的会话 → 弹「发现未结束的骑行，是否继续？」

---

## 4. 数据模型

```sql
CREATE TABLE ride_session (
  id               TEXT PRIMARY KEY,
  started_at       INTEGER NOT NULL,        -- epoch ms
  ended_at         INTEGER,
  status           TEXT NOT NULL,           -- RECORDING / PAUSED / FINISHED / RECOVERED
  distance_m       REAL NOT NULL DEFAULT 0,
  moving_time_ms   INTEGER NOT NULL DEFAULT 0,
  elapsed_time_ms  INTEGER NOT NULL DEFAULT 0,
  ascent_m         REAL, descent_m REAL,
  avg_speed        REAL, max_speed REAL, avg_moving_speed REAL,
  calories         REAL,
  route_id         TEXT,                    -- 若为路线跟随
  name             TEXT
);

CREATE TABLE track_point (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  session_id   TEXT NOT NULL,
  seq          INTEGER NOT NULL,
  ts           INTEGER NOT NULL,            -- 墙钟时间，用于导出
  elapsed_ms   INTEGER NOT NULL,            -- 单调钟，用于时长计算
  lat REAL, lon REAL,
  altitude     REAL,
  speed        REAL,                        -- m/s
  bearing      REAL,
  accuracy     REAL,
  pressure     REAL,
  hr INTEGER, cadence INTEGER, power INTEGER -- 预留，v1 恒为 NULL
);
CREATE INDEX idx_tp_session ON track_point(session_id, seq);

CREATE TABLE lap (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  session_id   TEXT NOT NULL,
  lap_index    INTEGER NOT NULL,
  start_seq    INTEGER, end_seq INTEGER,
  distance_m   REAL, duration_ms INTEGER,
  avg_speed    REAL, max_speed REAL, ascent_m REAL
);

CREATE TABLE route (                        -- 导入的 GPX 路线
  id TEXT PRIMARY KEY, name TEXT,
  distance_m REAL, ascent_m REAL,
  created_at INTEGER
);
CREATE TABLE route_point (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  route_id TEXT NOT NULL, seq INTEGER NOT NULL,
  lat REAL NOT NULL, lon REAL NOT NULL, elevation REAL
);
```

**写入策略**：轨迹点先攒在内存（10 个点或 5 秒），批量事务落库。1Hz × 5 小时 ≈ 1.8 万点，SQLite 毫无压力。

---

## 5. 关键实现

### 5.1 定位与运动数据

- 主用 `FusedLocationProviderClient`：`PRIORITY_HIGH_ACCURACY`、`interval = 1000ms`、`minUpdateDistance = 0`。Fused 会融合 GNSS 与传感器，速度和方位比裸 GPS 平滑且省电。
- 抽象 `LocationSource` 接口，必要时切 `LocationManager` + `GPS_PROVIDER` 强制 1Hz（部分机型 Fused 会降频）。
- **速度**优先取 `Location.hasSpeed()` 的 Doppler 速度，比位置差分准得多。
- **海拔**：气压计（`TYPE_PRESSURE`）短时精度远优于 GPS 海拔，但要处理天气漂移——用 GPS 海拔做慢速基准校正，气压计做快速变化。
- **坡度**：50m 窗口内的高度差 ÷ 水平距离，1~2 秒指数平滑。
- **距离**：Haversine 累加，`accuracy > 20m` 的点丢弃；速度 < 0.5 m/s 时不累加（防静止漂移）。
- **计时**：`SystemClock.elapsedRealtime()`，避免用户改时间 / 时区切换 / NTP 校时污染时长。
- **信号格**：`GnssStatus.Callback` 拿卫星数和平均信噪比，映射成 4 格。

### 5.2 后台保活（最大的坑）

- `ForegroundService` + `foregroundServiceType = location`。
- **Android 14+ 硬性要求**：声明 `FOREGROUND_SERVICE_LOCATION` 权限，且只能从可见界面启动（用户点「开始」）。
- `PARTIAL_WAKE_LOCK` 保 CPU 不休眠；屏幕常亮只在表盘页可见时开（`FLAG_KEEP_SCREEN_ON`）。
- **电池优化白名单引导**：设置页放一个"后台运行设置"入口，一键跳转系统页面。国内 ROM（小米/华为/OPPO/vivo）需要单独文案引导（自启动、后台运行、省电策略），这是国内码表类 app 的必修课。
- 进程死亡恢复：见 §3。

### 5.3 表盘渲染

- 高频状态收敛成**单个** `RideUiState`，`StateFlow` 每秒 emit 一次。
- 数字用**等宽字体**（`FontFamily.Monospace`），否则 8→9 时整行抖动。
- 只让变化的 `Text` 重组：字段级 `derivedStateOf` + 固定布局尺寸。
- 配色：白天 `#000000` 底 + `#FFFFFF`/`#00E5FF` 数字；夜间底不变，数字降亮度转琥珀色 `#FFB300`。
- 布局编辑器：宫格模板（1/2/4/6/9）+ 点击格子选字段，不做自由拖拽（过度设计）。

### 5.4 地图

- **MapLibre Native Android**，`MapView` 嵌入 Compose（`AndroidView`）。
- 瓦片源用 `MapProvider` 抽象：
  - `cn` flavor：**天地图** WMTS 栅格瓦片（有审图号，免费 key，需署名 + 配额限制）
  - `global` flavor：Protomaps / OSM 派生瓦片
- MapLibre style JSON 的 `raster` source 直接吃 `{z}/{x}/{y}` URL 模板，天地图 WMTS 的完整 query URL 可以塞进去。
- **离线下载**：`OfflineManager` 按区域 bbox 下载，进度用 `Flow` 回传；下载管理页显示已下载区域、占用空间、删除。
- 轨迹绘制：`LineLayer` + GeoJSON source；轨迹点多时先 Douglas-Peucker 抽稀再喂给地图。
- 坐标系：MapLibre/OSM/天地图都是 WGS-84 系（CGCS2000 与 WGS-84 差在厘米级），**GPS 可以直接用**；如果将来接高德/腾讯路由，返回的 GCJ-02 坐标必须转换后再画。

### 5.5 路线跟随与导航（v1 范围）

1. **导入**：`ACTION_OPEN_DOCUMENT` 选 GPX → `XmlPullParser` 解析 `trkpt` / `rtept` → 存 `route` / `route_point`。
2. **投影**：当前点对折线做最近段投影，得到 `(沿线距离, 垂直偏航距离)`。
3. **偏航检测**：偏航 > 40m 且持续 10s → 提示「偏离路线」。v1 只提示不回算；v1.1 接路由后自动重算。
4. **剩余信息**：总长 − 沿线距离 = 剩余距离；剩余爬升对后续点做累计。
5. **转向提示（几何推导版）**：沿线滑动窗口算航向变化，> 30° 记为转向点，提前 150/80/30m 触发提示。精度不如专业路由的 maneuver，但配合 GPX 足够用。
6. **地图页常驻**：跟随时地图页是默认页，顶部一条窄导航条。

### 5.6 导出

- **GPX 1.1**：`trkpt` + `<ele>` + `<time>` + `<extensions>`（心率/踏频/功率，预留）。Strava 直接认。
- **TCX**：带 `Lap` 结构，Strava 也认，用于保留分段。
- **FIT**：最通用但 Garmin 只提供 C SDK，需要 JNI，**放到 v2**。
- 分享：`FileProvider` + `ACTION_SEND`，不申请存储权限。

### 5.7 省电

现实预期：GPS + 屏幕常亮 + 地图渲染 ≈ **10~15% / 小时**。

| 手段 | 收益 |
|---|---|
| 屏幕亮度降一档 / 允许自动熄屏但保持记录 | 最大 |
| 跟随时不使用地图页则暂停渲染 | 大 |
| 定位降到 1Hz 以下（可配 2s） | 中 |
| 关掉不用的传感器轮询 | 小 |

做一档「省电模式」开关，一键降采样 + 关地图渲染 + 屏幕 30 秒熄。

---

## 6. 为未来预留的抽象

```kotlin
interface MapProvider {
    fun styleJson(): String
    fun attribution(): String        // 审图号 / 版权署名，必须展示
    suspend fun downloadRegion(bbox: BoundingBox): Flow<DownloadProgress>
}

interface RouteProvider {            // v1.1 才实现
    suspend fun plan(from: LatLng, to: LatLng, profile: BikeProfile): Route
    suspend fun reroute(current: LatLng, route: Route): Route
}

interface SensorSource {             // v2 才实现
    val readings: Flow<SensorReading>
    suspend fun connect(device: BleDevice); suspend fun disconnect()
}

interface LocationSource {
    val locations: Flow<LocationFix>
    suspend fun start(); suspend fun stop()
}
```

> 原则：**接口现在就定，实现能少写就少写。** 这样 v1.1 接在线路由、v2 接 BLE 时不用改核心。

---

## 7. 权限清单

| 权限 | 用途 | 申请时机 |
|---|---|---|
| `ACCESS_FINE_LOCATION` / `COARSE` | 记录、导航 | 点「开始骑行」前，先弹自建说明页再请求 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_LOCATION` | 息屏继续记录 | 随定位一起（14+ 必须声明 type） |
| `POST_NOTIFICATIONS`（13+） | 常驻通知控制 | 开始骑行时 |
| `WAKE_LOCK` | 保 CPU | 无需运行时申请 |
| `INTERNET` | 在线瓦片 | 首次启动 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 后台存活 | 设置页引导，不强制 |
| `BLUETOOTH_SCAN` / `CONNECT`（12+） | 传感器 | **v2 再加** |
| `FOREGROUND_SERVICE_CONNECTED_DEVICE` | BLE 前台服务 | **v2 再加** |

---

## 8. 合规与上架

### 国内商店（日历时间，尽早启动）

1. **软件著作权**（软著）—— 绝大多数国内商店要求，申请周期约 1~2 个月。
2. **App 备案** —— 工信部要求，需要主体 + 域名/服务器。
3. **隐私政策 + 权限说明** —— 首次启动先弹说明，用户同意前**不得初始化任何 SDK**（地图 SDK 尤其敏感）。
4. **地图审图号** —— 使用天地图等有资质服务，在「关于」页展示审图号与署名。
5. 公园/景区禁止骑行区域的提示（可选，稳妥起见）。

### Google Play

1. **后台定位声明**：填写表单 + 录制一段演示视频说明用途。
2. **Data Safety** 表单。
3. 隐私政策 URL（必须有公网可访问页面）。
4. `targetSdk` 跟随最新要求。

### 双 flavor

```kotlin
productFlavors {
    create("cn")     { /* 天地图瓦片、国内合规、不上架 Play */ }
    create("global") { /* Protomaps 瓦片、Play 上架 */ }
}
```

一套业务代码，只切 `MapProvider` 实现。

---

## 9. 风险与对策

| 风险 | 影响 | 对策 |
|---|---|---|
| 国内 ROM 后台杀进程 | 记录中断，最致命 | 前台服务 + 白名单引导 + 每个轨迹点及时落库 + 恢复机制 |
| 手机 GPS 在林道/高楼间精度差 | 轨迹锯齿、距离虚高 | 精度过滤 + 速度门限 + 平滑；产品上明确"不如专业码表" |
| 夏天暴晒 + 常亮 + GPS 过热 | 降频、耗电剧增 | 省电模式、亮度自降、温度提示 |
| 天地图配额/署名要求 | 上架风险 | 提前申请商用配额，署名与审图号写进「关于」页 |
| 国内商店审核（备案/软著） | 无法按期上架 | **现在就启动办理**，与开发并行 |
| MapLibre 离线包体积 | 用户存储占用 | 按城市下载 + 空间管理页 + 可只下路线走廊（v1.1） |
| 语音 TTS 中文离线引擎缺失 | 导航无语音 | 降级为提示音 + 屏幕箭头 |

---

## 10. 路线模块（已实现）

不依赖地图 SDK 的"路线跟随"落地方式：

```
GPX 文件
  → GpxParser（DOM 解析 trkpt/rtept，XXE 防护）
  → RouteCodec（二进制序列化，3 double/点）
  → Room routes 表（BLOB 存点，active 标记当前跟随路线）
  → RouteTracker（局部等距投影 + 逐段最近点投影）
  → UiRideState.routeProgress（剩余距离/剩余爬升/偏航/完成度）
  → 表盘第三页 RoutePage + Canvas 缩略路线
```

关键取舍：

- **DOM 而不是 XmlPullParser**：GPX 文件不大，DOM 能在 JVM 上跑单元测试。
- **二进制 BLOB 而不是建点表**：路线总是整条加载，不按点查询；
  5000 个点 120 KB，比 JSON 省一半以上，还不用引 JSON 库。
- **局部平面投影**：200 km 以内误差可忽略，比逐点 Haversine 快得多，
  1 Hz 下 5000 段的全量搜索也只要微秒级。
- **剩余爬升从投影点插值起算**：否则快到终点时会把已骑过的爬坡又算一遍。

数据库版本从 1 升到 2，走 `MIGRATION_1_2` 建表，**不清空已有骑行记录**。

---

## 11. 地图模块（已实现）

### 选型过程

国内的实际情况决定了不能用 OSM 系瓦片：实测设备访问 `tile.openstreetmap.org`
100% 丢包。最终选了**天地图**，原因是它和我们「MapLibre 自渲染 + 可插拔瓦片源」
的架构天然契合：

- 天地图提供标准 WMTS **栅格瓦片**，可以直接作为 MapLibre 的 raster source
- 有审图号，合规路径清晰
- 栅格瓦片离线就是下载图片，简单可控
- 以后要换高德/四维图新，只改 `TiandituStyle` 一个文件

没选高德 SDK 的原因：它确实提供现成的骑行路径规划，但会把界面绑死在闭源 AAR 上，
导航 UI 改不动，而我们已经自己做了一套路线渲染和转向提示。

### 关键实现

```
local.properties (gitignored)
  → build.gradle.kts 读出 tianditu.tk
  → BuildConfig.TIANDITU_TK（源码里没有明文）
  → TiandituStyle.build() 生成样式 JSON
  → MapLibre setStyle()
```

- **两层瓦片**：`vec_w` 底图 + `cva_w` 注记，少一层地图上就没有文字
- **叠加层用 GeoJSON 字符串**直接喂给 `GeoJsonSource`，不额外引 geojson 依赖
- **view 生命周期**手动桥接到 MapLibre `MapView`（onStart/onResume/onPause/onStop/onDestroy）
- **详情页的地图禁用手势**：它嵌在可滚动页面里，允许拖动会和页面滚动打架

### 踩过的坑

| 坑 | 现象 | 解决 |
|---|---|---|
| MapLibre 13.x 不兼容 | `metadata is 2.2.0, expected 2.0.0` | 降到 11.13.5（Kotlin 2.0 编译的版本） |
| 浏览器端 key 不能用 | HTTP 418 / `权限类型错误 301012` | 改用**服务端**类型 key |
| key 解析带前缀 | URL 里 tk 变成 `tianditu.tk=xxx` | `substringAfter("=")` 而不是 `"= "` |
| 包体暴涨 | 加地图后 10 MB → 61 MB | `abiFilters` 只保留 arm64/armv7，降到 33 MB |

### 还没做的

**离线地图**：MapLibre 的 `OfflineManager` 要求样式托管在 URL 上，
而我们的样式是内联 JSON。要做离线需要改走「自定义协议 + 本地瓦片服务」，
或者在应用内起一个本地 HTTP 服务做写穿缓存（还要处理 Android 的明文流量限制）。
这是一块独立的工作，暂未实现。


