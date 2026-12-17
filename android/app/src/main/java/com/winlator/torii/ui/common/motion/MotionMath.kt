package com.winlator.torii.ui.common.motion

/** 把 x 从 [a, b] 映射到 [0, 1] 后做 smoothstep。 */
internal fun smoothStepRange(x: Float, a: Float, b: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun fract(x: Float): Float = x - kotlin.math.floor(x)
