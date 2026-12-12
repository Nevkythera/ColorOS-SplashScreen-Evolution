package com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R

private val CornerRadius = 16.dp
private val ConnectionRadius = 5.dp

/**
 * 连续卡片之间的间隙（复刻 Amalor 用的 `ListItemDefaults.SegmentedGap`）。
 * material3 1.4.0-alpha16 尚无该常量，按 M3 规范值取 2.dp —— 卡片仍是"连接式"，
 * 但相邻之间有 2dp 呼吸缝，不会糊成一块。
 */
private val SegmentedGap = 2.dp
val LocalSegmentedItemShape = compositionLocalOf<Shape> { RoundedCornerShape(0.dp) }

/**
 * 当前条目的上/下连接圆角（[SegmentedColumn] 内实时下发，含动画值）。
 * 供 [BaseWidget] 实现「按压时圆角放大到 [CornerRadius]」的 M3E 按压手感
 * （复刻 Amalor 的 `ListItemDefaults.shapes(pressedShape = ...)`；
 * material3 1.4.0-alpha16 尚无该 API，故手动复刻）。
 * 在 [SegmentedColumn] 外独立使用时默认 [CornerRadius]（按压无变化）。
 */
val LocalSegmentedItemTopRadius = compositionLocalOf { CornerRadius }
val LocalSegmentedItemBottomRadius = compositionLocalOf { CornerRadius }

@Immutable
internal data class SegmentedItem(
    val key: Any?,
    val visible: Boolean,
    val customTopPadding: Dp? = null,
    val forceFlatTop: Boolean = false,
    val forceFlatBottom: Boolean = false,
    val content: @Composable (Shape) -> Unit,
)

class SegmentedColumnScope internal constructor() {
    internal val items = mutableListOf<SegmentedItem>()

