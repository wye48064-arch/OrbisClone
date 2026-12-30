# OrbisClone 交接文档（HANDOFF）

> 交接时间：2026-12-30  
> 交接对象：接手继续开发/验收的 AI（GPT Codex）  
> 适用仓库：`C:\Dev\Projects\orb-android`（或任意已 clone 的本地副本）  
> 说明：`README.md` 的进度表是早期版本，已经落后于当前代码；以本文件、`DESIGN.md` 和 git 历史为准。

## 1. 项目与仓库状态

### 项目是什么

Orbis Android 是 iOS 版 Orbis（私人藏馆：书库 / 音库 / 影库 三合一）的安卓原生复刻版，个人自用、不分发。

- 应用包名：`com.wye.orbis`
- 形态：单 Activity + Jetpack Compose + Navigation；底部四 Tab（主页、书库、音库、影库）+ 独立圆形搜索入口
- 固定深色主题：纯黑/深色底、白字、单一强调色，液态玻璃组件使用 Glasmio
- 当前代码已包含：影库（TMDB + 导入苹果 CMS 片源 + Media3 播放器）、音库（导入音源 + 队列/后台播放/歌词/播放页）、主页、书库占位、统一设置与崩溃日志页

### 仓库与远端

- 本地仓库：`C:\Dev\Projects\orb-android`
- 远端：`https://github.com/wye48064-arch/OrbisClone.git`
- 默认远端分支：`origin/main`
- 当前开发分支：`fix-video-source`
- 功能代码基线（本文件撰写时最新 HEAD）：`3448bec451c7422492d784a8a88ccc260aebe8ca`
  - 提交信息：`fix(video): unify source identity, auto source selection and bare player controls`
  - 该提交已 push 到 `origin/fix-video-source`
- 本文件 `HANDOFF.md` 会在功能基线之后追加一个文档提交并 push；接手时最新完整 commit 请以 `git log -1 --format=%H` / `git rev-parse HEAD` 为准

### main 与分支状态（2026-12-30 核对）

| 分支 | 当前 commit | 状态 |
| --- | --- | --- |
| `origin/main` | `4bca14eae4e89352e61db9c0a3c840820e7fd3d3`（tag `build-17`） | 远端主线；包含已合并的 `fix-video-restore`（`5bf32e3`）及此前 main 提交 |
| 本地 `main` | `fa330caaba3a86ed60c485a6aed304db235e7438`（tag `build-15`） | 比 `origin/main` 落后 3 个提交；不要把它当作最新 main，也不要直接改 main |
| `origin/fix-video-source` | `3448bec451c7422492d784a8a88ccc260aebe8ca` | 领先 `origin/main` 9 个提交、落后 0 个；**尚未合并，待真机验收** |
| 本地 `fix-video-restore` | `5bf32e3` | 已包含在 `origin/main`；远端同名分支已删除，本地分支可清理 |
| `origin/old-pc-video` | `7ebea0a` | 旧参考分支，未合并，不作为当前开发基线 |

- 当前没有未提交改动（`git status --short` 为空）。
- 当前没有 stash（`git stash list` 为空）。
- `fix-video-source` 相对 `origin/main` 的 9 个提交（从旧到新）：

| commit | 摘要 |
| --- | --- |
| `6896c37` | 影库换源下拉菜单与片源导入，右上角统一设置齿轮 |
| `5e5ec3c` | 修复换源菜单滚动、内页返回钮、第三方 Hero 海报、转场重影与继续观看卡片尺寸 |
| `b2d4186` | 转场改不透明横滑、第三方源元数据补全、玻璃弹出菜单与播放器功能补齐 |
| `d54cfa7` | 修复点击播放闪退并恢复换源菜单液态形变、优化轮播与详情资源来源、补齐播放内核设置 |
| `8699373` | 补强崩溃捕获与播放面包屑，修复换源菜单残留并挂载影视播放设置 |
| `fa7d24a` | 细化播放崩溃面包屑并读取系统退出原因，服务初始化失败自动降级 |
| `7de2a7e` | 播放页改用静态玻璃按钮，避开 Glasmio 采样 PlayerView 导致原生 SIGSEGV |
| `130c0bf` | 修复播放页手势与按钮冲突，新增全屏与默认方向设置，打通资源来源点击跳转 |
| `3448bec` | 统一影视源身份与原地换源、播放器裸图标与布局修复、TMDB 自动找源/失败切换 |

## 2. 技术栈与构建方式

### 技术栈

