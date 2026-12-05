package com.Nevkythera.ColorOSSplashScreenEvolution.data

import android.content.Context
import android.content.SharedPreferences
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 自动检查冷却：6 小时内不重复请求 GitHub API。 */
private const val AUTO_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000

/** 更新检测状态。UI 完全由它驱动。 */
internal data class UpdateState(
    /** 弹窗是否显示。 */
    val visible: Boolean = false,
    /** 正在查询 GitHub。 */
    val checking: Boolean = false,
    /** 正在下载安装包。 */
    val downloading: Boolean = false,
    /** 已下载字节数（下载中）。 */
    val bytes: Long = 0,
    /** 下载完成、等待安装的安装包。 */
    val file: java.io.File? = null,
    /** 检测到的新版本（含更新说明）。 */
    val release: AppRelease? = null,
    /** 错误文案（非空时展示错误态）。 */
    val error: String? = null,
    /** v543：当前安装包是否来自临时调试模拟（安装时跳过版本比较，仅此入口为 true）。 */
    val debug: Boolean = false,
) {
    val downloadFraction: Float
        get() = release?.size?.takeIf { it > 0 }?.let { (bytes.toFloat() / it).coerceIn(0f, 1f) }
            ?: 0f
}

/**
 * 更新检测控制器（v538）。
 *
 * 由 Composable 用 `remember` 持有，生命周期跟随宿主；[scope] 用
 * `rememberCoroutineScope()` 传入。检测与下载都在 IO 协程，单飞（同时只有一个 Job）。
 */
internal class UpdateController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val currentVersion: String,
) {
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var job: Job? = null
    private val prefs: SharedPreferences =
        context.getSharedPreferences("cse_update", Context.MODE_PRIVATE)

    /**
     * 触发检测。
     *
     * @param manual 手动触发：总是显示弹窗（含「已是最新」/错误）；自动触发仅在有更新时弹。
     * @param force 忽略冷却（手动检查恒为 true）。
     */
    fun check(manual: Boolean, force: Boolean = false) {
        if (job?.isActive == true) return
        if (!manual && !force && !dueForAutoCheck()) return

        job = scope.launch {
            _state.value = UpdateState(visible = manual, checking = true)
            try {
                val release = withContext(Dispatchers.IO) { AppUpdate.latest(currentVersion) }
                prefs.edit().putLong(KEY_LAST_AUTO_CHECK, System.currentTimeMillis()).apply()
                _state.value = UpdateState(
                    visible = manual || release != null,
                    release = release,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = UpdateState(
                    visible = manual,
                    error = e.message?.takeIf { it.isNotBlank() } ?: "检测更新失败，请稍后重试",
                )
            }
        }
    }

    /** 开始下载（由 UI 在用户确认后调用）。 */
    fun download() {
        val release = _state.value.release ?: return
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = _state.value.copy(
                visible = true,
                error = null,
                downloading = true,
                bytes = 0,
                file = null,
            )
            try {
                val target = AppUpdate.apkFile(context.filesDir, release.version)
                val file = withContext(Dispatchers.IO) {
                    // withContext 的 lambda 自带 CoroutineScope 接收者，
                    // 直接取 coroutineContext；下载进度回调是普通 lambda，
                    // 用捕获到的 context 调非 suspend 的 ensureActive。
                    val downloadContext = coroutineContext
                    AppUpdate.download(release, target, { bytes ->
                        _state.value = _state.value.copy(bytes = bytes)
                    }) { downloadContext.ensureActive() }
                }
                _state.value = _state.value.copy(downloading = false, file = file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    downloading = false,
                    error = e.message?.takeIf { it.isNotBlank() } ?: "下载失败，请重试",
                )
            }
        }
    }

    /**
     * v543：临时调试入口 —— 模拟「检测到新版本 + 安装包已就绪」。
     *
     * 调试用的是当前已安装 APK 的副本：先复制到 FileProvider 允许的
     * `filesDir/updates/`，再伪造一条高于当前版本的 Release（更新说明写明是调试）。
     * 这样能完整走「更多 → 模拟 → 权限 → 系统安装器」链路，但不会请求 GitHub，
     * 也不影响正式检测/下载状态机。安装时的签名证书校验照常执行；版本比较由
     * [tryInstallUpdate] 的 skipVersionCheck 参数单独跳过（仅此入口使用）。
     */
    fun debugSimulateUpdateAndInstall(): java.io.File? {
        job?.cancel()
        job = null

        val fakeVersion = context.getString(R.string.update_debug_version)
        val target = AppUpdate.apkFile(context.filesDir, fakeVersion)
        val copied = runCatching {
            target.parentFile?.mkdirs()
            java.io.File(context.applicationInfo.sourceDir).inputStream().use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            }
            target.exists() && target.length() > 0L
        }.getOrDefault(false)

        if (!copied) {
            _state.value = UpdateState(
                visible = true,
                error = context.getString(R.string.update_debug_source_missing),
            )
            return null
        }

        val fakeRelease = AppRelease(
            version = fakeVersion,
            title = context.getString(R.string.update_debug_title),
            notes = context.getString(R.string.update_debug_notes),
            url = "",
            size = target.length(),
            sha256 = "",
        )
        _state.value = UpdateState(
            visible = true,
            release = fakeRelease,
            file = target,
            bytes = target.length(),
            debug = true,
        )
        return target
    }

    /** 关闭弹窗；清理下载态，避免下次打开残留。 */
    fun dismiss() {
        job?.cancel()
        job = null
        _state.value = UpdateState()
    }

    /** 安装失败：回到错误态但保留 release，允许重试下载。 */
    fun installError(message: String) {
        _state.value = _state.value.copy(file = null, error = message)
    }

    private fun dueForAutoCheck(): Boolean {
        val last = prefs.getLong(KEY_LAST_AUTO_CHECK, 0L)
        return System.currentTimeMillis() - last >= AUTO_CHECK_INTERVAL_MS
    }

    private companion object {
        const val KEY_LAST_AUTO_CHECK = "last_auto_check"
    }
}
