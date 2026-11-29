package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 悬浮底栏「随容器滚动显隐」的驱动状态。
 *
 * 交互口径对齐 ColorOS 17（同 [io.github.suqi8.coui.kmp.basic.FloatingNavigationBar] 的
 * 系统用法）：
 *  - 手指上滑、列表内容上移 → 隐藏底栏；
 *  - 手指下滑、列表内容下移 → 显示底栏；
 *  - 切换页签等场景由调用方 [show] 强制恢复显示。
 *
 * 本类只负责把「滚动增量」判定成 visible 布尔值。真正的显隐动画由 COUI 原生
 * FloatingNavigationBar 的 visible 参数驱动，内部是 alpha（response 0.2）、
 * scale（response 0.35 / bounce 0.35）、blur（30px / response 0.3）三条弹簧，
 * 与系统底栏完全一致；这里不重复实现动画，避免双重渐变。
 */
class NavBarAutoHideState {
    /** 底栏当前是否可见，调用方读取后传给 FloatingNavigationBar(visible = ...)。 */
    var visible by mutableStateOf(true)
        private set

    /** 未跨过阈值的滚动增量累计（px）。 */
    private var accumulated = 0f

    /**
     * 由滚动容器上报增量。
     *
     * @param dy 滚动消耗的纵向像素：向上滑为负、向下滑为正。
     */
    fun onScroll(dy: Float) {
        accumulated += dy
        if (accumulated <= -HideThresholdPx) {
            visible = false
            accumulated = 0f
        } else if (accumulated >= ShowThresholdPx) {
            visible = true
            accumulated = 0f
        }
    }

    /** 强制显示（页签切换 / 页面重建时调用），并清空累计量。 */
    fun show() {
        visible = true
        accumulated = 0f
    }

    private companion object {
        /** 上滑需要累计超过该像素才隐藏，避免轻微滚动造成抖动。 */
        const val HideThresholdPx = 20f
        /** 下滑需要累计超过该像素才显示。 */
        const val ShowThresholdPx = 10f
    }
}

@Composable
fun rememberNavBarAutoHideState(): NavBarAutoHideState = remember { NavBarAutoHideState() }

/**
 * 供任意滚动容器把纵向滚动增量上报给 [NavBarAutoHideState]。
 *
 * 默认值为空实现：不接入的页面（二级 Activity、独立面板）不受影响。
 */
val LocalNavBarScrollReporter = compositionLocalOf<(dy: Float) -> Unit> { {} }
