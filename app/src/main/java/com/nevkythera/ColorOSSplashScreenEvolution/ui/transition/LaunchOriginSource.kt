package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.LocalSegmentedItemBottomRadius
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.LocalSegmentedItemTopRadius
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch

/**
 * Reports a card's window-space rectangle when tapped. Cards measure themselves continuously so the
 * captured origin is accurate even after scrolling; the press-scale freezes the exact last-pressed
 * pixels so the floating window starts where the user saw the card.
 *
 * The [key] is a stable identity (e.g. "post:123"). It lets the controller hide exactly the tapped
 * card during the transition and lets a later scroll update the return origin — ONextBox's
 * `hiddenSourceModes` + `onLaunchOriginChanged` equivalent.
 */
/** 上报按下卡片的矩形 + 真实快照圆角（top/bottom dp）。圆角供替身卡片起飞时匹配源卡片形状。 */
val LocalLaunchOriginReporter = compositionLocalOf<(String, Rect, Rect, Float, Float) -> Unit> { { _, _, _, _, _ -> } }

/** Continuous rect reporting for the currently-transitioning source card (scroll follow). */
val LocalLaunchSourceTracker = compositionLocalOf<(String, Rect, Rect) -> Unit> { { _, _, _ -> } }

/** True for the source card whose pixels are currently handed to the floating leash. */
val LocalSourceCardHidden = compositionLocalOf<(String) -> Boolean> { { false } }

/**
 * 当前卡片是否处于「会被 SharedElementSourceTransform 下沉（scale 1→0.9）的 base scene」里。
 * - Home entry / 作为 base 的 NavDisplay 详情页：被 SharedElementSourceTransform 包裹 → true。
 * - leash 的 Task surface（浮动窗口里的真实页）：不被包裹 → false（默认）。
 *
 * reportCardClick 只有在卡片确实被下沉缩放时才需要把 boundsInWindow() 反算回静止尺寸；
 * 浮动窗口里的二级页卡片是全屏未缩放的，若也反算就会放大 1/0.9 → 左右宽度不对等。
 */
val LocalSourceSceneScaled = compositionLocalOf { false }

/**
 * Reports a pixel snapshot of the tapped card, captured via a graphics layer at click time. The
 * floating leash's source plate paints this bitmap so the card's REAL visuals (text, icons,
 * images) fly out of the scroll container instead of an empty placeholder — the same idea as
 * ONextBox capturing the launcher icon into its C17FeatureWindowIcon.
 */
val LocalLaunchSnapshotReporter = compositionLocalOf<(String, ImageBitmap?) -> Unit> { { _, _ -> } }


/** Navigation callbacks for movable detail trees, supplied via CompositionLocal so a tree can move
 * between the leash and the NavDisplay entry without capturing a stale backStack. */
data class DetailNavActions(val open: (com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route) -> Unit, val back: () -> Unit)

val LocalDetailNav = compositionLocalOf<DetailNavActions> {
    error("DetailNavActions not provided")
}

/**
 * The shared-element controller, exposed to Home tabs so each can register its LazyListState as a
 * scroll sink. During a closing leash the Home list behind it must still scroll (ONextBox's
 * FeatureLaunchQueueHitLayer forwards drags to the launcher ScrollState).
 */
val LocalSharedController = compositionLocalOf<SharedElementController?> { null }

