package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.BaseWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.LocalSegmentedItemShape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.ValueIndicator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalHideItemIcon
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Slider as CouiSlider
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 拖拽条（Slider）设置项 —— 复刻 Amalor 的卡片观感（M3E 风格）。
 *
 * 与 [com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget] /
 * [ChoiceWidget] 共用同一套「连续卡片」视觉：`surfaceBright` 底色 + 由外层
 * `SegmentedColumn` 下发的连接圆角（`LocalSegmentedItemShape`）。
 *
 * 本卡片是**两行结构**（标题行 + 拖拽条行），因此不像单行卡片那样直接交给
 * `BaseWidget` 整体渲染，而是把「标题行（仍用 `BaseWidget`）+ 拖拽条行」一起
 * 放进同一个裁形容器，保证两行共享同一张卡片底色与圆角，不会出现"第二行露底"。
 *
 * [valueEditable] 为真时，**点右端的数值文本**会弹出输入框，可直接键入精确数值。
 *
 * 置灰（[enabled] = false）时整块按 0.38 透明度压暗，且拖拽条不可拖动。
 */
@Composable
fun SliderWidget(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    description: String? = null,
    enabled: Boolean = true,
    steps: Int = 0,
    valueEditable: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    var showInput by remember { mutableStateOf(false) }
    val shape = LocalSegmentedItemShape.current
    val effectiveIconRes = if (LocalHideItemIcon.current) null else iconRes

    if (showInput) {
        ValueInputDialog(
            title = title,
            initial = value,
            range = valueRange,
            onDismiss = { showInput = false },
            onConfirm = {
                onValueChange(it.coerceIn(valueRange.start, valueRange.endInclusive))
                showInput = false
            }
        )
    }

    // v523：COUI 17 分支 —— v519~v522 曾自带一层 Card，放进外层 CardListGroup 后变成
    // 「卡片套卡片」，且 dividerStart 落在内层坐标系导致分割线错位。现改为裸 BasicComponent
    // + 滑块，作为同一个 CardListGroup item 的两行直接铺在外层卡片内，圆角/分割线/按下反馈
    // 全部由外层统一提供，与 SwitchWidget/ChoiceWidget/OptionWidget 排版一致。
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        Column {
            BasicComponent(
                title = title,
                summary = description,
                enabled = enabled,
                // 数值指示器并入标题行右端；可编辑时点击弹精确输入对话框。
                // v523：统一为 COUI 官方 preference 值文本配色（labelSecondary + bodyS），
                // 与 ChoiceWidget/ListPreference 一致；此前用 labelTheme 蓝色显突兀。
                endActions = {
                    CouiText(
                        text = valueText,
                        color = COUITheme.colorScheme.labelSecondary.copy(
                            alpha = if (enabled) 1f else 0.38f
                        ),
                        style = COUITheme.textStyles.bodyS,
                    )
                },
                onClick = if (valueEditable) { { showInput = true } } else null,
            )
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // v521：v520 照抄 M3E 的 56dp（那是给 24dp 图标 + 16dp 槽位间距
                    // 预留的）。COUI 卡片标题行没有图标位，56dp 让滑块左侧空一大块。
                    // 改为 16dp 与卡片内容左内边距对齐。
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            ) {
                CouiSlider(
                    value = value,
                    onValueChange = onValueChange,
                    onValueChangeFinished = onValueChangeFinished,
                    valueRange = valueRange,
                    steps = steps,
                    enabled = enabled,
                )
            }
        }
        return
    }

    // 两行共享的卡片容器：底色 surfaceBright + 连接圆角。
    // v537：图标从「标题行」提到整卡坐标系 —— 之前图标在 BaseWidget 内部相对标题行
    // CenterVertically，但本卡片是「标题行 + 滑块行」两行结构，图标就相对整卡偏上。
    // 现用 Box 承载，图标 align(CenterStart) 相对整卡（两行）垂直居中。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceBright)
    ) {
        Column {
            BaseWidget(
                title = title,
                description = description,
                shape = shape,
                // 图标下沉到外层 Box 居中；此处保留等宽空槽，维持标题左边缘 56dp 不变。
                icon = null,
                reserveLeadingSlot = true,
                // 整行不承担"切换"语义（拖拽条才是主体），故不挂 onClick
                enabled = enabled,
                // 两行卡片的首行：旧版为 top 12 / bottom 4（下方拖拽行自带 bottom 8），
                // 整卡纵向节奏与旧版一致。
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                // 数值指示器并入标题行右端（与标题垂直居中）：放整卡 trailing 槽会
                // 把说明文字挤成窄列；放标题行则说明文字独占下方整行宽度。
                trailingHeadline = {
                    // 淡色圆角底（primaryContainer），随动态取色变化；
                    // 可编辑时点击它直接弹出精确输入对话框。
                    ValueIndicator(
                        text = valueText,
                        enabled = enabled,
                        onClick = if (valueEditable) { { showInput = true } } else null,
                    )
                },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 与标题严格左对齐（旧版口径）：16dp(内边距) + 24dp(图标位，
                    // 无图标时也保留) + 16dp(槽位间距) = 56dp。
                    .padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Slider(
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    value = value,
                    valueRange = valueRange,
                    steps = steps,
                    onValueChange = onValueChange,
                    onValueChangeFinished = onValueChangeFinished,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                )
            }
        }

        // v537：图标相对整卡垂直居中（水平落在 16dp 起始内边距，尺寸/着色沿用 BaseWidget 口径）。
        effectiveIconRes?.let { res ->
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .size(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    painter = painterResource(id = res),
                    contentDescription = null,
                    modifier = Modifier.alpha(if (enabled) 1f else 0.38f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 点击数值后的精确输入框（支持负号与小数，超出范围会被夹回）。 */
@Composable
private fun ValueInputDialog(
    title: String,
    initial: Float,
    range: ClosedFloatingPointRange<Float>,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    var text by remember { mutableStateOf(formatNumber(initial)) }

    // v521：COUI 主题用 COUI 输入对话框外壳。
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiInputDialog(
            title = title,
            label = stringResource(R.string.value_input_hint),
            text = text,
            onTextChange = { text = it },
            keyboardType = if (range.start < 0f) KeyboardType.Text else KeyboardType.Decimal,
            confirmLabel = stringResource(android.R.string.ok),
            cancelLabel = stringResource(android.R.string.cancel),
            onConfirm = { text.trim().toFloatOrNull()?.let { onConfirm(it) } },
            onDismiss = onDismiss,
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.value_input_hint)) },
                keyboardOptions = KeyboardOptions(
                    // 允许负值（如位移）时用文本键盘（数字键盘没有负号）；否则用小数数字键盘。
                    keyboardType = if (range.start < 0f) KeyboardType.Text else KeyboardType.Decimal
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    text.trim().toFloatOrNull()?.let { onConfirm(it) }
                }
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}

/** 整数值显示成整数，非整数保留必要的小数位。 */
private fun formatNumber(v: Float): String =
    if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()
