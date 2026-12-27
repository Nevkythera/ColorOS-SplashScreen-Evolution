package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.BaseWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.LocalSegmentedItemShape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalHideItemIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.cardIconTint
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.reportCardClick
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 纯展示 / 可点击的设置项 —— 按当前 UI 风格分流：
 *
 * - **M3E**：`BaseWidget` + surfaceBright + ListItem 排版，由外层 SegmentedColumn 下发连接圆角。
 * - **COUI 17**：`BasicComponent` + COUI Icon/Text 色，由外层 CardListGroup 提供
 *   ColorOS 17 分割线与按下反馈，箭头沿用工程 12dp 细箭头。
 *
 * 规范要点：
 *  - 箭头 12dp 细箭头（不是 Material 24dp KeyboardArrowRight）；
 *  - 图标默认 24dp、内容色；[isError] 时箭头转 error 色；
 *  - [tintIcon]=false 时不染色（彩色图标，如作者头像 / 品牌 Logo），可配 [iconSize] 放大；
 *  - [iconOverlayAligned] 用于大尺寸作者头像：头像作为卡片根 Box 的兄弟层独立绘制，
 *    不参与内容行测量，行内只留 [iconOverlaySlotSize] 标准图标槽，保证文案与其他卡片严格对齐。
 */
@Composable
fun OptionWidget(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    description: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    tintIcon: Boolean = true,
    showArrow: Boolean = true,
    /** 图标边长。默认 24dp（列表项常规尺寸）；品牌图标 / 作者头像可调大。 */
    iconSize: Dp = 24.dp,
    /** 图标圆角裁剪半径。0dp 表示不裁剪；用于作者头像等位图的圆角矩形外观。 */
    iconCornerRadius: Dp = 0.dp,
    /** 图标作为卡片根 Box 的兄弟层独立绘制、不参与 Row 测量（仅用于大尺寸作者头像）。 */
    iconOverlayAligned: Boolean = false,
    /** [iconOverlayAligned] 时内容行保留的标准图标槽宽，保证文案与其他卡片对齐。 */
    iconOverlaySlotSize: Dp = 24.dp,
    /**
     * 共享元素转场的来源卡片标识。非空时本卡片按下会捕获自身矩形与像素快照，
     * 供一级页面的展开/回收动画使用；点击仍由本行处理，转场由导航层消费 origin。
     * 仅主页功能入口卡片传入，其余设置行保持 null 走普通点击。
     */
    launchKey: String? = null
) {
    val effectiveIconRes = if (LocalHideItemIcon.current) null else iconRes
    val overlayAligned = iconOverlayAligned && effectiveIconRes != null && launchKey == null
    val iconClipModifier = if (iconCornerRadius > 0.dp) {
        Modifier.clip(RoundedCornerShape(iconCornerRadius))
    } else Modifier
    // launchKey 非空时用 reportCardClick 包住点击：它在按下时上报 origin/快照、持续跟踪
    // 卡片矩形，并把点击委托给 onClick。COUI 分支同样需要这层（只是不透传 clip modifier）。
    val sharedClick = if (launchKey != null) {
        Modifier.reportCardClick(
            key = launchKey,
            visualRectProvider = { it },
            onClick = onClick,
        )
    } else Modifier
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // COUI 行由外层 CardListGroup 负责圆角/分割线，忽略传入的 M3E clip(shape)。
        // 用 content 重载底座，左侧图标相对整卡垂直居中（多行描述不顶在标题行）。
        Box {
            CouiCenteredBasicRow(
                title = title,
                summary = description,
                enabled = enabled,
                modifier = sharedClick,
                onClick = if (launchKey != null) null else onClick,
                startAction = when {
                    overlayAligned -> {
                        { Spacer(Modifier.size(iconOverlaySlotSize)) }
                    }
                    effectiveIconRes != null -> {
                        {
                            CouiIcon(
                                painter = painterResource(id = effectiveIconRes),
                                contentDescription = null,
                                tint = if (tintIcon) cardIconTint(COUITheme.colorScheme.labelSecondary) else Color.Unspecified,
                                modifier = Modifier.size(iconSize).then(iconClipModifier),
                            )
                        }
                    }
                    else -> null
                },
                endActions = if (showArrow) {
                    {
                        CouiIcon(
                            painter = painterResource(id = R.drawable.arrow_forward_ios),
                            contentDescription = null,
                            tint = if (isError) COUITheme.colorScheme.error else cardIconTint(COUITheme.colorScheme.labelTertiary),
                            modifier = Modifier.size(12.dp),
                        )
                    }
                } else null,
            )
            if (overlayAligned) {
                // 头像与内容行同级，中心点对齐标准图标槽中心：
                // 左缘不越出卡片，右缘不碰文案，文案起点与其他卡片一致。
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp)
                        .offset(x = -(iconSize - iconOverlaySlotSize) / 2)
                        .size(iconSize),
                    contentAlignment = Alignment.Center,
                ) {
                    CouiIcon(
                        painter = painterResource(id = effectiveIconRes!!),
                        contentDescription = null,
                        tint = if (tintIcon) cardIconTint(COUITheme.colorScheme.labelSecondary) else Color.Unspecified,
                        modifier = Modifier.then(iconClipModifier),
                    )
                }
            }
        }
        return
    }

    val arrowTint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

    Box {
        BaseWidget(
            modifier = modifier.then(sharedClick),
            title = title,
            description = description,
            shape = LocalSegmentedItemShape.current,
            // 叠加头像时行内只保留等宽空槽，头像在下方兄弟层绘制。
            icon = if (overlayAligned) null else effectiveIconRes?.let { painterResource(id = it) },
            iconSize = if (overlayAligned) iconOverlaySlotSize else iconSize,
            reserveLeadingSlot = true,
            onClick = if (launchKey != null) null else onClick,
            enabled = enabled,
            iconTint = if (tintIcon) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            trailingContent = if (showArrow) {
                { _ ->
                    Icon(
                        painter = painterResource(id = R.drawable.arrow_forward_ios),
                        contentDescription = null,
                        tint = arrowTint,
                        modifier = Modifier.size(12.dp)
                    )
                }
            } else null,
        )
        if (overlayAligned) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .offset(x = -(iconSize - iconOverlaySlotSize) / 2)
                    .size(iconSize),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = effectiveIconRes!!),
                    contentDescription = null,
                    tint = if (tintIcon) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                    modifier = Modifier.then(iconClipModifier),
                )
            }
        }
    }
}