/**
 * Register a Home tab's list as the scroll target while a closing leash covers it. Mirrors ONextBox
 * passing the launcher ScrollState into FeatureLaunchQueueHitLayer: drags on the floating window are
 * forwarded here so the source card keeps reporting its live rect and the window lands correctly.
 * Call once per tab; [key] must match [SharedElementController.activeHomeTab].
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun rememberHomeScrollSink(key: String, listState: androidx.compose.foundation.lazy.LazyListState) {
    val controller = LocalSharedController.current
    androidx.compose.runtime.DisposableEffect(controller, listState) {
        if (controller == null) return@DisposableEffect onDispose { }
        // LazyListState IS a ScrollableState. Register it directly so the closing hit layer can
        // drive it through Compose's native `Modifier.scrollable` — real touch-slop, fling and
        // nestedScroll (the top bar collapses in sync), instead of a lossy per-move delta forward.
        val unregister = controller.registerHomeScroll(key, listState)
        onDispose(unregister)
    }
}

/**
 * Register a Home tab's top-bar nestedScroll connection and drawn offset reader as the ones the
 * closing hit layer drives. Mirrors ONextBox `MainPageScrollState.appBar` passed into
 * `FeatureLaunchQueueHitLayer`: the overlay's nestedScroll must collapse/expand the SAME top bar
 * the page reads, or the bar freezes during the close. Theme-agnostic (COUI / M3E). Call once per
 * tab; [key] must match [SharedElementController.activeHomeTab].
 */
@Composable
fun rememberHomeAppBarSink(
    key: String,
): (NestedScrollConnection, () -> Float) -> (() -> Unit)? {
    val controller = LocalSharedController.current
    return remember(controller, key) { { connection, drawOffset ->
        controller?.registerHomeAppBar(key, connection, drawOffset)
    } }
}

/** Measures this element into [outRect]. */
fun Modifier.trackLaunchOrigin(outRect: () -> androidx.compose.runtime.MutableState<Rect>): Modifier =
    onGloballyPositioned { outRect().value = it.boundsInWindow() }

/**
 * Build the origin passed to the controller from a measured rect and the live press scale.
 * `hitRect` is the full clickable area; [rect] is the icon/visual core inset from it.
 */
fun launchOriginFrom(
    rect: Rect,
    hitRect: Rect,
    pressScale: Float,
    gridPosition: Offset = Offset.Zero,
    cardTopCornerDp: Float = CARD_CORNER_DP,
    cardBottomCornerDp: Float = CARD_CORNER_DP,
): LaunchOrigin {
    val bounded = pressScale.coerceIn(0.85f, 1f)
    val width = rect.width * bounded
    val height = rect.height * bounded
    return LaunchOrigin(
        left = rect.center.x + (rect.left - rect.center.x) * bounded,
        top = rect.center.y + (rect.top - rect.center.y) * bounded,
        width = width,
        height = height,
        restingLeft = rect.left,
        restingTop = rect.top,
        restingWidth = rect.width,
        restingHeight = rect.height,
        hitLeft = hitRect.left,
        hitTop = hitRect.top,
        hitWidth = hitRect.width,
        hitHeight = hitRect.height,
        pressScale = bounded,
        gridLeft = gridPosition.x,
        gridTop = gridPosition.y,
        cardTopCornerDp = cardTopCornerDp,
        cardBottomCornerDp = cardBottomCornerDp,
    )
}

/**
 * A press indication for launch cards that highlights ONLY while the finger is down, with no tap
 * "pulse". COUI's default theme indication runs a release `fadeOut(minProgress)` that carries a
 * quick tap up to 0.7 before fading it out — that flash is the pulse. A shared-element launch takes
 * its snapshot at pointer-down (before any highlight), so a later pulse on the source card is a
 * visual mismatch. This node springs the highlight in on press and out immediately on
 * release/cancel, never pausing at a minimum progress.
 */
