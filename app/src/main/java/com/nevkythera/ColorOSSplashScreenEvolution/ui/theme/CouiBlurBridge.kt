package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toIntSize
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.SOURCE_BLUR_DP
import io.github.suqi8.coui.kmp.blur.Backdrop
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.blur.MaterialBlendMode
import io.github.suqi8.coui.kmp.blur.MaterialBlurStyle
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.couiMaterialBlur
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.effect.MaterialBlurBlendMode
import io.github.suqi8.coui.kmp.effect.MaterialBlurProvider
import io.github.suqi8.coui.kmp.effect.MaterialBlurSpec
import io.github.suqi8.coui.kmp.effect.MaterialBackdropSpec
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 整个应用共享的 **overlay backdrop**（COUI Scaffold 宿主录制）。
 *
 * COUI 官方 `OverlayDialog` / `OverlayInputDialog` / `OverlayDropdownPopup` 的面板绘制在
 * Scaffold 的 popup host 中（与页面内容兄弟），因此它们可以安全地采样一个录制了整页
 * 内容的 backdrop —— 这正是"材质效果"的来源。AppTheme 创建并记录它，通过本 local
 * 传给各对话框调用点。
 */
val LocalCouiOverlayBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 给 COUI `OverlayDialog` / `OverlayInputDialog` 的 `backgroundModifier` 用的
 * 对话框级材质模糊（coui-blur `MaterialBlurDefaults.dialog`：200px + 明暗双套混色）。
 *
 * 面板 clip 已由 COUI 处理，这里保持 RectangleShape；不支持 runtime shader 时返回
 * Modifier（空），调用方需保留不透明底色兜底。
 */
@Composable
fun rememberCouiDialogBlur(backdrop: Backdrop?): Modifier {
    if (backdrop == null) return Modifier
    val isDark = COUITheme.colorScheme.isDark
    return remember(backdrop, isDark) {
        Modifier.couiMaterialBlur(
            backdrop = backdrop,
            style = MaterialBlurDefaults.dialog(isDark),
        )
    }
}

/** COUI 对话框底色：有材质模糊时透明（让模糊透出），否则保留官方实色。 */
@Composable
fun couiDialogBackgroundColor(hasBlur: Boolean): Color =
    if (hasBlur) Color.Transparent else COUITheme.colorScheme.surface

/**
 * COUI 17 **内部模糊**（coui-blur）桥接层。
 *
 * ## 为什么需要它
 * COUI 原生控件（[io.github.suqi8.coui.kmp.basic.FloatingNavigationBar] /
 * SegmentButton / SearchBar / Button / ListPopup / Dialog）的 ColorOS 17 完整材质与
 * 动效，统一通过两个 CompositionLocal 取模糊能力：
 *  - [io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop] —— 按钮、悬浮栏、分段按钮等；
 *  - [io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur] —— 弹窗菜单 / 下拉列表。
 *
 * coui-ui **自身不采集内容**（纯 UI 库），默认这两个 provider 都是 `null`，于是控件
 * 全部退化为「不透明实色填充」——这正是 里导航栏/搜索栏/分段按钮「没有 COUI
 * 材质」的根因。本项目专为 ColorOS 17 设计，故选 **COUI 内部方案（coui-blur）**：
 * 由本文件录制页面内容、把 COUI 的 spec 翻译成 coui-blur 的 blur style 并绘制。
 *
 * ## 三条铁律（来自 coui-blur / COUI 官方文档）
 *  1. **记录端与采样端必须是兄弟**：采样控件不能落在被录制的子树里，否则会「一边
 *     录一边读同一层」→ RenderThread SIGSEGV。调用方需把 `Modifier.layerBackdrop` 放在
 *     内容容器上，把导航栏/弹窗等采样端放在它的**兄弟**节点。
 *  2. **无 runtime shader 时降级**：[rememberCouiPageBackdrop] 返回 null，调用方保留不透明底。
 *  3. **provider 在采样端读取**：COUI 弹窗在自己的 host 里会把 provider 置 null，避免
 *     采样到面板自身；本 bridge 只负责「页面级」provider。
 */

