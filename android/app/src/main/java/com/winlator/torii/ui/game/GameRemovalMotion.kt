package com.winlator.torii.ui.game

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.winlator.torii.ui.common.motion.DissolveState
import com.winlator.torii.ui.common.motion.dissolve

@Composable
internal fun Modifier.gameRemovalDust(state: DissolveState?): Modifier = dissolve(
    state,
    listOf(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onSurfaceVariant),
)
