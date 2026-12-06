@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.cardIconTint
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.ButtonMaterial
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

private val UpdateButtonHeight = 56.dp

/**
 * 检查更新页底部主按钮。
 *
 * - **COUI**：直接用 COUI 官方 [CouiButton]（公开 `Button`），使用
 *   [ButtonMaterial.Transparent] 半透明材质：填充色为对应 token 的低透明度版本，
 *   官方材质层（边缘光、内阴影、触摸聚光）照常绘制，只是不替换成 backdrop 模糊。
 *   按压反馈与 `insideMargin` 仍走 COUI 默认。
 *   - **关键**：显式关闭 `materialBackdrop`（backdrop 模糊采样）。本按钮位于 [LargeTitlePage]
 *     的 `couiTopBackdrop` 记录端子树内，若开启采样会采样祖先记录端，形成 RenderNode
 *     自引用环 → RenderThread prepareTree 无限递归 → 栈溢出（一进检查更新页就崩）。
 *     关闭后仍保留 Transparent 材质的 shader 视觉，只是不做背景模糊采样。
 *   - 默认态：secondary token 半透明填充；
 *   - 检查到新更新：[accent=true] 换成 primary token 半透明填充；
 *   - 下载态：[downloadProgress] 非 null 时，按钮背后用 Canvas 画一层
 *     **撑满宽度**的胶囊色块进度条，配色/裁剪语义与 COUI 原生
 *     `InstallLoadProgress` 一致（track = secondary，progress = primary，
 *     从左向右裁剪推进），但不受它固定 220×44dp 尺寸的约束；进度值经弹簧缓动后绘制。
 *
 * - **M3E**：高亮配色恒定不变，只保留两段圆角按压形变；
 *   不再随检测/下载状态淡出，避免「检测到更新后按钮变透明」；
 *   检测中按钮内部改用 M3E 几何图形 [LoadingIndicator]，不再显示「请稍候」文本。
 *
 * @param accent 是否检查到新版本（决定 COUI 是否切到强调色）
 * @param downloadProgress 下载进度 0..1；非 null 表示处于下载态
 * @param checking v552：是否正在检查更新；COUI 下用无限进度圈替换按钮文字
 */
@Composable
internal fun UpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    downloadProgress: Float? = null,
    checking: Boolean = false,
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiUpdateActionButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            accent = accent,
            downloadProgress = downloadProgress,
            checking = checking,
        )
    } else {
        M3eUpdateActionButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            checking = checking,
        )
    }
}

/**
 * COUI：官方 [CouiButton] + 下载态自绘撑满宽度的色块进度条。
 *
 * 正常态材质走官方 [ButtonMaterial.Transparent] 通道，配色见顶层 KDoc；
 * 不在本文件手动读取 `LocalMaterialBackdrop`、也不自建 backdrop 采样端，并通过
 * `materialBackdrop = false` 关闭官方按钮内部的 backdrop 采样（否则落在记录端子树内会自引用崩溃）。
 */
@Composable
private fun CouiUpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    accent: Boolean,
    downloadProgress: Float?,
    checking: Boolean,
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

    // 半透明材质：显式给按钮填充色低 alpha，材质层仍由 ButtonMaterial.Transparent 绘制。
    // 下载态保持全透明，避免自绘进度条被按钮填充盖住。
    val downloadColors = ButtonDefaults.buttonColorsTransparent(
        color = Color.Transparent,
        disabledColor = Color.Transparent,
        contentColor = COUITheme.colorScheme.labelPrimary,
        disabledContentColor = COUITheme.colorScheme.labelSecondary,
    )
    val scheme = COUITheme.colorScheme
    val normalColors = ButtonDefaults.buttonColorsTransparent(
        color = scheme.secondary.copy(alpha = 0.24f),
        disabledColor = scheme.secondary.copy(alpha = 0.12f),
        contentColor = scheme.labelPrimary,
        disabledContentColor = scheme.labelSecondary,
    )
    val accentColors = ButtonDefaults.buttonColorsTransparent(
        color = scheme.primary.copy(alpha = 0.24f),
        disabledColor = scheme.primary.copy(alpha = 0.12f),
        contentColor = scheme.labelPrimary,
        disabledContentColor = scheme.labelSecondary,
    )
    val colors = when {
        downloading -> downloadColors
        accent && enabled -> accentColors
        else -> normalColors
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

    // 官方 Button + Transparent 半透明材质 + 低透明度填充；进度色块走自绘覆盖，按压反馈走 COUI 原生 Button。
    // materialBackdrop=false 关闭按钮内部的 backdrop 模糊采样 —— 本按钮是 couiTopBackdrop
    // 记录端的子节点，采样祖先记录端会形成 RenderNode 自引用环导致 RenderThread 栈溢出（打开即崩）。
    CouiButton(
        onClick = onClick,
        colors = colors,
        material = ButtonMaterial.Transparent,
        materialBackdrop = false,
        modifier = modifier
            .fillMaxWidth()
            .height(UpdateButtonHeight)
            .then(progressModifier),
        enabled = enabled,
    ) {
        // v552：检查中用无限进度圈替换「正在检查」文字。
        // 取色沿用 cardIconTint 口径：COUI + 莫奈开 → 系统莫奈 primary；
        // COUI 非莫奈 → labelPrimary 中性色；两者均随深浅模式自动适配。
        if (checking) {
            InfiniteProgressIndicator(
                color = cardIconTint(COUITheme.colorScheme.labelPrimary),
                size = 22.dp,
                strokeWidth = 2.5.dp,
            )
        } else {
            CouiText(
                text = text,
                color = if (accent && !downloading) {
                    scheme.primary
                } else {
                    scheme.labelPrimary
                },
                style = COUITheme.textStyles.bodyXL.copy(fontWeight = FontWeight.Medium),
            )
        }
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

/** M3E：高亮配色恒定不变，只保留两段圆角按压形变；检测中显示几何图形加载动画。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun M3eUpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    checking: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    // v545：不再按检测/下载状态淡出，也不因 disabled 降 alpha。
    // 颜色与透明度在所有状态下保持一致，只有按压圆角形变仍然生效。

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
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(UpdateButtonHeight)
            .clip(shape)
            .background(container)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checking) {
            // M3E 几何图形加载动画：官方 Expressive LoadingIndicator 的多边形形变，
            // 颜色沿用按钮内容色，尺寸适配 56dp 按钮高度。
            LoadingIndicator(
                modifier = Modifier.size(28.dp),
                color = contentColor,
            )
        } else {
            Text(
                text = text,
                color = contentColor,
                fontWeight = FontWeight.Medium,
                fontSize = 17.sp,
            )
        }
    }
}
