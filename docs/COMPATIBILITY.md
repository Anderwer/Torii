# 兼容性路线（P0–P4）

目标：在 ARM64 Android 上尽可能覆盖市面上的 Galgame。核心思路不是「一个 Wine 吃下所有游戏」，
而是 **引擎识别 → 多运行时路由 → 每游戏兼容档案 → 诊断闭环**。这份文档记录当前落地的部分
与后续阶段。

## 现状（已落地）

### P1 引擎识别 + 兼容档案

- `ToriiEngineDetector`（`com.winlator.torii`）
  - 按游戏目录顶层特征识别引擎：`RIO.INI`+`WARC`(.war) → ShiinaRio；`system*.arc` 含
    `ipl._bp` 或 `BGI.hvl` → Ethornell/BGI；`Gameexe.dat|ini`+`Scene.pck` → Siglus；
    `SEEN.TXT` 头 `PACL` → AVG32 否则 RealLive；`System40.ini`/`AliceStart.ini` → System4；
    `.ald`/`System39.*` → System35；`spt/sys.spt` → SystemNNN；`.hcb`/`.bch` → FVP；
    `data/pack/script.cpz` → CMVS；`UK2.CFG` → UK2；`.pfs`（含 `system.ini` 或单独 `.pfs`）→ Artemis；
    `config/startup.xml`/`.cst`/`.hg3` → CatSystem2；`yscfg.dat`/`.ypf`/`.ymv` → YU-RIS；
    `.xp3`/`startup.tjs` → Kirikiri；`nscript.dat`/`.nsa` → ONScripter；`index.html`+`tyrano/`
    → Tyrano；`.rpa`/`game/script.rpy`/`renpy/` → Ren'Py；`.rgss*`/`rpg_core.js`/`rmmz_core.js`
    → RPG Maker；`globalData.vndata` → VN；`.pck` → Godot4；`.swf` → Ruffle；其余 → PC。
  - 识别结果缓存在 `.desktop` 的 `[Extra Data] toriiEngine=<EngineType>`；库加载时后台
    `backfill()` 给老条目补检测；登记新游戏时同步写入。
  - UI：`ToriiScanGame.toScanGame` 使用真实引擎（原来固定 PC），游戏卡片引擎名牌与筛选随之生效。
- `ToriiCompat`
  - `needsShiinaRioRegistry(engine)`、`needsBgiMovieNames(engine)`：启动前准备按引擎分流。
- 扩展字段：`toriiEngine`（识别缓存）。`writeShortcut` 重写 `.desktop` 时会保留已有扩展字段
  （此前换启动文件/封面会丢字段；旧的 `toriiWine` 字段仅保留不再读取）。
- 运行时统一使用内置 Wine 10（`WineInfo.MAIN_WINE_INFO`），不再区分 Wine 9/10、不再导入
  或选择额外 wine 包；容器里的旧 `wineVersion` 数据不影响启动。

### 内容/结构探测兼容规则

兼容规则优先依据文件内容/结构事实（`compat/ToriiPeFacts` 等），不按游戏名分支；精确文件名只作为
无法识别内容时的兼容回退，或待迁移的 legacy binary profile。

- **PE 事实（`compat/ToriiPeFacts`）**：解析 PE32/PE32+ 节表（大小写不敏感、trim 空字节）、
  位数、Themida 特征节（`.themida`/`.loadcon`/`.boot`，不误判 `.detour`/`.enigma1`）、
  文件末尾 4 字节魔数、`d3d9.dll` 的 `mscoree` 导入，以及 8KB 流式 SHA-256
  （512MB 上限，异常返回 null）。只读头/节表/尾部/小 DLL，异常返回 false/null。
- **BoxedApp 包装 exe（`ToriiGameDataCompat`）**：同目录存在 `GameData/System/config.txt` 且
  exe ≥32MB、末尾为 `CA FE BA BE` 时识别为 BoxedApp 包装，优先选体积最大的该 exe；旧精确文件名
  仅兼容回退。非 ASCII 名幂等建 `game22.exe` / `torii_game22.exe` ASCII 硬链接别名；配置三键
  （`BitBltMode=4`/`StartupBltDialog=0`/`StartupSizeCheckDialog=0`）对任意命中引擎修补并备份。
