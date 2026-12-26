package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Which half of a C17 window a [SharedElementWindowLayer] paints. Mirrors ONextBox's
 * `FeatureWindowSurface`: the SAME animated frame is rendered twice — the [Icon] half (the source
 * card snapshot) is mounted BELOW the stable chrome, and the [Task] half (the real page + hit
 * layer) is mounted ABOVE it. That split is exactly what keeps the nav bar / top bar from being
 * covered by a shrinking card on the way back, the way ONextBox layers its bottom chrome.
 */
internal enum class SharedWindowSurface { Icon, Task }

/**
 * Renders the floating window that carries the detail content from the source card rectangle to
 * full screen. The content is laid out at full viewport size and scaled into the animated frame,
 * so it never re-composes while the window grows — the same trick ONextBox's C17FeatureWindowLayer
 * uses with `placeWithLayer`.
 *
 * @param surface [Icon] paints only the card snapshot (mount below the chrome); [Task] paints the
 *   real page and the closing hit layer (mount above the chrome). Both halves read the same frame
 *   and the same predictive transform, so they move as one window split across the chrome layer.
 */
@Composable
internal fun SharedElementWindowLayer(
    controller: SharedElementController,
    viewport: androidx.compose.ui.geometry.Rect,
    modifier: Modifier = Modifier,
    /** Explicit animation to render. Null = the controller's foreground animation. */
    animation: LaunchAnimation? = null,
    /** Explicit session. Null = the controller's foreground session. */
    sessionOverride: LaunchSession? = null,
    /** Called when a self-driven outgoing window has fully closed, so it can be retired. */
    onOutgoingFinished: ((LaunchAnimation) -> Unit)? = null,
    /** Which half of the window this layer paints. See [SharedWindowSurface]. */
    surface: SharedWindowSurface = SharedWindowSurface.Task,
    content: @Composable () -> Unit,
) {
    if (viewport.width <= 0f || viewport.height <= 0f) return
    val density = LocalDensity.current
    val isOutgoing = animation != null
    val anim = animation ?: controller.animation
    val session = sessionOverride ?: controller.session ?: return
    val direction = anim?.direction ?: LaunchDirection.Opening
    // ONextBox FeatureLaunchMotion-per-animation 架构：每个动画（foreground 与 outgoing 一视同仁）
    // 都持有自己的 motion。predictive 手势期间 anim 可能为 null（此时只有 predictiveBackMotion），
    // frame 的 geometry 回落到 1f（全屏），与 ONextBox `motion?.geometry?.value ?: 1f` 一致。
    val motion = anim?.motion
    // An outgoing closing window self-drives its own motion to 0 in a LaunchedEffect, decoupled
    // from the foreground spring and from the global workspace tracks. ONLY the Icon surface drives
    // it — ONextBox's `C17ClosingFeatureWindowLayer` guards with `surface != Task` so the two halves
    // of the same window (mounted above/below the chrome) never run the animation twice.
    if (isOutgoing && surface == SharedWindowSurface.Icon && motion != null && onOutgoingFinished != null) {
        val finished by rememberUpdatedState(onOutgoingFinished)
        // LAUNCH KEY: only the anim identity. viewport is deliberately NOT a key — it is a Rect
        // rebuilt on every window/insets change, which would cancel this effect mid-close and
        // (before the finally below) skip `finished`, leaving the outgoing window's Task surface
        // frozen full-screen over the launcher. Rapid parallel A->B->C interrupts make this race
        // easy to hit; finished must therefore run on EVERY exit path, including cancellation.
        LaunchedEffect(anim) {
            val closeSpecs = specsFor(LaunchDirection.Closing)
            try {
                coroutineScope {
                    val radiusJob = launch {
                        motion.radius.animateTo(
                            0f,
                            initialVelocity = anim.initialVelocity?.radius ?: motion.radius.velocity,
                            animationSpec = closeSpecs.radius,
                        )
                    }
                    try {
                        motion.geometry.animateTo(
                            0f,
                            initialVelocity = anim.initialVelocity?.geometry ?: motion.geometry.velocity,
                            animationSpec = closeSpecs.geometry,
                        )
                    } finally {
                        radiusJob.cancel()
                    }
                }
            } finally {
                // Always retire the outgoing, even if the spring was cancelled by a re-compose,
                // a new parallel window, or the surface being removed. finishOutgoing is
                // identity-guarded, so a redundant call from a stale effect is harmless.
                finished(anim)
            }
        }
    }
    val frame by remember(controller, session, direction, viewport, motion) {
        derivedStateOf {
            // On close, land on this window's captured return origin (scroll-follow for the
            // foreground via currentOrigin; frozen at handoff for an outgoing window), mapped to
            // the workspace scale. On open, start from the press-time rect.
            val origin = if (direction == LaunchDirection.Closing) {
                anim?.returnOrigin ?: controller.currentOrigin(session)
            } else session.origin
            // Foreground closing: deliver the raw finger drag as a post-lerp top offset so it is
            // never scaled down by the geometry spring (fixes "跟手但卡在顶部内侧"). An outgoing
            // window has a frozen returnOrigin and must NOT consume the foreground's live drag.
            val dragOffset = if (direction == LaunchDirection.Closing && !isOutgoing) {
                controller.closeDragOffset
            } else 0f
            // ONextBox `motion?.geometry?.value ?: 1f`：motion 非空时读它自己的值；predictive
            // 手势期间（anim=null）回落 1f 全屏，由外层 predictive transform 负责缩放。
            val geo = motion?.geometry?.value ?: 1f
            val computed = windowFrame(
                origin = origin,
                viewport = viewport,
                geometryProgress = geo,
                radiusProgress = motion?.radius?.value ?: 1f,
                direction = direction,
                // ONextBox parity: an outgoing window keeps its ORIGINAL alpha direction, so it
                // stays opaque while collapsing and fades only once small — no two full-size
                // pages fighting during a parallel handoff ("返回A途中点B 两界面同时铺开").
                alphaDirection = motion?.alphaDirection ?: direction,
                extraTopOffset = dragOffset,
                extraLeftOffset = if (direction == LaunchDirection.Closing && !isOutgoing) {
                    controller.homePagerXOffset()
                } else 0f,
            )
            val nowMs = System.currentTimeMillis()
            if (nowMs - controller.lastFrameDiagLogMs >= 90L) {
                controller.lastFrameDiagLogMs = nowMs
                SharedAnimLog.d(
                    "SharedAnim",
                    "frame.dir=${direction} originTop=${"%.0f".format(origin.top)} srcTop=${"%.0f".format(origin.top - viewport.top)} geo=${"%.3f".format(geo)} frameTop=${"%.0f".format(computed.top)} frameH=${"%.0f".format(computed.height)} drag=${"%.0f".format(dragOffset)}",
                    SharedAnimLog.Category.INTERACTION,
                )
            }
            computed
        }
    }
    // Closing hit layer (ONextBox FeatureLaunchQueueHitLayer). Only the FOREGROUND window drives
    // the Home list's scroll state; outgoing leashes accept a tap to promote themselves (A→B→A)
    // but never scroll, so parallel windows cannot multiply the delta. The hit layer is mounted
    // BELOW as a frame-sized child of the root box — its `scrollable` consumes drags with Compose's
    // native touch-slop + fling + nestedScroll. Taps are deliberately NOT consumed on the
    // foreground window: the still-composed Home scene beneath receives them first in Compose's
    // bottom-up Main pass (ONextBox hit regions -> onOpen), so a RETURN never reverses back open.
    // Outside the frame nothing is mounted either, so events fall through to the real Home card.
    val homeScrollState = if (direction == LaunchDirection.Closing && !isOutgoing) {
        controller.currentHomeScrollState()
    } else null
    // Predictive back applies a finger-paced C17 collapse transform to the whole leash: the window
    // shrinks toward the swipe edge and offsets vertically with the touch delta. On commit the
    // controller keeps this same motion alive and springs ITS OWN progress back to 0 on the reset
    // spring (400/1), while the inner geometry independently closes on the close spring (160/0.84).
    // The outer transform is applied verbatim — never blended onto `geometry`. That blend was the
    // bug: it froze the outer transform at its last hand frame and detached the window from the
    // finger. ONextBox's C17FeatureWindowLayer applies the transform directly.
    val backMotion = controller.predictiveBackMotion ?: anim?.predictive
    // ONextBox C17FeatureWindowLayer 严格对齐：只要 predictiveBackMotion 非空（手势中与
    // commit 回弹期间都算），外层窗口固定 clip=true 并按 WINDOW_CORNER_DP 裁成圆角卡片。
    // 这正是 predictive 关闭中途 handoff 时不能让旧 Task 页以全屏、无遮罩、未裁剪形态透出的关键：
    // 之前 CSE 用 clip=predictiveGestureActive（commit 后为 false），回弹中的 predictive 层带着
    // 半幅页面越过手势边缘时不再被裁，叠在新页面下方形成「无遮罩全屏旧页面」。对齐 ONextBox
    // 固定裁剪后，窗口在任何阶段都保持圆角卡片语义，不会漏出完整页面。
    val predictiveModifier = if (backMotion != null) {
        Modifier.graphicsLayer {
            val transform = backMotion.toC17Transform(viewport, density.density)
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = transform.translationX
            translationY = transform.translationY
            transformOrigin = TransformOrigin(0f, 0f)
            shape = RoundedCornerShape(WINDOW_CORNER_DP.dp)
            clip = true
        }
    } else Modifier
    // The closing hit layer is a frame-sized CHILD (mounted after the task surface below), not a
    // full-screen modifier: its bounds ARE the window rect, so `scrollable` consumes drags exactly
    // on the window and everything outside falls through to the Home cards beneath. It carries the
    // predictive transform is applied ONLY to the visual subtree (icon plate + task content).
    // The closing hit layer is mounted on a SEPARATE, untransformed sibling root below — mirroring
    // ONextBox's FeatureLaunchQueueHitLayer, independent of C17FeatureWindowLayer's predictive
    // graphicsLayer. If the scrollable hit layer sat INSIDE the scaled/translated layer, Compose
    // would inverse-map pointer coordinates through that per-frame-changing transform, and the
    // card's own settle displacement would leak into the list scroll delta ("卡片位移串到滚动").
    // On the stable root the hit layer consumes pure screen-space drags.
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(predictiveModifier)) {
        // C17 "source plate" — ONextBox's C17FeatureWindowIcon. The real card hid its pixels
        // (alpha=0, layout slot kept) and this root-level plate takes over its visual while the
        // window grows. It lives OUTSIDE the scroll container, so it scales/translates freely
        // without being clipped. Visible while the task surface is not yet opaque; the opaque task
        // then paints over the exact same frame rect, giving a seamless card -> page fade-in.
        // Icon surface ONLY — mounted BELOW the stable chrome, so a shrinking card on the way back
        // passes UNDER the nav bar / top bar instead of covering them (ONextBox Icon surface).
        // 收缩态顶栏透出替身卡片 bug 的真正根因：leashPlateBackdropDraw 是普通字段，
        // 只有 foreground 的 opening 阶段注入，其余阶段（closing / predictive / detail 停留）
        // 从不主动清空。fd7e536 只加了 direction 判断，但 lambda 仍嵌在 `taskAlpha < 1f`
        // 块内——predictive /commit 阶段 taskAlpha 变化会重组，却因不在 opening 而不注入，
        // 于是 opening 残留的那张接近全屏的退出页快照继续被收缩态顶栏 backdrop 采样，
        // 表现为「顶栏背景后面显示替身卡片、定在屏幕最顶上、与替身卡片同时销毁」。
        // 修复：由唯一的 foreground Icon surface 在**每次组合**都明确「注入或清空」——
        // 只有 opening 且非 predictive、plate 可见时才注入；其余一切状态立刻置空。
        // outgoing 窗口完全不碰这个字段，避免误清 foreground 的激活注入。
        if (surface == SharedWindowSurface.Icon && !isOutgoing) {
            val snapshotNow = anim?.snapshot ?: controller.activeSnapshot
            val shouldInjectPlate = backMotion == null &&
                direction == LaunchDirection.Opening &&
                snapshotNow != null && frame.taskAlpha < 1f
            if (shouldInjectPlate) {
                val snapshot = snapshotNow
                // Preserve the snapshot's own aspect ratio so the plate scales uniformly instead of
                // being rubber-stretched onto the morphing frame's changing aspect ratio.
                val sourceAspect = if (snapshot.height > 0) {
                    snapshot.width.toFloat() / snapshot.height.toFloat()
                } else 0f
                controller.leashPlateBackdropDraw = {
                    val f = frame
                    val pw = f.width.roundToInt().coerceAtLeast(1)
                    val ph = (if (sourceAspect > 0f) pw / sourceAspect else f.height).roundToInt().coerceAtLeast(1)
                    // The plate itself is drawn FULLY OPAQUE on screen (its Box has no alpha; only the
                    // Task surface above it fades via taskAlpha). The page backdrop must therefore
                    // capture the plate at FULL opacity too — using taskAlpha here made the injected
                    // plate fade out exactly as the window shrank toward the card (closing geo -> 0
                    // => taskAlpha -> 0), so the frosted top bar sampled nothing and the plate passed
                    // under it crisp — "替身卡片不被 topbar 模糊". Paint exactly what is on screen.
                    drawImage(
                        image = snapshot,
                        dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()),
                        dstSize = IntSize(pw, ph),
                    )
                }
            } else {
                // 非注入阶段立刻清空，杜绝任何 opening 残留被后续收缩态顶栏采样。
                controller.leashPlateBackdropDraw = null
            }
        }

        if (surface == SharedWindowSurface.Icon && frame.taskAlpha < 1f) {
            // Read the snapshot in composition so a newly captured bitmap subscribes this layer.
            // Outgoing windows carry their OWN card snapshot; the foreground reads the controller's.
            val snapshot = anim?.snapshot ?: controller.activeSnapshot
            // frame geometry is already in window PIXELS (it comes from boundsInWindow), so it
            // must NOT be multiplied by density again — ONextBox's `rect.width.toDp().roundToPx()`
            // is a px→dp→px round-trip that lands back on the same pixel value. Multiplying here
            // inflated every plate ~density× and constrainWidth clamped it to full-screen width,
            // which is why the card stretched and never landed at its real size.
            // Preserve the snapshot's own aspect ratio so the plate scales uniformly instead of
            // being rubber-stretched onto the morphing frame's changing aspect ratio.
            val sourceAspect = remember(snapshot) {
                if (snapshot != null && snapshot.height > 0) {
                    snapshot.width.toFloat() / snapshot.height.toFloat()
                } else 0f
            }
            // PLATE SIZE DIAGNOSTIC: if the captured bitmap was clipped by LazyColumn to only the
            // visible strip (e.g. 366x208), sourceAspect ~1.76 and frame.width/sourceAspect ~208 —
            // a plate whose top=-208 then has its bottom at y=0 (whole card painted above screen).
            // frame.height (449) is the un-clipped full card rect and is what the plate MUST use.
            val nowMs = System.currentTimeMillis()
            if (nowMs - controller.lastPlateDiagLogMs >= 120L) {
                controller.lastPlateDiagLogMs = nowMs
                SharedAnimLog.d(
                    "SharedAnim",
                    "plate.size snap=${if (snapshot != null) "${snapshot.width}x${snapshot.height}" else "null"} aspect=${"%.3f".format(sourceAspect)} frameW=${"%.0f".format(frame.width)} frameH=${"%.0f".format(frame.height)} oldPlateH=${"%.0f".format(if (sourceAspect > 0f) frame.width / sourceAspect else frame.height)}",
                    SharedAnimLog.Category.INTERACTION,
                )
            }
            // PROBLEM 3 FIX: the plate must be allowed to travel OUTSIDE the viewport as the list
            // scrolls the source card off-screen. Do NOT clamp its size with constrainWidth/Height
            // (the parent is fillMaxSize, so those clamp to the screen bounds) and do NOT clip it to
            // the viewport — placeWithLayer coordinates may be negative / beyond the screen. The
            // only clip is the card's own interpolated corner radius.
            // PROBLEM 1 FIX: place the plate with a plain `.offset` + `.size` instead of a custom
            // `layout { placeWithLayer(...) }`. placeWithLayer puts the child inside a layout node
            // whose own bounds are only (width,height) at the parent's origin; combined with the
            // node-level `.clip()` this truncated the plate as soon as `frame.top` went negative
            // (card scrolled past the TOP of the screen) — exactly "卡在屏幕上边缘 / 移不到 topbar
            // 上侧". An `offset` accepts negative/large coordinates and is never clipped by its
            // own bounds, so the plate now follows the frozen origin + scroll compensation all the
            // way out of the viewport (ONextBox's C17FeatureWindowIcon uses this same offset form).
            // SIZE: the plate IS the card's own snapshot, so it must keep the SNAPSHOT's aspect
            // ratio and scale uniformly with frame.width. `frame` morphs the Task surface (the real
            // detail page) from the card rect to full screen, so its aspect is deliberately stretched
            // toward the viewport ratio (width ~366->390, height 383->502). Sizing the plate to
            // frame.width x frame.height forced the fixed-ratio snapshot into that ever-narrower
            // rect; Crop then scaled it up by the height ratio (~1.3x) and cropped both sides —
            // "所有卡片替身等比例放大". Deriving height from the snapshot aspect keeps the plate a
            // uniform, uncropped copy of the card. Safe now that the snapshot is complete
            // (capture.scope confirmed 366x383); the old 208px-strip case that motivated
            // frame.height no longer occurs.
            val plateWidth = frame.width.roundToInt().coerceAtLeast(1)
            val plateHeight = if (sourceAspect > 0f) {
                (frame.width / sourceAspect).roundToInt().coerceAtLeast(1)
            } else frame.height.roundToInt().coerceAtLeast(1)
            Box(
                modifier = Modifier
                    .offset { IntOffset(frame.left.roundToInt(), frame.top.roundToInt()) }
                    .size(
                        width = with(density) { plateWidth.toDp() },
                        height = with(density) { plateHeight.toDp() },
                    )
                    .graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha },
            ) {
                // Clip + backing colours live on an INNER box sized exactly to the plate. The clip
                // therefore only rounds the plate's own corners and never trims its position in the
                // viewport. A preference/setting row's snapshot is transparent (its background is
                // painted by the parent COUI Card, outside the captured node); the two backing
                // layers reproduce the real row's colour. Opaque card snapshots cover them fully.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 非对称圆角：M3E 卡片组首/尾大圆角、中间小圆角，起飞时严格匹配源卡片形状。
                        .clip(
                            RoundedCornerShape(
                                frame.topCornerDp.dp,
                                frame.topCornerDp.dp,
                                frame.bottomCornerDp.dp,
                                frame.bottomCornerDp.dp,
                            )
                        )
                        .background(COUITheme.colorScheme.surface)
                        .background(COUITheme.colorScheme.cardBackground),
                ) {
                    if (snapshot != null) {
                        // The plate container is sized to frame.width x frame.height, whose ASPECT
                        // RATIO changes on every animation frame (card ratio -> full-viewport ratio).
                        // FillBounds rubber-stretches the fixed-ratio snapshot onto that changing
                        // aspect => "所有卡片替身异常拉伸". Crop keeps the snapshot's own aspect
                        // (uniform scale, centered crop), so it fills the plate WITHOUT distortion.
                        // This mirrors the Task surface, which also uses a uniform scale + clip.
                        Image(
                            bitmap = snapshot,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }
        }
        // Task surface ONLY — mounted ABOVE the stable chrome so the real page covers the nav bar
        // while open, exactly like ONextBox's Task surface. Its hit layer must also sit above the
        // chrome, otherwise the navbar would swallow window taps during a return.
        if (surface == SharedWindowSurface.Task) {
        // ONextBox's C17FeatureWindowLayer: the task surface is laid out at the animated frame's
        // exact rect (via a left/top offset + fixed size), clipped to the interpolated corner
        // radius, and its CONTENT is measured at full viewport size then scaled down uniformly.
        // The uniform scale + viewport-sized content is what makes it a coherent layer clip
        // instead of a squashed window: the page keeps its full-screen geometry and is only
        // revealed through a shrinking, corner-clipped window frame.
        // TOP-EDGE FIX (same class of bug already fixed on the Icon plate above): a `.layout` node
        // whose own bounds are only (width,height) at the parent's origin, with the child moved by
        // `placeWithLayer(frame.left, frame.top)` and a node-level `.clip = true`, CLIPS the child
        // as soon as frame.top goes negative. When the source card is scrolled partly above the
        // screen (top < 0), the whole detail surface got cropped to y>=0 — the page looked like it
        // was "pushed down into the screen". `placeWithLayer` positions the content relative to a
        // fixed (0,0)-(width,height) clip window, so a negative top slides the CONTENT out from
        // under that window instead of moving the window with it. Placing the whole node with
        // `.offset { IntOffset(frame.left, frame.top) }` MOVES the node (and its clip) together, so
        // the corner clip stays glued to the plate at any negative/large coordinate — exactly the
        // fix that made the Icon plate cross the top edge. The inner Layout now places its
        // viewport-sized, uniformly-scaled content at (0,0) inside this node.
        Box(
            modifier = Modifier
                .offset { IntOffset(frame.left.roundToInt(), frame.top.roundToInt()) }
                .size(
                    width = with(density) { frame.width.roundToInt().toDp() },
                    height = with(density) { frame.height.roundToInt().toDp() },
                )
                .graphicsLayer {
                    alpha = frame.taskAlpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .graphicsLayer {
                    // 非对称圆角，与 Icon plate 同口径：M3E 卡片组首尾大圆角、中间小圆角。
                    shape = RoundedCornerShape(
                        frame.topCornerDp.dp,
                        frame.topCornerDp.dp,
                        frame.bottomCornerDp.dp,
                        frame.bottomCornerDp.dp,
                    )
                    clip = true
                }
                // ONextBox C17FeatureWindowLayer (FeatureWindowMotion.kt:496-503): while CLOSING,
                // the real page surface swallows every pointer in the Initial pass so the detail
                // content's own clickable/scrollable (Main pass, requireUnconsumed) can never steal
                // the gesture from the sibling hit layer. This is why a return-drag scrolls the Home
                // list instead of the detail page reacting underneath. Opening never consumes.
                .then(
                    if (direction == LaunchDirection.Closing) {
                        Modifier.pointerInput(Unit) {
                            // `awaitEachGesture`'s receiver is AwaitPointerEventScope, the same
                            // scope ONextBox's `awaitPointerEventScope` block provides — so this
                            // is the identical "consume every pointer in Initial pass" loop.
                            awaitEachGesture {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial)
                                        .changes.forEach { it.consume() }
                                }
                            }
                        }
                    } else Modifier,
                )
                .background(COUITheme.colorScheme.surface),
        ) {
            Layout(
                content = {
                    Box(
                        Modifier
                            .fillMaxSize()
                            // Report the FIRST real content frame of a cold-opening foreground
                            // window. The controller gates its opening spring on this signal so a
                            // freshly-composed movable tree (first card tap) is laid out before the
                            // animation advances — no "spring runs but nothing renders" stall. The
                            // controller's `session === s` guard makes repeat calls harmless.
                            .onGloballyPositioned {
                                if (!isOutgoing && direction == LaunchDirection.Opening) {
                                    controller.markContentReady(session)
                                }
                            },
                    ) { content() }
                },
                modifier = Modifier.fillMaxSize(),
            ) { measurables, constraints ->
                // Measure content at the full viewport, then apply ONE uniform scale (derived from
                // width only) at place time. ONextBox does this so the detail page never stretches
                // to match a changing aspect ratio — the corner-clipped frame does the revealing.
                val child = measurables.single().measure(
                    Constraints.fixed(
                        viewport.width.roundToInt().coerceAtLeast(1),
                        viewport.height.roundToInt().coerceAtLeast(1),
                    )
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    child.placeWithLayer(0, 0) {
                        val scale = frame.width / viewport.width
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            }
        }
        } // end if (surface == Task) — visual subtree done
        } // end visual subtree Box (predictive-transformed)

        // Closing hit layer (ONextBox FeatureLaunchQueueHitLayer). Mounted on the STABLE root,
        // OUTSIDE the predictive-transformed visual Box — exactly like ONextBox's hit layer at
        // Root.kt, independent of the window's predictive graphicsLayer. Two regions:
        //  * frame-sized `scrollable` — consumes drags with pure screen deltas to drive the Home
        //    list (touch-slop + fling + nestedScroll); the card's settle displacement can't leak.
        //  * CARD-sized tap region at the source card's origin rect — ONextBox's per-card hit
        //    region (`featureLaunchHitRegions`): a tap THERE interrupts the retreat and reopens.
        //  Everything outside both regions falls through to the real Home cards beneath.
        if (surface == SharedWindowSurface.Task && direction == LaunchDirection.Closing) {
            // ─────────────────────────────────────────────────────────────────────────────
            // 单个、全屏、边界恒定的 hit 节点（对齐 ONextBox 的 FeatureLaunchQueueHitLayer 常驻思想）。
            //
            // 为什么必须全屏 + 边界恒定（这是"抽搐"的真正根因）：
            //   上一轮把 frame 触摸节点从 `.layout{placeWithLayer}` 改成 `.offset { frame.left/top }`，
            //   frame 每帧都随回落弹簧变化 → 节点布局边界每帧移动。Modifier.scrollable 用「节点局部
            //   坐标」算 drag delta，节点一移动就产生虚假 delta → 滚动 Home → currentOrigin() 的滚动
            //   补偿改变 → frame 再移动 → 节点再移动…… 正反馈自激，表现为替身到顶栏附近来回"抽搐"。
            //   解法：hit 节点铺满全屏且从不随 frame 移动（fillMaxSize，无 offset/layout 位移），
            //   scrollable 拿到的是纯屏幕 delta，彻底切断这条 feedback 环。
            //
            // 为什么这样滑"当前卡片"也能消费：
            //   全屏节点覆盖整个屏幕，窗口/卡片/窗口外任何位置的拖动都命中同一个 scrollable，
            //   统一驱动 Home 列表——不再有"卡片区域挡住下层 scrollable"的问题。
            //
            // 点击与滑动的仲裁：用一个自定义 pointerInput 取代重叠的 card tap 节点。它在 Main pass
            //   观察 down→up，只有「位移在 touch-slop 内」才算点击；一旦超过 slop 就判定为拖动，
            //   直接 return 让 scrollable 独占手势（不会既滚又重开）。落点必须位于源卡片 rect 内
            //   才触发重开，否则把点击消费掉（不穿透到下面的 Home 卡片，避免退出动画期间误触
            //   打开新详情）。这样 ONextBox 的「同节点 scrollable + tap 共存」语义完全对齐。
            // ─────────────────────────────────────────────────────────────────────────────
            val returnOrigin = anim?.returnOrigin ?: controller.currentOrigin(session)
            // The plate's visual position now carries the raw drag as a post-lerp offset, so the
            // re-open hit region must follow the SAME offset or a tap on the dragged card would
            // miss it. Outgoing windows carry a frozen origin and no live drag (offset = 0).
            val hitDragOffset = if (!isOutgoing) controller.closeDragOffset else 0f
            val cardLeft = returnOrigin.hitLeft - viewport.left
            val cardTop = returnOrigin.hitTop - viewport.top + hitDragOffset
            val cardWidth = returnOrigin.hitWidth.coerceAtLeast(returnOrigin.restingWidth)
            val cardHeight = returnOrigin.hitHeight.coerceAtLeast(returnOrigin.restingHeight)
            // ONextBox FeatureLaunchQueueHitLayer (FeatureWindowMotion.kt:637-640): the overlay is a
            // SIBLING of the page, so its scroll events never reach the page's own nestedScroll chain.
            // Drive the same TopAppBarState explicitly via a COUIScrollBehavior connection — otherwise
            // the top bar stays frozen (its expand/collapse state cannot be adjusted) while the window
            // retreats. Outgoing windows do not scroll, so only the foreground needs this.
            // 直接驱动页面顶栏真实使用的 nestedScrollConnection（COUI / M3E 各自注册），
            // 不再硬编码 COUIScrollBehavior —— 否则 M3E 下驱动的是页面根本不读的 COUI state。
            val homeAppBarConnection = if (!isOutgoing) controller.currentHomeAppBarConnection() else null
            // 底栏自动隐藏：hit layer 是兄弟覆盖层，滚动增量不会经过页面自己的
            // navBarObserveConnection，这里按相同的 UserInput consumed.y 口径补报。
            val navBarScrollConnection = remember(controller) {
                object : NestedScrollConnection {
                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (source == NestedScrollSource.UserInput && consumed.y != 0f) {
                            controller.onHomeScrollDelta(consumed.y)
                        }
                        return Offset.Zero
                    }
                }
            }
            // ONextBox FeatureLaunchQueueHitLayer (FeatureWindowMotion.kt:619-687), verbatim:
            // a full-screen stable hit layer with ONE native `scrollable` driving the same real
            // Home list state (reverseDirection = true) plus a per-card `detectTapGestures`. Touch
            // slop arbitration is Compose-native — a drag beyond slop is left to `scrollable`, a tap
            // within slop fires onTap. NO headless overscroll connection, NO owner isolation, NO raw
            // dy accumulator: ONextBox has none of those, and they were the up/down twitch source.
            // Scrolling past an edge simply stops — there is no rubber-band during the close, exactly
            // as in ONextBox (COUI's overScrollVertical is a draw-only effect on the real list and
            // never feeds the plate or this overlay).
            Box(
                Modifier
                    .fillMaxSize()
                    // ONextBox FeatureLaunchQueueHitLayer (FeatureWindowMotion.kt:640): nestedScroll
                    // wraps the whole hit layer so the overlay's scroll drives the SAME app bar the
                    // page reads — the bar keeps collapsing/expanding during the retreat, instead of
                    // freezing. Must precede `scrollable` so it receives the consumed delta.
                    .then(
                        if (homeAppBarConnection != null) {
                            Modifier.nestedScroll(homeAppBarConnection)
                        } else Modifier
                    )
                    .then(Modifier.nestedScroll(navBarScrollConnection))
                    .then(
                        if (homeScrollState != null) {
                            Modifier.scrollable(
                                state = homeScrollState,
                                orientation = Orientation.Vertical,
                                // ONextBox FeatureLaunchQueueHitLayer (FeatureWindowMotion.kt:665):
                                // reverseDirection = true, finger direction drives the Home list.
                                reverseDirection = true,
                            )
                        } else Modifier
                    )
                    // ONextBox FeatureLaunchQueueHitLayer: detectTapGestures handles tap/slop
                    // arbitration natively. A drag beyond touch-slop is NOT consumed here — it falls
                    // through to the sibling `scrollable` (vertical) or the Home pager (horizontal),
                    // so "tap vs scroll" and "tap vs pager" need no hand-rolled three-way gate.
                    .pointerInput(anim) {
                        detectTapGestures { pos ->
                            // Only a tap INSIDE the source card rect interrupts the retreat. detectTapGestures
                            // already guarantees the finger stayed within slop, so `pos` is the tap point.
                            val inCard = pos.x >= cardLeft && pos.x <= cardLeft + cardWidth &&
                                pos.y >= cardTop && pos.y <= cardTop + cardHeight
                            SharedAnimLog.d(
                                "SharedAnim",
                                "hit.result=tap inCard=$inCard pos=(${pos.x.toInt()},${pos.y.toInt()}) cardRect=[${cardLeft.toInt()},${cardTop.toInt()},${(cardLeft + cardWidth).toInt()},${(cardTop + cardHeight).toInt()}]",
                                SharedAnimLog.Category.INTERACTION,
                            )
                            if (inCard) {
                                if (isOutgoing) {
                                    if (anim != null) controller.promoteOutgoing(anim)
                                } else {
                                    controller.requestReopenFromCard()
                                }
                            } else if (!isOutgoing) {
                                // Tap OUTSIDE the source card during the closing animation: the foreground
                                // detail content covers the screen and its own clickable swallows the tap
                                // before it can reach the Home card beneath. Do a DETERMINISTIC hit-test:
                                // node-local -> window coords, then let the matched Home card fire its real
                                // click (seed + open -> handoffAndOpen parallel A->B). No match = no-op.
                                controller.hitTestAndOpenCard(
                                    pos.x + viewport.left,
                                    pos.y + viewport.top,
                                )
                            }
                        }
                    }
            )
        }
    } // end stable root (hit layer on untransformed root; visual subtree above carries predictive transform)
}

