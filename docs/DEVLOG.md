# 前端移植：Tyranor Next → Torii

> 这份文档记录「把 Tyranor Next 的前端搬到 Torii」的实际进展与技术决定。
> 上一版结论「不引入 Miuix」已被推翻，见 §1。

## 1. 工具链：与 Tyranor 对齐（已打通）

之前判断「Miuix 0.9.2 要 Kotlin 2.4 + Compose MP 1.11，会把 AGP 推到 9.x 从而毁掉 Winlator 的 NDK 构建」。
实测这条推断不成立：**AGP 8.13.2 就能跑通 Compose 1.11.2 + Kotlin 2.4.0 + Miuix 0.9.2，NDK 24 的 C/C++ 构建完全正常。**

于是放弃「用 Material3 重写那 10%」的方案，改为**整份照搬 Tyranor 的 UI**。

| 项 | 旧 | 现 |
|---|---|---|
| AGP | 8.4.2 | **8.13.2** |
| Kotlin | 2.0.21 | **2.4.0** |
| Compose Compiler | 2.0.21 | **2.4.0** |
| Compose | BOM 2024.10.00（1.7.4） | **显式 1.11.2** |
| material3 | BOM 提供 | **1.4.0** |
| compileSdk | 35 | **37** |
| Gradle | 8.14.5 | 8.14.5（不变） |
| NDK | 24.0.8215888 | 24.0.8215888（不变） |
| minSdk / targetSdk | 26 / 28 | 26 / 28（不变） |

新增依赖：

```
top.yukonga.miuix.kmp:miuix-ui-android:0.9.2
top.yukonga.miuix.kmp:miuix-preference-android:0.9.2
io.github.kyant0:backdrop:1.0.2
androidx.biometric:biometric:1.1.0
androidx.exifinterface:exifinterface:1.3.7
androidx.activity:activity-compose:1.13.0
androidx.lifecycle:{runtime-compose,viewmodel-compose}:2.10.0
```

### 两个坑

1. **不要用最新的 compose-bom**。`2026.12.00` 会把 Compose 拉到 1.13.1、material3 拉到 1.5.0，
   这些 AAR 的 metadata 硬性要求 **AGP ≥ 9.1.0**，`checkDebugAarMetadata` 直接失败。
   Miuix 只要求 foundation 1.11.x，所以**显式钉 1.11.2** 即可，不需要升 AGP 9。
2. `compileSdk 37` 超出 AGP 8.13.2 的推荐上限（36），需要在 `gradle.properties` 里加
   `android.suppressUnsupportedCompileSdk=37`，否则构建被警告拦下。

## 2. 已移植内容

包名统一从 `com.tyranor.next` 改为 `com.winlator.torii`，`R` 指向 `com.winlator.R`。

| 范围 | 文件数 | 状态 |
|---|---|---|
| `theme/` | 12（含 `BookPaperStyle.kt`、`MiuixSettingsTheme.kt`） | ✅ 全部编译通过 |
| `ui/common/` | 99 | ✅ 全部编译通过 |
| `core/settings/` | 真实 `AppSettingsStore`（1305 行）+ `AppearanceStyle` + `OnboardingPreferences` 等 | ✅ |
| `core/privacy/`、`core/i18n/` | 5 | ✅ |
| `core/game/model/` | `ScanGame`、`GameFiltering`、`GameSortKeys`、`GameTitleTags` | ✅ |
| `core/auth/KeystoreFieldCipher.kt`、`core/engine/EngineType.kt` | 2 | ✅ |

资源侧同步搬了：67 个 drawable、11 个 anim、1 个 interpolator、`bg_milk_glass.webp`，
以及 **1892 条 Tyranor 字符串**（合并进 `values/strings.xml`，不覆盖 Torii 已有键）。

> `res/xml/file_paths.xml` 被 Tyranor 的同名文件覆盖过一次，已用 `git checkout` 还原——
> 那个文件承载 Torii 自己的 FileProvider 路径，不能丢。

## 3. 新写的游戏库页面

Tyranor 的 `GameScreen.kt`（3236 行）绑死了它自己的 Room 数据库与线上服务（Bangumi / VNDB /
存档同步 / 攻略 / 笔记），照搬等于把整个 `core` 拖进来。所以**视觉照抄、业务自己写**：

- `ui/ToriiLibraryScreen.kt` — Compose 页面，用移植过来的 `TyranorNextTheme` + `GlassBackground`
  （Tyranor 的粒子背景）+ `AppComponentShape` + `ShelfCardSurface` 等设计令牌。
- `ui/common/SettingsState.kt` — `StateFlow.collectSettingAsState()` 一并搬入。
- `ToriiHomeFragment` 只保留业务（导入 / 导出 / 启动 / 重命名 / 移除 / 选启动 exe），
  视图层换成 `ComposeView`，通过 `ToriiLibraryHost`（界面状态）+ `ToriiLibraryActions`（回调）通信。

真机验证（vivo V2338A，Android 16）：全新安装 → 授权 → rootfs 自动安装 → 导入 `tenmao` →
卡片显示 `tenmao / startup.exe` → 长按弹出「启动 / 启动文件 / 导出到… / 重命名 / 移出游戏库」。

## 4. 切掉的 Winlator UI

- **抽屉菜单整个禁用**：`navigationView.setVisibility(GONE)` + `drawerLayout.setDrawerLockMode(LOCK_MODE_LOCKED_CLOSED)`，
  左缘右划不再出「快捷键 / 容器管理 / 虚拟按键 / 附加内容 / 高级设置 / 关于说明」。
- **Toolbar 隐藏**：`ActionBar.hide()`，配合 `WindowCompat.setDecorFitsSystemWindows(false)` +
  透明状态栏 / 导航栏 + 深色图标，让粒子背景铺到屏幕边缘。
- `main_activity.xml` 的 `DrawerLayout` 改为 `fitsSystemWindows="false"`（抽屉自身仍保留 inset）。

## 5. 游戏页主视图：封面网格（当前使用）

**Tyranor 的游戏页有几种视图，默认是封面网格，不是书架。** 第一版接错了视图（接了 `GameShelf`），
实测「太像书架、没有游戏感」，已改为端口 `GameScreen.kt` 里的网格：

- `ui/game/GameGrid.kt`（新，约 380 行）：
  - `UniformGameGrid` / `UniformGameCard` — **当前使用**：3:4 封面卡片 + 封面下方单行标题，等高网格；
  - `GameGrid` / `GameCard` — 瀑布流版：卡片高度按 uri 稳定散列在 0.60–0.80，卡片内白色信息区；
  - `gameCardItemKey` / `gameCardEngineName` / `GameCoverPlaceholder` / `GameCoverEngineBadge` 一并照抄。
- 列数：`screenWidthDp` ≥900→5、≥720→4、≥540→3、否则 2。
- 复用已移植的动效：`listItemMotion(Reflow)` 位置回流动画、`staggeredEntrance(index)` 首屏依次淡入、
  `pressSquish` 按压回弹、`rememberCoverReveal` 封面淡入、`bounceOnChange` 标题轻弹。
- 长按走 `combinedClickable` → Torii 自己的五项菜单（启动 / 启动文件 / 导出 / 重命名 / 移出游戏库），
  已实测可用。

书架那套（`GameShelf` / `ShelfBook` / `ShelfCatalog` + 三个动效文件，约 2 万行）**仍然留在工程里且编译通过**，
只是不再作为默认视图 —— 后续想加「视图切换」时可以直接接回去。

## 6. 书架（保留但未启用）

`ShelfBook.kt`(4353) / `GameShelf.kt`(3538) / `ShelfCatalog.kt`(2646) / 三个动效文件(约 9400 行)
全部搬进 `ui/game/` 并**编译通过**，真机/模拟器上都渲染过 3D 书脊、台面倒影、信息卡、页码与底部定位旋钮。

为接通它们补的兼容层：

| 新增 | 说明 |
|---|---|
| `core/game/playtime/GamePlaytimeRepository.kt` | 用 SharedPreferences + StateFlow 实现 `observe` / `supports` / `record`，替代 Tyranor 的 Room 版 |
| `core/game/playtime/GamePlaytimeStats.kt` | 原样照抄 |
| `core/engine/runtime/RuntimeModuleBindings.kt` | `builtInSystemNnn(game) = game`（Torii 无第三方 APK 运行时） |
| `ui/game/GameActionModels.kt` | `GameActionKind` / `GameActionItem` / `GameActionsUi` / `GameDetailDestination`，照抄 |
| `ui/game/CoverSupport.kt` | `EngineType.coverColor()` 全表照抄 + `rememberCoverBitmap()` 改为读图标文件 + LRU |
| `ui/game/GameQuickActions.kt` | 控制器保留原形状，内部只实现重命名 / 移出库 |
| `ui/game/ShelfBookCompat.kt` | `ShelfBookReader` / `SystemNnnSheetRequest` / `ShelfScreenshotViewer` 空壳，`ToriiShelfAboutTab`（左页简介） |
| `ui/game/GameSheetCompat.kt` | `GameFilterActionIcon` / `gameSheetEntrance` / `isCoverKnown` |
| `ui/game/GameSheetHeader.kt` | 从 Tyranor 原样搬入（`ShelfStatsStrip` / `formatShelfDuration` 在这里） |
| `ui/ToriiScanGame.kt` | `ToriiGame.toScanGame()`：引擎固定 `EngineType.PC`，封面取图标文件，`openTime` 取最近启动时间 |

**改动过的 Tyranor 源码**（都是删，不是改语义）：

- `ShelfBook.kt`：删掉「关于 / 攻略 / 手记」三个分栏分支、书内二级详情跳转（存档管理 / 在线补丁 / 引擎设置）、
  `ShelfScreenshotViewer` 的 `leaf.leaving` 判定；左页改用 `ToriiShelfAboutTab`；
  `SINGLE_PAGE_TABS` 收成 `[Contents, Manage]`；去掉 `ui.patch` / `ui.save` / `ui.settings` 的 import。
- `GameShelf.kt`：删掉「创建桌面快捷方式」那一行（`GameShortcutActivity`）。
- 删除 `SharePreviewViewer.kt`（书笺分享图，依赖笔记模块）。

## 7. 模拟器验证（MuMu，x86_64 / Android 15）

容器启动在 x86_64 上跑不了（Wine 需要 arm64），所以模拟器只验证 UI。为了不依赖 SAF 选目录，
直接往容器里写了 4 个假条目（`.desktop` + `64x64/apps/<name>.png` 封面）：

- 网格版：4 张 3:4 封面卡片 + 标题，2 列，粒子背景正常；
- 长按卡片弹出五项菜单，遮罩与圆角正常；
- 书架版（切换前验证过）：3D 书脊、倒影、信息卡、页码、旋钮全部正常。

## 8. 已知未做

- 点卡片 = 直接启动游戏（产品要求「点了就能玩」），没有做 Tyranor 那种「点开详情抽屉」。
- 视图切换（网格 / 瀑布流 / 书架 / 藏书阁）还没做开关，目前固定用等高网格。
- 封面占位块写死 `Torii / 引擎名`；真实导入的游戏会读 `iconFile` 显示真封面。
- 书页里的「关于」页目前只列本地信息（标题 / 启动文件 / 游玩时长 / 引擎）。

## 6. 构建与验证命令

```powershell
cd "D:\Github Repositories\Torii"
.\build.ps1                                   # = :app:assembleDebug
.\build.ps1 :app:assembleRelease
```

**所有构建依赖都在项目内的 `.toolchain/`，不写 C 盘、不写别的盘**：

| 目录 | 内容 | 大小 |
|---|---|---|
| `.toolchain/sdk` | JDK 17 / platforms 36·37 / build-tools / NDK 24 / CMake | 3.1 GB |
| `.toolchain/gradle-home` | `GRADLE_USER_HOME`（依赖缓存、wrapper 分发） | 6.3 GB |
| `.toolchain/temp` | `TMP` / `TEMP` | 按需 |

`build.ps1` 设好 `JAVA_HOME` / `ANDROID_SDK_ROOT` / `GRADLE_USER_HOME` / `TMP` 再调 gradlew；
`gradle.properties` 里的 `org.gradle.java.home` 让别的入口（IDEA 等）也用项目自带 JDK。
`.toolchain/` 已在 `.gitignore` 里，不进版本库。

## 7. 验收标准（P6 结束时）

- Tyranor 风格的顶栏 + 搜索
- 卡片网格（封面、标题、启动 exe）
- 底部/侧边导航只剩：游戏库、设置
- 长按卡片出菜单：启动文件 / 导出 / 重命名 / 移除
- 任何 Winlator 的「容器」「box64」「wine prefix」字样都不再出现在主路径上

## 9. 2026-12-05：游戏页改成 Tyranor 真实实现（含底部操作抽屉）

之前游戏库页面的外壳（标题栏 / 导入按钮 / 网格）是我自己拼的，不是复刻。已改为直接跑 Tyranor 的页面本体：

- `ui/game/ToriiGameLibrary.kt`（674 行）：从 `GameScreen.kt` 里原样取出
  `GameLibraryContent` + `EmptyGameLibrary` + `AddGameStep` + `LibraryPane`，只删掉外层 `GameScreen()`
  与依赖在线服务的对话框（操作抽屉 / 快捷操作弹窗 / 封面搜索 / 游玩状态）。
  于是页面就是 Tyranor 的真页面：`AppTopBar("游戏")` + 可折叠搜索行（Miuix `SearchBar`）+
  右侧筛选 / 添加 / 刮削 / 扫描四个图标 + 加载/空库/无匹配/列表四态 `BlurCrossfade` +
  四种卡片布局（瀑布 / 网格 / 列表 / 书架）。
- 删除 `PcGameAddDialog.kt`、`AndroidGameAddDialog.kt`（依赖引擎扫描与已安装应用列表），
  顶栏「＋」改为直接走 Torii 的文件夹导入。
- **补了一个 `LocalNavigationEventDispatcherOwner`**：Miuix 的 `SearchBar` 内部挂
  `NavigationBackHandler`，要求组合树里有这个 owner；Tyranor 的宿主 Activity 自带，Torii 的老
  `AppCompatActivity` 没有。已在 `ToriiLibraryScreen.kt` 里提供最小实现，否则一进页面就崩。

真机/模拟器验证（MuMu）：默认瀑布流布局正常；筛选面板（引擎选项 / 排序 / 游玩状态 / 布局 / 每行列数 /
重置）正常；布局下拉四个选项齐全，切到「网格」立即生效；粒子背景与卡片动效都在。

### 距离 1:1 还差

| 缺 | 说明 |
|---|---|
| ~~`GameActionsSheet`~~ | ✅ 已接通：点卡片升起真实抽屉（档案卡 + 启动文件 + 导出 + 重命名 + 移出库 + 底部「启动游戏」）。做法是把 `GameActions` 换成接收外部传入的 `GameActionsUi`，抽屉布局原样保留。 |
| `GameQuickActionsDialog`（825 行） | 长按卡片的统一操作弹窗。现在用 Torii 自己的五项菜单代替。 |
| 封面刮削 / 游玩状态 | 依赖 VNDB / Bangumi / Hikarinagi 在线服务，未搬；顶栏的刮削图标目前是空动作。 |
| `ShelfOpenBook` 打开书本 | 书架布局里点书才触发，依赖前面那几项，未接。 |
## 10. 2026-12-05：底部导航 + 统计 / 设置两页

应用外壳换成三栏底部导航（Tyranor 有「游戏 / 引擎 / 工具 / 设置」四栏；Torii 只有 PC 引擎，
没有引擎与工具页，所以是三栏）：

| 栏 | 实现 |
|---|---|
| 游戏库 | 原有的 `GameLibraryContent`（Tyranor 真页面） |
| 统计 | 新写 `ui/stats/ToriiStatsScreen.kt` |
| 设置 | 新写 `ui/settings/ToriiSettingsScreen.kt` |

- `ui/main/ToriiMainScreen.kt`：外壳 + 底部悬浮圆角白条。底栏样式取自 Tyranor
  `MainScreen.kt` 的 `DefaultBottomNavigationBar`（`NavigationBar` + 透明选中底板 +
  `NavigationTabIcon` 染色动画），改成悬浮胶囊。
- 顶栏「＋」恢复 Tyranor 的 `AddGameDialog`，按需求**删掉了「添加安卓游戏」一支**，只留「添加电脑游戏」。
- 新增 `res/drawable/ic_torii_stats.xml`（三根柱子的统计图标）。

### 统计页

- 三个汇总卡：游戏数 / 总占用 / 总时长
- 各游戏明细：封面缩略图、标题、启动 exe、占用、时长
- 占用是把 `C:\Galgame\<name>` 整个目录遍历一遍算的（`ToriiLibrary.measure`），
  在 IO 线程算完再喂给界面，期间显示 `…`
- 时长来自 `GamePlaytimeRepository`（新增同步读 `totalMillis`）

### 设置页

- 外观：深浅色（浅色 / 深色 / 跟随系统）、外观风格（默认 / 复古玻璃 / 白雾玻璃）、
  主题色色板（6 色）、应用圆角滑杆（5–50dp）
- 游戏布局：瀑布 / 网格 / 列表 / 书架 + 每行卡片数滑杆
- 语言：简体中文 / 日本語 / English
- 关于：版本号

改完立即调 `AppThemeColors.refresh(context)`，整屏即时换装（截图里就是切到深色后的效果）。
## 11. 2026-12-05：封面获取全量移植

把 Tyranor `core/cover` 整个搬到 Torii（12 个文件）：

```
core/net/HttpJson.kt            HTTP/JSON 帮助层（限流、大小上限、错误码）
core/cover/CoverSupport.kt      CoverImageCache（4 并发 / 去重 / 20MB 上限 / Referer+Cookie）+ 目录与命名
core/cover/CoverScraperService.kt   三级兜底编排 + 候选搜索 + 绑定
core/cover/CoverScrapeTaskManager.kt 后台批量刮削（StateFlow）
core/cover/VndbCoverService.kt       VNDB kana API（POST /vn，searchrank）
core/cover/BangumiCoverService.kt    Bangumi
core/cover/NextMoeCoverService.kt    未钤 NextMoe（含下钻）
core/cover/Xs4IconCover.kt           从 .ico / .exe 抠图标（System4 兜底）
core/cover/{CoverErrors,CoverDownloadRetry,InFlightCoverDownloads,GuideImageCache}.kt
```

配套替身 / 实现：

| 文件 | 说明 |
|---|---|
| `core/auth/CoverAuthStubs.kt` | Hikarinagi / NextMoe 账号替身，恒未登录 → 这两个来源自动跳过 |
| `core/game/storage/GameLibraryFacade.kt` | Torii 文件系统版：`loadGames` 扫容器读 `.desktop`；`updateGameCoverMetadata` 把图解码→裁 3:4→512×683→PNG→写图标目录→改写 `Icon=`；绑定版本恒 0 |
| `core/game/scan/EngineScanner.kt` | 本地封面发现：游戏根直接子文件找 `cover.jpg/png/webp/jpeg/bmp`、`icon.png`（大小写不敏感，固定优先级） |

`app/build.gradle` 打开 `buildConfig true`（源码里 `CoverSupport` 引用 `BuildConfig.DEBUG` 做测试桩校验）。

### 接进界面

顶栏恢复三图标 `＋ / 云 / ↻`：云 = `CoverScrapeTaskManager.start(context, games)`，
运行时图标换成进度圈（模糊替换），完成后自动重载库刷新封面。

默认行为（`AppSettingsStore` 的默认值）：

- `cover_scraper_only_missing = true` —— 只补没封面的游戏，不动已有的
- 来源顺序 `vndb → nextmoe → hikarinagi → bangumi`，并且**先跑本地发现**再走在线

### 实测

MuMu 上新建 `C:\Galgame\demo5` 并塞入一张 `cover.png`，点云朵 →
卡片立刻出现该图，`.desktop` 的 `Icon=` 变成 `demo5_c1796452497`（时间戳命名，缓存自然失效）。
另外 5 个已有图标的游戏原样保留（`only_missing` 生效）。

### 没搬的部分

- **交互式「搜索封面」对话框**（Tyranor `CoverSearchDialog` 约 500 行）：逐个来源搜索候选、预览、点选绑定。
  核心 API（`searchCoverCandidates` / `bindCoverCandidate` / 候选的 JSON 编解码）都在，只差 UI。
- 设置页还没有「封面来源」分区（开关、顺序、只用大图、只补缺失）。
## 12. 2026-12-05：封面搜索对话框 + 封面来源设置

补齐上一节留下的两块。

### 封面搜索（`ui/game/CoverSearchUi.kt`，1058 行，从 Tyranor `GameScreen.kt` 抽出）

- `CoverSourcePickerDialog` —— 列出已启用的来源；Hikarinagi 未授权时置灰并提示「需要先在封面刮削设置中授权」
- `CoverSearchDialog` —— 关键词搜索（默认填游戏名）、候选网格、空结果/错误码态、「使用」按钮绑定
- `CoverCandidateCard` / `CoverCandidateOverlay` —— 候选缩略图与全屏预览
- 配套 `rememberCandidateCoverPreview`、`decodeCoverThumbnail`、`scaleCoverToAspect`、`CoverBitmapCache`（LRU 容量按堆 1/6，32MB~128MB）、`CoverDecodedKeys`
- 入口：长按弹窗「搜索封面」；绑定后落库并重载库

移植时踩的两个坑：

1. `CoverSourcePickerDialog` 原本 `val loadedAuth = authStatus ?: return` 等 IO 读完再绘制；
   Torii 没有账号体系，改成直接用默认「未登录」，否则首帧 return 会让弹窗永远不出现。
2. 抽段时把 `@Composable` 注解切掉/重复，导致「cannot be invoked from non-composable context」的连锁报错；
   按函数注解行对齐后解决。

### 封面来源设置（`ToriiSettingsScreen` 新增分区）

- 只补没封面的游戏（对应 `cover_scraper_only_missing`）
- VNDB 下载原图
- 来源顺序：VNDB / NextMoe / Hikarinagi / Bangumi / Steam，每行带 ↑ ↓ 调序与启用开关

### 顺带修的真 bug

`isCoverKnown()` 只判断 `File(uri).isFile`，0 字节的封面文件也算「已知」：
卡片既解不出位图、又因为「已知」不显示占位文字，最后是一块纯底色。
现在要求 `length() > 0`，并且在 `GameLibraryFacade.decodeSquareCover` 与
`ToriiLibrary.setCustomCover` 两处都拒绝空文件，避免再产出坏封面。

### 实测

MuMu：长按 demo1 → 搜索封面 → VNDB → 搜 `Summer Pockets` → 结果出现
「Summer Pockets REFLECTION BLUE」封面 → 点「使用」→ 卡片立刻换成该封面。
设置页滚到「封面来源」，五个来源的调序与开关均可用。
## 13. 2026-12-05：统计页排名化 + 排序切换

参照小黑盒「数据」页重做 `ui/stats/ToriiStatsScreen.kt`：

