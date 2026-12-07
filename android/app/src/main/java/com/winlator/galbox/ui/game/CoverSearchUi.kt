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
import com.winlator.galbox.core.cover.CoverErrorCode
import com.winlator.galbox.core.cover.CoverImageCache
import com.winlator.galbox.core.cover.CoverScrapeTaskManager
import com.winlator.galbox.core.cover.CoverSearchCandidate
import com.winlator.galbox.core.cover.CoverSearchResult
import com.winlator.galbox.core.cover.CoverScraperService
import com.winlator.galbox.core.cover.decodeCoverSearchCandidate
import com.winlator.galbox.core.cover.encodeCoverSearchCandidate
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
import com.winlator.galbox.core.cover.stableKey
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
import com.winlator.galbox.ui.cover.coverErrorMessage
import com.winlator.galbox.ui.cover.coverSourceTitle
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
import com.winlator.galbox.core.auth.HikarinagiAuthStatus
import com.winlator.galbox.core.auth.HikarinagiAuthStore

@Composable
internal fun CoverSourcePickerDialog(
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val authVersion by HikarinagiAuthStore.statusVersion.collectAsStateWithLifecycle()
    val scraperSettingsVersion by AppSettingsStore.coverScraperSettingsVersion.collectSettingAsState()
    val sources = remember(scraperSettingsVersion) {
        AppSettingsStore.getCoverScraperSourceOrder(context)
    }
    val authStatus by produceState<HikarinagiAuthStatus?>(initialValue = null, authVersion) {
        value = withContext(Dispatchers.IO) { HikarinagiAuthStore.getStatus(context) }
    }
    // 等首次 IO 读取 Hikarinagi 授权态就绪再打开弹窗，避免首帧短暂置灰闪烁
    // Galbox 没有账号体系，授权态恒为「未登录」；这里不再等 IO 读完才绘制，
    // 直接用默认值，避免首帧 return 导致弹窗永远不出现。
    val loadedAuth = authStatus ?: HikarinagiAuthStatus()

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_select_cover_source), style = MaterialTheme.typography.titleMedium) },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().dialogListHeight(320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                lazyItemsIndexed(
                    sources,
                    key = { _, source -> source },
                    contentType = { _, _ -> "cover_source" },
                ) { index, source ->
                    val enabled = AppSettingsStore.isCoverScraperSourceEnabled(context, source)
                    val needsHikarinagiLogin = source == AppSettingsStore.COVER_SOURCE_HIKARINAGI &&
                        (!loadedAuth.authorized || loadedAuth.needsReauth)
                    val selectable = enabled && !needsHikarinagiLogin
                    AppNavItem(
                        title = coverSourceTitle(source),
                        summary = coverSourcePickerSummary(source, enabled, needsHikarinagiLogin),
                        // 来源条目在弹窗正文块内再逐条错峰升起（行程短于正文块，避免叠加过猛）
                        modifier = Modifier.staggeredEntrance(1 + index, distance = 8.dp, stepMillis = 45L),
                        onClick = if (selectable) ({ onSelect(source) }) else null,
                        leadingIcon = R.drawable.ic_cover_source,
                        // 弹窗条目自足禁用按压反馈（AGENTS.md 弹窗点击反馈统一规范）
                        indication = null,
                    )
                }
            }
        },
        confirmButton = { DialogTextButton(text = stringResource(R.string.common_cancel), onClick = onDismiss) },
    )
}

/**
 * Searches one cover source and, where supported, drills into a work's alternate covers.
 * Releases the dialog's touch interception before dismissing or via `beforeClose` once a selected cover is persisted.
 * 在「游戏盒」风格翻开的书里（组合树提供了 [LocalAppDialogHost]）不另开窗口：标题、搜索区、结果与按钮翻到书的下一页上，
 * 「关闭」先把这一页翻回去再关；其余（搜索、作品多封面、绑定与等待语义）与窗口版完全相同。
 */
