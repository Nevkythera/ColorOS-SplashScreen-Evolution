package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog.BaseDialog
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
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit.HomeTopBarProjection
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalLeashPlateBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalWorkspaceBlurProgress
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.ThemeSwitchDepthHost
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberPageBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.C17StableChromeSceneLayer
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.DetailNavActions
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LaunchDirection
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LocalDetailNav
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LocalLaunchOriginReporter
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LocalLaunchSnapshotReporter
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LocalLaunchSourceTracker
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LocalSharedController
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LocalSourceCardHidden
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.PredictiveBackMotion
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.RootNavDisplay
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.SharedElementController
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.SharedElementSourceTransform
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.SharedElementWindowLayer
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.SharedWindowSurface
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.launchOriginFrom
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.rememberChromeRouteVisibility
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.reportViewport
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.sinkScrim
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CseHomeChromeLayer
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.rememberNavBarAutoHideState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import androidx.navigation3.ui.NavDisplayTransitionEffects
import com.Nevkythera.ColorOSSplashScreenEvolution.util.AppRestartPromptState
import com.Nevkythera.ColorOSSplashScreenEvolution.util.AppRestarter
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter
import com.Nevkythera.ColorOSSplashScreenEvolution.util.ThemeRecreateNavState

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // SplashScreen 退出动画使用系统原生；仅 animated icon 由 Theme.CSE.Splash 提供。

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
            // 配置导入 / 清除后打出的「待重启」标记。用 wizardDone 而非 destinationPrepared
            // 作为闸门：引导页导入时主页虽已在底层组合，但引导流程尚未结束，不能提前弹窗。
            val restartPending by AppRestartPromptState.pending.collectAsState()

            Box(modifier = Modifier.fillMaxSize()) {
                if (wizardDone || destinationPrepared) {
                    // 读取 appearanceRevision 只为触发一次轻量重组：AppTheme 每次组合都会
                    // 重新读 ConfigStore，因此引导页改主题仍即时生效。这里不用 key(...) 把
                    // 整个 AppTheme + ThemeSwitchDepthHost + CseNavHost 子树销毁重建 ——
                    // 重入引导页回退改主题时，这种全量重建会与底层 COUI overlay / 景深宿主
                    // 状态交叉，是设置完主题后闪退的诱因。
                    appearanceRevision
                    AppTheme(darkTheme = appDarkTheme ?: isSystemInDarkTheme()) {
                        ThemeSwitchDepthHost {
                            CseNavHost()
                        }
                        // 配置导入 / 清除要求重启应用：设置页操作时已在主页，立即弹；
                        // 引导页导入时 wizardDone 仍为 false，等引导流程走完进入主页后再弹。
                        // 必须放在 AppTheme 内：COUI 的 BaseDialog 依赖其 overlay 宿主。
                        if (wizardDone && restartPending) {
                            BaseDialog(
                                title = stringResource(R.string.restart_app_dialog_title),
                                iconRes = R.drawable.ic_restart_device,
                                description = stringResource(R.string.restart_app_dialog_desc),
                                showDismiss = false,
                                onDismissRequest = {
                                    AppRestarter.restartApp(this@MainActivity)
                                },
                                onConfirmation = {
                                    AppRestarter.restartApp(this@MainActivity)
                                },
                            ) { }
                        }
                    }
                }

                if (!wizardDone) {
                    CseStartupGuide(
                        onDestinationPreparationRequested = { destinationPrepared = it },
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
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CseNavHost() {
    val context = LocalContext.current
    val appState = remember { AppState(context) }
    // 主题切换 recreate 后，从 recreate 前的快照恢复导航栈（冷启动无标记 → Home）。
    // 只消费一次；remember 保证后续重组不会重复读取单例。
    val restoredStack = remember { ThemeRecreateNavState.consume() }
    val backStack = rememberNavBackStack(*(restoredStack ?: arrayOf(Route.Home)))

    // ---- 共享元素转场控制器（NevaX 同款）----
    // 由设置页「共享元素转场」开关统一控制。开/关只影响转场语言，不改变导航语义：
    // 关闭时 pendingOrigin 不会被卡片写入，launch() 返回 false，退化为标准 NavDisplay 页面滑动。
    val controller = remember { SharedElementController() }
    val transitionScope = rememberCoroutineScope()

    // Home chrome 状态 hoist 到根：与 NevaX 一致，顶栏投影和悬浮底栏作为 Activity 根的
    // 常驻 chrome 层夹在 leash 的 Icon / Task 两个表面之间，普通页面 push/pop 时随
    // route visibility 滑入滑出，而不是挂在会被覆盖的页面层。
    val pagerState = rememberPagerState(initialPage = 0) { 3 }
    val navBarAutoHide = rememberNavBarAutoHideState()
    // 根层背景与 Activity 页面（LargeTitlePage / MainScreen）统一到同一取色口径：
    // COUI 下 surfaceContainer 经 couiBridgedColorScheme 桥接到 backgroundWithCard，
    // COUI蓝仍是原中性色、视觉不变；M3E / Monet 主题色下取动态色板色，
    // 于是 Monet 取色（跟随系统或彩色预设）时外围背景随页面一起变色。
    val rootSurfaceColor = MaterialTheme.colorScheme.surfaceContainer
    // rootBackdrop 在 provider 作用域外创建：nav/top chrome 的 COUI 材质采样它，
    // 保持原生磨砂规格（不在采样端叠加下沉模糊，避免磨砂被平均成灰底）；
    // 下沉的模糊与压暗由根背景 workspace 统一施加在整棵背景之上。
    val rootBackdrop = rememberPageBackdrop(rootSurfaceColor)
    val navHazeState = rememberHazeState()
    val topBarTouchCaptured = remember { mutableStateOf(false) }
    val topBarProjection = remember { HomeTopBarProjection() }
    controller.enabled = appState.config.sharedElementTransition
    controller.predictiveScope = transitionScope
    controller.animationScope = transitionScope
    // 关闭 hit layer 期间滚动 Home 列表时，同步驱动悬浮底栏自动隐藏（与页面内
    // LocalNavBarScrollReporter 同口径，避免返回动画期间底栏不响应滑动）
    controller.onHomeScrollDelta = { dy -> navBarAutoHide.onScroll(dy) }
    controller.onPush = { route ->
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
            ThemeRecreateNavState.record(backStack)
        }
    }
    controller.onPop = {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            ThemeRecreateNavState.record(backStack)
        }
    }

    // 弹簧用可取消的调度任务驱动：新方向（返回打断打开）能立刻反向复用同一组 Animatable
    // 的当前值与速度，而不是在 collect 里阻塞等待上一轮动画结束。
    LaunchedEffect(Unit) {
        snapshotFlow { controller.animation }.collect { anim ->
            if (anim != null) controller.scheduleAnimation(anim)
        }
    }

    fun open(route: Route) {
        if (backStack.lastOrNull() == route) return
        // 消费卡片按下时冻结的 origin / sourceKey / snapshot。
        val origin = controller.pendingOrigin
        val sourceKey = controller.pendingSourceKey
        val snapshot = controller.pendingSnapshot
        // 本次点击来自浮动窗口内的二级页卡片（leash Task surface）rather than 首页卡片。
        // 一-shot 消费，避免残留污染下一次导航。
        val fromLeash = controller.pendingSourceFromLeash
        controller.pendingOrigin = null
        controller.pendingSourceKey = null
        controller.pendingSnapshot = null
        controller.pendingSourceFromLeash = false
        val topIsHome = backStack.lastOrNull() == Route.Home
        // 复用首页同款共享元素转场：任何卡片（Home 或二级页）只要捕获了 origin 就走 launch 展开。
        // 两类入口需区分：
        //  - 首页卡片（fromLeash=false）：Home 首次展开 / A→B 并行换窗 / predictive 期间换窗，
        //    直接 launch（进行中的动画由 handoffAndOpen 处理，保留原并行语义）。
        //  - 二级页卡片（fromLeash=true，二级→三级）：无论二级动画是否已 settle，都要先把二级
        //    落地为稳定 base，再 launch 三级走「首次展开」分支；三级退出 onPop 只弹三级、稳回二级。
        //    这里不能用 backStack 栈顶或 animation==null 判断——二级 opening 动画未播完时 onPush
        //    还没执行，栈顶仍是 Home、animation!=null，会被误判成首页并行换窗→handoffAndOpen
        //    把二级当 outgoing 关掉，三级退出就回首页（"二级界面退出"）。
        if (route !is Route.Home && origin != null) {
            // 前台浮动窗口是二级页（session.route 非 Home）且点击来自其中的卡片 → 二级→三级。
            // 用 activeRoute 兼容 animation 进行中（session 已在 launch 时设置）与已 settle 两态。
            // park() 会清空 session，故先取出父 route 作为本层下沉容器。
            val frontRoute = controller.activeRoute
            val frontIsSubPage = frontRoute?.let { it != Route.Home && it != route } == true
            if (fromLeash && frontIsSubPage) {
                // 二级→三级：先暂存二级浮动窗口（含它从首页卡片起飞的 origin/snapshot），
                // 三级关闭动画结束后据此恢复，二级返回首页才能继续走共享元素转场。
                // 若二级 opening 动画未播完，先 settle 补做 onPush 落地，否则二级从未入栈。
                controller.settleForegroundForSubPage()
                controller.suspendParent()
                // keepSnapshots 保留子页卡片 pointer-down 已捕获的快照，替身卡片才能渲染。
                controller.park(keepSnapshots = true)
                // 包菜式分层：三级打开时驱动「二级页自己的」容器下沉，Home 容器保持已下沉态。
                controller.activateSink(frontRoute)
            } else if (!topIsHome && controller.animation == null && controller.session != null) {
                // 兜底：来源标记缺失但栈顶已是二级页且已 settle，仍按二级→三级处理。
                controller.suspendParent()
                controller.park(keepSnapshots = true)
                frontRoute?.let { controller.activateSink(it) }
            } else {
                // 首页卡片（含并行换窗 / predictive 期间换窗）：下沉的是 Home 容器。
                controller.activateSink(Route.Home)
            }
            if (controller.launch(route, origin, sourceKey, snapshot)) return
        }
        // 普通导航（无 origin 的入口）离开共享元素世界，先收起 leash。
        if (controller.leashActive) controller.park()
        backStack.add(route)
        ThemeRecreateNavState.record(backStack)
    }

    fun back() {
        // leash 打开/关闭中：交给 controller 反向或收尾，不直接出栈。
        if (controller.requestBack()) return
        // 三级（子页）closing 中快速连按返回：不能 park —— park 会清空 suspendedParents，
        // 让三级收尾无法恢复二级 session，导致二级→首页降级为普通转场。吞掉这次返回并标记，
        // 三级收尾恢复二级后会自动续接二级的关闭动画。
        if (controller.requestBackDuringClosing()) return
        if (controller.animation != null && controller.session != null) {
            controller.park()
            return
        }
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            ThemeRecreateNavState.record(backStack)
        }
    }

    val openLatest = rememberUpdatedState { r: Route -> open(r) }
    val backLatest = rememberUpdatedState { back() }
    val navActions = remember { NavActions(open = { open(it) }, back = { back() }) }
    val detailNav = remember {
        DetailNavActions(open = { openLatest.value(it) }, back = { backLatest.value() })
    }

    // 每个非 Home 路由一棵可移动内容树：动画期间由 leash 绘制，落位后由 Nav entry 绘制。
    // movableContentOf 保证同一棵组合在两处之间搬运而不重建（页面状态 / 滚动位置得以保留）。
    val detailTrees = remember { mutableMapOf<Route, @Composable () -> Unit>() }
    fun detailTree(route: Route): @Composable () -> Unit = detailTrees.getOrPut(route) {
        movableContentOf { CseDetailBody(route, appState) }
    }
    fun detailEntryContent(route: Route): @Composable () -> Unit = {
        // 二级→三级「复用首页同款转场」：二级页作为 base scene 必须像 Home 一样随 workspace
        // 下沉（scale+alpha+blur）。leash 期间 owns(三级)=true（其 Nav entry 变 marker），
        // owns(二级)=false（真实树在此渲染），故对二级页施加 transform；静止时 leashActive=false
        // 自动 no-op。首页→二级时 Home 由 Home entry 的 transform 处理，二级页 owns=true 走 marker，
        // 不受此处影响——两级不会双重下沉。
        SharedElementSourceTransform(
            controller = controller,
            active = controller.leashActive && !controller.owns(route),
            sinkRoute = route,
        ) {
            if (controller.owns(route)) {
                // leash 拥有真实树时，Nav entry 只放一个 readiness marker；落地首帧由它通知 controller。
                Box(Modifier.fillMaxSize().onGloballyPositioned {
                    if (controller.session?.route == route &&
                        controller.animation?.direction == LaunchDirection.Opening
                    ) controller.markReady(controller.session!!)
                })
            } else detailTree(route)()
        }
    }

    val restartSystemUi: () -> Unit = {
        Thread { SystemUiRestarter.restartSystemUi(context.applicationContext) }.start()
    }
    val restartLauncher: () -> Unit = {
        Thread { SystemUiRestarter.restartLauncher(context.applicationContext) }.start()
    }

    val entryProvider = remember(appState, navActions, restartSystemUi, restartLauncher) {
        entryProvider<NavKey> {
            entry<Route.Home> {
                SharedElementSourceTransform(
                    controller = controller,
                    active = controller.leashActive,
                    sinkRoute = Route.Home,
                ) {
                    MainScreen(
                        pagerState = pagerState,
                        navBarAutoHide = navBarAutoHide,
                        topBarTouchCaptured = topBarTouchCaptured,
                        topBarProjection = topBarProjection,
                        rootBackdrop = rootBackdrop,
                        navHazeState = navHazeState,
                    )
                }
            }

            // 一级配置页：全部走 detailEntryContent，动画期间真实树由 leash 绘制。
            entry<Route.Icon> { detailEntryContent(Route.Icon)() }
            entry<Route.Bottom> { detailEntryContent(Route.Bottom)() }
            entry<Route.Background> { detailEntryContent(Route.Background)() }
            entry<Route.Animation> { detailEntryContent(Route.Animation)() }
            entry<Route.Misc> { detailEntryContent(Route.Misc)() }
            entry<Route.ExtraFeatures> { detailEntryContent(Route.ExtraFeatures)() }
            entry<Route.SystemUI> { detailEntryContent(Route.SystemUI)() }
            entry<Route.ExitAnimation> { detailEntryContent(Route.ExitAnimation)() }
            entry<Route.LauncherUnlock> { detailEntryContent(Route.LauncherUnlock)() }
            entry<Route.LauncherEnterAnim> { detailEntryContent(Route.LauncherEnterAnim)() }
            entry<Route.Scope> { route -> detailEntryContent(route)() }
            entry<Route.PerAppBgScope> { detailEntryContent(Route.PerAppBgScope)() }
            entry<Route.Update> { detailEntryContent(Route.Update)() }
            entry<Route.Settings> { detailEntryContent(Route.Settings)() }
        }
    }
    val entries = rememberDecoratedNavEntries(
        backStack = backStack,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
        entryProvider = entryProvider,
    )

    val sharedTransitionOn by rememberUpdatedState(appState.config.sharedElementTransition)
    val rootTransitionEffects = remember(sharedTransitionOn) {
        NavDisplayTransitionEffects(
            // 开关关闭时保留系统标准圆角裁切；开启时 leash 自己画插值圆角，避免二次裁切。
            enableCornerClip = !sharedTransitionOn,
            dimAmount = 0.5f,
            blockInputDuringTransition = true,
            popDirectionFollowsSwipeEdge = false,
        )
    }

    CompositionLocalProvider(
        LocalAppState provides appState,
        LocalNavActions provides navActions,
        // 卡片按下：冻结 origin + sourceKey；返回落点：跟随滚动持续上报最新 rect。
        LocalLaunchOriginReporter provides { key, visual, hit, topCornerDp, bottomCornerDp ->
            if (visual.width > 0f && visual.height > 0f) {
                controller.pendingOrigin = launchOriginFrom(
                    visual, hit, 1f,
                    cardTopCornerDp = topCornerDp,
                    cardBottomCornerDp = bottomCornerDp,
                )
                controller.pendingSourceKey = key
            }
        },
        LocalLaunchSourceTracker provides { key, visual, hit ->
            if (visual.width > 0f && visual.height > 0f) {
                controller.onSourceMeasured(key, launchOriginFrom(visual, hit, 1f))
            }
        },
        // 只隐藏被点中卡片自身的像素，布局槽位保留（"进入动画层"但仍占位）。
        LocalSourceCardHidden provides { key ->
            controller.activeSourceKey == key || controller.outgoingOwnsSource(key)
        },
        // 按下时捕获的干净卡片像素快照，供 leash 的替身卡片绘制。
        LocalLaunchSnapshotReporter provides { key, bitmap ->
            if (bitmap != null) controller.publishCapturedSnapshot(key, bitmap)
        },
        LocalDetailNav provides detailNav,
        LocalSharedController provides controller,
        // 把飞行替身卡片注入每一页 backdrop：静止时 lambda 为 null，零副作用。
        LocalLeashPlateBackdrop provides { controller.leashPlateBackdropDraw?.invoke(this) },
        // leash 期间把 base scene 的下沉模糊进度传给每页 backdrop 的采样层，
        // 使顶栏玻璃（couiTopBackdrop）也采样到模糊后的内容，控件本身保持清晰。
        LocalWorkspaceBlurProgress provides { controller.workspaceBlurProgress() },
    ) {
        // leash 动画期间的三键/硬件返回：走同一条 C17 关闭路径。静止时由下方
        // PredictiveBackHandler 的无进度分支处理三键返回，两者配对、不重复。
        BackHandler(enabled = controller.animation != null) { back() }

        // 手势返回：逐帧把 C17 窗口变换交给 controller。enabled 在整个手势期间保持 true，
        // 中途打开动画结束也不会移除回调吞掉手势。
        PredictiveBackHandler(
            enabled = appState.config.sharedElementTransition &&
                controller.backInterceptable(backStack.lastOrNull()),
        ) { events ->
            var motion: PredictiveBackMotion? = null
            var gestureStartedSettled: Boolean? = null
            try {
                events.collect { event: BackEventCompat ->
                    if (gestureStartedSettled == null) {
                        gestureStartedSettled = controller.animation == null
                    }
                    if (gestureStartedSettled == false) return@collect
                    val m = motion ?: controller.startPredictiveBack().also { motion = it }
                        ?: return@collect
                    controller.updatePredictiveBack(m, event)
                }
                val m = motion
                if (m == null) backLatest.value() else controller.commitPredictiveBack(m)
            } catch (cancellation: CancellationException) {
                motion?.let { controller.cancelPredictiveBack(it) }
                throw cancellation
            }
        }

        // 未变换的宿主层测量 viewport 并承载页面底色；leash 的卡片矩形插值都相对它。
        // 根层背景必须是实色：base scene 下沉/模糊后露出的边缘不能被壁纸或黑色透出。
        // 取色与 Activity 页面同款（surfaceContainer）：Monet / 主题色下外围背景同步变色。
        Box(
            Modifier
                .fillMaxSize()
                .background(rootSurfaceColor)
                .reportViewport { controller.viewport = it },
        ) {
            // ---------- (0.5) 统一背景 workspace：scrim 盖在背景所有界面之上 ----------
            // base scene（含缩小后露出的外围根底色）、Icon surfaces、稳定 chrome（topbar 投影 /
            // navbar）全部装进这一个背景 workspace，由最外层施加统一 scrim：
            //   · scrim 不再只作用在 Activity 内容页之内，Activity 边界之外露出的根底色、
            //     topbar 投影与底栏也一起被压暗，没有清晰硬边；
            //   · 模糊由 base scene 与 chrome 各自施加（避免父层 RenderEffect 包子层 RenderEffect
            //     时模糊丢失），前景 Task leash 窗口留在本 Box 之外，不受模糊与压暗影响。
            val sinkWorkspaceModifier = if (controller.leashActive) {
                Modifier.sinkScrim { controller.workspaceScaleProgress() }
            } else Modifier
            Box(Modifier.fillMaxSize().then(sinkWorkspaceModifier)) {
                RootNavDisplay(
                    entries = entries,
                    modifier = Modifier.fillMaxSize(),
                    animate = !controller.suppressTransition,
                    // leash 接管期间关闭 NavigationBackHandler，返回手势交给 PredictiveBackHandler，
                    // 避免两者抢占导致侧滑直接回桌面。
                    handleBack = !controller.leashActive,
                    // leash 期间被覆盖的 Home 必须保持组合在原地（滚动状态 + 卡片 window bounds 存活，
                    // 供关闭动画"从哪来回哪去"），否则列表被回收、落点失效。
                    keepCoveredAlive = controller.leashActive,
                    // 二级→三级「打开子界面」走公共下沉组件 SubPageSinkLayer：被覆盖的二级页
                    // scale+alpha+blur 沉底。首页→二级 leash 期间 Home offset 恒为 0，进度为 0，
                    // 组件 no-op，不干扰私有 SharedElementSourceTransform 的既有动画。
                    enableWorkspaceSink = true,
                    transitionEffects = rootTransitionEffects,
                    onBack = { back() },
                )

                // ---------- (1) ICON surfaces：稳定 chrome 之下 ----------
                if (controller.leashActive) {
                    controller.outgoingAnimations.toList().forEach { outgoing ->
                        key("icon", outgoing) {
                            SharedElementWindowLayer(
                                controller = controller,
                                viewport = controller.viewport,
                                animation = outgoing,
                                sessionOverride = outgoing.session,
                                surface = SharedWindowSurface.Icon,
                                onOutgoingFinished = { controller.finishOutgoing(it) },
                            ) {}
                        }
                    }
                    SharedElementWindowLayer(
                        controller = controller,
                        viewport = controller.viewport,
                        surface = SharedWindowSurface.Icon,
                    ) {}
                }

                // ---------- (2) STABLE CHROME：夹在 Icon / Task 两个表面之间 ----------
                // 常驻绘制，不随 leash 挂载/卸载；普通页面 push/pop 时 360ms 滑出/滑回，
                // leash 期间 Home 仍是 base，顶栏投影与底栏都保持在屏幕最终位置。
                // 只认「栈顶是 Home」：首页→二级动画期间三级未 push、栈顶仍是 Home → chrome 在；
                // 二级→三级 leash 期间栈顶是二级 → chrome 隐藏，避免一级顶栏投影叠加到二级页。
                // 不能用 leashActive 兜底——二级→三级它也为 true，会把 Home chrome 错误带回。
                val homeIsFrontmost = backStack.lastOrNull() == Route.Home
                val chromeRouteVisibility by rememberChromeRouteVisibility(homeIsFrontmost)
                C17StableChromeSceneLayer(
                    transformActive = controller.leashActive,
                    workspaceScaleProgress = { controller.workspaceScaleProgress() },
                    workspaceAlphaProgress = { controller.workspaceAlphaProgress() },
                    workspaceBlurProgress = { controller.workspaceBlurProgress() },
                    routeVisibility = chromeRouteVisibility,
                ) {
                    CseHomeChromeLayer(
                        // 顶栏投影只在「Home 是 base 且 leash 展开二级页」时绘制；二级→三级
                        // leash 期间 homeIsFrontmost=false，不画 Home 顶栏投影，避免叠加到二级页。
                        topBarVisible = homeIsFrontmost && controller.leashActive,
                        pagerState = pagerState,
                        navBarAutoHide = navBarAutoHide,
                        rootBackdrop = rootBackdrop,
                        navHazeState = navHazeState,
                        topBarProjection = topBarProjection,
                        // route 位移只作用于底栏；顶栏投影固定在顶部，不随返回动画从下方滑入。
                        routeVisibility = chromeRouteVisibility,
                    )
                }
            } // 统一背景 workspace（模糊 + scrim 覆盖 base scene / 外围根底色 / chrome）

            // ---------- (3) TASK surfaces：稳定 chrome 之上，不受背景模糊与 scrim 影响 ----------
            if (controller.leashActive) {
                controller.outgoingAnimations.toList().forEach { outgoing ->
                    key("task", outgoing) {
                        SharedElementWindowLayer(
                            controller = controller,
                            viewport = controller.viewport,
                            animation = outgoing,
                            sessionOverride = outgoing.session,
                            surface = SharedWindowSurface.Task,
                        ) { detailTree(outgoing.session.route)() }
                    }
                }
                SharedElementWindowLayer(
                    controller = controller,
                    viewport = controller.viewport,
                    surface = SharedWindowSurface.Task,
                ) { controller.activeRoute?.let { detailTree(it)() } }
            }
        }
    }
}

