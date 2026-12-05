package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.lsp

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * v556：引导页 LSPosed 状态桥（严格复刻 ONextBox C17 引导的页面契约，
 * 底层改用 CSE 自己的 [XposedRepo] 激活检测）。
 *
 * 字段/枚举与原版逐一对齐，OnboardingScreen 无需改动即可编译；
 * 「可继续」以模块是否已激活为准，激活即 READY。
 */
object LsposedScopeRequester {

    data class StatusSnapshot(
        val moduleState: LspModuleState = LspModuleState.UNKNOWN,
        val status: LspStatus = LspStatus.CHECKING,
        val serviceConnected: Boolean = false,
        val frameworkVersionText: String? = null,
        val verifiedScopes: Set<String>? = null,
        val missingScopes: Set<String> = emptySet(),
        val isRefreshing: Boolean = false,
        val source: String = "none",
        val reason: String = "checking",
    ) {
        val moduleEnabled: Boolean get() = moduleState == LspModuleState.ENABLED
        val isReady: Boolean get() = moduleEnabled && status == LspStatus.READY
        val moduleReady: Boolean get() = isReady
        val canContinue: Boolean get() = moduleEnabled && !isRefreshing &&
            status != LspStatus.CHECKING && status != LspStatus.API_UNSUPPORTED
        val hasSystemScope: Boolean get() = "system" in verifiedScopes.orEmpty()
        val hasAndroidScope: Boolean get() = "android" in verifiedScopes.orEmpty()
        val hasSystemUiScope: Boolean get() = "com.android.systemui" in verifiedScopes.orEmpty()
        val hasSettingsScope: Boolean get() = "com.android.settings" in verifiedScopes.orEmpty()
        val hasLauncherScope: Boolean get() = "com.android.launcher" in verifiedScopes.orEmpty()
        val hasAodScope: Boolean get() = "com.oplus.aod" in verifiedScopes.orEmpty()
        val hasRequiredScopes: Boolean get() = hasSystemScope && hasSystemUiScope
    }

    enum class ManagerOpenMethod { PACKAGE_LAUNCHER, PACKAGE_COMPONENT, LSPOSED_DEEP_LINK, ROOT_SECRET_CODE }

    enum class ManagerOpenStatus { OPENED, REQUEST_DISPATCHED, FAILED }

    data class ManagerOpenResult(
        val status: ManagerOpenStatus,
        val method: ManagerOpenMethod? = null,
        val target: String? = null,
        val failureSummary: String? = null,
    ) {
        val isSuccess: Boolean get() = status != ManagerOpenStatus.FAILED
    }

    private val mutableStates = MutableStateFlow(StatusSnapshot())
    val states: StateFlow<StatusSnapshot> = mutableStates.asStateFlow()

    /** 用 CSE 的激活状态刷新快照。 */
    fun refreshSnapshot(context: Context? = null): StatusSnapshot {
        val repo = context?.let { com.Nevkythera.ColorOSSplashScreenEvolution.data.XposedRepo.getInstance(it) }
        val active = repo?.isActive == true
        val info = repo?.frameworkInfo()
        val snapshot = if (active) {
            StatusSnapshot(
                moduleState = LspModuleState.ENABLED,
                status = LspStatus.READY,
                serviceConnected = true,
                frameworkVersionText = info?.let { "${it.name} ${it.version}" },
                verifiedScopes = info?.scope?.toSet(),
                source = "cse_xposed_repo",
                reason = "active",
            )
        } else {
            StatusSnapshot(
                moduleState = LspModuleState.DISABLED,
                status = LspStatus.WAITING_CONNECTION,
                source = "cse_xposed_repo",
                reason = "module_not_active",
            )
        }
        mutableStates.value = snapshot
        return snapshot
    }

    /** 打开 LSPosed 管理器（标准包名启动）。 */
    fun openManager(context: Context): ManagerOpenResult {
        val candidates = listOf(
            "org.lsposed.manager",
            "com.topjohnwu.magisk",
        )
        for (pkg in candidates) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return ManagerOpenResult(ManagerOpenStatus.OPENED, ManagerOpenMethod.PACKAGE_LAUNCHER, pkg)
            }
        }
        return ManagerOpenResult(
            ManagerOpenStatus.FAILED,
            failureSummary = "LSPosed manager not installed",
        )
    }

    /** 请求必要作用域：引导页仅提供入口，实际由 LSPosed 管理器完成。 */
    fun requestRequiredScopes(): Boolean {
        return false
    }
}