- 语言/UI：Kotlin `2.5.0`、Jetpack Compose（Compose BOM `2026.12.00`）、Material 3、Navigation Compose
- 架构：MVVM（`ViewModel` + `StateFlow`）、Repository + DataStore
- 网络/图片：Retrofit `2.11.0`、OkHttp `4.12.0`、Gson、Coil `2.7.0`
- 播放：AndroidX Media3 `1.8.0`（ExoPlayer + HLS + MediaSession）
- 存储：Preferences DataStore `1.1.7`（不保存敏感内容到明文；TMDB API Key 用 Android Keystore AES-GCM 加密）
- 液态玻璃：`io.github.neoruaa.glasmio:glasmio-scaffold:0.1.7`（要求 API 31+，因此 `minSdk = 31`）
- Android 配置：`applicationId = "com.wye.orbis"`、`minSdk = 31`、`targetSdk = 37`、`compileSdk = 37 (minor 2)`、仅打包 `arm64-v8a`
- 当前版本号：`versionCode = 1`、`versionName = "0.1.0"`

### 本地构建环境（当前 Windows PC）

已确认的环境变量（PowerShell）：

```powershell
$env:JAVA_HOME = 'C:\Dev\Tools\jdk-17.0.21.1+2'
$env:ANDROID_HOME = 'C:\Dev\Cache\AndroidSdk'
$env:ANDROID_SDK_ROOT = 'C:\Dev\Cache\AndroidSdk'
$env:GRADLE_USER_HOME = 'C:\Dev\Cache\gradle'
$env:Path = "C:\Dev\Tools\Git\cmd;$env:ANDROID_HOME\platform-tools;$env:Path"
```

- JDK：Temurin OpenJDK `17.0.21.1+2`
- Git：`C:\Dev\Tools\Git\cmd\git.exe`
- ADB：`C:\Dev\Cache\AndroidSdk\platform-tools\adb.exe`
- 当前 `adb devices`：空列表，未连接真机

### 出包命令与产物

```powershell
Set-Location 'C:\Dev\Projects\orb-android'
.\gradlew.bat :app:assembleRelease --console=plain
```

- APK 输出：`C:\Dev\Projects\orb-android\app\build\outputs\apk\release\app-release.apk`
- R8 mapping（排障用）：`C:\Dev\Projects\orb-android\app\build\outputs\mapping\release\mapping.txt`
- 最近一次已验证构建：`3448bec` 的 `:app:assembleRelease` 成功，APK 约 `88.5 MB`（2026-12-30 18:43）
- 已交付给用户的 APK 副本（Windows 工作区）：
  `C:\Users\20903\AppData\Local\Doubao\User Data\Profile 3\.doubao\agent_mode\workspace\OrbisClone-fix-video-source-3448bec.apk`
- 本地出包给用户时：把 APK 放到工作区/可下载位置，用本地文件交付卡片（如 `present_files`）；**不要把 GitHub Release 直链当作 APK 交付方式**。

### CI

- workflow：`.github/workflows/android.yml`
- 触发：push 到 `main`，或手动 `workflow_dispatch`
- 行为：JDK 17 + `./gradlew assembleRelease --no-daemon --stacktrace`；上传 `app/build/outputs/apk/release/*.apk` 与 `mapping.txt`；发布 GitHub Release（tag `build-<run_number>`，标题 `Orbis Android build <run_number>`）
- 注意：CI 不监听功能分支 `fix-video-source`；功能分支验证请在本地 `assembleRelease`，不要在未验收前把功能分支合并进 `main`。

### 签名、R8 与 release 注意

- 签名配置在 `app/build.gradle.kts` 的 `signingConfigs.orbis`：
  - keystore：`keystore/orbis-debug.jks`
  - alias：`orbis`
  - 密码和 key 密码写在 `signingConfigs.orbis` 中（当前是本地调试签名）
  - `debug` 和 `release` 都使用同一 `orbis` 签名，可用于覆盖安装；不要重新生成 keystore，否则旧包无法覆盖安装
- `release` 已开启：
  - `isMinifyEnabled = true`
  - `isShrinkResources = true`
  - `proguard-android-optimize.txt` + `app/proguard-rules.pro`
- `proguard-rules.pro` 已保活：
  - `io.github.neoruaa.glasmio.**`（含 JNI 原生库和反射路径）与 `com.nevoit.sfcompose.**`
  - Gson 及 `TypeToken` 子类、`@SerializedName` 字段、注解与泛型签名
  - `com.wye.orbis.data.video.**`、`com.wye.orbis.data.audio.**`、`com.wye.orbis.playback.**`、`com.wye.orbis.ui.audio.**`
  - `OrbisApplication`、`AppContainer`、`VideoPlaybackService`、`ExternalVideoPlayer`、`GlassPopupMenuKt`、`VideoMetadataEnricher`、`VideoSourceSearchCache`
  - `VideoDetailViewModel` 与 `ui.video.*ViewModel` 的构造器、`TmdbApi`
- R8 坑（已踩过，导致启动闪退）：
  - 不要用匿名 `object : TypeToken<List<Model>>() {}`；R8 会裁掉匿名子类的泛型签名，运行时抛 `IllegalStateException: TypeToken must be created with a type argument`
  - 统一用 `TypeToken.getParameterized(List::class.java, Model::class.java).type`
  - 新增需要 Gson 反射序列化的模型、Service 或反射构造的 ViewModel 时，确认 keep 规则覆盖；不要随意删 `app/proguard-rules.pro`
  - release 报错时保留 `mapping.txt`，结合 `CrashLogger` 日志定位

