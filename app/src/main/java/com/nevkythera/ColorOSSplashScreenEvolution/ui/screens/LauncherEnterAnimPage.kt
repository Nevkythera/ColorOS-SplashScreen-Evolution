package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.HighlightSwitchCard
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.NoteText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SliderWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry
import kotlin.math.roundToInt

/**
 * 「进入桌面动画」三级页（v292 新增，宿主 [com.Nevkythera.ColorOSSplashScreenEvolution.LauncherEnterAnimActivity]）。
 *
 * 页面结构（与其他二级页同范式：高亮门控卡 + 分组拼接卡）：
 * ```
 * ┌ 进入桌面动画 ─────────────── ［重启：重启桌面］┐
 * │ ［高亮卡片］进入桌面动画 ( ● )                 │  ← 子门控（仅 L3 替换体）
 * │   注释                                        │
 * │ 缩放与位移                                     │
 * │ ┌ 起始缩放 ┐ ┌ 位移系数 ┐                     │
 * │ 错峰（逐层）                                   │
 * │ ┌ 错峰环数 ┐ ┌ 环间延迟 ┐                     │
 * │ 动画节奏                                       │
 * │ ┌ 单图标时长 ┐ ┌ 淡入时长 ┐ ┌ 起始延迟 ┐      │
 * └──────────────────────────────────────────────┘
 * ```
 *
 * 曲线 v292 起固定为陡减速（快→慢）贝塞尔 `(0.1, 1, 0.2, 1)`，不再提供选择。
 *
 * ### 热重载
 *
 * 所有参数（含两个门控）都在 hook 侧 L1/L3 拦截器里 `refreshConfigSilently()`
 * 实时重读 —— 改完滑条**下一轮解锁即生效**，无需重启桌面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LauncherEnterAnimPage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit,
    onRestartLauncher: () -> Unit
) {
    val enabled = config.unlockAnimEnabled && config.unlockEnterEnabled
    BasePanelPage(
        title = stringResource(R.string.unlock_anim_enter_title),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick,
        restartLauncherMode = true,
        onRestartLauncher = onRestartLauncher
    ) {
        Column {
            // ---- ① 子门控高亮卡片 ----
            Spacer(modifier = Modifier.height(8.dp))
            HighlightSwitchCard(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp),
                title = stringResource(R.string.unlock_anim_enter_title),
                checked = config.unlockEnterEnabled,
                onCheckedChange = { on ->
                    store.setUnlockEnterEnabled(on)
                    onConfigChange(config.copy(unlockEnterEnabled = on))
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            NoteText(text = stringResource(R.string.unlock_anim_enter_note))

            // ---- ② 缩放与位移 ----
            SplicedColumnGroup(
                title = stringResource(R.string.unlock_anim_group_shape),
                entries = buildList {
                    entry("unlock_start_scale") {
                        SliderWidget(
                            iconRes = R.drawable.tile,
                            title = stringResource(R.string.unlock_anim_start_scale),
                            description = stringResource(R.string.unlock_anim_start_scale_desc),
                            value = config.unlockStartScale.toFloat(),
                            valueRange = CseConfig.UNLOCK_START_SCALE_MIN.toFloat()..
                                CseConfig.UNLOCK_START_SCALE_MAX.toFloat(),
                            valueText = "${config.unlockStartScale}%",
                            enabled = enabled,
                            onValueChange = { v ->
                                val i = v.roundToInt()
                                store.setUnlockStartScale(i)
                                onConfigChange(config.copy(unlockStartScale = i))
                            }
                        )
                    }
                    entry("unlock_trans_factor") {
                        SliderWidget(
                            iconRes = R.drawable.tile,
                            title = stringResource(R.string.unlock_anim_trans_factor),
                            description = stringResource(R.string.unlock_anim_trans_factor_desc),
                            value = config.unlockTransFactor.toFloat(),
                            valueRange = CseConfig.UNLOCK_TRANS_FACTOR_MIN.toFloat()..
                                CseConfig.UNLOCK_TRANS_FACTOR_MAX.toFloat(),
                            valueText = "${config.unlockTransFactor}%",
                            enabled = enabled,
                            onValueChange = { v ->
                                val i = v.roundToInt()
                                store.setUnlockTransFactor(i)
                                onConfigChange(config.copy(unlockTransFactor = i))
                            }
                        )
                    }
                }
            )

            // ---- ③ 错峰（逐层） ----
            SplicedColumnGroup(
                title = stringResource(R.string.unlock_anim_group_stagger),
                entries = buildList {
                    entry("unlock_ring_count") {
                        SliderWidget(
                            iconRes = R.drawable.tile,
                            title = stringResource(R.string.unlock_anim_ring_count),
                            description = stringResource(R.string.unlock_anim_ring_count_desc),
                            value = config.unlockRingCount.toFloat(),
                            valueRange = CseConfig.UNLOCK_RING_COUNT_MIN.toFloat()..
                                CseConfig.UNLOCK_RING_COUNT_MAX.toFloat(),
                            valueText = "${config.unlockRingCount}",
                            enabled = enabled,
                            onValueChange = { v ->
                                val i = v.roundToInt()
                                store.setUnlockRingCount(i)
                                onConfigChange(config.copy(unlockRingCount = i))
                            }
                        )
                    }
                    entry("unlock_ring_delay") {
                        SliderWidget(
                            iconRes = R.drawable.tile,
                            title = stringResource(R.string.unlock_anim_ring_delay),
                            value = config.unlockRingDelay.toFloat(),
                            valueRange = CseConfig.UNLOCK_RING_DELAY_MIN.toFloat()..
                                CseConfig.UNLOCK_RING_DELAY_MAX.toFloat(),
                            valueText = "${config.unlockRingDelay}ms",
                            enabled = enabled,
                            onValueChange = { v ->
                                val i = v.roundToInt()
                                store.setUnlockRingDelay(i)
                                onConfigChange(config.copy(unlockRingDelay = i))
                            }
                        )
                    }
                }
            )

            // ---- ④ 动画节奏 ----
            SplicedColumnGroup(
                title = stringResource(R.string.unlock_anim_group_motion),
                entries = buildList {
                    entry("unlock_icon_duration") {
                        SliderWidget(
                            iconRes = R.drawable.tile,
                            title = stringResource(R.string.unlock_anim_icon_duration),
                            value = config.unlockIconDuration.toFloat(),
                            valueRange = CseConfig.UNLOCK_ICON_DURATION_MIN.toFloat()..
                                CseConfig.UNLOCK_ICON_DURATION_MAX.toFloat(),
                            valueText = "${config.unlockIconDuration}ms",
                            enabled = enabled,
                            onValueChange = { v ->
                                val i = v.roundToInt()
                                store.setUnlockIconDuration(i)
                                onConfigChange(config.copy(unlockIconDuration = i))
                            }
                        )
                    }
                    entry("unlock_fade_duration") {
                        SliderWidget(
                            iconRes = R.drawable.tile,
                            title = stringResource(R.string.unlock_anim_fade_duration),
                            value = config.unlockFadeDuration.toFloat(),
                            valueRange = CseConfig.UNLOCK_FADE_DURATION_MIN.toFloat()..
                                CseConfig.UNLOCK_FADE_DURATION_MAX.toFloat(),
                            valueText = "${config.unlockFadeDuration}ms",
                            enabled = enabled,
                            onValueChange = { v ->
                                val i = v.roundToInt()
                                store.setUnlockFadeDuration(i)
                                onConfigChange(config.copy(unlockFadeDuration = i))
                            }
                        )
                    }
                    entry("unlock_start_delay") {
                        SliderWidget(
                            iconRes = R.drawable.tile,
                            title = stringResource(R.string.unlock_anim_start_delay),
                            value = config.unlockStartDelay.toFloat(),
                            valueRange = CseConfig.UNLOCK_START_DELAY_MIN.toFloat()..
                                CseConfig.UNLOCK_START_DELAY_MAX.toFloat(),
                            valueText = "${config.unlockStartDelay}ms",
                            enabled = enabled,
                            onValueChange = { v ->
                                val i = v.roundToInt()
                                store.setUnlockStartDelay(i)
                                onConfigChange(config.copy(unlockStartDelay = i))
                            }
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
