# AGENTS.md

本文件是 Torii 的开发约束。任何 agent、贡献者或自动化脚本在改这个仓库前，先读这里；
其次读 `docs/ARCHITECTURE.md`，最后按 `docs/DEVLOG.md` 的最新条目了解当前状态。

## 1. 项目是什么

Torii 是 Android 上的 Galgame 启动器：

- 用户导入一个 PC 游戏文件夹，点封面开玩
- 上层是 Compose 游戏库，下层是 Wine / Box64 / XServer
- 产品目标是「零配置」：用户不需要理解容器、图形驱动、Wine prefix
- 界面基准是 Tyranor Next，不是通用 Winlator 管理器的复刻

不要把 Torii 做成 Winlator 设置面板。没有用户的入口，就不要摆按钮。

## 2. 不可变约束

以下内容不要改：

- `applicationId`：`io.github.anderwer.torii`
- 签名文件：`android/torii-release.jks`，证书 SHA-256
  `db9d54665341dde4bd8985fc6781b7783bce551a1e0bd00227ac7e8863d35844`
- 签名别名：`galbox`（历史别名，不能跟着品牌改；改了签名身份就变了）
- `minSdk 26`、`targetSdk 28`
- 包名根：`com.winlator`
- 只构建 `arm64-v8a`，不引入 x86 依赖
- 构建依赖必须走仓库内 `android/.toolchain`，不要写死本机路径

只改本地签名配置（`android/keystore.properties`、`android/torii-release.jks`）不算代码改动，
不要把它们提交进版本库。

## 3. 仓库结构

```
android/                 Android 工程（Gradle 根）
  app/                   app 模块
  build.ps1              一键构建（优先用它，不要直接 gradlew）
  tools/release.ps1      GitHub Release 发布助手
  tools/clean.ps1        清理构建产物
docs/
  ARCHITECTURE.md        分层、依赖方向、质量闸门
  DEVLOG.md              每次改动的记录
  release/               每个版本的发布说明
.github/workflows/       CI
.cnb.yml                 CNB CI
```

构建命令（在仓库根执行，或先 `cd android`）：

```powershell
cd android
.\build.ps1 :app:assembleRelease -PtoriiCodeOnly
```

`-PtoriiCodeOnly` 会从 APK 剔掉 `*.tzst` / `*.sf2`，得到十几 MB 的更新包；
运行环境由 App 私有目录里的 RuntimePack 提供。

## 4. 架构分层

```
入口层
  MainActivity                 游戏库 / 外部启动后的文件管理器
  XServerDisplayActivity       Wine 会话、触摸、侧边快捷键条
  ExternalLaunchActivity       winlator:// 外部启动

功能层  com.winlator.torii
  core/game                    扫描、过滤、排序、显示名、游玩时长
  core/cover                   封面来源、抓取、缓存
  core/settings                偏好、主题、存储边界
  ui/game                      游戏库、书架、封面、操作抽屉
  ui/common                    通用 Compose 组件与动效
  theme                        颜色、字体、形状、纸张主题

运行时层  com.winlator.core / container / xserver / win32 / winhandler / xenvironment
  Container                    容器配置与文件系统
  XServer / GLRenderer         X11 协议与渲染
  GuestProgramLauncher         box64 + wine 进程
  RootFSInstaller              运行环境安装

平台层
  widget                       触摸板 V4、View 组件
```

依赖方向：

1. `ui` 依赖 `torii/core` 与公共 `theme`，不直接依赖 `xserver` 内部实现。
2. `torii/core` 不依赖 `View`、Fragment、`XServerDisplayActivity`。
3. `core` / `xserver` 不反向依赖 `torii/ui`。
4. 入口 Activity 是唯一允许跨层翻译用户动作的地方。
5. 需要跨层时用 Intent、接口或数据对象，不要 `import` 反向引用。

## 5. 品牌与命名

- 包名：`com.winlator.torii`
- 功能层类名：`Torii*`（`ToriiGame`、`ToriiLibrary`、`ToriiHomeFragment` 等）
- 资源键：`torii_*`
- 字符串资源值用产品名 `Torii`
- 旧 `galbox` 只允许出现在**兼容读取代码**里：
  - `galbox_display_names`
  - `galbox_playtime`
  - `galbox_game_screen_sizes`
  - `galbox_wine_debug`
  - `galboxProfile` / `galboxPlayed` / `galboxExe`
  - 签名别名 `galbox`
- 新代码新写入一律 `torii_*`，不要再新增 `galbox_*`。

## 6. 数据兼容

品牌迁移不能清用户数据。已有三份数据做过迁移，修改时不要退回去：

- `galbox_display_names` → `torii_display_names`
- `galbox_playtime` → `torii_playtime`
- `galbox_game_screen_sizes` → `torii_game_screen_sizes`

规则：

1. 逐 key 合并，不是「新表为空才复制」。
2. 新表已有的 key 优先，旧表只补空缺。
3. 迁移必须幂等，不阻塞首帧。
4. 不要求用户卸载、清数据或重装。
5. 快捷方式 extra 的旧键（`galboxProfile` / `galboxPlayed` / `galboxExe`）保留读取回退。
6. 新增持久化字段时，先写清楚旧值、默认值、迁移路径和回滚方式。

