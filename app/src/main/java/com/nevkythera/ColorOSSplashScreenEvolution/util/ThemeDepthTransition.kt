package com.Nevkythera.ColorOSSplashScreenEvolution.util

/**
 * 主题切换景深过渡的跨 recreate 状态机。
 *
 * 主题切换会 recreate 当前进程所有 Activity，Compose 内的 Animatable 会随
 * 旧 Activity 一起销毁。这里用进程级单例把「退出景深已播完」这一事实带到
 * 新 Activity 的首帧：新 Activity 的 [ThemeSwitchDepthHost] 读取
 * [consumeEnter] 后从缩小 + 模糊状态反向动画回正常，衔接出连续的景深切换。
 *
 * 只标记一次，新 Activity 首帧消费后立即清空，避免旋转屏幕等无关重建误播。
 */
object ThemeDepthTransition {
    @Volatile
    private var enterPending: Boolean = false

    /** 退出动画结束、recreate 之前调用。 */
    fun markEnter() {
        enterPending = true
    }

    /** 新 Activity 首帧消费；返回 true 表示需要播放入场景深。 */
    fun consumeEnter(): Boolean {
        if (!enterPending) return false
        enterPending = false
        return true
    }
}
