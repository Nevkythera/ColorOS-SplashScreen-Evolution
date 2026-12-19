package com.Nevkythera.ColorOSSplashScreenEvolution.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 配置导入 / 清除后「需要重启应用」的进程级标记。
 *
 * 与 [ThemeRecreateNavState] 同属进程级单例，但职责不同：这里只承载一个布尔标记，
 * 不携带导航栈。
 *
 * 写入方：
 *  - 设置页导入 / 清除配置成功后调 [mark]；
 *  - 引导页（MigrationPage）导入配置成功后调 [mark]。
 *
 * 读取方：MainActivity 在真正进入主页（wizardDone = true）后观察 [pending]，
 * 弹出唯一确定按钮的重启 dialog。引导页导入时 wizardDone 仍为 false，提示会被
 * 延后到引导流程走完、进入主页之后再弹，符合「先过完引导页」的要求。
 *
 * 不提供显式 consume：重启会重建进程，StateFlow 自然回到初始 false；这样即使用户
 * 在 dialog 出现后短暂切页，标记也不会丢失。
 */
object AppRestartPromptState {
    private val _pending = MutableStateFlow(false)
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    /** 标记下一次进入主页时需要提示重启应用。 */
    fun mark() {
        _pending.value = true
    }
}
