package com.Nevkythera.ColorOSSplashScreenEvolution.data

import android.content.Context
import android.content.SharedPreferences
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 自动检查冷却：6 小时内不重复请求 GitHub API。 */
private const val AUTO_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000

/** v548：当前版本更新说明的加载状态。 */
internal enum class NotesStatus { LOADING, READY, FAILED }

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
    /** v547：当前版本的更新说明（GitHub Release body），页面默认态展示。 */
    val currentNotes: String = "",
    /** v548：说明加载状态。LOADING 时「更新内容」卡片播放扫光，FAILED 时展示失败文案。 */
    val notesStatus: NotesStatus = NotesStatus.LOADING,
    /**
     * v559：说明请求失败的具体原因（网络超时 / HTTP 404 / 解析异常等），
     * 在「更新内容」失败文案的**第二行**展示。仅 [notesStatus] = FAILED 时有值。
     */
    val notesError: String? = null,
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
    /** v547：当前版本说明的独立请求，不与检测/下载共用单飞 Job。 */
    private var notesJob: Job? = null
    private val prefs: SharedPreferences =
        context.getSharedPreferences("cse_update", Context.MODE_PRIVATE)

    /**
     * v547：进入检查更新页时加载当前版本的 Release 说明。
     * 失败静默留空，不进入错误态，避免影响用户手动检测。
     */
    fun loadCurrentNotes() {
        if (notesJob?.isActive == true) return
        // v559：每次重新加载先清空上一次的错误详情，避免空说明场景残留旧原因。
        _state.value = _state.value.copy(notesStatus = NotesStatus.LOADING, notesError = null)
        notesJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { AppUpdate.currentReleaseNotes(currentVersion) }
            }
            result.fold(
                onSuccess = { notes ->
                    _state.value = _state.value.copy(
                        currentNotes = notes,
                        // 无更新说明也归入失败态，由 UI 显示统一失败文案。
                        notesStatus = if (notes.isBlank()) NotesStatus.FAILED else NotesStatus.READY,
                    )
                },
                onFailure = { e ->
                    // 网络超时 / 404 / 解析异常统一失败态；保留异常信息供正文第二行展示。
                    _state.value = _state.value.copy(
                        notesStatus = NotesStatus.FAILED,
                        notesError = e.message?.takeIf { it.isNotBlank() },
                    )
                },
            )
        }
    }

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
            _state.value = UpdateState(
                visible = manual,
                checking = true,
                currentNotes = _state.value.currentNotes,
                notesStatus = _state.value.notesStatus,
                notesError = _state.value.notesError,
            )
            try {
                val release = withContext(Dispatchers.IO) { AppUpdate.latest(currentVersion) }
                prefs.edit().putLong(KEY_LAST_AUTO_CHECK, System.currentTimeMillis()).apply()
                _state.value = UpdateState(
                    visible = manual || release != null,
                    release = release,
                    currentNotes = _state.value.currentNotes,
                    notesStatus = _state.value.notesStatus,
                    notesError = _state.value.notesError,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = UpdateState(
                    visible = manual,
                    error = e.message?.takeIf { it.isNotBlank() } ?: "检测更新失败，请稍后重试",
                    currentNotes = _state.value.currentNotes,
                    notesStatus = _state.value.notesStatus,
                    notesError = _state.value.notesError,
                )
            }
        }
    }

    /**
     * 开始下载（由 UI 在用户确认后调用）。
     *
     * v544：[onReady] 非空时，下载成功后回调安装包并立即拉起安装流程——
     * 检查更新页的「更新应用」按钮用此实现「一次点击 = 下载 + 安装」，
     * 弹窗入口不传该参数，仍保持「下载 → 安装」两步不变。
     */
    fun download(onReady: ((java.io.File) -> Unit)? = null) {
        val release = _state.value.release ?: return
        // v544：调试入口现在只模拟「检测到更新」，真正的「更新应用」按钮复用同一条
        // download() 路径；这里记住点击时的 debug 标记，调试下载走本地分块复制，
        // 正式更新仍走 GitHub asset 下载。
        val debugDownload = _state.value.debug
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
                    if (debugDownload) {
                        val source = java.io.File(context.applicationInfo.sourceDir)
                        check(source.exists()) {
                            context.getString(R.string.update_debug_source_missing)
                        }
                        copyDebugUpdate(
                            source = source,
                            target = target,
                            expectedSize = release.size,
                            onProgress = { bytes ->
                                _state.value = _state.value.copy(bytes = bytes)
                            },
                            ensureActive = { downloadContext.ensureActive() },
                        )
                    } else {
                        AppUpdate.download(release, target, { bytes ->
                            _state.value = _state.value.copy(bytes = bytes)
                        }) { downloadContext.ensureActive() }
                    }
                }
                _state.value = _state.value.copy(downloading = false, file = file)
                // v544：一键更新时下载完成即回调安装；弹窗入口未传回调，行为不变。
                onReady?.invoke(file)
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
     * v544：临时调试入口只模拟「检测到更新」。
     *
     * 调试与正式检测现在共用同一套 UI 状态机：右上角入口先进入 checking，
     * 短暂停留后给出一条伪 Release（说明写明是调试，不请求 GitHub），随后
     * 停在「发现新版本」状态。真正的下载/安装由底部「更新应用」按钮触发，
     * 走 [download] → [tryInstallUpdate] 的正式链路；只有下载源换成当前 APK
     * 的本地分块复制，安装时的包名 / 签名校验照常执行，版本比较由
     * skipVersionCheck 单独跳过（仅此入口使用）。
     */
    fun debugSimulateUpdateFound() {
        job?.cancel()
        job = null
        job = scope.launch {
            _state.value = UpdateState(
                visible = true,
                checking = true,
                debug = true,
                currentNotes = _state.value.currentNotes,
                notesStatus = _state.value.notesStatus,
                notesError = _state.value.notesError,
            )
            delay(DEBUG_CHECK_DELAY_MS)

            val source = java.io.File(context.applicationInfo.sourceDir)
            if (!source.exists()) {
                _state.value = UpdateState(
                    visible = true,
                    error = context.getString(R.string.update_debug_source_missing),
                    debug = true,
                    currentNotes = _state.value.currentNotes,
                    notesStatus = _state.value.notesStatus,
                    notesError = _state.value.notesError,
                )
                return@launch
            }

            val fakeRelease = AppRelease(
                version = context.getString(R.string.update_debug_version),
                title = context.getString(R.string.update_debug_title),
                notes = context.getString(R.string.update_debug_notes),
                url = "",
                size = source.length(),
                sha256 = "",
            )
            // 只推进到「发现新版本」；下载与安装交给「更新应用」按钮。
            _state.value = UpdateState(
                visible = true,
                release = fakeRelease,
                debug = true,
                currentNotes = _state.value.currentNotes,
                notesStatus = _state.value.notesStatus,
                notesError = _state.value.notesError,
            )
        }
    }

    /**
     * v544：调试态的模拟下载 —— 把当前已安装 APK 分块复制到 FileProvider 允许的
     * `filesDir/updates/`，每块回写一次进度，模拟真实安装的下载节奏。
     */
    private suspend fun copyDebugUpdate(
        source: java.io.File,
        target: java.io.File,
        expectedSize: Long,
        onProgress: (Long) -> Unit,
        ensureActive: () -> Unit,
    ): java.io.File {
        target.parentFile?.mkdirs()
        if (target.exists() && !target.delete()) {
            error(context.getString(R.string.update_debug_source_missing))
        }
        source.inputStream().use { input ->
            target.outputStream().use { out ->
                val buffer = ByteArray(DEBUG_COPY_BUFFER_SIZE)
                val total = source.length().coerceAtLeast(1L)
                val step = (total / DEBUG_DOWNLOAD_STEPS).coerceAtLeast(1L)
                var count = 0L
                var next = step
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    count += read
                    if (count >= next) {
                        onProgress(count)
                        delay(DEBUG_PROGRESS_DELAY_MS)
                        next += step
                    }
                }
                check(count > 0L && target.length() > 0L) {
                    context.getString(R.string.update_debug_source_missing)
                }
            }
        }
        val copied = target.length()
        if (expectedSize > 0L) {
            check(copied == expectedSize) {
                context.getString(R.string.update_debug_source_missing)
            }
        }
        // 模拟下载收尾，让「更新应用」按钮有一个完整的弹簧进度收束。
        delay(DEBUG_READY_DELAY_MS)
        return target
    }

    /** 关闭弹窗；清理下载态，避免下次打开残留。 */
    fun dismiss() {
        job?.cancel()
        job = null
        _state.value = UpdateState(
            currentNotes = _state.value.currentNotes,
            notesStatus = _state.value.notesStatus,
            notesError = _state.value.notesError,
        )
    }

    /** 安装失败：回到错误态但保留 release，允许重试下载。 */
    fun installError(message: String) {
        _state.value = _state.value.copy(file = null, error = message)
    }

    /**
     * v544：安装器已拉起，记录本次安装包的绝对路径，等待页面回到前台时清理。
     * 不在拉起瞬间删除——系统安装器是异步读取 FileProvider URI 的，提前删会导致安装失败。
     */
    fun markPendingDelete(file: java.io.File) {
        prefs.edit().putString(KEY_PENDING_DELETE, file.absolutePath).apply()
    }

    /** v544：页面回到前台时删除上一次安装遗留的安装包，并清掉就绪态。 */
    fun cleanupPendingInstallFile() {
        val path = prefs.getString(KEY_PENDING_DELETE, null) ?: return
        prefs.edit().remove(KEY_PENDING_DELETE).apply()
        runCatching { java.io.File(path).delete() }
        if (_state.value.file?.absolutePath == path) {
            _state.value = _state.value.copy(file = null)
        }
    }

    private fun dueForAutoCheck(): Boolean {
        val last = prefs.getLong(KEY_LAST_AUTO_CHECK, 0L)
        return System.currentTimeMillis() - last >= AUTO_CHECK_INTERVAL_MS
    }

    private companion object {
        const val KEY_LAST_AUTO_CHECK = "last_auto_check"
        const val KEY_PENDING_DELETE = "pending_delete_version"

        // v544 调试节奏：检测 / 下载每步 / 就绪三个停顿，
        // 均为演示用常量，正式更新路径完全不读取。
        const val DEBUG_CHECK_DELAY_MS = 700L
        const val DEBUG_READY_DELAY_MS = 250L
        const val DEBUG_PROGRESS_DELAY_MS = 90L
        const val DEBUG_DOWNLOAD_STEPS = 12
        const val DEBUG_COPY_BUFFER_SIZE = 64 * 1024
    }
}
