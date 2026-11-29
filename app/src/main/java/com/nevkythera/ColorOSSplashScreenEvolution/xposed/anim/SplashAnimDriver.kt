package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer

/**
 * v491：三阶段状态机 + 逐帧驱动。
 *
 * 用 Choreographer 而不是 ValueAnimator：SUSTAIN 是**无限循环**且要一直活到
 * 系统发出退出信号，ValueAnimator 需要手动 repeat + 在每个阶段重建，
 * Choreographer 只要一条 frame callback 就能贯穿整条时间轴，且天然与系统帧同步。
 *
 * 阶段流转：
 *   IDLE ──start()──> ENTER ──时长到──> SUSTAIN ──requestExit()──> EXIT ──时长到──> FINISHED
 *                        └──────────────（ENTER 中收到退出则结束后直奔 EXIT）
 *   未启用 ENTER 时直接从 SUSTAIN 起步；未启用 EXIT 时收到退出信号直接 FINISHED。
 *   SUSTAIN 即使未启用也作为「等待退出」态存在，不产生任何绘制开销。
 */
internal class SplashAnimDriver(
    private val config: SplashAnimConfig,
    private val sizeProvider: () -> Pair<Int, Int>,
    private val onPhase: (SplashAnimPhase) -> Unit,
    private val onFrame: (SplashAnimFrame) -> Unit,
    private val onFinished: () -> Unit = {}
) {

    @Volatile
    var phase: SplashAnimPhase = SplashAnimPhase.IDLE
        private set

    @Volatile
    private var running = false

    @Volatile
    private var exitRequested = false

    private var startMs = 0L
    private var phaseStartMs = 0L
    private var lastFrameMs = 0L
    private var loopIndex = 0L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var choreographer: Choreographer? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            step(frameTimeNanos / 1_000_000L)
            if (running) choreographer?.postFrameCallback(this)
        }
    }

    /** 无 Choreographer 的极端环境（测试进程 / 无 Looper）兜底。 */
    private val fallbackRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            step(SystemClock.uptimeMillis())
            if (running) mainHandler.postDelayed(this, 16L)
        }
    }

    fun start() {
        if (running) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { startInternal() }
            return
        }
        startInternal()
    }

    private fun startInternal() {
        val now = SystemClock.uptimeMillis()
        startMs = now
        lastFrameMs = now
        phaseStartMs = now
        loopIndex = 0L
        exitRequested = false
        running = true
        choreographer = runCatching { Choreographer.getInstance() }.getOrNull()
        phase = if (config.enter.enabled && config.enter.durationMs > 0L) {
            SplashAnimPhase.ENTER
        } else {
            // SUSTAIN 兼作「等待退出」态；即便未启用也不会分发帧给未订阅的效果。
            SplashAnimPhase.SUSTAIN
        }
        onPhase(phase)
        if (choreographer != null) {
            choreographer!!.postFrameCallback(frameCallback)
        } else {
            mainHandler.post(fallbackRunnable)
        }
    }

    /** 由系统退出动画入口调用；可重复调用，幂等。 */
    fun requestExit() {
        if (!running) return
        exitRequested = true
    }

    fun stop() {
        if (!running && phase == SplashAnimPhase.IDLE) return
        running = false
        runCatching { choreographer?.removeFrameCallback(frameCallback) }
        mainHandler.removeCallbacks(fallbackRunnable)
        phase = SplashAnimPhase.FINISHED
    }

    private fun step(now: Long) {
        val dt = (now - lastFrameMs).coerceAtLeast(0L)
        lastFrameMs = now
        advancePhase(now)
        if (phase == SplashAnimPhase.FINISHED) {
            running = false
            onFinished()
            return
        }
        onFrame(buildFrame(now, dt))
    }

    private fun advancePhase(now: Long) {
        when (phase) {
            SplashAnimPhase.ENTER -> {
                val elapsed = now - phaseStartMs
                if (elapsed >= config.enter.durationMs) {
                    switchTo(resolveAfterEnter(), now)
                }
            }
            SplashAnimPhase.SUSTAIN -> {
                val loop = config.sustain.loopMs
                if (loop > 0L) {
                    val idx = (now - phaseStartMs) / loop
                    if (idx > loopIndex) loopIndex = idx
                }
                if (exitRequested) {
                    switchTo(
                        if (config.exit.enabled) SplashAnimPhase.EXIT
                        else SplashAnimPhase.FINISHED,
                        now
                    )
                }
            }
            SplashAnimPhase.EXIT -> {
                if (now - phaseStartMs >= config.exit.durationMs) {
                    phase = SplashAnimPhase.FINISHED
                    onPhase(SplashAnimPhase.FINISHED)
                }
            }
            else -> Unit
        }
    }

    /** ENTER 结束后的去向：退出信号已到就直接走结束段，否则进持续段等待。 */
    private fun resolveAfterEnter(): SplashAnimPhase =
        if (exitRequested) {
            if (config.exit.enabled) SplashAnimPhase.EXIT else SplashAnimPhase.FINISHED
        } else {
            SplashAnimPhase.SUSTAIN
        }

    private fun switchTo(next: SplashAnimPhase, now: Long) {
        phase = next
        phaseStartMs = now
        loopIndex = 0L
        onPhase(next)
    }

    private fun buildFrame(now: Long, dt: Long): SplashAnimFrame {
        val stage = config.stage(phase)
        val elapsed = (now - phaseStartMs).coerceAtLeast(0L)
        val duration =
            if (phase == SplashAnimPhase.SUSTAIN) stage.loopMs else stage.durationMs
        val raw = when {
            phase == SplashAnimPhase.SUSTAIN && duration > 0L ->
                (elapsed % duration).toFloat() / duration
            duration > 0L -> (elapsed.toFloat() / duration).coerceIn(0f, 1f)
            else -> 0f
        }
        val (w, h) = sizeProvider()
        return SplashAnimFrame(
            phase = phase,
            phaseElapsedMs = elapsed,
            phaseDurationMs = duration,
            progress = stage.easing.interpolate(raw),
            loopIndex = loopIndex,
            totalElapsedMs = (now - startMs).coerceAtLeast(0L),
            dtMs = dt,
            frameTimeMs = now,
            width = w,
            height = h
        )
    }
}
