# Torii

> 鸟居 —— 跨过那道门，PC 上的 Galgame 就在手机上。
>
> A one-tap Galgame launcher for Android, built on Wine + Box64.

Torii 是 [Winlator](https://github.com/brunodev85/winlator)（中文版 [winlator-cn](https://github.com/hostei33/winlator-cn)）的 Android 原生分支，
把「导入一个 PC 游戏目录 → 点一下就能玩」做成整条链路，界面复刻自 [Tyranor Next](https://github.com/tyranor/tyranor-next) 的 Compose 前端。

## 它解决什么

Winlator 很强，但它默认假设你会自己配容器、装组件、调图形驱动。
Torii 把这套东西收进后台：**用户不需要知道 Wine、Box64、容器、驱动任何一个词**。

- **零配置启动** —— 首次创建容器自动选 `turnip,gladio` 图形驱动、绑定 CPU 4-7 核、锁 720p，实测 62 fps
- **导入即用** —— 选一个游戏文件夹（SAF 目录），自动挑启动程序（`startup.exe` 优先），拷进内置 C 盘、改写 `.desktop`、补权限
- **一个引擎** —— 只有 PC（Windows exe）引擎，界面上所有跟别的引擎相关的字段全部删干净
- **可导出** —— 游戏目录能整套导出回手机存储

## 界面

- 游戏库：瀑布 / 网格 / 列表 / 书架 四种卡片布局，点卡片升底操作抽屜，长按弹快捷菜单
- 统计：按游玩时长或占用空间排名，进度条 + 逐游戏明细
- 设置：深浅色、外观风格、主题色、圆角、卡片布局、封面来源
- 底部三栏导航：游戏库 / 统计 / 设置

## 封面获取

移植自 Tyranor 的 `core/cover`（12 个文件），三级兜底：

1. **本地发现** —— 游戏根目录里的 `cover.jpg` / `png` / `webp` / `jpeg` / `bmp` / `icon.png`
2. **在线刮削** —— VNDB（`api.vndb.org/kana/vn`）、Bangumi、Steam；按用户设定的来源顺序逐个尝试
3. **图标兜底** —— 从 `.ico` / `.exe` 里抠图标（System4 系）

另有手动路径：长按卡片 →「搜索封面」→ 选来源 → 搜关键词 → 点「使用」。

> Hikarinagi / NextMoe 两个来源需要账号授权，Torii 不做账号体系，这两个来源恒为「未登录」并被跳过。

## 构建

需要 JDK 17、Android SDK（`compileSdk 37`）、NDK `24.0.8215888`、CMake `3.22.1`。

```bash
./gradlew :app:assembleDebug
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`，ABI 只有 `arm64-v8a`。

发布版需要仓库根目录放 `torii-release.jks`（不进版本库）。没有这个文件时自动回落成 debug 签名，
CI 产物即为此种，可正常安装但签名不同。

```bash
./gradlew :app:assembleRelease
```

## 真机实测

- 干净安装 → 导入游戏 → 启动，全链路无人工干预（Android 12+，arm64）
- 图形驱动 `turnip,gladio` 是唯一正确组合；`vortek,zink` 会导致 rpcss/explorer 连锁失败

## 已知边界

- 只支持 arm64-v8a，x86 模拟器只能验界面不能跑 Wine
- 在线刮削依赖网络与各站限流；中文文件夹名在 VNDB 上命中率不高，Bangumi 更合适
- 统计页的占用是把 `C:\Galgame\<名字>` 整个目录遍历算出来的，大库首次进入会慢一拍

## 许可

本项目继承上游 Winlator 的许可（GPL-3.0）。界面部分移植自 Tyranor Next，其许可见上游仓库。
