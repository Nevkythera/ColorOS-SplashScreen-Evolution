package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalCouiMonet
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette

/**
 * v512+：首页「已激活」高亮卡片 & 关于页双图形的 **M3E 几何图形取色**。
 *
 * ## 直接读取 navigation bar 图标所在的背景色块
 * `MainScreen` 底部导航栏选中图标背后的色块是：
 * ```kotlin
 * NavigationBarItemDefaults.colors(
 *     indicatorColor = MaterialTheme.colorScheme.secondaryContainer, ...)
 * ```
 * 这个色块就是「导航栏图标所在的背景色块」。本模块**直接读取这个角色色**
 * `MaterialTheme.colorScheme.secondaryContainer` 作为图形色，**不再用种子色重新派生**
 * （旧版 v505 用 `system_accent1_500` 的色相 + 固定 C16 + tone 90/30 重新算一套，被判定
 * 「取色不太好」，现已废弃）。
 *
 * 深 / 浅色模式天然满足：`secondaryContainer` 是 Material 角色色，会随系统深浅主题
 * 自动切换（浅色档 ≈ tone 90、深色档 ≈ tone 30），所以浅色模式图形偏浅、深色模式图形偏深，
 * 与导航栏那个色块完全一致。
 *
 * ## 与 [MaterialTheme] 同源、随主题重算
 * 因为读的是 `MaterialTheme.colorScheme`，主题（深/浅、动态取色）变化时图形色自动跟着变，
 * 无需手动传 `darkTheme` 参数。
 *
 * ## 碰撞兜底（仅状态卡片需要）
 * 首页状态卡片的 M3E 图形画在彩色卡片之上，若该角色色与卡片底色**完全相同**（极端主题），
 * 用同色相、相邻 tone 档兜底推开，保证图形仍可见。关于页双图形是模糊背景装饰，不存在
 * 与卡片底色对比的问题，直接用 [navBarIconBlockColor] 即可。
 */

/** navigation bar 色块 secondary palette 的染色度（TonalSpot 固定 C=16），仅用于碰撞兜底换档。 */
private const val SECONDARY_CHROMA = 16.0

/**
 * 直接读取导航栏图标背景色块（secondaryContainer）。深/浅随主题自动切换，
 * 与导航栏那个色块完全一致。任何异常都用当前主题兜底返回，绝不崩溃。
 */
@Composable
fun navBarIconBlockColor(): Color = MaterialTheme.colorScheme.secondaryContainer

/**
 * v520：关于页双几何图形的取色。
 *
 * - M3E / COUI+莫奈：沿用 [navBarIconBlockColor]（导航栏图标背景色块 secondaryContainer，
 *   随主题自动切换）—— 保持 v513 起的既有观感。
 * - **COUI 主题且未开莫奈**：改用 COUI 默认蓝的**淡色**档。原因：COUI 固定色板下
 *   secondaryContainer 与页面底色/卡片同阶，图形会「隐形」；用品牌蓝的浅色档既保证
 *   可见度，又贴合 ColorOS 17 的默认蓝色调。深浅色各取一档，均为低饱和淡蓝。
 */
@Composable
fun wizardFigureColor(): Color {
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI
    val monet = LocalCouiMonet.current
    return if (isCoui && !monet) {
        // ColorOS 17 默认蓝 #0080FF 的淡档：浅色底用 tone≈80，深色底用 tone≈70。
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        if (dark) Color(0xFF6FA8FF).copy(alpha = 0.55f)
        else Color(0xFF94BCFF).copy(alpha = 0.75f)
    } else {
        navBarIconBlockColor()
    }
}

/** 相对亮度（简化的 BT.709），仅用于挑选淡蓝档位。 */
private fun Color.luminance(): Float {
    val r = red.coerceIn(0f, 1f)
    val g = green.coerceIn(0f, 1f)
    val b = blue.coerceIn(0f, 1f)
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

/**
 * 状态卡片 M3E 图形取色：以导航栏图标背景色块为基准；若该角色色与卡片底色完全相同，
 * 用同色相、相邻 tone 档兜底推开，保证图形仍可见。
 */
@Composable
fun m3eSeedTint(
    cardBackground: Color,
): Color {
    val base = navBarIconBlockColor()
    return base.distinctFrom(cardBackground)
}

/**
 * 碰撞兜底：若基准色与卡片底色完全相同，沿同色相把 tone 推到相邻档（±12），
 * 保证图形仍可见。其它情况原样返回。全链路 `runCatching` 兜底，异常则退回原色。
 */
private fun Color.distinctFrom(background: Color): Color {
    if (this != background) return this
    return runCatching {
        val hct = Hct.fromInt(this.toArgb())
        val palette = TonalPalette.fromHueAndChroma(hct.hue, SECONDARY_CHROMA)
        val shifted = (hct.tone + 12.0).coerceIn(1.0, 99.0)
        Color(palette.tone(shifted.toInt()))
    }.getOrNull() ?: this
}
