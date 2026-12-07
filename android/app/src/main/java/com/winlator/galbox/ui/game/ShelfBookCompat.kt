package com.winlator.galbox.ui.game

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.galbox.core.game.model.ScanGame
import com.winlator.galbox.theme.SecondaryTextColor
import com.winlator.galbox.theme.TextColor


/** 书页里「关于 / 攻略 / 手记」那一整套数据读取在 Galbox 不存在，这里留一个空壳占位。 */
internal class ShelfBookReader

@Composable
internal fun rememberShelfBookReader(
    @Suppress("UNUSED_PARAMETER") game: ScanGame,
    @Suppress("UNUSED_PARAMETER") onGameBindingUpdated: (String, ScanGame) -> Unit,
): ShelfBookReader = remember(game.uri) { ShelfBookReader() }

@Composable
internal fun ShelfBookReaderDialogs(@Suppress("UNUSED_PARAMETER") reader: ShelfBookReader) = Unit

/** SystemNNN 那套「先选启动文件再启动」的等待态；Galbox 直接启动，不需要。 */
internal class SystemNnnSheetRequest {
    fun leave() = Unit
}

@Composable
internal fun rememberSystemNnnSheetRequest(
    @Suppress("UNUSED_PARAMETER") game: ScanGame,
): SystemNnnSheetRequest = remember(game.uri) { SystemNnnSheetRequest() }

/** 全屏截图查看器（Tyranor 书里的画廊）；Galbox 不做。 */
internal class ShelfScreenshotViewer {
    val hasImage: Boolean get() = false

    @Composable
    fun Overlay(@Suppress("UNUSED_PARAMETER") visible: (Any?) -> Boolean) = Unit
}

internal val LocalShelfScreenshotViewer = staticCompositionLocalOf<ShelfScreenshotViewer?> { null }

/** 书/操作抽屉作为宿主的口径（照抄 Tyranor `GameActionsHost`）。 */
internal interface GameActionsHost {
    fun interact(): Boolean
    val leaving: Boolean
    val presentsDetailsInLeaf: Boolean
    fun openDetail(destination: GameDetailDestination)
    fun onGameLaunched()
    fun close()
}

/**
 * 把「一个游戏的全部操作」算出来交给宿主。
 *
 * Tyranor 这里要拼启动文件、存档管理、在线补丁、引擎设置等一堆条目；Galbox 的游戏只有
 * 「启动」一个动作，其余管理项走书本的「管理」栏，所以这里只给启动项。
 */
@Composable
internal fun GameActions(
    @Suppress("UNUSED_PARAMETER") game: ScanGame,
    host: GameActionsHost,
    @Suppress("UNUSED_PARAMETER") systemNnnRequest: SystemNnnSheetRequest,
    @Suppress("UNUSED_PARAMETER") onGameUpdated: (ScanGame) -> Unit,
    @Suppress("UNUSED_PARAMETER") onGameCoverUpdated: (String?, ScanGame) -> Unit,
    @Suppress("UNUSED_PARAMETER") onGameLaunchFileUpdated: ((String, String?) -> Unit)?,
    @Suppress("UNUSED_PARAMETER") onGameBindingUpdated: (String, ScanGame) -> Unit,
    content: @Composable (GameActionsUi) -> Unit,
) {
    val ui = remember(game.uri) {
        GameActionsUi(
            launchFile = null,
            items = emptyList(),
            presentsDetailsInLeaf = true,
            launch = { host.onGameLaunched() },
            perform = { it.onClick() },
        )
    }
    content(ui)
}

/**
 * 书本左页的简介：Tyranor 的「关于」页读的是线上作品资料，Galbox 只有本地信息，
 * 所以列标题、启动文件和游玩时长即可。
 */
@Composable
internal fun GalboxShelfAboutTab(
    game: ScanGame,
    compact: Boolean,
    @Suppress("UNUSED_PARAMETER") enabled: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(if (compact) 18.dp else 26.dp),
    ) {
        Text(
            text = game.title,
            color = TextColor,
            fontSize = if (compact) 17.sp else 20.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        if (game.launchTarget.isNotBlank()) {
            LabeledLine("启动文件", game.launchTarget)
            Spacer(Modifier.height(10.dp))
        }
        game.metadataTitle?.takeIf { it.isNotBlank() }?.let {
            LabeledLine("原名", it)
            Spacer(Modifier.height(10.dp))
        }

    }
}

@Composable
private fun LabeledLine(label: String, value: String) {
    Column {
        Text(text = label, color = SecondaryTextColor, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(text = value, color = TextColor, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}