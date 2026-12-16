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
  - UI：`ToriiScanGame.toScanGame` 使用真实引擎（原来固定 PC），书架引擎名牌与筛选随之生效。
- `ToriiCompat`
  - `preferLegacyWine(engine)`：老式 32 位引擎（ShiinaRio/BGI/RealLive/AVG32/Artemis/FVP/
    UK2/System*/ONS/Kirikiri/YU-RIS/CatSystem2）优先用已安装的旧版 wine（版本主号 < 10）。
  - `needsShiinaRioRegistry(engine)`、`needsBgiMovieNames(engine)`：启动前准备按引擎分流。
  - `resolveWineVersion(container, installedWineDir, engine, perGameWine)`：
    **单游戏指定 > 引擎推荐 > 容器默认**。
- 扩展字段：`toriiEngine`（识别缓存）、`toriiWine`（单游戏 wine 指定，空 = 自动）。
  `writeShortcut` 重写 `.desktop` 时会保留已有扩展字段（此前换启动文件/封面会丢字段）。

### P0 多 wine 版本

- `ToriiWineManager`
  - 投放目录：`/sdcard/Torii/wine/`，文件名 `wine-<x.y>.tzst` / `proton-<x.y>.tzst`
    （也接受 `.tar.zst`）。
  - 后台导入到容器的 `opt/installed-wine/<标识>/`；兼容包内布局：`bin/wine` 在根、
    `opt/wine/...` 整包、或套一层目录（递归找 `bin/wine` 或 `lib/wine` 的那一层）。
  - `listInstalledWines` / `displayName` 供「启动环境」选择器使用。
- 启动时 `XServerDisplayActivity` 按 `ToriiCompat.resolveWineVersion` 选 wine 并
  `rootFS.setWinePath()`；不改容器的持久 `wineVersion`，所以是**每游戏覆盖**，
  不会互相影响。
- UI：「启动环境」条目（游戏操作抽屉）显示 `引擎 · wine`，点开列「自动（按引擎推荐）」+ 内置
  wine + 已导入 wine。

## 测试材料

- `Winlator 7.1` APK 里的 `assets/imagefs.txz` → `/opt/wine` 是 **Wine 9.2，含 i386-unix**
  （传统 32 位路径）。Winlator 8/10/11 的 wine 已经是 new wow64（只有 i386-windows +
  x86_64-unix），所以拿 7.1 的 wine 打包成 `wine-9.2.tzst` 当「旧 wine」用。
- 投放 `/sdcard/Torii/wine/wine-9.2.tzst` 后回到 Torii 首页，后台会自动导入。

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
- 旧版 wine 不是所有包都带 i386-unix：选包时要看 `lib/wine/` 下是否有 `i386-unix`。
- 切 wine 只影响本次会话启动；不会迁移容器 prefix，也不改容器保存的 wineVersion。