- 标题右侧分段控件 **时长 / 占用**，切换排序口径（`rememberSaveable`，切栏不丢）
- 每行：封面缩略图 56×74 → 标题 → 大号主指标 + 右侧灰色次要指标 → 4dp 进度条
- 进度条以「本列表最大值」为满格，色相按标题散列从 6 色调色板固定取一色
  （同一款游戏永远同色，不同游戏尽量分开，对应参考图里多彩条的效果）
- 次要指标随排序口径对调：按时长排时右边显示占用，按占用排时右边显示时长
- 时长格式：≥100h 取整（`125h`）、≥1h 一位小数（`29.4h`）、不足 1h 显示分钟（`45m`）

实测（MuMu，预置 5 条时长数据）：

- 时长排序：one-night-af-pc 125h → demo3 51.4h → demo1 29.4h → …
- 占用排序：one-night-af-pc 11.3 GB → demo5 35 KB → demo3 3 B → …
## 14. 2026-12-05：改名 Torii + 上 GitHub + CI

### 名字

**Torii**（鳥居）。日语「鸟居」是神社前那道门：跨过去就进入另一个地方。
对产品的比喻是「从 PC 跨到手机的那道门」，短、好念、好拼，logo 天然（红色鸟居），
也不像 Torii 那样直白得像在描述功能。

备选（都没选，但留给以后）：`Fabula`（拉丁语"故事"）、`Ludens`（拉丁语"游戏的人"）、`Vessel`（容器）。

### 改名范围

| 项 | 旧 | 新 |
|---|---|---|
| 应用名 `app_name`（含 `values-zh` / `-pt` / `-ru`） | Torii / Winlator CN | Torii |
| `applicationId` | `com.torii` | `io.github.anderwer.torii` |
| 封面占位文字（3 处 Kotlin + 1 处日志 tag） | "Torii" | "Torii" |
| 发布 APK 文件名 | `Torii-0.1.0-release.apk` | `Torii-0.1.0-release.apk` |

`namespace` 保持 `com.winlator` 不动 —— 它是 Winlator 上游代码的命名空间（`R` 类在 `com.winlator.R`），
改它要动几百个文件的 import，收益为零。`applicationId` 才是安装身份，改它就意味着旧安装的数据不再可见
（MuMu 上旧的 `com.torii` 已卸载重装验证）。

### 仓库

- 新增 `README.md`：定位、功能、构建步骤、实测结论、已知边界
- 新增 `.github/workflows/android.yml`：JDK 17 + Android SDK/NDK/CMake，`assembleDebug` + `assembleRelease`，
  产物上传 artifact
- 签名改成「有 `torii-release.jks` 就签，没有（CI）就回落 debug 签」，密钥库与口令都不进版本库
- `.gitignore` 补 `*.apk` / `*.aab` / `*.jks` / 日志
- 清掉仓库里的 `*.preMiuix` 备份文件

### CI 注意点

- `compileSdk 37` 的 SDK 包在不同渠道叫 `platforms;android-37` 或 `android-37.0`，workflow 里两种都试
- runner 只有 16GB 内存，`gradle.properties` 里的 `-Xmx8g` 刚好够打包 89MB 的 `rootfs.tzst`
- 仓库带约 420MB 资源（rootfs / wincomponents / dxwrapper 等 tzst），clone 与上传都慢，属预期

## 15. 2026-12-05：跑久了整块卡死 —— 把「停住之后拉不回来」这条路从代码里删掉

现象：连续玩约 3 小时，容器整块卡死，点哪儿都没反应；GalGame 进度只在内存里、没有自动存档，全丢。

排查结论：

1. **「切到后台暂停容器」默认是开的**（`pause_on_background` 默认 `true`）。任何一次 `onPause`
   —— 锁屏、来电、通知全屏、分屏、切应用 —— 都会给所有 wine 进程发 `SIGSTOP`。
2. **恢复逻辑有两处会永久失效**：
   - `ProcessHelper.getChildProcesses()` 的 `catch` 写在整个 `for` 循环外面，**任意一条 /proc 读失败
     就 `return Collections.emptyList()`**。wine 里进程每秒都在生灭，这个概率不低；一旦命中，
     `onResume` 拿到的就是空列表，一个进程都没恢复。
   - 恢复只发「状态被识别成 STOPPED」的进程，状态映射只认大写 `T`；`t`、正在 `D` 态切换的进程全部漏掉。
   - `pstat.name` 对 comm 做了 `substring(2)`，名字本身错位，guest 判定不可靠。
3. 结果是：整个容器停在 `SIGSTOP` 上，画面定格在最后一帧，输入全部无效；进程和进度都还在内存里，
   却永远醒不过来 —— 这就是「卡死、什么都操作不了」。

处理（一律不重启容器，重启等于丢进度）：

- **默认不再暂停**：`pause_on_background` 默认值改为 `false`。进度只在内存里，任何「停住」都是风险。
- **恢复不看状态**：新增 `core/GuestProcessControl`。扫描逐条容错（单条失败只丢这一条），恢复时对所有
  guest 进程一律 `SIGCONT`（对运行中的进程是空操作），并把「父进程是 guest」的子进程一并纳入；
  `onResume` 连发三轮（0 / 800ms / 2500ms）。
- **前台不允许存在 STOPPED 进程**：新增 `core/ContainerWatchdog`，每秒调和一次 —— 只要界面可见且有
  guest 进程停着，立刻补 `SIGCONT`。与暂停开关无关，即使暂停被打开，也不可能再停住超过 1 秒。
- **回到前台立刻要一帧**：`RENDERMODE_WHEN_DIRTY` 下没有 damage 不会重绘，旧的定格帧会让人误判还卡着。

## 16. 2026-12-05：DXVK 版本对齐 —— 闪屏的根因是「显示的版本」和「实际加载的版本」不是同一个

现象：DXVK 配置里选的是 `1.10.3`，游戏跑起来却闪屏。用户的原话：这个选择要和 Winlator 一样、
版本一样，不然会闪屏。

排查：

1. 上游 11.2.04 的内置 DXVK 只有三版：`1.12.0-sarek` / `2.4.1` / `2.7.1-binsem-gpl`，
   **没有 1.10.3**。老的 Winlator（v10 基线）默认就是 1.10.3。
2. `GeneralComponents.extractFile()` 的兜底是静默的：请求的版本既不在内置列表、也没装过时，
   它直接换成 `defaultVersion`（Turnip 下是 **2.4.1**）解压，界面上却还显示着 `1.10.3`。
   → 用户以为在跑 1.10.3，实际跑的是 2.4.1；D3D9 的 GalGame 在 Turnip/Adreno 上就是这样闪的。
3. 顺带发现 `extractFile` 对空版本号的处理是拼成 `dxvk-null.tzst`，同样静默落空。

处理：

- **把 1.10.3 变成内置版本**：从 DXVK 官方 v1.10.3 发行包重新打包 `dxvk-1.10.3.tzst`
  （`system32/`=x64、`syswow64/`=x32，与上游 2.4.1 包同构），加进 `assets/dxwrapper/`，
  并写进 `getBuiltinComponentNames(DXVK)`。现在是 `1.10.3 / 1.12.0-sarek / 2.4.1 / 2.7.1-binsem-gpl`。
- **回退不再静默**：`extractFile` 里请求版本不可用时会 `Log.w` 打出「请求版本 → 实际版本」，
  logcat 与 `Torii-health.log` 能直接对上。
- **空版本号直接按默认版本处理**，不再拼出 `dxvk-null.tzst`。
- **默认容器档案改用 1.10.3**：`ToriiContainerProfile` 的 `PROFILE_VERSION` 从 `1` 升到 `2`，
  新建容器写 `dxwrapperConfig=version=1.10.3`；`ensure()` 只在容器的 `dxwrapperConfig` 为空时补，
  用户显式选过版本的不动。

验证：`assembleRelease` 通过，APK 里 `assets/dxwrapper/dxvk-1.10.3.tzst`（7.5MB）在内，
四个 DXVK 版本都能在下拉框里选到。

## 17. 2026-12-05：GitHub Release + 应用内覆盖更新 + 密钥口令轮换

### 为什么此前「GitHub 上没有 Release」

两个原因叠在一起：仓库一直是 **Private**（私有仓库的 Release 也不能匿名下载，页面上也不显示），
而且 CI 只跑了 `assembleDebug` / `assembleRelease` 传 artifact，**从来没有建过 Release 对象**。
所以 Releases 栏一直写着 "No releases published"。

### 现在

- 仓库转 **public**（`PATCH /repos/{owner}/{repo}` 的 `private=false`），About / Topics / Release 都对匿名可见。
- 打了 tag `v0.2.0`，Release 里挂了 `Torii-0.2.0-release.apk`（230MB，release 签名）。
- **APK 必须用同一把密钥签名**：CI 构建没有 keystore，会用 debug 签名，那种包不能覆盖本机这个版本
  （签名不同 → 系统要求先卸载 → 数据全没）。所以 Release 资产只放本地签名的包。

### 应用内更新

`torii/update/ToriiUpdater.kt` + 设置页「关于 → 应用更新」：

1. `GET /repos/Anderwer/Torii/releases/latest` → 取 `tag_name` 与第一个 `*.apk` 资产；
2. 版本号按点分段比较，比当前 `versionName` 大才提示「发现新版本 vX（大小）」；
3. 下载到 `filesDir/update/torii-<ver>.apk`（带百分比）；
4. `ACTION_VIEW` + `FileProvider` + `application/vnd.android.package-archive` 交给系统安装器。
   同一把签名 → 系统按「升级」处理，**容器和游戏数据全部保留**。
5. `targetSdk 28` 下需要 `REQUEST_INSTALL_PACKAGES`；没授权时直接跳
   `ACTION_MANAGE_UNKNOWN_APP_SOURCES`。

国内网络：`api.github.com` 直连经常不通，所以按「直连 → `gh-proxy.com`」两条路试，
哪个查通就把同一个前缀复用到 APK 下载上。实测 `ghfast.top`、`ghproxy.net` 对 `api.github.com`
一律返回 403（它们只代理 github.com / raw），已经从候选里删掉。

首次点「立即更新」时系统还没允许「安装未知应用」：会跳授权页，回来后按钮仍是**「立即更新」**
（状态是 `NeedPermission`，不会退化成「重新检查」）。

模拟器（MuMu，全局代理指向宿主 10808）实测：`检查更新` → 「发现新版本 0.2.0（220.0 MB）」→
`立即更新` → 「下载中 1% → 11%」→ 授权页 → 回到「立即更新」。下载与安装 URI 的代码路径一次跑通。

### 顺手删掉「语言」开关

设置页原本有 简体中文 / 日本語 / English 三段 chip，`AppSettingsStore.setLanguage()` 也真的写进了
SharedPreferences，但 **没有任何一套 `values-ja` / `values-en` 资源**，`values/strings.xml` 本身就是中文，
所以拨过去界面一个字都不会变 —— 死开关。整个 Section 删掉（以及它关联的 `language` state）。
`AppSettingsStore` 的语言 API 留着（`AppLocaleController` 还在用，默认就是 zh）。

### 密钥口令轮换（GitGuardian 告警）

`app/build.gradle` 里曾把口令作为默认值写着（`?: "torii2026"`），仓库转 public 当天被 GitGuardian
扫到并邮件告警「Keystore Password exposed」。处理：

- `keytool -storepasswd` 轮换密钥库口令（**只换口令，密钥和证书不变**，证书 SHA-256 仍是
  `db9d5466…`，历史 APK 的签名连续性不受影响）；
- 口令从 `build.gradle` 里彻底删掉，改读根目录 `keystore.properties`（`.gitignore` 已覆盖）
  或 `-PTORII_STORE_PASSWORD`；
- 旧口令只存在于历史提交里，轮换后已不可用于任何操作。

## 18. 2026-12-05：直接触控 —— 点哪就是哪

原来的触摸是「触控板」语义：手指只负责相对位移，指针靠灵敏度 + 加速挪过去。用户要的是
UU远程那种平板触控 —— **手指落在哪，Windows 指针就在哪**。

做法：新增第 4 种实现 `TouchpadViewV4`（绝对坐标），`TOUCHPAD_MODE_V4 = 3`，
默认启用（`absolute_touch=true`），设置 → 操作 → 触控方式可以切回触控板。

| 操作 | 行为 |
|---|---|
| 按下 | 指针立刻跳到触点（先 `injectPointerMove` 再判定，不会点错位置） |
| 轻点 | 原地补一次左键按下/抬起 |
| 拖动 | 位移 > 10px 就按住左键跟手移动，松手抬起（滑块、拖拽都成立） |
| 按住 500ms 不动 | 右键 |
| 双指上下滑 | 滚轮（每 40px 一格） |
| 双指轻点 | 右键 |
| 四指轻点 | 打开侧边抽屉 |

坐标换算走和渲染同一套 `ViewTransformation`：有黑边（非全屏）时先减 `viewOffset` 再按
`1/aspect` 缩放；全屏时按 `inner/outer` 缩放。换算完再 clamp 到 `screenInfo` 内，
所以不会出现「点上面、下面亮」。

`TouchpadView` 这个门面同步加了 V4 分支（`createImpl` / `applySettings` / `onExternalMouseEvent` /
`onCapturedPointer` / `computeDeltaPoint` / `mouseMove` / `swapMouseButtons`），V1–V3 一行没动。

`XServerDisplayActivity.applyTouchMode()` 在两处调用：`setupUI` 创建 touchpad 时、以及 `onResume`。
打开 `absolute_touch` 时它会覆盖输入配置档里的触控板模式；关掉则完全回到配置档的行为。

## 19. 2026-12-05：启动卡在「正在启动容器」——无声死亡 + 每次升级重解压补丁

现象：真机上点开游戏，遮罩一直停在「正在启动容器」，不报错也不进桌面。

两个独立成因，都在启动路径上：

1. **后台线程无声死亡**。`onCreate` 里 `Executors.newSingleThreadExecutor().execute(...)` 跑
   `setupWineSystemFiles / extractGraphicsDriverFiles / changeWineAudioDriver / setupXEnvironment`，
   里面任何异常都只会让那条线程死掉 —— 遮罩的关闭写在 `onMapWindow`（等 guest 窗口出现），
   于是界面永远停着，logcat 里也看不到东西。
2. **版本号一变就重解压补丁**。`setupWineSystemFiles` 原来的条件是
   `!container.getExtra("appVersion").equals(appVersion)` → `applyGeneralPatches()` →
   删 `/opt/apps`、解 `rootfs_patches.tzst`（几百 MB 小文件）、解 `pulseaudio.tzst`、
   `WineUtils.applySystemTweaks`。手机上这一步就是几分钟黑屏，看着和卡死没区别。
   0.3.0 把 versionCode 从 34 推到 35，正好踩中。

处理：

- 启动流程整段 try/catch，异常时关掉遮罩并弹「容器启动失败」，不再无声卡住。
- 补丁应用改由独立的 `PATCH_VERSION` 常量控制，与 APK 版本解耦；老容器只要 `appVersion` 有值
  （说明补丁至少跑过一次）就直接记 `patchesVersion`，不再为了版本号变化重来一遍。
- 加载遮罩的文字跟着阶段走（正在准备 Wine 系统文件 / 正在解压图形驱动 / 正在配置音频驱动 /
  正在启动容器），卡住时一眼看出停在哪一步。

## 20. 2026-12-06：跑久了「鼠标点不动、键盘还能推进剧情」，最后整块卡死

现象（真机复现）：

1. 玩一段时间后，点屏幕没有任何反应 —— 但画面还在动，剧情还在跑；
2. 换成框架自带的键盘按键，剧情还能推进；
3. 再过一会儿键盘也不管用了；
4. 最后画面定在最后一帧，整块卡死。

用户问是不是内存 / 显存不足。**不是**，理由很直接：如果是 OOM，进程会被系统杀掉、画面直接黑掉或
退出；如果是显存（Adreno 是共享内存，且 `maxDeviceMemory=0` 不设上限），症状是花屏、黑屏、
驱动报错。这里两者都不成立 —— **画面和音频一直正常，坏掉的只有输入**。

### 真正的成因：guest 以为「左键一直按着」

X11 里一次点击 = `ButtonPress` + `ButtonRelease` 一对。`InputDeviceManager` 在按下时会给窗口
装一个**隐式抓取**，只有「所有按键都松开」时才解除。所以只要漏掉一次 `ButtonRelease`：

- 游戏收到的每一次点击都变成「按下但不松手」，Win32 侧看起来就是按键一直被按住 →
  `WM_LBUTTONDOWN` 不再产生 → **点哪都没反应**；
- 键盘走的是另一条路径（`focusedWindow` + `KeyPress`），不受影响 → **键盘还能推进剧情**；
- 游戏一旦进入「等鼠标松开」的状态，就不再抽取 X 事件，键盘事件也堆在外面没人处理 →
  **键盘也不行**；消息循环停住，画面不再重绘 → **卡死**。

问题在于「漏掉一次 release」这件事，代码里有三条路都能走到：

| # | 位置 | 机制 |
|---|---|---|
| 1 | `TouchpadViewV4.onTouchEvent` | 单指按住拖动（左键已按下）→ 第二根手指落下（`ACTION_POINTER_DOWN`）→ 抬手时 `ACTION_UP` 走双指分支，而双指分支只把 `dragging` 置 false，**从头到尾没有释放左键** |
| 2 | `XServer.injectPointerButtonRelease` | 左/右键用引用计数，`lbtn == 0` 时直接 `return`。上面漏一次，计数就永远停在 1；之后每次「点一下」都是 +1 再 -1 回到 1，**每一次 release 都被这行丢掉**，状态永久卡死 |
| 3 | 系统吞掉 `ACTION_UP` | 来电、下拉通知、手势导航抢触摸、切后台，`ACTION_UP` 可能根本不来 |

第 2 条是把「一次意外」放大成「永久故障」的关键：它让自愈变得不可能。

### 顺带查出的第二个坑：X11 流会被写坏

`xoutput_stream.c` 的 `XOutputStream_send()` 只调用一次 `write()` 就把缓冲区 `position` 归零。
socket 发送缓冲区将满时 `write()` 会**少写一段**，剩下的字节被静默丢掉 —— guest 的 X11 字节流
从此错位，之后每个事件都被解析成垃圾。这类故障的典型表现同样是「输入逐渐失效」，而且不可恢复。
另外 `write()` 在阻塞 socket 上可以永久阻塞：输入事件是 UI 线程写出去的，guest 一旦不读，
**UI 线程就挂在 JNI 里**，整个界面冻结在最后一帧。

### 处理

1. **`TouchpadViewV4` 重写手势收尾**：新增 `leftHeld` / `rightHeld` 作为「本视图按住了什么」的
   唯一权威；`ACTION_POINTER_DOWN`、`ACTION_POINTER_UP`、`ACTION_UP`、`ACTION_CANCEL`、
   `setEnabled(false)` 五条路径都无条件 `releaseHeldButtons()`。
   `ACTION_DOWN` 发现上一轮有残留就直接 `forceReleasePointerButtons()` —— 最多丢一次点击，不会永久卡。
2. **`XServer.injectPointerButtonRelease` 不再丢弃 release**：计数只用来「延迟」松开，不再用来
   「拒绝」松开。`pointer.setButton(false)` 本身幂等，多松一次什么都不会发生。
3. **`XServer.forceReleasePointerButtons()`**：清空所有按下的键、补发 XI2 raw 按键抬起、
   解除按下时产生的隐式抓取。三处调用：新手势开始、`onPause`、输入状态自愈。
4. **输入状态自愈**（`ContainerWatchdog` 每秒 tick 顺带跑）：手指不在屏上、没有任何输入超过 15 秒，
   却还挂着按下的键 → 强制松开。只有「漏了 release」才可能命中，正常长按有手指在屏上，不会误伤。
5. **`XOutputStream_send` 改成整块写完**：`EINTR` / 短写循环；`SO_SNDTIMEO` 设 10 秒，
   真写不动就 `shutdown()` 关连接（宁可断线，也不要留下半条事件把流写坏）。
   顺带修掉 `XOutputStream.write(byte[], offset, length)` 与 `write(ByteBuffer)` 的上界错误
   （`i < length` 应为 `i < offset + length`）。
6. **不再把「被 ptrace 跟踪」当成卡死**：`GuestProcessControl.isStopped()` 只认大写 `T`，
   并记录「自己发过 SIGSTOP 的 pid」，恢复只针对这批 + 当前 `T` 态的进程。
   原来对所有 guest 无条件灌 `SIGCONT`，跑久了会一直和 wine 的异常处理抢进程状态。
7. **`TouchpadView.toggleFullscreen()` 补上 V4 分支**（原来漏了，切换全屏后触点换算不更新）。

### 验证

`assembleRelease` 通过，`versionCode 50` / `0.4.5`，签名证书仍是 `db9d5466…`。
`libwinlator.so` 与 `classes.dex` 都是本次重新编译的产物。

## 21. 2026-12-06：去掉「正在启动容器」的加载遮罩

启动游戏时那张全屏遮罩（`PreloaderDialog` + `starting_up`）取消，进游戏直接是黑场 → 容器桌面/游戏画面。
第 19 节里「遮罩文字跟着阶段走」那套 `startupStage()` 随之删掉，`starting_up` 字符串在四个语言里一并删。

保留的两处：

- **`updating_system_files`**：只在补丁版本（`PATCH_VERSION`）变化、需要真的重解压几百 MB 时出现。
  那种场景要几分钟，没有遮罩和卡死没区别。
- **启动失败弹窗**：后台线程抛异常时仍然弹「容器启动失败 + 原因 + 退出」，不会静默黑屏。

`PreloaderDialog.setText()` 也删了（只服务于阶段文字）。容器创建、安装组件等流程照旧用自己的
`PreloaderDialog.show(...)`。

## 22. 2026-12-06：小更新 —— 把两千多 MB 的运行环境搬出安装包

现象：每次更新都要重下 230MB，而真正改动的只有十几 MB 代码。

### 为什么「差分补丁」这条路不存在

APK 的 v2/v3 签名是对**整个文件**算摘要再签名的，改任何一个字节签名立刻失效；重签需要私钥，
私钥不能进手机。所以 Android 上不存在「下载补丁再合并成 APK」的做法，只能整包替换。
（v1-only 签名 + 按条目替换理论可行，但需要 `targetSdk < 30` 且各家 ROM 行为不一，装不上的风险
远大于省下的流量。）

### 真正的原因：资源住在安装包里

`Torii-0.4.5-release.apk` 的实际构成（压缩后）：

| 内容 | 大小 | 版本之间会变吗 |
|---|---|---|
| `assets/rootfs.tzst` | 88.9 MB | 基本不变 |
| `assets/wincomponents/*` | 39.3 MB | 不变 |
| `assets/dxwrapper/*` | 27.5 MB | 不变 |
| `assets/rootfs_patches.tzst` | 15.9 MB | 偶尔 |
| `assets/box64/*` | 15.4 MB | 不变 |
| `assets/graphics_driver/*` | 12.8 MB | 不变 |
| `assets/container_pattern.tzst` | 7.0 MB | 不变 |
| 代码 + 原生库 + 资源 | 约 13 MB | **每次都在变** |

