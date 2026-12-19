package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import android.os.Build
import androidx.compose.ui.graphics.Color
import io.github.suqi8.coui.kmp.theme.COUIThemeColor
import io.github.suqi8.coui.kmp.theme.COUIThemeColors

/**
 * COUI 主题色预设。索引与 [com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig.themeColorPreset]
 * 对应，以 ordinal 持久化。
 *
 * - [CouiBlue]：不启用莫奈，使用 COUI 官方蓝主题族（[themeColor]），配色固定。
 * - monet 系列：走 COUI 官方莫奈配色（`colorsFromSeed`），以 [seedHex] 为种子色。
 * - [FollowSystem]：走 COUI `platformDynamicColors`，跟随系统壁纸取色，需 Android 12（API 31）。
 *
 * 全程只用 COUI 官方 API，不含自研取色算法。
 */
enum class ThemeColorPreset(
    val label: String,
    val isMonet: Boolean,
    val seedHex: Long?,
    val minSdk: Int = 23,
) {
    CouiBlue("COUI蓝", isMonet = false, seedHex = null),
    MonetBlue("蓝", isMonet = true, seedHex = 0xFF3482FFL),
    Green("绿色", isMonet = true, seedHex = 0xFF36D167L),
    Purple("紫色", isMonet = true, seedHex = 0xFF7C4DFFL),
    Red("红色", isMonet = true, seedHex = 0xFFEB3B2FL),
    Orange("橙色", isMonet = true, seedHex = 0xFFFF5722L),
    Yellow("黄色", isMonet = true, seedHex = 0xFFFFB21DL),
    Cyan("青色", isMonet = true, seedHex = 0xFF00BCD4L),
    FollowSystem("跟随系统", isMonet = true, seedHex = null, minSdk = Build.VERSION_CODES.S);

    /** 非莫奈模式下使用的 COUI 主题色族；仅 [CouiBlue] 返回官方蓝。 */
    fun themeColor(): COUIThemeColor? = if (!isMonet) COUIThemeColors.Blue else null

    /** 莫奈模式下作为 keyColor 种子；[FollowSystem] 返回 null 交给 COUI 跟随系统壁纸。 */
    fun keyColor(): Color? = if (isMonet) seedHex?.let { Color(it) } else null

    companion object {
        fun fromIndex(index: Int): ThemeColorPreset = entries.getOrNull(index) ?: CouiBlue

        /** 当前设备支持的预设（"跟随系统"在 A12 以下被过滤）。 */
        fun available(): List<ThemeColorPreset> = entries.filter { Build.VERSION.SDK_INT >= it.minSdk }

        /**
         * M3E 下可选的预设：[CouiBlue] 是 COUI 官方固定色族，在 M3E 里没有意义，隐藏。
         * 其余彩色预设（seed 莫奈）与 [FollowSystem] 都可用于 M3E。
         */
        fun availableForM3e(): List<ThemeColorPreset> = available().filter { it != CouiBlue }

        /**
         * 解析持久化的索引（COUI 口径）。预设在当前设备不可用时回退到 [CouiBlue]。
         * 启动引导页的取色选择器只在 COUI 下展开，沿用此口径。
         */
        fun resolve(index: Int): ThemeColorPreset = resolve(index, isCoui = true)

        /**
         * 按当前 UI 主题解析**生效**的预设。
         *
         * - COUI：直接按持久化值；
         * - M3E：[CouiBlue] 是 COUI 专属，用户从 COUI 切过来时**临时**按 [FollowSystem]
         *   取色（M3E 原生就是系统强调色），持久化值保持不动，切回 COUI 仍是 COUI蓝；
         *   一旦用户在 M3E 下显式选了别的配色，持久化值被改写，此后两个主题都跟随它。
         *
         * 低版本（A12 以下）下 [FollowSystem] 不可用，M3E 回退到 [MonetBlue]（seed 莫奈）。
         */
        fun resolve(index: Int, isCoui: Boolean): ThemeColorPreset {
            val preset = fromIndex(index)
            if (Build.VERSION.SDK_INT < preset.minSdk) {
                return if (isCoui) CouiBlue else MonetBlue
            }
            return if (!isCoui && preset == CouiBlue) FollowSystem else preset
        }

        /** 把旧版莫奈布尔开关映射到预设：开=跟随系统、关=COUI蓝。 */
        fun fromLegacyMonet(enabled: Boolean): Int =
            if (enabled) FollowSystem.ordinal else CouiBlue.ordinal
    }
}
