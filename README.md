# 漫迹 Waytrace · Android

「漫迹」的 Android 原生实现，与 iOS 版（`PathTracker-iOS16-TrollStore`）**共用同一套 SQLite 结构、同一套坐标约定（WGS-84）、同一套编解码格式**，两端的备份文件可以互相恢复。

- 语言 / UI：Kotlin + Jetpack Compose（Material 3）
- 最低系统：Android 8.0（API 26），targetSdk 35
- 包名：`com.waytrace.android`
- 当前版本：`1.0.0`（versionCode 1）
- 地图：osmdroid + 高德标准瓦片（免 Key，零配置跑通）；地图已封装在 `ui/OsmMap.kt`，后续替换成高德官方 SDK 只改这一个文件

## 构建

```bash
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

需要 JDK 17。仓库自带 Gradle Wrapper（8.9）与 AGP 8.7.3 / Kotlin 2.0.21。

推送 `main` 分支即触发 `.github/workflows/build-apk.yml`：ubuntu-latest + JDK 17 编译 debug APK，
自动发到 Releases 的 `latest-build` 标签（`gh release upload --clobber` 覆盖），
手机直链下载即可安装。

## 与 iOS 数据互通的 4 个关键点

1. **表结构完全一致**：`track_chunks` / `stays` / `trips` / `privacy_zones` / `place_rules` /
   `app_backup_state`，表名、列名、列顺序（`track_chunks.trip_id` 同样用 `ALTER` 追加在末尾）都对齐。
   时间在库里是 **Unix 秒（REAL）**，Android 内存里用毫秒，读写时统一换算。
2. **`points_data` 编解码**（`core/TrackCodec.kt`）：1 字节版本号 + Float64 基准时间 +
   N × (Float64 lat, Float64 lon, Float32 alt/speed/acc/dt)，小端，与 iOS `TrackCodec` 逐字节一致。
   - 读：支持 iOS 写入的 `bvx2` / `bvx1` / `bvxn` / `bvx-` 四种 LZFSE 块
     （依赖 `org.radarbase:lzfse-decode`，纯 JVM 的 Apache-2.0 实现）。
   - 写：**不压缩**，直接写裸 blob。iOS 的 `decompressed(using: .lzfse) ?? blob` 有回退分支，
     因此两边仍能无损互通；代价是 Android 写入的切片体积约为 iOS 的 3～4 倍
     （400 点约 12.8 KB），Phase 2 可以补一个 LZFSE 编码器。
3. **坐标**：库里永远是 WGS-84。只有在渲染高德底图和地图点选时才走
   `core/ChinaCoord.kt`（1:1 移植 iOS `ChinaCoordinates`，含大陆多边形 / 港澳 / 台湾排除框），
   保证底图零偏移，回写数据库时再迭代求逆。
4. **备份**：`data/BackupManager.kt` 导出即整库快照（文件名 `Waytrace16-Backup.sqlite`），
   恢复用 `ATTACH DATABASE` 按列名搬运，支持覆盖 / 合并；
   恢复后执行与 iOS 相同的「过旧未闭合停留自动闭合」（30 分钟阈值），避免跨天幽灵停留。

## 目录

```
app/src/main/java/com/waytrace/android/
├── core/       坐标转换、Geo 计算、枚举（rawValue 与 iOS 对齐）、TrackCodec、时间与偏好
├── data/       SQLiteOpenHelper、模型、Store（StateFlow 单一数据源）、备份导出/恢复
├── location/   TrackingEngine（跳点过滤/停留聚合/切片）、前台服务、逆地理、国界兜底
├── export/     GPX 导出、系统日历导出
└── ui/         Compose 页面：今天 / 全屏地图 / 停留详情 / 设置 / 占位页
app/src/main/assets/   CountryBorders.json（离线国界）+ ChinaGeoJSON/（Phase 2 省市县用）
```

## Phase 1 已实现

- 底部 5 Tab 骨架：今天、足迹、省市县、旅程、统计（后 4 个为占位页）
- 记录引擎（前台服务 + 原生 `LocationManager`，GPS + Network，零 GMS 依赖）
  - 三档精度：精细 5m/1s、均衡 20m/5s、省电 100m/10min
  - 跳点过滤、400 点 / 20 分钟切片、120 米 / 4 分钟停留聚合、15 分钟同点重入合并
  - 活跃地点规则吸附（`place_rules`）、逆地理（Geocoder → CountryBorders 兜底）
  - 通知常驻 + `PARTIAL_WAKE_LOCK` + 开机自启
- 今天页：状态胶囊（状态/模式/暂停/精度）、路线卡片、统计栏、时间线（最新/最早切换、
  相邻同方式移动段合并、停留详情编辑名称/类型/时间/心情/备注、移动段改方式或删除）、导出当天 GPX
- 全屏地图：双指缩放拖动 + 左下角统计 HUD + 一键回到当天范围
- 设置页：自动记录、精度模式、权限与电池优化引导、备份导出 / 合并恢复 / 覆盖恢复、
  导出至系统日历

## Phase 2 计划

- 足迹 / 省市县 / 旅程 / 统计四个页面
- LZFSE 编码（与 iOS 体积对齐）、隐私区域脱敏
- 轨迹回放、分享卡片、地图点选新增停留

## 已知取舍

- `assets/ChinaGeoJSON/` 有 26 MB，Phase 1 实际未用到，会让 APK 偏大（约 30 MB）。
  确认 Phase 2 方案后可以改成按需下发或只留省级文件。
- debug 包沿用 `com.waytrace.android` 作为 applicationId（按需求不追加 `.debug`），
  `FileProvider` authority 取 `packageName + ".fileprovider"`。
