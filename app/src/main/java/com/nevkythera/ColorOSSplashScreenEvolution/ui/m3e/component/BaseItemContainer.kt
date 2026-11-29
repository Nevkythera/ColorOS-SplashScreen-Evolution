package com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 复刻自 Amalor 的 BaseItemContainer —— 单个设置项的外层容器。
 * 使用 surfaceBright 底色 + 由 SegmentedColumn 下发的连接圆角（LocalSegmentedItemShape）。
 * 仅作 UI 库引入，保留全部控件（含未使用项）。
 */
@Composable
fun BaseItemContainer(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val baseShape = LocalSegmentedItemShape.current
    val backgroundColor = MaterialTheme.colorScheme.surfaceBright

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = backgroundColor,
        shape = baseShape,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}
