package com.Nevkythera.ColorOSSplashScreenEvolution.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.edit
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

/**
 * 配置存储 + LSPosed 激活状态。
 *
 * 与 libxposed 官方推荐一致：模块设置界面通过 [XposedServiceHelper] 绑定框架提供的
 * [XposedService] —— 绑定成功即模块被 LSPosed 启用（"已激活"），服务断开即"未激活"。
 * 绑定后状态立即更新，无需重启 SystemUI。
 *
 * 同时通过 [XposedService.getRemotePreferences] 打通"设置界面 ↔ Hook 进程"的配置同步，
 * 让功能开关真正实时生效，不受编译期常量的限制。
 */
class XposedRepo private constructor(context: Context) {

    companion object {
        /** 远程偏好仓库名，Hook 侧需用同名调用 getRemotePreferences。 */
        const val REMOTE_PREFS_NAME = "cse_prefs"

        /** 通用配置刷新版本号，Hook 侧据此识别广播丢失后的补刷。 */
        const val KEY_CONFIG_REVISION = "config_revision"

        /**
         * M3E 锁屏开关热重载的广播 action。
         * 与 Hook 侧 CoSSplashModule.ACTION_M3E_CONFIG_CHANGED 保持一致。
         */
        const val ACTION_M3E_CONFIG_CHANGED = "com.nevkythera.cse.action.M3E_CONFIG_CHANGED"

        /** App → Hook 的通用配置缓存刷新广播。 */
        const val ACTION_CONFIG_CACHE_REFRESH =
            "com.nevkythera.cse.action.CONFIG_CACHE_REFRESH"

        /** Hook → App 的配置缓存刷新完成广播。 */
        const val ACTION_CONFIG_CACHE_REFRESHED =
            "com.nevkythera.cse.action.CONFIG_CACHE_REFRESHED"

        /** 刷新请求的关联 id，用于把 Hook 回执对应到当前这轮 UI 状态。 */
        const val EXTRA_CONFIG_REQUEST_ID = "config_request_id"

        /** 刷新请求携带的版本号，与 [KEY_CONFIG_REVISION] 写入值一致。 */
        const val EXTRA_CONFIG_REVISION = "config_revision"

        private const val HOOK_TARGET_SYSTEM_SERVER = "android"

        /** 写入后需立即通知 Hook 进程热重载的键（开关实时生效）。 */
        private val HOT_RELOAD_KEYS = setOf(
            "pin_m3e_enabled",
            "pattern_m3e_enabled"
        )

        /**
         * 模块声明的静态作用域（与 `META-INF/xposed/scope.list` **逐行一致**）。
         *
         *  - `com.android.systemui` —— 遮罩/模糊/预返回等绝大部分 hook；
         *  - `system` —— system_server（现代模块里 system_server 的作用域名）。
         *
         * `com.android.launcher`（桌面）不列入静态清单 —— 跟随桌面
         * 「总开关」动态管理：打开总开关时 [requestScope] 申请、关闭时 [removeScope]
         * 自动移出（包名见 [LAUNCHER_PKG]）。
         *
         * ⚠ 改 scope.list 必须同步这里，否则「作用域完整性检测」会漏报/误报。
         * 硬编码而非运行时读 APK 里的 scope.list：后者要解压自身 sourceDir，
         * 在 split APK / 各 ROM 的安装路径差异下反而更容易失败。
         */
        val EXPECTED_SCOPE = listOf("com.android.systemui", "system")

        /** 桌面进程包名：作用域随桌面「总开关」动态申请/移除。 */
        const val LAUNCHER_PKG = "com.android.launcher"

        private const val TAG = "CSE"

        @Volatile
        private var instance: XposedRepo? = null

        fun getInstance(context: Context): XposedRepo =
            instance ?: synchronized(this) {
                instance ?: XposedRepo(context.applicationContext).also { instance = it }
            }
    }

    private val appContext = context.applicationContext

    /** App 本地偏好。即使模块未激活也要能正常读写，保证界面不崩。 */
    private val localPrefs: SharedPreferences =
        appContext.getSharedPreferences(CseConfig.PREFS_NAME, Context.MODE_PRIVATE)

