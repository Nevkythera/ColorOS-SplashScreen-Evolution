package com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 注册钩子：每个 Home tab 把自己的**真实顶栏** composable 交给根 chrome 层，
 * 让后者在 C17 窗口动画期间绘制同一个组件（而非实色替身）。
 * Home pager 之外的页面没有 registrar，完全不受影响。
 */
val LocalTopBarProjectionRegistrar =
    compositionLocalOf<((@Composable () -> Unit) -> Unit)?> { null }

/**
 * 为 true 时，scaffold 把顶栏画成透明、保留布局的占位。Home host 在 C17 窗口转场期间
 * 置位，让 base scene 的（下沉、模糊中的）顶栏让位给根 chrome 层里那一份清晰的投影。
 * 顶栏保持精确测量高度（内容 padding 不跳），两份副本读取同一滚动 / 搜索状态，
 * 落位交接在视觉上完全一致。
 */
val LocalTopBarSuppressed = compositionLocalOf { false }

/**
 * 真正的顶栏作为 Activity 级 chrome 投影绘制时为 true。此模式下顶栏强制把 COUI
 * condensed-light glow 拉满（滚动偏移越过 30dp 阈值），为整段动画提供稳定的磨砂底。
 */
val LocalTopBarProjectionActive = compositionLocalOf { false }

/**
 * 页面内容底部额外留白（为悬浮底栏让位）。由根 chrome 层通过 CompositionLocal 注入，
 * 让页面内容不被悬浮底栏遮挡。默认 0.dp，未接入的页面零影响。
 */
val LocalPageExtraBottomPadding = compositionLocalOf { 0.dp }

/**
 * 按 pager 索引保存每个 Home tab 的真实顶栏。稳定 chrome 层在窗口转场期间投影当前页的顶栏。
 * 存下来的 composable 通过引用捕获该页的滚动 / 搜索状态，因此动画期间在 chrome 层渲染的
 * 是同一份内容，静止时在 base scene 渲染，落位交接无缝。
 */
@Stable
class HomeTopBarProjection {
    private val slots = arrayOf<@Composable () -> Unit>({}, {}, {})

    fun register(page: Int, content: @Composable () -> Unit) {
        if (page in slots.indices) slots[page] = content
    }

    fun content(page: Int): @Composable () -> Unit = slots.getOrElse(page) { {} }
}
