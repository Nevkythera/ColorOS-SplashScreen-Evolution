package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import androidx.compose.animation.core.EaseIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeProgressive

/**
 * 顶栏**渐变模糊**样式 —— 严格照搬 MCGA（JiaGuZhuangZhi/MCGA）gustate 顶栏实现，
 * 经 Nevelvlek 项目验证可用（ haze 2.0.0-alpha03）：
 *
 * ```
 * Box(Modifier.hazeEffect(state) {
 *     blurEffect {
 *         style = topBarBlurStyle      // 不透明底色 + 24dp 半径，**不带 tint**
 *         progressive = topBarProgressive  // verticalGradient(EaseIn, 1f → 0f)
 *     }
 * })
 * ```
 *
 * ## 为什么用 haze 原生 progressive，而不是逐层 hazeEffect
 * 逐层方案把顶栏切成 6 段、每段一个独立 `hazeEffect`，想用「半径从大到小」模拟上糊下淡。
 * 真机上每段各自采样、各自模糊再叠加，视觉上为**整条均匀模糊（全模糊）**，梯度完全看不出来。
 * MCGA 用的是 haze 原生支持的 [HazeProgressive]：整个 effect 只有**一个** blur 采样，
 * 再叠一层「顶部强度 1 → 底部强度 0」的 alpha 蒙版 —— 上部全糊、下部逐渐透出清晰内容，
 * 这才是真正的「上糊下淡」。haze 2.0 走 RenderEffect 真渐变路径，minSdk 33 下不会降级。
 *
 * ## 不要半透明 scrim
 * 规范：**不要** MCGA `baseBlurStyle` 里那层 `HazeColorEffect.tint`（半透明染色蒙版）。
 * 因此 [topBarHazeBlurStyle] 只设不透明 [backgroundColor] + [HazeBlurStyle.blurRadius]，
 * `colorEffect` 留空（HazeBlurStyle 默认 null → 不染色）。
 *
 * ## 底色必须是页面背景色（否则折叠后「灰色遮罩」）
 * haze 渲染管线里 [backgroundColor] 会被作为**不透明底色**画进模糊 layer 最底层；
 * [HazeProgressive] 的渐变掩码在 SKSL 中只做 `mix(0, blurRadius, intensity)`，
 * **只调制模糊半径、不改变底色 alpha**。因此渐变到底部（intensity→0、模糊半径→0）时，
 * 透出的正是这层不透明底色。若底色用偏灰的 surfaceContainerHigh，与页面 surfaceContainer 有色差，
 * 折叠后整条玻璃就呈一层灰色遮罩。
 * 修法：底色统一传页面背景色（语义 surfaceContainer），与 MCGA `gustateColors.background` 一致 →
 * 渐变透明处与页面背景无缝衔接，无遮罩。
 */
private const val TOP_BAR_BLUR_RADIUS_DP = 24

/**
 * 顶栏模糊样式：不透明底色 + 24dp 模糊半径，**不设置 colorEffect**（无半透明 scrim）。
 *
 * @param containerColor 模糊区域背后绘制的不透明底色（语义 surface 色），由调用方经主题下发。
 */
fun topBarHazeBlurStyle(containerColor: Color): HazeBlurStyle = HazeBlurStyle(
    backgroundColor = containerColor,
    // 显式 colorEffects=null 消歧义（两个构造器重载），同时表达「不染色、无 scrim」。
    colorEffects = null,
    blurRadius = TOP_BAR_BLUR_RADIUS_DP.dp,
)

/**
 * 顶栏渐变蒙版：顶部强度 1（全糊）→ 底部强度 0（完全透出清晰内容），[EaseIn] 缓动。
 * 与 MCGA `GustateBlurStyles.topBarBlurProgressive()` 参数一致（vertical / 1f → 0f）。
 */
fun topBarHazeProgressive(): HazeProgressive.LinearGradient =
    HazeProgressive.verticalGradient(
        easing = EaseIn,
        startY = 0f,
        startIntensity = 1f,
        endY = Float.POSITIVE_INFINITY,
        endIntensity = 0f,
    )

/**
 * 底栏渐变蒙版：**上浅下糊**，且渐变过渡范围非常小。
 *
 * 与顶栏（上糊下淡）方向相反：底栏顶部几乎不糊（强度 0，图标下方内容清晰），
 * 在 [transitionPx] 这一小段内迅速升到全糊（强度 1），之下保持全糊。
 * haze 的 startY/endY 是**像素坐标**，[transitionPx] 由调用方按 density 换算
 * （传一个很小的 dp 值，如 6dp → px），即可把过渡收窄到一条细带。
 */
fun navBarHazeProgressive(transitionPx: Float): HazeProgressive.LinearGradient =
    HazeProgressive.verticalGradient(
        easing = EaseIn,
        startY = 0f,
        startIntensity = 0f,
        endY = transitionPx,
        endIntensity = 1f,
    )