## 7. 代码质量

- **删除，不注释**：死代码、旧布局、旧资源直接删，不留 `// old` / `/* disabled */`。
- 不新增未引用资源。新资源必须被代码、布局或 Manifest 引用。
- 不引入死按钮、死设置项、空 Fragment、空菜单。
- 纯几何/动效函数（`smoothstep`、`lerp`、书架/书页布局）只保留一份实现。
- 新增 Kotlin/Java 文件尽量不超过 800 行；超过先按职责拆。
- Compose 组件优先小函数 + 明确参数，不用全局可变状态。
- Java 调用 Kotlin 的入口加 `@JvmStatic` / `@JvmOverloads`，不要让 Java 侧依赖默认参数。
- 不要用反射绕过资源或包边界，除非有兼容迁移的明确理由。
- 新增权限、Activity、Service、FileProvider 必须同步检查 Manifest 和 R8/ProGuard。

当前已知大头（不要再无脑堆进这些文件）：

| 文件 | 约行数 |
|---|---:|
| `XServerDisplayActivity.java` | 2.2k |
| `AppSettingsStore.kt` | 1.3k |
| `ui/game/shelf/ShelfCatalogMotion.kt` | 1.2k |
| `ui/game/shelf/ShelfSpineDraw.kt` | 1.0k |
| `ui/game/shelf/ShelfCatalogVertical.kt` | 0.96k |
| `ui/game/shelf/ShelfInfoScrubber.kt` | 0.9k |

书架视觉已按「几何 / 动效 / 绘制 / 交互」拆入 `ui/game/shelf/` 子包；不要在单个 shelf 文件里继续堆无关逻辑，
后续优先把 `ShelfCatalogMotion` 状态类与 `ShelfCatalogStage` 继续拆到 800 行以内。

## 8. 构建、Lint、测试

构建：

```powershell
cd android
.\build.ps1 :app:assembleRelease -PtoriiCodeOnly
```

产物：

```
android/app/build/outputs/apk/release/app-release.apk
```

Lint：

```powershell
cd android
.\build.ps1 :app:lintRelease -PtoriiCodeOnly
```

Lint 有历史基线告警（例如 `MissingSuperCall`）。只允许保留历史基线内的告警；
新增 `UnusedResources`、未使用布局、未使用字符串必须清零。

真机验证（有设备时）：

```text
adb install -r android/app/build/outputs/apk/release/app-release.apk
```

安装前不要卸载旧版、不要清应用数据，否则偏好迁移无法验证。
测试重点：游戏库、导入、启动游戏、侧边快捷键条、退出容器、分辨率记忆、
自定义显示名、游玩时长。

## 9. 发版

1. 修改 `android/app/build.gradle`：
   - `versionCode` 递增 1
   - `versionName` 使用语义化版本
2. 写 `docs/release/vX.Y.Z.md`（UTF-8、无 BOM、中文）
3. 构建 release APK
4. 复制到仓库根：`Torii-X.Y.Z-release.apk`（该文件被 `.gitignore` 忽略）
5. 提交版本号和说明，推送 `main`
6. 发布 GitHub Release：

Windows PowerShell 5.1 直接 `-File` 读取无 BOM 的中文脚本可能报解析错误；
用 UTF-8 读入再执行：

```powershell
$code = [IO.File]::ReadAllText("$PWD\android\tools\release.ps1", [Text.Encoding]::UTF8)
& ([ScriptBlock]::Create($code)) -Tag vX.Y.Z `
  -NotesFile "docs\release\vX.Y.Z.md" `
  -Apk "Torii-X.Y.Z-release.apk"
```

发布脚本会：
- 用 `[Text.Encoding]::UTF8.GetBytes()` 传 body
- 上传 APK
- 回读 release body，检查 `????` 乱码

不要用 `Invoke-RestMethod -Body <字符串>` 直接发中文；会按 ASCII 打成 `?`。

## 10. 提交与文档

- 用户明确要求时才 `git commit` / `git push`；不要擅自提交。
- 提交信息用 UTF-8、中文、`type: 描述` 格式。
- 每次功能性改动追加 `docs/DEVLOG.md` 一节，写清楚：
  - 问题
  - 做法
  - 影响范围
  - 验证方式
- 修改架构边界、目录或持久化约定时同步更新 `docs/ARCHITECTURE.md` 和本文件。
- 发布说明只写用户能感知的变化和升级注意事项，不堆内部实现细节。

## 11. Agent 执行顺序

1. 先读本文件、`docs/ARCHITECTURE.md`、`docs/DEVLOG.md` 最后 2-3 节。
2. 看 `git status`，不要覆盖用户未提交的改动。
3. 涉及构建先跑一次 `assembleRelease -PtoriiCodeOnly`，确认基线。
4. 删除/重命名前用 `grep` 找全部引用，构建后再查一次。
5. 涉及持久化时先写迁移，再改读写入口。
6. 改完至少跑 release 构建；涉及资源再跑 lint。
7. 不要擅自改签名、包名、`applicationId`、CI 密钥或用户数据。