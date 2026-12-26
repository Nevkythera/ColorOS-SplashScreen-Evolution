package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * 二级→三级「打开子界面」的公共背景下沉组件（超越 ONextBox 的自定义层）。
 *
 * 与首页→二级的私有组件 [SharedElementSourceTransform] 完全解耦：
 *  - 首页→二级由 [SharedElementSourceTransform] 包在 Home entry 内，随共享元素 leash 下沉；
 *  - 二级→三级由本组件包住「被覆盖的二级页」，随该页的 covered progress 下沉。
 *
 * 二者互不感知：本组件只读一个纯数值进度 [progress]（0=静止在前，1=完全沉底），不接触
 * SharedElementController 的任何状态机、leash、chrome 可见性。因此 Restore/退出时不会
 * 出现一级 chrome 叠加到二级页上方、或两级下沉相互干扰的问题。
 *
 * 视觉语言与首页→二级严格一致：scale 1→[SOURCE_SCALE]、alpha 1→0、blur 0→[SOURCE_BLUR_DP]。
 * blur 用 lambda 变体 [blurWithOverflow] 在绘制阶段读进度并做全屏边界溢出：radius=0 时
 * Compose 直接 drawContent，静止零代价；下沉时离屏 buffer 向 Activity 边界外扩出 2*radius，
 * 消除边缘一圈「只糊 Activity 内容矩形」的清晰硬边。
 *
 * @param progress 下沉进度 lambda，在 graphicsLayer / blur 的绘制阶段读取，动画每帧生效；
 *   调用方通常传 RootNavDisplay 的 `rootCoveredProgress(offset)`，leash 期间该值为 0（天然 no-op）。
 */
@Composable
internal fun SubPageSinkLayer(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val p = { progress().coerceIn(0f, 1f) }
    // 全屏模糊：先给整层垫一层与页面同款的实色底（surfaceContainer），再整体施加 blur。
    // 旧实现只糊缩到 0.9 的内容页本身，四周露出的边距是清晰纯色、chrome 区域也不参与，
    // 观感上「只糊了背景页而不是全屏」。垫底后 blur 作用在满屏矩形上，整屏统一糊成一片。
    // 静止态（p=0）blur radius 为 0，Compose 直接 drawContent，底色被内容完全覆盖，零副作用。
    val fullScreen = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .blurWithOverflow(radius = { (SOURCE_BLUR_DP * p()).dp })
    val transformed = Modifier.graphicsLayer {
        val v = p()
        if (v > 0f) {
            val scale = 1f + (SOURCE_SCALE - 1f) * v
            scaleX = scale
            scaleY = scale
            alpha = 1f - v
            transformOrigin = TransformOrigin.Center
        } else {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
        }
    }
    // lambda 版 blur 在绘制阶段读进度：radius=0 时 Compose 直接 drawContent（不栅格化），
    // 静止页零代价；下沉期间每帧重算 radius 而不触发 RootNavDisplay 整棵 layer 树重组。
    Box(modifier) {
        Box(Modifier.fillMaxSize().then(fullScreen)) {
            Box(Modifier.fillMaxSize().then(transformed)) { content() }
        }
        // 下沉 scrim：与首页→二级同口径（SOURCE_SCRIM_ALPHA）。画在 fullScreen 的 blur
        // 之外，纯色矩形不被高斯模糊削出亮边，也不随内容缩放，整屏统一压暗。
        Box(Modifier.fillMaxSize().sinkScrim(p))
    }
}