- **WillPlus/ensemble AdvHD 通用规则（`ToriiWillPlusCompat` + `ToriiGdiCodePageCompat`）**：读取 `Script.arc` 前 16KB 的
  Lua `ensemble` 常量与后续标题字符串，按标题字节在 CP932 下的半角假名比例判断 GBK 中文脚本
  （zh_CN）还是 CP932 日文脚本/外部 Hook 翻译（ja_JP）；按解析标题写入
  `Software\WillPlus\ensemble\<title>` 与 `Wow6432Node` 视图 26 项启动预设；无 MyHook 翻译时
  skipMovie（有 MyHook/dyChs 的小体积机翻保留 DirectShow 以播放 tiny 视频）；通过
  `torii_inject.exe` 注入通用 GDI 代码页 helper，把各模块 MB2WC 的 932/936 统一到进程 ACP；
  若进程加载 MyHook.dll 且同目录有 dyChs.json，helper 还会在 MyHook 的 SysAllocString 翻译入口
  直接读取 UTF-8 译文表并返回完整 Unicode BSTR，绕过 MyHook 按 CP_ACP/CP932 建表导致的 `?`；
  根目录 OP.dat/END_SHORT*.dat 等 MPEG-PS `.dat` 同样替换 tiny AVI 以避免快进到影片事件时空指针崩溃。
- **EVB 虚拟文件缺失 DLL（`ToriiEvbArchive`）**：除数据文件外，允许解出目标目录中不存在的
  `.dll`（如 MyHook.dll 等汉化 Hook DLL），绝不覆盖已有 DLL，仍跳过 `.exe`。
- **.NET SRL `d3d9.dll` 代理（`ToriiSrlCompat`）**：所有游戏通用检测根目录 `d3d9.dll` 是否
  PE 导入 `mscoree.dll`（`ToriiPeFacts.hasNetSrlProxy`），命中时幂等改名
  `d3d9.dll.torii_srl_off` 并追加 `mscoree=d`；普通 native d3d9 不处理。
- **ASF 视频 `.dat`（`ToriiArtemisMovieCompat`）**：扫描游戏根目录及启动 exe 所在目录的
  `movie/`，仅对文件头为 ASF magic `30 26 B2 75` 的 `.dat` 备份为 `*.torii_orig` 后替换
  tiny AVI；不再按游戏/exe 名精确兜底。
- **Themida + .NET SRL rootfs PE 修复（`ToriiWinePeFixCompat`）**：启动 exe 为 Themida 特征节
  且游戏/启动目录存在 .NET SRL d3d9 代理（或已禁用备份）时，临时替换 rootfs tree 三文件，
  非目标启动恢复。
- **正式 BGI 1.0 补丁（`ToriiBgiCompat`）**：扫描最多两层 `.rar`，按通用路径关键词（补丁/备份/正式）
  与文件大小/mtime 排序，最终必须通过 `ToriiRar5Reader` 的三条目结构、大小与 CRC32 校验；不靠
  游戏名加分。确认正式 `BGI.chs.exe` 内容指纹（149,906,944B + CRC32 `3ed25132`）后，
  `ToriiCompatAssets.ensureBgiHook` 原子部署 patcher/helper 到游戏根，并把本次启动的 box64
  覆盖为随包 `0.4.2`；patcher 注入 helper 后把设备 GDI DC 的 `cp=932` 映射为 `936`，修复 GBK
  正文乱码；部署失败回退直接启动 `BGI.chs.exe`。
- **CATSYSTEM2 DirectShow 指纹规则（`ToriiGameCompat`）**：启动 exe 的流式 SHA-256 命中
  已验证的 CATSYSTEM2 汉化入口内容指纹（#111/#113 样本常量）时 `skipMovie`，不再按 exe
  文件名匹配。其余 `ToriiMajiroCompat`/`ToriiXmoeCompat`/`ToriiWindowConfig` 等历史适配器
  仍待逐步按内容事实迁移。
- **运行时自动回退（`ToriiCompatFallback`）**：以启动 exe 的内容指纹（`ToriiPeFacts.sha256`，
  不可用时退化为 `size+lastModified` 摘要）为 key，写入独立 SharedPreferences
  `torii_compat_fallback` 的整数级别（不改已有用户键）：0 正常；1 禁用 DirectShow
  （`skipMovie`）；2 追加 box64 解释器（`disableBox64Dynarec`）；3 追加 Wine rootfs
  PE 三文件修复（`wineRootfsPeFix`，并保留解释器）。`XServerDisplayActivity` 的
  `onStartupFailure` 与 guest 启动后 20 秒内非 0 退出会记录失败并加一级；用户主动退出、
  正常长时退出不记录；级别只升不降，到 3 后保持最高并日志提示。`ToriiGameCompat.prepare`
  末尾读取级别与精确规则取或叠加，输出 `ToriiCompatPlan` 计划日志。

### 区域设置与启动路径（locale 兼容）

