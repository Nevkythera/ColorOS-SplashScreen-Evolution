package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.ButtonMaterial
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

private val UpdateButtonHeight = 56.dp

/**
 * 检查更新页底部主按钮。
 *
 * - **COUI（v544）**：直接用 COUI 原生 [CouiButton]（公开 `Button`），材质显式
 *   [ButtonMaterial.Transparent]（透明材质），按压反馈与 `insideMargin` 全走 COUI 默认，
 *   本文件不再自定义圆角脉冲形变，也不再注入 `couiTouchFeedback`。
 *   - 默认态：透明（[ButtonDefaults.buttonColorsTransparent]）；
 *   - 检查到新更新：[accent=true] 换成强调色（[ButtonDefaults.buttonColorsPrimary]）；
 *   - 下载态：[downloadProgress] 非 null 时，按钮背后用 Canvas 画一层
 *     **撑满宽度**的胶囊色块进度条，配色/裁剪语义与 COUI 原生
 *     `InstallLoadProgress` 一致（track = secondary，progress = primary，
 *     从左向右裁剪推进），但不受它固定 220×44dp 尺寸的约束；进度值经弹簧缓动后绘制。
 *
 * - **M3E（v544）**：高亮配色 + 两段圆角按压形变；当页面进入检测/下载态时，
 *   按钮在 300ms 内淡出（保留布局占位，避免正文跳动），退出该态后淡入。
 *
 * @param accent 是否检查到新版本（决定 COUI 是否切到强调色）
 * @param downloadProgress 下载进度 0..1；非 null 表示处于下载态
 * @param fadeOut M3E 专用：检测/下载期间淡出按钮，COUI 分支忽略。
 */
@Composable
internal fun UpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    downloadProgress: Float? = null,
    fadeOut: Boolean = false,
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiUpdateActionButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            accent = accent,
            downloadProgress = downloadProgress,
        )
    } else {
        M3eUpdateActionButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            fadeOut = fadeOut,
        )
    }
}

/**
 * COUI：原生 CouiButton + 下载态自绘撑满宽度的色块进度条。
 *
 * v544：材质显式指定 [ButtonMaterial.Transparent]。不能再依赖默认 `Auto`——
 * 反编译 COUI 2.1.0 的 `toContentType()` 确认：`Auto` 看到 `Color.Transparent`
 * (alpha=0) 会推导为 `null`（无边框材质），看到强调色 `primary` 会推导为
 * `Primary` 材质并走 shader 路径（检查到更新后崩溃的疑似触发点）。显式
 * `Transparent` 既满足「透明材质」要求，也避开 `Primary` shader 分支。
 */
@Composable
private fun CouiUpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    accent: Boolean,
    downloadProgress: Float?,
) {
    // 下载态只由 downloadProgress 决定，与按钮是否可点击无关：
    // 下载中按钮不可重复点击（enabled=false），但进度色块必须照常显示。
    val downloading = downloadProgress != null

    // v544：下载进度走弹簧缓动，避免分块拷贝回写时色块一格一格生硬跳变。
    val animatedProgress by animateFloatAsState(
        targetValue = (downloadProgress ?: 0f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 300f),
        label = "cse_update_download_progress",
    )

    val transparentColors = ButtonDefaults.buttonColorsTransparent(
        color = Color.Transparent,
        disabledColor = Color.Transparent,
        contentColor = COUITheme.colorScheme.labelPrimary,
        disabledContentColor = COUITheme.colorScheme.labelSecondary,
    )
    val accentColors = ButtonDefaults.buttonColorsPrimary(
        color = COUITheme.colorScheme.primary,
        disabledColor = COUITheme.colorScheme.primary.copy(alpha = 0.38f),
        contentColor = COUITheme.colorScheme.onPrimary,
        disabledContentColor = COUITheme.colorScheme.onPrimary.copy(alpha = 0.38f),
    )
    val colors = when {
        downloading -> transparentColors
        accent && enabled -> accentColors
        else -> transparentColors
    }

    val trackColor = COUITheme.colorScheme.secondary
    val progressColor = COUITheme.colorScheme.primary
    val progressModifier = if (downloading) {
        Modifier.downloadBlockProgress(
            fraction = animatedProgress,
            trackColor = trackColor,
            progressColor = progressColor,
        )
    } else {
        Modifier
    }

    // v544：材质显式 Transparent（不用 Auto，避免被推导成 null/Primary）。
    // 按压反馈与圆角仍走 COUI 原生 Button，不注入自定义 indication。
    CouiButton(
        onClick = onClick,
        colors = colors,
        material = ButtonMaterial.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .height(UpdateButtonHeight)
            .then(progressModifier),
        enabled = enabled,
    ) {
        CouiText(
            text = text,
            color = if (accent && !downloading) {
                COUITheme.colorScheme.onPrimary
            } else {
                COUITheme.colorScheme.labelPrimary
            },
            style = COUITheme.textStyles.bodyXL.copy(fontWeight = FontWeight.Medium),
        )
    }
}

