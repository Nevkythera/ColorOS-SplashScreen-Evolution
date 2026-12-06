package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import com.Nevkythera.ColorOSSplashScreenEvolution.PanelActivity
import com.Nevkythera.ColorOSSplashScreenEvolution.UpdateActivity
import com.Nevkythera.ColorOSSplashScreenEvolution.LauncherActivity
import com.Nevkythera.ColorOSSplashScreenEvolution.SystemUIActivity
import com.Nevkythera.ColorOSSplashScreenEvolution.ScopeActivity
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.data.XposedRepo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.ConfigBackup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Destination
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding.OnboardingPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.navBarHazeProgressive
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.topBarHazeBlurStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiLayerBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiMaterialBackdropProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiPopupMaterialBlurProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberCouiPageBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.m3eSeedTint
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalCouiOverlayBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalThemeDepthSwitcher
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberSystemMonetColorScheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiDialogBackgroundColor
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberCouiDialogBlur
import dev.chrisbanes.haze.blur.blurEffect
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiFloatingNavBar
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiMainTabs
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiRestartMenu
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LocalNavBarScrollReporter
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.rememberNavBarAutoHideState
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LargeTitlePage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LocalTopBarTouchCaptured
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.M3eWizardFigures
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.Os3MixedBackground
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.COUIRoundCorner
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import io.github.suqi8.coui.kmp.blur.BlurDefaults
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.blur.textureBlur
import io.github.suqi8.coui.kmp.shader.isRuntimeShaderSupported
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CapsuleShapes
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.m3eMorphStatusDecoration
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.OptionWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.RestartOverlay
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ChoiceWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.util.GallerySaver
import com.Nevkythera.ColorOSSplashScreenEvolution.util.DynamicLauncherIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LauncherIconController
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.RootManagerDetector
import com.Nevkythera.ColorOSSplashScreenEvolution.util.ThemeSwitcher


import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


private enum class Tab(
    @StringRes val labelRes: Int,
    val icon: Int,
    val focusIcon: Int
) {
    HOME(R.string.tab_home, R.drawable.home_outline, R.drawable.home_filled),
    SETTING(R.string.tab_setting, R.drawable.settings_outline, R.drawable.settings_filled),
    ABOUT(R.string.tab_about, R.drawable.info_outline, R.drawable.info_filled)
}

