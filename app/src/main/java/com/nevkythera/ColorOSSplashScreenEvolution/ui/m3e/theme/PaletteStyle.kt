package com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.theme


/**
 * 复刻自 Amalor（Material You For ColorOS 配套管理应用）的 M3E 配色枚举。
 * 仅作 UI 库引入，保留全部控件（含未使用项）。
 */
enum class PaletteStyle(val displayName: String, val desc: String = "") {
    TonalSpot("Tonal Spot"),
    Neutral("Neutral"),
    Vibrant("Vibrant"),
    Expressive("Expressive"),
    Rainbow("Rainbow"),
    FruitSalad("FruitSalad"),
    Monochrome("Monochrome"),
    Fidelity("Fidelity"),
    Content("Content"),
    ;

    /**
     * 该风格是否支持 2025 / 2026 取色规范。
     *
     * 两者支持范围一致：2026 规范是在 2025 之上扩展（`ColorSpec2026` 以
     * `extendSpecVersion(SPEC_2026, ...)` 逐色覆盖），未覆盖的角色回落到 2025，
     * 因此能跑 2025 的风格同样能跑 2026。
     */
    val supportsSpec2025: Boolean
        get() = supportsModernSpec

    val supportsSpec2026: Boolean
        get() = supportsModernSpec

    private val supportsModernSpec: Boolean
        get() = this == TonalSpot ||
            this == Neutral ||
            this == Vibrant ||
            this == Expressive

    companion object {
        fun fromValueOrDefault(value: String) = entries.find { it.name == value } ?: Expressive
    }
}