/**
 * 一级页面的统一内容分发，供 leash 与 Nav entry 共用同一棵 movableContent。
 *
 * 与 NevaX 的 DetailBody 不同，CSE 的配置页都是纯本地页面（无网络加载），因此不需要
 * DetailSeedStore 预热；页面直接读 AppState 的共享 store，回调用 LocalDetailNav，
 * 保证在 leash 上和在导航栈里是同一份内容。
 */
@Composable
private fun CseDetailBody(route: Route, appState: AppState) {
    val nav = LocalDetailNav.current
    val config = appState.config
    when (route) {
        is Route.Icon -> IconPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.Bottom -> BottomPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.Background -> BackgroundPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.Animation -> AnimationPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.Misc -> MiscPage(config, appState.store, appState.onConfigChange, config.masterSwitch,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.ExtraFeatures -> ExtraFeaturesPage(config, appState.store, appState.onConfigChange,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.SystemUI -> SystemUIPage(config, appState.store, appState.onConfigChange,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.ExitAnimation -> ExitAnimationPage(config, appState.store, appState.onConfigChange,
            nav.back, { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() })
        is Route.LauncherUnlock -> LauncherUnlockAnimPage(config, appState.store, appState.onConfigChange,
            nav.back,
            { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() },
            { Thread { SystemUiRestarter.restartLauncher(appState.context.applicationContext) }.start() })
        is Route.LauncherEnterAnim -> LauncherEnterAnimPage(config, appState.store, appState.onConfigChange,
            nav.back,
            { Thread { SystemUiRestarter.restartSystemUi(appState.context.applicationContext) }.start() },
            { Thread { SystemUiRestarter.restartLauncher(appState.context.applicationContext) }.start() })
        is Route.Scope -> when (route.mode) {
            Route.ScopeMode.NORMAL -> ScopePage(config, appState.store, appState.onConfigChange, nav.back)
            Route.ScopeMode.SPLASH_ACQUIRE -> SplashAcquireScopePage(config, appState.store, appState.onConfigChange, nav.back)
            Route.ScopeMode.FORCE_SHOW -> ForceShowScopePage(config, appState.store, appState.onConfigChange, nav.back)
        }
        is Route.PerAppBgScope -> PerAppBgScopePage(config, appState.store, appState.onConfigChange, nav.back)
        is Route.Update -> UpdateRoutePage(onBack = nav.back)
        is Route.Settings -> SettingsPage(config, appState.store, appState.onConfigChange, nav.back)
        is Route.Home -> Unit
    }
}
