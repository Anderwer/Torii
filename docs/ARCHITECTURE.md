# Torii 架构

开发前先读根目录 [AGENTS.md](../AGENTS.md)（工程约束、构建与发版流程）。

Torii 是「Android 上的 Galgame 启动器」：上层是 Compose 游戏库，下层是 Wine / XServer 运行时。
这份文档只约束代码边界，不描述功能清单（功能见 README，变更见 DEVLOG）。

## 分层

```
入口层
  MainActivity                游戏库 / 文件管理器
  XServerDisplayActivity      Wine 会话、触摸、侧边快捷键条
  ExternalLaunchActivity      winlator:// 外部启动

功能层  com.winlator.torii
  core/game                   扫描、过滤、排序、游玩时长
  core/cover                  封面来源、抓取、缓存
  core/settings               偏好、主题、存储边界
  ui/game                     游戏库（等高网格）、封面、操作抽屉
  ui/common                   通用 Compose 组件与动效
  theme                       颜色、字体、形状

运行时层  com.winlator.core / container / xserver / win32 / winhandler / xenvironment
  Container                  容器配置与文件系统
  XServer / GLRenderer        X11 协议与渲染
  GuestProgramLauncher        box64 + wine 进程
  RootFSInstaller             运行环境安装

平台层
  widget                      触摸板 V4、View 组件
```

## 依赖方向

1. `ui` 只能依赖 `torii/core` 与通用 `theme`，不直接依赖 `xserver` 内部类。
2. `torii/core` 不依赖任何 Android `View`、Fragment 或 `XServerDisplayActivity`。
3. `core` / `xserver` 不反向依赖 `torii.ui`；启动器只通过 Intent 与会话 Activity 交互。
4. 唯一允许跨层的是入口 Activity：它负责把用户动作翻译成运行时调用。
5. 新增跨包调用前先确认方向；反向依赖一律通过接口或 Intent 解耦。

## 面向用户的兼容架构

兼容逻辑面向所有玩家，规则只依据**文件内容/结构事实**，不按游戏标题、编号或个别 exe 名
做硬匹配；已验证样本只用于回归验证（如 #94/#109/#110/#112/#113/#120），不成为新分支条件。

1. **事实探测层（content facts）**
   - `compat/ToriiPeFacts`：只读 PE DOS/PE 头、节表、尾部少量字节：`hasSection`、`is64Bit`、
     `isThemidaProtected`（只认 `.themida`/`.loadcon`/`.boot` 特征节，不误判
     `.detour`/`.enigma1`）、`footerMagic`/`hasBoxedAppFooter`（末尾 `CA FE BA BE`）、
     `hasNetSrlProxy`（`d3d9.dll` PE 导入 `mscoree`，16MB 上限）、`sha256`（8KB 流式
     SHA-256，512MB 上限，异常返回 null）；IO/解析异常一律返回 false/null。
   - 其它纯解析事实：ASF magic `30 26 B2 75`（`ToriiArtemisMovieCompat`）、RAR5 存储条目
     CRC32/大小（`compat/ToriiRar5Reader`）、EVB/aPLib/XP3（`compat/ToriiEvbArchive`/
     `ToriiAplib`/`ToriiXp3Transformer`）、`GameData/System/config.txt` UTF-16LE 键、
     字体/注册表/补丁文件结构等。
2. **引擎适配层**
   - `ToriiEngineDetector` 识别引擎并缓存 `toriiEngine`；`ToriiEnginePolicy` 按引擎 + 文件内容
     决定 locale 等纯策略；`ToriiGameCompat` 编排各适配器，各 `Torii*Compat` 只处理自己的
     引擎/格式事实。
3. **规则/动作层**
   - 结构规则：CATSYSTEM2 + Themida 节 + 简体中文特征 → `zh_CN` 与 box64 解释器；BoxedApp
     包装 exe（32MB+ + config + 尾部魔数）优先并建 ASCII 别名；.NET SRL `d3d9.dll` 代理禁用；
     ASF `.dat` 换 tiny AVI；Themida + .NET SRL 目录才临时替换 rootfs tree PE。
   - 精确 hash/格式规则只保留在无法从通用结构推导的二进制补丁（如正式 BGI 1.0 三文件
     RAR5 大小/CRC）。CATSYSTEM2 DirectShow 异常（#111/#113 样本）按启动 exe 的内容
     SHA-256 常量命中，不再按 exe 文件名匹配。
4. **运行时回退层（已实现）**
   - `ToriiCompatFallback`：以启动 exe 的内容指纹为 key（`ToriiPeFacts.sha256`，不可用时
     退化为 `size+lastModified` 摘要），只写独立 SharedPreferences `torii_compat_fallback`
     的整数级别，不依赖游戏名/目录名，不改已有用户偏好键，读取在启动准备阶段完成、不阻塞首帧。
   - 级别：0 正常；1 禁用 DirectShow（`skipMovie`）；2 追加 box64 解释器
     （`disableBox64Dynarec`）；3 追加 Wine rootfs PE 三文件修复（`wineRootfsPeFix`，并保留
     解释器）。级别只升不降，达到 3 后保持最高级别并日志提示，避免反复崩溃。
   - 失败记录点：`XServerDisplayActivity.onStartupFailure` 记录启动失败；guest 终止回调在
     会话启动后 20 秒内非 0 退出时记录早退失败（用户主动退出、正常长时退出不记录）。
     `ToriiGameCompat.prepare` 末尾读取级别并把动作与已有精确规则取或叠加进 `Result`。
   - 成功后保持当前保守级别，不自动降级。