/** Rounds the window layer to the interpolated corner radius. Kept separate so `clip` re-reads the
 * frame each frame without re-measuring the child. */
/**
 * Applies the C17 "source scene" treatment to whatever sits behind the leash: scale 1 -> 0.9 and
 * fade-out. Mirrors ONextBox's C17StableBaseSceneLayer geometry/alpha tracks.
 *
 * scale 1→[SOURCE_SCALE] + alpha 1→0 + blur 0→[SOURCE_BLUR_DP] 的几何/淡出/模糊；
 * 模糊挂在叶子层确保生效，chrome 层施加同款模糊，scrim 由 MainActivity 根背景 workspace
 * 统一盖在全部背景之上，前景 Task leash 窗口不受影响。
 */
@Composable
internal fun SharedElementSourceTransform(
    controller: SharedElementController,
    active: Boolean,
    // 阶段二（包菜式分层）：这一层读「自己容器」的 progress。Home entry 传 Route.Home，
    // 详情页 base 传各自 route。null 时回退到全局活动容器（兼容旧调用）。二级→三级时 Home
    // 容器保持已下沉态、二级容器独立下沉，两级互不干扰。
    sinkRoute: com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route? = null,
    content: @Composable () -> Unit,
) {
    val progressFor: (Int) -> Float = { which ->
        if (sinkRoute != null) {
            when (which) {
                0 -> controller.scaleProgressFor(sinkRoute)
                1 -> controller.alphaProgressFor(sinkRoute)
                else -> controller.blurProgressFor(sinkRoute)
            }
        } else {
            when (which) {
                0 -> controller.workspaceScaleProgress()
                1 -> controller.workspaceAlphaProgress()
                else -> controller.workspaceBlurProgress()
            }
        }
    }
    // 模糊放在最外层（不随 scale 缩小）并向四周溢出 2*radius（blurWithOverflow）：
    // 普通 Modifier.blur 的离屏 buffer 被裁在 Activity 内容矩形内，边缘一圈糊不到
    // overlay；溢出 buffer + Unbounded 边缘让模糊核采样到 Activity 边界之外的像素，
    // 整块 overlay 连续被糊，前景 leash 窗口仍画在本层之外保持清晰。
    val blurProgress = if (active) progressFor(2).coerceIn(0f, 1f) else 0f
    val transformed = if (active) {
        var m: Modifier = Modifier
        if (blurProgress > 0f) {
            m = m.blurWithOverflow((SOURCE_BLUR_DP * blurProgress).dp)
        }
        m = m
            .graphicsLayer {
                alpha = 1f - progressFor(1).coerceIn(0f, 1f)
                // ModulateAlpha 只在着色阶段乘 alpha，不建离屏合成层，避免把 COUI 材质压平。
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .graphicsLayer {
                val scale = lerp(1f, SOURCE_SCALE, progressFor(0).coerceIn(0f, 1f))
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin.Center
            }
        m
    } else Modifier
    // 被本 transform 包裹的 base scene（Home / 被覆盖的详情页）里的卡片会被 scale 到 0.9，
    // 其 reportCardClick 需要把 boundsInWindow() 反算回静止尺寸。标记 true；leash 的 Task
    // surface 不套本函数，保持默认 false，避免二级页卡片被错误反算放大。
    androidx.compose.runtime.CompositionLocalProvider(LocalSourceSceneScaled provides true) {
        Box(Modifier.fillMaxSize().then(transformed)) { content() }
    }
}

/** Measures the host viewport in window coordinates. */
internal fun Modifier.reportViewport(onBounds: (androidx.compose.ui.geometry.Rect) -> Unit): Modifier =
    onGloballyPositioned { onBounds(it.boundsInWindow()) }

/** Convert a px offset to IntOffset via the current density. */
internal fun Float.pxToDpOffset(density: androidx.compose.ui.unit.Density) = (this / density.density)
