package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.content.Context
import android.util.Log

/**
 * 重启 SystemUI 与整机。
 *
 * 所有命令都经 `su -c` 下发（与 [RootManagerDetector] 同一套机制）。
 *
 * **不要**用 `File("/system/bin/su").exists()` 这类路径探测判断有没有 root：
 * Magisk 的 su 是运行时挂载进 mount namespace 的，KernelSU 的在
 * `/data/adb/ksu/bin`，APatch 的在 `/data/adb/ap` —— 这些在普通应用进程里
 * 常常根本看不到，据此判断会把有 root 的设备误判成"没有 root"并静默回落到
 * 普通 `sh`，命令全被拒绝，而函数照样返回 true：用户看到"已重启"，实际什么都没发生。
 */
object SystemUiRestarter {

    private const val TAG = "CSE"

    /**
     * SystemUI 的 pkill 匹配式。
     *
     * `[c]om...` 是刻意写的：`pkill -f` 拿整个命令行做匹配，而 `su -c` 起的那个
     * shell 自身的命令行里就含有 `com.android.systemui` —— 直接写会把它连自己
     * 一起杀掉，命令半路夭折、退出码也拿不到。加个字符类是经典写法：能匹配到
     * SystemUI（含 `:ui` / `:screenshot` 子进程），又匹配不到自己的命令行。
     */
    private const val SYSTEMUI_PKILL = "pkill -f '[c]om\\.android\\.systemui'"

    /** `pkill` 不存在/没杀到时的兜底；force-stop 后系统会把 SystemUI 拉起来。 */
    private const val SYSTEMUI_FORCE_STOP = "am force-stop com.android.systemui"

    /**
     * 桌面（Launcher）的 pkill 匹配式。
     *
     * 同样带 `[c]` 字符类防自杀 —— 详见 [SYSTEMUI_PKILL] 的说明。
     *
     * 为什么锁屏进入桌面动画要用「重启桌面」而不是「重启系统界面」：
     * 这条 FastUnlock 链（KeyGuardDismissedService → LauncherAppState →
     * com.android.launcher.Launcher#onScreenLockStateChange）整条都活在
     * **桌面进程**里，模块的 launcher 路由 hook 也挂在该进程；桌面是常驻进程，
     * 杀完立刻被系统重新拉起，Xposed 的 handleLoadPackage 随之重跑、配置重读，
     * 新设置当次解锁即可见。杀 SystemUI 反而与动画链路无关。
     */
    private const val LAUNCHER_PKILL = "pkill -f '[c]om\\.android\\.launcher'"

    /** 桌面进程名（与 [com.Nevkythera.ColorOSSplashScreenEvolution.xposed.CoSSplashModule.PROCESS_LAUNCHER] 一致）。 */
    private const val LAUNCHER_PKG = "com.android.launcher"

    /** root 是否真的可用（`su -c id -u` 必须回 0）。 */
    fun isRootAvailable(): Boolean =
        RootManagerDetector.executeRootCommand("id -u")
            ?.lineSequence()?.any { it.trim() == "0" } == true

    /**
     * 重启 SystemUI（shell 侧与 SystemUI 侧的 Hook 都会重新初始化，新配置随之生效）。
     *
     * @return true 表示确认杀到了 SystemUI 进程；false 表示没有 root、或命令都没生效。
     */
    fun restartSystemUi(context: Context): Boolean {
        if (!isRootAvailable()) {
            Log.w(TAG, "event=restart_systemui result=fail reason=no_root")
            return false
        }
        if (RootManagerDetector.executeRootCommand(SYSTEMUI_PKILL) != null) {
            Log.i(TAG, "event=restart_systemui result=ok via=pkill")
            return true
        }
        val ok = RootManagerDetector.executeRootCommand(SYSTEMUI_FORCE_STOP) != null
        Log.i(TAG, "event=restart_systemui result=${if (ok) "ok" else "fail"} via=force_stop")
        return ok
    }

    /**
     * 重启桌面（Launcher）。
     *
     * 桌面是常驻进程：杀掉的瞬间系统会把它重新拉起，用户侧观感是
     * 「桌面闪一下、回到默认桌屏页」，设置随即生效。仅对 launcher 进程内
     * 生效的 hook（如 锁屏进入桌面动画）必须用这个入口重启。
     *
     * @return true 表示确认杀到了桌面进程；false 表示没有 root、或命令都没生效。
     */
    fun restartLauncher(context: Context): Boolean {
        if (!isRootAvailable()) {
            Log.w(TAG, "event=restart_launcher result=fail reason=no_root")
            return false
        }
        if (RootManagerDetector.executeRootCommand(LAUNCHER_PKILL) != null) {
            Log.i(TAG, "event=restart_launcher result=ok via=pkill")
            return true
        }
        val ok = RootManagerDetector.executeRootCommand("am force-stop $LAUNCHER_PKG") != null
        Log.i(TAG, "event=restart_launcher result=${if (ok) "ok" else "fail"} via=force_stop")
        return ok
    }

    /**
     * 重启整机。
     *
     * @return true 表示命令已成功下发（设备随即重启，本进程大概率来不及返回）。
     */
    fun rebootSystem(): Boolean {
        if (!isRootAvailable()) {
            Log.w(TAG, "event=reboot result=fail reason=no_root")
            return false
        }
        val ok = RootManagerDetector.executeRootCommand("reboot") != null
        Log.i(TAG, "event=reboot result=${if (ok) "ok" else "fail"}")
        return ok
    }

    /**
     * 软重启：只重启 zygote，代价远小于整机重启。目前没有 UI 入口，留给排查用。
     */
    fun softReboot(): Boolean {
        if (!isRootAvailable()) return false
        return RootManagerDetector.executeRootCommand("setprop ctl.restart zygote") != null
    }
}
