package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.animateItem
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppEntry
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppRow
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LargeTitlePage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.M3ePageTopGap
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedLoadingIndicator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedScopeEmptyText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedSearchField
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「强制显示遮罩」应用名单页（v494）。
 *
 * 交互形态参照 `SplashAcquireScopeActivity`（「阻止应用获取 SplashScreen 界面」）：
 * 独立 Activity、大标题页、应用搜索、右上角「显示系统应用」、勾选置顶、
 * 图标按行懒加载 —— 复用 `ui/widget/ScopeListWidgets.kt` 里的 `AppEntry` / `AppRow`。
 *
 * 语义差异：这里是**纯名单**（勾选 = 强制显示），没有黑/白名单切换。
 * 「强制显示遮罩」的天然作用域就是「部分应用」，若提供白名单模式
 * （勾选的不强制、其余全强制）会对设备上所有应用弹遮罩，副作用过大。
 *
 * ⚠ 名单与开关写入远程偏好后，system_server 侧每次 activity 启动都会实时重读，
 * 无需重启 SystemUI；但**安装本版本 APK 后必须重启手机** —— system_server 的
 * Hook 只在系统启动时安装（见 `CoSSplashModule#onSystemServerStarting`）。
 */
class ForceShowSplashScopeActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val store = ConfigStore(this)

        setContent {
            AppTheme {
                var config by remember { mutableStateOf(store.read()) }
                ForceShowScopePage(
                    config = config,
                    store = store,
                    onConfigChange = { config = it },
                    onBackClick = { finish() }
                )
            }
        }
    }

    companion object {
        fun start(context: Context) {
            val needsNewTask = (context as? Activity) == null
            context.startActivity(
                Intent(context, ForceShowSplashScopeActivity::class.java).apply {
                    if (needsNewTask) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ForceShowScopePage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val pm = context.packageManager

    // 「显示系统应用」只影响本页显示，不进跨进程配置 —— 用本地 SharedPreferences。
    val localPrefs = remember {
        context.getSharedPreferences("cse_force_show_splash_scope_ui", Context.MODE_PRIVATE)
    }
    var showSystemApps by remember { mutableStateOf(localPrefs.getBoolean("show_system_apps", false)) }

    val selected = remember(config.forceShowSplashPackages) {
        config.forceShowSplashPackages.split('\n').filter { it.isNotBlank() }.toHashSet()
    }

    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    LaunchedEffect(showSystemApps) {
        apps = withContext(Dispatchers.IO) {
            val self = context.packageName
            pm.getInstalledApplications(0)
                .filter { it.packageName != self }
                .map { ai ->
                    AppEntry(
                        packageName = ai.packageName,
                        label = try {
                            pm.getApplicationLabel(ai).toString()
                        } catch (_: Exception) {
                            ai.packageName
                        },
                        isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    )
                }
                .filter { showSystemApps || !it.isSystem }
        }
    }

    // 排序随勾选状态实时响应：已勾选置顶 → 用户应用 → 系统应用，组内按名称。
    val displayApps = remember(apps, selected) {
        apps?.sortedWith(
            compareBy(
                { if (it.packageName in selected) 0 else 1 },
                { it.isSystem },
                { it.label.lowercase() }
            )
        )
    }

    // 已勾选的应用**始终**显示在列表里 —— 即使被搜索词过滤掉、
    // 或关闭了「显示系统应用」，勾选项也不能凭空消失（否则用户没法取消勾选）。
    var query by remember { mutableStateOf("") }
    val filteredApps = remember(displayApps, query, selected) {
        val list = displayApps ?: return@remember null
        val q = query.trim().lowercase()
        list.filter { app ->
            if (app.packageName in selected) return@filter true
            if (q.isNotEmpty() && !app.label.lowercase().contains(q) &&
                !app.packageName.lowercase().contains(q)
            ) return@filter false
            true
        }
    }

    fun toggle(pkg: String) {
        val next = selected.toMutableSet()
        if (!next.remove(pkg)) next.add(pkg)
        val value = next.joinToString("\n")
        store.setForceShowSplashPackages(value)
        onConfigChange(config.copy(forceShowSplashPackages = value))
    }

    LargeTitlePage(
        title = stringResource(R.string.force_show_splash_scope_title),
        isBackAvailable = true,
        onBackClick = onBackClick,
        isMoreAvailable = true,
        moreMenuContent = {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.scope_show_system_apps)) },
                trailingIcon = {
                    Checkbox(
                        checked = showSystemApps,
                        onCheckedChange = {
                            showSystemApps = it
                            localPrefs.edit().putBoolean("show_system_apps", it).apply()
                        }
                    )
                },
                onClick = {
                    showSystemApps = !showSystemApps
                    localPrefs.edit().putBoolean("show_system_apps", showSystemApps).apply()
                }
            )
        },
        // v522：COUI 原生菜单项 —— selected 由 COUI 渲染勾选态动效。
        moreMenuItems = listOf(
            io.github.suqi8.coui.kmp.basic.DropdownItem(
                text = stringResource(R.string.scope_show_system_apps),
                selected = showSystemApps,
                onClick = {
                    showSystemApps = !showSystemApps
                    localPrefs.edit().putBoolean("show_system_apps", showSystemApps).apply()
                },
            ),
        ),
        // 纯名单语义：只保留搜索栏，不做黑/白名单分段按钮。
        barArea = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                // v521：按主题分流 M3E / COUI 17 搜索栏
                ThemedSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    hint = stringResource(R.string.scope_search_hint),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        },
        lazyContent = {
            val list = filteredApps
            when {
                list == null -> item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ThemedLoadingIndicator()
                    }
                }
                list.isEmpty() -> item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ThemedScopeEmptyText()
                    }
                }
                else -> itemsIndexed(list, key = { _, app -> app.packageName }) { index, app ->
                    AppRow(
                        app = app,
                        checked = app.packageName in selected,
                        isFirst = index == 0,
                        isLast = index == list.lastIndex,
                        // v540：勾选置顶重排走连贯位移，不瞬间跳变。
                        modifier = Modifier.animateItem(),
                        onClick = { toggle(app.packageName) }
                    )
                }
            }
        },
        lazyContentPadding = PaddingValues(top = M3ePageTopGap, bottom = 24.dp)
    ) {
        // 内容全部走 lazyContent。
    }
}