/**
 * 主界面。
 *
 * 结构照 MCGA 迁移：
 *   Scaffold
 *    ├ LargeTopAppBar（大标题 + 首页显示应用图标 + 设置页右上角重启按钮）
 *    ├ HorizontalPager（三页签：首页 / 设置 / 关于）
 *    └ NavigationBar（底部三页签，选中态用 filled 图标）
 *
 * 本次改动：
 *   1. 删除「执行热重载」全部相关代码（无效功能）；
 *   2. 设置页新增「图标 / 背景 / 杂项」三个功能入口，共享元素过渡跳转；
 *   3. 「关闭截图覆盖」从设置页移除，迁入图标页；
 *   4. 「强制原生启动遮罩」升级为总开关，关闭时置灰所有小开关。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val repo = remember { XposedRepo.getInstance(context) }
    val store = remember { ConfigStore(context) }

    // v538：GitHub 正式版更新检测。控制器随 MainScreen 存活，
    // 自动检查带 6h 冷却；手动入口在关于页。以 versionName（如 2.2.14）为检测基准。
    val updateScope = rememberCoroutineScope()
    val currentVersionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
    val updateController = remember { UpdateController(context, updateScope, currentVersionName) }
    val updateState by updateController.state.collectAsState()

    var config by remember { mutableStateOf(store.read()) }
    var rootInfo by remember { mutableStateOf(RootManagerDetector.RootInfo()) }
    var rootLoading by remember { mutableStateOf(true) }
    var isActive by remember { mutableStateOf(repo.isActive) }
    var framework by remember { mutableStateOf(repo.frameworkInfo()) }
    // v284：LSPosed 作用域缺失列表（空 = 完整）。期望表见 XposedRepo.EXPECTED_SCOPE。
    var missingScope by remember { mutableStateOf(repo.missingScope()) }

    //   真正的语言落地交给 AppCompatDelegate（见 LocaleManager），
    //   它会在 setApplicationLocales 后**自动重建 Activity**，
    //   重建后本状态会由 LocaleManager.current() 重新读回，因此这里只需记住索引。
    var languageIndex by remember { mutableStateOf(LocaleManager.current(context)) }
    val languageOptions = listOf(
        stringResource(R.string.language_follow_system),
        stringResource(R.string.language_zh_cn),
        stringResource(R.string.language_en)
    )

    val pagerState = rememberPagerState(initialPage = 0) { Tab.entries.size }
    val scope = rememberCoroutineScope()

    // v537：底栏随容器滚动显隐的驱动（COUI 原生 FloatingNavigationBar 的 visible）。
    // 滚动增量由各页 LargeTitlePage 上报；切页时强制恢复显示，避免残留上滑隐藏态。
    val navBarAutoHide = rememberNavBarAutoHideState()
    LaunchedEffect(pagerState.currentPage) {
        navBarAutoHide.show()
    }

    // 首次进入：探测 root、校正桌面图标开关的真实状态
    LaunchedEffect(Unit) {
        config = config.copy(showLauncherIcon = LauncherIconController.isIconVisible(context))
        store.setShowLauncherIcon(config.showLauncherIcon)

        rootInfo = RootManagerDetector.detect()
        rootLoading = false
    }

    // 订阅框架服务状态。服务绑定是异步的，必须在组合期注册回调。
    DisposableEffect(repo) {
        repo.onActiveChanged = { active ->
            isActive = active
            if (active) framework = repo.frameworkInfo()
            missingScope = repo.missingScope()
        }
        repo.onServiceInfoChanged = { info ->
            framework = info
            missingScope = repo.missingScope()
        }
        onDispose {
            repo.onActiveChanged = null
            repo.onServiceInfoChanged = null
        }
    }

    // v284：回到前台时重读作用域 —— 覆盖「用户在 LSPosed 管理器里补完作用域
    // （或刚装完框架）再返回 App」的路径；框架侧的状态推送（onServiceBind）
    // 只覆盖本进程存活期间的变更。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        missingScope = repo.missingScope()
        framework = repo.frameworkInfo()
    }

    // v552：每次启动 App 自动检查更新（受「自动检查更新」开关控制，默认开）。
    // 用 LaunchedEffect(Unit) 而非 ON_RESUME：只在 MainScreen 首次进入组合时跑一次，
    // 避免「前往更新 → 从检查更新页返回」时重复弹提醒。force=true 跳过 6h 冷却，
    // 兑现「每次启动都检查」；无新版本 / 失败时 visible=false，不打扰用户。
    LaunchedEffect(Unit) {
        if (store.read().autoCheckUpdate) {
            updateController.check(manual = false, force = true)
        }
    }

    // 重启 SystemUI / 热重载的统一入口。
    var busy by remember { mutableStateOf(false) }
    var showRestartMenu by remember { mutableStateOf(false) }
    fun restartSystemUi() {
        if (busy) return
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter
                    .restartSystemUi(context)
            }
            Toast.makeText(
                context,
                if (ok) context.getString(R.string.restart_done)
                else context.getString(R.string.restart_failed),
                Toast.LENGTH_SHORT
            ).show()
            busy = false
        }
    }

    fun restartDevice() {
        if (busy) return
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter
                    .rebootSystem()
            }
            Toast.makeText(
                context,
                if (ok) context.getString(R.string.reboot_done)
                else context.getString(R.string.restart_failed),
                Toast.LENGTH_SHORT
            ).show()
            busy = false
        }
    }

    // v284：向 LSPosed 申请缺失的作用域（首页黄色提醒卡片的点击动作）。
    // requestScope 会让框架弹审批对话框，结果经 XposedRepo 回调（已切主线程）。
    fun requestMissingScope() {
        val missing = missingScope
        if (missing.isEmpty()) {
            // 竞态：回调到达前用户又点了一次。静默刷新即可。
            missingScope = repo.missingScope()
            return
        }
        repo.requestScope(
            packages = missing,
            onApproved = {
                missingScope = repo.missingScope()
                Toast.makeText(
                    context,
                    context.getString(R.string.scope_request_approved),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onFailed = { reason ->
                Toast.makeText(
                    context,
                    if (reason.isBlank()) {
                        context.getString(R.string.scope_request_failed)
                    } else {
                        context.getString(R.string.scope_request_failed_reason, reason)
                    },
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    //   二级页（图标/背景/杂项）改为**独立 Activity**（PanelActivity），
    //   转场交给系统原生的 Activity 动画。
    //
    //   ★ 顶栏不再共用：三个页签各自持有一条大标题栏 + 自己的 backdrop
    //   （见 [LargeTitlePage]）。本层的 HorizontalPager 只服务**底栏** ——
    //   它是底栏的采样记录层（底栏 overlay 是它的兄弟节点，不构成自引用），
    //   与页内那套互不相干。
    val isCouiUiNow = LocalAppUiStyle.current == AppUiStyle.COUI
    val barSurfaceColor = MaterialTheme.colorScheme.surfaceContainer
    // COUI：coui-blur（供原生导航栏胶囊材质）。
    val couiBackdrop = rememberCouiPageBackdrop(barSurfaceColor)
    // COUI 原生控件的材质 + 动效 provider（LocalMaterialBackdrop / LocalPopupMaterialBlur）。
    // 基于 couiBackdrop（记录端 = 下方 Pager），导航栏是它的兄弟采样端 —— 不构成自采样。
    val couiMaterialBackdrop = remember(couiBackdrop) { couiMaterialBackdropProvider(couiBackdrop) }
    val couiPopupBlur = remember(couiBackdrop) { couiPopupMaterialBlurProvider(couiBackdrop) }

    // v561：M3E 底栏玻璃改走 haze（MCGA 同款逐层渐变模糊）。
    //   Pager 内容层标 hazeSource、底栏是 hazeEffect，共享一个 HazeState（兄弟节点）。
    //   上浅下糊、过渡范围很窄：progressive 从顶部 0f 在 [18dp] 内升到 1f。
    //   v563：渐变幅度扩大 3 倍（6dp → 18dp），过渡带更宽、上浅下糊的层次更明显。
    //   COUI 分支不走这里（继续 coui-blur 严格复刻 ColorOS 17）。
    val navHazeState = rememberHazeState()
    val navHazeBlurStyle = topBarHazeBlurStyle(containerColor = barSurfaceColor)
    val navHazeTransitionPx = with(LocalDensity.current) { 18.dp.toPx() }
    val navHazeProgressive = navBarHazeProgressive(navHazeTransitionPx)
    // 悬浮底栏占位 = 底栏高 + 导航条 inset；内容从栏后穿过。
    val bottomBarSpace = 76.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // v523：根容器垫一层与页面同色的底 —— window 背景是 transparent（themes.xml），
    // HorizontalPager 左右 overscroll 超出限度时会把「页间/边缘空隙」透出来，没有底色就露黑。
    // 底色用 surfaceContainer，与三个 LargeTitlePage 的默认 pageBackgroundColor（= surfaceContainer）
    // 完全一致；M3E 走 M3 token、COUI 走桥接后的 backgroundWithCard，深浅色均随主题自动适配。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(barSurfaceColor)
    ) {
        // v530：顶栏按钮按下期间暂时关闭 pager 用户滚动 —— 从按钮起手的横向拖拽
        // 不再被 pager 截走，按钮的 COUI 拖拽形变（press scale / 橡皮筋 / 回弹）完整保留。
        // 不消费任何触摸事件，只切换开关；抬起/取消后自动恢复滚动。
        val topBarTouchCaptured = remember { mutableStateOf(false) }
        CompositionLocalProvider(
            LocalTopBarTouchCaptured provides topBarTouchCaptured,
            LocalNavBarScrollReporter provides { dy -> navBarAutoHide.onScroll(dy) },
        ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !topBarTouchCaptured.value,
            // v562：三页全部常驻组合。此前只删掉了 key(settledPage == page) 这层显式重建，
            // 但 HorizontalPager 默认 beyondViewportPageCount=0 —— 页面一旦滑出视口
            // 仍会被 Pager 自身 dispose，切回来时整页重组：ScrollState(0) 令滚动回顶、
            // couiBarState/m3eBarState 重置令 topbar 回展开态、haze/backdrop 采样端
            // 重建导致顶栏模糊脱钩（即本次「旧 bug 回归」）。
            // 把常驻页数量设为「总页数 - 1」，等于三页永不离屏销毁；这样既保住
            // 「切页不强制重建」的诉求，又让顶栏玻璃的记录端/采样端始终同源。
            beyondViewportPageCount = Tab.entries.size - 1,
            modifier = Modifier
                .fillMaxSize()
                // COUI 主题用 coui-blur 记录（供原生导航栏材质）；
                // M3E 标 hazeSource（底栏 hazeEffect 的采样源）。
                .then(
                    if (isCouiUiNow) Modifier.couiLayerBackdrop(couiBackdrop)
                    else Modifier.hazeSource(navHazeState)
                )
        ) { page ->
            // 页面内容常驻组合：切页不再因 settledPage 变化而整体销毁重建，
            // 保留各页滚动位置与组件状态。Pager 顶层 backdrop 记录在整个 Pager 上，
            // 不依赖页面重建，顶栏模糊仍随滚动正常采样。
            when (Tab.entries[page]) {
                Tab.HOME -> HomePage(
                    config = config,
                    rootInfo = rootInfo,
                    rootLoading = rootLoading,
                    isActive = isActive,
                    framework = framework,
                    missingScope = missingScope,
                    onRequestScope = { requestMissingScope() },
                    languageIndex = languageIndex,
                    languageOptions = languageOptions,
                    onLanguageChange = { languageIndex = it },
                    onConfigChange = { config = it },
                    store = store,
                    bottomSpacer = bottomBarSpace,
                    barSurfaceColor = barSurfaceColor
                )

                Tab.SETTING -> SettingPage(
                    config = config,
                    onConfigChange = { config = it },
                    store = store,
                    bottomSpacer = bottomBarSpace,
                    barSurfaceColor = barSurfaceColor,
                    restartEnabled = rootInfo.hasSu,
                    onRestartClick = { showRestartMenu = true }
                )

                Tab.ABOUT -> AboutPage(
                    store = store,
                    bottomSpacer = bottomBarSpace,
                    barSurfaceColor = barSurfaceColor,
                    // v538：改走独立的「检查更新」Activity（COUI/M3E 双主题页面）。
                    onCheckUpdate = { UpdateActivity.start(context) }
                )
            }
        }
        } // v530：CompositionLocalProvider(LocalTopBarTouchCaptured)

        // 悬浮底栏（overlay）。内容从它背后穿过，所以它必须画在 Pager 之后、
        // 且与 Pager 平级（记录端/Pager 与采样端/底栏是兄弟）。
        // v520：COUI 主题下换成 ColorOS 17 悬浮胶囊底栏（自带材质，不用 miuix blur）；
        //       M3E 维持原整条磨砂玻璃栏。
        // v522：COUI 原生导航栏的材质/拖拽动效依赖 LocalMaterialBackdrop / LocalPopupMaterialBlur。
        // 在导航栏子树内注入基于 couiBackdrop（记录端 = 上方 Pager，二者兄弟）的 provider。
        if (isCouiUiNow) {
            // v522：换成 COUI 原生 FloatingNavigationBar（自带 reorder 拖拽 + 胶囊弹簧 + 背景模糊）；
            //       M3E 维持原整条磨砂玻璃栏。
            CompositionLocalProvider(
                LocalMaterialBackdrop provides couiMaterialBackdrop,
                LocalPopupMaterialBlur provides couiPopupBlur,
            ) {
                CouiFloatingNavBar(
                    tabs = CouiMainTabs,
                    selectedPage = pagerState.currentPage,
                    onSelect = { index ->
                        scope.launch { pagerState.animateScrollToPage(index) }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    visible = navBarAutoHide.visible,
                )
            }
        } else {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(
                    // v561：M3E 底栏走 haze 逐层渐变模糊（上浅下糊、过渡带 18dp），
                    // 替代 miuix 整条均匀磨砂。haze 2.0 minSdk 33 走 RenderEffect 真渐变。
                    Modifier.hazeEffect(state = navHazeState) {
                        blurEffect {
                            style = navHazeBlurStyle
                            progressive = navHazeProgressive
                        }
                    }
                )
                // 壳消费点击，避免穿透到底下滚过的列表项。
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
        ) {
            NavigationBar(
                // 恒透明：模糊与半透明底由外层壳负责。
                containerColor = Color.Transparent
            ) {
                Tab.entries.forEachIndexed { index, dest ->
                    val selected = pagerState.currentPage == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        },
                        icon = {
                            // v345：显式 tint —— 图标矢量本身是写死的白色，
                            // 深色模式下未选中项会被 NavigationBarItemDefaults 交给
                            // LocalContentColor，若上游未正确下发就会残留黑色/不可见。
                            Icon(
                                painter = painterResource(
                                    id = if (selected) dest.focusIcon else dest.icon
                                ),
                                contentDescription = stringResource(dest.labelRes),
                                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = { Text(stringResource(dest.labelRes)) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            // v345：补齐未选中文字/图标颜色，避免深色模式反色失效。
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                }
            }
        }
        }

        // v535：COUI 主题改用原生 OverlayDialog 二次确认菜单；M3E 保持手写浮层。
        if (LocalAppUiStyle.current == AppUiStyle.COUI) {
            CouiRestartMenu(
                visible = showRestartMenu,
                onDismiss = { showRestartMenu = false },
                onRestartSystemUi = { restartSystemUi() },
                onRebootSystem = { restartDevice() }
            )
        } else {
            RestartOverlay(
                visible = showRestartMenu,
                onDismiss = { showRestartMenu = false },
                onRestartSystemUi = { restartSystemUi() },
                onRebootSystem = { restartDevice() }
            )
        }

        // v538：更新检测对话框挂在根层，不受导航与页签切换影响。
        // v552：自动检查命中新版本时改弹轻量提醒（稍后 / 前往更新），
        // 与检查更新页的手动检测/下载弹窗（UpdateDialog，位于 UpdateActivity）分工。
        val reminderRelease = updateState.release?.takeIf { updateState.visible }
        if (reminderRelease != null) {
            UpdateReminderDialog(
                release = reminderRelease,
                onLater = { updateController.dismiss() },
                onGoUpdate = {
                    updateController.dismiss()
                    UpdateActivity.start(context)
                },
            )
        }
    }
}

// ==================================================================== 首页

@Composable
private fun HomePage(
    config: CseConfig,
    rootInfo: RootManagerDetector.RootInfo,
    rootLoading: Boolean,
    isActive: Boolean,
    framework: XposedRepo.FrameworkInfo?,
    missingScope: List<String>,
    onRequestScope: () -> Unit,
    languageIndex: Int,
    languageOptions: List<String>,
    onLanguageChange: (Int) -> Unit,
    onConfigChange: (CseConfig) -> Unit,
    store: ConfigStore,
    bottomSpacer: Dp,
    barSurfaceColor: Color
) {
    val context = LocalContext.current

    // v535：外观入口下沉到首页「应用配置」组。isCouiNow 只用于下拉回显与莫奈展开门控，
    // 真正的主题生效仍由 AppTheme 读配置 + ThemeSwitcher.recreateAll 完成。
    val isCouiNow = config.uiTheme == CseConfig.UI_THEME_COUI
    val themeDepthSwitcher = LocalThemeDepthSwitcher.current
    // recreate 后首帧先隐藏、下一帧再展开，让「莫奈取色」开关有展开动画而不是瞬现。
    var monetRevealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { monetRevealed = true }

    // 设备信息：安卓版本 / 机型，读一次即可
    val androidVersion = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）"
        } else {
            "Android ${Build.VERSION.RELEASE}"
        }
    }
    val deviceModel = remember {
        val brand = Build.BRAND.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model"
    }

    // 首页顶栏标题用 about_hero_short：about_hero_title 在英文下是
    // "COS SplashScreen Evolution"，放进只有一行的折叠栏会被截断。
    LargeTitlePage(
        title = stringResource(R.string.about_hero_short),
        bottomSpacer = bottomSpacer,
        glassTintColor = barSurfaceColor,
        isHomePage = true
    ) {
        // ---- 状态卡：模块激活状态 + 作用域完整性 + root 状态 ----
        StatusCard(
            isActive = isActive,
            isRootAvailable = rootInfo.hasSu,
            missingScope = missingScope,
            framework = framework,
            onRequestScope = onRequestScope
        )

        // ---- 设备信息（含 Root 管理器信息） ----
        SplicedColumnGroup(
            title = stringResource(R.string.group_device_info),
            entries = buildList {
                entry("android_version") {
                    OptionWidget(
                        iconRes = R.drawable.android,
                        title = stringResource(R.string.android_version),
                        description = androidVersion,
                        showArrow = false,
                        onClick = {}
                    )
                }
                entry("device_model") {
                    OptionWidget(
                        iconRes = R.drawable.aod_tablet,
                        title = stringResource(R.string.device_model),
                        description = deviceModel,
                        showArrow = false,
                        onClick = {}
                    )
                }
                entry("root_manager") {
                    OptionWidget(
                        iconRes = R.drawable.family_history,
                        title = stringResource(R.string.root_manager),
                        description = if (rootLoading) {
                            stringResource(R.string.state_detecting)
                        } else {
                            rootInfo.nameLiteral ?: stringResource(rootInfo.nameRes)
                        },
                        isError = !rootLoading && rootInfo.nameRes == R.string.root_not_detected &&
                            rootInfo.nameLiteral == null,
                        showArrow = false,
                        onClick = {}
                    )
                }
                entry("root_manager_version") {
                    OptionWidget(
                        iconRes = R.drawable.difference,
                        title = stringResource(R.string.root_manager_version),
                        description = if (rootLoading) {
                            stringResource(R.string.state_detecting)
                        } else {
                            rootInfo.versionLiteral ?: stringResource(rootInfo.versionRes)
                        },
                        showArrow = false,
                        onClick = {}
                    )
                }
            }
        )

        // ---- 应用配置 ----
        SplicedColumnGroup(
            title = stringResource(R.string.group_app_config),
            entries = buildList {
                // v535：原「外观」Activity 删除，两个选项直接落到本组最上面。
                // 主题选择改为 dropdown 卡片（ChoiceWidget 已按 COUI / M3E 原生分流）。
                entry("ui_theme") {
                    ChoiceWidget(
                        iconRes = R.drawable.format_color_fill,
                        title = stringResource(R.string.ui_theme),
                        description = stringResource(R.string.feature_appearance_desc),
                        selectedIndex = if (isCouiNow) 1 else 0,
                        options = listOf("M3E", "COUI 17.0"),
                        onSelect = { index ->
                            val target = if (index == 1) {
                                CseConfig.UI_THEME_COUI
                            } else {
                                CseConfig.UI_THEME_M3E
                            }
                            if (target != config.uiTheme) {
                                val applyChange = {
                                    store.setUiTheme(target)
                                    onConfigChange(config.copy(uiTheme = target))
                                    ThemeSwitcher.recreateAll(context)
                                }
                                val switcher = themeDepthSwitcher
                                if (switcher != null) switcher.switch(applyChange) else applyChange()
                            }
                        }
                    )
                }
                // v535：莫奈取色随 COUI 选择在下方展开；M3E 下收起但保留已选值。
                entry("coui_monet", visible = isCouiNow && monetRevealed) {
                    SwitchWidget(
                        iconRes = R.drawable.blur_on,
                        title = stringResource(R.string.coui_monet),
                        description = stringResource(R.string.coui_monet_desc),
                        checked = config.couiMonet,
                        onCheckedChange = { checked ->
                            // v536：莫奈开关与主题切换共用同一套 ONextBox 式景深过渡。
                            val applyChange = {
                                store.setCouiMonet(checked)
                                onConfigChange(config.copy(couiMonet = checked))
                                ThemeSwitcher.recreateAll(context)
                            }
                            val switcher = themeDepthSwitcher
                            if (switcher != null) switcher.switch(applyChange) else applyChange()
                        }
                    )
                }
                entry("show_launcher_icon") {
                    SwitchWidget(
                        iconRes = R.drawable.shortcut,
                        title = stringResource(R.string.show_launcher_icon),
                        checked = config.showLauncherIcon,
                        onCheckedChange = { on ->
                            // v298：重新显示时恢复到用户当前选定的图标（主/备用）
                            if (LauncherIconController.setIconVisible(context, on, config.useBackupIcon)) {
                                store.setShowLauncherIcon(on)
                                onConfigChange(config.copy(showLauncherIcon = on))
                            } else {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.switch_failed),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }
                // v298：备用桌面图标（MD3 四叶草 + 中心 CSE）。
                // 真正的桌面切换走 LauncherIconController.setBackupIcon（两个
                // 互斥 activity-alias 的启用态）；此处仅持久化 UI 态供回显。
                entry("use_backup_icon") {
                    SwitchWidget(
                        iconRes = R.drawable.tile,
                        title = stringResource(R.string.use_backup_icon),
                        checked = config.useBackupIcon,
                        onCheckedChange = { on ->
                            if (LauncherIconController.setBackupIcon(context, on)) {
                                store.setUseBackupIcon(on)
                                onConfigChange(config.copy(useBackupIcon = on))
                            } else {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.switch_failed),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }
                entry("detailed_log") {
                    SwitchWidget(
                        iconRes = R.drawable.log,
                        title = stringResource(R.string.detailed_log),
                        description = stringResource(R.string.detailed_log_desc),
                        checked = config.detailedLog,
                        onCheckedChange = {
                            store.setDetailedLog(it)
                            onConfigChange(config.copy(detailedLog = it))
                        }
                    )
                }
                entry("language") {
                    //   顺序很重要 —— **先持久化，再重建**。
                    //   LocaleManager.apply() 内部会 recreate()，新 Activity 起来时
                    //   必须已经能读到新语言（由 persist 保证）。
                    ChoiceWidget(
                        //   放语言切换上会误导。
                        iconRes = R.drawable.language,
                        title = stringResource(R.string.language),
                        description = stringResource(R.string.language_desc),
                        selectedIndex = languageIndex,
                        options = languageOptions,
                        onSelect = { index ->
                            if (index != languageIndex) {
                                LocaleManager.persist(context, index)
                                LocaleManager.apply(index)
                                onLanguageChange(index)
                            }
                        }
                    )
                }
                if (context.resources.configuration.locales[0].language == "en") {
                    entry("language_ai_note") {
                        Text(
                            text = stringResource(R.string.language_ai_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp)
                        )
                    }
                }
            }
        )
        ConfigBackupGroup(store = store)
    }
}

@Composable
private fun ConfigBackupGroup(store: ConfigStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ConfigBackup.MIME_TYPE),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val message = runCatching {
                withContext(Dispatchers.IO) { ConfigBackup.exportToUri(context, uri) }
            }.fold(
                onSuccess = { context.getString(R.string.config_export_done, it.count) },
                onFailure = {
                    context.getString(
                        R.string.config_backup_failed,
                        it.localizedMessage.orEmpty(),
                    )
                },
            )
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val before = store.read()
            val result = runCatching {
                withContext(Dispatchers.IO) { ConfigBackup.importFromUri(context, uri, store) }
            }
            result.fold(
                onSuccess = { imported ->
                    val after = store.read()
                    if (after.showLauncherIcon != before.showLauncherIcon ||
                        after.useBackupIcon != before.useBackupIcon
                    ) {
                        LauncherIconController.setBackupIcon(context, after.useBackupIcon)
                        LauncherIconController.setIconVisible(
                            context,
                            after.showLauncherIcon,
                            after.useBackupIcon,
                        )
                    }
                    if (after.uiTheme != before.uiTheme || after.couiMonet != before.couiMonet) {
                        ThemeSwitcher.recreateAll(context)
                    }
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.config_import_done,
                            imported.imported,
                            imported.skipped,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onFailure = { error ->
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.config_backup_failed,
                            error.localizedMessage.orEmpty(),
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }
    }

    SplicedColumnGroup(
        title = stringResource(R.string.group_config_backup),
        entries = buildList {
            entry("config_export") {
                OptionWidget(
                    iconRes = R.drawable.ic_config_export,
                    title = stringResource(R.string.config_export_title),
                    description = stringResource(R.string.config_export_desc),
                    onClick = { exportLauncher.launch("cse-config.json") }
                )
            }
            entry("config_import") {
                OptionWidget(
                    iconRes = R.drawable.ic_config_import,
                    title = stringResource(R.string.config_import_title),
                    description = stringResource(R.string.config_import_desc),
                    onClick = {
                        importLauncher.launch(arrayOf(ConfigBackup.MIME_TYPE, "text/*"))
                    }
                )
            }
            entry("config_backup_excludes_note") {
                Text(
                    text = stringResource(R.string.config_backup_excludes_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
                )
            }
        }
    )
}

/**
 * 状态卡片。
 *
 * 三态（照 MCGA 的 `XpStateCard`）：
 *   - 模块未激活        → errorContainer   + warning_filled
 *   - 已激活但 root 不可用 → tertiaryContainer + info_filled
 *   - 一切正常          → primary         + check_circle
 *
 * v284 新增第四态「**作用域不完整**」：模块已激活，但 LSPosed 侧的作用域缺项
 * （期望表见 [XposedRepo.EXPECTED_SCOPE]）→ **tertiary（莫奈黄）+ warning_filled**，
 * 且整卡可点击：点击即 `XposedService.requestScope()` 向框架申请缺失作用域
 * （LSPosed 弹审批对话框，结果经回调刷新）。
 *
 * 态优先级：未激活 > 作用域缺失 > root 不可用 > 正常。
 * 「未激活」不显示作用域态 —— 服务都没绑定，谈不到作用域，先引导启用模块。
 */
