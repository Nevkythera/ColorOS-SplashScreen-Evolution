package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.util.Collections
import java.util.WeakHashMap

/**
 * v491：自定义动画层的宿主 View + 生命周期桥接。
 *
 * 一个 [SplashAnimLayer] 挂在一次 splash 的 `SplashScreenView` 上，职责只有四件：
 *  1. 给所有 [SplashAnimEffect] 提供统一的绘制容器（效果按需往里 addView / 自绘）；
 *  2. 用 [SplashAnimDriver] 驱动 ENTER → SUSTAIN → EXIT 的逐帧时间轴；
 *  3. 把帧只分发给订阅了该阶段的效果，单个效果抛异常只禁用它自己；
 *  4. detach 时统一释放资源并回收容器。
 *
 * 默认全关（[SplashAnimConfig.DISABLED]）时 [SplashAnimHost.attach] 直接返回，
 * **不会创建任何 View、不会启动任何回调**，因此对现有 splash 链路零行为变化。
 */
class SplashAnimLayer internal constructor(
    context: Context,
    internal val config: SplashAnimConfig,
    private val effects: List<SplashAnimEffect>
) : FrameLayout(context) {

    companion object {
        /**
         * 装饰层标识，与 CoSSplashModule 里其它 TAG_* 同级。
         * 刻意不用 const：让注册表诊断真正引用到本类，避免 R8 在「当前无效果」
         * 时把整条前置组件链（Layer / Driver / Effect）当死代码裁掉。
         */
        val TAG_LAYER = "cse_custom_anim_layer"
    }

    private var driver: SplashAnimDriver? = null

    /** 连续失败达到该次数的效果被摘掉，避免逐帧反复抛异常拖慢主线程。 */
    private val failures = HashMap<String, Int>()
    private val disabled = HashSet<String>()

    @Volatile
    private var attached = false

    @Volatile
    private var released = false

    /** 已被释放的层不能复用：切回「默认」再开启时必须用新配置重建。 */
    internal val isReleased: Boolean get() = released

    init {
        tag = TAG_LAYER
        // 宿主层只做容器：不吃触摸、不抢焦点、不进无障碍树、自身不绘制。
        isClickable = false
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(true)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    /** 由 [SplashAnimHost.attach] 在 addView 之后调用。 */
    internal fun onHostAttached(host: FrameLayout) {
        if (attached || released) return
        attached = true
        effects.forEach { e -> safe(e.id, "onAttach") { e.onAttach(this, host) } }
        val d = SplashAnimDriver(
            config = config,
            sizeProvider = { width.coerceAtLeast(1) to height.coerceAtLeast(1) },
            onPhase = ::dispatchPhase,
            onFrame = ::dispatchFrame,
            onFinished = {
                // 不主动 removeView：splash 窗口的移除时机由系统掌控，
                // 抢在它前面摘层会让退出动画少一帧内容。
                SplashAnimHost.diag(
                    "event=custom_anim reason=timeline_finished effects=${effects.size} " +
                        "v=${SplashAnimHost.versionTag}"
                )
            }
        )
        driver = d
        d.start()
    }

    /** 系统退出动画入口调用；幂等，可重复调用。 */
    fun requestExit() {
        if (!attached || released) return
        driver?.requestExit()
    }

    /** 释放所有效果资源；View 从 window 摘下时自动触发，也可由 Host 主动调用。 */
    fun release() {
        if (released) return
        released = true
        runCatching { driver?.stop() }
        driver = null
        effects.forEach { e -> safe(e.id, "onDetach") { e.onDetach(this) } }
        runCatching { removeAllViews() }
        failures.clear()
        disabled.clear()
    }

    override fun onDetachedFromWindow() {
        // 先回收资源再走 super：效果可能在 onDetach 里读 View 状态。
        runCatching { release() }
        super.onDetachedFromWindow()
    }

    private fun dispatchPhase(phase: SplashAnimPhase) {
        effects.forEach { e ->
            if (!isEnabled(e.id)) return@forEach
            safe(e.id, "onPhaseChanged") { e.onPhaseChanged(phase, this) }
        }
    }

    private fun dispatchFrame(frame: SplashAnimFrame) {
        effects.forEach { e ->
            if (!isEnabled(e.id) || frame.phase !in e.phases) return@forEach
            safe(e.id, "onFrame") { e.onFrame(frame, this) }
        }
    }

    private fun isEnabled(id: String): Boolean = synchronized(failures) { id !in disabled }

    private inline fun safe(id: String, hook: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            val n = synchronized(failures) {
                val next = (failures[id] ?: 0) + 1
                failures[id] = next
                if (next >= 3) disabled.add(id)
                next
            }
            SplashAnimHost.diag(
                "event=custom_anim reason=effect_failure id=$id hook=$hook count=$n " +
                    "err=${t.javaClass.simpleName} v=${SplashAnimHost.versionTag}"
            )
        }
    }
}

