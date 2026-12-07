package com.winlator.galbox.ui.game

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.winlator.R
import com.winlator.galbox.core.game.model.ScanGame
import com.winlator.galbox.theme.AppComponentShape
import com.winlator.galbox.theme.CoverBadgeBackground
import com.winlator.galbox.theme.CoverBadgeText
import com.winlator.galbox.theme.DangerFill
import com.winlator.galbox.theme.OnDangerFill
import com.winlator.galbox.theme.TextColor
import com.winlator.galbox.theme.glassBorder
import com.winlator.galbox.ui.common.AppAlertDialog
import com.winlator.galbox.ui.common.AppDialogContentVerticalPadding
import com.winlator.galbox.ui.common.AppNavItem
import com.winlator.galbox.ui.common.AppSearchField
import com.winlator.galbox.ui.common.DialogTextButton
import com.winlator.galbox.ui.common.DialogTextButton
import com.winlator.galbox.ui.common.NoIndication
import com.winlator.galbox.ui.common.motion.PressSquishDefaults
import com.winlator.galbox.ui.common.motion.ProvideEntrance
import com.winlator.galbox.ui.common.motion.pressSquish

import com.winlator.galbox.ui.common.motion.shakeOnTrigger
import com.winlator.galbox.ui.common.motion.skipEntranceOnDrag
import com.winlator.galbox.ui.common.motion.staggeredEntrance


// 长按弹窗顶部超框封面的尺寸：封面从卡片上沿向上探出 Overhang，卡片内为封面预留剩余高度。
private val QuickActionCoverWidth = 100.dp
private val QuickActionCoverHeight = 132.dp
private val QuickActionCoverOverhang = 34.dp
private val QuickActionCoverTitleGap = 14.dp
private val QuickActionItemSpacing = 10.dp
// 封面在卡片内的可见高度去掉正文顶部内边距，即标题行最小高度（默认与封面底边对齐）。
private val QuickActionHeaderHeight =
    QuickActionCoverHeight - QuickActionCoverOverhang - AppDialogContentVerticalPadding

/**
 * 游戏卡片长按操作弹窗（移植自 Tyranor `ui/game/GameQuickActionsDialog.kt`）。
 *
 * 布局与原版一致：顶部是超出面板上沿的封面 + 右侧标题，中部为动作条目，底部为整行删除长按钮。
 * 条目按 Galbox 的实际能力改写：启动游戏 / 启动文件 / 导出到… / 重命名 / 移出游戏库。
 * 原版的「快捷启动」「添加桌面快捷方式」「修改封面」依赖 Tyranor 的启动器与封面服务，未保留；
 * 封面因此也去掉了右下角的“改封面”角标，不再可点击。
 */
@Composable
internal fun GameQuickActionsDialog(
    game: ScanGame,
    onDismiss: () -> Unit,
    onLaunch: () -> Unit,
    onPickCover: () -> Unit,
    onSearchCover: () -> Unit,
    onPickExe: () -> Unit,
    onExport: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var showRename by remember(game.uri) { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        dismissEnabled = !showRename,
        passTouchesDuringExit = true,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = QuickActionHeaderHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(QuickActionCoverWidth + QuickActionCoverTitleGap))
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        textScrollEnabled = true,
        text = {
            ProvideEntrance {
                Column(
                    modifier = Modifier.skipEntranceOnDrag(),
                    verticalArrangement = Arrangement.spacedBy(QuickActionItemSpacing),
                ) {
                    QuickActionItem(
                        modifier = Modifier.staggeredEntrance(0),
                        title = stringResource(R.string.galbox_launch),
                        leadingIcon = R.drawable.ic_home,
                        onClick = { onDismiss(); onLaunch() },
                    )
                    QuickActionItem(
                        modifier = Modifier.staggeredEntrance(1),
                        title = stringResource(R.string.galbox_search_cover),
                        leadingIcon = R.drawable.ic_sheet_search_cover,
                        onClick = { onDismiss(); onSearchCover() },
                    )
                    QuickActionItem(
                        modifier = Modifier.staggeredEntrance(2),
                        title = stringResource(R.string.galbox_pick_exe),
                        leadingIcon = R.drawable.ic_sheet_pc,
                        onClick = { onDismiss(); onPickExe() },
                    )
                    QuickActionItem(
                        modifier = Modifier.staggeredEntrance(2),
                        title = stringResource(R.string.galbox_export),
                        leadingIcon = R.drawable.ic_game_cover,
                        onClick = { onDismiss(); onExport() },
                    )
                    QuickActionItem(
                        modifier = Modifier.staggeredEntrance(3),
                        title = stringResource(R.string.galbox_rename),
                        leadingIcon = R.drawable.ic_sheet_rename,
                        onClick = { showRename = true },
                    )
                    QuickActionDeleteButton(modifier = Modifier.staggeredEntrance(4)) {
                        onDismiss()
                        onDelete()
                    }
                }
            }
        },
        confirmButton = {},
        showButtonRow = false,
        topOverhang = {
            QuickActionCover(game = game, modifier = Modifier, onClick = onPickCover)
        },
        topOverhangHeight = QuickActionCoverOverhang,
    )

    if (showRename) {
        RenameGameDialog(
            game = game,
            onDismiss = { showRename = false },
            onConfirm = { name ->
                showRename = false
                onDismiss()
                // 名字直接交给调用方落库：不再弹第二个（系统样式）的输入框
                onRename(name)
            },
        )
    }
}

