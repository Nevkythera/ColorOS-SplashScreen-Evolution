package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import com.Nevkythera.ColorOSSplashScreenEvolution.R

internal object GuideHapticProtocol {
    const val Play = 1
    const val Stop = 2
    const val Accepted = 3
    const val Unavailable = 4
    const val Prepare = 5
    const val Ready = 6
    const val Expired = 7
    const val Origin = "origin"
    const val Deadline = "deadline"
}

class GuideHapticService : Service() {
    private lateinit var handler: Handler
    private val tracks = mutableMapOf<Int, RichTapPattern>()
    private val api by lazy { RichTapPlayer() }
    private val vibrator by lazy { getSystemService(VibratorManager::class.java).defaultVibrator }
    private var playing: Int? = null

    override fun onCreate() {
        super.onCreate()
        handler = Handler(worker.looper) { message ->
            when (message.what) {
                GuideHapticProtocol.Prepare -> prepare(message)
                GuideHapticProtocol.Play -> play(message)
                GuideHapticProtocol.Stop -> if (playing == message.arg1) stopTrack()
            }
            true
        }
    }

    override fun onBind(intent: Intent) = Messenger(handler).binder

    private fun prepare(message: Message) {
        val result = runCatching {
            val id = message.arg2
            require(id == R.raw.c17_welcome_startup_haptic || id == R.raw.c17_guide_next_morph_haptic ||
                id == R.raw.c17_vibration_res_of_complete_page)
            api
            tracks.getOrPut(id) {
                resources.openRawResource(id).bufferedReader().use { RichTapPattern(it.readText()) }
            }
        }.onFailure { Log.w("ONextBox-GuideHaptic", "RichTap unavailable", it) }
        reply(message, if (result.isSuccess) GuideHapticProtocol.Ready else GuideHapticProtocol.Unavailable)
    }

    private fun play(message: Message) {
        val status = runCatching {
            stopTrack()
            val position = SystemClock.elapsedRealtime() - message.data.getLong(GuideHapticProtocol.Origin)
            val remaining = tracks.getValue(message.arg2).packet(position, Process.myPid(), message.arg1)
            if (SystemClock.elapsedRealtime() >= message.data.getLong(GuideHapticProtocol.Deadline)) {
                return@runCatching GuideHapticProtocol.Expired
            }
            if (remaining != null &&
                Settings.System.getInt(contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0) {
                playing = message.arg1
                // HE 原始强度包络必须由 RichTap 自己解释。显式写成 USAGE_TOUCH 时，
                // ColorOS 会按触控反馈统一压平强度，导致渐强渐弱被固定成一段常量。
                // oshin 的 HE 路径也是用 Vibrator.vibrate(VibrationEffect) 单参调用，
                // 这里改回单参，保留 HE 内的 Curve/Intensity 动态包络。
                vibrator.vibrate(api.effect(remaining))
            }
            GuideHapticProtocol.Accepted
        }.getOrElse {
            stopTrack()
            Log.w("ONextBox-GuideHaptic", "RichTap playback failed", it)
            GuideHapticProtocol.Unavailable
        }
        reply(message, status)
    }

    private fun reply(message: Message, status: Int) {
        runCatching { message.replyTo.send(Message.obtain(null, status, message.arg1, 0)) }
            .onFailure { if (playing == message.arg1) stopTrack() }
    }

    private fun stopTrack() {
        if (playing == null) return
        playing = null
        // The RichTap engine stops a running HE sequence with a zero-parameter command.
        // 停止命令同样走单参，避免被触控 usage 的强度策略改写。
        runCatching { vibrator.vibrate(api.stopEffect) }
            .onFailure { vibrator.cancel() }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        handler.post { stopTrack() }
        super.onDestroy()
    }

    private companion object {
        val worker by lazy { HandlerThread("GuideRichTap").apply { start() } }
    }

    private class RichTapPlayer {
        private val type = Class.forName("android.os.RichTapVibrationEffect")
        private val int = Integer.TYPE

        init {
            val support = type.getMethod("checkIfRichTapSupport").invoke(null) as Int
            check((support ushr 8 and 0xff) >= 23) { "HE 2.0 unavailable" }
        }

        private val create = type.getMethod("createPatternHeWithParam", IntArray::class.java, int, int, int, int)
        val stopEffect = type.getMethod("createPatternHeParameter", int, int, int)
            .invoke(null, 0, 0, 0) as VibrationEffect

        fun effect(packet: IntArray) = create.invoke(null, packet, 1, 0, 255, 0) as VibrationEffect
    }
}