## 3. 目录结构与关键文件

源码根：`app/src/main/java/com/wye/orbis/`

### 根与入口

- `OrbisApplication.kt`：Application 入口；`AppContainer` 创建 OkHttp（connect 15s/read 25s/write 25s/call 40s）、各 DataStore、Repository、全局 `pendingPlayback` 和 `applicationScope`；安装崩溃处理器、启动 `:crash` 进程崩溃页、上次会话疑似原生崩溃检查
- `MainActivity.kt`：单 Activity 宿主，支持 PiP、configChanges；承载 Compose `OrbisApp`
- `CrashLogger.kt` / `CrashActivity.kt`：同步文件崩溃日志、播放面包屑、系统退出原因（`REASON_CRASH_NATIVE`/`SIGSEGV`）读取与 `:crash` 独立进程崩溃页
- `app/src/main/AndroidManifest.xml`：`MainActivity`、`MusicService`（MediaSessionService）、`VideoPlaybackService`、`CrashActivity`（`:crash` 进程）、PiP 和网络/前台媒体权限
- `app/src/main/assets/video_seed.json`：TMDB 网络失败时的首页兜底种子数据，仅用于保持版式，不是第三方片源

### `data/video/`（影库数据层）

- `VideoModels.kt`：影库领域模型、`MediaType`、`VideoBrief/VideoDetail/VideoPlayEpisode`、`WatchProgress`（含 `year`/`identityKey` 统一身份）、`VideoSourcePreference`、`PlaybackRequest`、`VideoSourceConfig`、`cmsSyntheticId`、`tmdbIdentityKey`/`titleIdentityKey`/`matchesFilm`
- `TmdbApi.kt`：TMDB v3 Retrofit 接口（相对路径）
- `VideoRepository.kt`：TMDB 请求、代理/官方模式切换、图片 URL、详情/季集映射、失败兜底种子数据
- `VideoCmsRepository.kt`：苹果 CMS VOD 接口解析；`parseBrief/fetchDetail` 固定把 CMS 条目标成 `MediaType.Tv`、`tmdbId = cmsSyntheticId(sourceId, vodId)`（稳定哈希合成 id，**不是真实 TMDB id**），并解析播放线路/直链
- `VideoSourceStore.kt`：已导入片源与当前选中源（DataStore `orbis_video_sources`）；默认只有 TMDB，**不预置第三方片源**；`addImported/removeSource/selectSource`
- `VideoSourceImporter.kt`：片源导入清单解析、校验与导入
- `VideoSourceSearch.kt`：跨已导入源并发搜索片名+年份；清晰度排序（HD/正片优先于 TC/抢先/枪版）、耗时、匹配分；单源超时约 5.2 秒；`VideoSourceSearchCache` TTL 10 分钟；返回 `VideoSourceSearchRow`
- `VideoMetadataEnricher.kt`：用第三方 CMS 条目片名/年份匹配真实 TMDB id 与年份，带缓存
- `VideoLibraryStore.kt`：DataStore `orbis_video_library`，保存 `progress_json`、`favorites_json`、`watched_keys`、`recent_searches_json`、`video_source_prefs_json`；启动清理并合并重复进度（同片名保留 `updatedAt` 最新，保留最新源和进度）；保存每部片的当前源偏好
- `VideoSettingsStore.kt`：DataStore `orbis_video_settings`；TMDB 地址/图片域名/官方模式/API Key（Keystore AES-GCM 加密）；播放器偏好（跳过片头/自动连播/自动 PiP/后台播放/默认比例/记住进度/片头片尾/倍速/播放内核/默认方向/失败回退/禁用后台播放服务调试开关）

### `data/audio/`（音库数据层）

- `MusicSource.kt`：音源 JSON 描述文件解析、已导入音源存储（`orbis_music_sources`）、通用 HTTP 音源 API；默认无内置音源，不读取/保存 cookie
- `MusicModels.kt`：歌曲、歌单、音源配置等模型
- `MusicRepository.kt`：按已导入音源聚合搜索/歌单/播放地址/歌词等
- `MusicLibraryStore.kt`：音乐库本地记录/收藏/状态
- `LyricRepository.kt`：歌词拉取与逐字歌词解析，失败不崩溃

### `playback/`（播放内核与服务）

- `VideoPlaybackService.kt`：影视前台播放服务（可在设置中通过调试开关禁用）
- `ExternalVideoPlayer.kt`：外部播放器调起与失败回退
- `MusicPlayback.kt`：音库 ExoPlayer 单例、队列和状态流
- `MusicService.kt`：Media3 `MediaSessionService` 后台播放/通知栏/锁屏控制
- `PlaybackQueueManager.kt`：播放队列管理、上一首/下一首代理

### `ui/`（界面层）

