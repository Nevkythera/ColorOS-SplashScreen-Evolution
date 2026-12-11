package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.HighlightSwitchCard
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.NoteText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SliderWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry
import kotlin.math.roundToInt

/**
 * 「还原AOSP过渡动画」二级页。
 *
 * ### 页面结构
 *
 * ```
 * ┌ 标题栏：还原AOSP过渡动画 ────────────────┐
 * │ ［高亮卡片］总开关            ( ● )      │  ← 整个 AOSP 过渡动画（含预返回）
 * │   注释：恢复AOSP跨Activity动画和预返回动画… │
 * │                                          │
 * │ 模块功能                                  │
 * │   预返回背景模糊              ( ○ )       │
 * │     模糊半径                  ───●─── 180px│
 * │     完整模糊效果              ( ○ )       │  ← 模糊开关开启后才出现
 * └──────────────────────────────────────────┘
 * ```
 *
 * Hook 侧恒放行原生，预返回背景保持系统原生外观；`pb_wallpaper_bg_remove`
 * 无条件清理上一轮残留（壁纸层 / 被降过的色块 alpha），保证热切换干净。
 *
 * ### 门控关系（三层）
 *
 *  - **总闸** `aospTransition`：关闭 → 整个页面所有子项变灰不可操作（含模糊开关）；
 *  - **模糊开关** `pbBgBlurEnabled`：关闭 → 模糊半径 / 完整模糊效果不显示；
 *  - **完整模糊效果** `pbLayerBlur`：需模糊开关开启，且半径 > 0 才有实际效果。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtraFeaturesPage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit
) {
    // 总闸：整个 AOSP 过渡动画（含预返回）。关闭时组内子项全部置灰不可操作。
    val aospOn = config.aospTransition
    // 模糊总开关：控制「模糊半径 / 完整模糊效果」是否**出现**。
    val blurOn = config.pbBgBlurEnabled

    BasePanelPage(
        title = stringResource(R.string.feature_extra),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick
    ) {
        Column {
            // ---- ① 高亮总开关卡片（控制整个 AOSP 过渡动画）----
            Spacer(modifier = Modifier.height(8.dp))
            HighlightSwitchCard(
                title = stringResource(R.string.aosp_transition_master_title),
                checked = aospOn,
                onCheckedChange = {
                    store.setAospTransition(it)
                    onConfigChange(config.copy(aospTransition = it))
                }
            )

            // ---- ② 注释行（MD3E supporting text，16dp 对齐）----
            Spacer(modifier = Modifier.height(6.dp))
            NoteText(text = stringResource(R.string.aosp_transition_note))

            Spacer(modifier = Modifier.height(14.dp))

            // ---- ③ 「模块功能」分组（总闸关闭 → 全部置灰不可操作）----
            SplicedColumnGroup(
                title = stringResource(R.string.feature_module_group),
                entries = buildList {
                    // (1) 「接管预返回背景」已整体移除（门控 /
                    //     颜色与不透明度配置先后删除，用户要求删干净）。
                    //     Hook 侧恒放行原生，预返回背景保持系统原生外观。

                    // 不透明度滑块已移除（t2/t3 实测不可用，用户要求删除）。
                    // 颜色模式 / 背景颜色自定义同样移除（实测不可用，
                    //     用户要求删除）。背景颜色固定「壁纸主色 → 兜底」。

                    // (2) 预返回背景模糊开关。
                    entry("pb_bg_blur_enabled") {
                        SwitchWidget(
                            iconRes = R.drawable.blur_on,
                            title = stringResource(R.string.pb_bg_blur_enabled),
                            description = stringResource(R.string.pb_bg_blur_enabled_desc),
                            checked = blurOn,
                            enabled = aospOn,
                            onCheckedChange = { on ->
                                store.setPbBgBlurEnabled(on)
                                var next = config.copy(pbBgBlurEnabled = on)
                                // 开关打开但半径仍为默认 0 → 顺手播种默认半径。
                                // 否则 Hook 侧 pbBlurSetting()<=0 会全线短路，用户
                                // 「打开开关却完全没模糊」。
                                // 只在半径 == 0 时播种：已显式调过滑块的用户不受影响。
                                if (on && config.pbBgBlur == 0) {
                                    val seed = CseConfig.DEFAULT_PB_BG_BLUR
                                    store.setPbBgBlur(seed)
                                    next = next.copy(pbBgBlur = seed)
                                }
                                onConfigChange(next)
                            }
                        )
                    }

                    // (3) 模糊半径 —— 仅在「预返回背景模糊」开启后出现。
                    //     总闸关闭时整体置灰（enabled=false），但**仍显示**：
                    //     总闸与模糊开关是两个层级，前者关不代表后者要消失。
                    //
                    //     滑块**按 px 显示实际生效值**。
                    //     内部仍以 dp 存储（跨设备密度无关），但界面统一换算成
                    //     px —— 因为 Hook 侧 `pbBlurSettingPx() = dp * density`，
                    //     在 3x 屏上设 60dp 实际是 180px、拉满 200dp 是 600px，
                    //     用户只看 dp 会对不上「实际糊得多狠」。显示 px 即所见即所得。
                    val blurDensity = LocalDensity.current.density
                    val blurPx = (config.pbBgBlur * blurDensity).roundToInt()
                    entry(
                        key = "pb_bg_blur",
                        visible = blurOn
                    ) {
                        SliderWidget(
                            iconRes = R.drawable.blur_on,
                            title = stringResource(R.string.pb_bg_blur),
                            description = stringResource(R.string.pb_bg_blur_desc),
                            value = config.pbBgBlur.toFloat(),
                            valueRange = 0f..200f,
                            valueText = if (config.pbBgBlur == 0) {
                                stringResource(R.string.pb_bg_blur_off)
                            } else {
                                stringResource(
                                    R.string.pb_bg_blur_px_fmt, config.pbBgBlur, blurPx
                                )
                            },
                            enabled = aospOn,
                            onValueChange = { v ->
                                val blur = v.roundToInt().coerceIn(0, 200)
                                store.setPbBgBlur(blur)
                                onConfigChange(config.copy(pbBgBlur = blur))
                            }
                        )
                    }

                    // (4) 完整模糊效果（原「分层模糊」）—— 仅在「预返回背景模糊」开启后出现。
                    entry(
                        key = "pb_layer_blur",
                        visible = blurOn
                    ) {
                        SwitchWidget(
                            iconRes = R.drawable.blur_on,
                            title = stringResource(R.string.pb_layer_blur),
                            description = stringResource(R.string.pb_layer_blur_desc),
                            checked = config.pbLayerBlur,
                            enabled = aospOn,
                            onCheckedChange = {
                                store.setPbLayerBlur(it)
                                onConfigChange(config.copy(pbLayerBlur = it))
                            }
                        )
                    }

                    // 返回桌面（type=1）预返回动画开关已按用户要求移除，
                    // ColorOS 原生的返回桌面动画保持原样。
                }
            )
        }
    }
}
