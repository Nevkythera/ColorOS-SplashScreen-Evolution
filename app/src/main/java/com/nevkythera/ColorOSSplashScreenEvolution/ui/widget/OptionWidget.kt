package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 纯展示 / 可点击的设置项 —— 按当前 UI 风格分流（v519）：
 *
 * - **M3E**：`BaseWidget` + surfaceBright + ListItem 排版，由外层 SegmentedColumn 下发连接圆角。
 * - **COUI 17**：`BasicComponent` + COUI Icon/Text 色，由外层 CardListGroup 提供
 *   ColorOS 17 分割线与按下反馈，箭头沿用工程 12dp 细箭头。
 *
 * 公开签名保持不变，调用方零改动。
 *
 * 规范要点：
 *  - 箭头 12dp 细箭头（不是 Material 24dp KeyboardArrowRight）；
 *  - 图标默认 24dp、内容色；[isError] 时箭头转 error 色；
 *  - [tintIcon]=false 时不染色（彩色图标，如作者头像 / 品牌 Logo），可配 [iconSize] 放大。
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
    /** 图标边长。默认 24dp（列表项常规尺寸）；品牌图标可调大。 */
    iconSize: Dp = 24.dp
) {
    val effectiveIconRes = if (LocalHideItemIcon.current) null else iconRes
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // COUI 行由外层 CardListGroup 负责圆角/分割线，忽略传入的 M3E clip(shape)。
        // v537：改用 content 重载底座，左侧图标相对整卡垂直居中（多行描述不再顶在标题行）。
        CouiCenteredBasicRow(
            title = title,
            summary = description,
            enabled = enabled,
            onClick = onClick,
            startAction = effectiveIconRes?.let { res ->
                {
                    CouiIcon(
                        painter = painterResource(id = res),
                        contentDescription = null,
                        tint = if (tintIcon) cardIconTint(COUITheme.colorScheme.labelSecondary) else Color.Unspecified,
                        modifier = Modifier.size(iconSize),
                    )
                }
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
        return
    }

    val arrowTint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

    BaseWidget(
        modifier = modifier,
        title = title,
        description = description,
        shape = LocalSegmentedItemShape.current,
        icon = if (effectiveIconRes != null) painterResource(id = effectiveIconRes) else null,
        onClick = onClick,
        enabled = enabled,
        iconSize = iconSize,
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
}