- `OrbisApp.kt`：根 Composable；`GlasmioBackdropHost` 包裹 `NavHost`；四 Tab + 搜索路由；统一播放入口 `handlePlay`（外部播放器优先/回退内置）；页面转场为 320ms 不透明横滑；底栏滚动联动
- `navigation/OrbisTab.kt`、`navigation/Routes.kt`：四个底栏 Tab 与全部路由，包括 `video/detail/{mediaType}/{tmdbId}?sourceId=&vodId=`、`video/player`、`video/sources`、`video/history`、`video/favorites`、音库路由等
- `ui/theme/`：固定深色 tokens（`Color.kt`、`Theme.kt`）
- `ui/components/`：
  - `OrbisBars.kt`：顶栏/玻璃图标按钮
  - `OrbisGlass.kt`：页面级 Glasmio 玻璃宿主封装
  - `GlassPopupMenu.kt`：统一液态玻璃弹出菜单（规格见 `DESIGN.md`）
  - `liquid/OrbisLiquidBottomBar.kt`、`liquid/OrbisBarScrollLink.kt`：Glasmio 底栏与滚动收缩联动
- `ui/video/`：
  - `VideoScreen.kt`：影库首页（Hero 视差轮播、继续观看、分区、片源切换/导入入口、右上设置齿轮）
  - `VideoDetailScreen.kt`：影视详情页、资源来源区（原地切源、不跳新页）、自动找源弹窗、季/集/线路选择
  - `VideoPlayerScreen.kt`：ExoPlayer 播放页（当前核心修改文件）；播放器控件、选集/换源面板、手势与全屏、自动找源与失败切换、进度保存
  - `VideoComponents.kt`：影库通用组件/玻璃圆钮（非播放页可继续使用）
  - `VideoHistoryScreen.kt` / `VideoFavoritesScreen.kt` / `VideoSearchScreen.kt` / `VideoCategoryScreen.kt` / `VideoLibraryScreen.kt` / `VideoSourcesScreen.kt` / `VideoSettingsScreen.kt`：继续观看/历史、收藏、搜索、分类、片源片库、片源导入管理、影视设置
- `ui/audio/`：`AudioScreen.kt` 音库首页、`AudioHomeScreens.kt`、`AudioCollectionScreen.kt`、`AudioListScreen.kt`、`AudioSourcesScreen.kt`、`MusicPlayerScreen.kt`、`AudioViewModel.kt`、`AudioComponents.kt`、`PlayerMeshBackground.kt`（API 33+ RuntimeShader/AGSL 动态背景，31-32 回退径向渐变）
- `ui/home/HomeScreen.kt`：主页
- `ui/books/BooksScreen.kt`：书库当前为占位/本地阅读器方向
- `ui/search/SearchScreen.kt`：独立搜索页
- `ui/settings/`：设置首页、九个二级分组、崩溃日志查看页

## 4. 设计规矩

### `DESIGN.md` 当前内容

仓库根 `DESIGN.md` 是“设计组件登记表”，要求：**新增或替换可复用 UI 组件时必须登记，避免同类界面重复实现和风格漂移**。

当前文件里正式登记的是 `GlassPopupMenu`（`ui/components/GlassPopupMenu.kt`）：

- 全软件统一液态玻璃弹出菜单（详情三点、季/线路/选集下拉、分类筛选、音库播放页三点等）
- 圆角 16dp；半透明深色玻璃底 + 白色 12% 叠加 + 1dp 白色 18% 描边 + 轻投影
- 菜单项文字 15sp 白色、项高 48dp、选中项系统蓝 + 勾选、项间 0.5dp 分隔线
- 点按缩放 0.97 反馈
- 展开 `scale 0.9 → 1` + `alpha 0 → 1`，`tween(200)`，收起反向
- 默认最大高度 340dp，超出内部滑动；贴触发按钮下方/右对齐、离屏幕边至少 12dp、底部放不下自动翻上
- 不要用它替代页面转场；展开期间有自动轮播应暂停自动翻页

### 既有设计约束（来自本轮需求和已确认行为，接手必须保持）

