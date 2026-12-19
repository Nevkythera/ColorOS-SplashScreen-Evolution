package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import com.Nevkythera.ColorOSSplashScreenEvolution.MainActivity
import kotlin.system.exitProcess

/**
 * 重新启动本应用进程。
 *
 * 与 [ThemeSwitcher.recreateAll] 的区别：recreate 只重建 Activity，进程仍在，
 * ConfigStore / XposedRepo 单例里的内存态、Hook 侧缓存都可能残留旧值；配置导入 /
 * 清除属于「全量改写偏好」，需要一次真正的冷启动让所有单例重新读盘、Hook 重新
 * 绑定，因此这里走整进程重启。
 *
 * 实现方式不依赖 root，纯应用层：
 *  1. 用 [AlarmManager] 预约一个一次性的 [PendingIntent]，指向 MainActivity 并带
 *     NEW_TASK | CLEAR_TASK 清掉整个任务栈；
 *  2. 杀掉当前进程并 `exitProcess`，让系统回收所有内存态；
 *  3. 约 400ms 后 alarm 触发，系统冷启动 MainActivity —— 此时配置已从磁盘重读，
 *     直接进入主页（不会再走引导页）。
 *
 * FLAG_ONE_SHOT + 固定 requestCode：重启只拉起一次，且重复调用只会覆盖同一个 alarm，
 * 不会堆积多个待触发的启动请求。
 */
object AppRestarter {
    private const val RESTART_REQUEST_CODE = 0x4353 // 'CS'
    private const val RESTART_DELAY_MS = 400L

    fun restartApp(context: Context) {
        val appContext = context.applicationContext
        val intent = Intent(appContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            RESTART_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_ONE_SHOT or
                PendingIntent.FLAG_IMMUTABLE or
                PendingIntent.FLAG_CANCEL_CURRENT,
        )
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (alarmManager != null) {
            runCatching {
                alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME,
                    SystemClock.elapsedRealtime() + RESTART_DELAY_MS,
                    pendingIntent,
                )
            }
        } else {
            // 极端兜底：拿不到 AlarmManager 就直接同步拉起 MainActivity（会新建 task），
            // 至少保证用户不会停在一个已退出的空白界面。
            runCatching { appContext.startActivity(intent) }
        }
        Process.killProcess(Process.myPid())
        exitProcess(0)
    }
}
