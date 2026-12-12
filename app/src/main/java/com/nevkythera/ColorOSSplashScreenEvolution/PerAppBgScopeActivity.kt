package com.Nevkythera.ColorOSSplashScreenEvolution

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.CseConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.dialog.BaseDialog
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppTheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppEntry
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.AppRow
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.LargeTitlePage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.M3ePageTopGap
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.PerAppBgStatusBadge
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedLoadingIndicator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedScopeEmptyText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.ThemedSearchField
import com.Nevkythera.ColorOSSplashScreenEvolution.util.LocaleManager
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SplashImageStore
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SplashMedia
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.DropdownItem
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.Slider as CouiSlider
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/**
 * 「单应用自定义背景」应用名单页。
 *
 * 复用 `ForceShowSplashScopeActivity` 的独立 Activity / 大标题页 / 应用搜索 /
 * 置顶 / 图标按行懒加载结构，去掉黑 / 白名单分段按钮。行右侧用「默认 / 自定义」
 * 色块徽标替代勾选框：点击行打开详情对话框，可选取图片、清空选择、调节不透明度，
 * 已配置的媒体缩略图可点开全屏查看。
 * 裁切结果落到 `filesDir/per_app_bg/<包名>`，元数据（类型 / 变换 / 版本 / 不透明度）
 * 写入远程偏好的 JSON，Hook 侧按当前启动包名优先读取。默认不选中任何应用，
 * 未单独设置的应用使用全局背景。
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
    // 当前打开详情对话框的包名；null 表示未打开。
    var detailPkg by remember { mutableStateOf<String?>(null) }
    // 当前全屏查看图片的应用包名；null 表示查看浮层未显示。
    var viewingPkg by remember { mutableStateOf<String?>(null) }
    // 「全部恢复默认」二次确认对话框。
    var confirmResetAll by remember { mutableStateOf(false) }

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
            val alpha = readPerAppAlpha(config.perAppBgMeta, pkg)
            store.setPerAppBgMedia(
                config.perAppBgMeta, config.perAppBgPackages,
                pkg, kind, transform, version, alpha
            )
            onConfigChange(
                config.copy(
                    perAppBgMeta = writePerAppMeta(
                        config.perAppBgMeta, pkg, kind, transform, version, alpha
                    ),
                    perAppBgPackages = (configured + pkg).joinToString("\n")
                )
            )
            detailPkg = pkg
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

    fun setAlpha(pkg: String, alpha: Int) {
        if (pkg !in configured) return
        store.setPerAppBgAlpha(config.perAppBgMeta, pkg, alpha)
        onConfigChange(
            config.copy(perAppBgMeta = writePerAppAlpha(config.perAppBgMeta, pkg, alpha))
        )
    }

    fun resetAll() {
        store.clearAllPerAppBg()
        runCatching { SplashImageStore.perAppDir(context).listFiles()?.forEach { it.delete() } }
        onConfigChange(config.copy(perAppBgMeta = "", perAppBgPackages = ""))
    }

    LargeTitlePage(
        title = stringResource(R.string.per_app_bg_scope_title),
        configRefreshIndicatorEnabled = true,
        isBackAvailable = true,
        onBackClick = onBackClick,
        isMoreAvailable = true,
        moreMenuContent = {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.per_app_bg_reset_all)) },
                onClick = { confirmResetAll = true }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.scope_show_system_apps)) },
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
            DropdownItem(
                text = stringResource(R.string.per_app_bg_reset_all),
                onClick = { confirmResetAll = true },
            ),
            DropdownItem(
                text = stringResource(R.string.scope_show_system_apps),
                selected = showSystemApps,
                onClick = {
                    showSystemApps = !showSystemApps
                    localPrefs.edit().putBoolean("show_system_apps", showSystemApps).apply()
                },
            ),
        ),
        // 顶部：搜索栏吸顶，去除黑白名单分段按钮。
        barArea = {
            Column(modifier = Modifier.fillMaxWidth()) {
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
                        trailingBadge = {
                            PerAppBgStatusBadge(customized = app.packageName in configured)
                        }
                    ) {
                        detailPkg = app.packageName
                    }
                }
            }
        },
        lazyContentPadding = PaddingValues(top = M3ePageTopGap, bottom = 24.dp)
    ) {
        // 内容全部走 lazyContent。
    }

    // 单应用详情对话框：已配置则显示缩略图 / 不透明度 / 分段按钮，未配置则显示选取入口。
    val pkg = detailPkg
    if (pkg != null) {
        val isCustom = pkg in configured
        val label = filteredApps?.firstOrNull { it.packageName == pkg }?.label ?: pkg
        PerAppBgDetailDialog(
            label = label,
            pkg = pkg,
            isCustom = isCustom,
            metaJson = config.perAppBgMeta,
            onDismiss = { detailPkg = null },
            onPick = { beginPick(pkg) },
            onClear = {
                detailPkg = null
                remove(pkg)
            },
            onViewImage = { viewingPkg = pkg },
            onConfirmAlpha = { alpha ->
                detailPkg = null
                setAlpha(pkg, alpha)
            }
        )
    }

    // 「全部恢复默认」二次确认对话框。
    if (confirmResetAll) {
        BaseDialog(
            title = stringResource(R.string.per_app_bg_reset_all),
            iconRes = if (LocalAppUiStyle.current == AppUiStyle.COUI) null else R.drawable.image,
            description = stringResource(R.string.per_app_bg_reset_all_desc),
            onDismissRequest = { confirmResetAll = false },
            onConfirmation = {
                confirmResetAll = false
                resetAll()
                Toast.makeText(
                    context,
                    context.getString(R.string.per_app_bg_reset_done),
                    Toast.LENGTH_SHORT
                ).show()
            }
        ) {}
    }

    // 单应用背景全屏查看浮层：脱离详情对话框，直接覆盖在当前 Activity 之上。
    val viewerPkg = viewingPkg
    if (viewerPkg != null) {
        val viewerLabel = filteredApps?.firstOrNull { it.packageName == viewerPkg }?.label
            ?: viewerPkg
        PerAppBgImageViewerOverlay(
            title = viewerLabel,
            pkg = viewerPkg,
            metaJson = config.perAppBgMeta,
            onDismiss = { viewingPkg = null }
        )
    }
}

/**
 * 单应用背景详情对话框。
 *
 * - 已配置：顶部缩略图可点击打开全屏查看浮层，下方文字仅作提示；
 *   中部是不透明度调节，再下方是「选取图片 / 清空选择」分段按钮；
 * - 未配置：显示「未选取任何图片」提示 + 选取图片按钮。
 * 选图期间保持对话框状态，裁切完成后直接刷新为本应用的新媒体；底部只保留「确定」。
 * 两套主题分别走 COUI 原生按钮 / 滑块与 M3E 组件。
 */