1. **四 Tab 独立**：主页、书库、音库、影库分别独立；底部四 Tab + 独立搜索入口，不要增删/折叠 Tab，不要把设置塞回底栏（影库首页右上角有统一设置齿轮）。
2. **整体风格**：固定深色、纯黑/深色底、白字、单一强调色；液态玻璃只用于底栏、全局按钮、搜索框、菜单等 Glasmio 组件；避免 AI 模板感的渐变堆叠、大圆角卡片、装饰性英文小标签等；没有要求时不要改主题配色或别的页面。
3. **液态玻璃组件**：优先使用 Glasmio 原生组件（`GlasmioNavigationBarWithTrailingItem`、`GlasmioIconButton`、`GlasmioSearchBar`、`GlasmioMenu/GlasmioMenuItem` 等）；菜单保留 Glasmio 液态形变动画，不要用自绘 Popup 替代。新增可复用组件要登记到 `DESIGN.md`。
4. **播放页禁止 Glasmio 采样 PlayerView**：
   - 历史上播放页使用 `GlasmioIconButton`/旧玻璃按钮时，Glasmio 原生库 `libglasmio_liquid_menu_sdf.so` 对 `PlayerView/SurfaceView` 做 backdrop 采样，导致 `REASON_CRASH_NATIVE`/SIGSEGV 闪退；
   - 播放页控件保持当前裸图标/静态实现：`PlayerBareIconButton` / `PlayerBareTextButton`，白色线条图标直接放在画面上，**不要圆圈底、不要玻璃圆钮背景、不要 Glasmio backdrop 采样播放器画面**；
   - 播放页所有控件只叠加在视频画面区域内：竖屏 16:9 置顶、下方只放标题/集数/简介等内容；横屏铺满全屏、横排贴边；中央播放键仅暂停时显示；跳过片头在视频右下、底栏上方；加载中时间为 `--:--`；按钮热区不小于 44dp；长按 500ms 才 2 倍速；单击显隐控件。
5. **首页/详情氛围背景**：整页使用从海报氛围色平滑过渡到纯黑的一层连续纵向渐变；Hero 图片底部用 `CompositingStrategy.Offscreen` + `BlendMode.DstIn` 渐隐到透明，不要再叠分段渐变接缝（详见经验：`compose-hero-ambient-seamless-background`）。
6. **数据与身份**：一部片只有一个详情页、一条观看记录；身份优先用真实 TMDB id，没有 TMDB 匹配时用规范化片名+年份；第三方 CMS 条目的合成 id 不能当 TMDB id；进度/来源偏好变更只通过统一身份和 `VideoLibraryStore` 持久化。

## 5. 工作规矩

- **`main` 永远可用、不直接改**：所有功能/修复在功能分支（当前 `fix-video-source`）开发；只有用户验收通过后才合并回 `main`。
- **改完立刻 push 并回报**：每次改动后 `git status` 确认干净，提交并 push 到 `fix-video-source`；回报分支名、最新 commit hash、改动文件清单、构建/自检结果。
- **验收前不合并**：未通过真机验收的功能分支不要合并 main；合并前先 fetch/pull，确保 main 与 origin/main 同步（当前本地 main 落后 3 个提交，注意先更新）。
- **换电脑先 pull**：开始工作先 `git fetch --all --prune`、`git status`、`git log -1 --oneline`，确认分支和远端一致；不要覆盖未提交内容。
- **本地不留未提交改动**：交付前提交并 push；如有 stash，须在交接/回复中说明内容和原因（当前无 stash）。
- **只改 requested 范围**：用户要求局部修改时，只改指定页面/组件，不改主题配色、其他页面和既有设置数据结构；不删现有功能；保留已修好的手势冲突、全屏、资源点击等行为。
- **APK 交付**：构建出 `app-release.apk` 后复制到工作区交付本地文件卡片下载，不要给 GitHub Release 直链；release 包是固定签名、R8 压缩的 `app-release.apk`。
- **第三方内容边界**：书源/音源/漫画源/影视片源只保留用户导入入口，不预置、不硬编码第三方地址、不保存 cookie；TMDB 代理地址不要擅自加 `/3`。
- **文档**：新增/替换可复用 UI 组件同步更新 `DESIGN.md`；历史经验/踩坑记录可补入本 HANDOFF 或 `experience/`（不要编造未验证的行为）。

## 6. 当前进度

### 已完成并 push 的功能（`fix-video-source`，`3448bec` 及之前）

1. 影库基础：TMDB 首页/分类/搜索/详情/收藏/继续观看/设置、苹果 CMS 片源导入与管理、换源菜单、播放页基础功能（线路、选集、字幕/音轨、倍速、全屏、PiP、字幕/音轨/睡眠定时、外部播放器、后台播放服务开关）。
2. 播放页原生闪退排查与修复：
   - 崩溃面包屑落盘、读取系统退出原因、`:crash` 独立进程崩溃页、设置页“查看上次崩溃日志”；
   - 播放服务初始化失败自动降级、`runCatching` 保护、可关闭后台播放服务用于排查；
   - `7de2a7e` 将播放页按钮改成静态玻璃样式，避开 Glasmio 采样 PlayerView；用户曾确认“不闪退了”；
   - `130c0bf` 修播放页手势与按钮冲突、新增全屏和默认屏幕方向设置、资源来源点击跳转（其中资源跳转逻辑被 `3448bec` 改为原地切源）。