- 所有 locale 环境统一由 `ToriiLocaleEnv` 写入 `LC_ALL`/`LANG`/`LC_CTYPE`/`LANGUAGE`，保证 Wine NLS、
  CRT 与 UI 语言一致。
- 汉化补丁识别除文件名/目录/补丁 DLL 标记外，PE 版本信息只要存在 `0804` StringTable 或任意版本字段
  含简体专用字即判为中文补丁；补丁标记文件检查大小写不敏感，覆盖 `patch.chs/patch_cn/x_startgamezh`
  与同名/常见 `_chs/_cn/_zh/_gbk` DLL。
- 字体层把 rootfs `/usr/share/fonts` 的 SimHei/SimSun/Microsoft YaHei/MingLiU/MS Gothic 等真实字体
  以 Wine `Z:\usr\share\fonts\...` 注册进 HKLM Fonts（支持 TTC 首个 face 与本地化 family 名），
  中文字体替换表优先映射到这些真实字体，减少 Android Noto CJK charset/回退差异。
- 旧 Windows 游戏用 ANSI 代码页（ACP）访问路径/脚本：日文原版需要 CP932（`ja_JP.UTF-8`），
  汉化补丁需要 GBK（`zh_CN.UTF-8`）。`ToriiEnginePolicy.localeForGame` 按 exe 名
  （`-chs/_chs/chs/_cn/-cn/汉化/中文/zhcn/_ai/gpt/gpt4o/claude/sonnet/deepseek`）、`patch.chs`、目录名（含汉化/中文/机翻/翻译）和 PE/文件名简体专用字标记判断是否汉化版；
  结构规则优先：CATSYSTEM2 仅当 exe 含 Themida 特征节且呈简体中文特征时才用 `zh_CN`（其它
  CATSYSTEM2 仍 `ja_JP`）；BoxedApp 包装（含 ASCII 别名）且呈中文特征时用 `zh_CN`；WillPlus
  保持 `ja_JP`。也可用 `/sdcard/torii_locale.txt` 首行临时强制指定 locale（调试开关）。
- 仅改 locale 无法覆盖所有情况：中文路径里的简体字（如「蓝」）在 CP932 下会被 Wine 的 ANSI
  命令线转换成 `?`（WinHandler 报「ファイルが見つかりません」）。`ToriiLaunchAlias` 仅在
  路径或 exe 名超出当前 locale 代码页时，在 `C:\Galgame\.torii_run\<hash>` 建指向真实
  目录的 ASCII 符号链接，并用 ASCII 文件名的 exe 符号链接启动；能正常编码的普通游戏保留原路径。
  BoxedApp 包装 exe（`isBoxedAppWrapper`，含兼容名 `isNearMoonWrapper`）额外强制 ASCII 目录别名
  + `game22.exe` 别名。

## 后续路线

### P2 常见失败自动修复
- 每引擎默认项数据化（先从代码表开始），覆盖 DirectShow 解码器匹配、字体/日文字体、
  安装痕迹、VC 运行库、窗口尺寸、`WINEDLLOVERRIDES`（老 dinput/ddraw）。
- 引擎专属的注册表种子（ShiinaRio 已有；RealLive/AVG32 等的安装键待补）。

### P3 高频引擎原生运行时
- 参考 [Tyranor Next](https://github.com/SIRENA-Core/Tyranor-Next#1) 的引擎表：Kirikiri、
  ONScripter、Artemis、Siglus、RealLive、AVG32、System35/4/SystemNNN、FVP、BGI/Ethornell
  等已有开源原生运行时（Kirikiroid2、ONScripter、siglus_rs、ethornell-rs、xsystem35/4、
  rfvp 等）。对高频引擎接原生运行时比修 Wine 更根本。
- 外置 APK 模块接入（如 ShiinaRio 的 OpenShiina）作为 Wine 兜底之外的路径。

### P4 社区配置库 + 诊断闭环
- 规则/配置可导入导出的数据文件；失败分类（缺 DLL、缺注册表、DirectShow、区域、
  加壳/modern wow64、图形后端）；每类对应修复规则；游戏 → 配置 → 回归样本的库。
- 在现有内容指纹自动回退层上扩展更多失败分类（缺 DLL、缺注册表、DirectShow、区域、
  加壳/modern wow64、图形后端等）与对应修复动作，继续不以游戏名作为规则键。
- 参考 Winlator 社区配置、Lutris installer scripts、Proton per-game fixes、
  Wine AppDB 的组织方式。

## 已知边界
- 内核级 DRM（StarForce/SecuROM）、反作弊、硬依赖特定硬件的游戏不在覆盖范围。
