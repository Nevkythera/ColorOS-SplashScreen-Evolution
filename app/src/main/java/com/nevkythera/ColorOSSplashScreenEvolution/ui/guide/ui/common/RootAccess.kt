package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v556：引导页 Root 检测桥（严格复刻 ONextBox C17 引导的页面契约，
 * 底层改用 CSE 自己的 su 探测，不引入 libsu）。
 */
enum class RootAccessState {
    Checking, Granted, NotGranted, Error
}

data class RootAccessInfo(
    val state: RootAccessState,
    val uid: String? = null,
    val managerVersion: String? = null,
    val detail: String? = null,
)

private const val PREFS = "cse_guide_root_cache"
private const val KEY_STATE = "state"
private const val KEY_MANAGER = "manager"

/** 执行 su 探测（IO 线程调用）。 */
private fun probe(): RootAccessInfo {
    return try {
        val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "id -u; echo ---; which magisk ksud apatch 2>/dev/null"))
        val out = proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor()
        val uid = out.lineSequence().firstOrNull()?.trim()
        val manager = out.lineSequence().dropWhile { it.trim() != "---" }.drop(1)
            .map { it.trim() }.firstOrNull { it.isNotBlank() }
        if (uid == "0") {
            RootAccessInfo(RootAccessState.Granted, uid = uid, managerVersion = manager)
        } else {
            RootAccessInfo(RootAccessState.NotGranted, uid = uid)
        }
    } catch (t: Throwable) {
        RootAccessInfo(RootAccessState.Error, detail = t.message)
    }
}

suspend fun queryRootAccess(context: Context? = null): RootAccessInfo = withContext(Dispatchers.IO) {
    val result = probe()
    context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.apply {
        putString(KEY_STATE, result.state.name)
        putString(KEY_MANAGER, result.managerVersion)
        apply()
    }
    result
}

fun readCachedRootAccessInfo(context: Context): RootAccessInfo? {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val stateName = prefs.getString(KEY_STATE, null) ?: return null
    val state = RootAccessState.entries.firstOrNull { it.name == stateName } ?: return null
    return RootAccessInfo(state, managerVersion = prefs.getString(KEY_MANAGER, null))
}
