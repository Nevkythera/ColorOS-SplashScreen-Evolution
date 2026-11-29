@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalCouiOverlayBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiDialogBackgroundColor
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberCouiDialogBlur
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldDefaults
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogContentLayout
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialogHost

/**
 * COUI 17 原生输入对话框（v526：修复 IME 位移 + 输入错位）。
 *
 * ## v524~v525 的问题
 * 直接照搬官方 `OverlayInputDialog`，它内部走 `DialogContentLayout` 的默认
 * `defaultWindowInsetsPadding = true` —— 给面板叠加
 * `WindowInsets.ime.union(navigationBars)` 的 bottom padding。这套 padding 是为
 * **adjustResize 的独立 Dialog 窗口**设计的（窗口先缩到键盘之上，面板再加 inset）；
 * 而我们的 overlay 承载是同一 Activity 全屏窗口，键盘弹起时这块 inset 会二次抬高
 * 面板 →「唤出输入法后 dialog 向上过渡位移」。面板在位移中又立刻 `requestFocus`，
 * 光标/输入法锚点错位 →「input 容器往错误的地方添加字符」。
 *
 * ## v526 修法
 * 复用 COUI 官方 `DialogContentLayout` + `OverlayDialogHost`（同为 overlay 承载，
 * 能继承 AppTheme 注入的 NavigationEventDispatcherOwner，不触发 v522 的崩溃），
 * 但显式传 `defaultWindowInsetsPadding = false`，关掉这块为独立窗口设计的 IME padding。
 * 输入内容仍用 COUI 官方 `TextField(backgroundMode = Line)` + `FocusRequester`，
 * 保留完整 COUI 17 材质、浮动标签、清除按钮与进退场弹簧——只是不再被键盘顶起。
 *
 * `DialogContentLayout` / `OverlayDialogHost` 在 COUI 2.1.0 是 internal，
 * 文件头已用 @file:Suppress("INVISIBLE_REFERENCE","INVISIBLE_MEMBER") 放行。
 *
 * 供数值输入（Float / Int）等复用，只管「一个输入框 + 确认/取消」。
 *
 * @param text 当前输入文本（受控）
 * @param onTextChange 文本变化回调
 * @param keyboardType 键盘类型
 */
@Composable
fun CouiInputDialog(
    title: String,
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val backdrop = LocalCouiOverlayBackdrop.current
    val hasBlur = backdrop != null
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    // v528：COUI 的进退场动画由 show 的 true→false 驱动。调用方是直接把对话框
    // 移出组合的，原来写死 show=true 导致没有退出动画。这里内部做两阶段关闭：
    // 先置 visible=false 播完 COUI 官方退出动画，onDismissFinished 再真正回调调用方。
    var visible by remember { mutableStateOf(true) }
    var confirmPending by remember { mutableStateOf(false) }

    DialogContentLayout(
        show = visible,
        title = title,
        titleColor = DialogDefaults.titleColor(),
        summaryColor = DialogDefaults.summaryColor(),
        backgroundColor = couiDialogBackgroundColor(hasBlur),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DialogDefaults.insideMargin,
        popupHost = { visible, content ->
            OverlayDialogHost(
                visible = visible,
                renderInRootScaffold = true,
                content = content,
            )
        },
        backgroundModifier = rememberCouiDialogBlur(backdrop),
        enableWindowDim = true,
        // v528：恢复 COUI 官方 IME inset padding —— 键盘弹起时面板自己抬到键盘上方。
        // 窗口侧已用 adjustNothing 固定，Activity 不会跟着平移，因此不会重复位移。
        defaultWindowInsetsPadding = true,
        onDismissRequest = {
            confirmPending = false
            visible = false
        },
        onDismissFinished = {
            if (confirmPending) currentOnConfirm() else currentOnDismiss()
        },
        materialStroke = hasBlur,
        customContentPaddingBottom = 0.dp,
        customContent = {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(focusRequester) {
                runCatching { focusRequester.requestFocus() }
            }
            // v527：自持 TextFieldValue 把 selection 握在对话框自己的状态里。
            // COUI 的 String 版 TextField 内部会 `textFieldValueState.copy(text = value)`
            // 再用 SideEffect 回写，父层受控 text 变化时会把光标重置到 0 —— 真机表现为
            // 「输入第一个字符后光标跑到字符前面」。这里直接用 TextFieldValue 重载，
            // selection 由我们保留，只在外部 text 真的不一致时同步。
            var fieldValue by remember {
                mutableStateOf(TextFieldValue(text = text, selection = TextRange(text.length)))
            }
            LaunchedEffect(text) {
                if (fieldValue.text != text) {
                    fieldValue = TextFieldValue(text = text, selection = TextRange(text.length))
                }
            }
            TextField(
                value = fieldValue,
                onValueChange = { new ->
                    fieldValue = new
                    if (new.text != text) onTextChange(new.text)
                },
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .padding(vertical = 8.dp)
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                backgroundMode = TextFieldMode.Line,
                colors = TextFieldDefaults.textFieldColors(),
                label = label,
                showClearButton = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                maxLines = 5,
            )
        },
        content = {
            DialogButtonBar(
                negative = DialogButtonBarAction(text = cancelLabel) {
                    confirmPending = false
                    visible = false
                },
                positive = DialogButtonBarAction(text = confirmLabel) {
                    confirmPending = true
                    visible = false
                },
            )
        },
    )
}
