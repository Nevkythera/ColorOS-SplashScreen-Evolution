package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Orchestrates the C17-style shared-element transition on top of Navigation3.
 *
 * Ported feature-for-feature from ONextBox's Root controller. Three things matter for the "desktop"
 * feel and were the missing pieces in earlier ports:
 *
 * 1. INTERRUPTION — opening and closing share ONE set of Animatable tracks. A back press while the
 *    opening spring is still running just retargets those same tracks to 0; Animatable keeps the
 *    live value AND velocity, so the window reverses from its exact current frame (no snap/park).
 *    Animation jobs are scheduled (cancel-old / start-new) instead of awaited inside a blocking
 *    `collect`, so a new direction can interrupt the previous one immediately.
 * 2. RETURN-TO-ORIGIN — the tapped card keeps reporting its window rect while the transition runs
 *    (onGloballyPositioned). [liveOrigin] is that latest value, so a closing window lands back on
 *    wherever the card has scrolled to, not the frozen press-time rect ("从哪来回哪去").
 * 3. SOURCE ESCAPE — [activeSourceKey] tells the source card to hide its pixels (alpha=0) while its
 *    geometry slot is preserved. The visual is carried by a root-level floating leash that is a
 *    sibling of the scroll container, so its scale/translation is never clipped by the list.
 */
@Stable
class SharedElementController {
    /** Master switch from Settings. */
    var enabled by mutableStateOf(true)

    /** Full host bounds, measured once; the leash interpolates the card rect toward this. */
    var viewport by mutableStateOf(Rect.Zero)

    /** The active launch: route + the captured source-card rectangle. */
    var session by mutableStateOf<LaunchSession?>(null)
        private set

    /** The running foreground animation, or null at rest / in the settled-open state. */
    var animation by mutableStateOf<LaunchAnimation?>(null)
        private set

    /**
     * Windows that are closing in parallel while a NEW window opens on top — ONextBox's
     * `outgoingFeatureAnimations`. Each owns its own [LaunchMotion] (geometry/radius) and self-drives
     * to 0 inside its leash Composable, independent of the foreground's springs. This is what makes
     * "close A while opening B" show both windows animating instead of one hard-cutting.
     */
    val outgoingAnimations = mutableStateListOf<LaunchAnimation>()

    /** Gesture-owned predictive-back progress (snapped from BackEvent, never spring-driven). */
    var predictiveBackMotion by mutableStateOf<PredictiveBackMotion?>(null)
        private set

    /** Coroutine scopes injected by the host. */
    var predictiveScope: kotlinx.coroutines.CoroutineScope? = null
    var animationScope: kotlinx.coroutines.CoroutineScope? = null

    /** Set when the destination Nav entry has actually placed its readiness marker. */
    var readySession by mutableStateOf<LaunchSession?>(null)
        private set

    /**
     * Set when the floating window's REAL detail tree has laid out its first frame. On a cold
     * first tap the movableContent tree is composed for the very first time (network-backed detail
     * screen, images, many nodes); if the opening spring runs before that first frame, the window
     * animates while nothing is drawn yet — a visible "动画在算但不渲染" stall. A gated spring waits
     * for this signal so the very first frame already shows real content. Interrupt/parallel/
     * predictive-commit paths already have the tree cached and skip the gate.
     */
    var contentReadySession by mutableStateOf<LaunchSession?>(null)
        private set

    fun markContentReady(s: LaunchSession) {
        if (session === s) contentReadySession = s
    }

    /** True during the handoff frame so the nav entry renders a marker instead of the real tree. */
    var suppressTransition by mutableStateOf(false)
        private set

    /** Source card rectangle per route, so a back transition can land on the same card. */
    val origins = mutableMapOf<Route, LaunchOrigin>()

    /**
     * Latest window rect of the source card currently feeding the transition. Continuously
     * refreshed by the card's onGloballyPositioned, so closing follows scroll ("从哪来回哪去").
     */
    var liveOrigin by mutableStateOf<LaunchOrigin?>(null)
        private set

    /**
     * Home 列表在源卡片最后一次 onGloballyPositioned 上报时的滚动偏移。卡片随列表滚出视口被
     * LazyColumn 回收后回调停止、liveOrigin 冻结在屏幕边缘；此后用 (当前滚动 - 该值) 补偿冻结
     * 的 origin，替身才能继续随列表移出屏幕上/下边缘（ONextBox `atGridPosition` 等价手段）。
     */
    private var scrollAtSourceMeasure: Int? = null
    private var lastOriginLogMs = 0L
    private var lastPredictiveLogMs = 0L

    /**
     * Continuous HorizontalPager position (page index + offset fraction), written from MainActivity
     * every frame. While a closing leash runs, the Home page holding the source card can slide out
     * sideways under the finger; the returning window must translate by the SAME amount or its
     * landing x stays on the old screen position ("落点错位"). [homePagerPageAtLaunch] is the anchor
     * captured when the leash launches, so the compensation is purely the pager displacement since
     * then. Decays to zero at full-screen in [windowFrame] so the foreground detail never shifts.
     */
    var homePagerPage by mutableFloatStateOf(0f)
    private var homePagerPageAtLaunch = 0f

    /** Horizontal pager displacement (px) to compensate a closing window's landing left. */
    fun homePagerXOffset(): Float = -(homePagerPage - homePagerPageAtLaunch) * viewport.width
    /** Rapid-switch diagnostic: the launch-time pager anchor, exposed read-only for logging. */
    val homePagerPageAtLaunchDebug: Float get() = homePagerPageAtLaunch
    /** Throttle for per-frame frame-geometry diagnostics (open + close). */
    var lastFrameDiagLogMs = 0L
    /** Throttle for the Icon-plate size diagnostic (snapshot aspect vs frame). */
    var lastPlateDiagLogMs = 0L
    /** Throttle for the capture-layer DrawScope size diagnostic. */
    var lastCaptureDiagLogMs = 0L

    /**
     * Closing return anchor. At the first closing frame we lock {card rect, list scroll}; every
     * later frame is anchor + (currentScroll - anchorScroll). We must NOT read [liveOrigin] per frame:
     * the source card's boundsInWindow is clamped to the viewport edge when LazyColumn recycles it,
     * and onGloballyPositioned fires repeatedly at the edge, so base.top jumps (0/12/47/...) while
     * scrollAtSourceMeasure is refreshed — double compensation -> jitter, and the plate sticks at
     * the top bar. ONextBox's atGridPosition uses exactly one anchor + scroll, never a live rect.
     */
    private var closeAnchor: LaunchOrigin? = null
    private var closeAnchorSession: LaunchSession? = null

    /**
     * SINGLE landing coordinate source — ONextBox `gridPosition` equivalent. The plate follows the
     * Home list's REAL continuous window position, captured once at close-lock and re-read every
     * frame: `closeDragOffset = now - anchor` (window coordinates; scroll-up decreases both).
     * One source, monotonic, item-recycle-proof, and
     * naturally includes fling; past an edge the list stops consuming so the plate stops with it
     * (exactly how ONextBox's `returnOrigin.atGridPosition(gridPosition)` behaves — it never reads
     * the overscroll layer translation, which is a `placeWithLayer` draw-only displacement).
     *
     * This REPLACED two fighting sources: (a) an unbounded raw-finger-dy accumulator and (b) an
     * independent COUI headless-overscroll offset. Their two gated hand-offs oscillated at the edge
     * (osPx -109 -> -27 -> -1 -> -20 -> -71) and accumulated across sessions (dragPx -225), which
     * was the "边缘偏移/错位/抽搐" bug.
     */
    private var closeScrollAnchorPx: Float? = null
    /**
     * The scrollbar offset at the SAME instant [closeScrollAnchorPx] was locked. Used ONLY to
     * extrapolate the source card's window top after LazyColumn recycles it (cardTrueTop then
     * returns null): `anchorTop - (scrollNow - anchorScroll)` keeps the SAME window-coordinate
     * space and direction, so the plate never jumps when the source card leaves visibleItemsInfo.
     */
    private var closeScrollAnchorScroll: Float? = null
    /**
     * TopAppBarState.displayedHeightOffset at the SAME instant the close anchor was locked. ONextBox's
     * `gridPosition` comes from the grid container's `localToWindow`, which moves with BOTH scrolling
     * and the collapsing toolbar. Our `cardTrueTop = homeListWindowTop(frozen) + itemOffset` captures
     * scrolling in itemOffset but NOT the toolbar collapse (homeListWindowTop is frozen during the
     * leash and itemOffset is relative to the content area). A collapsing bar shrinks Scaffold's
     * innerPadding.top, lifting the whole list content area by `-displayedHeightOffset`; add that delta
     * so the plate follows the card when the top bar folds/unfolds during the close.
     *
     * CRITICAL — use DISPLAYED, not [io.github.suqi8.coui.kmp.basic.TopAppBarState.heightOffset]:
     * COUI's TopAppBarLayout measures the bar (and thus Scaffold innerPadding.top / the list content
     * origin) from `displayedHeightOffset`, a critically-damped spring that TRAILS the instantaneous
     * heightOffset. During a finger-paced close the bar lags behind heightOffset, so compensating with
     * heightOffset left a residual lag — "替身跟随手指但没算 topbar 阻尼、有细微位移误差". Match the exact
     * value the card's layout actually follows.
     */
    private var closeAnchorAppBarOffset: Float? = null