/**
 * 共享元素转场期间 base scene 的下沉模糊进度。
 *
 * COUI 稳定 chrome（顶栏 / 悬浮底栏）**不做整体像素模糊**——那会把含控件的层栅格化成位图，
 * 展开态顶栏标题/按钮会变灰（对齐 ONextBox 的 chrome 层）。改为让 chrome 材质的 backdrop
 * **采样源**带上下沉模糊：屏幕显示层仍由 layerBackdrop 节点独立绘制，控件始终清晰。
 *
 * 由 Activity 根 CseNavHost 提供 `{ controller.workspaceBlurProgress() }`；默认 0 时
 * [rememberWorkspaceAwareBackdrop] 完全退化为原始 backdrop，零副作用。
 */
val LocalWorkspaceBlurProgress = compositionLocalOf<() -> Float> { { 0f } }

/**
 * 创建一个 backdrop：其**采样层**在转场期间带下沉模糊，屏幕显示层保持清晰。
 *
 * coui-blur 的自定义 onDraw 会把子树画两次——一次由 layerBackdrop 节点画到屏幕，一次录进
 * backdrop.graphicsLayer 供材质采样。这里只对后者施加 blur：先把内容录进 [sampleLayer]，
 * 再带 [RenderEffect] 画进采样层。屏幕那份不经过 onDraw，因此顶栏/底栏控件不被栅格化。
 *
 * 同时保留替身卡片注入（[LocalLeashPlateBackdrop]）：静止时 lambda 为空绘制，零副作用。
 */
@Composable
private fun rememberWorkspaceAwareBackdrop(
    surfaceColor: Color,
    workspaceBlurProgress: () -> Float,
): Backdrop? {
    if (!isRuntimeShaderSupported()) return null
    val plateBackdrop = LocalLeashPlateBackdrop.current
    val density = LocalDensity.current
    val sampleLayer = rememberGraphicsLayer()
    return rememberLayerBackdrop {
        drawRect(surfaceColor)
        if (plateBackdrop != null) plateBackdrop()
        // 只在转场下沉期间给「采样层」加模糊。读取的是 Animatable-backed 进度，绘制阶段
        // 读 State 会自动订阅失效，动画每帧都能重录。
        val progress = workspaceBlurProgress().coerceIn(0f, 1f)
        if (progress > 0f) {
            val contentScope = this
            val radiusPx = SOURCE_BLUR_DP * progress * density.density
            // 先把内容录进独立层，再给该层设置模糊 RenderEffect 并绘制到 backdrop 采样层。
            // drawLayer 的 renderEffect 参数在本项目 Compose 版本不可用，改在 layer 上设置。
            sampleLayer.record(size.toIntSize()) { contentScope.drawContent() }
            sampleLayer.renderEffect = AndroidRenderEffect.createBlurEffect(
                radiusPx,
                radiusPx,
                Shader.TileMode.CLAMP,
            ).asComposeRenderEffect()
            drawLayer(sampleLayer)
        } else {
            drawContent()
        }
    }
}

/**
 * 创建一页的 COUI backdrop（记录端）。
 *
 * 内部先垫一层不透明 [surfaceColor] 再录内容：采样到空白区时 runtime shader 的混合
 * 输出才不会是异常色（亮青/黑）。返回的 backdrop 供采样端模糊使用；调用方必须把
 * `Modifier.layerBackdrop(backdrop)` 挂在**内容容器**上（与采样端兄弟）。
 *
 * @return 设备不支持 runtime shader（Android < 13）时返回 null。
 */
@Composable
fun rememberCouiPageBackdrop(
    surfaceColor: Color,
    workspaceBlurProgress: () -> Float = LocalWorkspaceBlurProgress.current,
): Backdrop? = rememberWorkspaceAwareBackdrop(surfaceColor, workspaceBlurProgress)

/**
 * ONextBox `rememberChromeBlurBackdrop(backgroundLayer)` parity：一个额外的绘制回调，在每次
 * 页面 backdrop 录制时、于 `drawContent()` 之前合成进去。C17 leash 期间这里把共享元素替身
 * 卡片画进 backdrop（在页面的捕获坐标系），于是顶栏 `TopAppBarGlow` 采样 backdrop 时会把
 * 替身卡片一起模糊。没有它，挂在 Activity 根 leash（chrome 之下）的替身卡片不会进入 backdrop
 * 捕获，从磨砂顶栏下方经过时保持清晰 —— 即“替身卡片不被 topbar 模糊”。静止时为空实现。
 *
 * 由 Activity 根层注入：`{ controller.leashPlateBackdropDraw?.invoke(this) }`；
 * 深层 Home tab 的页面 backdrop 都读到同一个 local。
 */
