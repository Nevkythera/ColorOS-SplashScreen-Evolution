package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.CseStartupGuide
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppThemeMode
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.MainScreen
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
        if (!callbacksRegistered) {
            callbacksRegistered = true
            application.registerActivityLifecycleCallbacks(ActivityCallbacks)
        }
        LocaleManager.ActivityTracker.register(this)

        enableEdgeToEdge()
        setContent {
            val guideStore = remember { ConfigStore(this@MainActivity) }
            var wizardDone by remember { mutableStateOf(guideStore.read().setupWizardDone) }
            // 完成页点击箭头前先把主界面挂到引导层下面，退出挖洞动画才能透出真实首页。
            var destinationPrepared by remember { mutableStateOf(false) }
            var appDarkTheme by remember { mutableStateOf<Boolean?>(null) }
            var appearanceRevision by remember { mutableStateOf(0) }

            Box(modifier = Modifier.fillMaxSize()) {
                if (wizardDone || destinationPrepared) {
                    key(appearanceRevision) {
                        AppTheme(darkTheme = appDarkTheme ?: isSystemInDarkTheme()) {
                            ThemeSwitchDepthHost {
                                MainScreen()
                            }
                        }
                    }
                }

                if (!wizardDone) {
                    CseStartupGuide(
                        onDestinationPreparationRequested = { destinationPrepared = true },
                        onAppearanceApplied = { _: AppUiStyle, mode: AppThemeMode ->
                            appDarkTheme = when (mode) {
                                AppThemeMode.Light -> false
                                AppThemeMode.Dark -> true
                                else -> null
                            }
                            // AppTheme 内部直接读 ConfigStore，这里递增版本号强制刷新。
                            appearanceRevision++
                        },
                        onFinished = {
                            guideStore.setSetupWizardDone(true)
                        },
                        onExitApp = {
                            // 退出动画结束后才移除引导层，避免中途打断 C17 挖洞动画。
                            wizardDone = true
                        },
                    )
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