    /**
     * Raw scrollbar estimate, in "scroll amount" space (grows as content scrolls up).
     *
     * 必须读 [homeScrollStates]（关闭 hit layer 实际驱动的同一个 ScrollableState），而不是
     * [homeLazyLists]。NevaX 的 tab 注册 LazyListState，两个 map 里是同一对象，读哪个都一样；
     * 但本项目的功能卡片页用普通 ScrollState（Column + verticalScroll），只进 homeScrollStates、
     * 从不在 homeLazyLists 里。若读后者会恒为 null，closeDragOffset 永远是 0，
     * 替身卡片便不再跟随手指/列表位移。
     */
    private fun rawScrollOffsetPx(): Float? =
        homeScrollStates[activeHomeTab]?.scrollIndicatorState?.scrollOffset?.toFloat()

    /**
     * Current visible Home tab's DRAWN top app bar offset (negative when collapsed), or 0.
     * displayedHeightOffset includes COUI's critically-damped follow spring — the exact value the
     * top bar's measured height (and hence the list content origin / card) actually follows.
     */
    private fun currentAppBarOffset(): Float = homeAppBarStates[activeHomeTab]?.displayedHeightOffset ?: 0f

    /** Drop the closing anchor so the next closing frame re-locks from the then-current state. */
    private fun invalidateCloseAnchor() {
        closeAnchor = null
        closeAnchorSession = null
        closeScrollAnchorPx = null
        closeScrollAnchorScroll = null
        closeAnchorAppBarOffset = null
    }

    /**
     * The active Home list's CONTINUOUS scroll position in layout px — ONextBox's `gridPosition`
     * equivalent, read every animated frame.
     *
     * ONextBox reports the launcher grid's REAL window position via `onGloballyPositioned {
     * localToWindow(Offset.Zero) }` and translates the return origin by the delta on every frame.
     * That is a true, monotonic, pixel-exact value that tracks the compositor 1:1.
     *
     * `ScrollIndicatorState.scrollOffset` (= avgItemSize * firstVisibleIndex + firstVisibleOffset)
     * is only an ESTIMATE for the scrollbar: its `avgItemSize` is an average, so whenever a card's
     * real height differs (header rows, spacing, the "load more" footer, dynamic text) the value
     * drifts and JUMPS as `firstVisibleIndex` advances — that jump is the residual "上下抽搐" seen
     * while scrolling during the close animation, even after removing the overscroll term.
     *
     * Prefer the SOURCE CARD's real, un-clipped layout top ([cardTrueTop]) — the exact analogue of
     * ONextBox's grid position: `layoutInfo.visibleItemsInfo.offset` is the item's true content
     * coordinate, continuous across recycles and independent of any draw-layer overscroll. Fall
     * back to the scrollbar estimate only before the list window-top has been calibrated (first
     * frame) or the source card is no longer in `visibleItemsInfo`.
     */
    private fun homeScrollPositionPx(): Float? {
        val key = activeSourceKey
        if (key != null) {
            val trueTop = cardTrueTop(key)
            if (trueTop != null && trueTop.isFinite()) return trueTop
            // Source card has been recycled by LazyColumn (no longer in visibleItemsInfo).
            // NEVER fall back to raw scrollIndicatorState.scrollOffset: that is a scroll AMOUNT
            // (grows as content scrolls up) in a DIFFERENT coordinate space/direction than the
            // cardTrueTop window coordinate above (shrinks as content scrolls up). Mixing them
            // flips the plate's travel direction and, because the value is an average-item-size
            // estimate, jumps whenever firstVisibleIndex crosses an item — exactly the "落点偏移
            // /抽搐 with uneven card heights" bug. Instead extrapolate from the locked window-top
            // anchor with the scroll delta: SAME space, SAME direction, continuous across recycles.
            val anchorTop = closeScrollAnchorPx
            val anchorScroll = closeScrollAnchorScroll
            val scrollNow = rawScrollOffsetPx()
            if (anchorTop != null && anchorScroll != null && scrollNow != null) {
                return anchorTop - (scrollNow - anchorScroll)
            }
        }
        return null
    }

    /** Stable key of the source card feeding the current transition; drives pixel hiding. */
    var activeSourceKey by mutableStateOf<String?>(null)
        private set

    /**
     * Rectangle reported by the card that was just tapped. [open] consumes it on the next push.
     * A plain navigation (button / non-card) leaves this null and gets a normal push.
     */
    var pendingOrigin: LaunchOrigin? = null
    var pendingSourceKey: String? = null

    /**
     * Pixel snapshot of the tapped card, captured at click time. Consumed together with
     * [pendingOrigin] and painted by the leash's source plate so the card's real visuals fly out.
     */
    var pendingSnapshot: ImageBitmap? = null

    /**
     * The snapshot currently owned by the leash. Kept alive for the whole transition so the source
     * plate can paint the exact card pixels mixed out as the task surface fades in.
     *
     * The bitmap is captured at POINTER DOWN (before COUI's press-tint spring paints), so it is a
     * clean interaction-free frame — no press highlight baked in — while still being a plain bitmap
     * the leash paints without re-composing the card (no image reload / no jank).
     */
    var activeSnapshot by mutableStateOf<ImageBitmap?>(null)
        private set

    /**
     * ONextBox `rememberChromeBlurBackdrop(backgroundLayer)` parity: how the CURRENT foreground
     * shared-element plate must be drawn into a page backdrop so the top bar's frosting blurs it.
     * Set every frame by the leash (which owns the plate geometry), read by the activity-level
     * [LocalLeashPlateBackdrop] provider inside `rememberPageBackdrop`'s capture. Null while idle
     * (no leash) => the backdrop records only the page, unchanged. A plain field (not Compose state)
     * because the backdrop re-records every frame and must always read the latest plate geometry.
     */
    var leashPlateBackdropDraw: (DrawScope.() -> Unit)? = null

    /**
     * Per-card snapshot store — OWNER-ISOLATED (rapid A<->B switching). Captures are asynchronous:
     * a stale capture from card A can land AFTER card B became the foreground and overwrite a single
     * global activeSnapshot with A's pixels ("快照串到别的替身"). Every bitmap is therefore stored
     * under its source key; the foreground plate only reads the bitmap belonging to the CURRENT
     * foreground window's key, and a late capture for a superseded card can never repaint it.
     */
    private val snapshotsByKey = mutableMapOf<String, ImageBitmap>()

    /** The snapshot captured for [key], if any. Used as a fallback when launch read a null pending. */
    fun snapshotFor(key: String?): ImageBitmap? = key?.let { snapshotsByKey[it] }

    /**
     * Publish a pointer-down capture for [key]. The bitmap is always stored under its own key so a
     * later promotion of that same card can recover it. It becomes the visible [activeSnapshot] /
     * the one-shot [pendingSnapshot] ONLY when [key] is still the source the transition is showing
     * / about to launch. A late capture for a superseded key updates the store but cannot poison
     * the current window (the串台 race). [key]==null is the legacy untagged path: write both as
     * before, since there is no owner to fence against.
     */
    fun publishCapturedSnapshot(key: String?, bitmap: ImageBitmap) {
        if (key != null) {
            snapshotsByKey[key] = bitmap
            if (key == activeSourceKey) activeSnapshot = bitmap
            if (key == pendingSourceKey) pendingSnapshot = bitmap
        } else {
            pendingSnapshot = bitmap
            activeSnapshot = bitmap
        }
    }

    /**
     * Seed ONLY the plate snapshot for [key] from the closing hit-target capture — never
     * [pendingSnapshot] (a one-shot consumed by open() on the NEXT tap; an async stale write there
     * would poison that tap). Like [publishCapturedSnapshot], key-fenced so a superseded card's late
     * capture cannot strand its pixels on the new foreground plate.
     */
    fun seedPlateSnapshot(key: String?, bitmap: ImageBitmap) {
        if (key != null) {
            snapshotsByKey[key] = bitmap
            if (key == activeSourceKey) activeSnapshot = bitmap
        } else {
            activeSnapshot = bitmap
        }
    }

    /** Whether the detail route has actually been pushed onto the nav back stack. */
    var detailPushed by mutableStateOf(false)
        private set

    // ONextBox FeatureLaunchMotion 架构：geometry/radius 归每个动画自己持有的 LaunchMotion
    // （见 LaunchAnimation.motion），foreground 与 outgoing 一视同仁。打断 / handoff 时通过
    // `animation.copy(...)` 复用同一个 motion 对象，value 与 velocity 天然连续，不会再出现
    // 「foreground 用全局 track、outgoing 用新建 motion」两套真相源打架导致的页面叠加。
    // 只有 workspace 的 scale/alpha/blur 是全局 track（对齐 ONextBox 的 featureWorkspace*Progress）。
    val workspaceScale = Animatable(0f)
    val workspaceAlpha = Animatable(0f)
    val blur = Animatable(0f)

    /** Navigation hooks injected by the host so this class never touches the back stack directly. */
    var onPush: (Route) -> Unit = {}
    var onPop: () -> Unit = {}

    /** Handle of the currently scheduled (cancellable) animation coroutine. */
    private var animationJob: Job? = null

