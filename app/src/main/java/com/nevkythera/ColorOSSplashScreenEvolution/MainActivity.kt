package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.MainScreen
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.StartupGuide
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.ThemeSwitchDepthHost
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager

class MainActivity : ComponentActivity() {

    
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 登记本 Activity，供 LocaleManager 切换语言时重建。
        // 用一个静态 flag 保证回调只注册一次（Activity 可能被重建多次）。
        if (!callbacksRegistered) {
            callbacksRegistered = true
            application.registerActivityLifecycleCallbacks(ActivityCallbacks)
        }
        LocaleManager.ActivityTracker.register(this)

        enableEdgeToEdge()
        setContent {
            // v556：启动引导拦截 —— 未完成引导前只显示强制 COUI 样式的四页向导，
            // 不能进入模块首页；走完第 4 页写完成标记后才放行。
            val guideStore = remember { ConfigStore(this@MainActivity) }
            var wizardDone by remember { mutableStateOf(guideStore.read().setupWizardDone) }

            if (!wizardDone) {
                // 引导页强制 COUI：forceCoui=true 覆盖用户可能选的 M3E 主题。
                AppTheme(forceCoui = true) {
                    StartupGuide(
                        onFinished = {
                            guideStore.setSetupWizardDone(true)
                            wizardDone = true
                        },
                        onExitApp = { finish() },
                    )
                }
            } else {
                AppTheme {
                    // v535：主题切换时播放 ONextBox 式景深过渡（内容缩放 + 背景模糊）。
                    ThemeSwitchDepthHost {
                        MainScreen()
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        LocaleManager.ActivityTracker.unregister(this)
        super.onDestroy()
    }

    private companion object {
        /** 生命周期回调只需注册一次，避免 Activity 重建时重复注册。 */
        var callbacksRegistered = false

        val ActivityCallbacks = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                LocaleManager.ActivityTracker.register(activity)
            }

            override fun onActivityDestroyed(activity: Activity) {
                LocaleManager.ActivityTracker.unregister(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        }
    }
}