@Composable
private fun StatusCard(
    isActive: Boolean,
    isRootAvailable: Boolean,
    missingScope: List<String>,
    framework: XposedRepo.FrameworkInfo?,
    onRequestScope: () -> Unit
) {
    // v284：作用域缺失（仅模块已激活时才谈得上；未激活由上一态兜住）。
    val scopeMissing = isActive && missingScope.isNotEmpty()

    val container = when {
        !isActive -> MaterialTheme.colorScheme.errorContainer
        // 莫奈第三色（tertiary）即动态取色里的「黄」槽位 —— 不写死 #FFxxxxxx，
        // 跟随壁纸生成，与其他两态（errorContainer 红 / primary）天然区分。
        scopeMissing -> MaterialTheme.colorScheme.tertiary
        !isRootAvailable -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    val onContainer = when {
        !isActive -> MaterialTheme.colorScheme.onErrorContainer
        scopeMissing -> MaterialTheme.colorScheme.onTertiary
        !isRootAvailable -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimary
    }
    // v512+：M3E 几何装饰取色 = 直接读取导航栏图标背景色块（secondaryContainer）的实际颜色，
    // 深/浅随主题自动切换，不再用种子色重新派生。详见 ui/theme/M3eSeedTint.kt。
    val shapeTint = m3eSeedTint(
        cardBackground = container
    )
    val iconRes = when {
        !isActive -> R.drawable.warning_filled
        scopeMissing -> R.drawable.warning_filled
        !isRootAvailable -> R.drawable.info_filled
        else -> R.drawable.check_circle
    }
    val headline = when {
        !isActive -> stringResource(R.string.module_not_activated)
        scopeMissing -> stringResource(R.string.scope_incomplete)
        !isRootAvailable -> stringResource(R.string.root_not_available)
        else -> stringResource(R.string.activated)
    }

    // 副标题：激活后显示框架名与版本，未激活时给出操作指引
    val sub = when {
        !isActive -> stringResource(R.string.activation_hint)
        scopeMissing -> stringResource(
            R.string.scope_incomplete_hint,
            missingScope.joinToString("、")
        )
        framework != null -> buildString {
            append(framework.name.ifBlank { "LSPosed" })
            if (framework.version.isNotBlank()) append(" ").append(framework.version)
            append(" · API ").append(framework.apiVersion)
        }
        else -> stringResource(R.string.activation_hint)
    }

    // v526：COUI 下其它卡片（SplicedColumnGroup）左右边距是 16dp，StatusCard 此前固定
    // 12dp，导致它比下面的分组卡片各宽出 4dp、左右边缘不齐。按主题对齐：COUI=16dp，
    // M3E 维持原 12dp（SegmentedColumn 的 contentPadding 就是 12dp）。
    val statusCardHorizontal = if (LocalAppUiStyle.current == AppUiStyle.COUI) 16.dp else 12.dp
    // COUI 卡片圆角对齐 COUI 原生 Card：使用真超椭圆 Path，而不是普通 RoundedCornerShape。
    // M3E 继续沿用原来的胶囊近似圆角，避免影响 M3E 分支观感。
    val statusCardShape: androidx.compose.ui.graphics.Shape =
        if (LocalAppUiStyle.current == AppUiStyle.COUI) {
            SquircleShape(24.dp, COUIRoundCorner.Normal.Weight)
        } else {
            CapsuleShapes.single(24.dp)
        }
    Row(
        modifier = Modifier
            .padding(start = statusCardHorizontal, end = statusCardHorizontal, bottom = 16.dp)
            .fillMaxWidth()
            .clip(statusCardShape)
            // v284：仅作用域缺失态可点击（ ripple 被上面的 clip 收进圆角）。
            .then(
                if (scopeMissing) {
                    Modifier.clickable(onClick = onRequestScope)
                } else {
                    Modifier
                }
            )
            .background(container)
            // v504：卡片右下角（左上各 2dp）的 M3E 几何加载动画。drawBehind 不参与测量，
            // 卡片高度不变；图形画在背景之上、图标/文字之下；超出卡片的部分
            // 被外层 .clip(statusCardShape) 裁切。
            .m3eMorphStatusDecoration(shapeTint)
            .padding(vertical = 18.dp, horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = headline,
            tint = onContainer,
            modifier = Modifier.size(24.dp)
        )
        Column(modifier = Modifier.padding(start = 18.dp)) {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                color = onContainer
            )
            Text(
                text = sub,
                modifier = Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = onContainer
            )
        }
    }
}

