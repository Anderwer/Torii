# Torii

**PC 上的 Galgame，在手机上点开就玩。**

选一个游戏文件夹导入，点封面进游戏。容器、Wine、Box64、图形驱动，一个都不用碰。

![游戏库](docs/screenshots/library.jpg)

## 导入即玩

选目录，Torii 自动挑启动程序（`startup.exe` 优先）、拷进内置 C 盘、生成快捷方式、补权限。
多个 exe 的游戏可手动改，认错了也能随时换。

容器在第一次导入时自动建好：`turnip,gladio` 驱动、4-7 核绑核、1280×720、HUD 关闭，
全部按真机实测调过，没有一个需要用户填。

![添加游戏](docs/screenshots/add-game.jpg)

## 封面

三级兜底：先找游戏目录里的 `cover.jpg/png/webp`，再按来源顺序在线刮削，最后从 `.ico` / `.exe` 抠图标。

在线来源 VNDB / Bangumi / Steam / NextMoe，可排序、可只补缺封面的。
搜出来不满意可以手动搜关键词、换来源，或者直接从相册挑一张。

![封面搜索](docs/screenshots/cover-search.jpg)

## 运行时

游戏画面两侧的黑边做成快捷键条，只在黑边出现，全屏时自动隐藏：

**快进** · **历史↑** · **历史↓** ｜ **全屏** · **系统** · **右键** · **退出**

退出带确认，避免误触把没存档的进度关掉。
分辨率按游戏记住：第一次进场学一次窗口尺寸，之后这个游戏每次都铺满，不同游戏互不影响。

![运行时](docs/screenshots/runtime.jpg)

## 统计

游戏数、总占用、总时长；逐游戏按**时长**或**占用**排名。
占用是真的把目录遍历一遍算出来的，不是估算。

![统计](docs/screenshots/stats.jpg)

## 特点

- **零配置**：导入、开玩，中间没有任何设置页
- **只有一个引擎**：只做 PC（Windows exe），界面里不摆无关选项
- **界面与 [Tyranor Next](https://github.com/tyranor/tyranor-next) 同源**：底栏、操作抽屉、封面搜索都是逐像素的 Compose 实现
- **覆盖安装保数据**：同一把签名，升级不丢容器、存档、游戏库、时长记录
- **轻**：只有 `arm64-v8a`，更新包 16MB

## 安装

从 [Releases](https://github.com/Anderwer/Torii/releases/latest) 下最新的 `Torii-*-release.apk` 直接安装。
覆盖安装即可升级，容器与存档都保留。

首次启动会提示下载一次运行环境（约 208MB），之后不再需要。

## 致谢

上游：[Winlator](https://github.com/brunodev85/winlator) / [winlator-cn](https://github.com/hostei33/winlator-cn)；
界面与封面管线移植自 [Tyranor Next](https://github.com/tyranor/tyranor-next)。
