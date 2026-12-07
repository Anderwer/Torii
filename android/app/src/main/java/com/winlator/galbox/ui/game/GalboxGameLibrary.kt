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

/** 游戏页内容区的状态类别（仅用于状态切换动画）。 */
private enum class LibraryPane { Loading, Empty, NoMatch, Content }

@Composable
internal fun GameLibraryContent(
    modifier: Modifier,
    games: List<ScanGame>,
    loaded: Boolean,
    scanning: Boolean,
    scrapingCovers: Boolean,
    dirPickerLaunch: () -> Unit,
    syncMissingCovers: () -> Unit,
    refreshGames: () -> Unit,
    onGameClick: (ScanGame) -> Unit,
    onGameLongClick: (ScanGame) -> Unit,
    dbSearchQuery: String,
    dbSearchHitUris: Set<String>?,
    confirmedEngineTypes: Set<EngineType>?,
    onSearchQueryChanged: (String) -> Unit,
    onAddManualGame: (ScanGame) -> Boolean,
    onCoachAnchorChanged: (Int, Rect) -> Unit,
    isActive: Boolean,
    shelfBook: ShelfBookStage,
) {
    // 「添加游戏」分支流程：null=关闭；CHOICE=分支弹窗，PC/ANDROID=对应二级添加弹窗
    var query by rememberSaveable { mutableStateOf("") }
    // 动效：扫描 / 刮削在忙时再点被拒绝 → 图标抖一下（只改绘制图层）
    var scanRejects by remember { mutableIntStateOf(0) }
    var coverRejects by remember { mutableIntStateOf(0) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var showAddGame by rememberSaveable { mutableStateOf(false) }
    val shelfCatalog = remember { ShelfCatalogStage() }
    val context = LocalContext.current
    // 藏书阁开合会话：统一持有打开态、序号与权威锚点（退场期间登记重开，收尾或宿主重建后自动生效，见 ShelfCatalogSession）
    val catalogSession = rememberShelfCatalogSessionState()
    var catalogLayoutMode by rememberSaveable { mutableStateOf(ShelfCatalogLayoutMode.SPINES) }
    // 进入藏书阁前书架上显示的那一本：只有它带「选定」效果（之后书架因筛选换了页也不改）
    var catalogSelectedUri by rememberSaveable { mutableStateOf<String?>(null) }
    var catalogSelectedSequence by rememberSaveable { mutableStateOf(0L) }
    val focusManager = LocalFocusManager.current
    val conditionSelection = AppSettingsStore.gameConditions.collectSettingAsState().value
    val conditions = conditionSelection.conditions
    val shelfCurrentUri = remember(conditionSelection) { mutableStateOf(AppSettingsStore.gameShelfFocusUri(context)) }
    // 条件变化时重新创建滚动状态，避免 Lazy 布局按旧首卡键锚定到排序后的其它位置。
    val gridState = key(conditions) { rememberLazyStaggeredGridState() }
    val uniformGridState = key(conditions) { rememberLazyGridState() }
    val sortedGames = remember(games, conditions.sortMode) { sortGames(games, conditions.sortMode) }
    LaunchedEffect(query) { onSearchQueryChanged(query) }
    val hits = dbSearchHitUris.takeIf { dbSearchQuery == query }
    val searchedGames = remember(sortedGames, hits, query) {
        val term = query.trim()
        val titleKey = GameSortKeys.titleKey(term)
        when {
            term.isEmpty() -> sortedGames
            hits != null -> sortedGames.filter { it.uri in hits }
            // 等待 Room 时使用相同的标题键，避免两条路径匹配结果不同。
            else -> sortedGames.filter { it.title.contains(term) || GameSortKeys.titleKey(it.title).contains(titleKey) }
        }
    }
    val filteredGames = remember(searchedGames, conditions) {
        filterGames(searchedGames, conditions.engineFilter, conditions.playedFilter)
    }
    val pendingShelfUri = shelfCatalog.pendingFocusUri
    val pendingShelfToken = shelfCatalog.focusRequestToken
    LaunchedEffect(loaded, filteredGames, pendingShelfUri, pendingShelfToken) {
        if (loaded && pendingShelfUri != null && filteredGames.none { it.uri == pendingShelfUri }) {
            shelfCatalog.clearPendingFocus(pendingShelfToken)
        }
    }
    val availableEngines = remember(games) { games.map { it.engine }.distinct().sortedBy { it.ordinal } }
    val selectedEngine = conditions.engineFilter
    LaunchedEffect(loaded, scanning, confirmedEngineTypes, availableEngines, selectedEngine) {
        if (loaded && !scanning &&
            conditions.isEngineFilterMissing(availableEngines, confirmedEngineTypes) &&
            AppSettingsStore.gameConditions.value.conditions.engineFilter == selectedEngine
        ) {
            AppSettingsStore.setGameFilterEngine(context, AppSettingsStore.GAME_FILTER_ENGINE_ALL)
        }
    }

    val scrapingCoversDescription = stringResource(R.string.game_scraping_covers_content_description)
    val cardStyle by AppSettingsStore.gameCardStyleState.collectSettingAsState()
    val wideScreen = isWideScreen()
    val columnSettings by AppSettingsStore.gameCardColumns.collectSettingAsState()
    val columns = columnSettings.forScreen(wideScreen)
    LaunchedEffect(cardStyle, loaded, games.isEmpty()) {
        if (cardStyle != AppSettingsStore.GAME_CARD_STYLE_SHELF || (loaded && games.isEmpty())) {
            catalogSession.closeNow()
            shelfCatalog.reopenRequested = false
            shelfCatalog.release()
            shelfCatalog.clearPendingFocus()
        }
    }
    // 搜索栏仅在列表顶部显示：离开顶部立即收起，向上滚动过程中不提前展开，滚回顶部才重新出现。
    // 封面流与书架无纵向滚动，始终显示。
    var searchBarVisible by remember { mutableStateOf(true) }
    val searchAndFilterVisible = searchBarVisible || (loaded && !scanning && filteredGames.isEmpty())
    LaunchedEffect(cardStyle, gridState, uniformGridState) {
        searchBarVisible = true
        if (cardStyle == AppSettingsStore.GAME_CARD_STYLE_COVER_FLOW ||
            cardStyle == AppSettingsStore.GAME_CARD_STYLE_SHELF
        ) return@LaunchedEffect
        val positions = when (cardStyle) {
            AppSettingsStore.GAME_CARD_STYLE_GRID -> snapshotFlow {
                uniformGridState.firstVisibleItemIndex to uniformGridState.firstVisibleItemScrollOffset
            }
            else -> snapshotFlow {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            }
        }
        positions.collect { (index, offset) ->
            searchBarVisible = index == 0 && offset == 0
        }
    }

    Column(modifier.fillMaxSize()) {
        // ===== 顶部栏：统一 AppTopBar（标题居左 + 可折叠搜索行） =====
        AppTopBar(
            title = stringResource(R.string.game_title),
            underTitle = {
                // 搜索栏仅在列表顶部显示；离开顶部收起，滚回顶部才展开
                ExpandVisibility(searchAndFilterVisible, ordinaryExpandFade = true) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            // 筛选按钮固定在搜索栏右侧，并与顶栏刷新按钮右对齐。
                            .padding(start = 4.dp, end = 16.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .coachAnchor(isActive) {
                                    onCoachAnchorChanged(CoachAnchor.GAME_SEARCH, it)
                                },
                        ) {
                            AppSearchField(
                                query = query,
                                onQueryChange = { query = it },
                                iconContentDescription = stringResource(R.string.game_search_content_description),
                            )
                        }
                        GameFilterActionIcon(conditions.isActive) {
                            focusManager.clearFocus()
                            showFilterSheet = true
                        }
                    }
                }
            },
            trailing = {
                // 顶栏图标的页面入场由 TopBarIcon 自带（标题之后依次升起）；这里只保留引导锚点外壳
                Box(
                    Modifier.coachAnchor(isActive) {
                        onCoachAnchorChanged(CoachAnchor.GAME_ADD, it)
                    },
                ) {
                    TopBarIcon(
                        painterResource(R.drawable.ic_game_add),
                        stringResource(R.string.game_add_content_description),
                        MaterialTheme.colorScheme.primary,
                    ) { showAddGame = true }
                }
                // 批量刮削进度圈 <-> 刮削图标：模糊替换；引导锚点由稳定外壳报告。
                Box(
                    Modifier.coachAnchor(isActive) {
                        onCoachAnchorChanged(CoachAnchor.GAME_COVER, it)
                    },
                ) {
                    Box(Modifier.shakeOnTrigger(coverRejects, amplitude = 4.dp)) {
                        BlurCrossfade(scrapingCovers, contentAlignment = Alignment.Center) { scraping ->
                            if (scraping) {
                                Box(
                                    modifier = Modifier.padding(start = 2.dp).size(34.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp).semantics {
                                            contentDescription = scrapingCoversDescription
                                        },
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 2.dp,
                                    )
                                }
                            } else {
                                TopBarIcon(
                                    painterResource(R.drawable.ic_game_cover),
                                    stringResource(R.string.game_scrape_covers_content_description),
                                    MaterialTheme.colorScheme.primary,
                                ) {
                                    if (scanning) coverRejects++
                                    syncMissingCovers()
                                }
                            }
                        }
                    }
                }
                Box(
                    Modifier.coachAnchor(isActive) {
                        onCoachAnchorChanged(CoachAnchor.GAME_SCAN, it)
                    },
                ) {
                    // 扫描进行中：扫描图标缓缓呼吸；忙时再点被拒绝 → 抖一下
                    Box(
                        Modifier
                            .shakeOnTrigger(scanRejects, amplitude = 4.dp)
                            .breathing(scanning),
                    ) {
                    TopBarIcon(painterResource(R.drawable.ic_game_scan), stringResource(R.string.game_scan_content_description), MaterialTheme.colorScheme.primary) {
                        if (scanning || scrapingCovers) scanRejects++
                        refreshGames()
                    }
                    }
                }
            },
        )

        // ===== 内容区 =====
        Box(Modifier.fillMaxSize()) {
            // 加载中 / 空库 / 无匹配 / 列表 四种状态之间模糊替换
            val pane = when {
                scanning || !loaded -> LibraryPane.Loading
                games.isEmpty() -> LibraryPane.Empty
                filteredGames.isEmpty() -> LibraryPane.NoMatch
                else -> LibraryPane.Content
            }
            // 退场列表仍参与绘制，但扫描/空态已接管页面时不得再打开卡片或启动游戏。
            val contentInteractive by rememberUpdatedState(pane == LibraryPane.Content)
            BlurCrossfade(pane, modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { current ->
                when (current) {
                    LibraryPane.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        DelayedProgress { CircularProgressIndicator() }
                    }
                    LibraryPane.Empty -> EmptyGameLibrary(
                        onAddFolder = { dirPickerLaunch() },
                        // 等空态的缩放入场结束后再测量，避免缓存动画中的控件位置。
                        isActive = isActive && pane == LibraryPane.Empty && !transition.isRunning,
                        onCoachAnchorChanged = { onCoachAnchorChanged(CoachAnchor.GAME_FOLDER, it) },
                    )
                    LibraryPane.NoMatch -> Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            stringResource(R.string.game_no_match),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PageSecondaryTextColor,
                        )
                        if (query.isNotBlank() || conditions.isActive) {
                            NoRippleButton(
                                text = stringResource(R.string.game_filter_reset),
                                onClick = {
                                    query = ""
                                    AppSettingsStore.resetGameConditions(context)
                                },
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                    LibraryPane.Content -> {
                        val corners by AppSettingsStore.gameCardCorners.collectSettingAsState()
                        val cardShape = gameCardShape(corners.radiusDp.takeIf { corners.enabled })
                        // 卡片风格切换（瀑布 / 网格 / 封面流 / 书架）：整体模糊替换（大面积内容自动不做模糊，只淡入淡出与缩放）
                        BlurCrossfade(cardStyle, modifier = Modifier.fillMaxSize()) { style ->
                        when (style) {
                            // 「列表」风格：封面流横向轮播
                            AppSettingsStore.GAME_CARD_STYLE_COVER_FLOW -> key(conditions) {
                                GameCoverFlow(
                                    games = filteredGames,
                                    cardShape = cardShape,
                                    onGameClick = { if (contentInteractive) onGameClick(it) },
                                    onGameLongClick = { if (contentInteractive) onGameLongClick(it) },
                                )
                            }
                            // 「书架」风格：游戏盒立在搁板上，居中正面、两侧露书脊；长按进入藏书阁全景检索筛选
                            AppSettingsStore.GAME_CARD_STYLE_SHELF -> key(conditionSelection) {
                                GameShelf(
                                    games = filteredGames,
                                    isInteractive = { contentInteractive && cardStyle == AppSettingsStore.GAME_CARD_STYLE_SHELF },
                                    onGameClick = { if (contentInteractive) onGameClick(it) },
                                    onGameLongClick = { target ->
                                        if (contentInteractive && games.isNotEmpty()) {
                                            focusManager.clearFocus()
                                            // 旧藏书阁还在退场收尾时返回 false：已登记，由旧覆盖层交付收尾（onDismiss）后接着重开。
                                            // 收尾可能正挂着等这根手指抬起（见 dismissWhenShelfReleased）：长按已经成立，不用再等，立刻交付
                                            if (catalogSession.requestOpen(target.uri)) {
                                                catalogSelectedUri = shelfCurrentUri.value ?: target.uri
                                                catalogSelectedSequence = catalogSession.openSequence
                                            } else {
                                                shelfCatalog.reopenRequested = true
                                                shelfCatalog.flushDeferredDismiss()
                                            }
                                        }
                                    },
                                    book = shelfBook,
                                    catalog = shelfCatalog,
                                    initialUri = { shelfCurrentUri.value },
                                    onCurrentGameChanged = { shelfCurrentUri.value = it.uri },
                                    onSettledGameChanged = { uri ->
                                        AppSettingsStore.setGameShelfFocusUri(context, uri, conditionSelection)
                                    },
                                )
                            }
                            // 「网格」风格：恢复瀑布流之前的等高网格
                            AppSettingsStore.GAME_CARD_STYLE_GRID -> UniformGameGrid(
                                games = filteredGames,
                                cardShape = cardShape,
                                columns = columns,
                                gridState = uniformGridState,
                                onGameClick = { if (contentInteractive) onGameClick(it) },
                                onGameLongClick = { if (contentInteractive) onGameLongClick(it) },
                            )
                            // 「瀑布」风格（默认）
                            else -> GameGrid(
                                games = filteredGames,
                                cardShape = cardShape,
                                columns = columns,
                                gridState = gridState,
                                onGameClick = { if (contentInteractive) onGameClick(it) },
                                onGameLongClick = { if (contentInteractive) onGameLongClick(it) },
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    if (showAddGame) {
        AddGameDialog(
            onDismiss = { showAddGame = false },
            onAddPc = { showAddGame = false; dirPickerLaunch() },
        )
    }

    if (showFilterSheet) {
        GameFilterSheet(
            sortMode = conditions.sortMode,
            engineFilter = selectedEngine,
            playedFilter = conditions.playedFilter,
            availableEngines = availableEngines,
            searchQuery = query,
            cardStyle = cardStyle,
            cardColumns = columns,
            columnRange = GameCardColumnSettings.range(wideScreen),
            onSortChange = { AppSettingsStore.setGameSort(context, it) },
            onEngineChange = { AppSettingsStore.setGameFilterEngine(context, it) },
            onPlayedChange = { AppSettingsStore.setGameFilterPlayed(context, it) },
            onCardStyleChange = { AppSettingsStore.setGameCardStyle(context, it) },
            onColumnsChange = { AppSettingsStore.setGameCardColumns(context, wideScreen, it) },
            onReset = { AppSettingsStore.resetGameConditions(context) },
            onDismiss = { showFilterSheet = false },
        )
    }

    if (catalogSession.isOpen && games.isNotEmpty() && cardStyle == AppSettingsStore.GAME_CARD_STYLE_SHELF) {
        // 打开序号当 key：退场期间再长按登记的重开，在旧覆盖层交付收尾或宿主重建后换成全新的实例（见 ShelfCatalogSession）
        val openSequence = catalogSession.openSequence
        val effectiveAnchorUri = catalogSession.anchorUri
        val effectiveSelectedUri = if (catalogSelectedSequence == openSequence) {
            catalogSelectedUri
        } else {
            shelfCurrentUri.value ?: effectiveAnchorUri
        }
        key(openSequence) {
            val anchorGame = remember(games, filteredGames, effectiveAnchorUri) {
                effectiveAnchorUri?.let { uri ->
                    filteredGames.firstOrNull { it.uri == uri } ?: games.firstOrNull { it.uri == uri }
                }
            }
            val focusUri = shelfCurrentUri.value
            val currentFocusGame = remember(filteredGames, focusUri, anchorGame) {
                focusUri?.let { uri -> filteredGames.firstOrNull { it.uri == uri } } ?: anchorGame
            }
            ShelfCatalogOverlay(
                allGames = games,
                filteredGames = filteredGames,
                anchorGame = anchorGame,
                currentFocusGame = currentFocusGame,
                selectedGame = remember(filteredGames, effectiveSelectedUri) {
                    effectiveSelectedUri?.let { uri -> filteredGames.firstOrNull { it.uri == uri } }
                },
                layoutMode = catalogLayoutMode,
                onLayoutModeChange = { catalogLayoutMode = it },
                stage = shelfCatalog,
                query = query,
                conditions = conditions,
                onQueryChange = { query = it },
                onOpenFilter = { showFilterSheet = true },
                onResetAll = {
                    query = ""
                    AppSettingsStore.resetGameConditions(context)
                },
                onPickGame = { picked ->
                    when {
                        filteredGames.none { it.uri == picked.uri } -> 0
                        scanning || !loaded -> {
                            shelfCurrentUri.value = picked.uri
                            AppSettingsStore.setGameShelfFocusUri(context, picked.uri, conditionSelection)
                            0
                        }
                        else -> shelfCatalog.requestFocus(picked.uri)
                    }
                },
                onDismiss = {
                    // 退场期间用户又长按了书架：收尾后立刻接着开新一轮，锚点与「选定」按此刻书架上的那一本重新取
                    catalogSession.dismiss(openSequence)?.let { reopenAnchorUri ->
                        catalogSelectedUri = shelfCurrentUri.value ?: reopenAnchorUri
                        catalogSelectedSequence = catalogSession.openSequence
                    }
                    shelfCatalog.reopenRequested = false
                },
            )
        }
    }
}

@Composable
private fun EmptyGameLibrary(
    onAddFolder: () -> Unit,
    isActive: Boolean,
    onCoachAnchorChanged: (Rect) -> Unit,
) {
    DisposableEffect(isActive) {
        onDispose { onCoachAnchorChanged(Rect.Zero) }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // 空态每次出现都自带一轮入场：标题 → 说明 → 主按钮依次升起（主按钮行程更长，作为落点）
        ProvideEntrance {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.game_empty_title),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.staggeredEntrance(0, distance = 12.dp, stepMillis = 55L),
                )
                Text(
                    stringResource(R.string.game_empty_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PageSecondaryTextColor,
                    modifier = Modifier.staggeredEntrance(1, distance = 12.dp, stepMillis = 55L).padding(top = 8.dp),
                )
                NoRippleButton(
                    text = stringResource(R.string.game_add_folder),
                    onClick = onAddFolder,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .coachAnchor(isActive, onCoachAnchorChanged)
                        .staggeredEntrance(2, distance = 20.dp, stepMillis = 55L),
                )
            }
        }
    }
}

