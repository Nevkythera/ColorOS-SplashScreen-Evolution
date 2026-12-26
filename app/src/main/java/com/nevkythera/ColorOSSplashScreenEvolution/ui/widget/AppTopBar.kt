package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberSystemMonetColorScheme
import io.github.suqi8.coui.kmp.basic.DropdownEntry
import io.github.suqi8.coui.kmp.basic.DropdownDefaults
import io.github.suqi8.coui.kmp.basic.MarqueeText
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.preciseClickAnchor
import io.github.suqi8.coui.kmp.basic.rememberPreciseClickState
import io.github.suqi8.coui.kmp.popup.OverlayDropdownPopup
import io.github.suqi8.coui.kmp.theme.COUITheme
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.roundToInt
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.util.DynamicLauncherIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LauncherIconController

/**
 * 顶栏按钮「独占触摸」开关 —— 由按钮在按下/抬起时写入，由外层
 * HorizontalPager 读取并临时关闭 `userScrollEnabled`。
 *
 * 为什么不消费整串事件：COUI 的 `CouiIconButton.materialPanel`
 * 内部 `couiTouchMotion` 在 `PointerEventPass.Final` 判定
 * `positionChangedIgnoreConsumed() && isConsumed` → ACTION_CANCEL，直接掐断
 * COUIMaterialEffect 的按压缩放 / 橡皮筋拖拽跟随 / 面积守恒形变。所以事件
 * **不能**被消费；正确做法是让父级 pager 在按钮按下期间主动放弃滚动，
 * 事件仍完整送达按钮，形变与点击都由 COUI / IconButton 原生处理。
 *
 * 默认值 `false`（无 pager 的场景，如作用域页/平板页），
 * 按钮仍可照常用，不会因缺少 Provider 崩溃。
 */
val LocalTopBarTouchCaptured = compositionLocalOf<MutableState<Boolean>> {
    mutableStateOf(false)
}

/**
 * 监听本按钮的按下串，按下时置位 [LocalTopBarTouchCaptured]、抬起/取消时复位。
 * 全程**不消费任何事件**，只读写开关状态 —— 保住 COUI 按钮的完整拖拽形变。
 */
internal fun Modifier.captureTopBarTouch(captured: MutableState<Boolean>): Modifier =
    pointerInput(captured) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val pointerId = down.id
            captured.value = true
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) break
                }
            } finally {
                captured.value = false
            }
        }
    }

/**
 * 顶栏图标按钮按主题分流。
 *
 * - M3E：官方 [IconButton]（无底色，保持原样）；
 * - COUI：COUI `IconButton`（自带 ColorOS 17 圆形材质底 + 按压反馈）。
 */
@Composable
private fun ThemedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    // 不消费触摸事件（会掐断 COUI 的拖拽形变）；按下期间通知外层
    // pager 临时关闭用户滚动，事件本身完整送达按钮 —— 形变、点击、precise click 全保留。
    val captured = LocalTopBarTouchCaptured.current
    val guarded = modifier.captureTopBarTouch(captured)
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // COUI 顶栏按钮：ColorOS 17 是 40dp 圆形材质底（对齐 ONextBox
        // ColorOsTopBarButton 的 40dp），间距由外层 actions Row 的 spacedBy 控制。
        CouiIconButton(
            onClick = onClick,
            modifier = guarded.size(40.dp),
            enabled = enabled,
        ) {
            content()
        }
    } else {
        IconButton(onClick = onClick, modifier = guarded, enabled = enabled) {
            content()
        }
    }
}

