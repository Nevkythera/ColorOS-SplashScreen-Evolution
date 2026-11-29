package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/**
 * 玻璃栏的**染色不透明度**（叠在模糊之上那层底色）。
 *
 * ⚠️ 必须半透明：到 1.0 会把刚算出来的模糊完全盖死，肉眼只剩一块实色。
 *
 * 0.50 是参考实现（PreBackAminX）收敛后的实测值（0.45 太透 / 0.60 太实）。
 * 深浅色**都用它**（与参考不同：参考在浅色模式是零染色）。
 */
const val GlassTintAlpha = 0.5f

/**
 * 玻璃栏的**模糊半径**（dp）。
 *
 * 9dp 来自对参考图的高斯边缘量化（过渡带宽 W → σ = W/2.563 → 半径 2σ）。
 *
 * ⚠️ 别随手调大：miuix 按半径分档降采样（阈值约 12.6 / 90.25 / 400 / 1945 px），
 * 越过 12.6px 就会把整层降采样再放大 —— 观感变成「糊成色块」而不是磨砂。
 */
val BarBlurRadius = 9.dp

/**
 * 玻璃栏形状：**直角**。
 *
 * 贴屏幕边缘的栏（顶栏 / 底栏）用圆角会在角落留下弧形缺口、漏出下面的内容，
 * 视觉很脏；MD3E 的导航栏本身也是方角。
 *
 * ⚠️ `drawBackdrop` 的 `shape` 参数是 `Function0<Shape>`、**每帧调用** ——
 * 必须用模块级常量，不要每帧重建 Shape。
 */
private val BarBlurShape = RectangleShape

/**
 * 创建一块「记录层」（backdrop）：它把**当前子树**录制成一张可供模糊采样的层。
 *
 * 三条铁律（违反 = 闪退 / 异常色块 / 根本没有模糊）：
 *
 *  1. **记录端与采样端必须是兄弟节点**。采样端若落在记录端子树里，miuix 重画
 *     子树录层时会「一边写层一边读同一个层」→ RenderThread SIGSEGV。
 *  2. **记录层必须先垫一层不透明底再 `drawContent()`**（这里垫 [surfaceColor]）。
 *     不垫：采样到空/透明区域时 runtime shader 的混合输出是异常色（亮青/黑）。
 *     顺带的好处：展开态玻璃条背后没有内容时，采样结果 = 页面底色 = 不可见。
 *  3. **采样端所在的节点尺寸决定模糊范围**。想「只模糊某一条」用 `Modifier.height()`
 *     限定节点尺寸，别在 `shape` 里裁 —— `drawBackdrop` 内部是 clip，裁错整条直接消失。
 *
 * @param surfaceColor 垫在记录层底部的颜色，**同时也是**画在模糊之上的半透明底：
 *   两处必须是同一个语义的 surface 色，否则垫底与覆盖不一致。
 * @return 设备不支持 runtime shader（SDK < 33）时返回 null —— 调用方必须自己给
 *   不透明底兜底，否则栏会是透明的。
 */
@Composable
fun rememberBarBackdrop(surfaceColor: Color): LayerBackdrop? {
    if (!isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop {
        drawRect(surfaceColor)
        drawContent()
    }
}

/**
 * 把当前节点变成一块**整块玻璃**（用于底栏）：采样 [backdrop] → 模糊 → 画半透明底。
 *
 * [backdrop] 为 null 时原样返回 —— 调用方必须自己给不透明底。
 *
 * @param surfaceColor 画在模糊之上的**半透明**底（绝不能是不透明色，否则模糊被盖死）。
 */
fun Modifier.barBlurEffect(
    backdrop: LayerBackdrop?,
    surfaceColor: Color,
): Modifier {
    if (backdrop == null) return this
    return this.then(
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { BarBlurShape },
            effects = {
                // saturation 固定 1.0：>1 会把接近空/暗的采样区放大成荧光青。
                colorControls(brightness = 0f, contrast = 1f, saturation = 1f)
                blur(BarBlurRadius.toPx(), BarBlurRadius.toPx())
            },
            onDrawSurface = { drawRect(surfaceColor) },
        )
    )
}

/**
 * 顶栏那条**折叠后才露出的玻璃条**。
 *
 * 与 [barBlurEffect] 只有一处差别：`shape` 用直角整块，**不再按高度裁**。
 * 「只模糊那一小条」这件事由调用方用 `Modifier.height()` 限定的节点尺寸保证 ——
 * 若在 `shape` 里再裁到状态栏高度，`drawBackdrop` 的 clip 会把整条栏裁没，
 * 表现就是「顶栏根本没有模糊」。
 *
 * @param surfaceColor 必须**半透明**（理由同 [barBlurEffect]）。
 */
fun Modifier.topBarBlurEffect(
    backdrop: LayerBackdrop?,
    surfaceColor: Color,
): Modifier {
    if (backdrop == null) return this
    return this.then(
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { BarBlurShape },
            effects = {
                colorControls(brightness = 0f, contrast = 1f, saturation = 1f)
                blur(BarBlurRadius.toPx(), BarBlurRadius.toPx())
            },
            onDrawSurface = { drawRect(surfaceColor) },
        )
    )
}