    fun item(
        key: Any? = null,
        animatedVisibility: Boolean = true,
        topPadding: Dp? = null,
        forceFlatTop: Boolean = false,
        forceFlatBottom: Boolean = false,
        content: @Composable (Shape) -> Unit,
    ) {
        items += SegmentedItem(
            key = key ?: items.size,
            visible = animatedVisibility,
            customTopPadding = topPadding,
            forceFlatTop = forceFlatTop,
            forceFlatBottom = forceFlatBottom,
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedColumn(
    modifier: Modifier = Modifier,
    title: String = "",
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    content: SegmentedColumnScope.() -> Unit,
) {
    val items = SegmentedColumnScope().apply(content).items
    if (items.isEmpty()) return

    Column(modifier.padding(contentPadding)) {
        if (title.isNotEmpty()) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
            )
        }

        val firstVisible = items.indexOfFirst { it.visible }
        val lastVisible = items.indexOfLast { it.visible }
        items.forEachIndexed { index, item ->
            key(item.key ?: index) {
                val topRadius by animateDpAsState(
                    if (item.forceFlatTop) 0.dp else if (index == firstVisible) CornerRadius else ConnectionRadius,
                    MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "segmented_top_radius",
                )
                val bottomRadius by animateDpAsState(
                    if (item.forceFlatBottom) 0.dp else if (index == lastVisible) CornerRadius else ConnectionRadius,
                    MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "segmented_bottom_radius",
                )
                val shape = RoundedCornerShape(topRadius, topRadius, bottomRadius, bottomRadius)
                val topPadding by animateDpAsState(
                    item.customTopPadding ?: if (index == firstVisible) 0.dp else SegmentedGap,
                    MaterialTheme.motionScheme.defaultSpatialSpec(),
                    label = "segmented_top_padding",
                )
                // 可见性用 AnimatedVisibility：**高度**（expand/shrink）与透明度（fade）一起动画，
                // 隐藏条目不占布局空间；首次组合之后每一次 visible 翻转都会播放，
                // 包括进入页面后的第一次展开/收回（animate*AsState 首次组合会直接落在目标值上，
                // 只做 alpha 淡入时高度是瞬间跳变的，观感就是"没播动画"）。
                AnimatedVisibility(
                    visible = item.visible,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                ) {
                    Box(Modifier.padding(top = topPadding)) {
                        CompositionLocalProvider(
                            LocalSegmentedItemShape provides shape,
                            LocalSegmentedItemTopRadius provides topRadius,
                            LocalSegmentedItemBottomRadius provides bottomRadius,
                        ) {
                            item.content(shape)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BaseWidget(
    modifier: Modifier = Modifier,
    title: String,
    description: String? = null,
    shape: Shape,
    icon: Painter? = null,
    iconVector: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    onTrailingClick: (() -> Unit)? = null,
    trailingDivider: Boolean = false,
    foreContent: @Composable () -> Unit = {},
    enabled: Boolean = true,
    /** 卡片底色。默认 [ColorScheme.surfaceBright]（Amalor 的连续卡片底色）。 */
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    /** 卡片内容色（标题 / 图标 / 说明）。默认 [ColorScheme.onSurface]。 */
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    /** 左侧图标边长。默认 24dp（列表项常规尺寸）；品牌图标可调大。 */
    iconSize: Dp = 24.dp,
    /**
     * 左侧图标着色。默认 [ColorScheme.onSurfaceVariant]（M3 规范：图标用 onSurfaceVariant）。
     * 传 [Color.Unspecified] 表示**不染色**，用于彩色图标（如作者头像、品牌 Logo）。
     */
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    /**
     * 无图标时是否**保留等宽的 leading 槽位**。
     *
     * `ListItem` 的正文起点是 `startPadding + leading 宽度`（见 material3 源码
     * `ListItem.place`），所以"有没有图标"会直接改变标题的左边缘：有图标时文字
     * 从 `16+图标宽` 起，无图标时从 `16dp` 起。同一列里两种卡片混排时标题就会
     * 左右参差 —— 即"图标/开关错位"。
     *
     * 置 true（**默认**）时无图标也占一个 [iconSize] 宽的空槽，让标题与同列
     * 有图标的卡片严格左对齐 —— 无图标时用 `Spacer(24.dp)`；
     * 置 false 时文字顶左，与 Amalor 的无图标卡片一致。
     */
    reserveLeadingSlot: Boolean = true,
    /**
     * 卡片内容区的四周内边距。**默认 `padding(16.dp)`**。
     *
     * 两行卡片（如拖拽条）的首行需要收紧上下边距（单行 top 12 / bottom 4，
     * 因为下方那一行自带 bottom 8），此时由调用方覆盖。
     */
    contentPadding: PaddingValues = PaddingValues(16.dp),
    /**
     * 标题行右侧的槽位（与标题**垂直居中**同行渲染）。
     *
     * 用于数值指示器这类"跟着标题走"的小控件：放在这里只占标题行的右端，
     * 说明文字独占下方整行宽度，不会被右侧附件挤成窄列。整卡右侧附件
     * （开关 / 箭头）仍走 [trailingContent]。
     */
    trailingHeadline: (@Composable () -> Unit)? = null,
    trailingContent: @Composable ((MutableInteractionSource) -> Unit)? = null,
    /**
     * 说明文字以错误态（error 色）呈现。禁用态下其它内容照旧置灰，但错误说明
     * 保持醒目，用于"请先关闭某功能"这类前置条件提示。
     */
    descriptionError: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val trailingInteractionSource = remember { MutableInteractionSource() }
    val trailingContentInteractionSource = if (onTrailingClick != null || trailingDivider) {
        trailingInteractionSource
    } else {
        interactionSource
    }
    val alpha = if (enabled) 1f else 0.38f
    // 复刻 Amalor 的 `ListItemDefaults.shapes(pressedShape = RoundedCornerShape(16.dp))`：
    // 按压时整条卡片的圆角从连接小圆角放大到 16dp 大圆角（alpha16 无该 API，手动实现）。
    val pressed by interactionSource.collectIsPressedAsState()
    val pressTop by animateDpAsState(
        if (pressed) CornerRadius else LocalSegmentedItemTopRadius.current,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "widget_press_top_radius",
    )
    val pressBottom by animateDpAsState(
        if (pressed) CornerRadius else LocalSegmentedItemBottomRadius.current,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "widget_press_bottom_radius",
    )
    val pressShape = RoundedCornerShape(pressTop, pressTop, pressBottom, pressBottom)
    val descriptionColor = if (descriptionError) {
        MaterialTheme.colorScheme.error
    } else {
        contentColor.copy(alpha = 0.7f)
    }
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = LocalIndication.current,
        ) {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            onClick()
        }
    } else {
        Modifier
    }
    // 手写 Row 而非 ListItem：material3 的 ListItem 把 leading/trailing 槽位对齐到
    // 首行文字，多行卡片里图标和开关会"顶"在标题一行上（视觉上不居中）。
    // Row + CenterVertically 让图标、开关、箭头相对整卡垂直居中；
    // pressShape 同时裁背景与点击水波纹，按压圆角放大动效保持不变。
    val trailing = trailingContent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(pressShape)
            .background(containerColor)
            .then(clickableModifier)
            .then(if (enabled) Modifier else Modifier.semantics { disabled() })
            // 四周 16.dp（padding(16.dp)）；不额外设最小高度，
            // 卡片高度由内容决定（单行卡片自然就是 56dp）。
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            icon != null -> Box(
                modifier = Modifier.size(iconSize),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    icon, null,
                    modifier = Modifier.alpha(alpha),
                    tint = iconTint,
                )
            }
            iconVector != null -> Box(
                modifier = Modifier.size(iconSize),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    iconVector, null,
                    modifier = Modifier.alpha(alpha),
                    tint = iconTint,
                )
            }
            // 无图标但要求对齐：占一个等宽空槽，使标题左边缘与同列卡片一致。
            reserveLeadingSlot -> Spacer(Modifier.size(iconSize))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .alpha(alpha),
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = contentColor)
                    if (enabled) foreContent()
                }
                trailingHeadline?.invoke()
            }
            // 说明文字与标题之间**不加额外间距**（Column 直接堆叠），
            // 纵向留白全部由 [contentPadding] 承担。
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = descriptionColor,
                    // 错误说明在禁用态下也要保持醒目（不套 0.38 的禁用 alpha）。
                    modifier = if (descriptionError) Modifier else Modifier.alpha(alpha),
                )
            }
        }
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trailingDivider) VerticalDivider(modifier = Modifier.height(32.dp))
                Box(
                    modifier = Modifier
                        .then(
                            if (onTrailingClick != null) {
                                Modifier.clickable(
                                    enabled = enabled,
                                    interactionSource = trailingInteractionSource,
                                    indication = LocalIndication.current,
                                    onClick = onTrailingClick,
                                )
                            } else Modifier,
                        )
                        .padding(start = if (trailingDivider) 16.dp else 0.dp),
                ) { trailing(trailingContentInteractionSource) }
            }
        }
    }
}

