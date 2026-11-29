package com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.theme

/**
 * 复刻自 Amalor 的配色规范版本枚举。
 *
 * 工具链已升级到 Kotlin 2.4.10，取色引擎随之切到 material-kolor 6.0.0
 * （`material-color-utilities` + `material-kolor-core` + `material-kolor-material3`
 * 三模块源码 vendoring），因此 2026 规范可用。
 *
 * 三档与引擎 `ColorSpec.SpecVersion` 一一对应：
 *  - SPEC_2021：Material 3 初代取色（2021）；
 *  - SPEC_2025：Material 3 Expressive 取色；
 *  - SPEC_2026：2026 取色，在 2025 基础上扩展（新增 CMF 变体等）。
 */
enum class ThemeColorSpec(val displayName: String) {
    SPEC_2021("Material 3 (2021)"),
    SPEC_2025("Expressive (2025)"),
    SPEC_2026("Expressive (2026)"),
    ;

    companion object {
        fun fromValueOrDefault(value: String) = entries.find { it.name == value } ?: SPEC_2026
    }
}
