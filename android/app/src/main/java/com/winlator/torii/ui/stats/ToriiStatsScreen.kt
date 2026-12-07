package com.winlator.torii.ui.stats

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.R
import com.winlator.torii.ToriiGame
import com.winlator.torii.ToriiLibrary
import com.winlator.torii.core.game.GameDisplayNameStore
import com.winlator.torii.core.game.playtime.GamePlaytimeRepository
import com.winlator.torii.theme.AppComponentShape
import com.winlator.torii.theme.AppThemeColors
import com.winlator.torii.theme.NavWhite
import com.winlator.torii.theme.PageTextColor
import com.winlator.torii.theme.SecondaryTextColor
import com.winlator.torii.theme.ShelfCardSurface
import com.winlator.torii.theme.TextColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.absoluteValue

/** 统计页的排序口径。 */
private enum class StatSort(val labelRes: Int) {
    Playtime(R.string.torii_stats_sort_time),
    Size(R.string.torii_stats_sort_size),
}

/**
 * 统计页：汇总 + 逐游戏排名。
 *
 * 排名样式参照小黑盒的「数据」页：封面缩略图、标题、大号主指标、同行的次要指标，
 * 以及一条以本列表最大值为满格的进度条。主指标随排序口径切换（时长 / 占用）。
 */
@Composable
internal fun ToriiStatsScreen(games: List<ToriiGame>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var sort by rememberSaveable { mutableStateOf(StatSort.Playtime) }
    var sizes by remember(games) { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var measuring by remember(games) { mutableStateOf(true) }

    LaunchedEffect(games) {
        measuring = true
        sizes = withContext(Dispatchers.IO) {
            games.associate { game ->
                game.shortcutPath() to runCatching {
                    val measured = ToriiLibrary.measure(game.dir())
                    if (measured.size > 1) measured[1] else 0L
                }.getOrDefault(0L)
            }
        }
        measuring = false
    }

    val playtimes = remember(games) {
        games.associate { it.shortcutPath() to GamePlaytimeRepository.totalMillis(context, it.shortcutPath()) }
    }
    val totalBytes = sizes.values.sum()
    val totalMillis = playtimes.values.sum()

    val ranked = remember(games, sizes, playtimes, sort) {
        games.sortedWith(
            when (sort) {
                StatSort.Playtime -> compareByDescending<ToriiGame> {
                    playtimes[it.shortcutPath()] ?: 0L
                }.thenByDescending { sizes[it.shortcutPath()] ?: 0L }
                StatSort.Size -> compareByDescending<ToriiGame> {
                    sizes[it.shortcutPath()] ?: 0L
                }.thenByDescending { playtimes[it.shortcutPath()] ?: 0L }
            },
        )
    }

    val maxPrimary = remember(ranked, sizes, playtimes, sort) {
        ranked.maxOfOrNull { game ->
            when (sort) {
                StatSort.Playtime -> playtimes[game.shortcutPath()] ?: 0L
                StatSort.Size -> sizes[game.shortcutPath()] ?: 0L
            }
        }?.coerceAtLeast(1L) ?: 1L
    }

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.torii_stats_title),
                color = PageTextColor,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            SortSwitch(selected = sort, onSelect = { sort = it })
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatCard(stringResource(R.string.torii_stats_games), games.size.toString(), Modifier.weight(1f))
            StatCard(
                stringResource(R.string.torii_stats_storage),
                if (measuring) "…" else formatBytes(totalBytes),
                Modifier.weight(1f),
            )
            StatCard(stringResource(R.string.torii_stats_playtime), formatHours(totalMillis), Modifier.weight(1f))
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.torii_stats_per_game),
            color = SecondaryTextColor,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
        )

        if (games.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.torii_stats_empty), color = SecondaryTextColor, fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(ranked, key = { it.shortcutPath() }) { game ->
                    GameStatRow(
                        game = game,
                        sort = sort,
                        bytes = sizes[game.shortcutPath()],
                        millis = playtimes[game.shortcutPath()] ?: 0L,
                        maxPrimary = maxPrimary,
                    )
                }
            }
        }
    }
}

/** 时长 / 占用 二选一的分段控件。 */
@Composable
private fun SortSwitch(selected: StatSort, onSelect: (StatSort) -> Unit) {
    Row(
        modifier = Modifier
            .clip(AppComponentShape)
            .background(ShelfCardSurface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        StatSort.entries.forEach { option ->
            val active = option == selected
            Box(
                modifier = Modifier
                    .clip(AppComponentShape)
                    .background(if (active) AppThemeColors.primary else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(option.labelRes),
                    color = if (active) Color.White else SecondaryTextColor,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(AppComponentShape)
            .background(ShelfCardSurface)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = value, color = TextColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(text = label, color = SecondaryTextColor, fontSize = 11.sp)
    }
}

@Composable
private fun GameStatRow(
    game: ToriiGame,
    sort: StatSort,
    bytes: Long?,
    millis: Long,
    maxPrimary: Long,
) {
    val primaryValue = when (sort) {
        StatSort.Playtime -> millis
        StatSort.Size -> bytes ?: 0L
    }
    val primaryText = when (sort) {
        StatSort.Playtime -> if (millis > 0L) formatHours(millis) else "—"
        StatSort.Size -> bytes?.let(::formatBytes) ?: "…"
    }
    val secondaryText = when (sort) {
        StatSort.Playtime -> bytes?.let(::formatBytes) ?: "…"
        StatSort.Size -> if (millis > 0L) formatHours(millis) else "—"
    }
    val fraction = (primaryValue.toFloat() / maxPrimary.toFloat()).coerceIn(0f, 1f)
    val context = LocalContext.current
    // 显示名可自定义（写中文也行），磁盘上的目录名不动
    val displayTitle = GameDisplayNameStore.get(context, game.shortcutPath()) ?: game.title

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppComponentShape)
            .background(ShelfCardSurface)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 74.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(NavWhite),
            contentAlignment = Alignment.Center,
        ) {
            val icon = game.icon
            if (icon != null) {
                Image(
                    bitmap = icon.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(displayTitle.take(1), color = SecondaryTextColor, fontSize = 22.sp)
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                color = TextColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = primaryText,
                    color = TextColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = secondaryText,
                    color = SecondaryTextColor,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(6.dp))
            // 进度条：以本列表的最大值为满格，色相按标题散列固定，方便一眼认出同一款游戏
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(SecondaryTextColor.copy(alpha = 0.18f)),
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(barColor(displayTitle)),
                    )
                }
            }
        }
    }
}

private val BarPalette = listOf(
    Color(0xFF4C9AFF), // 蓝
    Color(0xFFFF9F0A), // 橙
    Color(0xFFE45BA0), // 品红
    Color(0xFF34C759), // 绿
    Color(0xFFAF7BE8), // 紫
    Color(0xFF35C8D8), // 青
)

/** 按标题散列取固定色相：同一游戏每次都同色，不同游戏尽量分开。 */
private fun barColor(title: String): Color =
    BarPalette[(title.hashCode().absoluteValue) % BarPalette.size]

/** 时长按小时显示；不足 1 小时的显示分钟，避免整列都是 "0h"。 */
private fun formatHours(millis: Long): String {
    if (millis <= 0L) return "0h"
    val hours = millis / 3600000.0
    return when {
        hours >= 100 -> String.format(Locale.ROOT, "%.0fh", hours)
        hours >= 1 -> String.format(Locale.ROOT, "%.1fh", hours)
        else -> "${millis / 60000L}m"
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.ROOT, "%.1f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(Locale.ROOT, "%.0f MB", bytes / 1048576.0)
    bytes >= 1L shl 10 -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}