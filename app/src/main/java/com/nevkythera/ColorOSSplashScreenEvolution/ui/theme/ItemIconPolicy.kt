package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import androidx.compose.runtime.compositionLocalOf

/**
 * v522：标记「二级子页面内的设置条目不显示图标」。
 *
 * 用户反馈（v521 修错）：要删的是「底部」等二级功能页里每个开关/选项行左侧的图标，
 * 而不是首页「模块功能」分组的大入口图标（那个已恢复）。所有二级页共用
 * [com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage] 骨架，由其统一
 * 注入 `true`；各 widget 读取后忽略传入的 iconRes。
 *
 * 默认 `false`，因此首页 / 主页 / 其它直接调用不受影响；M3E 与 COUI 主题行为一致。
 */
val LocalHideItemIcon = compositionLocalOf { false }
