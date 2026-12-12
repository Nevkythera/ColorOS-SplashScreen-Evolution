package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.LocalSegmentedItemShape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.SwitchWidget as M3eSwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalHideItemIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.cardIconTint
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiSwitchColors
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.Switch as CouiSwitch
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 带开关的设置项 —— 按当前 UI 风格分流：
 *
 * - **M3E**：委托 `M3eSwitchWidget`（surfaceBright + ListItem + 连接圆角 + 勾叉滑块）。
 * - **COUI 17**：`BasicComponent` + COUI `Switch`，由外层 CardListGroup 提供
 *   ColorOS 17 分割线与按下反馈；整行可点击切换，Switch 本体不单独接收点击以避免双重触发。
 *
 * 公开签名保持不变，调用方零改动。
 *
 * [reserveIconSpace]：COUI 分支下无图标时保留 24dp 占位，保证与同组有图标行严格左对齐。
 */
@Composable
fun SwitchWidget(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    reserveIconSpace: Boolean = true,
    description: String? = null,
    enabled: Boolean = true,
    /** 说明文字以 error 色醒目呈现（禁用态下也不置灰），用于前置条件提示。 */
    descriptionError: Boolean = false
) {
    // 二级子页面（BasePanelPage）下发的标记 —— 隐藏条目图标。
    val effectiveIconRes = if (LocalHideItemIcon.current) null else iconRes
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // 使用 content 重载底座，左侧图标相对整卡垂直居中（多行描述不顶在标题行）。
        CouiCenteredBasicRow(
            title = title,
            summary = description,
            enabled = enabled,
            descriptionError = descriptionError,
            onClick = { onCheckedChange(!checked) },
            startAction = when {
                effectiveIconRes != null -> {
                    {
                        CouiIcon(
                            painter = painterResource(id = effectiveIconRes),
                            contentDescription = null,
                            tint = cardIconTint(COUITheme.colorScheme.labelSecondary),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                // COUI 二级页（BasePanelPage → LocalHideItemIcon=true）已统一隐藏图标，
                // 这里不能再留 24dp Spacer 占位，否则本行文案比同组的 OptionWidget /
                // ChoiceWidget / SliderWidget 右移 24dp+gap，整组左边缘参差不齐。
                // 隐藏图标时让文案顶格，与其它裸 BasicComponent 行严格左对齐。
                reserveIconSpace && !LocalHideItemIcon.current -> {
                    { Spacer(Modifier.size(24.dp)) }
                }
                else -> null
            },
            endActions = {
                // 整行点击已负责切换；此处传 null 避免与 BasicComponent 的 clickable 双重触发。
                // 深色模式下显式锚定系统莫奈，修复轨道/滑块取色偏色。
                CouiSwitch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    colors = couiSwitchColors(),
                )
            },
        )
        return
    }

    M3eSwitchWidget(
        modifier = modifier,
        title = title,
        description = description,
        shape = LocalSegmentedItemShape.current,
        icon = effectiveIconRes?.let { painterResource(id = it) },
        enabled = enabled,
        checked = checked,
        onCheckedChange = onCheckedChange,
        reserveLeadingSlot = reserveIconSpace,
        descriptionError = descriptionError,
    )
}
