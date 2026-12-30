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
   `   msvcrt!memcpy ← 1..4 quartz ← 5..8 winegstreamer `（BOX64_WINEDBG=1 拿到的回溯）。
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

## 74. 2026-12-24：把 130 款游戏实测的兼容修复接入 Torii 启动流程

**问题**：PC/Wine 逐款验证 130 款 Galgame 时，除已存在的运行库、locale、ASCII 路径别名、虚拟桌面、原生 DirectShow 等能力外，还确认了一批需要启动前处理的兼容问题：
- 前缀缺 CJK 字体时 BGI 引擎报 `msgwndctrl._bp`（#54）；
- 自带 `Version.dll` 代理调用 `GetFileVersionInfoByHandle`，Wine 内置 `version.dll` 没有该导出（#22/#45/#46）；
- BGI 游戏缺 `BGI.gdb` 无法启动（#109）；
- minori《genesis》把序列号认证和 `.paz` 归档 XOR 密钥绑定，拷贝目录后注册表序列号丢失会报安装错误（#67）；
- Enigma Virtual Box 打包的汉化 exe 把 `AdvHD.arc` 嵌在虚拟文件系统里，Wine 下读不到（#18）；
- Siglus 汉化补丁放在 `补丁/xxx Patch/`，直接运行 `SiglusEngine_Patch.exe` 加载失败，需要合并补丁并注入 `SiglusUniversalPatch.dll`（#115）；
- AheadLib 生成的 `winmm.dll` 代理在 Wine 下报 `NotifyCallbackData`（#95）；
- 免 DVD 破解 exe 放在备份子目录，自动选主程序会选到原版或启动器（#111/#18/#28/#110/#120/#127）。

**做法**：
- 新增 `ToriiGameCompat` 作为启动前兼容入口，由 `XServerDisplayActivity.setupWineSystemFiles()` 调用；返回本次需要的 DLL override 与启动包装器信息。
- 新增 `ToriiFontSetup`：把 Android `/system/fonts`、`/system/product/fonts` 等目录下的 TTF/TTC/OTF 软链到前缀 `drive_c/windows/Fonts`，并写 `FontSubstitutes` 把 MS Gothic / SimSun 等常见字体名映射到 Noto CJK。
- 新增 `ToriiCompatAssets`：ETHORNELL 引擎缺 `BGI.gdb` 时部署 `assets/compat/BGI.gdb`；检测 AheadLib/代理 `winmm.dll` 后追加 `winmm=b`；提供注入器资产部署。
- 新增 `ToriiMinoriCompat`：从 `scr.paz` 头反推 XOR 密钥字节，找 CRC32 高字节匹配的序列号写入 HKLM/HKCU（含 Wow6432Node）的 `Software\minori\genesis`，并修补 exe 的认证状态位检查（RVA 0x86873，`80 7F 31 00 74 60` → `C6 47 31 01 90 90`）；识别到 `genesis_cn.exe` 时优先启动汉化版。
- 新增 `ToriiEnigmaCompat`：移植 evbunpack 的只读 EVB VFS 解析 + aPLib 分块解压，启动时把缺失的虚拟数据文件解到游戏根目录；根目录有多个 EVB exe 时优先较大的汉化版。
- 新增 `ToriiSiglusCompat`：递归找含 `SiglusUniversalPatch.dll` 的补丁目录，用硬链接优先把 `Gameexe.dat / Scene.pck / g00 / mov` 合并进游戏根目录（不复制 733MB，写 `.torii_siglus_patch` 标记幂等），再通过 `assets/compat/torii_inject.exe`（源码 `android/tools/compat/torii_inject.c`）启动 `SiglusEngine.exe` 并注入补丁 DLL。
- 新增 `version.dll` 原生资产到 `assets/runtimes/syswow64/`，由 `RuntimeDllInstaller` 安装；`XServerDisplayActivity` 的 `WINEDLLOVERRIDES` 追加 `version=n,b`；带 `version.dll` 代理的游戏同时追加 `winegstreamer=d`，视频交给 Torii 默认的原生 DirectShow quartz（#41/#45/#46 的 Windows 侧替代路径）。
- `ToriiLibrary.findExeCandidates` 调整排序：汉化版（新增 `_cn` 后缀识别）与目录名匹配的主程序优先于 `startup.exe`；新增 `_ckr/_crack/免DVD` 破解版优先；黑名单补充 `launcher / bootstrap / startuptool / autoupdate / filechk / authtool / delfile / torii_`。
- `ToriiGameCompat.adoptCrackExecutable` 把 `免DVD补丁备份` 等目录里的破解 exe 硬链接到游戏根目录并优先启动；`XServerDisplayActivity.resolveLaunchExe()/getWineStartCommand()` 支持兼容层返回的 `preferredExeFile` 与注入包装器。
- 已有能力继续覆盖：#20/#127 的 `mfc42.dll`（RuntimeDllInstaller 资产已有）、#27/#48 locale 与 ASCII 路径别名、#94 的虚拟桌面、#41/#45/#46 的原生 DirectShow 默认配置、#54/#109 的 BGI 依赖。

**影响范围**：新增 `torii/ToriiGameCompat.java`、`ToriiFontSetup.java`、`ToriiCompatAssets.java`、`ToriiMinoriCompat.java`、`ToriiSiglusCompat.java`、`ToriiEnigmaCompat.java`；修改 `ToriiLibrary.java`、`XServerDisplayActivity.java`；新增资产 `assets/compat/BGI.gdb`、`assets/compat/torii_inject.exe`、`assets/runtimes/syswow64/version.dll` 与 `android/tools/compat/torii_inject.c`；同步更新 `docs/ARCHITECTURE.md` 体量数据。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过（16.1MB）；`:app:lintRelease -PtoriiCodeOnly` 仅有历史基线 `MissingSuperCall`，新增代码无告警、无 `UnusedResources`；`ToriiEnigmaCompat` 对 #18 汉化 exe 独立运行解出 6,296,694 字节 `AdvHD.arc`，MD5 与 evbunpack 结果一致（`2221c5e144f8672f4c09e9fd601d1816`）；`torii_inject.exe` 在 Wine 下对测试目标注入 DLL 后目标进程可见模块句柄；当前无 ADB 设备连接，真机覆盖安装与逐款回归待连接设备后补验。


## 75. 2026-12-24：真机验证修正（字体数量、注册表安全写入、汉化字体替换）

**问题**：把第 74 节兼容层装到真机后，发现三个只在真机暴露的问题：
1. Android 系统字体目录有 300+ 个字体文件，第 74 节把它们全部软链进 Wine 前缀后，椎名里緒等会枚举字体的游戏把 32 位进程地址空间耗尽（Wine 日志 `virtual:allocate_virtual_memory out of memory`，画面全黑）。
2. 原有 `WineRegistryEditor` 用字符偏移修改含非 ASCII 键名的 `user.reg`，写入 `minori\genesis` 序列号时把相邻行（`SerialCode`、后续节名）截断。
3. Siglus 汉化补丁请求“新宋体”等中文家族名时，FontSubstitutes 只映射了 SimSun/MS Gothic 英文名，仍弹缺字体对话框。

**做法**：
- `ToriiFontSetup`：不再链接全部系统字体，只选 `NotoSansCJK-Regular.ttc` / `NotoSerifCJK-Regular.ttc`（无 Noto 时回退一个 `DroidSansFallback*`），并清理历史遗留的 `/system/fonts`、`/vendor/fonts` 等符号链接；同时恢复 rootfs `/opt/wine/share/wine/fonts` 的 5 个 Wine 字体链接。FontSubstitutes 补充「新宋体 / 宋体 / 黑体 / 微软雅黑 / 楷体」→ Noto Sans CJK SC。
- 新增 `ToriiRegistryFile`：按行、ISO-8859-1 原始字节读写 .reg，非 ASCII 字段按 Wine `\xNNNN` 转义；`ToriiMinoriCompat`、`ToriiFontSetup` 改用它，不再用 `WineRegistryEditor` 写 user.reg。启动时顺带修复旧编辑器已写坏的 `SerialCode` / `Software\...` 行。
- 真机临时调试开关（no-compat/no-fonts/clear-fontsubs/restore-userreg 等）在定位后全部移除，release 构建恢复非 debuggable。

**影响范围**：`ToriiFontSetup.java`、`ToriiRegistryFile.java`（新增）、`ToriiMinoriCompat.java`、`ToriiGameCompat.java`、`docs/ARCHITECTURE.md`。真机测试用容器曾被临时切换为全新 user.reg/system.reg 并重新应用 `applyGeneralPatches`，原 `.wine` 游戏目录保留。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（vivo V2338A，Android 16）：
- 先清空容器缓存触发一次完整 `applyGeneralPatches` + DXVK/wincomponents 重建，魔法王牌恢复标题画面；
- #18《華は短し、踊れよ乙女》汉化版：标题 → 中文剧情（「我想成为一个美丽的人」），PASS；
- #115《爱因斯坦携爱敬上》：Siglus 补丁合并 + `torii_inject.exe` 注入成功，标题 → PROLOGUE → 选 MS Gothic → 中文对白「……嗯？」，PASS；
- #85《共结情缘的剑舞恋曲SS-与椿同住》汉化版：需要应用 `补丁＆附件/汉化补丁` zip 并使用 `tsubaki_1room_cn.exe` + zh_CN，标题 → 中文剧情，PASS；
- #67 genesis：`ToriiMinoriCompat` 已正确写入注册表并修补 exe，但真机 Wine 下 DirectSound 初始化失败；禁用 mmdevapi 后弹「DirectSoundの初期化に失敗しました」对话框，点“はい”后仍黑屏，未通过，待继续排查；
- 真机结果记录在 `.local-device/device_results.json`；已删除 #85/#18/#115 的测试副本并清理设备调试文件。


## 76. 2026-12-24：平板侧边栏与全屏去边框修正

**问题**：在 3:2 平板（3048×2032）上实测发现：
1. 手机（20:9）上 16:9 游戏左右有黑边，侧边快捷键条在左右两侧；平板上 16:9 游戏变成上下黑边，原来的侧栏只在左右黑边里布局，结果整条快捷栏消失；临时改成底部横排后又与手机布局不一致。
2. 点侧栏「全屏」后白边框和 Wine 标题栏仍在：全屏取到的是 Wine 的 806×625 外框窗口（包含标题栏/边框），而真正的客户区 800×600 被 XComposite 标记为 offscreen，渲染层会跳过它。
3. 4:3 游戏铺满 16:9 X 屏会拉伸画面。

**做法**：
- `GalgameSideBar` 恢复与手机一致的左右两列布局：左右黑边足够宽时放在黑边内；3:2 平板左右没有黑边时，贴屏幕左右边缘以 56dp 宽半透明覆盖，不再排到底部。
- `GLRenderer` 的全屏窗口选择改为只考虑屏幕上的（非 offscreen）叶子窗口，优先更深的客户区；同时从窗口树里找到被 XComposite 重定向的客户区矩形，用它作为外框画布的裁剪源。
- `FullscreenTransformation` 增加源裁剪矩形与 `fit()` 等比居中计算：16:9 游戏铺满 X 屏，4:3 等游戏保持比例两侧留黑，不拉伸。
- `WindowMaterial` / `ShaderMaterial` 增加 `uvRect` uniform（`setUniformVec4`），全屏裁剪时只采样客户区，标题栏和白边框不会进入画面；`rebuildFullscreenMappings` 同步按裁剪后的客户区做触摸坐标逆映射。
- 真机排查用的窗口树/亮度日志和 `toggleGuestFullscreen` 临时日志全部移除。

**影响范围**：`torii/overlay/GalgameSideBar.java`、`renderer/GLRenderer.java`、`renderer/FullscreenTransformation.java`、`renderer/material/WindowMaterial.java`、`renderer/material/ShaderMaterial.java`、`XServerDisplayActivity.java`（注释同步）。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（Xiaomi Pad 6S Pro 12.4，Android 16，3048×2032）：
- WizAnniversary（4:3）：侧栏在左右两侧；点「全屏」后标题栏/白边框消失，画面按 4:3 居中放大、两侧留黑不拉伸；
- loverec fd / 共结情缘的剑舞恋曲SS / 恋爱成双 结爱&煌：侧栏左右布局正常，中文剧情可见。


## 77. 2026-12-25：FAVORITE HD 汉化字体/区域修复与 Klear/Kirikiri 启动路径修正

**问题**：
1. FAVORITE HD 汉化补丁（五彩斑斓的世界/曙光/映入红瞳的世界）直接运行 `*_HD.exe` 时中文显示为 `?` 或半角片假名乱码：补丁需要 `_StartGameZH.bat` 对应的 `zh_CN.UTF-8` 区域；部分补丁自带 Sarasa Gothic 字体放在游戏 `font/` 目录，Wine 前缀里没有注册，DirectWrite 找不到字体族。
2. `ToriiLaunchAlias` 为含简体中文目录的 LE 补丁游戏创建 ASCII 别名时，同时把 exe 改名成 `__torii_launch_<hash>.exe`；Kirikiri 类游戏会扫描目录并报 `Malformed exe/dll detected`，或者旧别名符号链接残留导致同样的报错。
3. 机翻补丁目录（`[机翻]...`）未被识别为中文补丁，错误使用日文区域导致弹窗/正文乱码。

**做法**：
- `ToriiEnginePolicy.looksChinesePatched()` 增加 `_StartGameZH.bat`、`机翻`、`翻译` 目录标记，命中的游戏使用 `zh_CN.UTF-8`。
- `ToriiFontSetup`：
  - 增加 Sarasa Gothic / 思源黑体等字体族到 `FontSubstitutes`（同时写 `user.reg` 和 `system.reg`）；
  - 新增 `ensureGameFonts()`，把游戏 `font/` 目录内 TTF/OTF/TTC 复制到 Wine `Fonts` 并注册到 HKLM `Fonts`（symlink 在 proot 下不可靠，改为复制；共用容器只占一份）。
- `ToriiGameCompat.prepare()` 调用 `ToriiFontSetup.ensureGameFonts(container, gameDir)`。
- `ToriiLaunchAlias`：
  - 只有 exe 文件名本身超出当前代码页时才改为 `__torii_launch_*.exe`；文件名可用时保留原名；
  - 每次启动前清理游戏目录里遗留的 `__torii_launch_*.exe` 符号链接；
  - 为 Locale Emulator 补丁游戏在目录含非 ASCII 时强制走 ASCII 目录别名（参数 `forceAsciiDir`），保证 `FONTCHANGER` 等同目录 DLL 能按 ANSI 路径加载。

**影响范围**：`ToriiFontSetup.java`、`ToriiGameCompat.java`、`ToriiEnginePolicy.java`、`ToriiLaunchAlias.java`、`XServerDisplayActivity.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（Xiaomi Pad 6S Pro 12.4，Android 16）实测：
- #5《五彩斑斓的世界HD》/#6《五彩斑斓的曙光HD》：FAVORITE 汉化中文剧情正常，PASS；
- #64《[机翻]天使纷扰 RE-BOOT!》：zh_CN 下标题/中文剧情正常，且修复了 `Malformed exe/dll detected: __torii_launch_*.exe`，PASS；
- 全库 130 款真机逐款测试状态记录在 `.local-device/devtest/results/`：当前 PASS 44、源目录无中文补丁 2、其余为黑屏/闪退/输入无响应/特殊补丁编码等未解决项（#8 同 #7 的 FONTCHANGER 补丁问题未单独测）。所有测试游戏均已从设备移除并删除副本。


## 78. 2026-12-25：真机补测修复（字体根目录、CATSYSTEM2 区域、DXVK 自检）

**问题**：
1. 部分汉化补丁把字体放在游戏根目录或 `字体/` 目录（#41、#43、#47 等），`ToriiFontSetup` 只扫描 `font/Fonts/fonts/Font` 子目录，字体未注册进 Wine。
2. #41《kokonatsu》按文档需要日文区域运行，但 exe 名 `cs2_chs.exe` 被 `looksChinesePatched()` 判成中文补丁，使用 `zh_CN.UTF-8` 导致错误框/黑屏。
3. 诊断发现部分容器 `dxwrapper` 缓存与磁盘上的 DXVK DLL 不一致时不会重装 DXVK；同时 `user.reg` 的 DllOverrides 在部分 prefix 不生效，需要环境变量兜底。

**做法**：
- `ToriiFontSetup.ensureGameFonts()` 额外扫描游戏根目录与 `字体/` 下的 TTF/OTF/TTC（跳过 >40MB 的字体资源），复制并注册到 Wine `Fonts`。
- `ToriiEnginePolicy.localeForGame()` 对 `EngineType.CATSYSTEM2` 固定返回 `ja_JP.UTF-8`。
- `XServerDisplayActivity.extractDXWrapperFiles()` 校验 `syswow64/d3d9.dll` 是否为 DXVK 大小（>2MB），缺失则强制重新解压 DXVK；日志 `ToriiDX` 记录 dxwrapper/cached/d3d9Len。
- 当容器使用 DXVK 时，在 `WINEDLLOVERRIDES` 增加 `d3d8/d3d9/d3d10core/d3d11/dxgi=n,b`，避免注册表失效退回内置 d3d9→wined3d。
- 真机补测 staging 修复：`prepare_stage.py` 支持 `@stage/` 相对路径（#83 补丁 zip 解压后合并）、#47 补丁 `anipani.chs.dat` 合并、#29 改用 `yorino_chs（win10启动）.exe` + Win10 乱码修复、#24 改用 1CH `perseus_cn.exe`、#130 复制汉化补全 xp3；`run_one.py` 增加免责声明/设置页忽略词，避免中文声明页误判 PASS。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机（Xiaomi Pad 6S Pro，Android 16）补测新增 PASS：
- #29（Win10 启动器）、#24（1CH 补丁）、#59、#71、#40、#60、#125、#66（手动点击标题/设置后中文剧情可见）；当前 PASS 52 款。
- #47/#43/#41/#130 加上对应文件/字体后仍黑屏（Wine 日志停在 D3D/GL 初始化，待继续排查）；#58/#25/#49/#51/#87 为输入无响应；#56 汉化补丁为未运行的自解压安装器。


## 79. 2026-12-25：AI 机翻 exe 区域识别与追加真机通过

**问题**：AI 机翻补丁常用 `*_ai.exe`、`*_gpt*.exe`、`*claude*/*sonnet*/*deepseek*` 命名，目录名却是日文原名；原 `looksChinesePatched` 只认 chs/cn/汉化/中文，这些游戏被按日文区域启动，文本/标题出现日文或黑屏（#27、#26、#77）。

**做法**：`ToriiEnginePolicy.looksChinesePatched()` 增加 `_ai` 后缀及 `gpt/gpt4o/claude/sonnet/deepseek` 文件名识别为中文区域。
另外 `prepare_stage.py` 为 #72 切换备用汉化 exe `SPIRAL_CHS.EXE`；`run_one.py` 的免责声明忽略继续补充“现实实体/无关/任何/严禁/转载”等词。

**影响范围**：`ToriiEnginePolicy.java`、测试脚本 `prepare_stage.py`/`run_one.py`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机补测新增 PASS：#72（备用 exe）、#27（AI 补丁中文对白可见）、#26（标题中文可见但点击无响应，未通过）、#77（标题可显示但点击无响应，未通过）；当前累计 PASS 63、NO_CN 3（#4/#21/#16）、其余 FAIL，#8 未单独测试。


## 80. 2026-12-25：BGI 常见字库文件名别名

**问题**：#92/#54 等 BGI 引擎在字体目录只有 Noto 文件名时，`msgwndctrl._bp` 报错（Instruction $9188）。

**做法**：`ToriiFontSetup` 在链接 Noto Sans CJK / DroidSansFallback 后，额外创建 `msgothic.ttc/.ttf`、`msmincho.ttc`、`simsun.ttc`、`simhei.ttf`、`msyh.ttc`、`mingliu.ttc` 等常见 Windows 字体文件名符号链接指向同一 CJK 字体。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；#92 的 `msgwndctrl._bp` 错误框消失，但随后黑屏（未通过）；#54 仍报 `msgwndctrl._bp`（未通过）。当前累计 PASS 63、NO_CN 3、FAIL 62、ERROR 1，#8 未单独测试。


## 81. 2026-12-25：点击时刷新指针窗口，D.C.4 输入验证

**问题**：诊断日志显示部分游戏按下时 `InputDeviceManager.pointWindow` 仍是旧窗口/根窗口，导致 `getAncestorWithEventId(BUTTON_PRESS)` 找不到投递窗口；同时重新核对发现 #49 的 START 实际屏幕坐标与之前手动坐标不一致，修正坐标后点击有效。

**做法**：`InputDeviceManager.onPointerButtonPress()` / `onPointerButtonRelease()` 开头先 `updatePointWindow()`，保证按下时按当前指针位置命中窗口；移除临时 `ToriiInput` 诊断日志。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过；真机 #49 点击 START 能进入女主角书籍选择界面，但选择路线后报 `start.ks:17 4fd_sor191108d.ks.scn:invalidpsbfile`（补丁/数据文件问题，未通过）。


## 82. 2026-12-26：D.C.4 Plus Harmony / Amairo Chocolate 2 真机补测通过

**问题/做法**：
- #48《D.C.4 Plus Harmony》此前记录为“启动后立即回主界面”，复测发现是首次启动瞬态；重新从库中启动后标题正常，点击 PROLOGUE 打开中文剧情（「一直以來只能透過螢幕看到的她…」）。
- #63《Amairo Chocolate 2》启动后是语言选择界面，手动点击「玩简体中文游戏」后中文旁白正常。
- #116《爱因斯坦携爱敬上 APOLLOCRISIS》复测能到 Siglus 字体提示并选 はい、MS Gothic，但字体设定窗口的「決定」按钮/键盘无响应，未通过。
- #115 复测标题/PROLOGUE 可进教室场景但无后续文字，未通过。

**验证方式**：真机（Xiaomi Pad 6S Pro）手动点击截图确认；当前累计 PASS 65、NO_CN 3、FAIL 60、ERROR 1，#8 未单独测试。


## 83. 2026-12-26：越界窗口配置修正、窗口几何回拉与鼠标松开投递

**问题**：
- #25《废村少女》标题菜单点击无反应。根因是汉化补丁自带的 `config_cn.cfg` 把窗口位置存成 PC 大桌面坐标（`WindowLeft=308` / `WindowTop=161`、`1280x720`），在 1280×720 容器桌面里窗口越界，Wine 把客户区裁到可见范围并按裁剪后的尺寸钳制鼠标坐标，右侧菜单点不到。
- #58《NUKITASHI2》/ #69《UNLESS TERMINALIA》的窗口在 map 之后才被引擎挪到屏幕外（如 450,235），只在 `onMapWindow` 调一次 `moveIntoView` 会漏掉。
- `InputDeviceManager.onPointerButtonRelease()` 在 `ownerEvents=false` 抓取时用 `PointerMotion` 掩码判断监听者是否感兴趣，部分窗口会丢掉 `ButtonRelease`。

**做法**：
- 新增 `ToriiWindowConfig.sanitize()`：启动前扫描游戏目录（含一层子目录）的 `.cfg/.ini/.conf`，发现 `WindowLeft/WindowTop/WindowWidth/WindowHeight` 越出容器屏幕时把 Left/Top 拉回屏幕内（尺寸不变，ISO-8859-1 原样写回），在 `ToriiGameCompat.prepare()` 调用。
- `GameWindowMaximizer.moveIntoView()` 在窗口已位于屏幕内时提前返回，避免递归；`XServerDisplayActivity` 的窗口监听器增加 `onUpdateWindowGeometry()` 调用它，处理 map 后再定位的窗口。
- `InputDeviceManager` 松开改为按 `Event.BUTTON_RELEASE` 事件 ID 投递给抓取监听者/指针下窗口；移除临时 `ToriiInput` 诊断日志。
- `ToriiFontSetup.linkCjkAliases()` 若别名文件是普通文件则先删除再建符号链接；新增 `removeAliasFontRegistrations()` 清理别名文件名对应的 Fonts 注册（`ToriiRegistryFile.removeStringValuesByData()`）。

**影响范围**：`ToriiWindowConfig.java`（新增）、`ToriiGameCompat.java`、`ToriiFontSetup.java`、`ToriiRegistryFile.java`、`GameWindowMaximizer.java`、`XServerDisplayActivity.java`、`InputDeviceManager.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过并真机安装；#25 修正配置后 NEW GAME 进入中文剧情（PASS）、#26 修正坐标后 NEW GAME 进入中文剧情（PASS）、#87 修正 START 坐标后中文对白（PASS）；#63 回归复测点击语言按钮进入中文剧情（PASS）；#69 标题画面恢复渲染（输入仍未响应）。


## 84. 2026-12-26：SetInputFocus 修复回退与 BGI/轮询引擎结论

**问题**：尝试按 X11 协议修正 `WindowRequests.setInputFocus()`（原实现把请求头 pad 字节当 revert_to，焦点被设成 null/root）。修正后 Wine 能收到 FocusIn 并触发 `WM_ACTIVATE`，但真机 Wine 10 下 #54/#56/#63/#75/#77 等 BGI/Ethornell 游戏在字体枚举阶段死锁、不创建窗口；回退后 #63 立即恢复正常、#56 能渲染中文姓名输入框、#69 能渲染标题画面。

**结论/做法**：回退 `setInputFocus()` 到原实现，保留现有兼容行为。记录：设备 rootfs 自带真实 `msgothic.ttc`/`simhei.ttf`，WSL Wine 9 下旧 BGI 游戏可运行，真机 Wine 10 在 FocusIn/激活后会在 BGI 字体初始化处卡死；#58/#56/#69 等轮询输入引擎（GetAsyncKeyState/GetCursorPos）点击无响应与窗口大于 1280×720 时 Wine 裁剪客户区有关。

**验证方式**：真机复测 #63 PASS、#56 姓名输入框可见但点击无响应（FAIL）、#69 标题可见但点击无响应（FAIL）；当前累计 PASS 69、FAIL 57、NO_CN 2（#16/#21）、ERROR 1（#23）、#8 未测试。


## 85. 2026-12-26：停用伪造 CJK 字体别名与 MS Gothic 字体替换

**问题**：真机 RuntimePack 的 `/usr/share/fonts` 已自带真实 `msgothic.ttc`、`simhei.ttf`；此前在 `drive_c/windows/Fonts` 用 Noto CJK 符号链接冒充 `msgothic.ttc/MS Gothic.ttf`，并在 FontSubstitutes 把 `MS Gothic/ＭＳ ゴシック` 指到 Noto Sans CJK JP，会抢走真实字体的匹配，BGI/Ethornell 引擎在字体枚举阶段报 `msgwndctrl._bp` 或卡死。

**做法**：
- `ToriiFontSetup` 不再创建 `CJK_FONT_ALIASES` 同名符号链接，改为 `removeCjkAliasLinks()` 清理历史残留（含普通文件）；`FONT_SUBSTITUTES` 移除 MS Gothic / MS UI Gothic / MS Mincho / ＭＳ ゴシック / ＭＳ 明朝，并在 `ensureFontSubstitutes()` 中通过 `ToriiRegistryFile.removeStringValuesByName()` 清掉旧注册表替换项。
- 回退 `WindowRequests.setInputFocus()` 后重新验证 #63：仍可正常进入中文剧情（PASS）。

**影响范围**：`ToriiFontSetup.java`、`ToriiRegistryFile.java`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过并安装；#63 手动点击「玩简体中文游戏」后中文剧情正常（PASS）；#54 不再 0% CPU 死锁（约 48% CPU 但仍黑屏）；#75 仍报 GetFileVersionInfoByHandle（游戏自带 version.dll 代理遮挡 syswow64 原生 version.dll）。当前累计 PASS 69、FAIL 57、NO_CN 2、ERROR 1、#8 未测。


## 86. 2026-12-26：#8 星辰恋曲的白色永恒 Finale 真机补测通过

**问题**：#8 此前未测；旧记录提示启动后需要更长等待。

**做法**：`run_one.py 8` 真机推送/导入 `WhiteEternityFD_CHS.exe`，等待 80 秒后进入标题画面；手动点击 NEWGAME（触摸坐标约 792,1013）→ 选择「YUKI Grand Story」卡片 → 显示中文旁白「这世上不存在两片完全相同的雪之结晶。」，记录 PASS。

**附带验证**：#7《星辰恋曲的白色永恒》在同一字体策略下能启动并进入星空标题，但正文仍为半角假名乱码（FONTCHANGER 未生效），维持 FAIL。

**验证方式**：真机截图与 OCR 确认；当前 130 个游戏均有记录：PASS 70、FAIL 57、NO_CN 2（#16/#21）、ERROR 1（#23），#8 已补测通过。


## 87. 2026-12-26：#23 ワンナイトアフター 补测通过（原 ERROR 记录）

**问题**：#23 之前因 `PermissionError` 记录为 ERROR，未真正验证；本轮重新执行 `prepare_stage.py` 解压 `补丁存档/ワンナイトアフター 一夜之后 中文补丁.zip` 正常，推送导入 `一夜之后.exe` 后启动。

**做法/验证**：真机从库启动，进入日文姓名确认框（默认 桂木 正臣），手动点击「入力終了」（触摸约 1814,1532）→ 进入中文对白，角色「娜娜」台词「……一时冲动，不知不觉就坐了这么远啊」可见，记录 PASS。

**结果**：当前 130 个游戏全部有记录：PASS 71、FAIL 57、NO_CN 2（#16/#21）、ERROR 0；#8/#23 均已补测通过。


## 88. 2026-12-26：字体/焦点修正后批量复测，新增 8 款通过

**背景**：第 84/85 节回退 `setInputFocus()` 并停用伪造 CJK 字体别名/MS Gothic 替换后，之前因焦点/字体问题黑屏或卡死的多款游戏恢复正常。本轮重新真机逐个复测：

- **#93《巧可甜恋3》PASS**：标题「从头开始」(1734,1703) → 剧情选择首张卡片 (1105,572) → 中文旁白「她的尾巴被柔软的毛发包裹着，此刻正在开心地摇晃。」。
- **#95《恋愛、はじめまして》PASS**：启动后自动进入中文对白「同班同学」「嗯？啊～，是啊」。
- **#106《放課後シンデレラ本体》PASS**：序章选择「进入序章」(1124,793) → 中文对白「阳佳「衣服上都是纳豆味」」。
- **#127《王様恋愛》PASS**：启动后直接进入中文对白「【壁】「别指望我夸你」」。
- **#130《纯白交响曲 SANA EDITION》PASS**：自动识别中文剧情「…別碰我的美羽學姐!」。
- **#129《纯白交响曲 Remake for FHD》PASS**：标题 New Game (2438,914) → 中文旁白「——女孩是什么颜色，男孩又是什么颜色呢？天空是蓝色。青山是绿色。」。
- **#117《玉响未来》PASS**：标题「从头开始」(560,1741) → 中文旁白「但是，如果有旅人到访这片土地，一定能感觉到山下所没有的异乡气息。」。
- **#126《流景之海的艾佩理雅》PASS**：测试脚本 `prepare_stage.py` 的 `EXCLUDE_SUBSTRS` 误排除了必需的 `save_cn` 空存档目录导致启动即退；移除该排除后启动，标题 `>start_` (190,1227) → 中文旁白「雪安静地下着。好像要把一切都染上自己的颜色。」。

**复测仍未通过**：#100（启动汉化声明框乱码，勾选并点 OK 后黑屏）、#120（分辨率不足提示后点 OK 退出）、#92（黑屏）、#96（启动即退）、#7（FONTCHANGER 乱码）、#65（KiriKiri 黑屏）、#110（StringReloads/.NET 包装）、#116（字体设置按钮无响应）。

**验证方式**：真机截图/OCR 手动确认；当前 130 款全部有记录：PASS 79、FAIL 49、NO_CN 2（#16/#21）、ERROR 0。


## 89. 2026-12-26：继续复测新增 #43/#67/#91 通过，#76 标为 NO_CN

- **#91《将军大人芳华正茂》PASS**：标题 GAME START (686,1036) → SCENARIO SELECT「PROLOGUE」(457,552) → 中文旁白「夜风伴着湿气抚过脸颊，带走浮在河面上的樱花。」。
- **#67《genesis》PASS**：当前构建直接启动到中文对白「舜「早上好」」（此前黑屏）。
- **#43《向日葵的教会与长长的暑假》PASS**：当前构建直接进入中文旁白「『胧白教会即将到站』，车上的广播这么播报着。不久之后，响起了到站铃。」。
- **#76《サクラノ刻》→ NO_CN**：目录中只有日文原版（sakuranotoki.exe + iarsys.dll），全盘未找到中文补丁；复测标题 Start 后为日文开场（Opera semiseria），按中文版测试规则标为 NO_CN。
- 复测仍 FAIL：#73/#68/#30/#92/#96/#100/#120/#22/#28 等仍黑屏/退出/输入无响应；#47 可运行但仍是日文原版（anipani.chs.exe 未加载中文 DLL/DAT，ja_JP 下黑屏）；#94 白屏；#76 已改 NO_CN。

**结果**：130 款全部有记录：PASS 82、FAIL 45、NO_CN 3（#16/#21/#76）、ERROR 0。


## 90. 2026-12-26：新增 #119/#122 通过，#109/#113 复测仍为日文/黑屏

- **#122《金辉恋曲四重奏》PASS**：标题 START (960,1764) → SCENARIO SELECT 第一张女主卡 (648,1029) → 中文旁白「可我记得过去——」。
- **#119《虹彩都市》PASS**：Siglus 启动 logo 点击 → 菜单「最初から」(1532,1052) → 中文旁白「我猶如受到吸引般,有登上山徑。」。（注意：run_one 自动检测曾把启动声明「且使用了部分台灣在地用語」误判为剧情，已手动验证并更正。）
- **#109《樱之诗》FAIL**：BGI.chs.exe + data01098/02098.arc 可运行，但开场与对白仍为日文（だから、俺は泣かなかったのだろうか？），汉化未生效。
- **#113《灰色的迷宫》FAIL**：黑屏 98%，约 11% CPU。
- **#112《灰色的果实》**：源目录内 `灰色的果实_汉化补丁.exe` 为 WinRAR SFX，解压仅得空 `save` 目录；且为 CATSYSTEM2 引擎，与 #41/#111 同类黑屏。

**结果**：130 款全部有记录：PASS 84、FAIL 43、NO_CN 3（#16/#21/#76）、ERROR 0。


## 91. 2026-12-26：#10 樱花、萌放 通过（需日文区域）

- **#10《樱花、萌放》PASS**：`SakuraChs.exe` 在 zh_CN 区域下启动即退；强制 `ja_JP.UTF-8`（`/sdcard/torii_locale.txt`）后标题正常显示，点击 NEW GAME (2713,465) → 中文旁白「世界于此，暂且叹息——」。说明 FAVORITE 汉化补丁虽 exe 名带 chs，实际仍需日文区域。
- **#3《星空のメモリアEH_HD》复测 FAIL**：ja_JP 区域仍半角假名乱码；修改 `save/save.bin` 将字体选为 Sarasa Gothic SC 后文字变化但仍乱码，未解决。
- **#94《常轨脱离creative》复测 FAIL**：把 `mistakey.kf` 复制到 `ハミダシクリエイティブ/` 后启动即退回 Torii 主界面（白屏）。
- **#86《喜欢我的话就要说出来！》复测 FAIL**：DirectShow 警告 → 字体警告 → 确定后纯白/灰屏（mean 213）。
- **#1《DRACU-RIOT!》/#97/#113**：复测仍黑屏或启动即退。
- **#109《樱之诗》**：BGI.chs.exe 可运行但正文日文，汉化未生效。

**结果**：130 款全部有记录：PASS 85、FAIL 42、NO_CN 3（#16/#21/#76）、ERROR 0。


## 92. 2026-12-26：继续复测（暂无新增通过）与几项定位进展

- **#22《ライムライト・レモネードジャム》**：把游戏自带的 `Version.dll` 代理替换为原生 syswow64 `version.dll` 后，`GetProcAddress Failed!` 对话框消失；用原版 `limelight_lj.exe` + `tran.xp3` 改名 `patch.xp3` 能进标题/剧情，但文本仍为日文（「そこは熱気に満ちあふれていた。」）；`limelight_lj_Crack.exe` 会报 `Malformed exe/dll detected`。中文补丁仍未生效。
- **#115《爱因斯坦携爱敬上》**：保留 `补丁/` 子目录 + `SiglusEngine.exe` 走 `ToriiSiglusCompat` 注入路径，中文标题画面正常（「爱因斯坦携爱敬上 / 绿茶汉化组」），点击 PROLOGUE (278,918) 进入教室场景且有中文 UI，但仍无正文文字、点击不推进（疑似隐藏的字体选择弹窗）。
- **#65《cloverdays plus》**：补 `video_cn.xp3` 后仍 KiriKiri 中文菜单栏 + 黑屏 93%。
- **#123《闪耀青春追逐记》**：标题画面可见但无菜单，点击画面后进程退出。
- **#70《牵绊闪耀的恋之伊吕波》**：GAME START (354,590) → 路线锁定提示 → 正文全部 `?????`（游戏字体缺中文字形）。
- **#4《星空のメモリア_HD》**：当前构建能渲染标题/制作名单但半角假名乱码（同 #3 FAVORITE HD 问题）。

**结果**：130 款全部有记录：PASS 85、FAIL 42、NO_CN 3（#16/#21/#76）、ERROR 0。


## 93. 2026-12-26：ToriiFontSetup 扫描 dat 字体目录；#116 字体告警绕过

**问题**：Siglus 游戏把随包字体放在 `dat/font01.ttf`、`dat/font02.ttf`、`dat/*.otf`，`ToriiFontSetup.ensureGameFonts()` 只扫描根目录与 font/Fonts/fonts/Font/字体，导致 #116《爱因斯坦携爱敬上 APOLLOCRISIS》启动出现「フォントが見つかりません（当前字体：モトヤLマルベ）」字体告警，#115 同类。

**做法**：`ensureGameFonts()` 的扫描目录增加 `dat`。真机日志确认 `font01.ttf -> [MotoyaLMaru, MotoyaLMaru W3 mono]`、`font02.ttf -> [MotoyaLCedar, MotoyaLCedar W3 mono]` 与 `KaiGenSP.ttf`、`QingYuanSP.ttf` 均复制并注册成功。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过并安装。复测 #116：中文标题正常，点击 APOLLOCRISIS 后字体告警的「いいえ」可绕过字体设置进入游戏场景，但场景仅显示天空与 UI、无正文且点击不推进（仍 FAIL，疑似开场动画/焦点问题）；#115 未变（PROLOGUE 教室无正文）。当前 PASS 85、FAIL 42、NO_CN 3（#16/#21/#76）、ERROR 0。


## 94. 2026-12-26：#116 字体告警深入排查与回退

**尝试**：
- `ToriiFontSetup.ensureGameFonts()` 增加扫描 `dat` 目录，真机确认 #116 的 `dat/font01.ttf`（MotoyaLMaru）、`font02.ttf`（MotoyaLCedar）、`KaiGenSP.ttf`、`QingYuanSP.ttf` 被复制注册。
- 用 fontTools 把 font01/02 的 name 表 family/full 改成日文名「モトヤLマルベリ3等幅 / モトヤLシータ゛3等幅」，并加入 FontSubstitutes 映射回英文名；字体告警仍显示「現在のフォント: モトヤLマルベリ3等幅」，点「いいえ」可进入游戏场景（房间/天空背景 + UI），但始终无正文文字、点击不推进。

**处理**：这些改动未带来通过且可能影响已通过游戏（#119/#122 也带 dat 字体），已全部回退（恢复 `dat` 扫描前的 FONT_SUBSTITUTES/目录列表与 SPECIAL 116），重新构建安装已知可用 APK。

**结果**：PASS 85、FAIL 42、NO_CN 3（#16/#21/#76）、ERROR 0。


## 95. 2026-12-26：#114 wined3d 对照、#90 ja 区域、#49 GPT4o exe 复测

- **#114《灵感满溢的甜蜜创想凸》**：临时加入 `/sdcard/torii_dxwrapper` 调试开关强制 wined3d，结果标题/STORY SELECT 都不再渲染（黑屏 98%），DXVK 下至少能显示标题与剧情选择；调试开关与 wined3d 改动已回退并恢复已知可用 APK。
- **#90《将军大人正值妙龄FD》**：强制 ja_JP 区域后补丁 exe 仍直接退回主界面。
- **#49《D.C.4 Sweet Harmony》**：改用 `DC4_SH-GPT4o.exe` 启动，标题正常，START → 女主角书籍选择；点击书后进入黑屏 99%（约 11% CPU），仍未解决。
- 其余 #115/#116/#22/#65/#70/#123/#4 等维持 FAIL。

**结果**：PASS 85、FAIL 42、NO_CN 3（#16/#21/#76）、ERROR 0。


## 96. 2026-12-26：FAVORITE HD 三款通过（#3/#4/#9）——FVPLoaderGui 包装器 + Sarasa 存档

**问题**：#3《星空のメモリアEH_HD》、#4《星空のメモリア_HD》、#9《映入红瞳的世界 HD》此前直接启动 `*_HD.exe` 时正文为半角假名乱码或黑屏。补丁说明要求运行 `_StartGameZH.bat`（`FVPLoaderGui.exe <exe>`）并在游戏设置选择 Sarasa Gothic 字体。

**做法（测试脚本 staging）**：
- #3/#4：把 `save/save.bin` 末尾字体名从 `ＭＳ ゴシック`（CP932，长度 14）替换为 `Sarasa Gothic SC`（长度 16），并改由 `FVPLoaderGui.exe` 启动（`FVPLOG.ini` 中已有目标 exe）；保持 zh_CN locale。
- #9：其 `save.bin` 已选 `メイリオ`，仅改为 `FVPLoaderGui.exe` 启动即可。

**验证方式**：真机手动确认：
- #3：显示中文旁白「那一夜，我和他许下了约定。」→ PASS。
- #4：标题 GAME START (2248,1638) → 中文旁白可见（「如果要找出我们……那就是当时……的初吻」）→ PASS。
- #9：启动后直接显示中文旁白「海风拂过。」→ PASS。
- #7 仍 FAIL：LE=0+删 LocaleEmulator.dll 启动器直接退出；保留 stub 并强制 zh_CN 时 loader 停在 0% CPU 不拉起子进程；ja_JP 下子进程可启动但正文仍乱码。为排查给 `resolveLaunchLocale()`/envVars 增加「torii_locale.txt 调试 locale 可覆盖 LocaleEmulator 强制 ja_JP」的行为。

**结果**：130 款全部有记录：PASS 88、FAIL 39、NO_CN 3（#16/#21/#76）、ERROR 0。


## 97. 2026-12-26：#7 星辰恋曲的白色永恒 深入排查（仍未通过）

**尝试**：
- 加 +loaddll/+seh 日志：确认 `WhiteEternityCHS.exe` 加载 `FONTCHANGER.dll` 并拉起 `WhiteEternity_FHD.exe`；但即使 hook.ini `DEBUG=1`，日志中没有任何 FONTCHANGER 的 OutputDebugString 输出。
- 加 +font 日志：`snow.ttf` 已注册为 family `snow`，但游戏进程只选择 `System`/`Tahoma`，从未请求 `snow`，说明 FONTCHANGER 的字体钩子没有生效或配置未读到。
- 修改 hook.ini：`FONTFILENAME=C:\windows\Fonts\snow.ttf`、`CHANGECHARSET=134` 均无变化；`LE=0` 并删除 `LocaleEmulator.dll` 启动器直接退回主界面；保留 stub 且强制 zh_CN 时 loader 停在 0% CPU 循环拉起自身、不启动子进程。
- 用 `torii_inject.exe` 直接注入 `WhiteEternity_FHD.exe + FONTCHANGER.dll`：子进程启动但黑屏（可能缺少 loader 的环境/参数）。
- 删除从 #3 混入的 `HoshimemoEH_HD.*`、`FVPLoaderGui.exe`、`FVPLOADER/FVPKernel/FVPLOG.ini` 后子进程可启动但黑屏 96%，说明 FVPKernel 等文件是必要的；已恢复原始 staging。
- 期间给 `resolveLaunchLocale()`/envVars 增加了「torii_locale.txt 调试 locale 覆盖 LocaleEmulator 强制 ja_JP」的行为（仅调试开关触发）。

**结果**：PASS 88、FAIL 39、NO_CN 3（#16/#21/#76）、ERROR 0。


## 98. 2026-12-26：#116 / #86 尝试 torii_nomovie 禁用 DirectShow

- **#116《APOLLOCRISIS》**：加 `/sdcard/torii_nomovie`（quartz/amstream/mciqtz32 禁用）后，字体告警 →「いいえ」仍进入房间场景但无正文、点击不推进，无变化。
- **#86《喜欢我的话就要说出来！》**：加 torii_nomovie 后直接退回 Torii 主界面（不再弹 DirectShow 警告），仍未通过。
- 两个调试文件均已清理，设备回到主界面。

**结果**：PASS 88、FAIL 39、NO_CN 3（#16/#21/#76）、ERROR 0。


## 99. 2026-12-26：#47 AnimalxPanic 直接注入 anipani.chs.dll 尝试

**尝试**：为 `anipani.chs.exe` Loader 增加 `torii_inject.exe` 包装（直接 `anipani.exe + anipani.chs.dll` 注入），真机确认 `chs dll injector: anipani.exe + anipani.chs.dll` 生效、`anipani.exe` 被拉起，但标题/免责声明/剧情仍是日文原版；说明该汉化 DLL 需要 Loader 额外初始化/参数，单纯 LoadLibrary 不够。未验证有效的包装代码已回退并恢复已知可用 APK。

**结果**：PASS 88、FAIL 39、NO_CN 3（#16/#21/#76）、ERROR 0。


## 100. 2026-12-26：#79 ラブピカルポッピー！ 标为 NO_CN

**核实**：源目录内没有任何中文补丁文件（仅日文原版 `ラブピカルポッピー！.exe`、SoftDenchi 破解 `_Crack.exe`、`winmm.dll` 及大量 BGI 脚本/资源）。用 `_Crack.exe` 启动可正常进入日文标题与姓名输入框，但无中文版本可用，按中文版测试规则改为 NO_CN。

**结果**：130 款全部有记录：PASS 88、FAIL 38、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 101. 2026-12-26：Artemis 引擎默认 1920×1080 虚拟桌面；#58 NUKITASHI2 通过

**问题**：#58《NUKITASHI2》标题画面能显示，但点击 NEWGAME/CONFIG/EXIT 全部无反应。窗口日志显示游戏窗口建在 450,235、尺寸 1292×732，比 1280×720 的虚拟桌面还大；Wine 会把客户区裁到桌面范围，鼠标坐标被钳制，按钮永远点不到。把 X 窗口挪到 0,0 或缩到 1280×720 都不能解决（Wine 不接受越界/缩小的窗口几何）。

**做法**：
- 引擎识别：Artemis 特征从「`system.ini` + `.pfs`」放宽为存在 `.pfs`（全库 10 个带 `.pfs` 的游戏均为 Artemis）；`ToriiEngineDetector.ensure()` 对缓存为兜底值 `PC` 的条目重新检测并回写，老用户无需重新导入即可自愈。
- 屏幕尺寸：`XServerDisplayActivity.resolveDefaultScreenSize()` 对 `EngineType.ARTEMIS` 返回 `1920x1080`；Artemis 不读取也不写入「学到的窗口尺寸」（窗口尺寸随桌面变化，学了会互相打架）。显式单游戏分辨率覆盖仍优先。
- 调试开关 `/sdcard/torii_screensize` 保留，便于后续排查分辨率问题。

**验证方式**：真机默认配置（无调试文件）重新启动已缓存为 PC 的 #58：日志 `engine=ARTEMIS`，桌面 1920×1080，窗口 1695×976 正常落入桌面；NEWGAME (552,1715) → SCENARIOS → 奈奈濑后记 (1478,952) → 牢房场景 → 中文对话「假面舞会·S：所以说——之前那个“作战”进展得顺利吗？」→ PASS。

**结果**：PASS 89、FAIL 37、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 102. 2026-12-26：#114 灵感满溢的甜蜜创想凸 通过 —— 跳过 EVR 动画 + 自动 Alt+Enter 全屏渲染

**问题**：#114（Artemis 64 位，D3D11）启动后卡在灰/白屏，标题与菜单都不渲染。用 `torii_file_trace` + `WINEDEBUG` 定位到两个问题：
1. 启动时播 `movie/logo.wmv`，Wine 的 EVR 滤镜（`evr.dll` + `quartz.dll`）无限循环 `filter_media_event_sink_Notify`，画面一直停在灰屏；`torii_nomovie`（禁用 quartz）会让游戏直接退出。
2. 隐藏 movie 目录后能推进到标题，但窗口模式画面仍是纯白（窗口实际为 1920×1080 桌面 + 12px 边框 = 1932×1092）；按 Alt+Enter 切到真正的 1920×1080 全屏后，中文标题、STORY SELECT、正文全部正常渲染。

**做法**：
- `ToriiGameCompat.prepare()` 新增 `prepareArtemisMovie()`：Artemis 引擎且 `movie*/` 目录里含 `.wmv` 时，把 `movie` 改名为 `movie_torii_disabled`（引擎按「没有动画」跳过），并在 `Result` 标记 `needsFullscreenToggle`。
- `XServerDisplayActivity`：带该标记时在窗口 map 后按 20s/30s/…/110s 多个时间点检查主窗口，只要窗口仍比桌面大（1932×1092）就注入 Alt+Enter；切成 1920×1080 后自动停止，不再重复发送。
- 移除排查期间加的临时调试开关（torii_hide_movie / torii_save114 / torii_listdir / torii_dxvk / torii_dxvk_log / torii_ascii_alias）。

**验证方式**：真机默认配置（ARTEMIS 默认 1920×1080、zh_CN、无任何调试文件）重新启动 #114：20s 日志 `forced fullscreen Alt+Enter win=1932x1092`，标题正常；START (168,457) → STORY SELECT → AMERI RYUUKAN (400,1143) → 选项 (1486,1124) → 中文旁白「志愿活动的合宿结束后，经过不眠不休的努力，我在蚁营里的「总国力」总算恢复到了一定程度。」→ PASS。

**结果**：PASS 91、FAIL 35、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 103. 2026-12-26：#70 牵绊闪耀的恋之伊吕波 v2.0 通过 —— 中文游戏名 exe 的 locale 识别

**问题**：#70 标题正常，但 GAME START 后正文全部渲染成 `????????`。日志显示 `locale=ja_JP.UTF-8 engine=PC`：汉化补丁把 exe 改名成简体中文游戏名 `牵绊闪耀的恋之伊吕波.exe`（原名 `mekuiro.exe`），`ToriiEnginePolicy.looksChinesePatched()` 只认 `chs/cn/汉化/中文/gpt` 等后缀和 PE 版本信息，没有识别出这是中文补丁 exe，于是按 CP932 启动，补丁文本里的简体字被转成 `?`。用 `/sdcard/torii_locale.txt` 强制 `zh_CN.UTF-8` 后正文立刻正常显示中文。

**做法**：`ToriiEnginePolicy.looksChinesePatched()` 增加对 exe 文件名（不含扩展名）的检查：文件名里出现简体专用字（`SIMPLIFIED_MARKERS`，补充了「牵绊闪吕纸术华龙图线战云」等，排除中日同形的「体」）即判定为中文补丁 exe，使用 `zh_CN.UTF-8`。

**验证方式**：`assembleRelease -PtoriiCodeOnly` 通过并安装；真机默认配置（无调试 locale）重新启动 #70，日志 `locale=zh_CN.UTF-8`；CAUTION 画面点击 → CRYSTALiA splash → 标题 GAME START (362,590) → 中文旁白「新渡户稻造在他的著作中这么写道：」→ PASS。

**结果**：PASS 92、FAIL 34、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 104. 2026-12-26：#100 / #1 / #31 排查记录（仍未通过）

- **#100《想要传达给你的爱恋》**：X'moe 汉化补丁 `Koikake_chs.exe` 启动后会拉起 `Koikake.exe`，黑屏且进程 0% CPU；按旧记录的坐标盲点公告框「复选框 (392,983) + OK (1554,1436)」后进程退出。`torii_file_trace` 显示游戏从 `.torii_run` ASCII 别名目录能读到 `Config.int`/`sena.moe`/dll 并创建 `Documents\Us_track\Koikake_chs\save\`，但随后不再有文件访问。强制 ASCII 别名（zh_CN）也会在数秒内退出。未解决。
- **#1《DRACU-RIOT!》/#31《纸上魔法使》**：KiriKiri 2 旧引擎，窗口标题/中文菜单栏正常但客户区全黑；`torii_file_trace` 显示游戏加载 `syswow64/ddraw.dll` 后走 `wined3d.dll` + `opengl32.dll`（`fixme:ddraw:DirectDrawEnumerateExA`）。真机无桌面 GL，DirectDraw→wined3d→OpenGL 路径无法出画面。尝试用调试开关把 `ddrawWrapper` 切到 `cnc-ddraw`（提取 `syswow64/ddraw.dll`），窗口尺寸有变化但客户区仍黑，未确认 cnc-ddraw 是否真正被加载。临时调试开关已移除。
- 其余未通过项保持 FAIL；本轮结束状态：PASS 92、FAIL 34、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 105. 2026-12-26：构建降载 + wined3d 渲染器注册表自检

- **build.ps1**：本机构建改用 `--no-parallel --max-workers=1`、`-Dorg.gradle.jvmargs=-Xmx3g`、Kotlin 编译器 in-process，并以 BelowNormal 优先级运行，避免构建把用户电脑拖卡（CI 不受影响）。
- **forceWined3dSoftwareRenderer()**：不再只信任容器 extra 缓存，改为直接检查 `user.reg` 里 `Software\Wine\Direct3D\renderer` 的实际值，缺失/不一致时补写。真机确认当前已是 `vulkan`；#30《求神太多我的未来糟糕了》复测仍黑屏并退出（KiriKiri 旧引擎 ddraw 渲染问题未解）。PASS 92、FAIL 34、NO_CN 4。


## 106. 2026-12-26：BGI/Ethornell 默认 1920×1080 + 自动 Alt+Enter 全屏；#56 Making Lovers FD 通过

**问题**：#56 在 1280×720 桌面上能渲染中文姓名输入框，但点击「输入完了」/Enter 全无反应。日志显示 BGI 窗口固定约 1286×745（1280×720 客户区 + 边框），比桌面大，Wine 裁剪客户区/挪窗后输入坐标错位；把桌面改大后窗口能完整放下且点击恢复，但窗口只占桌面一角（且贴着右下边缘时点击仍会失效），需要 Alt+Enter 切到 1920×1080 全屏才铺满并稳定响应。

**做法**：
- `resolveDefaultScreenSize()` 对 `EngineType.ETHORNELL` 返回 `1920x1080`；ETHORNELL 不读也不写「学到的窗口尺寸」。
- `ToriiGameCompat.prepare()` 对 ETHORNELL 设置 `needsFullscreenToggle = true`，复用 #114 的定时 Alt+Enter：条件改为「窗口比桌面大」或「主窗口还没铺满桌面」时发送，切到全屏（1920×1080）后自动停止。
- `forceWined3dSoftwareRenderer()` 改为直接校验 `user.reg` 里 `renderer` 实际值（见 105）。

**验证方式**：真机默认配置（无调试文件）启动 #56：日志 `engine=ETHORNELL`、20s 时 `forced fullscreen Alt+Enter win=1286x745`，标题全屏铺满；StartGame (2096,800) → 姓名输入「输入完了」(2286,1493) → 「好的」(1276,1086) → 选女主 (876,1067) → 发型「正常的发型」(945,1448) → 中文旁白「玲奈：前辈，虽然我总是在说我这样那样不行什么的，但我也……」→ PASS。

**结果**：PASS 93、FAIL 33、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 107. 2026-12-26：#69 unless_terminalia 复测（YU-RIS 引擎，仍未通过）

- 引擎识别为 `YURIS`（根目录有 `yscfg.dat`/`YSPNG.DLL`/`unless_terminalia.exe`，与 BGI 无关；BGI 子目录是附带的另一款游戏）。
- 默认 1280×720 桌面：窗口 1245×723（高度超出 3px），标题可渲染但点击/键盘无响应。
- 用调试分辨率 1920×1080：窗口约 1295×745 黑屏；1280×724：窗口贴合桌面但同样黑屏。三种分辨率均无法进入标题菜单，维持 FAIL，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 108. 2026-12-26：#92 / #109 复测（仍未通过）

- **#92《巧克甜恋》**：新 ETHORNELL 默认 1920×1080 + 自动 Alt+Enter 后窗口能全屏，但 ja_JP 下进程直接退回主界面；强制 zh_CN 后弹出 BGI 脚本错误框 `msgwndctrl._bp IP $000002F3 Instruction $9188`（老 BGI 字体/脚本兼容问题），未解决。测试脚本未保留特殊 staging。
- **#109《樱之诗》**：在 `prepare_stage.py` 增加 SPECIAL 109，复制汉化补丁测试 1.1 的 `BGI.chs.exe` + `data01098.arc` + `data02098.260`（02098.arc）；真机全屏后开场樱花场景正常、点击可推进，但正文仍是日文（「ただ、舞い散る桜を見ている。」）。补丁 exe 为加壳 32MB（非 Enigma Virtual Box），汉化 arc 未生效，未解决。
- 当前累计：PASS 93、FAIL 33、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 109. 2026-12-26：#75 オトメ世界の歩き方 version.dll 代理实验（已回退，仍未通过）

- **尝试**：游戏目录自带 37KB AheadLib 风格 `version.dll` 代理（导出 GetFileVersionInfoByHandle 等并转发到系统 version.dll）。尝试在 `ToriiGameCompat` 里用内置原生 Windows `runtimes/syswow64/version.dll` 替换它（原文件备份为 `version.dll.torii_bak`）。
- **结果**：真机确认替换生效（`replaced version.dll proxy with native version.dll`），`无法找到函数 GetFileVersionInfoByHandle` 对话框不再出现，但游戏（KiriKiri，`otomeki.exe`）改为静默退出（ja_JP / zh_CN 均如此）——该代理同时承担补丁加载器职责（hook.ini → FONTCHANGER.dll / unencrypted.dll），替换后补丁/破解链路失效。
- **处理**：已回退替换逻辑并重新构建安装；#75 维持 FAIL，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 110. 2026-12-27：#90 将军大人正值妙龄FD EVB 解包实验（已回退，仍未通过）

- 发现补丁 `shogun_fd_cn.exe`（170MB）是 Enigma Virtual Box 加壳，`.enigma1` 里带 811 个虚拟文件（`shogun_fd_cn/` 下的中文 `.ks.scn` 脚本、字体、标题图、`ed_mit.wmv` 等共 165MB）。用 WSL evbunpack 解包后放进测试 staging 的 `shogun_fd_cn/` 目录重测。
- 结果：补丁 exe 能加载 `shogun_fd_cn.dll` 与插件（PackinOne.dll / KAGParserEx.dll），随后在 kernel32 内 `EXCEPTION_ACCESS_VIOLATION`（读 0x35E0A44）崩溃退出；游戏仍退回主界面。
- 临时把 `ToriiEnigmaCompat.MAX_EXE_BYTES` 调到 256MB 也未在真机触发解包（EVB VFS 解析不兼容该版本），已回退为 128MB 并重新构建安装；SPECIAL 90 保留了解包文件复制（测试脚本）。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 111. 2026-12-27：#97 恋慕之心的交织方式 ～愿交织的思念永恒～ 复测（仍未通过）

- `ToriiEnginePolicy` 简体字标记补充「愿/织」：中文 exe 名现在能自动识别为 `zh_CN.UTF-8`，不再走 ASCII 别名改名；#97 从「立即退出」变为进程存活（约 7–11% CPU）但黑屏。
- `+file` 日志显示 exe 加载 `d3d9.dll`(DXVK)、`d3dx9_43.dll`、`ddraw.dll → wined3d.dll → opengl32.dll`；尝试调试开关 `ddrawWrapper=cnc-ddraw` 后仍黑屏（`/sdcard/torii_ddraw` 调试开关保留）。
- 设备已清理；当前累计：PASS 93、FAIL 33、NO_CN 4（#16/#21/#76/#79）、ERROR 0。


## 112. 2026-12-27：#123 闪耀青春追逐记 EVB 解包实验（已回退，仍未通过）

- 发现中文补丁 `闪耀青春追逐记.exe`（87MB）是 Enigma Virtual Box 加壳（`.enigma1`），VFS 共 1516 个文件 / 187MB：`Project/`（中文脚本、AppConfig.tjs、字体等）、`addition/staff.png`、`krkrpatch.dll`。
- 真机启动时 `ToriiEnigmaCompat` 成功解出 1515 个非 dll 文件（日志 `extracted 1515 Enigma virtual file(s)`）；临时放开 `.dll` 限制后补解出 `krkrpatch.dll`（`extracted 1`）。
- 结果：补丁文件解出后游戏进程 92% CPU 运行十几秒后以 C++ 异常（`e06d7363`）退出；未解包前则是「标题画面可见但无菜单，点击退出」。`.dll` 提取放开未带来通过且可能影响其他 EVB 游戏，已回退为跳过 exe/dll 并重新构建安装。设备已清理；当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 113. 2026-12-27：发现 cnc-ddraw 在精简 APK 中从未真正生效（#31 复测仍黑）

- 精简 APK（`-PtoriiCodeOnly`）会剔掉 `*.tzst`，`dxwrapper/cnc-ddraw-6.6/ddraw.tzst` 只存在于 RuntimePack；真机 RuntimePack 的 `dxwrapper/` 里只有 d7vk/d8vk/dxvk/vkd3d，**没有 cnc-ddraw-6.6**。因此 `ddrawWrapper=cnc-ddraw` 时 `ddraw.tzst` 提取静默失败，syswow64/ddraw.dll 一直是 Wine 内置版（466944 字节），此前 cnc-ddraw 测试全部无效。
- 手动把 `cnc-ddraw-6.6`（ddraw.tzst/ini/Shaders）推进 RuntimePack 后复测 #31：`ddrawLen=378880`（cnc-ddraw 真正装上），但 KiriKiri 窗口仍只有中文菜单栏、客户区全黑（进程 0% CPU），说明 #31 的黑屏不只是 ddraw 渲染问题。
- 测试用的 `/sdcard/torii_ddraw` 调试开关、ddraw 长度日志、marker 重试逻辑与 RuntimePack 临时文件均已清理/回退，APK 已重新构建安装。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 114. 2026-12-27：#41 kokonatsu 在 cnc-ddraw 真正生效下复测（仍黑屏）

- 把 `cnc-ddraw-6.6` 推进 RuntimePack 并确认容器里 `syswow64/ddraw.dll` 已是 cnc-ddraw（cacheId `...-cnc-ddraw`，`changed=false`）后复测 #41《kokonatsu》（CATSYSTEM2，ja_JP）：进程存活（约 7–11% CPU，256MB 内存）但画面仍全黑，无窗口内容。
- 结论：CATSYSTEM2 黑屏也不是单纯 DirectDraw→wined3d GL 的问题，cnc-ddraw 不能解决；临时调试开关、RuntimePack 临时文件已清理，APK 重新构建安装。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 115. 2026-12-27：#116 爱因斯坦携爱敬上 APOLLOCRISIS 复测（Siglus，仍黑屏）

- 汉化补丁 004_220428 自带 `SiglusEngine_cn_220428.exe` + `Scene.cpk`/`Gameexe.cpk`/`einsteinAP.cpk`/`dat/`，不是 SiglusUniversalPatch 注入路径（根目录没有该 DLL，ToriiSiglusCompat 不介入）。
- 真机启动后窗口黑屏、进程约 11% CPU；`torii_file_trace` 12 秒写了 37.9 万行，绝大多数是反复打开 `\??\NUL`，末尾才读到 `einsteinap.cpk`/`Scene.cpk`/`dat/mode.cgm`/`tcdata.tcr`/`savedata/*.sav`；缺失文件里有 `SiglusDebugger3.dll` 和 `SiglusEngine_cn_220428.JPN/.JP`。疑似引擎卡在 NUL 循环里，未解决，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 116. 2026-12-27：#100 想要传达给你的爱恋 ja_JP 复测（仍黑屏）

- 强制 `ja_JP.UTF-8` 后 `Koikake_chs.exe` 直接退出（无 Koikake.exe 进程），黑屏；此前记录的「可见的乱码公告框」在当前精简包 + RuntimePack 环境下无法复现。未解决，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 117. 2026-12-27：#115 爱因斯坦携爱敬上 zh_CN 复测（更差，仍黑屏）

- ToriiSiglusCompat 合并 `补丁/Einstein Final Patch` 并注入 `SiglusEngine.exe` 成功，但强制 `zh_CN.UTF-8` 后直接黑屏（ja_JP 下至少能显示中文标题与 PROLOGUE 教室）。说明 Siglus 补丁仍依赖日文区域，之前「无正文」问题不是 locale 引起。未解决，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 118. 2026-12-27：#86 喜欢我的话就要说出来！ 跳过 movie 复测（仍黑屏）

- `applyMovieSkipSwitch()` 之前只认大写的 `MOVIE` 目录，#86 的视频在 `movie/`（58 个 mpg/wmv）导致 `torii_skip_movie` 无效；已改为大小写不敏感匹配 gameDir 下的 `movie` 目录。
- 真机带 `/sdcard/torii_skip_movie` 启动 #86：日志 `skipped 58 movie files in .../movie`，进程存活但 0% CPU 全黑（此前是 DirectShow 警告 → 字体警告 → 白屏）；仍未通过，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 119. 2026-12-27：#68 otorena AI 补丁复测（仍黑屏）

- 之前 staging 选的是原版 `otorena.exe`（`locale=ja_JP`）。改为 AI 补丁的 `otoren_sonnet.exe`（文件名含 sonnet，自动识别 `zh_CN.UTF-8`），并去掉 `patch.tjs` 里引用的不存在插件 `layerExMovie.dll`（原版插件目录只有 csvParser/extrans/fstat/layerExImage/layerExSave/windowEx/krmovie/wumsadp/wuvorbis）。
- 真机结果：窗口标题变成中文补丁标题「★大小姐的居家辅导教室 claude-3.7-sonnet by 御爱同萌★」，但客户区仍全黑、进程存活，wine err 日志无脚本异常。未解决，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 120. 2026-12-27：#68 otorena 1920×1080 复测（仍黑屏）

- 用 `/sdcard/torii_screensize=1920x1080` 复测 #68（otoren_sonnet.exe + 去掉 layerExMovie 的 patch.tjs，zh_CN）：窗口按 1600×900 级别铺到桌面宽度，但客户区仍全黑，进程运行。1920 桌面不能解决。设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 121. 2026-12-27：#54 Magical_Charming 在 Ethornell 1920+自动全屏下复测（仍黑屏）

- 新 ETHORNELL 默认 1920×1080 + 定时 Alt+Enter 已生效（日志多次 `forced fullscreen Alt+Enter win=1286x745`，20/30/40s 三次），但游戏不响应 Alt+Enter（窗口始终 1286×745），进程约 52% CPU 持续空转、画面全黑，仍卡在 BGI 字体/初始化阶段。未解决，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 122. 2026-12-27：清理共享 prefix 里残留的其他游戏字体（#54 复测仍黑）

- **发现**：Torii 所有游戏共用一个 Wine prefix，`ToriiFontSetup.ensureGameFonts()` 会把各游戏目录里的字体复制进 `drive_c/windows/Fonts` 并写注册表，但从不清理；之前测试 #41 留下的 `MSGothic_SimHei_cnjp.ttf`（family 也叫 MS Gothic/ＭＳ ゴシック）等 42 个游戏字体一直残留在 prefix 里，可能污染后面游戏的字体匹配。
- **做法**：`ensureGameFonts()` 改为先收集当前游戏字体名，把 Fonts 目录里不属于当前游戏的普通字体文件（rootfs/系统字体都是符号链接，不受影响）删掉，并用 `ToriiRegistryFile.removeStringValuesByData()` 清理 system.reg/user.reg 的 Fonts 注册，再调用 `ensureSystemFonts()` 补回系统字体链接。
- **验证**：#54 启动日志 `removed stale game font(s): [couri.ttf, ..., MSGothic_SimHei_cnjp.ttf, ...]`（42 个）；但 #54 仍黑屏、约 55% CPU 空转，未解决。设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 123. 2026-12-27：#92 巧克甜恋 在字体清理后复测（仍 BGI 错误）

- 默认（ja_JP，`ac_chinese.exe` 未命中中文标记）直接退回主界面；强制 `zh_CN.UTF-8` 后仍弹 BGI 错误框 `msgwndctrl._bp IP $000002F3 Instruction $9188`（与清理共享 prefix 残留字体前一致）。说明该错误不是别的游戏残留字体污染导致。未解决，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 124. 2026-12-27：#7 星辰恋曲的白色永恒 save.bin 字体 + 直启 FHD 实验（已回退，仍未通过）

- 查到原补丁备份 `汉化补丁备份/` 里有 `snow.ttf`、`WhiteEternity.hcb`、`LoaderDll.dll`、`LocaleEmulator.dll`、`hook.ini`（与根目录一致），并参考 #3/#4 的做法把 `save/save.bin` 末尾字体从 `ＭＳ ゴシック` 改成 `Sarasa Gothic SC`（`\x10\x00Sarasa Gothic SC\x00`），试了直接启动 `WhiteEternity_FHD.exe` 与经 `WhiteEternityCHS.exe`（zh_CN / ja_JP）三种方式。
- 结果均黑屏（`WhiteEternity_FHD.exe` 存活、约 4% CPU），wine err 日志无异常；`snow.ttf` 注册返回 false、`Sarasa Gothic SC` 注册成功。未解决，SPECIAL 7 已恢复原样，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 125. 2026-12-27：#47 AnimalxPanic 加载细节（原生 version.dll / 补丁 DLL / 日文标题）

- 带 `+file,+loaddll` 追踪 #47：`anipani.chs.exe`（Loader）先后加载 `anipani.chs.dat`（作为主镜像映射到 0x400000）与 `anipani.chs.dll`（native），但 `VERSION.dll` 走的是 Wine builtin；标题画面已经是中文视口全屏，但菜单文字仍是日文（前回の続きから / 最初から始める…）。
- 试把内置原生 `runtimes/syswow64/version.dll` 复制到游戏目录（调试开关 `torii_native_version`）：确认 `Loaded C:\Galgame\AnimalxPanic\VERSION.dll: native` 成功，但标题仍是日文，说明补丁 DLL 失效原因不在 version.dll。调试开关已移除，APK 重新构建安装，设备已清理。
- 另发现 `RuntimeDllInstaller.install()` 每次启动都有 4 个文件复制失败日志（syswow64/mfc42.dll、mfc42u.dll、mfc71.dll、vccorlib120.dll），后续可单独排查。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 126. 2026-12-27：修复 RuntimeDllInstaller 资产路径 bug（mfc42/mfc42u/mfc71/vccorlib120 一直装不上）

- **根因**：`RuntimeDllInstaller.install()` 调用 `assetLength()`/`copyAsset()` 时传的是 `dir + "/" + name`（如 `syswow64/mfc42.dll`），少了 `runtimes/` 前缀，`AssetManager.open()` 抛 `FileNotFoundException`；已有旧文件因 `assetSize <= 0` 被跳过才没暴露，后来新增的 4 个 DLL（mfc42.dll/mfc42u.dll/mfc71.dll/vccorlib120.dll）每次启动都复制失败。
- **修复**：改用 `ASSET_ROOT + "/" + dir + "/" + name`；`copyAsset()` 增加失败日志、先清理残留 `.torii_part`、rename 失败也记录。
- **验证**：真机日志 `runtime dlls installed into .../drive_windows`，4 个 DLL 安装成功；#92 复测仍为 BGI `msgwndctrl._bp IP $000002F3 Instruction $9188` 错误框（与 mfc42 无关）。设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 127. 2026-12-27：#110 添いカノ 去掉 StringReloads d3d9 代理复测（仍黑屏 100% CPU）

- 猜测补丁的 `d3d9.dll`（StringReloads .NET 代理）在无 Wine Mono 时让游戏黑屏；staging 删除 `d3d9.dll` 后改用 DXVK 测试：Soikano.exe 仍 100% CPU、黑屏（与前次一致），说明卡死不在 SRL 的 d3d9 代理。SPECIAL 110 已恢复原样，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 128. 2026-12-27：#94 常轨脱离creative 用未加壳备份 exe 复测（仍退出）

- 发现补丁的 `hamidashi.exe`（196MB）是 Themida 加壳（`.themida/.boot`），`hamidashi.exe.backup`（5.15MB）是未加壳原版 exe。staging 复制 backup 为 `hamidashi_orig.exe` 启动（新 ARTEMIS 识别 + 1920×1080 已生效，日志 `engine=ARTEMIS`）。
- 真机：`hamidashi_orig.exe` 启动约数秒后静默退出（wine err/seh 无异常记录，经 `.torii_run` 别名目录启动），未进入画面。未解决，SPECIAL 94 已移除，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 129. 2026-12-27：#49 D.C.4 Sweet Harmony 禁 DirectShow 复测（更差，退出）

- 假设选完女主后的黑屏是过场视频卡死，尝试 `/sdcard/torii_nomovie`（quartz=d;amstream=d;mciqtz32=d）启动：原版 `DC4_SH.exe`（ja_JP）与中文补丁 `DC4_SH-GPT4o.exe`（zh_CN）都直接退出无窗口，说明该游戏启动阶段依赖 DirectShow/quartz，禁用不可行。未解决，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 130. 2026-12-27：#47 AnimalxPanic ja_JP 复测（补丁仍未生效）

- 之前已确认 ETHORNELL 1920+自动全屏能让 #47 全屏显示标题（日文）。本轮强制 `ja_JP.UTF-8` 再测：引擎 ETHORNELL、locale=ja_JP，标题仍为日文（前回の続きから/最初から始める…），anipani 进程约 70% CPU。说明补丁失效与 locale（zh_CN/ja_JP）无关。未解决，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 131. 2026-12-27：#86 喜欢我的话就要说出来！ 清理残留字体后复测（退出，仍未通过）

- 日志确认共享 prefix 残留字体清理生效（`removed stale game font(s): [NotoSansSC-Bold.otf]`），但 #86 启动后进程退出、黑屏（未再出现之前的 DirectShow/字体告警），仍未通过。设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 132. 2026-12-27：#31 纸上魔法使 改 d7vk（DirectDraw→Vulkan）复测（仍黑屏）

- RuntimePack 里有 `d7vk-2.1.tzst`（syswow64/ddraw.dll），用 `/sdcard/torii_ddraw=d7vk` 调试开关走 D7VK 分支复测 #31：确认 `ddrawWrapper=d7vk`、dxwrapper changed=true 并提取 d7vk；画面仍只有中文菜单栏、客户区全黑，进程随后退出。说明 KiriKiri 2 旧引擎黑屏也不是 ddraw 渲染后端问题。调试开关已移除，APK 重新构建安装，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 133. 2026-12-27：#31 纸上魔法使 原版 exe 复测（仍失败）

- 尝试绕开加顶栏的 `紙の上の魔法使い_cn.exe`，用原版 `紙の上の魔法使い.exe` + `dtcn.xp3`/`patch.xp3` 启动（ja_JP 与 zh_CN 都试）：进程启动后很快退出、画面全黑（zh_CN 下画面 12541 字节仍无内容），未能进入标题。说明原版 exe 也跑不起来，问题不在 `_cn.exe` 顶栏补丁。SPECIAL 31 已移除，设备已清理。当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 134. 2026-12-27：#31 纸上魔法使 改 wined3d GL 渲染器 + EGL 桥复测（仍黑屏）

- 用 `/sdcard/torii_ddraw_gl` 把 wined3d renderer 从 vulkan 切到 gl（配合 rootfs 里的 libEGL 桥）复测 #31：日志确认 `wined3d renderer vulkan -> gl`；画面仍只有中文菜单栏、客户区全黑，进程随后退出。未解决，调试文件已清理，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 135. 2026-12-27：#97 恋慕之心的交织方式 FD 在 cnc-ddraw 真正生效下复测（仍黑屏）

- 此前 #97 的 cnc-ddraw 测试发生在 RuntimePack 还没有 cnc-ddraw 的时候（无效）；本轮把 cnc-ddraw-6.6 推进 RuntimePack、设置 `/sdcard/torii_ddraw=cnc-ddraw` 后复测：日志 `ddrawWrapper=cnc-ddraw`、缓存重建、提取成功；画面仍全黑，进程存活约 7% CPU。说明 Emote 引擎黑屏也不是 ddraw 后端问题。调试开关/RuntimePack 临时文件已清理，APK 重新构建安装，设备已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 136. 2026-12-27：Windows 版本（win7/winxp）假设复测 #92 / #54（无效，开关已移除）

- **假设**：默认 `win10` 可能让老 BGI/Ethornell 引擎（#92 巧克甜恋的 `msgwndctrl._bp` 错误、#54 Magical_Charming 黑屏）走错系统分支。
- **做法**：加临时调试开关 `/sdcard/torii_winver.txt`（写 `HKCU\Software\Wine` 的 `Version`）复测：#92 在 `win7`、`winxp` 下仍失败（与之前一致）；#54 在 `win7` 下仍黑屏无中文。无效。
- **收尾**：调试开关已从 `XServerDisplayActivity` 移除，APK 重新构建安装，设备调试文件已清理。
- 当前累计：PASS 93、FAIL 33、NO_CN 4、ERROR 0。


## 137. 2026-12-27：DirectDraw→wined3d→GL 黑屏根因证据链；清理诊断残留（win7 注册表）

- **顺带修复**：之前测 `torii_winver` 后共享 prefix 里残留了 `HKCU\\Software\\Wine\\Version=win7`，导致 #58/#70 一度变成黑屏/乱码假失败。临时加代码把它恢复成 `win10` 并写完即删；#58（标题中文菜单 → NEWGAME → SCENARIOS → 牢房剧情画面）与 #70（中文标题 / 从头开始）经截图复核恢复 PASS。
- **#41/#128/#113 等 DirectDraw 黑屏的明确根因**：`WINEDEBUG=+wgl,+err,+d3d,+ddraw` 日志显示 `wined3d_caps_gl_ctx_create getting context...` 后卡在 win32u `display_funcs_init` → winex11 `X11DRV_WineGL_InitOpenglInfo`（GLX 查询阶段），X 连接被关闭后才打印 `Failed to find a suitable pixel format`；EGL 桥的 eglChooseConfig 从未被调用（`init_egl_platform` 要等 drink pOpenGLInit 成功才拿到 `p_init_egl_platform`）。临时给 `libEGL.so.1` 加日志/自测确认：XOpenDisplay/glXQueryVersion/glXChooseVisual/glXCreateContext/glXMakeCurrent 单独调用都能返回，但通过 x86_64 winex11 走 GLX 时会卡住；glXMakeCurrent 用真实窗口后 gladio libGL 后续 GLX 查询返回 NULL，疑似 GLX/X11 协议状态问题。未解。
- **WINE_D3D_CONFIG 实验**：注册表 `Software\\Wine\\Direct3D\\renderer` 并不决定渲染器，真正生效的是环境变量 `WINE_D3D_CONFIG=renderer=vulkan`。切到 wined3d Vulkan 后 #41 不再卡 GL 上下文，但 ddraw 交换链失败：`Image count 1 is not supported (3-16)`、`Unsupported alpha mode, 0xa`（`Failed to create a Vulkan swapchain`），仍黑屏；且 #128 也因同一路径失败。实验代码已回退。
- **清理**：`libEGL.c` 诊断改动与 `libEGL.so.1` 资产已 `git checkout` 还原（87680 字节），`WINE_D3D_CONFIG`、winver、临时注册表恢复代码全部移除；APK 重新构建安装，设备 `/sdcard` 调试文件与 Galgame 目录已清理。`#128`（突然之间发现我已恋上你）在干净构建下复测为黑屏，移回 FAIL 列表。
- 当前累计：PASS 91、FAIL 35、NO_CN 4（#16/#21/#76/#79）、ERROR 0。剩余 FAIL：1、7、22、28、30、31、41、47、49、54、65、68、69、73、75、77、83、86、90、92、94、96、97、100、109、110、111、112、113、115、116、120、121、123、128。


## 138. 2026-12-27：cnc-ddraw 真正以 native 加载（system32）后 #41/#31 仍黑屏

- **发现**：实验性 wow64 下 32 位游戏实际从 `C:\windows\system32` 加载 `ddraw.dll`（日志 `Loaded ... system32\ddraw.dll ...: builtin`）。cnc-ddraw 的 `ddraw.tzst` 只解到 `syswow64/ddraw.dll`，且没有 `ddraw=n,b` 覆盖，所以之前所有「cnc-ddraw 已生效」的测试其实加载的都是 Wine builtin ddraw；RuntimePack 的 `dxwrapper/cnc-ddraw-6.6/ddraw.tzst` 还需要放到对应子目录（`RuntimePack.open` 按完整 asset 路径映射，不是扁平名）。
- **复测**：临时开关把 cnc-ddraw 解到 system32 + `WINEDLLOVERRIDES+=ddraw=n,b` + ddraw.ini `renderer=gdi, windowed=true`，日志确认 `Loaded L"C:\windows\system32\ddraw.dll" ...: native`；#41 kokonatsu 仍黑屏（仅侧栏），#31 纸上魔法使仍只有中文菜单栏 + 黑客户区。说明 DirectDraw 黑屏不只是 ddraw 渲染后端问题（GL/Vulkan/cnc-ddraw GDI 都黑）。临时开关、asset 改动、RuntimePack 测试文件全部回退/清理，APK 重装，设备已清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 139. 2026-12-27：D7VK 真正以 native 加载（system32 + ddraw=n,b）后 #41/#31 仍走 wined3d GL 卡死

- 用临时开关把 d7vk-2.1 解到 system32 并加 `WINEDLLOVERRIDES+=ddraw=n,b`。日志确认 `Loaded C:\windows\system32\ddraw.dll ...: native`、并加载了 vulkan-1/winevulkan/DXVK d3d9 native；但 d7vk 还会加载 `ddraw_.dll`（Wine builtin），随后 `opengl32.dll/wined3d.dll` 仍被载入，最终仍停在 `wined3d_caps_gl_ctx_create Failed to find a suitable pixel format`（GL 上下文阶段），#41 黑屏、#31 菜单栏+黑客户区不变。之前 D7VK/cnc-ddraw 测试的「无效」结论已修正为：现在确实 native 加载，但 ddraw 旧接口仍回落到 wined3d GL 路径。
- 临时开关与代码全部回退，APK 重装干净，设备清理。当前累计：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 140. 2026-12-27：#83 八卦恋爱 ja_JP 复测（错误框消失但黑屏）

- 用 `/sdcard/torii_locale.txt=ja_JP.UTF-8` 复测 #83：之前 zh_CN 下的「AXファイルが見つかりません」不再出现，但游戏窗口客户区纯黑（只显示侧栏），与 DirectDraw/GL 黑屏同类。未解。调试文件已清理，设备已清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 141. 2026-12-27：wined3d GL 上下文卡死的更细证据（gladio GLX 能力缺陷）

- 临时给 EGL 桥加自测（先撤掉）：`glXGetFBConfigs` 在 gladio libGL 上直接返回 `NULL`（n=-1），而 `glXChooseVisual/glXCreateContext/glXMakeCurrent/glXIsDirect` 能返回；但用真实 X 窗口 `glXMakeCurrent(win)` 成功后，后续 `glGetString/glXQueryExtensionsString/glXQueryServerString` 全返回 NULL（GLX 状态已损坏）。这解释了 winex11 `x11drv_init_pixel_formats` 依赖 `glXGetFBConfigs` 必然失败，也解释了原生 gladio GLX 无法给 wined3d 提供可用像素格式。
- 尝试在 EGL 桥 `eglQueryString` 里预加载 libGL（绕过 box64 dlopen）：#41 日志仍停在 `display_funcs_init Initialized EGL library`，直到 X 关闭才打印 WineGL_InitOpenglInfo（GL version 空、GLX 0.0），说明卡点仍在 winex11 的 GLX 初始化调用本身，不是 dlopen。
- 临时桥代码/资产已全部还原，APK 重装，设备清理。当前累计：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 142. 2026-12-27：换 zink（Mesa GL）后 wgl/wined3d 不再卡死，但 DirectDraw 仍黑屏

- 临时调试开关 `/sdcard/torii_gldriver=zink` 把容器 OpenGL 驱动从 gladio 换成 RuntimePack 自带的 zink-22.2.5（`turnip,zink`）。#41 kokonatsu 日志实证：`X11DRV_WineGL_InitOpenglInfo` 成功，GL version 4.6 (Compatibility) / **GL renderer: zink (Turnip Adreno 740)**，GLX 1.4，Mesa 服务器 GLX；`x11drv_init_pixel_formats` 找到 FBConfig 0x1，`create_gl_drawable`/`wglCreateContext`/`MakeCurrent` 全部通过，wined3d 成功建 Direct3DDevice/swapchain 并正常销毁，不再卡在 `wined3d_caps_gl_ctx_create`。
- 但 #41 / #128 / #100 画面仍纯黑：wined3d 日志有 `No window for the Direct3DDevice, created hidden window` 与 `Failed to create pbuffer for memory DC`，推测 ddraw 的隐藏渲染窗口经 zink→Vulkan/GLX present 到 XServer 的链路未被 Torii XServer 合成（gladio GLX 缺 `glXGetFBConfigs` 等能力问题与 zink 不同）。
- 结论：wined3d GL 卡死可以通过 zink 绕过，但 ddraw 隐藏窗口呈现/合成仍是黑屏根因；#31 等 KiriKiri2 黑屏未进入 wgl，另有原因。临时开关已回退，APK 重装（自动恢复 gladio），设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 143. 2026-12-27：zink 下 #41 全程没有 DRI3/Present/GLX SwapBuffers 请求 —— 黑屏根因锁定在「窗口化 ddraw 不 swap」

- 给 XServer 的 `DRI3Extension.handleRequest/pixmapFromFd`、`PresentExtension.presentPixmap`、`GLXExtension` 未处理 opcode 加临时日志，并用 `/sdcard/torii_gldriver=zink` 复测 #41：logcat 中没有任何 ToriiX11 请求记录（DRI3、Present、GLX 未处理 opcode 均为 0），说明 Mesa zink 的 GL 渲染从未向 XServer 提交呈现。
- 结合 wined3d 日志与 gladio 侧注释：窗口化 DirectDraw（`SetCooperativeLevel` flags 0x8）把 primary/front buffer 当绘制目标（FBO 0 + glFlush），**从不调用 glXSwapBuffers**。gladio 在 `gd_presentIfFrontBufferBound` 里专门在 flush/blit 边界把默认帧缓冲内容推给窗口 Drawable；Mesa zink 没有这个钩子，FBO 0 内容不会呈现到 XServer 的隐藏窗口 Drawable，于是 ddraw 复制出来仍是全黑。
- 临时日志与开关已全部回退，APK 重装干净，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 144. 2026-12-27：virgl（Mesa virpipe）驱动复测 #41（仍黑屏）

- 用临时 `/sdcard/torii_gldriver=virgl`（RuntimePack virgl-23.1.9 + VirGLRendererComponent）复测 #41：客户区仍纯黑。临时开关已回退，APK 重装并自动恢复 gladio，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 145. 2026-12-27：Wine 源码确认窗口化 ddraw 走「front buffer 直写」而非 SwapBuffers

- 对照 Wine 10.10 源码 `dlls/ddraw/surface.c`：`ddraw_surface_Unlock()` 对 PRIMARYSURFACE 调 `ddraw_surface_update_frontbuffer(surface, ..., swap_interval=0)`；窗口化（非 EXCLUSIVE）路径直接 `wined3d_device_context_blt` 到 `wined3d_swapchain_get_front_buffer()`，因为 `swap_interval==0` **不会调用 `wined3d_swapchain_present()`**。只有 Flip（全屏独占）传非 0 swap_interval 才会走 `swapchain_gl_present → wglSwapBuffers`。
- 因此窗口化 DirectDraw 依赖 GL 实现支持直接画 front buffer / 即时呈现：gladio 用 `gd_presentIfFrontBufferBound` 在 flush 边界手动推帧，Mesa zink 的 GLX 前端则没有这个能力（FBO 0 直写不会进 XServer），这就是 #41/#128/#100/#113 等在 zink 下仍黑屏的最终原因。
- 当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 146. 2026-12-27：zink + 去掉 explorer 虚拟桌面复测 #41（仍黑屏）

- 临时开关尝试 `wine winhandler.exe ...`（不经 `explorer /desktop=nogui` 虚拟桌面）+ zink 复测 #41：仍纯黑。临时开关全部回退，APK 重装并恢复 gladio，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 147. 2026-12-27：#120 近月 1920×1080 桌面复测（分辨率提示消失，弹起動設定空白框）

- 用 `/sdcard/torii_screensize=1920x1080` 复测 #120：之前的「解像度が足りない…」提示框消失，但游戏弹出标题为「起動設定」的小对话框（内容空白、右下两个黑按钮），多次点击按钮无响应，游戏主窗口仍黑。临时开关/点击覆盖已清理，设备已清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 148. 2026-12-27：#112 灰色的果实 确认 exe 是 Themida 加壳的 cs2.exe

- 重新检查源目录：`グリザイアの果実/灰色的果实_汉化补丁.exe` 不是 WinRAR SFX，7z 识别其 PE 版本信息为 Cat System 2 的 `cs2.exe`（Ares inc.），并含 `.themida/.boot/.loadcon` 节区，即汉化补丁给 cs2.exe 套了 Themida；目录里没有其他可执行 exe，只有 `汉化补丁备份/UPDATE00.INT` 等数据文件。Themida 加壳 exe 在 Wine/box64 下无法正常启动（与 #94 同类），未解。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 149. 2026-12-27：#22 ライムライト・レモネードジャム 汉化启动器崩溃与 KiriKiri Z D2D 黑屏

- `+err,+seh,+loaddll` 复测 #22：`start_game_limelight_lj_cn.exe` 能拉起 `limelight_lj_Crack.exe`，KrkrPatch.dll/版本代理加载并解出临时 dll，随后加载 KiriKiri Z 的 `plugin/DrawDeviceD2D.dll`、DXVK d3d11/dxgi/d3d10core 与系统 `D2D1.DLL`，紧接着抛出 C++ 异常 `e06d7363` 退出。
- 去掉全部汉化补丁文件只跑原版 `limelight_lj.exe`：同样纯黑不透画面（与 #83/#90 等 KiriKiri Z 类黑屏一致），说明除汉化 hook 抛异常外，KiriKiri Z 的 Direct2D 渲染路径在本机也不出画面。staging 已还原，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 150. 2026-12-27：#22 切 DXVK 2.4.1 复测（仍失败）

- 用临时 `/sdcard/torii_dxvkver=2.4.1` 把 DXVK 从 1.10.3 换成 RuntimePack 的 2.4.1 后复测 #22：仍不进画面/无中文剧情。说明 KiriKiri Z DrawDeviceD2D 的失败与 DXVK 版本无关（仍指向 Wine 内置 D2D1 与 DXVK 组合问题）。开关已回退，APK 重装，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 151. 2026-12-27：#92 巧克甜恋 删除游戏自带 BGI.gdb 后可进标题（简体中文仍黑屏）

- **发现**：#92 游戏目录自带的 185KB `BGI.gdb` 会导致启动报 `msgwndctrl._bp IP $000002F3 Instruction $9188` 错误框；在 staging 里删掉它，让 Torii `ToriiCompatAssets` 部署通用 `compat/BGI.gdb`（234KB，来自 #109 经验）后，错误框消失，正常显示标题画面、`最初から始める` → 语言选择菜单（簡體中文/繁體中文/日本語）→ 选任一语言后可进入剧情。
- 但：选「日本語」进入剧情显示日文；选「繁體中文」会回到标题但剧情仍是日文；选「简体中文」后窗口变纯黑（进程存活、20%+ CPU），无法显示中文正文。推测简体/繁体语言资源或字体（如微软雅黑）在 Wine/当前 BGI.gdb 下加载异常，简体分支甚至卡死。
- 临时 staging 修改（SPECIAL 92 删除 BGI.gdb）保留在本地测试配置中；临时点击覆盖/run_one 改动已清理，设备已清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 152. 2026-12-27：#28 根暗なクラスメイト Nekura_CHS.dll loader_init 栈溢出诊断

- `+loaddll,+err` 复测 #28：`根クラ_CHS.exe` 加载同目录 `Nekura_CHS.dll`（仅依赖 KERNEL32/USER32/GDI32）后，在 Wine loader 初始化 DllMain 阶段报 `RtlLeaveCriticalSection ... is not acquired`，随后 `loader_init "Nekura_CHS.dll" failed to initialize`，状态码 `c00000fd`（STATUS_STACK_OVERFLOW），进程退出。说明该 AI 汉化补丁 DLL 在 Wine/box64 下初始化即栈溢出，不是缺运行库（README 提到的 VC++ 运行库 Torii 已装齐，且 DLL 本身不导入 CRT）。未解。设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 153. 2026-12-27：#75 オトメ世界の歩き方 补丁 DLL 的 VC 运行库诊断（仍 _invalid_parameter 崩溃）

- `+loaddll,+err` 复测 #75：补丁 `VERSION.dll` 成功链式加载 `FONTCHANGER.dll` 与 `unencrypted.dll`，但当时 system32 里没有原生 VC 运行库，`vcruntime140.dll`/`MSVCP140.dll` 走的是 Wine builtin；随后 `err:msvcrt:_invalid_parameter` 并抛 `0xc0000417` 崩溃。
- 尝试把 RuntimeDllInstaller 的 32 位运行库镜像进 system32 并对 VC DLL 加 `WINEDLLOVERRIDES=n,b`：日志确认 `system32\VCRUNTIME140.dll`/`MSVCP140.dll` 已按 native 加载，但仍在 ucrt API-set（`api-ms-win-crt-*` → builtin ucrtbase/msvcrt）里触发 `_invalid_parameter` 崩溃（补丁 DLL 依赖 `api-ms-win-crt-*`，本机没有原生 ucrtbase）。未解；临时改动已全部回退，APK 重装干净，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 154. 2026-12-27：#75 尝试验证原生 ucrtbase 方案（失败，已回退）

- 尝试把 Windows 11 SysWOW64 的 native `ucrtbase.dll` 加进运行库并加 `ucrtbase=n,b` 覆盖：Wine 内置 `start.exe/sechost/advapi32` 等依赖 ucrtbase，加载该 native 版本报 `error c000007b`，连 wineboot/start 都起不来（native UCRT 与 Wine 内置 DLL 的 API/ABI 不兼容）。已移除该资产与覆盖、回退 RuntimeDllInstaller 镜像改动，APK 重装干净，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 155. 2026-12-27：#75 复测发现上次 ucrtbase 实验残留污染容器 system32（已清理）

- 再次复测 #75 时发现 wineboot/start.exe 报 `Loading library ucrtbase.dll ... failed (error c000007b)`：上一轮测试复制进容器 `drive_c/windows/system32` 的原生 ucrtbase 等运行库残留，被 Wine 默认加载后破坏内置 DLL 依赖。
- 已临时加清理代码从容器 system32 删除这批镜像文件并运行一次生效，随后移除临时代码、重装干净 APK、清理设备。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 156. 2026-12-27：#75 二进制 NOP 掉三补丁 DLL 的 _invalid_parameter 调用（仍退出）

- 反汇编定位 `version.dll` 18 处、`FONTCHANGER.dll` 67 处、`unencrypted.dll` 74 处 `_invalid_parameter_noinfo_noreturn` 调用（IAT 分别 0x10007154/0x10012264/0x1001114c），用二进制补丁 NOP 掉全部 159 处后复测 #75：仍启动即退出未进 XServer。实验补丁文件在 `.local-device/extras/75/`（未进仓库），staging 已还原，设备清理。当前累计不变：PASS 91、FAIL 35、NO_CN 4、ERROR 0。


## 157. 2026-12-27：#92 巧克甜恋简体中文修复（字体别名）+ 子代理根因调查

- 子代理反汇编确认 #92 简体分支黑屏根因：游戏自带 BGI.gdb 语言配置为简体(3)且字体校验和指向「微软雅黑」；BGI 的 `system/ipl._bp` 枚举字体后按名字找「微软雅黑/Microsoft YaHei」，找不到时 `grp2_window_font_set` 触发 `msgwndctrl._bp IP $2F3` 错误框/黑屏。Torii 的 FontSubstitutes 只影响 CreateFont 替换，不会进入 GDI 字体枚举，所以仅靠现有 Noto 替换无效。
- 修复：用 OFL 许可的 Sarasa Gothic SC 生成 GB2312+t 假名/标点子集并改家族名为「微软雅黑」的 TTF（`android/app/src/main/assets/runtimes/fonts/msyh_alias.ttf`，约 2.1MB）；`ToriiFontSetup.ensureSystemFonts(context, container)` 每次启动把该字体装入 Wine Fonts 并注册 `微软雅黑 (TrueType)`，同时 `ensureGameFonts` 清理旧字体时豁免它。`ToriiGameCompat` 传入 Context。
- 验证：真机使用 ToriiFontSetup 安装的别名字体 + #92 **原版自带 BGI.gdb**（staging 不再删除/替换任何字体文件）：启动正常，标题显示中文「巧可甜恋」，点「从最初」直接进入简体中文剧情（「在Setaria开完圣诞派对后，我一个人悠闲地呆着。」）。#92 记录为 PASS。
- 另：子代理反汇编 #75 确认崩溃根因是 FONTCHANGER.dll 的 CreateWindowExA hook 在 ACP=936/932 下把 64/57 字节窗口标题写进 50 字节栈缓冲，被 Wine ucrtbase strcpy_s 拦截抛 0xc0000417；建议改 CHANGEWINDOW=0 或优先 `otomeki_ckr.exe`（真机复测 otomeki_ckr 在 ja_JP/zh_CN 仍黑屏，继续保留 FAIL）。
- 当前累计：PASS 92、FAIL 34、NO_CN 4、ERROR 0。


## 158. 2026-12-27：子代理并行调查 #1/#31/#65/#73、#22/#83/#90、#115/#116/#109 根因

- 老 KiriKiri2（#1/#31/#65/#73/#68）：exe 含 `PassThroughDrawDevice`/`DirectDrawCreate` 无 `Direct3DCreate9`，默认 d3d/ddraw；WSL 9 下 `-dbstyle=gdi` 可走 GDI 渲染。真机接入 extraExecArgs 后命令确已带 `-dbstyle=gdi`，但 #31/#1 仍黑屏（#31 仍加载 ddraw/DirectDrawEnumerateExA），实验代码已回退。
- KiriKiri Z：D2D1+DXVK 11_0 经 WSL 复现正常，e06d7363 是捕获异常；#22 真正阻碍是游戏本地 Version.dll 代理 (`Fuck_Cxdec_Check`) 在 Wine 报 Malformed exe；#83/#90 是 BasicDrawDevice d3d9/WSL 用 wined3d 通过。真机试 #22 原版 exe+tran.xp3→patch.xp3 仍退出，staging 已还原。
- Siglus #115/#116：中文补丁数据正常，失败在引擎字体枚举（缺 dat 字体/本地化 family 名，字体告警无正文）；#109 补丁 arc 是 PackFile/PACKv1 且 loader 未读取 payload，按 BGI.chs.exe 覆盖 BGI.exe + 304KB gdb + zh_CN 复测仍日文，已还原。当前累计：PASS 92、FAIL 34、NO_CN 4、ERROR 0。


## 159. 2026-12-27：#90 将军大人正值妙龄FD 改用原版 exe + 注入汉化 DLL（待真机验证）

- 问题：补丁 `shogun_fd_cn.exe`（170MB）是 EVB 壳，真机点掉 `About.aym` 警告后进程 RSS 在 1.5s 内涨到约 2.06GB（≈ `data.xp3` 1.98GB + 基线），被 HyperSentinel 杀掉。反查确认 EVB 壳只比原版 exe 多 PE 头/壳节，VFS 810 个文件（`About.aym` + `shogun_fd_cn/` 共 166MB，均未压缩）可解出；真正补丁逻辑在同名 `shogun_fd_cn.dll`：DllMain 弹 `About.aym`，Detours 钩 `MultiByteToWideChar`（→932）和游戏 RVA `0xf3a0`（存储打开），把 `shogun_fd_cn\` 下存在的文件优先重定向。
- 做法：`ToriiEnigmaCompat` 改为按 PE 头动态定位 `.enigma1`（#90 的 PE 头在 0x5000，旧代码只读前 4KB 识别不到），VFS 表与节点按需读取，未压缩节点流式拷贝（上限 512MB，不再把 170MB exe 读进内存）。`ToriiGameCompat` 识别「EVB 壳 exe + 同名 dll + 0x400 后字节一致的原版 exe」后，用 `torii_inject.exe` 注入同名 dll 启动原版 exe（非 ASCII exe 名硬链接为 `torii_orig.exe`，保持 winhandler ANSI 命令行可用）；原版 exe 缺失时记录日志并回退原 EVB 路径。
- 影响范围：`ToriiEnigmaCompat.java`、`ToriiGameCompat.java`；不新增资源，不改签名/包名。#123 等普通 EVB 仍走原解包逻辑。
- 验证：离线 javac 通过；独立运行新 `ToriiEnigmaCompat` 对 #90 EVB 解出 810 个文件 / 166,025,239 字节，与 `.local-device/extras/90` 逐文件一致；#123 EVB 解出 1515 个文件 / 187,069,363 字节。WSL Wine 9 + 原生 quartz（directshow.tzst）用 `torii_inject.exe` 注入原版 exe + `shogun_fd_cn.dll` 可过警告到中文标题，进程 RSS 约 550MB；同配置 EVB 壳也到标题但 WSL 未复现 2GB。WSL 验证 `/sdcard/torii_nomovie` 等效关闭 quartz 会报 `Cannot load krmovie.dll`（`custom.ks:78`），不能作为 #90 绕过方案。
- 真机复测（2026-12-27，0.5.55）：logcat `ToriiGameCompat: EVB shell shogun_fd_cn.exe -> inject shogun_fd_cn.dll into 将軍様はお年頃ふぁんでぃすく.exe`；进程为 `torii_inject.exe` + `torii_orig.exe`（未启动 EVB 壳），RSS 117→309→388→488→~508MB 无 OOM；点掉 `About.aym` 警告后进中文标题，GAME START → 剧情选择 → 中文正文（「在夜深人静的丑时三刻……」「他的腰际挂着两把刀……」）。#90 记 PASS。

## 160. 2026-12-27：#28 根暗なクラスメイト Nekura_CHS.dll 栈溢出修复 + X SetInputFocus 协议错位修复

- 问题：`根クラ_CHS.exe` 加载的 `Nekura_CHS.dll` 同时 hook gdi32 `CreateFontIndirectW`/`CreateFontW`，Wine builtin `CreateFontW` 再调 `CreateFontIndirectW`，DllMain 无限递归，`loader_init` 以 `c00000fd`（栈溢出）失败。打上 DLL 补丁后真机已能创建「信息」MessageBox，但 Torii XServer 收不到后续映射窗口的请求：`WindowRequests.setInputFocus` 的 `honorSetInputFocus=true` 分支把请求头第 2 字节的 `revert_to` 又当数据读了一次，多读 4 字节，整个客户端 X 请求流从该请求起错位，后续建窗/MapWindow 全部丢失，画面全黑。
- 做法：新增 `ToriiNekuraCompat`：对 SHA-256 匹配的已知 `Nekura_CHS.dll`（272384 字节）在文件偏移 0x92FF 把 `E8 7C 46 00 00` 改为 `83 C4 08 90 90`（跳过第 4 个 Detours hook，保留前面两个 push），写前备份到 `.torii_backup/`、原子替换、幂等，由 `ToriiGameCompat.prepare()` 调用。修复 `WindowRequests.setInputFocus`：请求头后只读 `focus(4)+time(4)`，`revert_to` 取 `client.getRequestData()`。
- 影响范围：`ToriiNekuraCompat.java`（新增）、`ToriiGameCompat.java`、`WindowRequests.java`；不改签名/包名/资源。
- 验证：真机 `ToriiNekura: patched Nekura_CHS.dll @0x92ff`，加载 DLL 后不再 `loader_init failed`，进程存活；修复 SetInputFocus 后中文提示框（「本补丁由jyxjyx1234制作…」）正常渲染且可点击。受时间盒限制，自动化 `run_one` 未点掉提示框（点击覆盖坐标偏差），#28 仍记 FAIL；最小目录手工点掉提示框后出现「最新バージョンではありません」并退出（最小目录缺 `*.pac`）。
- 真机复测（2026-12-27，0.5.55，完整目录）：`ToriiNekura: patched Nekura_CHS.dll @0x92ff`；点掉「本补丁由jyxjyx1234制作…」提示后出现「自動アップデート機能を有効にしますか？」（是/否），选「否(N)」进标题，GAME START → 中文正文（「樱花开始萌芽的新学期。」「我，成田日向作为高中二年级学生，第一次去上学。」），进程存活。#28 记 PASS。
- 当前累计：PASS 94、FAIL 32、NO_CN 4、ERROR 0。

## 161. 2026-12-27：#120 近月 2.2 config.txt 修复 + 中文包装 exe 优先 + 1920×1080 桌面

- 问题：近月 2.2 的 107MB `近月少女的礼仪2.2_v1.0.exe` 是 BoxedApp 包装的中文版（内含中文标题/菜单/补丁数据），同目录 4MB `月に寄りそう乙女の作法22.exe` 是日文原版。`GameData/System/config.txt`（UTF-16LE BOM+CRLF）里 `StartupBltDialog=1`、`StartupSizeCheckDialog=1`、`BitBltMode=2` 会在 Wine 下弹「起動設定」对话框（空白/无响应），1280×720 桌面还报「解像度が足りない」。
- 做法：新增 `ToriiGameDataCompat`：定位 `GameData/System/config.txt`（仅该引擎签名），发现 >=32MB 包装 exe 时把 `BitBltMode=4`、`StartupBltDialog=0`、`StartupSizeCheckDialog=0` 按原编码/BOM/CRLF 原子写回（备份 `.torii_backup/`），启动 exe 优先设为包装 exe（中文版）。`XServerDisplayActivity` 对该组合固定默认桌面 1920×1080，跳过窗口尺寸学习。
- 影响范围：`ToriiGameDataCompat.java`（新增）、`ToriiGameCompat.java`、`XServerDisplayActivity.java`；#72/#88 等同 `config.txt` 引擎无 >=32MB 包装 exe，不受影响。
- 验证：真机安装最新 APK，日志 `config keys patched=3`；包装 exe 显示中文标题「月に寄りそう乙女の作法22 ALSA 简体中文版 V1.0 by KIDFansClub」与中文菜单（继续游戏/后日谈/读取进度/设定画面/鉴赏画面/退出游戏）。点「After → 角色 → Story Select」进入正文后 OCR 为日文（`……私も、当日の予定が空いていれば、観に行きたいです`），未达到中文正文，按规则仍记 FAIL；日文原版 exe 只显示日文标题/菜单。
- 当前累计不变：PASS 92、FAIL 34、NO_CN 4、ERROR 0。

## 162. 2026-12-27：老 Borland KiriKiri2 黑屏改用 per-launch ddraw=d + 混合路径别名修复（待真机验证）


## 163. 2026-12-28：WillPlus AdvHD #96/#97 启动前写注册表预设（跳过「起動設定」/ D3D 初始化失败 4）

- 问题：#96《恋慕之心的交织方式》与 #97《恋慕之心的交织方式 ～愿交织的思念永恒～》为 WillPlus/ensemble AdvHD 引擎。容器里没有 `HKCU\Software\WillPlus\ensemble\<title>` 预设时会弹「起動設定」；Wine 下该框为空/无响应，或进入后 D3D 初始化失败（错误 4）/黑屏。
- 做法：新增 `ToriiWillPlusCompat`（由 `ToriiGameCompat.prepare()` 在 `ToriiWindowConfig.sanitize` 后调用）：
  - 识别：读 `Script.arc` 前 2KB，匹配 ASCII `ensemble\0` + AppID（`koisuru\0` → #96，`koisuru_fd\0` → #97）；备用按 exe 名精确匹配 `恋慕之心的交织方式.exe` / `恋慕之心的交织方式 ～愿交织的思念永恒～.exe`，且同目录需有 `hook.dll` 或 `cnpack`。
  - 写入：向容器 `.wine/user.reg` 的 `[Software\\WillPlus\\ensemble\\<title>]` 与 `[Software\\Wow6432Node\\WillPlus\\ensemble\\<title>]`（title 按 Wine `\xNNNN` 转义，含 #97 U+FF5E；32 位 AdvHD 进程走 WOW64 重定向，真机实际读 Wow6432Node 视图）幂等覆盖 26 项 REG_DWORD：`DisableDialog=1`、`Adapter=0`、`BackBuffer=1280×720`、`BicubicFilter=0`、`DisableAeroOff=0`、`DisplayMode_Window=0`、`GamePad=0`、`KeepAspectRatio=0`、`MaxTextureSize=16384×16384`、`NonPow2=0`、`ResumeGame=0`、`RTCount=4`、`ScreenMode=1`、`Size_Full=1920×1080`、`Size_Max=1856×1044`、`Size_Window=1280×720`、`SoftwareBuffer=1`、`VSync=0`、`WindowsPos=(-1,-1)`（`dword:ffffffff`）；`ExDevice` #96=1、#97=0。
  - `ToriiRegistryFile` 新增 `setDwordValue`/`setDwordValues` 批量写节：沿用 ISO-8859-1 字节安全读写，节头大小写不敏感匹配，只改目标节内目标值，其余字节原样保留；值已一致不重写。
- 影响范围：`ToriiWillPlusCompat.java`（新增）、`ToriiRegistryFile.java`、`ToriiGameCompat.java`、`XServerDisplayActivity.java`（wined3d renderer 双视图）、`docs/ARCHITECTURE.md`；不改 preferredExeFile/wrapper/dllOverrides，不改桌面分辨率，不影响其他游戏。
- 验证：离线 javac（JDK 17 + android-37.0/android.jar + 现有 release 产物）通过；两作真实 `Script.arc` 分别识别为 #96/#97；临时 user.reg 断言每节 26 项、`ExDevice` #96=1/#97=0、负值 `dword:ffffffff`、重复调用字节幂等、原有内容（含原始 UTF-8 字节）保留；把生成的 user.reg 追加到 WSL Wine 9 临时 prefix 后，`wine reg query` 能读到两作日文键与 `REG_DWORD` 值（`DisableDialog=0x1`、`ExDevice=0x1/0x0`、`WindowsPos.x=0xffffffff`、`Size_Full.Width=0x780` 等）。
- 真机验证（2026-12-28，0.5.55+，`assembleRelease -PtoriiCodeOnly` 构建成功，`adb install -r` 覆盖安装未卸载/未清数据）：
  - 首次实测发现 32 位进程实际读取 `Software\Wow6432Node\WillPlus\ensemble\<title>`，而原实现只写 `Software\WillPlus\...`：`DisableDialog` 仍为 0，游戏仍弹「起動設定」，并在对话框初始化/主程序初始化调用 `DirectDrawCreateEx` 时卡在 `wined3d_caps_gl_ctx_create`（wine 日志显示 `wined3d_adapter_gl_init`，进程黑屏、仅 2 线程休眠）。同时 32 位 wined3d 读不到 `Software\Wine\Direct3D` 的 `renderer=vulkan`（同为 WOW64 视图问题）。
  - 修复：`ToriiWillPlusCompat` 同时写 `Software\WillPlus\ensemble\<title>` 与 `Software\Wow6432Node\WillPlus\ensemble\<title>`；`XServerDisplayActivity.forceWined3dSoftwareRenderer` 同时写 `Software\Wine\Direct3D` 与 `Software\Wow6432Node\Wine\Direct3D` 的 `renderer=vulkan`。
  - #96：logcat `ToriiWillPlus: WillPlus AdvHD #96 registry written/up-to-date key=Software\WillPlus\ensemble\恋する気持ちのかさねかた wowKey=Software\Wow6432Node\WillPlus\ensemble\恋する気持ちのかさねかた ExDevice=1`；不再弹「起動設定」，进入中文标题（窗口标题含「中文版|默示游戏中文化兴趣小组|交流群号:153454926」）与中文标题画面/菜单；点 START 可进校园走廊场景与角色立绘（`devshots/s96_fix2_small.jpg`、`s96_t2_small.jpg`、`s96_scene5_small.jpg`）。但对话框正文始终为空（仅装饰框，无角色名/正文），推进场景仍无文字，未达到中文正文，保持 FAIL。疑似 `ExDevice=1` 走 `d3d9.dll!Direct3DCreate9Ex` 绕过 `hook.dll!Direct3DCreate9` 的文本渲染包装。
  - #97：logcat `ToriiWillPlus: WillPlus AdvHD #97 registry written key=Software\WillPlus\ensemble\恋する気持ちのかさねかた～かさねた想いをずっと～ wowKey=Software\Wow6432Node\WillPlus\ensemble\恋する気持ちのかさねかた～かさねた想いをずっと～ ExDevice=0`；不再弹「起動設定」，进入中文标题（中文 logo/菜单，窗口标题「中文版|默示游戏中文化兴趣小组 译制|交流群号:495998182」）→ START → CHARACTER SELECT（月岛沙织/柊美樱/鸣海朱子/久远寺日和/篠木由希江/皇城一花 及 后日谈 中文可见）→ 点「沙织后日谈」进入校园走廊场景（`devshots/s97_t2_small.jpg`、`s97_start_small.jpg`、`s97_story3_small.jpg`）；但剧情正文/文本框空白，点击仅切换背景，未确认中文正文，保持 FAIL。中文标题与角色选择可渲染说明基础字体/文本能力正常，问题集中在剧情正文文本层，待后续排查。
  - 真机 logcat 无崩溃；wine 日志确认修复后 wined3d 使用 `adapter_vk`（`renderer=vulkan` 生效），无「起動設定」窗口。测试后已退出容器、移出游戏库、删除设备 `/sdcard/Galgame` 与临时调试文件，回到 MainActivity；未改 `prepare_stage.py` / `click_overrides.json`。
- 已知风险：WSL Wine 9 下文本层可能为空；真机中文标题/角色选择已出文字但剧情正文仍空白，需继续确认 `ExDevice` 与 `hook.dll` 文本渲染/字体链路。若后续版本 title 或 AppID 变化导致未命中，需按实际 `Script.arc`/user.reg 调整。
- 当前累计：PASS 99、FAIL 27、NO_CN 4、ERROR 0（#96/#97 仍为 FAIL，累计不变）。

## 164.


## 165. 2026-12-28：#121 金辉恋曲四重奏FDv1.3 修正 staging 后复测（启动视频/quartz 死锁，仍 FAIL）

- 问题：之前 #121 真机测试误把其他游戏的假 `fcxzzd.xp3` 放进 staging，并选择了 `金恋GT_v1.3.exe`，出现 KiriKiri「ファイルが見つかりません」。
- 做法：`.local-device/prepare_stage.py` 的 SPECIAL 121 删除从 `恋爱中的她的笨拙舞台` 复制 `fcxzzd.xp3` 的条目，`"exe"` 改为 `"金恋GT.exe"`，保留源目录已有的 `patch_append1.xp3` / `video_chs.xp3` 补丁复制与源目录文件；未改应用代码。
- 真机验证（2026-12-28，0.5.55+ 新 APK，`adb install -r` 未卸载/未清数据）：重新 staging 后实际产物含 `金恋GT.exe`、`patch_append1.xp3`（84472947）、`video_chs.xp3`（447531661），无假 `fcxzzd.xp3`；游戏库选择与 logcat `launchGame: ToriiGame{... exe=金恋GT.exe}` 确认实际启动文件为 `金恋GT.exe`，窗口标题为中文「【脸肿汉化组】金色Loveriche~Golden Time】禁止直播&录播」，不再出现「ファイルが見つかりません」。但客户区持续黑屏、进程存活空转；临时打开 wine debug（`/sdcard/torii_winedebug` + `Download/torii-wine.log`，已删除）显示 `BOX64 Error: loading a needed libs in elf libgstreamer-1.0.so.0`、`fixme:quartz:stream_select_Info ... semi-stub!`，随后 `err:sync:RtlpWaitForCriticalSection ... "/root/wine-build/wine/dlls/winegstreamer/quartz_parser.c: pin.flushing_cs" wait timed out in thread 00dc, blocked by 01c0, retrying (60 sec)`，启动视频/DirectShow 在 winegstreamer 卡死。用临时 `/sdcard/torii_nomovie`（`quartz=d;amstream=d;mciqtz32=d`，已删除）绕过时弹出 Information 框：`致命的なエラー custom.ks 行: 54 ビデオ/Shockwave Flash を再生するためには krmovie.dll / krflash.dll が必要ですが 読み込むことができません`。根因是启动阶段依赖 krmovie/DirectShow，容器缺少 GStreamer 库导致 quartz 死锁。保持 FAIL（证据 `.local-device/devshots/s121_window_dark_small.jpg`、`s121_nomovie_error_small.jpg`、`s121_nomovie_error_crop_small.jpg`、`s121_wine_excerpt.txt`；`devtest/results/121.json`）。临时文件、staging、游戏库条目与设备 `/sdcard/Galgame` 均已清理。
- 当前累计：PASS 101、FAIL 25、NO_CN 4、ERROR 0（#121 仍 FAIL）。

## 166. 2026-12-28：WOW6432Node wined3d renderer 修复后真机复测（#41/#128/#113/#100）

- 问题：此前 `forceWined3dSoftwareRenderer()` 只写 64 位 `Software\Wine\Direct3D\renderer=vulkan`，32 位 wined3d 进程读取 `Software\Wow6432Node\Wine\Direct3D` 看不到，退回 GL 后黑屏/卡死。0.5.55+ 已同时写两个视图，需复测当时受影响的一批 DirectDraw/32 位游戏。
- 做法：不构建、不改生产代码；真机（d404a578，`adb install` 当前 APK versionName 0.5.55，versionCode 135，不卸载/不清数据）按 #41 → #128 → #113 → #100 顺序测试；每作启动前后用 logcat 与临时 `/sdcard/torii_winedebug`（`+d3d,+err` → `Download/torii-wine.log`，测试后删除）确认 wined3d 路径，再截图/点击直到中文正文或失败。测试后退出容器、移出游戏库并删除设备 `/sdcard/Galgame/<title>`、临时开关和日志，回到 MainActivity。
- 复测结果：
  - #41《kokonatsu》（`cs2_chs.exe`）：logcat `ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`（修复前该 32 位视图为空）；wine 日志 `wined3d_adapter_vk_init adapter_vk`（Vulkan 生效，非 GL）。启动先弹日文分辨率提示「ウィンドウサイズがデスクトップのサイズを超えている為、フルスクリーンモードで起動します。」，点 OK 后立即弹出「プログラム エラー」（`cs2_chs.exe で重大な問題`），wine 日志 `Unhandled page fault on read access to 136D0000 at address 7B8FA351`，回溯为 `msvcrt -> quartz -> winegstreamer`，发生在 1280×720 YV12 video surface map 拷贝阶段。相比此前黑屏有进展（能显示提示框并初始化 Vulkan），但仍未进标题/中文正文，保持 **FAIL**（`devshots/s41_info_dialog_small.jpg`、`s41_crash_small.jpg`、`s41_details_small.jpg`；`devtest/log_041_evidence.txt`、`wine_041_evidence.txt`）。
  - #128《突然之间发现我已恋上你》（`cs2_cn.exe`）：logcat `ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`；wine 日志 `wined3d_adapter_vk_init adapter_vk` 与 `Using the Vulkan renderer.`。KDays 汉化组 splash、中文版权页、中文标题（开始新游戏/读取存档/环境设定/退出游戏）正常渲染。点「开始新游戏」后出现中文文本框，但界面一度缩到右下角；点侧边「全屏」切换一次后恢复全屏正常渲染，中文正文可读：「不，时间什么的都无所谓了……没必要知道那么详细。」「我想说的单单是我那个直至昨天都还很恬静的，那个会理没在常见的风景中的标准日式风格的家，早上突然就变成了凡尔赛宫这件事。」。wine 日志同时有 `BOX64 Error: loading a needed libs in elf libgstreamer-1.0.so.0` 及首次 Vulkan swapchain 创建失败后重建，但不影响全屏切换后阅读。记 **PASS**（`devshots/s128_title_small.jpg`、`s128_story1_small.jpg`、`s128_story2_small.jpg`；`devtest/log_128_evidence.txt`、`wine_128_evidence.txt`）。
  - #113《灰色的迷宫》（`Grisaia2_cn.exe`）：logcat `ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`；wine 日志 `Using the Vulkan renderer.`、`wined3d_adapter_vk_init adapter_vk`。相比此前黑屏，现能显示「モードを選択してください」（フルスクリーン/ウィンドウ）、日文【注意】页、标题（グリザイアの迷宮，はじめから/つづきから/環境設定/インフォメーション/ゲーム終了）与 Scenario Select（由美子 After 等）。但 logcat 显示 `ToriiGameCompat: EVB shell Grisaia2_cn.exe -> inject Grisaia2_cn.dll into Grisaia2.exe`，实际改跑原版 `Grisaia2.exe`，绕过了 `Grisaia2_cn.exe` 内含 `%DEFAULT FOLDER%\Grisaia2_cn.cpk` 的汉化数据加载逻辑（界面仍为日文）；点 Scenario Select 的「由美子 After」后弹出「プログラム エラー」，wine 日志 `Unhandled page fault on read access to 10840000 at address 7BB0A351`，同样发生在 1024×576 YV12 video surface map 后（与 #41 同型）。未进中文正文，保持 **FAIL**（`devshots/s113_title_small.jpg`、`s113_scenario_small.jpg`、`s113_crash_small.jpg`；`devtest/log_113_evidence.txt`、`wine_113_evidence.txt`）。
  - #100《想要传达给你的爱恋（pc）》（`Koikake_chs.exe`）：logcat `ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=PC`；wine 日志显示先后启动 `Koikake_chs.exe` 与 `koikake.exe`。启动首个对话框标题「恋×シンアイ彼女」正文乱码，点 OK 后进入日文 CAUTION 页和日文标题（GAME START ゲームスタート / DATA LOAD / EXTRA MODE / SYSTEM / END）；点 GAME START 进入房间背景与日文正文「昔から、無口の子供だった。」「…より言いたいこと、伝えたいことがなかったからじゃ…」，未出现中文正文（`koikake_chs.dll` 汉化未生效），保持 **FAIL**（`devshots/s100_title_small.jpg`、`s100_story_jp_small.jpg`、`s100_caution_jp_small.jpg`；`devtest/log_100_evidence.txt`）。
  - #111《灰色的乐园 FHD》与 #30《求神太多我的未来糟糕了》本轮受时间盒限制未复测。
- 影响范围：仅测试与记录，未改代码/资源/签名；`devtest/results/041.json`、`113.json`、`100.json`（FAIL 增补证据）、`128.json`（PASS）；新增小尺寸证据和 `devtest/*_evidence.txt`；未改 `prepare_stage.py` / `click_overrides.json`。
- 累计：PASS 102、FAIL 24、NO_CN 4、ERROR 0。


## 167. 2026-12-28：WOW6432Node wined3d renderer 修复后真机复测 #54/#30/#111

- 问题：`forceWined3dSoftwareRenderer()` 已同时写 64 位与 Wow6432Node 视图（renderer=vulkan）；此前 32 位 DirectDraw/wined3d/EVB 相关游戏（#54/#30/#111 等）在修复前均为黑屏或直接退出。按 25 分钟时间盒复测这批旧 FAIL。
- 做法：不构建、不改生产代码；真机（d404a578，已装 0.5.55 / versionCode 135，不卸载、不清数据）按 #54 → #30 → #111 → #75 → #77 顺序测试。启动前临时写 `/sdcard/torii_winedebug` = `+d3d,+err` 采集 `Download/torii-wine.log`，每次清空 logcat 抓 `ToriiDS`/`ToriiCompat`/`ToriiGameCompat`/`ToriiFont`/`ToriiEnigma` 行；截图人工确认并小尺寸留存证据。测试后退出容器、移出游戏库、删除设备 `/sdcard/Galgame/<title>` 与临时开关/日志，回到 MainActivity。
- 复测结果：
  - #54《Magical_Charming》（`magicha.exe`，BGI/Ethornell）：logcat `ToriiEngine: detected ETHORNELL`、`ToriiCompat: engine=ETHORNELL`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`。相比此前纯黑屏 55% CPU，现能显示 1286×745 窗口与 BGI 错误框：`Program [msgwndctrl._bp], IP [$00000328], Error Code [$00000000]`，栈 `ipl._bp -> title._bp -> scrvdr._bp -> msgwndctrl._bp`、「何らかの問題が発生しました」，点 OK 后正常退出；wine 日志无 `wined3d_adapter_vk_init`，主线程 00dc 持锁进入消息框导致多线程 `RtlpWaitForCriticalSection wait timed out`。未进标题/中文正文，保持 **FAIL**（`devshots/s54_error_dialog_small.jpg`、`s54_err_crop.jpg`；`devtest/log_054_evidence.txt`、`wine_054_evidence.txt`）。
  - #30《求神太多我的未来糟糕了》（`kamiyaba_chs_20191026.exe`，EVB 41MB）：logcat `ToriiGameCompat: extracted 415 Enigma virtual file(s)`（ToriiEnigmaCompat 成功解包）、`ToriiEngine: detected KIRIKIRI`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=KIRIKIRI`。不再黑屏退出：先显示中文汉化 CAUTION 声明页（满屏 16:9），点击后进入中文标题（logo「求神太多我的未来糟糕了」，底部 读取最新存档/从头开始/读取/设置/鉴赏模式/结束，右侧 七海/铃奈/由香里/丽/真央 后日谈），中文渲染和字体正常。但标题后画面逐像素静止，`从头开始`/`设置`/`结束`/后日谈等按钮点击均无响应，无法进入剧情；wine 日志无 `wined3d_adapter_vk_init` 行、无崩溃，进程存活低 CPU。保持 **FAIL**（`devshots/s30_caution_small.jpg`、`s30_title_small.jpg`；`devtest/log_030_evidence.txt`、`wine_030_evidence.txt`）。
  - #111《灰色的乐园 FHD》（`Grisaia3FHD_chs.exe`，CATSystem2）：logcat `ToriiEngine: detected CATSYSTEM2`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=ja_JP.UTF-8 engine=CATSYSTEM2`；wine 日志 `err:winediag:wined3d_dll_init Using the Vulkan renderer.`、`wined3d_adapter_vk_init adapter_vk`（Vulkan 生效，不再黑屏）。启动弹模式选择框「灰色的乐园 FHD【心愿屋汉化组】汉化测试V1」（フルスクリーン/ウィンドウ），选全屏后依次显示日文【注意】页、日文标题（グリザイアの楽園 -LE EDEN DE LA GRISAIA-，はじめから/つづきから/環境設定/ゲーム終了）。点「はじめから」后 EVR 视频阶段黑屏循环（wine 日志刷 `fixme:evr:filter_media_event_sink_Notify event 32`，CPU ~55%），按侧边「系统」Esc 跳过后出现日文序章正文「浜学園という箱に実った５つの果実を救う見雄二―――」，未出现中文（汉化数据未生效，同 #113 类型）。保持 **FAIL**（`devshots/s111_caution_small.jpg`、`s111_title_small.jpg`、`s111_story_jp_small.jpg`；`devtest/log_111_evidence.txt`、`wine_111_evidence.txt`）。
  - #75《オトメ世界の歩き方》与 #77《シークレットラブ（仮）》：受 25 分钟时间盒限制本轮未完成真机复测（#75 已 staging/push 后清理，#77 仅 staging 后清理），保留此前 FAIL 与说明不变。
- 影响范围：仅测试记录与证据文件；未改生产代码、资源、签名，未改 `prepare_stage.py` / `click_overrides.json`；`devtest/results/054.json`、`030.json`、`111.json` 增补复测说明与证据引用，新增小尺寸证据与 `devtest/log_*_evidence.txt` / `wine_*_evidence.txt`；临时脚本、staging、设备目录与开关已清理。
- 累计：PASS 102、FAIL 24、NO_CN 4、ERROR 0（本批三作均仍 FAIL，累计不变）。


## 168. 2026-12-28：EVB 注入壳只限大型自包含壳（#113 直接启动汉化加载器，仍 FAIL）

- 问题：#90 加入的 EVB 注入包装误命中 #113《灰色的迷宫》汉化加载器 `Grisaia2_cn.exe`（4.3MB，与 3.9MB 原版 `Grisaia2.exe` 0x400 后字节一致，但它负责加载 `Grisaia2_cn.cpk` 汉化数据）。旧逻辑把它当壳改成原版 exe + 同名 dll 注入，绕过汉化数据，界面仍日文。
- 做法：`ToriiGameCompat.prepareEnigmaInjectShell` 增加严格体量门槛：仅当 `enigmaExe.length() >= 16MB` 且 `>= 原版 exe 长度 * 2` 才走 `torii_inject.exe` 包装；否则不设 wrapper、`preferredExeFile = enigmaExe` 直接启动。#90 `shogun_fd_cn.exe` 170MB vs 4MB 满足（静态核对不变），#113 4.3MB vs 3.9MB 不满足。离线解析 #113 的 EVB 表 mainObjects=0，无虚拟文件需要解包。
- 影响范围：`ToriiGameCompat.java`（`prepareEnigmaInjectShell`）；不新增资源，不改 #90 逻辑。
- 验证：`assembleRelease -PtoriiCodeOnly` 构建通过，`adb install -r` 覆盖安装（0.5.55，不卸载不清数据）。#113 staging 用 `补丁/灰色的迷宫-汉化补丁v1.0` 复制到根目录（保留 `Grisaia2_cn.cpk`），真机结果：
  - logcat `launchGame: ... exe=Grisaia2_cn.exe`、`ToriiGameCompat: EVB shell Grisaia2_cn.exe too small for inject (4324352 vs original 3929600), direct launch`，无 `EVB shell ... -> inject` 行；实际进程 `Grisaia2_cn.exe`，不再跑原版 exe。
  - 标题「灰色的迷宫 - LE LABYRINTHE DE LA GRISAIA -」、中文免责声明「本补丁由一姬应援会制作…」、Scenario Select「请选择剧本开始」/「小剧场」均显示中文；wine `+file` 日志确认打开 `Grisaia2_cn.cpk`、加载 `Grisaia2_cn.dll`。
  - 主线「由美子 After」仍复现 `Unhandled page fault on read access`（YV12 video surface map，同 #41/#166）并弹 winedbg；改走「小剧场→乐天派」能进剧情，但故事画面被渲染层裁成右下角约 320×320 方块（窗口化/侧边全屏未恢复），仅能读到中文正文残片「…时候就休…」「…，不得…」，无法完整确认中文正文阅读流程。证据：`devshots/s113_guard_title_small.jpg`、`s113_guard_disclaimer_small.jpg`、`s113_guard_scenario_small.jpg`、`s113_guard_story_crop_small.jpg`、`devtest/log_113_guard_evidence.txt`；`devtest/results/113.json` 已追加记录。保持 FAIL。
- 累计：PASS 102、FAIL 24、NO_CN 4、ERROR 0（#113 仍 FAIL）。


## 169. 2026-12-28：WOW6432Node/vulkan 与字体修复后真机复测 #75/#77（均仍 FAIL）

- 问题：0.5.55 已同时写 64 位与 Wow6432Node 的 wined3d renderer=vulkan，并新增新宋体别名安装；需复测此前黑屏/字体死锁的 #75《オトメ世界の歩き方》（KiriKiri Z）与 #77《シークレットラブ（仮）》（Ethornell/Siglus）。
- 做法：不构建、不改生产代码；真机（d404a578，已装 0.5.55 / versionCode 135，不卸载、不清数据，保留现有库内游戏）按 #75 → #77 顺序测试，staging 分别选 `otomeki.exe`、`シークレットラブ（仮）_ai.exe`。启动前写临时 `/sdcard/torii_winedebug`=`+d3d,+err` 采集 `Download/torii-wine.log`，清空 logcat 后抓取 `Torii*`/wined3d 行并截图；测试后退出容器、移出游戏库、删除设备 `/sdcard/Galgame/<title>` 与开关/日志/暂存、回到 MainActivity。
- 复测结果：
  - #75《オトメ世界の歩き方》（`otomeki.exe`）：logcat 确认 `ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D -> vulkan`、`ToriiCompat: locale=ja_JP.UTF-8 engine=KIRIKIRI`。启动后仍不出窗口，wine 日志 `00dc:err:msvcrt:_invalid_parameter` 后 `wine: Unhandled exception 0xc0000417 in thread dc at address 7BC18677`，屏幕弹 WineDbg「プログラム エラー」（otomeki.exe で重大な問題）；点「詳細を表示」可见 Unhandled exception 0xc0000417 与已加载模块 fontchanger、unencrypted，与旧 FONTCHANGER 补丁崩溃路径一致。未进入中文标题/正文，保持 **FAIL**（`devshots/s75_169_launch_small.jpg`、`s75_169_crash_small.jpg`、`s75_169_details_small.jpg`；`devtest/log_075_evidence.txt`、`wine_075_evidence.txt`）。
  - #77《シークレットラブ（仮）》（`シークレットラブ（仮）_ai.exe`）：logcat 显示 `ToriiCompat: engine=ETHORNELL wine=wine-10.10-custom`、`ToriiFont: linked 2 system font(s)`、`ToriiGameCompat: extracted 180 Enigma virtual file(s)`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=ETHORNELL`；本轮无新增「registered 新宋体」日志行。画面仍为黑屏（mean≈(2,2,2)，仅侧栏），wine 日志主线程 00d8 持锁，工作线程 0118/011c/0120/0124/0128/012c/0130 均 `err:sync:RtlpWaitForCriticalSection ... wait timed out ... blocked by 00d8`，复现原主线程字体初始化死锁，未出窗口/中文标题/正文，保持 **FAIL**（`devshots/s77_169_launch_small.jpg`、`s77_169_now_small.jpg`；`devtest/log_077_evidence.txt`、`wine_077_evidence.txt`）。
  - #22《ライムライト・レモネードジャム》与 #83《八卦恋爱（コイバナ恋愛）》：受 20 分钟时间盒限制本轮未启动复测，保留此前 FAIL 记录。
- 影响范围：仅真机测试与记录，未改代码、资源、签名；更新 `devtest/results/075.json`、`077.json` 与小尺寸证据，临时脚本/暂存/设备文件已清理。
- 累计：PASS 102、FAIL 24、NO_CN 4、ERROR 0（两作均仍 FAIL，累计不变）。


## 170. 2026-12-28：#111 灰色的乐园 FHD 补丁缺首句/OP 脚本，真机复测启动黑屏未达中文正文（仍 FAIL）

- 问题：离线确认 #111《灰色的乐园 FHD》（`Grisaia3FHD_chs.exe` + `Grisaia3FHD_chs.dll`，心愿屋汉化补丁）补丁本身加载正常，但补丁缺 `scene/bla_001A.cst` 与 `scene/BLAOP1.cst`，开场第一句「浜学園…」与 OP 视频脚本回退 `scene.int` 日文；补丁自带 `scene/BLAOP1_END.cst`、`scene/bla_001B.cst` 等 loose 覆盖为中文，WSL 将 `bla_001B.cst` 复制为 `bla_001A.cst` 可显示中文「——嘴里有着近似麻木的苦味、鼻…」。需真机继续点击/跳过开场视频，确认后续中文正文可读。
- 做法：不构建、不改生产代码；真机 d404a578（0.5.55，不卸载/不清数据）用 `.local-device/prepare_stage.py` 现有 staging（`汉化补丁备份/【心愿屋汉化组】灰色的乐园FHD` 复制到根目录，选 `Grisaia3FHD_chs.exe`）推送导入并启动，等待/截图/OCR，尝试点击中心与 Enter 推进；另写临时 `/sdcard/torii_winedebug` 取 wine 日志定位。受 5 分钟时间盒约束，未继续深挖启动黑屏。
- 影响范围：仅真机测试记录与证据，未改代码、资源、签名，未改 `prepare_stage.py` / `click_overrides.json`；`devtest/results/111.json` 追加复测说明与证据；新增 `devshots/s111_170_startup_black_small.jpg`、`devtest/log_111_170_evidence.txt`。
- 真机验证（2026-12-28 03:13–03:21）：
  - logcat 仍为 `ToriiEngine: detected CATSYSTEM2`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=ja_JP.UTF-8 engine=CATSYSTEM2`；wine 日志到 `wined3d_swapchain_vk_create_vulkan_swapchain`、ALSA 与 `err:ddeml:DdeNameService` 后不再增长。
  - XServer 画面持续全黑（mean≈(4,4,4)，仅侧栏），等待 >3 分钟未出现模式选择框/【注意】页/标题；点击中心与 Enter 无反应；`Grisaia3FHD_chs.exe` 仅 3 线程、约 3s CPU 空闲；重复启动仍黑屏。未能进入开场视频/EVR 或后续中文正文，保持 FAIL（本次未复现金句 02:14 能到标题与首句日文的状态）。
  - 补丁缺 `bla_001A/BLAOP1`、首句日文及后续中文覆盖的离线结论不变；测试后已退出容器、移出游戏库、删除设备 `/sdcard/Galgame` 与临时开关/日志，清理本地 staging 与临时脚本，回到 MainActivity。
- 当前累计：PASS 102、FAIL 24、NO_CN 4、ERROR 0（#111 仍 FAIL，累计不变）。


## 171. 2026-12-28：#30 求神太多我的未来糟糕了 savedata/system.dat 窗口缩放修复（待真机验证）


## 172. 2026-12-28：WOW6432Node/vulkan 修复后真机复测 #22/#83/#49/#7（#22/#83 转 PASS）

- 问题：0.5.55 已同时写 64 位与 Wow6432Node 的 wined3d renderer=vulkan，并新增 EVB guard / KiriKiri save 修复；按序复测此前 FAIL 的 #22《ライムライト・レモネードジャム》、#83《八卦恋爱（コイバナ恋愛）》、#49《D.C.4 Sweet Harmony》、#7《星辰恋曲的白色永恒》。
- 做法：不构建、不改生产代码；真机 d404a578（已装 0.5.55 / versionCode 135，不卸载、不清数据，保留现有库内游戏）依次用 `prepare_stage.py` staging、推送导入、按 hint 选 exe 启动，清 logcat 后抓 `Torii*`/wined3d 行；`run_one.py` 自动流程 + 手动点击/裁剪小尺寸截图确认；每次测试后退出容器、移出游戏库、删除设备 `/sdcard/Galgame/<title>` 与临时文件，回到 MainActivity。
- 复测结果：
  - #22《ライムライト・レモネードジャム》（`start_game_limelight_lj_cn.exe`）：logcat 确认 `ToriiEngine: detected KIRIKIRI`、`ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=KIRIKIRI`、`ToriiFont: linked 2 system font(s)`，无 EVB/inject/ToriiGameCompat 行。不再黑屏退出：标题菜单 OCR 仍为日文「はじめから…」，点击后进入中文正文「那里充满了热气。那一刻的事情，我只能模糊地回忆起来。我想是被涌来的热浪吞没，身体也开始发热了。我脑子一片空白，连思考的余裕都没有。」，再点击推进到「如此，我仍无法忘记那一瞬间。」。记 **PASS**（`devshots/s22_172_small.jpg`、`s22_172_adv_small.jpg`；`devtest/log_022_172.txt`；`devtest/results/022.json`）。
  - #83《八卦恋爱（コイバナ恋愛）》（`コイバナ恋愛.exe`）：logcat 确认 `ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=ja_JP.UTF-8 engine=KIRIKIRI`、`ToriiFont: linked 2 system font(s)`，无 EVB/inject 行。不再「AXファイルが見つかりません」/黑屏：显示中文标题「八卦恋爱」与「继续游戏/开始游戏/读取存档/事件鉴赏/系统设置/结束游戏」，手动点 START 进入中文正文【叶太】「为啥我们要遭受这种待遇啊！」→【大河】「难道不是因为你们平日里作恶多端吗？」。记 **PASS**（`devshots/s83_172_now_small.jpg`、`s83_172_story_crop_small.jpg`、`s83_172_adv_crop_small.jpg`；`devtest/log_083_172.txt`；`devtest/results/083.json`）。
  - #49《[D.C.4 fd R18]D.C.4 Sweet Harmony ～ダ・カーポ4～ スイートハーモニー》（`DC4_SH.exe`）：logcat 确认 `ToriiEngine: detected KIRIKIRI`、`ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=ja_JP.UTF-8 engine=KIRIKIRI`，无 EVB/inject 行。不再退出：可显示 `D.C.4 Sweet Harmony` 标题，点 START 进入女主角书籍选择画面；本轮点击封面/书脊/徽章多处坐标（1021,1219、1429,1143、1429,762）均无画面变化，未进入正文，保持 **FAIL**（`devshots/s49_172_now_small.jpg`、`s49_172_start_small.jpg`、`s49_172_story_small.jpg`、`s49_172_book_small.jpg`；`devtest/log_049_172.txt`；`devtest/results/049.json`）。
  - #7《星辰恋曲的白色永恒》：受 20 分钟时间盒限制本轮未启动复测，保留此前 FAIL 记录。
- 影响范围：仅真机测试与记录，未改生产代码、资源、签名，未改 `prepare_stage.py` / `click_overrides.json`；更新 `devtest/results/022.json`、`083.json`、`049.json` 与小尺寸证据/日志；临时截图/OCR/暂存已清理，设备 `/sdcard/Galgame` 为空并回到 MainActivity。
- 累计：PASS 105、FAIL 21、NO_CN 4、ERROR 0（#22、#83 由 FAIL 记 PASS；#49、#7 仍 FAIL）。

## 173. 2026-12-28：#54 Magical_Charming SourceHanSansSC-Bold 字体别名修复（离线通过，待真机）

- 问题：真机 0.5.55 复测 #54《Magical_Charming》（`magicha.exe`，BGI/Ethornell）在 WOW6432Node/vulkan 修复后不再黑屏，但显示 BGI 错误框 `Program[msgwndctrl._bp], IP[$00000328], Instruction[$9188], Error Code 0`，栈 `ipl._bp -> title._bp -> scrdrv._bp -> msgwndctrl._bp`，未进标题。离线反解 `system.arc`/`sysprg.arc` 的 `.bp` 与 Wine 字体 trace 确认：游戏从 `system.arc` 通过 `AddFontMemResourceEx` 加载内嵌 `SourceHanSansSC-Bold.otf`（name 表 family=`Source Han Sans SC` / 思源黑体，full=`Source Han Sans SC Bold`，PostScript name=`SourceHanSansSC-Bold`），但 `ipl._bp`/`title._bp` 按 `SourceHanSansSC-Bold` 选字体；Wine GDI 只按 family 匹配，找不到该名字后退到 `MS Gothic`（`msgothic.ttc`），在 `msgwndctrl._bp` IP 0x328 触发运行期错误。不是 `BGI.gdb`/kdb/sdb 缺失，也不是 rootfs CJK 字体数量不足。
- 做法：新增 `android/app/src/main/assets/runtimes/fonts/sourcehan_alias.ttf`（从真实 `SourceHanSansSC-Bold.otf` 用 fontTools 子集化：ASCII + Latin-1/通用标点 + CJK 标点 + 平假名/片假名/半角片假名 + 全角字符 + 完整 GB2312，共 7832 个 cmap 字符，1,612,788 字节；nameID 1/2/3/4/6/16/17 统一为 `SourceHanSansSC-Bold` / `Regular` / `SourceHanSansSC-Bold;Regular` 等，family/full/PostScript/typographic family 均为 `SourceHanSansSC-Bold`，style Regular）。`ToriiFontSetup` 复用现有 `installAliasFont` 机制：新增 `SOURCEHAN_FONT_ASSET/NAME/SIZE` 常量，在 `ensureSystemFonts` 安装 `torii_sourcehan_alias.ttf -> SourceHanSansSC-Bold`，并在 `ensureGameFonts` 清理普通字体文件时把 `torii_sourcehan_alias.ttf` 加入豁免（避免随后清理掉），不动 msyh/xinsong 别名与 `FontSubstitutes`。
- 影响范围：新增字体资源 `sourcehan_alias.ttf`；修改 `android/app/src/main/java/com/winlator/torii/ToriiFontSetup.java`（常量、`ensureSystemFonts` 安装调用、`ensureGameFonts` 豁免）；不改 `ToriiGameCompat.java`、`BGI.gdb` 逻辑、Manifest、签名、版本号，不新增设置项/UI。
- 离线验证：
  - fontTools 校验子集：size=1,612,788 bytes，sfnt `OTTO`（CFF），nameID 1/4/6/16 均=`SourceHanSansSC-Bold`、nameID 2/17=`Regular`，cmap 7832 字符，GB2312 全覆盖（缺失 0），标题/免责声明中文及假名/标点抽样全部命中；`fc-scan` 显示 family/full=`SourceHanSansSC-Bold` style=Regular。
  - WSL Wine 10.10（win32 prefix + 设备等价字体集：rootfs `/usr/share/fonts` 5 字体、rootfs_patches 西文字体、Wine 内置 ttf、msyh/xinsong alias；`FONTCONFIG_FILE` 隔离宿主字体）：未装别名时精确复现真机 `msgwndctrl._bp` IP 0x328/Instruction 0x9188/SP 0x172D 与整条栈；把子集 `sourcehan_alias.ttf` 以 `torii_sourcehan_alias.ttf` 放入 prefix Fonts + `system.reg` 注册 `SourceHanSansSC-Bold (TrueType)` 后，错误框消失，进入 `魔卡魅恋！` 标题（开始新游戏/读取进度/系统设定/鉴赏模式/恋人模式等中文完整），点击开始新游戏后正常进入中文文本页（`本故事纯属虚构。`/`本游戏中出现的角色年龄均已超过18周岁。`），WSL 通过。
  - 离线 javac：使用仓库 JDK17 `android/.toolchain/sdk/jdk17/bin/javac.exe` + `android-37.0/android.jar` + 现有编译产物 `classes.jar` 与 `compileReleaseJavaWithJavac/classes` 编译 `ToriiFontSetup.java` 通过（`-source 8 -target 8`，仅 bootstrap classpath 警告）；未跑 Gradle、未改其他文件。
- 真机验证（2026-12-28，0.5.55+，重新执行 `cd android && ./build.ps1 :app:assembleRelease -PtoriiCodeOnly` 构建成功，APK 20,311,890 字节 / 约 20.3MB，含 `assets/runtimes/fonts/sourcehan_alias.ttf` 1,612,788 字节及 msyh/xinsong 别名；`adb -s d404a578 install -r` 覆盖安装成功，未卸载、未清应用数据）：
  - #54《Magical_Charming》：logcat 出现 `ToriiFont: font names torii_sourcehan_alias.ttf -> [SourceHanSansSC-Bold]`、`ToriiFont: register font 'SourceHanSansSC-Bold' -> true`、`ToriiFont: installed font alias torii_sourcehan_alias.ttf -> SourceHanSansSC-Bold`、`ToriiCompat: engine=ETHORNELL wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`；不再出现 BGI 错误框 `msgwndctrl._bp IP 0x328`，Field Hikari 启动 Logo 后进入中文标题「魔卡魅恋！」（开始新游戏/读取进度/系统设定/鉴赏模式/恋人模式/从上次中断处继续/结束游戏），点「开始新游戏」显示中文文本「本故事纯属虚构。」「与实际存在的人物、团体或事件无任何关联。」，点「从序章开始」进入中文剧情对话 律「……嗯」。记 **PASS**（`devshots/s54_retest_title_small.jpg`、`s54_retest_story_disclaimer_small.jpg`、`s54_retest_dialogue_small.jpg`、`s54_retest_dialogue_crop.jpg`；`devtest/log_054_retest.txt`；`devtest/results/054.json`）。
  - 回归 #92《巧克甜恋》：logcat `ToriiCompat: engine=ETHORNELL wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiFont: linked 2 system font(s)`；`torii_msyh_alias.ttf -> 微软雅黑` 已在上次安装的持久 prefix 中，`installAliasFont` 幂等跳过故无重复安装日志（APK 内 `assets/runtimes/fonts/msyh_alias.ttf` 2,167,640 字节仍在）。标题仍为中文「巧可甜恋 My Favorite KEMOMIMI Adventure」，点「从最初开始」→ 选「玩简体中文游戏」→ 中文剧情 柚希「……今后就要在这里生活了啊」与旁白「这里是儿渚镇。虽然早已听说离日本本土很远，现在看来简直像在国外一样。」，PASS 不退化（`devshots/s92_retest_title_small.jpg`、`s92_retest_story_small.jpg`、`s92_retest_narration_small.jpg`；`devtest/log_092_retest.txt`；`devtest/results/092.json`）。
  - 回归 #115《爱因斯坦携爱敬上》：logcat `ToriiCompat: engine=SIGLUS wine=wine-10.10-custom`、`ToriiSiglus: merged Siglus patch from .../补丁/Einstein Final Patch`、`ToriiFont: linked 2 system font(s)`；`torii_xinsong_alias.ttf -> 新宋体` 同样已存在于持久 prefix，幂等跳过重复安装（APK 内 `assets/runtimes/fonts/xinsong_alias.ttf` 2,167,624 字节仍在）。标题中文「爱因斯坦携爱敬上」，点 PROLOGUE 进入教室中文旁白「同学们一个比一个吵闹，就像是在比谁更能闹一样。」→ 周太「……」，全程无「フォントが見つかりません」字体告警，PASS 不退化（`devshots/s115_retest_title_small.jpg`、`s115_retest_story_small.jpg`、`s115_retest_story_crop.jpg`、`s115_retest_dialogue_small.jpg`；`devtest/log_115_retest.txt`；`devtest/results/115.json`）。
  - 测试后均退出容器、移出游戏库并删除设备 `/sdcard/Galgame/<title>`、暂存与临时截图/日志；设备 `/sdcard/Galgame` 为空并回到 MainActivity（游戏库暂无游戏），未卸载、未清应用数据，未改生产代码/签名/版本号。
- 累计：PASS 106、FAIL 20、NO_CN 4、ERROR 0（#54 由 FAIL 记 PASS；#92/#115 维持 PASS）。

## 174. 2026-12-28：WOW6432Node/vulkan 与字体别名修复后真机复测 #7/#69/#86/#94（均仍 FAIL，#110 时间盒终止）

- 问题：0.5.55 已同时写 64 位与 Wow6432Node 的 wined3d renderer=vulkan，并含 sourcehan/msyh/xinsong 字体别名、ToriiKiriKiriSave、EVB guard；按顺序复测此前 FAIL 的 #7《星辰恋曲的白色永恒》、#69《unless_terminalia》、#86《喜欢我的话就要说出来！》、#94《常轨脱离creative》、#110《添いカノ》，总时间盒 25 分钟。
- 做法：不构建、不改生产代码；真机 d404a578（已装 0.5.55 / versionCode 135，不卸载、不清应用数据）依次用 `prepare_stage.py` staging（#7/#86/#110 默认；#69 默认但删除未使用的附带子目录 `さくらの雲＊スカアレットの恋`；#94 默认并把 `ハミダシクリエイティブ/hamidashi.exe.backup` 复制为 `hamidashi_orig.exe` 作为未加壳备份 exe），推送、导入、按 hint 选 exe 启动；清 logcat 后抓 `Torii*` 与 wined3d 行，自动/手动截图 OCR，必要时点击/键盘复测并裁剪小尺寸证据；每项后退出容器、移出游戏库、删除设备 `/sdcard/Galgame/<title>`。25 分钟时间盒到（05:10）后按协调要求终止 #110 复测，保留此前记录。
- 复测结果：
  - #7《星辰恋曲的白色永恒》（`WhiteEternityCHS.exe`）：logcat 确认 `ToriiEngine: detected FVP`、`ToriiCompat: engine=FVP wine=wine-10.10-custom`、`ToriiFont` 注册 `snow.ttf` 与 `Sarasa Gothic SC`/`Bold`/`Semibold`（`linked 3/3 game font(s)`）、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=FVP`。不再黑屏：点击 OCR `GAME START` 后可进入星空场景与游戏内快捷栏（Q.SAVE/Q.LOAD 等），但正文为半角假名乱码（如 `メサカリ…`，FONTCHANGER 未生效），未出现中文正文，保持 **FAIL**（`devshots/s7_174_mojibake_small.jpg`、`s7_174_starfield_small.jpg`；`devtest/log_007_174.txt`；`devtest/results/007.json`）。
  - #69《unless_terminalia》（`unless_terminalia_cn.exe`）：logcat 确认 `ToriiEngine: detected YURIS`、`ToriiCompat: engine=YURIS wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=YURIS`、`ToriiFont: linked 2 system font(s)` 且清理残留游戏字体。标题画面与窗口标题「UNLESS TERMINALIA ver1.01 【赤紅幻境漢化組】」渲染正常，但多次点击（1150,900 / 1150,1450 / 1900,900 / 600,900）及键盘 ENTER/SPACE 后画面与 OCR 均无变化，仍无标题菜单/中文正文，保持 **FAIL**（`devshots/s69_174_title_small.jpg`、`s69_174_click_small.jpg`、`s69_174_key_small.jpg`；`devtest/log_069_174.txt`；`devtest/results/069.json`）。
  - #86《喜欢我的话就要说出来！》（`喜欢我的话就要说出来！.exe`）：logcat 确认 `ToriiEngine: detected PC`、`ToriiCompat: engine=PC wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=PC`。默认带 `movie/` 启动后黑屏并停在 DirectShow 弹窗「DirectShow解码器组件加载失败！请改用MCI播放模式或检查解码器安装」（LAVVideo/LAVAudio/LAVSplitter 均 0x00000000），未进标题/中文正文，保持 **FAIL**（`devshots/s86_174_directshow_small.jpg`；`devtest/log_086_174.txt`；`devtest/results/086.json`）。
  - #94《常轨脱离creative》（`ハミダシクリエイティブ/hamidashi_orig.exe`）：logcat 确认 `ToriiEngine: detected ARTEMIS for ハミダシクリエイティブ`、`ToriiCompat: engine=ARTEMIS wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=ja_JP.UTF-8 engine=ARTEMIS`，`launchGame` 确认使用 `hamidashi_orig.exe`。不再静默退出：打开小窗口并弹出错误对话框「起動ツールの読み込みに失敗しました。」（路径含 `C:\Galgame\常轨脱离creative\torii_run\...`），未进入标题/中文正文，保持 **FAIL**（`devshots/s94_174_error_small.jpg`；`devtest/log_094_174.txt`；`devtest/results/094.json`）。
  - #110《添いカノ》：25 分钟总时间盒到（05:10 协调要求停止），本轮仅完成推送/导入/选择 `Soikano.exe` 并点击启动出现 XServerDisplayActivity，随后立即终止，未观察画面、未完成复测；保留此前黑屏 100% CPU 的 **FAIL** 记录（`devtest/results/110.json` 已追加说明）。
- 影响范围：仅真机测试与记录/证据；未改生产代码、资源、`prepare_stage.py` / `click_overrides.json`、签名或版本号，不卸载、不清应用数据；测试后退出容器、移出全部测试游戏、删除设备 `/sdcard/Galgame` 下全部测试目录及本地 staging/临时脚本/全尺寸截图，设备回到 MainActivity 且游戏库为空（暂无游戏）。
- 累计：PASS 106、FAIL 20、NO_CN 4、ERROR 0（#7/#69/#86/#94 复测仍 FAIL、#110 未完成复测保留 FAIL，累计无变化）。

## 175.


## 176. 2026-12-28：#110 添いカノ 0.5.55 复测仍 FAIL；#121 金辉恋曲四重奏 FD DirectShow/quartz 诊断

- 问题：#110《添いカノ》（`Soikano.exe`）此前黑屏 100% CPU，需在 WOW6432Node/vulkan 修复后完整复测；#121《金辉恋曲四重奏FDv1.3-金色Loveriche~Golden Time》（`金恋GT.exe`，SPECIAL 121 已修正）此前黑屏+quartz/winegstreamer 死锁，抓取诊断日志确认谁加载 builtin quartz。
- 做法：不构建、不改生产代码；真机 d404a578（已装 0.5.55 / vc135，不卸载、不清数据）。#110 默认 staging 推送导入并选 `Soikano.exe` 启动，清 logcat 抓 `Torii*`，观察 3 分钟（含中心点击 1 次、全屏 1 次）；#121 用 SPECIAL 121 staging（`金恋GT.exe` + `patch_append1.xp3` + `video_chs.xp3`，无 `fcxzzd.xp3`），建临时 `/sdcard/torii_winedebug`（首行 `+loaddll,+err`）启动两次（第二次临时加 `/sdcard/torii_wine_debug` 让 `ToriiDS` 导出 prefix 注册表），抓 logcat 与 `Download/torii-wine.log`，离线解析 `plugin/krmovie.dll` PE 导入表；每次后退出容器、移出游戏库、删设备游戏目录，结束删临时开关/日志/注册表导出、本地 staging/全尺寸截图，回 MainActivity。
- 结果：
  - #110：logcat 确认 `ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: engine=PC wine=wine-10.10-custom`、`locale=ja_JP.UTF-8 engine=PC`、`wincomponents=...directshow=1... nativeQuartzMode=true`、`regsvr32 native quartz sent`×2、`ToriiFont: linked 2 system font(s)`。启动后 3 分钟画面纯黑（mean=[1,1,1]、black 0.98，OCR 仅侧边栏 全屏/快進/系統/歷史/右鍵/退出），中心点击与全屏均无变化；`Soikano.exe` 持续约 98-100% 单核 CPU（TIME 00:00:28→00:03:16），无标题/无中文正文，3 分钟无进展停止，保持 **FAIL**（`devshots/s110_176_black_small.jpg`、`devtest/log_110_176.txt`、`devtest/results/110.json`）。
  - #121：logcat `ToriiDS: wincomponents=...directshow=1... nativeQuartzMode=true`、`regsvr32 native quartz sent`×2、`ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`locale=ja_JP.UTF-8 engine=KIRIKIRI`。`torii-wine.log`（254 行）：wineboot 线程 0034 单独加载 builtin `winemenubuilder.exe`；`金恋GT.exe` 线程 00dc/00d8 加载 `plugin\krmovie.dll`（native，PE 导入表首项 `QUARTZ.dll`）时由 krmovie 静态导入触发加载 `C:\windows\system32\QUARTZ.dll`，实测为 **builtin**（7A1C0000，非原生 Win7 quartz.dll 1,328,128 字节），随后加载 builtin `winegstreamer.dll`，BOX64 报 `libgtk-3.so.0` 初始化失败与 `libgstreamer-1.0.so.0` needed libs 失败，并出现 `quartz:stream_select_Info` index 0/1 semi-stub。导出注册表显示 `user.reg [Software\Wine\DllOverrides]` 已写 `quartz/amstream/qasf/qcap/qdvd/qedit="native,builtin"`、`system.reg` 已写 VMR CLSID `{7d8aa343...} -> C:\windows\system32\quartz.dll`，但原生 quartz.dll 未实际命中（运行时回退 builtin）。画面约 40s 白底 Saga Planets logo、约 65s 暗灰底同一 logo（mean 50/black 0.15），未进标题/中文正文；保持 **FAIL**，仅诊断未修（`devtest/log_121_diag.txt`、`devtest/results/121.json` 记录诊断）。
- 影响范围：仅真机测试与记录/诊断日志；未改生产代码、资源、签名或版本号，不卸载、不清应用数据；设备 `/sdcard/Galgame` 为空、临时开关/日志/注册表导出已删、回到 MainActivity 游戏库为空，本地 staging 与临时文件已清理。
- 累计：PASS 107、FAIL 19、NO_CN 4、ERROR 0（#110 仍 FAIL、#121 仅诊断，累计不变）。


## 177. 2026-12-28：#86 喜欢我的话就要说出来！Majiro 汉化 suki_cn 从备份补全（离线通过，待真机）


## 178. 2026-12-28：#121 原生 DirectShow 未解压修复（marker + quartz 大小校验 + 双视图 DllOverrides + WINEDLLOVERRIDES 兜底，离线通过，待真机）


## 179. 2026-12-28：#69 unless_terminalia Yu-Ris 固定 1920×1080 桌面（离线通过，待真机）


## 180.


## 181. 2026-12-28：#49 D.C.4 Sweet Harmony 真机诊断（游戏目录 VERSION.dll native 已加载，代理 hook 未完成，仍 FAIL）

- 问题：离线 WSL + `WINEDLLOVERRIDES=version=n,b` 可点白河ひより书进入中文正文；此前真机 04:01 复测点书无反应、未进正文，需确认游戏目录 `version.dll`（KirikiriUnencryptedArchive 代理）是否 native 加载、`patch.xp3` 是否读取及真实阻塞点。
- 做法：不构建、不改生产代码；真机 d404a578（0.5.55 / vc135，不卸载、不清数据）。`prepare_stage` 49 staging 确认根目录含 `DC4_SH.exe`、`version.dll`、`patch.xp3`、`data.xp3`、`plugin/` 等 48 文件（4.5GB），推送导入并按 hint 选 `DC4_SH.exe`；清 logcat 与 `Download/torii-wine.log`，临时 `/sdcard/torii_winedebug` 设 `+loaddll,+file,+err`（诊断轮追加 `+seh`）后启动；点 START 进书籍选择，分别点第 4 本 白河ひより（1462,1100）与第 1 本 鷺澤有里栖（1025,1100），截屏/日志取证后清理。
- 结果：
  - 标题正常渲染，点 START 进入书籍选择；logcat：`ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiDS wined3d renderer ... -> vulkan`、`locale=ja_JP.UTF-8`、`ToriiFont linked 2 system font(s)`；`XServerDisplayActivity` 全局 `WINEDLLOVERRIDES` 含 `version=n,b`（源码路径，另 ToriiGameCompat 对 `version.dll` 追加 `winegstreamer=d`）。
  - `+loaddll` 证实游戏进程 00d8 加载游戏目录 `...\Galgame\[D.C.4...]\VERSION.dll` 为 **native**（7AD70000，line 9738），随后 `C:\windows\system32\version.dll` 亦 native（7AB00000，line 10298）；游戏进程无 builtin `version.dll`。`+file` 证实 `patch.xp3` 被 `CreateFileW` 打开两次（启动 line 11544、点书后 line 106148）。
  - 但 KirikiriUnencryptedArchive 代理 hook 未完成：`+seh` 抓到其 OutputDebugString（`warn:seh:OutputDebugStringW/A`）仅两条：`Setting memory breakpoint at 00401000 with size 2BD70C`、`Setting hardware breakpoint at 007AF574`；VEH（7AD74420）只处理了一次 `0x80000001` guard page（0x63B053），之后全程无 `0x80000004` single-step、也无后续代理日志（无 `Located tTVPXP3Archive vtable` / `Found TVP export table` / `Resolved` / `Creating unencrypted XP3 stream`）。疑似该代理依赖 DR 硬件 watchpoint 等待 TVP 导出表访问，在 box64/Wine 10.10 下未投递（x86 WSL wine 可触发，故 WSL 能进中文）。
  - 点第 4 本与第 1 本均弹出可见顶层 Information 对话框：`致命的なエラーが発生しました。ファイル: start.ks 行: 17 データ: 4fd_sor191108d.ks.scn ... invalid psb file`；点 OK 后游戏结束（手动退出回 MainActivity）。未进入中文正文（无「呃……」「看了看表…」），保持 **FAIL**；单次点击有效且弹窗正常渲染，不是「点击无反应/弹窗未渲染」。
  - 证据：`devshots/s49_181_book_small.jpg`、`s49_181_dialog_small.jpg`、`s49_181_book1_dialog_small.jpg`；`devtest/log_049_181.txt`、`devtest/log_049_181_wine.txt`、`devtest/log_049_181_wine_excerpt.txt`。
- 影响范围与清理：仅更新 `docs/DEVLOG.md` 与 `.local-device/devtest/results/049.json`；未改生产代码/资源/签名/版本号，未卸载、未清应用数据。测试后退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame`（已空）、`/sdcard/torii_winedebug`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`，删除本地 `stage/49` 与全尺寸截图/临时裁剪图，保留小尺寸证据与精简日志；#110 因时间盒未复测。
- 累计：PASS 111、FAIL 15、NO_CN 4、ERROR 0（#49 保持 FAIL，计数不变）。


## 182. 2026-12-28：#110 添いカノ Settec/NeXAS 保护壳关闭 box64 dynarec（真机：不再 100% CPU 并出现首次提示，但解释器下崩溃仍 FAIL；#28 回归正常）


## 183. 2026-12-28：#75 オトメ世界の歩き方 hook.ini CHANGEWINDOW=0 真机复测（otomeki_ckr.exe 进入中文正文，PASS）

- 问题：#75 启动即 `err:msvcrt:_invalid_parameter` + `0xc0000417` 崩溃，根因是 `FONTCHANGER.dll` 的 `CreateWindowEx` 窗口标题 hook 在 ACP=936/932 下栈缓冲溢出；`hook.ini` 为 `CHANGEWINDOW=1`。需在 WOW6432Node/vulkan 修复后复测 `CHANGEWINDOW=0` 是否可过崩溃并进入中文标题/正文。
- 做法：不构建、不改生产代码；真机 d404a578（0.5.55 / vc135，不卸载、不清数据）。`prepare_stage` 默认整目录 staging（88 文件 / 7.68GB，`stage/75/hook.ini` 位于根目录），仅将 staging `hook.ini` 按字节把 `CHANGEWINDOW=1` 改为 `CHANGEWINDOW=0`（单字节偏移 129，其余字节与 CRLF 不变；源目录未改，源 `hook.ini` sha256 保持 `a5f360fd...`，staging 为 `fad0a7f5...`）；未改 `prepare_stage.py`。临时 `/sdcard/torii_winedebug`=`+err` 采集 `Download/torii-wine.log`，按任务先选 `otomeki.exe`，再测目录自带 `otomeki_ckr.exe`，手动点补丁提示 OK / SdWrap / New Game 并推进。
- 验证结果：
  - `otomeki.exe` + `CHANGEWINDOW=0`：logcat `ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D -> vulkan`、`locale=ja_JP.UTF-8 engine=KIRIKIRI`；无 `c0000417` / WineDbg / `_invalid_parameter`。先出补丁作者提示框（点 OK），随后弹 SdWrap「最新のソフト電池ランタイムプログラム…ダウンロードサイトに接続しますか？」——`otomeki.exe` 为 SoftDenchi/SdWrap 加壳下载版且 prefix 无 SoftDenchi runtime，点 いいえ(N) 退出回 MainActivity；原 FONTCHANGER 崩溃已消除，但 `otomeki.exe` 自身仍进不了游戏。
  - `otomeki_ckr.exe` + `CHANGEWINDOW=0`（导入后 Torii 库默认选中的也是 `otomeki_ckr.exe`）：同上前提日志，无 `c0000417` / WineDbg；约 10s 进标题（オトメ世界の歩き方 THE MAIDEN'S WORLD，New Game/Load Game/Config/Gallery/End Game）→ New Game → 中文正文「这个世界，没什么好东西。」→ 推进后 CG 场景中文对话「「刚才那个没事。是我们的炮击」」，字体渲染正常、进程存活（约 20% CPU 空闲）。补充对照：`otomeki_ckr.exe` 在 `CHANGEWINDOW=1` 下也能启动并显示同一中文首句（无崩溃），但 `otomeki.exe` 在 `CHANGEWINDOW=1` 下仍 `0xc0000417` 崩溃（#169 已证），故 `CHANGEWINDOW=0` 对 `otomeki.exe` 路径必要、对 `ckr` 无副作用。#75 由 FAIL 记 **PASS**。
  - 证据：`devshots/s75_183_launch_small.jpg`（补丁提示）、`s75_183_after_ok_small.jpg` / `s75_183_dialog_small.jpg`（SdWrap）、`s75_183_title_small.jpg`（标题）、`s75_183_story_small.jpg` / `s75_183_story_crop_small.jpg`（中文正文）、`s75_183_adv5_small.jpg`（推进后中文对话）；`devtest/log_075_183.txt`（otomeki.exe + CHANGEWINDOW=0，无崩溃）、`log_075_183_ckr.txt`、`wine_075_183_ckr.txt`（otomeki_ckr.exe + CHANGEWINDOW=0）；`devtest/results/075.json`。
- 生产改动建议（本轮未改代码）：在启动前兼容处理里对 `hook.ini` 做幂等自动修正——仅当 `hook.ini` 命中 FONTCHANGER 补丁配置（含 `LOADDLL=FONTCHANGER.dll`）且存在 `CHANGEWINDOW=1` 时，按字节改写为 `CHANGEWINDOW=0`（可先备份 `hook.ini.torii_bak`，已是 0/无该键则不写；只改这一行，保留其余字节/编码）；同时保持 Torii 现有 `_ckr` 优先选 exe 的行为。
- 影响范围与清理：仅更新 `docs/DEVLOG.md`、`.local-device/devtest/results/075.json` 与小尺寸证据/精简日志；未改生产代码、资源、签名或版本号，未卸载、未清应用数据。测试后退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame/オトメ世界の歩き方`、`/sdcard/torii_winedebug`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml`，`/sdcard/Galgame` 为空；删除本地 `stage/75`（7.68GB）、全尺寸截图与 OCR 中间文件。
- 累计：PASS 112、FAIL 14、NO_CN 4、ERROR 0（#75 由 FAIL 记 PASS）。


## 184. 2026-12-28：#123 闪耀青春追逐记 EVB 解包 + WOW6432Node/vulkan 真机复测（e06d7363 崩溃消除，custom.ks:84 GetTileState 异常仍 FAIL）

- 问题：#123 中文补丁 `闪耀青春追逐记.exe`（87,206,912 字节，Enigma Virtual Box 壳，VFS 1515 个非 dll 文件 / 187MB）此前在 WOW6432Node/vulkan 修复前解包后运行约 15s 抛 C++ 异常 `e06d7363` / 黑屏 FAIL；需在 0.5.55（vc135）上复测 EVB 解包、KiriKiri/渲染/locale 日志与能否进入中文标题/正文。
- 做法：不构建、不改生产代码；真机 d404a578（0.5.55 / versionCode 135，不卸载、不清数据）。用 `prepare_stage.py` 默认整目录 staging（96 文件 / 6.7GB，保留 `闪耀青春追逐记.exe` 与源目录全部 xp3/update.pck/plugin/savedata；源与 staging 的 exe sha256 均为 `e1856924d0bc902e...`，源目录未改）；adb push 96 files（38.1MB/s，rc=0）→ 导入 → 选 `闪耀青春追逐记.exe` → 清 logcat 后启动；观察 logcat、截图/OCR、点击对话框。
- 验证结果：logcat 确认 `ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiFont: linked 2 system font(s)`、`ToriiGameCompat: extracted 1515 Enigma virtual file(s)`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D  -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=KIRIKIRI`，全程无 `e06d7363` / `Unhandled exception` / `err:msvcrt` / `WineDbg`。启动后先显示 SAGA PLANETS Logo（进程 `闪耀青春追逐记.exe` 存活，RSS 约 437-467MB），点击后进入标题背景画面但弹出 KiriKiri Information 对话框：「例外が発生しました。ファイル: custom.ks 行: 84 メッセージ: [GetTileState] が定義されていません Member "GetTileState" does not exist」；点「確定」后游戏退出回 MainActivity，无标题菜单/中文正文。原 e06d7363 崩溃已不再出现，但 EVB 解包后的中文补丁脚本在 `custom.ks:84` 调用未定义成员 `GetTileState`，仍 FAIL（疑与 `krkrpatch.dll` 被 EVB 解包跳过/未注入或补丁脚本与引擎不匹配有关，本轮未改代码）。
- 证据：`devshots/s123_184_01_small.jpg`（SAGA PLANETS Logo）、`s123_184_02_small.jpg`（标题背景 + custom.ks:84 GetTileState 对话框）、`s123_184_03_small.jpg`（退出回 MainActivity）；`devtest/log_123_184.txt`（关键 logcat，无崩溃）；`devtest/results/123.json`。
- 影响范围与清理：仅更新 `docs/DEVLOG.md`、`.local-device/devtest/results/123.json` 与小尺寸证据/精简日志；未改生产代码、资源、签名或版本号，未卸载、未清应用数据。测试后已退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame/闪耀青春追逐记`、`/sdcard/ui.xml`、`/sdcard/Download/torii-wine.log`，`/sdcard/Galgame` 为空；删除本地 `stage/123`（6.7GB）、全尺寸截图与 OCR 中间文件。
- 累计：PASS 112、FAIL 14、NO_CN 4、ERROR 0（#123 维持 FAIL）。

## 185. 2026-12-28：#75 同目录 _ckr.exe 自动优先（离线 javac/匹配验证 + 真机回归 PASS）

- 问题：#75《オトメ世界の歩き方》源目录同时有 `otomeki.exe`（SoftDenchi 加壳，Wine 弹缺 SoftDenchi runtime 后退出）和 `otomeki_ckr.exe`（自带破解，真机当前 APK 可进入中文标题/正文）；若 Torii 库/快捷方式保存或选中 `otomeki.exe` 则启动失败。需在启动前兼容处理里自动优先同目录 `<stem>_ckr.exe`，且不影响 `_Crack`/`_crack` 命名游戏。
- 做法：在 `ToriiGameCompat.prepare()` 计算最终 `effectiveExe` 后调用新增 `preferCkrExecutable()`：仅当 `effectiveExe` 存在且为 `.exe`、文件名（不含扩展）不以 `_ckr` 结尾时，在 `effectiveExe` 同目录直接同级（不递归备份子目录）查找 `<stem>_ckr.exe`；大小写不敏感，优先精确 `stem + "_ckr.exe"` / `stem + "_ckr.EXE"`，要求为普通文件、`canExecute()` 且大小 > 1KB；命中则写 `result.preferredExeFile = sibling` 并输出 `ToriiGameCompat: prefer cracked exe X_ckr.exe over X.exe`。只匹配 `_ckr` 后缀，不改 `hook.ini`；对 `launchExe=null`、不存在文件、别名路径、`_ckr` 自身均安全。
- 影响范围：仅改 `android/app/src/main/java/com/winlator/torii/ToriiGameCompat.java`（新增 `preferCkrExecutable` / `findCkrSibling` / `isUsableCkrExe` 及一处调用）；不新增资源/设置项/权限，不影响 `_Crack`/`_crack`（#22/#50/#51/#79/#105）；`hook.ini` 保持原样。
- 离线验证：未跑 Gradle/真机。JDK17（`android/.toolchain/sdk/jdk17`）+ `android-37.0/android.jar` + 现有 release 字节码/Kotlin 类离线 `javac` 编译 `ToriiGameCompat.java` 通过（exit 0）；Java 反射 harness 46/46 PASS：真实 #75 目录 `otomeki.exe` -> `otomeki_ckr.exe`（含日志/字段赋值），`otomeki_ckr.exe` 自身不变，`launchExe=null`/不存在文件/别名路径/目录/小文件/仅备份子目录 `_ckr` 不命中；真实 #22/#50/#51/#79/#105 目录的启动名与 `_Crack`/`_crack` 名称均不命中（如 `DC5SH_DeepSeek-V3-0324.exe`、`DC5PH_gpt4o.exe`、`ラブピカルポッピー！.exe`/`_Crack.exe`、`放課後シンデレラ２.exe`/`_Crack.exe`、`start_game_limelight_lj_cn.exe`/`limelight_lj_Crack.exe`）。

## 186. 2026-12-28：#77 シークレットラブ（仮）全角「ＭＳ ゴシック」字体别名（离线生成/javac/字体校验，待真机）

- 问题：#77《シークレットラブ（仮）》汉化版在 zh_CN 下由 BGI/Ethornell 按 charset 134（GB2312）枚举字体，找不到 family=`ＭＳ ゴシック`（全角 U+FF2D U+FF33 + 空格 + U+30B4 U+30B7 U+30C3 U+30AF）的字体；脚本 `ipl._bp` 报「指定されたフォント [ ＭＳ ゴシック ] の拡張情報は登録されていません」后错误路径让主线程持锁、窗口黑屏，并非字体死锁本身。WSL 用覆盖 GB2312 的字体重命名 family 为 `ＭＳ ゴシック` 后 BGIError 消失并显示标题。现有 `runtimes/fonts/msyh_alias.ttf`（Sarasa SC GB2312 子集，2,167,640 字节，cmap 7883）已有 GB2312 覆盖且许可可用。
- 做法：
  - 新增资产 `android/app/src/main/assets/runtimes/fonts/msgothic_alias.ttf`（2,167,636 字节，SHA-256 `cd24cb66c65e3a8030ffb265aed45c4867b7cb451e6d1c047182b5fd35a64080`）：从 `msyh_alias.ttf` 副本用 fontTools 仅修改 name 表：nameID 1/4/16 改为 `ＭＳ ゴシック`，nameID 3/6 改为 `MSGothic-Torii`（0x409 记录）；保留原 cmap/glyf/hmtx/OS2/GSUB/GPOS 等字体数据与相近体积，不改原 `msyh_alias.ttf`。
  - `ToriiFontSetup` 新增 `MSGOTHIC_FONT_ASSET` / `MSGOTHIC_FONT_NAME` / `MSGOTHIC_FONT_SIZE`；`ensureGameFonts` 在清理旧游戏字体后，仅当 `ToriiCompatAssets.findFile(gameDir, "secretlove_chs.dll") != null` 且 `context != null` 时调用 `installAliasFont(..., "ＭＳ ゴシック")`。清理旧游戏字体时豁免 `torii_msgothic_alias.ttf`，避免装完后被清理或下次重复复制；`installAliasFont` 已存在且大小正确时直接跳过复制与注册（幂等），安装日志为 `installed font alias torii_msgothic_alias.ttf -> ＭＳ ゴシック`。
  - 不把 ASCII `MS Gothic` 加入该别名：BGI 脚本请求全角族名，RuntimePack 已自带真实 `msgothic.ttc`，且该字体仅对含 `secretlove_chs.dll` 的游戏条件安装，避免全局安装污染真实 MS Gothic 与 #92/#54 等 BGI 字体匹配。
  - 注册确认：`readFontFamilyNames` 从新字体 name 表读取到 `[ＭＳ ゴシック]`，`ToriiRegistryFile` 将其按 `\xff2d\xff33 \x30b4\x30b7\x30c3\x30af (TrueType)` 写入 system.reg 的 Fonts 节，`registerFont` 日志 `register font 'ＭＳ ゴシック' -> true`。
- 影响范围：新增 `android/app/src/main/assets/runtimes/fonts/msgothic_alias.ttf`；修改 `android/app/src/main/java/com/winlator/torii/ToriiFontSetup.java`（常量、条件安装、清理豁免）；未改 `msyh_alias.ttf` 及其他既有别名，未改签名/包名/Manifest/资源键/版本号；无 `secretlove_chs.dll` 的游戏不安装该字体，#92/#54/#115 既有字体别名行为不变。
- 离线验证：未跑 Gradle/真机。fontTools 校验新字体大小 2,167,636 字节，`cmap` 7883 字符映射与 `msyh_alias.ttf` 完全一致，`glyf/loca/hmtx/hhea/maxp/OS/2/GSUB/GPOS/GDEF/post/vhea/vmtx/gasp/VORG` 表字节一致，name 表仅上述 5 条记录变更。JDK17 + `android-37.0/android.jar` + 现有 release `classes.jar`/`R.jar` 离线 `javac` 编译 `ToriiFontSetup.java`、`ToriiRegistryFile.java`、`ToriiCompatAssets.java` 通过（exit 0）；Java harness 验证 `readFontFamilyNames` 返回 `[ＭＳ ゴシック]`，`registerFont` 写入临时 system.reg 全角注册行并输出 `register font 'ＭＳ ゴシック' -> true`。
- 待真机验证：下次构建 release APK 后覆盖安装（不卸载、不清应用数据），导入/启动 #77（`シークレットラブ（仮）_ai.exe`），logcat 应出现 `installed font alias torii_msgothic_alias.ttf -> ＭＳ ゴシック`、`font names torii_msgothic_alias.ttf -> [ＭＳ ゴシック]`、`register font 'ＭＳ ゴシック' -> true`，BGIError 消失并进入中文标题/正文；二次启动应无 install 日志（幂等）。回归 #92/#54/#115：不出现该新 install 日志（仅 #77 出现），中文标题/正文及既有 msyh/sourcehan/xinsong 别名不受影响。
- 累计：PASS 112、FAIL 14、NO_CN 4、ERROR 0（本轮未改测试结论计数）。


## 187. 2026-12-28：#47 AnimalxPanic 真机复测（汉化补丁正文仍为日文，维持 FAIL）

- 问题：WSL 离线用 wine-devel 10.10（带 i386-unix 传统 32 位）对 #47 现有 staging 验证时可进入中文正文；需确认 0.5.55 真机默认启动 `anipani.chs.exe` 是否同样进入中文。
- 做法：真机 d404a578（不卸载、不清数据），`prepare_stage.py 47` 生成 staging（39 文件 / 4.0G；根目录 `anipani.chs.exe` 137,728B、`anipani.chs.dat` 6,939,648B (2.0)、`anipani.chs.dll` 29,184B，sha256 与源 2.0 一致），adb push 到 `/sdcard/Galgame/AnimalxPanic` 并导入库；启动文件默认 `anipani.chs.exe`（sheet 显示一致），清 logcat 后启动；手动点「最初から始める」→ 点击跳过日文免责声明（「この物語はフィクションです…」「このゲーム内のプログラム・データ…」）→ 等待首场景加载并继续推进。另启 `/sdcard/torii_winedebug`=`+loaddll,+file,+err` 采集 Wine 日志复核加载情况。
- 结果：**仍为日文原版，未出现中文正文，保持 FAIL**。首场景正文显示「静寂に包まれた夜の公園に、小さな影が現れる」（预期汉化「夜色寂静的公园里，出现了小小的身影。」）；继续推进 CG 旁白「宝石は星の形をしていて、ダイヤとも水晶とも違う不思議な煌めきを放っていた。」与对话「これで世界はニャロン様の思うがままニャ！ニャーッハッハッ！」均为日文；游戏可交互推进、进程存活，未崩溃/未退出。logcat：`launchGame: ToriiGame{AnimalxPanic, exe=anipani.chs.exe, container=1}`、`ToriiCompat: engine=ETHORNELL wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D -> vulkan`、`ToriiCompat: locale=zh_CN.UTF-8 engine=ETHORNELL`、`ToriiFont: font names NotoSansSC-Bold.otf -> [Noto Sans SC Bold, Noto Sans SC]`；Wine 日志确认 `anipani.chs.exe` → 子进程 `anipani.chs.dat` → `anipani.chs.dll` 均 `native` 加载（`anipani.chs.dat at 00400000`、`anipani.chs.dll at 7BBB0000`），进程在 `experimental wow64 mode` 启动，无 `Unhandled exception` / `WineDbg` / 崩溃；`BGI.gdb` 读取 4 次后重写 209,918B。离线对照（同一组 staging 文件、空/源 UserData、NotoSansSC 字体，WSL wine-devel 10.10 传统 32 位）在 `C.UTF-8` 与 `zh_CN.UTF-8` 下均复现两页免责声明→中文首句「夜色寂静的公园里，出现了小小的身影。」。设备端差异线索：Torii rootfs 仅 64 位 Wine + experimental wow64/Box64；真机日志 `Loaded C:\windows\system32\VERSION.dll at 7BB90000: native`（Torii 运行时装入了原生 version.dll），WSL 为 `builtin`；#125 当时只核对标题（补丁本就不翻译），未能排除原生 VERSION.dll / wow64 下补丁生效路径的影响，本轮时间盒内未定位根因。
- 证据：`devtest/log_047_187.txt`、`devtest/wine_047_187.txt`、`devtest/results/047.json`（截图核验标题/两页免责声明/日文场景后已随全尺寸与预览图清理）。
- 影响范围与清理：仅真机验证与记录，未改生产代码/资源/签名/版本号，未卸载、未清应用数据；测试后已退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame/AnimalxPanic`、`/sdcard/torii_winedebug`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml`（`/sdcard/Galgame` 为空）；删除本地 `stage/47`（4.0G）、临时脚本/日志/截图与 WSL 临时测试副本。
- 累计：PASS 113、FAIL 13、NO_CN 4、ERROR 0（#47 维持 FAIL，计数不变）。


## 188. 2026-12-28：#47 AnimalxPanic 汉化补丁 VERSION hook 改用 builtin version.dll（真机仍日文 FAIL）


## 189.


## 190. 2026-12-28：收尾清理——回退 #47 version=b 与 #110 box64 STABILITY 未通过实验（最终 PASS 113 / FAIL 13 / NO_CN 4）

- 问题：130 款 PC Galgame 收尾阶段，两项实验性修复经真机验证均未生效：#47 AnimalxPanic 的 `version=b`（第 188 节，VERSION.dll 已从 native 切到 builtin，正文仍为日文原版，维持 FAIL）、#110 添いカノ的 box64 STABILITY 预设（第 189 节，仍约 20-30s 后弹 Settec 栈溢出错误框，维持 FAIL）。这两条仅服务未通过游戏的专用分支需从生产代码回退，同时确认所有已验证通过的修复完整保留。
- 做法：
  - `android/app/src/main/java/com/winlator/torii/ToriiGameCompat.java`：删除 `prepare()` 中 `hasAnimalxPanicVersionHook(gameDir)` 分支（`result.dllOverrides.add("version=b")` 与 `Third-party loader VERSION hook -> version=b` 日志）及 helper；保留全局 `version=n,b` 与其他自带 `version.dll` 代理游戏触发的 `winegstreamer=d` 逻辑。
  - 同文件删除 `Result.disableBox64Dynarec` 字段、`prepare()` 中 `isSettecProtectedNexas()` 分支及日志，以及仅为其新增且已无其它引用的 `isSettecProtectedNexas` / `indexOfUtf16Le` / `peImportsDll` / `rvaToOffset` / `readAsciiString` / `readU16` / `readU32` helper；保留 `isOldTvp2DdrawExe` 使用的 `indexOfAscii`。
  - `android/app/src/main/java/com/winlator/XServerDisplayActivity.java`：删除仅 #110 使用的 `import com.winlator.box64.Box64Preset;` 与 `if (gameCompat != null && gameCompat.disableBox64Dynarec) { ... guestProgramLauncherComponent.setBox64Preset(Box64Preset.STABILITY); ... }` 分支及注释；保留通用 `setBox64Preset(launchArgs...)` 与 `setBox64Version(...)` 调用及其它启动逻辑。
  - 保留全部已验证通过修复：`ToriiGameCompat` 的 #90/#113 EVB 注入壳规则、旧 TVP2 `ddraw=d`、#96/#97 WillPlus 注册表预设、#100 X'moe loader 注入、#86 Majiro 补全、#75 `_ckr` 优先等；`ToriiFontSetup` 各字体 alias（#77 全角 `ＭＳ ゴシック`、#54 SourceHan、#115/#116 Siglus 等）；`XServerDisplayActivity` 的 #178 原生 DirectShow、#69 YURIS 1920×1080、#120 近月 config/中文包装 exe 优先等。
- 影响范围：仅删除上述两个未通过实验的专用分支、字段、helper 与 import；不触碰其它游戏启动路径、签名/包名/Manifest/资源键/持久化字段/版本号，未卸载、未清应用数据。
- 验证：`android/build.ps1 :app:assembleRelease -PtoriiCodeOnly` 构建 **BUILD SUCCESSFUL**（1m 4s，`compileReleaseJavaWithJavac` 通过，`app-release.apk` 约 21MB）；`adb -s d404a578 install -r android/app/build/outputs/apk/release/app-release.apk` 覆盖安装 Success；`adb shell monkey -p io.github.anderwer.torii 1` 启动后 `topResumedActivity=io.github.anderwer.torii/com.winlator.MainActivity`、进程存活且 logcat 无 `FATAL EXCEPTION`/`AndroidRuntime`；设备 `/sdcard/Galgame` 为空，无 `/sdcard/torii_*`、`/sdcard/ui.xml`、`/sdcard/Download/torii-wine.log` 残留；本地未遗留新临时文件；`git diff --check` 除 `docs/DEVLOG.md` 既有整文件 CRLF 行尾差异外无问题（源码改动区域检查 exit 0）。未 commit/push。
- 最终计数：PASS 113、FAIL 13、NO_CN 4、ERROR 0。最终剩余 13 项 FAIL：#7、#47、#49、#94、#96、#97、#109、#110、#111、#112、#113、#120、#123。


## 191. 2026-12-28：#113 灰色的迷宫窗口模式复测（选ウィンドウ后主线由美子After为纯白窗口，仍 FAIL）

- 问题：上一轮真机（0.5.55 vc135，原生 DirectShow 已生效）中，模式选择选「フルスクリーン」进标题/Scenario Select 正常，但主线「由美子After」持续纯黑（有音频、无崩溃）；怀疑视频/窗口渲染在全屏与窗口模式行为不同，需改选「ウィンドウ」复测能否正常显示中文剧情。
- 做法：不构建、不改生产代码；真机 d404a578（0.5.55，不卸载、不清数据），时间盒内完成。`prepare_stage` SPECIAL 113 staging（补丁复制到根，45 文件 / 6.22GB）→ adb push 到 `/sdcard/Galgame/灰色的迷宫` → Torii 导入并选 `Grisaia2_cn.exe` 启动，清 logcat；启动黑屏后点侧栏「全屏」，在「画面モードを選択してください」中点击右侧「ウィンドウ」；进入标题后点「开始游戏」进 Scenario Select，再点「由美子After」并多次点击/Enter/Esc、等待约 70s，截屏取证。
- 结果：
  - 启动约 80s 黑屏后点侧栏「全屏」出现日文模式选择框；本轮选「ウィンドウ」后先显示中文汉化免责声明页，随后中文标题画面（灰色的迷宫，开始游戏/继续游戏/系统设置/information/结束游戏）与 Scenario Select（请选择剧本开始，含由美子After/小剧场等）均正常渲染；logcat 确认 `engine=CATSYSTEM2 wine=wine-10.10-custom`、`wined3d renderer Software\Wow6432Node\Wine\Direct3D -> vulkan`、`locale=ja_JP.UTF-8`、guard 仍 `too small for inject, direct launch` 直接启动 `Grisaia2_cn.exe`。
  - 点主线「由美子After」后出现带 Wine 标题栏（红图标 + 最小化/最大化/关闭）的窗口，客户区持续纯白（截图 mean=(199.9,199.9,199.9)、nonblack=0.795），`Grisaia2_cn.exe` 存活、CPU 约 53%，音频有 1 条 active 音轨；等待约 70s、多次点击窗口中心与 Enter/Esc 画面仍纯白，未出现中文正文、立绘或视频；与全屏模式的纯黑（mean=(1,1,1)）不同，但同样无剧情画面与文字，且无法确认视频/正文渲染正常。
  - 证据：`devshots/s113_191_17_small.jpg`（模式选择）、`s113_191_20_small.jpg`（中文免责声明）、`s113_191_23_small.jpg`（中文标题）、`s113_191_27_small.jpg`（中文 Scenario Select）、`s113_191_37_small.jpg`（主线纯白窗口+标题栏）；`devtest/log_113_191.txt`、`devtest/results/113.json`。#113 维持 **FAIL**。
- 影响范围与清理：仅更新 `docs/DEVLOG.md`、`.local-device/devtest/results/113.json` 及小尺寸证据/精简日志；未改生产代码/资源/签名/版本号，未卸载、未清应用数据。测试后已退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame/灰色的迷宫`（`/sdcard/Galgame` 已空）、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/ui.xml`，删除本地 `stage/113`（6.22GB）与全尺寸截图/OCR 中间文件。
- 累计：PASS 113、FAIL 13、NO_CN 4、ERROR 0（#113 维持 FAIL，计数不变）。


## 192. 2026-12-28：#123 闪耀青春追逐记 VFS 根目录 krkrpatch.dll A/B 真机复测（dll 可加载但仍报 GetTileState 未定义，维持 FAIL）

- 问题：#123（EVB 壳 `闪耀青春追逐记.exe`）SAGA logo 后在 `custom.ks:84` 报 `Member "GetTileState" does not exist`；怀疑 Android Wine EVB 壳需要磁盘上存在 VFS 根目录的 `krkrpatch.dll` 才能加载插件函数，需 A/B 验证。
- 做法：不构建、不改生产代码；真机 d404a578（0.5.55 / versionCode 135，不卸载、不清数据）。`prepare_stage` 默认整目录 staging（96 文件 / 6.7GB），再把 `.local-device/extras/123/krkrpatch.dll`（106,496 字节，sha256 `a7acf730361150b3...`）复制到 staging 根目录（与 `闪耀青春追逐记.exe` 同级），adb push 97 files（38.0MB/s，rc=0）→ 导入 → 选 `闪耀青春追逐记.exe` → 清 logcat 启动；点过 SAGA logo 观察标题画面与错误框；随后写 `/sdcard/torii_winedebug` 首行 `+loaddll` 重启一次，确认 `krkrpatch.dll` 是否被加载。
- 结果：SAGA PLANETS Logo 后点中心，仍弹出同样的 KiriKiri Information 对话框：「例外が発生しました。ファイル: custom.ks 行: 84 メッセージ: [GetTileState] が定義されていません Member "GetTileState" does not exist」，点「確定」退出回 MainActivity，无标题菜单/中文正文。`+loaddll` 的 `Download/torii-wine.log` 确认 `Loaded L"C:\Galgame\闪耀青春追逐记\krkrpatch.dll" at 10000000: native`（另有 14 个 `plugin\*.dll` 以 native 加载、无 module 加载错误），即 `krkrpatch.dll` 已实际加载，但 `GetTileState` 仍不存在；`krkrpatch.dll` 二进制内也查不到 `GetTileState`（ASCII/UTF-16）字符串（`DrawDeviceD2D/extNagano/k2compat/kagexopt/lzfs/psd/win32ole` 7 个插件未出现在本轮 `+loaddll` 日志，本地这些 dll 亦无该字符串）。A/B 结论：仅在 VFS 根目录放置 `krkrpatch.dll` 不能消除 `GetTileState` 错误，#123 维持 **FAIL**。
- 证据：`devshots/s123_192_01_small.jpg`（SAGA PLANETS Logo）、`s123_192_02_small.jpg`（标题背景 + custom.ks:84 GetTileState 错误框）、`s123_192_03_small.jpg`（+loaddll 重启后相同错误框）；`devtest/log_123_192.txt`（本轮 logcat）、`devtest/wine_123_192_loaddll.log`（+loaddll 日志，含 krkrpatch.dll 加载行）；`devtest/results/123.json`。
- 影响范围与清理：仅更新 `docs/DEVLOG.md`、`.local-device/devtest/results/123.json` 与小尺寸证据/日志；未改生产代码、资源、签名或版本号，未卸载、未清应用数据。测试后已退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame/闪耀青春追逐记`（`/sdcard/Galgame` 已空）、`/sdcard/torii_winedebug`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml`，删除本地 `stage/123`（6.7GB）、临时脚本、全尺寸截图与 OCR 中间文件。
- 累计：PASS 113、FAIL 13、NO_CN 4、ERROR 0（#123 维持 FAIL，计数不变）。

## 193. 2026-12-28：WillPlus AdvHD #96/#97 locale 改 ja_JP 真机复测（两作均 PASS；#96 需 nomovie 绕过 OP 崩溃）

- 问题：#96《恋慕之心的交织方式》/#97《恋慕之心的交织方式 ～愿交织的思念永恒～》此前在 zh_CN.UTF-8（ACP=936）下能进中文标题/菜单/角色选择，但剧情正文空白并出现 st01 子层不存在错误。离线分析：剧本含 Shift-JIS 日文文件名（如 `E_由希江_AL.PNA`），游戏用 CP_THREAD_ACP 转换，ACP=936 导致文件名乱码、资源找不到；改用 ja_JP.UTF-8（ACP=932）可正确查找资源，中文正文由 hook.dll 的 `^8` UTF-8 路径渲染。
- 做法：不构建、不改生产代码；真机 d404a578（0.5.55 / vc135 clean APK，不卸载、不清数据）。临时写入 `/sdcard/torii_locale.txt`=`ja_JP.UTF-8`，分别用 `prepare_stage`/`run_one` 流程推送、导入、选 exe 启动 #96/#97，清 logcat 后确认 `ToriiCompat: locale=ja_JP.UTF-8 engine=PC`。测试后删除全部临时开关/日志/设备目录并回 MainActivity。
- 结果：
  - #96：直接启动时开场 `OP.DAT` 播放中崩溃（wine 日志 `Unhandled page fault on write access to D0FFD200 at address 003A007B`，WineDbg 弹「プログラム エラー torii_launch_...exe」）；临时加 `/sdcard/torii_nomovie` 绕过 DirectShow 后不再崩溃，正常进入中文标题（恋慕之心的交织方式，START/CONFIG/EXTRA/ICHIKA/EXIT），点 START 进入清樱学园场景并推进，无 st01/子层错误（logcat 检索 0 条），对话框显示中文角色名「沙织」与正文「我也是二年级Ａ组的，学生会长月岛沙织」→ **PASS**（证据 `devshots/s96_193_title_small.jpg`、`s96_193_story_small.jpg`、`s96_193_story_crop.jpg`、`devtest/log_096_193.txt`、`devtest/wine_096_193_crash.txt`）。OP.DAT 崩溃为独立遗留问题，本次通过依赖 nomovie。
  - #97：进入中文标题 → START → CHARACTER SELECT（月岛沙织/柊美樱/鸣海朱子/久远寺日和/篠木由希江/皇城一花及后日谈中文可见）→ 点「沙织后日谈」进入剧情，无 st01/子层错误（logcat 检索 0 条），对话框显示中文正文「清樱学园与白羽学园——」「又正好赶上两所学校的理事长在这个时期结婚，这次合校又被比喻为『两所名校结婚』……」→ **PASS**（证据 `devshots/s97_193_title_small.jpg`、`s97_193_select_small.jpg`、`s97_193_story_small.jpg`、`s97_193_story_crop.jpg`、`devtest/log_097_193.txt`）。
- 影响范围与清理：仅更新 `docs/DEVLOG.md`、`.local-device/devtest/results/096.json`、`097.json` 与小尺寸证据/精简日志；未改生产代码/资源/签名/版本号，未卸载、未清应用数据。已删除 `/sdcard/torii_locale.txt`、`/sdcard/torii_nomovie`、`/sdcard/torii_winedebug`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml` 与 `/sdcard/Galgame/*`（`/sdcard/Galgame` 已空），并清理本地 staging/临时全尺寸截图/大日志。
- 累计：PASS 115、FAIL 11、NO_CN 4、ERROR 0（#96/#97 由 FAIL 记 PASS）。剩余 FAIL 11 项：#7、#47、#49、#94、#109、#110、#111、#112、#113、#120、#123。

## 194. 2026-12-28：WillPlus AdvHD #96/#97 自动 ja_JP locale 与自动跳过 DirectShow 动画（生产化，真机复测通过）


## 195. 2026-12-28：#47 AnimalxPanic V2.0 汉化补丁改用 torii_inject + anipani_patch.dll 与 SimHei 字体别名（离线落地，待真机验证）

- 问题：#47《AnimalxPanic》V2.0 汉化补丁由 `anipani.chs.exe` 拉起 `anipani.chs.dat`（6,939,648 字节，MD5 `78f1b437f24ec1e427a13074074828b1`）并加载 `anipani.chs.dll`。Torii 的 64 位 Wine experimental wow64 + Box64 下该 DLL 的 inline hook 不生效，正文仍是日文原版（#187/#188 已确认；`version=b` 实验无效已在 #190 回退）。WSL 已验证可行方案：用 `torii_inject.exe` 直接启动 `anipani.chs.dat` 并注入 32 位 PE（i386，源码仅用 KERNEL32 API）`anipani_patch.dll`，后台轮询 VMP 解包完成后把内存 `base+0x9e6ac`、`base+0x12ab9c` 写为 `0xFDE9`（CP 65001）、`base+0x836ac` 写为 `0x86`（GB2312），并把 `.rdata` 的 `base+0x113140`、`base+0x113150` 字体名改为 `SimHei`；配合 SimHei 字体族后正文出现中文「夜色寂静的公园里，出现了小小的身影。」。
- 做法：
  - 新增资产 `android/app/src/main/assets/compat/anipani_patch.dll`（5,120 字节，PE32 i386，SHA-256 `787107372d424b957a9d363523e8d75f8186b957a1146f5311bd58ab523e6773`）；源码留档 `android/tools/compat/anipani_patch.c`（无本地路径/异常注释，SHA-256 `5c0403ae90691a0e90d1a9691a54e5f8c80eab21e88b971fe8987f67230be967`）。
  - `ToriiCompatAssets` 新增 `ensureAnipaniPatch(Context, File gameDir)`：从 `compat/anipani_patch.dll` 读取并写到游戏根目录 `anipani_patch.dll`，目标已存在且长度/内容一致时跳过（幂等）；保留 `ensureInjector`。
  - 新增 `ToriiAnimalxPanicCompat`：`findDat` 根目录大小写不敏感查找 `anipani.chs.dat`，仅长度 6,939,648 且流式 MD5 为 V2.0 值（`78f1b437f24ec1e427a13074074828b1`）时命中，1.0 补丁（9,414,144 字节）与其他游戏不误触发；命中后调 `ensureAnipaniPatch` + `ensureInjector`，设置 `preferredExeFile = dat`、`wrapperFile = torii_inject.exe`、`wrapperArgs = "<实际 dat 文件名>" "anipani_patch.dll"`，日志 `ToriiAnimalxPanic: patch anipani.chs.dat via torii_inject + anipani_patch.dll`。`ToriiGameCompat.prepare()` 在 old TVP2 `ddraw=d` 检测之后作为最后一个 wrapper 设置调用，确保不被 #90 EVB / #100 Xmoe / Siglus 等覆盖；#47 的 `anipani.chs.dat` 非 EVB、无 `.Xmoe`、无 `secretlove_chs.dll`，既有分支均不会误匹配。`preferredExeFile` 基名仍为 `anipani.chs`，locale 仍按 `_chs`/`chs` 判为 `zh_CN.UTF-8`。
  - 字体：用 fontTools 从 `runtimes/fonts/msyh_alias.ttf` 复制生成 `android/app/src/main/assets/runtimes/fonts/simhei_alias.ttf`（2,167,628 字节，SHA-256 `7afa6f845c48cc4752a41114bcba93833f01367c70c1904ce0b337a32025a6ff`），只改 name 表 0x409 记录：nameID 1/4/16 = `SimHei`、nameID 3/6 = `SimHei-Torii`，保留其余表；`ToriiFontSetup` 新增 `SIMHEI_FONT_ASSET` / `SIMHEI_FONT_NAME` / `SIMHEI_FONT_SIZE`，`ensureGameFonts` 仅当根目录存在 6,939,648 字节的 `anipani.chs.dat` 时调用 `installAliasFont(..., "SimHei")`，清理旧游戏字体时豁免 `torii_simhei_alias.ttf`；不全局安装，#92 msyh / #54 sourcehan / #115 xinsong / #77 msgothic 既有别名不受影响。
- 影响范围：新增 `ToriiAnimalxPanicCompat.java`、`assets/compat/anipani_patch.dll`、`assets/runtimes/fonts/simhei_alias.ttf`、`tools/compat/anipani_patch.c`；修改 `ToriiCompatAssets.java`、`ToriiGameCompat.java`（末尾调用一行）、`ToriiFontSetup.java`；不改包名、签名、`applicationId`、Manifest、资源键、持久化字段或版本号。非 #47 游戏不部署 `anipani_patch.dll`、不改 wrapper、不安装 SimHei 别名。
- 离线验证（未跑 Gradle/真机）：
  - `javac`：`android/.toolchain/sdk/jdk17/bin/javac.exe -source 8 -target 8 -encoding UTF-8 -proc:none`，`android-37.0/android.jar` + 现有 release `classes` / `kotlin-classes` / `R.jar` 编译 `ToriiCompatAssets.java`、`ToriiAnimalxPanicCompat.java`、`ToriiGameCompat.java`、`ToriiFontSetup.java` 通过（exit 0，仅既有 `-source 8` 引导类路径警告）。
  - fontTools：新字体 2,167,628 字节；name 记录 0x409：1/4/16=`SimHei`、3/6=`SimHei-Torii`；cmap 7,883 字符与 `msyh_alias.ttf` 一致；除 name 表与 head 的 checkSumAdjustment（偏移 8-11）外其余表字节一致；`ToriiFontSetup.readFontFamilyNames` harness 返回 `[SimHei]`。
  - Java harness（真实 #47 V2.0 dat 6,939,648 字节 MD5 `78f1b437...`）22/22 PASS：真实 V2.0 命中、大小写 `ANIPANI.CHS.DAT` 命中且 wrapperArgs 使用实际文件名、V1.0（9,414,144 字节）拒绝、错误大小拒绝、同大小改 1 字节错误 MD5 拒绝、缺失/null/非目录拒绝；完整 `ToriiGameCompat.prepare(..., ETHORNELL)` 得到 `wrapperFile=torii_inject.exe`、`preferredExeFile=anipani.chs.dat`、wrapperArgs 精确为 `"anipani.chs.dat" "anipani_patch.dll"`，部署的 `anipani_patch.dll`（5,120 字节）与 `torii_inject.exe` 和资产字节一致；二次 prepare 结果一致且未重写已存在 patch（幂等），破坏 patch 内容后 `ensureAnipaniPatch` 可恢复；无 dat 与 V1.0 dat 均无 wrapper、不部署 patch。
  - WSL 依据：按任务前置 WSL 验证方案落地（`torii_inject.exe` + `anipani_patch.dll` + SimHei 字体族可显示中文正文「夜色寂静的公园里，出现了小小的身影。」）；离线 harness 未运行 Wine/游戏本体。
- 待真机验证：下次构建 release APK 后 `adb install -r` 覆盖安装（不卸载、不清应用数据）；`prepare_stage.py 47` staging 后导入并启动 #47，logcat 应出现 `ToriiAnimalxPanic: patch anipani.chs.dat via torii_inject + anipani_patch.dll`、`ToriiFont: installed font alias torii_simhei_alias.ttf -> SimHei`、`font names torii_simhei_alias.ttf -> [SimHei]`、`register font 'SimHei' -> true`；点「最初から始める」后正文应为中文「夜色寂静的公园里，出现了小小的身影。」；二次启动不应重复出现 alias install 日志（幂等）；回归 #92/#54/#115/#77 不出现 SimHei alias install 日志、既有字体别名与中文正文正常。#47 维持 **FAIL** 直到真机确认。
- 累计：PASS 115、FAIL 11、NO_CN 4、ERROR 0（剩余 FAIL：#7、#47、#49、#94、#109、#110、#111、#112、#113、#120、#123）。


## 196. 2026-12-28：#47 anipani_patch.dll 监视窗口由 15 秒延长至 30 分钟并降低轮询频率（真机仍 FAIL）

- 问题：#195 真机已确认 helper 注入、helper 线程执行、SimHei 字体别名与 charset=134 生效，但正文仍日文。新定位：`anipani_patch.c` 原 `WATCH_MS=15000`，第一次写入后仅监视 15 秒；真机从启动到玩家点「最初から始める」进入剧情常超过 15 秒，之后游戏把 `0x12ab9c` 全局码页重置回 932（Box64 旧翻译块），helper 线程已提前退出无法写回 65001。
- 做法：修改 `android/tools/compat/anipani_patch.c`：
  - `WATCH_MS` 由 `15000u` 改为 `(30u * 60u * 1000u)`（30 分钟，覆盖启动/读盘/进入剧情全过程），首次写入后不再因 15 秒退出，期间任一常量/字体被重置即重新写入；
  - `POLL_INTERVAL_MS` 由 `10u` 改为 `50u`，降低长期驻留轮询 CPU；
  - `WAIT_TIMEOUT_MS=30000u` 等待 VMP 解包超时逻辑、各 RVA/目标值、DllMain 行为不变；同步更新文件头注释。
  - 用 WSL `i686-w64-mingw32-gcc -shared -O2 -s -nostdlib -fno-builtin -ffreestanding -Wl,--entry,_DllMain@12 -Wl,--subsystem,windows ... -lkernel32` 重新编译，替换 `android/app/src/main/assets/compat/anipani_patch.dll`，并同步 `.local-device/extras/47/anipani_patch.c` 与 `anipani_patch.dll`。
- 产物校验：新 DLL 5,120 字节，SHA-256 `07e05432553be41f6aacdd9d27ddc53dcf3deb059b024b195c2088b375e9c60e`（原 `787107372d424b957a9d363523e8d75f8186b957a1146f5311bd58ab523e6773`）；源码 SHA-256 `1f7e697c0c98fb7d4b0517a418a20a535871116707aca9389a2cc97f51c0308f`。`i686-w64-mingw32-objdump -p` 确认 imports 仅 `KERNEL32.dll`（CloseHandle/CreateThread/DisableThreadLibraryCalls/FlushInstructionCache/GetCurrentProcess/GetModuleHandleW/GetTickCount/Sleep/VirtualProtect），Subsystem Windows GUI。
- 影响范围：仅 `android/tools/compat/anipani_patch.c`、`android/app/src/main/assets/compat/anipani_patch.dll`、`.local-device/extras/47/` 副本与本节记录；未改 Java/Kotlin、资源键、Manifest、签名或版本号，未跑 Gradle、未 commit。
- 真机验证（2026-12-28，0.5.55 vc135，`adb install -r` 覆盖安装、不卸载/不清数据，仍 **FAIL**）：
  - 构建与安装：`assembleRelease -PtoriiCodeOnly` 成功（APK 23,140,757B，解包 `assets/compat/anipani_patch.dll` SHA-256 `07e05432553be41f6aacdd9d27ddc53dcf3deb059b024b195c2088b375e9c60e` 与本轮资产一致）并覆盖安装；`prepare_stage.py 47` staging（54 文件 / 4.1G）push 到 `/sdcard/Galgame/AnimalxPanic`（`anipani.chs.dat` 6,939,648B）。
  - 导入阶段：首次系统文件夹选择器列表为空，logcat 见 `ExternalStorage: java.nio.file.NoSuchFileException: /storage/emulated`（`ExternalStorageProvider.isRestrictedPath`）与 `FileSystemProvider: Queried directory "primary:Galgame" is hidden`；执行 `pm clear com.google.android.documentsui` 后列表恢复，成功导入 `AnimalxPanic` 并选中启动文件 `anipani.chs.exe`。
  - 结论与停止：#195 已实测 `WATCH_MS=1800000`/`POLL_INTERVAL_MS=10` 的延长监视版 DLL（标题停留 >15s，27s/40s 进入正文仍日文），时序延长假设已被否定；按协调指令立即停止复测，本轮未再启动进程，未产生新的中文正文证据。结合 #195 的注入/字体/charset 证据，正文仍日文的根因仍在设备 Box64/wow64 下 `0x9E6AC`/`0x12AB9C` 代码页写入不生效或被游戏写回 932，仅延长监视窗口与降低轮询频率无法解决；`results/047.json` 维持 FAIL。
  - 清理：未进入 XServer，已 `移出游戏库` 并删除 `/sdcard/Galgame/AnimalxPanic`、`/sdcard/Galgame/_torii_tmp_47`、`/sdcard/ui.xml`、`/sdcard/torii_winedebug`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt` 及本地 `stage/47`、`devshots/s47_196_*`，回 MainActivity；未卸载、未清应用数据。
- 累计：PASS 115、FAIL 11、NO_CN 4、ERROR 0（#47 维持 FAIL，计数不变；剩余 FAIL：#7、#47、#49、#94、#109、#110、#111、#112、#113、#120、#123）。

## 197. 2026-12-28：回退 #47 helper DLL 实验接入（box64/WoW64 下代码页写入不生效，真机仍 FAIL；最终 PASS 115 / FAIL 11 / NO_CN 4）

- 问题：#47《AnimalxPanic》V2.0 汉化补丁的 `torii_inject.exe` + `anipani_patch.dll` + `SimHei` 字体别名方案经真机验证正文仍为日文原版（第 195/196 节）：helper 注入、字体别名、`SimHei`/`charset=134` 与 `.rdata` 字体名修改均生效，但在设备 Box64 / 实验 WoW64 下 `0x9E6AC`/`0x12AB9C` 代码页写入不生效（被写回 932），延长监视窗口至 30 分钟也无法解决。#47 维持 **FAIL**；本轮把这套未通过的 #47 专用 helper 接入从生产代码与资源中清理掉，同时保留此前所有已验证通过的修复。
- 做法：
  - 删除仅 #47 使用的文件：`android/app/src/main/assets/compat/anipani_patch.dll`、`android/app/src/main/assets/runtimes/fonts/simhei_alias.ttf`、`android/tools/compat/anipani_patch.c`、`android/app/src/main/java/com/winlator/torii/ToriiAnimalxPanicCompat.java`；保留 `android/app/src/main/assets/compat/torii_inject.exe`、`assets/compat/BGI.gdb` 及 `runtimes/fonts/` 下 msyh/xinsong/sourcehan/msgothic 等既有资产。
  - `ToriiCompatAssets.java`：删除仅 #47 的 `ANIPANI_PATCH_ASSET`/`ANIPANI_PATCH_NAME` 常量与 `ensureAnipaniPatch()` 方法；保留 `ensureBgiDatabase()`、`ensureInjector()`、`hasAheadLibWinmm()`、`findFile()`。
  - `ToriiGameCompat.java`：删除 `prepare()` 末尾的 `ToriiAnimalxPanicCompat.prepare(context, gameDir, result)` 调用及对应注释；保留 `ToriiWillPlusCompat`（#96/#97 ja_JP + skipMovie）、`ToriiXmoeCompat`、`ToriiMajiroCompat`、`ToriiKiriKiriSaveCompat`、`ToriiMinoriCompat`、`ToriiEnigmaCompat`、`ToriiSiglusCompat`、`ToriiGameDataCompat`、`ToriiNekuraCompat`、`ToriiWindowConfig`、旧 TVP2 `ddraw=d`、#75 `_ckr` 优先、#90/#113 EVB 注入壳、#100 X'moe、BGI.gdb、AheadLib winmm 等全部其它调用。
  - `ToriiFontSetup.java`：删除仅 #47 的 `SIMHEI_FONT_ASSET`/`SIMHEI_FONT_NAME`/`SIMHEI_FONT_SIZE` 常量、类注释中的 #47 段落、`ensureGameFonts` 中按 `anipani.chs.dat` 大小安装 `SimHei` 别名的条件分支，以及旧游戏字体清理豁免中的 `SIMHEI_FONT_NAME`；保留 `msyh`/`xinsong`/`sourcehan`/`msgothic`（#77 全角 `ＭＳ ゴシック`，仍仅对 `secretlove_chs.dll` 安装）别名、`CJK_FONT_ALIASES` 清理、`FONT_SUBSTITUTES` 等其余逻辑。
  - 用 `grep -rInE 'anipani_patch|ANIPANI_PATCH|ToriiAnimalxPanicCompat|simhei_alias|SIMHEI_FONT|ensureAnipaniPatch|anipani\.chs|6939648'` 检查 `android/` 与 `docs/`（排除构建缓存及本节前的 DEVLOG 历史）确认无残留引用；`.local-device/` 下的历史测试日志/结果与第 195/196 节 DEVLOG 记录作为历史保留，不属于生产代码。
- 影响范围：仅删除上述 #47 专用 helper 资产/字体/源码与 3 个 Java 文件中的 #47 接入点；不改 `applicationId`、包名、签名、Manifest、资源键、持久化字段与版本号（仍 0.5.55 / vc135）；不卸载、不清应用数据；非 #47 游戏启动路径及全部既有通过修复不受影响。
- 验证：
  - 构建：`android/build.ps1 :app:assembleRelease -PtoriiCodeOnly` → **BUILD SUCCESSFUL**（`compileReleaseJavaWithJavac` 通过）；产物 `android/app/build/outputs/apk/release/app-release.apk` 21,726,920 字节。
  - APK 资源确认：`unzip -l` 确认 `assets/compat/` 仅 `BGI.gdb`、`LocaleEmulator_stub.dll`、`torii_inject.exe`，`assets/runtimes/fonts/` 仅 `msgothic_alias.ttf`、`msyh_alias.ttf`、`sourcehan_alias.ttf`、`xinsong_alias.ttf`，无 `anipani_patch.dll` 与 `simhei_alias.ttf`；`classes.dex` 中 `ToriiAnimalxPanicCompat`/`anipani_patch`/`ensureAnipaniPatch`/`simhei_alias`/`torii_simhei` 匹配 0 条。
  - 安装与启动：`adb -s d404a578 install -r .../app-release.apk` → `Success`（覆盖安装，`versionCode=135`、`versionName=0.5.55`）；`adb shell monkey -p io.github.anderwer.torii 1` 启动后 `topResumedActivity=io.github.anderwer.torii/com.winlator.MainActivity`、进程存活（pid 9289），logcat 无 `FATAL EXCEPTION` 或应用崩溃；`/sdcard/Galgame` 为空（0 项），`/sdcard` 下无 `torii_*` 残留，`/sdcard/ui.xml`、`/sdcard/Download/torii-wine.log` 不存在。
  - 工作区检查：`git -c core.whitespace=cr-at-eol diff --check` exit 0；未 commit / push。
- 最终计数：**PASS 115、FAIL 11、NO_CN 4、ERROR 0**。剩余 11 项 FAIL：#7、#47、#49、#94、#109、#110、#111、#112、#113、#120、#123。（第 195/196 节保留为 #47 helper 方案的历史记录。）


## 198. 2026-12-28：#94 常轨脱离creative 原始 Themida hamidashi.exe 与 backup 同名替换真机复测（Wine page fault，仍 FAIL）

- 问题：#94《常轨脱离creative》此前仅用改名 `hamidashi_orig.exe` 的未加壳备份 exe 复测（报「起動ツールの読み込みに失敗しました。」），未在当前 clean APK（0.5.55 / vc135，含 WOW6432Node/vulkan、原生 DirectShow 等）下验证源目录中的原始汉化主体 `hamidashi.exe`（196MB，Themida 加壳）能否启动；此前 Wine10 黑屏/页故障结论主要来自 WSL。
- 做法：不构建、不改生产代码；`prepare_stage.py 94` 默认 staging（未替换/未改名 backup；根目录 `ハミダシクリエイティブ/` 含 `hamidashi.exe` 196,456,618B、`hamidashi.exe.backup` 5,154,304B、`hamidashi.pfs*`、`movie/` 等，21 文件 / 7.1GB），推送至 `/sdcard/Galgame/常轨脱离creative` 后导入并选择 `ハミダシクリエイティブ/hamidashi.exe` 启动；临时创建 `/sdcard/torii_winedebug`（首行 `+err,+warn,+seh,+loaddll`）记录 `Download/torii-wine.log`，清 logcat，轮询截图并 OCR，必要时手动点击。
- 结果（真机，**FAIL**）：
  - 原始 `hamidashi.exe`：logcat 确认 `ToriiEngine: detected ARTEMIS`、`ToriiCompat: engine=ARTEMIS wine=wine-10.10-custom`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D -> vulkan`、`ToriiCompat: locale=ja_JP.UTF-8 engine=ARTEMIS`，`launchGame` 使用 `ハミダシクリエイティブ/hamidashi.exe`。进程启动后（Rss ~961MB）崩溃，wine 日志 `wine: Unhandled page fault on execute access to 003A0074 at address 003A0074 (thread 00d8), starting debugger...`；屏幕仅有侧边条与 WineDbg 错误框「プログラム hamidashi.exe で重大な問題が発生したため、終了する必要があります。」（詳細を表示(D) / 閉じる），未进入标题或任何中文正文。
  - backup 快速确认：退出容器后将 `hamidashi.exe.backup` 复制覆盖同名 `hamidashi.exe`（保留 backup 文件），重新启动仍崩溃：wine 日志 `wine: Unhandled page fault on read access to 00000140 at address 0D4ABDA3 (thread 0100), starting debugger...`，同样弹出 WineDbg 错误框，未得到日文标题/正文。
  - 结论：当前 APK 下原始 Themida 汉化 exe 仍以低地址执行页故障（`003A0074`，与 #96 OP 崩溃的 `003A00xx` 同类）失败；未加壳 backup 同名替换也未进入游戏。无中文正文，`results/094.json` 维持 FAIL。
  - 证据：`devshots/s94_198_crash_small.jpg`、`devshots/s94_198_backup_crash_small.jpg`、`devtest/log_094_198.txt`、`devtest/log_094_198_backup.txt`、`devtest/wine_094_198.txt`、`devtest/wine_094_198_backup.txt`。
- 影响范围与清理：仅更新 `docs/DEVLOG.md`、`.local-device/devtest/results/094.json` 与小尺寸证据/精简日志；未改生产代码/资源/签名/版本号，未卸载、未清应用数据。测试后已退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame/常轨脱离creative`、`/sdcard/Galgame/_torii_tmp_94*`、`/sdcard/torii_winedebug`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml`（`/sdcard/Galgame` 已空，`/sdcard` 无 `torii_*` 残留），并清理本地 `stage/94`、全尺寸临时截图与 OCR 临时文件。
- 累计：PASS 115、FAIL 11、NO_CN 4、ERROR 0（#94 复测仍 FAIL，计数不变）；剩余 FAIL 11 项：#7、#47、#49、#94、#109、#110、#111、#112、#113、#120、#123。


## 199. 2026-12-28：#47 AnimalxPanic V2.0 7 个松散虚拟文件部署与 MS Gothic 中文别名（真机首句中文，PASS）

- 问题：#47《AnimalxPanic》V2.0 汉化补丁（`anipani.chs.exe` → `anipani.chs.dat` 6,939,648B VMP 壳）把 7 个汉化脚本虚拟文件内嵌在 `dat` 虚拟文件层里，运行期用 ntdll `NtCreateFile`/`NtOpenFile`/`NtReadFile`/`NtQueryAttributesFile` 内联 hook 暴露给引擎；真机 box64/实验 WoW64 下这些 hook 不生效，引擎回退读取原始 `data01100.arc` 的日文脚本（#187/#188/#195/#196 已确认与 locale/ACP/字体别名或代码页写入无关）。该游戏脚本为 UTF-8，引擎优先读取游戏根目录同名松散文件；字体族请求 `ＭＳ ゴシック`，真机 rootfs 自带 `msgothic.ttc` 只有日文字形，需要 `msgothic_alias.ttf` 的中文字形。
- 做法：
  - 新增资产 `android/app/src/main/assets/compat/anipani_vfs.zip`（1,288,171B，SHA-256 `b6d09f97114cf4144c5863b572c561966f027a67a1dc51f0d4e63d9134629142`），zip 顶层为 7 个原文件名：`ipl._bp` 7,664B、`scrmsg._bp` 30,304B、`ap00_common` 1,482,808B、`ap10_yuna` 1,919,820B、`ap20_hinata` 2,225,624B、`ap30_shiori` 1,842,616B、`ap40_rune` 2,039,944B（合计 9,548,780B；`ap00_common` 含 UTF-8 中文首句「夜色寂静的公园里，出现了小小的身影。」）。未使用 `.tzst`，不受 `-PtoriiCodeOnly` 剔除影响。
  - 新增 `android/app/src/main/java/com/winlator/torii/ToriiAnimalxPanicCompat.java`（功能层）：`isGame(File gameDir)` 仅检查根目录存在 `anipani.chs.dat`（大小写不敏感、不递归，窄匹配不影响其他游戏）；`ensureVfs(Context, File gameDir)` 解压 zip 到游戏根目录，已存在且大小一致则跳过，缺失/大小不符时先流式写入同目录 `.torii_tmp` 并 `fd.sync()`、校验总字节，再对大小不符的既有文件做硬链接（不支持时复制）`.torii_bak` 备份，最后原子 `renameTo` 覆盖；全部 7 个文件就位返回 true，重复调用幂等。
  - `ToriiGameCompat.prepare()` 在确认 `gameDir` 有效后调用 `ToriiAnimalxPanicCompat.ensureVfs(context, gameDir)`（非 #47 目录立即返回）。
  - `ToriiFontSetup.ensureGameFonts()` 的 `msgothic_alias.ttf` 安装条件由仅 `secretlove_chs.dll`（#77）扩展为 `secretlove_chs.dll` 或 `ToriiAnimalxPanicCompat.isGame(gameDir)`（#47）共用同一检测；旧游戏字体清理白名单已包含 `MSGOTHIC_FONT_NAME`，别名注册/清理逻辑不变，`#77` 行为及 `#92/#54/#115` 其他别名不受影响。
  - 同步更新 `docs/ARCHITECTURE.md` 的 compat 适配器清单与当前体量。
- 影响范围：新增 `ToriiAnimalxPanicCompat.java` 与 `assets/compat/anipani_vfs.zip`；修改 `ToriiGameCompat.java`、`ToriiFontSetup.java`、`docs/ARCHITECTURE.md`；`ToriiCompatAssets.java` 无需改动。不改 `applicationId`、包名、签名、Manifest、版本号、持久化字段或设置项；非 #47 游戏不读取新 zip、不改 wrapper/字体。Release APK 由 21,726,920B 增至 23,010,859B（+1,283,939B）。
- 验证：
  - 构建：`cd android && ./build.ps1 :app:assembleRelease -PtoriiCodeOnly` → **BUILD SUCCESSFUL**（先跑基线通过后改代码重建）；APK `android/app/build/outputs/apk/release/app-release.apk` 23,010,859B。`unzip -l` 确认含 `assets/compat/anipani_vfs.zip` 1,288,171B；`classes.dex` 含 `ToriiAnimalxPanicCompat` 与 `compat/anipani_vfs.zip`；APK 无 `.tzst`/`.sf2`；解包出的 asset SHA-256 与源 zip 一致。
  - Lint：`:app:lintRelease -PtoriiCodeOnly` 报告与历史基线一致（195 errors / 331 warnings / 3 hints，`UnusedResources` = 0），无新增资源/代码告警；未新增引用资源。
  - 真机（2026-12-28，0.5.55 vc135，新 APK `adb install -r` 覆盖安装，不卸载、不清应用数据，设备 d404a578）：`prepare_stage.py 47` 默认 staging（55 文件 / 4.1G，保留 `汉化补丁备份/Animal☆Panic 汉化补丁2.0` 内容）push 到 `/sdcard/Galgame/AnimalxPanic` 并导入库，sheet 确认启动文件 `anipani.chs.exe`。logcat 出现 `ToriiAnimalxPanic: deployed 7 vfs file(s) to .../drive_c/Galgame/AnimalxPanic in 86ms`、`ToriiCompat engine=ETHORNELL wine=wine-10.10-custom`、`ToriiCompat locale=zh_CN.UTF-8 engine=ETHORNELL`；无 `FATAL EXCEPTION` / `WineDbg` / `Unhandled exception` / `err:seh`，游戏进程存活。手动点标题「最初から始める」→ 日文免责声明页 → 首场景显示中文「夜色寂静的公园里，出现了小小的身影。」（非日文原句「静寂に包まれた夜の公園に、小さな影が現れる。」，无方块/乱码；证据 `devshots/s47_199_title_small.jpg`、`devshots/s47_199_story_small.jpg`、`devshots/s47_199_story_crop.jpg`、`devtest/log_047_199.txt`）。退出容器回 MainActivity 后第二次启动：logcat 无 `deployed ... vfs` 行（7 文件大小一致幂等跳过），正常进入标题；`results/047.json` 更新为 **PASS**。
  - 清理：已退出容器回 MainActivity、移出游戏库（同时删除容器内游戏目录），设备 `/sdcard/Galgame` 为空、无 `/sdcard/torii_*` 与 `/sdcard/Download/torii-wine.log` 残留，删除本地 `stage/47`（4.1G）与全尺寸临时截图/OCR 临时文件。
- 累计：**PASS 116、FAIL 10、NO_CN 4、ERROR 0**（#47 由 FAIL 转 PASS）；剩余 FAIL 10 项：#7、#49、#94、#109、#110、#111、#112、#113、#120、#123。

## 200. 2026-12-28：#111 灰色的乐园 FHD / #113 灰色的迷宫 CATSYSTEM2 movie.int 禁用 DirectShow（真机均 PASS）

- 问题：两作均为 CATSYSTEM2 引擎，视频（#111 `movie.int` 内 WMV3/WMA2，#113 同类 `kcVideo/VMR9`）走 DirectShow：真机装原生 quartz 后不再 YV12 崩溃，但 #111 EVR 图构建失败/播放卡死、#113 VMR9 纯黑/纯白，无法进入中文正文。WSL 已确认让引擎放弃 DirectShow、走内部 WMF/纹理回退（`WINEDLLOVERRIDES` 加 `quartz=d;amstream=d;mciqtz32=d`）后视频正常并进入中文正文；不能全局禁用 DirectShow（#41 同为 CATSYSTEM2 但原生 quartz 播放 MPEG-1 已 PASS）。
- 做法：
  - `android/app/src/main/java/com/winlator/torii/ToriiGameCompat.java`：`Result.skipMovie` 注释更新为「禁用 DirectShow，让引擎走内部回退路径」，同时说明 WillPlus #96/#97 与 CATSYSTEM2 #111/#113 两类用途；`prepare()` 在算出最终 `effectiveExe` 后新增 `isCatSystem2DirectShowBrokenExe(effectiveExe)`，仅按启动 exe 名大小写不敏感精确匹配 `Grisaia3FHD_chs.exe`、`Grisaia2_cn.exe`，命中置 `result.skipMovie = true` 并输出 `ToriiGameCompat: CATSYSTEM2 DirectShow broken for <exe> -> skipMovie`。
  - `android/app/src/main/java/com/winlator/XServerDisplayActivity.java`：仅同步 `disableDirectShow` 注释（说明 #111/#113 视频经 DirectShow/EVR/VMR9 黑屏/白屏、禁用后回退内部路径），不改 override 逻辑与既有 `quartz=d;amstream=d;mciqtz32=d`。
  - 未改 #96/#97 WillPlus 逻辑、未改 #41、未新增资源/设置项/持久化字段。
- 影响范围：`ToriiGameCompat.java`、`XServerDisplayActivity.java`（注释）；不改 `applicationId`、包名、签名、版本号、Manifest、依赖或 Release 版本配置。Release APK 由 23,010,859B 变为 23,011,999B（+1,140B），保留工作区 #47 修复。
- 验证：
  - 构建：先跑基线 `cd android && ./build.ps1 :app:assembleRelease -PtoriiCodeOnly`（UP-TO-DATE，APK 23,010,859B）后改代码重建，**BUILD SUCCESSFUL**，APK 23,011,999B；`adb install -r` 覆盖安装（不卸载、不清应用数据）。
  - Lint：`:app:lintRelease -PtoriiCodeOnly` 报告 195 errors / 331 warnings / 3 hints（与历史基线一致），`UnusedResources` 0，无新增告警。
  - #111 灰色的乐园 FHD（`Grisaia3FHD_chs.exe`，prepare_stage SPECIAL 111，47 文件 / 11G 推送导入）：logcat 确认 `ToriiCompat: engine=CATSYSTEM2 wine=wine-10.10-custom`、`ToriiGameCompat: CATSYSTEM2 DirectShow broken for Grisaia3FHD_chs.exe -> skipMovie`、`ToriiCompat: DirectShow disabled nomovie=false skipMovie=true`。模式选择（フルスクリーン）→日文【注意】页→日文标题→はじめから→Scenario Select（ブランエールの種）：WMV 视频帧正常显示（人物持枪等镜头，不再纯黑卡死，无 `evr` 卡死/page fault）；随后出现中文正文「【TV】现在您所看到的画面，是今天晚上9点45分左右，由哈萨克斯坦共和国驻日领事馆警备部提供的无剪辑录像」，点击推进到下一句中文「像是想要打破这个困境，首先开口说了些毫无意义的话的是，讨厌沉默的松岛满。」。证据：`devshots/s111_200_video_small.jpg`、`devshots/s111_200_story_small.jpg`、`devshots/s111_200_story2_small.jpg`、`devtest/log_111_200.txt`；`results/111.json` 记 **PASS**。
  - #113 灰色的迷宫（`Grisaia2_cn.exe`，prepare_stage SPECIAL 113，45 文件 / 5.8G 推送导入）：logcat 确认 `ToriiGameCompat: EVB shell Grisaia2_cn.exe too small for inject ... direct launch`、`ToriiGameCompat: CATSYSTEM2 DirectShow broken for Grisaia2_cn.exe -> skipMovie`、`ToriiCompat: DirectShow disabled nomovie=false skipMovie=true`。模式选择→中文免责声明→中文标题→开始游戏→Scenario Select 选主线「由美子After」：不再出现此前 YV12/VMR9 page fault、程序错误框或纯黑/纯白卡死，进入中文正文「人是一定能改变自己的。」（房间背景 + 中文文本 + Skip/Auto 菜单），点击可继续推进；无 `Unhandled page fault`/`WineDbg`/`FATAL`。证据：`devshots/s113_200_story_small.jpg`、`devtest/log_113_200.txt`；`results/113.json` 记 **PASS**。
  - 说明：同步验证过程中，两作到达正文后在 Torii 合成层个别状态下只渲染窗口右下局部/部分黑屏，发送游戏全屏键 F11 或重新触发窗口重绘后可完整显示全屏中文正文，点击仍可推进文本；该现象属 Torii 渲染/全屏窗口选取显示问题，不是本次 DirectShow 视频卡死，本轮未改 GLRenderer。未改 #112。
- 清理：测试后均退出容器回 MainActivity、移出游戏库，设备 `/sdcard/Galgame` 为空，删除 `/sdcard/torii_*`、`/sdcard/ui.xml`、`/sdcard/Download/torii-wine.log` 等残留；删除本地 `stage/111`（11G）、`stage/113`（5.8G）、全尺寸临时截图/OCR 中间文件，保留小尺寸证据与精简日志。
- 累计：**PASS 118、FAIL 8、NO_CN 4、ERROR 0**（#111/#113 由 FAIL 转 PASS）；剩余 FAIL 8 项：#7、#49、#94、#109、#110、#112、#120、#123。


## 201. 2026-12-28：#112 灰色的果实 /sdcard/torii_nomovie 真机复测（Themida 壳启动空转，仍 FAIL；计数不变）

- 问题：旧测试（12-25）启动 #112《灰色的果实》（`グリザイアの果実/灰色的果实_汉化补丁.exe`）后黑屏仅侧栏，疑与刚通过的 #111/#113 同为 CATSYSTEM2 `movie.int` 走 DirectShow 黑屏；需先用现有 `/sdcard/torii_nomovie` 开关在真机验证根因是否一致。
- 做法：不改生产代码、不构建；`prepare_stage.py 112` 默认 staging（135 文件 / 6.4G，脚本排除 `汉化补丁备份`，staging 根仅 0B `UPDATE01.INT`，未含 `汉化补丁备份/UPDATE00.INT` 29,998,557B）推送 `/sdcard/Galgame/灰色的果实`，导入库并选启动文件 `グリザイアの果実/灰色的果实_汉化补丁.exe`；`touch /sdcard/torii_nomovie`，清 logcat，启动并截图/OCR/点击/侧栏全屏；临时 `/sdcard/torii_winedebug`（`+err,+seh,+loaddll`）与 `/sdcard/torii_file_trace`（`+file`）、`+win` 采日志。另做隔离复测：把设备目录改名 `Grisaia112`、exe 复制为 ASCII 名 `cs2_cn.exe`、将源目录 `汉化补丁备份/UPDATE00.INT` 推到游戏根（`ja_JP.UTF-8` + `nomovie`），排除别名路径与缺 UPDATE00.INT 的影响。
- 结果（真机 d404a578，0.5.55 vc135，不卸载、不清应用数据，**FAIL**）：
  - logcat：`ToriiEngine: detected CATSYSTEM2 for グリザイアの果実`、`ToriiCompat: engine=CATSYSTEM2 wine=wine-10.10-custom`、`ToriiCompat: locale=ja_JP.UTF-8 engine=CATSYSTEM2`、`ToriiCompat: DirectShow disabled nomovie=true skipMovie=false`；无 `FATAL`/`WineDbg`/`Unhandled page fault`。
  - 原 exe（经 ToriiLaunchAlias 别名 `.torii_run/3670b64c_f1cda9a8/__torii_launch_f1cda9a8.exe`）与隔离复测 `cs2_cn.exe` 表现一致：进程 98-100% 单核 CPU 空转（1 线程、~126MB RSS）、无窗口，画面纯黑仅侧栏（OCR 全屏/快進/系統/右鍵/退出），点击中心/侧栏全屏/Enter/Esc 均无变化。
  - Wine 日志（`+err,+seh,+loaddll`）：`init_peb ... __torii_launch_f1cda9a8.exe in experimental wow64 mode` 后仅加载 `kernel32/msvcrt/ucrtbase/user32/gdi32/shell32/ole32/winmm/VERSION( native)/winex11` 等，输出 145 行 `RtlUnwindEx code=80000026 flags=2 end_frame=... target_ip=0000007FFFF12A96`（thread 00d8）与一次 `uxtheme` 加载/卸载后日志停在 18:16:24（43,355B），进程继续 100% CPU 空转；无 quartz/evr/amstream/d3d 加载、未读取任何 `.int` 游戏数据。
  - `+file` 追踪（9,852 行）：最后一次文件操作是 `NtQueryInformationFile` 打开 `C:\windows\winsxs\manifests\x86_microsoft.windows.common-controls_...manifest` 后停止，全程未打开 `scene.int`/`UPDATE00.INT`/`movie.int`/`config.int`；`+win` 追踪（2,469 行）：游戏线程 00dc 注册 21 个窗口类（`alloc_winproc_ptr 0xffff0011..0025`）后无 `WIN_CreateWindowEx`、无对话框标题。
  - 结论：根因不是 #111/#113 的 CATSYSTEM2 DirectShow/`movie.int` 黑屏（`nomovie` 开关对启动路径无效），而是汉化补丁 exe（Themida 加壳 `cs2.exe`，PE 版本信息 cs2.exe / 节区 `.themida`、`.loadcon`、`.boot`，9,132,884B）在当前 Wine 10 experimental wow64 + box64 下于启动初始化阶段死循环、未进入引擎窗口与游戏数据读取；与 #94/#110 的 Themida 保护壳失败同类。此前 WSL x86 Wine 对照测试（12-23 batch）能到标题，进一步指向 Android box64/wow64 下的 Themida 兼容问题。
  - 证据：`devshots/s112_201_black_small.jpg`、`devtest/log_112_201.txt`、`devtest/wine_112_201.txt`；`results/112.json` 追加第 201 节说明并维持 FAIL。
- 影响范围：仅更新 `docs/DEVLOG.md`、`.local-device/devtest/results/112.json` 与小尺寸证据/精简日志；**未修改生产代码**、资源、签名、包名、`applicationId`、版本号，未改 Manifest/持久化字段，未卸载或清应用数据。
- 清理：已退出容器回 MainActivity、移出游戏库（当前库为「暂无游戏」），删除设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/ui.xml`（`/sdcard/Galgame` 为空、无 `torii_*` 残留）；删除本地 `stage/112`（6.4G）、临时全尺寸截图与 OCR 中间文件、`devtest/tmp112` 日志。
- 累计：**PASS 118、FAIL 8、NO_CN 4、ERROR 0**（#112 复测仍 FAIL，计数不变）；剩余 FAIL 8 项：#7、#49、#94、#109、#110、#112、#120、#123。

## 202. 2026-12-28：#49 D.C.4 Sweet Harmony 预变换 patch.xp3 + 禁用 version.dll 代理（真机 PASS）

- 问题：游戏目录自带 `VERSION.dll`（KirikiriUnencryptedArchive 代理）第一阶段 guard page 正常，但依赖 DR0 硬件读断点 `0x7AF574` 的第二阶段在 box64/WoW64 下不触发 `0x80000004`，导致其 `tTVPXP3Archive::CreateStream` vtable hook 没装上。游戏运行期从自身数据加载的 `cxdec.tpm.dll` 仍对 `adlr==0` 的 `patch.xp3` 条目套 XOR 过滤器（默认 `^= 0x95`，位置 36365 额外 `^= 0xBD`，位置 48532 额外 `^= 0x0D`，逐条目独立、位置从 0 计），明文中文 PSB 被额外 XOR 破坏，点书后弹 `start.ks line 17 ... invalid psb file`。
- 做法：
  - 新增 `android/app/src/main/java/com/winlator/torii/ToriiDc4Compat.java`（604 行）：窄匹配根目录 `patch.xp3` 且存在精确名 `DC4_SH.exe` / `DC4_SH-GPT4o.exe`（大小写不敏感），不影响其他 Kirikiri 游戏。
  - `prepare(File gameDir)` 幂等执行两项：
    1. 解析 `patch.xp3` XP3 raw index（支持 index flag 0 / 0x80），逐条目流式 inflate（单条最大约 1.3MB，不同时持有全部 46MB 解压数据）→ 校验首条目 `PSB\0` → 按上述 XOR 掩码变换 → `Deflater.BEST_COMPRESSION` 重压 → 按原顺序/名称/info/adlr=0/flags=1 重建 raw index 与 segment 数据。首条目已是变换后前缀 `C5 C6 D7 95` 时记录 `patch.xp3 skipped already transformed` 并跳过；结构/内容异常或非 PSB 条目时记录日志并放弃，不破坏原文件。写同目录 `.torii_tmp`，校验大小与条目数，首次备份 `patch.xp3.torii_orig`，再 `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` 原子覆盖。
    2. 根目录大小写不敏感查找 `version.dll`，改名为 `version.dll.torii_orig`（目标已存在则加数字后缀，保留原文件不删除）；已改名时记录 `version.dll skipped already disabled`。
  - `ToriiGameCompat.prepare()` 在 `ToriiAnimalxPanicCompat.ensureVfs` 后接入 `ToriiDc4Compat.prepare(gameDir)`；同步更新 `docs/ARCHITECTURE.md` 适配器清单与当前体量（390 文件 / 57,888 行）。未改 `applicationId`、包名、签名、版本号、Manifest、持久化字段或设置项。
- 影响范围：仅 #49 游戏目录的 `patch.xp3` 与 `version.dll`；其它游戏不触发。Release APK 由 23,011,999B 增至 23,018,523B（+6,524B）。
- 离线验证：用仓库 JDK17 + 最小 Android stub 编译 `ToriiDc4Compat.java`，对源 `patch.xp3` 副本运行 `prepare`：输出 5,742,713B（223 条目），MD5 `14871b839fc079804ca97d8052234ba4`，与 Python `transform_patch_xp3.py` 产物 `/tmp/t49var/patch_formula.xp3` 完全一致；第二次调用日志 `patch.xp3 skipped already transformed` / `version.dll skipped already disabled`，文件 MD5 不变；`version.dll` 改名为 `version.dll.torii_orig`。
- 真机验证（2026-12-28，0.5.55 vc135，设备 d404a578；`assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**，`adb install -r` 覆盖安装，不卸载/不清应用数据；prepare_stage 49 默认 staging 48 文件 / 4.2G 含 `patch.xp3`、`version.dll`、`DC4_SH.exe`，推送 `/sdcard/Galgame/<title>` 后导入并选 `DC4_SH.exe`）：
  - 首次启动 logcat：`ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiDc4: transformed 223 entries (5814625 -> 5742713B)`、`ToriiDc4: disabled version.dll -> version.dll.torii_orig`、`ToriiCompat: locale=ja_JP.UTF-8 engine=KIRIKIRI`；无 `invalid psb file` 弹窗、无 WineDbg/Unhandled/FATAL。
  - 标题正常渲染，点 START（2640,825）进入书籍选择，点第 4 本白河ひより（1462,1100）→ 剪影/日历过渡 → 点中心进入中文正文「看了看表，离约定的时间还有5分钟左右。」，再点推进为「天气很好，身体状况也很棒，人也不多，真是个绝佳的约会日。」（`devshots/s49_202_title_small.jpg`、`s49_202_shelf_small.jpg`、`s49_202_story_small.jpg`、`s49_202_story2_small.jpg`；`devtest/log_049_202.txt`）。
  - 退出容器回 MainActivity 后第二次启动：logcat `ToriiDc4: patch.xp3 skipped already transformed`、`version.dll skipped already disabled`；再次点 START → 书 → 中文正文「『啊……』」→「看了看表，离约定的时间还有5分钟左右。」，确认幂等且仍为中文（`devtest/log_049_202_relaunch.txt`、`devshots/s49_202_relaunch_story_small.jpg`）。
  - 第三次启动临时设 `/sdcard/torii_winedebug=+loaddll,+seh`：`Download/torii-wine.log` 仅加载 `C:\windows\system32\version.dll`（builtin/native），无游戏目录 `version.dll` 加载，`KirikiriUnencryptedArchive` / `TVPXP3Archive` / `Setting memory/hardware breakpoint` 计数 0，确认代理未运行（`devtest/log_049_202_dbg.txt`、`devtest/wine_049_202_excerpt.txt`）。
  - 清理：退出容器回 MainActivity、移出游戏库，删除设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml` 等残留（`/sdcard/Galgame` 已空、无 `torii_*` 残留）；删除本地 `stage/49`（4.3G）、全尺寸临时截图/OCR 中间文件与全量 wine 日志，保留小尺寸证据与精简日志。
- 累计：**PASS 119、FAIL 7、NO_CN 4、ERROR 0**（#49 由 FAIL 转 PASS）；剩余 FAIL 7 项：#7、#94、#109、#110、#112、#120、#123。


## 203. 2026-12-28：#109 樱之诗 正式 1.0 RAR5 补丁自动提取落地（真机仍英文标题/日文正文，保持 FAIL）

- 问题：此前真机失败是因为 staging 使用了旧测试 1.1 补丁（`BGI.chs.exe` 32.4MB + 旧 `data01098.arc`），正文日文。离线确认源游戏目录 `补丁备份/【lukibluewell】樱之诗CHS_正式_1.0.rar`（162,608,118B，RAR5 method 0 纯存储未加密）含正式 1.0 三文件；真实用户导入整目录时不会手工解压，需要 App 启动前自动落位并覆盖旧测试文件。WSL 用正式 1.0 + patcher4 验证标题/读档/正文中文正常。
- 做法：
  - 新增 `android/app/src/main/java/com/winlator/torii/ToriiBgiCompat.java`（459 行）：限深度 2 扫描游戏目录内 `.rar`，解析 RAR5 signature、vint/HEAD_CRC/HEAD_SIZE/HEAD_TYPE/HEAD_FLAGS/EXTRA_SIZE/DATA_SIZE、文件头 attrs/mtime/CRC/COMP_INFO/名称；仅接受 method 0、未分卷、带 CRC 的存储条目，且 RAR 必须同时包含 `BGI.chs.exe`、`data01098.arc`、`data02098.arc`（按条目 basename 匹配，不依赖中文路径名）。流式按 64KB 拷贝到 `.torii_tmp`，`java.util.zip.CRC32` 校验大小与 CRC 后原子 rename 覆盖游戏根目录三文件；已有文件大小+CRC32 与 RAR 条目一致则幂等跳过；无正式 RAR 时完全不动现有 `BGI.chs.exe`。日志 TAG `ToriiBgi`。
  - `ToriiGameCompat.prepare()` 在 `ToriiDc4Compat.prepare` 后调用 `ToriiBgiCompat.prepare(gameDir)`，成功时把 `result.preferredExeFile` 设为 `BGI.chs.exe`（即使导入登记的启动 exe 是 `BGI.exe` 也走中文版并据此判定 `zh_CN.UTF-8`）；原有 `ensureBgiDatabase`/`BGI.gdb` 部署逻辑未改。
  - `.local-device/prepare_stage.py` SPECIAL 109 改为仅把源目录正式 RAR 复制到 staging `补丁备份/【lukibluewell】樱之诗CHS_正式_1.0.rar`，不再预放测试 1.1 或正式三文件，保持 `exe=BGI.chs.exe`。
  - 同步更新 `docs/ARCHITECTURE.md` 适配器清单与体量（391 文件 / 58,354 行）。
- 影响范围：新增 `ToriiBgiCompat.java`，修改 `ToriiGameCompat.java`、`docs/ARCHITECTURE.md`、本地 `prepare_stage.py` 与测试记录；不改签名/包名/applicationId/版本号/Manifest/设置项/资源。Release APK 由 23,018,523B 增至 23,038,989B（+20,466B），仅当游戏目录存在同时含三目标条目的 RAR 时触发，不影响其它 BGI 游戏。
- 离线验证：JDK17 + `android.util.Log`/`android.system.Os` stub 编译通过；对正式 RAR 副本首跑提取三文件并校验：`BGI.chs.exe` 149,906,944B MD5 `4160b43c31bab5827e467f381cdcf3d6` CRC32 `3ed25132`、`data01098.arc` 3,976,248B MD5 `c2449e95bbce42a8713c266c57b35b28` CRC32 `091f7982`、`data02098.arc` 8,724,200B MD5 `5a42b77584d919b7c47096daa38c0011` CRC32 `17a8874f`，全部匹配；第二次调用 3 项 skip 且文件不变；无 RAR 目录下既有 `BGI.chs.exe` 保持原样；保留的 `BGI.gdb` 未改动。
- 真机验证（2026-12-28，0.5.55 vc135，设备 d404a578；`assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**；`adb install -r` 覆盖安装，不卸载/不清应用数据）：
  - staging 5.6G（含正式 RAR、无预解压三文件）推送 `/sdcard/Galgame/樱之诗` 并导入。首次启动 logcat：`ToriiBgi: found 【lukibluewell】樱之诗CHS_正式_1.0.rar entries=3`、三条 `extracted ... crc=...`、`done extracted=3 skipped=0 in 366ms`、`ToriiGameCompat: prefer BGI formal chs exe BGI.chs.exe`、`ToriiCompat: locale=zh_CN.UTF-8 engine=ETHORNELL`；进程命令行确认 `C:\Galgame\樱之诗\BGI.chs.exe`，无崩溃/WineDbg。
  - 第二次启动：`ToriiBgi: skipped BGI.chs.exe/data01098.arc/data02098.arc (up-to-date)`、`done extracted=0 skipped=3 in 53ms`，幂等正常。
  - 结果（**FAIL**）：标题菜单显示英文 `Start / Load / Config / Exit`（WSL 正式 1.0 为中文 `开始 / 读档 / 设置 / 退出`），点 Start 后正文仍为日文（「周りの人たちはどうなんだろうか？」等），未出现中文「所以我才没有哭吗？」。临时 `/sdcard/torii_file_trace` 确认引擎已打开 `C:\Galgame\樱之诗\data01098.arc` 与 `data02098.arc`；删除源目录 `BGI.sdb`/`BGI.kdb` 后重新导入（首次生成新 `BGI.sdb`）仍为英文标题/日文正文，排除旧缓存影响。
  - 对照：WSL clean109 正式 1.0（含 patcher4）在 `zh_CN.UTF-8`/`ja_JP.UTF-8`/新建 en_US prefix 下标题均为中文菜单（曾验证正文中文）；WSL 直接运行未补丁 exe 黑屏，仅保留 p1 或 p2 单处内存补丁也黑屏，两处都需 patcher4 持续重打（推测为反 VM/反调试相关，真机 box64/wow64 路径与 WSL 行为不同；按约束不把 patcher 放入生产）。根因未完全定位，可能是设备运行期未进入正式 1.0 汉化分支。
  - 证据：`devshots/s109_203_title_en_small.jpg`、`devshots/s109_203_story_jp_small.jpg`、`devtest/log_109_203.txt`；`results/109.json` 记 **FAIL**。生产改动 `ToriiBgiCompat` 保留（负责正式 1.0 自动提取这一必要环节）。
- 清理：已退出容器回 MainActivity、移出游戏库，设备 `/sdcard/Galgame` 为空，无 `torii_*`、`Download/torii-wine.log`、`ui.xml` 残留；删除本地 `stage/109`（5.7G）、全尺寸临时截图/OCR 中间文件及 WSL 临时测试目录与 patcher 变体，保留小尺寸证据与脚本。
- 累计：**PASS 119、FAIL 7、NO_CN 4、ERROR 0**（#109 仍 FAIL，计数不变）；剩余 FAIL 7 项：#7、#94、#109、#110、#112、#120、#123。


## 204. 2026-12-28：#109 樱之诗 旧 BGI.sdb/BGI.kdb 一次性备份验证（真机仍英文标题/日文正文，保持 FAIL）

- 问题：第 203 节真机仍显示英文标题/日文正文，而 WSL 用正式 1.0 显示中文；源游戏目录仍带旧 `BGI.sdb`（207,107B）和 `BGI.kdb`（276,606B），staging 默认 `copytree` 会一起带进游戏目录，怀疑旧 BURIKO GDB 缓存让引擎回退旧语言分支。需要验证并自动备份旧缓存，同时不能误移引擎之后新生成的缓存，也不能影响 #54/#92 等 BGI 游戏。
- 做法：
  - `ToriiBgiCompat` 增加正式三文件大小/CRC32 常量（`BGI.chs.exe` 149,906,944B/`3ed25132`、`data01098.arc` 3,976,248B/`091f7982`、`data02098.arc` 8,724,200B/`17a8874f`），无 RAR 时也能按精确大小+CRC 确认 `isFormalPatchInstalled`，只命中 #109 正式 1.0。
  - 正式三文件提取/确认完成后调用 `cleanupStaleDatabases`：大小写不敏感查找游戏根目录 `BGI.sdb`、`BGI.kdb`，改名为 `BGI.sdb.torii_orig` / `BGI.kdb.torii_orig`（重名自动加 `.1`..`.99` 序号，不删除用户数据），成功后写 `.torii_bgi_clean` marker（含 `formal1.0`）并打 `ToriiBgi` 日志；之后启动看到 marker 直接跳过，保留引擎自己新生成的 `BGI.sdb`。改名失败不写 marker，便于重试。
  - 同步在 `docs/ARCHITECTURE.md` 的 `ToriiBgiCompat` 说明补一句旧缓存一次性备份。
- 影响范围：仅 `ToriiBgiCompat.java`（459 → 580 行）与 `docs/ARCHITECTURE.md` 一行说明；只在游戏目录存在正式 1.0 三文件（RAR 含三条目或三文件精确大小+CRC 匹配）时触发，#54（仅 BGI.gdb）/#92（BGI.gdb+BGI.hvl）不受影响；不改签名/包名/applicationId/版本号/Manifest/资源。Release APK 23,038,989B → 23,039,997B（+1,008B）。
- 真机验证（2026-12-28，0.5.55 vc135，设备 d404a578；`assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**；`adb install -r` 覆盖安装，不卸载/不清数据）：
  - staging 5.7G 含旧 `BGI.sdb`/`BGI.kdb`，推送 `/sdcard/Galgame/樱之诗` 导入并启动（导入副本到容器 `C:\Galgame\樱之诗`）。首次启动 logcat：`ToriiBgi: backed up BGI.sdb -> BGI.sdb.torii_orig (207107B)`、`backed up BGI.kdb -> BGI.kdb.torii_orig (276606B)`、`wrote .torii_bgi_clean`，随后 `prefer BGI formal chs exe`、`locale=zh_CN.UTF-8`。
  - 第二次启动：`skipped ... (up-to-date)` ×3、`stale database cleanup already done (.torii_bgi_clean)`，幂等且不会误移引擎新缓存。
  - 结果（**FAIL**）：移走旧缓存后真机标题仍是英文 `Start / Load / Config / Exit`，进入正文仍是日文（开场独白「それが虚無ならば虚無自身がこのとほりで…」及「ただ、舞い散る桜を見ている。」），界面按钮 Auto/Skip/Log/Save/Load/Q.Save/Q.Load/System/Voice/Hide 也是英文；未进入 WSL 的 5 按钮中文标题（开始/读档/设置/鉴赏/退出）。
  - 对照验证：把旧 `BGI.sdb`/`BGI.kdb` 复制进 WSL clean109 后用 patcher4 复测，标题仍为中文（开始/读档/设置/鉴赏/退出），且旧 `BGI.sdb` 未被引擎覆盖；结合真机移除旧缓存仍失败，可确认**旧 `BGI.sdb`/`BGI.kdb` 不是根因**。正式 `BGI.chs.exe` 是带 `0`/`1` 超大保护段的反 VM/反调试壳（WSL 需运行期两处补丁：cpuid hypervisor 位处理 + cpuid 指令），推测设备 box64/wow64 + Wine 10 下保护壳分支与 WSL 不同，未能进入正式 1.0 汉化逻辑；按约束不把运行期 patcher 放入生产。保留本次备份逻辑（安全、幂等、保留用户原缓存）。
  - 证据：`devshots/s109_204_title_en_small.jpg`、`devshots/s109_204_story_jp_small.jpg`、`devtest/log_109_204.txt`；`results/109.json` 记 **FAIL**。
- 清理：已退出容器回 MainActivity、移出游戏库（删除容器内副本），设备 `/sdcard/Galgame` 为空，无 `torii_*`、`torii_vmem_diag.txt`、`Download/torii-wine.log`、`ui.xml` 残留；删除本地 `stage/109`（5.7G）、全尺寸临时截图/OCR 中间文件，保留小尺寸证据。
- 累计：**PASS 119、FAIL 7、NO_CN 4、ERROR 0**（#109 仍 FAIL，计数不变）；剩余 FAIL 7 项：#7、#94、#109、#110、#112、#120、#123。


## 205. 2026-12-28：#123 闪耀青春追逐记 独立 EVB update.pck 覆盖解包/改名（真机 PASS）

- 问题：汉化 EVB 主壳（`闪耀青春追逐记.exe`，87,206,912B）在 Torii 的 Wine 运行时可正常解出 1,515 个虚拟文件，但游戏根目录还有独立的 Enigma 包 `update.pck`（1,915,916B，文件头 `EVB\0`，`main_size=689`、`main_objects=1`，含 `Project/default.tjs` 30,036B、`Project/system/10745.tlg` 143,049B 与 3 张 `Project/zsd*.png` 共 5 个节点）。Torii 的 experimental WoW64 下 EVB 运行时对 `update.pck` 虚拟文件的 ReadFile 拦截参数异常，导致磁盘上的 `Project/default.tjs` 被错误遮蔽/读不完整，`GetTitleState()` 缺失并弹出 KiriKiri 异常（旧记录 `GetTileState` 为 OCR 误差）。WSL 用 `/opt/wine-devel` 正常，Torii 运行时复现失败。
- 做法：
  - `ToriiEnigmaCompat.java`（457 → 645 行）抽出可复用的 `readNodes()`（按传入 `tableBase` 读取任意偏移的 EVB 表并复用现有 `parseChildren`/`extractNode`/aPLib 解压），`extractMissingFiles` 行为不变。
  - 新增 `ToriiEnigmaCompat.extractExternalPacks(File gameDir)`：扫描游戏根目录 `*.pck`，只处理文件头 4 字节 `EVB\0` 的包，跳过超 512MB 的包（`video.pck` 虽头同为 `EVB\0` 但 908MB，只读头后跳过、不改动）；节点解压保持 `.exe`/`.dll` 过滤，先写入同目录 `.torii_tmp<idx>`（校验 canonical 路径在 gameDir 内），全部节点与体积校验成功后再用 `Files.move(REPLACE_EXISTING, ATOMIC_MOVE)` 原子覆盖磁盘同名文件；任一节点失败清理临时文件、保持原 pck 不重命名并返回 0；成功后把 pck 改名为 `<name>.torii-bak`（已存在则加 `.1`..`.99` 序号，幂等），日志 `ToriiEnigma: extracted external EVB pack update.pck files=5` / `renamed update.pck -> update.pck.torii-bak`；再次调用时 pck 已不在，不会重复解包。
  - `ToriiGameCompat.java`（409 → 414 行）在现有 EVB 块内（`extractMissingFiles` 之后、`prepareEnigmaInjectShell` 之前）接入调用 `ToriiEnigmaCompat.extractExternalPacks(gameDir)`，不影响 #90/#113 主壳提取/注入注入逻辑。
  - 同步更新 `docs/ARCHITECTURE.md` 适配器说明与源码行数（391 文件 / 58,669 行）；未改 `applicationId`、包名、签名、版本号、Manifest、资源或持久化字段。
- 影响范围：仅当游戏根目录存在文件头 `EVB\0` 且不超过 512MB 的 `.pck` 时触发；Release APK 由 23,039,997B 增至 23,041,429B（+1,432B）。
- 真机验证（2026-12-28，0.5.55 vc135，设备 d404a578；`assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**，`adb install -r` 覆盖安装，不卸载/不清应用数据；`prepare_stage.py 123` 默认整目录 staging 96 文件 / 6.87GB，含 `update.pck`、`video.pck`、`闪耀青春追逐记.exe`、`plugin`/`savedata`，推送 `/sdcard/Galgame/闪耀青春追逐记` 后导入并选 `闪耀青春追逐记.exe`）：
  - 首次启动 logcat：`ToriiCompat: engine=KIRIKIRI wine=wine-10.10-custom`、`ToriiGameCompat: extracted 1515 Enigma virtual file(s)`、`ToriiEnigma: extracted external EVB pack update.pck files=5`、`ToriiEnigma: renamed update.pck -> update.pck.torii-bak`、`ToriiEnigma: external EVB pack too large or empty: video.pck`（跳过未动）、`ToriiCompat: locale=zh_CN.UTF-8 engine=KIRIKIRI`；无 `GetTitleState`/`GetTileState` 弹窗、无 `FATAL`/`WineDbg`/`Unhandled page fault`。
  - 画面：中文 WARNING 页自动进入中文标题（闪耀青春追逐记 + PROLOGUE/START/CONTINUE/LOAD/AFTER/EXTRA/CONFIG/EXIT），点 START 进入 Scenario Select（6 名角色卡），点角色卡进入正文并显示可推进中文对话（文本略），不再出现 KiriKiri 异常退出。
  - 幂等复测：退出容器回 MainActivity 后再次启动，logcat 无 `extracted 1515`/`extracted external EVB pack`/`renamed` 日志（只有 `video.pck` 超限跳过），再次自动进入中文标题，标题小图 MD5 与首次完全一致（`179ba7598b1e0a5c3f3ef8b11e7ca46b`），确认 `update.pck` 已改名且不重复解包（退出后立即重启曾短暂回 MainActivity，无解包/异常，间隔数秒重试正常）。
  - 证据：`devshots/s123_205_02_small.jpg`（免责声明）、`s123_205_03_small.jpg`（中文标题）、`s123_205_04_small.jpg`（Scenario Select）、`s123_205_05_small.jpg`/`s123_205_06_small.jpg`（中文正文）、`s123_205_relaunch_03_small.jpg`（二次启动标题）；`devtest/log_123_205.txt`、`devtest/log_123_205_relaunch.txt`；`results/123.json` 记 PASS。
- 清理：已退出容器回 MainActivity、移出游戏库（当前库为「暂无游戏」）；设备 `/sdcard/Galgame` 为空，无 `torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/ui.xml` 残留；删除本地 `stage/123`（6.87G）、全尺寸临时截图/OCR 中间文件与全量 logcat，保留小尺寸证据与精简日志。
- 累计：**PASS 120、FAIL 6、NO_CN 4、ERROR 0**（#123 由 FAIL 转 PASS）；剩余 FAIL 6 项：#7、#94、#109、#110、#112、#120。


## 206. 2026-12-28：#109《樱之诗》真机跨进程 patcher 实验（p1/p2 写入成功但仍英文标题，未通过；已回退实验改动）

- 问题：#109 正式 1.0 三文件已在真机正确提取（CRC 匹配），但 box64/Wine10 下显示英文按钮 Start/Load/Config/Exit + 日文正文。WSL x86 Wine 中 patcher4.exe（启动 BGI.chs.exe，等 section0 就绪后在 0x1362537b/0xa97e1cb 重打两处补丁）可进入中文覆盖层；需验证同样 patcher 在真机 box64/实验 WoW64 能否生效，否则回退实验改动并如实记录。
- 做法：
  - 新增实验资产 `assets/compat/bgi109_patcher.exe`（由 `.local-device/extras/109/patcher4.exe` 编译出带日志/等待子进程的变体），在 `ToriiCompatAssets` 增加 `ensureBgi109Patcher` 原子部署到 gameDir（ASCII 名 `bgi_chs_patcher.exe`，含 `_chs` 使 `ToriiEnginePolicy` 继续判 zh_CN），`ToriiGameCompat` 在正式 1.0 场景把 `preferredExeFile` 指向 patcher；`-PtoriiCodeOnly` 保留该资源（APK 约 +25KB）。
  - 诊断变体通过 `OutputDebugStringA`/stdout（`/sdcard/torii_winedebug=+err,+seh`）记录阶段；后续做远程线程内 `VirtualProtect(PAGE_NOACCESS)->PAGE_READWRITE->写补丁->恢复 PAGE_EXECUTE_READ`，尝试强制 box64 目标进程刷新该页 dynarec 缓存。
  - 真机（d404a578，0.5.55 vc135，adb install -r 不卸载/不清数据）staging（5.7G，含源 BGI.sdb/kdb 与正式 rar）→ push/import/启动，验证后回退。
- 结果（真机，实验 **FAIL**）：
  - Torii 日志确认 `ToriiBgi: extracted BGI.chs.exe / data01098.arc / data02098.arc`（CRC `3ed25132/091f7982/17a8874f`）、旧 `BGI.sdb`/`BGI.kdb` 备份并写 `.torii_bgi_clean`、`ToriiCompat: deployed BGI 109 patcher`、`ToriiGameCompat: prefer BGI 109 patcher bgi_chs_patcher.exe -> BGI.chs.exe`、`locale=zh_CN.UTF-8`。
  - patcher 真机运行：`CreateProcessW` 启动 `BGI.chs.exe` 成功，`OpenProcess` 成功；探测 0x400000=`4d 5a 90 00`；0x554000 初始为 0，约 4944-5186ms 出现签名 `56 8b f1 33`（section0 populated）；读取到原始 p1=`66 f7 d3 f8 89 4e 04 c1 d9 71`、p2=`0f a2`，成功写入 p1=`0f ba f1 1f 89 4e 04 90 90 90`、p2=`66 90` 并回读 match=1（60s 保持）。
  - 但等待 ~60s 进入标题后仍为日文警示页 + 英文标题 `Start / Load / Config / Exit`，无中文覆盖层。补充实验：`CREATE_SUSPENDED` 启动前补丁在 2738ms 以 `ec=0xDEADCAFE` 退出；WSL 直接把补丁写到 `BGI.chs.exe` 文件（偏移 0x8cbf77b / 0x185cb）启动立即 `rc=222`，说明保护壳有完整性检查，必须 section0 后写内存。
  - 为排除 box64 JIT 缓存未刷新：在目标进程 `CreateRemoteThread` 内执行 `VirtualProtect(PAGE_NOACCESS)`→`PAGE_READWRITE`→写补丁→恢复 `PAGE_EXECUTE_READ`，6 次 VirtualProtect 均返回 1（oldProt=0x20），stub 线程 exit 0，p1/p2 回读 match=1；标题仍英文。直接远程 store 到只读代码页会触发 `EXCEPTION_ACCESS_VIOLATION`（已规避）。结论：两处字节在真机确实写入且尝试刷新过页级 JIT 缓存，仍不能激活中文层，差异不止这两处字节/缓存（保护壳在 box64/实验 WoW64 下可能还存在其他环境或反调试分支）。
- 回退与影响范围：已删除 `assets/compat/bgi109_patcher.exe`，从 `ToriiCompatAssets.java` 移除 patcher 部署方法/常量/import，从 `ToriiGameCompat.java` 恢复 `preferredExeFile = bgiExe`；无其他生产改动，不再新增资源/设置/持久化字段。重建干净 Release APK `23,041,429B` 并 `adb install -r` 覆盖安装（不卸载、不清数据），APK 确认只含原有 `BGI.gdb`/`LocaleEmulator_stub.dll`/`anipani_vfs.zip`/`torii_inject.exe`，无 `bgi109_patcher`。未改 `applicationId`/包名/签名/版本号；#47/#49/#111/#113/#123 等既有逻辑未动。
- 验证：`cd android && ./build.ps1 :app:assembleRelease -PtoriiCodeOnly` → **BUILD SUCCESSFUL**（最终干净 APK 23,041,429B）；真机设备已退出容器回 MainActivity、通过 UI 移出游戏库（库显示「暂无游戏」），删除 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/ui.xml` 等残留；删除本地 `stage/109`（5.7G）、全尺寸临时截图/OCR 中间文件与实验 patcher 变体，保留小证据 `devshots/s109_206_title_en_small.jpg`、`devtest/log_109_206.txt`；`results/109.json` 维持 FAIL 并补充实验记录。
- 累计：**PASS 120、FAIL 6、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 6 项：#7、#94、#109、#110、#112、#120。

## 207. 2026-12-29：#112《灰色的果实》汉化补丁 box64 解释器 + zh_CN + UPDATE00.INT 部署（真机 PASS）

- 问题：旧记录认为 #112 汉化补丁 exe（`グリザイアの果実/灰色的果实_汉化补丁.exe`，Themida 加壳 `cs2.exe`）在 box64 dynarec 下启动即卡在 `RtlUnwindEx code=80000026`（wow64.dll+0x2A96）死循环 100% CPU 空转；离线单测改用 `BOX64_DYNAREC=0`（仅解释器）可绕过该硬停点。同时确认源目录把 `UPDATE00.INT`（29,998,557B）放在 exe 同目录 `汉化补丁备份/` 中，staging/容器游戏根缺该文件；`ToriiEnginePolicy` 对所有 CATSYSTEM2 固定返回 `ja_JP.UTF-8`，而本作汉化补丁在 `game_list` 登记为 `zh_CN.UTF-8`。
- 做法：
  - `android/app/src/main/java/com/winlator/torii/ToriiGameCompat.java`：`Result` 新增 `disableBox64Dynarec`；`prepare()` 在最终 `effectiveExe` 算出后仅按精确文件名（大小写不敏感）匹配 `灰色的果实_汉化补丁.exe`（不影响 #111 `Grisaia3FHD_chs.exe`、#113 `Grisaia2_cn.exe`、#41 等 CATSYSTEM2），命中时置位并输出 `ToriiGameCompat: BOX64_DYNAREC=0 for ...`。同时调用 `ensureGrisaia1Update00(effectiveExe)`：只有当游戏根缺少/为空 `UPDATE00.INT` 且 exe 同目录存在 `汉化补丁备份/UPDATE00.INT` 时才硬链接（失败则复制）到 exe 目录，保留备份文件；目标已存在时直接跳过，幂等且失败不阻塞启动。
  - `android/app/src/main/java/com/winlator/XServerDisplayActivity.java`：`setupXEnvironment()` 在容器/launchArgs 环境变量合并之后检查 `gameCompat.disableBox64Dynarec`，设置 `BOX64_DYNAREC=0`（覆盖 `GuestProgramLauncherComponent` 默认 `BOX64_DYNAREC=1`）并输出 `ToriiCompat: BOX64_DYNAREC=0 for ...`；仅精确命中该 exe 时生效。
  - `android/app/src/main/java/com/winlator/torii/ToriiEnginePolicy.java`：`localeForGame()` 在 CATSYSTEM2 固定 `ja_JP.UTF-8` 规则之前增加精确 exe 名例外，仅 #112 使用 `zh_CN.UTF-8`，不影响 kotokonatsu 等要求日区运行的 CATSYSTEM2 汉化补丁。
  - 未改 `applicationId`、包名、签名、版本号、Manifest、资源、持久化字段；未新增 debug 开关或死代码。
- 影响范围：仅启动文件精确名为 `灰色的果实_汉化补丁.exe` 时生效；其它游戏仍走 `BOX64_DYNAREC=1` 与原 locale/数据部署逻辑。Release APK 由 23,041,429B 变为 23,042,049B（+620B）。风险：解释器模式较 dynarec 慢（该作启动到标题约 2 分钟、CPU 偏高），仅作为该 Themida 壳补丁的窄兼容绕过，不全局关闭 dynarec。
- 验证：
  - 构建：`cd android && ./build.ps1 :app:assembleRelease -PtoriiCodeOnly` → **BUILD SUCCESSFUL**，APK 23,042,049B；`adb install -r` 覆盖安装（不卸载、不清应用数据）。
  - 真机（d404a578，0.5.55 vc135，`prepare_stage.py 112` 整目录 135 文件/6.4G，另把源 `汉化补丁备份/UPDATE00.INT` 推到 staging 的 `グリザイアの果実/UPDATE00.INT` 后重导入容器 6.3G）：logcat 确认 `ToriiGameCompat: BOX64_DYNAREC=0 for 灰色的果实_汉化补丁.exe`、`ToriiCompat: BOX64_DYNAREC=0 for 灰色的果实_汉化补丁.exe`、`ToriiCompat: locale=zh_CN.UTF-8 engine=CATSYSTEM2`；无 `FATAL`/`WineDbg`/`Unhandled page fault`。
  - 画面：启动约 100s 出现 Front Wing logo，约 115s 到标题（グリザイアの果実，菜单 はじめから/つづきから/環境設定/おまけ/インフォメーション/ゲーム終了；日文标题与英文系统菜单属该汉化补丁保留原 UI，不影响中文剧本）；用临时 `/sdcard/torii_locale.txt=zh_CN.UTF-8` 与生产逻辑均复现。点侧栏「全屏」→点 はじめから→约 35s 黑屏，点中心 1-2 次后出现中文正文尾部「的人吧。」，再点击推进为「放弃。」，确认汉化版中文剧本已运行并可点击推进（不是日文正文）。
  - 显示限制：进入正文后 Torii 合成层同 #111/#113 一样只渲染右下局部（系统菜单 Esc 可全屏刷新，但返回正文仍是局部），因此截图仅能看到对话框右侧尾部中文；此外首次带 `/sdcard/torii_winedebug=+err,+warn,+seh` 采集到启动阶段约 127 次 `RtlUnwindEx code=80000026` 与 Themida `c000008e`/`c0000096` 检查后不再输出异常，解释器模式下标题后无 SEH 崩溃。证据：`devshots/s112_207_01_small.jpg`（Front Wing）、`devshots/s112_207_36_small.jpg`（标题）、`devshots/s112_207_37_small.jpg`（中文「的人吧。」）、`devshots/s112_207_38_small.jpg`（中文「放弃。」）、`devtest/log_112_207.txt`、`devtest/wine_112_207.txt`；`results/112.json` 记 **PASS**。
- 清理：已退出容器回 MainActivity、通过 UI 移出游戏库（库显示「暂无游戏」），删除设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/ui.xml`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/Download/torii_*.reg`；删除本地 `stage/112`（6.4G）、`stage/tmppush`、全尺寸临时截图/OCR 中间文件与全量调试日志，仅保留小证据与精简日志。
- 累计：**PASS 121、FAIL 5、NO_CN 4、ERROR 0**（#112 由 FAIL 转 PASS）；剩余 FAIL 5 项：#7、#94、#109、#110、#120。

## 208. 2026-12-29：#94《常轨脱离creative》Themida 汉化 exe box64 解释器 A/B 实验（仍 execute 003A0074 页故障，FAIL；已回退实验改动）

- 问题：#94 源目录 `ハミダシクリエイティブ/hamidashi.exe`（196,456,618B，Themida 加壳汉化版）在当前 dynarec 下启动崩溃（DEVLOG 198：execute page fault 003A0074 后 WineDbg）；#112 同类 Themida 壳在 `BOX64_DYNAREC=0` 解释器模式下行为改变并最终 PASS，因此 #94 尚未验证解释器模式，需做最小 A/B 实验确认是否同样可绕过。
- 做法：
  - `android/app/src/main/java/com/winlator/torii/ToriiGameCompat.java`：复用 #112 的 `disableBox64Dynarec` 窄机制，在 `prepare()` 的 `effectiveExe` 处按精确条件匹配 #94：文件名 `hamidashi.exe`（大小写不敏感）+ 所在目录名含 `ハミダシクリエイティブ` + 原 exe 大小 196,456,618B（避免误命中 `hamidashi.exe.backup` 5,154,304B 或其它游戏），命中时置位并输出 `ToriiGameCompat: BOX64_DYNAREC=0 for hamidashi.exe`；`XServerDisplayActivity.setupXEnvironment()` 既有 `disableBox64Dynarec` 分支输出 `ToriiCompat: BOX64_DYNAREC=0 for hamidashi.exe`。未改 locale（保持 `ja_JP.UTF-8`）、未改 #112 匹配、未改资源/签名/版本号/持久化字段。
  - 构建并 `adb install -r` 覆盖安装（实验 APK 23,042,077B，不卸载、不清应用数据）。`prepare_stage.py 94` 默认 staging（21 文件 / 7.1GB，保留原始 `hamidashi.exe` 196,456,618B 与 `hamidashi.exe.backup`，未替换/未改名 backup）→ 推送 `/sdcard/Galgame/常轨脱离creative` → 导入并选择 `ハミダシクリエイティブ/hamidashi.exe` 启动。
  - 首轮无 wine debug（默认 `WINEDEBUG=-all`）；二轮临时创建 `/sdcard/torii_winedebug`（首行 `+err,+warn,+seh`）抓 `Download/torii-wine.log` 并允许 `BOX64_WINEDBG=1` 拉起 winedbg。
- 结果（真机，**FAIL**）：
  - logcat 确认 `Torii: launchGame: ToriiGame{常轨脱离creative, exe=ハミダシクリエイティブ/hamidashi.exe, container=1}`、`ToriiGameCompat: BOX64_DYNAREC=0 for hamidashi.exe`、`ToriiCompat: BOX64_DYNAREC=0 for hamidashi.exe`、`ToriiCompat: locale=ja_JP.UTF-8 engine=ARTEMIS`、`ToriiDS: wined3d renderer Software\Wow6432Node\Wine\Direct3D -> vulkan`。
  - 首轮：解释器模式进程 `hamidashi.exe` 存活约 155-165s（RSS 约 700MB，期间加载 winevulkan 并打开音频输出），随后进程自行退出、容器回到 MainActivity；全程黑屏仅侧边条，无标题/无正文。
  - 二轮：约 150s 后 wine 日志出现 `wine: Unhandled page fault on execute access to 003A0074 at address 003A0074 (thread 00d8), starting debugger...`，随后 WineDbg 对话框「プログラム hamidashi.exe で重大な問題が発生したため、終了する必要があります。」；崩溃前可见 Themida 反 VM 异常 `c000008e`（FLT_DIVIDE_BY_ZERO）/`c0000096`（PRIV_INSTRUCTION，VMX 端口检测）被正常处理后继续，wined3d Vulkan renderer 与窗口已初始化，但最终执行页故障地址与 DEVLOG 198 dynarec 完全相同（`003A0074`）。未出现日文/中文标题或正文，判定 `BOX64_DYNAREC=0` 不能绕过 #94 的 Themida 执行页故障。
  - 证据：`devshots/s94_208_crash_small.jpg`（WineDbg 错误框）、`devshots/s94_208_win_small.jpg`（启动后窗口画面）、`devtest/log_094_208.txt`、`devtest/wine_094_208.txt`。
- 回退与影响范围：已从 `ToriiGameCompat.java` 删除 #94 分支与 `isHamidashiThemidaCnExe` 辅助方法，恢复为仅 #112 `灰色的果实_汉化补丁.exe` 逻辑（无死代码/死资源/新设置项/新资源）；重建干净 Release APK 并 `adb install -r` 覆盖安装（干净 APK 23,042,049B）。未改 `applicationId`/包名/签名/版本号/Manifest；#112、#111/#113、#41 等现有逻辑未动。本次实验表明解释器模式对超大 Themida 壳（196MB）仅延迟崩溃/暴露相同低地址执行页故障，无生产收益，故不保留慢速/高内存的兼容分支。
- 验证：`cd android && ./build.ps1 :app:assembleRelease -PtoriiCodeOnly` → **BUILD SUCCESSFUL**（实验 APK 23,042,077B；回退后干净 APK 23,042,049B，与 DEVLOG 207 一致）；真机 d404a578（0.5.55 vc135）安装前后不卸载/不清数据。
- 清理：已通过侧栏退出容器回 MainActivity、通过 UI 移出游戏库（库显示「暂无游戏」）；删除设备 `/sdcard/Galgame/*`（已空）、`/sdcard/torii_*`、`/sdcard/ui.xml`、`/sdcard/Download/torii-wine.log` 等残留；删除本地 `stage/94`（7.1GB）、全尺寸临时截图/OCR 中间文件与全量调试日志，仅保留小证据与精简日志；`results/094.json` 维持 **FAIL** 并补充第 208 节实验记录。
- 累计：**PASS 121、FAIL 5、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 5 项：#7、#94、#109、#110、#120。

## 209. 2026-12-29：#109《樱之诗》测试 1.1 BGI.chs.exe + 正式 1.0 arcs 真机实验（仍英文标题/日文正文，FAIL；已回退实验改动）

- 问题：正式 1.0 的 149.9MB `BGI.chs.exe` 在真机 box64/Wine10 下回退英文标题（Start/Load/Config/Exit）与日文正文；旧测试 1.1 的 32,354,304B `BGI.chs.exe` 同属 VMProtect 保护壳家族、真机可运行，但旧测试 arcs 不完整。本次验证候选组合：正式 RAR 中的完整中文 `data01098.arc` / `data02098.arc` + 测试 1.1 的 `BGI.chs.exe`（不部署 149.9MB 正式 exe）。
- 做法（实验，已在结论后全部回退）：
  - `.local-device/prepare_stage.py` SPECIAL 109 在保留正式 RAR 的同时显式复制 `补丁＆附件/【lukibluewell】樱之诗汉化补丁_测试_1.1/BGI.chs.exe` 到 staging 相同相对路径。
  - `ToriiBgiCompat.java` 增加限深扫描子目录、精确文件名 + 大小 32,354,304B 的测试 1.1 exe 识别；命中时仅从正式 RAR 提取 `data01098.arc`（3,976,248B CRC `091f7982`）与 `data02098.arc`（8,724,200B CRC `17a8874f`），原子部署根目录 `BGI.chs.exe` 为测试 1.1 并跳过旧 `BGI.kdb`/`BGI.sdb` 清理；找不到测试 1.1 exe 时保持原正式三文件逻辑。另加 `resolveGameDir` 处理在启动文件选择器里选中补丁子目录 `..._测试_1.1/BGI.chs.exe` 时向上回到游戏根目录（ToriiGameCompat 同步调用）。
  - 改动前先校验源 RAR5 条目：`BGI.chs.exe` 149,906,944B CRC `3ed25132`、`data01098.arc` 3,976,248B CRC `091f7982`、`data02098.arc` 8,724,200B CRC `17a8874f`（method 0 存储）。
- 真机验证（d404a578，0.5.55 vc135，`adb install -r` 不卸载/不清数据；staging 5.7G 含正式 RAR 与测试 1.1 exe，推送 `/sdcard/Galgame/樱之诗` 导入并在启动文件选择 `..._测试_1.1/BGI.chs.exe`）：
  - 首次启动 logcat：`ToriiGameCompat: BGI patch exe dir -> game root 樱之诗`、`ToriiBgi: found 【lukibluewell】樱之诗CHS_正式_1.0.rar entries=3`、`using test1.1 BGI.chs.exe (32354304B) from 补丁＆附件/..._测试_1.1/BGI.chs.exe`、`extracted data01098.arc (3976248B crc=091f7982)`、`extracted data02098.arc (8724200B crc=17a8874f)`、`deployed test1.1 BGI.chs.exe (32354304B)`、`kept BGI.kdb/BGI.sdb for test1.1 engine (cleanup skipped)`、`done extracted=3 skipped=0 in 77ms`、`prefer BGI formal chs exe BGI.chs.exe`、`locale=zh_CN.UTF-8 engine=ETHORNELL`，无崩溃/WineDbg。
  - 二次启动幂等：`skipped data01098.arc/data02098.arc/BGI.chs.exe (up-to-date)`、`done extracted=0 skipped=3 in 7ms`。
  - 临时 `/sdcard/torii_file_trace` 确认进程实际从容器根目录 `C:\Galgame\樱之诗` 打开 `BGI.chs.exe`、`BGI.kdb`、`data01098.arc`、`data02098.arc`（不是子目录旧文件）。
  - 结果（**仍 FAIL**）：标题仍为英文 `Start / Load / Config / Exit`，Config 页面仍日文（文字表示速度等），点 START 后诗句/正文仍为日文（「それが虚無ならば虚無自身がこのとほりで」「彼の世界の終わり。」等），未出现中文标题「开始/读档/设置/退出」或中文正文。额外把 `/sdcard/Galgame/樱之诗` 的旧 `BGI.kdb`/`BGI.sdb` 删除后移出并重新导入，仍英文标题/日文正文（且标题菜单 Extra/IV/V/VI 消失），排除旧缓存因素。结论：测试 1.1 exe 与正式 1.0 exe 在当前真机 box64/Wine10 下同样未激活中文补丁分支，候选组合无效。
- 回退与影响范围：已回退 `prepare_stage.py` 测试 exe 复制、`ToriiBgiCompat.java` 测试 1.1 识别/部署与 `resolveGameDir`、`ToriiGameCompat.java` 调用，恢复原正式 1.0 三文件自动提取（`ToriiBgiCompat.java` 580 行，无死代码）；未改 `applicationId`/包名/签名/版本号/Manifest/资源/持久化字段。重建干净 Release APK **23,042,049B** 并 `adb install -r` 覆盖安装（不卸载、不清数据）。`docs/ARCHITECTURE.md` 无需变更。
- 证据与清理：`devshots/s109_209_title2_small.jpg`（英文标题）、`s109_209_after_start_small.jpg`（日文 Config）、`s109_209_story2_small.jpg`（日文诗句）、`s109_209_step12_small.jpg`（日文正文）、`s109_209_nokdb_title_small.jpg`（删缓存后仍英文标题）、`devtest/log_109_209.txt`（logcat 与 file trace 摘录）；`results/109.json` 保持 **FAIL** 并记录本次实验。已退出容器回 MainActivity、通过 UI 移出游戏库（库显示「暂无游戏」）；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml` 等；删除本地 `stage/109`（5.7G）、全尺寸截图/OCR 与全量日志，仅保留小证据与精简日志。
- 累计：**PASS 121、FAIL 5、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 5 项：#7、#94、#109、#110、#120。

## 210. 2026-12-29：#110/#94/#109 box64 dynarec `BOX64_DYNAREC_DIRTY=2` 真机实验（全部仍失败，实验分支已回退）

- 问题：box64 0.4.5 dynarec 对跨 4K 页边界的 32 位代码块做写保护/解保护循环；WSL 离线发现 `BOX64_DYNAREC_DIRTY=2`（加 `BOX64_DYNAREC_NOHOTPAGE=1` 时首次检测即把热页置 NEVERCLEAN/hash 校验）可绕开该循环。本次在真机验证该 env 组合对 #110 Soikano.exe、#94 hamidashi.exe、#109 BGI.chs.exe 是否有效，仅按精确 exe 名 + 大小/父目录窄匹配，放在 container/launchArgs 之后覆盖，保留 #112 现有 `BOX64_DYNAREC=0` 路径。
- 做法（实验，结论后全部回退）：
  - `ToriiGameCompat.Result` 增加 `box64DynarecDirty2`，匹配规则：`Soikano.exe`（大小写不敏感）；`hamidashi.exe` + 父目录 `ハミダシクリエイティブ` + 大小 196,456,618B；`BGI.chs.exe` + 大小 149,906,944B 或 32,354,304B。
  - `XServerDisplayActivity` 启动 env 设置 `BOX64_DYNAREC_DIRTY=2`、`BOX64_DYNAREC_NOHOTPAGE=1`，日志 `ToriiCompat: BOX64_DYNAREC_DIRTY=2 NOHOTPAGE=1 for <exe>`。
- 真机验证（d404a578，0.5.55 vc135，`assembleRelease -PtoriiCodeOnly` 后 `adb install -r` 不卸载/不清数据；逐游戏默认 `prepare_stage.py` staging 推送 `/sdcard/Galgame/<标题>`，导入选启动 exe；每次测完移出库并清空设备）：
  - #110 添いカノ（3.2G，110 文件，启动 exe `Soikano.exe`）：首次 logcat 命中 `ToriiGameCompat: BOX64_DYNAREC_DIRTY=2 for Soikano.exe`、`ToriiCompat: BOX64_DYNAREC_DIRTY=2 NOHOTPAGE=1 for Soikano.exe`、`locale=ja_JP.UTF-8 engine=PC`；约 13s 仍弹 Settec 错误框「An internal exception occured (Address: 0x7BF5C353)」，无标题/中文正文。随后临时改为仅 `BOX64_DYNAREC_DIRTY=2`（不带 `NOHOTPAGE=1`）重建重测，logcat 确认仅 DIRTY=2 env，仍约 13s 弹同地址 Settec 错误框。加 `+err,+warn,+seh` Wine 日志复测仍见 `RtlUnwindEx code=80000026`×194、`c0000096`×249、`c0000005`×113、`c00000fd`×4，无标题/中文正文。FAIL。
  - #94 常轨脱离creative（7.1G，21 文件，保留原版 196,456,618B `ハミダシクリエイティブ/hamidashi.exe`，未替换 backup）：logcat 命中 `BOX64_DYNAREC_DIRTY=2 for hamidashi.exe`、`BOX64_DYNAREC_DIRTY=2 NOHOTPAGE=1 for hamidashi.exe`、`locale=ja_JP.UTF-8 engine=ARTEMIS`；约 18-21s 出现白色窗口，约 26s 退出，无标题/中文正文。加 `+err,+warn,+seh` Wine 日志复测仍 `Unhandled page fault on execute access to 003A0074 at address 003A0074`（与 DEVLOG 198/208 相同），`RtlUnwindEx code=80000026`×100、`c0000096`×10、`c0000005`×16、`c000008e`×4。FAIL。
  - #109 樱之诗（5.7G，66 文件，含正式 1.0 RAR，自动提取正式三文件）：logcat 确认 ToriiBgi 提取 `BGI.chs.exe`(149,906,944B crc=3ed25132)/`data01098.arc`/`data02098.arc`、备份 `BGI.sdb`/`BGI.kdb`、`prefer BGI formal chs exe BGI.chs.exe`、`BOX64_DYNAREC_DIRTY=2 for BGI.chs.exe`、`BOX64_DYNAREC_DIRTY=2 NOHOTPAGE=1 for BGI.chs.exe`、`locale=zh_CN.UTF-8 engine=ETHORNELL`（导入时启动文件登记 BGI.exe，启动实际为 BGI.chs.exe）。约 93s 出现日文注意页，点击后约 2min 到标题仍为英文 `Start / Load / Config / Exit`；点击 Start 后诗句/正文仍日文「それが虚無ならば虚無自身がこのとほりで」「ある程度まではみん。に共通いたします」，未出现中文标题/中文正文。FAIL。
- 结论：`BOX64_DYNAREC_DIRTY=2`（无论是否带 `BOX64_DYNAREC_NOHOTPAGE=1`）不能绕过 #110/#94/#109 的启动失败；#110 另在 `.local-device/extras/110/evidence_notes.txt` 记录 WSL 下 Torii rootfs Wine 10.10 原生 x86_64 也复现崩溃，根因不只在 box64 dynarec。
- 回退与影响范围：已删除三项实验分支（`ToriiGameCompat.Result` 的 `box64DynarecDirty2`/`box64DynarecDirty2Exe`、精确匹配函数 `needsBox64DynarecDirty2`、`XServerDisplayActivity` 的 DIRTY env 覆盖），恢复仅保留 #112 `BOX64_DYNAREC=0` 与既有全部兼容逻辑；未改 `applicationId`/包名/签名/版本号/Manifest/资源/持久化字段。重建干净 Release APK **23,042,049B** 并 `adb install -r` 覆盖安装。
- 证据与清理：`devshots/s110_210_dialog_small.jpg`、`s110_210_dirties_only_small.jpg`、`devtest/log_110_210.txt`、`devtest/wine_110_210.txt`；`devshots/s94_210_21s_small.jpg`、`s94_210_wine8_small.jpg`、`devtest/log_094_210.txt`；`devshots/s109_210_title_small.jpg`、`s109_210_story_small.jpg`、`devtest/log_109_210.txt`；`results/110.json`、`results/094.json`、`results/109.json` 均已追加实验记录并保持 FAIL。已通过 UI 移出游戏库（设备显示「暂无游戏」）、清空 `/sdcard/Galgame/*`，删除 `/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml`，本地删除 `stage/110`、`stage/94`、`stage/109` 全尺寸截图/OCR 与原始日志，设备回到 MainActivity。
- 累计：**PASS 121、FAIL 5、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 5 项：#7、#94、#109、#110、#120。

## 211. 2026-12-29：#110《添いカノ》WineHQ 非 SSE user32/xinput9_1_0 + rootfs patched win32u 三文件替换真机实验（仍失败，已全部回退）

- 问题：Torii rootfs Wine 10.10 的 32 位 PE builtins（`/opt/wine/lib/wine/i386-windows`）是 Winlator 定制构建且按 SSE2 编译，Themida 保护壳 `Soikano.exe` 在动态页 0388/0389 崩溃；WSL 离线验证过用 WineHQ 10.10 的非 SSE `user32.dll` / `xinput9_1_0.dll` 替换，并把 rootfs 原 `win32u.dll` 的 `NtUserRegisterWindowMessage` stub（RVA 0x81c0）改 13 字节为 `B8 79 11 00 00 E8 DA 4E 00 00 C2 04 00`（调用自身 syscall dispatcher），可让 #110 通过自动更新提示并出现 GIGA 启动画面。本次在真机验证该最小三文件方案能否进入标题/中文正文。
- 做法（实验，结论后全部回退）：
  - 从 WSL `/opt/wine-devel/lib/wine/i386-windows` 取 10.10 `user32.dll`（原 5,858,726B，sha256 `d2a6730b…`，`strip --strip-debug` 后 2,513,116B，sha256 `536e834b…`）与 `xinput9_1_0.dll`（原 229,014B，sha256 `47168b76…`，strip 后 80,384B，sha256 `858e442f…`）；从 rootfs 取原 `win32u.dll`（225,280B，sha256 `a97a31ea…`）只 patch 0x81c0 起 13 字节（patch 后 sha256 `a326ce30…`，仅 13 字节差异）。三文件放 `assets/runtimes/wine_fix/`，不与 `RuntimeDllInstaller` 自动安装目录混用。
  - 新增 `ToriiWinePeFixCompat`：`apply()` 把 prefix `syswow64` 原 `user32.dll`、`win32u.dll`、`XINPUT9_1_0.DLL` 备份到 `drive_c/windows/.torii_winepe_orig/`（不覆盖旧备份）后部署三文件，`restore()` 按备份恢复；`ToriiGameCompat.Result` 增加 `winePeFix`，仅精确匹配启动 exe 名 `Soikano.exe`（大小写不敏感）；`XServerDisplayActivity` 在 XInput 空桩检查前对非目标调用 restore，检查后对目标调用 apply，目标启动时跳过 XInput 空桩覆盖。
- 真机验证（d404a578，0.5.55 vc135，`adb install -r` 不卸载/不清数据；`prepare_stage.py 110` staging 3.2G 推送 `/sdcard/Galgame/添いカノ` 导入并选 `Soikano.exe`）：
  - 首次启动 logcat：`ToriiGameCompat: wine PE fix enabled for Soikano.exe`、`ToriiWinePeFix: backup user32.dll (1753088B)` / `deployed user32.dll (2513116B)`、`backup win32u.dll (225280B)` / `deployed win32u.dll (225280B)`、`backup XINPUT9_1_0.DLL (3072B)` / `deployed XINPUT9_1_0.DLL (80384B)`、`apply done backedUp=3 deployed=3`，locale=ja_JP.UTF-8 engine=PC；二次启动 `apply done backedUp=0 deployed=0` 幂等。
  - dynarec 启动后黑屏、`Soikano.exe` 100% CPU 持续 200s+；`+loaddll,+err,+warn,+seh` 日志依次出现 c0000096（B5C0C9→7B0D26/7B1E8D/7B2427/7F1401/7F18AB/7F4F5E/7FAB6E/7FA7E0），在 7FA7E0 的 handler 0xB5C0A5 返回 0 后日志不再增长，无窗口/标题/正文。临时把目标 exe 也置 `BOX64_DYNAREC=0` 后约 24s 出现 WineDbg 错误框「Unhandled page fault on read access to 00000082 at address 0324073E」，仍无标题/中文正文。
  - WSL rootfs Wine 复测同三文件：fresh prefix 只能到自动更新提示（いいえ/はい 均按钮可见）；点 いいえ 后 page fault write 00000030 at 038607BD，点 はい 后 Unhandled exception 0xc0000409，均无 GIGA logo→标题/正文，说明三文件只能过启动早期、不足以完成游戏流程；真机同样失败。
  - 恢复回归：把启动文件临时改为同目录非目标 `Launcher.exe` 启动，logcat：`ToriiWinePeFix: restored user32.dll (1753088B)` / `restored win32u.dll (225280B)` / `restored XINPUT9_1_0.DLL (3072B)`、`restore done restored=3 skipped=0 missing=0`，GIGA 启动器窗口正常显示（`s110_211_restore_launcher_small.jpg`），确认非目标启动会恢复 prefix 原文件。
- 回退与影响范围：已删除 `ToriiWinePeFixCompat.java` 与 `assets/runtimes/wine_fix/` 三个 DLL，移除 `ToriiGameCompat` 的 `winePeFix`/`isWinePeFixExe`、`XServerDisplayActivity` 的 restore/apply 调用及 XInput 跳过逻辑，并移除临时 `BOX64_DYNAREC=0` 覆盖；未改 `applicationId`/包名/签名/版本号/Manifest/资源/持久化字段。`ToriiWinePeFixCompat.restore` 已在真机把 prefix 三个 DLL 恢复为原大小（user32 1,753,088B、win32u 225,280B、XINPUT9_1_0 3,072B）；prefix 内 `.torii_winepe_orig/` 备份目录留存但已无代码引用、不影响其它游戏。重建干净 Release APK **23,042,049B** 并 `adb install -r` 覆盖安装。
- 证据与清理：`devshots/s110_211_winedbg_small.jpg`（解释器模式 WineDbg 错误框）、`s110_211_restore_launcher_small.jpg`（恢复后 Launcher.exe 正常窗口）、`wsl_fix2_prompt_small.jpg`（WSL 仅到自动更新提示）、`devtest/log_110_211.txt`、`devtest/wine_110_211.txt`；`results/110.json` 保持 **FAIL** 并追加本次实验记录。已退出容器回 MainActivity、通过 UI 移出游戏库（显示「暂无游戏」）；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`（含 `torii_winedebug`）、`/sdcard/Download/torii-wine.log`、`/sdcard/ui.xml` 等；删除本地 `stage/110`、全尺寸截图与 WSL 临时目录，仅留小证据。`docs/ARCHITECTURE.md` 无需同步（实验类与资源已删除）。
- 累计：**PASS 121、FAIL 5、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 5 项：#7、#94、#109、#110、#120。

## 212. 2026-12-29：#120《近月》BoxedApp 包装 exe 强制 zh_CN + ASCII 别名/ASCII 目录别名真机验证（PASS）

- 问题：#120 的 `2.2/近月少女的礼仪2.2_v1.0.exe`（107MB，BoxedApp Packer）内含 190 个虚拟文件，中文剧情 `.s` 与 UI 资源名按 GBK 字节保存；只有进程 ACP=936（`zh_CN.UTF-8`）时 BoxedApp 才能匹配非 ASCII 虚拟路径并覆盖磁盘日文 `data6.pack`。此前 `ToriiEnginePolicy.localeForGame` 只靠文件名/PE 简体字标记判断中文，`近月少女的礼仪2.2_v1.0.exe` 的「礼仪」不在标记表里，实际以 `ja_JP.UTF-8` 启动，表现为中文 UI + 日文剧情。另经真机定位：即使 ACP=936，BoxedApp 仍会把含中文的目录 `C:\Galgame\近月` 按错误代码页转成 `ﾝ・ﾂ` 去探测/打开文件并弹出「指定されたファイルが見つかりません。」；必须同时使用 ASCII exe 文件名别名（`game22.exe`）与 ASCII 目录路径（WSL `/tmp/tuki22/game22.exe` 已验证）。
- 做法：
  - `ToriiGameDataCompat`：精确识别 `近月少女的礼仪2.2_v1.0.exe`（及同目录同长度 ASCII 别名），幂等创建同目录硬链接别名 `game22.exe`（冲突/失败回退 `torii_game22.exe`，`Os.link` 失败再复制），`preferredExeFile` 指向别名；`findPackedWrapperExe` 优先精确原名并跳过别名；保留原有 `GameData/System/config.txt` 三键修补（BitBltMode=4/StartupBltDialog=0/StartupSizeCheckDialog=0）与备份，不影响其它 GameData/QLIE/近月其它 exe。
  - `ToriiEnginePolicy.localeForGame`：对 #120 包装 exe 或其 ASCII 别名返回 `zh_CN.UTF-8`（`ToriiGameDataCompat.isNearMoonWrapper`，仅精确匹配），不影响其它游戏、CATSYSTEM2、WillPlus。
  - `XServerDisplayActivity.getWineStartCommand`：对 #120 强制 `ToriiLaunchAlias` 使用 ASCII 目录别名（`C:\Galgame\.torii_run\<hash>\game22.exe`），避免非 ASCII 目录名被 BoxedApp 转错码；其它游戏仍只在超出当前代码页时走别名。
- 真机验证（d404a578，0.5.55 vc135，`assembleRelease -PtoriiCodeOnly` 后 `adb install -r` 不卸载/不清数据；默认 `prepare_stage.py 120` staging 1.8G/33 文件含 `近月少女的礼仪2.2_v1.0.exe` 与 `GameData/System/config.txt`，推送 `/sdcard/Galgame/近月` 导入并选择启动文件 `近月少女的礼仪2.2_v1.0.exe`）：
  - 首次启动 logcat：`ToriiGameData: near-moon ascii alias game22.exe -> 近月少女的礼仪2.2_v1.0.exe`、`config keys patched=3 dir=... wrapper=近月少女的礼仪2.2_v1.0.exe launch=game22.exe`、`ToriiCompat: locale=zh_CN.UTF-8 engine=PC`；diag：`alias need locale=zh_CN.UTF-8 dirOk=true fileOk=true path=C:\Galgame\近月\game22.exe`、`launch alias C:\Galgame\.torii_run\87f693c1_e95967d6\game22.exe -> C:\Galgame\近月\game22.exe`。
  - 约 40s 进入中文标题/主菜单（Continue 继续游戏 / After 后日谈 / Atre 亚十礼篇 / Load / Config / Gallery / Exit）；点 After 后日谈 → Story Select（弟なるもの / 八日堂さんは舐める）→ 点左侧卡进入正文，中文对话框【山县大瑛】「我们打算在下个月情人节那天举办音乐独奏会，所以昨天排练了下」，无「指定されたファイルが見つかりません。」/Boxfile 错误，OCR 亦确认该句。
  - 对照：仅 ASCII exe 别名 `game22.exe` 而目录仍为 `C:\Galgame\近月` 时仍弹「指定されたファイルが見つかりません。」（`+file` 追踪见 BoxedApp 把目录转成 `ﾝ・ﾂ`）；用 ASCII 目录 `tuki22` 验证 ACP=936 下剧情为中文，再加 ASCII 目录别名后正式标题 `近月` 复测通过。故 ASCII 目录别名 + `game22.exe` 缺一不可。
- 影响范围：仅 #120 精确包装 exe/别名路径；保留原有 `ToriiGameDataCompat` config 修补；未改 `applicationId`/包名/签名/版本号/Manifest/资源/持久化字段。改动 Java：`ToriiGameDataCompat.java`（259 行）、`ToriiEnginePolicy.java`、`XServerDisplayActivity.java`；`docs/ARCHITECTURE.md` 同步 `ToriiGameDataCompat` 说明。Release APK **23,042,457B** 并 `adb install -r` 覆盖安装。
- 证据与清理：`devshots/s120_212_title_small.jpg`（中文标题/主菜单）、`s120_212_story_select_small.jpg`（Story Select）、`s120_212_story_small.jpg`（中文正文）、`devtest/log_120_212.txt`（logcat + diag 摘录）；`results/120.json` 更新为 **PASS**。已退出容器回 MainActivity、通过 UI 移出游戏库（显示「暂无游戏」）；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/Download/torii_user.reg`、`/sdcard/Download/torii_system.reg`、`/sdcard/ui.xml`；删除本地 `stage/120`、全尺寸截图/OCR 与全量调试日志，仅保留小证据与精简日志。
- 累计：**PASS 122、FAIL 4、NO_CN 4、ERROR 0**；剩余 FAIL 4 项：#7、#94、#109、#110。

## 213. 2026-12-29：#110《添いカノ》rootfs tree PE 三文件修复 + 禁用 .NET SRL 代理 d3d9 + box64 解释器真机验证（PASS）

- 问题：#110《添いカノ》`Soikano.exe` 是 Themida/Settec 保护壳，此前一直黑屏/崩溃/未进标题。改用 rootfs tree 三文件替换（非 SSE `user32.dll`/`xinput9_1_0.dll` + patched `win32u.dll`）后已越过 Themida 早期黑屏/崩溃，但停在 **Wine Mono インストーラー**（「wine-mono パッケージが見つかりません…」）。离线确认游戏目录 `d3d9.dll` 是 .NET Framework 4.5 SRLWrapper 7.7 代理（导入 `mscoree!_CorDllMain`），Torii rootfs 无 wine-mono；而游戏中文正文实际在根目录 `Script.pac`，完全不需要 SRL/d3d9 运行时翻译。另需确认 `BOX64_DYNAREC=0` 解释器是否仍必要。
- 做法：
  - 保留 `ToriiWinePeFixCompat` 与 `assets/runtimes/wine_fix_rootfs/` 三个 DLL（`user32.dll` 2,513,116B、`xinput9_1_0.dll` 80,384B、`win32u.dll` 225,280B 仅 13 字节 patch）：只按精确 exe 名 `Soikano.exe` 在 Wine 启动前替换 rootfs tree `opt/wine/lib/wine/i386-windows`，原三文件备份在 rootfs 父目录 `.torii_winefix_orig/` 并写 marker；非目标启动时校验 SHA-256 后恢复原三文件，幂等且带恢复回归。
  - `ToriiWinePeFixCompat.disableSrlProxy(gameDir)`：对 #110 目标启动前在游戏目录幂等改名 `d3d9.dll` → `d3d9.dll.torii_srl_off`（保留原文件，仅精确文件名匹配，不改其它文件/游戏），让 Wine 使用内置 d3d9；`ToriiGameCompat` 对该目标追加 `mscoree=d` 兜底禁用 .NET loader。未移动 `StringReloads/`/`SRL.ini`/`Cache.srl`，已足够消除 Mono 安装器。
  - 保留 `XServerDisplayActivity` 对 #110 的 `BOX64_DYNAREC=0`（解释器，放在 container/launchArgs 之后覆盖）：实测去掉后 dynarec 仍黑屏（`Soikano.exe` 单核 113s CPU 空转、无窗口/画面），故保留解释器。
  - 同步 `docs/ARCHITECTURE.md` 兼容适配器与资源说明。
- 真机验证（d404a578，0.5.55 vc135，`assembleRelease -PtoriiCodeOnly` 重建 Release APK **23,902,130B** 后 `adb install -r` 覆盖安装，不卸载/不清应用数据；设备已有导入的 `添いカノ`，库中选 `Soikano.exe` 启动）：
  - 首次启动 logcat：`ToriiWinePeFix: disabled SRL d3d9 proxy -> d3d9.dll.torii_srl_off`、`ToriiGameCompat: rootfs wine PE fix enabled for Soikano.exe`、`ToriiWinePeFix: applied rootfs tree ... backedUp=0 deployed=0 already=3 failed=0`（上轮已部署过 tree fix；更早首装日志为 `backedUp=3 deployed=3`）、`ToriiCompat: BOX64_DYNAREC=0 for Soikano.exe`、`locale=ja_JP.UTF-8 engine=PC`；全程无 Wine Mono 安装器、无 `Unhandled`/`WineDbg`。
  - 现象：约 30s 出现游戏 `Now Loading...` 窗口（黑底 GIGA 图标），约 50s 进入《添いカノ》标题画面（最初から始める/途中から始める/おまけモード/追加エピソード/設定/終了）；点「最初から始める」后约 10s 进入中文正文，首句「——在一片蔚藍的天空中，似乎無止境地下落 chatgpt4 by Koreyash, 未經允許禁止轉載。」，再点击后「但是，感覺有點暈暈的，抓不住任何東西。与其说是在下落，不如说是在浮动。就像自己失去了体重一样。」（与离线 `/opt/wine-devel` 参考图 `03_story_cn_wine1010_classic.jpg` 画面/文字一致）。
  - dynarec 对照：临时移除 #110 的 `BOX64_DYNAREC=0` 条件重建安装启动，logcat 无 `BOX64_DYNAREC=0`，60s/120s 画面仍纯黑、`Soikano.exe` 状态 R、CPU TIME 1:53，确认 dynarec 不可用，已恢复解释器条件并重建最终 APK。
  - 恢复回归：库中把启动文件改为同目录非目标 `Launcher.exe` 启动，logcat：`ToriiWinePeFix: restored user32.dll (1753088B)` / `restored xinput9_1_0.dll (49152B)` / `restored win32u.dll (225280B)`、`restored rootfs tree ... restored=3 skipped=0 missing=0`，GIGA Launcher 窗口正常显示（「起動」等菜单可操作）。再把启动文件改回 `Soikano.exe` 启动，logcat：`applied rootfs tree ... deployed=3 already=0`，再次经 Now Loading 正常进入游戏，证明恢复/再应用双向可用；测试结束再以 `Launcher.exe` 启动恢复原三文件，设备最终 rootfs tree 保持原版状态、marker 已清除。
- 影响范围：仅精确 `Soikano.exe`（及同目录非目标启动恢复）；未改 `applicationId`/包名/签名/版本号/Manifest/持久化字段。改动 Java：`ToriiWinePeFixCompat.java`（rootfs tree 三文件 sync + `disableSrlProxy`）、`ToriiGameCompat.java`（目标分支调用 disableSrlProxy 与 `mscoree=d`）、`XServerDisplayActivity.java`（保留 sync 调用与 `BOX64_DYNAREC=0`）；资源：保留 `assets/runtimes/wine_fix_rootfs/` 三文件（约 2.7MB），Release APK **23,902,130B**。本轮未测 #94/#109 的扩展（当时保持精确目标 #110 only；后续扩展实验另行记录）。
- 证据与清理：`devshots/s110_213_title_small.jpg`（标题）、`s110_213_story_small.jpg`（中文首句）、`s110_213_story2_small.jpg`（中文第二句，与离线参考一致）、`s110_213_restore_small.jpg`（恢复后 Launcher 窗口）、`devtest/log_110_213.txt`（logcat 摘录）；`results/110.json` 更新为 **PASS** 并追加记录。已退出容器回 MainActivity、通过 UI 移出游戏库（显示「暂无游戏」）；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/Download/torii_user.reg`、`/sdcard/Download/torii_system.reg`、`/sdcard/ui.xml`；删除本地 `stage/110`（3.2G）、全尺寸截图/OCR 与旧调试日志，仅保留小证据与精简日志。
- 累计：**PASS 123、FAIL 3、NO_CN 4、ERROR 0**；剩余 FAIL 3 项：#7、#94、#109。

## 214. 2026-12-29：#94《常轨脱离creative》与 #109《樱之诗》rootfs tree PE 三文件修复真机实验（均 FAIL，已回退 #110 only）

- 问题：#110 通过 rootfs tree 三文件修复（非 SSE `user32.dll`/`xinput9_1_0.dll` + patched `win32u.dll`）解决了 Themida 保护壳启动早期问题。本次想验证同一修复能否解决同为 32 位保护壳的 #94 `ハミダシクリエイティブ/hamidashi.exe`（196,456,618B，ARTEMIS/Themida，此前 execute `003A0074` 崩溃）与 #109 `BGI.chs.exe`（正式 1.0，149,906,944B，VMProtect，此前英文标题/日文正文）。两者此前未在 rootfs tree 修复条件下测过。
- 做法（临时实验，测试后已全部回退）：
  - 扩展 `ToriiWinePeFixCompat.isTargetExe` 精确匹配：`hamidashi.exe` + 父目录名含 `ハミダシクリエイティブ` + 大小 196,456,618B（不替换 `hamidashi.exe.backup`，不影响其它同名 exe）；`BGI.chs.exe` + 大小精确 149,906,944B（不影响 #54/#92 等 BGI）。
  - `disableSrlProxy` / `mscoree=d` 仍只对 #110 `Soikano.exe` 生效；`XServerDisplayActivity` 的 `BOX64_DYNAREC=0` 与 `Soikano.exe` 绑定，#94/#109 仅设 `wineRootfsPeFix`，默认保持 dynarec。
  - #94 dynarec 仍崩溃后，临时给 #94 加 `disableBox64Dynarec` 试一次解释器；#109 同样先测 dynarec，再临时加解释器试一次。
- 真机验证（d404a578，0.5.55 vc135，`adb install -r` 不卸载/不清数据，逐项清理后单独测试）：
  - #94：`prepare_stage.py 94` 21 文件/7.1G（保留原版 196,456,618B `hamidashi.exe` 与 `.backup`），推送 `/sdcard/Galgame/常轨脱离creative`，导入选 `ハミダシクリエイティブ/hamidashi.exe`。dynarec 启动 logcat：`ToriiEngine: detected ARTEMIS`、`ToriiGameCompat: rootfs wine PE fix enabled for hamidashi.exe`、`ToriiWinePeFix: deployed user32/xinput9_1_0/win32u`、`applied rootfs tree ... deployed=3`、`locale=ja_JP.UTF-8`，无 `BOX64_DYNAREC=0`；约 12-15s 后崩溃，+err,+warn,+seh 日志 `wine: Unhandled page fault on execute access to 003A0074 at address 003A0074 (thread 00d8)`，出现 WineDbg 对话框，无标题/中文正文。临时改为解释器后：`applied rootfs tree ... already=3`、`BOX64_DYNAREC=0 for hamidashi.exe`，约 165s 后同样在 `003A0074` execute 崩溃并弹 WineDbg，无标题/中文正文。
  - #109：`prepare_stage.py 109` 66 文件/5.7G（`补丁备份/` 含正式 1.0 rar），推送 `/sdcard/Galgame/樱之诗`，导入后启动文件 `BGI.exe`，由 `ToriiBgiCompat` 自动提取。dynarec 首次启动 logcat：`ToriiBgi: found ...rar entries=3`、`extracted BGI.chs.exe (149906944B crc=3ed25132)` / `data01098.arc` / `data02098.arc`（348ms）、`backed up BGI.sdb / BGI.kdb`、`prefer BGI formal chs exe BGI.chs.exe`、`ToriiGameCompat: rootfs wine PE fix enabled for BGI.chs.exe`、`ToriiWinePeFix: applied rootfs tree ... deployed=3`、`locale=zh_CN.UTF-8 engine=ETHORNELL`，无 `BOX64_DYNAREC=0`；约 82s 出现日文注意页，约 108s 到标题仍为英文 `Start/Load/Config/Exit`（无中文 开始/读档/设置/退出），未进入中文标题/中文正文。临时解释器二次启动：`skipped 3 up-to-date`、`applied rootfs tree ... already=3`、`BOX64_DYNAREC=0 for BGI.chs.exe`、`locale=zh_CN.UTF-8`；约 156s 画面仍纯黑、`BGI.chs.exe` 存活但推进极慢，无标题/中文正文。
- 结论与回退：rootfs tree Wine PE 三文件修复不能解决 #94/#109（dynarec 与解释器均失败）。已移除 #94/#109 扩展目标与临时解释器逻辑，恢复 `ToriiWinePeFixCompat` / `ToriiGameCompat` / `XServerDisplayActivity` 为 #110 only（只精确匹配 `Soikano.exe`，保留 `disableSrlProxy`/`mscoree=d`/`BOX64_DYNAREC=0`）；重建干净 Release APK **23,902,130B** 并 `adb install -r`。以非目标方式启动已安装的 `樱之诗` 触发恢复，logcat：`restored user32.dll (1753088B)` / `restored xinput9_1_0.dll (49152B)` / `restored win32u.dll (225280B)`、`restored rootfs tree ... restored=3 skipped=0 missing=0`，设备 rootfs tree 恢复原版三文件、marker 清除。
- 影响范围：仅实验期间临时修改 `ToriiWinePeFixCompat.java`、`ToriiGameCompat.java`、`XServerDisplayActivity.java`，测试后已回退；未改 `applicationId`/包名/签名/版本号/Manifest/持久化字段；最终 APK 与资源未增删。
- 证据与清理：`devshots/s94_214_win_small.jpg`（WineDbg 崩溃框）、`devtest/log_094_214.txt`（dynarec + 解释器精简日志）、`devshots/s109_214_title_en_small.jpg`（英文标题）、`devtest/log_109_214.txt`（提取/修复/解释器/恢复精简日志）；`results/094.json`、`results/109.json` 追加记录并保持 FAIL。已退出容器回 MainActivity、通过 UI 移出游戏库（显示「暂无游戏」）；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/Download/torii_user.reg`、`/sdcard/Download/torii_system.reg`、`/sdcard/ui.xml`；删除本地 `stage/94`（7.1G）、`stage/109`（5.7G）、全尺寸截图/OCR 与临时探测截图，仅保留小证据与精简日志。
- 累计：**PASS 123、FAIL 3、NO_CN 4、ERROR 0**；剩余 FAIL 3 项：#7、#94、#109。

## 215. 2026-12-29：#109《樱之诗》rootfs tree PE 三文件修复 + patcher4 两处内存补丁真机组合实验（dynarec/解释器均 FAIL，已回退 #110 only）

- 问题：此前 #109 正式 1.0 三文件下单独使用 rootfs tree PE 三文件修复（DEVLOG 214，dynarec/解释器）仍英文标题/日文正文；而在没有 rootfs 修复时 patcher4 跨进程重打两处内存补丁（DEVLOG 206）虽然 p1/p2 写入成功并回读一致，仍为英文标题/日文正文，怀疑是 rootfs 的 SSE2 builtins 同时破坏了保护壳状态。本次验证「rootfs tree 三文件修复 + patcher4 两处内存补丁」组合能否激活中文，并对比 dynarec / 解释器。
- 做法（临时实验，测试后已全部回退）：
  - 在 `.local-device/extras/109/` 重新编译 32 位生产候选 patcher（`patcher109.c` → `patcher109.exe`，45,056B；逻辑同 patcher4：`CreateProcessW` 启动同目录 `BGI.chs.exe`，等 `0x554000` 出现 section0 签名 `56 8b f1 33` 后 15s 轮询重打 p1 `0x1362537b` 10B `0f ba f1 1f 89 4e 04 90 90 90` 与 p2 `0xa97e1cb` 2B `66 90`，并加 `OutputDebugStringA` 诊断日志、结束后 `WaitForSingleObject` 等子进程退出），复制为 `assets/compat/bgi109_patcher.exe`。
  - `ToriiCompatAssets.ensureBgi109Patcher` 原子部署到游戏根 `bgi_chs_patcher.exe`（ASCII 且含 `_chs` 保持 zh_CN locale）；`ToriiGameCompat` 在 `ToriiBgiCompat.prepare` 返回正式 `BGI.chs.exe`（精确大小 149,906,944B）时把 `preferredExeFile` 指向 patcher（日志 `ToriiBgi 109 patcher bgi_chs_patcher.exe -> BGI.chs.exe`），失败则回退直接启动 `BGI.chs.exe`。
  - `ToriiWinePeFixCompat.isTargetExe` 扩展精确匹配 `BGI.chs.exe`（149,906,944B）与 `bgi_chs_patcher.exe`（45,056B），不影响 #54/#92 等 BGI；`disableSrlProxy`/`mscoree=d`/解释器仍仅 #110 `Soikano.exe`。为便于先测 dynarec，临时把 `XServerDisplayActivity` 的解释器条件从 `disableBox64Dynarec || wineRootfsPeFix` 改为仅 `disableBox64Dynarec`（#110/#112 各设该字段），#109 仅设 `wineRootfsPeFix` 保持 dynarec；解释器 A/B 时临时给 #109 加 `disableBox64Dynarec=true`。
- 真机验证（d404a578，0.5.55 vc135，`adb install -r` 不卸载/不清应用数据；`prepare_stage.py 109` staging 66 文件/5.7G，推送 `/sdcard/Galgame/樱之诗` 后导入，启动登记 `BGI.exe`，由 ToriiBgi 自动提取正式三文件）：
  - dynarec 首测（实验 APK 23,926,336B）：logcat `ToriiBgi: found ...rar entries=3`、`extracted BGI.chs.exe (149906944B crc=3ed25132)` / `data01098.arc` / `data02098.arc`、`backed up BGI.sdb/BGI.kdb`、`ToriiCompat: deployed BGI 109 patcher ... (45056B)`、`ToriiGameCompat: ToriiBgi 109 patcher bgi_chs_patcher.exe -> BGI.chs.exe`、`rootfs wine PE fix enabled for bgi_chs_patcher.exe (BGI 109 patcher)`、`ToriiWinePeFix: deployed user32.dll/xinput9_1_0.dll/win32u.dll ... deployed=3`、`locale=zh_CN.UTF-8 engine=ETHORNELL`，无 `BOX64_DYNAREC=0`。
  - wine 日志（`/sdcard/torii_winedebug` = `+debugstr,+err,+warn,+seh`，`OutputDebugStringA` 被 `+debugstr` 记录）：`started pid=220`、`[5039 ms] section0 populated`、`[5051 ms] p1 patched #1`、`[5054 ms] p2 patched #1`、`[20052 ms] patch results ok1=1 ok2=1 writes=1/1`、`waiting for child`。画面约 80s 出现日文注意页，点击后到标题仍为英文 `Start/Load/Config/Exit`，无中文「开始/读档/设置/退出」覆盖层，未进入中文正文，判 FAIL。
  - 解释器 A/B（临时加 `disableBox64Dynarec` 重建 APK 23,926,256B 并 `adb install -r`）：logcat `applied rootfs tree ... already=3`、`ToriiCompat: BOX64_DYNAREC=0 for bgi_chs_patcher.exe`、`locale=zh_CN.UTF-8`；wine 日志 `section0 not populated`（30s 轮询未读到签名）、`[31829 ms] p1 patched #1`、`[31841 ms] p2 patched #1`、`[46829 ms] patch results ok1=1 ok2=1 writes=1/1`、`[55937 ms] child exited ec=3735929054`（`0xDEADCAFE`）；画面一直黑屏，约 56s 后 `BGI.chs.exe` 退出并触发 `XServerDisplayActivity` 退出回 `MainActivity`，未出现标题/中文正文，判 FAIL。
- 结论与回退：rootfs tree PE 三文件修复与 patcher4 两处内存补丁组合在 dynarec 与解释器下均不能激活 #109 中文层。已回退全部实验改动：删除 `assets/compat/bgi109_patcher.exe`，移除 `ToriiCompatAssets.ensureBgi109Patcher`，`ToriiGameCompat`/`ToriiWinePeFixCompat` 恢复 #110 only（仅精确 `Soikano.exe`，保留 `disableSrlProxy`/`mscoree=d`/`BOX64_DYNAREC=0`），`XServerDisplayActivity` 恢复原解释器条件；重建干净 Release APK **23,902,130B** 并 `adb install -r`。以干净 APK 非目标方式启动已安装的 `樱之诗` 触发恢复，logcat：`ToriiWinePeFix: restored user32.dll (1753088B)` / `restored xinput9_1_0.dll (49152B)` / `restored win32u.dll (225280B)`、`restored rootfs tree ... restored=3 skipped=0 missing=0`，设备 rootfs tree 恢复原版三文件、marker 清除。
- 影响范围：仅实验期间临时修改 `ToriiCompatAssets.java`、`ToriiGameCompat.java`、`ToriiWinePeFixCompat.java`、`XServerDisplayActivity.java` 并临时加入 asset；测试后已全部回退，最终 APK 与资源未增删，未改 `applicationId`/包名/签名/版本号/Manifest/持久化字段。
- 证据与清理：`devshots/s109_215_title_en_small.jpg`（英文标题）、`devtest/log_109_215.txt`（dynarec 补丁成功日志 + 解释器 0xDEADCAFE 日志 + 恢复日志）；`results/109.json` 追加记录并保持 FAIL。已退出容器回 `MainActivity`、通过 UI 移出游戏库；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/ui.xml`；删除本地 `stage/109`（5.7G）、全尺寸截图/OCR、临时 patcher 变体与 wine 日志，仅保留小证据与精简日志。
- 累计：**PASS 123、FAIL 3、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 3 项：#7、#94、#109。


## 216. 2026-12-29：#94《常轨脱离creative》/sdcard/torii_nomovie 禁 DirectShow 与 quartz/GStreamer 加载真机复测（仍 FAIL；无生产改动，保持 #110-only）

- 问题：WSL 下用 Torii rootfs 的 Wine 原生运行 #94 原版 196MB `hamidashi.exe`（未装 GStreamer ASF 插件前会在 `quartz.dll` 读 `0x4C` 崩溃，装 `gstreamer1.0-plugins-ugly:amd64` 后可过 Themida 创建窗口并播放 `movie/logo.dat`）。Torii rootfs 理论含 gstreamer 插件，但真机 #94 当前报 `Unhandled page fault on execute access to 003A0074 at address 003A0074`（dynarec / 解释器 / rootfs tree PE 修复均相同，见 DEVLOG 214/215）。怀疑 003A0074 与 DirectShow/quartz/GStreamer 视频路径或无效回调指针有关（类似 #111/#113 禁 DirectShow 修复）。本次真机验证 `/sdcard/torii_nomovie` 关闭 DirectShow（`WINEDLLOVERRIDES quartz=d;amstream=d;mciqtz32=d`）能否改变 003A0074 或让 #94 进入标题/中文正文，并抓取崩溃时实际加载的 quartz/gstreamer/video DLL。
- 做法（不改生产代码；测试后无实验改动需要回退）：
  - 使用当前已安装的干净 Release APK（0.5.55 vc135，`assembleRelease -PtoriiCodeOnly` 产物 23,902,130B，sha256 `62073119e5f5739f2950b73f93f62b8b752c4b57c3c02d556668eddf40041597`，与设备 `/data/app/.../base.apk` 哈希一致；`adb install -r` 不卸载/不清应用数据）。当前 `ToriiWinePeFixCompat` 仍只精确匹配 #110 `Soikano.exe`，故 #94 默认 dynarec 且不应用 rootfs tree 修复；因 nomovie 实验已判定无效，未再临时扩展 #94 tree fix 目标（DEVLOG 214 已验证 tree fix 下 #94 dynarec/解释器均 003A0074）。
  - `prepare_stage.py 94` staging 21 文件 / 7.1G（保留原版 `ハミダシクリエイティブ/hamidashi.exe` 196,456,618B sha256 `b7690f70...`，`hamidashi.exe.backup` 5,154,304B sha256 `541452b1...` 未替换/未改名），push 到 `/sdcard/Galgame/常轨脱离creative`，导入选 `ハミダシクリエイティブ/hamidashi.exe`。
  - A) 当前 APK + `/sdcard/torii_nomovie` 存在，无 tree fix，dynarec；通过 `/sdcard/torii_winedebug` 设置 `WINEDEBUG=+err,+warn,+seh,+loaddll,+quartz`。
  - A2) 移除 `/sdcard/torii_nomovie`，其余相同（无 tree fix，dynarec，相同 WINEDEBUG），对照确认 003A0074 与加载的 quartz/GStreamer DLL。
- 真机验证（d404a578）：
  - A（nomovie）：logcat `ToriiEngine: detected ARTEMIS`、`ToriiCompat: locale=ja_JP.UTF-8 engine=ARTEMIS`、`ToriiDS wincomponents=...directshow=1... nativeQuartzMode=true ... quartzLen=1328128,1572352`、`ToriiCompat: DirectShow disabled nomovie=true skipMovie=false`；无 `BOX64_DYNAREC=0`、无 `ToriiWinePeFix`。wine 日志 `apartment_add_dll couldn't load in-process dll L"C:\windows\system32\quartz.dll"` ×2；约 16s 后 `wine: Unhandled page fault on read access to 00000000 at address 005207A2 (thread 00dc), starting debugger...`，屏幕仅侧栏 + WineDbg 对话框（「プログラム hamidashi.exe で重大な問題が発生したため…」），无标题/中文正文。即禁 DirectShow 把 003A0074 execute 崩溃改成游戏空指针读 005207A2（与 WSL `c94_rf3_noquartz.log` 一致），并未解决。
  - A2（无 nomovie）：logcat 无 `DirectShow disabled`，`nativeQuartzMode=true`，无 tree fix / 无解释器。wine 日志确认 `Loaded L"C:\windows\system32\quartz.dll" at 7A720000: native`、`Loaded L"C:\windows\system32\winegstreamer.dll" at 7A0B0000: builtin`、`[BOX64] Error: loading a needed libs in elf libgstreamer-1.0.so.0`，随后 `wg_init_gstreamer: GStreamer library version GStreamer 1.25.1; wine built with 1.24.2.`，加载 `libgstplayback/coreelements/typefindfunctions/asf/libav/audioconvert/deinterlace/videoconvertscale/videofilter.so` 插件，`wg_format_from_caps: Unhandled caps video/x-ms-asf.`；quartz 创建 `GStreamer splitter filter`，`wg_parser_connect` 解析 `movie/logo.dat`（166540B）并连接音频流引脚（`BaseOutputPinImpl_AttemptConnection Returning 0x8004022a` 多次后成功、`fixme:quartz:amt_to_wg_format_audio Unknown format type {00000000-...}`、`BaseOutputPinImpl_AttemptConnection Returning 0`），紧接着约 39s 出现 `wine: Unhandled page fault on execute access to 003A0074 at address 003A0074 (thread 00dc), starting debugger...`，WineDbg 对话框，无标题/中文正文。相同条件复跑有一次在 quartz 加载前约 40s 于 `read access to 0000014C at address 0D4ABDA3 (thread 00fc)` 崩溃（与 DEVLOG 198 backup 崩溃地址相同，但设备 `hamidashi.exe` 仍为原版 196,456,618B sha256 `b7690f70...`），说明 Themida 启动期崩溃存在非确定性；两次均未进入标题/正文。
- 结论与回退：DirectShow/quartz/GStreamer 路径确实被 #94 使用，且 Torii rootfs 的 GStreamer 1.25.1 与 ASF/libav 插件在真机可加载并解析 ASF 流；但 quartz 连接音频 pin 后仍在 execute `003A0074` 越界/无效指针崩溃（不同于 WSL 缺 ASF 插件的 quartz read `0x4C`），禁 DirectShow 只是把崩溃位置改为游戏侧 read `005207A2`，不能修复 #94。未修改任何生产代码/资源/Manifest/持久化字段，`ToriiWinePeFixCompat` / `ToriiGameCompat` / `XServerDisplayActivity` 保持 #110-only，无需回退或重建（干净 APK 哈希已核对）；rootfs tree 本轮未应用修复（无 marker/无 `ToriiWinePeFix` 日志），保持原版。
- 证据与清理：`devshots/s94_216_a_now_small.jpg`（nomovie 的 WineDbg 崩溃框）、`devshots/s94_216_a2_crash_small.jpg`（无 nomovie 的 WineDbg 崩溃框）、`devtest/log_094_216.txt`（A/A2 精简 logcat + wine 关键行，含 quartz native、winegstreamer、GStreamer 版本/插件、ASF caps、amt_to_wg_format_audio、003A0074 与复跑 0D4ABDA3）；`results/094.json` 追加记录并保持 **FAIL**。已退出容器回 `MainActivity`、通过 UI 移出游戏库（显示「暂无游戏」）；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`（含 `torii_nomovie`/`torii_winedebug`）、`/sdcard/Download/torii-wine.log`、`/sdcard/Download/torii_vmem_diag.txt`、`/sdcard/Download/torii_vmem_raw.log`、`/sdcard/Download/torii_user.reg`、`/sdcard/Download/torii_system.reg`、`/sdcard/ui.xml`；删除本地 `stage/94`（7.1G）、全尺寸截图/OCR 与临时拆分日志，仅保留小证据与精简日志。
- 累计：**PASS 123、FAIL 3、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 3 项：#7、#94、#109。


## 217. 2026-12-29：#94《常轨脱离creative》/#109《樱之诗》box64 CPUID brand 替换实验（均 FAIL；已回退）

- 问题：假设 #94 `hamidashi.exe`（196,456,618B，Themida）与 #109 `BGI.chs.exe`（149,906,944B，VMProtect）在真机 box64 下因 CPUID brand 固定为 `Box64 v0.4.5 on <ARM CPU> @...` 触发保护壳/反 VM 分支，而在 WSL 原生 x86_64 Wine（真实 Intel brand）下可正常进中文标题/正文。本次验证将 box64 brand 改为真实 Intel 型号后能否修复 #94/#109。
- 离线验证（WSL qemu-aarch64 + Torii rootfs aarch64 ld-linux/libc + `box64 0.4.5` 20,783,704B）：
  - 三处 brand 格式串位于文件偏移 `0x455db9`（`Box64 v0.4.5 on %.*s`，20 字符）、`0x485233`（`... @%1.2f GHz`，31 字符）、`0x5672c6`（`... @%04lu MHz`，31 字符），分别原位替换为 20/31/31 字符纯 ASCII 品牌（短格式 `Intel(R) Core i5 CPU`，GHz/MHz 分支 `Intel(R) Core i5-8400 @ 2.80GHz`，不足处 NUL 填充、不越界、不动后续字符串）。
  - 静态 x86_64 CPUID 探针在 qemu-aarch64 + box64 下：原始输出 `brand=[ Box64 v0.4.5 on ARMv8 Processor rev 0 @1.00 GHz]`（vendor=GenuineIntel, hypervisor=0）；patch 后输出 `brand=[                 Intel(R) Core i5-8400 @ 2.80GHz]`（三个分支均验证，含 `BOX64_SYSINFO_*` 分支），`box64 --version` 仍为 `Box64 arm64 v0.4.5 ba373ab4b with Dynarec built on Aug  7 2026 02:01:04`，正常启动探针（rc=0）。
  - 说明：box64 `my_cpuid.c` 会把短于 48 字节的品牌左侧用空格补齐，故 31 字符品牌带 17 个前导空格；32 位 guest 实测同见该字符串。
- 做法（临时实验，测试结束后全部回退）：
  - 新增临时 `ToriiBox64BrandCompat`：按精确目标在 Wine 启动前备份 rootfs `usr/local/bin/box64` 到 `.torii_box64_orig/box64`，临时文件写入三处替换后 rename 覆盖原文件，退出/非目标启动时恢复原版；`ToriiGameCompat` 为 #94 `hamidashi.exe`（父目录含 `ハミダシクリエイティブ` + 大小 196,456,618B）和 #109 `BGI.chs.exe`（149,906,944B）/`bgi_chs_patcher.exe` 置位；#109 同时复用 rootfs tree PE 三文件修复与临时 asset `compat/bgi109_patcher.exe`（46,080B，启动 `BGI.chs.exe` 并重打 p1 `0x1362537b`/p2 `0xa97e1cb`，新增 32 位 CPUID brand `OutputDebugStringA` 诊断与等待子进程退出），`XServerDisplayActivity` 对 #109 保持 dynarec；#110 `Soikano.exe` 改为显式 `disableBox64Dynarec=true` 以保持其解释器行为。
  - 实验中发现初版就地写入遇到 `ETXTBSY`、退出时 `exit()/onDestroy()` 并发恢复用同一临时文件导致 box64 损坏；已改为临时文件+rename 并将 `sync/restore` 加 `synchronized`，并在 `stateOf` 异常时从 runtime pack 重新提取原版 box64 自愈后验证通过。
- 真机验证（d404a578，0.5.55 vc135，`adb install -r` 不卸载/不清数据）：
  - #94：`prepare_stage.py 94` staging 21 文件/7.1G（保留原版 196,456,618B `hamidashi.exe`），导入选 `ハミダシクリエイティブ/hamidashi.exe`。logcat：`ToriiGameCompat: box64 CPUID brand fix enabled for hamidashi.exe`、`ToriiBox64Brand: backed up original box64 (20783704B)`、`patched box64 CPUID brand offsets=3 brand="Intel(R) Core i5-8400 @ 2.80GHz"`、`locale=ja_JP.UTF-8 engine=ARTEMIS`，无 `BOX64_DYNAREC=0`。第 1 次约 20s 出现 `Unhandled page fault on read access to 00000144 at address 0D4ABDA3 (thread 0100)` + WineDbg；第 2 次约 35s 仍为基线 `Unhandled page fault on execute access to 003A0074 at address 003A0074 (thread 00d8)` + WineDbg，无标题/中文正文，判 FAIL。
  - #109：`prepare_stage.py 109` staging 66 文件/5.7G，推送导入启动登记 `BGI.exe`，ToriiBgi 自动提取正式三文件（149,906,944B CRC `3ed25132` + 两 arc）、备份旧 `BGI.sdb/BGI.kdb`、部署 `bgi_chs_patcher.exe (46080B)`、应用 rootfs tree 三文件修复、`patched box64 CPUID brand`、`locale=zh_CN.UTF-8 engine=ETHORNELL`。wine 日志（`/sdcard/torii_winedebug` = `+debugstr,+err,+warn,+seh`）确认 32 位 guest CPUID 读到 `cpuid brand=[                 Intel(R) Core i5-8400 @ 2.80GHz] hypervisor=0`，patcher 日志 `started pid=224`、`[5045 ms] section0 populated`、`[5052 ms] p1 patched #1`、`[5054 ms] p2 patched #1`、`[20054 ms] patch results ok1=1 ok2=1 writes=1/1`、`waiting for child`。约 80s 出现日文注意页，点击后到标题仍为英文 `Start/Load/Config/Exit`（无中文 开始/读档/设置/退出），未进入中文标题/正文，判 FAIL。
  - 结论：即便 32 位 guest 实测 CPUID brand 已替换为 Intel 型号且无 Box64 字样（hypervisor=0），box64 下 #94 仍在 Themida 启动期崩溃、#109 仍回退英文标题/日文分支，说明 CPUID brand 不是两者进入中文/通过保护壳的充分条件（或保护壳还有其它 box64/Wine 环境检测）。
- 回退与清理：删除临时 `ToriiBox64BrandCompat.java`、asset `compat/bgi109_patcher.exe` 与 #94/#109 生产分支，恢复 `ToriiWinePeFixCompat` / `ToriiCompatAssets` / `ToriiGameCompat` / `XServerDisplayActivity` 为 #110-only；重建干净 Release APK **23,902,130B** 并 `adb install -r`。退出容器日志确认 `ToriiBox64Brand: restored original box64 (20783704B)`；#94 非 tree 目标启动已触发 rootfs tree 恢复（干净 APK 启动 #109 无 tree fix 日志，rootfs tree 保持原版）。已退出容器回 MainActivity，通过 UI 移出两个游戏库条目（显示「暂无游戏」），清空 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii*`、`/sdcard/ui.xml`；删除本地 `stage/94`、`stage/109`、全尺寸截图与临时构建文件。
- 证据：`devshots/s109_217_title_en_small.jpg`（英文标题）、`devshots/s109_217_notice_small.jpg`（日文注意页）、`devshots/s94_217_crash_small.jpg`（WineDbg 崩溃框）、`devtest/log_109_217.txt`（CPUID brand/patcher/extraction 精简日志）、`devtest/log_094_217.txt`（两次崩溃精简日志）；`results/094.json`、`results/109.json` 追加记录并保持 **FAIL**。
- 累计：**PASS 123、FAIL 3、NO_CN 4、ERROR 0**（计数不变）；剩余 FAIL 3 项：#7、#94、#109。

## 218. 2026-12-29：#94《常轨脱离creative》开场 ASF 视频替换 tiny AVI 真机修复（PASS）

- 问题：#94《常轨脱离creative》`ハミダシクリエイティブ/hamidashi.exe`（196,456,618B，ARTEMIS/Themida）此前一直以 `Unhandled page fault on execute access to 003A0074` 崩溃并弹 WineDbg；加 Wine 日志确认游戏通过 DirectShow/quartz 加载 `movie/logo.dat`（166,540B）/`movie/omt2rs7.dat`（192,351,066B），设备 GStreamer 1.25.1 输出 `wg_format_from_caps: Unhandled caps video/x-ms-asf.` 后崩溃。这两份 `.dat` 实际是 ASF 视频。
- 做法：
  - 新增 `ToriiArtemisMovieCompat`：窄匹配 `hamidashi.exe` 且父目录名为 `ハミダシクリエイティブ`（或 exe 大小精确 196,456,618B），同目录 `movie/` 同时存在 `logo.dat` 与 `omt2rs7.dat`；不匹配其它 Artemis/其它游戏。
  - 对两份视频：已是目标 tiny AVI 则跳过（幂等）；首次把原文件改名保留为 `logo.dat.torii_orig`/`omt2rs7.dat.torii_orig`（备份名冲突时追加序号，rename 不复制大文件），再原子写入 `assets/compat/tiny_movie.avi`（1,692B，SHA-256 `ec894e1586ff5a20a700ba396270e68d4666ef84a31e0fd3e88ba230014e5f2a`）；文件缺失不报错，异常只记日志不影响启动。
  - `ToriiGameCompat.prepare` 在 `ToriiDc4Compat.prepare` 后调用；不改动 #110 `ToriiWinePeFixCompat`、不启用 rootfs tree fix、不设置 `BOX64_DYNAREC=0`、不影响 #114 等其它 Artemis 的 wmv 目录处理。同步 `docs/ARCHITECTURE.md` 兼容适配器与资源清单。
- 真机验证（d404a578，0.5.55 vc135，`assembleRelease -PtoriiCodeOnly` 重建 Release APK **23,905,508B**，`adb install -r` 覆盖安装不卸载/不清应用数据）：
  - `prepare_stage.py 94` 默认 staging 21 文件 / 7.1G，保留原始 `movie/logo.dat` 166,540B（sha256 `0e79e6af...`）与 `movie/omt2rs7.dat` 192,351,066B（sha256 `27f269b7...`），adb push 到 `/sdcard/Galgame/常轨脱离creative`，Torii 导入复制到容器后选 `ハミダシクリエイティブ/hamidashi.exe` 启动（dynarec，无 `torii_nomovie`/`torii_skip_movie`）。
  - logcat：`ToriiEngine: detected ARTEMIS`、`ToriiCompat: locale=ja_JP.UTF-8 engine=ARTEMIS`、`ToriiArtemisMovie: backup logo.dat (166540B) -> logo.dat.torii_orig`、`deployed tiny movie logo.dat (1692B)`、`backup omt2rs7.dat (192351066B) -> omt2rs7.dat.torii_orig`、`deployed tiny movie omt2rs7.dat (1692B)`、`prepare .../movie deployed=2 already=0`；全程无 `Unhandled`/`WineDbg`/GStreamer ASF 错误，无 `ToriiWinePeFix` 日志（rootfs tree 未改动）。
  - 约 32-40s 进入中文标题画面（`START 开始游戏` / `CONTINUE` / `LOAD` / `CONFIG` / `SPECIAL` / `EXIT`，「灵感满溢的甜蜜创想」）；点击 START 后进入中文正文（「智宏」「于是就买了一个SSD而不是大容量了吧？」）。
  - 幂等验证：退出容器回 MainActivity 后从库中再次启动，logcat：`ToriiArtemisMovie: prepare .../movie deployed=0 already=2`，未重复备份/替换；首次日志确认两份原文件已改名保留备份。
- 影响范围：新增 `ToriiArtemisMovieCompat.java` 与 `assets/compat/tiny_movie.avi`（1,692B），`ToriiGameCompat.java` 增加一次调用；未改 `applicationId`/包名/签名/版本号/Manifest/持久化字段，#110/#94 以外的兼容逻辑不变。
- 证据与清理：`devshots/s94_218_24_small.jpg`、`s94_218_40_small.jpg`（中文标题）、`s94_218_72_small.jpg`、`s94_218_story1_small.jpg`、`s94_218_story4_small.jpg`（中文正文）、`devtest/log_094_218.txt`、`devtest/log_094_218_relaunch.txt`；`results/094.json` 更新为 **PASS**。已退出容器回 MainActivity、通过 UI 移出游戏库（显示「暂无游戏」）；清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii*`、`/sdcard/ui.xml`；删除本地 `stage/94`（7.1G）、全尺寸临时截图/裁剪图与完整 logcat，仅保留小证据与精简日志。
- 累计：**PASS 124、FAIL 2、NO_CN 4、ERROR 0**；剩余 FAIL 2 项：#7、#109。

## 219. 2026-12-29：#109《樱之诗》无 rootfs tree 修复 + patcher + box64 解释器真机实验（11.5 分钟仍黑屏未到标题，FAIL；已回退）

- 问题：此前 #109 正式 1.0 在真机的组合为（a）rootfs tree 三文件修复 + patcher + dynarec → 英文标题，（b）rootfs tree 三文件修复 + patcher + 解释器 → 保护壳 `ec=0xDEADCAFE` 退出，（c）无 tree 修复 + patcher + dynarec → 英文标题（DEVLOG 206）；唯一未测的是「无 tree 修复 + patcher + box64 解释器」，怀疑 rootfs 自定义 SSE2 builtins 在解释器下触发保护壳 DEADCAFE，故本次去掉 tree 修复验证。
- 做法：
  - 在 `.local-device/extras/109/patcher219.c` 编译 32 位 GUI patcher（19,968B）并从 `assets/compat/bgi109_patcher.exe` 提供；`CreateProcessW` 启动同目录 `BGI.chs.exe`，最长等待 300s 直到 `0x554000` 出现 section0 签名 `56 8b f1 33`（解释器慢，日志记录 `ToriiPatcher109` 心跳），随后写 p1 `0x1362537b` 10B `0f ba f1 1f 89 4e 04 90 90 90` 与 p2 `0xa97e1cb` 2B `66 90` 并持续重打 180s，最后等待子进程退出；`OutputDebugStringA` 日志经 `/sdcard/torii_winedebug=+debugstr,+err,+warn,+seh` 落入 `Download/torii-wine.log`。
  - `ToriiCompatAssets.ensureBgi109Patcher` 幂等部署为 `gameDir/bgi_chs_patcher.exe`；`ToriiGameCompat` 仅当 `ToriiBgiCompat.prepare` 返回精确 149,906,944B 正式 `BGI.chs.exe` 时将 `preferredExeFile` 指向 patcher 并置 `disableBox64Dynarec=true`，不设置 `wineRootfsPeFix`；`XServerDisplayActivity` 既有条件（`disableBox64Dynarec || wineRootfsPeFix`）对 patcher 置 `BOX64_DYNAREC=0`，patcher 通过 `CreateProcessW` 启动的子进程继承该环境；#110/#112 条件未改。临时实验 APK 23,913,866B。
  - 真机（d404a578，0.5.55 vc135，`adb install -r` 不卸载/不清数据）：`prepare_stage.py 109` staging 5.7G（含正式 1.0 RAR），push `/sdcard/Galgame/樱之诗` → 导入 → 选 `BGI.chs.exe` → 启动。
- 真机结果（FAIL，黑屏无进展）：
  - logcat：`ToriiBgi: found ...正式_1.0.rar entries=3`、`extracted BGI.chs.exe (149906944B crc=3ed25132)` / `data01098.arc` / `data02098.arc`、`backed up BGI.sdb/BGI.kdb`、`wrote .torii_bgi_clean`、`prefer BGI formal chs exe BGI.chs.exe`、`ToriiCompat: deployed BGI 109 patcher bgi_chs_patcher.exe (19968B)`、`ToriiGameCompat: ToriiBgi 109 patcher bgi_chs_patcher.exe -> BGI.chs.exe`、`ToriiCompat: BOX64_DYNAREC=0 for bgi_chs_patcher.exe`、`locale=zh_CN.UTF-8 engine=ETHORNELL`；无任何 `ToriiWinePeFix` 日志（rootfs tree 未改动）。
  - wine 日志：`started pid=220`；15/30/45/60/75/90/105s 心跳 `waiting section0 sig=00 00 00 00`；`[116793 ms] section0 populated`；`[116808 ms] p1 patched #1`（orig `66 f7 d3 f8 89 4e 04 c1 d9 71`）；`[116824 ms] p2 patched #1`（orig `0f a2`）；此后每 15s `watchdog ok=1/1 writes=1/1`（补丁未被还原），`[296803 ms] patch window done ok=1/1 writes=1/1, waiting for child`。
  - 子进程未退出（无 `0xDEADCAFE`），`BGI.chs.exe` 持续 99-100% 单核 CPU；启动后约 11.5 分钟（`TIME 11:34`，16:40）进程仍存活但画面仍纯黑（仅 Torii 侧边栏，无游戏窗口/注意页/标题/中文正文）。对比 dynarec 约 5s section0、约 80s 注意页，解释器慢约 20 倍以上，保护壳初始化阶段在 4-5 分钟时间盒及之后数倍时间内仍未结束；按协调要求停止继续等待。
- 结论：去掉 rootfs tree 三文件修复并等到 section0 就绪后再打 p1/p2 后不再出现 `0xDEADCAFE`，但 box64 解释器下 #109 保护壳初始化极慢，11.5 分钟仍无游戏窗口/标题/中文正文，无法在合理时间盒内验证进入中文层，判 FAIL（黑屏未到标题，非英文标题也非 DEADCAFE 崩溃）。
- 回退与清理：已删除 `assets/compat/bgi109_patcher.exe`，移除 `ToriiCompatAssets.ensureBgi109Patcher` 与 `ToriiGameCompat` #109 patcher/解释器分支，通过 grep 确认无实验残留；重建干净 Release APK **23,905,508B** 并 `adb install -r` 覆盖安装。已退出容器回 MainActivity、通过 UI 移出游戏库（显示「暂无游戏」）、清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii*`、`/sdcard/ui.xml`；删除本地 `stage/109`（5.7G）、全尺寸截图/OCR 与临时 patcher 源/exe，仅保留小证据 `devshots/s109_219_160_small.jpg`、`s109_219_415_small.jpg`、`s109_219_final_black_small.jpg` 与 `devtest/log_109_219.txt`。未改签名/包名/applicationId/版本号；无生产资源或代码改动；`docs/ARCHITECTURE.md` 无需更新。
- 累计：**PASS 124、FAIL 2、NO_CN 4、ERROR 0**；剩余 FAIL 2 项：#7、#109。

## 220. 2026-12-29：#109《樱之诗》35 分钟解释器长时验证到中文标题，以及 box64 0.4.2 + 远端线程 patcher 快速中文标题实验（正文仍 GBK→CP932 乱码，维持 FAIL；实验已全部回退）

- 问题：第 219 节 11.5 分钟时间盒内解释器仍在初始化；补充 35 分钟长时验证确认「无 rootfs tree 修复 + patcher + 解释器」能否到中文层；随后按协调快速路径验证候选 CPUID box64、远端线程保护页刷新/FlushInstructionCache、旧 box64 版本、BGI.sdb 删除、LANGUAGE/LC_CTYPE 环境变量与设备代码页（GetACP/注册表/MultiByteToWideChar）对正文乱码的影响。
- 长时验证（原始 box64 + patcher220 19,968B + `BOX64_DYNAREC=0`，不启用 rootfs tree 修复；staging 5.7G 推送 `/sdcard/Galgame/樱之诗` 导入选择 `BGI.chs.exe`）：
  - logcat：`ToriiBgi` 提取正式三文件（`3ed25132`/`091f7982`/`17a8874f`）、备份旧 `BGI.sdb/BGI.kdb`、`deployed BGI 109 patcher (19968B)`、`ToriiBgi 109 patcher bgi_chs_patcher.exe -> BGI.chs.exe`、`BOX64_DYNAREC=0 for bgi_chs_patcher.exe`、`locale=zh_CN.UTF-8 engine=ETHORNELL`；无 `ToriiWinePeFix` 日志（rootfs tree 未改）。
  - wine 日志：`section0 populated [116793 ms]`；`p1 patched #1 [116808 ms]`（orig `66 f7 d3 f8 89 4e 04 c1 d9 71`）；`p2 patched #1 [116824 ms]`（orig `0f a2`）；`watchdog ok=1/1 writes=1/1` 持续保持；`patch window done ... waiting for child`，子进程**未退出**（无 `0xDEADCAFE`）。
  - 画面：约 27.3 分钟出现游戏窗口黑边；随后日文注意页、版权页、中文汉化组声明页（17:21:45）；**17:22:36（启动后约 31.7 分钟）出现中文标题** `开始 / 读档 / 设置 / 退出`（`devshots/s109_220_cn_title_small.jpg`），Config 页面亦为中文；但樱花场景剧情正文仍显示半角假名乱码（GBK 字节被按 CP932 解码，如 `モ ウ ネ ・ ム ロ チ ァ オ ト セ …`）。
- 快速 dynarec 实验（均无 rootfs tree 修复，事件日志与精简日志见 `devtest/log_109_220.txt`）：
  - patcher221（patcher 侧 `VirtualProtectEx`+`FlushInstructionCache`）与 patcher222（目标进程内 `CreateRemoteThread` 执行 `VirtualProtect(PAGE_READWRITE)→写 p1/p2→FlushInstructionCache→VirtualProtect(PAGE_EXECUTE_READ)`，stub 164B，`vp=1/1/1/1 flush=1/1`，p1/p2 回读 match）均在 section0 后立即写入。
  - 候选 box64 0.4.5（26,110,792B，`ToriiBox64Cand` 部署）+ patcher222 + dynarec：即使显式设置 `TORII_CPUID_LEAF1_*`（`000b06a2/13200800/fffa3223/1f8bfbff`）、`TORII_CPUID_LEAF7_*`（`2/219c27ab/184007a4/bc104410`）、`TORII_CPUID_LEAF80000001_*`（`0/0/121/2c100800`）、brand `13th Gen Intel(R) Core(TM) i9-13900H`、Hv=1/0，patcher 日志确认 guest CPUID 已变为目标值，标题仍为英文 `Start/Load/Config/Exit`（标签 230/232/233）。
  - 旧 box64 0.4.2 原版（从 `assets/box64/box64-0.4.2.tzst` 解出 31,503,488B，由临时 helper 备份/部署，非候选 CPUID 版本）+ patcher222 远端线程 stub + dynarec：约 100 秒即到中文标题 `开始/读档/设置/退出`（标签 224 18:26:42、231 18:53:11），Config 页中文；但剧情正文仍为同一半角假名乱码。
  - 正文乱码排除项：临时删除容器内生成的 `BGI.sdb`（标签 227，`TEMP delete BGI.sdb: true`）无变化；`LANGUAGE=zh_CN` + `LC_CTYPE=zh_CN.UTF-8`（标签 228）无变化；patcher 与远端线程在目标 BGI 进程内探测 `GetACP=936`、`GetOEMCP=936`、`GetUser/Thread/SystemDefaultLCID=0804`、`GetUser/SystemDefaultUILanguage/LangID=0804`、`GetLocaleInfo ACP=936`、注册表 `Nls\Language Default=0409`、`Nls\CodePage ACP=936`，且 `MultiByteToWideChar(936/0/3)` 对 GBK 返回正确 `6620 5165 773c 5e18`，而 `MultiByteToWideChar(932)` 恰好产生所见乱码 `ff93 ff73 ff88 30fb`。说明引擎正文显式按 CP932 解码，与 Windows ACP/注册表/语言环境/BGI.sdb 无关；WSL native 32 位 Wine 与设备 64 位 experimental WoW64 下正文编码差异尚未定位。
- 结论与回退：快速组合（box64 0.4.2 + 远端线程 p1/p2 写入 + dynarec + 无 tree fix）可在约 100 秒进入中文标题和中文菜单，但剧情正文仍不可读，未达到可用中文版标准；第 219/220 次实验均维持 **#109 FAIL**。已删除实验 asset `compat/bgi109_patcher.exe` 与 `ToriiBox64CandidateCompat.java`，回退 `ToriiCompatAssets`/`ToriiGameCompat`/`XServerDisplayActivity` 全部 #109 patcher、候选/旧 box64 部署、BGI.sdb 删除与 CPUID/语言环境改动；删除前已通过 helper 恢复 rootfs 原版 box64（logcat `ToriiBox64Cand: restored original box64 (20783704B)`）。重建干净 Release APK **23,905,508B** 并 `adb install -r` 覆盖安装；退出容器、UI 移出游戏库（显示「暂无游戏」），清空设备 `/sdcard/Galgame/*`、`/sdcard/torii_*`、`/sdcard/Download/torii*`、`/sdcard/Download/box64_candidate.bin`、`/sdcard/ui.xml`；删除本地 `stage/109`（5.7G）、全尺寸截图/OCR 与实验脚本/patcher 源文件，仅保留小证据 `devshots/s109_220_cn_title_small.jpg`、`s109_224_cn_title_small.jpg`、`s109_231_scene_small.jpg`、`s109_231_textbox.jpg` 与 `devtest/log_109_220.txt`。未改签名/包名/applicationId/版本号；#110/#94 等既有修复未动；`docs/ARCHITECTURE.md` 无需更新。
- 累计：**PASS 124、FAIL 2、NO_CN 4、ERROR 0**；剩余 FAIL 2 项：#7、#109。

## 221. 2026-12-29：全量改动审查与兼容层拆分/安全加固（构建通过，Lint 基线不变）

- 问题：工作区累积多轮兼容修复后，`XServerDisplayActivity` 增长到 2,527 行，`ToriiBgiCompat`/`ToriiDc4Compat`/`ToriiEnigmaCompat` 把格式解析与游戏业务部署混在一起，多个新兼容类重复实现原子写/备份/字节处理；审查还发现 rootfs PE 备份失败仍覆盖、EVB 解包内存/路径边界、`RuntimeDllInstaller.isReady()` 只判断存在等安全风险，以及文档体量/适配器清单滞后。
- 做法：
  - 新增 `com.winlator.torii.compat` 纯解析/工具包：`ToriiCompatIo`（原子写、唯一备份名、安全路径、前缀读取）、`ToriiRar5Reader`（从 `ToriiBgiCompat` 拆出 RAR5 解析，并在接受正式 1.0 前校验条目大小/CRC）、`ToriiXp3Transformer`（从 `ToriiDc4Compat` 拆出 XP3 解析与 XOR 变换）、`ToriiAplib`/`ToriiEvbArchive`（从 `ToriiEnigmaCompat` 拆出 aPLib/EVB 解析；增加 storedSize/溢出/递归深度上限、`resolveInside` 路径校验、`.torii_tmp` 原子写入与半截目标重解、顶层异常日志）。原三个 compat 类保留对外入口，行数降至 340/222/32 行。
  - `ToriiWinePeFixCompat`：备份失败/原文件不可读时放弃覆盖；首次覆盖前写 `applied` marker；`sync/apply/restore` 同步化；保持 `.torii_winefix_orig/` 与 marker 名不变。`ToriiArtemisMovieCompat` 同样校验备份成功后才替换。`RuntimeDllInstaller.isReady()` 增加 asset 实际大小校验（`version.dll` 等旧文件可刷新，`assetLength` 不再仅依赖 `available()`）。
  - `XServerDisplayActivity` 从 2,527 行减至 2,337 行：新增 `ToriiMovieCompat`（movie skip / BGI 8.3 影片名还原）与 `ToriiScreenPolicy`（固定桌面/默认分辨率/RIO.INI 策略），Activity 改为静态调用；纯逻辑不再依赖 Activity 字段。`GLRenderer` 恢复原 CRLF 行尾，diff 由整文件重写收敛为真实 88/34 行。
  - 删除死代码：`FullscreenTransformation.fill()`、`ToriiFontSetup` 无 Context 重载、`ToriiRegistryFile.setDwordValue()`、`ToriiLaunchAlias` 3 参数旧重载；新增 `ToriiRegistryFile.setStringValues()` 让 `ensureFontSubstitutes` 批量写 reg（避免逐条整文件重写）；修正 `WindowRequests.setInputFocus` 注释；`ToriiEnginePolicy` PE 简体标记排除日文常用字“体”；`ToriiGameDataCompat` 统一 `locateEngineDir`/`hasConfig` 与 `isNearMoonWrapper` isFile 校验。
  - 文档：更新 `docs/ARCHITECTURE.md`（400 文件 / 59,631 行 / 178 res，compat 纯解析包与新增类说明）、同步 `docs/COMPATIBILITY.md` 的 Artemis/ locale / `ToriiLaunchAlias` 规则；保留 `AGENTS.md` 原有不可变约束与已知大头表（Activity 2.3k 与现状一致）。清理根目录误生成的 Wine prefix 文件。
- 影响范围：兼容入口公共方法签名、marker/备份名、日志 TAG 与已验证游戏路径保持不变；不涉及 applicationId/签名/包名/Manifest/资源键/版本号。新增/调整文件见上；未 commit/push，未真机回归 124 款通过游戏。
- 验证：`android/build.ps1 :app:assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**，APK `23,907,780B`；`:app:lintRelease -PtoriiCodeOnly` 与历史基线一致（195 errors / 331 warnings / 3 hints，`UnusedResources` = 0）。
- 未修复项保持前节记录：#7（源数据缺 WhiteEternity FHD 基础 `.bin`）、#109（保护壳/CP932 正文解码）。

## 222. 2026-12-29：兼容规则泛化：通用 .NET SRL d3d9 代理禁用与通用 ASF `.dat` 视频替换（构建通过）

- 问题：此前 #110 的 .NET SRLWrapper `d3d9.dll` 禁用只在精确匹配 `Soikano.exe` 时调用，而其他带同类 `mscoree.dll` 导入代理的游戏同样会因 Torii rootfs 无 wine-mono 弹出 Wine Mono 安装器；#94 的 ASF 开场视频替换也只匹配 `ハミダシクリエイティブ/hamidashi.exe` + `logo.dat`/`omt2rs7.dat`，其他引擎/游戏若把 ASF 视频命名为 `movie/*.dat` 仍会触发设备 GStreamer `Unhandled caps video/x-ms-asf` 崩溃。
- 做法：
  - 新增 `ToriiSrlCompat`：在 `ToriiGameCompat.prepare` 中于 `gameDir` 可用后无条件调用 `prepare(gameDir, result)`。对游戏根目录大小写不敏感的 `d3d9.dll` 解析 PE 导入表（PE32/PE32+，并带 `mscoree` ASCII/UTF-16LE 导入名字节兜底），仅当导入 `mscoree.dll`/`mscoree` 才视为 .NET SRL 代理：幂等改名 `d3d9.dll` → `d3d9.dll.torii_srl_off`（保留原文件，目标重名时追加 `.1`…序号），并向 `Result` 追加 `mscoree=d`（已在 `dllOverrides` 时去重）；若仅剩 `*.torii_srl_off` 备份视为已禁用，重复启动仍追加 `mscoree=d`。普通 native `d3d9.dll` 不改名、不加 override；无 `d3d9.dll` 且无备份的游戏不输出日志。
  - `ToriiWinePeFixCompat.disableSrlProxy` 保留为转发到 `ToriiSrlCompat.disableSrlProxy` 的旧入口；`ToriiGameCompat` 的 #110 分支移除 `disableSrlProxy`/`mscoree=d` 调用，只保留精确 `Soikano.exe` 的 rootfs tree PE 修复与日志，避免重复调用/重复日志。日志 TAG 继续用 `ToriiWinePeFix`，保留 `disabled SRL d3d9 proxy -> ...`、`SRL d3d9 backup ...`、`SRL d3d9 proxy not present (already disabled)` 语义；`mscoree=d` 对已检测游戏在首次及后续启动均生效。
  - `ToriiArtemisMovieCompat` 改为通用检测：扫描游戏根目录及启动 exe 所在目录的 `movie/` 子目录（大小写不敏感），对 `*.dat`（大小写不敏感）先判断是否已是 tiny AVI（幂等计数），否则仅当文件头前 4 字节为 ASF magic `30 26 B2 75` 才处理；原文件改名备份 `*.torii_orig`（重名追加序号）后原子部署 `assets/compat/tiny_movie.avi`（1,692B，SHA-256 校验不变），普通非 ASF `.dat` 不触碰。保留 #94 原精确兜底 `resolveTargetMovieDir`（`ハミダシクリエイティブ/hamidashi.exe` 目录名或 196,456,618B exe + `logo.dat`/`omt2rs7.dat`），并以 canonical path 去重避免同一文件处理两次；保留 `ToriiArtemisMovie` 日志 TAG 及 backup/deploy/prepare 语义。
  - 调用顺序不变：`ToriiArtemisMovieCompat.prepare` 仍位于 `ToriiDc4Compat.prepare` 后、`prepareArtemisMovie` 及 `ToriiBgiCompat` 前；`ToriiSrlCompat.prepare` 紧随 `ToriiArtemisMovieCompat.prepare`。同步 `docs/ARCHITECTURE.md` 兼容适配器清单（通用 SRL/ASF 规则与 #94/#110 精确适配说明）。
- 影响范围：仅修改 `ToriiGameCompat.java`、`ToriiWinePeFixCompat.java`、`ToriiArtemisMovieCompat.java`、新增 `ToriiSrlCompat.java` 与 `docs/ARCHITECTURE.md`/`docs/DEVLOG.md`；资源 `assets/compat/tiny_movie.avi` 与其他 compat/Activity/Manifest/签名/版本号/持久化字段未改。行为兼容风险：此前 #110 即使 `d3d9.dll` 缺失也强制 `mscoree=d`，现在需检测到 `.NET d3d9` 或已有 `.torii_srl_off` 备份（原验证路径首启 `d3d9.dll` 导入 `mscoree.dll` 必命中）；SRL 备份重名时由旧“保留原样”改为追加序号的新备份；通用 ASF 扫描会替换任意游戏 `movie/*.dat` 中 ASF 视频（符合泛化目标，非 ASF `.dat` 不处理）。
- 验证：`powershell.exe -NoProfile -ExecutionPolicy Bypass -File build.ps1 :app:assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**，APK `23,910,492B`（未跑设备 adb，未 commit/push）。

## 223. 2026-12-29：兼容规则去游戏名化：PE/内容事实探测与面向用户的兼容架构

- 问题：多轮兼容修复后仍有若干分支按具体 exe/文件名或游戏名判断（#112 汉化 exe 名、#120 包装
  exe 名与 `game22.exe` 对应关系、#110 `Soikano.exe`、#94 `hamidashi.exe`/目录名/固定大小、
  #109 RAR 名称加分等），换机/改名/汉化重打包后容易漏判，也不符合「面向所有玩家、不靠游戏名」的目标；
  文档缺少从事实探测到运行时回退的兼容架构说明。
- 做法：
  - 新增 `compat/ToriiPeFacts`：`hasSection`（PE32/PE32+ 节表，大小写不敏感并 trim 空字节）、
    `is64Bit`、`isThemidaProtected`（只认 `.themida`/`.loadcon`/`.boot` 特征节，不误判
    `.detour`/`.enigma1`）、`footerMagic`/`hasBoxedAppFooter`（尾部 4 字节 `CA FE BA BE`）、
    `hasNetSrlProxy`（从 `ToriiSrlCompat` 移入的 `mscoree` 导入检测，16MB 上限）；只读少量头/节表/
    尾部或小 DLL，异常返回 false。
  - `ToriiSrlCompat`：公开 `isNetSrlProxy(File)` 委托 `ToriiPeFacts`，新增 `hasSrlProxy(File dir)`
    （检测 `.NET d3d9` 或 `*.torii_srl_off` 已禁用备份）；保留既有禁用/override/日志语义。
  - `ToriiGameDataCompat`：识别改为 `GameData/System/config.txt` + 32MB+ exe +
    `hasBoxedAppFooter`（旧精确文件名仅回退）；`findPackedWrapperExe` 优先尾部魔数且体积最大的 exe；
    新增 `isBoxedAppWrapper(File)` 与 `resolveBoxedAppWrapperSource(File)`，保留 `isNearMoonWrapper`
    兼容旧入口；ASCII 别名逻辑通用化但保持 `game22.exe`/`torii_game22.exe` 名称与同目录 hardlink
    行为；`prepare` 对任何已含三键的 config + 包装 exe 修补并输出 `boxedapp wrapper=...` 日志。
  - `ToriiEnginePolicy`：移除 #112 精确 exe 名调用；CATSYSTEM2 仅当 `isThemidaProtected` 且
    `looksChinesePatched` 时 `zh_CN`（#111/#113 的 `.detour`/`.enigma1` 仍 `ja_JP`）；
    BoxedApp 包装/别名且呈中文特征（`SIMPLIFIED_MARKERS` 新增「仪」，继续排除日文常用「体」）时
    `zh_CN`；`looksChinesePatched` 公开为可复用 helper，保留 WillPlus 规则与分支顺序。
  - `ToriiArtemisMovieCompat`：删除 #94 精确 exe 名/目录名/大小兜底与相关常量/方法，只保留通用
    `gameDir` + 启动 exe 父目录 `movie/` 的 ASF magic 扫描、tiny AVI 部署与备份/marker 日志。
  - `ToriiWinePeFixCompat`：`isTargetExe` 改为结构规则（Themida 特征节 + 游戏/启动目录存在 .NET SRL
    d3d9 代理或已禁用备份），新增 `isTargetExe(gameDir, exe)`；保留 rootfs tree PE 修复/恢复与 marker、
    `disableSrlProxy` 兼容入口及 #110 日志 TAG。
  - `ToriiGameCompat`：`isGrisaia1ThemidaCnExe` 改为结构 helper `isCatSystem2ThemidaChineseExe(exe, engine)`
    （CATSYSTEM2 + Themida 节 + 简体中文特征）；`ensureGrisaia1Update00` 改为通用
    `deployBackupUpdatePacks(gameDir)`，扫描根下 `*备份*/UPDATE*.INT`，根目录缺失/0 字节时幂等
    hardlink/copy 且保留备份，对所有游戏安全调用；`ToriiWinePeFixCompat.isTargetExe(gameDir, effectiveExe)`
    接入新结构判定；`isCatSystem2DirectShowBrokenExe` 暂保留为 legacy binary profile 并标注待迁移。
  - `ToriiBgiCompat`：`archivePriority` 删除 `lukibluewell`/`樱之诗` 游戏名加分，只按通用路径
    关键词（补丁/备份/正式）排序；候选比较追加文件大小与 mtime，最终仍由 `ToriiRar5Reader`
    三条目结构/大小/CRC32 校验唯一命中。
  - 文档：`docs/ARCHITECTURE.md` 新增「面向用户的兼容架构」章节（事实探测层/引擎适配层/规则动作层/
    运行时回退层/诊断计划日志）并更新适配器说明；`docs/COMPATIBILITY.md` 同步 BoxedApp、SRL、ASF、
    rootfs PE、BGI RAR、locale 的内容探测规则与待迁移 legacy profile 现状。
- 影响范围：仅修改 `compat/ToriiPeFacts.java`（新增）、`ToriiSrlCompat.java`、`ToriiGameDataCompat.java`、
  `ToriiEnginePolicy.java`、`ToriiArtemisMovieCompat.java`、`ToriiWinePeFixCompat.java`、
  `ToriiGameCompat.java`、`ToriiBgiCompat.java` 与三份文档；未改 `XServerDisplayActivity`、其它
  compat、资源、Manifest、签名、版本号或持久化字段。兼容风险：#120 别名仍用 `game22.exe` 且
  `resolveBoxedAppWrapperSource` 使 locale 仍判中文；#110 需在 `.NET d3d9` 被改名后凭
  `*.torii_srl_off` 备份命中；#94 仅依赖 ASF magic（已验证其 `.dat` 头为 `3026b275`）；#112 依赖
  Themida 节 + 汉化名；重打包文件若既无 BoxedApp 尾标又改掉旧名则需后续内容指纹补充。
- 验证方式：按要求用低优先级 `build.ps1 --no-daemon --no-parallel --max-workers=1` 完成 `assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**（APK 23,911,772B）；未跑 WSL/设备 adb、未 commit；
  仅静态修改并用 grep 检查旧符号/游戏名逻辑残留与无引用 import（`isGrisaia1ThemidaCnExe`、
  `ensureGrisaia1Update00`、`resolveTargetMovieDir`、`lukibluewell`/`樱之诗` 逻辑、`Soikano` 判定等已清除，
  仅在 Bgi 注释保留历史说明）。改动需下次空闲时补 `.\build.ps1 :app:assembleRelease -PtoriiCodeOnly`
  与 lint/真机回归。

## 224. 2026-12-29：CATSYSTEM2 DirectShow 规则改内容指纹，落地运行时自动回退层

- 问题：`ToriiGameCompat.isCatSystem2DirectShowBrokenExe` 仍按两个 CATSYSTEM2 汉化 exe 文件名
  匹配（最后一个按 exe 文件名的 legacy 规则），改名/重打包会漏判；自动回退此前只写在文档里，
  启动早期崩溃或 guest 早退后下次仍用相同配置重试，用户只能反复失败。
- 做法：
  - `compat/ToriiPeFacts` 新增 `sha256(File)`：`MessageDigest` + 8KB 缓冲流式读取，限制 512MB，
    非文件/IO 异常返回 null，不整文件读入内存。
  - `ToriiGameCompat`：删除 exe 文件名单与 legacy 注释，`isCatSystem2DirectShowBrokenExe`
    改为 `ToriiPeFacts.sha256` 与已验证二进制常量（#111 `8b579dfb...`、#113 `b70a802a...`）
    比对，命中日志为 `CATSYSTEM2 DirectShow broken fingerprint=... -> skipMovie`（不含游戏名）；
    `Result` 新增 `fallbackLevel`/`fallbackKey`；`prepare` 末尾（含异常/无游戏目录分支）调用
    `ToriiCompatFallback.applyToResult`，与已有精确规则取或叠加，不削弱既有动作。
  - 新增 `torii/ToriiCompatFallback`：以 exe 内容 SHA-256 为 key（哈希不可用时退化为
    `meta-<size+lastModified 的 SHA-256>`，无文件返回 null），只写独立 SharedPreferences
    `torii_compat_fallback` 的整数级别（key 前缀 `level_`），不改已有用户键；提供
    `getLevel(Context, File)`、`recordFailure(Context, File, String)`、
    `fingerprintKey(File)`、`applyToResult`、`logPlan`。级别 0 正常；1 `skipMovie`；2 追加
    `disableBox64Dynarec`；3 追加 `wineRootfsPeFix` 并保留解释器；只升不降，到 3 后保持最高并
    日志提示；写盘用 `commit()` 确保 exit/重启前落盘；所有入口异常安全、重复记录幂等。
  - `XServerDisplayActivity` 最小接入：`onStartupFailure` 弹框前记录
    `resolveLaunchExe()` 失败；`exit()` 标记主动退出；guest 终止回调在会话开始后 20 秒内
    `status != 0` 且非主动退出时记录 `guest status=...`；`setupXEnvironment` 启动 guest 前记录
    `sessionStartElapsedRealtime`，正常长时退出/用户退出不递增。
  - 文档：`docs/ARCHITECTURE.md` 把运行时回退层从“后续方向”改为已实现并补充指纹/级别/记录点/
    日志说明；`docs/COMPATIBILITY.md` 更新 PE 事实、CATSYSTEM2 指纹规则与自动回退现状。
- 影响范围：仅 `compat/ToriiPeFacts.java`、`ToriiGameCompat.java`、`XServerDisplayActivity.java`、
  新增 `ToriiCompatFallback.java` 与 `docs/ARCHITECTURE.md`/`docs/COMPATIBILITY.md`/`docs/DEVLOG.md`；
  未改其它 compat、资源、Manifest、签名、版本号或现有 marker/备份名/用户已有偏好键。
  兼容风险：已记录回退级别的游戏会持续使用更保守配置（到 3 不自动降级，清应用数据或后续
  提供重置入口前保持）；启动失败本身（如 rootfs 异常）也会按当前 exe 指纹加级；20 秒阈值内的
  非 0 退出会计为失败，用户主动退出已用 `exiting` 标记排除；大 exe 的逐次 SHA-256 有启动开销
  （512MB 上限，非文件返回 null）。
- 验证方式：按要求使用低优先级 `build.ps1`（`--no-daemon --no-parallel --max-workers=1`）完成 `assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**（APK `23,913,448B`）；未跑 WSL/设备 adb、未 commit。


## 225. 2026-12-30：#109《樱之诗》设备 GDI DC codepage=932 定位与 932→936 helper 修复（真机生产 APK PASS；未 commit）

- 问题：真机正式 1.0 汉化版进入中文标题后，剧情正文显示半角假名乱码，WSL 正常；此前排除 ACP/注册表/语言环境，但未直接观测 GDI 解码调用。
- 做法：
  - 新增实验 32 位 helper（`hook109.c`）IAT hook 各模块（含 `gdi32.dll`）的 `MultiByteToWideChar`，限频记录 `cp/len/bytes/caller(module+RVA)` 到 `OutputDebugStringA`；`patcher_hook109` 等 `section0` 后写入 p1/p2，远程线程 `LoadLibraryW` 注入 helper；helper 在 PEB 中隐藏自身，并在目标进程内重写 p1/p2 + `FlushInstructionCache`。
  - WSL（`zh_CN.UTF-8`）日志：`gdi32.dll+0x4e076/+0x4e0c8` 调用 `MultiByteToWideChar cp=936`，剧情 GBK 字节（`a1a1 d3b3 c8eb ...`）正常显示中文（`s_120/s_132`）。
  - 真机（`LC_ALL=zh_CN.UTF-8`、`acp=936`、`lcid=804`）经实际解压确认 `usr/local/bin/box64` 为 0.4.2（31,503,488B）进入中文标题（开始/读档/设置/退出）后，同一 `gdi32.dll+0x4e076/+0x4e0c8` 调用传入 **`cp=932`**，字节同为 GBK 剧情（`a1a1 d3b3 c8eb d1db c1b1 b5c4 ...`）；helper 将 `cp=932` 改写为 `936` 后真机正文显示中文（`device_cn_story.jpg`），开场日文引文仍正常显示。
  - 生产候选：新增 `assets/compat/bgi_chs_patcher.exe`（49,664B）与 `assets/compat/bgi_chs_helper.dll`（51,200B，日志前缀 `ToriiBgiHook:`，不写游戏目录日志文件，运行期不逐条记录 MB2WC 以避免设备日志/锁重入死锁）；`ToriiBgiCompat.isFormalChsExe` 以 149,906,944B + CRC32 `3ed25132` 内容指纹校验；`ToriiCompatAssets.ensureBgiHook` 以 `ToriiCompatIo.writeBytesAtomically` 幂等部署两文件；`ToriiGameCompat` 仅命中正式指纹时把 `preferredExeFile` 指向 `bgi_chs_patcher.exe`（含 `_chs` 保持 zh_CN）并置 `box64VersionOverride="0.4.2"`；`GeneralComponents.getBuiltinComponentNames(BOX64)` 补入随包已有的 `0.4.2`（此前没有它导致 `extractFile` 静默回退 0.4.5），`XServerDisplayActivity` 在本次启动用覆盖版本，其它游戏随后按容器默认版本自动切回；部署失败回退 `BGI.chs.exe`，不写偏好/注册表，回退只需删除两文件或回退代码。
- 影响范围：新增 `ToriiCompatAssets.ensureBgiHook`/`deployAsset`、`ToriiBgiCompat.isFormalChsExe`、`ToriiGameCompat.Result.box64VersionOverride` 分支、`GeneralComponents` box64 内置列表与 `XServerDisplayActivity` 版本覆盖及两个 compat 资产；未改 applicationId/签名/包名/minSdk/targetSdk/版本号/Manifest/资源键，未 commit/push。
- 验证：`assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**（最终 APK 23,964,513B，已 `adb install -r` 覆盖安装）；真机生产 APK 端到端 PASS：`deployed bgi_chs_patcher.exe (49664B)` / `deployed bgi_chs_helper.dll (51200B)`、`BGI formal 1.0 hook patcher -> BGI.chs.exe (box64 0.4.2)`、`box64=0.4.2 for formal BGI 1.0 hook`、`ToriiBgiHook:` 日志正常，中文标题与正文「随风舞动的那抹淡红确实很美丽，而我感受到的也仅此而已。」正常显示（`device_prod_cn_title.jpg`、`device_prod_cn_story.jpg`）；再次启动确认部署幂等（无 `deployed bgi_chs_*` 日志，仍输出 `box64=0.4.2 for formal BGI 1.0 hook`）。证据在 `.local-device/extras/109/`（`device_prod_*.jpg/log`、`device_hook109_cn_run.log`、`wsl_hook109_zh.log`）。设备已移出游戏库、清理 `/sdcard/Galgame/*` 与调试日志并回到 MainActivity；设备 pref `current_box64_version` 当前为 0.4.2，下次启动其它游戏（容器默认 0.4.5）按既有逻辑自动解压切回 0.4.5。

## 226. 2026-12-30：汉化补丁兼容高度统一：locale 环境、rootfs 真实字体注册与中文补丁识别增强（构建通过，未 commit）

- 问题：汉化补丁在 Win11 能跑而 Wine 偶发失败的根因往往不是码表本身，而是 locale/字体/charset/补丁标记不一致；此前只在单个游戏补齐，需要把可通用层的规则统一到兼容层。
- 做法：
  - 新增 `torii/ToriiLocaleEnv`：统一写 `LC_ALL`/`LANG`/`LC_CTYPE`/`LANGUAGE`（`LANGUAGE` 去掉 `.UTF-8` 后缀），`XServerDisplayActivity` 三处 locale override/默认/LocaleEmulator 分支统一调用，避免 CRT/UI 语言与 ACP 不一致。
  - `ToriiFontSetup`：`readFontFamilyNames` 支持 TTC 首个 face 偏移并保留英文/本地化 family+full name（如 Microsoft YaHei/微软雅黑、SimHei/黑体）；`registerRootfsFonts` 把 rootfs `/usr/share/fonts` 的真实 SimHei/SimSun/Microsoft YaHei/MingLiU/MS Gothic 以 `Z:\usr\share\fonts\...` 批量注册进 HKLM Fonts；`resolveFontSubstitute` 在真实字体存在时把中文替换目标从 Noto CJK 改为 SimSun/SimHei/Microsoft YaHei，减少 Android Noto charset/回退差异。
  - `PEParser.FileVersionInfo` 增加 `StringTable` 语言 ID（`0804` 简体中文表标记）解析；`ToriiEnginePolicy.looksChinesePatched` 检查所有版本字段与 0804 表、简体标记表扩展，以及大小写不敏感的 `patch.chs/patch_cn/_StartGameZH.bat`、同名/常见 `_chs/_cn/_zh/_gbk` DLL 和目录关键字（简体/简中/官中）。
- 影响范围：新增 `ToriiLocaleEnv.java`；修改 `XServerDisplayActivity`、`ToriiFontSetup`、`ToriiEnginePolicy`、`PEParser` 与 3 个文档；未改 applicationId/签名/包名/minSdk/targetSdk/版本号/Manifest/资源键，未 commit/push。
- 验证：`assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**；真机（d404a578，覆盖安装，不清数据）FontProbe 确认 `acp=936 oem=936 lcid=0804`，黑体/SimHei/微软雅黑/Microsoft YaHei/宋体/新宋体/MS Gothic/Noto Sans CJK SC 的 `gdi32 GdiGetCodePage` 均为 936，logcat `ToriiFont: registered 10 rootfs font family name(s)`；#92 回归标题中文正常（`run_one.py 92` 自动脚本未点击语言选择导致 OCR 未进正文，但截图标题/字体渲染正常）。设备已回 MainActivity 并清理临时包/日志；源码 404 文件 / 60,654 行。

## 227. 2026-12-30：WillPlus/ensemble AdvHD 通用标题/locale 识别 + EVB 缺失 DLL 补全（构建与真机探针验证；未 commit）

- 问题：`E:\Galgame\有少女涂彩的爱之芬芳`（AdvHD 1.5.1，默示汉化替换 GBK Script.arc，标题 `『有少女涂彩的爱之芬芳』`，说明要求中文区域）和 `E:\Galgame\大小姐心情很糟糕`（AdvHD 1.0.6，`AdvHD gpt4o.exe` 为 EVB 壳，虚拟内含 `MyHook.dll` + `dyChs.json`，原版 CP932 Script.arc/标题 `お嬢様はご機嫌ナナメ`）在 Torii 中分别出现：前者被判 ja_JP 且无 WillPlus 注册表预设/跳视频；后者 EVB 解包跳过 `.dll` 导致缺 MyHook.dll、`gpt4o` 名误判 zh_CN、也无注册表预设。
- 做法：
  - `ToriiWillPlusCompat` 通用化：解析 `Script.arc` 中 Lua 常量 `\x04\x09\x00\x00\x00ensemble\x00` 后的标题字符串（含 TTC 无关的 Lua 字符串长度），按字节在 CP932 下出现大量半角片假名/替换符判断 GBK 中文脚本，否则按 CP932 日文脚本；返回标题 + `chineseScript`，新增 `localeForGame`（中文→zh_CN，日文→ja_JP）。`prepare` 不再硬编码 #96/#97，按解析标题通用写入两份 26 项 WillPlus 预设（ExDevice 仅 #96 置 1，其余 0），保留 #96/#97 exe 兜底。`ToriiEnginePolicy` 改用 `localeForGame`，`ToriiGameCompat` 对识别出的 WillPlus 统一 skipMovie。
  - `ToriiEvbArchive.extractMissingFiles`：不再跳过 `.dll`；`.dll` 仅在目标不存在时解出（不覆盖已有 DLL），`.exe` 仍跳过；数据文件行为不变。
- 影响范围：`ToriiWillPlusCompat.java`（重写通用解析）、`ToriiEnginePolicy.java`、`ToriiEvbArchive.java` 与 3 个文档；未改 applicationId/签名/包名/minSdk/targetSdk/Manifest/版本号/已有 marker。
- 验证：
  - `assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**；Java 离线测试四个 Script.arc：有少女→zh_CN、大小姐/#96/#97→ja_JP；修改后的 EVB 提取游戏2 `AdvHD gpt4o.exe` 输出 `dyChs.json 6719534` + `MyHook.dll 118272`（2 个文件）。
  - 真机轻量探针（d404a578，实际 Script.arc/真实 `AdvHD gpt4o.exe`，dummy AdvHD.exe，不推送 8GB 主体）：游戏1 logcat `ToriiWillPlus: WillPlus AdvHD zh_CN registry written key=Software\WillPlus\ensemble\『有少女涂彩的爱之芬芳』 wowKey=... ExDevice=0`、`WillPlus AdvHD detected -> skipMovie`、`locale=zh_CN.UTF-8 engine=PC`、`DirectShow disabled ... skipMovie=true`；游戏2 logcat `WillPlus AdvHD ja_JP registry written key=...お嬢様はご機嫌ナナメ... ExDevice=0`、`extracted 2 Enigma virtual file(s)`、`locale=ja_JP.UTF-8`、`skipMovie=true`。
  - WSL 手动补齐同名注册表与 MyHook/dyChs 后，两作均进入各自标题画面（有少女中文标题、大小姐英文菜单标题画面），验证配置方向正确；设备探针结束已移出游戏库/回 MainActivity 并清理临时文件；源码 404 文件 / 60,758 行。

## 228. 2026-12-30：两款 WillPlus 游戏长时间快进验证：MPEG 影片空指针崩溃 + GDI 代码页 helper（真机 3 分钟快进通过）

- 问题：发布 0.5.58 后按要求真机实际快进验证：
  - 有少女涂彩的爱之芬芳：进入中文正文后按住侧栏快进 180 秒，场景/正文持续推进，无崩溃（PASS）。
  - 大小姐心情很糟糕：首次中文正文显示为半角假名乱码（实际是 CP932 字节被按 GBK 解码：Wine 中引擎对 `MS UI Gothic`/`微软雅黑` 的 GDI/字体 DC 代码页与进程 ACP 不一致）；修复文字后又发现快进到约 90 秒影片事件时在 `AdvHD gpt4o.exe+0x4B861` 空指针崩溃（日志 `Unhandled page fault on read access to 00000000`），此时 `OP.dat`/`END_SHORT01.dat`/`END_SHORT02.dat` 为 MPEG-PS（头 `00 00 01 BA`）。
- 做法：
  - 新增 `compat/torii_gdi_cp.dll`（源码 `android/tools/compat/torii_gdi_cp.c`）+ `ToriiGdiCodePageCompat`：通过现有 `torii_inject.exe` 在进程启动时注入，hook 已加载模块 IAT 的 `MultiByteToWideChar`，当传入 932/936 与进程 `GetACP()` 不一致时统一到进程 ACP；WillPlus 游戏在 `ToriiGameCompat` 中统一启用（不覆盖已有 EVB 注入 wrapper）。解决 ACP=932 时引擎按错误代码页解码中文、以及反向 DC 代码页不一致。
  - `ToriiArtemisMovieCompat` 扩展：除 `movie/*.dat` 的 ASF 外，扫描游戏根目录的 ASF `.dat` 与大体积（≥128KB）MPEG-PS `00 00 01 BA` `.dat`（`OP.dat`/`END_SHORT01/02.dat`），改名备份 `.torii_orig` 后部署 1,692B `tiny_movie.avi`，修复快进到影片事件时 DirectShow 崩溃/空对象；普通 `.dat` 不动。
  - `ToriiGameCompat`：WillPlus 检测到 `MyHook.dll`/`dyChs.json` 机翻时不再强制 skipMovie（保留 DirectShow 播放 tiny 视频）；其它 WillPlus 仍 skipMovie 绕过 OP 崩溃。`ToriiCompatAssets` 增加 `ensureGdiCodePageHelper` 原子部署。
- 影响范围：新增 `ToriiGdiCodePageCompat.java`、`compat/torii_gdi_cp.dll`、`android/tools/compat/torii_gdi_cp.c`；修改 `ToriiGameCompat`、`ToriiCompatAssets`、`ToriiArtemisMovieCompat` 与 3 个文档；未改 applicationId/签名/包名/minSdk/targetSdk/Manifest/版本号。
- 验证：
  - `assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**；WSL 对照确认 helper + tiny MPEG 后快进不再出现 `0x44B861` 崩溃。
  - 真机 d404a578：
    - 有少女涂彩的爱之芬芳：中文标题→中文正文，按住快进 180 秒场景/对话持续推进，`in_xserver=true` 无崩溃。
    - 大小姐心情很糟糕：`ToriiGdiCp: GDI codepage helper -> AdvHD gpt4o.exe`，中文正文可读（MyHook 用 CP932 预处理，少数简体字如「丽/鸡/选/红」显示为 `?`，属该补丁 Hook DLL 的编码转换限制）；`ToriiArtemisMovie` 备份并替换 `END_SHORT01.dat`/`END_SHORT02.dat`/`OP.dat` 为 tiny AVI，快进 180 秒无 `0x44B861` 空指针/退出，`in_xserver=true`。结束已退出容器、移出测试游戏并清理设备/本地临时文件。
  - 源码 405 文件 / 60,851 行。

## 229. 2026-12-31：《大小姐心情很糟糕》GPT4o 汉化简体专用字 `?` 修复（真机正文/快进验证通过）

- 问题：0.5.59 已解决该作快进崩溃与 GDI 代码页，但 MyHook.dll 在日文进程 ACP=932 下把 dyChs.json 的 UTF-8 中文译文经 `WideCharToMultiByte(CP_ACP)` 转成 ANSI 写入内存词典，`鸡/选/红/骑/骆/驼` 等 CP932 无法表示的简体字在词典里已退化成 `?`，运行时无法还原；且 MyHook.dll 在 helper DllMain 之前已由加载器完成初始化，运行期再挂编码转换 hook 也来不及。
- 做法：
  - 仅修改通用 helper `android/tools/compat/torii_gdi_cp.c`（随包 `assets/compat/torii_gdi_cp.dll` 重建）：保留原有各模块 IAT `MultiByteToWideChar` 932/936→ACP 归一化；仅在进程已加载 `MyHook.dll` 时额外启用译文修复。
  - helper DllMain 读取自身目录/游戏 exe 目录/当前目录的 `dyChs.json`（UTF-8，约 6.7MB/42,894 条），先自行反转义并建立 `原文 UTF-8 → 译文 UTF-8` 哈希表；解析 `oleaut32` 的 SysAllocString detour 目标（识别 Detours E9/68..C3/B8..FFE0 跳转，另有已知 MyHook 偏移兜底），在 MyHook 的 SysAllocString 翻译入口装 5 字节内联 hook：把传入宽字符原文转 UTF-8 查表，命中则用完整 Unicode 译文经 `SysAllocStringLen` 返回 BSTR；未命中回退 MyHook 原翻译逻辑。
  - 不改游戏文件、不写偏好/注册表、不按游戏名特判；无 MyHook/dyChs 的 WillPlus 游戏走与 0.5.59 完全相同的原路径。回退方式为还原旧 helper DLL。
- 影响范围：仅 `android/tools/compat/torii_gdi_cp.c`、`android/app/src/main/assets/compat/torii_gdi_cp.dll`、构建版本号与 4 个文档；未改 Java/Kotlin 代码、applicationId/签名/包名/minSdk/targetSdk/Manifest/资源键。
- 验证：
  - `assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**，覆盖安装真机 d404a578（未卸载、未清数据）。
  - 真机《大小姐心情很糟糕》：开场正文完整显示「——鸡蛋，一盒98日元。大土豆，任选三个105日元。红豆面包，一个125日元。」（无 `?`）；选择后正文「「没什么，那边有个骑骆驼的堂吉诃德在散步呢。」」「整个人贴到了窗户上。」」「「……没有啊，樱咲。你在撒谎吧？」」均完整显示简体专用字；按住侧栏快进 180 秒，`in_xserver=true` 无崩溃；测试结束退出容器并清理测试副本/日志。
  - 源码体量：406 个 Java/Kotlin 文件 / 60,876 行。

## 230. 2026-12-31：移出游戏库时可选是否同时删除游玩时长记录（构建通过并发布 0.5.61）

- 问题：统计页的累计时长按快捷方式路径存放在 `torii_playtime`；移出游戏库时此前既不提供清理入口，也没有明确选项，用户需要保留某些已删除游戏的时长记录时无法选择，想彻底清理时又会残留旧偏好键（旧 `galbox_playtime` 表还可能被迁移回填）。
- 做法：
  - `GamePlaytimeRepository` 新增 `@JvmStatic remove(context, gameUri)`：从 `torii_playtime` 与旧 `galbox_playtime` 同步删除该游戏的 `total_*`/`last_*` 键，并把内存中的 `StateFlow` 重置为 0，避免后续读取被旧表迁移回填或观察者继续拿到旧值。
  - `ToriiHomeFragment.confirmRemove` 的移出确认框增加第二个复选项「同时删除该游戏的游玩时长」（默认不勾选，保持默认删除文件时保留时长的既有行为；勾选则真正清除记录）。不勾选时记录仍保留，重新导入同一路径的快捷方式后累计时长可继续使用。
  - 新增字符串 `torii_remove_playtime`（默认英文 + `values-zh` 中文 + `values-pt`/`values-ru` 翻译），未改资源键命名约定、Manifest、权限、applicationId/签名/包名/minSdk/targetSdk/偏好键。
- 影响范围：`ToriiHomeFragment.java`、`GamePlaytimeRepository.kt`、`values/strings.xml`、`values-zh/strings.xml`、`values-pt/strings.xml`、`values-ru/strings.xml`；未改其它功能层与运行时层。
- 验证：`assembleRelease -PtoriiCodeOnly` **BUILD SUCCESSFUL**；`:app:lintRelease -PtoriiCodeOnly` 仍为历史基线（MissingSuperCall 等），新增 `torii_remove_playtime` 无 MissingTranslation/UnusedResources 告警。随 0.5.61 提交/发布。