/** 动作条目：沿用 [AppNavItem] 的图标 + 标题排版与动态底色。 */
@Composable
private fun QuickActionItem(
    title: String,
    leadingIcon: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    AppNavItem(
        modifier = modifier,
        title = title,
        leadingIcon = leadingIcon,
        leadingIconTint = MaterialTheme.colorScheme.primary,
        indication = null,
        onClick = onClick,
    )
}

/** 移出游戏库：整行纯色长按钮，尺寸对齐游戏操作抽屉底部的主操作长按钮。 */
@Composable
private fun QuickActionDeleteButton(modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .pressSquish()
            .fillMaxWidth()
            .clip(AppComponentShape)
            .background(DangerFill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_sheet_delete),
            contentDescription = null,
            colorFilter = ColorFilter.tint(OnDangerFill),
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(R.string.galbox_remove),
            style = MaterialTheme.typography.bodyMedium,
            color = OnDangerFill,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** 弹窗顶部超出卡片上沿的游戏封面。 */
@Composable
private fun QuickActionCover(game: ScanGame, modifier: Modifier, onClick: () -> Unit) {
    val coverBitmap by rememberCoverBitmap(game.coverUri)
    Box(
        modifier = modifier
            .size(width = QuickActionCoverWidth, height = QuickActionCoverHeight)
            .clip(AppComponentShape)
            .background(game.engine.coverColor())
            .glassBorder()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = coverBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = "Torii",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(24.dp)
                .clip(AppComponentShape)
                .background(CoverBadgeBackground),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_sheet_edit_cover),
                contentDescription = stringResource(R.string.galbox_cover),
                colorFilter = ColorFilter.tint(CoverBadgeText),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** 名称修改弹窗：输入框走统一 [AppSearchField]，键盘「完成」在内容有效时直接保存。 */
@Composable
internal fun RenameGameDialog(
    game: ScanGame,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by rememberSaveable(game.uri, game.title) { mutableStateOf(game.title) }
    val normalizedTitle = title.trim()
    val canConfirm = normalizedTitle.isNotEmpty() && normalizedTitle != game.title
    var invalidShake by remember { mutableIntStateOf(0) }
    val exitHandle = rememberGameDialogExitHandle()

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.galbox_rename), style = MaterialTheme.typography.titleMedium) },
        text = {
            CompositionLocalProvider(LocalIndication provides NoIndication) {
                AppSearchField(
                    query = title,
                    onQueryChange = { title = it },
                    onSearch = {
                        if (canConfirm) {
                            exitHandle.closeThen { onConfirm(normalizedTitle) }
                        } else {
                            invalidShake++
                        }
                    },
                    modifier = Modifier.shakeOnTrigger(invalidShake),
                    imeAction = ImeAction.Done,
                    leadingIcon = painterResource(R.drawable.ic_sheet_rename),
                    iconContentDescription = stringResource(R.string.galbox_rename),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            DialogTextButton(
                text = stringResource(R.string.galbox_ok),
                modifier = Modifier.gameDialogAction(4, confirmEnabled = canConfirm),
                enabled = canConfirm,
                onClick = { exitHandle.closeThen { onConfirm(normalizedTitle) } },
            )
        },
        dismissButton = {
            exitHandle.capture()
            DialogTextButton(
                onClick = onDismiss,
                text = stringResource(R.string.galbox_cancel),
                modifier = Modifier.gameDialogAction(3),
            )
        },
    )
}