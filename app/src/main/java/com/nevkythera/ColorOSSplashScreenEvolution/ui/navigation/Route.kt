package com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * 单 Activity 导航的全部目的地。路由是值类型，作为 Navigation3 back stack 的稳定标识。
 *
 * 一组页面共用同一套配置读写（[CseConfigStore] 由 AppState 统一持有），因此这里只
 * 描述"去哪一页"，不携带配置数据。带参数的页面（如单应用背景详情）把参数放在
 * 路由值里，保证返回栈重建时仍能还原。
 */
@Serializable
sealed interface Route : NavKey {

    /** 首页（三 tab：首页 / 设置 / 关于）。 */
    @Serializable
    data object Home : Route

    /** 图标 / 底栏 / 背景 / 动画 / 杂项五个配置页，对应原 Destination。 */
    @Serializable
    data object Icon : Route

    @Serializable
    data object Bottom : Route

    @Serializable
    data object Background : Route

    @Serializable
    data object Animation : Route

    @Serializable
    data object Misc : Route

    /** 额外功能（AOSP 过渡动画）。 */
    @Serializable
    data object ExtraFeatures : Route

    /** 系统界面相关设置。 */
    @Serializable
    data object SystemUI : Route

    /** 检查更新。 */
    @Serializable
    data object Update : Route

    /** 设定页：应用配置（主题/图标/语言/日志）与配置管理（导入导出）。 */
    @Serializable
    data object Settings : Route

    /** 锁屏进入桌面动画。 */
    @Serializable
    data object LauncherUnlock : Route

    /** 锁屏进入桌面 · 进场动画。 */
    @Serializable
    data object LauncherEnterAnim : Route

    /** 退出动画。 */
    @Serializable
    data object ExitAnimation : Route

    /** splashscreen 作用域名单。 [mode] 区分普通作用域 / splash 获取 / 强制显示。 */
    @Serializable
    data class Scope(val mode: ScopeMode) : Route

    /** 单应用自定义背景名单。 */
    @Serializable
    data object PerAppBgScope : Route

    /** 作用域名单的三种形态。 */
    @Serializable
    enum class ScopeMode {
        NORMAL,
        SPLASH_ACQUIRE,
        FORCE_SHOW,
    }
}
