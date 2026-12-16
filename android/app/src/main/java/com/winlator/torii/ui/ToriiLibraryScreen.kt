package com.winlator.torii.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.R
import com.winlator.torii.ToriiGame
import com.winlator.torii.ToriiWineManager
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.theme.DangerFill
import com.winlator.torii.theme.GlassBackground
import com.winlator.torii.theme.SecondaryTextColor
import com.winlator.torii.theme.TyranorNextTheme
import com.winlator.torii.ui.game.GameActionsSheet
import com.winlator.torii.ui.game.GameActionItem
import com.winlator.torii.ui.game.GameActionsUi
import com.winlator.torii.core.cover.CoverScrapeTaskManager
import com.winlator.torii.core.cover.CoverScraperService
import com.winlator.torii.ui.game.CoverSearchDialog
import com.winlator.torii.ui.game.CoverSourcePickerDialog
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.winlator.torii.core.game.GameDisplayNameStore
import com.winlator.torii.ui.game.GameQuickActionsDialog
import com.winlator.torii.ui.game.RenameGameDialog
import com.winlator.torii.ui.main.ToriiMainScreen
import com.winlator.torii.ui.game.GameLibraryContent
import com.winlator.torii.ui.game.ShelfBookStage

/**
 * 游戏库页面的界面状态。Java 侧的 [com.winlator.torii.ToriiHomeFragment] 负责导入 / 导出 /
 * 启动这些业务动作，只把结果写进这里，界面本身不碰业务。
 */
class ToriiLibraryHost {
    val games = mutableStateOf<List<ToriiGame>>(emptyList())
    val busy = mutableStateOf(false)
    val busyLabel = mutableStateOf<String?>(null)
    val busyProgress = mutableStateOf(0f)
}

/** 界面回调：全部由 Java 侧实现，Compose 只负责发起。 */
interface ToriiLibraryActions {
    fun launch(game: ToriiGame)
    fun importGame()
    fun pickLaunchExe(game: ToriiGame)
    fun pickWineVersion(game: ToriiGame)
    fun exportGame(game: ToriiGame)
    fun removeGame(game: ToriiGame)
    fun reloadLibrary()
    fun pickCover(game: ToriiGame)
    /** 选一个补丁文件夹 / zip，覆盖进这个游戏的容器目录。 */
    fun applyPatch(game: ToriiGame)
}

/** Java 侧入口：把 Compose 内容挂到 Fragment 的 ComposeView 上。 */
object ToriiLibraryBinder {
    @JvmStatic
    fun bind(view: ComposeView, host: ToriiLibraryHost, actions: ToriiLibraryActions) {
        view.setContent {
            ProvideNavigationEventDispatcher {
                TyranorNextTheme {
                    ToriiMainScreen(host, actions)
                }
            }
        }
    }
}

