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
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.LauncherEnterAnimPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter

/**
 * 「进入桌面动画」三级页宿主（v292 新增）。
 *
 * 与 [LauncherActivity] 同源：右上角重启浮层走
 * [SystemUiRestarter.restartLauncher]（杀桌面进程）。hook 全挂
 * com.android.launcher 进程；参数已在 hook 侧实时重读，重启桌面仅在
 * 从「关」切「开」装载 hook 后需要。
 */
class LauncherEnterAnimActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val store = ConfigStore(this)

        val restartLauncher: () -> Unit = {
            Thread {
                SystemUiRestarter.restartLauncher(applicationContext)
            }.start()
        }

        setContent {
            AppTheme {
                var config by remember { mutableStateOf(store.read()) }

                LauncherEnterAnimPage(
                    config = config,
                    store = store,
                    onConfigChange = { config = it },
                    onBackClick = { finish() },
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
                Intent(context, LauncherEnterAnimActivity::class.java).apply {
                    if (needsNewTask) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            )
        }
    }
}
