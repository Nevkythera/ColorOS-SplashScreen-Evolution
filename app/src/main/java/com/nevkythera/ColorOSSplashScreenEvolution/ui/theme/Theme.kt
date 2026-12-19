@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import android.R
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberPlatformOverscrollFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.theme.PaletteStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.theme.ThemeColorSpec
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.theme.dynamicColorScheme
import io.github.suqi8.coui.kmp.basic.SwitchColors
import io.github.suqi8.coui.kmp.basic.SwitchDefaults
import io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.suqi8.coui.kmp.utils.COUIOverscrollFactory

/**
 * 始终可用的**系统莫奈配色**（壁纸派生，SPEC_2026）。
 *
 * 与 COUI 莫奈开关解耦 —— 开关只决定 COUI 色板是否走莫奈映射，Hero 图标 /
 * 卡片图标取色则直接读这套色，避免 COUI 官方单色映射把角色钉成纯色。
 */
val LocalSystemMonetColors = compositionLocalOf<ColorScheme?> { null }

/** 在系统作用域内计算一套莫奈色（需要 LocalContext，故做成 Composable）。 */
@Composable
fun rememberSystemMonetColorScheme(dark: Boolean): ColorScheme {
    val context = LocalContext.current
    return remember(dark) {
        dynamicColorScheme(
            keyColor = Color(context.getColor(R.color.system_accent1_500)),
            isDark = dark,
            style = PaletteStyle.TonalSpot,
            contrastLevel = 0.0,
            colorSpec = ThemeColorSpec.SPEC_2026,
        )
    }
}

/**
 * 卡片图标染色口径。
 *
 * COUI + 莫奈开启时，卡片内的图标全部跟随系统莫奈 primary；
 * M3E 或 COUI 关闭莫奈时保持原有 token（不误伤既有主题）。
 */
@Composable
fun cardIconTint(fallback: Color): Color {
    val monet = LocalSystemMonetColors.current
    return if (LocalAppUiStyle.current == AppUiStyle.COUI &&
        LocalCouiMonet.current && monet != null
    ) {
        monet.primary
    } else {
        fallback
    }
}

/**
 * COUI 开关取色。
 *
 * COUI 默认 `SwitchDefaults.switchColors()` 在深色 + 莫奈映射下，
 * `checkedTrackColor` / `checkedThumbColor` 会走 COUI 单色派生，真机上出现
 * 「轨道/滑块取色与卡片莫奈色不一致」。这里只在 COUI + 莫奈开启时，把
 * 选中态轨道与滑块显式锚到同一套系统莫奈色；其余情况保留 COUI 官方默认，
 * 不误伤 M3E 与固定色板。
 */
@Composable
fun couiSwitchColors(): SwitchColors {
    val monet = LocalSystemMonetColors.current
    val useSystemMonet = LocalAppUiStyle.current == AppUiStyle.COUI &&
        LocalCouiMonet.current && monet != null
    return SwitchDefaults.switchColors(
        checkedThumbColor = if (useSystemMonet) monet!!.onPrimary
            else COUITheme.colorScheme.onPrimary,
        uncheckedThumbColor = if (useSystemMonet) monet!!.onPrimary
            else COUITheme.colorScheme.labelOnColor,
        checkedTrackColor = if (useSystemMonet) monet!!.primary
            else COUITheme.colorScheme.primary,
    )
}

