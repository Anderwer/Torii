# Torii

**跨过那道门，PC 上的 Galgame 就在手机上。**

Torii 是一个 Android 上的 Galgame 启动器：选一个游戏文件夹导入，点封面就开玩。
Wine、Box64、容器、图形驱动这些词，用户一个都不用碰。

![游戏库](docs/screenshots/library.png)

## 功能

**导入即玩**
- 选一个游戏目录（SAF 文件夹），自动判定启动程序（`startup.exe` 优先），拷进内置 C 盘、生成快捷方式、补文件权限
- 多个 exe 的游戏可以手动指定启动文件
- 游戏目录可整套导出回手机存储

**封面**
- 三级兜底：先找游戏目录里的 `cover.jpg` / `png` / `webp`，再按来源顺序在线刮削，最后从 `.ico` / `.exe` 抠图标
- 在线来源：VNDB / Bangumi / Steam / NextMoe，可排序、可开关、可只补缺封面的
- 手动路径：长按卡片 →「搜索封面」→ 选来源 → 搜关键词 → 点「使用」
- 也能从相册自定义封面（自动居中裁成 3:4）

**游戏库**
- 四种卡片布局：瀑布 / 网格 / 列表 / 书架
- 点卡片升底操作抽屜（档案卡 + 启动 + 启动文件 + 导出 + 重命名 + 移出）
- 长按弹快捷菜单
- 搜索、按游玩状态筛选、按添加时间 / 名称 / 时长排序

**统计**
- 游戏数、总占用、总时长三张汇总卡
- 逐游戏排名，按**时长**或**占用**切换，进度条以本列表最大值为满格
- 占用是真的把游戏目录遍历一遍算出来的

**设置**
- 深浅色（浅 / 深 / 跟随系统）、外观风格、主题色、应用圆角
- 卡片布局与每行卡片数
- 封面来源：只补缺失、VNDB 原图、来源顺序与启用
- 界面语言：简体中文 / 日本語 / English
- 应用更新：读 GitHub Releases，一键下载并覆盖安装（同一把签名，容器与存档都保留）

![统计](docs/screenshots/stats-time.png)

## 特点

- **零配置**：首次建容器自动选 `turnip,gladio` 图形驱动、绑 4-7 核、锁 720p，实测 62 fps，全链路无需人工干预
- **只有一个引擎**：只做 PC（Windows exe），界面上跟其它引擎相关的字段全部删干净，不摆没用选项
- **界面复刻 [Tyranor Next](https://github.com/tyranor/tyranor-next)**：底栏、操作抽屜、快捷菜单、封面搜索都是逐像素搬过来的 Compose 实现，不是自己画的近似版
- **封面系统与 Tyranor 同源**：并发下载去重、20MB 上限、按来源带 Referer/Cookie、原子写入、失败不覆盖已有封面
- **轻依赖**：只有 `arm64-v8a`，不背 x86 包袱

## 界面

| 封面搜索 | 添加游戏 | 设置 |
|---|---|---|
| ![cover](docs/screenshots/cover-search.png) | ![add](docs/screenshots/add-game.png) | ![settings](docs/screenshots/settings.png) |

---

上游：[Winlator](https://github.com/brunodev85/winlator) / [winlator-cn](https://github.com/hostei33/winlator-cn)；界面与封面管线移植自 [Tyranor Next](https://github.com/tyranor/tyranor-next)。
