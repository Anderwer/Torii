package com.winlator.torii.ui.common.motion

/** 平滑步进（3x² − 2x³），输入夹到 [0, 1]。 */
internal fun smoothStep01(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 把 x 从 [a, b] 映射到 [0, 1] 后做 smoothstep。 */
internal fun smoothStepRange(x: Float, a: Float, b: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 线性插值，不夹 t。 */
internal fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun fract(x: Float): Float = x - kotlin.math.floor(x)
