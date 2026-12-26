package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.Nevkythera.ColorOSSplashScreenEvolution.R

/**
 * 桌面图标显隐控制。
 *
 * 原理：
 *   AndroidManifest 中真正的入口 MainActivity **不带 LAUNCHER**，
 *   桌面图标由 activity-alias `LauncherAlias` 提供。
 *   通过 PackageManager.setComponentEnabledSetting 启用/禁用该别名，
 *   即可在不卸载应用的前提下让桌面图标出现或消失。
 *
 * 注意（重要）：
 *   - 禁用后图标会消失，用户只能通过 LSPosed 管理器等入口再次打开本 App。
 *     因此界面上必须给出明确提示。
 *   - 切换后部分桌面（如 OPPO 桌面）需要短暂延迟才会刷新，属正常现象。
 *   - DONT_KILL_APP：不禁用应用本身，避免切换图标时把当前界面一起杀掉。
 */
object LauncherIconController {

    private val ALIAS = ComponentName(
        "com.Nevkythera.ColorOSSplashScreenEvolution",
        "com.Nevkythera.ColorOSSplashScreenEvolution.LauncherAlias"
    )

    /** 当前桌面图标是否可见（按**当前生效**的别名判断：主或备用）。 */
    fun isIconVisible(context: Context): Boolean {
        val alias = activeAlias(context)
        val pm = context.packageManager
        return when (pm.getComponentEnabledSetting(alias)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> true
        }
    }

    /** 当前生效（桌面显示）的别名：备用启用返回备用，否则主别名。 */
    private fun activeAlias(context: Context): ComponentName =
        if (isBackupIcon(context)) ALIAS_BACKUP else ALIAS

    /**
     * 当前桌面图标的 mipmap 资源：主/备用自适应图标资源 ID（两图标已对调）。
     *
     * 注意：应用内展示走 [DynamicLauncherIcon] 的运行时莫奈取色分层合成
     * （静态自适应图标资源无法实时取色），本函数无调用方，保留作资源 ID 查询用。
     */
    fun currentLauncherIconRes(context: Context): Int =
        if (isBackupIcon(context)) R.mipmap.ic_launcher
        else R.mipmap.ic_launcher_backup

    /**
     * 设置桌面图标可见性。
     *
     * @param preferBackup 重新显示时恢复到哪个图标：true = 备用（跟随用户在
     *   「使用备用图标」里的选择），false = 主图标。仅 visible=true 时有意义。
     * @return true 表示设置成功
     */
    fun setIconVisible(
        context: Context,
        visible: Boolean,
        preferBackup: Boolean = isBackupIcon(context)
    ): Boolean = try {
        val pm = context.packageManager
        if (visible) {
            // 显示：恢复到用户选定的图标（主/备互斥，先禁后启防中间态双图标）
            pm.setComponentEnabledSetting(
                ALIAS,
                if (preferBackup) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            pm.setComponentEnabledSetting(
                ALIAS_BACKUP,
                if (preferBackup) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } else {
            // 隐藏：只禁用当前生效的别名
            pm.setComponentEnabledSetting(
                activeAlias(context),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        true
    } catch (_: Throwable) {
        false
    }

    // ------------------------------------------------------------------
    // 备用图标（人物像素画 + CSE）切换（与默认四叶草图标已对调）
    //
    // 桌面图标由两个互斥的 activity-alias 提供（两图标已对调）：
    //   · LauncherAlias        —— 默认图标（MD3 四叶草 + 中心 CSE）
    //   · LauncherAliasBackup  —— 备用图标（像素画人物 + CSE）
    // 任一时刻**有且仅有一个**处于启用态，桌面才恰好显示一个图标。
    // ------------------------------------------------------------------

    private val ALIAS_BACKUP = ComponentName(
        "com.Nevkythera.ColorOSSplashScreenEvolution",
        "com.Nevkythera.ColorOSSplashScreenEvolution.LauncherAliasBackup"
    )

    /** 当前桌面是否启用备用图标（主图标别名禁用且备用别名启用 = true）。 */
    fun isBackupIcon(context: Context): Boolean {
        val pm = context.packageManager
        val backupEnabled = when (pm.getComponentEnabledSetting(ALIAS_BACKUP)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            // manifest 默认 enabled=false
            else -> false
        }
        val mainEnabled = when (pm.getComponentEnabledSetting(ALIAS)) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> true
        }
        return backupEnabled && !mainEnabled
    }

    /**
     * 切换主 / 备用桌面图标。
     *
     * 启用一方的同时禁用另一方（先禁后启，避免两图标同时出现在桌面的中间态），
     * 与 [setIconVisible]（显隐开关）互不干扰：显隐只动当前生效的那个别名。
     *
     * @return true 表示切换成功
     */
    fun setBackupIcon(context: Context, useBackup: Boolean): Boolean = try {
        val pm = context.packageManager
        val mainState =
            if (useBackup) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val backupState =
            if (useBackup) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        pm.setComponentEnabledSetting(ALIAS, mainState, PackageManager.DONT_KILL_APP)
        pm.setComponentEnabledSetting(ALIAS_BACKUP, backupState, PackageManager.DONT_KILL_APP)
        true
    } catch (_: Throwable) {
        false
    }
}
