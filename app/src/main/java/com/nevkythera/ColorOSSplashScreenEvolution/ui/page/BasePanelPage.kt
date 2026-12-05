package com.Nevkythera.ColorOSSplashScreenEvolution.ui.page

import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalHideItemIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiRestartMenu
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LargeTitlePage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.RestartOverlay
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SystemUiRestarter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 二级功能页的通用骨架。
 *
 * 整页由 [LargeTitlePage] 承载 —— 二级页因此拥有一级三个页签同款的
 * 「折叠后 64dp 玻璃条」。
 *
 * 旧实现（官方 `Scaffold` + `LargeTopAppBar` + 顶栏挂 haze）被换掉的原因：
 * Scaffold 的 topBar 画在内容之后、`innerPadding.top` 又恒等于顶栏当前高度，
 * 内容永远进不到顶栏背后 —— 没有东西可采样，模糊自然「看不出效果」；
 * 而且 haze 的渐变遮罩本质是色块，不是真模糊。
 *
 * 接线差异（给调用方的迁移说明）：`content` 从
 * `(paddingValues, scrollBehavior, hazeState) -> Unit` 改为 `ColumnScope.() -> Unit`
 * —— **顶部留白、底部留白、滚动容器全部由骨架统一提供**，页面只管往里塞内容。
 *
 * @param restartLauncherMode true = 右上角重启浮层切成「重启桌面」单选项
 *         （v283「锁屏进入桌面动画」页专用：它的 hook 全挂在桌面进程）。
 *         默认 false —— 其余页面仍是「重启系统界面 / 重启系统」两项，零变化。
 * @param onRestartLauncher 桌面模式下点确认的回调。
 */
@Composable
fun BasePanelPage(
    title: String,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit,
    restartLauncherMode: Boolean = false,
    onRestartLauncher: () -> Unit = {},
    /** v541：顶栏强制折叠态（检查更新页用）。 */
    forceCollapsed: Boolean = false,
    /** v541：是否显示右上角重启 action（检查更新页不需要）。 */
    isRestartAvailable: Boolean = true,
    /** v542：内容区占满剩余高度且不滚动（检查更新页固定排版用）。 */
    contentFillHeight: Boolean = false,
    /** v543：右上角「更多」action（临时调试入口等）。 */
    isMoreAvailable: Boolean = false,
    /** M3E 分支的「更多」下拉菜单内容。 */
    moreMenuContent: @Composable ColumnScope.() -> Unit = {},
    /** COUI 分支的「更多」菜单项（原生材质 popup）。 */
    moreMenuItems: List<io.github.suqi8.coui.kmp.basic.DropdownItem> = emptyList(),
    /**
     * v550：背景装饰层（画在卡片之下、顶栏模糊采样之内），透传给 [LargeTitlePage]。
     * 用途：检查更新页复用关于页的 OS3 混色流光（COUI）/ 双几何图形（M3E）。
     * 默认空实现，其余页面零影响。
     */
    backgroundContent: @Composable BoxScope.(scrollState: ScrollState) -> Unit = {},
    /**
     * v551：是否渲染顶栏玻璃条（模糊 + scrim）。检查更新页传 false —— 顶栏只留
     * 透明栏体与文字按钮，不遮挡背景装饰。默认 true，其余页面零影响。
     */
    topBarGlassEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showRestartDialog by remember { mutableStateOf(false) }
    var restartBusy by remember { mutableStateOf(false) }

    fun rebootSystem() {
        if (restartBusy) return
        restartBusy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { SystemUiRestarter.rebootSystem() }
            Toast.makeText(
                context,
                if (ok) context.getString(R.string.reboot_done)
                else context.getString(R.string.restart_failed),
                Toast.LENGTH_SHORT
            ).show()
            restartBusy = false
        }
    }

    // 底部留白 = 骨架自带的 16dp + 导航条 inset（二级页没有底栏，但要避让手势条）。
    val bottomInset = with(LocalDensity.current) {
        WindowInsets.navigationBars.getBottom(this).toDp()
    }

    LargeTitlePage(
        title = title,
        bottomSpacer = bottomInset,
        glassTintColor = MaterialTheme.colorScheme.surfaceContainer,
        isBackAvailable = true,
        onBackClick = onBackClick,
        isRestartAvailable = isRestartAvailable,
        onRestartClick = { showRestartDialog = true },
        isMoreAvailable = isMoreAvailable,
        moreMenuContent = moreMenuContent,
        moreMenuItems = moreMenuItems,
        forceCollapsed = forceCollapsed,
        contentFillHeight = contentFillHeight,
        // v550：背景装饰层透传（检查更新页复用关于页的混色背景/几何图形）。
        backgroundContent = backgroundContent,
        // v551：顶栏玻璃开关透传（检查更新页关闭模糊/scrim）。
        topBarGlassEnabled = topBarGlassEnabled,
        // 重启菜单：全屏浮层画在骨架最上层（含顶栏之上），遮罩才能盖满整屏。
        // v535：COUI 主题改用原生 OverlayDialog 二次确认菜单；M3E 保持手写浮层。
        overlay = {
            if (LocalAppUiStyle.current == AppUiStyle.COUI) {
                CouiRestartMenu(
                    visible = showRestartDialog,
                    onDismiss = { showRestartDialog = false },
                    onRestartSystemUi = onRestartClick,
                    onRebootSystem = { rebootSystem() },
                    launcherMode = restartLauncherMode,
                    onRestartLauncher = onRestartLauncher
                )
            } else {
                RestartOverlay(
                    visible = showRestartDialog,
                    onDismiss = { showRestartDialog = false },
                    onRestartSystemUi = onRestartClick,
                    onRebootSystem = { rebootSystem() },
                    launcherMode = restartLauncherMode,
                    onRestartLauncher = onRestartLauncher
                )
            }
        },
        // v522：二级子页面内的设置条目统一不显示图标（用户要求），用 CompositionLocal
        // 下发到各 widget，避免逐个页面删除 iconRes、也保持 COUI / M3E 行为一致。
        content = {
            // v524：只在 COUI 主题隐藏二级页条目图标（COUI 原生规范：设置行不带图标，
            // 文字从 32dp 统一起点对齐）。M3E 主题必须保留原图标 —— v523 无条件注入
            // true 误伤了 M3E 二级页面，已按主题纠偏。
            CompositionLocalProvider(
                LocalHideItemIcon provides (LocalAppUiStyle.current == AppUiStyle.COUI)
            ) {
                content()
            }
        }
    )
}
