package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.lsp

/**
 * v556：引导页 LSPosed 状态枚举（严格复刻 ONextBox C17 引导）。
 * 取值与官方保持一致，供引导页状态卡片与文案映射使用。
 */
enum class LspStatus {
    CHECKING, UNKNOWN, DISABLED, WAITING_CONNECTION, MISSING_SCOPE,
    WAITING_RESTART, API_UNSUPPORTED, READY,
}

/** CSE 侧的模块启用状态（对齐 ONextBox 的 LspModuleState）。 */
enum class LspModuleState {
    UNKNOWN, ENABLED, DISABLED,
}
