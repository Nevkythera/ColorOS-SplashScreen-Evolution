package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.Switch as CouiSwitch
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 高亮开关「特殊卡片」—— 用在二级功能页顶部的总开关位。
 *
 * - **M3E**（原样保留）：整卡铺 `primaryContainer`，42dp MD3E 大圆角，勾/叉滑块。
 * - **COUI 17**（v519 新增）：改用 COUI `Card`（squircle 圆角 + 按下反馈）+
 *   COUI `Switch`，配色取 `COUITheme.colorScheme.containerTheme`，
 *   标题/副标题用 COUI 文本样式，保持 ColorOS 17 观感。
 *
 * 行为一致：整卡可点、触感反馈、`enabled=false` 吞掉点击；长按回调在 COUI 侧用
 * Card 的 `onLongPress` 实现。
 *
 * @param subtitle 可选副标题。
 * @param onLongClick 可选长按回调（诊断用：长按总开关弹出检测链路明细）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HighlightSwitchCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    subtitle: String? = null,
    onLongClick: (() -> Unit)? = null,
    // ---- 设计规范参数 ----
    cornerRadius: Dp = 42.dp,
    horizontalPadding: Dp = 16.dp,
    verticalPadding: Dp = 16.dp
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        val view = LocalView.current
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            cornerRadius = 16.dp,
            colors = CardDefaults.defaultColors(
                color = COUITheme.colorScheme.containerTheme,
                contentColor = COUITheme.colorScheme.onPrimary,
                pressedColor = COUITheme.colorScheme.containerThemeHalftone,
            ),
            onClick = if (enabled) {
                {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    onCheckedChange(!checked)
                }
            } else null,
            onLongPress = if (enabled) {
                onLongClick?.let { callback ->
                    {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        callback()
                    }
                }
            } else null,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    CouiText(
                        text = title,
                        color = COUITheme.colorScheme.onPrimary,
                        style = COUITheme.textStyles.headlineXS,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    subtitle?.let {
                        CouiText(
                            text = it,
                            color = COUITheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                            style = COUITheme.textStyles.bodyS,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // 整卡点击已负责切换，Switch 本体不重复接收。
                CouiSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
            }
        }
        return
    }

    val container = MaterialTheme.colorScheme.primaryContainer
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val onContainerVariant = MaterialTheme.colorScheme.onPrimaryContainer
    val contentAlpha = if (enabled) 1f else 0.38f
    val view = LocalView.current

    val clickModifier = if (onLongClick == null) {
        Modifier.clickable(enabled = enabled) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onCheckedChange(!checked)
        }
    } else {
        Modifier.combinedClickable(
            enabled = enabled,
            onLongClick = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongClick.invoke()
            },
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                onCheckedChange(!checked)
            }
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .then(clickModifier),
        color = container
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Column {
                    Text(
                        text = title,
                        color = onContainer.copy(alpha = contentAlpha),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    subtitle?.let {
                        Text(
                            text = it,
                            color = onContainerVariant.copy(alpha = contentAlpha * 0.78f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Switch(
                enabled = enabled,
                checked = checked,
                thumbContent = {
                    Icon(
                        painter = painterResource(id = if (checked) R.drawable.check else R.drawable.close),
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize)
                    )
                },
                colors = SwitchDefaults.colors(
                    checkedIconColor = MaterialTheme.colorScheme.primary,
                    uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                onCheckedChange = null
            )
        }
    }
}
