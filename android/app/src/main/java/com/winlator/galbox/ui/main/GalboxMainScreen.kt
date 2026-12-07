package com.winlator.galbox.ui.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.winlator.R
import com.winlator.galbox.theme.GlassBackground
import com.winlator.galbox.theme.NavWhite
import com.winlator.galbox.theme.SecondaryTextColor
import com.winlator.galbox.ui.GalboxLibraryActions
import com.winlator.galbox.ui.GalboxLibraryHost
import com.winlator.galbox.ui.GalboxLibraryScreen
import com.winlator.galbox.ui.common.NavigationTabIcon
import com.winlator.galbox.ui.settings.GalboxSettingsScreen
import com.winlator.galbox.ui.stats.GalboxStatsScreen

/** 主界面分栏。Galbox 只有 PC 游戏，所以没有 Tyranor 的「引擎 / 工具」两栏。 */
internal enum class GalboxTab(
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
) {
    Games(R.string.galbox_library, R.drawable.ic_home),
    Stats(R.string.galbox_tab_stats, R.drawable.ic_galbox_stats),
    Settings(R.string.galbox_tab_settings, R.drawable.ic_settings),
}

/**
 * 应用外壳：底部悬浮分类栏 + 当前分栏内容。
 *
 * 底部栏样式取自 Tyranor `MainScreen.kt` 的 `DefaultBottomNavigationBar`
 * （[NavigationBar] + 透明选中底板 + 选中态染色动画），只是换成悬浮圆角白条。
 */
@Composable
fun GalboxMainScreen(host: GalboxLibraryHost, actions: GalboxLibraryActions) {
    var index by rememberSaveable { mutableIntStateOf(0) }

    GlassBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            Box(Modifier.weight(1f)) {
                when (GalboxTab.entries[index]) {
                    GalboxTab.Games -> GalboxLibraryScreen(host, actions)
                    GalboxTab.Stats -> GalboxStatsScreen(host.games.value)
                    GalboxTab.Settings -> GalboxSettingsScreen()
                }
            }
            BottomBar(selectedIndex = index, onSelect = { index = it })
        }
    }
}

@Composable
private fun BottomBar(selectedIndex: Int, onSelect: (Int) -> Unit) {
    val unselected = SecondaryTextColor
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        NavigationBar(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(24.dp)),
            containerColor = NavWhite,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            GalboxTab.entries.forEachIndexed { i, tab ->
                val selected = selectedIndex == i
                val label = stringResource(tab.labelRes)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(i) },
                    icon = {
                        NavigationTabIcon(
                            iconRes = tab.iconRes,
                            contentDescription = label,
                            selected = selected,
                            unselectedColor = unselected,
                            selectedColor = MaterialTheme.colorScheme.primary,
                            animationLabel = "galboxTabIcon$i",
                        )
                    },
                    label = { Text(label) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = Color.Transparent,
                        unselectedIconColor = unselected,
                        unselectedTextColor = unselected,
                    ),
                )
            }
        }
    }
}