    val activeRoute: Route? get() = animation?.session?.route ?: session?.route
    val leashActive: Boolean get() = animation != null || session != null ||
        predictiveBackMotion != null || outgoingAnimations.isNotEmpty()

    /** True while the floating leash owns the real detail tree; the Nav entry must show a marker. */
    fun owns(route: Route): Boolean =
        session?.route == route || animation?.session?.route == route ||
            outgoingAnimations.any { it.session.route == route } ||
            (predictiveBackMotion != null && session?.route == route)

    /**
     * Whether a back gesture should be intercepted right now. True for a settled detail route,
     * AND during an OPENING animation (the destination isn't pushed to the back stack until the
     * open spring finishes, so a plain `backStack.last == activeRoute` check fails mid-open).
     * Excludes Closing (the hit layer owns gestures then). Used by the root PredictiveBackHandler
     * to stay enabled across the whole open->settled boundary so a gesture started mid-open is not
     * swallowed when the animation ends.
     */
    fun backInterceptable(topRoute: Any?): Boolean =
        session != null &&
            animation?.direction != LaunchDirection.Closing &&
            (animation?.direction == LaunchDirection.Opening ||
                topRoute == activeRoute || predictiveBackMotion != null)

    /** An outgoing window still owns this route's source card (keep it hidden until it lands). */
    fun outgoingOwnsSource(key: String): Boolean =
        outgoingAnimations.any { it.sourceKey == key }

