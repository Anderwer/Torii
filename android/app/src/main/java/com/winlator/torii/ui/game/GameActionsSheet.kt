package com.winlator.torii.ui.game

import com.winlator.torii.ui.common.motion.rememberMotionSheetController
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.theme.AppThemeColors
import com.winlator.torii.theme.DialogItemSurface
import com.winlator.torii.theme.NavWhite
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.ui.common.AppBottomSheet
import com.winlator.torii.ui.common.AppNavItem
import com.winlator.torii.ui.common.motion.bounceOnChange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameActionsSheet(
    game: ScanGame,
    onDismiss: () -> Unit,
    ui: GameActionsUi,
) {
    // 「增强」动效档由控制器接管抽屉的展开 / 收起 / 跟手下拉（见 ui/common/motion/SheetMotion.kt）
    val sheetMotion = rememberMotionSheetController()
    // 抽屉条目遵循页面灰底取色；白雾玻璃面板内改用与页面条目同亮度的面板条目色。
    val drawerItemSurface = when {
        AppThemeColors.isMilkGlass -> DialogItemSurface
        else -> NavWhite
    }
    val cardShape = AppComponentShape
    AppBottomSheet(
            onDismissRequest = onDismiss,
            controller = sheetMotion,
        ) {
            GameSheetContent(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                onLaunch = ui.launch,
            ) {
                // 抽屉头部「档案卡」：游戏封面 + 引擎名牌、游戏名与三格数据（所有卡片风格与首页共用）
                item {
                    GameSheetHeader(game, cardShape, Modifier.gameSheetEntrance(0).padding(top = 4.dp))
                }
                ui.launchFile?.let { row ->
                    item {
                        AppNavItem(
                            title = row.title,
                            summary = row.summary,
                            // 启动文件选定后（摘要换成新文件名）整行轻弹一下作为落点反馈
                            modifier = Modifier
                                .gameSheetEntrance(2)
                                .bounceOnChange(game.launchFile ?: "", depth = 0.05f),
                            leadingIcon = row.icon,
                            containerColor = drawerItemSurface,
                            verticalPadding = 17.dp,
                            showArrow = false,
                            leadingIconTint = row.iconTint,
                            indication = null,
                            onClick = { ui.perform(row) },
                        )
                    }
                }
                ui.items.forEachIndexed { index, action ->
                    item(key = "drawer_row:" + action.key, contentType = "drawer_action") {
                        AppNavItem(
                            title = action.title,
                            summary = action.summary,
                            modifier = Modifier.gameSheetEntrance(3 + index),
                            leadingIcon = action.icon,
                            containerColor = drawerItemSurface,
                            verticalPadding = 17.dp,
                            showArrow = false,
                            leadingIconTint = action.iconTint,
                            indication = null,
                            onClick = { ui.perform(action) },
                        )
                    }
                }
            }
        }
}
