package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** ONextBox BottomChromeRouteMotion parity: 与页面滑动相同的 360ms 缓动曲线。 */
private val ChromeRouteCurve = CubicBezierEasing(.4f, 0f, .6f, 1f)

/**
 * 当前根路由不再是 Home 时，稳定 chrome 下滑到屏幕边缘之外的距离。
 * 对齐 ONextBox 的 `BottomBarRouteHiddenOffset` —— 足够完全清掉悬浮底栏。
 */
private val ChromeRouteHideDistance = 120.dp

/**
 * 常驻根 chrome 的路由可见度。[visible] 在 Home 为当前根时（包括共享元素 leash 接管屏幕时）为 true。
 * 360ms tween 与普通页面滑动并行运行：push 时底栏滑出、pop 时滑回，而不是冻结或硬切 ——
 * 对齐 ONextBox 的 `rememberBottomChromeRouteVisibility`。
 */
@Composable
internal fun rememberChromeRouteVisibility(visible: Boolean): State<Float> =
    animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(360, easing = ChromeRouteCurve),
        label = "Chrome route visibility",
    )

/**
 * 稳定 chrome 的延迟内容透明度。对齐 ONextBox 的 `LocalBottomBarContentOpacity`：
 * scene 层负责变换（scale），每个 chrome 部件各自对内容施加 `1 - workspaceAlpha`，
 * 这样材质 backdrop 不会被整层 alpha 压平。
 */
internal val LocalChromeContentOpacity = staticCompositionLocalOf<() -> Float> { { 1f } }

/**
 * ONextBox `C17StableChromeSceneLayer` 的移植（FeatureChromeLayer.kt）。
 *
 * chrome 是 Activity 根节点的**有序子项** —— 画在 base scene 之后、feature window 之前，
 * 因此飞回卡片的窗口经过 chrome 之上、落位时露出已恢复到静止位置的 chrome，
 * 没有脱离 leash 的顶层浮层、也没有最后一帧跳变。
 *
 * 变换镜像 `SharedElementSourceTransform`（base scene）：绕中心 scale 1 -> [SOURCE_SCALE]，
 * 与源场景几何同步下沉。
 *
 * 模糊：与 ONextBox（底栏不模糊）不同，本层在 C17 下沉期间施加与 base scene 相同的像素模糊，
 * 让底栏 / 顶栏随工作区一起融进模糊；但静止态不挂模糊，保持 COUI 实时材质。
 * `ModulateAlpha` 让延迟内容透明度不产生第二次压平。
 */
@Composable
internal fun C17StableChromeSceneLayer(
    transformActive: Boolean,
    workspaceScaleProgress: () -> Float,
    workspaceAlphaProgress: () -> Float,
    workspaceBlurProgress: () -> Float,
    routeVisibility: Float = 1f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val visibility = routeVisibility.coerceIn(0f, 1f)
    val hideDistancePx = with(LocalDensity.current) { ChromeRouteHideDistance.toPx() }
    val latestContentOpacity by rememberUpdatedState<() -> Float> {
        (if (transformActive) 1f - workspaceAlphaProgress().coerceIn(0f, 1f) else 1f) * visibility
    }
    val contentOpacity = remember { { latestContentOpacity() } }
    val blurProgress = if (transformActive) workspaceBlurProgress().coerceIn(0f, 1f) else 0f
    var chromeModifier = modifier
        .fillMaxSize()
        .graphicsLayer {
            val scale = if (transformActive) {
                lerp(1f, SOURCE_SCALE, workspaceScaleProgress().coerceIn(0f, 1f))
            } else 1f
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin.Center
            translationY = (1f - visibility) * hideDistancePx
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    if (blurProgress > 0f) chromeModifier = chromeModifier.blur((SOURCE_BLUR_DP * blurProgress).dp)
    CompositionLocalProvider(LocalChromeContentOpacity provides contentOpacity) {
        Box(chromeModifier) {
            content()
        }
    }
}