### 做法：`RuntimePack`

1. 完整版安装包首次启动时，`MainApplication.onCreate` 起一条后台线程，把 `assets` 里所有
   `.tzst` / `.sf2` 复制到 `Android/data/<包名>/files/runtime/`（外部私有目录，API 26+ 免权限）。
   逐个 `.part` 写完再 rename，所以外面永远看不到半个文件；没复制完不写 `.ready` 标记，
   进程被杀下次启动继续补。
2. `TarCompressorUtils.extract(context, assetFile, ...)` 与 `FileUtils.read/copy` 改成
   「先看运行环境包，取不到再回落 assets」。回落是关键：包残缺、目录被清空、导出失败，
   行为都和以前完全一样，不会有第二种失败模式。
3. `app/build.gradle` 增加 `-PtoriiCodeOnly`：`androidResources.ignoreAssetsPattern '!*.tzst:!*.sf2'`，
   把运行环境从安装包里剔掉。实测 `assembleRelease -PtoriiCodeOnly` 产物 **13,113,873 B（12.5MB）**，
   APK 里 `.tzst`/`.sf2` 条目数为 0。

### 顺序

- **0.4.7（本版）仍然是完整包**（230MB）：它的唯一额外任务是把运行环境导出到私有目录。
  这一版本来也是一次全量下载，所以没有多花流量。
- **0.4.8 起只发代码包（12.5MB）**：资源从私有目录读，安装包不再背那 200MB。
- 万一运行环境缺失（清过数据、直接从代码包全新安装），解压会失败 —— 那时装回同版本的完整包
  （Release 里一并留着）即可，不需要卸载。

### 顺带

导出走的是 `getAssets().list("")` 逐层枚举 + 扩展名过滤，不是硬编码文件名：以后往 `assets`
里加资源忘了登记也不会漏。

## 23. 2026-12-06：发布说明全是 `????` —— `Invoke-RestMethod` 用字符串当 body 会按 ASCII 编码

现象：GitHub 上 0.4.5 / 0.4.6 / 0.4.7 三个 Release 的说明整段变成
`**??????? 230MB??????? 12.5MB?**`，四条提交信息（`feat: ??????????`）同样被打烂。

成因：`Invoke-RestMethod -Body $jsonString` 在没有 `ContentType` 字符集时按 **ASCII** 编码发送，
所有非 ASCII 字符（中文、全角标点、`—`）统统变成 `?`。本地看 JSON 是好的，只有对端拿到的是坏的。

处理：

- 三个 Release 的说明用 `PATCH /releases/{id}` 重发，body 走
  `[Text.Encoding]::UTF8.GetBytes($json)` + `ContentType: application/json; charset=utf-8`；
  回读确认 0 行含 `????`。
- 四条提交信息重写（`tree` 完全不变，只换 message 和 parent，然后 force 更新 `main` 与
  `v0.4.5` / `v0.4.6` / `v0.4.7` 三个 tag 指向新对象）：
  `2e6c73f → 929bfd0`、`e68b892 → 7c920fa`、`f39d63b → 5b730fa`、`f6e316c → abec56e`。
  每个新提交都校验了 `tree.sha` 与旧提交一致，校验不过就中止、不动任何 ref。
- 新增 `tools/release.ps1`：以后发版只走这个脚本，它强制 UTF-8 字节 + charset，并且发完
  GET 回来检查说明里有没有 `????`，有就直接抛错。
  （脚本本身要存成 **UTF-8 with BOM**：这台机器的 PowerShell 是 5.1，读无 BOM 的 .ps1 会按
  系统 ANSI（936）解码，中文直接变成乱码并抛出「字符串缺少终止符」。）

## 24. 2026-12-06：游玩时长永远是 0 + 首页不能写中文名

### 时长

`GamePlaytimeRepository.record()` 写好了却**从来没有调用点** —— 仓库、统计页、`observe` 都在，
就是没人往里写，所以统计页永远显示 `0h`，每款游戏都是 `—`。

处理：由容器会话自己记账（`XServerDisplayActivity`）：

- `onResume` 起 60 秒 tick，每次 tick 把已玩时间写进 prefs：进程被杀 / 系统清理 / 断电最多丢 1 分钟；
- `onPause`（切后台）、`onDestroy`、退出时结算最后一段；
- key 用 `shortcut_path`，与统计页读的 key 完全一致，不需要重新导入；
- 用 `SystemClock.elapsedRealtime()` 而非墙上时钟，改系统时间不影响。

之前那一晚没有被记录过，补不回来。

### 中文名

`ToriiLibrary.rename()` 是把 `C:\Galgame\<目录名>` 和 `.desktop` 一起改名 —— 等于搬运容器里的
真实路径，慢、有风险，中文目录名还可能让游戏打不开。现在「重命名」只改**显示名**：

- 新增 `torii/core/game/GameDisplayNameStore`（SharedPreferences，key 为快捷方式路径）；
- `ToriiGame.toScanGame(context)` 用覆盖名替换 `title`，书架 / 详情抽屉 / 统计页三处一起生效；
- 输入框清空 = 恢复原名，磁盘上零改动。

### 发布

`0.4.8` 是**第一个代码包**：`13,116,581 B`（12.5MB），APK 内 `.tzst`/`.sf2` 条目数为 0。
运行环境从 `Android/data/<包名>/files/runtime/` 读（由 0.4.7 完整版导出）。
副本缺失时 `MainActivity` 会弹一次明确提示（不阻断：已有游戏照常启动）。

## 25. 2026-12-06：重命名弹两个框 —— 输入框里的名字被丢掉了

现象：长按卡片 → 重命名 → 在应用自己的输入框（圆角、带图标）里打名字 → 点确定 →
**又弹出一个系统样式的白底输入框**，同一个名字还得再确认一次；第一个框等于白输。

成因：`GameQuickActionsDialog` 里的 `RenameGameDialog` 已经收集了用户输入，但它的外层回调
签名是 `onRename: () -> Unit` —— 名字被丢掉，回调只是去调 Java 侧的 `renameGame(game)`，
而那个方法自己 `new AlertDialog` + `EditText`，于是第二次输入。

处理：

- `onRename` 改成 `onRename: (String) -> Unit`，名字一路交到调用方；
- `RenameGameDialog` 从 `private` 升成 `internal`，操作抽屉里那一行的「重命名」也复用同一个输入框
  （新增 `renamePath` 状态），不再有两条不同的入口；
- 删掉 Java 侧 `ToriiHomeFragment.renameGame()` 那个系统样式对话框，以及
  `ToriiLibraryActions.renameGame` 接口方法 —— 现在「输入 → 确定 → 落库」只有一条路；
- 落库仍走 `GameDisplayNameStore`（只改显示名，不动磁盘目录）。

## 26. 2026-12-06：全新用户的一键首次配置（运行环境包在线安装）

现象：`0.4.8` 起改成精简包（12.5MB），老用户的运行环境副本是 `0.4.7` 完整版导出的；
**全新用户直接装精简包**时那份副本不存在 —— 建容器、解压驱动全部落空，等于装了个摆设。

处理：

1. **把运行环境打成可下载的包**：从 `0.4.7` 完整包解出 32 个 `.tzst` / `.sf2`，按 assets 内
   相对路径压成 `torii-runtime-v1.zip`（219,040,574 B，208.9MB，`CompressionLevel.NoCompression`
   —— 里面本来就是 zstd，二次压缩纯浪费时间）。
2. **挂在单独的预发布 Release `runtime-v1`**（`prerelease: true`）：`/releases/latest` 仍然指向
   APK 版本，包不会被后来的版本号挤掉，也不用每次发版重传。
3. **`ToriiUpdater` 增加运行环境通道**：`checkRuntimePack` 查 `/releases?per_page=10` 里第一个
   带 `torii-runtime*.zip` 的 Release（不查 latest，否则预发布会被漏掉）；`downloadRuntimePack`
   复用 APK 更新那套「直连 → `gh-proxy.com` 反代」逻辑，命中哪个前缀就用哪个下。
   对外用 `fun interface`（`RuntimePackResult` / `PercentSink` / `FileSink` / `ErrorSink`），
   Java 侧可以直接写 lambda。
4. **`RuntimePack.installFromZip`**：逐条目 `.part` + rename 落盘，进度按已写字节算，
   全部就绪且 `rootfs.tzst` 在才写标记文件。
5. **UI 只有一个按钮**：`MainActivity` 启动 1.2 秒后检查，缺运行环境且安装包里也没有资源时弹
   「首次配置」（一键配置 / 稍后）。点下去依次是「检查 → 下载（百分比）→ 安装（百分比）」，
   全程用一个 `PreloaderDialog` 显示进度；失败写清原因并可重试。
   `PreloaderDialog.setText` 为此重新加回（上次删是因为阶段文字不需要了）。
6. 不阻断：已经有游戏的用户点「稍后」照常能玩，只有新建容器 / 切驱动才需要这份资源。

首次配置的判定顺序：`RuntimePack.isReady()` → 有就什么都不做；再看安装包里有没有
`rootfs.tzst`（完整版）→ 有就交给 `MainApplication` 的后台导出，不打扰用户；两者都没有才提示。

## 27. 2026-12-06：首次配置报错弹出一整段 JSON

现象：点「一键配置」后弹「配置失败」，内容不是原因，而是一坨 GitHub 的 release JSON。

成因：运行环境包挂在预发布 Release，要查 `/releases`（返回**数组**），但那段代码复用了
`fetchJson` —— 它内部 `JSONObject(body)`，遇到数组直接抛
`JSONException: Value [{"url":...}] at 0 ... cannot be converted to JSONObject`，
而 `org.json` 的异常信息会把整段响应带出来，于是原样显示在对话框里。

处理：

- 新增 `fetchText()`（返回原始响应文本），列表接口改 `JSONArray(fetchText(url))`；
  APK 更新那条路仍然 `/releases/latest` + `JSONObject`，不受影响。
- 所有异常文本过 `shortMessage()`：`\s+` 压成空格、超过 160 字符截断加省略号。
  任何解析异常都不会再把原始报文甩到界面上（这条对以后所有网络报错都生效）。













## 28. 2026-12-06：首次配置的进度界面换成 Compose 弹窗；下载改多镜像 + 断点续传

### 界面

`PreloaderDialog` 是系统主题（大白底 + 粗圆环），长文字还会被截成「…」。改为
`torii/setup/RuntimeSetupOverlay.kt`：在 `MainActivity` 内容根上挂一个 `ComposeView`，
用项目自己的 `AppAlertDialog` + `MotionLinearProgressIndicator`，标题居中、细进度条、
百分比单独一行，阶段文字可换行。状态走 `MutableStateFlow`，Java 侧只调
`show / stage / percent / fail / close`（`percent` 加了 `@JvmOverloads`，否则 Java 只能看见两参版本）。

### 下载

失败日志是 `failed to connect to github.com/20.205.243.166 (port 443) ... 15000ms`
—— 查版本走 `api.github.com`（能通），下载地址却在 `github.com`（被墙），而且旧实现把
「镜像前缀」和「哪家 API 通」绑在一起：直连 API 通了，下载就永远走直连，必然超时。

现在 `downloadRuntimePack` 的候选固定为 `gh-proxy.com` → `ghfast.top` → 直连，与 API 无关；
每个候选都走 `downloadResumable`：已下部分保留，`Range: bytes=<n>-` 从断点续，服务端回 200
才从头下；`416` 视为区间失效并重置；结束时校验字节数与 `asset.sizeBytes` 一致。
全部候选失败重试 3 轮（间隔 2 秒）。从本机实测两个反代都支持 Range：

```
gh-proxy.com   206 bytes=1024
ghfast.top     206 bytes=1024
ghproxy.net    超时（已弃用）
hub.gitmirror  域名已失效（已弃用）
```
## 29. 2026-12-06：不开梯子下载不了 —— 换成 GitHub 资源接口，绕开 github.com

现象（用户真机）：不挂代理时**连应用更新都下不动**；`api.github.com` 能通，`github.com` 不通。
而 Release 里的 `browser_download_url` 全在 `github.com` 上 —— 两条下载（APK 更新、运行环境包）
都是同一个死法。之前给运行环境加的反代也没救，因为反代本身在国内时活时死（`gh-proxy.com` 这轮
就超时了，`ghfast.top` / `ghproxy.net` 是 206）。

正解是 GitHub 的**资源接口**：

```
GET https://api.github.com/repos/<repo>/releases/assets/<id>
Accept: application/octet-stream
→ 302  release-assets.githubusercontent.com/<签名地址>（Azure blob）
```

整条链只经过 `api.github.com` + 一个 CDN 域名，**完全不碰 `github.com`**。实测两个资产都支持
Range（`206 bytes=1024`）。需要 `assets[].id`，所以 `Release` / `RuntimePackAsset` 都多带一个
`assetId`（`pickApk` / `pickRuntimePack` 从 JSON 里取 `id`）。

实现上把两条下载合一：

- `sourcesFor(assetUrl, assetId)` → 候选列表：API 资源端点 → `ghfast.top` → `ghproxy.net` →
  `gh-proxy.com` → 直连；`Source` 带 `accept`，只有 API 那条需要 `application/octet-stream`
  （否则拿到的是 JSON 元数据）。
- `downloadWithFallback()`：每个候选都走 `downloadResumable()`（保留已下部分、`Range` 断点续、
  416 重置、200 从头、结束校验字节数与 `size` 一致），3 轮全败才报错。
- `download()`（APK）和 `downloadRuntimePack()` 都改成调它；老的 `downloadOne()` 删掉。
- 注意 `downloadRuntimePack` 的 `prefix` 参数已不再使用（留签名给 Java 侧）。

踩坑记录：删 `downloadOne` 时按「到 `fetchJson` 为止」切片，把夹在中间的 `fetchText` /
`shortMessage` 一起删了，编译报一串 Unresolved reference；补回即可。
## 30. 2026-12-06：换应用图标（粉发猫耳 + 深梅子底色）

素材是用户给的一张 1254×1254 平涂画。做法（`Pillow`，脚本在本地 scratch，不进仓库）：

1. **抠底**：原作底色是纯 `#323233`，按 RGB 距离 26/90 做二段阈值 + 0.7px 高斯羽化 —— 平涂图的
   抗锯齿边缘因此没有白边，也没有被啃掉的锯齿。
2. **新底色**：垂直渐变 `#36222C → #683850`（深梅子），右上角再加一团 `#FF96B4` 的暖粉光晕，
   最后叠一层椭圆暗角。选深色而不是浅色：发色 `#F5B7B9`、皮肤 `#FDF0E3`，浅底会把轮廓糊掉，
   48px 下就只剩一团浅色；深梅子能把剪影托出来。
3. **构图**：以「两眼之间」(464, 804) 为中心裁 900×900 再放大到 1024 —— 脸居中、刘海压顶，
   眼睛大致在垂直中线。裁切框左边/下边落在原图的截断边上，缩放后正好贴画布边缘，
   所以不会出现「一刀切」的直线。
4. **产物**：`mipmap-*/ic_launcher.png`（圆角 22%）、`ic_launcher_round.png`（圆形）、
   `ic_launcher_foreground.png`（108dp，透明底，供自适应图标叠加）、5 个密度齐全。
   自适应底色 `@color/ic_launcher_background` 由 `#FFFFFF` 改成 `#5A3548`。
   `ic_launcher_monochrome`（主题图标）继续用原来的矢量剪影 —— 主题图标要的是轮廓，不是照片。
5. `res/drawable-hdpi/logo.png` 与仓库根 `logo.png` **不动**：那是 "Torii 鳥居" 的文字标，
   不是应用图标。

APK 里资源被 shrinker 改名（`res/o-.png` 等），用 `aapt2 dump resources | grep mipmap/ic_launcher`
可以核对到 5 个密度 + anydpi 的 adaptive XML 都在。
## 31. 2026-12-06：图标修正确 —— 自适应图标的前景根本不吃 mipmap

上一版换图标后，桌面显示的是「深梅子底 + 蓝色 Windows 窗格」。原因：

- 自适应图标 `mipmap-anydpi-v26/ic_launcher.xml` 里 `<foreground android:drawable="@drawable/ic_launcher_foreground"/>`，
  引用的是 **drawable**；
- 仓库里 `res/drawable/ic_launcher_foreground.xml` 是一个遗留矢量图（Winlator 时代的蓝色窗格 logo）；
- 我只替换了 `mipmap-*/ic_launcher.png` 等 **mipmap** 资源 —— 那只有老式（非自适应）图标会用到。
  于是背景（`@color/ic_launcher_background`）按我的改动生效了，前景还是旧 logo。

修法：

1. 删 `drawable/ic_launcher_foreground.xml`；
2. 前景改成 `drawable-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png`（108dp 尺寸），
   `@drawable/ic_launcher_foreground` 自然解析到 PNG；
3. `mipmap-*/ic_launcher_foreground.png` 删掉，避免两套同名资源打架。

另外按用户要求**恢复原构图**：取消「按两眼之间重新裁切 + 放大 1.18」的做法，改回原图 1:1 缩放到 1024，
只把底色换成深梅子渐变（暖粉柔光挪到脸后面）。教训：换图标前先确认 `adaptive-icon` 引用的到底是
`@drawable/…` 还是 `@mipmap/…`，两套都可能存在。
## 32. 2026-12-06：图标再修 —— 自适应图标只露中心 72dp，满幅画等于被裁一圈

用户反馈「桌面图标和原图对不上」：头更大、刘海卷被顶边切掉。

原因是自适应图标的几何：`adaptive-icon` 的两层都是 108dp，而系统只保证露出**中心 66dp**、
多数启动器裁到 **72dp** 左右。前景按满幅（100%）画时，可见区 = 原图中心 66% —— 相当于把画放大了 1.5 倍
并裁掉外圈，所以构图必然变。

这一版把前景缩到 **72%** 居中：可见区（72dp）里正好是整张画 + 外圈一点留白，构图与给的图一致。
配套：

- 自适应底色由纯色 `#5A3548` 改成**同色系渐变 drawable**（`#36222C → #683850`，angle 270）——
  否则内缩后外圈是纯色、画里是渐变，接缝会露一道色差边；
- `@color/ic_launcher_background` 保留（旧引用兜底），新的 `drawable/ic_launcher_background.xml` 顶替。
- 方形/圆形 PNG 同步成同一构图。

经验：以后做自适应图标，前景内容（尤其是"整张图要完整可见"的素材）按 66-72% 内缩，
剩下的交给系统的形状遮罩；满幅只适合"主体出血"的设计。
## 33. 2026-12-06：返回键弹旧抽屉 + 游戏内退出后黑屏卡住

### 返回键

`XServerDisplayActivity.onBackPressed()` 原本是「打开 Winlator 侧边抽屉」，抽屉里全是旧版菜单
（手机键盘 / 虚拟按键 / 切换全屏 / 鼠标跟手 / 任务管理），游戏里误触很突兀。
改为：只在抽屉已经开着（四指轻点打开过）时用它关闭，否则什么都不做。

### 游戏内退出不结束容器

根因：容器里等的是 `wine explorer /desktop=<name>` —— 桌面/窗口管理器是**常驻**的，
游戏关掉它也不会退出。于是 `GuestProgramLauncherComponent.setTerminationCallback((status) -> exit())`
永远等不到，画面就停在黑桌面上。

处理：在 `XServerDisplayActivity` 里按 **exe 名**轮询 `/proc`：

- 名字来源：`shortcut.path`（快捷方式）或 `exec_path` 的 basename，取不到就不启用；
- `GuestProcessControl.countMatching()`（新增）：`/proc/<pid>/cmdline` 匹配（Entry 多存了一份完整
  `cmdline`，因为 exe 路径往往不是 argv0）；
- 每 2 秒一次，启动后 12 秒内不判定；
- 判定条件：**连续 3 次（6 秒）数到 0**，且这 6 秒内 `onUpdateWindowContent` 没更新过
  （画面还在动就说明没退，避免「多进程游戏主 exe 先退」这类误伤）；
- 满足就 `exit()`（原有流程：停环境 → 回游戏库）。

踩坑：`startGuestWatch()` 调 `GuestProcessControl` 时忘了 import，javac 只报
「XServerDisplayActivity.java:203: 找不到符号」，补 import 即可。
## 34. 2026-12-06：黑边快捷键条 + 退出检测换成「看窗口」

### 黑边快捷键条（`torii/overlay/GalgameSideBar`）

画面两侧必然有黑边（4:3/16:9 内容放在更宽的屏上）。新增一层自绘 View：按
`ViewTransformation` 算出画面的实际矩形，只往两侧黑边里画按钮，永远不盖画面。

| 左列 | 右列 |
|---|---|
| 快进（按住发 Ctrl，松手才停） | 右键（隐藏 UI / 呼菜单） |
| 自动（A） | 系统（Esc） |
| 历史↑ / 历史↓（滚轮上下） | 存档（Q）/ 读档（L） |

- 黑边窄于 44dp（竖屏 / 已全屏）就什么都不画；
- 触摸只在自己画出的按钮上消费，返回 false 让事件落到下面的 `TouchpadViewV4`；
- 全屏切换与 `onResume` 都 `invalidate()` 一次，跟着黑边出现/消失。

### 退出检测：进程名这条路是死的

上一版按 exe 名数 `/proc` 进程，**永远数得到**：容器里那条常驻的
`wine explorer … start.exe /unix "C:\…\game.exe"` 命令行里一直带着游戏 exe 路径；
就算排除了 explorer，起它的 `box64` 进程（comm = box64）命令行里也一样。

改为看 X server 侧的窗口：递归窗口树，数「`isRenderable()` 且非桌面窗口」的数量，
连续 6 秒为 0 就 `exit()`。前提是这次会话出现过至少一个游戏窗口（`sawGameWindow`），
外加 15 秒启动宽限；查询异常一律当「还活着」。

### 踩坑

改这段时用「按两个注释标记做字符串切片」的方式替换代码，结果把夹在中间的
`onCreate` 整段（含窗口监听器）切掉了 —— 文件从 1526 行掉到 1136 行，编译全灭。
`git checkout HEAD -- <file>` 恢复后改用 `edit` 工具逐处修改才稳。**以后动这种大文件不要用切片。**
（`GuestProcessControl.countMatching` 与 `Entry.cmdline` 随之删除，不再有调用方。）
## 35. 2026-12-06：黑边只留 6 个按钮 + 手动退出（删掉自动检测）

用户的决定很干脆：既然能手动退出，就不用再猜「游戏是不是关了」。于是：

**快捷键条最终形态**

| 左列 | 右列 |
|---|---|
| 快进（按住 Ctrl） | 系统（Esc） |
| 历史↑（滚轮上） | 右键 |
| 历史↓（滚轮下） | 退出容器 |

- 「退出」走 `setOnExitRequested` → Activity 弹 `AlertDialog`（「容器会关闭，没存档的进度会丢」），
  确认才 `exit()`，取消继续玩；
