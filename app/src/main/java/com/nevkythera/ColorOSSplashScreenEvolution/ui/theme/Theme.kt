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
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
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
import io.github.suqi8.coui.kmp.theme.Colors
import io.github.suqi8.coui.kmp.theme.MonetRoles
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.suqi8.coui.kmp.theme.mapMd3RolesToCOUIColorsCommon
import io.github.suqi8.coui.kmp.utils.COUIOverscrollFactory

/**
 * v528：始终可用的**系统莫奈配色**（壁纸派生，SPEC_2026）。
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
 * v528：卡片图标染色口径。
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
 * v529：COUI 开关取色。
 *
 * COUI 默认 `SwitchDefaults.switchColors()` 在深色 + 自算莫奈映射下，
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
 * CSE 应用主题（v518 起双主题，v519 修复 COUI 莫奈崩溃 + 控件风格）。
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
 * ## 莫奈取色（v519 重写，已修复崩溃）
 * **不再使用 COUI 原生 `ColorSchemeMode.MonetSystem`** —— COUI 2.1.0 的 Monet 路径
 * 依赖 `com.materialkolor.scheme.SchemeTonalSpot` 等类，而本工程 vendoring 的是
 * material-kolor 6.0.0（这些类已挪包/未打包），开启后必现 NoClassDefFoundError。
 * 现改为 ONextBox 同款做法：
 *   1. 以系统强调色（壁纸派生）为 seed；
 *   2. 用工程 vendored 6.0.0 的 [dynamicColorScheme] 算出 MD3 配色；
 *   3. [toCouiColors] 把 MD3 角色映射进 COUI 固定色板；
 *   4. 通过 `COUITheme(colors = ...)` 注入，完全绕开 COUI 的 Monet 代码路径。
 *
 * ## 嵌套顺序（关键）
 * 外层 `COUITheme(controller=System)` 只提供**安全固定色板**作为映射基线，
 * 绝不启用任何 Monet 模式；内层 `COUITheme(colors=...)` 注入最终色（固定或莫奈）。
 * 桥接函数必须在内层 content 中调用才能读到最终色。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    /** v556：强制 COUI 样式 —— 启动引导页专用（无论用户选了哪种主题都走 COUI）。 */
    forceCoui: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val store = remember { ConfigStore(context) }
    val cfg = store.read()
    val isCoui = forceCoui || cfg.uiTheme == CseConfig.UI_THEME_COUI
    val useMonet = isCoui && cfg.couiMonet
    // v528：系统莫奈色始终计算一套，供 Hero / 卡片图标直取（与 COUI 开关解耦）。
    val systemMonet = rememberSystemMonetColorScheme(darkTheme)

    // 安全基线 controller：永远 System（深浅色板），绝不进 MonetSystem 分支。
    val controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.System) }

    COUITheme(controller = controller) {
        val baseCoui = COUITheme.colorScheme

        // v519：自算莫奈色。仅在 COUI 主题 + 莫奈开关同时打开时计算。
        val monetColors = remember(darkTheme, isCoui, useMonet, baseCoui.primary) {
            if (!useMonet) {
                null
            } else {
                val seed = Color(context.getColor(R.color.system_accent1_500))
                val md3 = dynamicColorScheme(
                    keyColor = seed,
                    isDark = darkTheme,
                    style = PaletteStyle.TonalSpot,
                    contrastLevel = 0.0,
                    colorSpec = ThemeColorSpec.SPEC_2026,
                )
                md3.toCouiColors(darkTheme)
            }
        }

        // 内层注入最终 COUI 色板：莫奈开 → 自算色；否则 → 固定色板。
        COUITheme(colors = monetColors ?: baseCoui) {
            val colorScheme: ColorScheme? = if (isCoui) {
                couiBridgedColorScheme()
            } else {
                if (dynamicColor) {
                    remember(darkTheme) {
                        dynamicColorScheme(
                            keyColor = Color(context.getColor(R.color.system_accent1_500)),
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
                // v526：overscroll 分流改由下方内层 provider 完成（M3E 需平台原生 factory，
                // 必须在有 LocalContext/LocalDensity 的作用域里 remember），此处不再提供。
                // v526：把莫奈开关透传给取色 helper —— COUI + 无莫奈时关于页几何图形用淡蓝。
                LocalCouiMonet provides useMonet,
                LocalSystemMonetColors provides systemMonet,
            ) {
            // v526：M3E 主题要用 Android 原生 overscroll 形变（EdgeEffect 拉伸/发光），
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
                        // v525 修复 dropdown/dialog 调用即崩：
                        // COUI 的 OverlayDialog / OverlayDropdownPopup 最终都会进入
                        // COUIPopupUtils.PopupEntry / DialogContentLayout，两者都调用
                        // NavigationBackHandler；而 NavigationEventHandler 在
                        // LocalNavigationEventDispatcherOwner.current == null 时会直接抛
                        // IllegalStateException("No NavigationEventDispatcher was provided ...")。
                        // v524 只套了 COUI Scaffold（提供 popup/dialog state host），没有提供
                        // dispatcher owner，所以一触发就崩。这里用官方 API 创建根 owner 并注入，
                        // 覆盖所有 COUI overlay 的 back handler。
                        val navigationOwner = rememberNavigationEventDispatcherOwner(parent = null)
                        CompositionLocalProvider(
                            LocalNavigationEventDispatcherOwner provides navigationOwner,
                        ) {
                            // v524：所有 Activity 共用一个 COUI Scaffold —— 它自带 COUIPopupHost，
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
 * MD3 [ColorScheme] → COUI [Colors] 映射（v526：改用 COUI 官方角色映射）。
 *
 * v519~v525 用手写 `.copy()` 只覆盖十来个槽，莫奈下卡片色/图标染色与 ColorOS 17 不符。
 * v526 照 ONextBox 同款做法：直接调用 COUI 官方 [mapMd3RolesToCOUIColorsCommon]，
 * 把 MD3 全套 tonal 角色喂给 [MonetRoles]，由 COUI 单色规则统一推导：
 *   · 卡片色（card / cardBackground / surfaceContainer*）——官方 tonal 梯度；
 *   · 图标染色（labelTheme / primaryText / link / disable）——由 COUIThemeColor.fromColor(primary)
 *     走 single-color token 派生，而非粗暴地全设成 primary；
 *   · 状态层/禁用态/色环等 COUI 专有槽也一并得到正确取值。
 *
 * [mapMd3RolesToCOUIColorsCommon] / [MonetRoles] 在 COUI 2.1.0 里是 internal，
 * 文件头已用 @file:Suppress("INVISIBLE_REFERENCE","INVISIBLE_MEMBER") 放行（ONY 同款）。
 */
private fun ColorScheme.toCouiColors(dark: Boolean): Colors = mapMd3RolesToCOUIColorsCommon(
    MonetRoles(
        primary = primary,
        onPrimary = onPrimary,
        primaryFixed = primaryFixed,
        onPrimaryFixed = onPrimaryFixed,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
        onSurfaceVariant = onSurfaceVariant,
    ),
    dark,
)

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
        // v520 卡片/背景分层（复刻 COUI 原生语义，ONY 同款）：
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
