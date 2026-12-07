package com.winlator.galbox.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** 基础设施连通性检查：确认 Kotlin + Compose 能在现有 AGP 上编译。 */
@Composable
fun GalboxSmokeTest() {
    Box(Modifier.fillMaxSize()) {
        Text("Galbox")
    }
}