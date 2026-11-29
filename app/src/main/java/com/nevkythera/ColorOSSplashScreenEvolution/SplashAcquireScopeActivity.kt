package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.animateItem
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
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
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppEntry
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppRow
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LargeTitlePage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.M3ePageTopGap
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedLoadingIndicator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedScopeEmptyText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedSearchField
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import io.github.suqi8.coui.kmp.basic.SegmentButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「应用获取 SplashScreen 界面」作用域页（v455）。
 *
 * 控制 `keep_splash_in_shell`（`SplashScreenView#isCopyable → false`）对哪些应用生效：
 *  - 黑名单模式（默认）：**仅勾选的应用被阻断**（拿不到 SplashScreenView），
 *    其余正常获取；空名单 = 功能关闭；
 *  - 白名单模式：**仅勾选的应用允许获取**，其余全部阻断（全量兜底用这个）。
 *
 * 右上角是「更多」菜单（含「显示系统应用」开关），取代其他页面的重启按钮 ——
 * 本页改动立即生效（每次 splash 事件实时读配置），无需重启 SystemUI。
 */
class SplashAcquireScopeActivity : ComponentActivity() {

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
                ScopePage(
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
                Intent(context, SplashAcquireScopeActivity::class.java).apply {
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
private fun ScopePage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val pm = context.packageManager

    // 「显示系统应用」只影响本页显示，不进跨进程配置 —— 用本地 SharedPreferences。
    val localPrefs = remember { context.getSharedPreferences("cse_splash_acquire_scope_ui", Context.MODE_PRIVATE) }
    var showSystemApps by remember { mutableStateOf(localPrefs.getBoolean("show_system_apps", false)) }

    val selected = remember(config.splashAcquireScopePackages) {
        config.splashAcquireScopePackages.split('\n').filter { it.isNotBlank() }.toHashSet()
    }

    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    LaunchedEffect(showSystemApps) {
        apps = withContext(Dispatchers.IO) {
            // v339：列出设备上**所有**已安装应用（不再按「有启动入口」过滤，
            // 否则无 launcher 入口的应用会被漏掉）。
            val self = context.packageName
            pm.getInstalledApplications(0)
                .filter { it.packageName != self }
                .map { ai ->
                    AppEntry(
                        packageName = ai.packageName,
                        label = try { pm.getApplicationLabel(ai).toString() } catch (_: Exception) { ai.packageName },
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

    // v340：应用搜索（匹配应用名称或包名，大小写不敏感）。
    var query by remember { mutableStateOf("") }
    // v343：已勾选的应用**始终**显示在列表里 —— 即使被搜索词过滤掉、
    // 或关闭了「显示系统应用」，勾选项也不能凭空消失（否则用户没法取消勾选）。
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
        store.setSplashAcquireScopePackages(next.joinToString("\n"))
        onConfigChange(config.copy(splashAcquireScopePackages = next.joinToString("\n")))
    }

    LargeTitlePage(
        title = stringResource(R.string.splash_acquire_scope_title),
        isBackAvailable = true,
        onBackClick = onBackClick,
        isMoreAvailable = true,
        moreMenuContent = {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.scope_show_system_apps)) },
                // v343：✓ 文本改为独立控件（Checkbox），视觉与交互更明确。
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
        // v346：模式分段按钮 + 搜索栏放进顶栏下沿（BarArea），
        // 视觉上属于顶栏、且不参与内容区滚动。
        // v348：BarArea 的定位口径改为「大标题正下方」（见 LargeTitlePage KDoc），
        // 并自带 miuix 玻璃底；此处不再需要给 BarArea 自身垫背景。
        barArea = {
            val whitelistSelected = config.splashAcquireScopeMode == CseConfig.SCOPE_MODE_WHITELIST
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                // v522：COUI 主题用 COUI 原生 SegmentButton —— 带 COUI 17 材质
                // （materialEffect 开启 TYPE_CONTENT_SEGMENT_BUTTON 背板模糊 + 边缘光）、
                // 原生拖拽 indicator + haptic tick，不再是 M3E 的 animateWidth 模拟。
                if (LocalAppUiStyle.current == AppUiStyle.COUI) {
                    SegmentButton(
                        items = listOf(
                            stringResource(R.string.scope_mode_blacklist),
                            stringResource(R.string.scope_mode_whitelist),
                        ),
                        selectedIndex = if (whitelistSelected) 1 else 0,
                        onSelectedIndexChange = { index ->
                            val mode = if (index == 1) {
                                CseConfig.SCOPE_MODE_WHITELIST
                            } else {
                                CseConfig.SCOPE_MODE_BLACKLIST
                            }
                            store.setSplashAcquireScopeMode(mode)
                            onConfigChange(config.copy(splashAcquireScopeMode = mode))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        materialEffect = true,
                        dragAnimationEnabled = true,
                        hapticFeedbackEnabled = true,
                    )
                } else {
                // v348：分段按钮改用 M3E 的「按下拉伸」控件形变（Amalor 同款写法）。
                //   要点：每个按钮各持一个 MutableInteractionSource，并以
                //   `Modifier.weight(1f).animateWidth(src)` 收尾 —— 按下时按钮
                //   会横向撑开、把相邻按钮挤窄，松手回弹。若直接写 ToggleButton
                //   （没有 interactionSource + animateWidth）就只有普通缩放。
                //
                // v350：必须用**带 overflowIndicator 的新重载**。material3
                //   1.4.0-alpha16 的废弃重载（无 overflowIndicator）只会把用户
                //   content 直接塞进 Layout —— customItem 登记进 scope.items 的
                //   项永远不会被渲染（v349「分段按钮整个消失」的根因：真正逐项
                //   渲染 ButtonGroupContent 的包装器只被新重载创建）。
                //   两个 weight(1f) 的按钮永远排得下，overflowIndicator 传空即可。
                val blacklistInteraction = remember { MutableInteractionSource() }
                val whitelistInteraction = remember { MutableInteractionSource() }
                ButtonGroup(
                    overflowIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    customItem(
                        buttonGroupContent = {
                            ToggleButton(
                                checked = !whitelistSelected,
                                onCheckedChange = {
                                    if (it) {
                                        store.setSplashAcquireScopeMode(CseConfig.SCOPE_MODE_BLACKLIST)
                                        onConfigChange(config.copy(splashAcquireScopeMode = CseConfig.SCOPE_MODE_BLACKLIST))
                                    }
                                },
                                interactionSource = blacklistInteraction,
                                modifier = Modifier.weight(1f).animateWidth(blacklistInteraction),
                                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                                colors = ToggleButtonDefaults.toggleButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Text(stringResource(R.string.scope_mode_blacklist))
                            }
                        },
                        menuContent = {}
                    )
                    customItem(
                        buttonGroupContent = {
                            ToggleButton(
                                checked = whitelistSelected,
                                onCheckedChange = {
                                    if (it) {
                                        store.setSplashAcquireScopeMode(CseConfig.SCOPE_MODE_WHITELIST)
                                        onConfigChange(config.copy(splashAcquireScopeMode = CseConfig.SCOPE_MODE_WHITELIST))
                                    }
                                },
                                interactionSource = whitelistInteraction,
                                modifier = Modifier.weight(1f).animateWidth(whitelistInteraction),
                                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                colors = ToggleButtonDefaults.toggleButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Text(stringResource(R.string.scope_mode_whitelist))
                            }
                        },
                        menuContent = {}
                    )
                }
                } // end else (M3E ButtonGroup)

                Spacer(Modifier.height(8.dp))

                // 搜索栏（v522：按主题分流 M3E TextField / COUI 原生 InputField 材质）
                ThemedSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    hint = stringResource(R.string.scope_search_hint),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        },
        // v350：应用列表改走 LargeTitlePage 的 lazyContent 通道 —— LazyColumn
        //   自己当唯一滚动容器。v349 及以前把它塞进骨架的 verticalScroll
        //   Column 里，列表以 Infinity 最大高度被测量，加载完成切到列表分支的
        //   瞬间必抛 IllegalStateException（「加载完毕后开始加载控件时崩溃」）。
        //   加载中 / 空列表两个分支同样作为 item 放进同一个 LazyColumn。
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
                        // 首尾行走 16dp 大圆角、中间行走 5dp 连接小圆角
                        // —— 与设置页的连续卡片（SegmentedColumn）同一套形状语言。
                        isFirst = index == 0,
                        isLast = index == list.lastIndex,
                        // v540：勾选置顶重排走连贯位移，不瞬间跳变。
                        modifier = Modifier.animateItem(),
                        onClick = { toggle(app.packageName) }
                    )
                }
            }
        },
        // 列表首尾呼吸感（骨架已负责顶栏/底栏留白）。
        lazyContentPadding = PaddingValues(top = M3ePageTopGap, bottom = 24.dp)
    ) {
        // v350：内容全部走 lazyContent，这里只留空实现（LargeTitlePage 二选一）。
    }
}
