package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.LauncherEnterAnimActivity
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.data.XposedRepo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog.BaseDialog
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.HighlightSwitchCard
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.OptionWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry

/**
 * 「仿Pixel桌面动画」二级页（v292 起改为**总门控页**；v295 入口进「模块功能」组）。
 *
 * 页面结构（与 [ExtraFeaturesPage] 同范式：高亮门控卡 + 带标题的「模块功能」拼接组）：
 * ```
 * ┌ 仿Pixel桌面动画 ──────────── ［重启：重启桌面］┐
 * │ ［高亮卡片］总开关 ( ● )                       │  ← 总门控（L1~L4 全链，无注释）
 * │                                              │
 * │ 模块功能                                      │  ← 分组标题（feature_module_group）
 * │   进入桌面动画 >                              │  ← 三级页入口（总开关关闭时置灰）
 * └──────────────────────────────────────────────┘
 * ```
 *
 * v295：原「独立拼接卡入口」改为嵌入 [SplicedColumnGroup] 带 `feature_module_group`
 * 标题的「模块功能」列表组，与附加功能页 / 设置页的二级页结构完全对齐；
 * 入口项自身仍套 `Modifier.clip(shape)`（由 entry 形状驱动圆角），总开关关闭时置灰。
 *
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LauncherUnlockAnimPage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit,
    onRestartLauncher: () -> Unit
) {
    val context = LocalContext.current

    // v463：打开总开关并实际发出作用域申请后的提示框（审批失败时由回调收回）。
    var showScopeRequestedDialog by remember { mutableStateOf(false) }

    BasePanelPage(
        title = stringResource(R.string.feature_launcher_unlock_anim),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick,
        restartLauncherMode = true,
        onRestartLauncher = onRestartLauncher
    ) {
        Column {
            // ---- ① 总开关（总门控，无注释）----
            Spacer(modifier = Modifier.height(8.dp))
            HighlightSwitchCard(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp),
                title = stringResource(R.string.unlock_anim_master_title),
                checked = config.unlockAnimEnabled,
                onCheckedChange = { on ->
                    store.setUnlockAnimEnabled(on)
                    onConfigChange(config.copy(unlockAnimEnabled = on))
                    // v461：桌面（com.android.launcher）已移出静态作用域清单 ——
                    // 打开总开关 = 动态申请桌面作用域（LSPosed 弹审批框，缺了才申请）；
                    // 关闭 = 自动移出（无审批框，静默生效）。失败仅记日志。
                    val repo = XposedRepo.getInstance(context)
                    if (on) {
                        if (!repo.currentScope().contains(XposedRepo.LAUNCHER_PKG)) {
                            // 先亮出提示框，再发申请；若服务未绑定等立即失败，
                            // onFailed 会把提示框收回去并弹 Toast。
                            showScopeRequestedDialog = true
                            repo.requestScope(
                                packages = listOf(XposedRepo.LAUNCHER_PKG),
                                onApproved = {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.scope_request_approved),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onFailed = { reason ->
                                    showScopeRequestedDialog = false
                                    Toast.makeText(
                                        context,
                                        if (reason.isBlank()) {
                                            context.getString(R.string.scope_request_failed)
                                        } else {
                                            context.getString(
                                                R.string.scope_request_failed_reason, reason
                                            )
                                        },
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    } else {
                        repo.removeScope(listOf(XposedRepo.LAUNCHER_PKG))
                    }
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // ---- ② 「模块功能」分组：进入桌面动画入口 ----
            // 与 ExtraFeaturesPage 等二级页同范式：带标题的拼接分组卡；
            // 入口项总开关关闭时整条置灰（enabled = unlockAnimEnabled）。
            SplicedColumnGroup(
                title = stringResource(R.string.feature_module_group),
                entries = buildList {
                    entry("unlock_enter_anim") { shape ->
                        OptionWidget(
                            modifier = Modifier.clip(shape),
                            iconRes = R.drawable.home_filled,
                            title = stringResource(R.string.unlock_anim_enter_title),
                            description = stringResource(R.string.unlock_anim_enter_desc),
                            enabled = config.unlockAnimEnabled,
                            onClick = { LauncherEnterAnimActivity.start(context) }
                        )
                    }
                    // v330：图标动态圆角（强制拉面条分层动画 + 圆角过渡到屏幕圆角）
                    entry("icon_dynamic_radius") { shape ->
                        SwitchWidget(
                            modifier = Modifier.clip(shape),
                            // v394：无图标且不保留图标占位，文字顶左提升可读性。
                            reserveIconSpace = false,
                            title = stringResource(R.string.icon_dynamic_radius_title),
                            description = stringResource(R.string.icon_dynamic_radius_desc),
                            enabled = config.unlockAnimEnabled,
                            checked = config.iconDynamicRadiusEnabled,
                            onCheckedChange = { on ->
                                store.setIconDynamicRadiusEnabled(on)
                                onConfigChange(config.copy(iconDynamicRadiusEnabled = on))
                            }
                        )
                    }
                }
            )
        }
    }

    // v463：作用域申请提示框（纯提示，只有确认键）。
    if (showScopeRequestedDialog) {
        BaseDialog(
            title = stringResource(R.string.scope_launcher_requested_title),
            iconRes = R.drawable.scope,
            description = stringResource(R.string.scope_launcher_requested_desc),
            onDismissRequest = { showScopeRequestedDialog = false },
            onConfirmation = { showScopeRequestedDialog = false },
            showDismiss = false
        ) { }
    }
}
