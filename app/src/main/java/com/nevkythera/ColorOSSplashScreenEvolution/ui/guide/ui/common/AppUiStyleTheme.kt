package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import androidx.compose.runtime.compositionLocalOf

/**
 * v556：严格复刻 ONextBox 引导流程只固定使用 COUI 17 外观。
 *
 * ONextBox 原版在这里注入了私有 `LocalCouiCardShape` / MaterialTheme 桥接，
 * 但 CSE 当前 COUI 2.1.0 没有这些 API，且引导页也不使用 ONextBox 的设置页主题。
 * 这里只保留 [AppUiTokens] 需要的两个 CompositionLocal，避免引入不存在的符号。
 */
val LocalAppUiStyle = compositionLocalOf { AppUiStyle.ColorOs }
internal val LocalSmootherCardCorners = compositionLocalOf { false }
