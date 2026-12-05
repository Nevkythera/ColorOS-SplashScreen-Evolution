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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.util.DynamicLauncherIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LauncherIconController

/**
 * v530：顶栏按钮「独占触摸」开关 —— 由按钮在按下/抬起时写入，由外层
 * HorizontalPager 读取并临时关闭 `userScrollEnabled`。
 *
 * 为什么不再用 v529 的「消费整串事件」：COUI 的 `CouiIconButton.materialPanel`
 * 内部 `couiTouchMotion` 在 `PointerEventPass.Final` 判定
 * `positionChangedIgnoreConsumed() && isConsumed` → ACTION_CANCEL，直接掐断
 * COUIMaterialEffect 的按压缩放 / 橡皮筋拖拽跟随 / 面积守恒形变。所以事件
 * **不能**被消费；正确做法是让父级 pager 在按钮按下期间主动放弃滚动，
 * 事件仍完整送达按钮，形变与点击都由 COUI / IconButton 原生处理。
 *
 * 默认值 `false`（无 pager 的场景，如 ScopeActivity 独立页/平板页），
 * 按钮仍可照常用，不会因缺少 Provider 崩溃。
 */
val LocalTopBarTouchCaptured = compositionLocalOf<MutableState<Boolean>> {
    mutableStateOf(false)
}

/**
 * v530：监听本按钮的按下串，按下时置位 [LocalTopBarTouchCaptured]、抬起/取消时复位。
 * 全程**不消费任何事件**，只读写开关状态 —— 保住 COUI 按钮的完整拖拽形变。
 */
