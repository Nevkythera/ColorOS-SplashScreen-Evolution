package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.data.XposedRepo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog.BaseDialog
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppLocale
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.ConfigBackup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding.OnboardingPreferences
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalThemeDepthSwitcher
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.ThemeColorPreset
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ChoiceWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.OptionWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry
import com.Nevkythera.ColorOSSplashScreenEvolution.util.AppRestartPromptState
import com.Nevkythera.ColorOSSplashScreenEvolution.util.AppRestarter
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LauncherIconController
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.ThemeSwitcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设定页 —— 按语义分组承载各项配置：外观、动画、个性化、配置管理与调试。
 *
 * 入口在关于页；作为独立二级页用 [BasePanelPage] 承载，主题切换仍走
 * ThemeSwitchDepthHost 提供的景深过渡（最外层包裹整个导航宿主）。
 * 语言索引在本页自持：LocaleManager.apply() 会重建 Activity，重建后由
 * LocaleManager.current() 重新读回，这里只需记住索引供当前组合回显。
 */
@Composable
fun SettingsPage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit,
) {
    val context = LocalContext.current
    val isCouiNow = config.uiTheme == CseConfig.UI_THEME_COUI
    val themeDepthSwitcher = LocalThemeDepthSwitcher.current
    // "跟随系统"在 A12 以下被过滤；M3E 下再隐藏 COUI 专属的「COUI蓝」。
    // 可见索引与 ordinal 分离持久化。
    val availablePresets = if (isCouiNow) {
        ThemeColorPreset.available()
    } else {
        ThemeColorPreset.availableForM3e()
    }
    // 生效预设：COUI蓝在 M3E 下临时映射为「跟随系统」，持久化值不变。
    val currentPreset = ThemeColorPreset.resolve(config.themeColorPreset, isCouiNow)

    var languageIndex by remember { mutableStateOf(LocaleManager.current(context)) }
    val languageOptions = listOf(
        stringResource(R.string.language_follow_system),
        stringResource(R.string.language_zh_cn),
        stringResource(R.string.language_en),
    )

    BasePanelPage(
        title = stringResource(R.string.settings_page_title),
        onBackClick = onBackClick,
        onRestartClick = {},
        isRestartAvailable = false,
    ) {
        // ---- 外观 ----
        SplicedColumnGroup(
            title = stringResource(R.string.appearance_title),
            entries = buildList {
                // 主题选择为 dropdown 卡片（ChoiceWidget 已按 COUI / M3E 原生分流）。
                entry("ui_theme") {
                    ChoiceWidget(
                        iconRes = R.drawable.format_color_fill,
                        title = stringResource(R.string.ui_theme),
                        description = stringResource(R.string.feature_appearance_desc),
                        selectedIndex = if (isCouiNow) 1 else 0,
                        options = listOf("M3E", "COUI 17.0"),
                        onSelect = { index ->
                            val target = if (index == 1) {
                                CseConfig.UI_THEME_COUI
                            } else {
                                CseConfig.UI_THEME_M3E
                            }
                            if (target != config.uiTheme) {
                                val applyChange = {
                                    store.setUiTheme(target)
                                    onConfigChange(config.copy(uiTheme = target))
                                    ThemeSwitcher.recreateAll(context)
                                }
                                val switcher = themeDepthSwitcher
                                if (switcher != null) switcher.switch(applyChange) else applyChange()
                            }
                        }
                    )
                }
                // 两个主题都能选主题色；M3E 下隐藏 COUI 专属的「COUI蓝」。
                // COUI蓝从 COUI 带进 M3E 时只是临时按「跟随系统」生效，持久化值不动；
                // 用户在 M3E 下真正改了配色才写回，此后两个主题都跟随它。
                entry("theme_color_preset") {
                    ChoiceWidget(
                        iconRes = R.drawable.blur_on,
                        title = stringResource(R.string.theme_color_preset),
                        description = stringResource(R.string.theme_color_preset_desc),
                        options = availablePresets.map { it.label },
                        selectedIndex = availablePresets.indexOf(currentPreset).coerceAtLeast(0),
                        onSelect = { visibleIndex ->
                            val target = availablePresets.getOrNull(visibleIndex)?.ordinal
                            // 用生效预设比较：M3E 下点当前显示的「跟随系统」不算切换，
                            // 避免把 COUI 里选的 COUI蓝误写成永久的跟随系统。
                            if (target != null && target != currentPreset.ordinal) {
                                val applyChange = {
                                    store.setThemeColorPreset(target)
                                    onConfigChange(config.copy(themeColorPreset = target))
                                    ThemeSwitcher.recreateAll(context)
                                }
                                val switcher = themeDepthSwitcher
                                if (switcher != null) switcher.switch(applyChange) else applyChange()
                            }
                        }
                    )
                }
            }
        )

        // ---- 动画 ----
        SplicedColumnGroup(
            title = stringResource(R.string.group_animation),
            entries = buildList {
                entry("shared_element_transition") {
                    SwitchWidget(
                        iconRes = R.drawable.animation,
                        title = stringResource(R.string.shared_element_transition),
                        description = stringResource(R.string.shared_element_transition_desc),
                        checked = config.sharedElementTransition,
                        onCheckedChange = {
                            store.setSharedElementTransition(it)
                            onConfigChange(config.copy(sharedElementTransition = it))
                        }
                    )
                }
            }
        )

        // ---- 个性化（桌面图标 + 一般设置） ----
        SplicedColumnGroup(
            title = stringResource(R.string.group_personalize),
            entries = buildList {
                entry("show_launcher_icon") {
                    SwitchWidget(
                        iconRes = R.drawable.shortcut,
                        title = stringResource(R.string.show_launcher_icon),
                        checked = config.showLauncherIcon,
                        onCheckedChange = { on ->
                            if (LauncherIconController.setIconVisible(context, on, config.useBackupIcon)) {
                                store.setShowLauncherIcon(on)
                                onConfigChange(config.copy(showLauncherIcon = on))
                            } else {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.switch_failed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    )
                }
                // 备用桌面图标（人物像素画 + CSE；与默认四叶草图标已对调）。
                // 真正的桌面切换走 LauncherIconController.setBackupIcon（两个
                // 互斥 activity-alias 的启用态）；此处仅持久化 UI 态供回显。
                entry("use_backup_icon") {
                    SwitchWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.use_backup_icon),
                        checked = config.useBackupIcon,
                        onCheckedChange = { on ->
                            if (LauncherIconController.setBackupIcon(context, on)) {
                                store.setUseBackupIcon(on)
                                onConfigChange(config.copy(useBackupIcon = on))
                            } else {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.switch_failed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    )
                }
                entry("detailed_log") {
                    SwitchWidget(
                        iconRes = R.drawable.log,
                        title = stringResource(R.string.detailed_log),
                        description = stringResource(R.string.detailed_log_desc),
                        checked = config.detailedLog,
                        onCheckedChange = {
                            store.setDetailedLog(it)
                            onConfigChange(config.copy(detailedLog = it))
                        }
                    )
                }
                entry("language") {
                    // 顺序很重要 —— 先持久化，再重建。
                    // LocaleManager.apply() 内部会 recreate()，新 Activity 起来时
                    // 必须已经能读到新语言（由 persist 保证）。
                    ChoiceWidget(
                        iconRes = R.drawable.language,
                        title = stringResource(R.string.language),
                        description = stringResource(R.string.language_desc),
                        selectedIndex = languageIndex,
                        options = languageOptions,
                        onSelect = { index ->
                            if (index != languageIndex) {
                                LocaleManager.persist(context, index)
                                LocaleManager.apply(index)
                                languageIndex = index
                            }
                        }
                    )
                }
                if (context.resources.configuration.locales[0].language == "en") {
                    entry("language_ai_note") {
                        Text(
                            text = stringResource(R.string.language_ai_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
                        )
                    }
                }
            }
        )

        SettingsConfigBackupGroup(store = store)

        // ---- 调试 ----
        //   便于测试启动引导：重置后下次启动应用会重新显示四页向导。
        SplicedColumnGroup(
            title = stringResource(R.string.debug_group_title),
            entries = buildList {
                entry("reset_setup_wizard") {
                    OptionWidget(
                        iconRes = R.drawable.ic_restart_device,
                        title = stringResource(R.string.debug_reset_wizard_title),
                        description = stringResource(R.string.debug_reset_wizard_desc),
                        onClick = {
                            // 清引导草稿，以及「重入引导页」残留的语言 / 外观选择 / 完成标记，
                            // 然后冷重启：新进程里 wizardDone、destinationPrepared 与 AppTheme
                            // 都从干净状态开始，不与底层主界面叠加重建。
                            // 用 XposedRepo 直接落盘（syncRemote=false），避免写偏好时在
                            // 即将退出的进程里触发主题重组。
                            val repo = XposedRepo.getInstance(context)
                            OnboardingPreferences.reset(context)
                            AppLocale.setSelectedLanguageTag(context, AppLocale.LANGUAGE_SYSTEM)
                            LocaleManager.persist(context, LocaleManager.FOLLOW_SYSTEM)
                            repo.setInt(CseConfig.KEY_UI_THEME, CseConfig.UI_THEME_M3E, syncRemote = false)
                            repo.setBoolean(CseConfig.KEY_COUI_MONET, false, syncRemote = false)
                            repo.setBoolean(CseConfig.KEY_SETUP_WIZARD_DONE, false, syncRemote = false)
                            Toast.makeText(
                                context,
                                R.string.debug_reset_wizard_done,
                                Toast.LENGTH_SHORT,
                            ).show()
                            AppRestarter.restartApp(context)
                        }
                    )
                }
            }
        )
    }
}

/** 配置管理（导出 / 导入）。 */
@Composable
private fun SettingsConfigBackupGroup(store: ConfigStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showClearDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ConfigBackup.MIME_TYPE),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val message = runCatching {
                withContext(Dispatchers.IO) { ConfigBackup.exportToUri(context, uri) }
            }.fold(
                onSuccess = { context.getString(R.string.config_export_done, it.count) },
                onFailure = {
                    context.getString(
                        R.string.config_backup_failed,
                        it.localizedMessage.orEmpty(),
                    )
                },
            )
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val before = store.read()
            val result = runCatching {
                withContext(Dispatchers.IO) { ConfigBackup.importFromUri(context, uri, store) }
            }
            result.fold(
                onSuccess = { imported ->
                    val after = store.read()
                    if (after.showLauncherIcon != before.showLauncherIcon ||
                        after.useBackupIcon != before.useBackupIcon
                    ) {
                        LauncherIconController.setBackupIcon(context, after.useBackupIcon)
                        LauncherIconController.setIconVisible(
                            context,
                            after.showLauncherIcon,
                            after.useBackupIcon,
                        )
                    }
                    // 导入是全量改写偏好：不在这里逐个 recreate，统一交给 MainActivity
                    // 在进入主页后弹「重启应用」dialog，由用户确认后冷启动整进程。
                    AppRestartPromptState.mark()
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.config_import_done,
                            imported.imported,
                            imported.skipped,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onFailure = { error ->
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.config_backup_failed,
                            error.localizedMessage.orEmpty(),
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }
    }

    SplicedColumnGroup(
        title = stringResource(R.string.group_config_backup),
        entries = buildList {
            entry("config_export") {
                OptionWidget(
                    iconRes = R.drawable.ic_config_export,
                    title = stringResource(R.string.config_export_title),
                    description = stringResource(R.string.config_export_desc),
                    onClick = { exportLauncher.launch("cse-config.json") }
                )
            }
            entry("config_import") {
                OptionWidget(
                    iconRes = R.drawable.ic_config_import,
                    title = stringResource(R.string.config_import_title),
                    description = stringResource(R.string.config_import_desc),
                    onClick = {
                        importLauncher.launch(arrayOf(ConfigBackup.MIME_TYPE, "text/*"))
                    }
                )
            }
            entry("config_clear") {
                OptionWidget(
                    iconRes = R.drawable.refresh,
                    title = stringResource(R.string.config_clear_title),
                    description = stringResource(R.string.config_clear_desc),
                    onClick = { showClearDialog = true }
                )
            }
            entry("config_backup_excludes_note") {
                Text(
                    text = stringResource(R.string.config_backup_excludes_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
                )
            }
        }
    )

    if (showClearDialog) {
        BaseDialog(
            title = stringResource(R.string.config_clear_dialog_title),
            iconRes = R.drawable.warning_filled,
            description = stringResource(R.string.config_clear_dialog_desc),
            onDismissRequest = { showClearDialog = false },
            onConfirmation = {
                showClearDialog = false
                store.clearAll()
                // 桌面图标是系统级 activity-alias 状态，配置清不掉，需显式恢复默认：
                // 显示主图标（showLauncherIcon=true）、隐藏备用图标（useBackupIcon=false）。
                LauncherIconController.setBackupIcon(context, false)
                LauncherIconController.setIconVisible(context, true, false)
                Toast.makeText(
                    context,
                    R.string.config_clear_done,
                    Toast.LENGTH_SHORT,
                ).show()
                // 全量配置已清空：交给 MainActivity 在进入主页后弹「重启应用」dialog，
                // 由用户确认后冷启动整进程，让所有单例重新读盘。
                AppRestartPromptState.mark()
            }
        ) { }
    }
}