5. **诊断与计划日志**
   - 兼容动作输出通用可检索日志（如 `boxedapp wrapper=...`、`deployed ... from ...`、
     `rootfs wine PE fix enabled for ...`、`locale=... engine=...`），便于按事实而非游戏名定位规则命中。
   - 每次启动输出 `ToriiCompatPlan` 标签的 `ToriiFallback: level=... key=...` 计划日志，
     失败记录输出 `ToriiFallback: failure key=... level a->b reason=...`。

## 持久化与迁移

- 品牌统一为 `Torii`：包名 `com.winlator.torii`，类名 `Torii*`，资源键 `torii_*`。
- 旧 `galbox_*` 数据只保留在兼容读取代码里（偏好、快捷方式 extra、调试开关），新写入一律 `torii_*`。
- 签名别名 `galbox` 保持不变：改别名会改变证书身份，不是品牌迁移。
- 数据库/偏好升级必须一次性、幂等，不阻塞首帧。

## 质量闸门

- Release 构建：`cd android && .\build.ps1 :app:assembleRelease -PtoriiCodeOnly`
- 每次清理后跑 `:app:lintRelease`，只接受基线内的历史告警；新增 `UnusedResources` 必须清零。
- 新增 Kotlin/Java 文件超过 800 行时，先按职责拆分再合并。
- 动效/几何纯函数（`smoothstep`、`lerp` 等）只保留一份实现，放进 `ui/common/motion` 或 `ui/game` 的共享文件。
- 新资源必须被代码、布局或 Manifest 引用；不引用的资源直接删，不注释。

## 当前体量

| 项目 | 数值 |
|---|---:|
| Java/Kotlin 文件 | 406 |
| 源码行 | 60,876 |
| `res/` 文件 | 178 |
| release APK（code-only） | ~24.0 MB |