    /**
     * Origin a closing window should land on: the latest reported rect, never the stale one.
     *
     * 卡片随 Home 列表滚出视口被回收后 onGloballyPositioned 停止，[liveOrigin] 冻结在屏幕边缘。
     * 用「当前滚动 - 最后一次上报时的滚动」补偿冻结 rect 的 top，替身才能继续随列表移出屏幕，
     * 而不是卡在上下边缘 —— ONextBox `returnOrigin.atGridPosition(gridPosition)` 等价手段。
     */
    fun currentOrigin(s: LaunchSession): LaunchOrigin {
        // Lock the landing rect on the first closing frame of THIS session. Use the card's TRUE
        // resting geometry (not the press/visual rect that launchOriginFrom shrinks by pressScale)
        // so the window lands at the card's real size — this is the "落点缩放不对" fix. The anchor
        // is captured once and never re-read from liveOrigin, so a recycled/clamped card rect
        // cannot inject a jump.
        if (closeAnchorSession !== s || closeAnchor == null) {
            // CRITICAL — anchor from the CLEAN click-time origin, never from liveOrigin.
            // s.origin is captured at pointer-down while the Home scene is still unscaled, so its
            // resting geometry is the true full-size rect. liveOrigin / origins[route], by contrast,
            // are continuously overwritten by onSourceMeasured() with boundsInWindow() readings
            // taken WHILE the closing leash keeps Home sunk by SharedElementSourceTransform
            // (TransformOrigin.Center, scale lerp(1, SOURCE_SCALE=0.9)). Those readings are scaled:
            //   366 -> 329 (= x0.9), 262 -> 236, and a top card's top is pushed toward the center
            //   (=> "落点往下偏移"). Locking them produced exactly the 329/366 jitter and the
            //   top-edge droop seen in the logs. ONextBox's toReturnOrigin applies workspaceScale
            //   FORWARD from a clean resting rect; it never lets a scaled rect define the target.
            // Scroll-follow during closing is carried by the SINGLE gridPosition-equivalent source
            // ([closeScrollAnchorPx] + [homeScrollPositionPx]), so the clean static origin + scroll
            // delta is both correct and free of scale pollution.
            val clean = s.origin
            val base = if (clean.restingWidth > 0f && clean.restingHeight > 0f) {
                clean
            } else {
                // ONextBox useReturnOrigin: a return target must be a CLEAN full-size resting rect.
                // `origins`/`liveOrigin` are continuously overwritten by onSourceMeasured() with
                // boundsInWindow() readings taken WHILE the leash keeps Home sunk (scale 0.9), and
                // `session.origin` is the press-scale-compressed rect. Using either raw produced a
                // landing plate SMALLER than the real card after a parallel interrupt (A->B->A),
                // where the first tap's compressed rect is reused. toReturnOrigin(1f) restores the
                // untransformed resting geometry (pressScale=1) from whichever fallback we take.
                (origins[s.route] ?: liveOrigin)?.toReturnOrigin(1f, viewport) ?: clean
            }
            closeAnchor = base.copy(
                left = base.restingLeft,
                top = base.restingTop,
                width = base.restingWidth,
                height = base.restingHeight,
                pressScale = 1f,
            )
            // ONextBox `atGridPosition` uses the gridTop CAPTURED IN THE ORIGIN at press time as
            // the baseline: landing = origin + (currentGrid - capturedGrid). The plate's final top
            // is `origin.top + closeDragOffset`, so for it to land on the card's current position
            // we NEED closeDragOffset = now - origin.top — i.e. the anchor MUST be the click-time
            // origin.top, the SAME value `closeAnchor.top` was just locked from.
            //
            // BUG (community feed y-offset): this anchor used to be `homeScrollPositionPx()` re-read
            // at close-LOCK time. Between the tap and that lock the workspace sinks and (on the
            // uneven-height community LazyList) the calibrated `homeListWindowTop` drifts, so the
            // lock-time reading differs from the clean click-time restingTop by a constant delta.
            // That delta became a permanent `drag` term => the plate landed a fixed number of px
            // above/below the card. Using the click-time origin.top here removes it entirely.
            closeScrollAnchorPx = closeAnchor!!.top
            closeScrollAnchorScroll = rawScrollOffsetPx()
            closeAnchorAppBarOffset = currentAppBarOffset()
            closeAnchorSession = s
            SharedAnimLog.d(
                "SharedAnim",
                "anchor.lock route=${s.route::class.simpleName} top=${"%.0f".format(closeAnchor!!.top)} left=${"%.0f".format(closeAnchor!!.left)} w=${"%.0f".format(closeAnchor!!.width)} h=${"%.0f".format(closeAnchor!!.height)} gridAnchor=${"%.0f".format(closeScrollAnchorPx ?: Float.NaN)}",
                SharedAnimLog.Category.INTERACTION,
            )
        }
        val anchor = closeAnchor!!
        val drag = closeDragOffset
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastOriginLogMs >= 80L) {
            lastOriginLogMs = nowMs
            SharedAnimLog.d(
                "SharedAnim",
                "origin.drag dragPx=${"%.0f".format(drag)} gridNow=${"%.0f".format(homeScrollPositionPx() ?: Float.NaN)} anchorTop=${"%.0f".format(anchor.top)}",
                SharedAnimLog.Category.INTERACTION,
            )
        }
        // The drag is deliberately NOT folded into origin.top any more. Doing so let windowFrame's
        // `lerp(srcTop, 0, physical)` scale it by `physical`, so a fast close spring crushed the
        // displacement. The plate offset is now delivered through [closeDragOffset] and added by the
        // leash to the FINAL frame top, fully 1:1 and unbounded on all four edges. The anchor is a
        // pure, drag-free static rect — matching ONextBox's frozen return origin.
        return anchor
    }

    /**
     * The plate's post-lerp window offset — ONextBox `atGridPosition` expressed as a window delta.
     * `now - anchor` in WINDOW coordinates: list content scrolls up => the source card's window top
     * decreases => the plate rises (negative offset). ONE monotonic, unbounded-on-normal-scroll,
     * list-clamped-at-edge source. No raw finger dy, no overscroll term, no separate gate — those
     * extra sources were the oscillation/错位 bug.
     *
     * ONextBox parity — SINGLE source. ONextBox shifts the plate via
     * `origin.atGridPosition(gridPosition)` using ONLY the grid's real layout position; there is no
     * overscroll in ONextBox at all, so the plate deliberately does NOT rubber-band. The headless
     * COUI overscroll spring and its background translationY were removed to match that exactly —
     * feeding a second displacement source into the plate double-counted delta while scrolling the
     * close animation and oscillated it up/down ("上下抽搐"). The plate stays locked to the clean
     * origin + real scroll.
     */
    val closeDragOffset: Float
        get() {
            if (animation?.direction != LaunchDirection.Closing) return 0f
            val anchor = closeScrollAnchorPx ?: return 0f
            val now = homeScrollPositionPx() ?: return 0f
            // ONextBox `origin.atGridPosition(gridPosition)`: the plate follows the source card by
            // (current grid position - captured grid position). Both are WINDOW coordinates that
            // DECREASE as content scrolls up, so scrolling up (now < anchor) moves the plate UP
            // (negative offset) — exactly matching the card. `extraTopOffset` is added 1:1 to the
            // final frame top. The old `-(now - anchor)` was correct only for the former
            // scroll-AMOUNT source (which GREW on scroll-up); after switching the source to
            // cardTrueTop (window coordinate) the sign must flip, or the plate travels OPPOSITE
            // to the card — the residual "落点偏移".
            //
            // ONextBox `gridPosition` = the grid container's localToWindow, so it ALSO moves with
            // the collapsing toolbar. `now - anchor` here only covers scrolling (cardTrueTop uses
            // a frozen homeListWindowTop + itemOffset relative to the content area). When the top
            // bar folds during the close, Scaffold shrinks innerPadding.top and lifts the whole list
            // content area by -displayedHeightOffset (the DRAWN, spring-trailing offset the card's
            // layout actually follows); add that DELTA so the plate follows the card vertically,
            // including COUI's damping spring. Collapsing => negative => delta negative => plate
            // rises, matching the lifted card.
            val appBarDelta = currentAppBarOffset() - (closeAnchorAppBarOffset ?: 0f)
            return (now - anchor) + appBarDelta
        }

    /**
     * Fingerprint of the active Home list's REAL scroll geometry. Unlike raw finger dy — which
     * keeps accumulating while the list content is rubber-band clamped past its top/bottom edge
     * (overscroll) — this value only changes when the list actually scrolls. The closing hit layer
     * gates its raw-dy plate compensation on this: when the list is overscrolled and the source
     * card is stationary, the returning plate must NOT keep flying off screen with the finger.
     * Returns null when no list is registered, in which case callers keep the unbounded behaviour.
     */
    fun homeScrollGeometry(): Long? {
        val list = homeLazyLists[activeHomeTab] ?: return null
        return (list.firstVisibleItemIndex.toLong() shl 32) or
            (list.firstVisibleItemScrollOffset.toLong() and 0xffffffffL)
    }

    /** Continuous rect report from a card. Only the transition's own source is accepted. */
    fun onSourceMeasured(key: String, origin: LaunchOrigin) {
        if (!leashActive || activeSourceKey != key) return
        liveOrigin = origin
        // 记住这次上报对应的列表滚动位置，供卡片回收后推算其已移出视口的真实坐标。
        scrollAtSourceMeasure = currentHomeScrollState()?.scrollIndicatorState?.scrollOffset
        activeRoute?.let { origins[it] = origin }
    }

    /**
     * Three independent source-scene progress tracks, verbatim from ONextBox's
     * `launchWorkspaceScaleProgress` / `launchWorkspaceAlphaProgress` /
     * `launchWorkspaceBlurProgress`.
     */
    fun workspaceScaleProgress(): Float =
        (predictiveBackMotion?.c17WindowScale() ?: workspaceScale.value).coerceIn(0f, 1f)

    fun workspaceAlphaProgress(): Float =
        (predictiveBackMotion?.c17WindowScale() ?: workspaceAlpha.value).coerceIn(0f, 1f)

    fun workspaceBlurProgress(): Float =
        (predictiveBackMotion?.c17WindowScale() ?: blur.value).coerceIn(0f, 1f)

    /**
     * Begin a predictive back for the settled detail page. Pops the destination before the first
     * progress frame so home is prepared beneath the finger-following window.
     */
    fun startPredictiveBack(): PredictiveBackMotion? {
        val s = session ?: return null
        if (animation != null || predictiveBackMotion != null) return null
        predictiveBackMotion?.progressJob?.cancel()
        val motion = PredictiveBackMotion()
        suppressTransition = true
        predictiveBackMotion = motion
        // predictive 返回一开始就撤掉替身卡片的 backdrop 注入：手势会让窗口缩小，
        // 若 opening 残留的 lambda 继续存在，收缩态顶栏会采样到那张退出页快照。
        // 由 leash 每次组合做「注入或清空」是主修复，这里在状态转换点再即时清一次。
        leashPlateBackdropDraw = null
        detailPushed = false // route is popped below; a commit must not pop it again
        onPop()
        return motion
    }

    suspend fun updatePredictiveBack(motion: PredictiveBackMotion, event: BackEventCompat) {
        if (predictiveBackMotion !== motion) return
        motion.updatePointer(event)
        motion.progressJob?.cancel()
        motion.progress.snapTo(event.progress.coerceIn(0f, 1f))
        // Predictive gesture diagnostics (native semantics: raw field names, bare values).
        // The previous logs only covered the closing hit-layer drag (dragPx), which is why a
        // gesture-back with dragPx=0 looked like "nothing happened" — the transform lives here.
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastPredictiveLogMs >= 80L) {
            lastPredictiveLogMs = nowMs
            val td = if (motion.startTouchY.isNaN() || motion.touchY.isNaN()) 0f else motion.touchY - motion.startTouchY
            val t = motion.toC17Transform(viewport, 1f)
            SharedAnimLog.d(
                "SharedAnim",
                "predictive p=${"%.3f".format(motion.progress.value)} " +
                    "c17p=${"%.3f".format(motion.c17Progress())} " +
                    "touchDelta=${"%.0f".format(td)} " +
                    "edge=${motion.swipeEdge} " +
                    "scale=${"%.3f".format(t.scale)} " +
                    "tx=${"%.0f".format(t.translationX)} " +
                    "ty=${"%.0f".format(t.translationY)} " +
                    "viewport=${"%.0fx%.0f".format(viewport.width, viewport.height)}",
                SharedAnimLog.Category.INTERACTION,
            )
        }
    }

    /**
     * Commit: the hand-follow window revealed some amount. The inner close leash continues toward
     * the source card while the OUTER transform springs its own progress back to 0 in parallel.
     */
    suspend fun commitPredictiveBack(motion: PredictiveBackMotion) {
        if (predictiveBackMotion !== motion) return
        motion.progressJob?.cancel()
        val initialVelocity = motion.progress.velocity
        motion.progress.stop()
        val s = session ?: return
        val workspaceStart = motion.c17WindowScale()
        workspaceScale.snapTo(workspaceStart)
        workspaceAlpha.snapTo(workspaceStart)
        blur.snapTo(workspaceStart)
        predictiveBackMotion = null
        suppressTransition = true
        // ONextBox beginFeatureClose 的 else 分支（predictive 期间 foreground 为 null）：
        // 新建带独立 motion 的 closing animation，initialGeometry=1f、alphaDirection=Closing。
        // workspace 已 snap 到 finger-follow scale，故 interrupted/preserveWorkspace 均为 true，
        // 让 animate() 不再重置 workspace、也不 snap geometry（motion 初值即 1f）。
        animation = LaunchAnimation(
            s, LaunchDirection.Closing,
            motion = LaunchMotion(1f, alphaDirection = LaunchDirection.Closing),
            predictive = motion,
            interrupted = true,
            preserveWorkspace = true,
        )
        motion.progressJob = predictiveScope?.launch {
            motion.progress.animateTo(
                targetValue = 0f,
                initialVelocity = initialVelocity,
                animationSpec = spring(
                    dampingRatio = PREDICTIVE_RESET_DAMPING,
                    stiffness = PREDICTIVE_RESET_STIFFNESS,
                    visibilityThreshold = 0.0005f,
                ),
            )
        }
    }

    /** Cancel: spring the window back to full screen and restore the detail route. */
    fun cancelPredictiveBack(motion: PredictiveBackMotion) {
        if (predictiveBackMotion !== motion) return
        val s = session ?: return
        motion.progressJob?.cancel()
        motion.progressJob = predictiveScope?.launch {
            val initialVelocity = motion.progress.velocity
            motion.progress.stop()
            motion.progress.animateTo(
                targetValue = 0f,
                initialVelocity = initialVelocity,
                animationSpec = spring(
                    dampingRatio = PREDICTIVE_RESET_DAMPING,
                    stiffness = PREDICTIVE_RESET_STIFFNESS,
                    visibilityThreshold = 0.0005f,
                ),
            )
            if (predictiveBackMotion === motion && animation == null) {
                onPush(s.route)
                detailPushed = true
                predictiveBackMotion = null
                suppressTransition = false
            }
        }
    }

    /**
     * Called when a card is tapped. Returns true when the transition took over navigation.
     */
    fun launch(
        route: Route,
        origin: LaunchOrigin,
        key: String?,
        snapshot: ImageBitmap?,
    ): Boolean {
        if (!enabled || viewport.width <= 0f || viewport.height <= 0f) return false
        // Anchor the closing-window x compensation to the pager position at launch time. Any
        // sideways pager travel while this leash runs is then subtracted from the landing left.
        homePagerPageAtLaunch = homePagerPage
        SharedAnimLog.d(
            "SharedAnim",
            "launch.open route=${route::class.simpleName} originTop=${"%.0f".format(origin.top)} originLeft=${"%.0f".format(origin.left)} originH=${"%.0f".format(origin.height)} vpTop=${"%.0f".format(viewport.top)} vpLeft=${"%.0f".format(viewport.left)}",
            SharedAnimLog.Category.INTERACTION,
        )
        // ONextBox's "exit then re-open the SAME feature" interrupt: a closing leash owns input,
        // but a tap on that same feature must reverse the running leash in place instead of being
        // swallowed. Reuse the shared Animatables (value + captured velocity) and flip direction,
        // exactly like `openFeatureSubPageFromMain`'s running-Closing branch (see Root.kt).
        val running = animation
        if (running != null && running.direction == LaunchDirection.Closing &&
            running.session.route == route
        ) {
            reopenRunning(snapshot, running)
            return true
        }
        // ONextBox's parallel windows: a tap on a DIFFERENT window while a leash owns the screen
        // does not get swallowed. Transfer the current foreground into `outgoingAnimations` as a
        // closing window (carrying its live frame + velocity) and open the new window on top. Both
        // then animate at once — "close A while opening B". A→B→A promotes an existing outgoing
        // window back to the foreground, reusing its motion (no duplicate/ghost trees).
        if (leashActive) {
            if (activeRoute == route) return true // same window: opening owns input, swallow
            handoffAndOpen(route, origin, key, snapshot)
            return true
        }
        origins[route] = origin
        liveOrigin = origin
        scrollAtSourceMeasure = currentHomeScrollState()?.scrollIndicatorState?.scrollOffset
        invalidateCloseAnchor()
        activeSourceKey = key
        // KEY-FENCED: a pointer-down capture may still be in flight when open() read a null
        // pendingSnapshot. Prefer this tap's snapshot, else the bitmap already captured for
        // THIS key (never a global/stale one from a superseded card).
        activeSnapshot = snapshot ?: snapshotFor(key)
        // ONextBox 首次打开：新建独立 motion(initialGeometry=0f, alphaDirection=Opening)，
        // 不复用任何旧 track。foreground 与 outgoing 从此统一由「动画自带的 motion」驱动。
        // workspace 三条仍是全局 track，同步 snap 到 0 让桌面从静止态开始下沉（UNDISPATCHED
        // 保证首帧读到 0f，不会因为上一次遗留的 1f 直接闪到全屏）。
        animationScope?.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            workspaceScale.snapTo(0f)
            workspaceAlpha.snapTo(0f)
            blur.snapTo(0f)
        }
        val s = LaunchSession(route, origin)
        session = s
        animation = LaunchAnimation(
            s, LaunchDirection.Opening,
            motion = LaunchMotion(0f, alphaDirection = LaunchDirection.Opening),
        )
        return true
    }

    /**
     * "Close the current window while opening [route]" — ONextBox's `openFeatureSubPageFromMain`
     * different-mode branch. The old foreground becomes a self-driven outgoing closing window
     * (carrying its exact current frame + velocity via a fresh [LaunchMotion]); the new route
     * becomes the foreground opening. The global workspace tracks are preserved so the desktop
     * never pops back out between the two windows.
     */
    private fun handoffAndOpen(
        route: Route, origin: LaunchOrigin, key: String?, snapshot: ImageBitmap?,
    ) {
        // A→B→A: promote an outgoing window of this route back to the foreground instead of
        // creating a second owner (prevents duplicate/ghost movable trees).
        val resumed = outgoingAnimations.lastOrNull { it.session.route == route }
        if (resumed != null) {
            outgoingAnimations.remove(resumed)
            // ONextBox 复用 resumed.motion 对象本身（copy 时 value/velocity 已连续），
            // 不再 snap 到全局 track —— 全局 geometry/radius 已随 per-animation 架构移除。
            // KEY-FENCED restore: set the owner key FIRST so any in-flight capture for this card
            // is accepted, then pick this window's OWN pixels — this tap's snapshot, else the store
            // slot for its key, else the snapshot frozen when it went outgoing. NEVER fall back to
            // a bare activeSnapshot (that was the previous foreground's card -> 串台).
            activeSourceKey = key ?: resumed.sourceKey
            activeSnapshot = snapshot ?: snapshotFor(activeSourceKey) ?: resumed.snapshot
            origins[route] = origin
            liveOrigin = origin
            scrollAtSourceMeasure = currentHomeScrollState()?.scrollIndicatorState?.scrollOffset
            invalidateCloseAnchor()
            // RAPID-SWITCH LANDING FIX: the tap that resumed this outgoing window may be at a DIFFERENT
            // card position than the first launch (the Home list scrolled while A→B→A). Reusing
            // resumed.session kept its STALE origin, so the next close anchored there -> landing drift.
            // Build a fresh session with the NEW tap origin; the movable tree is keyed by ROUTE
            // (detailTrees) and owns() checks session.route, so tree reuse is unaffected.
            val resumedSession = resumed.session.copy(origin = origin)
            session = resumedSession
            if (detailPushed) { onPop(); detailPushed = false }
            suppressTransition = true
            animation = LaunchAnimation(
                resumedSession, LaunchDirection.Opening,
                // ONextBox `motion = resumedAnimation?.motion` — 复用同一对象，反向不换 motion。
                motion = resumed.motion,
                interrupted = true,
                initialVelocity = LaunchVelocity(
                    geometry = resumed.motion.geometry.velocity,
                    radius = resumed.motion.radius.velocity,
                    workspace = workspaceScale.velocity,
                    blur = blur.velocity,
                ),
                preserveWorkspace = true,
            )
            return
        }

        // 1. Freeze the current foreground into an outgoing closing window — STRICT ONextBox
        // parity (`outgoingFeatureAnimations += activeAnimation.copy(direction = Closing, ...)`).
        // The CRITICAL fix: reuse the SAME motion object the foreground owned. Its geometry/radius
        // Animatable already carries the exact current frame + velocity (and, for a predictive
        // commit, its alphaDirection=Closing). The previous CSE code BUILT A FRESH
        // `LaunchMotion(alphaDirection = Opening)` from the global track's snapshot — that forked
        // the closing frame into a second, independently-driven motion whose alpha curve fought the
        // outer predictive transform, leaving a full-screen, unclipped copy of the previous page
        // stranded beneath the newly opened one. One animation, one motion, copied not rebuilt.
        val activeAnim = animation
        // ONextBox `stableSession` fallback: a settled detail (runningAnimation == null) still
        // needs a leash to close out when a new card is tapped. Construct the same synthetic
        // foreground (initialGeometry=1f, alphaDirection=Closing) it would have used.
        val effectiveAnim = activeAnim ?: session?.let { st ->
            LaunchAnimation(
                st, LaunchDirection.Opening,
                motion = LaunchMotion(1f, alphaDirection = LaunchDirection.Closing),
                interrupted = true,
                preserveWorkspace = true,
            )
        }
        val handingPredictive = predictiveBackMotion ?: activeAnim?.predictive
        SharedAnimLog.d(
            "SharedAnim",
            "handoff crossover=${handingPredictive != null} out=${session?.route?.let { it::class.simpleName }} in=${route::class.simpleName} geo=${"%.3f".format(effectiveAnim?.motion?.geometry?.value ?: 1f)}",
            SharedAnimLog.Category.INTERACTION,
        )
        if (effectiveAnim != null) {
            val current = effectiveAnim.session
            // ONextBox Root.kt:1743-1749 — drop STALE outgoing of the SAME route first, so two
            // leash owners never fight over one movableContent tree during rapid A->B->C switching.
            val staleSameRoute = outgoingAnimations.filter { it.session.route == current.route }
            if (staleSameRoute.isNotEmpty()) {
                outgoingAnimations.removeAll(staleSameRoute)
                staleSameRoute.forEach { it.predictive?.progressJob?.cancel() }
            }
            // Reuse effectiveAnim.motion verbatim via copy() — value + velocity + alphaDirection
            // all continue from the frame actually on screen, exactly like ONextBox.
            outgoingAnimations.add(
                effectiveAnim.copy(
                    direction = LaunchDirection.Closing,
                    returnOrigin = currentOrigin(current),
                    sourceKey = activeSourceKey,
                    snapshot = snapshotFor(activeSourceKey) ?: activeSnapshot,
                    interrupted = true,
                    initialVelocity = LaunchVelocity(
                        geometry = effectiveAnim.motion.geometry.velocity,
                        radius = effectiveAnim.motion.radius.velocity,
                        workspace = workspaceScale.velocity,
                        blur = blur.velocity,
                    ),
                    preserveWorkspace = true,
                    predictive = handingPredictive,
                )
            )
        }
        // 2. Cancel only the foreground spring job. The predictive progress rebound started at
        // commit keeps running on the SAME motion object handed to the outgoing leash — no cancel,
        // no restart: one motion, one rebound (ONextBox semantics).
        animationJob?.cancel()
        predictiveBackMotion = null
        if (detailPushed) { onPop(); detailPushed = false }

        // 3. Establish the new foreground opening with its OWN fresh motion (initialGeometry=0f,
        // alphaDirection=Opening). The GLOBAL workspace tracks are NOT reset — they stay sunk
        // while both windows run, exactly like ONextBox's preserveWorkspace.
        origins[route] = origin
        liveOrigin = origin
        scrollAtSourceMeasure = currentHomeScrollState()?.scrollIndicatorState?.scrollOffset
        invalidateCloseAnchor()
        // KEY-FENCED: owner key first, then this tap's own pixels (or the store slot for its key).
        activeSourceKey = key
        activeSnapshot = snapshot ?: snapshotFor(key)
        val s = LaunchSession(route, origin)
        session = s
        suppressTransition = true
        animation = LaunchAnimation(
            s, LaunchDirection.Opening,
            motion = LaunchMotion(0f, alphaDirection = LaunchDirection.Opening),
            preserveWorkspace = true,
        )
    }

    /**
     * An outgoing window finished closing on its own (called from its leash).
     * ONextBox Root.kt:1427-1432 — identity-guarded, cancel the handed predictive rebound, then
     * remove. A stale finish from a window that was already promoted back / replaced must not
     * evict a NEWER outgoing occupying the same slot (that left a full-screen closing page frozen
     * over the launcher during rapid A->B->C switching).
     */
    fun finishOutgoing(anim: LaunchAnimation) {
        if (outgoingAnimations.none { it === anim }) return
        anim.predictive?.progressJob?.cancel()
        outgoingAnimations.remove(anim)
    }

    /**
     * A tap delivered to a still-closing parallel window: promote it back to the foreground and
     * reverse its motion in place (A→B→A). The route currently on top is transferred to outgoing
     * first, so both windows keep animating — ONextBox's resume-existing-outgoing branch.
     */
    fun promoteOutgoing(anim: LaunchAnimation) {
        if (!outgoingAnimations.remove(anim)) return
        // LANDING FIX: this path is called directly from the leash hit layer, NOT via launch(), so
        // the horizontal-pager anchor would otherwise stay at the LAST window's page (B) while we
        // are promoting a DIFFERENT card's window (A) back to foreground. Re-anchor to the page
        // currently under the finger — the outgoing card is visible on it, so its page is now
        // homePagerPage. Without this, A's close applies B's pager displacement -> x landing drift.
        homePagerPageAtLaunch = homePagerPage
        // Move whatever is currently foreground into outgoing as well (unless it is the same route).
        val top = session
        if (top != null && top.route != anim.session.route) {
            // ONextBox Root.kt:1743-1749 parity — drop any stale outgoing of the SAME route before
            // freezing the transferred foreground. Prevents two owners for one movableContent tree
            // in long rapid sequences (A->B->C->A), where a stale full-screen closing page could
            // otherwise freeze over the launcher.
            val staleSameRoute = outgoingAnimations.filter { it.session.route == top.route }
            if (staleSameRoute.isNotEmpty()) {
                outgoingAnimations.removeAll(staleSameRoute)
                staleSameRoute.forEach { it.predictive?.progressJob?.cancel() }
            }
            // ONextBox parity: `activeAnimation.copy(direction = Closing)` — the transferred
            // foreground keeps its SAME motion (and its original alphaDirection), collapsing
            // opaque and fading only once small. No fresh motion from a global track snapshot.
            val currentAnim = animation
            if (currentAnim != null) {
                outgoingAnimations.add(
                    currentAnim.copy(
                        direction = LaunchDirection.Closing,
                        sourceKey = activeSourceKey,
                        snapshot = snapshotFor(activeSourceKey) ?: activeSnapshot,
                        returnOrigin = currentOrigin(top), interrupted = true,
                        initialVelocity = LaunchVelocity(
                            currentAnim.motion.geometry.velocity,
                            currentAnim.motion.radius.velocity,
                            workspaceScale.velocity, blur.velocity),
                        preserveWorkspace = true,
                    )
                )
            }
        }
        animationJob?.cancel()
        animation?.predictive?.progressJob?.cancel()
        predictiveBackMotion?.progressJob?.cancel()
        predictiveBackMotion = null
        if (detailPushed) { onPop(); detailPushed = false }
        // ONextBox 复用 anim.motion 对象本身（不再 snap 到已删除的全局 track）。
        // Set the owner key first, then restore THIS window's pixels: the snapshot frozen when it
        // went outgoing, or its store slot (a late pointer-down capture may have landed there).
        // Never leave a previous foreground's activeSnapshot in place when the frozen one is null.
        activeSourceKey = anim.sourceKey
        activeSnapshot = anim.snapshot ?: snapshotFor(anim.sourceKey) ?: activeSnapshot
        // LANDING FIX: anim.session.origin is the FIRST tap's rect. While this window was outgoing
        // the Home list could scroll, so the card is no longer there. handoffAndOpen's resume
        // branch already rebuilds the session with the fresh origin; this sibling path must too —
        // otherwise the re-promoted window renders (and later closes) on the stale coordinate,
        // the "落点错位" that only shows up after a rapid A→B→A round trip. Mirror it in BOTH
        // session and animation so the leash's frame derivedStateOf reads the same rect.
        // ONextBox useReturnOrigin: when the outgoing window has no frozen returnOrigin (e.g. a
        // predictive-commit closing window), do NOT reuse the press-scale-COMPRESSED session.origin
        // — that made the re-promoted window (and its later landing) smaller than the real card.
        // Restore the clean full-size resting rect instead, exactly like toReturnOrigin(1f).
        val restoredOrigin = anim.returnOrigin
            ?: anim.session.origin.toReturnOrigin(1f, viewport)
        origins[anim.session.route] = restoredOrigin
        liveOrigin = restoredOrigin
        scrollAtSourceMeasure = currentHomeScrollState()?.scrollIndicatorState?.scrollOffset
        invalidateCloseAnchor()
        val restoredSession = anim.session.copy(origin = restoredOrigin)
        session = restoredSession
        suppressTransition = true
        animation = LaunchAnimation(
            restoredSession, LaunchDirection.Opening,
            // ONextBox `resumedAnimation.copy(direction = Opening)` — 复用同一 motion。
            motion = anim.motion,
            interrupted = true,
            initialVelocity = LaunchVelocity(
                geometry = anim.motion.geometry.velocity,
                radius = anim.motion.radius.velocity,
                workspace = workspaceScale.velocity,
                blur = blur.velocity,
            ),
            preserveWorkspace = true,
        )
    }

    /**
     * Reverse a still-running Closing leash back into Opening in place — ONextBox's
     * `openFeatureSubPageFromMain` closing branch (`runningAnimation.copy(direction = Opening,
     * interrupted = true, preserveWorkspace = true, initialVelocity = velocitySnapshot())`).
     *
     * Key: NO track is snapped. The shared Animatables keep their exact current value AND velocity,
     * so the window turns around from the frame it is actually on (no restart from the card). The
     * session origin is kept too — retargeting geometry to the newly tapped card mid-flight would
     * make the single scalar jump. A predictive commit's reset motion is preserved so the outer
     * hand-follow transform keeps unwinding smoothly.
     */
    private fun reopenRunning(
        snapshot: ImageBitmap?,
        running: LaunchAnimation,
    ) {
        // ONextBox `runningAnimation.copy(direction = Opening, ...)`：复用同一 motion 对象，
        // velocity 直接从 running.motion 取（不再从已删除的全局 track）。
        val v = LaunchVelocity(
            geometry = running.motion.geometry.velocity,
            radius = running.motion.radius.velocity,
            workspace = workspaceScale.velocity,
            blur = blur.velocity,
        )
        if (snapshot != null) activeSnapshot = snapshot
        invalidateCloseAnchor()
        suppressTransition = true
        animation = LaunchAnimation(
            running.session,
            LaunchDirection.Opening,
            motion = running.motion,
            predictive = running.predictive,
            interrupted = true,
            initialVelocity = v,
        )
    }

    /**
     * A tap delivered to the CARD-SIZED hit region of a closing foreground window (ONextBox's
     * FeatureLaunchQueueHitRegion → onOpen): interrupt the retreat and reverse it back open in
     * place. Taps elsewhere on the window content are NOT routed here — they fall through to the
     * Home cards beneath, exactly as ONextBox limits the hit region to the launcher card rect.
     */
    fun requestReopenFromCard(): Boolean {
        val running = animation
        if (running == null || running.direction != LaunchDirection.Closing) return false
        reopenRunning(null, running)
        return true
    }

    /**
     * Snapshot the live springs' velocity BEFORE a cancellation clears it. ONextBox's
     * `FeatureLaunchMotion.velocitySnapshot` — the interrupt reverse must start from the exact
     * velocity the opening had, or the direction change shows a stall.
     */
    private fun velocitySnapshot(): LaunchVelocity {
        val m = animation?.motion
        return LaunchVelocity(
            geometry = m?.geometry?.velocity ?: 0f,
            radius = m?.radius?.velocity ?: 0f,
            workspace = workspaceScale.velocity,
            blur = blur.velocity,
        )
    }

    /**
     * Unified back handler. KEY FIX: an in-flight OPENING is reversed in place instead of parked —
     * the shared Animatables keep their velocity (captured pre-cancel), producing the
     * interrupt/reverse spring ONextBox has. A settled page plays a normal closing leash.
     */
    fun requestBack(): Boolean {
        val s = session ?: return false
        when {
            animation == null -> {
                // ONextBox beginFeatureClose else 分支：settled detail 的正常关闭，新建
                // motion(initialGeometry=1f, alphaDirection=Closing)。
                invalidateCloseAnchor()
                suppressTransition = true
                animation = LaunchAnimation(
                    s, LaunchDirection.Closing,
                    motion = LaunchMotion(1f, alphaDirection = LaunchDirection.Closing),
                )
                return true
            }
            animation!!.direction == LaunchDirection.Opening -> {
                // ONextBox beginFeatureClose runningAnimation 分支：复用同一 motion 反向关闭。
                val opening = animation!!
                suppressTransition = true
                animation = LaunchAnimation(
                    s, LaunchDirection.Closing,
                    motion = opening.motion,
                    interrupted = true,
                    initialVelocity = velocitySnapshot(),
                )
                return true
            }
            else -> return false // already closing
        }
    }

    /** Park the leash when navigating to an unrelated page (no shared-element relationship). */
    fun park() {
        predictiveBackMotion?.progressJob?.cancel()
        animation?.predictive?.progressJob?.cancel()
        animationJob?.cancel()
        outgoingAnimations.forEach { it.predictive?.progressJob?.cancel() }
        outgoingAnimations.clear()
        predictiveBackMotion = null
        session = null
        animation = null
        readySession = null
        activeSourceKey = null
        activeSnapshot = null
        leashPlateBackdropDraw = null
        snapshotsByKey.clear()
        liveOrigin = null
        scrollAtSourceMeasure = null
        invalidateCloseAnchor()
        detailPushed = false
        suppressTransition = false
    }

    fun markReady(s: LaunchSession) {
        if (session === s) readySession = s
    }

    // --- Home scroll target (ONextBox FeatureLaunchQueueHitLayer) ---
    // The closing leash's hit layer needs the REAL ScrollableState of the visible Home list so a
    // drag is consumed by Compose's native `scrollable` (touch-slop + fling + nestedScroll), not by
    // a hand-rolled per-move delta forwarder. Each Home tab registers its LazyListState here;
    // HomeHost marks which tab is active (pager current page).
    private val homeScrollStates = mutableMapOf<String, ScrollableState>()
    // ONextBox MainPageScrollState: the closing hit layer is a SIBLING overlay of the page, so its
    // scroll events cannot reach the page's own nestedScroll chain. To make the top bar collapse /
    // expand in sync during a close, each Home tab registers its REAL TopAppBarState here and the
    // hit layer drives it via a COUIScrollBehavior(state=...).nestedScrollConnection — exactly
    // ONextBox's FeatureLaunchQueueHitLayer(topAppBarState = featurePageScroll.appBar).
    private val homeAppBarStates = mutableMapOf<String, io.github.suqi8.coui.kmp.basic.TopAppBarState>()
    // Keep the ORIGINAL LazyListState (not the ScrollableState wrapper) so a tapped card's TRUE
    // window rect can be read from layoutInfo.visibleItemsInfo. boundsInWindow() reports a clamped
    // top (0) for an item scrolled out above the viewport; LazyListItemInfo.offset is the real,
    // un-clipped position (negative when partly above the top edge).
    private val homeLazyLists = mutableMapOf<String, LazyListState>()
    var activeHomeTab: String = "community"

    /**
     * Window-space Y where the active Home list's content area begins (top bar + status bar).
     * `LazyListItemInfo.offset` is relative to the LIST CONTENT origin, NOT the window, so a card's
     * true window top = [homeListWindowTop] + offset. Logs proved the old `viewport.top + offset`
     * was 187px short: a fully-visible card reported boundsInWindow.top=214 but offset=27, and a
     * partly-scrolled card offset=-216 while its real top was 187+(-216)=-29. Using the raw offset
     * pushed EVERY leash 187px too high ("向上偏移 / 被移到分界线上方").
     *
     * Calibrated from any fully-visible card: windowTop(=boundsInWindow.top, un-clipped while the
     * card is on screen) minus its list-content offset. Once learned it stays valid because the
     * list container does not move during the transition.
     */
    private var homeListWindowTop: Float? = null

    /** Raw LazyColumn content offset of a card (un-clipped, negative when scrolled above the top). */
    private fun cardContentOffset(cardKey: String): Float? {
        val list = homeLazyLists[activeHomeTab] ?: return null
        val suffix = cardKey.substringAfterLast(':', cardKey)
        val info = list.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            item.key.toString() == suffix
        } ?: return null
        return info.offset.toFloat()
    }

    /**
     * Learn the list container's window top from a card that is fully on screen. [windowTop] must
     * be an un-clipped boundsInWindow().top (>0). Called continuously from onGloballyPositioned for
     * every visible card, so the base is calibrated before any (possibly off-screen) card is tapped.
     */
    fun observeCardWindowTop(cardKey: String, windowTop: Float) {
        if (windowTop <= 0f) return
        // While a leash owns the screen the Home scene is scaled by SharedElementSourceTransform
        // (TransformOrigin.Center, lerp(1, SOURCE_SCALE)). A `boundsInWindow().top` read in that
        // state is pulled toward the viewport centre — on the uneven-height community list that
        // shrunk reading re-taught homeListWindowTop a wrong base, shifting every card's
        // cardTrueTop by a constant in Y => the closing plate landed offset from the card.
        // The base was already calibrated at tap time (leash idle, scale=1) and the list CONTAINER
        // does not move during the transition; only `cardContentOffset()` changes as it scrolls,
        // and that is read live. So simply freeze calibration for the whole leash lifetime — the
        // exact "once learned it stays valid" contract this field was designed around, with zero
        // dependence on guessing the current scale/centre.
        if (leashActive) return
        val offset = cardContentOffset(cardKey) ?: return
        homeListWindowTop = windowTop - offset
    }

    /**
     * TRUE window-space top of a source card = list content offset + calibrated list window top.
     * Falls back to boundsInWindow-based [viewport] only before calibration (first frame).
     */
    fun cardTrueTop(cardKey: String): Float? {
        val offset = cardContentOffset(cardKey) ?: return null
        val base = homeListWindowTop
        return if (base != null) base + offset else viewport.top + offset
    }

    /**
     * Deterministic hit-target registry for Home cards. During the closing leash the foreground
     * detail content covers the screen and swallows taps (its input bounds are full-viewport before
     * the uniform scale), so relying on Compose event "fall-through" to reach the Home card's own
     * clickable is unreliable — logs showed `hit.result=tap inCard=false` with NO `card.tap` after.
     * Instead every live Home card registers its key + a callback that (a) reports its exact window
     * rect and (b) fires its real click (seed + open). The closing hit layer, on a tap OUTSIDE the
     * source card, asks us to hit-test that window point; the matching card's real click runs, which
     * sets pendingOrigin -> open() -> handoffAndOpen() (parallel A->B animation), deterministic.
     */
    data class CardHitTarget(
        val key: String,
        val windowRect: () -> Rect?,
        /** Fire the card's real click SYNCHRONOUSLY (origin -> open, no defer: rapid taps must not
         * reorder origin setup). See [captureSnapshot] for the separate bitmap fill. */
        val onClick: () -> Unit,
        /**
         * Capture this card's real pixels into the state-backed activeSnapshot which the leash plate
         * subscribes to. Deferred (async) is fine and race-safe: the plate picks the bitmap up on the
         * next recombination. The card's own pointerInput never sees the down (detail content + hit
         * layer eat it), so its normal async capture never runs — this is the only way the plate gets
         * content on the hit-target path. MUST be separate from [onClick]: deferring the click itself
         * delays/reorders origin on rapid taps -> landing drift.
         */
        val captureSnapshot: () -> Unit,
    )
    private val cardHitTargets = mutableMapOf<String, CardHitTarget>()

    fun registerCardHitTarget(target: CardHitTarget): () -> Unit {
        cardHitTargets[target.key] = target
        return { cardHitTargets.remove(target.key) }
    }

    /**
     * Hit-test a window-space point against all registered Home cards (topmost/last first). Returns
     * the matched card key after firing its click, or null if the point is on no card. "Window-space"
     * means the same coords as boundsInWindow() — the hit layer must add viewport.left/top to its
     * node-local down position before calling.
     */
    fun hitTestAndOpenCard(windowX: Float, windowY: Float): String? {
        // Snap the target rect for the tap: cards higher in the z-order (registered later) win.
        for (target in cardHitTargets.values.reversed()) {
            val r = try { target.windowRect() } catch (t: Throwable) { null } ?: continue
            if (windowX >= r.left && windowX <= r.right && windowY >= r.top && windowY <= r.bottom) {
                SharedAnimLog.d(
                    "SharedAnim",
                    "hit.result=open-other key=${target.key} at=(${windowX.toInt()},${windowY.toInt()})",
                    SharedAnimLog.Category.INTERACTION,
                )
                target.onClick()
                target.captureSnapshot()
                return target.key
            }
        }
        return null
    }

    fun registerHomeScroll(key: String, state: ScrollableState): () -> Unit {
        if (state is LazyListState) homeLazyLists[key] = state
        // ONextBox model: the hit layer drives the SAME ScrollState the Home list uses. No
        // delegating wrapper with a fling accumulator — that wrapper's `scroll()` ran inside the
        // hit layer's coroutine, so disposing the hit layer (animation end) cancelled the list's
        // in-flight fling and left a stale gate => "动画销毁重置滚动容器滑动状态/触摸消费".
        // The plate now reads the list's real position directly (homeScrollPositionPx), so there is
        // nothing to accumulate and nothing to double-count. Register the real state verbatim.
        homeScrollStates[key] = state
        return {
            homeScrollStates.remove(key, state)
            homeLazyLists.remove(key)
        }
    }

    /** The visible Home list's scroll state, consumed directly by the closing hit layer. */
    fun currentHomeScrollState(): ScrollableState? = homeScrollStates[activeHomeTab]

    /**
     * ONextBox MainPageScrollState.appBar: the visible Home tab's REAL TopAppBarState. The closing
     * hit layer is a sibling overlay, so its scroll must explicitly drive this state through a
     * nestedScroll connection — otherwise the top bar stays frozen (cannot expand/collapse) while
     * the window retreats. Registered by [rememberHomeAppBarSink] on each Home tab.
     */
    fun registerHomeAppBar(key: String, state: io.github.suqi8.coui.kmp.basic.TopAppBarState): () -> Unit {
        homeAppBarStates[key] = state
        return { homeAppBarStates.remove(key, state) }
    }

    /** The visible Home tab's top app bar state, driven by the closing hit layer's nestedScroll. */
    fun currentHomeAppBar(): io.github.suqi8.coui.kmp.basic.TopAppBarState? = homeAppBarStates[activeHomeTab]

    /**
     * Lock the Home horizontal pager ONLY during a system predictive-back gesture (the finger is
     * driving a vertical dismiss; horizontal paging there is meaningless and would fight the
     * back transform). A normal closing leash no longer locks it: the user asked to keep swiping
     * tabs during the exit animation. The resulting activeHomeTab switch and land-x drift are
     * handled by [homePagerXOffset] compensation on the returning window, so the pager lock is
     * deliberately NOT applied to [LaunchDirection.Closing] any more.
     */
    val homePagerScrollLocked: Boolean
        get() = predictiveBackMotion != null

    /**
     * Cancel the previous animation coroutine and start a fresh one. This is what makes a new
     * direction interrupt an in-flight spring: the old job is cancelled while the shared
     * Animatable retains its current value + velocity, and the new job retargets from there.
     */
    fun scheduleAnimation(anim: LaunchAnimation) {
        animationJob?.cancel()
        // 兜底清理：并行打断（A→B→C，≥3 窗口）时，某些 outgoing 的自驱动关闭可能因为
        // surface 重组 / 新窗口接管而被取消。虽然 self-drive 已用 finally 保证 finished，
        // 这里再按几何落地状态扫一遍，避免任何遗漏路径留下一个全屏 Task 层盖住旧页面。
        // 只清理 geometry 已回落到卡片（≈0）的窗口；仍在飞行的窗口保留。
        val landed = outgoingAnimations.filter { it.motion.geometry.value <= 0.001f }
        if (landed.isNotEmpty()) {
            outgoingAnimations.removeAll(landed)
            landed.forEach { it.predictive?.progressJob?.cancel() }
        }
        animationJob = animationScope?.launch { animate(anim) }
    }

    /** Driven by the scheduled animation coroutine. */
    suspend fun animate(anim: LaunchAnimation) {
        val opening = anim.direction == LaunchDirection.Opening
        val target = if (opening) 1f else 0f
        val specs = specsFor(anim.direction)

        // ONextBox 严格对齐：geometry/radius 归 anim.motion 自己所有，新建 motion 时初值即
        // 0f(opening)/1f(closing)，无需 snap；打断时复用 motion 则保留其当前 value + velocity。
        // 只有 workspace 三条是全局 track，非 preserveWorkspace/predictive 的普通动画才 snap 到
        // 起点（handoff 期间两窗共享下沉桌面，不能 snap；predictive commit 已置于 finger-follow
        // scale，也不能 snap）。
        if (!anim.interrupted) {
            val initial = if (opening) 0f else 1f
            if (anim.predictive == null && !anim.preserveWorkspace) {
                workspaceScale.snapTo(initial)
                workspaceAlpha.snapTo(initial)
                blur.snapTo(initial)
            }
        }

        // NO COLD-OPEN GATE — strict ONextBox parity. ONextBox's LaunchedEffect starts the spring
        // on the very frame the animation is published; it NEVER waits for the detail tree's first
        // layout. Its detail trees are `movableContentOf` pre-composed (Root.kt 1288-1294), so a
        // frame is always ready. Our previous gate waited up to 600ms for `contentReadySession` on
        // a cold first tap — a directly perceptible "tap -> window opens" delay, and the sole
        // behavioural difference from ONextBox here. The floating leash composes `detailTree(route)`
        // in the SAME frame `session` is set, and the snapshot plate covers the task surface's
        // fade-in (taskAlpha starts at geometry 0.2), so starting immediately shows the card pixels
        // at once and the real page slots in as it lays out — no stall, no blank frame. The
        // `contentReadySession` signal is retained as a harmless diagnostic; it no longer blocks.
        // (Interrupt/parallel/predictive paths were never gated; they stay instant.)

        // Closing pops first so home is prepared beneath the still-opaque leash. A predictive
        // commit already popped in startPredictiveBack; an interrupted opening never pushed.
        if (!opening && anim.predictive == null && detailPushed) {
            onPop()
            detailPushed = false
        }

        // ONextBox `animateFeatureLaunchMotion(motion = animation.motion, ...)`：几何/圆角弹簧
        // 直接驱动该动画自己的 motion，两条 track 与 motion 对象同生命周期。打断时复用同一
        // motion，value/velocity 连续；普通动画 motion 新建、velocity 为 0。
        val v = anim.initialVelocity
        val vel = if (v != null) v else LaunchVelocity(0f, 0f, 0f, 0f)
        coroutineScope {
            val scaleJob = launch {
                workspaceScale.animateTo(target, specs.workspace, initialVelocity = vel.workspace)
            }
            val alphaJob = launch {
                workspaceAlpha.animateTo(target, specs.workspace, initialVelocity = vel.workspace)
            }
            val blurJob = launch {
                blur.animateTo(target, specs.blur, initialVelocity = vel.blur)
            }
            val radiusJob = launch {
                anim.motion.radius.animateTo(target, specs.radius, initialVelocity = vel.radius)
            }
            try {
                anim.motion.geometry.animateTo(target, specs.geometry, initialVelocity = vel.geometry)
            } finally {
                scaleJob.cancel()
                alphaJob.cancel()
                blurJob.cancel()
                radiusJob.cancel()
            }
        }

        // A newer animation replaced this one while we were springing; let it own the cleanup.
        if (animation !== anim) return

        if (opening) {
            suppressTransition = true
            readySession = null
            onPush(anim.session.route)
            detailPushed = true
            // Wait until NavDisplay has placed the destination marker, then move the same tree in.
            withTimeoutOrNull(750L) {
                snapshotFlow { readySession }.first { it === anim.session }
            }
            if (animation !== anim) return
            animation = null
            // The Icon plate injected itself into the page backdrop during the opening (so the
            // frosted top bar blurred the growing card). Once the destination has taken over, the
            // spring is done and taskAlpha==1, so the plate no longer re-publishes — but the stale
            // lambda would keep painting the plate's LAST frame (a full-viewport card snapshot)
            // into EVERY page backdrop, including the destination's. The destination top bar then
            // samples that plate instead of its own content: collapsing it showed a rectangular
            // hole / the previous scene through the frosting ("顶栏收缩态背景穿透"). Clear it now
            // that the real detail tree is on screen; closing/park already clear it too.
            leashPlateBackdropDraw = null
        } else {
            // 回落动画播完后，hit layer 的 scrollable 可能仍在进行触摸消费（drag / fling 惯性）。
            // 若在 spring 结束的这一帧立刻 session=null 卸载 leash，hit layer 会被移出组合树，
            // 正在进行的 fling 协程被掐断 —— 用户反馈的"动画播完后中断触摸消费"。
            // 对齐 ONextBox：hit layer 是常驻在 launcher 上的，不随窗口动画卸载。这里在清理前
            // 等列表滚动真正停息（isScrollInProgress 回落），有界超时防止永不停止的 fling 卡死；
            // 期间可能有新动画接管（重新打开 / 并行窗口），若被接管则让新动画负责收尾。
            val homeScroll = currentHomeScrollState()
            if (homeScroll != null) {
                withTimeoutOrNull(1200L) {
                    snapshotFlow { homeScroll.isScrollInProgress }.first { !it }
                }
            }
            if (animation !== anim) return

            // The foreground (last-clicked) window finished its full close and Main is handed back.
            // No older parallel leash may remain above the now-visible launcher — retire all of them
            // at once (ONextBox Root.kt 2037-2041).
            outgoingAnimations.toList().forEach { it.predictive?.progressJob?.cancel() }
            outgoingAnimations.clear()
            session = null
            animation = null
            readySession = null
            activeSourceKey = null
            activeSnapshot = null
            leashPlateBackdropDraw = null
            snapshotsByKey.clear()
            liveOrigin = null
            scrollAtSourceMeasure = null
            invalidateCloseAnchor()
            suppressTransition = false
        }
    }
}

