package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppLocale
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppThemeMode
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding.OnboardingScreen
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager

/**
 * CSE 启动引导入口 —— 严格复刻 ONextBox C17 激活流程的 8 页。
 *
 * OnboardingScreen 内部始终固定浅色 COUI，不受主界面 M3E/COUI 选择影响。
 * 引导页里选择的语言、外观风格和深浅模式会写入 CSE 配置，进入主界面后生效。
 */
@Composable
fun CseStartupGuide(
    onDestinationPreparationRequested: (Boolean) -> Unit,
    onAppearanceApplied: (AppUiStyle, AppThemeMode) -> Unit,
    onFinished: () -> Unit,
    onExitApp: () -> Unit,
) {
    val context = LocalContext.current
    val configStore = remember(context) { ConfigStore(context) }

    var languageTag by remember(context) {
        mutableStateOf(
            when (LocaleManager.resolveTag(context)) {
                "zh-CN" -> AppLocale.LANGUAGE_ZH_CN
                "en" -> AppLocale.LANGUAGE_EN
                else -> AppLocale.LANGUAGE_SYSTEM
            },
        )
    }
    var uiStyle by remember(context) {
        mutableStateOf(
            if (configStore.read().uiTheme == CseConfig.UI_THEME_COUI) {
                AppUiStyle.ColorOs
            } else {
                AppUiStyle.Material3
            },
        )
    }
    var themeMode by remember { mutableStateOf(AppThemeMode.System) }
    var themeColorPreset by remember(context) {
        mutableStateOf(configStore.read().themeColorPreset)
    }

    OnboardingScreen(
        appLanguageTag = languageTag,
        onAppLanguageChange = { tag ->
            languageTag = tag
            // 引导页自己的本地化立即跟随；主应用语言设置也同步持久化。
            AppLocale.setSelectedLanguageTag(context, tag)
            LocaleManager.persist(
                context,
                when (tag) {
                    AppLocale.LANGUAGE_ZH_CN -> LocaleManager.SIMPLIFIED_CHINESE
                    AppLocale.LANGUAGE_EN -> LocaleManager.ENGLISH
                    else -> LocaleManager.FOLLOW_SYSTEM
                },
            )
        },
        appUiStyle = uiStyle,
        onAppUiStyleChange = { style ->
            uiStyle = style
            configStore.setUiTheme(
                if (style == AppUiStyle.Material3) {
                    CseConfig.UI_THEME_M3E
                } else {
                    CseConfig.UI_THEME_COUI
                },
            )
            onAppearanceApplied(style, themeMode)
        },
        appThemeMode = themeMode,
        onAppThemeModeChange = { mode ->
            themeMode = mode
            onAppearanceApplied(uiStyle, mode)
        },
        themeColorPreset = themeColorPreset,
        onThemeColorPresetChange = { preset ->
            themeColorPreset = preset
            configStore.setThemeColorPreset(preset)
            onAppearanceApplied(uiStyle, themeMode)
        },
        onDestinationPreparationRequested = onDestinationPreparationRequested,
        onActivationCommitted = { onFinished() },
        onExitFinished = onExitApp,
    )
}