/**
 * CSE 应用主题。
 *
 * ## 主题 A —— Material 3 Expressive（默认，完整保留）
 * 配色完全复刻 Amalor 的 material-kolor 动态方案：以系统强调色
 * `android.R.color.system_accent1_500` 为种子，[dynamicColorScheme] 生成 M3E 配色，
 * 经 [MaterialExpressiveTheme] + [MotionScheme.expressive] 接管四套 token。
 *
 * ## 主题 B —— COUI 17（ColorOS 17 风格）
 * [COUITheme] 提供 ColorOS 17 配色，色槽经 [couiBridgedColorScheme] 桥接成 Material3
 * [ColorScheme] 喂给 [MaterialExpressiveTheme]；基础 widget 通过 [LocalAppUiStyle]
 * 内部切换为 COUI 原生控件（Card / BasicComponent），实现真正的 ColorOS 风格。
 *
 * ## COUI 取色
 * COUI 分支完全由 [ThemeColorPreset] 驱动，走 COUI 官方 [ThemeController]：
 *   · COUI蓝：固定色板（`themeColor = COUIThemeColors.Blue`）；
 *   · 彩色预设：以预设 seed 作为 `keyColor`，走 COUI 原生 Monet 配色；
 *   · 跟随系统：`keyColor = null`，由 COUI `platformDynamicColors` 跟随系统壁纸。
 * 深浅由 [darkTheme] 决定（MonetDark / MonetLight 或 Dark / Light）。
 *
 * ## 系统莫奈色（与 COUI 预设解耦）
 * [LocalSystemMonetColors] 始终单独算一套壁纸派生的系统莫奈色，供 Hero 图标 /
 * 卡片图标 / 开关取色直取，避免 COUI 单色映射把这些角色钉成纯色。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    /** 强制 COUI 样式 —— 启动引导页专用（无论用户选了哪种主题都走 COUI）。 */
    forceCoui: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val store = remember { ConfigStore(context) }
    val cfg = store.read()
    val isCoui = forceCoui || cfg.uiTheme == CseConfig.UI_THEME_COUI
    // 按主题解析生效预设：M3E 下 COUI 专属的 COUI蓝临时视为「跟随系统」，
    // 持久化值不动，切回 COUI 仍恢复用户原来的选择。
    val preset = ThemeColorPreset.resolve(cfg.themeColorPreset, isCoui)
    val useMonet = isCoui && preset.isMonet
    // 系统莫奈色始终计算一套，供 Hero / 卡片图标直取（与 COUI 预设解耦）。
    val systemMonet = rememberSystemMonetColorScheme(darkTheme)

    // 外层安全基线：只提供深浅固定色板，不进任何 Monet 模式。
    val controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.System) }

    // 内层按预设构造 COUI 官方 controller：固定色族 / 种子莫奈 / 跟随系统壁纸。
    val resolvedController = remember(darkTheme, isCoui, preset) {
        when {
            !isCoui -> ThemeController(
                colorSchemeMode = if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light
            )
            preset.isMonet -> ThemeController(
                colorSchemeMode = if (darkTheme) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight,
                keyColor = preset.keyColor(),
            )
            else -> ThemeController(
                colorSchemeMode = if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light,
                themeColor = preset.themeColor(),
            )
        }
    }

    COUITheme(controller = controller) {
        // 内层注入预设驱动的最终色板。
        COUITheme(controller = resolvedController) {
            val colorScheme: ColorScheme? = if (isCoui) {
                couiBridgedColorScheme()
            } else {
                if (dynamicColor) {
                    // M3E 也跟随预设：彩色预设用各自的 seed 生成整套 M3E 色板；
                    // 「跟随系统」（含 COUI蓝切过来的临时映射）用系统强调色。
                    val m3eKeyColor = preset.seedHex?.let { Color(it) }
                        ?: Color(context.getColor(R.color.system_accent1_500))
                    remember(darkTheme, m3eKeyColor) {
                        dynamicColorScheme(
                            keyColor = m3eKeyColor,
                            isDark = darkTheme,
                            style = PaletteStyle.TonalSpot,
                            contrastLevel = 0.0,
                            colorSpec = ThemeColorSpec.SPEC_2026,
                        )
                    }
                } else {
                    if (darkTheme) null else expressiveLightColorScheme()
                }
            }

            CompositionLocalProvider(
                LocalAppUiStyle provides if (isCoui) AppUiStyle.COUI else AppUiStyle.M3E,
                // overscroll 分流在下方内层 provider 完成（M3E 需平台原生 factory，
                // 必须在有 LocalContext/LocalDensity 的作用域里 remember），此处不提供。
                // 把莫奈开关透传给取色 helper —— COUI + 无莫奈时关于页几何图形用淡蓝。
                LocalCouiMonet provides useMonet,
                LocalSystemMonetColors provides systemMonet,
            ) {
            // M3E 主题要用 Android 原生 overscroll 形变（EdgeEffect 拉伸/发光），
            // 而不是 null（禁用）。COUITheme 在最外层全局注入了 COUIOverscrollFactory，
            // 这里分流：COUI 保留 COUI 弹簧，M3E 换回平台原生 factory。
            // rememberPlatformOverscrollFactory 必须在 CompositionLocalProvider 内调用
            // （需要 LocalContext/LocalDensity），故用一个内层 provider 覆盖 LocalOverscrollFactory。
            val m3eOverscrollFactory = rememberPlatformOverscrollFactory()
            val effectiveOverscroll = if (isCoui) COUIOverscrollFactory else m3eOverscrollFactory
            CompositionLocalProvider(
                LocalOverscrollFactory provides effectiveOverscroll,
            ) {
            MaterialExpressiveTheme(
                colorScheme = colorScheme,
                motionScheme = MotionScheme.expressive(),
            ) {
                    if (isCoui) {
                        // 不在此显式提供 NavigationEventDispatcherOwner：单 Activity 下
                        // COUI 的 Window* 组件（dialog / popup / sheet）会经 WindowNavigationEventScope
                        // 从本窗口 view tree 解析 owner，页面内的 NavigationBackHandler 则继承同一
                        // ViewTree owner。若在此注入独立 owner，会把上面两者都遮蔽到收不到系统返回
                        // 事件的 dispatcher，令预测返回预览退化成 Activity 默认的「回桌面」动画。
                        // 所有页面共用一个 COUI Scaffold —— 它自带 COUIPopupHost，
                        // 是 OverlayDialog / OverlayInputDialog / OverlayDropdownPopup 的官方承载。
                        // 内容整体录制为 overlay backdrop，popup host 作为兄弟节点采样它，
                        // 得到 ColorOS 17 对话框/菜单的背板模糊与材质描边。
                        val overlayBackdrop = rememberCouiPageBackdrop(
                            COUITheme.colorScheme.backgroundWithCard
                        )
                        val overlayBlur = remember(overlayBackdrop) {
                            couiPopupMaterialBlurProvider(overlayBackdrop)
                        }
                        io.github.suqi8.coui.kmp.basic.Scaffold(
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
                        ) { _ ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .couiLayerBackdrop(overlayBackdrop)
                            ) {
                                CompositionLocalProvider(
                                    LocalPopupMaterialBlur provides overlayBlur,
                                    LocalCouiOverlayBackdrop provides overlayBackdrop,
                                ) {
                                    content()
                                }
                            }
                        }
                    } else {
                        content()
                    }
                }
            }
        }
    }
}
}

