package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim

import android.widget.FrameLayout

/**
 * v491：可插拔的自定义动画效果契约。
 *
 * 一个效果只声明自己关心哪些阶段（[phases]），其余阶段的帧不会分发给它，
 * 空闲开销为零。所有回调都运行在 SystemUI 主线程，且被 Host 的 runCatching
 * 包裹 —— 单个效果抛异常不会拖垮 splash 链路。
 */
interface SplashAnimEffect {
    /** 唯一标识，用于日志与去重。 */
    val id: String

    /** 关心的阶段集合。 */
    val phases: Set<SplashAnimPhase>

    /** 层已挂到 SplashScreenView 上，可在此创建自绘 View / 申请资源。 */
    fun onAttach(layer: SplashAnimLayer, host: FrameLayout) {}

    /** 阶段切换（含 FINISHED），适合做进入/结束的一次性准备与收尾。 */
    fun onPhaseChanged(phase: SplashAnimPhase, layer: SplashAnimLayer) {}

    /** 每帧回调；只在 [phases] 包含 frame.phase 时触发。 */
    fun onFrame(frame: SplashAnimFrame, layer: SplashAnimLayer) {}

    /** 层被移除或 View detach，必须在这里释放 Bitmap / Animator / 缓存。 */
    fun onDetach(layer: SplashAnimLayer) {}
}

/**
 * 提供生命周期保护的基类：保证 onAttach / onDetach 一一对应，
 * 子类只需覆写 [onAttached] / [onDetached]。
 */
abstract class SplashAnimEffectBase(
    override val id: String,
    override val phases: Set<SplashAnimPhase> = setOf(
        SplashAnimPhase.ENTER,
        SplashAnimPhase.SUSTAIN,
        SplashAnimPhase.EXIT
    )
) : SplashAnimEffect {

    @Volatile
    protected var attached: Boolean = false

    final override fun onAttach(layer: SplashAnimLayer, host: FrameLayout) {
        attached = true
        onAttached(layer, host)
    }

    final override fun onDetach(layer: SplashAnimLayer) {
        if (!attached) return
        onDetached(layer)
        attached = false
    }

    protected open fun onAttached(layer: SplashAnimLayer, host: FrameLayout) {}

    protected open fun onDetached(layer: SplashAnimLayer) {}
}