@Composable
private fun PerAppBgDetailDialog(
    label: String,
    pkg: String,
    isCustom: Boolean,
    metaJson: String,
    onDismiss: () -> Unit,
    onPick: () -> Unit,
    onClear: () -> Unit,
    onViewImage: () -> Unit,
    onConfirmAlpha: (Int) -> Unit
) {
    val initialAlpha = remember(pkg, metaJson) { readPerAppAlpha(metaJson, pkg) }
    var alpha by remember(pkg, metaJson) { mutableStateOf(initialAlpha.toFloat()) }
    val context = LocalContext.current

    BaseDialog(
        title = label,
        iconRes = if (LocalAppUiStyle.current == AppUiStyle.COUI) null else R.drawable.image,
        onDismissRequest = onDismiss,
        onConfirmation = { onConfirmAlpha(alpha.roundToInt().coerceIn(0, 100)) },
        showDismiss = true,
        showConfirmation = false,
        onNegative = { onConfirmAlpha(alpha.roundToInt().coerceIn(0, 100)) },
        dismissText = stringResource(R.string.dialog_confirm),
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isCustom) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PerAppBgThumbnail(
                            context = context,
                            pkg = pkg,
                            metaJson = metaJson,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .size(width = 220.dp, height = 120.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            onClick = onViewImage
                        )
                        ThemedViewImageText()
                    }
                    ThemedAlphaSlider(
                        value = alpha,
                        onValueChange = { alpha = it }
                    )
                    Spacer(Modifier.height(12.dp))
                    ThemedImageActionSegment(onPick = onPick, onClear = onClear)
                } else {
                    Text(
                        text = stringResource(R.string.per_app_bg_none_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                    ThemedPickImageButton(onClick = onPick)
                }
            }
        }
    )
}

