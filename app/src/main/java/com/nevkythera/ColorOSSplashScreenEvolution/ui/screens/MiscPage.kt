package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.LocalNavActions
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.NumberFieldWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.OptionWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.StableEntry
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiscPage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    masterEnabled: Boolean,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit
) {
    val context = LocalContext.current
    val navActions = LocalNavActions.current
    BasePanelPage(
        title = stringResource(R.string.feature_misc),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick
    ) {
        Column {
            SplicedColumnGroup(
                title = stringResource(R.string.group_module_function),
                entries = listOf(
                    StableEntry("hot_start_splash") {
                        SwitchWidget(
                            iconRes = R.drawable.bolt,
                            title = stringResource(R.string.enable_hot_start_splash),
                            description = stringResource(R.string.enable_hot_start_splash_desc),
                            checked = config.enableHotStartSplash,
                            enabled = masterEnabled,
                            onCheckedChange = {
                                store.setEnableHotStartSplash(it)
                                onConfigChange(config.copy(enableHotStartSplash = it))
                            }
                        )
                    },
                    StableEntry("min_splash_show") {
                        SwitchWidget(
                            iconRes = R.drawable.animation,
                            title = stringResource(R.string.min_splash_show),
                            description = stringResource(R.string.min_splash_show_desc),
                            checked = config.minSplashShowEnabled,
                            enabled = masterEnabled,
                            onCheckedChange = {
                                store.setMinSplashShowEnabled(it)
                                onConfigChange(config.copy(minSplashShowEnabled = it))
                            }
                        )
                    },
                    StableEntry(
                        "min_splash_show_ms",
                        visible = config.minSplashShowEnabled
                    ) {
                        NumberFieldWidget(
                            iconRes = R.drawable.animation,
                            title = stringResource(R.string.min_splash_show_ms),
                            description = stringResource(R.string.min_splash_show_ms_desc),
                            value = config.minSplashShowMs,
                            unit = "ms",
                            minValue = CseConfig.MIN_SPLASH_SHOW_MS_MIN,
                            maxValue = CseConfig.MIN_SPLASH_SHOW_MS_MAX,
                            warnAbove = CseConfig.MIN_SPLASH_SHOW_WARN_ABOVE,
                            warnTitle = stringResource(R.string.min_splash_show_warn_title),
                            warnMessage = stringResource(R.string.min_splash_show_warn_message),
                            enabled = masterEnabled,
                            onValueChange = {
                                store.setMinSplashShowMs(it)
                                onConfigChange(config.copy(minSplashShowMs = it))
                            }
                        )
                    },
                    // 「应用获取 SplashScreen 界面」独立作用域入口。
                    StableEntry("splash_acquire_scope") { shape ->
                        OptionWidget(
                            modifier = Modifier.clip(shape),
                            iconRes = R.drawable.scope,
                            title = stringResource(R.string.splash_acquire_scope_title),
                            description = stringResource(R.string.splash_acquire_scope_desc),
                            launchKey = "misc_splash_acquire",
                            onClick = { navActions.open(Route.Scope(Route.ScopeMode.SPLASH_ACQUIRE)) }
                        )
                    },
                    // 「强制显示遮罩」。入口形态参照 splash_acquire_scope，
                    // 但语义是纯名单（勾选 = 强制显示），名单页无模式切换。
                    StableEntry("force_show_splash") {
                        SwitchWidget(
                            iconRes = R.drawable.bolt,
                            title = stringResource(R.string.force_show_splash_title),
                            description = stringResource(R.string.force_show_splash_desc),
                            checked = config.forceShowSplashEnabled,
                            enabled = masterEnabled,
                            onCheckedChange = {
                                store.setForceShowSplashEnabled(it)
                                onConfigChange(config.copy(forceShowSplashEnabled = it))
                            }
                        )
                    },
                    StableEntry(
                        "force_show_splash_scope",
                        visible = config.forceShowSplashEnabled
                    ) { shape ->
                        OptionWidget(
                            modifier = Modifier.clip(shape),
                            iconRes = R.drawable.scope,
                            title = stringResource(R.string.force_show_splash_scope_title),
                            description = stringResource(R.string.force_show_splash_scope_desc),
                            launchKey = "misc_force_show",
                            onClick = { navActions.open(Route.Scope(Route.ScopeMode.FORCE_SHOW)) }
                        )
                    },
                    StableEntry(
                        "force_show_splash_reduce",
                        visible = config.forceShowSplashEnabled
                    ) {
                        SwitchWidget(
                            iconRes = R.drawable.animation,
                            title = stringResource(R.string.force_show_splash_reduce),
                            description = stringResource(R.string.force_show_splash_reduce_desc),
                            checked = config.forceShowSplashReduce,
                            enabled = masterEnabled,
                            onCheckedChange = {
                                store.setForceShowSplashReduce(it)
                                onConfigChange(config.copy(forceShowSplashReduce = it))
                            }
                        )
                    }
                )
            )
        }
    }
}
