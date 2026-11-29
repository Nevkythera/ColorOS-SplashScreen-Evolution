package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import androidx.compose.runtime.compositionLocalOf

/**
 * 应用当前 UI 风格（v519 新增）。
 *
 * 基础 widget（SplicedColumnGroup / OptionWidget / SwitchWidget 等）读取它，
 * 决定内部渲染 Material 3 Expressive 控件还是 COUI 17 控件。调用方无需感知主题，
 * 全部通过设置页的一次性开关切换。
 */
enum class AppUiStyle { M3E, COUI }

/** 由 [AppTheme] 在主题入口处提供；默认值 M3E 保证预览/单测等无主题环境不崩。 */
val LocalAppUiStyle = compositionLocalOf { AppUiStyle.M3E }

/**
 * v520：当前是否启用了 COUI 莫奈取色，由 [AppTheme] 在主题入口处透传。
 *
 * 供关于页双几何图形取色使用：COUI 主题且**未**开莫奈时改用 COUI 默认淡蓝，
 * 避免沿用 `secondaryContainer`（在 COUI 固定色板下与卡片/背景同色导致图形隐形）。
 */
val LocalCouiMonet = compositionLocalOf { false }