// ==================================================================== 设置

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingPage(
    config: CseConfig,
    onConfigChange: (CseConfig) -> Unit,
    store: ConfigStore,
    bottomSpacer: Dp,
    barSurfaceColor: Color,
    restartEnabled: Boolean,
    onRestartClick: () -> Unit
) {

    // v268：「返回指示器」是 ColorOS 17 / Android 17 专属功能。非 17 的机型点
    // 击入口时不进 Activity，而是弹对话框引导去 COE App —— 这里只管显隐。

    //     本 Composable 的宿主就是 MainActivity，二者解析到同一个实例；
    //     而 PanelActivity.start() 内部会判断 Context 是否为 Activity，
    //     据此决定要不要补 NEW_TASK（详细原因见该函数注释：
    //     加了 NEW_TASK 会让系统把转场从 activityOpen* 换成 taskOpen*，
    //     也就是用户看到的"淡入淡出"）。
    val context = LocalContext.current

    LargeTitlePage(
        title = stringResource(Tab.SETTING.labelRes),
        bottomSpacer = bottomSpacer,
        glassTintColor = barSurfaceColor,
        isRestartAvailable = true,
        restartEnabled = restartEnabled,
        onRestartClick = onRestartClick
    ) {
        SplicedColumnGroup(
            title = stringResource(R.string.group_module_function),
            entries = buildList {
                // v338：总开关已删除（模块始终启用），作用域入口放最上方。
                entry("scope") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.scope,
                        title = stringResource(R.string.scope_title),
                        description = stringResource(R.string.scope_desc),
                        onClick = {
                            ScopeActivity.start(context)
                        }
                    )
                }
                entry("feature_icon") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.android,
                        title = stringResource(R.string.feature_icon),
                        description = stringResource(R.string.feature_icon_desc),
                        onClick = { PanelActivity.start(context, Destination.ICON) }
                    )
                }
                entry("feature_bottom") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.dock_to_bottom_filled,
                        title = stringResource(R.string.feature_bottom),
                        description = stringResource(R.string.feature_bottom_desc),
                        onClick = { PanelActivity.start(context, Destination.BOTTOM) }
                    )
                }
                entry("feature_background") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.format_color_fill,
                        title = stringResource(R.string.feature_background),
                        description = stringResource(R.string.feature_background_desc),
                        onClick = { PanelActivity.start(context, Destination.BACKGROUND) }
                    )
                }
                entry("feature_animation") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.animation,
                        title = stringResource(R.string.feature_animation),
                        description = stringResource(R.string.feature_animation_desc),
                        onClick = { PanelActivity.start(context, Destination.ANIMATION) }
                    )
                }
                entry("feature_misc") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.grid_off_filled,
                        title = stringResource(R.string.feature_misc),
                        description = stringResource(R.string.feature_misc_desc),
                        onClick = { PanelActivity.start(context, Destination.MISC) }
                    )
                }
            }
        )

        // ---- 附加功能（v234：由原独立入口改为独立列表组，内含 AOSP 过渡动画）----
        SplicedColumnGroup(
            title = stringResource(R.string.group_extra_features),
            entries = buildList {
                // v390：「系统界面」页承载原「还原AOSP过渡动画」功能。
                entry("feature_systemui") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.animation,
                        title = stringResource(R.string.feature_systemui),

                        onClick = {
                            SystemUIActivity.start(context)
                        }
                    )
                }
                // v283：仿Pixel桌面动画（hook 挂桌面进程，入口图标用桌面形）。
                // v285：入口改名「仿Pixel桌面动画」（该页后续还会塞其他桌面功能），
                // 并按用户要求去掉 description 注释，只保留主标题。
                entry("feature_launcher_unlock_anim") { shape ->
                    OptionWidget(
                        modifier = Modifier.clip(shape),
                        iconRes = R.drawable.home_filled,
                        title = stringResource(R.string.feature_launcher_unlock_anim),

                        onClick = {
                            LauncherActivity.start(context)
                        }
                    )
                }
            }
        )
    }
}

