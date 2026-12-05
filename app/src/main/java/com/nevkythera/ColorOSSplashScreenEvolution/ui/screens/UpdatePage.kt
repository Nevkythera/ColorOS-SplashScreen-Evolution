package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateState
import com.Nevkythera.ColorOSSplashScreenEvolution.data.tryInstallUpdate
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.UpdateActionButton
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 独立的「检查更新」页（v542 重写排版）。
 *
 * v542 起页面**只保留 apptopbar**，正文清空后按参考图重排：
 *  - 居中大标题：随状态给出「已是最新版本 / 发现新版本 / 检测中 / 检测失败」；
 *  - 版本胶囊：当前版本（检测出新版后显示新版本号）；
 *  - 更新内容：说明文本（有新版本时为 Release Notes）；
 *  - 底部高亮大按钮：检测 / 下载 / 安装 / 重试，按压形变见 [UpdateActionButton]。
 *
 * 逻辑仍与 [UpdateDialog] 共用同一个 [UpdateController]：本页只观察状态，
 * 所有检测/下载走控制器，安装校验复用 [tryInstallUpdate]（口径完全一致）。
 */
@Composable
internal fun UpdatePage(
    state: UpdateState,
    controller: UpdateController,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit,
) {
    val context = LocalContext.current
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

    // 未知来源安装权限：从设置页返回后自动重试安装（同弹窗口径）。
    val installPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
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

    // ---- 状态 → 三段文案（标题 / 版本胶囊 / 内容）----
    val headline: String
    val versionBadge: String
    val detail: String
    when {
        state.error != null -> {
            headline = stringResource(R.string.update_hero_error)
            versionBadge = currentVersion
            detail = state.error!!
        }
        state.checking -> {
            headline = stringResource(R.string.update_hero_checking)
            versionBadge = currentVersion
            detail = stringResource(R.string.update_msg_checking)
        }
        state.downloading -> {
            headline = stringResource(R.string.update_hero_downloading)
            versionBadge = state.release?.version ?: currentVersion
            detail = stringResource(
                R.string.update_msg_downloading,
                (state.downloadFraction * 100).toInt(),
            )
        }
        state.file != null -> {
            headline = stringResource(R.string.update_hero_ready)
            versionBadge = state.release?.version ?: currentVersion
            detail = stringResource(R.string.update_msg_ready)
        }
        state.release != null -> {
            headline = stringResource(R.string.update_hero_available)
            versionBadge = state.release!!.version
            detail = state.release!!.notes.ifBlank {
                stringResource(R.string.update_msg_none)
            }
        }
        else -> {
            headline = stringResource(R.string.update_hero_latest)
            versionBadge = currentVersion
            detail = stringResource(R.string.update_msg_none)
        }
    }

    // ---- 底部按钮：文案、动作、强调色、下载进度随状态切换 ----
    val buttonText: String
    val buttonEnabled: Boolean
    val buttonAction: () -> Unit
    // v543：检查到新版本（可下载/可安装）时按钮切强调色；仅下载态显示色块进度条。
    val buttonAccent: Boolean
    val buttonProgress: Float?
    when {
        state.checking || state.downloading -> {
            buttonText = stringResource(R.string.update_btn_wait)
            buttonEnabled = false
            buttonAction = {}
            buttonAccent = false
            // 只有 downloading 才推进度；checking 阶段保持普通透明态。
            buttonProgress = if (state.downloading) state.downloadFraction else null
        }
        state.file != null -> {
            buttonText = stringResource(R.string.update_btn_install)
            buttonEnabled = true
            buttonAction = { requestInstall() }
            buttonAccent = true
            buttonProgress = null
        }
        state.release != null -> {
            buttonText = stringResource(R.string.update_btn_download)
            buttonEnabled = true
            buttonAction = { controller.download() }
            buttonAccent = true
            buttonProgress = null
        }
        state.error != null -> {
            buttonText = stringResource(R.string.update_btn_retry)
            buttonEnabled = true
            buttonAction = { controller.check(manual = true, force = true) }
            buttonAccent = false
            buttonProgress = null
        }
        else -> {
            buttonText = stringResource(R.string.update_check)
            buttonEnabled = true
            buttonAction = { controller.check(manual = true, force = true) }
            buttonAccent = false
            buttonProgress = null
        }
    }

    BasePanelPage(
        title = stringResource(R.string.update_check),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick,
        // v541/542：顶栏固定折叠态、右上角 action 删除。
        forceCollapsed = true,
        isRestartAvailable = false,
        contentFillHeight = true,
    ) {
        // 页面占满剩余高度：上部弹性占位把内容推到视觉中心，底部按钮贴底。
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.weight(0.85f))

            // ---- ① 状态大标题 ----
            ThemedUpdateText(
                text = headline,
                color = if (isCoui) COUITheme.colorScheme.labelPrimary
                        else MaterialTheme.colorScheme.onSurface,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            )

            Spacer(modifier = Modifier.height(16.dp))

            // ---- ② 版本胶囊 ----
            val badgeColor = if (isCoui) COUITheme.colorScheme.container8
                             else MaterialTheme.colorScheme.surfaceContainerHigh
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(badgeColor)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                ThemedUpdateText(
                    text = versionBadge,
                    color = if (isCoui) COUITheme.colorScheme.labelSecondary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // ---- ③ 更新内容 ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.15f, fill = true)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp),
            ) {
                ThemedUpdateText(
                    text = stringResource(R.string.update_changelog),
                    color = if (isCoui) COUITheme.colorScheme.labelPrimary
                            else MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                ThemedUpdateText(
                    text = detail,
                    color = if (isCoui) COUITheme.colorScheme.labelPrimary
                            else MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 24.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ---- ④ 底部主按钮（v543：填满宽度；COUI 原生 CouiButton + 下载色块进度条）----
            UpdateActionButton(
                text = buttonText,
                onClick = buttonAction,
                enabled = buttonEnabled,
                accent = buttonAccent,
                downloadProgress = buttonProgress,
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/** 双主题文本：COUI 走 CouiText，M3E 走 Material3 Text。 */
@Composable
private fun ThemedUpdateText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiText(
            text = text,
            color = color,
            style = COUITheme.textStyles.bodyXL.copy(
                fontSize = fontSize,
                fontWeight = fontWeight,
                textAlign = textAlign ?: TextAlign.Start,
                lineHeight = lineHeight,
            ),
            modifier = modifier,
        )
    } else {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textAlign = textAlign,
            lineHeight = lineHeight,
            modifier = modifier,
        )
    }
}
