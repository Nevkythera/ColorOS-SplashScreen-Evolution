package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalCouiMonet
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalSystemMonetColors
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * CSE 全局同步扫光时钟（Wear OS M3 `placeholderShimmer` 行为移植，v548）。
 *
 * 两点关键行为与官方一致：
 * 1. 节奏：800ms 扫光 + 2000ms 静止间隔（周期 2800ms）；
 * 2. 同步：所有 [Modifier.cseShimmer] 在 draw 阶段读同一个全局帧时钟，整屏一起闪、
 *    一起停，不会各卡片此起彼伏；读时钟发生在 draw 阶段，只触发重绘、不触发上层重组。
 *
 * 由 [CseShimmerHost] 在需要扫光的页面（当前为检查更新页）顶层每帧写入。
 */
object CseShimmerClock {
    const val SWEEP_MS = 800L
    const val GAP_MS = 2000L
    const val PERIOD_MS = SWEEP_MS + GAP_MS

    /** 全局共享的帧时间（单调时钟，ms）。 */
    val frameMs = mutableLongStateOf(0L)

    /**
     * 当前扫光进度：-1f = 静止间隔（不画亮带）；0f..1f = 800ms 扫光进度（线性）。
     */
    fun progress(): Float {
        val phase = frameMs.longValue % PERIOD_MS
        return if (phase < SWEEP_MS) phase.toFloat() / SWEEP_MS else -1f
    }
}

/**
 * 全局唯一的扫光帧时钟驱动，挂在检查更新页 setContent 顶层。
 * 自身不发射 UI，只让所有 [Modifier.cseShimmer] 在 draw 阶段读到同一时钟。
 */
@Composable
fun CseShimmerHost() {
    LaunchedEffect(Unit) {
        while (true) {
            withFrameMillis { now -> CseShimmerClock.frameMs.longValue = now }
        }
    }
}

/**
 * 扫光条取色（v548）：
 * - M3E（本身即系统莫奈取色）：跟随 `MaterialTheme.colorScheme.primary`，浅色档为深色、深色档为浅色；
 * - COUI + 莫奈开启：跟随系统莫奈 primary（`LocalSystemMonetColors`），深浅自适应；
 * - COUI 非莫奈：中性色（浅色档深灰、深色档白），不带色相。
 */
@Composable
fun cseShimmerHighlight(): Color {
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI
    val base = when {
        !isCoui -> MaterialTheme.colorScheme.primary
        LocalCouiMonet.current ->
            LocalSystemMonetColors.current?.primary ?: COUITheme.colorScheme.primary
        else -> if (COUITheme.colorScheme.isDark) Color.White else Color(0xFF1C1B1F)
    }
    return base.copy(alpha = SHIMMER_HIGHLIGHT_ALPHA)
}

/**
 * 斜向柔光扫过卡片：亮带中心从 -w 匀速扫到 2w（两端都在可视区外，循环重启动时跳变不可见），
 * 静止间隔内只留原内容、不画亮带。按 [shape] 裁剪，透明背景卡片下同样有效。
 *
 * 注意：底色/内容务必放在本 modifier 的「内容」里（链式写在它之前会被 clip 绕开）。
 */
@Composable
fun Modifier.cseShimmer(shape: Shape): Modifier {
    val highlight = cseShimmerHighlight()
    val transparent = highlight.copy(alpha = 0f)
    return this
        .clip(shape)
        .drawWithContent {
            drawContent()
            val progress = CseShimmerClock.progress()
            if (progress < 0f) return@drawWithContent
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@drawWithContent
            val centerX = -w + (w * 3f) * progress
            val halfBand = w * SHIMMER_BAND_HALF_RATIO
            val brush = Brush.linearGradient(
                colors = listOf(transparent, highlight, transparent),
                start = Offset(centerX - halfBand, 0f),
                end = Offset(centerX + halfBand, h),
            )
            drawRect(brush = brush)
        }
}

private const val SHIMMER_HIGHLIGHT_ALPHA = 0.18f
private const val SHIMMER_BAND_HALF_RATIO = 0.45f
