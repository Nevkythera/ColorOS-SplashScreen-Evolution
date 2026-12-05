package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.suqi8.coui.kmp.basic.BasicComponent

/**
 * v556：ONextBox 原版 ColorOS 17 对话框依赖一整套私有视觉 View / 动画类，
 * CSE 严格复刻的引导流程并不显示该对话框，只有 [SettingsComponents] 通过
 * [LocalColorOsDialogContent] / [ColorOsDialogChoice] 保留了结构兼容入口。
 *
 * 这里裁剪为 COUI 原生 [BasicComponent] 行，避免把 ONextBox 私有材质依赖带进工程。
 */
internal val LocalColorOsDialogContent = staticCompositionLocalOf { false }

@Composable
internal fun ColorOsDialogChoice(
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        summary = summary.takeIf { it.isNotBlank() },
        onClick = onClick,
    )
}
