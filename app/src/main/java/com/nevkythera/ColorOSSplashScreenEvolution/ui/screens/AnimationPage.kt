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
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.OptionWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry

/**
 * 「动画」二级页。
 *
 * 结构 1:1 照抄 [MiscPage]：顶栏 + 一个功能入口，入口指向退出动画页。
 *
 * 列表最底部始终显示「GPU 硬件加速」开关：选择自定义动画时，使用 GPU 渲染动画效果。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimationPage(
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
        title = stringResource(R.string.feature_animation),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick
    ) {
        Column {
            SplicedColumnGroup(
                title = stringResource(R.string.group_module_function),
                entries = buildList {
                    entry("exit_animation") { shape ->
                        OptionWidget(
                            modifier = Modifier.clip(shape),
                            iconRes = R.drawable.animation,
                            title = stringResource(R.string.exit_animation),
                            description = stringResource(R.string.exit_animation_desc),
                            launchKey = "anim_exit",
                            onClick = { navActions.open(Route.ExitAnimation) }
                        )
                    }
                    // GPU 硬件加速：始终显示，置于动画页列表最底部。
                    entry("exit_particle_gpu") { shape ->
                        SwitchWidget(
                            modifier = Modifier.clip(shape),
                            iconRes = R.drawable.bolt,
                            title = stringResource(R.string.exit_particle_gpu),
                            description = stringResource(R.string.exit_particle_gpu_desc),
                            checked = config.exitParticleGpu,
                            enabled = masterEnabled,
                            onCheckedChange = {
                                store.setExitParticleGpu(it)
                                onConfigChange(config.copy(exitParticleGpu = it))
                            }
                        )
                    }
                }
            )
        }
    }
}
