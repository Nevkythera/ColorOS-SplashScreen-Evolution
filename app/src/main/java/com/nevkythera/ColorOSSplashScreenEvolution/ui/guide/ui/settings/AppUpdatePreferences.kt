package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.settings

import android.content.Context

/**
 * v556：引导页更新偏好 shim（严格复刻 ONextBox C17 引导的页面契约），
 * 底层读 CSE 自己的 ConfigStore.autoCheckUpdate。
 */
object AppUpdatePreferences {
    fun getUpdateNotificationsEnabled(context: Context): Boolean = runCatching {
        com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore(context)
            .read().autoCheckUpdate
    }.getOrDefault(false)

    fun getAutomaticSilentUpdate(context: Context): Boolean = false
}
