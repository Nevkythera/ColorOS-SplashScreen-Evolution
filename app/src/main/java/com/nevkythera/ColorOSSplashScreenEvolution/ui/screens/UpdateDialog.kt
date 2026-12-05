package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.AppRelease
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateState
import com.Nevkythera.ColorOSSplashScreenEvolution.data.tryInstallUpdate
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog.BaseDialog

/**
 * 更新检测对话框（v538）。
 *
 * 外壳复用 [BaseDialog]：COUI 走原生 OverlayDialog + DialogButtonBar，
 * M3E 走 M3E Card + TextButton。这里只负责把 [UpdateState] 映射成标题/正文/按钮，
 * 并处理安装前的包名 / 版本号 / 签名证书比对。
 *
 * 状态机（确认按钮）：
 * - checking / downloading：忽略；
 * - file != null：安装；
 * - release != null：开始下载；
 * - error != null：重试；
 * - 否则：关闭。
 */
@Composable
internal fun UpdateDialog(
    state: UpdateState,
    controller: UpdateController,
) {
    if (!state.visible) return

    val context = LocalContext.current
    val currentController by rememberUpdatedState(controller)
    val currentState by rememberUpdatedState(state)

    // 未知来源安装权限：用户从设置页返回后自动重试安装。
    val installPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // 用户可能按返回键退出设置页（resultCode 非 OK），但只要已授权就继续安装。
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
        if (allowed) {
            currentState.file?.let { tryInstallUpdate(context, it, currentController) }
        }
    }

    fun requestInstall() {
        val file = state.file ?: return
        tryInstallUpdate(context, file, controller, onNeedPermission = {
            installPermissionLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                )
            )
        })
    }

    val title = when {
        state.checking -> stringResource(R.string.update_title_checking)
        state.downloading -> stringResource(R.string.update_title_downloading)
        state.error != null -> stringResource(R.string.update_title_error)
        state.file != null -> stringResource(R.string.update_title_ready)
        state.release != null -> stringResource(
            R.string.update_title_available,
            state.release!!.version,
        )
        else -> stringResource(R.string.update_title_none)
    }

    val description = when {
        state.checking -> stringResource(R.string.update_msg_checking)
        state.downloading -> stringResource(
            R.string.update_msg_downloading,
            (state.downloadFraction * 100).toInt(),
        )
        state.error != null -> state.error
        state.file != null -> stringResource(R.string.update_msg_ready)
        state.release != null -> buildString {
            append(state.release!!.title).append('\n')
            append(state.release!!.notes)
        }
        else -> stringResource(R.string.update_msg_none)
    }

    val confirmText = when {
        state.downloading || state.checking -> stringResource(R.string.update_btn_wait)
        state.file != null -> stringResource(R.string.update_btn_install)
        state.release != null -> stringResource(R.string.update_btn_download)
        state.error != null -> stringResource(R.string.update_btn_retry)
        else -> stringResource(R.string.dialog_confirm)
    }

    BaseDialog(
        title = title,
        iconRes = R.drawable.ic_restart_systemui,
        description = description,
        onDismissRequest = { controller.dismiss() },
        onConfirmation = {
            when {
                state.checking || state.downloading -> Unit
                state.file != null -> requestInstall()
                state.release != null -> controller.download()
                state.error != null -> controller.check(manual = true, force = true)
                else -> controller.dismiss()
            }
        },
        showDismiss = true,
        content = {
            if (state.downloading) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(
                        text = stringResource(
                            R.string.update_msg_downloading,
                            (state.downloadFraction * 100).toInt(),
                        ),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    LinearProgressIndicator(
                        progress = { state.downloadFraction },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        },
    )
}

/**
 * v552：启动 App 自动检查更新命中新版本时的**轻量提醒弹窗**。
 *
 * 与完整更新流程弹窗 [UpdateDialog] 分工：
 * - 本弹窗只提醒「发现新版本」，两个选项 ——「稍后」直接关闭、「前往更新」跳转到独立
 *   检查更新页 [com.Nevkythera.ColorOSSplashScreenEvolution.UpdateActivity]，由用户在那里
 *   决定下载/安装；不在这里触发下载，避免自动检查的静默流程拉起安装。
 * - 外壳仍复用 [BaseDialog]，COUI/M3E 双主题一致。
 *
 * @param release 自动检查命中的新版本
 * @param onLater 关闭提醒（稍后）
 * @param onGoUpdate 前往检查更新页
 */
@Composable
internal fun UpdateReminderDialog(
    release: AppRelease,
    onLater: () -> Unit,
    onGoUpdate: () -> Unit,
) {
    BaseDialog(
        title = stringResource(R.string.update_reminder_title),
        iconRes = R.drawable.ic_restart_systemui,
        description = stringResource(R.string.update_reminder_msg, release.version),
        onDismissRequest = onLater,
        onConfirmation = onGoUpdate,
        showDismiss = true,
        dismissText = stringResource(R.string.update_reminder_later),
        confirmText = stringResource(R.string.update_reminder_go),
        content = {},
    )
}
