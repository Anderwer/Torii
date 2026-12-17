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
    `data/pack/script.cpz` → CMVS；`UK2.CFG` → UK2；`system.ini`+`.pfs` → Artemis；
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

### 区域设置与启动路径（locale 兼容）

- 旧 Windows 游戏用 ANSI 代码页（ACP）访问路径/脚本：日文原版需要 CP932（`ja_JP.UTF-8`），
  汉化补丁需要 GBK（`zh_CN.UTF-8`）。`ToriiEnginePolicy.localeForGame` 按 exe 名
  （`-chs/_chs/chs/汉化/中文/zhcn`）、`patch.chs`、目录名和 PE 简体字标记判断是否汉化版，
  否则按日文；也可用 `/sdcard/torii_locale.txt` 首行临时强制指定 locale（调试开关）。
- 仅改 locale 无法覆盖所有情况：中文路径里的简体字（如「蓝」）在 CP932 下会被 Wine 的 ANSI
  命令线转换成 `?`（WinHandler 报「ファイルが見つかりません」）。`ToriiLaunchAlias` 在
  路径或 exe 名超出当前 locale 代码页时，在 `C:\Galgame\.torii_run\<hash>` 建指向真实
  目录的 ASCII 符号链接，并用 ASCII 文件名的 exe 符号链接启动；WinHandler 看到的整条命令行
  都是 ASCII，与 locale 无关。能正常编码路径的普通游戏不创建别名，行为不变。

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
- 参考 Winlator 社区配置、Lutris installer scripts、Proton per-game fixes、
  Wine AppDB 的组织方式。

## 已知边界
- 内核级 DRM（StarForce/SecuROM）、反作弊、硬依赖特定硬件的游戏不在覆盖范围。
