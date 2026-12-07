package com.winlator.torii.core.engine.runtime

import com.winlator.torii.core.game.model.ScanGame

/**
 * 第三方 APK 运行时的绑定信息。Tyranor 用它把「内置 SystemNNN 游戏」替换成实际运行时的
 * 包名 / 别名；Torii 的游戏一律是 Winlator 容器里的 PC exe，没有这层绑定，原样返回。
 */
object RuntimeModuleBindings {
    fun builtInSystemNnn(game: ScanGame): ScanGame = game
}