@Composable
fun ToriiLibraryScreen(host: ToriiLibraryHost, actions: ToriiLibraryActions) {
    val games by host.games
    val busy by host.busy
    val busyLabel by host.busyLabel
    val progress by host.busyProgress
    // 弹窗目标只记快捷方式路径，每次从最新列表解析：换封面 / 改名后列表会刷新，
    // 直接持有旧对象会一直显示旧封面。
    var menuPath by remember { mutableStateOf<String?>(null) }
    var sheetPath by remember { mutableStateOf<String?>(null) }
    // 重命名只改显示名：输入框就在 Compose 里，不再弹第二个系统样式的对话框
    var renamePath by remember { mutableStateOf<String?>(null) }
    // 封面搜索：先选来源，再搜关键词挑封面
    var coverSearchPath by remember { mutableStateOf<String?>(null) }
    var coverSearchSource by remember { mutableStateOf<String?>(null) }
    var coverBinding by remember { mutableStateOf(false) }
    var coverBindError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val context = LocalContext.current
    // 书架只认 ScanGame，转换一次即可（游戏列表变化时重建）
    val scanGames = remember(games, context) {
        games.mapNotNull { runCatching { it.toScanGame(context) }.getOrNull() }
    }
    val scrapeState by CoverScrapeTaskManager.state.collectAsStateWithLifecycle()
    // 批量刮削结束后重新读库：封面文件路径变了，界面要靠新对象才能刷新
    LaunchedEffect(scrapeState.running, scrapeState.eventId) {
        if (!scrapeState.running && scrapeState.eventId != 0L) actions.reloadLibrary()
    }
    val shelfBook = remember { ShelfBookStage() }

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars),
        ) {
            Box(Modifier.weight(1f)) {
                GameLibraryContent(
                    modifier = Modifier.fillMaxSize(),
                    games = scanGames,
                    loaded = !busy,
                    scanning = busy,
                    scrapingCovers = scrapeState.running,
                    dirPickerLaunch = actions::importGame,
                    syncMissingCovers = { CoverScrapeTaskManager.start(context, scanGames) },
                    refreshGames = actions::reloadLibrary,
                    onGameClick = { scan ->
                        // 与 Tyranor 一致：点卡片升起底部操作抽屉，不直接启动
                        games.firstOrNull { it.shortcutPath() == scan.uri }?.let { sheetPath = it.shortcutPath() }
                    },
                    onGameLongClick = { scan ->
                        games.firstOrNull { it.shortcutPath() == scan.uri }?.let { menuPath = it.shortcutPath() }
                    },
                    dbSearchQuery = "",
                    dbSearchHitUris = null,
                    confirmedEngineTypes = null,
                    onSearchQueryChanged = {},
                    onAddManualGame = { false },
                    onCoachAnchorChanged = { _, _ -> },
                    isActive = true,
                    shelfBook = shelfBook,
                )
            }

            if (busy) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(
                        text = busyLabel ?: stringResource(R.string.torii_busy),
                        color = SecondaryTextColor,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    sheetPath?.let { path -> games.firstOrNull { it.shortcutPath() == path } }?.let { game ->
        val scan = remember(game, context) { game.toScanGame(context) }
        val labelPickExe = stringResource(R.string.torii_pick_exe)
        val labelExport = stringResource(R.string.torii_export)
        val labelRename = stringResource(R.string.torii_rename)
        val labelRemove = stringResource(R.string.torii_remove)
        val labelCover = stringResource(R.string.torii_cover)
        val labelPatch = stringResource(R.string.torii_patch)
        val labelCompat = stringResource(R.string.torii_launch_env)
        val labelAuto = stringResource(R.string.torii_wine_auto_short)
        val ui = remember(game, labelPickExe, labelExport, labelRename, labelRemove, labelCover, labelPatch, labelCompat, labelAuto) {
            GameActionsUi(
                launchFile = GameActionItem(
                    key = "launchFile",
                    title = labelPickExe,
                    summary = game.exeRel(),
                    icon = R.drawable.ic_game,
                    onClick = { sheetPath = null; actions.pickLaunchExe(game) },
                ),
                items = listOf(
                    GameActionItem(
                        key = "compat",
                        title = labelCompat,
                        summary = game.engine.displayName + " · " +
                            (if (game.wineOverride.isEmpty()) labelAuto else ToriiWineManager.displayName(game.wineOverride)),
                        icon = R.drawable.ic_engine_item,
                        onClick = { sheetPath = null; actions.pickWineVersion(game) },
                    ),
                    GameActionItem(
                        key = "patch",
                        title = labelPatch,
                        icon = R.drawable.ic_engine_item,
                        onClick = { sheetPath = null; actions.applyPatch(game) },
                    ),
                    GameActionItem(
                        key = "export",
                        title = labelExport,
                        icon = R.drawable.ic_game_cover,
                        onClick = { sheetPath = null; actions.exportGame(game) },
                    ),
                    GameActionItem(
                        key = "rename",
                        title = labelRename,
                        icon = R.drawable.ic_engine_item,
                        onClick = { sheetPath = null; renamePath = game.shortcutPath() },
                    ),
                    GameActionItem(
                        key = "remove",
                        title = labelRemove,
                        icon = R.drawable.ic_notice_failure,
                        iconTint = DangerFill,
                        onClick = { sheetPath = null; actions.removeGame(game) },
                    ),
                ),
                presentsDetailsInLeaf = false,
                launch = { sheetPath = null; actions.launch(game) },
                perform = { it.onClick() },
            )
        }
        GameActionsSheet(
            game = scan,
            ui = ui,
            onDismiss = { sheetPath = null },
            onGameUpdated = {},
            onEngineSettings = { sheetPath = null },
        )
    }

    // 操作抽屉里的「重命名」：复用同一个 Compose 输入框
    renamePath?.let { path -> games.firstOrNull { it.shortcutPath() == path } }?.let { game ->
        RenameGameDialog(
            game = remember(game, context) { game.toScanGame(context) },
            onDismiss = { renamePath = null },
            onConfirm = { name ->
                renamePath = null
                GameDisplayNameStore.set(context, game.shortcutPath(), name)
                actions.reloadLibrary()
            },
        )
    }
    menuPath?.let { path -> games.firstOrNull { it.shortcutPath() == path } }?.let { game ->
        val scan = remember(game, context) { game.toScanGame(context) }
        GameQuickActionsDialog(
            game = scan,
            onDismiss = { menuPath = null },
            onLaunch = { actions.launch(game) },
            onPickCover = { actions.pickCover(game) },
            onSearchCover = {
                coverBindError = null
                coverSearchSource = null
                coverSearchPath = game.shortcutPath()
            },
            onPickExe = { actions.pickLaunchExe(game) },
            onExport = { actions.exportGame(game) },
            onRename = { name ->
                GameDisplayNameStore.set(context, game.shortcutPath(), name)
                actions.reloadLibrary()
            },
            onDelete = { actions.removeGame(game) },
        )
    }

    // 封面搜索：选来源 → 搜关键词 → 点选绑定。目标同样按路径从最新列表解析。
    val coverTarget = coverSearchPath?.let { p -> games.firstOrNull { it.shortcutPath() == p } }
    if (coverTarget != null) {
        val scan = remember(coverTarget, context) { coverTarget.toScanGame(context) }
        val source = coverSearchSource
        if (source == null) {
            CoverSourcePickerDialog(
                onDismiss = { coverSearchPath = null },
                onSelect = { coverSearchSource = it },
            )
        } else {
            CoverSearchDialog(
                game = scan,
                source = source,
                binding = coverBinding,
                bindError = coverBindError,
                onDismiss = {
                    if (!coverBinding) {
                        coverSearchPath = null
                        coverSearchSource = null
                        coverBindError = null
                    }
                },
                onBind = { candidate, beforeClose ->
                    coverBinding = true
                    coverBindError = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                CoverScraperService.bindCoverCandidate(context, scan, candidate)
                            }.getOrNull()
                        }
                        coverBinding = false
                        if (result != null) {
                            beforeClose()
                            coverSearchPath = null
                            coverSearchSource = null
                            actions.reloadLibrary()
                        } else {
                            coverBindError = context.getString(R.string.torii_cover_failed)
                        }
                    }
                },
            )
        }
    }
}

/**
 * Miuix 的 [top.yukonga.miuix.kmp.basic.SearchBar] 内部挂了 `NavigationBackHandler`，
 * 它要求组合树里存在 [LocalNavigationEventDispatcherOwner]。Tyranor 的宿主 Activity 自带这个 owner，
 * Torii 的宿主是老的 AppCompatActivity，所以在这里补一个最小的实现。
 */
private class ToriiNavigationEventDispatcherOwner : NavigationEventDispatcherOwner {
    override val navigationEventDispatcher = NavigationEventDispatcher()
}

@Composable
private fun ProvideNavigationEventDispatcher(content: @Composable () -> Unit) {
    val owner = remember { ToriiNavigationEventDispatcherOwner() }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner, content = content)
}
