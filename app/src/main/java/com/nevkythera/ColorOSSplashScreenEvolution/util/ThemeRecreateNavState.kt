package com.Nevkythera.ColorOSSplashScreenEvolution.util

import androidx.navigation3.runtime.NavKey
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route

/**
 * 主题切换 recreate 前后的导航栈保留。
 *
 * 单 Activity + Navigation3 架构下，主题色 / 外观切换靠 [ThemeSwitcher.recreateAll]
 * 重建 Activity 让主题生效；而 Navigation3 的 backStack 是 `remember` 状态，
 * 会随 Activity 一起销毁，重建后从 [Route.Home] 重新开始 —— 表现为「切换主题色
 * 动画走完后回到主页，而不是停留在设置页」。
 *
 * 这里用进程级单例在 recreate 前把当前导航栈快照带过去：
 *  - [record] 在每次 open/back 时更新快照，保证 recreate 时是最新栈；
 *  - [markRecreate] 由 [ThemeSwitcher.recreateAll] 在重建前打标记；
 *  - [consume] 由 CseNavHost 首次组合时消费，返回要恢复的栈（仅标记存在时）。
 *
 * 冷启动 / 引导页进入主界面时没有标记，consume 返回 null，正常从 Home 开始。
 */
object ThemeRecreateNavState {
    @Volatile
    private var savedStack: List<NavKey>? = null

    @Volatile
    private var restorePending: Boolean = false

    /** 导航栈变化时记录当前快照。 */
    fun record(stack: List<NavKey>) {
        savedStack = stack.toList()
    }

    /** 在 recreate 前调用，标记下一次进入需要恢复导航栈。 */
    fun markRecreate() {
        restorePending = true
    }

    /**
     * CseNavHost 首次组合时消费。返回要恢复的初始栈；无待恢复标记返回 null。
     * 标记只消费一次，避免同进程内后续重组误恢复。
     */
    fun consume(): Array<NavKey>? {
        if (!restorePending) return null
        restorePending = false
        val stack = savedStack?.toTypedArray()
        return if (stack.isNullOrEmpty()) null else stack
    }
}