3. `3448bec` 完成的四项修改（**待真机验收**）：
   - **资源来源统一逻辑**：TMDB 详情页点资源来源不再新开第三方详情页；原地 fetchDetail 并替换 seasons/playLines/vodId，保留 TMDB 展示元数据；当前源有选中标记；详情页 VM 记录可变当前源；第三方 CMS 详情页也展示资源来源区；
   - **统一影片身份/记录合并**：`WatchProgress` 增加 nullable `year`、`identityKey`（兼容旧 Gson JSON），key 统一为 `identityKey ?: "mediaType:tmdbId"`；`VideoLibraryStore` 启动清理并合并同片名重复记录（保留最新源和进度），后续读取/保存也合并；每部片当前源持久化到 DataStore `video_source_prefs_json`；播放页换源保持当前集数和进度；播放页选集面板新增「换源」入口与 `SourceSelectionPanel`；`PlaybackRequest` 增加 `year`/`identityKey`/`sourceName`/`fallbackSources`/`effectiveIdentityKey`；
   - **播放器裸图标与布局修复**：删除 `PlayerStaticGlassIconButton`，改为 `PlayerBareIconButton`/`PlayerBareTextButton`（44dp 热区、按下透明度反馈、无圆圈底/无玻璃背景）；顶栏标题/集数小字 + 横向滚动裸图标（投屏占位、画面比例、全屏、刷新换线路/换源、画中画、字幕、截图、播放信息、睡眠定时、倍速文字、状态时间和电量）；底部信息行（实际分辨率/FPS/码率）、细线进度条+小圆点、锁屏/上一集/暂停播放/下一集/选集；中央大播放键仅暂停时显示；竖屏和横屏控件层用 `videoOverlayModifier` 严格叠在视频区域内；竖屏 16:9 置顶，视频下方只放内容信息，不放播放控件；横屏铺满、横排贴边；跳过片头/下一集倒计时放入视频区域；加载中时间显示 `--:--`；
   - **TMDB 自动找源与失败兜底**：详情页点播放若已选源直接播；有记住的当前源先尝试当前源；没选源时并发搜索所有已导入源（片名+年份），按清晰度（HD/正片优先于 TC/抢先/枪版）+ 耗时 + 匹配分排序，自动选最快最清晰候选，期间显示「正在寻找最佳资源…」；无源/无结果弹窗并引导「查看资源来源/导入片源」；播放页对 TMDB 旧记录/无直链自动找源；`onPlayerError` 或连续缓冲超过 12 秒触发 `tryAutoFailover`，最多尝试 3 个候选（初始自动源计 1 次），全部失败才提示并给「换源」入口；选中的源记为当前源；影视相关「暂未接入影视源」文案已清除。
4. 构建验证：`3448bec` 已通过 `:app:assembleRelease`（R8 成功）；APK 已交付用户；`origin/fix-video-source` 与本地同步。

### 正在修什么 / 未验收问题清单

当前没有正在进行的未提交代码修改；`fix-video-source` 的 `3448bec` **尚未在真机验收**（构建时 `adb devices` 为空）。需要接手后重点验收/可能继续修：

- [ ] **资源来源原地切源**：TMDB 详情页点任意资源行不跳新详情页；选集/线路区切到该源数据；当前源行有选中标记；点播放使用该源；第三方源首页直接点进片子同样能在详情页下方切到其他源。
- [ ] **播放页换源**：选集面板「换源」可打开 `SourceSelectionPanel`，列出其他已搜到源；切换后保持当前集数和播放进度继续播，不退出播放页。
- [ ] **继续观看/记录合并**：同一部片不管用哪个源播放只保留一条；进度取最近一次；点进去用上次源续播；换源播放后更新该条记录的源而不是新增；第三方 CMS 播放时通过元数据匹配写入真实 TMDB id；匹配不到 TMDB 时用规范化片名做 key；旧重复记录已合并清理。重点检查同名不同年份、CMS 固定 `MediaType.Tv` 与 TMDB `movie` 不匹配、旧 DataStore JSON 反序列化兼容。
- [ ] **播放器裸图标与交互**：所有控件为白色线条裸图标、无圆圈底；顶栏/底栏/中央键/锁图标布局符合需求；每个按钮可点；图标 44dp 热区；单击显隐控件；长按 500ms 才 2 倍速；检查新引入的 `SfIcon` 名称（如 `xmark`、`tv`、`arrow.left.arrow.right`、`checkmark.circle.fill`、`lock.open.fill` 等）在真机是否有字形。
- [ ] **播放页布局**：竖屏控件全部只叠在 16:9 视频区域，视频下方黑区/内容区不出现播放控件；横屏铺满全屏、横排贴边；中央播放键仅暂停显示不重复；「跳过片头 +85s」在视频区域右下、底栏上方且不与控件重叠；加载中显示 `--:--`；确认竖屏约 200dp 高视频区里顶栏/底栏不拥挤。
- [ ] **TMDB 自动找源**：任意 TMDB 影片点播放有资源时自动找源并播放；加载显示「正在寻找最佳资源…」；无结果提示「已导入源中暂无此资源」并给资源来源/导入入口；没有导入任何源时提示导入片源；无「暂未接入影视源」；播放失败或卡顿（>12s buffering）最多自动切 3 个候选，全失败给手动换源入口；手动换源优先并持久化。
- [ ] **回归检查**：`130c0bf` 已修好的手势冲突、全屏、默认方向、资源点击相关行为不倒退（资源点击按新需求变为原地选源）；其他模块（音库、主页、书库、设置）不被影响。
- [ ] **尚未做真机安装/点播/性能验证**：需要用户接入 vivo 或手动安装 APK 反馈。

