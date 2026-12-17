package com.winlator.torii.ui.common.motion

import android.app.Activity
import android.content.Context
import com.winlator.torii.theme.AppThemeColors

/** 弹窗 / 抽屉窗口定位宿主 Activity 的工具。 */
object PageTransitions {
    /** 尝试从任意 Context 找到 Activity。 */
    fun findActivity(context: Context): Activity? {
        var c: Context? = context
        while (c is android.content.ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }
}

/** 页面被新页面盖住时的压暗上限。 */
internal fun pageDimMaxAlpha(): Float =
    if (AppThemeColors.isDark || AppThemeColors.hasDarkBackdrop) 0.45f else 0.24f
