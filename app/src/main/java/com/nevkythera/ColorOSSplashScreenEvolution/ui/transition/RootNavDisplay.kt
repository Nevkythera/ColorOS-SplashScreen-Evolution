package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.NavDisplayTransitionEffects
import androidx.navigation3.ui.getRoundedCorner
import androidx.navigation3.ui.isInMultiWindowMode
import androidx.navigationevent.NavigationEventTransitionState.InProgress
import io.github.suqi8.coui.kmp.squircle.absoluteSquircleClip
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

private class RootPageLayer<T : Any>(scene: Scene<T>, start: Float, order: Int) {
    var scene by mutableStateOf(scene)
    val offset = Animatable(start)
    var target by mutableFloatStateOf(start)
    var order by mutableIntStateOf(order)
    // Animatable clears its velocity on cancellation; keep it for the next motion.
    var velocity = 0f
}

/** Single-pane root pages, with physical offsets instead of eased timeline fractions. */
@Composable
internal fun <T : Any> RootNavDisplay(
    entries: List<NavEntry<T>>,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    handleBack: Boolean = true,
    // ONextBox's C17StableBaseSceneLayer semantics: while a shared-element leash owns the
    // foreground, the covered page MUST stay composed in place. Its scroll state and loaded data
    // must survive, its cards must keep valid window bounds for the closing window to land on
    // ("从哪来回哪去"), and its lifecycle must not cycle STARTED->RESUMED (which would re-fire
    // the "scroll to top on resume" effect). ONextBox gets this for free because its main grid is
    // local static data mounted in a permanent baseScene; NevaX's network list needs it explicit.
    keepCoveredAlive: Boolean = false,
    // Bound to Settings' "共享元素转场" switch. The C17 workspace sink (covered-page scale + blur
    // and the window-level depth blur it reports) is part of the shared-element animation
    // language. With the switch OFF, ordinary page-on-page pushes must fall back to the plain
    // horizontal slide + parallax + dim — the standard NavDisplay transition — instead of
    // silently keeping the C17 sink. Default true preserves the existing C17 behaviour.
    enableWorkspaceSink: Boolean = true,
    transitionEffects: NavDisplayTransitionEffects = NavDisplayTransitionEffects.Default,
    onTransitionRunningChanged: (Boolean) -> Unit = {},
    // C17 workspace-sink progress for ordinary (non-leash) page-on-page transitions. Mirrors the
    // per-layer coveredProgress used for the Compose-level scale/blur so MainActivity can drive the
    // window-level blur too (CSE's setBackgroundBlurRadius) — blurring the desktop behind the
    // Activity, not just this Activity's own draw tree.
    onDepthBlurChanged: (Float) -> Unit = {},
    onBack: () -> Unit,
) {
    val strategies = remember { listOf(SinglePaneSceneStrategy<T>()) }
    val sceneState = rememberSceneState(entries, strategies, onBack = onBack)
    val navigationState = key(handleBack) { rememberNavigationEventState(sceneState) }
    NavigationBackHandler(
        state = navigationState,
        isBackEnabled = handleBack && sceneState.currentScene.previousEntries.isNotEmpty(),
        onBackCompleted = { if (handleBack) onBack() },
    )

    val scene = sceneState.currentScene
    val previousScene = sceneState.previousScenes.lastOrNull()
    val dragging by remember(previousScene != null, navigationState, handleBack) {
        derivedStateOf { handleBack && previousScene != null && navigationState.transitionState is InProgress }
    }
    val currentKey by rememberUpdatedState(scene.key)
    val currentDragging by rememberUpdatedState(dragging)
    val layers = remember { mutableStateListOf(RootPageLayer(scene, 0f, entries.lastIndex)) }
    val stackKeys = sceneState.entries.map { it.contentKey }
    val previousKeys = remember { mutableListOf<Any>().apply { addAll(stackKeys) } }
    val transitionRunning by remember(layers, scene.key, dragging) {
        derivedStateOf {
            dragging || layers.any {
                it.scene.key != scene.key || it.offset.isRunning || abs(it.offset.value - it.target) >= 0.001f
            }
        }
    }
    // Observe here, in composition: a SideEffect-only read is not subscribed to
    // the final layer removal / isRunning change from the BoxWithConstraints scope.
    val reportedTransitionRunning = transitionRunning
    SideEffect { onTransitionRunningChanged(reportedTransitionRunning) }

    fun ensureLayer(page: Scene<T>, start: Float): RootPageLayer<T> =
        layers.firstOrNull { it.scene.key == page.key } ?: RootPageLayer(
            page, start, stackKeys.indexOf(page.key).coerceAtLeast(0),
        ).also { layers.add(it) }

    SideEffect {
        val knownScenes = sceneState.previousScenes + scene
        layers.forEach { layer ->
            knownScenes.firstOrNull { it.key == layer.scene.key }?.let { layer.scene = it }
        }
        val start = when {
            !animate -> 0f
            scene.key in previousKeys -> RootCoveredPageOffset
            else -> 1f
        }
        ensureLayer(scene, start)
        run {
            layers.forEach { layer ->
                val index = stackKeys.indexOf(layer.scene.key)
                if (index >= 0) layer.order = index
                layer.target = when {
                    layer.scene.key == scene.key -> 0f
                    // Keep the covered base page in place (offset 0) while a C17 leash is active,
                    // so its cards hold valid window bounds and its composition is not torn down.
                    keepCoveredAlive && index >= 0 -> 0f
                    index >= 0 -> RootCoveredPageOffset
                    else -> 1f
                }
            }
            // Disposing covered layers is what rebuilds the network-backed Home list and resets
            // its scroll. While the leash owns the transition, retain ONLY the in-stack layer(s)
            // (the covered Home) — never a route that has already been popped off the back stack.
            // A predictive-back commit / parallel handoff pops the detail route but can leave its
            // layer here; once the leash retires that route owns() goes false and the stale layer
            // recomposes into the FULL detail page (no scrim, all controls) stranded under the new
            // page until the leash finally ends. Drop every out-of-stack layer unconditionally.
            if (!animate && !dragging) {
                layers.removeAll { layer ->
                    layer.scene.key != scene.key && layer.scene.key !in stackKeys
                }
            }
        }
        previousKeys.clear()
        previousKeys.addAll(stackKeys)
    }

    fun removeFinishedLayers() {
        if (currentDragging) return
        val current = layers.firstOrNull { it.scene.key == currentKey } ?: return
        val currentSettled = !current.offset.isRunning && abs(current.offset.value) < 0.001f
        val outgoingMoving = layers.any { it.target == 1f && it.offset.isRunning }
        layers.removeAll { layer ->
            // While the leash owns the screen, keep ONLY in-stack layers (the covered Home) so
            // its scroll state and card bounds survive for the closing landing. Out-of-stack
            // layers are never protected: a predictive commit / handoff pops the detail route,
            // and retaining its layer lets it recompose into the full detail page once owns()
            // flips false — stranded, unclipped, until the current page closes. Always retire it.
            if (keepCoveredAlive && layer.scene.key in stackKeys) return@removeAll false
            layer !== current && !layer.offset.isRunning && (
                (layer.target == 1f && abs(layer.offset.value - 1f) < 0.001f) ||
                    (layer.target == RootCoveredPageOffset && currentSettled && !outgoingMoving)
                )
        }
    }

    LaunchedEffect(dragging, navigationState, scene.key, previousScene?.key) {
        if (!dragging || previousScene == null) return@LaunchedEffect
        val front = ensureLayer(scene, 0f)
        val behind = ensureLayer(previousScene, RootCoveredPageOffset)
        front.offset.stop()
        behind.offset.stop()
        val frontStart = front.offset.value
        val behindStart = behind.offset.value
        var lastTime = System.nanoTime()
        snapshotFlow { navigationState.transitionState }.collectLatest { state ->
            if (state !is InProgress) return@collectLatest
            val progress = state.latestEvent.progress
            val frontNext = rootGesturePageOffset(frontStart, 1f, progress)
            val behindNext = rootGesturePageOffset(behindStart, 0f, progress)
            val now = System.nanoTime()
            val elapsed = (now - lastTime) / 1_000_000_000f
            if (elapsed >= 0.001f) {
                front.velocity = ((frontNext - front.offset.value) / elapsed).coerceIn(-6f, 6f)
                behind.velocity = ((behindNext - behind.offset.value) / elapsed).coerceIn(-6f, 6f)
            }
            lastTime = now
            front.offset.snapTo(frontNext)
            behind.offset.snapTo(behindNext)
        }
    }

    val corner = if (transitionEffects.enableCornerClip && !isInMultiWindowMode()) {
        getRoundedCorner()
    } else 0.dp
    BoxWithConstraints(modifier = modifier) {
        val width = with(LocalDensity.current) { maxWidth.toPx() }
        // Report the deepest covered sink so the window-level blur (desktop behind the Activity)
        // tracks ordinary page-on-page transitions. When a leash owns the screen the covered base
        // is held at offset 0, so this stays 0 and the leash's own blur drives the window instead.
        val rootDepth by remember(layers) {
            derivedStateOf {
                if (!animate || !enableWorkspaceSink) 0f
                else layers.maxOfOrNull { rootCoveredProgress(it.offset.value) } ?: 0f
            }
        }
        SideEffect { onDepthBlurChanged(rootDepth) }
        // A newly opened sibling must be above a sibling that is still closing.
        val orderedLayers = layers.sortedBy { it.order }
        val top = orderedLayers.lastOrNull()
        orderedLayers.forEachIndexed { drawOrder, layer ->
            key(layer.scene.key) {
                val followsGesture = rootLayerFollowsGesture(layer.scene.key, scene.key, previousScene?.key, dragging)
                LaunchedEffect(layer.target, followsGesture, animate) {
                    if (followsGesture) return@LaunchedEffect
                    if (animate) {
                        layer.offset.animateTo(
                            layer.target,
                            animationSpec = RootPageSpring,
                            initialVelocity = layer.velocity,
                        ) { layer.velocity = velocity }
                    } else {
                        layer.offset.snapTo(layer.target)
                    }
                    layer.velocity = 0f
                    removeFinishedLayers()
                }
                val lifecycle = rememberLifecycleOwner(
                    maxLifecycle = if (
                        // The foreground page must stay RESUMED unconditionally. Including
                        // `!offset.isRunning` here let the just-returned Home layer dip to
                        // STARTED for one frame when a closing sibling was still settling, then
                        // jump back to RESUMED — re-firing the "scroll to top on resume" effect and
                        // resetting the whole lazy list to index 0 after the exit animation.
                        // While the leash is active the covered base also stays RESUMED so its
                        // scroll state and card window bounds survive for the closing landing.
                        keepCoveredAlive || layer.scene.key == scene.key
                    ) Lifecycle.State.RESUMED
                    else Lifecycle.State.STARTED,
                )
                val rounded = if (corner > 0.dp && layer === top &&
                    (dragging || layer.offset.isRunning)) {
                    Modifier.absoluteSquircleClip(corner, 0.dp, 0.dp, corner)
                } else Modifier
                // FIX（退出动画期间滑动无反应）：leash 接管共享元素动画时，被覆盖页的这层
                // full-screen Initial-pass 拦截器会把所有 down/move 标记为 consumed，等 hit
                // layer 的 scrollable 在 Main pass 做 touch-slop 检测时事件已被消费，滚动手势
                // 根本起不来 —— 且它铺满全屏，连窗口外露出的 Home 列表一起吞掉（用户实测
                // 「窗口上、窗口外滑都不动」，而独立 window 的 Dialog 图片查看器不受影响）。
                // 共享动画期间触摸由 SharedElementWindowLayer 的 hit layer 自己按区域消费，
                // NavDisplay 这层通用拦截器必须让路，否则它和 hit layer 抢同一个 Initial pass。
                // 普通页面切换（非 leash）仍保留原拦截行为，防止动画期间误触被覆盖页。
                val input = if (transitionEffects.blockInputDuringTransition &&
                    layer.scene.key != scene.key && !keepCoveredAlive) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    }
                } else Modifier
                // 二级→三级「打开子界面」的公共下沉层（SubPageSinkLayer）。它只读一个纯数值
                // 进度，与首页→二级的私有 SharedElementSourceTransform 完全解耦：leash 期间
                // Home 的 offset 恒为 0（keepCoveredAlive），进度天然为 0 → 本组件 no-op，首页
                // 动画不受影响。普通 push 时 covered 页 offset 0→-0.25，触发 scale+alpha+blur
                // 下沉；退出时反向恢复，天然回到二级而非首页。chrome（topbar/navbar）是根层的
                // 兄弟节点，不在此子树内且二级/三级时已滑出隐藏，故不会叠加或变灰。
                val coveredProgress = {
                    if (enableWorkspaceSink && animate && layer !== top) {
                        rootCoveredProgress(layer.offset.value)
                    } else 0f
                }
                Box(
                    Modifier.fillMaxSize()
                        .zIndex(drawOrder.toFloat())
                        .graphicsLayer {
                            translationX = if (animate) layer.offset.value * width else 0f
                        }
                        .then(rounded)
                        .then(input),
                ) {
                    CompositionLocalProvider(LocalLifecycleOwner provides lifecycle) {
                        if (enableWorkspaceSink) {
                            SubPageSinkLayer(progress = coveredProgress) {
                                layer.scene.content()
                            }
                        } else {
                            layer.scene.content()
                        }
                    }
                    // C17 下沉开启时（enableWorkspaceSink）不画压暗遮罩：深度由 SubPageSinkLayer
                    // 的 scale+alpha+全屏 blur 表达，再叠一层黑色 dim 只会把背景页压暗、破坏
                    // 「全屏统一糊成一片」的下沉观感。dim 只服务于开关关闭时的标准 NavDisplay
                    // 转场（slide + parallax + dim），对齐 RootNavDisplay 的开关语义。
                    if (!enableWorkspaceSink && top != null && layer !== top &&
                        transitionEffects.dimAmount > 0f
                    ) {
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    alpha = (1f - top.offset.value.coerceIn(0f, 1f)) *
                                        transitionEffects.dimAmount
                                }
                                .background(Color.Black),
                        )
                    }
                }
            }
        }
    }
}
