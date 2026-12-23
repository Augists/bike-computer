# Bike Computer · 自行车码表

用 Android 手机记录骑行、跟随路线、回看轨迹。无需注册，骑行数据保存在本机。没有网络也能记录 GPS 轨迹、跟随已保存的路线。

**[下载 v1.0.0](https://github.com/Augists/bike-computer/releases/tag/v1.0.0)** · Android 8.0 及以上 · ARM 手机 · Kotlin + Jetpack Compose

在发布页选择 `bike-computer-1.0.0.apk`。私有仓库需要登录有访问权限的 GitHub 账号。正式版无需开发环境，不含开发者的地图服务密钥。也可以[本地构建](#本地构建与安装)。

| 准备出发 | 日间表盘 | 夜间琥珀 | 两格大字 |
|:---:|:---:|:---:|:---:|
| ![出发前的 GPS 状态和功能入口](docs/screenshots/01-idle.png) | ![骑行中的速度和四格数据](docs/screenshots/02-recording.png) | ![夜间骑行](docs/screenshots/15-recording-night.png) | ![自定义两格表盘](docs/screenshots/18-recording-compact-custom.png) |

## 首次安装

1. 首次从「码表·开发版」切换时，先更新开发版，确保没有未结束的骑行。在正式版创建记录或路线**之前**进入「设置 → 从开发版迁移历史」。将复制已完成骑行、轨迹、计圈和路线。原数据保留，正式版有数据时拒绝覆盖。设置、外设配对和密钥需重新配置。
2. 授予精确定位权限，允许骑行通知。无密钥也能记录骑行、查看轨迹、使用 BLE、跟随已保存的路线和导出。
3. 需要在线服务时，打开「设置 → 地图与导航服务」，按需填写两项密钥。点「测试连接」后「保存并应用」。密钥在手机本地加密保存。清空并保存即可移除。

| 功能 | 申请与配置 |
|---|---|
| 标准与卫星地图 | 在[天地图控制台](https://console.tianditu.gov.cn/)创建服务端应用，粘贴密钥本身。测试使用固定样例瓦片。 |
| 搜索与规划 | 按[高德申请指南](https://lbs.amap.com/api/webservice/guide/create-project/get-key)选择 Web 服务，填入 Key。测试使用固定地点搜索，不代表所有路线接口都有额度。 |

密钥用于向对应服务发起请求，受账号配额和访问限制约束。请使用自己的密钥，避免分享含密钥的截图。更换设备或卸载前，请自行保存原始密钥和骑行数据。

## 最近更新

- **路线管理**可直接重命名。点「设为跟随」或「取消跟随」，列表立即更新。跟随中的路线改名后，首页同步显示新名称。
- **暂停和恢复**期间不再把暂停时的定位点写入轨迹，恢复后另起一段。暂停时的轮速不会更新最高速度。GPS 恢复后只补计轮速尚未覆盖的距离。
- **历史筛选**按实际轨迹点判断「有轨迹」，从详情返回后保留搜索词和筛选条件。英制距离筛选按英里计算。
- **目的地搜索**清空或改写搜索词后，旧结果不会重新覆盖列表。收藏地点同时核对经纬度，减少同名地点误匹配。
- **累计爬升**改用按距离平滑的海拔数据，减少短时波动造成的虚高。历史记录保留原值，短坡仍可能低估。

## 从出发到复盘

| 想做什么 | 操作 |
|---|---|
| 开始记录 | 打开系统定位，授予精确位置权限，等 GPS 就绪后点「开始骑行」。只收到粗略定位时，地图可以显示大致位置，轨迹暂时没有点。 |
| 调整表盘 | 在「设置」选择日间或夜间、两格或四格。速度固定主显，其余位置可从 15 个指标中选择。支持公制和英制。 |
| 骑行中操作 | 长按解锁，在表盘、地图、详情、路线四页切换。可手动暂停、计圈，也可启用自动暂停、按距离计圈和音量键计圈。 |
| 沿已有路线骑 | 首页进入「路线」，导入 GPX，预览后设为跟随。也可以从骑行详情保存路线，或在预览页点「返程」生成反向路线。 |
| 去一个目的地 | 搜索地点或选择收藏，在线规划骑行路线。可查看转向提示、开启语音和偏航重算。 |
| 使用传感器 | 在设置中选择单车档案、核对轮周长，再扫描 BLE 设备。支持标准心率带和速度／踏频传感器，当前一次连接一台。 |
| 回看与分享 | 在「历史」搜索、筛选或重命名骑行，查看轨迹、速度、海拔、计圈及心率和踏频统计。支持 GPX、TCX 和骑行海报。 |
| 查看长期变化 | 进入「历史 → 统计」，查看近八周趋势、本周、本月、本年、全部累计及个人最佳。 |
| 换机前导出 | 设置页可导出 ZIP，内含 GPX、`rides.csv` 和说明文件。请在卸载前导出，当前没有一键还原整个数据库的入口。 |

**使用边界**

- 在线底图使用天地图，地点搜索和沿道路规划使用高德 Web 服务，需要相应密钥和网络。未提供区域离线地图下载。规划失败时的直线提示只表示方向，不能判断道路能否通行。
- GPS 暂时失联时，轮速计可以补充距离，但无法补出缺失的地理轨迹。心率和踏频随轨迹点保存。
- Apple Watch 经兼容应用播发心率的链路待实测。多台外设并连、功率计和沿道路离线规划仍在计划中。

## 本地构建与安装

准备 JDK 17 或 21、Android SDK 35 和 platform-tools。用 Android Studio 打开项目，或在项目根目录的 `local.properties` 中配置 SDK 路径。开发时可选填下列密钥，仅 Debug 包会将其作为回退值。用户在应用中填写的值优先。不要分发带个人密钥的 Debug APK。

```properties
sdk.dir=C:/Android/Sdk
tianditu.tk=你的天地图服务端密钥
amap.web.key=你的高德Web服务密钥
```

Windows PowerShell 下运行以下命令。macOS 和 Linux 可把 `.\gradlew.bat` 换成 `sh ./gradlew`。

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

覆盖更新需要包名和签名一致。Debug 包名为 `com.augists.bikecomputer.debug`，Release 为 `com.augists.bikecomputer`，两者数据独立。

<details>
<summary>Release 签名与构建</summary>

在 `local.properties` 中配置以下四项，也可通过 `BIKE_KEYSTORE_PATH`、`BIKE_KEYSTORE_PASSWORD`、`BIKE_KEY_ALIAS`、`BIKE_KEY_PASSWORD` 提供。请单独保管签名文件及密码。

```properties
release.storeFile=C:/keys/bike.keystore
release.storePassword=替换为实际密码
release.keyAlias=bike
release.keyPassword=替换为实际密码
```

运行 `.\gradlew.bat :app:assembleRelease`。配置有效时生成 `app/build/outputs/apk/release/app-release.apk`。缺少签名配置时生成 `app-release-unsigned.apk`，需要签名后才能安装。构建不会自动创建 GitHub Release。

分发前用 Python 3 和 Git 运行 `.\gradlew.bat :app:verifyRelease`，合并检查签名配置、构建、单测、Lint、Git 历史和暂存区，以及解压后的 APK 内容。扫描器只比对本机已知密钥和部分敏感模式，仍需核对 APK 的签名指纹。如需指定解释器可设置 `PYTHON` 环境变量。

</details>

## 测试与文档

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease
```

v1.0.0 通过 240 项自动化测试，Release Lint 无错误。HiBreak 真机验证覆盖路线切换、重命名、返程、暂停与续骑、计圈、历史筛选和单位切换。GPS 与轮速交接使用模拟输入测试，仍需户外实测。

本页截图由 `HudScreenshotTest` 用示例数据渲染。运行测试后可在 `app/build/screenshots/` 查看。旧版真机截图保留在 [device 目录](docs/screenshots/device)，供历史对照。

- [产品进度、验收清单与外设规划](docs/01-product-plan.md)
- [技术方案、数据模型与回归测试](docs/02-tech-design.md)
- [GPS 故障排查与真机验证](docs/03-gps-verification.md)