private class PressOnlyIndication(
    private val pressColor: Color,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressOnlyNode(interactionSource, pressColor)

    override fun equals(other: Any?): Boolean =
        other is PressOnlyIndication && pressColor == other.pressColor

    override fun hashCode(): Int = pressColor.hashCode()

    private class PressOnlyNode(
        private val interactionSource: InteractionSource,
        private val pressColor: Color,
    ) : Modifier.Node(), DrawModifierNode {
        private var pressed = false
        private val progress = Animatable(0f)

        private fun update() {
            coroutineScope.launch {
                progress.animateTo(
                    targetValue = if (pressed) 1f else 0f,
                    animationSpec = spring(dampingRatio = 1f, stiffness = 438.65f),
                )
            }
        }

        override fun onAttach() {
            coroutineScope.launch {
                interactionSource.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> if (!pressed) {
                            pressed = true
                            update()
                        }
                        is PressInteraction.Release, is PressInteraction.Cancel -> if (pressed) {
                            pressed = false
                            update()
                        }
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            val p = progress.value
            if (p > 0f) drawRect(color = pressColor, alpha = p.coerceAtMost(1f))
        }
    }
}

/**
 * Clickable that records this element's window-space rectangles before delegating to [onClick].
 * - `visualRect`: the icon / visual core that the floating surface starts from.
 * - `hitRect` (optional): the full clickable area; defaults to the measured node bounds.
 * Continuously reports both (so a scroll updates the return origin) and hides its own pixels while
 * the leash owns them — the card "enters the animation layer" but its layout slot is preserved.
 */
@Composable
fun Modifier.reportCardClick(
    key: String,
    visualRectProvider: (Rect) -> Rect = { it },
    onClick: () -> Unit,
): Modifier {
    val reporter = LocalLaunchOriginReporter.current
    val tracker = LocalLaunchSourceTracker.current
    val snapshotReporter = LocalLaunchSnapshotReporter.current
    // 动态采集源卡片真实圆角：M3E 卡片组是非对称圆角（首/尾 16dp、中间 5dp），由
    // SegmentedColumn 通过 LocalSegmentedItemTopRadius/BottomRadius 下发；COUI 卡片是
    // 统一 24dp（CARD_CORNER_DP），且不在 SegmentedColumn 作用域内（读到的是默认 16dp），
    // 故按主题分流，COUI 一律用 COUI 卡片圆角。这样替身卡片起飞时与源卡片形状一致。
    val cardTopCornerDp: Float
    val cardBottomCornerDp: Float
    if (LocalAppUiStyle.current == AppUiStyle.M3E) {
        cardTopCornerDp = LocalSegmentedItemTopRadius.current.value
        cardBottomCornerDp = LocalSegmentedItemBottomRadius.current.value
    } else {
        cardTopCornerDp = CARD_CORNER_DP
        cardBottomCornerDp = CARD_CORNER_DP
    }
    val isHidden = LocalSourceCardHidden.current(key)
    // 在 composable 作用域读取：本卡片是否处于会被 SourceTransform 下沉的 base scene 里。
    // fireClick 是非 composable lambda，不能在那里读 CompositionLocal，故捕获成布尔值。
    val sourceSceneScaled = LocalSourceSceneScaled.current
    val controller = LocalSharedController.current
    // Launch cards use a press-only highlight (highlight while held, no release pulse) instead of
    // COUITheme's default LocalIndication, whose fadeOut(minProgress) flashes on a quick tap.
    val pressColor = COUITheme.colorScheme.press
    val pressOnlyIndication = remember(pressColor) { PressOnlyIndication(pressColor) }
    val clickInteractionSource = remember { MutableInteractionSource() }
    val hitBounds = remember { mutableStateOf(Rect.Zero) }
    // LIVE coordinates, not the frozen snapshot. `onGloballyPositioned` stops firing once a
    // LazyColumn item scrolls partly out of the viewport, so `hitBounds.value` freezes at the
    // last on-screen position (top=0 for a card scrolled up under the top bar). The user then
    // taps the still-visible bottom strip (likes/comments), but we capture top=0 — the opening
    // leash starts at the screen edge instead of the card's true (negative) rect, and closing
    // lands at y=0. Keep the LayoutCoordinates object itself: boundsInWindow() recomputes from
    // the CURRENT layout tree on every call, so reading it at click time yields the real rect.
    val liveCoords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Record this card's real pixels (Card surface + text + icons + images) into an off-screen
    // graphics layer every frame. At POINTER DOWN we snapshot it into a bitmap and hand it to the
    // leash, so the floating plate paints the ACTUAL card rather than a flat placeholder. This is
    // the Compose equivalent of ONextBox capturing the launcher icon for C17FeatureWindowIcon.
    val captureLayer = rememberGraphicsLayer()
    // `toImageBitmap()` 是 suspend，而 awaitEachGesture 的 lambda 带 @RestrictSuspension，
    // 内部只能调用受限作用域自身的 suspend 成员。故把捕获交给外部作用域的普通协程完成。
    val captureScope = rememberCoroutineScope()
    // Full click body shared by (a) the real clickable and (b) the deterministic hit-target that
    // the closing leash fires when a tap lands on THIS card while the detail window covers it. Both
    // must report the origin (pendingOrigin for the launch) and call onClick (seed + open), so the
    // parallel A->B handoff gets a valid origin exactly like a normal card tap.
    val fireClick: () -> Unit = {
        val cached = hitBounds.value
        // Align to the card's FULL layout rect, including the part occluded by the top bar.
        // boundsInWindow() reports top=0 for a LazyColumn item clipped at the viewport top —
        // a CLAMPED value, NOT the card's real position. The reliable, un-clipped source is the
        // list's layoutInfo item offset + calibrated list window base (see cardTrueTop).
        val live = try { liveCoords.value?.boundsInWindow() } catch (t: Throwable) { null }
        val layoutTop = try { controller?.cardTrueTop(key) } catch (t: Throwable) { null }
        var base = if (live != null && live.width > 0f && live.height > 0f) live else cached
        // PARALLEL-INTERRUPT LANDING SCALE FIX — ONextBox Root.kt:2318 "Cache icon bounds WITHOUT
        // the workspace transform". A tap delivered to a card WHILE a leash owns the screen (the
        // hitTestAndOpenCard A->B path) reads boundsInWindow() while Home is sunk by
        // SharedElementSourceTransform (TransformOrigin.Center, scale lerp(1, SOURCE_SCALE)). That
        // reading is 0.9x (366 -> 329, logged in the older runs), so launchOriginFrom baked a
        // shrunken restingWidth into the session; the window later landed SMALLER than the card
        // — "落点缩放偏小" after an interrupt, which a fallback fix cannot reach because the
        // poison is in the captured origin itself. Undo the workspace scale about the viewport
        // centre (ONextBox unscaledFeatureGridPosition: center + (pos - center) / scale) so the
        // captured origin is always the full-size resting rect, transform-free.
        // 只有位于被下沉的 base scene 里的卡片（Home / 被覆盖的详情页）才需要反算 workspace
        // scale。浮动窗口 Task surface 里的二级页卡片（二级→三级的源）本身是全屏未缩放的，
        // LocalSourceSceneScaled=false；若对它反算会放大 1/0.9，替身卡片左右宽度异常不对等。
        val sinkScale = if (sourceSceneScaled && controller?.leashActive == true) {
            lerp(1f, SOURCE_SCALE, controller.workspaceScaleProgress().coerceIn(0f, 1f))
        } else 1f
        if (sinkScale < 1f && controller != null && controller.viewport.width > 0f) {
            val vp = controller.viewport
            val cx = vp.left + vp.width / 2f
            val cy = vp.top + vp.height / 2f
            base = Rect(
                left = cx + (base.left - cx) / sinkScale,
                top = cy + (base.top - cy) / sinkScale,
                right = cx + (base.right - cx) / sinkScale,
                bottom = cy + (base.bottom - cy) / sinkScale,
            )
        }
        // 三级卡片在二级 leash Task surface 里点击（fromLeash=true，sourceSceneScaled=false）时，
        // 二级页尚在做 opening 展开动画，Task surface 通过 `.offset(frame.left, frame.top)`
        // 放置，frame 是从源卡片插值到全屏的中间态（top/left 非零）。boundsInWindow() 因而含
        // 这个中间态偏移。三级替身卡片起飞前二级会先 settle 为全屏（frame 归零），故三级 origin
        // 必须扣除该偏移，落点才对齐真实卡片位置；否则「二级 opening 未播完就开三级」时替身
        // 卡片落点错位。二级已 settle 时 frame 为全屏、偏移为 0，天然无副作用。
        // 与上面的 sinkScale 反算互斥：那针对被 transform 下沉的 base scene（sourceSceneScaled=true）。
        if (!sourceSceneScaled && controller != null && controller.leashActive) {
            val off = controller.leashFrameOffset()
            if (off.x != 0f || off.y != 0f) {
                base = Rect(
                    left = base.left - off.x,
                    top = base.top - off.y,
                    right = base.right - off.x,
                    bottom = base.bottom - off.y,
                )
            }
        }
        val bounds = if (layoutTop != null && layoutTop.isFinite()) {
            base.copy(top = layoutTop)
        } else base
        SharedAnimLog.d(
            "SharedAnim",
            "card.tap key=$key cachedTop=${"%.0f".format(cached.top)} liveTop=${"%.0f".format(live?.top ?: Float.NaN)} layoutTop=${"%.0f".format(layoutTop ?: Float.NaN)} useTop=${"%.0f".format(bounds.top)} left=${"%.0f".format(bounds.left)} w=${"%.0f".format(bounds.width)} h=${"%.0f".format(bounds.height)} sinkScale=${"%.3f".format(sinkScale)}",
            SharedAnimLog.Category.INTERACTION,
        )
        if (bounds.width > 0f && bounds.height > 0f) {
            reporter(key, visualRectProvider(bounds), bounds, cardTopCornerDp, cardBottomCornerDp)
        }
        // 标记本次点击的卡片是否位于浮动窗口（二级页 leash Task surface）内。sourceSceneScaled
        // 为 true 表示卡片在 base scene（Home entry / 被覆盖的详情页）里被 transform 下沉；
        // 为 false 表示卡片在浮动窗口的真实页里（二级→三级的源）。取反得到 fromLeash，供 open()
        // 区分「二级页内点卡片开三级」（嵌套父页，须落地二级）与「首页并行换窗」（handoff）。
        // 必须在 onClick()（同步触发 open() 消费）之前写入。
        if (controller != null) controller.pendingSourceFromLeash = !sourceSceneScaled
        onClick()
    }
    // Register this live card as a deterministic hit target for the closing leash. The callback
    // reads the CURRENT boundsInWindow() (not the frozen hitBounds) so a scrolled card is matched
    // where the user actually sees it. Unregistered on dispose (tab switch / item recycle).
    androidx.compose.runtime.DisposableEffect(controller, key) {
        val hitController = controller ?: return@DisposableEffect onDispose { }
        val unregister = hitController.registerCardHitTarget(
            SharedElementController.CardHitTarget(
                key = key,
                windowRect = {
                    val live = try { liveCoords.value?.boundsInWindow() } catch (t: Throwable) { null }
                    if (live != null && live.width > 0f && live.height > 0f) live else hitBounds.value
                },
                // Click stays SYNCHRONOUS — origin -> open must be immediate so rapid taps cannot
                // reorder which card's origin is being launched (that was the landing drift).
                onClick = fireClick,
                // This card's pointerInput never sees the down (foreground detail content + hit
                // layer eat it), so its normal async capture never runs. Capture from the still-
                // composed captureLayer here and seed the state-backed activeSnapshot; the plate
                // subscribes to it and fills in on the next recombination — no bare colour block.
                captureSnapshot = {
                    captureScope.launch {
                        try {
                            val bmp = captureLayer.toImageBitmap()
                            // Seed ONLY this card's plate slot (keyed), never pendingSnapshot —
                            // the latter is a one-shot the NEXT tap's open() consumes; an async
                            // write here would poison that tap. Passing `key` lets the controller
                            // ignore this bitmap if a newer window already took the foreground.
                            hitController.seedPlateSnapshot(key, bmp)
                        } catch (t: Throwable) {
                            // Capture must never block; a null snapshot just leaves a bare plate.
                        }
                    }
                },
            )
        )
        onDispose(unregister)
    }
    // HIDE-LAYER ORDERING: the alpha=0 that hides the tapped card's real pixels must sit BEFORE
    // (outside) the capture drawWithContent, never after it. Compose draws a node's `drawContent()`
    // through every draw modifier that follows it in the chain; with alpha=0 as the LAST modifier,
    // `captureLayer.record { drawContent() }` recorded the ALREADY-TRANSPARENT content, so any
    // snapshot taken after open() (the parallel A->B handoff path, where activeSourceKey flips this
    // card to hidden BEFORE captureSnapshot runs) came back as a blank/transparent bitmap — the
    // "并行动画替身只剩空白背景" bug. Moving the hide layer outside means the screen still shows
    // nothing, but captureLayer keeps recording the card's clean pixels; the async capture then
    // seeds a real snapshot into the plate. Normal (non-parallel) taps are unaffected: their
    // pointer-down capture runs before isHidden flips, so the bitmap was always clean.
    val hiddenModifier = if (isHidden) Modifier.graphicsLayer { alpha = 0f } else Modifier
    return this
        .then(hiddenModifier)
        .drawWithContent {
            // CAPTURE SCOPE DIAGNOSTIC: the record lambda's DrawScope.size is the bitmap size.
            // Logs show post-card snapshots are 366x262 while the card is 366x449 — exactly
            // (card height - 187px list offset), i.e. the recorded scope is the CLIPPED visible
            // strip. This tells us whether the capture node itself is clipped by the list.
            val nowMs = System.currentTimeMillis()
            if (controller != null && nowMs - controller.lastCaptureDiagLogMs >= 250L) {
                controller.lastCaptureDiagLogMs = nowMs
                SharedAnimLog.d(
                    "SharedAnim",
                    "capture.scope key=$key w=${"%.0f".format(size.width)} h=${"%.0f".format(size.height)}",
                    SharedAnimLog.Category.INTERACTION,
                )
            }
            captureLayer.record { this@drawWithContent.drawContent() }
            drawContent()
        }
        .onGloballyPositioned { coords ->
            liveCoords.value = coords
            val bounds = coords.boundsInWindow()
            hitBounds.value = bounds
            // Calibrate the Home list's window-top base from fully-visible cards. A card whose
            // bounds.top was clamped to 0 (scrolled under the top bar) is skipped inside the
            // controller, so the learned base always comes from a real on-screen position.
            controller?.observeCardWindowTop(key, bounds.top)
            tracker(key, visualRectProvider(bounds), bounds)
        }
        .pointerInput(key) {
            // Capture the snapshot at POINTER DOWN, before COUI's press-tint spring has painted a
            // frame. `captureLayer` still holds the last drawn frame (the untouched card), so the
            // bitmap is interaction-free — no pressed highlight baked in — while remaining a plain
            // bitmap that the leash paints without re-composing the card (no image reload / jank).
            awaitEachGesture {
                val down = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                if (down.changes.any { it.pressed }) {
                    captureScope.launch {
                        try {
                            snapshotReporter(key, captureLayer.toImageBitmap())
                        } catch (t: Throwable) {
                            // Capture must never block navigation; a null bitmap just means a bare plate.
                        }
                    }
                }
                // Let the normal clickable below handle the actual tap/navigation.
                var anyPressed = true
                while (anyPressed) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                    anyPressed = event.changes.any { it.pressed }
                }
            }
        }
        .clickable(
            interactionSource = clickInteractionSource,
            indication = pressOnlyIndication,
        ) { fireClick() }
}

/** Empty origin sentinel — callers fall back to a plain push when this is returned. */
val NoOrigin = Rect.Zero