/** 不透明度调节：COUI 用官方滑块，M3E 用 Material 滑块。 */
@Composable
private fun ThemedAlphaSlider(value: Float, onValueChange: (Float) -> Unit) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiText(
            text = stringResource(R.string.per_app_bg_alpha),
            color = COUITheme.colorScheme.labelPrimary,
            style = COUITheme.textStyles.bodyS,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        CouiSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..100f,
            steps = 0,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        CouiText(
            text = "${value.roundToInt()}%",
            color = COUITheme.colorScheme.labelSecondary,
            style = COUITheme.textStyles.bodyS,
        )
    } else {
        Text(
            text = stringResource(R.string.per_app_bg_alpha),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..100f,
            steps = 0,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer
            )
        )
        Text(
            text = "${value.roundToInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 缩略图下方的查看提示，仅作说明；点击缩略图才打开全屏查看浮层。 */
@Composable
private fun ThemedViewImageText() {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiText(
            text = stringResource(R.string.per_app_bg_view_image),
            color = COUITheme.colorScheme.labelSecondary,
            style = COUITheme.textStyles.bodyS,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
    } else {
        Text(
            text = stringResource(R.string.per_app_bg_view_image),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
    }
}

/** 「选取图片 / 清空选择」分段按钮，两端圆角连体观感，双主题分流。 */
@Composable
private fun ThemedImageActionSegment(onPick: () -> Unit, onClear: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (LocalAppUiStyle.current == AppUiStyle.COUI) {
            CouiButton(
                onClick = onPick,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)),
            ) {
                CouiText(stringResource(R.string.per_app_bg_pick))
            }
            Spacer(Modifier.width(2.dp))
            CouiButton(
                onClick = onClear,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)),
            ) {
                CouiText(stringResource(R.string.per_app_bg_clear))
            }
        } else {
            Button(
                onClick = onPick,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(
                    topStart = 20.dp, bottomStart = 20.dp,
                    topEnd = 0.dp, bottomEnd = 0.dp
                ),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            ) {
                Text(stringResource(R.string.per_app_bg_pick))
            }
            Button(
                onClick = onClear,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(
                    topStart = 0.dp, bottomStart = 0.dp,
                    topEnd = 20.dp, bottomEnd = 20.dp
                ),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            ) {
                Text(stringResource(R.string.per_app_bg_clear))
            }
        }
    }
}

/** 未配置态的「选取图片」按钮，双主题分流。 */
@Composable
private fun ThemedPickImageButton(onClick: () -> Unit) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            CouiText(stringResource(R.string.per_app_bg_pick))
        }
    } else {
        FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.per_app_bg_pick))
        }
    }
}

/** 单应用背景缩略图：按元数据 kind 解码图片 / GIF 首帧 / 视频首帧。 */
@Composable
private fun PerAppBgThumbnail(
    context: Context,
    pkg: String,
    metaJson: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val bmp = rememberPerAppBitmap(context, pkg, metaJson)
    Box(
        modifier = modifier
            .background(
                if (LocalAppUiStyle.current == AppUiStyle.COUI)
                    COUITheme.colorScheme.surfaceContainerHighest
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.image),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

/** 在 IO 线程缓存单应用背景的首帧位图，详情页与全屏查看浮层共用。 */
@Composable
private fun rememberPerAppBitmap(context: Context, pkg: String, metaJson: String): Bitmap? {
    var bitmap by remember(pkg, metaJson) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pkg, metaJson) {
        bitmap = withContext(Dispatchers.IO) {
            val file = SplashImageStore.perAppImageFile(context, pkg)
            if (!file.exists()) return@withContext null
            val kind = readPerAppKind(metaJson, pkg)
            val fromVideo = { path: String ->
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(path)
                    retriever.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    runCatching { retriever.release() }
                }
            }
            runCatching {
                if (kind == SplashMedia.KIND_VIDEO) {
                    fromVideo(file.absolutePath)
                } else {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired = false
                    }
                }
            }.getOrNull()
        }
    }
    return bitmap
}

/**
 * 单应用背景全屏查看浮层入口：直接在当前 Activity 上覆盖，不拉起外部 Activity。
 * COUI / M3E 各走一份独立实现（顶栏组件与配色完全不同），手势缩放逻辑共用。
 */
@Composable
private fun PerAppBgImageViewerOverlay(
    title: String,
    pkg: String,
    metaJson: String,
    onDismiss: () -> Unit
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiPerAppBgImageViewer(title, pkg, metaJson, onDismiss)
    } else {
        M3ePerAppBgImageViewer(title, pkg, metaJson, onDismiss)
    }
}

/** 查看器共用的浮层骨架：全屏、深色底、避开系统栏。 */
@Composable
private fun PerAppBgViewerShell(
    onDismiss: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF08090B))
                .statusBarsPadding()
                .navigationBarsPadding(),
            content = content
        )
    }
}

/**
 * 查看器共用的手势图像区：双指缩放 / 拖动、双击复位，带缩放边界。
 * 只负责图像本身；顶栏与「无法查看」文案由各主题实现自行绘制。
 */
