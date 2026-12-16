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
  ui/game                     游戏库、书架、封面、操作抽屉
  ui/common                   通用 Compose 组件与动效
  theme                       颜色、字体、形状、纸张主题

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

## 持久化与迁移

- 品牌统一为 `Torii`：包名 `com.winlator.torii`，类名 `Torii*`，资源键 `torii_*`。
- 旧 `galbox_*` 数据只保留在兼容读取代码里（偏好、快捷方式 extra、调试开关），新写入一律 `torii_*`。
- 签名别名 `galbox` 保持不变：改别名会改变证书身份，不是品牌迁移。
- 数据库/偏好升级必须一次性、幂等，不阻塞首帧。

## 质量闸门

- Release 构建：`cd android && .\build.ps1 :app:assembleRelease -PtoriiCodeOnly`
- 每次清理后跑 `:app:lintRelease`，只接受基线内的历史告警；新增 `UnusedResources` 必须清零。
- 新增 Kotlin/Java 文件超过 800 行时，先按职责拆分再合并。
- 动效/几何纯函数（`smoothstep`、`lerp`、书页/书架布局）只保留一份实现，放进 `ui/common/motion` 或 `ui/game` 的共享文件。
- 新资源必须被代码、布局或 Manifest 引用；不引用的资源直接删，不注释。

## 当前体量

| 项目 | 数值 |
|---|---:|
| Java/Kotlin 文件 | 453 |
| 源码行 | 85,294 |
| `res/` 文件 | 191 |
| release APK（code-only） | 16,409,230 B |

未接入的 Tyranor 书本 UI 已删除；live 书架视觉已按「几何 / 动效 / 绘制 / 交互」拆入
`ui/game/shelf/` 子包（`ShelfCatalogMotion` 1.2k、`ShelfSpineDraw` 1.0k 等），
重复的 `smoothstep` / `lerp` / `fract` 已收敛到 `ui/common/motion/MotionMath.kt`。

## 下一步

1. 继续把 `ui/game/shelf/` 中超过 800 行的文件（尤其 `ShelfCatalogMotion` 状态类）拆小并补纯函数单测。
2. 把 `XServerDisplayActivity` 的触摸、窗口监听、运行时启动拆成三个 handler。
3. 将 `core`、`torii` 抽成独立 Gradle module，用编译期依赖阻止反向引用。
4. 接入 CI：构建、Lint 基线、单元测试、APK 体积阈值。