### 下一步计划（建议接手顺序）

1. 先 `git fetch --all --prune && git status`，确认在 `fix-video-source` 且 HEAD 包含 `3448bec` 与本 HANDOFF 提交；不要改 main。
2. 用 `C:\Dev\Projects\orb-android\app\build\outputs\apk\release\app-release.apk`（或重新 `:app:assembleRelease`）安装到 vivo V2183A 实测，按上面的未验收清单逐项验收；必要时用 `adb logcat` 抓 `OrbisCrash`、`AndroidRuntime`、Glasmio/ExoPlayer 日志。
3. 有问题优先在 `fix-video-source` 增量修复，只改相关模块；每轮 `assembleRelease` 后 commit + push 并回报 hash/文件清单。
4. 真机验收通过后，再按用户确认合并 `main`（先同步本地 main 到 origin/main），并通知用户/走 CI（push main 会出 Release build-N）。
5. 可选清理：已合并的本地 `fix-video-restore` 分支；不要删除 `origin/old-pc-video`，除非用户确认。

## 7. 已知坑与排障提示

### 原生闪退（最重要）

- 历史现象：点击播放后进程终止，日志停在 `开始初始化播放器`，尚未到 `ExoPlayer 已创建`；系统退出原因 `REASON_CRASH_NATIVE (reason=5)`，退出状态 `11（SIGSEGV）`，退出进程 `com.wye.orbis`；没有 Java 异常堆栈。
- 根因方向：Glasmio 的原生液态玻璃（`libglasmio_liquid_menu_sdf.so`）对播放页 `PlayerView/SurfaceView` 做 backdrop 采样，与视频 Surface 组合时触发原生崩溃；不是单纯 R8 导致。
- 已验证修复路径：`7de2a7e` 去掉播放页 `GlasmioIconButton`/玻璃采样，改为静态按钮；`3448bec` 进一步改成裸图标按钮。**播放页绝对不要恢复 Glasmio 玻璃按钮、`GlasmioIconButton`、`VideoGlassIconButton` 或任何对 PlayerView 的 backdrop 采样**。
- 排障工具（保留）：
  - `CrashLogger.recordPlaybackBreadcrumb` / `setOperation`：播放初始化步骤落盘（开始初始化 → ExoPlayer 创建 → setMediaItem → prepare 等）
  - 设置页「查看上次崩溃日志」：读 `filesDir/crash_last.txt`；`:crash` 独立进程 `CrashActivity`
  - 影视播放设置里的「禁用后台播放服务（调试）」：打开后不启动 `VideoPlaybackService`，用于隔离服务初始化问题
  - `runCatching` 降级逻辑与 `NoOpVideoSourceResolver` 占位保留，不要把异常静默吞掉导致更难排查

### 性能/卡顿点

- Glasmio 的 `GlasmioBackdropHost` 采样层（全局和影库/详情/音库页面内）有 GPU/合成开销；不要在播放页或其上层再叠玻璃采样、模糊或复杂动画。
- 影库 Hero 轮播/详情背景：`VideoScreen.kt` 前景海报使用 Coil `Size.ORIGINAL` + `FilterQuality.High` 保证清晰，代价是内存/解码；Hero 使用 1.3 倍宽背景和自动轮播。修改时注意不要无谓增加原图解码、透明层或多余的 `graphicsLayer`。
- `GlasmioMenu` 长列表（片源/换源）历史上卡顿/滚动问题；现有做法是限制最大高度（约 60% 屏高）、`LazyColumn` 只组合可见项、展开时暂停 Hero 自动翻页；不要改回一次性组合全部菜单项。
- 自动找源会并发请求所有已导入源并等待汇总（单源超时约 5.2 秒，缓存 TTL 10 分钟且缓存命中 latency=0）；源多或源慢时首次找源最多等约一个超时周期，别随意把超时改大或去掉缓存。
- 播放失败自动切换以「连续 buffering 超过 12 秒」为卡顿判定，避免频繁触发；相关状态字段（`autoFailoverCount`、`attemptedSourceKeys`、`fallbackSources`）改动时注意防止死循环/重复失败。
- 音库背景 `PlayerMeshBackground` 在 API 33+ 用 AGSL RuntimeShader，API 31-32 回退 Compose 径向渐变；性能受限机型上避免再叠其他实时着色器。

### 第三方源/音源边界