@Composable
internal fun CoverSearchDialog(
    game: ScanGame,
    source: String,
    binding: Boolean,
    bindError: String?,
    onDismiss: () -> Unit,
    onBind: (candidate: CoverSearchCandidate, beforeClose: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val bookHost = LocalAppDialogHost.current
    val coverNoMatchMessage = stringResource(R.string.game_cover_no_match)
    var keyword by rememberSaveable(source, game.uri) { mutableStateOf(game.title) }
    var searching by remember { mutableStateOf(false) }
    var noMatch by rememberSaveable(source, game.uri) { mutableStateOf(false) }
    var errorCode by rememberSaveable(source, game.uri) { mutableStateOf<CoverErrorCode?>(null) }
    var candidates by rememberSaveable(source, game.uri, stateSaver = CoverSearchCandidatesSaver) {
        mutableStateOf(emptyList<CoverSearchCandidate>())
    }
    // 二级（未萌 NextMoe）：作品 → 该作品可获取的封面；其它来源恒为 null
    var drillDownWork by rememberSaveable(source, game.uri, stateSaver = CoverSearchCandidateNullableSaver) {
        mutableStateOf<CoverSearchCandidate?>(null)
    }
    var workCovers by rememberSaveable(source, game.uri, stateSaver = CoverSearchCandidatesSaver) {
        mutableStateOf(emptyList<CoverSearchCandidate>())
    }
    var coversLoaded by rememberSaveable(source, game.uri) { mutableStateOf(false) }
    var loadingCovers by remember(source, game.uri) { mutableStateOf(false) }
    var coversErrorCode by rememberSaveable(source, game.uri) { mutableStateOf<CoverErrorCode?>(null) }
    var coversJob by remember(source, game.uri) { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    // 书里没有自己的窗口，也就没有窗口的进退场
    val overlay = if (bookHost == null) rememberGameOverlayMotion(GameOverlay.CoverSearch) else null
    // 空关键词时按键盘搜索被拒绝：输入框抖一下
    var searchRejects by remember { mutableIntStateOf(0) }
    // 遮罩 pointerInput(Unit) 不随绑定态重启：经 state 读取最新绑定态，避免闭包读到旧值
    val bindingActive by rememberUpdatedState(binding)

    fun isClosing(): Boolean = overlay?.isClosing == true

    fun dismiss() {
        if (!binding && !isClosing()) {
            if (overlay != null) overlay.dismiss(onDismiss) else onDismiss()
        }
    }

    /** 离开二级：取消在飞请求并清干净二级状态，避免残留状态或迟到写入影响一级。 */
    fun leaveDrillDown() {
        coversJob?.cancel()
        coversJob = null
        drillDownWork = null
        workCovers = emptyList()
        coversLoaded = false
        coversErrorCode = null
        loadingCovers = false
    }

    fun search() {
        val query = keyword.trim()
        if (query.isEmpty() && !searching && !binding && !isClosing()) searchRejects++
        if (query.isEmpty() || searching || binding || isClosing()) return
        scope.launch {
            searching = true
            errorCode = null
            noMatch = false
            coversErrorCode = null
            candidates = emptyList()
            try {
                when (val result = withContext(Dispatchers.IO) {
                    // 关键词未被用户改动（仍等于游戏自身标题）时才按 VNDB id 精确反查，改了关键词就纯关键词搜
                    CoverScraperService.searchCoverCandidates(
                        context = context,
                        source = source,
                        keyword = query,
                        limit = 8,
                        vndbId = game.vndbId?.takeIf { query == game.title.trim() },
                    )
                }) {
                    is CoverSearchResult.Success -> {
                        candidates = result.candidates.distinctBy { "${it.source}:${it.id}:${it.coverUrl}" }
                        if (candidates.isEmpty()) noMatch = true
                    }
                    is CoverSearchResult.Failure -> {
                        errorCode = result.error
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                errorCode = CoverErrorCode.UNKNOWN
            } finally {
                searching = false
            }
        }
    }

    // 二级：拉取所选作品可获取的封面（只有支持「一作品多封面」的来源会走到这里）
    fun openWork(work: CoverSearchCandidate) {
        if (loadingCovers || binding || isClosing()) return
        // 上一个二级请求让位：其 finally 不再回写 loading 态（见下方 isActive 守卫）
        coversJob?.cancel()
        coversJob = null
        drillDownWork = work
        workCovers = emptyList()
        coversLoaded = false
        coversErrorCode = null
        loadingCovers = true
        coversJob = scope.launch {
            try {
                when (val result = withContext(Dispatchers.IO) {
                    CoverScraperService.searchWorkCovers(context, source, work, 100)
                }) {
                    is CoverSearchResult.Success -> {
                        workCovers = result.candidates.distinctBy { "${it.source}:${it.id}:${it.coverUrl}" }
                        coversLoaded = true
                    }
                    is CoverSearchResult.Failure -> {
                        coversErrorCode = result.error
                        coversLoaded = true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                coversErrorCode = CoverErrorCode.UNKNOWN
                coversLoaded = true
            } finally {
                // 取消路径的收尾由 leaveDrillDown/新请求负责，避免迟到的 finally 清掉新一轮 loading 态
                if (isActive) loadingCovers = false
            }
        }
    }

    LaunchedEffect(source, game.uri) {
        val pendingWork = drillDownWork
        if (pendingWork != null && !coversLoaded && !loadingCovers) {
            openWork(pendingWork)
        }
    }

    val onCandidateClick: (CoverSearchCandidate) -> Unit = { candidate ->
        if (!binding && !isClosing()) {
            if (drillDownWork == null && CoverScraperService.supportsCoverDrillDown(candidate.source)) {
                openWork(candidate)
            } else {
                onBind(candidate) { overlay?.releaseWindow() }
            }
        }
    }

    val drillDown = drillDownWork
    val visibleCandidates = if (drillDown != null) workCovers else candidates
    val canSearch = keyword.trim().isNotEmpty() && !searching && !binding
    val infoMessage: String? = when {
        // 两级各自的提示严格分离：离开二级时已清空二级状态，这里的判定只作双保险
        drillDown == null && noMatch -> coverNoMatchMessage
        drillDown == null && errorCode != null -> errorCode?.coverErrorMessage(context)
        drillDown != null && coversErrorCode != null -> coversErrorCode?.coverErrorMessage(context)
        // 二级已加载完仍无封面：与一级同一条「未找到匹配结果」
        drillDown != null && !loadingCovers && visibleCandidates.isEmpty() -> coverNoMatchMessage
        else -> null
    }
    // 结果宫格：出现 / 清空时整体模糊替换（退场期间保留最后一批结果、且不可点）
    val resultsShown = visibleCandidates.isNotEmpty()
    val resultsInteractive by rememberUpdatedState(resultsShown)
    val shownCandidates = rememberLastNonNull(visibleCandidates.takeIf { it.isNotEmpty() }) ?: visibleCandidates

    // 标题：一级「来源搜索」<-> 二级「作品多封面」模糊替换（窗口里居中，书页上与其它章名一样靠左）
    val title: @Composable (Boolean) -> Unit = { centered ->
        BlurCrossfade(drillDown, contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) { titleWork ->
            Text(
                titleWork?.let { stringResource(R.string.cover_multi_cover_title, it.title) }
                    ?: stringResource(R.string.game_cover_search_title, coverSourceTitle(source)),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            )
        }
    }
    // 搜索区：输入框（二级沿用一级关键词，不再展示）、等待 / 归属 / 绑定提示、错误与结果提示
    val inputs: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            // 二级沿用一级关键词，不再展示输入框
            ExpandVisibility(drillDown == null) {
                AppSearchField(
                    query = keyword,
                    onQueryChange = { keyword = it },
                    onSearch = { search() },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    // 空关键词按键盘搜索被拒绝：水平抖一下
                    modifier = Modifier.shakeOnTrigger(searchRejects, amplitude = 6.dp),
                )
            }
            // 收起期间保持最后的提示文字，不在退场时跳成「加载中」
            val searchHintRes = rememberLastNonNull(
                when {
                    searching -> R.string.game_cover_searching
                    loadingCovers -> R.string.common_loading
                    else -> null
                },
            ) ?: R.string.common_loading
            ExpandVisibility(searching || loadingCovers) {
                Text(
                    stringResource(searchHintRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryTextColor,
                    // 等待中的提示文字缓缓明灭（收起后即停止）
                    modifier = Modifier
                        .breathing(searching || loadingCovers)
                        .padding(top = 8.dp),
                )
            }
            ExpandVisibility(
                source == AppSettingsStore.COVER_SOURCE_NEXTMOE &&
                    (drillDown != null || candidates.isNotEmpty()),
            ) {
                // 归属要求：封面数据来自未萌 NextMoe（鲲 Galgame 论坛）
                Text(
                    stringResource(R.string.cover_nextmoe_attribution),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryTextColor,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            ExpandVisibility(binding) {
                Text(
                    stringResource(R.string.game_cover_binding),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryTextColor,
                    modifier = Modifier
                        .breathing(binding)
                        .padding(top = 8.dp),
                )
            }
            // 错误 / 提示文案出现、消失、替换时模糊过渡；绑定失败（新错误出现）时抖一下
            BlurCrossfade(bindError, modifier = Modifier.shakeOnTrigger(bindError, amplitude = 6.dp)) { error ->
                if (error != null) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            BlurCrossfade(infoMessage) { message ->
                if (message != null) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
    // 结果宫格：每批结果到达时自带一轮入场，候选卡依次升起；滚动时卡片轻微果冻拉伸
    val results: @Composable (Modifier, GridCells) -> Unit = { modifier, columns ->
        Box(modifier) {
            BlurCrossfade(resultsShown, modifier = Modifier.fillMaxSize()) { hasResults ->
            if (hasResults) {
                val resultsJelly = rememberScrollJellyState()
                ProvideEntrance(rememberEntranceState()) {
                LazyVerticalGrid(
                    columns = columns,
                    modifier = Modifier.fillMaxSize().scrollJellyHost(resultsJelly),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    gridItemsIndexed(
                        items = shownCandidates,
                        key = { _, candidate -> "${candidate.source}:${candidate.id}:${candidate.coverUrl}" },
                        contentType = { _, _ -> "cover_candidate" },
                    ) { index, candidate ->
                        CoverCandidateCard(
                            modifier = listItemMotion()
                                .staggeredEntrance(index, distance = 16.dp, stepMillis = 30L)
                                .scrollJelly(resultsJelly, strength = 0.03f),
                            candidate = candidate,
                            onClick = { if (resultsInteractive) onCandidateClick(candidate) },
                            // 二级：标注封面类型 / 尺寸 / 分级，便于区分同一作品的多张封面
                            caption = if (drillDown != null) candidate.detail else null,
                        )
                    }
                }
                }
            }
            }
        }
    }
    // 按钮行：一级「关闭 / 搜索」<-> 二级「返回 / 关闭」整行模糊替换，按钮不再原地跳位。
    // 只有「关闭」随弹窗（书页）的退场控制器先退场再执行；「搜索」「返回」不关闭，不随退场
    val actions: @Composable (Modifier, PaddingValues) -> Unit = { modifier, padding ->
        BlurCrossfade(drillDown != null, modifier = modifier.fillMaxWidth()) { inDrillDown ->
            if (inDrillDown) {
                SplitEndsActionRow(
                    modifier = Modifier.padding(padding),
                    leading = {
                        CompositionLocalProvider(LocalDialogExit provides null) {
                            DialogTextButton(
                                text = stringResource(R.string.common_back),
                                enabled = !binding && !isClosing(),
                                onClick = { if (!binding && !isClosing()) leaveDrillDown() },
                            )
                        }
                    },
                    trailing = {
                        // 绑定进行中与遮罩/返回键一致禁用（等待语义见下方 Dialog 注释）
                        DialogTextButton(
                            text = stringResource(R.string.common_close),
                            enabled = !binding && !isClosing(),
                            onClick = ::dismiss,
                        )
                    },
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(padding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    // 绑定进行中与遮罩/返回键一致禁用（等待语义见下方 Dialog 注释）
                    DialogTextButton(
                        text = stringResource(R.string.common_close),
                        enabled = !binding && !isClosing(),
                        onClick = ::dismiss,
                    )
                    // 「搜索」<->「搜索中」文案模糊替换
                    CompositionLocalProvider(LocalDialogExit provides null) {
                        BlurCrossfade(searching, contentAlignment = Alignment.Center) { isSearching ->
                            DialogTextButton(
                                text = if (isSearching) stringResource(R.string.game_searching) else stringResource(R.string.game_search),
                                enabled = canSearch && !isClosing(),
                                onClick = { search() },
                            )
                        }
                    }
                }
            }
        }
    }

    if (overlay == null) {
        bookHost?.Present(
            AppDialogSpec(
                onDismissRequest = { if (!binding) onDismiss() },
                title = { CompositionLocalProvider(LocalContentColor provides TextColor) { title(false) } },
                text = {
                    // 书页在书的窗口里：二级（作品多封面）的返回键「先回一级」注册在那个窗口上
                    BackHandler(enabled = drillDown != null && !binding) { leaveDrillDown() }
                    CompositionLocalProvider(LocalIndication provides NoIndication) {
                        Column(Modifier.fillMaxSize()) {
                            inputs(Modifier.fillMaxWidth())
                            results(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp), GridCells.Fixed(CoverSearchBookColumns))
                        }
                    }
                },
                confirmButton = { actions(Modifier, PaddingValues(0.dp)) },
                dismissButton = null,
                buttonArrangement = Arrangement.End,
                textScrollEnabled = false,
                dismissEnabled = !binding,
                showButtonRow = true,
            ),
        )
        return
    }

    // 等待语义（BK-56 同口径，与 SubjectBindDialog / CredentialTokenDialog 一致）：绑定进行中
    // 遮罩点击 / 返回键 / 「关闭」按钮一致禁用——底层下载为阻塞 IO 且旧图回收与落库已收敛到
    // core 原子段，中途关闭会导致用户误以为绑定已放弃，而完成后又会把刚回到的抽屉整个关掉
    Dialog(
        onDismissRequest = { if (!binding && !isClosing()) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        overlay.BindWindow()
        // 弹窗是独立 Window，层级在解锁门之上：应用锁生效时立即强制收起（不播退场动画），
        // 不能把封面搜索结果留在门上方继续可点
        DismissOnAppLockEffect { overlay.dismissImmediately(onDismiss) }
        // Dialog 是独立窗口：返回键必须在窗口内注册，才能「二级先回一级」而不是直接关掉弹窗
        BackHandler(enabled = drillDownWork != null && !binding && !isClosing()) { leaveDrillDown() }
        val tablet = isTabletScreen()
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Box(
            modifier = overlay.searchScrim(Modifier.fillMaxSize()),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { if (!bindingActive) dismiss() } },
            )
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (tablet) Modifier.safeDrawingPadding() else Modifier.statusBarsPadding().navigationBarsPadding().imePadding())
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val dialogHeight = if (imeVisible) maxHeight else minOf(maxHeight, CoverSearchDialogMaxHeight)
                Box(
                    modifier = Modifier
                        .then(if (tablet) Modifier.widthIn(max = CoverSearchDialogMaxWidth) else Modifier)
                        .fillMaxWidth()
                        .height(dialogHeight)
                        .then(overlay.panel(Modifier))
                        .clip(AppComponentShape)
                        // 玻璃风格用高不透明度面板；白雾玻璃用页面底图 + 白纱的面板层
                        .background(
                            when {
                                AppThemeColors.isGlass -> GlassPanel
                                AppThemeColors.isMilkGlass -> Color.Transparent
                                else -> NavWhite
                            },
                        )
                        .glassBorder()
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    if (AppThemeColors.isMilkGlass) {
                        MilkGlassPanelBackground(Modifier.matchParentSize())
                    }
                    // 弹窗是自绘的亮面板，不在 AppAlertDialog 的 contentColor 上下文里；
                    // 显式提供条目正文色、弹窗子组件取色上下文与无涟漪反馈，与 AppAlertDialog 对齐。
                    CompositionLocalProvider(
                        LocalContentColor provides TextColor,
                        LocalAppDialogContent provides true,
                        LocalIndication provides NoIndication,
                    ) {
                        // 面板内部编排：标题 → 搜索区 → 结果区 → 按钮行依次升起（与统一弹窗同一节拍）
                        ProvideEntrance(rememberEntranceState()) {
                        Column(Modifier.fillMaxSize().skipEntranceOnDrag()) {
                            Box(
                                modifier = Modifier
                                    .enterGamePanel(GameOverlay.CoverSearch, GamePanelPart.Title)
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                title(true)
                            }
                            inputs(
                                Modifier
                                    .enterGamePanel(GameOverlay.CoverSearch, GamePanelPart.Input)
                                    .fillMaxWidth()
                                    // 横屏输入法和多行错误提示同时出现时，仍给结果与底部按钮留出空间。
                                    .then(if (tablet) Modifier
                                        .heightIn(max = dialogHeight / 2)
                                        .verticalScroll(rememberScrollState()) else Modifier)
                                    .padding(horizontal = 18.dp),
                            )
                            results(
                                Modifier
                                    .enterGamePanel(GameOverlay.CoverSearch, GamePanelPart.Content)
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 18.dp, vertical = 12.dp),
                                GridCells.Adaptive(CoverSearchCandidateMinWidth),
                            )
                            actions(
                                Modifier.enterGamePanel(GameOverlay.CoverSearch, GamePanelPart.Actions),
                                PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                        }
                    }
                }
            }
            NoticeHost(Modifier.matchParentSize())
        }
    }
}

private val CoverSearchDialogMaxWidth: Dp = 720.dp
private val CoverSearchDialogMaxHeight: Dp = 620.dp
private val CoverSearchCandidateMinWidth: Dp = 150.dp

/** 书页上的封面候选排几列（书页比窗口窄得多，按最小宽度自适应只能排一列）。 */
private const val CoverSearchBookColumns = 2

internal val CoverSearchCandidatesSaver = listSaver<List<CoverSearchCandidate>, String>(
    save = { candidates -> candidates.map { encodeCoverSearchCandidate(it) } },
    restore = { savedCandidates -> savedCandidates.mapNotNull { decodeCoverSearchCandidate(it) } },
)

internal val CoverSearchCandidateNullableSaver = Saver<CoverSearchCandidate?, String>(
    save = { candidate -> candidate?.let(::encodeCoverSearchCandidate).orEmpty() },
    restore = { encoded -> encoded.takeIf { it.isNotEmpty() }?.let(::decodeCoverSearchCandidate) },
)

/**
 * Displays a selectable cover preview and optional alternate-cover caption. Loading, ready, and
 * failed previews transition by state category so bitmap replacement alone does not restart motion.
 */
@Composable
private fun CoverCandidateCard(
    candidate: CoverSearchCandidate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 二级（同作品多封面）用的补充标签：封面类型 · 尺寸 · 分级；一级候选不传。 */
    caption: String? = null,
) {
    val previewState by rememberCandidateCoverPreview(candidate)
    Column(
        modifier
            .pressSquish(scale = PressSquishDefaults.CardScale)
            .fillMaxWidth()
            // 弹窗正文内的可点击组件禁用点击反馈（AGENTS.md 弹窗点击反馈统一规范）
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(AppComponentShape)
                // 占位底色：书外 PageGrey / 亮玻璃面，书页内纸墨淡底
                .background(com.winlator.galbox.ui.common.appDialogSurfaceColor())
                // 预览图下载中：占位块上扫过一道流光；到达 / 失败即停止（只画在加载中的少量候选上）
                .shimmerSweep(active = previewState is CoverPreviewState.Loading),
            contentAlignment = Alignment.Center,
        ) {
            // 加载中 -> 预览图 / 失败：模糊替换（按状态类别切换，位图本身变化不触发）
            BlurCrossfade(
                previewState,
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
                contentKey = { it::class },
            ) { state ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (state) {
                        CoverPreviewState.Failed -> Text(
                            stringResource(R.string.game_no_preview),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SecondaryTextColor,
                        )
                        CoverPreviewState.Loading -> DelayedProgress {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        is CoverPreviewState.Ready -> Image(
                            bitmap = state.bitmap,
                            contentDescription = candidate.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            CoverCandidateOverlay(candidate)
        }
        Text(
            candidate.title.ifBlank { coverSourceTitle(candidate.source) },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        if (!caption.isNullOrBlank()) {
            Text(
                caption,
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun CoverCandidateOverlay(candidate: CoverSearchCandidate) {
    Column(
        modifier = Modifier.fillMaxSize().padding(6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                coverSourceTitle(candidate.source),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .clip(AppComponentShape)
                    .background(NavWhiteOverlay)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            candidate.score?.takeIf { it > 0 }?.let { score ->
                Text(
                    stringResource(R.string.game_votes, score),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CoverBadgeText,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(AppComponentShape)
                        .background(CoverBadgeBackground)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            stringResource(R.string.game_use),
            style = MaterialTheme.typography.bodyMedium,
            color = CoverBadgeText,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.End)
                .clip(AppComponentShape)
                .background(CoverBadgeBackground)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun coverSourcePickerSummary(source: String, enabled: Boolean, needsHikarinagiLogin: Boolean): String = when {
    !enabled -> stringResource(R.string.game_cover_source_disabled)
    needsHikarinagiLogin -> stringResource(R.string.game_cover_source_requires_login)
    source == AppSettingsStore.COVER_SOURCE_HIKARINAGI -> stringResource(R.string.game_cover_source_hikarinagi_summary)
    source == AppSettingsStore.COVER_SOURCE_BANGUMI -> stringResource(R.string.game_cover_source_bangumi_summary)
    source == AppSettingsStore.COVER_SOURCE_STEAM -> stringResource(R.string.game_cover_source_steam_summary)
    source == AppSettingsStore.COVER_SOURCE_VNDB -> stringResource(R.string.game_cover_source_vndb_summary)
    source == AppSettingsStore.COVER_SOURCE_NEXTMOE -> stringResource(R.string.game_cover_source_nextmoe_summary)
    else -> stringResource(R.string.game_cover_source_generic_summary)
}

/** KRKR 专属：选择游戏启动入口文件（目录内 xp3 / exe）。 */
@Composable
private fun rememberCandidateCoverPreview(candidate: CoverSearchCandidate): androidx.compose.runtime.State<CoverPreviewState> {
    val context = LocalContext.current
    val cacheKey = candidate.coverUrl
    // 搜索结果使用 GRID 档；缓存 key 带档位与宽高比，避免与其它消费方互相覆盖
    val cacheKeyWithTier = cacheKey.takeIf { it.isNotBlank() }?.let { uri ->
        CoverDecodeTier.GRID.cacheKey(uri)
    }
    val cached = cacheKeyWithTier?.let(CoverBitmapCache::get)
    val initialState = cached?.asImageBitmap()?.let(CoverPreviewState::Ready)
        ?: CoverPreviewState.Loading
    return produceState<CoverPreviewState>(initialValue = initialState, cacheKey, candidate.source) {
        if (cached != null) return@produceState
        if (cacheKeyWithTier == null) {
            value = CoverPreviewState.Failed
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val uri = CoverImageCache.awaitDownload(
                context = context,
                imageUrl = cacheKey,
                prefix = "preview_${stableKey("${candidate.source}:$cacheKey")}",
                source = candidate.source,
                persistent = false,
            )
            val bitmap = uri?.let { decodeCoverThumbnail(context, it, CoverDecodeTier.GRID, CoverDecodeTier.GRID.defaultAspect) }
            if (bitmap != null) {
                CoverBitmapCache.putDecoded(cacheKeyWithTier, bitmap)
                CoverPreviewState.Ready(bitmap.asImageBitmap())
            } else {
                CoverPreviewState.Failed
            }
        }
    }
}

private sealed interface CoverPreviewState {
    data object Loading : CoverPreviewState
    data object Failed : CoverPreviewState
    data class Ready(val bitmap: ImageBitmap) : CoverPreviewState
}

/** 封面只按消费档位与盒子宽高比解码，避免切页时上传原始大图；已解码缩略图跨页面复用。 */
private fun decodeCoverThumbnail(
    context: android.content.Context,
    uriText: String,
    tier: CoverDecodeTier,
    targetAspect: Float,
): Bitmap? = runCatching {
    val uri = android.net.Uri.parse(uriText)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

    // 采样同时受「不缩到档位目标以下」与「解码字节 ≤ 预算」约束；精确尺寸由 scaleCoverToAspect 完成。
    // 采样估算按 4 字节/像素，实际 byteCount 还含行对齐：解码后再兜底检查，超出预算就再降一档。
    var sampleSize = coverSampleSize(bounds.outWidth, bounds.outHeight, tier)
    var attempts = 0
    var decoded: Bitmap? = null
    while (true) {
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val candidate = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return@runCatching null
        if (candidate.byteCount <= CoverDecodeBudgetBytes) {
            decoded = candidate
            break
        }
        candidate.recycle()
        if (++attempts > CoverResampleAttempts) return@runCatching null
        sampleSize *= 2
    }
    scaleCoverToAspect(decoded, tier, targetAspect)
}.getOrNull()

/** 解码后按真实 byteCount 超预算时的最大重采样次数。 */
private const val CoverResampleAttempts = 3

/**
 * 把采样后的位图按消费方盒子的宽高比居中裁剪，再缩放到档位盒内（小图不放大）。
 * 卡片本身用 `ContentScale.Crop`，预先按盒子比例裁剪不会丢失可见区域，同时让 LRU
 * 容量估算与真实显示尺寸一致。
 *
 * 中间位图在不再被目标引用后立即 `recycle()`：采样结果与裁剪副本最多同时存在一帧，
 * 之后只保留最终位图。
 */
private fun scaleCoverToAspect(decoded: Bitmap, tier: CoverDecodeTier, targetAspect: Float): Bitmap {
    if (tier == CoverDecodeTier.SCREENSHOT) {
        val (width, height) = screenshotDecodeSize(decoded.width, decoded.height)
        if (width == decoded.width && height == decoded.height) return decoded
        return Bitmap.createScaledBitmap(decoded, width, height, true).also { decoded.recycle() }
    }
    val crop = coverCropRect(decoded.width, decoded.height, targetAspect) ?: return decoded
    val cropped = if (crop.width == decoded.width && crop.height == decoded.height) {
        decoded
    } else {
        Bitmap.createBitmap(decoded, crop.left, crop.top, crop.width, crop.height)
    }
    val (targetWidth, targetHeight) = coverTargetSize(tier, targetAspect)
    val scaled = if (cropped.width <= targetWidth && cropped.height <= targetHeight) {
        // 小图不放大：保留原生尺寸（仍 ≤ 目标盒），避免无意义的纹理上传与模糊放大
        cropped
    } else {
        Bitmap.createScaledBitmap(cropped, targetWidth, targetHeight, true)
    }
    // 目标是唯一保留的位图：所有未被目标引用的中间位图（裁剪副本 / 采样源）都回收
    if (cropped !== scaled) cropped.recycle()
    if (decoded !== scaled && decoded !== cropped) decoded.recycle()
    return scaled
}

/**
 * 封面缩略图内存缓存。
 *
 * 容量按进程可用堆的 1/6 计算（下限 32MB、上限 128MB）：固定的 24MB 在 5 列以上或几十款游戏时
 * 不足两屏，`LruCache` 会把"刚显示过"的封面挤出去，滚回来只能重新解码——表现为封面反复闪回占位。
 * `sizeOf` 用真实分配字节数（含行对齐），避免估算偏差导致实际占用远超预算。
 */
private object CoverBitmapCache : LruCache<String, Bitmap>(coverCacheBytes()) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount

    /** 登记并写入 key：先登记，若 put 因超预算立即逐出，entryRemoved 会同步撤销。 */
    fun putDecoded(key: String, value: Bitmap) {
        CoverDecodedKeys.mark(key)
        put(key, value)
    }

    override fun entryRemoved(evicted: Boolean, key: String, oldValue: Bitmap, newValue: Bitmap?) {
        // 只有逐出 / 显式移除（newValue == null）才撤销；put 替换同一 key 时标记继续有效
        if (newValue == null) CoverDecodedKeys.unmark(key)
    }
}

private fun coverCacheBytes(): Int {
    val heap = Runtime.getRuntime().maxMemory()
    return (heap / 6).coerceIn(32L * 1024 * 1024, 128L * 1024 * 1024).toInt()
}


/**
 * 已解码封面的「缓存 key 存在过」标记（纯 Kotlin，不触碰 Android LruCache）：
 * `CoverAvailability.forget` 用它确认同一 uri 的其它档位 / 宽高比是否刚解码成功，避免一次失败
 * 撤销另一个消费者刚建立的可用登记；LruCache 逐出时同步撤销。
 */
private object CoverDecodedKeys {
    // uri → 该 uri 当前已解码的 cacheKey 集合。按 uri 精确索引，避免用 endsWith 后缀
    // 判断时把「另一个 uri 恰好以本 uri 结尾」误判成同一张图。
    private val keysByUri = java.util.concurrent.ConcurrentHashMap<String, MutableSet<String>>()

    fun mark(cacheKey: String) {
        val uri = uriOf(cacheKey) ?: return
        keysByUri.compute(uri) { _, existing ->
            (existing ?: java.util.concurrent.ConcurrentHashMap.newKeySet<String>()).apply {
                add(cacheKey)
            }
        }
    }

    fun unmark(cacheKey: String) {
        val uri = uriOf(cacheKey) ?: return
        keysByUri.computeIfPresent(uri) { _, existing ->
            existing.remove(cacheKey)
            existing.ifEmpty { null }
        }
    }

    fun hasAnyDecoded(uri: String): Boolean = keysByUri[uri]?.isNotEmpty() == true

    /** cacheKey 格式固定为 `tier:a<aspect>:<uri>`；uri 自身含 `:`，只切前两段。 */
    private fun uriOf(cacheKey: String): String? {
        val first = cacheKey.indexOf(':')
        if (first <= 0) return null
        val second = cacheKey.indexOf(':', first + 1)
        if (second <= first) return null
        return cacheKey.substring(second + 1).takeIf { it.isNotEmpty() }
    }
}
