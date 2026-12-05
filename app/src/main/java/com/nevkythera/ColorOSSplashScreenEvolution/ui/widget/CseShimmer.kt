package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalCouiMonet
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalSystemMonetColors
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 扫光节奏常量（Wear OS M3 `placeholderShimmer` 行为移植，v548）。
 *
 * v551：**不再有全局帧时钟**。`Modifier.cseShimmer` 现在用
 * [rememberInfiniteTransition] 自行播放 —— 每个实例从它第一次显示起就从 0 开始，
 * 相位不再由 `SystemClock` / `withFrameMillis` 的绝对时间决定。这样"显示即从 0
 * 开始"，也避免多实例因挂载时刻不同而相位错乱。
 *
 * 节奏：800ms 扫光 + 2000ms 静止（周期 2800ms）。导出 [PERIOD_MS] 供页面在
 * "结果过早返回"时决定要等多久再显示正文（至少跑完一轮扫光）。
 */
object CseShimmerClock {
    const val SWEEP_MS = 800L
    const val GAP_MS = 2000L
    const val PERIOD_MS = SWEEP_MS + GAP_MS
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
 * 静止间隔内只留原内容、不画亮带。
 *
 * v551 两点改动：
 *  1. **显示即从 0 开始**：改用 [rememberInfiniteTransition] 自驱，不再读全局帧时钟；
 *  2. **亮带单独按形状绘制**：把亮带渐变直接填充进 `shape` 生成的圆角路径，不再套住整条
 *     modifier 链 —— 正文列表文字不会被卡片圆角裁切（用户明确要求），而扫光本身被圆角裁切。
 */
@Composable
fun Modifier.cseShimmer(shape: Shape): Modifier {
    val highlight = cseShimmerHighlight()
    val transparent = highlight.copy(alpha = 0f)
    // 从组件首次显示起从 0 播放；0..SWEEP_MS 扫过，之后到周期末停在 1f
    // （亮带中心 2w 在可视区外 = 静止间隔），下一轮 Restart 回 0f 时跳变不可见。
    val progress = rememberInfiniteTransition(label = "cse_shimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = CseShimmerClock.PERIOD_MS.toInt()
                0f at 0
                1f at CseShimmerClock.SWEEP_MS.toInt()
                1f at CseShimmerClock.PERIOD_MS.toInt()
            },
            repeatMode = RepeatMode.Restart,
        ),
        label = "cse_shimmer_progress",
    )
    return this.drawWithContent {
        drawContent()
        // draw 阶段读取 State：只触发重绘、不触发上层重组。
        val p = progress.value
        if (p >= 1f) return@drawWithContent
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawWithContent
        val centerX = -w + (w * 3f) * p
        val halfBand = w * SHIMMER_BAND_HALF_RATIO
        val brush = Brush.linearGradient(
            colors = listOf(transparent, highlight, transparent),
            start = Offset(centerX - halfBand, 0f),
            end = Offset(centerX + halfBand, h),
        )
        // 把亮带渐变直接填充到 shape 对应的圆角路径里：亮带本身被圆角裁切，
        // 而正文文字仍是普通 drawContent()，不会被卡片圆角裁切。
        // Compose UI 1.13 移除了 DrawScope.clip(shape)，这里用 createOutline + drawPath
        // 实现同一效果，且只作用于亮带这一层。
        val outline = shape.createOutline(size, layoutDirection, this)
        val bandPath = when (outline) {
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Generic -> outline.path
        }
        drawPath(path = bandPath, brush = brush)
    }
}

private const val SHIMMER_HIGHLIGHT_ALPHA = 0.18f
private const val SHIMMER_BAND_HALF_RATIO = 0.45f
