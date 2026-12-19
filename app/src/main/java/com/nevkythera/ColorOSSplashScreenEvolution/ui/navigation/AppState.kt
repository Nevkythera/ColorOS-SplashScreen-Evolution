package com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig

/**
 * 应用级共享状态，在 MainActivity 创建一次并通过 [LocalAppState] 下发。
 *
 * 各配置页原本各自 `remember { ConfigStore(this) }` 并本地持有 config，单 Activity 后
 * 统一到这里：[store] 全页共用一份，[config] 由 store 的 StateFlow 驱动重组，任何一页
 * 写回都会即时反映到其它页。
 */
class AppState(val context: Context) {
    val store = ConfigStore(context)

    /** 当前配置快照，随 store.write 重组。 */
    val config: CseConfig
        @Composable get() = store.state.collectAsState().value

    /**
     * 配置变更回调，供各配置页写回。页面内的 widget 会先调 store 的 setter 落盘
     * （setter 已刷新 StateFlow），这里再 refresh 一次兜底，保证 UI 立即重组。
     */
    val onConfigChange: (CseConfig) -> Unit = { store.refresh() }
}

val LocalAppState = compositionLocalOf<AppState> { error("AppState not provided") }

/** 导航动作：由 MainActivity 的 back stack 实现，页面只依赖这两个能力。 */
class NavActions(
    val open: (Route) -> Unit,
    val back: () -> Unit,
)

val LocalNavActions = compositionLocalOf<NavActions> { error("NavActions not provided") }