/**
 * v491：外部（CoSSplashModule）唯一需要打交道的入口。
 *
 * 三段调用：
 *  - [attach]：splash 视图装饰出口（applyIconDecor）；
 *  - [requestExit]：系统退出动画入口（SplashScreenExitAnimationUtils#startAnimations）；
 *  - [detach]：SplashScreenView#onDetachedFromWindow（兜底回收）。
 *
 * 全部调用在「配置全关 / 层不存在」时都是一次早退，不产生分配。
 */
object SplashAnimHost {

    private val lock = Any()
    private val layers = Collections.synchronizedMap(WeakHashMap<FrameLayout, SplashAnimLayer>())
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 由 CoSSplashModule 注入诊断日志出口；未注入时完全静默。 */
    @Volatile
    var diagnostics: ((String) -> Unit)? = null

    /** 日志里的动态版本标记，避免再出现写死的 v=NNN。 */
    @Volatile
    var versionTag: String = "?"

    internal fun diag(message: String) {
        val sink = diagnostics ?: return
        runCatching { sink.invoke(message) }
    }

    /**
     * 在 splash 视图上挂自定义动画层。
     * 注册表为空（本轮前置组件阶段就是如此）或配置全关时一律不建层。
     */
    fun attach(host: Any?, config: SplashAnimConfig) {
        if (!config.anyEnabled) return
        val view = host as? FrameLayout ?: return
        val effects = SplashAnimRegistry.build(config)
        if (effects.isEmpty()) return
        synchronized(lock) {
            val existing = findLayer(view)
            if (existing != null) {
                // v492：clear() 只释放资源、不主动 removeView（跨线程不安全），
                // 所以「已释放」的层即使 config 相同也必须重建，否则切回默认
                // 再重新开启时会一直复用一个已被 release 的死层。
                if (!existing.isReleased && existing.config == config) return
                // 配置热重载 / 死层重建：旧层整体换掉，避免新旧效果叠在一起。
                runCatching { existing.release() }
                layers.values.remove(existing)
                // removeView 必须走主线程；hook 可能跑在 wmshell 线程上。
                mainHandler.post {
                    runCatching { (existing.parent as? ViewGroup)?.removeView(existing) }
                }
            }
            val layer = runCatching { SplashAnimLayer(view.context, config, effects) }
                .getOrNull() ?: return
            runCatching {
                view.addView(
                    layer,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }.onFailure {
                diag("event=custom_anim reason=attach_failed err=${it.javaClass.simpleName} v=$versionTag")
                return
            }
            layers[view] = layer
            runCatching { layer.onHostAttached(view) }
            diag(
                "event=custom_anim reason=attached effects=${effects.map { it.id }} " +
                    "enter=${config.enter.enabled} sustain=${config.sustain.enabled} " +
                    "exit=${config.exit.enabled} v=$versionTag"
            )
        }
    }

    /**
     * 通知动画层进入 EXIT 段。
     * 传得进具体 host 就只通知它；传不进（不同 ROM 参数形态不同）就广播给全部活跃层，
     * 正常情况下同一时刻只有一个 splash 层，代价可忽略。
     */
    fun requestExit(view: Any? = null) {
        // 默认配置下这里每次系统退出动画都会走到，先做一次无分配的空表早退。
        if (layers.isEmpty()) return
        val found = (view as? View)?.let { findLayer(it) }
        val targets: List<SplashAnimLayer> = if (found != null) {
            listOf(found)
        } else {
            synchronized(lock) { layers.values.toList() }
        }
        if (targets.isEmpty()) return
        targets.forEach { runCatching { it.requestExit() } }
        diag("event=custom_anim reason=exit_requested layers=${targets.size} v=$versionTag")
    }

    /** 兜底回收：View detach 时调用，幂等。 */
    fun detach(host: Any?) {
        val view = host as? View ?: return
        val layer = findLayer(view) ?: return
        synchronized(lock) { layers.values.remove(layer) }
        runCatching { layer.release() }
    }

    /** 配置整体关闭时清掉残留层（热重载用）。 */
    fun clear() {
        val snapshot = synchronized(lock) {
            layers.values.toList().also { layers.clear() }
        }
        snapshot.forEach { runCatching { it.release() } }
    }

    fun activeCount(): Int = synchronized(lock) { layers.size }

    /** 在 view 树里找我们加的层（限深，避免异常层级拖长 detach 路径）。 */
    private fun findLayer(root: View, depth: Int = 0): SplashAnimLayer? {
        if (depth > 6) return null
        if (root is SplashAnimLayer) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i) ?: continue
                val found = findLayer(child, depth + 1)
                if (found != null) return found
            }
        }
        return null
    }
}
