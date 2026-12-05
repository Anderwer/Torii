package com.winlator.galbox.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.R
import com.winlator.galbox.core.settings.AppSettingsStore
import com.winlator.galbox.core.settings.AppearanceStyle
import com.winlator.galbox.core.settings.GameCardColumnSettings
import com.winlator.galbox.theme.AppComponentShape
import com.winlator.galbox.theme.AppThemeColors
import com.winlator.galbox.theme.PageTextColor
import com.winlator.galbox.theme.SecondaryTextColor
import com.winlator.galbox.theme.ShelfCardSurface
import com.winlator.galbox.theme.TextColor
import com.winlator.galbox.ui.common.collectSettingAsState
import com.winlator.galbox.ui.cover.coverSourceTitleRaw

/**
 * 设置页：外观（深浅色 / 外观风格 / 主题色 / 圆角）、游戏布局、语言、关于。
 *
 * 全部读写 [AppSettingsStore]；改完立刻调用 [AppThemeColors.refresh]，
 * 主题相关的是 snapshot state，刷新后整个界面即时换装。
 */
@Composable
internal fun GalboxSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(AppSettingsStore.getThemeMode(context)) }
    var style by remember { mutableStateOf(AppSettingsStore.getAppearanceStyle(context)) }
    var colorHex by remember { mutableStateOf(AppSettingsStore.getThemeColorHex(context)) }
    var corner by remember { mutableStateOf(AppSettingsStore.getAppCornerRadius(context)) }
    var cardStyle by remember { mutableStateOf(AppSettingsStore.getGameCardStyle(context)) }
    var language by remember { mutableStateOf(AppSettingsStore.getLanguage(context)) }
    val scraperVersion by AppSettingsStore.coverScraperSettingsVersion.collectSettingAsState()
    var onlyMissing by remember(scraperVersion) { mutableStateOf(AppSettingsStore.isCoverScraperOnlyMissing(context)) }
    var vndbLarge by remember(scraperVersion) { mutableStateOf(AppSettingsStore.isVndbLargeCover(context)) }
    var sourceOrder by remember(scraperVersion) { mutableStateOf(AppSettingsStore.getCoverScraperSourceOrder(context)) }
    val columnSettings by AppSettingsStore.gameCardColumns.collectSettingAsState()
    var columns by remember(columnSettings) { mutableStateOf(columnSettings.forScreen(false)) }

    fun apply(block: () -> Unit) {
        block()
        AppThemeColors.refresh(context)
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.galbox_settings_title),
            color = PageTextColor,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 14.dp),
        )

        Section(stringResource(R.string.galbox_settings_appearance)) {
            ChipRow(
                label = stringResource(R.string.galbox_settings_theme_mode),
                options = listOf(
                    AppSettingsStore.THEME_MODE_LIGHT to stringResource(R.string.galbox_settings_theme_light),
                    AppSettingsStore.THEME_MODE_DARK to stringResource(R.string.galbox_settings_theme_dark),
                    AppSettingsStore.THEME_MODE_SYSTEM to stringResource(R.string.galbox_settings_theme_system),
                ),
                selected = themeMode,
                onSelect = { value ->
                    themeMode = value
                    apply { AppSettingsStore.setThemeMode(context, value) }
                },
            )
            Spacer(Modifier.height(12.dp))
            ChipRow(
                label = stringResource(R.string.galbox_settings_style),
                options = listOf(
                    AppearanceStyle.DEFAULT.storageValue to stringResource(R.string.galbox_settings_style_default),
                    AppearanceStyle.RETRO_GLASS.storageValue to stringResource(R.string.galbox_settings_style_glass),
                    AppearanceStyle.MILK_GLASS.storageValue to stringResource(R.string.galbox_settings_style_milk),
                ),
                selected = style.storageValue,
                onSelect = { value ->
                    val next = AppearanceStyle.fromStorage(value)
                    style = next
                    apply { AppSettingsStore.setAppearanceStyle(context, next) }
                },
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.galbox_settings_color),
                color = SecondaryTextColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeSwatches.forEach { hex ->
                    val selected = colorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF000000 or hex.removePrefix("#").toLong(16)))
                            .clickable {
                                colorHex = hex
                                apply { AppSettingsStore.setThemeColorHex(context, hex) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Color.White))
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "${stringResource(R.string.galbox_settings_corner)}  ${corner}dp",
                color = SecondaryTextColor,
                fontSize = 12.sp,
            )
            Slider(
                value = corner.toFloat(),
                onValueChange = { corner = it.toInt() },
                onValueChangeFinished = { apply { AppSettingsStore.setAppCornerRadius(context, corner) } },
                valueRange = 5f..50f,
                steps = 8,
            )
        }

        Section(stringResource(R.string.galbox_settings_layout)) {
            ChipRow(
                label = "",
                options = listOf(
                    AppSettingsStore.GAME_CARD_STYLE_WATERFALL to "瀑布",
                    AppSettingsStore.GAME_CARD_STYLE_GRID to "网格",
                    AppSettingsStore.GAME_CARD_STYLE_COVER_FLOW to "列表",
                    AppSettingsStore.GAME_CARD_STYLE_SHELF to "书架",
                ),
                selected = cardStyle,
                onSelect = { value ->
                    cardStyle = value
                    AppSettingsStore.setGameCardStyle(context, value)
                },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "${stringResource(R.string.galbox_settings_columns)}  $columns",
                color = SecondaryTextColor,
                fontSize = 12.sp,
            )
            Slider(
                value = columns.toFloat(),
                onValueChange = { columns = it.toInt() },
                onValueChangeFinished = {
                    AppSettingsStore.setGameCardColumns(context, false, columns)
                },
                valueRange = GameCardColumnSettings.range(false).first.toFloat()..
                    GameCardColumnSettings.range(false).last.toFloat(),
                steps = (GameCardColumnSettings.range(false).last - GameCardColumnSettings.range(false).first - 1)
                    .coerceAtLeast(0),
            )
        }

        Section(stringResource(R.string.galbox_settings_cover)) {
            SwitchRow(
                label = stringResource(R.string.galbox_settings_cover_only_missing),
                checked = onlyMissing,
                onCheckedChange = { value ->
                    onlyMissing = value
                    AppSettingsStore.setCoverScraperOnlyMissing(context, value)
                },
            )
            Spacer(Modifier.height(10.dp))
            SwitchRow(
                label = stringResource(R.string.galbox_settings_cover_large),
                checked = vndbLarge,
                onCheckedChange = { value ->
                    vndbLarge = value
                    AppSettingsStore.setVndbLargeCover(context, value)
                },
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.galbox_settings_cover_sources),
                color = SecondaryTextColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            sourceOrder.forEachIndexed { index, source ->
                SourceRow(
                    source = source,
                    enabled = AppSettingsStore.isCoverScraperSourceEnabled(context, source),
                    canMoveUp = index > 0,
                    canMoveDown = index < sourceOrder.lastIndex,
                    onToggle = { value ->
                        AppSettingsStore.setCoverScraperSourceEnabled(context, source, value)
                        sourceOrder = AppSettingsStore.getCoverScraperSourceOrder(context)
                    },
                    onMoveUp = {
                        val list = sourceOrder.toMutableList()
                        list.add(index - 1, list.removeAt(index))
                        AppSettingsStore.setCoverScraperSourceOrder(context, list)
                        sourceOrder = AppSettingsStore.getCoverScraperSourceOrder(context)
                    },
                    onMoveDown = {
                        val list = sourceOrder.toMutableList()
                        list.add(index + 1, list.removeAt(index))
                        AppSettingsStore.setCoverScraperSourceOrder(context, list)
                        sourceOrder = AppSettingsStore.getCoverScraperSourceOrder(context)
                    },
                )
            }
        }

        Section(stringResource(R.string.galbox_settings_language)) {
            ChipRow(
                label = "",
                options = listOf(
                    AppSettingsStore.LANGUAGE_ZH to stringResource(R.string.galbox_settings_language_zh),
                    AppSettingsStore.LANGUAGE_JA to stringResource(R.string.galbox_settings_language_ja),
                    AppSettingsStore.LANGUAGE_EN to stringResource(R.string.galbox_settings_language_en),
                ),
                selected = language,
                onSelect = { value ->
                    language = value
                    AppSettingsStore.setLanguage(context, value)
                },
            )
        }

        Section(stringResource(R.string.galbox_settings_about)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.galbox_settings_version),
                    color = TextColor,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(text = appVersion(context), color = SecondaryTextColor, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(28.dp))
    }
}

