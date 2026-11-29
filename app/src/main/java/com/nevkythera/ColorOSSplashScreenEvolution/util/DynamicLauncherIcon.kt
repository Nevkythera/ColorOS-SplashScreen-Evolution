package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import androidx.core.content.ContextCompat
import com.Nevkythera.ColorOSSplashScreenEvolution.R

/**
 * 运行时莫奈取色的应用内图标合成（v309 初版 → v310 几何对齐）。
 *
 * 背景（用户反馈）：
 *  ①「两个新图标都没有跟随系统颜色取色的效果，都是墨蓝色」→ v309 修复：
 *     桌面取色通道（系统主题图标 `<monochrome>` 层）改规范纯白剪影；
 *     应用内展示改运行时莫奈取色分层合成。
 *  ②「模块内图标显示的像素小人和桌面显示的位置和大小都不一致」→ v310 修复：
 *     v309 用裸 `LayerDrawable` 满边界绘制，而桌面启动器走
 *     `AdaptiveIconDrawable` —— AOSP 源码实证其把图层画到 **1.5 倍边界**
 *     （`EXTRA_INSET_PERCENTAGE = 1/4`，视口缩放 1/1.5 ≈ 66.7%），再用设备
 *     `config_icon_mask` 自掩码。两者几何差 1.5 倍 → 应用内小人明显偏大、
 *     位置偏移。本版改用 `AdaptiveIconDrawable` 承载动态分层，与桌面**同一条
 *     渲染管线**（同视口缩放、同设备掩码），几何逐像素对齐；外层圆角裁剪
 *     一并撤掉（掩码由 drawable 自己按设备配置画，桌面什么样这里就什么样）。
 *
 * 合成结构（AdaptiveIconDrawable 的 background / foreground）：
 *  - 主图标：background = `primaryContainer`；foreground = 人物像素画
 *    （**烘焙原样保留**）+ CSE 字样染 `primary`；
 *  - 备用图标：background = `primaryContainer`；foreground = 四叶草染
 *    `primary` + CSE knockout 染背景色（knockout 语义：与背景同色透字母）。
 *
 * 色角色映射与 v296–v300 烘焙设计逐档对齐（Material 3 tone）：
 *  - 浅色：背景 tone90 `#C2E8FC` ↔ `primaryContainer`；图形 tone40
 *    `#1A708E` ↔ `primary`；
 *  - 暗色：背景 tone30 `#0B3E50` ↔ `primaryContainer`；图形 tone80
 *    `#77D2FA` ↔ `primary`。
 * 应用主题（[com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme]）
 * 在 API 31+ 走 `dynamicLightColorScheme` / `dynamicDarkColorScheme`，
 * 上述角色即用户壁纸派生的系统莫奈色 —— 图标自此随主题/壁纸实时取色。
 *
 * 资源（drawable-nodpi，无密度换算，几何与桌面图标逐像素一致）：
 *  - `ic_main_person` / `ic_main_cse` / `ic_bu_clover` / `ic_bu_cse`
 *    （由 build_icon_v309.py 生成；主图标拆分与原前景 alpha 0 像素差异）。
 */
object DynamicLauncherIcon {

    /**
     * 构建动态取色的应用图标 Drawable（AdaptiveIconDrawable，含设备掩码）。
     *
     * @param backup true = 四叶草备用图标，false = 主图标（人物像素画）
     * @param bgColor   背景色（`MaterialTheme.colorScheme.primaryContainer`）
     * @param glyphColor 图形色（`MaterialTheme.colorScheme.primary`）；
     *                   备用图标的 CSE knockout 用 [bgColor] 染（与背景同色）
     */
    fun build(context: Context, backup: Boolean, bgColor: Int, glyphColor: Int): Drawable {
        val foreground = LayerDrawable(
            if (backup) {
                arrayOf(
                    tinted(context, R.drawable.ic_bu_clover, glyphColor),
                    tinted(context, R.drawable.ic_bu_cse, bgColor)
                )
            } else {
                arrayOf(
                    // 人物像素画原样保留（多色像素画，不参与染色）
                    raw(context, R.drawable.ic_main_person),
                    tinted(context, R.drawable.ic_main_cse, glyphColor)
                )
            }
        )
        return AdaptiveIconDrawable(ColorDrawable(bgColor), foreground)
    }

    private fun raw(context: Context, resId: Int): Drawable =
        ContextCompat.getDrawable(context, resId)!!.mutate()

    /** 取位图并整体染色（SRC_IN：保留 alpha，替换颜色）。 */
    private fun tinted(context: Context, resId: Int, color: Int): Drawable =
        ContextCompat.getDrawable(context, resId)!!.mutate().apply { setTint(color) }
}