data class LaunchSession(val route: Route, val origin: LaunchOrigin)

data class LaunchVelocity(
    val geometry: Float,
    val radius: Float,
    val workspace: Float,
    val blur: Float,
)

data class LaunchAnimation(
    val session: LaunchSession,
    val direction: LaunchDirection,
    // ONextBox FeatureLaunchAnimation.motion 非空：每个动画（foreground 与 outgoing 一视同仁）
    // 都持有自己的 geometry/radius motion。打断 / handoff 时通过 copy() 复用同一个 motion 对象，
    // value 与 velocity 天然连续，是 predictive 中途 handoff 不再叠加错乱页面的关键。
    val motion: LaunchMotion,
    val predictive: PredictiveBackMotion? = null,
    val interrupted: Boolean = false,
    val initialVelocity: LaunchVelocity? = null,
    // --- Parallel-window fields (ONextBox outgoingFeatureAnimations) ---
    /** Per-window card snapshot / landing origin (ONextBox outgoingFeatureAnimations). */
    /** The source card key this window flies from/to; keeps its pixels hidden until landing. */
    val sourceKey: String? = null,
    /** Card pixel snapshot painted on this window's source plate. */
    val snapshot: ImageBitmap? = null,
    /** Explicit landing origin for a closing outgoing window (captured at handoff time). */
    val returnOrigin: LaunchOrigin? = null,
    /** True when the workspace (global) must NOT be snapped/reset by this animation. */
    val preserveWorkspace: Boolean = false,
)
