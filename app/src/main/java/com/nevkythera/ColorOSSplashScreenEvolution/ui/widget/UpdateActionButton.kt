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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.ButtonMaterial
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.effect.ContentButtonMaterialType
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.theme.COUITheme

private val UpdateButtonHeight = 56.dp

/**
 * 检查更新页底部主按钮。
 *
 * - **COUI（v547）**：直接用 COUI 官方 [CouiButton]（公开 `Button`），按钮材质固定
 *   [ButtonMaterial.None]（不进 COUI contentButtonMaterial shader 路径，避免真机崩溃），
 *   但通过 `LocalMaterialBackdrop` 手动取 [ContentButtonMaterialType.Secondary] 的 backdropSpec，
 *   在按钮背后绘制官方次要按钮的透明亚克力模糊；按压反馈与 `insideMargin` 仍走 COUI 默认。
 *   - 默认态：官方次要按钮 [ButtonDefaults.buttonColors]（secondaryButton 透明亚克力）；
 *   - 检查到新更新：[accent=true] 换成强调色（[ButtonDefaults.buttonColorsPrimary]）；
 *   - 下载态：[downloadProgress] 非 null 时，按钮背后用 Canvas 画一层
 *     **撑满宽度**的胶囊色块进度条，配色/裁剪语义与 COUI 原生
 *     `InstallLoadProgress` 一致（track = secondary，progress = primary，
 *     从左向右裁剪推进），但不受它固定 220×44dp 尺寸的约束；进度值经弹簧缓动后绘制。
 *
 * - **M3E（v545）**：高亮配色恒定不变，只保留两段圆角按压形变；
 *   不再随检测/下载状态淡出，避免「检测到更新后按钮变透明」。
 *
 * @param accent 是否检查到新版本（决定 COUI 是否切到强调色）
 * @param downloadProgress 下载进度 0..1；非 null 表示处于下载态
 */
@Composable
internal fun UpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    downloadProgress: Float? = null,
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
        )
    }
}

/**
 * COUI：官方 [CouiButton] + 下载态自绘撑满宽度的色块进度条。
 *
 * v547：v546 把材质设为 [ButtonMaterial.Secondary] 后，真机进入检查更新页
 * 直接崩溃（COUI contentButtonMaterial shader / 次要材质分支）。这里改为
 * 材质固定 [ButtonMaterial.None]，彻底绕开该 shader；透明度与模糊感改由
 * 官方 `LocalMaterialBackdrop` + [ContentButtonMaterialType.Secondary] 的
 * backdropSpec 单独绘制。配色仍是官方 [ButtonDefaults.buttonColors]
 * （secondaryButton 半透明底色），所以不是无边框按钮。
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

    // v547：默认态用官方次要按钮配色（secondaryButton 半透明底色），不是全透明无边框。
    val secondaryColors = ButtonDefaults.buttonColors()
    val accentColors = ButtonDefaults.buttonColorsPrimary()
    val colors = when {
        downloading -> secondaryColors
        accent && enabled -> accentColors
        else -> secondaryColors
    }

    // v547：手动取 COUI 官方次要按钮的 backdropSpec 并交给页面注入的 provider，
    // 单独绘制亚克力模糊。按钮本体仍用 None 材质，绕开会崩溃的 contentButtonMaterial。
    // provider 不存在或 spec 构造失败时安全回退到无模糊，只保留半透明底色。
    val backdropProvider = LocalMaterialBackdrop.current
    val isDark = COUITheme.colorScheme.isDark
    val secondaryButtonColor = COUITheme.colorScheme.secondaryButton
    val acrylicModifier = remember(backdropProvider, enabled, isDark, secondaryButtonColor) {
        runCatching {
            val spec = ContentButtonMaterialType.Secondary.backdropSpec(
                isDark,
                enabled,
                secondaryButtonColor,
            )
            if (spec == null) return@runCatching Modifier
            backdropProvider?.materialBackdrop(spec, RoundedCornerShape(28.dp)) ?: Modifier
        }.getOrNull() ?: Modifier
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

    // v547：官方 Button + None 材质（绕开 shader 崩溃）；亚克力由 acrylicModifier
    // 单独绘制，进度色块仍走自绘且覆盖在亚克力之上。按压反馈走 COUI 原生 Button。
    CouiButton(
        onClick = onClick,
        colors = colors,
        material = ButtonMaterial.None,
        modifier = modifier
            .fillMaxWidth()
            .height(UpdateButtonHeight)
            .then(acrylicModifier)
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

/** M3E：高亮配色恒定不变，只保留两段圆角按压形变。 */
@Composable
private fun M3eUpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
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
        Text(
            text = text,
            color = contentColor,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
        )
    }
}
