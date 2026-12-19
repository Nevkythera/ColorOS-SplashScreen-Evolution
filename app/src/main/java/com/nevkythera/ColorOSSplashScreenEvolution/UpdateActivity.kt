package com.Nevkythera.ColorOSSplashScreenEvolution

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens.UpdatePage
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter

/**
 * 「检查更新」页面容器（单 Activity 导航下的一个 Route entry）。
 *
 * 控制器随页面存活：进入页面不自动请求 GitHub，由用户点「立即检测」触发。
 * 从系统安装器返回（页面 ON_RESUME）时清理已安装的安装包。
 */
@Composable
fun UpdateRoutePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
    val controller = remember { UpdateController(context, scope, version) }
    val state by controller.state.collectAsState()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        controller.cleanupPendingInstallFile()
    }

    val restart: () -> Unit = {
        Thread {
            SystemUiRestarter.restartSystemUi(context.applicationContext)
        }.start()
    }

    UpdatePage(
        state = state,
        controller = controller,
        onBackClick = onBack,
        onRestartClick = restart,
    )
}
