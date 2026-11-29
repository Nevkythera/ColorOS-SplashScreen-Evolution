package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
