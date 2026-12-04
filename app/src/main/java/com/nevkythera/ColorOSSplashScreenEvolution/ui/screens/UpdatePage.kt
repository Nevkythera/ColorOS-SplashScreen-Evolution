package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateState
import com.Nevkythera.ColorOSSplashScreenEvolution.data.tryInstallUpdate
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.NoteText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.OptionWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedLoadingIndicator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry

/**
 * 独立的「检查更新」页面（v538）。
 *
 * 与 [UpdateDialog] 共用同一个 [UpdateController] 状态机：本页只用
 * `collectAsState()` 观察状态，所有检测/下载动作都走控制器，安装校验
 * 复用 [tryInstallUpdate]——两处入口的校验口径完全一致。
 *
 * UI 全部复用项目已有控件，COUI / M3E 各一套原生实现：
 *  - 骨架 [BasePanelPage]：大标题栏 + 折叠玻璃条 + 双主题重启菜单；
 *  - [SplicedColumnGroup] + [OptionWidget]：COUI 原生 CardListGroup /
 *    M3E SegmentedColumn，分割线与图标对齐均由控件内部按主题处理；
 *  - [ThemedLoadingIndicator]：COUI CompProgressIndicator / M3E LoadingIndicator。
 *
 * 页面内容按状态分段：版本信息 → 状态（检测中/最新/有新版本/错误）→
 * 下载进度 → 操作入口（检测 / 下载 / 安装 / 重试 / 发布页）。
 */
@Composable
internal fun UpdatePage(
    state: UpdateState,
    controller: UpdateController,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit,
) {
    val context = LocalContext.current

    // 未知来源安装权限：从设置页返回后自动重试安装（同弹窗口径）。
    val installPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        // 用户可能按返回键退出设置页（resultCode 非 OK），只要已授权就继续。
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
        if (allowed) {
            state.file?.let { tryInstallUpdate(context, it, controller) }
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

    val currentVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
    val releaseUrl = stringResource(R.string.open_source_url)

    BasePanelPage(
        title = stringResource(R.string.update_check),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick,
        // v541：本页顶栏固定折叠态（小标题 + 玻璃条），右上角重启 action 不需要。
        forceCollapsed = true,
        isRestartAvailable = false,
    ) {
        // ---- ① 说明 ----
        NoteText(text = stringResource(R.string.update_page_intro))
        Spacer(modifier = Modifier.height(14.dp))

        // ---- ② 版本信息（常驻）----
        SplicedColumnGroup(
            title = stringResource(R.string.update_page_group_version),
            entries = buildList {
                entry("current") {
                    OptionWidget(
                        title = stringResource(R.string.module_version),
                        description = currentVersion,
                        onClick = {},
                        showArrow = false,
                    )
                }
                state.release?.let { rel ->
                    entry("latest") {
                        OptionWidget(
                            title = stringResource(R.string.update_page_latest),
                            description = rel.version,
                            onClick = {},
                            showArrow = false,
                        )
                    }
                }
            }
        )

        // ---- ③ 状态：检测中 / 最新 / 有新版本 / 错误 ----
        SplicedColumnGroup(
            title = stringResource(R.string.update_page_group_status),
            entries = buildList {
                when {
                    state.checking -> {
                        entry("checking") {
                            OptionWidget(
                                title = stringResource(R.string.update_msg_checking),
                                description = null,
                                onClick = {},
                                showArrow = false,
                            )
                        }
                    }
                    state.error != null -> {
                        entry("error") {
                            OptionWidget(
                                title = stringResource(R.string.update_title_error),
                                description = state.error,
                                onClick = {},
                                showArrow = false,
                                isError = true,
                            )
                        }
                    }
                    state.release != null -> {
                        val rel = state.release!!
                        entry("available") {
                            OptionWidget(
                                title = stringResource(R.string.update_title_available, rel.version),
                                description = rel.title,
                                onClick = {},
                                showArrow = false,
                            )
                        }
                    }
                    state.file != null -> {
                        entry("ready") {
                            OptionWidget(
                                title = stringResource(R.string.update_title_ready),
                                description = stringResource(R.string.update_msg_ready),
                                onClick = {},
                                showArrow = false,
                            )
                        }
                    }
                    else -> {
                        entry("none") {
                            OptionWidget(
                                title = stringResource(R.string.update_msg_none),
                                description = null,
                                onClick = {},
                                showArrow = false,
                            )
                        }
                    }
                }
            }
        )

        // ---- ④ 更新说明（有新版本时）----
        state.release?.let { rel ->
            if (rel.notes.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                NoteText(
                    text = rel.notes,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        // ---- ⑤ 下载进度 ----
        if (state.downloading) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                ThemedLoadingIndicator(modifier = Modifier.height(24.dp))
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { state.downloadFraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                NoteText(
                    text = stringResource(
                        R.string.update_msg_downloading,
                        (state.downloadFraction * 100).toInt(),
                    ),
                    horizontalPadding = 0.dp,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // ---- ⑥ 操作 ----
        SplicedColumnGroup(
            title = stringResource(R.string.update_page_group_action),
            entries = buildList {
                entry("check") {
                    OptionWidget(
                        title = stringResource(R.string.update_page_check_now),
                        description = stringResource(R.string.update_check_desc),
                        onClick = { controller.check(manual = true, force = true) },
                        enabled = !state.checking && !state.downloading,
                    )
                }
                if (state.file != null) {
                    entry("install") {
                        OptionWidget(
                            title = stringResource(R.string.update_btn_install),
                            onClick = { requestInstall() },
                        )
                    }
                } else if (state.release != null) {
                    entry("download") {
                        OptionWidget(
                            title = stringResource(R.string.update_btn_download),
                            description = stringResource(R.string.update_page_size,
                                formatSize(state.release!!.size)),
                            onClick = { controller.download() },
                            enabled = !state.downloading,
                        )
                    }
                }
                if (state.error != null) {
                    entry("retry") {
                        OptionWidget(
                            title = stringResource(R.string.update_btn_retry),
                            onClick = { controller.check(manual = true, force = true) },
                            enabled = !state.checking,
                        )
                    }
                }
                entry("release_page") {
                    OptionWidget(
                        title = stringResource(R.string.update_page_release_page),
                        description = releaseUrl,
                        onClick = { openReleasePage(context, releaseUrl) },
                    )
                }
            }
        )
    }
}

/** 字节数格式化为可读大小（GitHub asset size 展示用）。 */
private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024f)
    else -> "$bytes B"
}

/** 浏览器打开 Release 页（与主页「开源地址」同款）。 */
private fun openReleasePage(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(url)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )
    }.onFailure {
        Toast.makeText(context, it.message.orEmpty(), Toast.LENGTH_SHORT).show()
    }
}