/**
 * COUI 17 [COUITheme.colorScheme] → Material3 [ColorScheme] 桥接。
 *
 * COUI 的 `Colors` 是自定义类型（色槽为 COUI 官方命名），不能直接喂给
 * [MaterialExpressiveTheme]。这里把关键角色一一映射，让现有 M3 组件呈现 ColorOS 配色。
 * 未映射的槽走 M3 默认值 —— 缺失个别槽不会影响编译或显示。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun couiBridgedColorScheme(): ColorScheme {
    val c = COUITheme.colorScheme
    return expressiveLightColorScheme().copy(
        primary = c.primary,
        onPrimary = c.onPrimary,
        primaryContainer = c.containerTheme,
        onPrimaryContainer = c.labelPrimary,
        inversePrimary = c.primary,
        secondary = c.secondary,
        onSecondary = c.labelOnColor,
        secondaryContainer = c.secondaryContainer,
        onSecondaryContainer = c.labelSecondary,
        tertiary = c.additional,
        onTertiary = c.labelOnColor,
        tertiaryContainer = c.assist,
        onTertiaryContainer = c.labelOnColor,
        background = c.background,
        onBackground = c.labelPrimary,
        surface = c.surface,
        onSurface = c.labelPrimary,
        surfaceVariant = c.surfaceWithCard,
        onSurfaceVariant = c.labelSecondary,
        surfaceTint = c.primary,
        inverseSurface = c.labelPrimary,
        inverseOnSurface = c.background,
        error = c.error,
        onError = c.onError,
        errorContainer = c.errorTextBg,
        onErrorContainer = c.labelPrimary,
        outline = c.outline,
        outlineVariant = c.divider,
        scrim = c.mask,
        // 卡片/背景分层（复刻 COUI 原生语义，ONY 同款）：
        //   COUI 里 backgroundWithCard=#F0F1F2（分组底，比页面深一阶），
        //   cardBackground=#FFF（卡片浮在其上）。
        //   旧映射把 surfaceContainer 指向 backgroundWithCard 又让 LargeTitlePage
        //   页底色也读 surfaceContainer → 卡片与背景同色。现将页面四大 surface 角色
        //   统一锚到 c.background / c.surface / c.backgroundWithCard 的真实梯度，
        //   卡片（COUI Card 自取 cardBackground=白）自然浮起。
        surfaceContainer = c.backgroundWithCard,
        surfaceContainerHigh = c.backgroundElevatedWithCard,
        surfaceContainerHighest = c.cardPressed,
        surfaceContainerLow = c.surfaceWithCard,
        surfaceContainerLowest = c.background,
        surfaceBright = c.card,
        surfaceDim = c.backgroundWithCard,
    )
}
