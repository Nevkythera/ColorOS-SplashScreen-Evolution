package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import androidx.annotation.RawRes
import java.util.concurrent.atomic.AtomicLong

internal class OnboardingAnimationHaptics(
    context: Context,
    @RawRes private val patternResId: Int,
) {
    private val appContext = context.applicationContext
    private val generation = AtomicLong()
    private val router = GuideHapticRouter.get(appContext)
    private var allowed = false
    private var released = false
    private val playback = AnimationHapticPlayback(::playFrom, ::stopPlayback)
    private val settingsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            playback.setAllowed(allowed && !released && feedbackEnabled())
        }
    }

    init {
        runCatching {
            appContext.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.HAPTIC_FEEDBACK_ENABLED), false, settingsObserver,
            )
        }
    }

    fun setAllowed(value: Boolean) {
        val next = value && !released
        if (allowed == next) return
        allowed = next
        playback.setAllowed(allowed && feedbackEnabled())
    }

    fun onFrame(positionMillis: () -> Long) {
        if (released || !allowed) return
        playback.onFrame(positionMillis)
    }

    fun reset() = playback.reset()

    fun release() {
        if (released) return
        released = true
        allowed = false
        playback.setAllowed(false)
        stopPlayback()
        runCatching { appContext.contentResolver.unregisterContentObserver(settingsObserver) }
    }

    private fun playFrom(positionMillis: Long) {
        val token = generation.incrementAndGet()
        router.play(this, patternResId, positionMillis) { generation.get() == token && feedbackEnabled() }
    }

    private fun stopPlayback() {
        generation.incrementAndGet()
        router.stop(this)
    }

    private fun feedbackEnabled(): Boolean = runCatching {
        Settings.System.getInt(appContext.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
    }.getOrDefault(false)

}

internal class AnimationHapticOutput(context: Context) {
    private val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator

    fun isSupported(): Boolean = vibrator?.hasVibrator() == true

    fun play(waveform: AnimationHapticWaveform) {
        val device = vibrator ?: return
        // 显式写 VibrationAttributes.USAGE_TOUCH 时，ColorOS 会按触控反馈等级把
        // createWaveform 的逐段强度统一压平成 0 / max，渐强渐弱完全丢失。
        // HE 路径已经用单参 vibrate()，fallback 也对齐为单参，让效果自身的包络生效。
        val effect = if (device.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(waveform.timings, waveform.amplitudes, -1)
        } else {
            // 硬件只支持开 / 关时，把强度包络编码成小时间片上的占空比，
            // 仍然能保留可感知的渐强渐弱，而不是只剩两档。
            val binary = binaryEnvelope(waveform)
            VibrationEffect.createWaveform(binary.timings, binary.amplitudes, -1)
        }
        synchronized(lock) {
            device.vibrate(effect)
            activeOutput = this
        }
    }

    private fun binaryEnvelope(waveform: AnimationHapticWaveform): AnimationHapticWaveform {
        val timings = mutableListOf<Long>()
        val amplitudes = mutableListOf<Int>()
        waveform.timings.forEachIndexed { index, duration ->
            val amplitude = waveform.amplitudes[index]
            if (amplitude <= 0) {
                timings += duration
                amplitudes += 0
                return@forEachIndexed
            }
            var remaining = duration
            while (remaining > 0) {
                val slot = minOf(PwmSlotMillis, remaining)
                val on = (slot * amplitude + 127) / 255
                if (on > 0) {
                    timings += on
                    amplitudes += 255
                }
                if (slot - on > 0) {
                    timings += slot - on
                    amplitudes += 0
                }
                remaining -= slot
            }
        }
        return AnimationHapticWaveform(timings.toLongArray(), amplitudes.toIntArray())
    }

    fun stop() {
        synchronized(lock) {
            // A previous page may release its track after the next page has started.
            if (activeOutput !== this) return
            activeOutput = null
            vibrator?.cancel()
        }
    }

    private companion object {
        const val PwmSlotMillis = 4L
        val lock = Any()
        var activeOutput: AnimationHapticOutput? = null
    }
}
