package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.UpdatePage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CseShimmerHost
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter

/**
 * 独立的「检查更新」Activity（v538）。
 *
 * 从关于页「检测更新」入口进入。控制器在本 Activity 内创建、随页面存活：
 * 进入页面不自动请求 GitHub（避免每次进入都消耗 API 额度），
 * 由用户点「立即检测」触发——与弹窗入口的自动检查（带 6h 冷却）互不干扰。
 */
class UpdateActivity : ComponentActivity() {

    /** v544：供 onResume 清理已安装的安装包（Compose 内的 controller 实例）。 */
    private var pendingController: UpdateController? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onResume() {
        super.onResume()
        // v544：从系统安装器返回后清理已安装的安装包（拉起时只标记，不在响应中删）。
        pendingController?.cleanupPendingInstallFile()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val restart: () -> Unit = {
            Thread {
                SystemUiRestarter.restartSystemUi(applicationContext)
            }.start()
        }

        setContent {
            AppTheme {
                // v548：全局扫光帧时钟（更新页「更新内容」卡片异步加载占位）。
                CseShimmerHost()
                val scope = rememberCoroutineScope()
                val version = remember {
                    runCatching {
                        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
                    }.getOrDefault("")
                }
                val controller = remember { UpdateController(this@UpdateActivity, scope, version) }
                pendingController = controller
                val state by controller.state.collectAsState()

                UpdatePage(
                    state = state,
                    controller = controller,
                    onBackClick = { finish() },
                    onRestartClick = restart,
                    // v543：临时调试入口只在独立检查更新页开放，弹窗入口完全不受影响。
                    debugMenuEnabled = true,
                )
            }
        }
    }

    companion object {
        fun start(context: Context) {
            val needsNewTask = (context as? Activity) == null
            context.startActivity(
                Intent(context, UpdateActivity::class.java).apply {
                    if (needsNewTask) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            )
        }
    }
}