启动前游戏兼容处理由 `torii/ToriiGameCompat` 编排（入口 Activity 负责调用一次兼容编排并同步 rootfs 兼容状态；
纯格式解析工具放在 `torii/compat/`，不依赖 Context/Container/View/XServer），按职责拆到：
- `ToriiFontSetup`（系统/游戏字体与别名；把 rootfs `/usr/share/fonts` 真实 Windows family 字体以 `Z:\usr\share\fonts\...` 显式注册进 HKLM Fonts，读取 TTC 首个 face 的本地化 family/full name，中文字体替换优先用真实 SimSun/SimHei/Microsoft YaHei）、`ToriiLocaleEnv`（统一写入 `LC_ALL`/`LANG`/`LC_CTYPE`/`LANGUAGE`）、`ToriiCompatAssets`（BGI.gdb / 代理检测 / 注入器部署）
- `ToriiMinoriCompat`（genesis 注册表与 exe 补丁）、`ToriiSiglusCompat`（补丁合并与注入包装器）
- `ToriiEnigmaCompat`（对外入口）与 `compat/ToriiEvbArchive`、`compat/ToriiAplib`（EVB 虚拟文件提取、允许补出磁盘缺失的 `.dll` 但不覆盖已有 DLL、根目录独立 EVB `update.pck` 覆盖解包/改名、aPLib 解压）
- `ToriiNekuraCompat`（Nekura_CHS.dll 已知补丁）、`ToriiAnimalxPanicCompat`（#47 松散虚拟文件部署）
- `ToriiGameDataCompat`（`GameData/System/config.txt` 引擎配置；按 32MB+ + 同目录 config + `ToriiPeFacts.hasBoxedAppFooter` 识别 BoxedApp 包装 exe，旧精确文件名仅回退，非 ASCII 名幂等建 `game22.exe`/`torii_game22.exe` ASCII 别名；`isNearMoonWrapper` 保留为兼容别名）
- `ToriiWillPlusCompat`（通用 WillPlus/ensemble AdvHD：从 `Script.arc` GameInfo 解析标题与 GBK/CP932 脚本语言，决定 zh_CN/ja_JP、按标题幂等写入双视图启动注册表预设；无 MyHook 翻译时 skipMovie）、`ToriiGdiCodePageCompat`（通过 `torii_inject.exe` 注入 `compat/torii_gdi_cp.dll`，把各模块 MB2WC 的 932/936 统一到进程 ACP；进程存在 MyHook.dll/dyChs.json 时在 MyHook 的 SysAllocString 翻译入口直接按 UTF-8 译文表输出完整 Unicode BSTR，绕过其 CP932 有损词典）、`ToriiRegistryFile`（字节安全的 .reg 读写/修复）
- `ToriiKiriKiriSaveCompat`（KiriKiri savedata/system.dat 窗口缩放修复）
- `ToriiDc4Compat`（对外入口）与 `compat/ToriiXp3Transformer`（#49 patch.xp3 预变换与 version.dll 代理禁用）
- `ToriiBgiCompat`（对外入口）与 `compat/ToriiRar5Reader`（正式 1.0 RAR5 补丁存储解析、流式提取与旧 `BGI.sdb`/`BGI.kdb` 一次性备份；候选按通用路径关键词与大小/mtime 排序，必须通过三条目结构/CRC 校验；`isFormalChsExe` 以大小 149,906,944B + CRC32 `3ed25132` 内容指纹识别正式中文 exe）
- `ToriiCompatAssets.ensureBgiHook`（仅正式 1.0 `BGI.chs.exe` 指纹命中时以 `ToriiCompatIo` 原子部署 `compat/bgi_chs_patcher.exe` 与 `compat/bgi_chs_helper.dll` 到游戏根，幂等覆盖；patcher 写 p1/p2 并注入 helper，helper 进程内 flush 补丁并 IAT hook `gdi32` 的 `MultiByteToWideChar`，把设备 DC 的 `cp=932` 映射为 `936`，日志 `ToriiBgiHook:`；`ToriiGameCompat` 同时置 `box64VersionOverride=0.4.2` 并由 `XServerDisplayActivity` 本次启动覆盖、`GeneralComponents` 内置列表含 `0.4.2`；部署失败回退直接启动 `BGI.chs.exe`，不写偏好/注册表）
- `ToriiWinePeFixCompat`（结构规则：启动 exe 含 Themida 特征节且游戏目录/启动目录存在 .NET SRL d3d9 代理或已禁用备份时，启动前替换 rootfs tree `opt/wine/lib/wine/i386-windows` 的 32 位 PE builtins `user32.dll`/`xinput9_1_0.dll`/`win32u.dll` 为 `assets/runtimes/wine_fix_rootfs/` 固定三文件并备份原文件，非目标启动恢复原三文件）；不新增设置项或 UI 入口
- `ToriiSrlCompat`（通用 .NET SRLWrapper `d3d9.dll` 代理禁用：对所有游戏检测根目录大小写不敏感的 `d3d9.dll`，委托 `ToriiPeFacts.hasNetSrlProxy` 判断 PE 导入 `mscoree.dll`，命中时幂等改名 `d3d9.dll.torii_srl_off`（重名加序号）并追加 `mscoree=d`，普通 native `d3d9.dll` 不受影响；公开 `isNetSrlProxy`/`hasSrlProxy` 供结构规则复用）
- `ToriiArtemisMovieCompat`（通用 ASF/MPEG-PS 视频 `.dat` 替换：扫描 `movie/` 下的 ASF `.dat` 以及游戏根目录的 ASF `.dat` 和大体积 MPEG-PS `00 00 01 BA` `.dat`（如 OP.dat/END_SHORT*.dat），把原文件改名备份为 `*.torii_orig`（重名加序号）后幂等部署 `assets/compat/tiny_movie.avi` 1,692B tiny AVI，绕开设备 GStreamer/DirectShow 崩溃，普通非视频 `.dat` 不处理）
- `ToriiMovieCompat`（`/sdcard/torii_skip_movie` 视频改名与 BGI 8.3 影片名还原）、`ToriiScreenPolicy`（引擎固定桌面/默认分辨率/RIO.INI 分辨率策略）
- `ToriiMajiroCompat`、`ToriiXmoeCompat`、`ToriiWindowConfig` 等其余历史按 exe 名匹配的兼容适配器（后续按内容/结构事实迁移）
- `ToriiCompatFallback`（运行时自动回退层：内容指纹 key、level 0–3、失败记录与启动计划日志；独立偏好 `torii_compat_fallback`）
- `compat/ToriiPeFacts`（轻量 PE/文件内容事实探测与流式 SHA-256，不依赖游戏名）；`compat/ToriiCompatIo`（原子写/临时文件/唯一备份名/安全路径等公共工具）；解析器只做纯数据处理，不修改业务状态。

旧的瀑布流 / 封面流 / 书架布局、书页主题（BookPaper）、双指缩放、旧版导航/侧栏/悬浮按钮、
应用锁与隐私门、提示条、自定义背景、旧设置初始化等未接入功能已删除：游戏库只保留
`ui/game/GameGrid.kt` 的等高网格，全屏统一走侧栏按钮的合成层放大；`AppSettingsStore`
只保留当前 UI 实际读写的偏好；共享几何函数仍在 `ui/common/motion/MotionMath.kt`。

## 下一步

1. 把 `XServerDisplayActivity` 的触摸、窗口监听、运行时启动拆成三个 handler。
2. 将 `core`、`torii` 抽成独立 Gradle module，用编译期依赖阻止反向引用。
3. 接入 CI：构建、Lint 基线、单元测试、APK 体积阈值。
