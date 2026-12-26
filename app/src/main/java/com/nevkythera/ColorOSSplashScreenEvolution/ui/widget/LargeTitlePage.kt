package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiLayerBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiMaterialBackdropProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiPopupMaterialBlurProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberCouiPageBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.topBarHazeBlurStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.topBarHazeProgressive
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit.LocalPageExtraBottomPadding
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit.LocalTopBarProjectionActive
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit.LocalTopBarProjectionRegistrar
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit.LocalTopBarSuppressed
import dev.chrisbanes.haze.blur.blurEffect
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.blur.ProgressiveBlur
import io.github.suqi8.coui.kmp.blur.drawBackdrop
import io.github.suqi8.coui.kmp.blur.progressiveBlur

/**
 * 列表页骨架：**每页一条自己的大标题顶栏 + 折叠后出现的玻璃条**。
 *
 * # 三层结构（兄弟关系，绝不能互相嵌套）
 *
 * | 层 | 作用 | 关系 |
 * |---|---|---|
 * | ① 内容 Column | 采样源（COUI: `couiLayerBackdrop` / M3E: `hazeSource`） | —— |
 * | ② 玻璃条 | 模糊（COUI: `drawBackdrop` / M3E: `hazeEffect`+`blurEffect`） | ①的**兄弟**，画在①之后才能采到刚录好的内容 |
 * | ③ [AppTopBar] 大标题栏 | 纯文字 | ②的**兄弟**，画在②之后 → 标题压在磨砂之上 |
 *
 * COUI 走 coui-blur（严格复刻 ColorOS 17），M3E 走 haze（MCGA 同款逐层渐变模糊）。
 * 两者都要求采样端与内容层保持兄弟关系、且内容层先绘制。
 *
 * # 为什么不用 Scaffold
 *
 * `Scaffold` 的 `innerPadding.top` 恒等于顶栏**当前**高度、且 topBar 画在内容之后：
 * 内容永远进不到顶栏背后（没有东西可采样），外挂玻璃条也会把标题隔一层磨砂。
 * 所以这里自己来：固定顶留白 = 展开态栏高，再靠 `translationY` 补偿栏体收缩。
 *
 * # 继承自参考实现的几条修法（都是真机验证过的坑）
 *
 *  - **滚动状态一律普通 `remember`**：`rememberTopAppBarState()` / `rememberScrollState()`
 *    都是 saveable，Activity 重建（如切语言）后两份旧值异步恢复 → `collapsedFraction`
 *    与列表滚动脱钩（大标题悬在列表中段）。自建即归零，两个状态永远同源。
 *  - **内容要跟着栏体一起上移**（`translationY = heightOffset`）：否则栏体先收缩掉
 *    88dp、内容原地不动，标题走完自己那段内容才开始动 → 观感割裂。
 *  - **记录端必须订阅 `heightOffset`**（`drawWithContent` 里读一次）：栏体收缩走的是
 *    `graphicsLayer` 的零重绘通道，记录层会停在旧快照 → 玻璃条里出现**错位的模糊残影**。
 *    读取即订阅（值本身不用），让每帧重录。
 *  - **展开态零像素**：`drawWithContent` 里硬截断，`collapsedFraction == 0` 时一个像素都不画。
 *
 * # 染色的淡入时机
 *
 * 玻璃（②）的 alpha 跟随 `collapsedFraction`：展开态一个像素都不画（透出页面底色，
 * 与其它页面的大标题区一致），随栏体折叠**同步**淡入，折叠到底拉满。
 *
 * 采用与栏体折叠同步淡入的口径，而非等内容压到栏底后才淡入：后一种口径折叠到底时
 * alpha 仅 0.25、要再滚 24dp 才拉满，与 ③′ 一折叠就拉满不同步 → 分段按钮/搜索栏的
 * 模糊正常淡入，大标题栏底下这条却全透明失效。
 *
 * ③′ 不自带玻璃：整条顶栏（折叠栏体 + barArea）由 ② 一块玻璃承担，高度取
 * `expandedBarHeight + barAreaHeight`，绘制阶段用 `clipRect` 把下沿裁到「当前栏体
 * 高度 + barArea 高度」，与 ③′ 的下沿逐帧对齐。若 ② 与 ③′ 是两条各自采样的玻璃、
 * 折叠到位时首尾相接，各自乘 alpha、各自的采样边界会让接缝处出现亮度断层
 * （用户所见「顶栏模糊分层了两块」）。
 *
 * @param title 大标题文案（折叠后变成 64dp 栏里的小标题）。
 * @param bottomSpacer 底部内容留白 = 悬浮底栏高度 + 导航条 inset。
 * @param glassTintColor 玻璃条盖在模糊之上的染色（保留参数以兼容调用方；M3E 顶栏
 *   走 haze 的无 scrim 规范，不使用本染色）。
 * @param overlay 浮层（重启菜单等），画在最上层。
 * @param content 页面内容，滚动容器与上下留白由本骨架统一提供。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LargeTitlePage(
    title: String,
    bottomSpacer: Dp = 0.dp,
    glassTintColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    // Amalor 同款页面底色：surfaceContainer（比卡片的 surfaceBright 暗一阶，
    // 连续卡片才能从背景里"浮"出来。若用 background≈surface 与卡片同色阶，
    // 观感就成了"卡片和背景融为一体"）。
    pageBackgroundColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    isHomePage: Boolean = false,
    isBackAvailable: Boolean = false,
    onBackClick: () -> Unit = {},
    isRestartAvailable: Boolean = false,
    restartEnabled: Boolean = true,
    onRestartClick: () -> Unit = {},
    /** 是否在顶栏 actions 末尾显示 Hook 配置刷新状态容器；页面默认全部显示。 */
    configRefreshIndicatorEnabled: Boolean = true,
    /** 右上角「更多」图标。 */
    isMoreAvailable: Boolean = false,
    /** 「更多」下拉菜单内容（M3E 分支）。 */
    moreMenuContent: @Composable ColumnScope.() -> Unit = {},
    /** COUI 分支的「更多」菜单项（数据驱动，COUI 原生材质 popup）。 */
    moreMenuItems: List<io.github.suqi8.coui.kmp.basic.DropdownItem> = emptyList(),
    /**
     * 顶栏下沿的附加区域（**吸顶**，不随内容滚动）。
     *
     * 用于把「分段按钮 / 搜索栏」这类页面级控件并入顶栏视觉（例如作用域页）。
     *
     * 定位口径：把它放在 `collapsedBarHeight` 处，结果展开态时
     * 它压在大标题文字上（截图里「作用域」三个字被分段按钮盖住一半）。正确位置是
     * **大标题下方**：
     *   · 展开态：`expandedBarHeight`（152dp）—— 正好在大标题底下；
     *   · 折叠态：随栏体一起上移 `|heightOffset|` → 落到 `collapsedBarHeight`（64dp），
     *     即折叠后小标题底下，始终与栏体保持相对静止。
     *
     * 背景由顶栏模糊层（`LargeTitlePage` 的 COUI coui-blur / M3E haze 分支）提供，
     * alpha 跟随 `collapsedFraction` —— 展开态与其它页面一样透出底色，滚动后才出现磨砂，
     * 视觉上与「折叠后露出的玻璃条」是同一块材质的延伸。
     *
     * 该区域会被计入顶部留白：内容区的 `padding(top = expandedBarHeight + 它)`、
     * 以及内容上移的补偿量都自动扣除它的高度。
     */
    barArea: (@Composable () -> Unit)? = null,
    /**
     * 懒列表内容（[LazyColumn] 形态），与 [content] 的 verticalScroll
     * Column 路径**二选一**。
     *
     * 为什么需要它：`LazyColumn` 一旦落进 [content] 那个带 `.verticalScroll` 的
     * Column，就会被以 **Infinity 最大高度**测量并直接抛
     * `IllegalStateException` —— 作用域页「应用列表加载完、切到列表分支的瞬间
     * 崩溃」正是这个原因（几百行的列表只会在加载完成后才组合出来，所以崩在
     * 「加载完毕后」）。带几百行以上的页面一律走本参数，让 LazyColumn 自己
     * 当唯一滚动容器。
     *
     * 实现口径与 Column 路径逐条对齐，保证观感一致：
     *  - 记录端（`layerBackdrop`）/ `heightOffset` 订阅 / 玻璃条采样关系不变；
 *  - 顶部留白**不**用 `translationY` 平移整个列表（会把视口底部推出屏幕、
 *    露出底色），而是让 `contentPadding.top` 跟随 `heightOffset` 收缩 ——
 *    栏体收多少、内容跟着上移多少，视口仍铺满全屏；
 */
    lazyContent: (LazyListScope.() -> Unit)? = null,
    /** [lazyContent] 的内边距，叠在骨架统一留白之上（如列表首尾呼吸感）。 */
    lazyContentPadding: PaddingValues = PaddingValues(0.dp),
    overlay: @Composable BoxScope.() -> Unit = {},
    /**
     * 强制大标题顶栏停在**折叠态**（小标题 + 玻璃条），且不随内容滚动展开。
     *
     * 用于「检查更新」这类不需要大标题欢迎区的页面。实现上直接给两份 state
     * 注入折叠初值并禁用滚动连接；COUI 的 `displayedHeightOffset` 在
     * `followOffset` 为 NaN 时回退读 `heightOffset`，因此首帧即为折叠态，
     * 不会出现「展开 → 折叠」的入场动画。
     */
    forceCollapsed: Boolean = false,
    /**
     * 内容区**占满剩余高度且不滚动**（默认 false = 保持原 verticalScroll）。
     *
     * 用于「检查更新」这类固定排版页：整页高度确定，内部用 `weight` 分配
     * 上下留白并把底部按钮钉在最下。若仍套 [verticalScroll]，Column 会被
     * 以 Infinity 最大高度测量，`weight` 直接失效（按钮沉不到底）。
     * 仅在调用方显式开启时生效，其余页面零影响。
     */
    contentFillHeight: Boolean = false,
    /**
     * 记录端**之内**的「背景装饰」层（画在内容之前，与内容同处一个
     * `layerBackdrop` 记录子树里）。
     *
     * 用途：需要被顶栏模糊层采样掉的装饰（如关于页 Pixel 向导风格双图形）。
     * 本层随内容一起进入 `layerBackdrop` 记录端 → 顶栏玻璃条展开折叠时会把装饰也采样
     * 进模糊。
     * 性能上每帧重录整层 + 重采样模糊（首页 StatusCard 装饰曾因此掉帧），但用户明确
     * 不要求优化，故接受。
     *
     * 定位：作为记录端全屏 Box 的首子节点，落在内容之前 → 装饰在页面底色之上、卡片之下，
     * 且进入模糊采样；不裁切溢出（超出显示范围的部分正常显示）。
     *
     * 入参 [scrollState]：本页滚动状态，供装饰随列表带阻尼上移 / 淡出（如关于页双图形）。
     */
    backgroundContent: @Composable BoxScope.(scrollState: ScrollState) -> Unit = {},
    /**
     * 是否渲染顶栏玻璃条（② 采样端：模糊 + scrim 遮罩）。
     *
     * 检查更新页背景是 OS3 流光 / 双几何装饰，顶栏再叠一层模糊与染色遮罩会
     * 破坏观感 —— 该页显式传 false，顶栏只留透明栏体 + 文字/按钮。默认 true，
     * 其余页面零影响。注意：关闭的只是玻璃条本身，③ 点击拦截层与顶栏按钮的
     * 原生材质仍在，不会出现「透明栏体被误触穿透」。
     */
    topBarGlassEnabled: Boolean = true,
    /**
     * Home tab 的普通滚动容器注册表：C17 leash 关闭时要把手势转发给同一份 ScrollState，
     * 让来源卡片继续上报实时矩形。返回反注册函数；非 Home 页使用默认空实现。
     */
    scrollStateSink: (ScrollState) -> (() -> Unit)? = { null },
    /**
     * 顶栏滚动桥注册表：关闭 hit layer 需驱动页面顶栏**真实使用的** nestedScrollConnection，
     * 并读取绘制阶段的当前折叠偏移量。两个主题共用此接口（COUI 走 COUIScrollBehavior，
     * M3E 走 exitUntilCollapsedScrollBehavior），返回反注册函数；非 Home 页默认空实现。
     */
    appBarScrollSink: ((NestedScrollConnection, () -> Float) -> (() -> Unit)?)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 顶栏滚动行为按主题分流。
    //  · COUI：走 COUI ScrollBehavior，栏体在 measure 阶段读 displayedHeightOffset ——
    //    那是「略带自然的 y 拖拽跟随」的临界阻尼弹簧值。本页所有跟随位移（内容/玻璃/
    //    barArea/点击拦截层）必须读同一个值，才能与栏体逐帧同步、不脱节。
    //  · M3E ：原 M3E exitUntilCollapsedScrollBehavior，0 改动。
    // 两套 state 都用普通 remember 自建（不用 saveable），避免切语言 Activity 重建后
    // 两份旧值异步恢复、collapsedFraction 与列表滚动脱钩。
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

    // 顶栏 chrome 投影（对齐 NevaX HomeTopBarProjection）：Home pager 的每个 tab 页会注入
    // registrar，把本页真实顶栏注册给根 chrome 层；共享元素 leash 期间 base scene 里的这份
    // 被 suppressed（画成 alpha=0 的布局占位），由 chrome 层那份清晰、未下沉的投影顶替。
    // 两份读取同一组滚动 / 搜索 / backdrop 状态，落位交接在视觉上完全一致。
    // 非 Home 页面没有 registrar / 未 suppressed / 未投影，本段完全 no-op，行为不变。
    val topBarSuppressed = LocalTopBarSuppressed.current
    val chromeTopBarRegistrar = LocalTopBarProjectionRegistrar.current
    // 未显式传 bottomSpacer 的页面读取根 chrome 层注入的留白；显式传值仍优先。
    val effectiveBottomSpacer = if (bottomSpacer == 0.dp) {
        LocalPageExtraBottomPadding.current
    } else {
        bottomSpacer
    }

    // 折叠/展开高度按主题 token 算（都含 statusBar），在 state 创建之前算好，
    // 便于给强制折叠页注入折叠初值；COUI 的 displayedHeightOffset 在 followOffset
    // 为 NaN 时回退读 heightOffset，首帧即为折叠态，不需要弹簧过渡。
    val density = LocalDensity.current
    val statusBarPx = WindowInsets.statusBars.getTop(density)
    val collapsedBarHeight = with(density) {
        val base = if (isCoui)
            io.github.suqi8.coui.kmp.basic.TopAppBarDefaults.CollapsedHeight
        else
            TopAppBarDefaults.LargeAppBarCollapsedHeight
        (base.toPx() + statusBarPx).toDp()
    }
    val expandedBarHeight = with(density) {
        val base = if (isCoui)
            io.github.suqi8.coui.kmp.basic.TopAppBarDefaults.ExpandedHeight
        else
            TopAppBarDefaults.LargeAppBarExpandedHeight
        (base.toPx() + statusBarPx).toDp()
    }
    // heightOffset 为负值：折叠量 = -(展开高 - 折叠高)。
    val collapsedOffsetPx = with(density) { (collapsedBarHeight - expandedBarHeight).toPx() }
    val initialHeightOffset = if (forceCollapsed) collapsedOffsetPx else 0f
    val initialHeightOffsetLimit = if (forceCollapsed) collapsedOffsetPx else 0f

    val couiBarState = remember(forceCollapsed) {
        io.github.suqi8.coui.kmp.basic.TopAppBarState(
            initialHeightOffsetLimit, initialHeightOffset, 0f
        )
    }
    // 两个 ScrollBehavior 必须跨重组稳定 —— 勾选应用更新 config 会触发 ScopePage 整页重组。
    // 若 behavior 随重组新建：COUI 侧 COUIScrollBehavior 的默认参数 `canScroll={true}`
    // 每次都是新 lambda，令其工厂内 remember(state, canScroll, …) 失配而返回新对象；新
    // behavior 的内部 follower 协程取消 → followOffset 置 NaN → displayedHeightOffset 从
    // 弹簧值跳回裸 heightOffset → 顶栏模糊 alpha / 内容 contentPadding 瞬间抖动（用户所见
    // 「apptopbar 被强制改变、模糊丢失、滚动容器抽搐」）。保持 canScroll lambda 跨重组稳定
    // 即可：COUIScrollBehavior / M3E 的 exitUntilCollapsedScrollBehavior 本身都是
    // @Composable，内部已 remember(state, canScroll, …)，不能再用外层 remember{} 包裹调用
    // （非 Composable 上下文会编译失败）。只要 state 与 canScroll 都稳定，behavior 实例就
    // 不随重组变化。
    val couiCanScroll: () -> Boolean = remember(forceCollapsed) { { !forceCollapsed } }
    val couiScrollBehavior = COUIScrollBehavior(state = couiBarState, canScroll = couiCanScroll)
    val m3eBarState = remember(forceCollapsed) {
        TopAppBarState(initialHeightOffsetLimit, initialHeightOffset, 0f)
    }
    // M3E 的 exitUntilCollapsedScrollBehavior 内部按 remember(state, canScroll, ...)
    // 缓存实例；默认 canScroll = { true } 每次重组都是新 lambda，会导致 behavior 与
    // nestedScrollConnection 每帧重建，进而让 DisposableEffect 反复反注册/重注册
    // 顶栏滚动桥（打开界面时的「状态被强制刷新」）。与 COUI 同口径传稳定 lambda。
    val m3eCanScroll: () -> Boolean = remember(forceCollapsed) { { !forceCollapsed } }
    val m3eScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        state = m3eBarState,
        canScroll = m3eCanScroll,
    )

    // 强制折叠页彻底断开滚动连接。M3E 的 exitUntilCollapsedScrollBehavior
    // 没有 canScroll 参数，只能用空连接；COUI 侧 canScroll 已为 false，双保险。
    val noOpScrollConnection = remember { object : NestedScrollConnection {} }
    val scrollConnection = if (forceCollapsed) noOpScrollConnection
                           else if (isCoui) couiScrollBehavior.nestedScrollConnection
                           else m3eScrollBehavior.nestedScrollConnection
    // 统一的滚动连接与位移源：COUI 读弹簧跟随值 displayedHeightOffset，M3E 读 heightOffset。
    // 强制折叠时直接返回常量折叠量，绕开 COUI 弹簧，保证几何首帧即折叠。
    val barOffset: () -> Float = if (forceCollapsed) { { collapsedOffsetPx } }
                                 else if (isCoui) { { couiBarState.displayedHeightOffset } }
                                 else { { m3eBarState.heightOffset } }

    // 把当前主题真实使用的顶栏滚动连接 + 绘制偏移量交给 Home tab：
    // 关闭 hit layer 是 base scene 的兄弟覆盖层，手势不会经过本页的 nestedScroll 链，
    // 必须显式驱动同一份 connection，COUI / M3E 的顶栏才会在返回期间随滚动折叠/展开。
    // barOffset 是每次组合新建的 lambda，用 rememberUpdatedState 包一层保持稳定身份，
    // 避免 DisposableEffect 每帧反注册/重注册；onDispose 真正注销，防止切页后残留旧状态。
    val currentBarOffset by rememberUpdatedState(barOffset)
    val stableBarOffset: () -> Float = remember { { currentBarOffset() } }
    DisposableEffect(scrollConnection, stableBarOffset, appBarScrollSink) {
        val unregister = appBarScrollSink?.invoke(scrollConnection, stableBarOffset)
        onDispose { unregister?.invoke() }
    }

    // 容器滚动 → 悬浮底栏显隐。只观察、不消费（返回 Offset.Zero），与顶栏的
    // scrollConnection 并存；上报增量交给 NavBarAutoHideState 判定方向。
    // 用 lambda 键 remember，保证切页重建后仍指向同一个上报器（未接入时为默认空实现）。
    val navBarScrollReporter = LocalNavBarScrollReporter.current
    val navBarObserveConnection = remember(navBarScrollReporter) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && consumed.y != 0f) {
                    navBarScrollReporter(consumed.y)
                }
                return Offset.Zero
            }
        }
    }

    val scrollState = remember { ScrollState(0) }
    // 注册本页滚动状态给 C17 关闭 hit layer（对齐 NevaX rememberHomeScrollSink）。
    DisposableEffect(scrollState, scrollStateSink) {
        val unregister = scrollStateSink(scrollState)
        onDispose { unregister?.invoke() }
    }

    // density / statusBarPx / 折叠展开高度已在 state 创建前算好。

    // barArea（顶栏下沿附加区）实测高度 —— 顶部留白、玻璃条高度、
    // 内容上移补偿都要把它算进去，否则内容会被它盖住。
    var barAreaHeightPx by remember { mutableStateOf(0f) }
    val barAreaHeight = with(density) { barAreaHeightPx.toDp() }

    // ★ COUI 主题自己的 backdrop：本页内容层是记录端、本页玻璃条是采样端，两者平级。
    //   垫底色用页面底色 —— 静止时玻璃条背后本来就空无一物，采样结果 = 底色。
    // COUI 主题用 coui-blur（COUI 内部方案）记录内容，顶栏玻璃条也用 coui-blur 采样。
    // M3E 顶栏走 haze（下方 hazeState），无需 COUI backdrop。
    val couiTopBackdrop = rememberCouiPageBackdrop(pageBackgroundColor)

    // M3E 顶栏玻璃走 haze（MCGA 同款逐层渐变模糊）。
    //   ① 内容层标 hazeSource、② 折叠玻璃条是单个 hazeEffect { blurEffect { style + progressive } }，
    //   共享同一 HazeState（haze 无「记录端/采样端必须兄弟」的 SIGSEGV 铁律，但仍保持兄弟结构）。
    //   底色用页面背景色（非偏灰容器色）：haze 把它画进模糊 layer 最底层，progressive 只调模糊半径
    //   不改底色 alpha，若底色偏灰，折叠后渐变透明处会露一层灰色遮罩。
    //   COUI 分支不走这里（继续用 coui-blur 严格复刻 ColorOS 17）。
    //   ★ 保持默认定位策略（不要改 Screen）：chrome 投影与 base scene 两层在回退期间都被
    //     同步 scale 0.9→1，Screen 策略会把「采样区偏移」按屏幕坐标算出来再画进已缩放的
    //     层里，缩放系数被二次应用 → 顶栏玻璃采样错位/闪烁。
    val hazeState = rememberHazeState()
    // blurEffect 配置 lambda 非 composable，style / progressive 必须在组合作用域先算好。
    val hazeBlurStyle = topBarHazeBlurStyle(containerColor = pageBackgroundColor)
    val hazeProgressive = topBarHazeProgressive()
    // COUI 主题下把 COUI backdrop 作为 provider 注入，使顶栏按钮 / barArea 里的
    // 原生 SegmentButton / SearchBar / 菜单等拿到 ColorOS 17 材质（采样端均为记录端兄弟）。
    // chrome 层不做整体像素模糊，也不在采样端叠加下沉半径 —— 把 30px 磨砂拉到 100px 级
    // 会把顶栏玻璃平均成灰白底色；顶栏材质保持 COUI 原生规格，下沉模糊/压暗由 base scene
    // 与根层 scrim 承担。
    val couiMaterialBackdrop = remember(couiTopBackdrop) {
        couiMaterialBackdropProvider(couiTopBackdrop)
    }
    val couiPopupBlur = remember(couiTopBackdrop) { couiPopupMaterialBlurProvider(couiTopBackdrop) }

    // provider 包裹整个页面：记录端 Box 内的页面内容（Card/Switch 等）不读 backdrop，
    // 不受影响；顶栏按钮 / barArea / overlay 里的 COUI 原生控件读到 provider 获得材质。
    CompositionLocalProvider(
        LocalMaterialBackdrop provides (if (isCoui) couiMaterialBackdrop else null),
        LocalPopupMaterialBlur provides (if (isCoui) couiPopupBlur else null),
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBackgroundColor)
            .nestedScroll(scrollConnection)
            .nestedScroll(navBarObserveConnection)
    ) {
        // 〇 记录端全屏层：将「背景装饰」与「内容」一同包进模糊采样源，
        //    使装饰进入记录端、被顶栏模糊层采样（而非放在记录层之外的兄弟层）。
        //    backgroundContent 在内容之前绘制 → 落在卡片之下、模糊采样之内。
        Box(
            modifier = Modifier
                .fillMaxSize()
                // COUI 主题用 coui-blur 记录端（供 COUI 顶栏/控件材质采样）。
                // M3E 标为 hazeSource（haze 采样源），不用 COUI 的 couiLayerBackdrop。
                .then(
                    if (isCoui) Modifier.couiLayerBackdrop(couiTopBackdrop)
                    else Modifier.hazeSource(hazeState)
                )
                // 记录端订阅 heightOffset（读取即订阅）：栏体收缩时整层（含装饰与内容）
                // 每帧重录，玻璃条才不会重放旧快照、出现错位模糊残影。
                .drawWithContent {
                    @Suppress("UNUSED_EXPRESSION")
                    barOffset()
                    drawContent()
                }
        ) {
            // 背景装饰层（从根 Box 兄弟层移入记录端 → 被模糊）。
            backgroundContent(scrollState)

            // ① 内容
            if (lazyContent != null) {
                // 懒列表路径（详见 [lazyContent] 的 KDoc）。
                //   · 顶部留白用 contentPadding 而非 translationY：栏体收缩时
                //     padding 同步收缩，内容跟着栏体上移，视口仍铺满全屏；
                //   · 顶栏折叠连接挂在根 Box 上，列表滚动沿嵌套滚动链自然上报。
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = expandedBarHeight + barAreaHeight +
                            with(density) { barOffset().toDp() } +
                            lazyContentPadding.calculateTopPadding(),
                        bottom = 16.dp + effectiveBottomSpacer +
                            lazyContentPadding.calculateBottomPadding()
                    )
                ) {
                    lazyContent()
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // 固定高度排版页（检查更新）不套滚动容器 ——
                        // verticalScroll 以 Infinity 测高会让内部 weight 失效。
                        .then(if (contentFillHeight) Modifier else Modifier.verticalScroll(scrollState))
                        .padding(top = expandedBarHeight + barAreaHeight, bottom = 16.dp + effectiveBottomSpacer)
                        // ★ 内容跟栏体一起上移：栏体收缩量就是 heightOffset。
                        .graphicsLayer { translationY = barOffset() }
                ) {
                    content()
                }
            }
        }

        // ② 采样端：折叠后露出的那条玻璃。必须是 ① 的兄弟、且排在 ① 之后。
        //
        // **整块玻璃** —— 与 barArea 的磨砂底合并为一个显示控件。
        //   用户反馈「顶栏模糊分层了两块」：的做法是两条玻璃各管一段
        //   （栏体 / barArea），折叠到位时首尾相接。但两条玻璃**各自采样、各自乘
        //   alpha**，接缝处的采样边界与 alpha 叠加必然出现亮度断层，肉眼就是两块。
        //
        //   现在只留一条：
        //     · Box 高度取最大展开量（expandedBarHeight + barAreaHeight）；
        //     · 绘制阶段用 clipRect 把下沿裁到「当前栏体高度 + barArea 高度」——
        //       而 barArea 的上沿正是 `expandedBarHeight + heightOffset`，
        //       所以任何一帧玻璃下沿都与 barArea 下沿**严丝合缝**；
        //     · 这样既不会像 那样中途多出一条磨砂挂在内容上，
        //       也不会出现两块玻璃的接缝断层。
        //
        //   没有 barArea 时高度仍是 collapsedBarHeight、不裁剪 —— 与旧行为完全一致。
        //
        // 沿用：alpha 口径 = collapsedFraction，展开态一个像素都不画。
        //
        // /**渐变模糊实现分流** ——
        //   · M3E：走 haze 逐层渐变模糊（hazeEffect + blurEffect(progressive)），内层空 Box；
        //   · COUI：改用组件库内置的 `TopAppBarGlow`（coui-blur「凝光」）——它本身就是
        //     一块 progressive gradient blur + 竖向渐变 sheet + 滚动淡入的完整实现，
        //     自带 `alpha = min(1, scrollOffset/30dp)`。这里作为 ② Box 的子节点绘制，
        //     `matchParentSize` 铺满与 ② 同样的高度，clipRect 依旧裁下沿与 barArea 对齐。
        // ===== 顶栏视觉打包为可复用 lambda（对齐 NevaX CouiPageTopBar 的 realBar 注册机制）=====
        // base scene 正常绘制一份；Home pager 页同时把这份 lambda 注册到根 chrome 层，
        // leash 期间由 chrome 层投影同一份（清晰、未随 base scene 下沉），base scene 这份
        // 画成 alpha=0 的布局占位。两份读取同一组滚动/折叠状态，落位交接无缝。
        // 非 Home 页无 registrar / 未 suppressed / 未投影，本段零影响。
        val realTopBar: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(
                    if (barArea != null) expandedBarHeight + barAreaHeight
                    else collapsedBarHeight
                )
                // alpha 必须排在模糊**之前**（链更外层）才能罩住模糊与染色。
                // M3E 沿用 collapsedFraction；COUI 的淡入交给 TopAppBarGlow 自己
                // 按滚动距离控制（这里保持 1f，避免两层 alpha 相乘导致淡入延迟）。
                .drawWithContent {
                    // COUI 用 |heightOffset| 判定（与渐变模糊 alpha 同口径），
                    // 避免折叠度尚未变化时挡住刚滚出来的渐变模糊；M3E 沿用 collapsedFraction。
                    val contentVisible = if (isCoui) {
                        kotlin.math.abs(barOffset()) > 0f
                    } else {
                        m3eBarState.collapsedFraction > 0f
                    }
                    if (contentVisible) {
                        if (barArea != null) {
                            // size.height = expandedBarHeight + barAreaHeight（px）；
                            // heightOffset ≤ 0 为栏体收缩量 → 下沿 = 当前栏体 + barArea。
                            // 读 State 只发生在绘制阶段，不会触发重组。
                            val bottom = (size.height + barOffset())
                                .coerceIn(0f, size.height)
                            // clipRect 的 lambda 接收者是普通 DrawScope，
                            // `drawContent()` 必须用外层 ContentDrawScope 显式调用。
                            clipRect(0f, 0f, size.width, bottom) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            drawContent()
                        }
                    }
                }
                .graphicsLayer {
                    alpha = if (isCoui) {
                        1f // COUI：TopAppBarGlow 自带滚动淡入，这里不叠加
                    } else {
                        m3eBarState.collapsedFraction.coerceIn(0f, 1f)
                    }
                }
                // 模糊本体不挂在这个「展开高度」的外层 Box 上 —— progressive 渐变会
                //   被拉长到整条展开高度，折叠态只露顶部全糊段。改由下方 M3E 独立内层 Box
                //   （固定折叠栏高）承载 hazeEffect，渐变压缩在折叠高度内才是真「上糊下淡」。
                //   topBarGlassEnabled=false 时内层不绘制；COUI 模糊由内层
                //   TopAppBarGlow/drawBackdrop 绘制，两者都不在这里挂 Modifier。
        ) {
            if (isCoui) {
                if (couiTopBackdrop != null) {
                    // 应用列表顶栏用 COUI 组件库的**逐层模糊**（progressiveTextureBlur），
                    // 与 ONextBox 同款：顶部 30px 半径 → 下沿 0，curve=3；渐变 tint 画在模糊之上。
                    // 渐变模糊淡入口径取 COUI 官方 TopAppBarGlow / ONextBox chromeBlurAlpha 同款 ——
                    // alpha = |heightOffset| / 30dp，滚动 30dp 即全显。若用 collapsedFraction，
                    // 要滚满整个折叠距离 ~88dp 才全显，应用列表展开态几乎看不到渐变模糊。
                    // tint 须画在模糊之上：若用 drawBehind 会被模糊盖住，观感就成了均匀磨砂，
                    // 而非「COUI 逐层模糊」。
                    val blurThresholdPx = 30f * density.density
                    // 投影态强制磨砂拉满（对齐 NevaX glowScrollPx=10000）：chrome 层那份顶栏
                    // 不随列表滚动淡入，整段动画保持稳定磨砂底，避免「渐显遮罩 / 落位跳变」。
                    // 在顶栏 lambda 内部读取投影态：chrome 层投影时外层 provides true
                    // → 磨砂拉满且稳定；base scene 正常绘制时读到 false → 随滚动淡入。
                    // 两份读同一组 state，落位交接无缝。
                    val glowAlpha = if (LocalTopBarProjectionActive.current) {
                        1f
                    } else {
                        (kotlin.math.abs(barOffset()) / blurThresholdPx).coerceIn(0f, 1f)
                    }
                    // 模糊盒高度 = 当前栏体高度，与 ② 的 clipRect 下沿同值。
                    // 在 composition 用与 glowAlpha 同一个 barOffset() 值计算，保证 alpha 与几何同帧。
                    val glowBarHeight = if (barArea != null) {
                        (expandedBarHeight + barAreaHeight + with(density) { barOffset().toDp() })
                            .coerceIn(
                                collapsedBarHeight + barAreaHeight,
                                expandedBarHeight + barAreaHeight,
                            )
                    } else {
                        collapsedBarHeight
                    }
                    // 渐变参数固定为 COUI 原生 TopAppBarGlowDefaults.Gradient
                    // （90° / 0→1 / curve=3）。提到条件块之外，避免 glowAlpha 在 0 与 >0
                    // 之间切换时条件 remember 造成 composition slot 错位。
                    val glowGradient = remember {
                        ProgressiveBlur(
                            angle = 90f,
                            startFraction = 0f,
                            endFraction = 1f,
                            curve = 3f,
                        )
                    }
                    if (topBarGlassEnabled && glowAlpha > 0f) {
                        // 检查更新页关闭玻璃时，整块 COUI 模糊 + scrim 不绘制。
                        // scrim 只在「应用列表这种特殊 topappbar」移除 —— 判定依据
                        // 是 barArea != null（各作用域页传 barArea）。首页/设置/关于这类
                        // 正常 topappbar 仍叠加 scrim，保证折叠后标题可读。
                        val showScrim = barArea == null
                        val couiScrimBase = io.github.suqi8.coui.kmp.theme.COUITheme
                            .colorScheme.backgroundWithCard
                        val isDarkCoui = io.github.suqi8.coui.kmp.theme.COUITheme
                            .colorScheme.isDark
                        val tintBrush = remember(couiScrimBase, isDarkCoui) {
                            if (isDarkCoui) {
                                Brush.verticalGradient(
                                    0f to couiScrimBase.copy(alpha = 0.26f),
                                    1f to couiScrimBase.copy(alpha = 0f),
                                )
                            } else {
                                Brush.verticalGradient(
                                    0f to couiScrimBase.copy(alpha = 0.72f),
                                    0.6f to couiScrimBase.copy(alpha = 0.5f),
                                    1f to couiScrimBase.copy(alpha = 0f),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                // 修「应用列表特殊顶栏的硬切模糊」。
                                // ProgressiveBlur 的 clear end（radius→0 的柔和收口）落在模糊盒的
                                // 物理底边。若盒子 fillMaxSize = 展开态最大高度 expanded+barArea，
                                // 而 ② 的 clipRect 下沿 = size.height + barOffset()（折叠时上移到
                                // collapsed+barArea）—— clear end 被整段裁掉，切割处 radius 仍 > 0，
                                // 肉眼就是「一大块硬切模糊」。
                                // 盒高取 glowBarHeight（= 当前栏体高 = expanded+barArea+barOffset，
                                // clamp 到 [collapsed+barArea, expanded+barArea]），与 ② 的 clipRect
                                // 下沿 size.height+barOffset() 同一个值 —— 渐变收口正好落在裁剪线上，
                                // 既不被裁、也不露出「模糊条偏矮」的断层。barArea == null 的普通页面
                                // ② 恒为 collapsedBarHeight、不裁剪，glowBarHeight 即等于它，行为不变。
                                .height(glowBarHeight)
                                .graphicsLayer { alpha = glowAlpha }
                                // 分层修复：不用 progressiveTextureBlur —— 它把 gradient 同时作为
                                // drawBackdrop 的 progressiveGradient 传入，触发三级降采样 level-stack
                                // （sigma 系数 1/0.4/0.13）cross-fade；低半径区权重切换时露出一条条
                                // 离散层级带，即用户所见「渐变模糊边缘分层」。
                                // 这里用 drawBackdrop + effects 内 progressiveBlur，且不传
                                // progressiveGradient → progressiveCompositeActive=false →
                                // 走单 shader 的连续 variable-radius 渐变，半径沿轴连续 ramp，
                                // 没有层级 cross-fade，自然不会分层。
                                // 半径口径：progressiveBlur 的 radius 是 raw px，原生
                                // createGradientBlurEffect(30,0,true,3) 的 30px 直接传入。
                                .drawBackdrop(
                                    backdrop = couiTopBackdrop,
                                    shape = { RectangleShape },
                                    effects = {
                                        // COUI 逐层模糊（顶部 30px → 下沿 0）是顶栏玻璃本体的采样端。
                                        // 保持原生 30px 半径：叠加下沉半径会把有限内容糊成均匀底色、
                                        // 配合渐变 tint 后表现为「发灰 / 材质丢失」。
                                        progressiveBlur(
                                            radiusX = 30f,
                                            radiusY = 30f,
                                            gradient = glowGradient,
                                        )
                                    },
                                )
                                // 应用列表特殊顶栏不画 scrim；正常顶栏叠加 COUI 渐变 scrim。
                                .drawWithContent {
                                    drawContent()
                                    if (showScrim) drawRect(brush = tintBrush)
                                }
                        )
                    }
                } else if (topBarGlassEnabled) {
                    // 设备不支持 runtime shader：实色兜底，保证标题可读。
                    // 关闭玻璃时连兜底实色也不画，顶栏彻底透明。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(pageBackgroundColor)
                    )
                }
            } else if (topBarGlassEnabled) {
                // M3E 逐层渐变模糊（MCGA 同款，经 Nevelvlek 验证）。
                //   单层 hazeEffect 就把模糊从顶部（强度 1，全糊）渐变到底部（强度 0，透出
                //   清晰内容），真机「上糊下淡」——不是整条均匀磨砂，也不是
                //   6 段独立 effect 叠加的全模糊。
                //   ★ 关键：这个内层 Box 的高度固定为**折叠栏高**（glassBarHeight），
                //     而不是外层 ② 的展开高度——progressive 的 1→0 必须压缩在折叠高度内，
                //     折叠态露出的才是完整一段渐变；若挂在外层展开高度的 Box 上，渐变被拉长，
                //     折叠态只露顶部全糊段，观感就是「降级的不透明度渐变模糊」。
                //   barArea 存在时高度 = 折叠栏高 + barArea 高，与 ② 的 clipRect 下沿同值。
                val glassBarHeight = if (barArea != null) {
                    collapsedBarHeight + barAreaHeight
                } else {
                    collapsedBarHeight
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(glassBarHeight)
                        .hazeEffect(state = hazeState) {
                            blurEffect {
                                style = hazeBlurStyle
                                progressive = hazeProgressive
                            }
                        }
                )
            }
        }

        // ③ 透明点击拦截层：覆盖当前顶栏（含 barArea）实际占用的区域，
        // 仅消费「点按」，不消费拖拽/滚动 —— 既防止透过全透明顶栏误触下方卡片，
        // 又不阻断从顶栏区发起的滚动（拖拽会下传到内容层触发栏体折叠）。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(
                    (expandedBarHeight + barAreaHeight
                        + with(density) { barOffset().toDp() })
                        .coerceIn(
                            collapsedBarHeight + barAreaHeight,
                            expandedBarHeight + barAreaHeight
                        )
                )
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { /* 仅消费点按，阻止穿透到下方卡片 */ })
                }
        )

        // ③ 大标题栏：栏体全透明，底色由 ② 负责（必须 fillMaxWidth，否则会 wrap content）。
        AppTopBar(
            title = title,
            scrollBehavior = m3eScrollBehavior,
            couiScrollBehavior = couiScrollBehavior,
            modifier = Modifier.fillMaxWidth(),
            isHomePage = isHomePage,
            isBackAvailable = isBackAvailable,
            onBackClick = onBackClick,
            isRestartAvailable = isRestartAvailable,
            restartEnabled = restartEnabled,
            onRestartClick = onRestartClick,
            configRefreshIndicatorEnabled = configRefreshIndicatorEnabled,
            isMoreAvailable = isMoreAvailable,
            // M3E 强制折叠页直接渲染 64dp 小标题栏，避免 LargeTopAppBar 的
            // heightOffsetLimit 反推把标题停在半折叠位置。COUI 分支忽略。
            forceCollapsed = forceCollapsed,
            moreMenuContent = moreMenuContent,
            moreMenuItems = moreMenuItems
        )

        // ③′ 顶栏下沿附加区（吸顶，随栏体收缩一起上移）。
        //
        // 位置：`expandedBarHeight` + `heightOffset`
        //   · 展开态 heightOffset=0 → 落在大标题正下方（152dp 处）；
        //   · 折叠态 heightOffset=−(展开−折叠) → 落到折叠栏正下方（64dp 处）。
        // 写成 `padding(top = collapsedBarHeight)`，展开态就固定停在 64dp，
        // 正好压在大标题文字上 —— 这就是截图里「作用域」被盖住一半的原因。
        //
        // 背景：**不自带玻璃** —— 整条顶栏（栏体 + 本区）的磨砂由 ②
        // 那一块统一提供，本区只是叠在它上面。若这里再铺一块自己的玻璃与 ② 首尾相接，
        // 两条各自采样的玻璃接缝处就会出现用户所见「顶栏模糊分层了两块」。
        if (barArea != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = expandedBarHeight)
                    .graphicsLayer {
                        // 与栏体保持相对静止：栏体收缩多少，它也上移多少。
                        translationY = barOffset()
                    }
                    // ★ onSizeChanged 必须在 padding **之后**（链的内层）：
                    //   Compose 里链上越靠外的节点看到的尺寸越大，放在 padding
                    //   前面会把 expandedBarHeight（152dp）一起算进来，
                    //   barAreaHeight 直接翻倍 → 内容区顶部留白爆掉。
                    .onSizeChanged { barAreaHeightPx = it.height.toFloat() }
            ) {
                barArea()
            }
        }

        } // realTopBar lambda 结束

        // ===== 顶栏落位：base scene 与 chrome 投影二选一 =====
        // Home pager 页通过 LocalTopBarProjectionRegistrar 把这份顶栏 lambda 注册给根
        // chrome 层；leash 期间 base scene 画 alpha=0 的布局占位（保留测量高度、内容 padding
        // 不跳），由 chrome 层那份清晰、未下沉的投影顶替。非 Home 页无 registrar / 未 suppressed
        // → 正常绘制，行为与改造前完全一致。
        chromeTopBarRegistrar?.invoke(realTopBar)
        if (topBarSuppressed) {
            // leash 期间 base scene 只留一个同高的空白占位，**不再渲染第二份顶栏**。
            // 口径变更原因：不能只靠 alpha(0)。M3E 顶栏导航位是 AndroidView（应用图标），
            // 嵌入 View 不参与 Compose 的 alpha / graphicsLayer —— alpha=0 仍会把第二份图标
            // 画到屏幕上（叠在 chrome 层投影上 = 双图标、且不随顶栏折叠一起动）。
            // 顺带也消灭了第二份 COUI drawBackdrop / M3E hazeEffect 采样端，
            // 避免同一个 backdrop / hazeState 被两份离屏 RenderEffect 重复采样。
            // chrome 投影那份会照常测量 barAreaHeight 并固定 heightOffsetLimit。
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(
                        if (barArea != null) expandedBarHeight + barAreaHeight
                        else collapsedBarHeight
                    )
            )
        } else {
            realTopBar()
        }

        // overlay 浮层（重启菜单等）不参与 chrome 投影，始终留在 base scene 正常绘制。
        overlay()
    }
    }
}