@Composable
fun SwitchWidget(
    modifier: Modifier = Modifier,
    title: String,
    description: String? = null,
    shape: Shape,
    icon: Painter? = null,
    iconVector: ImageVector? = null,
    enabled: Boolean = true,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: (() -> Unit)? = null,
    trailingDivider: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    /** 见 [BaseWidget.reserveLeadingSlot]：无图标时保留等宽空槽以对齐标题。 */
    reserveLeadingSlot: Boolean = false,
    /** 说明文字以 error 色醒目呈现（禁用态下也不置灰），用于前置条件提示。 */
    descriptionError: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val handleCheckedChange: (Boolean) -> Unit = { value ->
        haptic.performHapticFeedback(
            if (value) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
        )
        onCheckedChange(value)
    }
    BaseWidget(
        modifier = modifier,
        title = title,
        description = description,
        shape = shape,
        icon = icon,
        iconVector = iconVector,
        enabled = enabled,
        onClick = onClick ?: { handleCheckedChange(!checked) },
        trailingDivider = trailingDivider,
        containerColor = containerColor,
        contentColor = contentColor,
        reserveLeadingSlot = reserveLeadingSlot,
        descriptionError = descriptionError,
        trailingContent = { interactionSource ->
            Switch(
                enabled = enabled,
                checked = checked,
                onCheckedChange = handleCheckedChange,
                interactionSource = interactionSource,
                colors = SwitchDefaults.colors(
                    checkedIconColor = MaterialTheme.colorScheme.primary,
                    uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                thumbContent = {
                    androidx.compose.material3.Icon(
                        painter = painterResource(if (checked) R.drawable.check else R.drawable.close),
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        },
    )
}
