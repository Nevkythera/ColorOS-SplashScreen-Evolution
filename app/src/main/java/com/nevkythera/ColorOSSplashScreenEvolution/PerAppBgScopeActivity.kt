package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog.BaseDialog
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppEntry
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppRow
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LargeTitlePage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.M3ePageTopGap
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SplicedColumnGroup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.SwitchWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedLoadingIndicator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedScopeEmptyText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedSearchField
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.entry
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SplashImageStore
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SplashMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * 「单应用自定义背景」应用名单页。
 *
 * 复用 `ForceShowSplashScopeActivity` 的独立 Activity / 大标题页 / 应用搜索 /
 * 勾选置顶 / 图标按行懒加载结构，去掉黑 / 白名单分段按钮。行勾选态表示
 * 该应用**已设置独立背景**：点击行进入图片 / GIF / MP4 选择与裁切，
 * 裁切结果落到 `filesDir/per_app_bg/<包名>`，元数据（类型 / 变换 / 版本）
 * 写入远程偏好的 JSON，Hook 侧按当前启动包名优先读取。
 *
 * 总开关 [CseConfig.perAppBgEnabled] 关闭时，全部应用回退到全局背景。
 */
class PerAppBgScopeActivity : ComponentActivity() {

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
                PerAppBgScopePage(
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
                Intent(context, PerAppBgScopeActivity::class.java).apply {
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
private fun PerAppBgScopePage(
    config: CseConfig,
    store: ConfigStore,
    onConfigChange: (CseConfig) -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val pm = context.packageManager
    val scope = rememberCoroutineScope()

    // 「显示系统应用」只影响本页显示，不进跨进程配置 —— 用本地 SharedPreferences。
    val localPrefs = remember {
        context.getSharedPreferences("cse_per_app_bg_scope_ui", Context.MODE_PRIVATE)
    }
    var showSystemApps by remember { mutableStateOf(localPrefs.getBoolean("show_system_apps", false)) }

    // 已设置独立背景的应用包名集合。
    val configured = remember(config.perAppBgPackages) {
        config.perAppBgPackages.split('\n').filter { it.isNotBlank() }.toHashSet()
    }

    // 待操作的目标包名（点击行时记录，等裁切结果回传后写入该应用）。
    var pendingPkg by remember { mutableStateOf("") }
    var pickBusy by remember { mutableStateOf(false) }
    // 已配置行的"更换/移除"选择弹窗目标包名。
    var actionPkg by remember { mutableStateOf<String?>(null) }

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

    // 已配置置顶 → 用户应用 → 系统应用，组内按名称。
    val displayApps = remember(apps, configured) {
        apps?.sortedWith(
            compareBy(
                { if (it.packageName in configured) 0 else 1 },
                { it.isSystem },
                { it.label.lowercase() }
            )
        )
    }

    // 已配置的应用始终显示，避免搜索/过滤后无法取消。
    var query by remember { mutableStateOf("") }
    val filteredApps = remember(displayApps, query, configured) {
        val list = displayApps ?: return@remember null
        val q = query.trim().lowercase()
        list.filter { app ->
            if (app.packageName in configured) return@filter true
            if (q.isNotEmpty() && !app.label.lowercase().contains(q) &&
                !app.packageName.lowercase().contains(q)
            ) return@filter false
            true
        }
    }

    // 裁切完成：写入该应用的媒体元数据（类型 / 变换 / 版本）与名单。
    val cropLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        pickBusy = false
        val pkg = pendingPkg
        pendingPkg = ""
        if (result.resultCode == Activity.RESULT_OK && pkg.isNotBlank()) {
            val data = result.data
            val kind = data?.getStringExtra(ImageCropActivity.EXTRA_RESULT_KIND)
                ?: SplashMedia.KIND_IMAGE
            val transform = data?.getStringExtra(ImageCropActivity.EXTRA_RESULT_TRANSFORM).orEmpty()
            val version = System.currentTimeMillis()
            store.setPerAppBgMedia(
                config.perAppBgMeta, config.perAppBgPackages,
                pkg, kind, transform, version
            )
            onConfigChange(
                config.copy(
                    perAppBgMeta = appendPerAppMeta(config.perAppBgMeta, pkg, kind, transform, version),
                    perAppBgPackages = (configured + pkg).joinToString("\n")
                )
            )
        }
    }

    // 相册返回 content URI → 拷进缓存 → 交给裁切页（带 targetPackage）。
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) {
            pendingPkg = ""
            return@rememberLauncherForActivityResult
        }
        pickBusy = true
        scope.launch {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val kind = when {
                mime.startsWith("video/") -> SplashMedia.KIND_VIDEO
                mime == "image/gif" -> SplashMedia.KIND_GIF
                else -> SplashMedia.KIND_IMAGE
            }
            val cached = withContext(Dispatchers.IO) { copyToCache(context, uri) }
            pickBusy = false
            if (cached != null) {
                cropLauncher.launch(
                    ImageCropActivity.intent(context, cached.absolutePath, uri.toString(), kind, pendingPkg)
                )
            } else {
                pendingPkg = ""
                Toast.makeText(
                    context,
                    context.getString(R.string.splash_image_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun beginPick(pkg: String) {
        if (!config.perAppBgEnabled) {
            Toast.makeText(
                context,
                context.getString(R.string.per_app_bg_disabled_hint),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (pickBusy) return
        pendingPkg = pkg
        pickImage.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
    }

    fun remove(pkg: String) {
        store.removePerAppBg(config.perAppBgMeta, config.perAppBgPackages, pkg)
        runCatching { SplashImageStore.perAppImageFile(context, pkg).delete() }
        onConfigChange(
            config.copy(
                perAppBgMeta = removePerAppMeta(config.perAppBgMeta, pkg),
                perAppBgPackages = (configured - pkg).joinToString("\n")
            )
        )
    }

    LargeTitlePage(
        title = stringResource(R.string.per_app_bg_scope_title),
        configRefreshIndicatorEnabled = true,
        isBackAvailable = true,
        onBackClick = onBackClick,
        isMoreAvailable = true,
        moreMenuContent = {
            androidx.compose.material3.DropdownMenuItem(
                text = { androidx.compose.material3.Text(stringResource(R.string.scope_show_system_apps)) },
                trailingIcon = {
                    androidx.compose.material3.Checkbox(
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
        // 顶部：总开关门控（吸顶，去除黑白名单分段按钮）。
        barArea = {
            Column(modifier = Modifier.fillMaxWidth()) {
                SplicedColumnGroup(
                    title = stringResource(R.string.per_app_bg),
                    entries = buildList {
                        entry("per_app_bg_master") {
                            SwitchWidget(
                                iconRes = R.drawable.image,
                                title = stringResource(R.string.per_app_bg_master),
                                description = stringResource(R.string.per_app_bg_master_desc),
                                checked = config.perAppBgEnabled,
                                enabled = true,
                                onCheckedChange = {
                                    store.setPerAppBgEnabled(it)
                                    onConfigChange(config.copy(perAppBgEnabled = it))
                                }
                            )
                        }
                    }
                )
                ThemedSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    hint = stringResource(R.string.scope_search_hint),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
                        checked = app.packageName in configured,
                        isFirst = index == 0,
                        isLast = index == list.lastIndex,
                        modifier = Modifier.animateItem(),
                        onClick = {
                            if (app.packageName in configured) {
                                actionPkg = app.packageName
                            } else {
                                beginPick(app.packageName)
                            }
                        }
                    )
                }
            }
        },
        lazyContentPadding = PaddingValues(top = M3ePageTopGap, bottom = 24.dp)
    ) {
        // 内容全部走 lazyContent。
    }

    // 已配置应用的"更换 / 移除"选择弹窗。确认 = 更换；content 内的按钮 = 移除。
    val pkg = actionPkg
    if (pkg != null) {
        val label = filteredApps?.firstOrNull { it.packageName == pkg }?.label ?: pkg
        BaseDialog(
            title = label,
            iconRes = R.drawable.image,
            onDismissRequest = { actionPkg = null },
            onConfirmation = {
                actionPkg = null
                beginPick(pkg)
            },
            description = stringResource(R.string.per_app_bg_configured),
            showDismiss = true,
            dismissText = stringResource(R.string.dialog_cancel),
            confirmText = stringResource(R.string.per_app_bg_replace),
            content = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        actionPkg = null
                        remove(pkg)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.material3.Text(stringResource(R.string.per_app_bg_remove))
                }
            }
        )
    }
}

/** 在内存中同步更新元数据 JSON（与 ConfigStore.setPerAppBgMedia 的写入保持一致）。 */
private fun appendPerAppMeta(
    json: String, pkg: String, kind: String, transform: String, version: Long
): String {
    val root = runCatching { JSONObject(json) }.getOrDefault(JSONObject())
    root.put(
        pkg,
        JSONObject().put("k", kind).put("t", transform).put("v", version)
    )
    return root.toString()
}

/** 在内存中移除元数据 JSON 项（与 ConfigStore.removePerAppBg 保持一致）。 */
private fun removePerAppMeta(json: String, pkg: String): String {
    val root = runCatching { JSONObject(json) }.getOrDefault(JSONObject())
    root.remove(pkg)
    return root.toString()
}

/** 把相册返回的媒体拷贝到应用缓存，供裁切页解码。 */
private fun copyToCache(context: Context, uri: Uri): File? = runCatching {
    val dst = File(context.cacheDir, "crop_src")
    context.contentResolver.openInputStream(uri)?.use { input ->
        dst.outputStream().use { input.copyTo(it) }
    } ?: return null
    dst
}.getOrNull()