- 去掉自动（A）/ 存档（Q）/ 读档（L）：引擎各自绑定不同，留着误导；
- `GalgameSideBar` 重写一遍，按钮表集中在构造函数里，加/减按钮只改一处。

**删掉的自动检测**

`guestWatch` / `GUEST_WATCH_*` / `countGameWindows()` / `sawGameWindow` / `onMapWindow` 里的标记 /
`onDestroy` 里的移除回调，全部删除。`GuestProcessControl.countMatching` 与 `Entry.cmdline` 早在
上一版就没用了，这版一并清掉。收益：没有误判风险，也没有 6~8 秒的等待。

**文件手术教训（这次又踩一次）**：用「按行号切片」删那段 57 行的代码时，行号是对的，但后续又用正则
逐行过滤，把 `startGuestWatch()` 调用和注释一起吃掉 —— 编译前用 `Select-String` 逐个确认残留引用
（`startGuestWatch|sawGameWindow|guestWatch`）才没漏。动大文件一律「先切片、再逐条 grep 验证」。
## 36. 2026-12-06：容器自动补运行库（20 个 DLL），修好 DimensionToTsuLovers 的黑屏

### 病灶

`DimensionToTsuLovers_cn.exe`（TamoSys 引擎，32 位）的导入链：

```
exe → Plugin/DimensionToTsuLovers_cn.dll → d3d11.dll + MSVCP140.dll
                                        + MSVCP140_ATOMIC_WAIT.dll + VCRUNTIME140.dll
                                        + api-ms-win-crt-* (UCRT)
```

而 `assets/wincomponents` 只有 `vcrun2005` / `vcrun2010` —— 没有 140 系列。缺 `MSVCP140.dll` 时
wine 加载插件直接失败，进程还没进 `DllMain` 就没了 → 桌面全黑、连窗口都不出。

### 做法

新增 `core/RuntimeDllInstaller`：把 `assets/runtimes/syswow64/*.dll` 复制进容器的
`drive_c/windows/syswow64`（wine 的 wow64 前缀里 32 位 DLL 就该放这儿），原生 DLL 优先于 builtin。
在 `setupWineSystemFiles()` 开头调用，**幂等**：`isReady()` 先核对每个文件在不在，齐了就完全不碰 IO。

装进去的 20 个：

| 版本线 | 文件 |
|---|---|
| VC++ 7.1 | msvcp71 msvcr71 |
| VC++ 11.0 | msvcp110 msvcr110 atl110 |
| VC++ 12.0 | msvcp120 msvcr120 vccorlib120 |
| VC++ 14.x | msvcp140(_1/_2/atomic_wait/codecvt_ids) vcruntime140 concrt140 |
| MFC | mfc42 mfc42u mfc71 mfc71u atl100 |

未收录：VC++ 8.0/9.0（本机没装这两个 redist）、mfc140/mfc140u（4.7+5.4MB 太大）、
`vcruntime140_1.dll` 的 x86 版（本机只有 x64）。真遇到再说。

### 体积

APK 13.3MB → **17.0MB**（DLL 压缩后约 3.7MB）。这是一次性代价，之后每次更新仍是这个大小。

### 另一件事

`F:\galgame` 里 1224 个 DLL 全是吉里吉里插件（wuvorbis/krmovie/layerExDraw…），
运行时类只有 `d3d9.dll`、`d3dcompiler_47.dll`、`libpng16.dll` 三个 —— 从游戏目录捞运行库这条路
基本走不通，正解还是从系统的 `System32 / SysWOW64` 里拿。

## 37. 2026-12-07：仓库根目录瘦身，构建相关全部收进 `android/`

GitHub 仓库首页原来摊着 `app/`、`gradle/`、`gradlew*`、`build.gradle`、`settings.gradle`、
`gradle.properties`、`build.ps1`、`.idea/`、`.ci/`、`tools/`，加上 `.github/`、`docs/`、`README.md`
一屏放不下。现在构建相关全部放进 `android/`：

| 新路径 | 内容 |
|---|---|
| `android/app` | Android 模块 |
| `android/gradle`、`android/gradlew*` | Gradle wrapper |
| `android/build.gradle`、`android/settings.gradle`、`android/gradle.properties` | 构建脚本与属性 |
| `android/build.ps1` | 一键构建（内部路径已相对 `android/`） |
| `android/.ci` | CNB Dockerfile |
| `android/tools` | `clean.ps1` / `release.ps1` |
| `android/.idea` | Android Studio 工程配置 |

仓库根只留 `.github/`（Actions 必须在根）、`.cnb.yml`（CNB 必须在根）、`docs/`、`android/`、
`README.md`、`LICENSE`、`logo.png`、`.gitignore`。

同步改动：`.cnb.yml` 的 Dockerfile 路径与全部 stage 加 `cd android`；三个 GitHub workflow 增加
`defaults.run.working-directory: android`，产物与缓存路径加 `android/` 前缀；本地 `.toolchain`
与签名文件一起搬进 `android/`。

构建命令变成：

```powershell
cd android
.\build.ps1 :app:assembleRelease -PtoriiCodeOnly
```

## 38. 2026-12-07：全项目代码清理，只保留能走到的入口

目标：Torii 现有的入口只有「游戏库 / 输入按键编辑 / 外部启动后回到文件管理器」，其余 Winlator
旧界面全部是隐藏抽屉里的死路。按这个口径删，而不是把旧代码注释起来。

**删掉的代码**

- 20 个 Kotlin 文件零引用：`EnhancedLiquidGlassNavigation`（58KB 的旧增强底栏）、`MotionSwitch`、
  `ImageViewer`、`CollapsingHeader`、`ParallaxCardPager`、`SliderRow`、`PlaceholderPage`、
  `ShareImages`、`CropGuides`、`SmokeTest` 等
- 5 个旧 Fragment：`ContainersFragment`、`ContainerDetailFragment`、`ShortcutsFragment`、
  `SettingsFragment`、`ContentsFragment`
- 只被上面这些界面引用的 11 个 Java 类：`AboutDialog`、`AddEnvVarDialog`、`CreateFolderDialog`、
  `StorageInfoDialog`、`Box64EditPresetDialog`、`DXWrapperPicker`、`GraphicsDriverPicker`、
  `GamepadPlayerConfigDialog`、`SoundFontTestDialog`、`ShortcutSettingsDialog`、`ElfHelper`
- 4 个只被旧布局引用的自定义 View：`EnvVarsView`、`ImagePickerView`、`SimplePianoKeyboard`、
  `TaggedSelectionBox`
- `MainActivity` 去掉 `DrawerLayout` / `NavigationView` / `NavigationItemSelectedListener`，
  只保留游戏库、输入按键编辑、外部启动文件管理器三条路径；`SettingsFragment` 的常量与
  `resetPreferenceVersions` 收进 `SettingsPrefs`
- `WineInstaller` 只保留 `generateWineprefix`，删掉 wine 导入的三条死链

**删掉的资源**

- 未使用字符串 2000+ 条（含 `values-zh` / `values-pt` / `values-ru`）
- 106 个未使用的 drawable / layout / menu / xml 文件
- 未使用的 styles、string-array、`main_menu` / `containers_fragment` / `settings_fragment` 等旧界面资源
- 未使用 import 500+ 行

**结果**

| 项目 | 清理前 | 清理后 |
|---|---:|---:|
| Java/Kotlin 源文件 | 501 | 456 |
| 源码行数 | 106,478 | 86,436 |
| `res/` 文件 | 343 | 237 |
| release APK（code-only） | 17,772,453 B | 16,615,245 B |

构建命令 `.\build.ps1 :app:assembleRelease -PtoriiCodeOnly` 通过（BUILD SUCCESSFUL）；
Lint 仍会报项目原有的 `MissingSuperCall` 等历史告警，但不是这次清理引入的编译错误。

## 39. 2026-12-07：品牌统一 Torii + 移除未接入的虚拟按键子系统

**品牌**

全仓库 1604 处 `galbox` 标识统一为 `Torii`：包名 `com.winlator.galbox` → `com.winlator.torii`，
`Galbox*` 类名 → `Torii*`，`galbox_*` 资源键 → `torii_*`，`R.string/R.drawable` 引用同步更新。
旧偏好键、快捷方式 extra、调试开关保留一次性兼容读取；签名别名 `galbox` 不动（证书连续性）。

**删掉的 Winlator 旧输入子系统**

Torii 只做 Galgame，现有入口是游戏库、触摸板 V4、侧边快捷键条；虚拟按键编辑、手柄绑定、
图标包、图片选择器都没有接入 Torii 界面，只挂在隐藏的 XServer 抽屉里，整条删除：

- `com.winlator.inputcontrols` 12 个类、`InputControlsView`、`ControlsEditorActivity`
- `TouchpadViewV1/V2/V3`，只保留 V4；`TouchpadView` 外壳缩到 V4 委托
- `IconPackManager/DetailsActivity`、`ExternalControllerBindingsActivity`、`ImageFilePickerActivity`
- `GamepadHandler` 与 XServer 的 input-controls 菜单、profile、对话框、dispatch 分支
- 旧布局 30+ 个、菜单/图标/字符串 450 条

**结果**

| 项目 | 清理前 | 现在 |
|---|---:|---:|
| Java/Kotlin 文件 | 501 | 430 |
| 源码行 | 106,478 | 78,356 |
| `res/` 文件 | 343 | 204 |
| release APK（code-only） | 17,772,453 B | 16,387,426 B |

构建 `:app:assembleRelease -PtoriiCodeOnly` 通过；架构边界与后续拆分计划见
[docs/ARCHITECTURE.md](ARCHITECTURE.md)。

## 40. 2026-12-07：0.5.1 修复品牌迁移漏掉的显示名/游玩时长

0.5.0 把 `galbox_display_names` / `galbox_playtime` 直接改名成 `torii_*`，却只迁移了分辨率表，
旧的自定义游戏名和游玩时长因此读不到。0.5.1 改成逐 key 合并迁移：

- `galbox_display_names` → `torii_display_names`
- `galbox_playtime` → `torii_playtime`
- `galbox_game_screen_sizes` 也改成逐项补齐，不再要求新表为空

新表已有的 key 优先，旧表只补空缺；旧数据本身一直留在应用私有目录，不需要卸载重装。

## 41. 2026-12-07：README 改成图片驱动的产品页

旧 README 是功能清单堆砌，一段接一段的条目，看不出优先级。重写成五段对应五张真机截图：

| 段落 | 截图 |
|---|---|
| 游戏库 | `library.jpg` |
| 导入即玩 | `add-game.jpg` |
| 封面 | `cover-search.jpg` |
| 运行时 | `runtime.jpg` |
| 统计 | `stats.jpg` |

删掉 README 里所有未被引用的旧截图（`cover-bound` / `cover-source` / `first-run` /
`settings` / `stats-size` / `stats-time`），`docs/screenshots` 只保留 5 张在用的。

截图统一为 `.jpg`（q92 渐进式，约 200–430KB）。之前有几张实际是 JPEG 却存成 `.png`，
扩展名与实际格式不符，GitHub 与文档工具会解析失败。
## 42. 2026-12-08：XInput9_1_0 空桩，修 NeXAS 引擎在 wow64 下点取消就退出

### 病灶

`根暗なクラスメイトが俺の胃袋を掴んで放してくれない`（NeXAS 引擎，32 位）在 Torii 里能跑到
自动更新对话框，点「キャンセル」后容器直接结束。日志：

```
4093: LdrUnloadDll (L"XINPUT9_1_0.DLL") - START
4099: LdrUnloadDll END
4119: dispatch_exception code=c0000005 (EXCEPTION_ACCESS_VIOLATION) addr=7A6C2221
      info[0]=0000000000000008   ← DEP：执行已释放页
4146: Unhandled page fault on execute access to 7A6C2221
```

`7A6C2221` 落在 `XINPUT9_1_0.DLL` 的 `.text`（基址 `7A6C0000`）。主线程刚 `FreeLibrary`
掉 XInput，工作线程还在调它的函数指针；wine 的 wow64 会真把模块从地址空间移除，于是跳到
已释放页。PC 上系统 DLL 引用计数不会归零、不会真卸载，所以只在 wine 上暴露。

### 做法

1. 新增 `assets/runtimes/syswow64/XINPUT9_1_0.DLL`：3072 字节空桩，`DllMain` 里
   `GetModuleHandleExW(GET_MODULE_HANDLE_EX_FLAG_PIN | FROM_ADDRESS)` 把自己钉死，
   `FreeLibrary` 也卸不掉；导出 7 个 XInput9_1_0 入口，统一返回
   `ERROR_DEVICE_NOT_CONNECTED(1167)`，游戏看到的和 wine builtin 一致。
2. **不能只靠 `RuntimeDllInstaller`**：它的 `isReady()` 只判断目标文件是否存在，而 wine
   自带的 `syswow64/xinput9_1_0.dll`（49152 B）正好在那儿，于是判定「已就绪」，空桩从未被
   复制进去——这就是日志里一直是 `Loaded ...: builtin` 的原因。改为在
   `setupWineSystemFiles()` 里每次启动核对字节数，不等于 3072 就
   `setWritable` → `delete` → 重写（`FileUtils.copy` 对只读文件会静默失败）。
3. `WINEDLLOVERRIDES=xinput9_1_0=n,b` 走环境变量，绕开 `user.reg` 的 `DllOverrides`
   读不到的问题（日志里 `get_load_order got hardcoded default`）。`n,b` = 原生优先、
   加载失败回退 builtin。

### 走过的弯路（不要重试）

- 往容器和游戏目录各放一份同名空桩：`XINPUT9_1_0` 在 wine 的 known-DLL 名单里，
  搜索路径被忽略，`native` 仍然读 `syswow64` 里的那一份。
- 改 `根クラ.exe` 里 `XINPUT9_1_0.DLL` 字符串（偏移 `0x54F8AC`）让 `LoadLibrary` 直接失败：
  游戏不检查返回值，`GetProcAddress` 拿到野指针后再调用，换了个地方崩。

### 影响范围

- 所有 32 位容器。不需要手柄的游戏无感；需要手柄的游戏会拿到「无手柄」
  （Torii 已经移除手柄子系统，这条路径本来也不存在）。
- APK +750 B（压缩后）。

### 验证方式

1. `根暗なクラスメイトが俺の胃袋を掴んで放してくれない`：启动 → 自动更新对话框 → 点取消 → 进游戏。
2. 日志里 `get_load_order_value got environment n,b` 之后应当出现 `Loaded ...: native`。
3. 回归：随便开一个其它 32 位游戏，确认仍能启动。
## 43. 2026-12-08：汉化补丁 DllMain 栈溢出——查清了，但改 PE 头无效

### 病灶

`根暗なクラスメイトが俺の胃袋を掴んで放してくれない` 的汉化版 `根クラ_CHS.exe`
（NeXAS 引擎 + Detours inline hook）在 Wine 里过不了 DLL 初始化：

```
Loaded ...\Nekura_CHS.dll at 73B70000: native
process_attach (L"Nekura_CHS.dll", 01B2FD24) - START
dispatch_exception code=c00000fd (EXCEPTION_STACK_OVERFLOW)
dispatch_exception info[1]=0000000000B31FFC  rsp=...  rbp=0000000000B32010
err:module:loader_init "Nekura_CHS.dll" failed to initialize, aborting
```

栈区间 `[0x00A32000, 0x00B32000)` 正好 1MB。`Nekura_CHS.dll` 的 PE 节表里有
`.detourc` / `.detourd` / `.fptable`，是 Microsoft Detours；它在 `DllMain` 里
`SuspendThread` + `GetThreadContext/SetThreadContext` 给所有线程装 inline hook，
在 wow64 下走不完就爆栈。

### 试过、无效

把 `根クラ_CHS.exe` 的 `SizeOfStackReserve` 从 `0x100000` 改成 `0x1000000`（16MB）、
`SizeOfStackCommit` 改成 `0x40000`，再把整个游戏目录 8 个 exe 一起改（0.5.3 的做法）。

**改了没用，但原因不是「没生效」。** 栈底地址（`info[1]`）随补丁变化，说明 16MB 确实
拿到了：

| 运行 | 是否打过补丁 | 栈底 |
|---|---|---|
| 第一次 | 否（1MB） | `0x00121FFC` |
| 第二次 | 是 | `0x00B31FFC` |
| 第三次 | 是 | `0x00B31FFC` |

Wine 源码也印证：`ntdll: Clear the first ~1MB of stack in signal_start_thread` 的提交
说明写着「enforce a **minimum** reserved size of 1MB」，1MB 是下限不是上限。

真实原因是 `Nekura_CHS.dll` 在 `DllMain` 里**无限递归**，16MB 也被撑爆。证据是崩溃线程
从 `PROCESS_ATTACH` 到溢出只有 284 行 trace（98 × `RtlUnwindEx`、36 × `load_dll`、
27 × `FindResourceExW`），几乎没有 API 调用 —— 说明每层递归只占几百字节、不碰系统调用，
十几万层就把 16MB 吃完了。这是 Detours 最典型的失效形态：替身函数里的「原始函数指针」
指向被 hook 后的入口，替身 → 原函数 → 又回到替身。

所以扩栈代码删除（0.5.4）是对的，只是理由不是「Wine 不读这个字段」，而是「递归，给多少都不够」。

### 走过的弯路（不要重试）

1. 改 `根クラ.exe` 里 `XINPUT9_1_0.DLL` 字符串（偏移 `0x54F8AC`）让 `LoadLibrary` 直接失败：
   游戏不检查返回值，`GetProcAddress` 拿到野指针后再调用，只是把崩溃点换个地方。
2. 往容器 `syswow64` 和游戏目录各放一份同名 XInput 空桩：`XINPUT9_1_0` 在 wine 的
   known-DLL 名单里，搜索路径被忽略。
3. 只 patch `user.reg` 的 `DllOverrides`：日志一直是 `get_load_order got hardcoded default`，
   读不到。要改得用 `WINEDLLOVERRIDES` 环境变量。
4. 关掉 box64 的块合并和间接跳转直连（`BOX64_DYNAREC_BIGBLOCK=0` / `CALLRET=0` /
   `STRONGMEM=3` / `WEAKBARRIER=0`），想让「改写的代码立即生效」：行为完全没变。
   既然每层递归都不调 API，就不是代码缓存的问题。

### 当前状态

- 日文原版 `根クラ.exe`：**可以正常游玩**（XInput 空桩修复后）。
- 汉化版 `根クラ_CHS.exe`：`Nekura_CHS.dll` 的 `DllMain` 自递归，属于补丁自身问题，
  框架层（栈 / DLL 覆盖顺序 / box64 dynarec）都调不动。只能换非 hook 型的补丁
  （解包重写文本那种，NeXAS 有 `GIGA_NeXAS` + SExtractor 的工具链）。
- 用户的游戏目录已经恢复成原始 exe（`根クラ.exe.orig` / `根クラ_CHS.exe.orig`）。
## 44. 2026-12-10：轻点改成「按下保持 100ms」，修轮询型引擎左键失灵

### 问题

`夏の魔女のパレード`（Artemis 引擎）里鼠标左键完全没反应，必须按住才有效；其它游戏正常。

### 原因

`TouchpadViewV4.clickAt()` 原来是 `pressLeft(); releaseLeft();` 连着发两条 X11 事件。
大部分游戏靠窗口消息（`WM_LBUTTONDOWN`）走，两条事件顺序处理没问题；但 Artemis 这类引擎
用 DirectInput 的 `GetDeviceState` **每帧轮询**鼠标状态，按下和松开落在同一个轮询间隔里，
就整次点击都被吞掉 —— 按住不动时状态跨了很多帧，反而能被读到。

`WitchParade.exe` 的导入表里有 `DINPUT.dll`，是 DirectInput 7，印证这一点。

### 做法

新增 `CLICK_HOLD_MS = 100` 和 `tapButton(boolean right)`：按下后延时 100ms 再松开。
60Hz 下跨 6 帧，轮询必中；对消息驱动的游戏只是晚 100ms 收到抬起，无感。

配套改动：

- 新增 `clickReleaseRunnable = this::releaseHeldButtons`，`ACTION_DOWN` / `ACTION_CANCEL` /
  `setEnabled(false)` 里 `removeCallbacks`，避免上一次的延时松开把这一轮的新按下放掉
- 双指轻点（右键）原先 `tapButton` 之后紧跟一句 `releaseHeldButtons()`，会把刚按下的键
  立刻放开 —— 改成 `tap` 分支才延时松开，非 tap 分支才立即释放

### 影响范围

- 所有触摸输入。拖动、滚轮、双指手势路径不变。
- 消息驱动游戏：单击延迟 100ms 抬起，无可感知差异。
- 连续快速点击：第二下 `ACTION_DOWN` 会先强制释放上一轮的键，不会丢点击。

### 验证方式

1. `夏の魔女のパレード`：轻点推进剧情正常，不用按住。
2. 回归：其它游戏（如 `RE：D Cherish！`）单击、拖动、右键菜单都正常。
## 46. 2026-12-10：导入 ISO 一键安装；撤回 0.5.6 的打补丁

### 为什么撤回打补丁

0.5.6 在游戏抽屉里加了「打补丁」：选补丁目录 / zip，覆盖进 `C:\Galgame\<名字>`。功能本身能用，
但没解决根本问题 —— 目录布局本来是**安装器**该产出的东西。让用户先导入、再事后覆盖一遍，
只要补丁要盖的位置和引擎实际读的位置对不上，就白打。所以撤掉，改成在导入阶段一次装对。

### ISO 一键安装

新增 `ToriiIso`：极简 ISO9660 读取器，只做「列目录树 + 按偏移取数据」。

- 卷描述符从扇区 16 开始，扫到 type 255 为止
- **优先 Joliet**（type 2 + 转义序列 `%/@` `%/C` `%/E`）：Windows 刻的盘文件名用 UCS-2 存，
  日文原名、小写、长名字都在
- 没有 Joliet 就退回主记录：ASCII 名字，去掉 `;1` 版本后缀和结尾的点
- 目录记录按 ECNA-119 布局读：extent LBA 在 +2（LE32）、数据长度在 +10（LE32）、
  标志在 +25、名字长度在 +32、名字在 +33
- 不解析 Rock Ridge：Windows 刻的盘不会有，Joliet 已经够

新增 `ToriiIsoInstaller`：解包 + 平铺 + 登记。

平铺规则只看一件事：**挑出来的主程序在哪个子目录里，就把那个子目录的内容整层提到根**。
不写死 `Input` 这个名字 —— 同一个引擎的盘有的叫 `Input`、有的叫 `data`。
同名文件以子目录为准（那才是 game payload）。

### 验证

PC 上没有现成 ISO，用 `pycdlib` 生成了一张等价的测试盘（Joliet + 日文文件名 +
`input/` 嵌套 + `system/`、`scenario/`、`font/` 兄弟目录），然后用打好的 JDK 直接跑
`ToriiIso`：

