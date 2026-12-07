package com.winlator.galbox.ui.game

import com.winlator.galbox.ui.common.motion.CoverSurface
import com.winlator.galbox.ui.common.motion.CoverReveal
import com.winlator.galbox.ui.common.motion.listItemMotion
import com.winlator.galbox.ui.common.motion.ListItemPlacement
import com.winlator.galbox.ui.common.motion.rememberCoverReveal
import com.winlator.galbox.ui.common.motion.rememberMotionSheetController
import com.winlator.galbox.ui.common.motion.BlurCrossfade
import com.winlator.galbox.ui.common.motion.BlurVisibility
import com.winlator.galbox.ui.common.privacy.DismissOnAppLockEffect
import com.winlator.galbox.ui.common.motion.ExpandVisibility
import com.winlator.galbox.ui.common.motion.dissolve
import com.winlator.galbox.ui.common.motion.dissolveTint
import com.winlator.galbox.ui.common.motion.dissolvingGames
import com.winlator.galbox.ui.common.motion.PressSquishDefaults
import com.winlator.galbox.ui.common.motion.ProvideEntrance
import com.winlator.galbox.ui.common.motion.skipEntranceOnDrag
import com.winlator.galbox.ui.common.motion.pressSquish
import com.winlator.galbox.ui.common.motion.staggeredEntrance
import com.winlator.galbox.ui.common.NoRippleButton
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredGridItemsIndexed
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.RadioButton
import com.winlator.R
import com.winlator.galbox.core.engine.EngineType
import com.winlator.galbox.core.engine.runtime.RuntimeModuleBindings
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.Saver
import com.winlator.galbox.core.game.model.GameTitleTags
import com.winlator.galbox.core.game.model.ScanGame
import com.winlator.galbox.core.game.model.filterGames
import com.winlator.galbox.core.game.model.GameSortKeys
import com.winlator.galbox.core.game.model.sortGames
import com.winlator.galbox.core.settings.AppSettingsStore
import com.winlator.galbox.core.settings.GameCardColumnSettings
import com.winlator.galbox.core.i18n.AppLocaleController
import com.winlator.galbox.theme.AppThemeColors
import com.winlator.galbox.theme.DialogItemSurface
import com.winlator.galbox.theme.GlassPanel
import com.winlator.galbox.theme.LocalAppDialogContent
import com.winlator.galbox.theme.MilkGlassPanelBackground
import com.winlator.galbox.theme.MiuixSettingsTheme
import com.winlator.galbox.theme.NavWhite
import com.winlator.galbox.theme.NavWhiteOverlay
import com.winlator.galbox.theme.PageSecondaryTextColor
import com.winlator.galbox.theme.PageTextColor
import com.winlator.galbox.theme.SecondaryTextColor
import com.winlator.galbox.theme.TextColor
import com.winlator.galbox.theme.glassBorder
import com.winlator.galbox.theme.AppComponentShape
import com.winlator.galbox.theme.gameCardShape
import com.winlator.galbox.theme.CoverBadgeText
import com.winlator.galbox.theme.CoverBadgeBackground
import com.winlator.galbox.ui.common.AppAlertDialog
import com.winlator.galbox.ui.common.AppBottomSheet
import com.winlator.galbox.ui.common.isTabletScreen
import com.winlator.galbox.ui.common.AppNavItem
import com.winlator.galbox.ui.common.AppSearchField
import com.winlator.galbox.ui.common.AppTopBar
import com.winlator.galbox.ui.common.DialogTextButton
import com.winlator.galbox.ui.common.NoIndication
import com.winlator.galbox.ui.common.AppDialogSpec
import com.winlator.galbox.ui.common.LocalAppDialogHost
import com.winlator.galbox.ui.common.dialogListFixedHeight
import com.winlator.galbox.ui.common.dialogListHeight
import com.winlator.galbox.ui.common.LocalDialogExit
import com.winlator.galbox.ui.common.SplitEndsActionRow
import com.winlator.galbox.ui.common.TopBarIcon
import com.winlator.galbox.ui.common.CoachAnchor
import com.winlator.galbox.ui.common.coachAnchor
import com.winlator.galbox.ui.common.glassNavBottomInset
import com.winlator.galbox.ui.common.isWideScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import com.winlator.galbox.ui.common.motion.rememberLastNonNull
import com.winlator.galbox.ui.common.motion.bounceOnChange
import com.winlator.galbox.ui.common.motion.breathing
import com.winlator.galbox.ui.common.motion.shakeOnTrigger
import com.winlator.galbox.ui.common.motion.shimmerSweep
import com.winlator.galbox.ui.common.motion.scrollJelly
import com.winlator.galbox.ui.common.motion.scrollJellyHost
import com.winlator.galbox.ui.common.motion.rememberScrollJellyState
import com.winlator.galbox.ui.common.motion.rememberEntranceState
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.winlator.galbox.ui.common.collectSettingAsState
import com.winlator.galbox.ui.common.notice.NoticeHost
import com.winlator.galbox.ui.common.notice.AppNotice
import com.winlator.galbox.ui.common.motion.DelayedProgress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameActionsSheet(
    game: ScanGame,
    onDismiss: () -> Unit,
    onGameUpdated: (ScanGame) -> Unit,
    onGameCoverUpdated: (String?, ScanGame) -> Unit = { _, updated -> onGameUpdated(updated) },
    onGameLaunchFileUpdated: ((String, String?) -> Unit)? = null,
    onGameBindingUpdated: (String, ScanGame) -> Unit = { _, updated -> onGameUpdated(updated) },
    onEngineSettings: () -> Unit,
    ui: GameActionsUi,
) {
    // 「增强」动效档由控制器接管抽屉的展开 / 收起 / 跟手下拉（见 ui/common/motion/SheetMotion.kt）
    val systemNnnRequest = rememberSystemNnnSheetRequest(game)
    val sheetMotion = rememberMotionSheetController()
    fun dismissSheet() {
        systemNnnRequest.leave()
        onDismiss()
    }
    val context = LocalContext.current
    val navigation = GameSheetNavigation(sheetMotion, LocalLifecycleOwner.current, context, game, ::dismissSheet, onEngineSettings)
    // 抽屉条目遵循页面灰底取色；白雾玻璃面板内改用与页面条目同亮度的面板条目色。
    val drawerItemSurface = when {
        AppThemeColors.isMilkGlass -> DialogItemSurface
        else -> NavWhite
    }
    // 档案卡里的封面与游戏列表用同一个圆角（游戏卡片单独圆角；关闭时跟随应用圆角）
    val cardCorners by AppSettingsStore.gameCardCorners.collectSettingAsState()
    val cardShape = gameCardShape(cardCorners.radiusDp.takeIf { cardCorners.enabled })
    run {
        AppBottomSheet(
            onDismissRequest = ::dismissSheet,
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
                            trailingText = action.trailingText,
                            leadingIcon = action.icon,
                            containerColor = drawerItemSurface,
                            verticalPadding = 17.dp,
                            showArrow = action.showArrow(ui.presentsDetailsInLeaf),
                            leadingIconTint = action.iconTint,
                            indication = null,
                            onClick = { ui.perform(action) },
                        )
                    }
                }
            }
        }
    }
}
