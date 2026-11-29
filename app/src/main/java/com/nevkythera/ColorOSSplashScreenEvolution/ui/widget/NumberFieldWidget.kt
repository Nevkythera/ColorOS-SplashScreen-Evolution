package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog.BaseDialog
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.BaseWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.LocalSegmentedItemShape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.ValueIndicator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalHideItemIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.cardIconTint
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 数值输入设置项（**不用拖拽条**）—— 复刻 Amalor 的 `BaseWidget`（M3E 风格）。
 *
 * 内部委托 m3e [BaseWidget]：`surfaceBright` 底色、手写 Row 排版（图标 / 开关 /
 * 箭头相对整卡垂直居中）、由外层 `SegmentedColumn` 下发的连接圆角
 * （`LocalSegmentedItemShape`）裁形；数值指示器并入标题行右端，点击整行弹出
 * 输入框直接键入数值。公开签名保持不变，调用方无需改动。
 *
 * [warnAbove] 非空且输入值大于等于它时，会先弹一个警告框确认，再真正生效。
 */
@Composable
fun NumberFieldWidget(
    title: String,
    value: Int,
    unit: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    description: String? = null,
    enabled: Boolean = true,
    minValue: Int = 0,
    maxValue: Int = Int.MAX_VALUE,
    warnAbove: Int? = null,
    warnTitle: String? = null,
    warnMessage: String? = null
) {
    var showInput by remember { mutableStateOf(false) }
    var pending: Int? by remember { mutableStateOf(null) }
    val effectiveIconRes = if (LocalHideItemIcon.current) null else iconRes

    if (showInput) {
        NumberInputDialog(
            title = title,
            initial = value,
            unit = unit,
            onDismiss = { showInput = false },
            onConfirm = { parsed ->
                showInput = false
                val v = parsed.coerceIn(minValue, maxValue)
                if (warnAbove != null && v >= warnAbove) pending = v else onValueChange(v)
            }
        )
    }

    pending?.let { v ->
        // v521：改用主题分流的 BaseDialog（COUI 下自动变成 COUI 观感）。
        BaseDialog(
            title = warnTitle ?: title,
            iconRes = R.drawable.warning_filled,
            description = warnMessage ?: unit,
            onDismissRequest = { pending = null },
            onConfirmation = {
                pending = null
                onValueChange(v)
            },
            content = {}
        )
    }

    // v523：COUI 17 分支 —— v519~v522 曾自带一层 Card，放进外层 CardListGroup 后变成
    // 「卡片套卡片」、文字排版不统一、带图标行分割线错位。现改为裸 BasicComponent，
    // 圆角/分割线/按下反馈由外层 CardListGroup 统一提供，与其余 widget 一致。
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // v537：改用 content 重载底座，左侧图标相对整卡垂直居中（多行描述不再顶在标题行）。
        CouiCenteredBasicRow(
            title = title,
            summary = description,
            enabled = enabled,
            onClick = { showInput = true },
            startAction = effectiveIconRes?.let { res ->
                {
                    CouiIcon(
                        painter = painterResource(id = res),
                        contentDescription = null,
                        tint = cardIconTint(COUITheme.colorScheme.labelSecondary),
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
            // v523：统一为 COUI 官方 preference 值文本配色（labelSecondary + bodyS），
            // 与 ChoiceWidget/ListPreference 一致；此前用 labelTheme 蓝色显突兀。
            endActions = {
                CouiText(
                    text = "$value $unit",
                    color = COUITheme.colorScheme.labelSecondary.copy(
                        alpha = if (enabled) 1f else 0.38f
                    ),
                    style = COUITheme.textStyles.bodyS,
                )
            },
        )
        return
    }

    BaseWidget(
        modifier = modifier,
        title = title,
        description = description,
        shape = LocalSegmentedItemShape.current,
        icon = effectiveIconRes?.let { painterResource(id = it) },
        onClick = { showInput = true },
        enabled = enabled,
        // 数值指示器并入标题行右端（与标题垂直居中），说明文字独占整行宽度。
        trailingHeadline = {
            // 淡色圆角底（primaryContainer），随动态取色变化。
            ValueIndicator(text = "$value $unit", enabled = enabled)
        },
    )
}

/** 正整数输入框。 */
@Composable
private fun NumberInputDialog(
    title: String,
    initial: Int,
    unit: String,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var text by remember { mutableStateOf(initial.toString()) }

    // v521：COUI 主题用 COUI 输入对话框外壳。
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiInputDialog(
            title = title,
            label = stringResource(R.string.value_input_hint) + " ($unit)",
            text = text,
            onTextChange = { text = it },
            keyboardType = KeyboardType.Number,
            confirmLabel = stringResource(android.R.string.ok),
            cancelLabel = stringResource(android.R.string.cancel),
            onConfirm = { text.trim().toIntOrNull()?.let(onConfirm) },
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
                suffix = { Text(unit) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        },
        confirmButton = {
            TextButton(
                onClick = { text.trim().toIntOrNull()?.let(onConfirm) }
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