private fun Modifier.captureTopBarTouch(captured: MutableState<Boolean>): Modifier =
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
 * v520：顶栏图标按钮按主题分流。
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
    // v530：不再消费触摸事件（会掐断 COUI 的拖拽形变）。改为按下期间通知外层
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
    /** v5xx：COUI 分支的滚动行为（M3E 分支忽略），内部读 displayedHeightOffset 弹簧跟随。 */
    couiScrollBehavior: io.github.suqi8.coui.kmp.basic.ScrollBehavior,
    modifier: Modifier = Modifier,
    isHomePage: Boolean = false,
    isBackAvailable: Boolean = false,
    onBackClick: () -> Unit = {},
    isRestartAvailable: Boolean = false,
    restartEnabled: Boolean = true,
    onRestartClick: () -> Unit = {},
    /** v338：右上角「更多」图标（替代部分页面的重启按钮位）。 */
    isMoreAvailable: Boolean = false,
    /**
     * v544：M3E 分支强制按折叠态的小标题栏渲染。
     *
     * 检查更新页不需要大标题欢迎区。此前只给 LargeTopAppBar 注入折叠初值，
     * 但框架在 measure 阶段会反推 heightOffsetLimit，标题 override 又读
     * collapsedFraction，结果标题停在半折叠位置。强制折叠时直接渲染普通
     * TopAppBar，几何与 [LargeTitlePage] 的 collapsedBarHeight 完全一致，
     * 不再经过 LargeTopAppBar 的高度反推链；COUI 分支忽略此参数。
     */
    forceCollapsed: Boolean = false,
    /** 「更多」下拉菜单内容（M3E 分支：[androidx.compose.material3.DropdownMenuItem] 等）。 */
    moreMenuContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
    /** v522：COUI 分支的「更多」菜单项（数据驱动，COUI 原生行渲染 + 材质 popup）。 */
    moreMenuItems: List<io.github.suqi8.coui.kmp.basic.DropdownItem> = emptyList(),
) {
    // ★ 约束 2：modifier 退到外层包裹。
    Box(modifier = modifier) {
        val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

        // 导航位 / 动作区两条分支共用，逻辑保持单一来源（避免两套主题按钮行为漂移）。
        // COUI 的 TopAppBar.navigationIcon 是 @Composable()->Unit，actions 是 RowScope.()->Unit，
        // 与 M3E LargeTopAppBar 的槽位签名一致，可直接复用。
        val navigationSlot: @Composable () -> Unit = {
            // v528：COUI 主题下隐藏首页顶栏最左侧应用图标（用户要求）。
            // 修复取色仍然保留：M3E 下改为直取系统莫奈，不再被 COUI 单色映射钉成纯色。
            if (isHomePage && !isCoui) {
                val context = LocalContext.current
                val iconBackup = LauncherIconController.isBackupIcon(context)
                val monetIcon = rememberSystemMonetColorScheme(isSystemInDarkTheme())
                val bgArgb = monetIcon.primaryContainer.toArgb()
                val glyphArgb = monetIcon.primary.toArgb()
                // v310：不再自加圆角裁剪 —— AdaptiveIconDrawable 自己按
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
                // v523：popup 必须与触发按钮共享同一个 Box（COUI 官方规则），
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
                        // v524：完全照搬 COUI 官方 OverlayDropdownPopup —— 宿主是 AppTheme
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
            // v5xx：COUI 主题整栏改用组件库原生 TopAppBar —— 栏体在 measure 阶段直接读
            // displayedHeightOffset（弹簧跟随），标题/内容随之自然拖拽跟随，正是诉求。
            //  · 栏体全透明（color=Transparent）：磨砂/渐变模糊仍由 LargeTitlePage 的
            //    兄弟采样端提供；showDivider=false / glow=null 避免与那条玻璃重复。
            //  · 大标题走 COUI 原生 morph（连续平移+缩放），不再用 SingleSlidingTitleOverride。
            //  · defaultWindowInsetsPadding 保持 true：内部自加 statusBar，与 M3E 口径一致。
            //
            // v539：保住顶栏按钮的「按住拖拽形变」。COUI 原生 TopAppBarLayout 会把 scrollBehavior
            // `as? ExitUntilCollapsedScrollBehavior`，命中就挂一条整栏 Modifier.draggable(Vertical)
            // （用于直接拖栏折叠）。那条 draggable 在 Main pass 消费竖向拖动，令按钮的 couiTouchMotion
            // 在 Final pass 判定 isConsumed → ACTION_CANCEL，掐断按压缩放 + 橡皮筋拖拽跟随 + 面积守恒
            // 形变（就是 v530 在 M3E 分支修过的同类冲突，换整栏后又回来了）。
            // 用纯接口委托包一层：state / nestedScrollConnection 全部委托给同一个对象 —— 滚动折叠、
            // displayedHeightOffset 弹簧跟随、fling settle 一字不变；但运行时类型不再是那个具体类，
            // `as?` 落空 → draggable 不挂载 → 按钮形变恢复。代价仅失去「直接拖栏体折叠」（手势与
            // 按钮形变天然冲突），用户要的 y 跟随是内容滚动驱动，走 nestedScroll，完全不受影响。
            val dragFreeScrollBehavior = remember(couiScrollBehavior) {
                object : io.github.suqi8.coui.kmp.basic.ScrollBehavior by couiScrollBehavior {}
            }
            io.github.suqi8.coui.kmp.basic.TopAppBar(
                title = title,
                // v548：COUI 官方 title / largeTitle 只接受 String，无法直接挂 basicMarquee。
                // 大标题改由下方同坐标 overlay 绘制，官方小标题与滚动 morph 仍保留。
                largeTitle = "",
                color = Color.Transparent,
                showDivider = false,
                glow = null,
                navigationIcon = navigationSlot,
                actions = actionsSlot,
                scrollBehavior = dragFreeScrollBehavior,
            )
            // 与 COUI TopAppBarKt 的默认几何保持一致：
            //   LargeTitleTopPadding = 54dp，largeTitleFontSize = 32.dp.toSp()，SemiBold，
            //   水平 padding 取 compact 档 16dp。overlay 只在展开/半折叠期可见，
            //   完全折叠时交给官方小标题，避免出现两个标题。
            //
            // v551 修复两个真机问题：
            //  1) 位移改用 graphicsLayer.translationY（浮点，不再 .toInt() 截断）——
            //     之前整数像素阶梯导致物理位移动画「一格一格」跳，看着不连贯。
            //     同时补回官方 morph 的 scale 插值（展开 1f → 折叠 0.7f，
            //     对齐 COUI FadedLargeTitleScale），平移 + 缩放连成一体。
            //  2) NaN 防御：检查更新页 contentFillHeight=true、不可滚动，COUI 的
            //     heightOffsetLimit 未被 measure 写入仍是 NaN，此时读 displayedHeightOffset
            //     内部 coerceIn(follow, NaN, 0) 会抛；即便拿到值，progress=NaN 令
            //     graphicsLayer.alpha=NaN，直接让 RenderThread 崩溃（用户反馈的
            //     「COUI 下打开检查更新仍崩溃」）。这里对所有 state 派生值做
            //     finite 校验，非法一律回退到 0f，绝不让 NaN 进入图形层。
            // v552：强制折叠页（检查更新）完全不渲染这个大标题 overlay。
            // 原因：forceCollapsed 时 follow==limit==collapsedOffsetPx，progress 恒为 1、
            // alpha 恒为 0 —— 该标题本就不可见，却仍带着 basicMarquee 动画 + graphicsLayer
            // 常驻合成树、每帧读顶栏 state。v549 同页又新增了 Os3MixedBackground +
            // textureBlur 的 backdrop 采样层，两块动态图层叠加极易触发 RenderThread
            // SIGSEGV（COUI 打开检查更新页即崩）。折叠态标题由官方小标题负责，
            // 这里直接跳过，既消除崩溃源又不改变可见观感。
            if (!forceCollapsed) {
                val couiBarState = dragFreeScrollBehavior.state
                val morphEasing = remember { CubicBezierEasing(0.33f, 0f, 0.67f, 1f) }
                Text(
                    text = title,
                    color = COUITheme.colorScheme.labelPrimary,
                    fontSize = with(LocalDensity.current) { 32.dp.toSp() },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 54.dp)
                        .graphicsLayer {
                            val follow = runCatching { couiBarState.displayedHeightOffset }
                                .getOrNull()?.takeIf { it.isFinite() } ?: 0f
                            val limit = runCatching { couiBarState.heightOffsetLimit }
                                .getOrNull()?.takeIf { it.isFinite() && it != 0f } ?: 0f
                            val raw = if (limit != 0f) (follow / limit).coerceIn(0f, 1f) else 0f
                            val progress = morphEasing.transform(raw)

                            // 浮点平移：跟随 COUI 弹簧值，无整数截断 → 动画连贯。
                            translationY = follow
                            // 官方 morph 缩放：展开 1f → 折叠 0.7f（FadedLargeTitleScale）。
                            val s = 1f - 0.3f * progress
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0f, 0f)
                            // 全程 finite，杜绝 alpha=NaN 触发的 RenderThread 崩溃。
                            alpha = (1f - progress).coerceIn(0f, 1f)
                        }
                        .basicMarquee()
                )
            }
        } else if (forceCollapsed) {
            // v544：检查更新页专用——直接渲染 64dp 小标题栏。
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
            // v550：material3 1.6.0-alpha02 移除了 TwoRowsTopAppBarOverride 内部 API，
            // 改为直接调用参数化的自绘顶栏（原来的 SingleSlidingTitleOverride 逻辑原样保留）。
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
            // v521：原版把 actions 塞进一个 Box（`Box { with(rowScope) { actions() } }`），
            // 多个动作按钮会全部堆叠在同一点 —— 「更多」「重启」重叠，间距全乱。
            // v521 改用 Row + spacedBy(ONextBox 的 ActionSpacing=10dp) 横向排布。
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

                // v521：动作区从 Box（全部堆叠重叠）改成 Row + spacedBy。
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

            // ── 展开行：纯占位，高度随 heightOffset 收缩，同时反推 heightOffsetLimit ──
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
                        layout(constraints.maxWidth, h) { placeable.place(0, 0) }
                    }
                    .height(expandedHeight - collapsedHeight)
                    .onSizeChanged { size ->
                        // 与框架 adjustHeightOffsetLimit 一致：
                        //   heightOffsetLimit = -(实测高度 - 当前 heightOffset)
                        // 这里 size.height 是已收缩的高度，那个 +heightOffset 正好抵消，
                        // 所以 limit 恒等于 -fullH，与滚动位置无关。
                        behavior.state.heightOffsetLimit =
                            -(size.height.toFloat() - behavior.state.heightOffset)
                    }
            )
        }
}
