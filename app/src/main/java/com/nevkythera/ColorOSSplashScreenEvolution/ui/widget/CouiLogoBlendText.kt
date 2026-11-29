package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.suqi8.coui.kmp.blur.BlendColorEntry
import io.github.suqi8.coui.kmp.blur.BlurBlendMode
import io.github.suqi8.coui.kmp.blur.BlurDefaults

/**
 * COUI 官方 Demo「Foreground Blur → Blend Mode: Logo Blend」的染色配方
 * （逐字取自 compose-coui-ui `example/.../component/BlurSection.kt`
 * 的 `ForegroundBlurDemo.logoBlend`）。
 *
 * 这张配方是 foreground blur 能同时做到「文字可见 + 强染色」的关键：
 * 三条 blend 依次叠加 ColorBurn / LinearLight / Lab，把采样到的背景色
 * 压暗、提亮再映射成高饱和的 logo 色。v530 只用了裸 `BlendMode.DstIn`
 * 而没有这张配方，结果镂空出的模糊层接近全透明 —— 标题才「完全不显示」。
 */
@Composable
fun couiLogoBlendColors(): List<BlendColorEntry> {
    val isDark = isSystemInDarkTheme()
    return if (isDark) {
        listOf(
            BlendColorEntry(Color(0xe6a1a1a1), BlurBlendMode.ColorDodge),
            BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
            BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
        )
    } else {
        listOf(
            BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
            BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
            BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
        )
    }
}

/** Demo 同款模糊半径（200px）。 */
internal const val CouiLogoBlurRadius = 200f

/** Demo 同款噪点系数（COUI 默认值）。 */
internal val CouiLogoNoiseCoefficient: Float get() = BlurDefaults.NoiseCoefficient