/**
 * 大标题顶栏 —— 外观是官方的 [LargeTopAppBar]，但标题动画换成了
 * **单一标题连续平移 + 缩放**（框架默认是「大/小两个标题交叉淡入」）。
 *
 * # 三条必须守住的约束
 *
 *  1. **栏体恒全透明**：`containerColor` / `scrolledContainerColor` 都为透明 ——
 *     展开态大标题区不得有任何底色（iOS 同款），滚动后浮现的磨砂由兄弟节点
 *     （[LargeTitlePage] 的玻璃条）负责。
 *  2. **`modifier` 不能直接传给 [LargeTopAppBar]**：框架会把调用方的 modifier
 *     并进那条带整栏垂直 `draggable` 的链（与 nestedScroll 抢手势，大标题行不渲染）。
 *     所以外面先包一层 `Box(modifier)`。
 *  3. **本组件不带任何模糊**：采样端若挂在这里、而记录端在祖先节点，就是
 *     GraphicsLayer 自引用 → RenderThread SIGSEGV。磨砂由 [LargeTitlePage] 的
 *     兄弟节点承包。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    /** M3E 分支的滚动行为（COUI 分支忽略）。 */
    scrollBehavior: TopAppBarScrollBehavior,
    /** COUI 分支的滚动行为（M3E 分支忽略），内部读 displayedHeightOffset 弹簧跟随。 */
    couiScrollBehavior: io.github.suqi8.coui.kmp.basic.ScrollBehavior,
    modifier: Modifier = Modifier,
    isHomePage: Boolean = false,
    isBackAvailable: Boolean = false,
    onBackClick: () -> Unit = {},
    isRestartAvailable: Boolean = false,
    restartEnabled: Boolean = true,
    onRestartClick: () -> Unit = {},
    /** 是否在 actions 末尾显示 Hook 配置刷新状态容器；顶栏默认全部显示。 */
    configRefreshIndicatorEnabled: Boolean = true,
    /** 右上角「更多」图标（替代部分页面的重启按钮位）。 */
    isMoreAvailable: Boolean = false,
    /**
     * M3E 分支强制按折叠态的小标题栏渲染。
     *
     * 检查更新页不需要大标题欢迎区，强制折叠时直接渲染普通 TopAppBar：
     * 几何与 [LargeTitlePage] 的 collapsedBarHeight 完全一致，也不经过
     * LargeTopAppBar 的高度反推链（该链在 measure 阶段反推 heightOffsetLimit、
     * 标题 override 又读 collapsedFraction，会使标题停在半折叠位置）；
     * COUI 分支忽略此参数。
     */
    forceCollapsed: Boolean = false,
    /** 「更多」下拉菜单内容（M3E 分支：[androidx.compose.material3.DropdownMenuItem] 等）。 */
    moreMenuContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
    /** COUI 分支的「更多」菜单项（数据驱动，COUI 原生行渲染 + 材质 popup）。 */
    moreMenuItems: List<io.github.suqi8.coui.kmp.basic.DropdownItem> = emptyList(),
) {
    // ★ 约束 2：modifier 退到外层包裹。
    Box(modifier = modifier) {
        val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

        // 导航位 / 动作区两条分支共用，逻辑保持单一来源（避免两套主题按钮行为漂移）。
        // COUI 的 TopAppBar.navigationIcon 是 @Composable()->Unit，actions 是 RowScope.()->Unit，
        // 与 M3E LargeTopAppBar 的槽位签名一致，可直接复用。
        val navigationSlot: @Composable () -> Unit = {
            // COUI 主题下隐藏首页顶栏最左侧应用图标。
            // 修复取色仍然保留：M3E 下直取系统莫奈，不被 COUI 单色映射钉成纯色。
            if (isHomePage && !isCoui) {
                val context = LocalContext.current
                val iconBackup = LauncherIconController.isBackupIcon(context)
                val monetIcon = rememberSystemMonetColorScheme(isSystemInDarkTheme())
                val bgArgb = monetIcon.primaryContainer.toArgb()
                val glyphArgb = monetIcon.primary.toArgb()
                // 不自加圆角裁剪 —— AdaptiveIconDrawable 自己按
                // 设备 config_icon_mask 画掩码（与桌面启动器同源），
                // 外层再套裁剪会双重掩码、几何与桌面不一致。
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp, end = 4.dp)
                        .size(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            ImageView(ctx).apply {
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                setImageDrawable(
                                    DynamicLauncherIcon.build(
                                        ctx, iconBackup, bgArgb, glyphArgb
                                    )
                                )
                            }
                        },
                        update = {
                            it.setImageDrawable(
                                DynamicLauncherIcon.build(
                                    it.context, iconBackup, bgArgb, glyphArgb
                                )
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            if (isBackAvailable) {
                ThemedIconButton(onClick = onBackClick) {
                    Icon(
                        painter = painterResource(id = R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                        //  必须显式染色：arrow_back 自带的是固定深色填充，
                        //  不指定 tint 时深色模式下就是个黑箭头（看不见）。
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        val actionsSlot: @Composable RowScope.() -> Unit = {
            if (isMoreAvailable) {
                var moreExpanded by remember { mutableStateOf(false) }
                // popup 必须与触发按钮共享同一个 Box（COUI 官方规则），
                // 否则菜单会锚定到整个 actions row、并把按钮挤位。
                val preciseClickState = rememberPreciseClickState()
                Box {
                    ThemedIconButton(
                        onClick = { moreExpanded = true },
                        modifier = Modifier.preciseClickAnchor(preciseClickState),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.more_vert),
                            contentDescription = stringResource(R.string.more),
                            tint = if (isCoui)
                                COUITheme.colorScheme.labelPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (isCoui) {
                        // 完全照搬 COUI 官方 OverlayDropdownPopup —— 宿主是 AppTheme
                        // 的 COUI Scaffold popup host，背板模糊 / 边缘光 / 触摸聚光 /
                        // 弹簧拖拽动效全部官方实现。popup 与触发按钮共享同一个 Box 作锚点。
                        // 这也是应用列表页「特殊顶栏」在 COUI 下沿用逐渐模糊材质的通路。
                        OverlayDropdownPopup(
                            entry = DropdownEntry(items = moreMenuItems),
                            show = moreExpanded,
                            onDismiss = { moreExpanded = false },
                            onDismissFinished = {},
                            maxHeight = null,
                            dropdownColors = DropdownDefaults.dropdownColors(),
                            renderInRootScaffold = true,
                            preciseClickState = preciseClickState,
                        )
                    } else {
                        // M3E：官方 DropdownMenu。
                        androidx.compose.material3.DropdownMenu(
                            expanded = moreExpanded,
                            onDismissRequest = { moreExpanded = false }
                        ) {
                            moreMenuContent()
                        }
                    }
                }
            }
            if (isRestartAvailable) {
                ThemedIconButton(onClick = onRestartClick, enabled = restartEnabled) {
                    Icon(
                        painter = painterResource(id = R.drawable.refresh),
                        contentDescription = stringResource(R.string.restart_systemui),
                        tint = if (isCoui) {
                            if (restartEnabled) COUITheme.colorScheme.labelPrimary
                            else COUITheme.colorScheme.labelTertiary.copy(alpha = 0.4f)
                        } else {
                            if (restartEnabled) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                }
            }
            if (configRefreshIndicatorEnabled) {
                ConfigRefreshIndicator()
            }
        }

        // M3E 两套顶栏共用同一份透明配色，避免强制折叠分支与 LargeTopAppBar 观感漂移。
        val m3eColors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            // 显式给内容色：默认值是 Unspecified，落到 Icon 上就是"用矢量图
            // 自带的固定填充色"（arrow_back 是白色），深浅模式下都不会反转。
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
        )

        if (isCoui) {
            // COUI 大标题栏是对齐官方 TopAppBar 几何的自定义 Layout：
            //  · 展开/折叠高度、标题起止位置、easing、缩放全部照 TopAppBar.kt 的
            //    TopAppBarLayout 计算，不额外叠加一层手写 translationY，消除位移。
            //  · 标题换成官方 MarqueeText；长标题自动跑马灯，短标题静止不淡边。
            //  · 栏体透明、无 divider/glow，磨砂仍由 LargeTitlePage 兄弟节点提供。
            //  · 不挂载 draggable，顶栏按钮的 COUI 形变语义保持完整。
            CouiMarqueeTopBar(
                title = title,
                navigationIcon = navigationSlot,
                actions = actionsSlot,
                scrollBehavior = couiScrollBehavior,
                forceCollapsed = forceCollapsed,
                modifier = Modifier.fillMaxWidth(),
            )
        } else if (forceCollapsed) {
            // 检查更新页专用——直接渲染 64dp 小标题栏。
            // 不用 LargeTopAppBar + 折叠初值：框架的 adjustHeightOffsetLimit 会在 measure
            // 阶段用实测高度重写 limit，标题 override 再读 collapsedFraction，最终停
            // 在半折叠位置。普通 TopAppBar 没有这条高度反推链，首帧即到位。
            androidx.compose.material3.TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = LocalTextStyle.current,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee()
                    )
                },
                navigationIcon = navigationSlot,
                actions = actionsSlot,
                colors = m3eColors,
            )
        } else {
            // material3 1.6.0-alpha02 移除了 TwoRowsTopAppBarOverride 内部 API，
            // 这里使用参数化的自绘顶栏，标题动画沿用 SingleSlidingTitleOverride 逻辑。
            // 展开态标题的 single-sliding 动画、透明栏体、跑马灯全部不变。
            SlidingTitleBar(
                title = {
                    Text(
                        text = title,
                        style = LocalTextStyle.current,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee()
                    )
                },
                navigationIcon = navigationSlot,
                actions = actionsSlot,
                colors = m3eColors,
                scrollBehavior = scrollBehavior,
            )
        }
    }
}

/**
 * COUI 大标题栏：几何照官方 [io.github.suqi8.coui.kmp.basic.TopAppBar] 的
 * TopAppBarLayout 复刻，标题换成官方 [MarqueeText]。
 *
 * 不叠加额外 translationY/scale：官方布局已经在 measure/placement 阶段把大标题
 * 从展开位 morph 到折叠位，手写图层会二次位移，正是用户看到的「位移显示问题」。
 */
@Composable
private fun CouiMarqueeTopBar(
    title: String,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    scrollBehavior: io.github.suqi8.coui.kmp.basic.ScrollBehavior,
    forceCollapsed: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    val state = scrollBehavior.state
    val couiDefaults = io.github.suqi8.coui.kmp.basic.TopAppBarDefaults
    val largeFontSize = couiDefaults.largeTitleFontSize()
    val smallFontSize = with(density) { couiDefaults.SmallTitleTextSize.toSp() }
    val largeStyle = TextStyle(fontSize = largeFontSize, fontWeight = FontWeight.SemiBold)
    val smallStyle = TextStyle(fontSize = smallFontSize, fontWeight = FontWeight.Medium)
    val titleColor = COUITheme.colorScheme.labelPrimary

    Layout(
        content = {
            Box(Modifier.layoutId("navigationIcon")) {
                navigationIcon()
            }
            Box(Modifier.layoutId("title")) {
                MarqueeText(text = title, color = titleColor, style = smallStyle)
            }
            Box(Modifier.layoutId("largeTitle")) {
                MarqueeText(text = title, color = titleColor, style = largeStyle)
            }
            Box(Modifier.layoutId("actionIcons")) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(couiDefaults.ActionItemSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        },
        modifier = modifier
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)),
    ) { measurables, constraints ->
        val navigationPlaceable = measurables
            .first { it.layoutId == "navigationIcon" }
            .measure(constraints.copy(minWidth = 0, minHeight = 0))
        val actionPlaceable = measurables
            .first { it.layoutId == "actionIcons" }
            .measure(constraints.copy(minWidth = 0, minHeight = 0))

        val tierPadding = couiDefaults
            .horizontalPadding(constraints.maxWidth.toDp(), windowHeightPx.toDp())
            .roundToPx()
        val navigationIconPaddingPx = tierPadding
        val actionIconPaddingPx = tierPadding
        val titlePaddingPx = tierPadding

        val hasNavigationIcon = navigationPlaceable.width > 0
        val hasActions = actionPlaceable.width > 0
        val collapsedTitleX = if (hasNavigationIcon) {
            navigationIconPaddingPx + navigationPlaceable.width +
                couiDefaults.NavigationIconGap.roundToPx()
        } else {
            titlePaddingPx
        }
        val collapsedTitleEnd = if (hasActions) {
            constraints.maxWidth - actionIconPaddingPx - actionPlaceable.width -
                couiDefaults.ActionIconGap.roundToPx()
        } else {
            constraints.maxWidth - titlePaddingPx
        }
        val collapsedTitleMaxWidth = (collapsedTitleEnd - collapsedTitleX).coerceAtLeast(0)
        val largeTitleMaxWidth = (constraints.maxWidth - 2 * titlePaddingPx).coerceAtLeast(0)

        val collapsedTitlePlaceable = measurables
            .first { it.layoutId == "title" }
            .measure(constraints.copy(minWidth = 0, maxWidth = collapsedTitleMaxWidth, minHeight = 0))
        val largeTitlePlaceable = measurables
            .first { it.layoutId == "largeTitle" }
            .measure(constraints.copy(minWidth = 0, maxWidth = largeTitleMaxWidth, minHeight = 0))

        val collapsedHeightPx = with(density) { couiDefaults.CollapsedHeight.roundToPx() }
        val expandedHeightPx = with(density) { couiDefaults.ExpandedHeight.roundToPx() }
        val expansionPx = (expandedHeightPx - collapsedHeightPx).coerceAtLeast(0)
        val limit = -expansionPx.toFloat()
        if (state.heightOffsetLimit != limit) state.heightOffsetLimit = limit

        val rawOffset = runCatching { state.displayedHeightOffset }
            .getOrNull()
            ?.takeIf { it.isFinite() }
            ?: 0f
        val offsetPx = if (forceCollapsed) -expansionPx else rawOffset.roundToInt()
        val collapseFraction = if (expansionPx > 0) {
            (abs(offsetPx.toFloat()) / expansionPx.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val easedFraction = CollapsingTitleEasing.transform(collapseFraction)
        val verticalCenter = collapsedHeightPx / 2
        val collapsedTitleY = verticalCenter - collapsedTitlePlaceable.height / 2
        val largeTitleTop = with(density) { couiDefaults.LargeTitleTopPadding.roundToPx() }
        val collapsedTitleScale = (smallFontSize.value / largeFontSize.value).coerceIn(0f, 1f)
        val largeTitleScale = lerpFloat(1f, collapsedTitleScale, easedFraction)
        val largeTitleX = lerpFloat(
            titlePaddingPx.toFloat(),
            collapsedTitleX.toFloat(),
            easedFraction,
        )
        val largeTitleY = lerpFloat(
            largeTitleTop.toFloat(),
            (collapsedTitleY + expansionPx).toFloat(),
            easedFraction,
        ) + offsetPx
        val barHeight = (expandedHeightPx + offsetPx).coerceAtLeast(collapsedHeightPx)
        val collapsed = forceCollapsed || collapseFraction >= CollapsedTitleSwapFraction
        val pivotX = if (layoutDirection == LayoutDirection.Rtl) 1f else 0f

        layout(constraints.maxWidth, barHeight) {
            largeTitlePlaceable.placeRelativeWithLayer(
                x = largeTitleX.roundToInt(),
                y = largeTitleY.roundToInt(),
            ) {
                transformOrigin = TransformOrigin(pivotX, 0f)
                scaleX = largeTitleScale
                scaleY = largeTitleScale
                alpha = if (collapsed) 0f else 1f
            }
            collapsedTitlePlaceable.placeRelativeWithLayer(
                x = collapsedTitleX,
                y = collapsedTitleY,
            ) {
                transformOrigin = TransformOrigin(pivotX, 0f)
                alpha = if (collapsed) 1f else 0f
            }
            navigationPlaceable.placeRelativeWithLayer(
                x = navigationIconPaddingPx,
                y = verticalCenter - navigationPlaceable.height / 2,
            ) {}
            actionPlaceable.placeRelativeWithLayer(
                x = constraints.maxWidth - actionIconPaddingPx - actionPlaceable.width,
                y = verticalCenter - actionPlaceable.height / 2,
            ) {}
        }
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private val CollapsingTitleEasing = CubicBezierEasing(0.33f, 0f, 0.67f, 1f)
private const val CollapsedTitleSwapFraction = 0.9999f

/** 大标题展开态与折叠态的横向起点。 */
private val TitleExpandedStart = 16.dp
private val TitleCollapsedGap = 12.dp

/**
 * [TextUnit] 线性插值。
 *
 * 不用 `androidx.compose.ui.text.lerp(TextStyle, …)`：它是库内 `internal`，
 * 应用侧引用会编译报 Unresolved。
 */
private fun lerpTextUnit(start: TextUnit, stop: TextUnit, fraction: Float): TextUnit =
    TextUnit(
        start.value + (stop.value - start.value) * fraction,
        start.type,
    )

/**
 * 把框架默认的「两个标题交叉淡入」换成「**一个**标题连续平移 + 缩放」。
 *
 * 骨架仍是两行（高度结构必须与框架一致，否则 `heightOffsetLimit` 反推不准）：
 *
 * ```
 * y = 0          ── 栏顶
 * y = S          ── 折叠行（高 64dp，内容不随滚动平移）
 * y = S + 64dp   ── 展开行（高 88dp，随 heightOffset 收缩）
 * y = S + 152dp  ── 栏底（展开态）        S = statusBar 高
 * ```
 *
 * 标题**放在折叠行里**：折叠态由 `Row(CenterVertically)` 天然保证像素级正确，
 * 展开态只是相对这个基准的位移量（不做绝对 y 推导 —— 那要同时猜对 inset、
 * 行高、字体 leading，必错）。
 *
 * 位置与字号全部走 `graphicsLayer`（draw 阶段）：**零重组、零重新排版**；
 * 文字只按展开态字号排版一次，折叠态的缩放由 GPU `scaleX/scaleY` 得到 ——
 * 逐帧插值字号会触发重新整形 + 光栅化，肉眼就是文字「哆嗦」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlidingTitleBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    colors: TopAppBarColors,
    scrollBehavior: TopAppBarScrollBehavior?,
    modifier: Modifier = Modifier,
    collapsedHeight: androidx.compose.ui.unit.Dp = TopAppBarDefaults.LargeAppBarCollapsedHeight,
    expandedHeight: androidx.compose.ui.unit.Dp = TopAppBarDefaults.LargeAppBarExpandedHeight,
    titleBottomPadding: androidx.compose.ui.unit.Dp = 28.dp,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
        val density = LocalDensity.current
        val behavior = scrollBehavior ?: return

        val largeStyle: TextStyle = MaterialTheme.typography.headlineMedium
        val smallStyle: TextStyle = MaterialTheme.typography.titleLarge

        val collapsedPx = with(density) { collapsedHeight.toPx() }
        val expandedPx = with(density) { expandedHeight.toPx() }

        // 导航位的实测右缘（px）：图标自带 padding，「宽度」与「右缘 x」不等，
        // 用宽度推会把标题摆到图标里面。
        var iconRightPx by remember { mutableStateOf(0f) }

        // 位移量（相对「标题 Box 基准位」= 紧跟在图标之后）：
        //   展开 x = 16dp（与页面内容左内边距对齐）
        //   折叠 x = 图标右缘 + 12dp（停在图标右边，不重叠）
        val dxAt = { t: Float ->
            val xExpanded = with(density) { TitleExpandedStart.toPx() }
            val xCollapsed = iconRightPx + with(density) { TitleCollapsedGap.toPx() }
            (xExpanded + (xCollapsed - xExpanded) * t) - iconRightPx
        }

        // 展开态行高（px）：文字恒以展开态字号排版，Row 按它居中。
        val largeLinePx = with(density) {
            if (largeStyle.lineHeight.isSp) largeStyle.lineHeight.toPx()
            else largeStyle.fontSize.toPx()
        }

        // 插值后的行高，供「摆放用的盒高」与「实际渲染行高」共用，避免错位。
        val lerpedLineHeightPx = { t: Float ->
            val sp = if (largeStyle.lineHeight.isSp && smallStyle.lineHeight.isSp) {
                lerpTextUnit(largeStyle.lineHeight, smallStyle.lineHeight, t)
            } else {
                lerpTextUnit(largeStyle.fontSize, smallStyle.fontSize, t)
            }
            with(density) { sp.toPx() }
        }

        // 排版盒 top：两端都取框架下发的几何量，不做「标定值」。
        //   展开 = expandedHeight − titleBottomPadding − boxH  （= M3 原版 28dp 底距）
        //   折叠 = collapsedHeight/2 − boxH/2                  （折叠行内居中）
        val bottomPadPx = with(density) { titleBottomPadding.toPx() }
        val boxTopExpanded = expandedPx - bottomPadPx
        val boxTopCollapsed = collapsedPx / 2f
        val boxTopAt = { t: Float, boxH: Float ->
            val a = boxTopExpanded - boxH
            val b = boxTopCollapsed - boxH / 2f
            a + (b - a) * t
        }

        Box(
            modifier = modifier
                .drawBehind { drawRect(color = colors.containerColor) }
                .semantics { isTraversalGroup = true }
        ) {
            // ── 折叠行：导航位 + 唯一那个标题 + 动作按钮 ──
            // 原版把 actions 塞进一个 Box（`Box { with(rowScope) { actions() } }`），
            // 多个动作按钮会全部堆叠在同一点 —— 「更多」「重启」重叠，间距全乱。
            // 改用 Row + spacedBy(ONextBox 的 ActionSpacing=10dp) 横向排布。
            val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI
            Row(
                modifier = Modifier
                    .windowInsetsPadding(windowInsets)
                    .fillMaxWidth()
                    .height(collapsedHeight)
                    // ONextBox DetailTopBar：HorizontalEdge=16dp；COUI 用它，M3E 维持原 4dp。
                    .padding(horizontal = if (isCoui) 16.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 导航位：Box 包一层用于实时测量图标右缘（标题平移基准）。
                Box(
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            val p = coords.positionInParent()
                            iconRightPx = p.x + coords.size.width
                        }
                ) { navigationIcon() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            val t = behavior.state.collapsedFraction.coerceIn(0f, 1f)
                            val lineH = lerpedLineHeightPx(t)
                            translationX = dxAt(t)
                            // translationY 是**增量**：本节点被 Row 按测量高度
                            // (largeLinePx) 居中，得先减掉那个默认盒顶。
                            val defaultTop = (collapsedPx - largeLinePx) / 2f
                            translationY = boxTopAt(t, lineH) - defaultTop
                            // GPU 等比缩放替代逐帧改字号。
                            val s = lerpTextUnit(largeStyle.fontSize, smallStyle.fontSize, t)
                                .value / largeStyle.fontSize.value
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0f, 0f)
                        },
                ) {
                    CompositionLocalProvider(
                        LocalTextStyle provides largeStyle,
                        LocalContentColor provides colors.titleContentColor,
                    ) {
                        title()
                    }
                }

                // 动作区从 Box（全部堆叠重叠）改成 Row + spacedBy。
                // actions 形参是 `@Composable RowScope.() -> Unit`，这里已在 RowScope 内，
                // 直接调用即可；外层再包一层 Row 是为 actions 内部提供独立间距作用域。
                Row(
                    horizontalArrangement = Arrangement.spacedBy(
                        if (isCoui) 10.dp else 0.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    actions()
                }
            }

            // ── 展开行：纯占位，高度随 heightOffset 收缩，同时固定 heightOffsetLimit ──
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(windowInsets.only(WindowInsetsSides.Horizontal))
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val fullH = (expandedPx - collapsedPx).toInt()
                        val off = behavior.state.heightOffset
                        val h = (fullH + off).toInt().coerceAtLeast(0)
                        val placeable =
                            measurable.measure(Constraints.fixed(constraints.maxWidth, fullH))
                        // heightOffsetLimit 必须恒等于 -(展开高 - 折叠高)，与滚动位置无关。
                        // 旧实现把它放在链最内侧的 onSizeChanged 里写 -(size.height - heightOffset)：
                        // onSizeChanged 看到的是 Constraints.fixed(maxWidth, fullH) 下的固定 fullH，
                        // 并非外层 layout 返回的收缩高度 h，于是 limit 随当前 heightOffset 漂移
                        // （滚到 -44px 就变成 -(88+44)=-132px），collapsedFraction 与所有 dp 阈值
                        // 判断全错；且每次打开界面 / chrome 投影迁移触发 onSizeChanged 时都会用
                        // 当时的 heightOffset 重新写 limit，表现为「顶栏状态被强制刷新」。
                        // measure 阶段直接写常量（heightOffsetLimit 是普通字段，非 Compose State），
                        // 与 COUI 分支同口径，不依赖尺寸变化回调。
                        val limit = -fullH.toFloat()
                        if (behavior.state.heightOffsetLimit != limit) {
                            behavior.state.heightOffsetLimit = limit
                        }
                        layout(constraints.maxWidth, h) { placeable.place(0, 0) }
                    }
            )
        }
}