- 影视源：`VideoSourceStore` 默认只有 TMDB（`tmdb://trending`），不预置任何苹果 CMS 片源；片源由用户通过片源管理页导入（API URL/清单），`VideoCmsRepository` 只解析用户已导入源。
- 音源：`MusicSourceStore` 不内置音源、不读取/保存 cookie，只解析用户导入的 JSON 描述文件（`name/version/baseUrl/endpoints`，接口 search/playlists/playUrl/lyrics），具体接口响应只走用户导入配置。
- `VideoSourceResolver` 当前仍是 `NoOpVideoSourceResolver`（返回 null）；播放主要依赖 CMS 单集直链和 `VideoSourceSearch` 找源，不要误以为有隐藏的内置解析器。
- 不要把第三方地址、音源、书源、cookie 写进代码或 assets。

### TMDB 与 CMS 数据坑

- 默认免 key 代理：`https://tmdb.quswer.com/`，**路径不带 `/3`**（`TmdbApi` 的相对路径已经是不带 `/3` 的形式，baseUrl 末尾补 `/`）；官方模式固定 `https://api.tmdb.org/3/`，只在设置里开启官方模式并填 Key 时生效；图片默认 `https://image.tmdb.org/t/p/`。
- `VideoCmsRepository.parseBrief/fetchDetail` 固定 `mediaType = MediaType.Tv`、`tmdbId = cmsSyntheticId(sourceId, vodId)`（hash），与真实 TMDB id 不同；统一身份必须靠 `VideoMetadataEnricher`/`tmdbIdentityKey`/`titleIdentityKey`，不能拿合成 id 直接当 TMDB id。
- `WatchProgress.year`、`WatchProgress.identityKey`、`VideoSourcePreference` 等新增字段特意使用 nullable/默认值兼容旧 DataStore JSON；Gson 不会给缺失字段填 Kotlin 默认值，改模型时保持向后兼容，避免旧安装升级启动崩溃。
- 当前已知代码注意点（不一定是 bug，接手后按验收反馈决定是否修）：
  - `favorites`/`watched` 仍按路由原始 `tmdbId` 记录，还没全部改成统一身份；
  - `ExternalLinksRow` 的 TMDB 链接类型使用 `detail.mediaType`；CMS 条目固定 Tv 但匹配到 TMDB movie 时，链接可能是 `/tv/<真实movie id>` 形式，需验证；
  - 详情页自动找源会等所有源结束才按清晰度+耗时选择（不是第一个返回就立即播）；
  - `SourceSelectionPanel` 空态目前只有提示文案，没有直接跳设置/导入页的按钮；
  - `VideoDetailScreen.kt` 可能残留未使用的 `SourceSearchOutcome`/旧 import（不影响编译）；
  - 播放页新增 `SfIcon` 图标名需真机确认字形，缺字形就换成已确认存在的系统符号或自绘线条图标。

### 构建/环境坑

- 当前 Windows 环境 `adb devices` 为空；不要声称做过真机验证，只能说明编译通过 / 待用户验收。
- 只打包 `arm64-v8a`；`minSdk = 31` 是 Glasmio 要求，不要降 minSdk。
- 本地 `gradlew.bat` 需要 JDK 17、Android SDK platform/build-tools 37 和上述环境变量；Gradle 缓存位于 `C:\Dev\Cache\gradle`。
- `glasmio-icons` 自带 SF Symbols 字形资源体积约 72 MB，debug/ release 包体偏大是已知现象；不要当成错误去删 Glasmio 资源。
- CI 只在 push main 或 workflow_dispatch 触发；在 `fix-video-source` 上必须本地构建验证。

## 8. 真机信息

- 用户真机：**vivo V2183A**
- 系统：**Android 16**
- CPU 架构：**arm64（arm64-v8a）**
- 应用包名：`com.wye.orbis`
- 当前构建环境未连接 ADB（`adb devices` 无设备），最近一轮 `3448bec` 只有 `:app:assembleRelease` 编译验证，真机点播验收待完成
- 历史闪退记录（供对照）：`REASON_CRASH_NATIVE (reason=5)`、`SIGSEGV (11)`、进程 `com.wye.orbis`、停在「开始初始化播放器」；之后 `7de2a7e` 静态按钮版本用户反馈“不闪退了”

## 9. 交接检查清单（给下一位）

- [ ] `git fetch --all --prune` 后确认当前分支为 `fix-video-source`，工作区干净，无 stash
- [ ] `git log -1 --format=%H` 记录当前交接 commit；功能基线是 `3448bec451c7422492d784a8a88ccc260aebe8ca`
- [ ] 阅读 `DESIGN.md`、本文件和 `app/build.gradle.kts`、`app/proguard-rules.pro`
- [ ] 真机安装最新 APK，按第 6 节未验收清单逐项点播验证（优先测：资源行原地切源、播放中换源保进度、继续观看同片一条、裸图标布局、TMDB 自动找源/失败切源）
- [ ] 有修改则保持只在 `fix-video-source`，改完 `:app:assembleRelease`，commit + push，并回报分支名/commit hash/改动文件/是否真机验证