    /** LSPosed 侧远程偏好。仅在服务绑定成功后可用。 */
    private var remotePrefs: SharedPreferences? = null

    /** 当前绑定的框架服务，未激活时为 null。 */
    @Volatile
    private var service: XposedService? = null

    /** 激活状态变化回调（在 Binder 线程触发，调用方需自行切回主线程）。 */
    var onActiveChanged: ((Boolean) -> Unit)? = null

    /** 服务绑定成功后回调，可用来刷新框架信息展示。 */
    var onServiceInfoChanged: ((FrameworkInfo?) -> Unit)? = null

    /** 框架信息快照。 */
    data class FrameworkInfo(
        val name: String,
        val version: String,
        val apiVersion: Int,
        val scope: List<String>
    )

    @Volatile
    private var info: FrameworkInfo? = null

    fun frameworkInfo(): FrameworkInfo? = info

    /** 是否已激活。 */
    val isActive: Boolean get() = service != null

    /** 当前框架的 API 版本（未激活时为 0）。 */
    val apiVersion: Int get() = service?.apiVersion ?: 0

    init {
        XposedServiceHelper.registerListener(
            object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(s: XposedService) {
                    service = s
                    remotePrefs = runCatching {
                        s.getRemotePreferences(REMOTE_PREFS_NAME)
                    }.getOrNull()

                    // 把本地已有的配置推一份到远程，保证首次启用时 Hook 侧能读到用户设置
                    syncAllToRemote()

                    info = buildInfo(s)

                    Log.i(TAG, "event=xposed_service result=bound framework=${info?.name} api=${info?.apiVersion}")
                    onActiveChanged?.invoke(true)
                    onServiceInfoChanged?.invoke(info)
                }

                override fun onServiceDied(s: XposedService) {
                    service = null
                    remotePrefs = null
                    info = null
                    Log.i(TAG, "event=xposed_service result=died")
                    onActiveChanged?.invoke(false)
                    onServiceInfoChanged?.invoke(null)
                }
            }
        )
    }

    // ---------------------------------------------------------------- 作用域

    /** 当前生效的作用域（服务未绑定/模块未激活时为空表）。 */
    fun currentScope(): List<String> = service?.scope.orEmpty()

    /** 缺失的作用域（[EXPECTED_SCOPE] − 当前，顺序跟随期望表）。 */
    fun missingScope(): List<String> =
        EXPECTED_SCOPE.filterNot { currentScope().contains(it) }

    /**
     * 向框架**申请作用域**（首页作用域缺失卡片的点击动作）。
     *
     * LSPosed 收到后会弹审批对话框让用户确认；通过/拒绝都在 [onApproved] /
     * [onFailed] 回调（保证切回**主线程**）。审批通过会顺带刷新 [info] 快照并
     * 触发 [onServiceInfoChanged]，界面上的缺失列表随即更新。
     *
     * @param packages 要申请的作用域条目（传 [missingScope] 的返回值即可）。
     * @param onApproved 审批通过，参数为实际获批的条目。
     * @param onFailed 失败原因（可能为空串，如服务未绑定/框架抛异常）。
     */
    fun requestScope(
        packages: List<String>,
        onApproved: (List<String>) -> Unit,
        onFailed: (String) -> Unit
    ) {
        val s = service
        if (s == null) {
            Log.w(TAG, "event=scope_request result=fail reason=service_not_bound")
            onFailed("")
            return
        }
        val main = Handler(Looper.getMainLooper())
        runCatching {
            s.requestScope(packages, object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(approved: List<String>) {
                    Log.i(TAG, "event=scope_request result=approved scope=${s.scope.orEmpty()}")
                    refreshInfo(s)
                    main.post { onApproved(approved) }
                }

                override fun onScopeRequestFailed(message: String) {
                    // 形参在 Java 侧标了 @NonNull，但框架实现未必守约，
                    // orEmpty() 对两种传入都安全。
                    Log.w(TAG, "event=scope_request result=failed reason=${message.orEmpty()}")
                    main.post { onFailed(message.orEmpty()) }
                }
            })
        }.onFailure { e ->
            Log.w(TAG, "event=scope_request result=fail reason=${e.message}")
            main.post { onFailed(e.message.orEmpty()) }
        }
    }

    /**
     * 把给定包名从作用域中**移除**（关闭桌面总开关时自动移出桌面作用域）。
     *
     * 与 [requestScope] 不同，`removeScope` **不弹审批对话框**，直接生效；
     * 服务未绑定 / 框架异常时静默失败并记日志。成功后刷新 [info] 快照并
     * 触发 [onServiceInfoChanged]，首页作用域缺失卡片随即更新。
     */
    fun removeScope(packages: List<String>) {
        val s = service
        if (s == null) {
            Log.w(TAG, "event=scope_remove result=fail reason=service_not_bound")
            return
        }
        runCatching {
            s.removeScope(packages)
            Log.i(TAG, "event=scope_remove result=ok packages=$packages scope=${s.scope.orEmpty()}")
            refreshInfo(s)
        }.onFailure { e ->
            Log.w(TAG, "event=scope_remove result=fail reason=${e.message}")
        }
    }

    /** 用当前服务重建 [info] 快照并通知界面（Binder 线程可调）。 */
    private fun refreshInfo(s: XposedService) {
        info = buildInfo(s)
        onServiceInfoChanged?.invoke(info)
    }

    private fun buildInfo(s: XposedService): FrameworkInfo? = runCatching {
        FrameworkInfo(
            name = s.frameworkName.orEmpty(),
            version = s.frameworkVersion.orEmpty(),
            apiVersion = s.apiVersion,
            scope = s.scope.orEmpty()
        )
    }.getOrNull()

    // ---------------------------------------------------------------- 读写

    fun getBoolean(key: String, def: Boolean): Boolean =
        localPrefs.getBoolean(key, def)

    /** 本地偏好里是否**存在**该键（区分「显式写过 false」与「从未写过」）。 */
    fun contains(key: String): Boolean = localPrefs.contains(key)

    fun getInt(key: String, def: Int): Int =
        localPrefs.getInt(key, def)

    fun getLong(key: String, def: Long): Long =
        localPrefs.getLong(key, def)

    fun getString(key: String, def: String): String =
        localPrefs.getString(key, def) ?: def

    /**
     * 写入并同步到远程（若已激活）。
     * 传入 [syncRemote] = false 用于"仅本地"的场景。
     */
    fun setBoolean(key: String, value: Boolean, syncRemote: Boolean = true) {
        localPrefs.edit { putBoolean(key, value) }
        if (syncRemote) {
            remotePrefs?.edit { putBoolean(key, value) }
            // M3E 类开关写入后立即通知 SystemUI 热重载（开关实时生效）。
            notifyHotReload(setOf(key))
        }
    }

    fun setInt(key: String, value: Int, syncRemote: Boolean = true) {
        localPrefs.edit { putInt(key, value) }
        if (syncRemote) {
            remotePrefs?.edit { putInt(key, value) }
        }
    }

    fun setLong(key: String, value: Long, syncRemote: Boolean = true) {
        localPrefs.edit { putLong(key, value) }
        if (syncRemote) {
            remotePrefs?.edit { putLong(key, value) }
        }
    }

    fun setString(key: String, value: String, syncRemote: Boolean = true) {
        localPrefs.edit { putString(key, value) }
        if (syncRemote) {
            remotePrefs?.edit { putString(key, value) }
        }
    }

    /**
     * 导出配置快照：直接读取 App 本地偏好原值，避免逐字段手写 JSON 时漏字段。
     * null 值不会被 SharedPreferences 真正持久化，这里统一过滤掉。
     */
    fun snapshotPreferences(): Map<String, Any> =
        localPrefs.all.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()

    /**
     * 批量写入导入的配置。只覆盖 JSON 里出现的键，不 clear —— 老版本备份缺少的新键
     * 会保留当前值，避免把用户现有配置意外清空。
     */
    fun applyImportedPreferences(values: Map<String, Any>) {
        if (values.isEmpty()) return
        localPrefs.edit { putPreferenceValues(values) }
        remotePrefs?.edit { putPreferenceValues(values) }
        notifyHotReload(values.keys)
    }

    /**
     * 清空全部配置键（恢复默认），保留 [KEY_CONFIG_REVISION] 以便 Hook 侧按版本号刷新。
     * localPrefs 全清；remotePrefs 只清配置键、保留刷新版本号，避免版本号回退导致 Hook 不刷新。
     */
    fun clearAllConfig() {
        localPrefs.edit { clear() }
        remotePrefs?.let { remote ->
            val configKeys = remote.all.keys.filter { it != KEY_CONFIG_REVISION }
            remote.edit { configKeys.forEach { remove(it) } }
        }
    }

    private fun SharedPreferences.Editor.putPreferenceValues(values: Map<String, Any>) {
        values.forEach { (key, value) ->
            when (value) {
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is Float -> putFloat(key, value)
                is String -> putString(key, value)
            }
        }
    }

    /** M3E 类开关导入后同样要通知 SystemUI 热重载。 */
    private fun notifyHotReload(keys: Collection<String>) {
        if (keys.none { it in HOT_RELOAD_KEYS }) return
        runCatching {
            appContext.sendBroadcast(
                Intent(ACTION_M3E_CONFIG_CHANGED)
                    .setPackage("com.android.systemui")
            )
        }
    }

    /**
     * 递增配置版本号并向所有 Hook 进程广播刷新请求。
     *
     * 版本号先写入远程偏好，广播丢失时 Hook 仍能在下一次拦截点发现版本变化并补刷。
     */
    fun requestHookConfigRefresh(requestId: Long): Boolean {
        val remote = remotePrefs ?: return false
        val revision = runCatching {
            remote.getLong(KEY_CONFIG_REVISION, 0L) + 1L
        }.getOrDefault(1L)
        if (runCatching { remote.edit { putLong(KEY_CONFIG_REVISION, revision) } }.isFailure) {
            return false
        }

        var sent = false
        listOf("com.android.systemui", LAUNCHER_PKG, HOOK_TARGET_SYSTEM_SERVER).forEach { target ->
            runCatching {
                appContext.sendBroadcast(
                    Intent(ACTION_CONFIG_CACHE_REFRESH)
                        .setPackage(target)
                        .putExtra(EXTRA_CONFIG_REQUEST_ID, requestId)
                        .putExtra(EXTRA_CONFIG_REVISION, revision)
                )
                sent = true
            }
        }
        return sent
    }

    /** 首次绑定服务时，把本地全部配置推到远程，并补齐缺失的关键默认值。 */
    private fun syncAllToRemote() {
        val remote = remotePrefs ?: return
        // 补齐模糊关键默认值。
        //
        // 根因：Hook 侧 `PB_BG_BLUR = prefs.getInt(KEY_PB_BG_BLUR, 0)`，
        // 若远程从未写入该键 → 读到 0 → `pbBlurSetting()==0` → 模糊层
        // 永不建（日志 `blur_skip_* reason=setting_0`）。仅靠
        // `localPrefs.all` 补不上，因为用户没动过滑块时本地也没这个键。
        // 这里显式播种，保证 Hook 侧读到与界面一致的默认半径。
        val seedBlur = !remote.contains(CseConfig.KEY_PB_BG_BLUR)
        // 背景不透明度门控同样播种。该功能**默认关闭**，这里播种
        // 的也是 false —— 播种的意义是让「界面显示值」与「Hook 侧读到值」永远
        // 一致（避免用户看到开关是关的、实际却读到了别的默认）。
        remote.edit {
            localPrefs.all.forEach { (k, v) ->
                when (v) {
                    is Boolean -> putBoolean(k, v)
                    is Int -> putInt(k, v)
                    is Long -> putLong(k, v)
                    is Float -> putFloat(k, v)
                    is String -> putString(k, v)
                }
            }
            if (seedBlur) {
                putInt(CseConfig.KEY_PB_BG_BLUR, CseConfig.DEFAULT_PB_BG_BLUR)
            }
        }
    }
}