```
joliet=true
entries=15
  D input
  F input/WitchParade.exe (5002)
  F はじめにお読みください.txt (2)
  ...
extracted input/WitchParade.exe -> 5002 B      ← 字节数逐一对上
```

Joliet 检测、日文名 UCS-2 解码、嵌套目录递归、按偏移取数据都通过了。

### 入口

`importGame()` 改成先问来源：文件夹 / ISO 镜像。
`REQ_IMPORT_ISO = 0x6A04`，选完走 `ToriiIsoInstaller.install`。
ISO 必须能还原成真实路径（解包要随机访问，SAF 流式 Uri 做不到），拿不到就提示用户换位置。

### 影响范围

- 新增文件：`torii/ToriiIso.java`、`torii/ToriiIsoInstaller.java`
- `ToriiImporter.resolveIcon` 从 `private` 改成包内可见，供 ISO 安装复用
- 版本 0.5.7（versionCode 87）
## 47. 2026-12-10：ISO 导入后 `main.iet` 缺失 —— 8.3 文件名把分卷压坏了

### 现场

`夏の魔女のパレード` 用 0.5.7 导入 `WITCHPARADE.ISO` 后，Artemis 弹错：

```
C:\Galgame\WITCHPARADE\WITCHPAR.pfs <OK>
C:\Galgame\WITCHPARADE
main.iet
```

### 直接读镜像确认

从设备上 `dd` 出卷描述符和根目录、INPUT 目录：

```
根目录： AUTORUN.INF  ICON.ICO  INPUT  SETUP.EXE  ________.TXT
INPUT/： MOVIE/  README.TXT  WITCHPAR.EXE  WITCHPAR.PFS
         WITCHPAR.000  WITCHPAR.001  WITCHPAR.002  WITCHPAR.003
```

卷描述符只有 type 1（PVD）+ 终止符：**没有 Joliet（没有 type 2 SVD），也没有 UDF
（扇区 16 之后没有 BEA01/NSR02），目录记录的系统用区是空的 —— 没有 Rock Ridge**。

所以文件名就是 8.3 大写。分卷 `WitchParade.pfs.000` 在 ISO9660 里只能存成 `WITCHPAR.000`；
引擎按「主包名 + `.000`」找分卷，找不到 → `main.iet`（在后面某个分卷里）报缺失。

主包本身找得到，所以日志里那行带 `<OK>`。

### 做法

`ToriiIsoInstaller.repairSplitArchives()`：解包 + 平铺之后，把
`NAME.000`（三位数字结尾）改回 `NAME.<扩展名>.000`，前提是同目录存在
`NAME.pfs` / `.pac` / `.pak` / `.arc` / `.dat` / `.bin` / `.mpk` / `.ypf`。
只 rename，不复制，全部忽略大小写。

通用规则，不是给这个游戏写死：凡是用安装器给分卷改名的盘都会撞上。

### 补充：这张盘本来就没有 system/ scenario/ font/

根目录只有 5 个条目，`INPUT/` 里也只有 exe + pfs + movie。用户之前那个文件夹里的
`system/` `scenario/` `font/` 日期是 2024-07，来自后来的补丁包，不是 2016 的盘内容。
所以：ISO 装完是「2016 原版」，要中文还得把 2024 的补丁覆盖进游戏根目录
（`system/` 和 `scenario/` 会和 exe 同级，正好对上平铺后的布局）。

### 版本

0.5.8（versionCode 88）。已经导入过的游戏目录是坏的，要删掉重新导入。
## 48. 2026-12-10：把「打补丁」加回来（0.5.6 撤早了）

### 为什么撤早了

0.5.6 加过「打补丁」，当时被判定「没解决问题」撤掉，理由是「目录布局本该由安装阶段产出」。
0.5.7 的 ISO 安装确实解决了布局问题，但补丁本身还是得有个入口：ISO 装出来的
`C:\Galgame\<名字>` 在 Android 侧看不到，用户没地方覆盖文件。

而且这张 `WITCHPARADE.ISO` 读出来只有 2016 年的 `INPUT/`（exe + pfs + movie），
根本没有 `system/`、`scenario/`、`font/` —— 用户在别处拿到的那三个目录日期是 2024-07，
来自后来的补丁包。也就是说：**对这张盘，打补丁不是可选步骤，是必须步骤**。

### 做法

`git checkout 859537e` 取回 `ToriiPatcher` 和操作抽屉里的「打补丁」项，再手工接回
`ToriiHomeFragment`：

- 请求码避开 ISO 导入：`REQ_PATCH_TREE = 0x6A05`、`REQ_PATCH_ZIP = 0x6A06`
  （`REQ_IMPORT_ISO = 0x6A04`）
- `applyPatch(game)` → `pickPatch()` 弹对话框选来源 → 目录走 `applyDirectory` / `applyTree`，
  zip 先复制到 `cacheDir` 再 `applyZip`
- 字符串 `torii_patch*` 加在 `torii_iso_not_found` 后面

`ToriiPatcher` 的剥壳规则不变：目录只有一个子目录就下钻（最多 4 层），zip 所有条目共用同一个
顶层目录就去掉那一层。像 `font/` + `scenario/` + `system/` 这种并列三目录的补丁不会被误剥。

### 版本

0.5.9（versionCode 89）。
## 49. 2026-12-11：补丁打完还是日文 —— 壳检测 + 写入报告

### 现象

0.5.9 打完补丁提示「写入 N 个文件」，进游戏仍是日文。

### 两个候选原因

1. **补丁外面多套了一层**。用户选到补丁的上层目录时，文件落到
   {@code <游戏>/<壳名>/system/...}，引擎按相对路径找不到 —— 提示成功但等于白打。
2. **引擎只读 pfs 不读松散文件**。为了排除这条，读了一下 pfs 的索引：前 2MB 里只有
   `image\` 条目，没有 `scenario\` / `system\` / `.iet` / `.asb`，但分卷 `.000`~`.003`
   各有自己的索引，所以不能据此下结论。

### 做法

- `ToriiPatcher.flattenWrappers(gameDir)`：写完扫游戏根目录，子目录里含
  `system` / `scenario` / `font` 且自己不含任何 exe（真游戏目录一定有 exe）的，判定为壳，
  `mergeInto` 提上一层后删掉。
- `writeReport(gameDir, rels)`：把目标路径和全部写入的相对路径写到
  `/sdcard/torii_patch_last.txt`（最多 400 行）。下次再出问题直接看落点，不用猜。

### 版本

0.5.10（versionCode 90）。
## 50. 2026-12-11：补丁生效但正文仍日文 —— 代码页 936 把 CP932 路径解坏了

### 怎么定位的

加了 `/sdcard/torii_file_trace` 开关（`WINEDEBUG=+file`），让引擎自己说话：

```
00dc:trace:file:CreateFileW L"scenario\\01\5adf\6360\\MP_op_b.txt" ...
00dc:warn:file:NtCreateFile ... not found (c000003a)
00dc:warn:file:CreateFileW Unable to create file L"scenario\\01\5adf\6360\\MP_op_b.txt"
```

`\5adf` / `\6360` 是 wchar 码位，对应 `嫟捠`。磁盘上是 `01共通`。

验证：

```
'共'.encode('cp932') = 8B A4  →  按 GBK 解码 = U+5ADF 嫟
'通'.encode('cp932') = 92 CA  →  按 GBK 解码 = U+6360 捠
```

对得上。**游戏把 CP932 字节按 GBK 解码了。**

### 为什么

游戏的资源目录是 CP932 命名的，窄字符路径转宽字符走 `GetACP()`。容器跟随手机语言时
`LC_ALL=zh_CN.UTF-8` → `GetACP()` 返回 936(GBK) → 路径全部算错。

后果分两半，这也是最难判断的地方：

- `scenario/01共通/...` 含日文目录名 → 找不到 → 回退读 `.pfs` 里的日文剧本
- `system/`、`font/` 是纯 ASCII 名字 → 不受影响 → 补丁的标题水印和字体都正常

所以症状是「补丁明显生效了，正文还是日文」。之前查了两轮目录布局、分卷命名、pfs 索引，
全是对的，问题根本不在文件。

### 做法

`setupXEnvironment` 里给所有游戏默认上 `LC_ALL=ja_JP.UTF-8` / `LANG=ja_JP.UTF-8`，
`launchArgs` 里显式指定过 `lcAll` 的仍然优先。`GetACP()` 回到 932，路径就对上了。

### 附带收获

`/sdcard/torii_file_trace` 这个开关值得长期留着：遇到「文件明明在、程序说找不到」，
开它跑一次就能看到程序实际在要哪个路径，比猜目录结构快得多。

### 版本

0.5.12（versionCode 92）。不需要重新导入或重新打补丁。
## 51. 2026-12-11：玩着突然闪退 —— 渲染线程 currentRenderer 为空

### 现场

logcat 里不是 wine 崩，是应用自己：

```
Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x3e8 in tid 29683 (Thread-44)
  #00 libgladiorenderer.so (GLTexture_getBound+48)
  #01 libgladiorenderer.so (GLRenderer_getCompressedTexImage+100)
  #02 libgladiorenderer.so (gd_handle_glGetCompressedTexImage+88)
  #03 libgladiorenderer.so
  #04 libc.so (__pthread_start)
```

同一天出现三次（03:30、03:31、15:04），栈完全一致。`fault addr 0x3e8` 是「NULL + 结构体偏移」。

### 原因

`gl_renderer.c` 里 `currentRenderer` 是 `thread_local`，全项目只有一处赋值，在
`gl_context.c` 的 `SET_CURRENT_RENDER_WINDOW` 分支里：

```c
if (glxContext && context->glxContext != glxContext) {
    ...
    currentRenderer = &glxContext->renderer;   // ← 藏在「context 变没变」的 if 里面
}
```

那个 if 判断的是**连接**上的 context 有没有换。同一条连接换到另一条线程处理时条件不成立，
新线程的 `currentRenderer` 保持 NULL，于是后面任何读 `clientState` 的 handler 都会踩空。
`GLTexture_getBound` 是最先碰它的，所以栈顶在那里。

### 修法

1. `currentRenderer = &glxContext->renderer;` 提到 if 外面，只要拿到 glxContext 就赋值；
   `destroyDisplayBuffer` / `eglMakeCurrent` / `resetFrameCount` 这些真正需要重建的留在 if 里
2. `requestHandlerThread` 的循环加兜底：`currentRenderer` 为空时，除
   `SET_CURRENT_RENDER_WINDOW` 外一律 `gl_send(context->clientRing, requestCode, NULL, 0)`
   然后 continue —— 注意发响应走的是 **clientRing**，收请求走 serverRing，别写反
3. `GLTexture_getBound` 自己再判一次 NULL

### 附带：音频侧另一个闪退

同一时期还有一次：

```
java.lang.IllegalArgumentException: newLimit > capacity: (7680 > 6144)
  at com.winlator.alsaserver.ALSARequestHandler.copySharedBuffer
```

guest 按自己的周期长度要数据，比共享段大。`copySharedBuffer` 改成按
`min(requestLength, sharedBuffer.capacity()-BUFFER_OFFSET, auxBuffer.capacity())` 截断，
长度为 0 时回一个「没有数据」的响应。

### 版本

0.5.13（versionCode 93），含 arm64 原生库重编。
## 52. 2026-12-11：闪退修好后变成「过场动画全黑」

### 现场

0.5.13 之后同一剧情点不再崩，但稳定黑屏。日志尾部：

```
Loaded  C:\windows\system32\quartz.dll
Loaded  C:\windows\system32\opengl32.dll
Loaded  C:\windows\system32\wined3d.dll
Loaded  C:\windows\system32\ddraw.dll
[BOX64] Error initializing native libEGL.so.1 (... No such file or directory)
err:wgl:egl_init Failed to load libEGL.so.1: Cannot dlopen("libEGL.so.1"/..., 102)
```

之后 6 分钟内没有任何新输出（日志 mtime 停在 15:21，进程仍在）。之前那一串
`dispatch_exception "#"` 全是 `DBG_PRINTEXCEPTION_C`（OutputDebugString），不是错误。

### 判断

游戏在剧情里插了 OP/过场，用 DirectShow（quartz）播；渲染器走 DDraw/wined3d → OpenGL。
`libEGL.so.1` 在整个运行时里根本不存在：

- `rootfs.tzst` 只有 `usr/lib/libGL.so.1 -> libGL.so.1.7.0`
- `gladio-1.1.tzst` 只带 `usr/lib/libGL.so.1.7.0`
- `virgl` / `zink` 组件同样只有 `libGL`
- `winegstreamer` 在这次会话里**没有**被加载 → 卡点在渲染器初始化，不是解码

所以视频路径一定初始化失败，引擎等一个永远不来的回调 → 全黑。

### 做法

临时开关 `/sdcard/torii_nomovie`：存在时给 `WINEDLLOVERRIDES` 追加
`quartz=d;amstream=d;mciqtz32=d`，让 DirectShow 直接不可用。引擎的 `CoCreateInstance`
失败后通常按「没有动画」处理直接跳过。

### 后续

真要播动画，得给 rootfs 补一份 EGL 实现（gladio 只实现了 GLX 那一侧），工作量大，
先按「跳过过场」处理。

### 版本

0.5.14（versionCode 94）。

## 53. 2026-12-12：过场动画闪退 —— 三层原因，最后一层是注册表默认值格式

### 问题

接 §52。	orii_nomovie 只是绕过，用户要求真正能播。逐层剥开后是**三个独立问题**：

1. **文件名**：ISO 9660 主记录只有 8.3 短名（WITCHPAR.MPG / WITCHPA2..9.MPG），
   而游戏 FilterGraph2_RenderFile("movie/WitchParade_OP.mpg") 要的是长名。
   日志：warn:quartz:get_media_type Failed to open file, error 2。
   文件名不对 → graph 里没有源 → 引擎问 GetNativeVideoSize 时拿到空对象 → 崩。
   真实长名从 setup.exe（Inno Setup）的安装清单里读出来：
   WitchParade_OP.mpg + WitchParade_ED_1st/2nd_{arisa,azuki,carol,sasya}.mpg。
   按字节数映射（最大的是 OP，两组各 4 个同大小），用 Os.symlink 补齐，不复制 1.8GB。

2. **解码器**：wine 自带 quartz 走 winegstreamer，而它的
   wg_format_from_caps 对 MPEG-1 直接回
   Unhandled caps video/mpeg, mpegversion=(int)1，媒体类型缺失，
   VMR 的逐行拷贝按错的 pitch 越界读：
   `   msvcrt!memcpy ← 1..4 quartz ← 5..8 winegstreamer `（BOX64_WINEDBG=1 拿到的回溯）。
   结论：wine 这条路解不了 MPEG-1，换 ddraw 后端无用。
   改用原生 quartz（wincomponents/directshow.tzst，Win7 的）——它自带
   MPEG-1 分离器 + 视频/音频解码器 + VMR。

3. **CLSID 注册**（真正的最后一层）：原生 quartz 换上去后，
   ` warn:ole:apartment_get_inproc_class_object class {7d8aa343-6e63-4663-be90-6b80f66540a3} not registered inproc `
   → CoCreateInstance 返回 NULL → 游戏不判空，反汇编 0x515112 处
   mov ecx,[eax]; call [ecx+0xc]（eax=0）直接崩。
   补注册时又踩到第二个坑：WineRegistryEditor.setStringValue(key, "@", v)
   写出的是 "@"="..."，而 wine 的**默认值必须是裸 @="..."**；
   带引号的 @ 会被当成「名为 @ 的普通值」，ole32 查不到默认值。
   所以前几轮「已经写进 system.reg 了却没生效」都是这个原因。

### 做法

- XServerDisplayActivity.fixMovieFileNames()：按字节数映射 8.3 → 长名，软链接补齐。
- XServerDisplayActivity.registerNativeVmrClasses()：把 {7d8aa343}、VMR7/VMR9、
  FilterGraph、File Source、AVI/MPEG 分离解码器等 CLSID 在两个注册表视图
  （Software\Classes\CLSID 与 ...\Wow6432Node\CLSID）里都指回 quartz.dll。
- XServerDisplayActivity.fixDefaultValueMarkers()：把刚写出的
  "@"= 修正成裸 @=（wine 默认值格式），否则注册等于没写。
- 注册目标改成 container.getRootDir()+"/.wine"（容器真实 prefix），
  不是 
ootFS.getRootDir()+"/home/xuser/.wine"。
- ToriiContainerProfile：directshow 默认置 1（原生 quartz），
  /sdcard/torii_dshow_builtin 可回退。
- orceWined3dSoftwareRenderer()：wined3d 后端默认 ulkan
  （真机验证「不闪退、剧情能推进」）；
o3d / gl 留作后路开关。
- 诊断：debug 模式加 BOX64_WINEDBG=1（放行 winedbg，能拿到带符号回溯）、
  +quartz,+strmbase,+wined3d,+ddraw；debug 时把容器 system.reg/user.reg
  复制到 Download/ 便于直接核对。

### 影响范围

XServerDisplayActivity、ToriiContainerProfile、FileUtils、WineUtils。
不影响包名、签名、数据迁移。

### 验证方式

真机（vivo V2338A）：
- FilterGraph2_RenderFile ... Returning 0，链路 6 个滤镜齐全
  （Reader / MPEG-I Stream Splitter / MPEG Video Decoder / MPEG Audio Decoder /
  Wave Audio Renderer / Video Mixing Renderer）。
- send_sample offset 0, size 3686400（1280×720 RGB32）持续送帧，进程不崩。
- 用户确认：剧情能继续推进。

### 未解决

画面仍是黑的。VMR 走 windowless，帧已经送到渲染器，
但在 wine 的 DDraw 上呈现不到游戏窗口（ulkan 与 
o3d 都试过）。
车下一步方向：给 VMR 一个能真正可见的呈现路径，或改回「wine 图 + 原生解码」
并解决 pitch 不一致（该组合目前会在 quartz 的拷贝循环里越界崩）。

### 版本

0.5.44（versionCode 124）。
## 54. 2026-12-14：加一条自定义 WINEDEBUG 通道，用来查「游戏启动即退」

**问题**：真机上 GACKOH（学☆王 -THE ROYAL SEVEN STARS-，BGI/Ethornell 1.535）点开就退，
黑一下就回游戏库。`torii_wine_debug` 的内置通道组合固定，想临时换
`+d3d` / `+process` / `+seh` 只能改代码重装一次，排这种「进程正常 ExitProcess 而非崩溃」
的问题时通道换来换去成本太高。

**做法**：新增开关 `/sdcard/torii_winedebug`，首行整行当作 `WINEDEBUG` 原样传给 wine，
优先级高于 `torii_wine_debug` / `torii_file_trace` / 设置里的通道，同时放行
`BOX64_WINEDBG=1`（崩溃时能拿到带符号回溯）。文件不存在或首行为空时行为不变。

**影响范围**：
- `XServerDisplayActivity`：新增 `customWineDebug` 字段、`readFirstLine()` 工具方法、
  `enableLogs` 判定和 `WINEDEBUG` 分支各加一条判断。
- 不影响 `torii_wine_debug` / `torii_file_trace` 原有语义，也不改用户设置。
- 用户可感知：无。纯诊断入口。

**验证方式**：
- `printf '+err,+warn,+file' > /sdcard/torii_winedebug`，启动任意游戏，
  `Download/torii-wine.log` 里只剩 file 通道，`+d3d` 换成 `+process` 立即生效。
- 删掉文件回到默认行为。

**这一轮查到的 GACKOH 结论**（留给下次接着查）：
- 进程不是崩溃，是 `LdrShutdownProcess`，即 `ExitProcess(0)`；没有 page fault、
  没有 unhandled exception、没有 MessageBox。
- `+win` 显示游戏窗口确实建出来了（896x640 的 surface，drawable 800x600），
  首帧也 flush 了，然后销毁窗口退出。
- 游戏只打开了 `sjis_ext.bin`、`system.arc`、`Gackoh`（16 字节 `0123456789ABCDEF`），
  **从没打开 `BGI.hvl`、`sysgrp.arc`、`data0*.arc`**；`+d3d` 全通道零输出，
  说明 `Direct3DCreate9` 一次都没被调用。
- `system.arc` 是 `PackFile` 格式，里面只有一条 `ipl._bp`（48 字节，`DSC FORMAT 1.00`）。
  卡点就在「读完 system.arc、解 ipl._bp 之后」到「加载 BGI.hvl」之间。
- 换 `dxwrapper=dxvk` / `dxwrapper=wined3d`（Vulkan → OpenGL）结果完全一致。
- **踩坑**：`C:\Galgame\GACKOH` 是 rootfs 里 `drive_c` 的真实副本，**不是** `/sdcard/Galgame`
  的软链。在 `/sdcard` 上 mv 掉 `winmm.dll` / `d3d9.dll` 对游戏毫无影响，
  白测了两轮。要改 rootfs 里的文件，adb 没有可写路径，只能走 `Z:` 从 wine 侧动。

**这一轮又排除的项 + 新拿到的实验通道**：
- `/sdcard/Galgame/GACKOH` 那份（含 UIF 补丁）在 rootfs 里有独立副本，adb 改不到；
  但 `winlator://launch?dir=/sdcard/Galgame/GACKOH&exe=Gackoh_lc.exe` 会把它挂成
  `W:` 盘再跑，于是能直接拿可写的 `/sdcard` 副本做对照实验。以后调「导入后只有某个
  DLL 要换」的场景都用这个口子，不用重新导入 3.8 GB。
- 在这个通道下把 `winmm.dll`、`d3d9.dll`、`sjis_ext.bin`、`uif_config.json`、
  `WenQuanYi_msgothic.otf` 全部挪走再跑：行为一模一样（仍然在 `system.arc` 之后退出），
  **UIF 汉化补丁不是原因**。
- 把 `system.arc` 也挪走再跑：一样。说明不是 `ipl._bp` 解不出来，而是更靠后的
  「加载 `BGI.hvl` / `sysprg.arc`」这一步没发生。
- `installer.arc`（`PackFile`，13 条）里只有 `launcher._bp` + `sys_laun_001..012`，
  是安装器脚本，不含运行时文件。运行时文件应在 `sysprg.arc`(264 KB) / `sysgrp.arc`(19.6 MB)，
  而这两个文件引擎从头到尾没打开过。
- 结论方向：这份「网盘汉化整合包」很可能本身就不是完整的运行时安装结果，
  或者 `Gackoh`（16 字节 `0123456789ABCDEF`）这个序列号占位符让引擎在加载虚拟机前放弃。
  下一步应先换一份原始安装版资源做对照，再决定要不要在 Torii 侧兜。

## 55. 2026-12-14：装好的游戏找不到 —— 自动发现 + 就地登记

**问题**：GACKOH（学☆王）是パッケージ版光盘，必须跑盘里的 `Setup.exe` 安装。但 BGI 的安装器
只认自己的默认路径，实测装进 `C:\Lump of Sugar\学☆王 - THE ROYAL SEVEN STARS` ——
不在 `C:\Galgame` 下，而 `ToriiLibrary.list()` 只扫容器 Desktop 的 `.desktop`，所以书架里
什么都不出现，用户看到的是「装完了却没了」。

