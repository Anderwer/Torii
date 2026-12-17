package com.winlator.torii.ui.game

import com.winlator.torii.ui.common.motion.BlurCrossfade
import com.winlator.torii.ui.common.motion.ExpandVisibility
import com.winlator.torii.ui.common.motion.ProvideEntrance
import com.winlator.torii.ui.common.motion.staggeredEntrance
import com.winlator.torii.ui.common.NoRippleButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.winlator.R
import androidx.compose.runtime.DisposableEffect
import com.winlator.torii.core.game.model.ScanGame
import com.winlator.torii.core.game.model.filterGames
import com.winlator.torii.core.game.model.GameSortKeys
import com.winlator.torii.core.game.model.sortGames
import com.winlator.torii.core.settings.AppSettingsStore
import com.winlator.torii.core.settings.GameCardColumnSettings
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.theme.PageSecondaryTextColor
import com.winlator.torii.ui.common.AppSearchField
import com.winlator.torii.ui.common.AppTopBar
import com.winlator.torii.ui.common.TopBarIcon
import com.winlator.torii.ui.common.CoachAnchor
import com.winlator.torii.ui.common.coachAnchor
import com.winlator.torii.ui.common.isWideScreen
import kotlinx.coroutines.isActive
import com.winlator.torii.ui.common.motion.breathing
import com.winlator.torii.ui.common.motion.shakeOnTrigger
import com.winlator.torii.ui.common.collectSettingAsState
import com.winlator.torii.ui.common.motion.DelayedProgress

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
    onSearchQueryChanged: (String) -> Unit,
    onAddManualGame: (ScanGame) -> Boolean,
    onCoachAnchorChanged: (Int, Rect) -> Unit,
    isActive: Boolean,
) {
    // 「添加游戏」分支流程：null=关闭；CHOICE=分支弹窗，PC/ANDROID=对应二级添加弹窗
    var query by rememberSaveable { mutableStateOf("") }
    // 动效：扫描 / 刮削在忙时再点被拒绝 → 图标抖一下（只改绘制图层）
    var scanRejects by remember { mutableIntStateOf(0) }
    var coverRejects by remember { mutableIntStateOf(0) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var showAddGame by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val conditionSelection = AppSettingsStore.gameConditions.collectSettingAsState().value
    val conditions = conditionSelection.conditions
    // 条件变化时重新创建滚动状态，避免 Lazy 布局按旧首卡键锚定到排序后的其它位置。
    val gridState = key(conditions) { rememberLazyGridState() }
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
        filterGames(searchedGames, conditions.playedFilter)
    }

    val scrapingCoversDescription = stringResource(R.string.game_scraping_covers_content_description)
    val wideScreen = isWideScreen()
    val columnSettings by AppSettingsStore.gameCardColumns.collectSettingAsState()
    val columns = columnSettings.forScreen(wideScreen)
    // 搜索栏仅在列表顶部显示：离开顶部立即收起，向上滚动过程中不提前展开，滚回顶部才重新出现。
    var searchBarVisible by remember { mutableStateOf(true) }
    val searchAndFilterVisible = searchBarVisible || (loaded && !scanning && filteredGames.isEmpty())
    LaunchedEffect(gridState) {
        searchBarVisible = true
        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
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
                        GameGrid(
                            games = filteredGames,
                            cardShape = AppComponentShape,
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

    if (showAddGame) {
        AddGameDialog(
            onDismiss = { showAddGame = false },
            onAddPc = { showAddGame = false; dirPickerLaunch() },
        )
    }

    if (showFilterSheet) {
        GameFilterSheet(
            sortMode = conditions.sortMode,
            playedFilter = conditions.playedFilter,
            searchQuery = query,
            cardColumns = columns,
            columnRange = GameCardColumnSettings.range(wideScreen),
            onSortChange = { AppSettingsStore.setGameSort(context, it) },
            onPlayedChange = { AppSettingsStore.setGameFilterPlayed(context, it) },
            onColumnsChange = { AppSettingsStore.setGameCardColumns(context, wideScreen, it) },
            onReset = { AppSettingsStore.resetGameConditions(context) },
            onDismiss = { showFilterSheet = false },
        )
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

