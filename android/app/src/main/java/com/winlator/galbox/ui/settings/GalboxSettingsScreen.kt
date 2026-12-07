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
import com.winlator.galbox.update.ToriiUpdater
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
    val defaultPrefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    var absoluteTouch by remember { mutableStateOf(defaultPrefs.getBoolean(KEY_ABSOLUTE_TOUCH, true)) }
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

        Section(stringResource(R.string.galbox_settings_input)) {
            ChipRow(
                label = stringResource(R.string.galbox_settings_touch_mode),
                options = listOf(
                    "absolute" to stringResource(R.string.galbox_settings_touch_absolute),
                    "touchpad" to stringResource(R.string.galbox_settings_touch_touchpad),
                ),
                selected = if (absoluteTouch) "absolute" else "touchpad",
                onSelect = { value ->
                    absoluteTouch = value == "absolute"
                    // 容器那边（XServerDisplayActivity）读的是默认 SharedPreferences，这里必须写同一份。
                    defaultPrefs.edit().putBoolean(KEY_ABSOLUTE_TOUCH, absoluteTouch).apply()
                },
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
            Box(
                Modifier
                    .padding(vertical = 14.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(SecondaryTextColor.copy(alpha = 0.15f))
            )
            UpdateBlock(context)
        }

        Spacer(Modifier.height(28.dp))
    }
}

private val ThemeSwatches = listOf(
    "#307DEF", "#2E7D78", "#9A6C1A", "#C6443C", "#7E57C2", "#43A047",
)

/** 触控方式：true = 直接触控（绝对坐标），false = 触控板（相对位移）。XServerDisplayActivity 读同一个 key。 */
private const val KEY_ABSOLUTE_TOUCH = "absolute_touch"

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

/* ────────────────────────────── 应用更新 ────────────────────────────── */

private sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data class Latest(val current: String) : UpdateUi
    data class Available(
        val release: ToriiUpdater.Release,
        val current: String,
        val prefix: String,
    ) : UpdateUi
    data class Downloading(val progress: Int) : UpdateUi
    /** 检查到新版本，但系统还没允许「安装未知应用」：授权回来后按钮仍是「立即更新」。 */
    data class NeedPermission(
        val release: ToriiUpdater.Release,
        val prefix: String,
    ) : UpdateUi
    data class Failed(val message: String) : UpdateUi
}

/**
 * 「检查更新 → 下载 → 覆盖安装」三段式，全在一个行内完成。
 *
 * <p>覆盖安装不会清数据：新 APK 用同一把密钥签名，系统按升级处理，容器和游戏都留着。
 */
@Composable
private fun UpdateBlock(context: android.content.Context) {
    var state by remember { mutableStateOf<UpdateUi>(UpdateUi.Idle) }

    fun startCheck() {
        state = UpdateUi.Checking
        ToriiUpdater.check(context) { result ->
            state = when (result) {
                is ToriiUpdater.CheckResult.Available -> UpdateUi.Available(result.release, result.current, result.prefix)
                is ToriiUpdater.CheckResult.Latest -> UpdateUi.Latest(result.current)
                is ToriiUpdater.CheckResult.Failed -> UpdateUi.Failed(result.message)
            }
        }
    }

    fun startDownload(release: ToriiUpdater.Release, prefix: String) {
        if (!ToriiUpdater.canInstall(context)) {
            // 授权页回来后按钮还是「立即更新」，不用从「重新检查」再来一遍。
            ToriiUpdater.openInstallPermissionSettings(context)
            state = UpdateUi.NeedPermission(release, prefix)
            return
        }
        state = UpdateUi.Downloading(0)
        ToriiUpdater.download(
            context = context,
            release = release,
            prefix = prefix,
            onProgress = { state = UpdateUi.Downloading(it) },
            onDone = { file ->
                state = UpdateUi.Idle
                runCatching { ToriiUpdater.install(context, file) }
            },
            onFailed = { state = UpdateUi.Failed(it) },
        )
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.galbox_settings_update),
                color = TextColor,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(4.dp))
            val failed = state is UpdateUi.Failed
            Text(
                text = when (val current = state) {
                    is UpdateUi.Idle -> stringResource(R.string.galbox_update_hint)
                    is UpdateUi.Checking -> stringResource(R.string.galbox_update_checking)
                    is UpdateUi.Latest -> stringResource(R.string.galbox_update_latest, current.current)
                    is UpdateUi.Available -> stringResource(
                        R.string.galbox_update_found,
                        current.release.version,
                        formatSize(current.release.sizeBytes),
                    )
                    is UpdateUi.NeedPermission -> stringResource(R.string.galbox_update_need_permission)
                    is UpdateUi.Downloading -> stringResource(R.string.galbox_update_downloading, current.progress)
                    is UpdateUi.Failed -> current.message
                },
                color = if (failed) Color(0xFFC6443C) else SecondaryTextColor,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.size(12.dp))
        val action: (() -> Unit)? = when (val current = state) {
            is UpdateUi.Idle, is UpdateUi.Latest, is UpdateUi.Failed -> ({ startCheck() })
            is UpdateUi.Available -> ({ startDownload(current.release, current.prefix) })
            is UpdateUi.NeedPermission -> ({ startDownload(current.release, current.prefix) })
            else -> null
        }
        if (action != null) {
            Box(
                modifier = Modifier
                    .clip(AppComponentShape)
                    .background(AppThemeColors.primary)
                    .clickable { action() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = when (state) {
                        is UpdateUi.Available, is UpdateUi.NeedPermission -> stringResource(R.string.galbox_update_action_update)
                        is UpdateUi.Idle -> stringResource(R.string.galbox_update_action_check)
                        else -> stringResource(R.string.galbox_update_action_recheck)
                    },
                    color = Color.White,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes <= 0 -> "—"
    bytes >= 1024L * 1024L * 1024L -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format("%d KB", bytes / 1024)
}