// ==================================================================== 关于

@Composable
private fun AboutPage(
    store: ConfigStore,
    bottomSpacer: Dp,
    barSurfaceColor: Color,
    onCheckUpdate: () -> Unit = {},
) {
    // v344：作者卡片彩蛋对话框。
    var showAuthorDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var showDonate by remember { mutableStateOf(false) }

    //   格式：「0.3 · ID 33」—— versionName · versionCode。
    //   加版本 ID 的原因：用户/维护者自查问题时，光看 0.3 无法区分是第几次
    //   编译（同一 versionName 会对应多个内部构建），versionCode 才是唯一标识。
    val versionText = remember {
        runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            context.getString(
                R.string.about_version_with_id,
                pi.versionName,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode.toInt()
                else @Suppress("DEPRECATION") pi.versionCode
            )
        }.getOrDefault("—")
    }
    val comingSoon = stringResource(R.string.coming_soon)

    // v531：COUI 下关于页背景换成 miuix OS3 官方混色背景（SukiSU/compose-miuix-ui 默认
    // 参数），M3E 仍保留原双 MD 图形。v530 的手写 Canvas 近似 + DstIn 镂空标题（导致
    // 标题完全不显示）一并撤销。
    val isCouiAbout = LocalAppUiStyle.current == AppUiStyle.COUI

    // v532：关于页标题的 Logo Blend 前景模糊采样源。
    // 该 backdrop 单独录制 OS3 背景（不掺列表内容），标题是它的兄弟采样端 ——
    // 若把采样端塞进被录制子树会「一边录一边读同一层」触发 RenderThread SIGSEGV。
    // onDraw 先垫一层不透明页面底色，保证模糊采样恒定有色（v530 标题消失的根因
    // 就是裸 DstIn 挖出了一层接近全透明的模糊）。
    val heroLogoBaseColor = COUITheme.colorScheme.background
    val heroLogoBackdrop = rememberLayerBackdrop {
        drawRect(heroLogoBaseColor)
        drawContent()
    }

    LargeTitlePage(
        title = stringResource(Tab.ABOUT.labelRes),
        bottomSpacer = bottomSpacer,
        glassTintColor = barSurfaceColor,
        // v505+：背景装饰层，落在卡片之下、顶栏模糊采样之内。
        // 透传 scrollState：M3E 图形随列表带阻尼上移（视差）并随滚动淡出。
        backgroundContent = { scrollState ->
            if (isCouiAbout) {
                // v531：官方 OS3 混色流光背景，随滚动淡出（只在关于页头段展示）。
                val bgAlpha = (1f - scrollState.value / 900f).coerceIn(0f, 1f)
                Os3MixedBackground(
                    modifier = Modifier
                        .fillMaxSize()
                        // 录制到 heroLogoBackdrop，供标题 textureBlur 采样。
                        .couiLayerBackdrop(heroLogoBackdrop),
                    isDark = isSystemInDarkTheme(),
                    dynamic = true,
                    alpha = bgAlpha,
                )
            } else {
                M3eWizardFigures(Modifier.fillMaxSize(), scrollState = scrollState)
            }
        }
    ) {
        // ---- 应用展示区（参照 COUI Expressive 的应用介绍页） ----
        // 主标题：应用名（中文名 / 英文名）；副行：互补的另一个名字 + 版本胶囊
        //
        //     - 中文环境：主标题「COS遮罩进化」 → 副行「CSE」      （补英文缩写）
        //     - 英文环境：主标题「COS SplashScreen Evolution」
        //                 → 副行「ColorOS SplashScreen Evolution」（补官方全称）
        //   两个名字都从资源取，切语言后同时改变，不会出现
        //   "主标题已经是英文名了、副行还挂着 CSE" 这种信息重复。
        //   资源归属见各 strings.xml 中 about_hero_title / _title_en 的注释。
        val heroTitle = stringResource(R.string.about_hero_title)
        val heroSecondary = stringResource(R.string.about_hero_title_en)
        val heroSubtitle = stringResource(R.string.about_hero_subtitle)
        AboutHero(
            appName = heroTitle,
            appNameEn = heroSecondary,
            subtitle = heroSubtitle,
            version = versionText,
            logoBlendBackdrop = if (isCouiAbout) heroLogoBackdrop else null,
        )

        // ---- 作者 ----
        SplicedColumnGroup(
            title = stringResource(R.string.group_author),
            entries = buildList {
                entry("module_author") {
                    OptionWidget(
                        iconRes = R.drawable.ic_avatar_tiger,
                        title = stringResource(R.string.module_author),
                        description = AUTHOR_NAME,
                        tintIcon = false,
                        onClick = { showAuthorDialog = true }
                    )
                }
                entry("coolapk") {
                    OptionWidget(
                        //   原用 dock_to_bottom_filled（通用 Material 图标），与品牌无关。
                        iconRes = R.drawable.coolapk,
                        title = stringResource(R.string.coolapk_homepage),
                        description = COOLAPK_URL,
                        onClick = { openCoolapk(context, COOLAPK_URL) }
                    )
                }
                entry("telegram_group") {
                    OptionWidget(
                        iconRes = R.drawable.telegram,
                        title = stringResource(R.string.telegram_group),
                        description = stringResource(R.string.telegram_group_desc),
                        onClick = { openUrl(context, TELEGRAM_URL) }
                    )
                }
                entry("donate") {
                    OptionWidget(
                        iconRes = R.drawable.favorite,
                        title = stringResource(R.string.donate),
                        description = stringResource(R.string.donate_desc),
                        onClick = { showDonate = true }
                    )
                }
            }
        )

        // ---- 关于 ----
        SplicedColumnGroup(
            title = stringResource(R.string.group_about),
            entries = buildList {
                entry("module_version") {
                    OptionWidget(
                        iconRes = R.drawable.info_filled,
                        title = stringResource(R.string.module_version),
                        description = versionText,
                        onClick = {}
                    )
                }
                entry("check_update") {
                    // v538：手动检测 GitHub 正式版更新。
                    // 图标使用 Material Symbols 官方 system_update，语义比通用 refresh 更贴近“软件更新”。
                    OptionWidget(
                        iconRes = R.drawable.ic_system_update,
                        title = stringResource(R.string.update_check),
                        description = stringResource(R.string.update_check_desc),
                        onClick = onCheckUpdate
                    )
                }
                entry("open_source") {
                    val url = stringResource(R.string.open_source_url)
                    OptionWidget(
                        iconRes = R.drawable.github,
                        title = stringResource(R.string.open_source_address),
                        description = url,
                        onClick = { openUrl(context, url) }
                    )
                }
            }
        )

        // ---- 鸣谢（鸣谢借鉴的项目） ----
        val urlSplashEvolution = stringResource(R.string.project_splash_evolution_url)
        val urlMcga = stringResource(R.string.project_mcga_url)
        val urlOnextbox = stringResource(R.string.project_onextbox_url)
        SplicedColumnGroup(
            title = stringResource(R.string.group_credits),
            entries = buildList {
                entry("credits_title") {
                    OptionWidget(
                        iconRes = R.drawable.family_history,
                        title = stringResource(R.string.credits_title),
                        description = stringResource(R.string.credits_desc),
                        onClick = {}
                    )
                }
                entry("project_splash_evolution") {
                    OptionWidget(
                        iconRes = R.drawable.github,
                        title = stringResource(R.string.project_splash_evolution),
                        description = urlSplashEvolution,
                        onClick = { openUrl(context, urlSplashEvolution) }
                    )
                }
                entry("project_mcga") {
                    OptionWidget(
                        iconRes = R.drawable.github,
                        title = stringResource(R.string.project_mcga),
                        description = urlMcga,
                        onClick = { openUrl(context, urlMcga) }
                    )
                }
                entry("project_onextbox") {
                    OptionWidget(
                        iconRes = R.drawable.github,
                        title = stringResource(R.string.project_onextbox),
                        description = urlOnextbox,
                        onClick = { openUrl(context, urlOnextbox) }
                    )
                }
            }
        )

        // ---- 喜欢 Material You 设计？（页面最底部） ----
        SplicedColumnGroup(
            title = stringResource(R.string.group_material_you),
            entries = buildList {
                entry("material_you_intro") {
                    OptionWidget(
                        iconRes = R.drawable.favorite,
                        title = stringResource(R.string.material_you_intro_title),
                        description = stringResource(R.string.material_you_intro_desc),
                        showArrow = false,
                        onClick = {}
                    )
                }
                entry("material_you_acardia") {
                    OptionWidget(
                        //   图标由作者提供原图（放 drawable-nodpi），保持原样不染色、不改 XML。
                        //   品牌图标调大一些（默认 24dp → 40dp）。
                        iconRes = R.drawable.ic_material_you_acardia,
                        iconSize = 40.dp,
                        title = MATERIAL_YOU_ACARDIA_TITLE,
                        description = stringResource(R.string.telegram_group_desc),
                        tintIcon = false,
                        onClick = { openUrl(context, MATERIAL_YOU_ACARDIA_URL) }
                    )
                }
                entry("material_you_1dot") {
                    OptionWidget(
                        //   图标由作者提供原图（放 drawable-nodpi），保持原样不染色、不改 XML。
                        //   品牌图标调大一些（默认 24dp → 40dp）。
                        iconRes = R.drawable.ic_material_you_1dot,
                        iconSize = 40.dp,
                        title = MATERIAL_YOU_1DOT_TITLE,
                        description = stringResource(R.string.telegram_group_desc),
                        tintIcon = false,
                        //   跳转 COUI Expressive 的 Telegram 群组。
                        onClick = { openUrl(context, MATERIAL_YOU_1DOT_URL) }
                    )
                }
            }
        )

        // ---- 致谢插画 ----
        //   需求：默认展示「睁眼」(thanks1)；点击切「闭眼笑」(thanks2)；
        //         之后「停留 2 秒」或「再次点击」都回到 thanks1。
        //   图片放 drawable-nodpi（原图 768×480 不做任何密度换算），
        //   保持素材原样、不描摹、不压缩。
        ThanksIllustration()

        // ---- 调试（页面最底部，v556）----
        //   便于测试启动引导：重置后下次启动应用会重新显示四页向导。
        SplicedColumnGroup(
            title = stringResource(R.string.debug_group_title),
            entries = buildList {
                entry("reset_setup_wizard") {
                    OptionWidget(
                        iconRes = R.drawable.ic_restart_device,
                        title = stringResource(R.string.debug_reset_wizard_title),
                        description = stringResource(R.string.debug_reset_wizard_desc),
                        onClick = {
                            // 同时清掉引导草稿（draft_step / 协议勾选 / completed），
                            // 否则下次进入引导页会读到最后停留的页而不是第一页。
                            OnboardingPreferences.reset(context)
                            store.setSetupWizardDone(false)
                            Toast.makeText(
                                context,
                                R.string.debug_reset_wizard_done,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    )
                }
            }
        )

        if (showDonate) {
            DonateDialog(onDismiss = { showDonate = false })
        }

        // v344：作者卡片彩蛋对话框 —— 标题为空，正文为对话脚本（按行列表展示，
        // 不一次性铺开），底部仅「确定」。
        if (showAuthorDialog) {
            AuthorScriptDialog(onDismiss = { showAuthorDialog = false })
        }
    }
}

/** v344：作者卡片彩蛋对话框（v523：按主题分流 M3E AlertDialog / COUI 标准 Dialog 承载 + COUI 内容）。 */
@Composable
private fun AuthorScriptDialog(onDismiss: () -> Unit) {
    val script = stringResource(R.string.author_dialog_script)
    val lines = remember(script) { script.split('\n') }

    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        val backdrop = LocalCouiOverlayBackdrop.current
        val hasBlur = backdrop != null
        // v529：两阶段关闭，保证 COUI 官方退出动画完整播放后再移除对话框。
        val currentOnDismiss by rememberUpdatedState(onDismiss)
        var visible by remember { mutableStateOf(true) }
        fun requestDismiss() {
            if (!visible) return
            visible = false
        }
        OverlayDialog(
            show = visible,
            onDismissRequest = { requestDismiss() },
            onDismissFinished = { currentOnDismiss() },
            backgroundColor = couiDialogBackgroundColor(hasBlur),
            backgroundModifier = rememberCouiDialogBlur(backdrop),
            materialStroke = hasBlur,
            customContent = {
                // 对话以「列表」形式展示：LazyColumn 只组合可见行，长内容不卡顿。
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    items(lines) { line ->
                        io.github.suqi8.coui.kmp.basic.Text(
                            text = line,
                            color = COUITheme.colorScheme.labelPrimary,
                            style = COUITheme.textStyles.bodyM,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            },
            content = {
                DialogButtonBar(
                    negative = null,
                    positive = DialogButtonBarAction(
                        text = stringResource(R.string.ok),
                        onClick = { requestDismiss() },
                    ),
                )
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {},
        text = {
            // 对话以「列表」形式展示：LazyColumn 只组合可见行，长内容不卡顿。
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                items(lines) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ok))
            }
        }
    )
}

/**
 * 关于页底部的可切换致谢插画。
 *
 * 两张图是同一角色的两种表情（都是 768×480 的像素风 chibi）：
 *   - [R.drawable.thanks1]：睁眼 + 感叹号气泡（默认态）
 *   - [R.drawable.thanks2]：闭眼笑 + 心形气泡（点击后）
 *
 * ★ 排版：**自适应铺满**。
 *
 * 资源在 `drawable-nodpi`，系统不会按屏幕密度做缩放换算，于是
 * `painter.intrinsicSize` 就是字面的 `768×480 px`。如果直接给 `Image`
 * 只加 `fillMaxWidth()`，Compose 会优先尊重 intrinsic 尺寸 ——
 * 在高密度屏上 768px 被当成 768 **dp** 的候选值参与测量，
 * 结果图片只占很小一块（用户反馈「看起来太小了」）。
 *
 * 这里改成**显式指定宽高比**：
 *   `fillMaxWidth()` + `aspectRatio(768f / 480f)`
 * 让宽度吃满父容器、高度按原图 8:5 推算，从而自适应铺满整行。
 * `contentScale = ContentScale.FillWidth` 保证图片内容同样按宽度铺满。
 */
@Composable
private fun ThanksIllustration() {
    var showThanks2 by remember { mutableStateOf(false) }

    // 停留 2 秒自动复位；showThanks2 变回 false 时本协程被取消，计时自然失效。
    LaunchedEffect(showThanks2) {
        if (showThanks2) {
            kotlinx.coroutines.delay(2000L)
            showThanks2 = false
        }
    }

    Image(
        painter = painterResource(
            if (showThanks2) R.drawable.thanks2 else R.drawable.thanks1
        ),
        contentDescription = null,
        // v317：新素材 800×520 = 20:13，按此比例铺满宽度。
        contentScale = ContentScale.FillWidth,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .aspectRatio(800f / 520f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                // 再次点击：已展开则立即收回；未展开则展开并交给 LaunchedEffect 计时。
                showThanks2 = !showThanks2
            }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DonateDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current

    // v523：COUI 主题用标准 Dialog 承载 + COUI 内容组件，M3E 保持原 Surface 对话框。
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        val backdrop = LocalCouiOverlayBackdrop.current
        val hasBlur = backdrop != null
        // v529：两阶段关闭，保证 COUI 官方退出动画完整播放后再移除对话框。
        val currentOnDismiss by rememberUpdatedState(onDismiss)
        var visible by remember { mutableStateOf(true) }
        fun requestDismiss() {
            if (!visible) return
            visible = false
        }
        OverlayDialog(
            show = visible,
            onDismissRequest = { requestDismiss() },
            onDismissFinished = { currentOnDismiss() },
            backgroundColor = couiDialogBackgroundColor(hasBlur),
            backgroundModifier = rememberCouiDialogBlur(backdrop),
            materialStroke = hasBlur,
            customContent = {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    io.github.suqi8.coui.kmp.basic.Text(
                        text = stringResource(R.string.donate_thanks),
                        color = COUITheme.colorScheme.labelPrimary,
                        style = COUITheme.textStyles.headlineXS,
                    )
                    Image(
                        painter = painterResource(R.drawable.donation_qr),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    val ok = GallerySaver.savePngResource(
                                        context, R.drawable.donation_qr, "CSE_donation_qr"
                                    )
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            if (ok) R.string.donate_saved else R.string.donate_save_failed
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                    )
                    io.github.suqi8.coui.kmp.basic.Text(
                        text = stringResource(R.string.donate_hint),
                        color = COUITheme.colorScheme.labelSecondary,
                        style = COUITheme.textStyles.bodyS,
                    )
                }
            },
            content = {
                DialogButtonBar(
                    negative = null,
                    positive = DialogButtonBarAction(
                        text = stringResource(R.string.ok),
                        onClick = { requestDismiss() },
                    ),
                )
            },
        )
        return
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.donate_thanks),
                    style = MaterialTheme.typography.titleMedium
                )
                Image(
                    painter = painterResource(R.drawable.donation_qr),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                val ok = GallerySaver.savePngResource(
                                    context, R.drawable.donation_qr, "CSE_donation_qr"
                                )
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        if (ok) R.string.donate_saved else R.string.donate_save_failed
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                )
                Text(
                    text = stringResource(R.string.donate_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


@Composable
private fun AboutHero(
    appName: String,
    appNameEn: String,
    subtitle: String,
    version: String,
    logoBlendBackdrop: io.github.suqi8.coui.kmp.blur.LayerBackdrop? = null,
) {
    // v531：撤销 v529 的「COUI 左对齐 displayS 大标题」排版改动 —— 关于页排版退回
    // 原 Pixel 向导风格（居中应用图标 + 标题 + 副标题 + 版本胶囊），COUI / M3E 一致。
    // v530 的 DstIn 镂空标题（导致标题完全不显示）已撤销，标题正常显示。

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ---- 应用图标：v309 起运行时莫奈取色合成（primaryContainer 背景 +
        // primary 图形，随系统动态色实时取色），替代 v297 写死的烘焙背景。
        // 桌面静态图标资源无法实时取色（其取色通道是系统主题图标的
        // monochrome 层，v309 已按规范改为纯白剪影）；应用内展示走动态分层
        // 合成，见 util/DynamicLauncherIcon.kt。用原生 ImageView 承载，
        // 避免 Compose painterResource 对 AdaptiveIconDrawable 的兼容问题
        // 导致闪退。----
        val context = LocalContext.current
        val heroIconBackup = LauncherIconController.isBackupIcon(context)
        // v527：Hero 应用图标固定直取系统莫奈（壁纸派生），不再读 MaterialTheme.colorScheme。
        // COUI 主题把 MD3 全角色交给 mapMd3RolesToCOUIColorsCommon 重建后，primary /
        // primaryContainer 可能被 COUI 单色规则钉成固定纯色 —— 这正是用户看到的
        // 「关于/首页应用图标变纯色」。这里独立用系统 seed 重算一套 SPEC_2026：
        //   · 首页 / 关于共用，深浅色跟随系统；
        //   · 与 COUI 莫奈开关解耦 —— 关掉莫奈时图标仍然随壁纸取色（用户要求）。
        val heroMonet = rememberSystemMonetColorScheme(isSystemInDarkTheme())
        val heroBgArgb = heroMonet.primaryContainer.toArgb()
        val heroGlyphArgb = heroMonet.primary.toArgb()
        // v310：不再自加圆角裁剪 —— AdaptiveIconDrawable 自己按设备
        // config_icon_mask 画掩码（与桌面启动器同源），几何与桌面逐像素对齐。
        Box(
            modifier = Modifier
                .size(88.dp),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setImageDrawable(
                            DynamicLauncherIcon.build(
                                ctx, heroIconBackup, heroBgArgb, heroGlyphArgb
                            )
                        )
                    }
                },
                update = {
                    it.setImageDrawable(
                        DynamicLauncherIcon.build(
                            it.context, heroIconBackup, heroBgArgb, heroGlyphArgb
                        )
                    )
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ---- 主标题：应用中文名 ----
        // v532：COUI 下给标题加官方 Demo 同款「Logo Blend」前景模糊 ——
        // textureBlur(contentBlendMode=DstIn) 让文字成为模糊层的 Alpha 遮罩，
        // 再用 ColorBurn/LinearLight/Lab 三条染色把采样到的 OS3 背景压成 logo 色，
        // 文字因此「可见且高饱和」（v530 只挖 DstIn、无染色 → 标题消失）。
        // M3E 主题完全不碰，保留原文字色。
        val activeBlendBackdrop = if (
            LocalAppUiStyle.current == AppUiStyle.COUI && isRuntimeShaderSupported()
        ) logoBlendBackdrop else null
        val heroTitleColor = if (activeBlendBackdrop != null) {
            Color.Black // DstIn 下 text color 仅作 alpha 遮罩；不透明即可（颜色由 blendColors 决定）
        } else if (LocalAppUiStyle.current == AppUiStyle.COUI) {
            COUITheme.colorScheme.labelPrimary
        } else {
            MaterialTheme.colorScheme.onBackground
        }
        Text(
            text = appName,
            style = MaterialTheme.typography.headlineMedium,
            color = heroTitleColor,
            textAlign = TextAlign.Center,
            modifier = if (activeBlendBackdrop != null) {
                Modifier.textureBlur(
                    backdrop = activeBlendBackdrop,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
                    blurRadius = com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiLogoBlurRadius,
                    noiseCoefficient = com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiLogoNoiseCoefficient,
                    colors = BlurDefaults.blurColors(
                        blendColors = com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.couiLogoBlendColors(),
                    ),
                    contentBlendMode = ComposeBlendMode.DstIn,
                )
            } else Modifier,
        )

        // ---- 英文缩写：紧贴主标题下方，字号小一档 ----
        if (appNameEn.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = appNameEn,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 1.5.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ---- 副标题：一句话定位（居中，允许折行） ----
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))

        // ---- 版本胶囊：版本名 + 版本 ID ----
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 14.dp, vertical = 5.dp)
        ) {
            Text(
                text = version,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

private const val AUTHOR_NAME = "云屿沫辰"
private const val COOLAPK_URL = "https://www.coolapk.com/u/39292342"
private const val TELEGRAM_URL = "https://t.me/+TZvToaS3UlBhZWUx"

// ---- 「喜欢 Material You 设计？」列表组（关于页底部） ----
//   说明行文案与组标题一样走字符串资源（需英文）；下面这些是品牌专名 / URL，不翻译。
private const val MATERIAL_YOU_ACARDIA_TITLE = "Material You For ColorOS (@Acardia)"
private const val MATERIAL_YOU_ACARDIA_URL = "https://t.me/+6AnXLj3reLI3ZWRl"
private const val MATERIAL_YOU_1DOT_TITLE = "COUI Expressive(@1Dot)"
private const val MATERIAL_YOU_1DOT_URL = "https://t.me/couiexpressive"

/** 酷安包名们：优先拉起酷安客户端打开链接，失败则回退到系统浏览器。 */
private val COOLAPK_PACKAGES = listOf(
    "com.coolapk.market",   // 酷安
    "com.coolapk.market.hd" // 酷安 HD
)

/**
 * 打开酷安链接：
 *   1. 先尝试用酷安客户端的 Scheme（coolmarket://）深链打开；
 *   2. 不行则尝试用酷安包名 + ACTION_VIEW 打开；
 *   3. 都不行则回退到系统浏览器。
 */
private fun openCoolapk(context: Context, url: String) {
    // 1) 酷安自定义 Scheme
    val schemeUrl = "coolmarket://u/39292342"
    val schemeOk = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(schemeUrl)).apply {
                setPackage(COOLAPK_PACKAGES.first())
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )
        true
    }.getOrDefault(false)
    if (schemeOk) return

    // 2) 用酷安包名直接打开 https 链接
    for (pkg in COOLAPK_PACKAGES) {
        val ok = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(pkg)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            )
            true
        }.getOrDefault(false)
        if (ok) return
    }

    // 3) 回退系统浏览器
    openUrl(context, url)
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                data = url.toUri()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )
    }
}

/**
 * v268：Android 17 的 SDK 版本号 —— 「返回指示器」入口的版本校验阈值。
 *
 * 这里**不引用** Hook 侧 `CoSSplashModule.SDK_ANDROID_17`：UI 进程不应触碰
 * Xposed 模块类（未激活时该类的静态初始化可能触发类加载异常）。
 */
private const val SDK_ANDROID_17 = 37
