package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim

/**
 * v491：SplashScreen 自定义动画层 —— 阶段 / 帧 / 配置数据模型。
 *
 * 目的：把「进入 / 持续 / 结束」三段动画统一到一条时间轴上。后续新增效果
 * 只需实现 [SplashAnimEffect]，不必各自去 SplashScreenView 上 addView、
 * 注册 Animator、或处理 detach 回收。
 *
 * 本文件只有纯数据，不依赖 Context / View / Hook，可在 UI 侧与 SystemUI
 * 进程间共用。默认值一律「全关」：前置组件接入后不改变任何现有行为。
 */

/** 一次 splash 生命周期的阶段。 */
enum class SplashAnimPhase {
    /** 尚未启动。 */
    IDLE,

    /** 进入动画：SplashScreenView attach 后播放一次。 */
    ENTER,

    /** 持续动画：等待应用首帧期间循环播放，直到收到结束信号。 */
    SUSTAIN,

    /** 结束动画：系统开始执行退出动画时播放一次。 */
    EXIT,

    /** 全部结束，等待 detach 回收。 */
    FINISHED
}

/** 阶段缓动曲线。 */
enum class SplashEasing {
    LINEAR,
    EASE_IN_QUAD,
    EASE_OUT_CUBIC,
    EASE_IN_OUT_CUBIC,
    /** 末端越过 1 再落回，适合图标弹入。 */
    OVERSHOOT,
    /** 先轻微反向再出发，适合「蓄力」型进入。 */
    ANTICIPATE;

    fun interpolate(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> x
            EASE_IN_QUAD -> x * x
            EASE_OUT_CUBIC -> {
                val u = 1f - x
                1f - u * u * u
            }
            EASE_IN_OUT_CUBIC ->
                if (x < 0.5f) 4f * x * x * x
                else {
                    val u = -2f * x + 2f
                    1f - u * u * u / 2f
                }
            OVERSHOOT -> {
                val s = 1.70158f
                val u = x - 1f
                u * u * ((s + 1f) * u + s) + 1f
            }
            ANTICIPATE -> {
                val s = 1.70158f
                x * x * ((s + 1f) * x - s)
            }
        }
    }
}

/** 每帧交给效果的只读快照。 */
data class SplashAnimFrame(
    val phase: SplashAnimPhase,
    /** 当前阶段已经过去的毫秒数。 */
    val phaseElapsedMs: Long,
    /** 当前阶段总时长；SUSTAIN 为循环周期，<= 0 表示不归一化。 */
    val phaseDurationMs: Long,
    /** 0..1 归一化进度，已套用该阶段 easing；SUSTAIN 为循环内进度。 */
    val progress: Float,
    /** SUSTAIN 的循环序号，其余阶段恒 0。 */
    val loopIndex: Long,
    /** 从 start() 起算的总时长。 */
    val totalElapsedMs: Long,
    /** 距上一帧的间隔。 */
    val dtMs: Long,
    /** 帧时间（uptimeMillis 基准）。 */
    val frameTimeMs: Long,
    /** 宿主层当前尺寸，供效果做布局 / 绘制。 */
    val width: Int,
    val height: Int
)

/** 单个阶段的配置。 */
data class SplashAnimStageConfig(
    val enabled: Boolean = false,
    /**
     * 该阶段启用的效果 id，对应 [SplashAnimRegistry] 里注册的工厂。
     * 空串 = 不指定效果（阶段仍可作为「等待退出」态存在）。
     */
    val effectId: String = "",
    /** ENTER / EXIT 的时长（毫秒）。 */
    val durationMs: Long = 0L,
    val easing: SplashEasing = SplashEasing.LINEAR,
    /** SUSTAIN 的循环周期（毫秒）；<= 0 时 progress 恒 0，只按 dt 推进。 */
    val loopMs: Long = 0L,
    /** 效果自定义参数（密度 / 振幅 / 颜色角等），避免为每个效果加字段。 */
    val params: Map<String, Float> = emptyMap()
) {
    fun param(key: String, fallback: Float): Float = params[key] ?: fallback
    fun intParam(key: String, fallback: Int): Int =
        param(key, fallback.toFloat()).toInt()
    fun boolParam(key: String, fallback: Boolean): Boolean =
        param(key, if (fallback) 1f else 0f) != 0f
}

/** 三段总配置，默认全关。 */
data class SplashAnimConfig(
    val enter: SplashAnimStageConfig = SplashAnimStageConfig(),
    val sustain: SplashAnimStageConfig = SplashAnimStageConfig(),
    val exit: SplashAnimStageConfig = SplashAnimStageConfig()
) {
    val anyEnabled: Boolean
        get() = enter.enabled || sustain.enabled || exit.enabled

    fun stage(phase: SplashAnimPhase): SplashAnimStageConfig = when (phase) {
        SplashAnimPhase.ENTER -> enter
        SplashAnimPhase.SUSTAIN -> sustain
        SplashAnimPhase.EXIT -> exit
        else -> SplashAnimStageConfig()
    }

    companion object {
        /** 三段全关：宿主层不会被创建，驱动器不会启动。 */
        val DISABLED = SplashAnimConfig()
    }
}
