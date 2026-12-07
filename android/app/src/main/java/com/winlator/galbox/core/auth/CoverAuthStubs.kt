package com.winlator.galbox.core.auth

import android.content.Context

/**
 * Hikarinagi 账号的最小替身。
 *
 * 封面来源里 Hikarinagi 需要登录令牌才能搜索；Galbox 不做账号体系，
 * 所以这里永远是「未登录」，调用方会按 `HIKARINAGI_AUTH_MISSING` 优雅跳过。
 * 保留这几个类型是为了让移植过来的 `HikarinagiCoverSource` 原样不动。
 */
enum class HikarinagiAuthError { EXPIRED, NETWORK, UNKNOWN }

sealed interface HikarinagiAccessTokenResult {
    data class Success(val accessToken: String) : HikarinagiAccessTokenResult
    data object ConfigMissing : HikarinagiAccessTokenResult
    data object RefreshFailed : HikarinagiAccessTokenResult
}

data class HikarinagiAuthStatus(val authorized: Boolean = false, val needsReauth: Boolean = false)

object HikarinagiAuthStore {
    /** 账号状态变化计数：Galbox 恒为 0，界面订阅它只是为了对齐 Tyranor 的重组口径。 */
    val statusVersion: kotlinx.coroutines.flow.StateFlow<Long> =
        kotlinx.coroutines.flow.MutableStateFlow(0L)

    fun getStatus(@Suppress("UNUSED_PARAMETER") context: Context): HikarinagiAuthStatus = HikarinagiAuthStatus()

    fun markNeedsReauthIfAccessTokenMatches(
        @Suppress("UNUSED_PARAMETER") context: Context,
        @Suppress("UNUSED_PARAMETER") accessToken: String?,
        @Suppress("UNUSED_PARAMETER") error: String?,
    ) = Unit
}

object HikarinagiAuthService {
    fun getValidAccessToken(@Suppress("UNUSED_PARAMETER") context: Context): String? = null

    fun getValidAccessTokenResult(
        @Suppress("UNUSED_PARAMETER") context: Context,
    ): HikarinagiAccessTokenResult = HikarinagiAccessTokenResult.ConfigMissing
}

/** 未钤 NextMoe 账号的替身（同上，Galbox 不做账号体系）。 */
object NextMoeAuthStore {
    data class Status(val authorized: Boolean = false, val needsReauth: Boolean = false)

    fun getStatus(@Suppress("UNUSED_PARAMETER") context: Context): Status = Status()
}

object NextMoeAuthService {
    fun getValidAccessToken(@Suppress("UNUSED_PARAMETER") context: Context): String? = null
}