@Composable
private fun PerAppBgViewerImage(
    bitmap: Bitmap?,
    pkg: String,
    modifier: Modifier = Modifier
) {
    var scale by remember(pkg) { mutableStateOf(1f) }
    var offset by remember(pkg) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(pkg) {
        scale = 1f
        offset = Offset.Zero
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier
                .pointerInput(pkg) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 6f)
                        scale = next
                        val maxX = size.width * (next - 1f) / 2f
                        val maxY = size.height * (next - 1f) / 2f
                        offset = Offset(
                            (offset.x + pan.x).coerceIn(-maxX, maxX),
                            (offset.y + pan.y).coerceIn(-maxY, maxY)
                        )
                    }
                }
                .pointerInput(pkg) {
                    detectTapGestures(onDoubleTap = {
                        scale = 1f
                        offset = Offset.Zero
                    })
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}

/** COUI 版全屏查看器：顶栏用 COUI 官方材质按钮与 COUITheme 取色。 */
@Composable
private fun CouiPerAppBgImageViewer(
    title: String,
    pkg: String,
    metaJson: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bitmap = rememberPerAppBitmap(context, pkg, metaJson)
    val barColor = COUITheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f)
    val contentColor = COUITheme.colorScheme.labelPrimary
    PerAppBgViewerShell(onDismiss) {
        PerAppBgViewerImage(bitmap, pkg, Modifier.fillMaxSize())
        if (bitmap == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CouiText(
                    text = stringResource(R.string.per_app_bg_view_failed),
                    color = COUITheme.colorScheme.labelSecondary,
                    style = COUITheme.textStyles.bodyM,
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(barColor)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CouiIconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                CouiIcon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.dialog_cancel),
                    tint = contentColor,
                    modifier = Modifier.size(24.dp),
                )
            }
            CouiText(
                text = stringResource(R.string.per_app_bg_viewer_title, title),
                style = COUITheme.textStyles.headlineS,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** M3E 版全屏查看器：顶栏用 Material 3 组件与 MaterialTheme 取色。 */
@Composable
private fun M3ePerAppBgImageViewer(
    title: String,
    pkg: String,
    metaJson: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bitmap = rememberPerAppBitmap(context, pkg, metaJson)
    val barColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)
    val contentColor = MaterialTheme.colorScheme.onSurface
    PerAppBgViewerShell(onDismiss) {
        PerAppBgViewerImage(bitmap, pkg, Modifier.fillMaxSize())
        if (bitmap == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.per_app_bg_view_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(barColor)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.dialog_cancel),
                    tint = contentColor
                )
            }
            Text(
                text = stringResource(R.string.per_app_bg_viewer_title, title),
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 读取某应用元数据里的不透明度，缺省回退 100。 */
private fun readPerAppAlpha(metaJson: String, pkg: String): Int =
    runCatching {
        JSONObject(metaJson).optJSONObject(pkg)?.optInt("a", 100) ?: 100
    }.getOrDefault(100).coerceIn(0, 100)

/** 写出/更新某应用元数据（保留 k/t/v，写入 a）。与 ConfigStore 写入口径一致。 */
private fun writePerAppMeta(
    json: String, pkg: String, kind: String, transform: String, version: Long, alpha: Int
): String {
    val root = runCatching { JSONObject(json) }.getOrDefault(JSONObject())
    root.put(
        pkg,
        JSONObject()
            .put("k", kind)
            .put("t", transform)
            .put("v", version)
            .put("a", alpha.coerceIn(0, 100))
    )
    return root.toString()
}

/** 只改元数据里的不透明度字段，其余保持不变。 */
private fun writePerAppAlpha(json: String, pkg: String, alpha: Int): String {
    val root = runCatching { JSONObject(json) }.getOrDefault(JSONObject())
    val entry = root.optJSONObject(pkg) ?: JSONObject()
    entry.put("a", alpha.coerceIn(0, 100))
    root.put(pkg, entry)
    return root.toString()
}

/** 在内存中移除元数据 JSON 项（与 ConfigStore.removePerAppBg 保持一致）。 */
private fun removePerAppMeta(json: String, pkg: String): String {
    val root = runCatching { JSONObject(json) }.getOrDefault(JSONObject())
    root.remove(pkg)
    return root.toString()
}

/** 读取单应用背景媒体类型，供首帧解码分流。 */
private fun readPerAppKind(metaJson: String, pkg: String): String =
    runCatching { JSONObject(metaJson).optJSONObject(pkg)?.optString("k").orEmpty() }
        .getOrDefault("")

/** 把相册返回的图片拷贝到应用缓存，供裁切页解码（规避跨 Activity 的 URI 授权问题）。 */
private fun copyToCache(context: Context, uri: Uri): File? = runCatching {
    val dst = File(context.cacheDir, "crop_src")
    context.contentResolver.openInputStream(uri)?.use { input ->
        dst.outputStream().use { input.copyTo(it) }
    } ?: return null
    dst
}.getOrNull()
