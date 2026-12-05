package com.Nevkythera.ColorOSSplashScreenEvolution.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.R

/**
 * 安装前四重校验：未知来源权限 → 包可解析 → 包名/版本号 → 签名证书。
 *
 * 从 [com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.UpdateDialog] 抽出，
 * 供弹窗与独立的「检查更新」Activity 页面共用——校验口径必须只有一份，
 * 否则两处入口可能出现一处拦、一处放。
 *
 * 版本号按 X.Y.Z 三段比较（与远端检测一致）；版本号相同但 versionCode 更高
 * 仍允许安装（覆盖同版本重建的场景）。全部通过才交给系统安装器。
 *
 * @param onNeedPermission 缺少未知来源权限时的回调；为 null 时直接写入错误态。
 * @param skipVersionCheck 仅用于「模拟更新并安装」的临时调试入口：当前 APK 版本与
 *        已安装版本相同，调试安装时需要跳过「版本必须更高」这一条。正式检测/下载
 *        路径一律保持默认 false，签名校验仍照常执行。
 */
internal fun tryInstallUpdate(
    context: Context,
    file: java.io.File,
    controller: UpdateController,
    onNeedPermission: (() -> Unit)? = null,
    skipVersionCheck: Boolean = false,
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
    val archive: PackageInfo? =
        context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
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
    // 临时调试入口用当前 APK 走安装流程，版本必然相同，因此仅在显式 skipVersionCheck
    // 时跳过这一条；包名、签名证书、未知来源权限等正式校验一步不少。
    if (!skipVersionCheck) {
        val archiveVersion = archive.versionName.orEmpty()
        val currentVersion = current.versionName.orEmpty()
        val versionOk = AppUpdate.parseVersion(archiveVersion)?.let { a ->
            AppUpdate.parseVersion(currentVersion)?.let { b ->
                (0..2).firstOrNull { a[it] != b[it] }?.let { a[it] > b[it] }
            }
        }
        val ok = versionOk ?: run {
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
    if (expected == null || actual == null || expected.toSet() != actual.toSet()) {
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
    val launched = runCatching { context.startActivity(intent) }
    launched.onFailure {
        Toast.makeText(context, R.string.update_err_installer, Toast.LENGTH_SHORT).show()
    }
    if (launched.isSuccess) {
        // v544：安装器已拉起，标记待删；页面下次回到前台时再删，避免安装器还没读完 URI。
        controller.markPendingDelete(file)
    }
}