private val ThemeSwatches = listOf(
    "#307DEF", "#2E7D78", "#9A6C1A", "#C6443C", "#7E57C2", "#43A047",
)

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(AppComponentShape)
            .background(ShelfCardSurface)
            .padding(16.dp),
    ) {
        Text(
            text = title,
            color = TextColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        content()
    }
}

@Composable
private fun ChipRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column {
        if (label.isNotBlank()) {
            Text(
                text = label,
                color = SecondaryTextColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                val active = value == selected
                Box(
                    modifier = Modifier
                        .clip(AppComponentShape)
                        .background(if (active) AppThemeColors.primary else Color.Transparent)
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = text,
                        color = if (active) Color.White else SecondaryTextColor,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

private fun appVersion(context: android.content.Context): String = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    info.versionName.orEmpty()
}.getOrDefault("")
@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = TextColor, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(CircleShape)
                .background(if (checked) AppThemeColors.primary else SecondaryTextColor.copy(alpha = 0.35f))
                .clickable { onCheckedChange(!checked) },
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
private fun SourceRow(
    source: String,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = coverSourceTitleRaw(source),
            color = if (enabled) TextColor else SecondaryTextColor,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "↑",
            color = if (canMoveUp) TextColor else SecondaryTextColor.copy(alpha = 0.3f),
            fontSize = 16.sp,
            modifier = Modifier
                .clickable(enabled = canMoveUp) { onMoveUp() }
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Text(
            text = "↓",
            color = if (canMoveDown) TextColor else SecondaryTextColor.copy(alpha = 0.3f),
            fontSize = 16.sp,
            modifier = Modifier
                .clickable(enabled = canMoveDown) { onMoveDown() }
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 24.dp)
                .clip(CircleShape)
                .background(if (enabled) AppThemeColors.primary else SecondaryTextColor.copy(alpha = 0.35f))
                .clickable { onToggle(!enabled) },
            contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}
