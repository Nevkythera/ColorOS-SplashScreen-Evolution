package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import android.util.Log

/**
 * 共享元素转场的诊断日志出口。
 *
 * NevaX 原实现把所有逐帧调试信息写进它的 AppLogger；CSE 没有这套设施，且这些是
 * 高频诊断日志（按下捕获、逐帧落点、预测返回），默认必须静默，否则会污染 logcat。
 * 需要排查动画落点时由宿主把 [enabled] 打开即可，开关本身不参与动画逻辑。
 */
object SharedAnimLog {
    @Volatile
    var enabled: Boolean = false

    enum class Category { UI, API, INTERACTION, OTHER }

    fun d(tag: String, msg: String, cat: Category = Category.OTHER) {
        if (enabled) Log.d("CseSharedAnim-$tag", "[$cat] $msg")
    }
}