/**
 * 在按钮背后画一层撑满宽度的胶囊色块进度条。
 *
 * 视觉对齐 COUI `InstallLoadProgress` 的默认实现：
 *  - 底层胶囊用 [trackColor]（对应 secondary）；
 *  - 上层按 [fraction] 从左向右裁剪 [progressColor]（对应 primary）色块；
 *  - 色块左端跟随进度、右端钳在按钮右边界，进度 100% 时整条覆盖；
 *  - 圆角半径取高度一半（胶囊），短进度块圆角不超过自身宽度的一半，
 *    避免小进度时色块变成尖角。
 */
private fun Modifier.downloadBlockProgress(
    fraction: Float,
    trackColor: Color,
    progressColor: Color,
): Modifier = this.drawBehind {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@drawBehind

    val capsule = h / 2f
    drawRoundRect(
        color = trackColor,
        topLeft = Offset.Zero,
        size = Size(w, h),
        cornerRadius = CornerRadius(capsule, capsule),
    )

    val p = fraction.coerceIn(0f, 1f)
    val fillW = w * p
    if (fillW > 0.5f) {
        val r = minOf(capsule, fillW / 2f)
        drawRoundRect(
            color = progressColor,
            topLeft = Offset.Zero,
            size = Size(fillW, h),
            cornerRadius = CornerRadius(r, r),
        )
    }
}

/** M3E：高亮配色 + 两段圆角按压形变；检测/下载态 300ms 淡出。 */
@Composable
private fun M3eUpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    fadeOut: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    // v544：按下后由页面切到检测/下载态，这里用 300ms 补间渐变到完全隐藏（alpha=0）。
    // 用 animateFloatAsState 返回的 State 直接驱动 Modifier.alpha()：
    // 既保证 300ms 平滑过渡，又让每帧重组稳定订阅，不会因 lambda 读取遗漏而停在半透明。
    // 只动 alpha 不动可见性/布局，正文与底部间距保持稳定。
    val alpha by animateFloatAsState(
        targetValue = if (fadeOut) 0f else 1f,
        animationSpec = tween(durationMillis = 300),
        label = "cse_update_action_alpha",
    )

    val radius = remember { Animatable(28f) }
    LaunchedEffect(pressed) {
        if (pressed && enabled) {
            radius.animateTo(12f, spring(dampingRatio = 0.86f, stiffness = 1100f))
            radius.animateTo(18f, spring(dampingRatio = 0.62f, stiffness = 300f))
        } else {
            radius.animateTo(28f, spring(dampingRatio = 0.72f, stiffness = 360f))
        }
    }
    val shape = RoundedCornerShape(radius.value.dp)

    val primary = MaterialTheme.colorScheme.primary
    val normalContainer = primary
    val pressedContainer = primary.copy(
        red = primary.red * 0.86f,
        green = primary.green * 0.86f,
        blue = primary.blue * 0.86f,
    )
    val contentColor = MaterialTheme.colorScheme.onPrimary
    val container by animateColorAsState(
        targetValue = if (pressed && enabled) pressedContainer else normalContainer,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "update_action_container",
    )
    val effectiveContainer = if (enabled) container else container.copy(alpha = 0.38f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(UpdateButtonHeight)
            .clip(shape)
            .background(effectiveContainer)
            .alpha(alpha)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = contentColor,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
        )
    }
}