同时 `menu_item_send_to_desktop` 这个菜单项从 Winlator 继承过来一直是死入口：
XML 里有、`setVisible(false)` 硬藏、`switch` 里没有分支。

**做法**：
1. `ToriiLibrary.registerAt(container, dir, name, exeRel, icon)` —— 新增，把容器里**任意位置**
   的目录就地登记成游戏，`exeDos` 用 `WineUtils.unixToDOSPath` 现算，不要求目录名等于游戏名。
   原来的 `register()` 改成算好 `exeDos` 后委托给新抽出的 `writeShortcut()`，行为不变。
2. `ToriiLibrary.autoDiscover(container)` —— 新增。扫 C 盘**一层**：跳过系统目录
   （`windows`/`program files`/`users`/`programdata`… 见 `ROOT_DIR_SKIP`）、跳过 `C:\Galgame`、
   跳过已登记的，用现成的 `findExeCandidates` 挑主程序，主程序 `< 200 KB` 的不算
   （挡掉配置工具）。安装器常套一层厂商目录且只有一个子目录，这种情况下沉一层，取名更准。
3. `ToriiHomeFragment.reload()` 在后台 executor 里跑 `autoDiscover`，有新增才重建列表并
   toast「发现 N 个新装好的游戏」；`discoverRunning` 防重入，避免刷新频繁时重复扫描。
4. `ContainerFileManagerFragment`：把死入口接上，改名 `menu_item_add_to_library`（「加入游戏库」），
   只在目录上显示，点了调 `registerAt`。手动兜底，自动发现漏了也能自己加。

**影响范围**：
- `ToriiLibrary`（新增 2 个方法 + 1 个私有 helper + 2 张常量表）
- `ToriiHomeFragment`（reload 里加后台发现）
- `ContainerFileManagerFragment`（菜单项 + `addToLibrary`）
- `strings.xml`：删 `send_to_desktop`，新增 `torii_add_to_library` /
  `torii_add_to_library_done` / `torii_add_to_library_failed` /
  `torii_add_to_library_no_exe` / `torii_discover_added`
- `file_manager_popup_menu.xml`：菜单项 id 换成 `menu_item_add_to_library`
- 不改 `C:\Galgame` 的既有约定，也不动用户文件；误判最多多一个可删的快捷方式。

**验证方式**：
- 真机 GACKOH 装在 `C:\Lump of Sugar\…`，打开 Torii 首页应弹「发现 1 个新装好的游戏」，
  书架出现该条目。
- 容器文件管理器里长按任意含 exe 的目录 → 「加入游戏库」→ 出现 toast，书架同步。
- 回归：`C:\Galgame` 下原有游戏列表不变（`autoDiscover` 先判 `.desktop` 是否已存在）。

**补丁（同日）：「启动文件」对话框选不到 Setup.exe**

用户反馈：光盘版游戏必须跑盘里的 `Setup.exe`，但 Torii 的「启动文件」选择器里没有它，
而这是用户改启动项的唯一入口，等于光盘版装不了。

原因：`findExeCandidates` 用 `EXE_BLACKLIST` 无条件过滤，把 `setup`/`install`/`uninst`
一起挡了。这份黑名单的本意是「自动推荐主程序时别把安装器当游戏」，但手动挑选时不该生效。

做法：`findExeCandidates` 加三参重载 `includeInstallers`，`collectExe` 跟着加参数；
两参版本保持 false，所以 `autoDiscover`、`addToLibrary`、`ToriiImporter.scanDirectory`
行为完全不变。只有 `ToriiHomeFragment.pickLaunchExe` 传 true。
排序里新增一条 `isInstallProgram` 规则：安装/维护程序永远排最后，
所以默认选中项仍是主程序，不会因为多了几个安装器而点错。

影响范围：`ToriiLibrary`（一个重载 + 一条排序规则）、`ToriiHomeFragment.pickLaunchExe`。
验证：`GACKOH` 条目点「启动文件」应能同时看到 `Gackoh.exe` / `Gackoh_lc.exe` /
`BGIForInstalling.exe` / `BHVC.exe` / `Setup.exe` / `UnInstaller.exe` /
`UpdaterForGackoh100.exe`，其中安装器在末尾。

**修 BUG（同日）：自动登记出来的游戏提示「找不到游戏目录」，补丁也打不上**

用户连着第三次反馈：新装好的游戏点启动弹「找不到游戏目录」，打补丁也报 no target。

原因：上一节的 `registerAt` 虽然把 `.desktop` 的 `Exec` 写成了真实路径
（`C:\Lump of Sugar\学☆王 - …\Gackoh.exe`），但 `ToriiGame.dir()` 一直硬编码
`ToriiLibrary.gameDir(container, title)`，也就是 `C:\Galgame\<title>`。
那个目录当然不存在 → `isAvailable()` 假 → `launchGame` 直接弹「目录没了」，
`startPatchFromTree` / `startPatchFromZip` 也走同一个 `dir()`，于是补丁同样报 no target。
一条 bug，三个症状。

做法：
1. `ToriiGame.dir()` 改成优先按 `.desktop` 里 `Exec` 记录的 DOS 路径反推目录
   （新增私有 `recordedDir()`，用 `WineUtils.dosToUnixPath` 转回宿主路径）。
   反推不出来才回退老的 `gameDir(container, title)`，所以 `C:\Galgame` 下的老条目行为不变。
2. 四个跟着 `dir()` 走的地方一起修，否则改完启动还是错的：
   - `setLaunchExe`：改 `registerAt(game.dir(), …)`。原来走 `register`，用户一换启动文件
     就把 `Exec` 改回 `C:\Galgame\<title>`，等于又把条目弄坏。
   - `setCustomCover`：同上。
   - `remove(deleteFiles=true)`：删 `game.dir()`，原来按 title 拼会删不到东西。
   - `rename`：目录在 `C:\Galgame` 下才搬目录；装在库外的只改显示名，
     不动用户的安装位置，改名后按新名字重新 `registerAt` 指向原目录。

影响范围：`ToriiGame`（`dir()` + import WineUtils）、`ToriiLibrary`（四个方法）。
不需要重新登记已有条目 —— `.desktop` 里早就有正确路径，装上就生效。

验证：
- 点「学☆王 - THE R…」应能直接进游戏，不再弹「找不到游戏目录」。
- 该条目上打补丁（zip / 文件夹）应能写进 `C:\Lump of Sugar\学☆王 - …`。
- 回归：`C:\Galgame` 下的老游戏启动、改名、换启动文件、换封面、删除文件都照旧。

**修 BUG（同日）：自动发现把厂商目录也登记成了一条游戏**

用户导入第二部作品（学☆王 FD）后，书架除了两个作品还多出一条 `Lump of Sugar`（指向厂商目录）。

原因：上一节的 `autoDiscover` 用的是「只有唯一子目录才下沉一层」。
`C:\Lump of Sugar` 原来只有一个作品目录，下沉正确；装上第二部作品后子目录变成两个，
条件不成立 → 直接把 `C:\Lump of Sugar` 当游戏登记，成了干扰项。

做法：重写为 `discoverUnder` ——
1. 先扫直接子目录，每个含合格主程序的子目录各自登记（作品目录才是要的）；
2. 只要子目录里出现过游戏（`foundInChildren > 0`），**就不再登记父目录**，即使那些子目录
   已经登记过（这条单独计数，避免「子目录已存在 → 父目录顶上」的老问题）；
3. 子目录里一个游戏都没有时，才把 dir 自己当游戏目录（`C:\SomeGame\game.exe` 这种直接放的）。

影响范围：`ToriiLibrary.autoDiscover`（拆成 `discoverUnder` / `pickMainExe` / `registerIfNew`）。
已经生成的 `Lump of Sugar` 那条快捷方式不会自动消失，需要用户长按移除一次 ——
注意移除时**不要勾选「同时删除文件」**，那条指向的是厂商目录，勾了会连两作品一起删。

**修 BUG（同日）：选好封面后换一次启动文件，封面消失**

用户报告：给游戏选好封面 → 把启动项从 A.exe 换成 B.exe → 退出回书架，封面变空白。

原因：`writeShortcut` 最后会把 `iconFile` 复制进容器的 `icons/64/`。
`setLaunchExe` / `setCustomCover` 传的 `game.iconFile` **本来就来自那个目录**，
于是源和目标是同一个文件；`FileUtils.copy` 不判同路径，先截断目标再读源，
结果图标被写成 0 字节，封面没了。

做法：目标与源相同（`getAbsoluteFile()` 相等）时跳过复制。
已经被清空的封面需要用户重新选一次 —— 图标文件已经没了，找不回来。

影响范围：`ToriiLibrary.writeShortcut` 一处。
验证：选封面 → 换启动 exe → 返回书架，封面仍在（0.5.47）。

## 56. 2026-12-14：全仓库轻量化 —— 清死代码、未引用资源、重复实现

**问题**：0.5.45~0.5.47 连着修 bug，攒下一批没人调用的方法和未引用资源。
lint 长期挂着 29 条 `UnusedResources`，AGENTS.md 要求这类告警清零。

**做法**

资源（lint 的 29 条全清，复验 `UnusedResources` = 0）：
- 删 `values/ic_launcher_background.xml`：它定义的是 color，而 adaptive icon 引用的是同名的
  **drawable**，color 那份没人用。
- 删 6 个 `ic_launcher_round`（5 张 png + 一个 adaptive xml）：Manifest 只写了 `android:icon`，
  没有 `roundIcon`。
- 删 `AppThemeFullscreenLight`：Manifest 只用 `AppThemeDark` / `AppThemeFullscreenDark`。
- 删 25 个未被引用的字符串（`direct3d` / `directsound` / `box64_env_var_help__*` 等 Box64
  设置页残留，以及上一版改名后遗留的 `send_to_desktop`），四个语言目录合计 53 个条目。

代码（未调用的方法，逐个在 `app/src/main` 全目录 grep 过）：
- `ToriiGame.size()` / `setSize()` / 字段 `cachedSize` —— 从未读写，`size()` 恒返回 -1。
- `ToriiContainerProfile.onboardingHint()`、`ToriiExporter.exportToDirectory()`（连同它专属的
  `copyTree(File,...)`）、`ToriiImporter.deleteGameFiles()`、`ToriiLibrary.rename()`、
  `ToriiIso.isJoliet()` 实例方法、`ContainerFileManagerFragment(int)` 单参构造、
  `XServerDisplayActivity.getRootFs()` / `getDXWrapper()` / `getWinComponents()`
  （三个 setter 保留，`Win32AppWorkarounds` 还在调）。
- `ToriiHomeFragment`：删从未读写的 `pendingScan`、`pendingContainers`；去掉两处
  `target == null ||`（`ToriiGame.dir()` 恒非 null，那半条件永远为假）。
- `XServerDisplayActivity`：删未使用的 `import android.app.Activity`；修一个 `;;`；
  三处重复的视频后缀判断抽成 `isMovieFile(String)`。
- `ToriiPatcher`：`{ onlyDir = null; hasFile = true; break; }` 里赋值后立刻 break，去掉赋值。
- `ToriiIsoInstaller`：ISO 被 `open()` 了两次，合并成一次（省一次目录树解析）。
- `ToriiLibrary.writeShortcut`：`cleanupName(name);` 返回值被丢掉，等于没清理 —— 改成写回。
- `XServerDisplayActivity.readFirstLine`：原先自己开 `BufferedReader`/`InputStreamReader`，
  改为复用 `FileUtils.readString`，少 5 个 import。
- `ToriiHomeFragment.reload`：两处「清空+重填+推给界面」抽成 `applyGames()`。

**影响范围**：11 个 Java 文件、6 个资源文件、4 个语言 `strings.xml`。
净减约 130 行代码 + 约 130 行资源，APK 少 6 张图标。

**验证**：
- `assembleRelease -PtoriiCodeOnly` 通过。
- `lintRelease` 的 `UnusedResources`：29 → **0**（剩余 268 error / 445 warning 是
  `MissingSuperCall` 一类的历史基线，本次未新增）。
- 真机回归项：游戏库、启动、补丁、封面、文件管理器「加入游戏库」。

**评估过但没做的**（风险大于收益，留给后续）：
- `ToriiExporter.Counter` 与 `ToriiImporter.CopyCounter` 合并 —— 会动到两条复制管线的取消语义。
- `ToriiPatcher.mergeInto` 与 `ToriiIsoInstaller.mergeInto` 合并 —— 「搬」与「拷」语义不同。
- `ToriiImporter.sanitize` / `ToriiLibrary.cleanupName` / `setCustomCover` 内联的
  `replaceAll("[^A-Za-z0-9_-]","_")` 三份文件名清理 —— 一份替换成 `_`、一份直接清空，
  合并会改变已存在目录的名字。
- 封面落盘管线（`ToriiHomeFragment.applyCover` vs `GameLibraryFacade.installCover`）。
- 四处硬写的 `aspectRatio(3f / 4f)` 改引用 `SHELF_COVER_ASPECT_RATIO` —— 纯 Compose 改动，单独做更安全。
- `updateProgress` 的 `title` 形参未用 —— 删掉会让 4 个调用点的 `title` 变量变死，需连带清理。

**改（同日）：「启动文件」选择器改为列举目录树里全部 exe**

用户反馈：手动挑启动文件时应该能看到所有 exe，不要过滤。

原来 `pickLaunchExe` 用的是 `findExeCandidates` 那套「自动推荐主程序」的口径，它有三层过滤：
`EXE_BLACKLIST` 黑名单、跳过 `data` / `system` / `save` 这类资源目录、只递归一层。
上一版只放开了黑名单那一层（`includeInstallers=true`），另外两层还在，
所以埋在 `data\` 这类目录里的 exe 依然选不到。

做法：
- 新增 `ToriiLibrary.findAllExe(File root)`：全树递归（深度上限 4 层，跳过隐藏目录和符号链接），
  除了 `.exe` 后缀之外**不做任何过滤**；安装/维护类仍排在最后，但不再隐藏。
- `ToriiHomeFragment.pickLaunchExe` 改用它。
- 三参数的 `findExeCandidates(dir, hint, includeInstallers)` 因此失去唯一调用者，
  连同 `isInstallProgram` 和排序里那条「安装器沉底」规则一起删掉 ——
  自动推荐那条路（`autoDiscover` / `addToLibrary` / `ToriiImporter.scanDirectory`）
  本来就走两参版本，行为不变。

影响范围：`ToriiLibrary`（新增 2 个方法，删 1 个重载 + 1 个 helper）、`ToriiHomeFragment.pickLaunchExe`。
选择对话框本来就显示相对路径，所以 `DirectX9\dxsetup.exe` 不会和根目录的同名文件混淆。

验证：对 `GACKOH` 这类安装盘点「启动文件」，应同时列出根目录的 `Gackoh.exe` / `Gackoh_lc.exe`、
`Setup.exe` / `UnInstaller.exe` / `UpdaterForGackoh100.exe`，以及 `DirectX9\dxsetup.exe`。

## 57. 2026-12-14：椎名里緒（電脳戦線）引擎的免安装登记

**问题**：《魔法王牌》（ソーサリージョーカーズ，3rdEye / 電脳戦線 v2.50）整份目录拷进容器后，
点开只弹一个日文框「エラー:インストールが正しく行われていません」然后退出。
不是 Torii 的报错，是引擎在启动早期自己检查安装状态。

**定位**
- `RIO.INI` 第一行 `[電脳戦線 v2.50]`，第二行 `Reg=software\3rdEye\<日文标题>` ——
  引擎按这个键去 HKCU 找安装记录。
- 目录里只有 `SETUP.INI` 没有 `SETUP.exe`，说明这是「装好之后整份拷出来」的目录，
  注册表项没跟着走。免DVD补丁备份里那个 `jokersReg.bat` 干的就是写这几条值。
- `regedit /s` 和 `cmd /c` 走 `winlator://launch` 都传不进参数（`wine explorer` 不转发
  额外参数给目标程序），所以只能由 Torii 自己写。

**做法**：`XServerDisplayActivity.registerShiinaRioInstall()`
- 在 `setupWineSystemFiles()` 里、dump 注册表之前调用。
- 从本次启动的 exe 目录找 `RIO.INI`（`exec_path` 与快捷方式两条路都认），读出 `Reg=` 行，
  按 **Shift-JIS** 解码 —— 这个 INI 是 SJIS 的，按 UTF-8 读会把日文键名解成乱码，
  写进注册表等于没写（第一版就踩了这个坑）。
