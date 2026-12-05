package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.CompProgressIndicator

/**
 * 应用列表加载指示器（v524 按主题分流）。
 *
 * - COUI：COUI 官方 [CompProgressIndicator]（ColorOS 17 旋转环 + 阻尼动画）；
 * - M3E：保留原 M3E [LoadingIndicator]。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThemedLoadingIndicator(modifier: Modifier = Modifier) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CompProgressIndicator(modifier = modifier)
    } else {
        LoadingIndicator(modifier = modifier)
    }
}

private val M3eLoadingBarHeight = 8.dp

/**
 * v544：检查更新页专用的 **M3E 变形加载条**。
 *
 * 底层直接走 Material 3 Expressive 的 [LinearWavyProgressIndicator]：
 * - [progress] 为 null：不确定态（检测更新中），波浪往返；
 * - [progress] 非 null：确定态（下载中），按 0..1 推进并保留波浪形变。
 *
 * 只用于 M3E 主题；COUI 的下载进度仍走 `CouiButton` 背后的自绘色块条。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun M3eMorphLoadingBar(
    progress: Float?,
    modifier: Modifier = Modifier,
) {
    val barModifier = modifier
        .fillMaxWidth()
        .height(M3eLoadingBarHeight)
    val indicatorColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)

    if (progress == null) {
        LinearWavyProgressIndicator(
            modifier = barModifier,
            color = indicatorColor,
            trackColor = trackColor,
        )
    } else {
        LinearWavyProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = barModifier,
            color = indicatorColor,
            trackColor = trackColor,
        )
    }
}
