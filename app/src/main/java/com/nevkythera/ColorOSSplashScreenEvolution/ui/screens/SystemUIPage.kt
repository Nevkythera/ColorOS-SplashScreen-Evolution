package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.LocalNavActions
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.OptionWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry

/**
 * 新建「系统界面」二级页。
 *
 * 页面本身是全新的界面，承载功能入口列表；原「还原AOSP过渡动画」功能保留在
 * ExtraFeaturesPage 内不动，从这里作为入口进入。
 *
 * 「锁屏界面」为**内嵌列表组**，直接承载「M3E密码输入盘」开关（见 [SwitchWidget]），
 * 不跳转子页面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemUIPage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit
) {
    val context = LocalContext.current
    val navActions = LocalNavActions.current

    BasePanelPage(
        title = stringResource(R.string.feature_systemui),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick
    ) {
        Column {
            Spacer(modifier = Modifier.height(8.dp))

            SplicedColumnGroup(
                title = stringResource(R.string.feature_module_group),
                entries = buildList {
                    entry("feature_aosp_transition") { shape ->
                        OptionWidget(
                            modifier = Modifier.clip(shape),
                            iconRes = R.drawable.animation,
                            title = stringResource(R.string.aosp_transition_page_title),
                            launchKey = "systemui_aosp",
                            onClick = { navActions.open(Route.ExtraFeatures) }
                        )
                    }
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 「锁屏界面」列表组直接内嵌相关开关。
            SplicedColumnGroup(
                title = stringResource(R.string.feature_lockscreen),
                entries = buildList {
                    entry("pin_m3e_enabled") {
                        SwitchWidget(
                            title = stringResource(R.string.pin_m3e_title),
                            description = stringResource(R.string.pin_m3e_desc),
                            // 左侧不放图标，也不保留图标占位空间。
                            reserveIconSpace = false,
                            checked = config.pinM3eEnabled,
                            onCheckedChange = { on ->
                                store.setPinM3eEnabled(on)
                                onConfigChange(config.copy(pinM3eEnabled = on))
                            }
                        )
                    }
                }
            )
        }
    }
}
