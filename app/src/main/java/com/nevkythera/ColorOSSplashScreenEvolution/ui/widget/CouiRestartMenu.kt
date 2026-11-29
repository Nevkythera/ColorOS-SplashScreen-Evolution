package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalCouiOverlayBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiDialogBackgroundColor
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberCouiDialogBlur
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.ListDialogItem
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.overlay.OverlayListDialog
import io.github.suqi8.coui.kmp.layout.DialogButtonBar

private const val ACTION_NONE = ""
private const val ACTION_SYSTEMUI = "systemui"
private const val ACTION_REBOOT = "reboot"
private const val ACTION_LAUNCHER = "launcher"

/** 阶段：0=关闭，1=选项菜单，2=二次确认，3=菜单退出中（即将进入确认），4=确认退出中。 */
private const val STAGE_CLOSED = 0
private const val STAGE_MENU = 1
private const val STAGE_CONFIRM = 2
private const val STAGE_MENU_EXITING = 3
private const val STAGE_CONFIRM_EXITING = 4

/**
 * COUI 17 专用重启菜单（v536）。
 *
 * 全程用 COUI **原生对话框**，不再自绘列表按钮：
 *  - 「选项」阶段：[OverlayListDialog]（= COUI `setItems` 列表对话框）。每行是全宽
 *    secondary 胶囊按钮，官方 `CellPaddingEdge` 左右边距 + `StackedButtonMinHeight`
 *    行高，纯文字不带图标；
 *  - 「确认」阶段：[OverlayDialog] + 官方 [DialogButtonBar]（取消 / 确认）。
 *
 * 两级用两个对话框实例串行 —— 真正的二次确认弹窗，而非同一浮层内淡入淡出切换。
 * 任意时刻只有一个对话框处于显示态，dim 不叠加。两者都继承 AppTheme 注入的
 * 材质模糊 backdrop 与官方进退场动画。
 *
 * 关闭全程走两阶段：show=false 播完退出动画后才回调 [onDismiss]，
 * 避免调用方直接把对话框移出组合导致退出动画被截断。
 *
 * @param launcherMode 桌面模式（锁屏进入桌面动画页专用）：选项只留「重启桌面」一行。
 */
@Composable
fun CouiRestartMenu(
    visible: Boolean,
    onDismiss: () -> Unit,
    onRestartSystemUi: () -> Unit,
    onRebootSystem: () -> Unit,
    launcherMode: Boolean = false,
    onRestartLauncher: () -> Unit = {},
) {
    val backdrop = LocalCouiOverlayBackdrop.current
    val hasBlur = backdrop != null
    val dialogBg = couiDialogBackgroundColor(hasBlur)
    val dialogBlur = rememberCouiDialogBlur(backdrop)

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnRestartSystemUi by rememberUpdatedState(onRestartSystemUi)
    val currentOnRebootSystem by rememberUpdatedState(onRebootSystem)
    val currentOnRestartLauncher by rememberUpdatedState(onRestartLauncher)

    var stage by remember { mutableStateOf(STAGE_CLOSED) }
    var pending by remember { mutableStateOf(ACTION_NONE) }
    var confirmPending by remember { mutableStateOf(false) }

    // 每次打开都回到选项阶段。
    LaunchedEffect(visible) {
        if (visible) {
            pending = ACTION_NONE
            confirmPending = false
            stage = STAGE_MENU
        }
    }

    val confirmMessage = when (pending) {
        ACTION_REBOOT -> stringResource(R.string.reboot_confirm_message)
        ACTION_LAUNCHER -> stringResource(R.string.restart_launcher_confirm_message)
        else -> stringResource(R.string.restart_confirm_message)
    }

    // 选项列表：纯文字、无图标（ListDialogItem.icon 默认 null）。
    val options = if (launcherMode) {
        listOf(
            ListDialogItem(text = stringResource(R.string.restart_launcher)),
        )
    } else {
        listOf(
            ListDialogItem(text = stringResource(R.string.restart_systemui)),
            ListDialogItem(text = stringResource(R.string.restart_device)),
        )
    }
    val optionActions = if (launcherMode) {
        listOf(ACTION_LAUNCHER)
    } else {
        listOf(ACTION_SYSTEMUI, ACTION_REBOOT)
    }

    // ---------- 阶段一：选项菜单（COUI 原生列表对话框） ----------
    OverlayListDialog(
        show = visible && stage == STAGE_MENU,
        items = options,
        onItemClick = { index ->
            pending = optionActions.getOrElse(index) { ACTION_NONE }
            stage = STAGE_MENU_EXITING
        },
        title = stringResource(R.string.restart_title),
        backgroundColor = dialogBg,
        backgroundModifier = dialogBlur,
        materialStroke = hasBlur,
        enableWindowDim = true,
        onDismissRequest = {
            // 点外部 / 系统返回：退出动画播完后回调关闭。
            stage = STAGE_CLOSED
        },
        onDismissFinished = {
            when (stage) {
                STAGE_MENU_EXITING -> stage = STAGE_CONFIRM // 选项退出完毕 → 弹确认
                STAGE_CLOSED -> currentOnDismiss()
                else -> Unit
            }
        },
    )

    // ---------- 阶段二：二次确认（COUI 原生对话框 + 官方按钮栏） ----------
    OverlayDialog(
        show = visible && stage == STAGE_CONFIRM,
        title = stringResource(R.string.restart_title),
        summary = confirmMessage,
        backgroundColor = dialogBg,
        backgroundModifier = dialogBlur,
        materialStroke = hasBlur,
        enableWindowDim = true,
        onDismissRequest = {
            confirmPending = false
            stage = STAGE_CLOSED
        },
        onDismissFinished = {
            if (stage == STAGE_CONFIRM_EXITING) {
                val execute = confirmPending
                confirmPending = false
                if (execute) {
                    when (pending) {
                        ACTION_REBOOT -> currentOnRebootSystem()
                        ACTION_LAUNCHER -> currentOnRestartLauncher()
                        else -> currentOnRestartSystemUi()
                    }
                }
                currentOnDismiss()
            }
        },
        content = {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = stringResource(R.string.dialog_cancel),
                ) {
                    confirmPending = false
                    stage = STAGE_CONFIRM_EXITING
                },
                positive = DialogButtonBarAction(
                    text = stringResource(R.string.dialog_confirm),
                ) {
                    confirmPending = true
                    stage = STAGE_CONFIRM_EXITING
                },
            )
        },
    )
}
