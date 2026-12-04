package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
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
import androidx.core.content.FileProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.AppUpdate
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateState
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
            currentState.file?.let { tryInstall(context, it, currentController) }
        }
    }

    fun requestInstall() {
        val file = state.file ?: return
        tryInstall(context, file, controller, onNeedPermission = {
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
 * 安装前四重校验：未知来源权限 → 包可解析 → 包名/版本号 → 签名证书。
 * 版本号按 X.Y.Z 三段比较（与远端检测一致）；版本号相同但 versionCode 更高
 * 仍允许安装（覆盖同版本重建的场景）。全部通过才交给系统安装器。
 */
private fun tryInstall(
    context: Context,
    file: java.io.File,
    controller: UpdateController,
    onNeedPermission: (() -> Unit)? = null,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    ) {
        if (onNeedPermission != null) {
            onNeedPermission()
        } else {
            controller.installError(context.getString(R.string.update_err_permission))
        }
        return
    }

    val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
    val archive: PackageInfo? = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
    if (archive == null) {
        controller.installError(context.getString(R.string.update_err_parse))
        return
    }
    if (archive.packageName != context.packageName) {
        controller.installError(context.getString(R.string.update_err_package))
        return
    }

    val current: PackageInfo = context.packageManager.getPackageInfo(context.packageName, flags)

    // 版本号（X.Y.Z）三段比较为主；无法解析时回退 versionCode。
    val archiveVersion = archive.versionName.orEmpty()
    val currentVersion = current.versionName.orEmpty()
    val versionOk = AppUpdate.parseVersion(archiveVersion)?.let { a ->
        AppUpdate.parseVersion(currentVersion)?.let { b ->
            (0..2).firstOrNull { a[it] != b[it] }?.let { a[it] > b[it] }
        }
    }
    val ok = versionOk ?: run {
        // 版本号解析失败：回退 versionCode 数值比较。
        val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION") archive.versionCode.toLong()
        }
        val currentCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            current.longVersionCode
        } else {
            @Suppress("DEPRECATION") current.versionCode.toLong()
        }
        archiveCode > currentCode
    }
    if (!ok) {
        controller.installError(context.getString(R.string.update_err_version))
        return
    }

    val expected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        current.signingInfo?.apkContentsSigners
    } else {
        @Suppress("DEPRECATION") current.signatures
    }
    val actual = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        archive.signingInfo?.apkContentsSigners
    } else {
        @Suppress("DEPRECATION") archive.signatures
    }
    if (expected == null || actual == null ||
        expected.toSet() != actual.toSet()
    ) {
        controller.installError(context.getString(R.string.update_err_signature))
        return
    }

    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.updatefiles",
        file,
    )
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, R.string.update_err_installer, Toast.LENGTH_SHORT).show()
    }
}
