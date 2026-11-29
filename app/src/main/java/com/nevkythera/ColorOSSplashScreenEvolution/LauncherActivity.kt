package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.LauncherUnlockAnimPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter

/**
 * 「锁屏进入桌面动画」二级页宿主（v283）。
 *
 * 与 [ExtraFeaturesActivity] 的唯一差异：右上角重启浮层走
 * [SystemUiRestarter.restartLauncher]（杀桌面进程）而非重启系统界面 ——
 * 本功能的 hook 全挂在 com.android.launcher 进程，重启桌面才会重载配置。
 */
class LauncherActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val store = ConfigStore(this)

        // 重启桌面：桌面是常驻进程，杀掉后系统立刻拉起，hook 随进程重启而重装。
        val restartLauncher: () -> Unit = {
            Thread {
                SystemUiRestarter.restartLauncher(applicationContext)
            }.start()
        }

        setContent {
            AppTheme {
                var config by remember { mutableStateOf(store.read()) }

                LauncherUnlockAnimPage(
                    config = config,
                    store = store,
                    onConfigChange = { config = it },
                    onBackClick = { finish() },
                    // 桌面模式下浮层只会派发 onRestartLauncher；这里顺手把
                    // onRestartClick 也指向同一动作，防止默认路径落到
                    // 「重启系统界面」上（对桌面 hook 毫无意义）。
                    onRestartClick = restartLauncher,
                    onRestartLauncher = restartLauncher
                )
            }
        }
    }

    companion object {
        fun start(context: Context) {
            val needsNewTask = (context as? Activity) == null
            context.startActivity(
                Intent(context, LauncherActivity::class.java).apply {
                    if (needsNewTask) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            )
        }
    }
}
