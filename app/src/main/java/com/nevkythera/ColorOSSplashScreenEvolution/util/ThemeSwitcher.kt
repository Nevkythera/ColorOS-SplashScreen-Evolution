package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.content.Context
import android.util.Log

/**
 * 应用主题切换器。
 *
 * 主题 / 莫奈开关写入配置后，需要让全 App 重新组合才能生效。本对象复用语言切换
 * [LocaleManager.ActivityTracker] 已建立的存活 Activity 登记表，对所有 Activity 统一
 * `recreate()`，与语言切换完全同构 —— 保证约 11 个 Activity 主题一致，无需新增基础设施。
 */
object ThemeSwitcher {
    private const val TAG = "CSE_ThemeSwitcher"

    fun recreateAll(@Suppress("UNUSED_PARAMETER") context: Context) {
        val activities = LocaleManager.ActivityTracker.activities()
        if (activities.isEmpty()) {
            Log.w(TAG, "event=theme_switch id=recreate_skipped reason=no_activity_tracked")
            return
        }
        // 单 Activity + Navigation3 下 backStack 随 Activity 销毁；标记让新 Activity
        // 的 CseNavHost 从 recreate 前的快照恢复，避免切换主题后回到主页。
        ThemeRecreateNavState.markRecreate()
        activities.forEach { activity ->
            runCatching { activity.recreate() }
                .onFailure { Log.w(TAG, "event=theme_switch id=recreate_failed err=${it.message}") }
        }
        Log.i(TAG, "event=theme_switch id=recreate count=${activities.size}")
    }
}
