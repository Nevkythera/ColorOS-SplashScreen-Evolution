package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * C17-style shared-element motion, ported from ONextBox's FeatureWindowMotion.
 *
 * The transition is a single scalar [progress] (0 = the tapped card's rectangle, 1 = full screen).
 * Two springs run in parallel: geometry (card rect -> viewport) and corner radius (24dp -> 30dp).
 * Opening and closing use deliberately different spring constants — closing is under-damped so the
 * window keeps C17's small overshoot as it lands back on the source card.
 */

internal const val OPEN_GEOMETRY_STIFFNESS = 420f
internal const val OPEN_GEOMETRY_DAMPING = 1.12f
internal const val OPEN_RADIUS_STIFFNESS = 400f
internal const val OPEN_RADIUS_DAMPING = 1f
internal const val OPEN_WORKSPACE_STIFFNESS = 420f
internal const val OPEN_WORKSPACE_DAMPING = 1f
internal const val OPEN_BLUR_STIFFNESS = 240f
internal const val OPEN_BLUR_DAMPING = 1f

internal const val CLOSE_GEOMETRY_STIFFNESS = 160f
internal const val CLOSE_GEOMETRY_DAMPING = 0.84f
internal const val CLOSE_RADIUS_STIFFNESS = 300f
internal const val CLOSE_RADIUS_DAMPING = 1f
internal const val CLOSE_WORKSPACE_STIFFNESS = 200f
internal const val CLOSE_WORKSPACE_DAMPING = 1f
internal const val CLOSE_BLUR_STIFFNESS = 300f
internal const val CLOSE_BLUR_DAMPING = 1f

// The 0.84 close spring is intentionally under-damped; cap velocity-driven outliers.
internal const val CLOSE_MIN_RENDER_PROGRESS = -0.012f

internal const val SOURCE_SCALE = 0.9f
internal const val SOURCE_BLUR_DP = 18f
/** 背景下沉压暗强度，对齐 ONextBox `NavDisplayTransitionEffects.dimAmount = 0.5f`（Root.kt:2731）。 */
internal const val SOURCE_SCRIM_ALPHA = 0.5f
internal const val WINDOW_CORNER_DP = 30f
// Must match the source card's corner radius so the snapshot plate starts with the SAME roundness
// as the real COUI Card (CardDefaults.CornerRadius = COUIRoundCorner.Normal.XL = 24.dp). Using 16
// here made the flying plate visibly squarer than the card it came from.
internal const val CARD_CORNER_DP = 24f

// Predictive-back shaping, verbatim from ONextBox's C17 constants.
internal const val PREDICTIVE_MIN_WINDOW_SCALE = 0.4f
internal const val PREDICTIVE_VERTICAL_MARGIN_DP = 10f
internal const val PREDICTIVE_RESET_STIFFNESS = 400f
internal const val PREDICTIVE_RESET_DAMPING = 1f

enum class LaunchDirection { Opening, Closing }

/**
 * Per-window geometry + corner-radius tracks. ONextBox gives every `FeatureLaunchAnimation` its own
 * `FeatureLaunchMotion` (motion 始终非空), so foreground and outgoing morph on their own tracks and
 * several windows can animate in parallel (an outgoing close while a new window opens). Interrupts
 * and handoffs reuse the SAME motion via `animation.copy(...)` — value + velocity + alphaDirection
 * stay continuous. The workspace scale/alpha/blur tracks stay GLOBAL on the controller and are driven
 * only by the foreground animation, exactly like ONextBox.
 *
 * [alphaDirection] mirrors ONextBox's `FeatureLaunchMotion.alphaDirection`: it is INDEPENDENT of
 * the animation's geometric [LaunchDirection] and controls ONLY when this window's task surface
 * fades. When a window is transferred to `outgoing` mid-open (parallel A->B / "返回A途中点B"), it
 * keeps `alphaDirection = Opening` from its original launch, so it stays fully opaque while its
 * geometry collapses and only fades out once small — the new foreground window can then grow into
 * a clean, single full-screen page. Deriving alpha from the geometric Closing direction instead
 * made the outgoing page fade at full size, so both pages were large/visible at once ("两个界面
 * 同时放大铺开") — the alpha/geometry directions fighting each other.
 */
class LaunchMotion(
    initialGeometry: Float,
    initialRadius: Float = initialGeometry,
    val alphaDirection: LaunchDirection = LaunchDirection.Closing,
) {
    val geometry = Animatable(initialGeometry)
    val radius = Animatable(initialRadius)

    fun velocitySnapshot(): LaunchVelocity = LaunchVelocity(
        geometry = geometry.velocity,
        radius = radius.velocity,
        workspace = 0f,
        blur = 0f,
    )
}

/**
 * Screen-space rectangle of a tapped card, captured at press time.
 *
 * Mirrors ONextBox's `FeatureLaunchOrigin` with three geometries:
 *  - `left/top/width/height`: the live visual rect (includes press/workspace scale).
 *  - `resting*`: the card's untransformed slot, the canonical return target.
 *  - `hit*`: the full clickable area (may be larger than the icon visual).
 *  - `gridLeft/Top`: the scroll container origin at capture time, so a later scroll can be
 *    compensated via [atGridPosition] — the key to "从哪来回哪去".
 */
data class LaunchOrigin(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val restingLeft: Float = left,
    val restingTop: Float = top,
    val restingWidth: Float = width,
    val restingHeight: Float = height,
    val hitLeft: Float = left,
    val hitTop: Float = top,
    val hitWidth: Float = width,
    val hitHeight: Float = height,
    val pressScale: Float = 1f,
    val gridLeft: Float = 0f,
    val gridTop: Float = 0f,
    /**
     * 源卡片快照的真实圆角（dp），按下时动态采集，供替身卡片起飞时匹配源卡片形状。
     * COUI 卡片统一 [CARD_CORNER_DP]；M3E 卡片组是非对称圆角（首/尾 16dp、中间 5dp），
     * 由 SegmentedColumn 下发的 top/bottom 半径分别写入。默认保持 COUI 口径，兼容未采集的调用点。
     */
    val cardTopCornerDp: Float = CARD_CORNER_DP,
    val cardBottomCornerDp: Float = CARD_CORNER_DP,
) {
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
}

/**
 * Translate every geometry of a captured origin by the scroll delta. ONextBox's
 * `FeatureLaunchOrigin.atGridPosition`: the grid moves with scrolling / toolbar collapse, so the
 * return target must follow it or the window lands on a stale screen position.
 */
internal fun LaunchOrigin.atGridPosition(position: Offset?): LaunchOrigin {
    if (position == null) return this
    val deltaX = position.x - gridLeft
    val deltaY = position.y - gridTop
    return copy(
        left = left + deltaX,
        top = top + deltaY,
        restingLeft = restingLeft + deltaX,
        restingTop = restingTop + deltaY,
        hitLeft = hitLeft + deltaX,
        hitTop = hitTop + deltaY,
        gridLeft = position.x,
        gridTop = position.y,
    )
}

/** Map a resting origin to its current visual rect under the source workspace scale. */
internal fun LaunchOrigin.toReturnOrigin(workspaceScale: Float, viewport: Rect): LaunchOrigin {
    val bounded = workspaceScale.coerceIn(SOURCE_SCALE, 1f)
    val cx = viewport.left + viewport.width / 2f
    val cy = viewport.top + viewport.height / 2f
    return copy(
        left = cx + (restingLeft - cx) * bounded,
        top = cy + (restingTop - cy) * bounded,
        width = restingWidth * bounded,
        height = restingHeight * bounded,
        pressScale = 1f,
    )
}

/** The animated window rectangle and corner radius for one frame. */
internal data class WindowFrame(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val topCornerDp: Float,
    val bottomCornerDp: Float,
    val taskAlpha: Float,
)

internal fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

/** Exact normalized OSpringInterpolator used by C17 Launcher (kept for predictive-back shaping). */
internal fun c17SpringInterpolation(input: Float, stiffness: Double, dampingRatio: Double): Float {
    fun origin(value: Double): Double {
        val undampedFrequency = Math.sqrt(stiffness)
        val decay = Math.exp(-dampingRatio * undampedFrequency * value)
        return if (dampingRatio < 1.0) {
            val angularFrequency = Math.sqrt(1.0 - dampingRatio * dampingRatio) * undampedFrequency
            val coefficient = dampingRatio * undampedFrequency / angularFrequency
            1.0 - (Math.sin(angularFrequency * value) * coefficient + Math.cos(angularFrequency * value)) * decay
        } else if (dampingRatio == 1.0) {
            1.0 - (1.0 + undampedFrequency * value) * decay
        } else {
            val angularFrequency = Math.sqrt(dampingRatio * dampingRatio - 1.0) * undampedFrequency
            1.0 - (Math.cosh(angularFrequency * value) * angularFrequency +
                Math.sinh(angularFrequency * value) * (dampingRatio * undampedFrequency)) *
                (decay / angularFrequency)
        }
    }
    val bounded = input.coerceIn(0f, 1f).toDouble()
    val finalValue = origin(1.0)
    return if (abs(finalValue) < 1e-6) bounded.toFloat() else (origin(bounded) / finalValue).toFloat()
}

/** Task surface opacity: stays hidden while the window is still card-sized, then fades in/out. */
internal fun taskSurfaceAlpha(direction: LaunchDirection, geometryProgress: Float): Float {
    val p = geometryProgress.coerceIn(0f, 1f)
    return when (direction) {
        LaunchDirection.Opening -> ((p - 0.2f) / 0.3f).coerceIn(0f, 1f)
        LaunchDirection.Closing -> ((p - 0.3f) / 0.3f).coerceIn(0f, 1f)
    }
}

/**
 * Interpolate the card rectangle to the full viewport. Center X lerps to the viewport center,
 * top lerps to 0, width lerps to viewport width, and the aspect ratio lerps from the card's to the
 * viewport's so the surface grows from a flat card into a full page.
 */
internal fun windowFrame(
    origin: LaunchOrigin,
    viewport: Rect,
    geometryProgress: Float,
    radiusProgress: Float,
    direction: LaunchDirection,
    /**
     * ONextBox `c17FeatureWindowFrame(alphaDirection)`: which direction drives the TASK surface's
     * fade. Independent of geometric [direction] so an outgoing window can keep collapsing while
     * its alpha follows its original Opening fade. Defaults to [direction] for ordinary windows.
     */
    alphaDirection: LaunchDirection = direction,
    /**
     * Screen-space finger drag accumulated during the closing gesture. It is added to the final
     * top AFTER the card->viewport lerp so it is NEVER scaled down by `physical`. Folding the drag
     * into `origin.top` instead (previous approach) made `lerp(srcTop, 0, physical)` multiply it by
     * `physical`: as the close spring race from 1 to 0 in a few hundred ms, an 800px upward drag
     * collapsed to ~80px — "window follows the finger but sticks just inside the top edge". Adding
     * it post-lerp keeps the plate glued to the finger at full, unbounded 1:1 scale on all edges.
     */
    extraTopOffset: Float = 0f,
    /**
     * Horizontal pager displacement (px) applied to the closing window's landing x. Scaled by
     * (1-physical) so it is full-strength at the source card (physical=0) and fades to zero at
     * full screen (physical=1) — the foreground detail page must not slide sideways. This keeps
     * the returning window glued to the source card's Home page even if the pager was swiped to
     * another tab during the exit animation (ONextBox atGridPosition on the X axis).
     */
    extraLeftOffset: Float = 0f,
): WindowFrame {
    val physical = if (direction == LaunchDirection.Closing) {
        geometryProgress.coerceAtLeast(CLOSE_MIN_RENDER_PROGRESS)
    } else geometryProgress
    val srcLeft = origin.left - viewport.left
    val srcTop = origin.top - viewport.top
    val srcWidth = origin.width.coerceIn(1f, viewport.width)
    val srcHeight = origin.height.coerceIn(1f, viewport.height)
    val animatedCenterX = lerp(srcLeft + srcWidth / 2f, viewport.width / 2f, physical) +
        extraLeftOffset * (1f - physical)
    val animatedTop = lerp(srcTop, 0f, physical) + extraTopOffset
    val animatedWidth = lerp(srcWidth, viewport.width, physical).coerceAtLeast(1f)
    val animatedAspect = lerp(srcHeight / srcWidth, viewport.height / viewport.width, physical)
        .coerceAtLeast(0.01f)
    return WindowFrame(
        left = animatedCenterX - animatedWidth / 2f,
        top = animatedTop,
        width = animatedWidth,
        height = (animatedWidth * animatedAspect).coerceAtLeast(1f),
        // 替身卡片起飞圆角取源卡片的真实快照圆角（动态采集），不再是写死的 COUI 24dp。
        // M3E 卡片组是非对称圆角（首/尾 16dp、中间 5dp），top/bottom 分开插值；展开到
        // 全屏窗口时统一收敛到 WINDOW_CORNER_DP，与 COUI 语义一致。
        topCornerDp = lerp(origin.cardTopCornerDp, WINDOW_CORNER_DP, radiusProgress.coerceIn(0f, 1f)),
        bottomCornerDp = lerp(origin.cardBottomCornerDp, WINDOW_CORNER_DP, radiusProgress.coerceIn(0f, 1f)),
        taskAlpha = taskSurfaceAlpha(alphaDirection, geometryProgress),
    )
}

/** Spring specs paired with each progress track, chosen by direction. */
internal data class MotionSpecs(
    val geometry: androidx.compose.animation.core.SpringSpec<Float>,
    val radius: androidx.compose.animation.core.SpringSpec<Float>,
    val workspace: androidx.compose.animation.core.SpringSpec<Float>,
    val blur: androidx.compose.animation.core.SpringSpec<Float>,
)

internal fun specsFor(direction: LaunchDirection) = when (direction) {
    LaunchDirection.Opening -> MotionSpecs(
        geometry = spring(dampingRatio = OPEN_GEOMETRY_DAMPING, stiffness = OPEN_GEOMETRY_STIFFNESS, visibilityThreshold = 0.0005f),
        radius = spring(dampingRatio = OPEN_RADIUS_DAMPING, stiffness = OPEN_RADIUS_STIFFNESS, visibilityThreshold = 0.001f),
        workspace = spring(dampingRatio = OPEN_WORKSPACE_DAMPING, stiffness = OPEN_WORKSPACE_STIFFNESS, visibilityThreshold = 0.001f),
        blur = spring(dampingRatio = OPEN_BLUR_DAMPING, stiffness = OPEN_BLUR_STIFFNESS, visibilityThreshold = 0.001f),
    )
    LaunchDirection.Closing -> MotionSpecs(
        geometry = spring(dampingRatio = CLOSE_GEOMETRY_DAMPING, stiffness = CLOSE_GEOMETRY_STIFFNESS, visibilityThreshold = 0.0005f),
        radius = spring(dampingRatio = CLOSE_RADIUS_DAMPING, stiffness = CLOSE_RADIUS_STIFFNESS, visibilityThreshold = 0.001f),
        workspace = spring(dampingRatio = CLOSE_WORKSPACE_DAMPING, stiffness = CLOSE_WORKSPACE_STIFFNESS, visibilityThreshold = 0.001f),
        blur = spring(dampingRatio = CLOSE_BLUR_DAMPING, stiffness = CLOSE_BLUR_STIFFNESS, visibilityThreshold = 0.001f),
    )
}

/**
 * Gesture-owned predictive-back progress. The BackEvent is already driven frame-by-frame by the
 * system, so [progress] is snapped directly (never animated by a coroutine spring) — ONextBox's
 * exact reasoning. The touch Y and swipe edge shape the C17 card-collapse transform.
 */
@Stable
class PredictiveBackMotion {
    val progress = Animatable(0f)
    var startTouchY by mutableFloatStateOf(Float.NaN)
    var touchY by mutableFloatStateOf(Float.NaN)
    var swipeEdge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
    // ONextBox keeps a dedicated job per motion so commit/cancel can retarget the
    // hand-follow transform independently of the inner closing geometry spring.
    var progressJob: Job? = null

    fun updatePointer(event: BackEventCompat) {
        if (startTouchY.isNaN()) startTouchY = event.touchY
        touchY = event.touchY
        swipeEdge = event.swipeEdge
    }

    fun reset() {
        startTouchY = Float.NaN
        touchY = Float.NaN
    }
}

data class PredictiveTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
)

