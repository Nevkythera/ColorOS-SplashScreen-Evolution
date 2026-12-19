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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.CseStartupGuide
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppThemeMode
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.AppState
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.LocalAppState
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.LocalNavActions
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.NavActions
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.AnimationPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.BackgroundPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.BottomPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.ExitAnimationPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.ExtraFeaturesPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.IconPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.LauncherEnterAnimPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.LauncherUnlockAnimPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.MainScreen
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.MiscPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.SettingsPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.SystemUIPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.ThemeSwitchDepthHost
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.RootNavDisplay
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter
import com.Nevkythera.ColorOSSplashScreenEvolution.util.ThemeRecreateNavState

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!callbacksRegistered) {
            callbacksRegistered = true
            application.registerActivityLifecycleCallbacks(ActivityCallbacks)
        }
        LocaleManager.ActivityTracker.register(this)

        enableEdgeToEdge()
        setContent {
            val guideStore = remember { ConfigStore(this@MainActivity) }
            var wizardDone by remember { mutableStateOf(guideStore.read().setupWizardDone) }
            var destinationPrepared by remember { mutableStateOf(false) }
            var appDarkTheme by remember { mutableStateOf<Boolean?>(null) }
            var appearanceRevision by remember { mutableStateOf(0) }

            Box(modifier = Modifier.fillMaxSize()) {
                if (wizardDone || destinationPrepared) {
                    key(appearanceRevision) {
                        AppTheme(darkTheme = appDarkTheme ?: isSystemInDarkTheme()) {
                            ThemeSwitchDepthHost {
                                CseNavHost()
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
                            appearanceRevision++
                        },
                        onFinished = { guideStore.setSetupWizardDone(true) },
                        onExitApp = { wizardDone = true },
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

/**
 * 单 Activity 导航宿主。back stack 用 Navigation3 的 NavKey 栈，页面转场与预测返回
 * 交给 [RootNavDisplay]（物理 spring 曲线），对齐 NevaX 的导航骨架。
 *
 * 各 entry 直接调用原 Composable：配置页读 AppState 共享的 store，onBackClick 接到
 * back stack 出栈，onRestartClick / onRestartLauncher 保留原重启逻辑。
 */
@Composable
private fun CseNavHost() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appState = remember { AppState(context) }
    // 主题切换 recreate 后，从 recreate 前的快照恢复导航栈（冷启动无标记 → Home）。
    // 只消费一次；remember 保证后续重组不会重复读取单例。
    val restoredStack = remember { ThemeRecreateNavState.consume() }
    val backStack = rememberNavBackStack(*(restoredStack ?: arrayOf(Route.Home)))

    fun open(route: Route) {
        if (backStack.lastOrNull() == route) return
        backStack.add(route)
        ThemeRecreateNavState.record(backStack)
    }
    fun back() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            ThemeRecreateNavState.record(backStack)
        }
    }
    val navActions = remember { NavActions(open = { open(it) }, back = { back() }) }

    val restartSystemUi: () -> Unit = {
        Thread { SystemUiRestarter.restartSystemUi(context.applicationContext) }.start()
    }
    val restartLauncher: () -> Unit = {
        Thread { SystemUiRestarter.restartLauncher(context.applicationContext) }.start()
    }

    val entryProvider = remember(appState, navActions, restartSystemUi, restartLauncher) {
        entryProvider<NavKey> {
            entry<Route.Home> { MainScreen() }

            // 五个配置页：签名一致，共用 config/store/onConfigChange/masterEnabled。
            entry<Route.Icon> {
                val config = appState.config
                IconPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
                    { back() }, restartSystemUi)
            }
            entry<Route.Bottom> {
                val config = appState.config
                BottomPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
                    { back() }, restartSystemUi)
            }
            entry<Route.Background> {
                val config = appState.config
                BackgroundPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
                    { back() }, restartSystemUi)
            }
            entry<Route.Animation> {
                val config = appState.config
                AnimationPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
                    { back() }, restartSystemUi)
            }
            entry<Route.Misc> {
                val config = appState.config
                MiscPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
                    { back() }, restartSystemUi)
            }

            entry<Route.ExtraFeatures> {
                val config = appState.config
                ExtraFeaturesPage(config, appState.store, appState.onConfigChange,
                    { back() }, restartSystemUi)
            }
            entry<Route.SystemUI> {
                val config = appState.config
                SystemUIPage(config, appState.store, appState.onConfigChange,
                    { back() }, restartSystemUi)
            }
            entry<Route.ExitAnimation> {
                val config = appState.config
                ExitAnimationPage(config, appState.store, appState.onConfigChange,
                    { back() }, restartSystemUi)
            }
            entry<Route.LauncherUnlock> {
                val config = appState.config
                LauncherUnlockAnimPage(config, appState.store, appState.onConfigChange,
                    { back() }, restartSystemUi, restartLauncher)
            }
            entry<Route.LauncherEnterAnim> {
                val config = appState.config
                LauncherEnterAnimPage(config, appState.store, appState.onConfigChange,
                    { back() }, restartSystemUi, restartLauncher)
            }

            entry<Route.Scope> { route ->
                val config = appState.config
                when (route.mode) {
                    Route.ScopeMode.NORMAL ->
                        ScopePage(config, appState.store, appState.onConfigChange, { back() })
                    Route.ScopeMode.SPLASH_ACQUIRE ->
                        SplashAcquireScopePage(config, appState.store, appState.onConfigChange, { back() })
                    Route.ScopeMode.FORCE_SHOW ->
                        ForceShowScopePage(config, appState.store, appState.onConfigChange, { back() })
                }
            }
            entry<Route.PerAppBgScope> {
                val config = appState.config
                PerAppBgScopePage(config, appState.store, appState.onConfigChange, { back() })
            }
            entry<Route.Update> { UpdateRoutePage(onBack = { back() }) }
            entry<Route.Settings> {
                val config = appState.config
                SettingsPage(config, appState.store, appState.onConfigChange, { back() })
            }
        }
    }
    val entries = rememberDecoratedNavEntries(
        backStack = backStack,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
        entryProvider = entryProvider,
    )

    CompositionLocalProvider(
        LocalAppState provides appState,
        LocalNavActions provides navActions,
    ) {
        // 返回手势只由 RootNavDisplay 内部的 NavigationBackHandler 处理：它持有逐帧
        // TransitionState，侧滑时页面跟手位移。若在此再挂一个无预览的 BackHandler，
        // 两者会抢占返回事件，手势退化为系统级 Activity 返回（预览直接回桌面）。
        // 三键/硬件返回同样由该 handler 的 onBackCompleted 覆盖，无需额外兜底。
        RootNavDisplay(
            entries = entries,
            modifier = Modifier.fillMaxSize(),
            // 界面下沉+模糊是共享元素转场的语言，普通页面 push 只做标准水平滑动，
            // 不能套用；否则每次进入二级页都会看到被覆盖页下沉。
            enableWorkspaceSink = false,
            onBack = { back() },
        )
    }
}
