package com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalCouiOverlayBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiDialogBackgroundColor
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberCouiDialogBlur
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CapsuleShapes
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 通用对话框外壳 —— 对应 MCGA 的 `BaseDialog`。
 *
 * - **M3E**：原样 M3E Card + Icon + TextButton；
 * - **COUI 17**：完全照搬官方 `OverlayDialog` —— 宿主是 AppTheme 的 COUI
 *   `Scaffold` popup host，自带 COUI 17 进退场弹簧、返回手势 predict-back、窗口遮罩、
 *   对话框级凝光模糊与材质描边；标题/摘要走官方槽位，按钮栏用官方 `DialogButtonBar`。
 *   采用 overlay 方案：宿主在 COUI Scaffold 的 popup host 而非独立窗口或标准 Dialog，
 *   兼顾稳定（不触发 dispatcher 冲突）与完整的观感/动效。
 *
 * 作为通用外壳供各对话框复用，顶部图标 [iconRes] 参数化：不同对话框传入各自图标，
 * 无需图标时传 null。
 *
 * @param iconRes 顶部图标；null 表示不显示
 * @param content 标题/图标与底部按钮之间的内容区
 */
@Composable
fun BaseDialog(
    title: String,
    iconRes: Int?,
    onDismissRequest: () -> Unit,
    onConfirmation: () -> Unit,
    description: String? = null,
    /** 是否显示左下角否定按钮（纯提示框传 false，只留肯定键）。 */
    showDismiss: Boolean = true,
    /** 是否显示右下角肯定按钮；只保留一个按钮时传 false。 */
    showConfirmation: Boolean = true,
    /** 否定按钮点击回调；null = 走 [onDismissRequest]。 */
    onNegative: (() -> Unit)? = null,
    /** 自定义否定/肯定按钮文案；null = 用默认「取消」「确定」。 */
    dismissText: String? = null,
    confirmText: String? = null,
    content: @Composable () -> Unit
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // 完全照搬 COUI 官方 OverlayDialog —— 宿主是 AppTheme 里的 COUI Scaffold
        // 的 popup host（不是窗口、也不是标准 Compose Dialog），自带 COUI 17 进退场
        // 弹簧动画、返回手势 predict-back 缩放、窗口遮罩与材质描边。
        val backdrop = LocalCouiOverlayBackdrop.current
        val hasBlur = backdrop != null

        // COUI 退出动画由 show 的 true→false 驱动。这里内部两阶段关闭：先播官方退出动画，
        // 结束再回调调用方。
        val currentOnDismiss by rememberUpdatedState(onDismissRequest)
        val currentOnConfirm by rememberUpdatedState(onConfirmation)
        val currentOnNegative by rememberUpdatedState(onNegative)
        var visible by remember { mutableStateOf(true) }
        var confirmPending by remember { mutableStateOf(false) }
        var negativePending by remember { mutableStateOf(false) }

        fun requestDismiss() {
            if (!visible) return
            confirmPending = false
            negativePending = false
            visible = false
        }

        fun requestConfirm() {
            if (!visible) return
            confirmPending = true
            negativePending = false
            visible = false
        }

        fun requestNegative() {
            if (!visible) return
            confirmPending = false
            negativePending = true
            visible = false
        }

        OverlayDialog(
            show = visible,
            title = title,
            summary = description,
            backgroundColor = couiDialogBackgroundColor(hasBlur),
            backgroundModifier = rememberCouiDialogBlur(backdrop),
            materialStroke = hasBlur,
            onDismissRequest = { requestDismiss() },
            onDismissFinished = {
                when {
                    confirmPending -> currentOnConfirm()
                    negativePending -> currentOnNegative?.invoke() ?: currentOnDismiss()
                    else -> currentOnDismiss()
                }
            },
            customContent = {
                // COUI 原生对话框的 icon 槽位（标题上方 customPanel）
                if (iconRes != null) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CouiIcon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = COUITheme.colorScheme.labelPrimary,
                        )
                    }
                }
                // 标题/摘要与按钮之间的自定义内容区（取色盘、动画预览等）。
                Box(modifier = Modifier.fillMaxWidth()) { content() }
            },
            content = {
                // COUI 原生材质按钮栏（胶囊按压/回弹/边缘光完整动效）。
                DialogButtonBar(
                    negative = if (showDismiss) {
                        DialogButtonBarAction(
                            text = dismissText ?: stringResource(R.string.dialog_cancel),
                            onClick = { if (onNegative != null) requestNegative() else requestDismiss() },
                        )
                    } else null,
                    positive = if (showConfirmation) {
                        DialogButtonBarAction(
                            text = confirmText ?: stringResource(R.string.dialog_confirm),
                            onClick = { requestConfirm() },
                        )
                    } else null,
                )
            },
        )
        return
    }

    Dialog(onDismissRequest = onDismissRequest) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = CapsuleShapes.single(24.dp)
        ) {
            Column(
                modifier = Modifier,
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (iconRes != null) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(vertical = 24.dp)
                            .size(28.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                if (description != null) {
                    Text(
                        text = description,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(
                            top = 12.dp, bottom = 8.dp, start = 12.dp, end = 12.dp
                        )
                    )
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    content()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (showDismiss) {
                        TextButton(
                            onClick = {
                                if (onNegative != null) {
                                    onNegative()
                                    onDismissRequest()
                                } else {
                                    onDismissRequest()
                                }
                            },
                            modifier = Modifier.padding(
                                top = 8.dp, bottom = 8.dp, start = 8.dp, end = 4.dp
                            )
                        ) {
                            Text(dismissText ?: stringResource(R.string.dialog_cancel))
                        }
                    }
                    if (showConfirmation) {
                        TextButton(
                            onClick = onConfirmation,
                            modifier = Modifier.padding(
                                top = 8.dp, bottom = 8.dp, start = 4.dp, end = 16.dp
                            )
                        ) {
                            Text(confirmText ?: stringResource(R.string.dialog_confirm))
                        }
                    }
                }
            }
        }
    }
}
