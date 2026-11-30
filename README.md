# 漫迹 Waytrace · Android

「漫迹」的 Android 原生实现，与 iOS 版（`PathTracker-iOS16-TrollStore`）**共用同一套 SQLite 结构、同一套坐标约定（WGS-84）、同一套编解码格式**，两端的备份文件可以互相恢复。

- 语言 / UI：Kotlin + Jetpack Compose（Material 3）
- 最低系统：Android 8.0（API 26），targetSdk 35
- 包名：`com.waytrace.android`
- 当前版本：`1.3.0`（versionCode 4）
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
├── export/     GPX 导入（GpxCodec）/ 导出（GpxExporter）、系统日历导出
└── ui/         Compose 页面：今天 / 足迹 / 省市县 / 旅程 / 统计 / 护照 / 此生必去 / 第一次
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

## Phase 2 已实现

- 省市县点亮地图（单个 Overlay 自绘 + 视口裁剪，zoom < 7 跳过县）+ GitHub 双向同步
- 地点管理与自定义类型、足迹 / 国家 / 省 / 市详情页
- 版本 1.1.0

## Phase 3 已实现（1.2.0）

- **旅程**：扫描 stays 自动发现「离开常住地 80km 以上的多日行程」，收入 / 忽略（`user_prefs.dismissedTrips`）；
  手动新建 / 编辑 / 删除；徒步 / 跑步 / 骑行手动高精度记录（轨迹带 `trip_id`，模式覆盖自动分类）；
  详情页路线地图、停留、里程时长、备注；GPX 导入（流式解析 + 停留聚簇）与单日 / 旅程共用导出
- **护照与印章**：4 种封面（酒红 / 藏青 / 墨绿 / 夜黑），Canvas 出入境章、34 省朱砂印、城市纪念章、
  套章进度；读写 `app_backup_state.border_overrides` / `visas`
- **此生必去**：中国 100 + 世界 100，HEIC 原图随包（API 28+ `ImageDecoder`，低版本渐变占位）；
  按 stays 自动点亮、手动点亮、想去；夜空星图 + 100 格进度；读写 `must_see`
- **统计**：总里程 / 天数 / 方式分布 / 走过的路全历史地图（时间 + 方式筛选）、旅人画像、
  京杭大运河 / 318 / 丝绸之路 / 66 号公路的里程换算
- **第一次**：按年份倒序；新城市过滤「省 / 自治区 / 未知地点」兜底名（直辖市与港澳台保留）；
  相册匹配严格按日期 + 坐标（城市 50km / 必去 15km / 国家 200km，无 GPS 仅 ±30 分钟），
  一张照片只给一条「第一次」；天涯海角四至罗盘

## Phase 4 已实现（1.3.0）

- **全屏地图轨迹点编辑器**：浏览态严格只读，右上角圆形磨砂按钮（编辑 / 显示原始落点 / 复位全景 / 关闭）；
  原始落点按 10dp 屏幕间距抽稀自绘（首尾与选中点必画），主题蓝实心 + 细白描边；
  编辑态「完成」在上、「撤销」常驻占位置灰；选中点自动偏移到屏幕上方 28% 处；
  双模式拖动（长按 0.28s 摇杆微调 / 轻点切换地图直接拖动）；
  拖动期间底部卡片变橙色提示条，进入取消区（外扩 10dp）变红，松手还原且不落库；
  底部可折叠点列表支持定位、多选批量删除；所有改动压入撤销栈（最多 40 步）
- **日历导出完整版**：同步未导出 / 按时间范围（起止双向联动）/ 全部导出；勾选预览、全选；
  单一日历或按类型写入不同系统日历；5 种标题格式、备注开关（心情只写 Emoji）、
  包含未标记、排除类型多选；停留详情「⋯」菜单单条快捷导出；
  已导出 `stay.id` 写入 `app_backup_state.calendar_exported_ids`（JSON 数组，iOS 同构）
- **回忆卡片**：今天页「久别重逢」与「那年今日」支持右上角关闭，
  设置页新增「显示『那年今日』」开关（关闭时 Toast 提示可在设置重新开启）

## 后续可做

- LZFSE 编码（与 iOS 体积对齐）、隐私区域脱敏
- 轨迹回放、分享卡片、地图点选新增停留

## 已知取舍

- `assets/ChinaGeoJSON/` 26 MB + `assets/MustSee/` 24 MB HEIC（400 张：原图 + 缩略图），
  debug APK 约 69 MB。HEIC 已加入 `noCompress`，保证 `ImageDecoder.createSource` 能按文件描述符读取。
- debug 包沿用 `com.waytrace.android` 作为 applicationId（按需求不追加 `.debug`），
  `FileProvider` authority 取 `packageName + ".fileprovider"`。