- 写 `HKCU\Software\3rdEye\<标题>` 的 `InstMode`(binary 0) / `InstPath`(目录+`\`) /
  `DataPath`(目录+`savedata\`)。已有 `InstPath` 的键原样跳过，不覆盖真实安装位置。
- 读不到 `RIO.INI` 直接返回，对其它引擎零影响。

**影响范围**：`XServerDisplayActivity`（新增 2 个私有方法 + 1 处调用）。

**验证与现状**
- 写入确认生效：开 `torii_wine_debug` 后 dump 出的 `user.reg` 里有
  `[software\3rdEye\ソーサリージョーカーズ]`，`InstPath` / `DataPath` / `InstMode` 都对。
- **但游戏仍然弹同一个框** —— 说明它检查的不止这三个值，或者还要求 `SETUP.exe`
  装出来的别的痕迹。目录里没有 `SETUP.exe`，用户没法在本机补装。
- 免DVD crack `SJS_un.EXE` 能跳过安装检查（进到「椎名里緒 v2.50」窗口），
  但报 `Script Error,(GetVar)` —— 2015 年的 crack 与 2025 年的 1.02 修正数据不匹配。
- **下一步**：需要原始 ISO 跑一次 `SETUP.exe`（和学☆王同一条路），
  或者找配套 1.02 的免DVD补丁。这一步 Torii 兜不住，因为缺的是安装期才生成的东西。

**追查（同日）：魔法王牌的根因 —— 加壳 exe 在 wine 的 wow64 下解包失败**

用户指出「同样的目录在 PC 上双击 魔法王牌.exe 就能跑」，于是把 PC 与容器逐项对齐后继续查。
结论：**不是注册表，也不是汉化补丁，是 `SJS.EXE` 这个加壳主程序在 wine 的 experimental wow64 下
自解包失败。**

**证据链**
1. `warn:module:alloc_module disabling no-exec because of L"SJS.EXE"` —— wine 检测到该 exe 需要
   在数据段执行代码（旧式加壳的典型特征），被迫关掉 NX。同一行出现两次。
2. `SJS.EXE` 的明文字符串里搜不到 `Script Error` / `GetVar` —— 这些串被壳加密了。
3. 运行日志里 `NtReadFile = SUCCESS (1110016)` —— 整个 exe 被一次性读进内存自解压。
4. 之后脚本引擎报 `Script Error,(GetVar)`；经由 `魔法王牌.exe` 拉起时则报
   「インストールが正しく行われていません」（这个文案是误导，它走的是同一段初始化失败分支）。

**逐项排除（都实测过，别重复踩）**
- 注册表：按 PC 上唯一那条 `HKCU\Software\3rdEye\【未来視汉化组】魔法王牌` 1:1 写入
  （键名取 exe 的 PE `ProductName`、`InstMode` 1 字节、`InstPath` 不带尾斜杠、`DataPath` 带
  `savedata_cn`），dump 验证一致 —— 写入成功，`SJS.EXE` 确实不再报安装缺失。
- 数据文件：`RIO.INI`、`SJS.BIN`、`SJS.EXE` 的 MD5 与 PC 完全相同。
- 系统存档：补了 `savedata_cn/sjs_save.bin`（144 KB）与 `savedata/sjs_save.bin`，无变化。
- 数据版本：把 4 个 `.WAR` 换回 `原版备份/` 的 2015 版，无变化。
- 汉化 DLL：`sjs.dll` 以 native 加载成功；`sjs.pk2` 被成功打开 —— Detours hook 是生效的。
- `RIO.INI` 编码：SJIS 版读 445 次、UTF-8 版读 437 次，基本一样 —— 反复读是引擎的正常行为
  （每查一项配置读一次），不是死循环。第一版判断这里错了。
- `dinput.dll`：rootfs 的 `i386-windows` / `x86_64-windows` 里都在，不是缺 DLL。

**为什么 PC 能跑**：Windows 的 DEP 允许旧壳在数据段执行解包后的代码，wine 的 wow64 路径
对这类「自解压 + 运行时重定位」处理不完整，解包出来的代码初始化脚本虚拟机时出错。

**下一步候选**（未做）
- 解 `官方修正补丁备份/V1.02/SJS_UPDATE_102.exe`（90 MB）看里面有没有未加壳的 `SJS.EXE`。
- 换 wine 版本 / 关掉 `+wow64` 用传统 32 位路径跑。

**试（同日）：换 wine / box64 版本对魔法王牌无效**

用户要求试换 wine 版本。先摸清现状：

- Torii 只打包了 **Wine 10.10** 一套（`WineInfo.MAIN_WINE_VERSION = "10.10"`）。
- runtime 的 `opt/wine/lib/wine/` 只有 `i386-windows` / `x86_64-unix` / `x86_64-windows`，
  **没有 `i386-unix`** —— 即纯 new wow64，无法退回传统 32 位路径。
- `container.wineVersion` 字段是有的（`Container` 里读写，`WineInfo` 的 pattern 也认
  `wine-<ver>` / `proton-<ver>`），架构上支持按容器选版本，但**没有第二套 runtime 可装**，
  本机也没有可用的下载源（GitHub 直连和代理都失败）。

唯一能在不改包的前提下切换的是 box64（`overrides` 里 `box64Version` 可传，包里带
0.3.6 / 0.3.8 / 0.4.2 / 0.4.5 四个）。逐个试 `SJS.EXE`：

| box64 | 结果 |
|---|---|
| 0.4.5（默认） | `Script Error,(GetVar)` |
| 0.3.8 | `Script Error,(GetVar)` |
| 0.4.2 | X 会话直接退出（更糟） |
| 0.3.6 | X 会话直接退出（更糟） |

结论：box64 版本不是这个游戏的关键变量。要真正换 wine，得引入带 `i386-unix` 的旧版
runtime，并且让 `RuntimePack` 支持并存 —— 不是改配置能完成的。

**试（同日）：box64 强内存模型开关对加壳 exe 无效**

假设：老壳解包后要执行自己刚写进去的代码，属于 self-modifying code；box64 默认
`BOX64_DYNAREC_STRONGMEM=0` 不保证翻译缓存失效，可能跳到旧翻译上。逐个试：

| envVars | 结果 |
|---|---|
| `BOX64_DYNAREC_STRONGMEM=1` | X 会话直接退出（连报错框都没出） |
| `BOX64_DYNAREC_STRONGMEM=1;BOX64_DYNAREC_BIGBLOCK=0` | 同上 |
| `BOX64_DYNAREC_STRONGMEM=2;BOX64_DYNAREC_SAFEFLAGS=2` | 同上 |

比默认（`Script Error,(GetVar)`）更糟 —— 说明问题不在翻译缓存，而在更下面一层：
**wine 的 new wow64 本身**。32 位 PE 跑在 64 位进程里，老壳那套「VirtualAlloc 拿低地址 →
解包 → 数据段改名成可执行 → 跳过去」的路径在 64 位宿主上要走 mmap + 保护标志转换，
这条路上出问题，box64 的开关管不着。

对照：Windows 的 WoW64 是**真 32 位**（32 位进程 / 32 位地址空间），老壳在那里是家常便饭；
Win11 还额外有 AppCompat 数据库会自动给老程序套 DEP/ASLR 的 shim。wine 两者都没有。

## 58. 2026-12-15：兼容性重构 P0+P1 —— 多 wine 版本 + 引擎识别与兼容档案

**背景**：前几轮发现单靠 Wine 10.10（new wow64）吃不下老 32 位 Galgame（魔法王牌的自解包
失败），且不同引擎/游戏需要不同启动前准备。按调研（Tyranor Next 多引擎路线、Winlator
多版运行时、社区每游戏配置）先落地 P0/P1，完整路线与参考写在 `docs/COMPATIBILITY.md`。

**P1 引擎识别 + 兼容档案**
- 新增 `ToriiEngineDetector`：按目录特征识别引擎（ShiinaRio、BGI/Ethornell、Siglus、
  RealLive/AVG32、System35/4/SystemNNN、FVP、CMVS、UK2、Artemis、CatSystem2、YU-RIS、
  Kirikiri、ONScripter、Tyrano、Ren'Py、RPG Maker、VN、Godot4、Ruffle，认不出回退 PC）。
  结果缓存在 `.desktop` 的 `toriiEngine` 字段；老条目在 `ToriiHomeFragment.reload()`
  后台 `backfill()`；登记时写一次。
- 新增 `ToriiCompat`：引擎默认配置表。`preferLegacyWine(engine)` 让老引擎优先选择
  `installed-wine` 里主版本 < 10 的最高版本；`needsShiinaRioRegistry` / `needsBgiMovieNames`
  把原本无条件的启动前准备按引擎分流；`resolveWineVersion` 顺序为
  **单游戏 toriiWine > 引擎推荐 > 容器默认**。
- `ToriiGame` 增加 `engine` / `engineTagged` / `wineOverride`；`toScanGame` 使用真实引擎
  （原来固定 PC），书架引擎名牌与筛选随之生效。
- `ToriiLibrary.writeShortcut` 现在保留 `.desktop` 已有扩展字段（toriiPlayed、toriiEngine、
  toriiWine 等）。此前换启动文件/换封面会重写文件并丢掉它们。

**P0 多 wine 版本**
- 新增 `ToriiWineManager`：扫 `/sdcard/Torii/wine/` 里的 `wine-*.tzst` / `proton-*.tzst`
  （也认 `.tar.zst`），后台解到 `opt/installed-wine/<标识>/`。解压后递归找含 `bin/wine`
  或 `lib/wine` 的那层作为 wine 根，兼容 `opt/wine/...` 整包与 `bin/` 直出两种布局。
- `XServerDisplayActivity` 启动时按 `ToriiCompat.resolveWineVersion` 选 wine 并
  `rootFS.setWinePath()`；不改容器持久 `wineVersion`，所以是每游戏覆盖、互不影响。
- UI：游戏操作抽屉新增「启动环境」条目，显示 `引擎 · wine`；点开选择「自动」/内置 wine/
  已导入 wine，写 `.desktop` 的 `toriiWine`。

**测试材料**：Winlator 7.1 的 imagefs 里 `/opt/wine` 是 Wine 9.2 且**带 i386-unix**
（Winlator 8/10/11 已是 new wow64，只有 i386-windows + x86_64-unix）。已把它打成
`wine-9.2.tzst` 投放 `/sdcard/Torii/wine/` 做实测。

**影响范围**：新增 `ToriiEngineDetector`、`ToriiCompat`、`ToriiWineManager`；
修改 `ToriiLibrary`、`ToriiGame`、`ToriiScanGame.kt`、`ToriiHomeFragment`、
`ToriiLibraryScreen.kt`、`XServerDisplayActivity`、两份 strings.xml；新增 `docs/COMPATIBILITY.md`。

**验证**：`assembleRelease -PtoriiCodeOnly` 通过（APK 16,391,853 B）。
**设备实测待完成**：adb 设备离线（10CE4K03N400193 not found），装上后需要确认：
1. `/sdcard/Torii/wine/wine-9.2.tzst` 被后台导入，日志有 `ToriiWine: imported wine pack`；
2. 游戏抽屉出现「启动环境」，引擎显示非 PC（如 BGI/SHIINA/PC 等）；
3. 魔法王牌（识别为 SHIINA）自动选 wine-9.2，观察能否越过 `Script Error,(GetVar)`。

## 59. 2026-12-16：双指缩放画面 + 魔法王牌能进游戏了

**双指缩放（新功能，显示层）**
- `GLRenderer`：显示缩放从「锚点」改成「焦点」——`pinchZoom` + `pinchFocusX/Y`（X 屏幕里显示在画面中心的那一点），
  `setPinchZoom(zoom, fx, fy)` 夹在 1–4× 且焦点不越出屏幕，zoom≤1 即复位；`drawFrame` 里以焦点为轴放大。
- `TouchpadViewV4`：两指间距变化 ≥6% 判为捏合（以两指中点为锚，缩放前后中点下的画面不动）；
  放大后两指拖动 = 平移画面；放大期间两指上下滑不再当滚轮（缩回 1× 恢复）。
  `updateXform` 末尾追加显示缩放的逆变换（满足 `screen→未缩放坐标→/zoom+焦点`），放大后触点仍落在正确的 X 坐标。
- 触摸说明（`touchpad_help_dialog.xml`）加「缩放画面」一条。
- 说明：仓库里原本的 `pinchZoom/pinchAnchor/pinchZoomEnabled` 是没人调用、没接手势的半成品，这次接通并改成焦点模型。

**魔法王牌（椎名里緒 / 電脳戦線）**
- 进不去的根因（仅在手机 ARM/box64 环境）：pk2 命中的资源正常；pk2 没命中、回原引擎从
  `SJS_D.WAR`/`SJS_D2.WAR` 兜底读的那批资源读出来是坏的 → 保护器重定位（`0x444543`）与 OGV 解码（`0x48F438`）两个崩溃。
  同一份数据在 x86 Wine（WSL）上完全正常 → 不是 Wine 主线、不是 WAR 版本。
- 绕过：把 72 条缺失资源按 `sjs.pk2` 格式补齐（242 → 314 条，zstd 帧 + 索引尾），sjs.dll 的 PkPackage 直接命中、
  不再走兜底（WSL 验证兜底加载 67 次 → 0 次，到标题）。`ToriiCompat` 启动时若 `/sdcard/Download/sjs.pk2.new` 存在则覆盖游戏目录的 `sjs.pk2`。
- 兼容垫片：`ensureVirtualMemoryShim` 在启动 ShiinaRio 游戏前部署 dinput.dll 垫片（放行 VirtualAlloc、GlobalMemoryStatus 直通，
  `/sdcard/torii_vmem_cfg.txt` 控制）。
- `registerShiinaRioInstall` 顺带把引擎的全屏标记 `gbFullScreenFlag`/`gbFullWindow` 归 0、窗口尺寸写成当前屏幕：
  本作自己的全屏（Alt+Enter / 注册表标记）在 Wine 与 Win10 上都会黑屏或画面不缩放，保持窗口模式交给双指缩放。
- 全屏尝试按键补齐：Alt+Enter / F11 / Alt+F / Ctrl+F / Ctrl+Enter / F12 / Alt+Space→X，侧栏「全屏」按钮改成扫完整列表再兜底最大化。启动时不再自动发这串键（``auto_fullscreen`` 默认改 ``false``）：本作收到 Alt+Enter 会切进引擎自己的全屏并卡住/黑屏，要全屏用侧栏按钮或双指缩放。

**影响范围**：`GLRenderer`、`TouchpadViewV4`、`XServerDisplayActivity`、`ToriiCompat`、
`res/layout/touchpad_help_dialog.xml`、两份 strings.xml；新增 `docs/release/v0.5.49.md`。

**验证**：`assembleRelease -PtoriiCodeOnly` 通过；手机上装 0.5.49：魔法王牌进到标题画面（`pk2 patched 74607960`）、
兜底加载 0 次、`gbFullScreenFlag=0` 窗口模式正常。

## 60. 2026-12-16：魔法王牌点 START 报 @SPStart / 脚本 VM 崩溃（box64 x87 单精度缓存）

**问题**：魔法王牌能进标题，但点 START 先报 `Task No.1 ... Command : @SPStart`，修掉解码后又
在脚本 VM 的 `0x42219c`（表达式 `_S222-4`）处崩溃。同一份游戏在 x86 Wine（WSL）正常，只在
手机 ARM / box64 上出问题。

**根因（x86 仿真验证）**：Torii 默认容器配置 `box64Preset=PERFORMANCE`，其中
`BOX64_DYNAREC_X87DOUBLE=0`。此时 box64 dynarec 的 x87 寄存器缓存会在基本块边界/合流点把仍
活跃的 ST0 做 `FCVT S8, D8` 转成 float32，导致表达式求值器里所有经 x87 转换的 32 位指针/整数
（>2^24）丢低位：
- `_S222=0x7f850004` → `0x7f850000`，`_S222-4` 变成 `0x7f84fffc` 越界；
- 变量读取既走 `fild qword`（`0x401ac8`/`0x401af8`、`0x408173`）也走 `fild dword`
  （`0x401b09` 的 `i` 后缀），两条路径都会被舍入；
- WAR 解码脚本的 seed 同样被舍入，算出的密钥错误，触发 `@SPStart`。

不是 `fild` 指令宽度专属 bug，单纯 `X87DOUBLE=0` 下的 x87 缓存精度问题；设
`BOX64_DYNAREC_X87DOUBLE=1` 后 qword/dword 路径均与原生 x86 一致。

**做法**：
- 在 `XServerDisplayActivity` 启动所有游戏时统一强制
  `envVars.put("BOX64_DYNAREC_X87DOUBLE", "1")`（最初只写在 `EngineType.SHIINARIO` 分支，
  后按用户要求全局化：各老引擎的 x87 指针/整数精度问题同源，box64 的 CONSERVATIVE/
  INTERMEDIATE/STABILITY 预设本来就设 1，只有 PERFORMANCE 为性能设 0；全局化代价只是
  x87 密集代码略慢，无兼容性副作用）。`GuestProgramLauncherComponent` 会先写入 box64
  预设环境，再 `putAll` Activity 的 envVars，因此能稳定覆盖 PERFORMANCE 预设；
  不改容器配置/用户数据，所有游戏生效。
- `vmem_dinput.c` 保持内存探测兼容垫片，不加入针对求值器的临时跳板补丁；顺带把
  `load_cfg()` 默认 `cfg_mode` 从 0（拦截大部分 VirtualAlloc）改为 1（放行），与文档里
  「放行 VirtualAlloc + GlobalMemoryStatus 直通」一致，避免没有 `/sdcard/torii_vmem_cfg.txt`
  时游戏弹 `Memory allocate error(1) : 検=580`；补回 i686 clang-cl 需要的
  `fixup_log_c`/`g_fx_tramp` 汇编符号别名以便从源码重编 `dinput.dll`（210KB → 17.5KB）。
- 新增 `.local-device/emu/` x86 仿真脚本（WSL `qemu-aarch64` 运行仓库自带 ARM64 box64 +
  SJS 镜像/真实求值器机器码，说明见 `.local-device/ARM_EMU_NOTES.md`），用于在没有真机时
  复现/验证 box64 精度问题。

**影响范围**：`XServerDisplayActivity.java`、`assets/torii_vmem/vmem_dinput.c`、
`assets/torii_vmem/dinput.dll`。

**验证方式**：仿真环境确认 `PERFORMANCE`/`X87DOUBLE=0` 下 `_S222-4` 复现 `0x7f84fffc`，
`PERFORMANCE + X87DOUBLE=1`（即使保留 `FASTROUND=1`）下 qword/dword 表达式都得到精确
`0x7f850000`；`assembleRelease -PtoriiCodeOnly` 构建通过。真机（vivo PD2338，Android 16，
arm64）`adb install -r` 覆盖安装、不清数据：启动魔法王牌进标题，点 START 不再报 `@SPStart`，
进入开场场景并连续点击台词正常推进，无崩溃（截图 `.local-device/final_start3.png`、
`play1..4.png`）。重编垫片并改为默认放行后，删除 `/sdcard/torii_vmem_cfg.txt` 复测：
不再出现 `Memory allocate error(1)`，直接点 START 进入开场并继续点击推进（截图
`.local-device/final_nocfg.png`、`play_nocfg.png`），确认零配置可用。随后把 `X87DOUBLE=1`
从 ShiinaRio 分支提升为所有游戏全局启动配置，重装 APK 复测魔法王牌仍正常点 START 进开场
（截图 `.local-device/final_global.png`）。

## 61. 2026-12-16：轻量化第一批：清理未接入书本 UI、死代码与反向依赖（前端不变、调试保留）

**问题**：审查发现约 7 千多行未接入的 Tyranor 书本 UI / 过渡兼容死代码，`core` 反向依赖 `ui`、
`theme` 反向依赖 `ui.common`，还有多处重复的 `smoothstep` / `lerp` / `fract`、恒等空壳和死控件 / 死资源 / 死依赖。

**做法**：
- 删除未接入的 `ShelfBook.kt`、`ShelfBookMotion.kt`、`ShelfBookCompat.kt`、`GameQuickActions.kt` 及
  `GameDialogMotion.kt` 中只服务它的 `QuickActionFeedback`；活代码需要的 `shelfCatalogGroundAlpha` /
  `HERO_YAW_DEGREES` 迁到 `GameShelfMotion.kt`，`GameActionsHost` 移到 `GameSheetNavigation.kt`，
  去掉 `GameShelf` / `ToriiLibraryScreen` / `ToriiGameLibrary` 的 `book` 管线与空 `SystemNnnSheetRequest`，
  保留书架宋体后台预热。`BookSerif` / `BookSerifBold` 改从 `theme` 直接 import。
- 修依赖方向：`ToriiGame.toScanGame` 从 `ui` 移到 `core/game/storage/ToriiGameMapper.kt`；
  `CustomBackgroundImage` 直接使用 `collectAsStateWithLifecycle`，不再 import `ui.common`。
- 抽 `ui/common/motion/MotionMath.kt`（`smoothStep01` / `smoothStepRange` / `lerpF` / `fract`），
  替换书架、藏书阁、主题揭幕、通知、模糊文字、删除消散中的重复实现。
- 删除恒等 `RuntimeModuleBindings`、从未提供的 `MainOverlayHost` 分支及 `GameSheetHeader` 调用；
  删除无引用控件 `ColorPickerView` / `NumberPicker` / `GamepadPlayerConfig` / `CubicBezierInterpolator`
  及连带布局/drawable/attrs/strings；删除未引用依赖 `ui-tooling-preview`、`material-icons-extended`、
  `lifecycle-viewmodel-compose`。
- **调试保留**：`ToriiCompat` 的 `/sdcard` 诊断开关、日志写入、`sjs.pk2.new` 覆盖、`torii_*` 实验开关
  全部原样保留，未改任何调试入口。前端布局、交互、动画参数不变。

**影响范围**：`ui/game/**`、`ui/common/**`、`core/game/storage/**`、`theme/CustomBackgroundImage.kt`、
`GameSheetHeader.kt`、`widget/`、`winhandler/`、`core/`、`res/`、`app/build.gradle`、`AGENTS.md`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 构建通过；真机覆盖安装后首页 UI 节点与清理前一致，
切换到书架布局、长按打开藏书阁均正常，随后恢复原网格布局；lint 基线仍为历史 275 errors（未新增错误），
清理了报告指出的 12 个未使用字符串与 2 张 `color_frame` 图片。

## 62. 2026-12-16：轻量化第二批：书架拆 `shelf` 子包、兼容层拆分与偏好迁移统一

**问题**：第一批清理后 live 书架仍有 4 个 2.6k–3.7k 行文件；`ToriiCompat` 混着引擎策略、Wine 选择、
垫片部署和调试日志；三份 `galbox_*` 偏好迁移复制粘贴；`AppSettingsStore` 的背景选择状态可被外部直接写。

**做法**：
- 书架按职责拆分并移入 `ui/game/shelf/` 子包（**前端/动效参数不变**）：
  - `GameShelfMotion.kt` 拆为几何姿态 + `ShelfSurfaceDraw` / `ShelfCaseDraw` / `ShelfTrackScrubber` /
    `ShelfGestureMotion` / `ShelfMotionConstants`；
  - `GameShelf.kt` 拆为 `ShelfStageView` / `ShelfCoverCache` / `ShelfSpineDraw` / `ShelfBackdropDraw` /
    `ShelfInfoScrubber` / `ShelfUiConstants`；
  - `ShelfCatalogMotion.kt` 拆为 `ShelfCatalogLayoutData` / `ShelfCatalogStage` / `ShelfCatalogMotion`（状态类）/
    `ShelfCatalogModifiers` / `ShelfCatalogModeUi` / `ShelfCatalogPeek`；
  - `ShelfCatalog.kt` 拆为覆盖层 / 墙 / 竖排 / 封面 / 群像 / 常量；`ShelfCatalogSession.kt` 一并迁入。
  - 原同文件 `private` 顶层声明改为模块内 `internal`；跨包引用统一用 `ui/game/shelf` 导入。
- `ToriiCompat` 拆成薄外观 + `ToriiEnginePolicy`（纯引擎策略）+ `ToriiWineResolver`（Wine 选择）+
  `ToriiVmemShim`（垫片部署/LAA/诊断日志）；**调试日志与 `/sdcard` 开关逐字保留**。
- 抽 `LegacyPrefsMigrator`（字符串/长整型逐 key 合并、新表优先、旧表补缺、幂等），
  显示名 / 游玩时长 / 分辨率记忆三处迁移共用；`record` 加同步；`GameScreenSizeStore` 从
  `com.winlator.core` 移到 `torii/core/game/screen`；背景图选择改为只读 `StateFlow` + store 内更新方法。
- 清理 `GameSheetHeader` 删除 identity 映射后的 `displayGame` 重复变量；同步更新
  `AGENTS.md` 大头表与 `docs/ARCHITECTURE.md` 当前体量。

**影响范围**：`ui/game/shelf/**`、`ui/game/GameSheetHeader.kt`、`ToriiCompat.java` 及新增
`ToriiEnginePolicy`/`ToriiWineResolver`/`ToriiVmemShim`、`core/settings/LegacyPrefsMigrator.kt`、
`core/game/screen/GameScreenSizeStore.java`、`core/game/storage/ToriiGameMapper.kt`、`theme/CustomBackgroundImage.kt`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机覆盖安装后首页 UI 节点与清理前一致，
书架布局与藏书阁长按打开正常并恢复网格布局；魔法王牌启动点 START 仍进入开场场景（`.local-device/final_split.png`）；
`/sdcard/Download/torii_vmem_diag.txt` 仍正常写入（调试保留）。

## 63. 2026-12-16：修复横屏容器退出后主界面停在横屏

**问题**：从强制横屏的游戏容器退出时，应用通过 `AppUtils.restartApplication` 重启回
`MainActivity`；手机系统旋转锁/`user_rotation` 已被游戏横屏状态影响，`MainActivity` 的
`sensor` 声明无法保证回到竖屏，主界面停留在横屏。

**做法**：在 `MainActivity.onCreate` / `onResume` 调用 `applyHomeOrientation()`：当
`smallestScreenWidthDp < 600`（手机形态）时显式请求 `SCREEN_ORIENTATION_PORTRAIT`；
平板保持原来的 `sensor` 行为。横屏游戏容器本身不受影响。

**影响范围**：`MainActivity.java`。

**验证方式**：真机设置旋转锁为横向后再启动游戏并退出容器，返回主界面
`mCurrentRotation=ROTATION_0`（竖屏）；`assembleRelease -PtoriiCodeOnly` 通过。


## 64. 2026-12-17：修复魔法王牌二指放大字体发糊（原生分辨率 + 鼠标命中 + 双三次放大）

**问题**：魔法王牌能启动，但双指放大后游戏内文字完全看不清。排查确认 Wine 侧分辨率/DPI 正常（1920x1080@96DPI），根源是椎名里緒引擎在窗口模式启动脚本里把渲染表面从 1920x1080 重设为 848x477（16:9 约 1/2.26），GL 只能用双线性放大；强行抬高分辨率后，引擎脚本的逻辑坐标仍固定按 848x477 计算，鼠标命中区与铺满后的画面错位，菜单点不中；同时双指放大本身仍只是线性插值。

**做法**：
- `XServerDisplayActivity`：未指定分辨率时优先级改为「显式单游戏覆盖 > 已学到的窗口尺寸 > 引擎原生窗口尺寸（椎名里緒读 RIO.INI 的 `WindowWidth/WindowHeight`，按手机长短边限幅并偶数化）> 默认 1280x720」，不再让所有游戏共享的容器 `screenSize` 覆盖按游戏决定的尺寸。保留 `gbFullScreenFlag=0`（旧 DirectDraw 全屏路径会把表面固定成 848x477）。
- `vmem_dinput.c`（椎名里緒的 dinput 兼容垫片）：
  - 新增 resize API（VA 0x426bd0 / RVA 0x26bd0）入口 hook：对「和桌面同宽高比、且缩到桌面 80% 以下」的窗口化请求，把宽高替换成当前窗口客户区尺寸（偶数对齐）。当前设备为 1920x1064，引擎渲染表面与窗口客户区 1:1，避免拉伸。
  - 新增 cursor API（VA 0x40d7c0 / RVA 0xd7c0，取鼠标客户区坐标）函数替换：强制提升分辨率后，把客户区坐标按 `设计尺寸(848x477) / 实际表面尺寸` 缩回脚本逻辑坐标，修复菜单命中错位；未触发提升时调用原函数 trampoline，行为不变。新增 `resize=off` 调试 cfg 开关（默认开）。
- `WindowMaterial` 片元着色器（借鉴 Magpie 的 Bicubic 放大思路）：放大采样（`fwidth(vUV) * textureSize < 0.95`，双指放大或窗口被放大显示时）使用 Catmull-Rom 三次卷积采样保留文字边缘对比度；1:1 或缩小时仍走原纹理采样，不改变原貌。
- 清理全部临时诊断（Activity map/geom/registry 日志、GLRenderer onSurfaceChanged 日志、shim 的 DPI/窗口指标探针、TouchpadViewV4 触点日志）；保留 `rb/rbov/cursor=patched` 与 `resize=off` 调试能力。

**影响范围**：`XServerDisplayActivity.java`、`renderer/material/WindowMaterial.java`、`assets/torii_vmem/vmem_dinput.c`、`assets/torii_vmem/dinput.dll`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（vivo V2338A，Android 16）`adb install -r` 覆盖安装、不清数据：
- 启动魔法王牌，标题与开场从 848x477 左上小窗变为铺满全屏的 1920x1064 原生渲染，字体清晰；点击 START（全屏按钮位置）正常进入开场，点击画面推进台词正常，`SJS.EXE` 持续运行。
- 临时 2x 缩放验证（调试标记已移除）：放大后标题与游戏台词仍清晰（`.local-device/zoom_bicubic.png`、`zoom_scene.png`）。
- `resize=off` 回归：关闭提升恢复原 848x477 窗口行为并可正常进入游戏（`.local-device/small_after_start2.png`）。


## 65. 2026-12-17：侧栏「全屏」改为类似 Magpie 的引擎无关合成层放大

**问题**：全屏按钮之前依赖向引擎发 Alt+Enter/F11 等快捷键或改窗口几何，不同引擎表现不一，老 DirectDraw 引擎还可能切进黑屏路径。另一方面，在 Torii 自己的 XServer/GL 合成器里做全屏放大（Magpie 在 Windows 上是捕获任意窗口到全屏覆盖层，Torii 本身已是合成器，不需要 OS 捕获）需要输入坐标与画面映射一致：原来 `forceWindowsFullscreen` 只改 X 事件坐标，而引擎（如椎名里緒）会用 `GetCursorPos` 轮询原始 X 指针，菜单命中仍错位。

**做法**：
- 复用并补强 `GLRenderer.forceWindowsFullscreen`：开启时给小于 X 屏的游戏窗口生成 `FullscreenTransformation` 铺满 X 屏（保持宽高比），并在 GL 线程把每个被放大窗口的「显示矩形 ↔ 原窗口根坐标」快照到 volatile 数组；关闭时递归清空窗口 transform 并刷新场景。
- `XServer.injectPointerMove` 在强制全屏开启时先调用 `mapFullscreenPointer` 把显示坐标逆映射回原窗口坐标再注入指针：XServer 指针、X 事件、Wine `GetCursorPos`/`ScreenToClient`、引擎逻辑坐标全部保持一致，任意引擎无需适配即可点击。同步移除旧的逐事件 `FullscreenTransformation.transformPointerCoords` 变换（`InputDeviceManager`、`WindowRequests.queryPointer`、`WindowManager.findPointWindow`），并简化 `Window` 的坐标/命中方法为原始坐标。
- 侧栏「全屏」按钮改为直接开关 `forceWindowsFullscreen`（立即生效、不依赖快捷键；激活时按钮文字切为「还原」，再点恢复原窗口）。清理不再使用的最大化兜底函数（`maximizeGuestWindow`、`GameWindowMaximizer.maximize`、`WindowManager.maximizeWindow`）；`auto_fullscreen` 的旧快捷键扫描与 `forceFullscreen` 启动 extra 保留。
- 放大后的画面复用 `WindowMaterial` 的 Catmull-Rom 双三次采样；游戏内部渲染分辨率不变（例如 848x477 窗口被放大铺满 1920x1080），文字锐度明显好于原双线性，但要像椎名里緒那样真正原生 1080p，仍由上面的 shim/原生分辨率路径负责。

**影响范围**：`renderer/GLRenderer.java`、`renderer/FullscreenTransformation.java`、`renderer/material/WindowMaterial.java`（上一节）、`xserver/XServer.java`、`xserver/InputDeviceManager.java`、`xserver/Window.java`、`xserver/WindowManager.java`、`xserver/requests/WindowRequests.java`、`XServerDisplayActivity.java`、`torii/overlay/GalgameSideBar.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机清掉 `resize` 提升（`/sdcard/torii_vmem_cfg.txt` 写 `resize=off` 复现 848x477 小窗口）验证：小窗口标题界面点侧栏「全屏」立即铺满 1920x1080（Wine 标题栏不再占画面），按钮文字变「还原」；点击全屏后的 START 按钮正常进入开场，点击画面推进台词正常；再点「还原」回到 848x477 小窗。恢复默认（删除 cfg）验证椎名里緒原生 1920x1064 路径不受重构影响：标题点 START 进入开场、点击推进台词正常。`git diff --check` 无问题。


## 66. 2026-12-17：全屏放大改为四边无边框铺满（只进全屏，不提供还原）

**问题**：第 65 节的合成层全屏在手机上仍是 16:9 画面居中，左右各留 240px 黑边（侧栏按钮在黑边里）；原生窗口路径进全屏后还带着 Wine 标题栏图标和 4px 白色窗口边框，没有严丝合缝。用户明确不需要还原到非全屏状态，只要全屏。

**做法**：
- `GLRenderer` 新增全屏填充分支：`forceWindowsFullscreen && fullscreen` 时不再按每个窗口等比缩放，而是找出最大的**叶子渲染窗口**（实际游戏客户区；跳过 Wine 标题栏/边框父窗），用 `FullscreenTransformation.fill()` 铺满整个 X 屏；视口以 `glViewport(0,0,surfaceWidth,surfaceHeight)` 把 X 屏整体拉伸到物理画面。这样游戏画面四边到屏幕边缘，没有黑边、标题栏或白色边框。
- `XServer.injectPointerMove` 的逆映射沿用：指针按 `fill` 变换映射回叶子窗口原始根坐标；全屏视口拉伸由 `TouchpadViewV4.updateXform` 的 fullscreen 坐标缩放配合，任意引擎的还是正常窗口坐标。
- `setFullscreen(boolean)` / `toggleFullscreen` 切换时同步刷新场景映射；全屏时侧栏隐藏，不再显示浮动「还原」钮；侧栏「全屏」按钮改为只进不出（已处于全屏直接返回）。
- 清理上一节临时加的侧栏浮动还原钮与动态文案，`GalgameSideBar` 恢复原布局逻辑。

**影响范围**：`renderer/GLRenderer.java`、`renderer/FullscreenTransformation.java`、`XServerDisplayActivity.java`、`torii/overlay/GalgameSideBar.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（vivo V2338A）：
- 默认原生 1920x1064 路径：标题界面点侧栏「全屏」后画面铺满 2400x1080 物理屏，四角/四边无白边、无 Wine 标题栏和窗口控制按钮；点击 START 正常进入开场，点击画面推进台词正常（`.local-device/edge2_full.png`、`edge2_scene.png`）。
- `resize=off` 复现 848x477 小窗口路径：点「全屏」同样无边框铺满 2400x1080，点击新位置的 START 进入开场正常（`.local-device/uf2_full.png`、`uf2_scene.png`）。
- 两种路径均在全屏后隐藏侧栏，只保留全屏画面。


## 67. 2026-12-17：全屏放大保持 16:9 原大小、隐藏标题栏/白边框、保留侧栏

**问题**：第 66 节把整个 X 屏拉伸到 20:9 物理屏，导致画面横向变形、侧栏消失。用户要的是原来的 16:9 画面大小和两侧黑边快捷键条，只去掉顶部的白色边框、Wine 标题栏以及最小化/最大化/关闭按钮；且不需要还原到非全屏。

**做法**：
- 侧栏「全屏」不再调用整体 viewport 拉伸，只开启 `forceWindowsFullscreen`；
- `GLRenderer.updateScene` 在 `forceWindowsFullscreen` 时总是走全屏填充分支：找最大叶子渲染窗口（实际游戏客户区，跳过 Wine 标题栏/边框父窗），`FullscreenTransformation.fill()` 铺满 X 屏（X 屏仍是 16:9，1920x1080）；非全屏视口仍按 16:9 居中（两侧 240px 黑边），侧栏快捷键原样保留。
- 输入逆映射由 `XServer.injectPointerMove` + `mapFullscreenPointer` 配合，直接映射到叶子窗口原坐标；Wine/引擎看到的还是原来的窗口坐标。
- 删除旧的多窗口等比变换 `collectRenderableWindows` force 分支、`FullscreenTransformation.update`、`removeRenderableWindow`、`GLRenderer.setFullscreen`，避免死代码；全屏按钮保持只进不出。

**影响范围**：`renderer/GLRenderer.java`、`renderer/FullscreenTransformation.java`、`XServerDisplayActivity.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（vivo V2338A）：
- 默认原生路径：点侧栏「全屏」后画面为 16:9 居中铺满高度（1920x1080，左右黑边保留），侧栏「快进/历史/全屏/系统/右键/退出」全部保留；顶部没有白边、Wine 标题栏和最小化/关闭按钮（`.local-device/keep16_full.png`）；单点 START 进入开场（`.local-device/k16b_later.png`），点击画面推进台词正常（`k16b_adv.png`）。
- `resize=off` 小窗口路径：点「全屏」同样无标题栏/白边框、16:9、侧栏保留，点击 START 可进入场景（`.local-device/k16s_full.png`、`k16s_scene.png`）。
- 测试完已删除 `/sdcard/torii_vmem_cfg.txt` 并停止容器，避免影响下次启动。


## 68. 2026-12-17：默认启动即去窗口边框（16:9、保留侧栏）

**问题**：第 67 节只在点侧栏「全屏」后去边框，正常启动游戏仍显示 Wine 的顶部白线、标题栏和右上角最小化/关闭按钮；用户要的是默认就保持 16:9 原大小、去掉这些窗口装饰、保留两侧黑边和侧栏。

**做法**：
- `GLRenderer.updateScene` 每次都先尝试 `collectFullscreenFillWindow`：取最大叶子游戏客户区窗口；如果 `forceWindowsFullscreen` 已开，或该窗口已经几乎铺满 X 屏（宽、高均 ≥ 90%），就用 fill 变换铺满 16:9 X 屏并跳过 Wine 标题栏/边框父窗，直接去掉白边和窗口按钮；小窗口未点全屏时仍按原窗口显示。
- `XServer.injectPointerMove` 无条件调用 `mapFullscreenPointer`（无映射时原样返回），保证自动去边框/全屏状态下的指针坐标都正确逆映射。
- 画面仍居中在 16:9 的 X 屏内，物理屏两侧黑边与快捷键条不动；侧栏「全屏」仍是只进不出。

**影响范围**：`renderer/GLRenderer.java`、`xserver/XServer.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机默认启动（不点全屏）魔法王牌：标题/开场画面立即为 16:9 无边框铺满高度，四角无白线、顶部无标题栏和右上角白色按钮，两侧黑边与快捷键条保留（`.local-device/auto_title_now.png`、`auto_scene.png`）；点击 START 进入开场正常。小窗口（`resize=off`）默认不受影响，点侧栏「全屏」才铺满。


## 69. 2026-12-17：修复新游戏只识别 launch/launch.exe 且无法启动（海与雪的青蓝色）

**问题**：导入 `sdcard/Galgame/海与雪的青蓝色(V1.1)` 后，Torii 只识别到 `launch/launch.exe`，点启动游戏弹「ファイルが見つかりません。」无法进入游戏。

**根因**：
- `ToriiLibrary` 的启动项排序把任意层级的 `launch.exe` 当 startup 启动器优先，且 `ToriiGame.dir()` 按 exe 的上级目录反推游戏根目录，导致 exe 在 `launch/` 子目录时游戏目录被算成 `...\海与雪的青蓝色(V1.1)\launch`，启动文件选择器里只剩 `launch.exe`。
- 汉化版 exe 实际是根目录 `海と雪のシアンブルー-chs.exe`，但它的 PE 版本信息仍是 `TVP(KIRIKIRI) ...` 英文（没有简体字标记），被误判成日文 locale（CP932）；Wine ANSI 路径转换时目录名里的简体字「蓝」变成 `?`，ShellExecute 报找不到目录/文件（Wine 日志 `SHELL_ExecuteW cannot set directory ...青?色(V1.1)`）。
- 自动去窗口边框的叶子窗口填充对 KiriKiri 窗口树会影响菜单输入（点击无响应），不能对所有引擎默认开启。

**做法**：
- `ToriiGame.recordedDir()`：对 `C:\Galgame\<title>\<exeRel>` 统一取第一层 `<title>` 作为游戏根目录（即使 exe 在 `launch/` 等子目录）；外部安装路径仍沿用原反推逻辑。
- `ToriiLibrary.findExeCandidates`：`isStartupLauncher` 只认根目录的 startup/start/launch（避免 `launch/launch.exe` 抢主程序）；新增 `isChinesePatchedExe` 让带 `-chs/_chs/汉化/中文/zhcn` 的汉化版 exe 排在原版前。
- `ToriiEnginePolicy.looksChinesePatched`：除 PE 简体字标记外，再识别 exe 名 `-chs/_chs/chs/汉化/中文`、目录名「汉化/中文」及目录下 `patch.chs`，确保汉化 KiriKiri 使用 `LC_ALL=zh_CN.UTF-8`（GBK），中文路径不再被转成 `?`。
- `GLRenderer.autoBorderless` 改为按引擎开启：仅 SHIINARIO 默认自动去标题栏/白边框，KiriKiri 等仍按普通窗口渲染（用户点侧栏「全屏」才走合成层铺满），分辨率选择对话框原样保留给用户自己选。
- 真机用卡片「启动文件」把已导入条目的启动 exe 改为 `海と雪のシアンブルー-chs.exe` 并验证启动；以后重新导入会自动选它。

**影响范围**：`torii/ToriiGame.java`、`torii/ToriiLibrary.java`、`torii/ToriiEnginePolicy.java`、`renderer/GLRenderer.java`、`XServerDisplayActivity.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（vivo V2338A）：
- 启动文件选择器现在列出根目录及子目录全部 exe（`海と雪のシアンブルー-chs.exe`、`海と雪のシアンブルー.exe`、`launch/launch.exe`、备份目录 exe 等）。
- 选 `海と雪のシアンブルー-chs.exe` 启动后出现分辨率选择窗口（1920×1080 等，保留给用户选）；选 1920×1080 进入中文标题/开场，点击画面台词正常推进，进程稳定（`.local-device/hy_chs3.png`、`hy_noborderless.png`、`hy_nb_adv.png`）。
- 验证后已清理 `/sdcard/torii_winedebug` 等临时调试开关。


## 70. 2026-12-17：启动路径 ASCII 别名兜底 + locale 检测加固（避免 locale 导致进不去）

**问题**：不少旧游戏因为 locale（代码页）原因启动失败：路径/启动 exe 名里含当前 locale 代码页表示不了的字（如 ja_JP/CP932 下的简体「蓝」）会被 WinHandler 的 ANSI 命令行转成 `?`，报「ファイルが見つかりません」；另外汉化补丁 exe 的 PE 版本信息可能是英文 TVP，单靠 PE 简体字标记识别不到中文 locale。

**做法**：
- `ToriiLaunchAlias`：启动前检查工作目录/exe 名能否被当前 locale 代码页（ja→CP932，zh→GBK，en→1252）编码；不能时在 `C:\Galgame\.torii_run\<hash>` 建指向真实游戏目录的 ASCII 符号链接，并在游戏目录建 ASCII 文件名的 exe 符号链接；WinHandler 拿到的 `/dir` 与 exe 名全是 ASCII，彻底不依赖 locale 编码。普通可编码路径完全不走别名。
- `ToriiEnginePolicy.looksChinesePatched`：加入 exe 名 `-chs/_chs/chs/汉化/中文`、`patch.chs`、目录名「汉化/中文」等中文补丁特征，避免汉化 KiriKiri 被误判成日文。
- 新增调试开关 `/sdcard/torii_locale.txt` 首行强制 locale（默认不生效），`resolveLaunchLocale()` 统一显式覆盖、调试开关、引擎/补丁检测与 LocaleEmulator 空桩（强制 ja）的优先级。
- 真机验证：用 `ja_JP.UTF-8` 强制新游戏（路径含「蓝」）反而触发别名，`launch alias C:\Galgame\.torii_run\...` 后游戏正常出现分辨率选择窗口/进程运行；正常自动 zh_CN 不触发别名也正常。验证后删除临时 locale 文件。

**影响范围**：`torii/ToriiLaunchAlias.java`（新增）、`XServerDisplayActivity.java`、`torii/ToriiEnginePolicy.java`。

## 71. 2026-12-17：移除 Wine 9/10 多版本选择，统一内置 Wine 10

**问题**：之前按引擎优先 Wine 9、可投包安装多 Wine 并在游戏卡片「启动环境」里切换，但实际上没有必须靠 Wine 9 才能跑的游戏，增加复杂度与 UI。

**做法**：删除 `ToriiWineResolver`、`ToriiWineManager`、`ToriiEnginePolicy.preferLegacyWine`、`ToriiCompat.resolveWineVersion`、`ToriiGame.wineOverride`；`XServerDisplayActivity` 启动始终使用 `WineInfo.MAIN_WINE_INFO`（内置 Wine 10.10）；移除「启动环境」入口、`pickWineVersion` 及 `torii_wine_*`/`torii_launch_env` 字符串。旧快捷方式里的 `toriiWine` 字段保留但忽略，不要求用户迁移数据。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机日志 `engine=KIRIKIRI wine=wine-10.10-custom`，选择分辨率后进入开场、点击推进台词正常（`.local-device/hy_wine10_b.png`、`hy_wine10_c.png`）；Wine 10 + 强制 ja 触发 ASCII 别名路径也正常启动（进程 `__torii_launch_*.exe`）。


## 72. 2026-12-17：移除双指缩放与多套游戏布局，设置页删去「游戏布局」「操作」

**问题**：全屏已由侧栏合成层放大统一处理，为无法全屏设计的双指缩放不再需要；游戏库同时维护瀑布流 / 网格 / 封面流 / 书架四套布局和书页主题，代码体量大、维护成本高；设置页的「游戏布局」「操作」两栏也随之失去意义。

**做法**：
- 删除双指缩放：`GLRenderer` 移除 `pinchZoom` / `MAX_PINCH_ZOOM` 与绘制变换；`TouchpadViewV4` / `TouchpadView` 移除捏合、双指平移与触点逆变换，保留双指滚动、双指轻点右键；触摸说明删除「缩放画面」条目及字符串。
- 删除瀑布流、封面流（`GameCoverFlow`、`CoverFlowMotion`）与书架（`ui/game/shelf/` 全部文件），游戏库固定使用 `GameGrid.kt` 的等高网格；`AppSettingsStore` 删除 `game_card_style` / `game_shelf_focus_uri` 读写与状态（旧偏好保留但不读取）；筛选抽屉移除「游戏布局」下拉，保留排序、游玩状态与每行卡片数。
- 删除书页主题 `BookPaperStyle`、`BookPaperControls` 与公共组件中的 `LocalShelfBookLeaf` 分支及书架专用颜色；保留设置/统计页仍使用的 `ShelfCardSurface`。
- 设置页删除「游戏布局」「操作」两栏及 `torii_settings_layout` / `torii_settings_input` 等字符串；`absolute_touch` 偏好读取保留兼容旧数据。
- 清理失效的 `settings_game_card_style_*`、`game_filter_layout`、`game_cover_flow_caption`、`game_shelf_*` 书架专用字符串及触摸说明布局条目。

**影响范围**：`ui/game/*`（删除 shelf 包与 coverflow）、`GameGrid.kt`、`GameFilterSheet.kt`、`ToriiSettingsScreen.kt`、`AppSettingsStore.kt`、`theme/*`、`ui/common/*` 公共组件、`GLRenderer.java`、`TouchpadView*.java`、`touchpad_help_dialog.xml`、字符串资源、`AGENTS.md`、`docs/ARCHITECTURE.md`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机覆盖安装 0.5.54（不清数据）后游戏库正常显示等高网格；筛选抽屉只有排序、游玩状态、每行卡片数；设置页只剩外观、封面来源、关于；启动已有游戏正常进入 XServer；双指缩放相关字段/资源无残留引用。源码规模：Java/Kotlin 文件 453 → 421，源码行 85,294 → 65,832。


## 73. 2026-12-17：第二轮精简，删除未接入的旧 UI / 动效 / 设置代码

**问题**：上一轮删除书架等布局后，代码库里仍保留大量没有入口的旧功能实现：旧版导航（液态玻璃底栏、悬浮按钮、平板侧栏、侧滑面板、二级页面壳）、滑条透镜选择、应用锁与隐私门、提示条、自定义背景图、旧设置初始化与未使用资源；同时还有若干旧引擎筛选与设置字段没有任何 UI 入口。

**做法**：
- 删除未接入的 UI 组件：`AppScreen`、`AppSidePanel`、`AppNavigationRail`、`AppSecondaryTopBar`、`ArrowPreference`、`DialogMiuixSlider`、`ImageBlur`、`LiquidGlassNavigation`、`SlidingTabRow`、`TabPagerState`、`FloatingGlassNavButton` 及 `FloatingNav*`、`ui/common/glass/*`、`GameFilterTabs`、`AppLocaleProvider`。
- 删除未接入的动效/工具：`PagerMotion`、`ScreenRotation`、`ThemeReveal`、`SystemThemeSync`、`DrawPhaseLayers`、`TabPageMotion`、`PageVisibility`，并精简 `PageTransitions` / `SheetMotion` / `ContentMotion` / `DeleteEffect` / `GameRemovalMotion` 中的无调用路径；删除 `AppDialogHost`（游戏盒二级弹窗宿主）与 `GameOverlay.ShortcutCrop`。
- 删除未接入的功能代码：`core/privacy/*`、`ui/common/privacy/*`、`KeystoreFieldCipher`、`ui/common/notice/*`、`CustomBackgroundImage`、`OnboardingPreferences`、`HomeWebUrls`、`BackgroundImageSelection`、`DefaultThemeParticleStyle`。
- 精简设置层：`AppSettingsStore` 1249 行收敛到 260 余行，只保留主题/外观/语言读取、封面来源设置、排序与游玩状态筛选、网格列数与相关状态；删除无入口的导航/首页/隐私/背景/运行时模块/引导等字段与初始化方法。
- 删除无 UI 入口的引擎筛选与引擎排序字段，筛选抽屉与 `GameFiltering` 只保留排序、游玩状态与每行卡片数；`GameActionsSheet` / `GameActionModels` 删去旧详情页与未使用回调；`CoverDecodeGeometry` / `CoverSupport` / `GameSheetHeader` 去掉未用参数与函数。
- 清理无引用资源：`anim/page_*`、`interpolator/page_push`、`drawable/ic_notice_*`、`ic_top_bar_back` 及隐私/旧导航/引擎筛选字符串等。

**影响范围**：`torii/ui/*`、`torii/theme/*`、`torii/core/settings/*`、`torii/core/privacy/*`（删除）、`torii/core/auth/KeystoreFieldCipher.kt`（删除）、`ToriiLibraryScreen.kt`、`ToriiGameLibrary.kt`、`GameFiltering.kt`、`res/anim`、`res/interpolator`、`res/drawable`、字符串资源。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；未使用资源扫描为 0；`git diff --check` 通过；全仓 Java/Kotlin 文件 421 → 373，源码行 65,832 → 53,155（两轮累计 453 → 373、85,294 → 53,155，约减 3.2 万行）。