internal fun PredictiveBackMotion.c17Progress(): Float =
    c17SpringInterpolation(progress.value, 100.0, 4.0).coerceIn(0f, 1f)

internal fun PredictiveBackMotion.c17WindowScale(): Float =
    lerp(1f, PREDICTIVE_MIN_WINDOW_SCALE, c17Progress())

internal fun PredictiveBackMotion.toC17Transform(
    viewport: Rect,
    density: Float,
): PredictiveTransform {
    val p = c17Progress()
    val scale = lerp(1f, PREDICTIVE_MIN_WINDOW_SCALE, p)
    val vw = viewport.width.coerceAtLeast(1f)
    val vh = viewport.height.coerceAtLeast(1f)
    val scaledW = vw * scale
    val scaledH = vh * scale
    val targetCenterX = when (swipeEdge) {
        BackEventCompat.EDGE_LEFT -> vw
        BackEventCompat.EDGE_RIGHT -> 0f
        else -> vw / 2f
    }
    val centerX = lerp(vw / 2f, targetCenterX, p)
    val translationX = centerX - scaledW / 2f

    // ONextBox FeatureWindowMotion.toC17Transform, verbatim. Vertical is NOT a binary sign + a
    // fixed off-screen target (that expelled side-swipes to the lower corner): its amplitude is a
    // SEPARATE spring-driven progress derived from the touch delta magnitude, and the target is the
    // screen EDGE (window bottom flush with viewport bottom / window top flush with viewport top),
    // not beyond it. A mostly-horizontal swipe has tiny touchDelta => verticalProgress ~ 0 => the
    // window stays vertically centred and only slides toward its swipe edge.
    val touchDelta = if (startTouchY.isNaN() || touchY.isNaN()) 0f else touchY - startTouchY
    val verticalInput = (abs(touchDelta) / (vh / 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val verticalProgress = c17SpringInterpolation(verticalInput, 50.0, 5.0).coerceIn(0f, 1f)
    val centeredTop = (vh - scaledH) / 2f
    val verticalMargin = PREDICTIVE_VERTICAL_MARGIN_DP * density
    // touchY is gesture-owned and frozen on finger-up; its margin must decay with the predictive
    // progress so the outer leash reaches scale=1 with zero Y translation (no lingering plate).
    val animatedVerticalMargin = verticalMargin * p
    val directionalTop = when {
        touchDelta > 0f -> vh - scaledH - animatedVerticalMargin * verticalProgress // down: bottom hugs viewport bottom
        touchDelta < 0f -> animatedVerticalMargin * verticalProgress               // up: top hugs viewport top
        else -> centeredTop
    }
    return PredictiveTransform(
        scale = scale,
        translationX = translationX,
        translationY = lerp(centeredTop, directionalTop, verticalProgress),
    )
}

/**
 * 随背景下沉进度渐变的全屏 scrim（对齐 ONextBox `RootNavDisplay` 的 `dimAmount` 遮罩）。
 *
 * 在绘制阶段读 [progress]，不建离屏层、不触发重组；覆盖整个背景 workspace bounds 而不随
 * 内容缩放，因此 base scene、chrome 与四周露出的根底色被统一压暗，不会出现「只压暗
 * Activity 内容页、Activity 层之外不显示」的突出硬边。静止态 progress=0 时直接 drawContent，零副作用。
 */
internal fun Modifier.sinkScrim(progress: () -> Float): Modifier =
    drawWithContent {
        drawContent()
        val p = progress().coerceIn(0f, 1f)
        if (p > 0f) {
            drawRect(color = Color.Black, alpha = SOURCE_SCRIM_ALPHA * p)
        }
    }

/**
 * 全屏边界溢出的高斯模糊（COUI `layerOverflowOuter/Inner` 同口径）。
 *
 * 普通 `Modifier.blur` 的离屏 buffer 被限制在 layout bounds 内，模糊核在 Activity 内容
 * 矩形边缘只能采到边界内的像素，导致下沉时 Activity 边缘出现一圈「没糊到 overlay」的
 * 清晰/泛白硬边。这里用两层 `layout` 把 blur 的离屏 buffer 向四周各扩出 [extra]，
 * 同时保持子内容尺寸与位置完全不变：
 *   · 外层 layout 用 `constraints.offset(+2*extra)` 测量 blur 节点，对外报告原尺寸并
 *     把 blur 节点放在 `(-extra, -extra)`；
 *   · 内层 layout 用 `constraints.offset(-2*extra)` 还原子内容原尺寸，放在 `(extra, extra)`。
 * 模糊核由中间 [SinkBlurElement] 施加在扩大的离屏 [GraphicsLayer] 上，可采样到 Activity
 * 内容矩形之外的像素，整块 overlay 连续被糊、边缘无裁切硬边；同时先无 RenderEffect 录制
 * 子树，保住 COUI 控件的实时材质。前景 leash 窗口画在本层之外，保持清晰。
 */
internal fun Modifier.blurWithOverflow(radius: Dp): Modifier =
    blurWithOverflow(radius = { radius }, overflow = radius * 2f)

/**
 * [blurWithOverflow] 的 lambda 变体：半径在绘制阶段读取（半径 0 时 Compose 直接 drawContent，
 * 静止零代价），而离屏 buffer 的溢出量固定为 [overflow]，因此每帧不改变布局尺寸、不触发重组。
 * 供按进度 lambda 驱动的下沉层使用。
 */
internal fun Modifier.blurWithOverflow(
    radius: () -> Dp,
    overflow: Dp = (SOURCE_BLUR_DP * 2f).dp,
): Modifier {
    return this
        .layout { measurable, constraints ->
            val extra = overflow.roundToPx()
            val placeable = measurable.measure(
                constraints.offset(horizontal = 2 * extra, vertical = 2 * extra),
            )
            layout(placeable.width - 2 * extra, placeable.height - 2 * extra) {
                placeable.place(-extra, -extra)
            }
        }
        .then(SinkBlurElement(radius = radius, inset = overflow))
        .layout { measurable, constraints ->
            val extra = overflow.roundToPx()
            val placeable = measurable.measure(
                constraints.offset(horizontal = -2 * extra, vertical = -2 * extra),
            )
            layout(placeable.width + 2 * extra, placeable.height + 2 * extra) {
                placeable.place(extra, extra)
            }
        }
}

/**
 * 先录后糊的下沉模糊节点。
 *
 * 直接把 `Modifier.blur`（RenderEffect）挂在含 COUI 控件的子树上，会让控件在「祖先 RenderEffect
 * 已激活」的环境里绘制；COUI 的 `DrawBackdropNode` 靠 `RuntimeShader` + `Offscreen` 子层实时
 * 合成磨砂，嵌套 RenderEffect 会被 HWUI 压平，控件只剩混色 tint → 外观发灰、丢背景模糊。
 *
 * 这里改为在绘制阶段分两步：
 *  1. 在**无 RenderEffect** 的 [GraphicsLayer] 中录制子树，让 COUI 控件完整合成出自己的磨砂；
 *  2. 录制完成后才给该层挂 [BlurEffect] 并 drawLayer，把已经扁平化的整页（连同控件磨砂）
 *     一起糊掉。
 *
 * 两个易踩的坑（都踩过）：
 *  · `renderEffect` **必须常驻在 layer 上**，不能在 `drawLayer` 之后清空。RenderNode 的 effect
 *    在 RenderThread 播放显示列表时才读取，drawLayer 只是往父显示列表里记了一条
 *    drawRenderNode 引用；立刻清空会让本帧播放时 effect 已是 null → 整层模糊消失
 *    （「模糊层没了」）。录制阶段 effect 不影响录制，所以留着不碍事。
 *  · 层尺寸取**内容尺寸**（不是带溢出边距的节点尺寸）：这样 Clamp 采样在内容边界处外延
 *    而不是采到透明边距 → 边缘不会糊出一圈淡出。溢出的绘制空间由 blurWithOverflow 的
 *    layout 余量提供（layer.clip 默认 false，模糊可越界绘制）。
 *
 * 这样既保留整页下沉模糊与全屏边界溢出 buffer，又不破坏 COUI 控件的实时材质。
 * 半径 0 时直接 drawContent，静止态零离屏代价。
 */
private class SinkBlurElement(
    val radius: () -> Dp,
    /** `blurWithOverflow` 的 layout 余量（px = 节点尺寸 - 内容尺寸)/2，用于把内容对齐回层原点。 */
    val inset: Dp,
) : ModifierNodeElement<SinkBlurNode>() {

    override fun create(): SinkBlurNode = SinkBlurNode(radius, inset)

    override fun update(node: SinkBlurNode) {
        node.radius = radius
        node.inset = inset
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "sinkBlurWithOverflow"
        properties["radius"] = radius
        properties["inset"] = inset
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is SinkBlurElement && radius == other.radius && inset == other.inset)

    override fun hashCode(): Int = 31 * radius.hashCode() + inset.hashCode()
}

private class SinkBlurNode(
    var radius: () -> Dp,
    var inset: Dp,
) : Modifier.Node(), DrawModifierNode {

    private var contentLayer: GraphicsLayer? = null

    override fun ContentDrawScope.draw() {
        val radiusPx = radius().coerceAtLeast(0.dp).toPx()
        if (radiusPx <= 0f) {
            drawContent()
            return
        }
        val insetPx = inset.toPx()
        val layerW = (size.width - insetPx * 2f).roundToInt().coerceAtLeast(1)
        val layerH = (size.height - insetPx * 2f).roundToInt().coerceAtLeast(1)
        val layer = contentLayer ?: requireGraphicsContext().createGraphicsLayer().also { contentLayer = it }
        val density: Density = requireDensity()
        // 录制阶段 layer.renderEffect 为 null：COUI 控件在无祖先 RenderEffect 的环境里完成磨砂合成。
        // 内容在节点坐标里从 (inset, inset) 起，平移到层原点后按内容尺寸录制。
        layer.record(size = IntSize(layerW, layerH)) {
            val prevDensity = drawContext.density
            drawContext.density = density
            try {
                translate(left = -insetPx, top = -insetPx) {
                    this@draw.drawContent()
                }
            } finally {
                drawContext.density = prevDensity
            }
        }
        // 录制完成后才施加模糊，并且**保留**在 layer 上（见 KDoc：清空会丢整层模糊）。
        layer.renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
        // 层尺寸 = 内容尺寸，画回节点里的 (inset, inset) 位置；模糊可越界绘制到溢出余量里。
        translate(left = insetPx, top = insetPx) {
            drawLayer(layer)
        }
    }

    override fun onDetach() {
        contentLayer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        contentLayer = null
    }
}