val LocalLeashPlateBackdrop = staticCompositionLocalOf<(DrawScope.() -> Unit)?> { null }

/**
 * NevaX `rememberPageBackdrop()` parity：以页面同款底色为底、注入替身卡片层的页面 backdrop。
 * 供需要“页面底色 + plate 注入”语义的调用点使用（Activity 根层的 rootBackdrop）。
 *
 * @param surfaceColor backdrop 采样空白区的底色，默认沿用 COUI 主题色。Activity 根层传入
 *   与页面同款的 surfaceContainer，使 Monet / 主题色取色时材质采样底不再残留中性色。
 */
@Composable
fun rememberPageBackdrop(
    surfaceColor: Color = COUITheme.colorScheme.backgroundWithCard,
    workspaceBlurProgress: () -> Float = LocalWorkspaceBlurProgress.current,
): Backdrop? = rememberWorkspaceAwareBackdrop(surfaceColor, workspaceBlurProgress)

/**
 * 把 COUI 的 [MaterialBackdropSpec] 直接映射成 coui-blur 的 [ViewBlurStyle]。
 * 两者字段一一对应（都是 raw px + 两个 BlendMode 层），无语义转换。
 */
private fun MaterialBackdropSpec.toViewBlurStyle(): ViewBlurStyle = ViewBlurStyle(
    blurRadiusPx = blurRadiusPx,
    layer1 = layer1,
    mode1 = mode1,
    layer2 = layer2,
    mode2 = mode2,
)

/** COUI effect 包的混合模式 → coui-blur 包的混合模式（枚举值一一对应）。 */
private fun MaterialBlurBlendMode.toBlurBlendMode(): MaterialBlendMode = when (this) {
    MaterialBlurBlendMode.Overlay -> MaterialBlendMode.Overlay
    MaterialBlurBlendMode.ColorDodge -> MaterialBlendMode.ColorDodge
    MaterialBlurBlendMode.GlowOverlay -> MaterialBlendMode.GlowOverlay
    MaterialBlurBlendMode.GlowColorDodge -> MaterialBlendMode.GlowColorDodge
}

/** 把 COUI 的 [MaterialBlurSpec] 映射成 coui-blur 的 [MaterialBlurStyle]。 */
private fun MaterialBlurSpec.toMaterialBlurStyle(): MaterialBlurStyle = MaterialBlurStyle(
    blurRadiusPx = blurRadiusPx,
    mixColor = mixColor,
    blendColor = blendColor,
    blendMode = blendMode.toBlurBlendMode(),
)

/**
 * 构造 [MaterialBackdropProvider]：给按钮/悬浮栏/分段按钮等提供 COUI 17 背景模糊。
 *
 * COUI 控件会把自己的 `MaterialBackdropSpec` + 目标 [Shape] 传进来，这里用 coui-blur
 * 采样页面 backdrop 并画到控件背后。backdrop 为 null（不支持 shader）时返回 null，
 * COUI 控件会自动回退到不透明实色。
 */
fun couiMaterialBackdropProvider(backdrop: Backdrop?): MaterialBackdropProvider? {
    if (backdrop == null) return null
    return MaterialBackdropProvider { spec, shape ->
        Modifier.couiViewBlur(
            backdrop = backdrop,
            style = spec.toViewBlurStyle(),
            shape = shape,
        )
    }
}

/**
 * 构造 [MaterialBlurProvider]：给弹窗菜单/下拉列表提供 COUI 17 材质模糊。
 *
 * 返回 Modifier?（null = 无法绘制 → COUI 保留不透明 fallback），与 COUI 接口约定一致。
 */
fun couiPopupMaterialBlurProvider(backdrop: Backdrop?): MaterialBlurProvider? {
    if (backdrop == null) return null
    return MaterialBlurProvider { spec, shape ->
        Modifier.couiMaterialBlur(
            backdrop = backdrop,
            style = spec.toMaterialBlurStyle(),
            shape = shape,
        )
    }
}

/**
 * 把 [backdrop] 作为记录端加到内容容器上（coui-blur 版本）。
 *
 * COUI 主题下页面内容用这个函数记录，采样端才能读到 COUI 模糊。backdrop 为 null 时返回空 Modifier。
 */
fun Modifier.couiLayerBackdrop(backdrop: Backdrop?): Modifier =
    if (backdrop is LayerBackdrop) this.layerBackdrop(backdrop)
    else this

