package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppLocale
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppThemeMode
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding.OnboardingScreen

/**
 * v556：CSE 启动引导入口 —— 严格复刻 ONextBox C17 激活流程的 8 页。
 *
 * OnboardingScreen 内部已用 `COUITheme(controller = ThemeController(Light))`
 * 强制浅色 COUI，不受 App 的 M3E/深色选择影响，符合"引导强制 COUI"要求。
 * 语言/主题/风格三页的选择用本地状态承接（引导流程演示），完成后由
 * [onFinished] 写 CSE 的完成标记并放行首页。
 */
@Composable
fun CseStartupGuide(
    onFinished: () -> Unit,
    onExitApp: () -> Unit,
) {
    var languageTag by remember { mutableStateOf(AppLocale.LANGUAGE_SYSTEM) }
    var uiStyle by remember { mutableStateOf(AppUiStyle.ColorOs) }
    var themeMode by remember { mutableStateOf(AppThemeMode.System) }

    OnboardingScreen(
        appLanguageTag = languageTag,
        onAppLanguageChange = { languageTag = it },
        appUiStyle = uiStyle,
        onAppUiStyleChange = { uiStyle = it },
        appThemeMode = themeMode,
        onAppThemeModeChange = { themeMode = it },
        onDestinationPreparationRequested = {},
        onActivationCommitted = { onFinished() },
        onExitFinished = onExitApp,
    )
}
