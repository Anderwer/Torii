package com.winlator.torii.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 组件圆角统一入口：数值由应用设置「应用圆角调整」统一控制（5..50dp，十档），
 * 与外观风格无关——默认、复古玻璃与白雾玻璃共用同一个圆角。
 * 所有卡片/条目/弹窗/抽屉等「组件级」圆角必须引用本文件，不再散落字面量。
 * 例外：顶栏图标 6dp（TopBarIcon）、搜索框胶囊（CircleShape）。
 */
val AppComponentShape: Shape
    get() = RoundedCornerShape(AppThemeColors.appCornerRadius.dp)

/** Miuix 组件（MiuixCard 等）以 Dp 接收圆角，使用本值保证与 [AppComponentShape] 同源。 */
val AppComponentCornerRadius: Dp
    get() = AppThemeColors.appCornerRadius.dp

/** 底部抽屉顶部圆角（仅上方两角），与 [AppComponentShape] 同源。 */
val AppSheetTopShape: Shape
    get() = RoundedCornerShape(
        topStart = AppThemeColors.appCornerRadius.dp,
        topEnd = AppThemeColors.appCornerRadius.dp,
    )
