package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * COUI 17 设置行底座 —— 左侧图标相对整卡垂直居中。
 *
 * COUI 库 [BasicComponent] 的 `title/summary` 重载会把标题与摘要的**真实行数**写入
 * 内部 `textLines`；当合计超过 2 行（`REMAINING_TOTAL_LINE = 2`）时，库会把左侧
 * startAction 顶到「前两行」中心（`topAligned`），于是带 2~3 行描述的卡片图标明显偏上，
 * 只有相对整卡居中才是想要的效果。
 *
 * 本封装改用 [BasicComponent] 的 `content` 重载 —— 该重载内部传 `textLines = null`，
 * 图标恒走 `(rowHeight - startHeight) / 2` 的**整卡垂直居中**；同时在 content 里
 * 1:1 复刻 COUI 官方 title/summary 的文字样式与配色（headlineXS/labelPrimary、
 * bodyS/labelSecondary、禁用态 disabledNeutral），观感与库原生完全一致。
 *
 * 仅用于「有左侧图标 + 描述可能换行」的普通设置行（Option/Switch/NumberField）。
 * 下拉行仍走 COUI 原生 OverlayDropdownPreference，无图标的滑块标题行仍走裸 BasicComponent。
 */
@Composable
fun CouiCenteredBasicRow(
    title: String,
    summary: String?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    startAction: (@Composable () -> Unit)? = null,
    endActions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    /** 说明文字以 error 色呈现；禁用态下保持醒目，用于前置条件提示。 */
    descriptionError: Boolean = false,
) {
    val titleColors = BasicComponentDefaults.titleColor()
    val summaryColors = BasicComponentDefaults.summaryColor()
    BasicComponent(
        modifier = modifier,
        enabled = enabled,
        onClick = onClick,
        startAction = startAction,
        endActions = endActions,
    ) {
        CouiText(
            text = title,
            style = COUITheme.textStyles.headlineXS,
            color = if (enabled) titleColors.color else titleColors.disabledColor,
        )
        if (summary != null) {
            CouiText(
                text = summary,
                style = COUITheme.textStyles.bodyS,
                color = when {
                    descriptionError -> COUITheme.colorScheme.error
                    enabled -> summaryColors.color
                    else -> summaryColors.disabledColor
                },
            )
        }
    }
}
