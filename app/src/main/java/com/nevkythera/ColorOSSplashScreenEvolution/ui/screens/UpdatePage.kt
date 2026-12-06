package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore
import com.Nevkythera.ColorOSSplashScreenEvolution.data.NotesStatus
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateController
import com.Nevkythera.ColorOSSplashScreenEvolution.data.UpdateState
import com.Nevkythera.ColorOSSplashScreenEvolution.data.tryInstallUpdate
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.page.BasePanelPage
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiLayerBackdrop
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiLogoBlurRadius
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CouiLogoNoiseCoefficient
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CseShimmerClock
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.M3eWizardFigures
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.M3eMorphLoadingBar
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.Os3MixedBackground
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.UpdateActionButton
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.couiLogoBlendColors
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.cseShimmer
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.blur.BlurDefaults
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.blur.textureBlur
import io.github.suqi8.coui.kmp.shader.isRuntimeShaderSupported
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 独立的「检查更新」页（v542 重写排版）。
 *
 * v542 起页面**只保留 apptopbar**，正文清空后按参考图重排：
 *  - 居中大标题：随状态给出「已是最新版本 / 发现新版本」等；检测中 / 检测失败时保持模块名，
 *    失败详情改在正文与按钮重试入口展示；
 *  - 版本胶囊：当前版本（检测出新版后显示新版本号）；
 *  - 更新内容：说明文本（有新版本时为 GitHub Release 的 body）；
 *  - 底部高亮大按钮：检测 / 下载 / 安装 / 重试，按压形变见 [UpdateActionButton]；
 *  - 右上角：v552「自动检查更新」开关（默认开，控制启动 App 时是否静默检查）。
 *
 * 逻辑仍与 [UpdateDialog] 共用同一个 [UpdateController]：本页只观察状态，
 * 所有检测/下载走控制器，安装校验复用 [tryInstallUpdate]（口径完全一致）。
 */
@Composable
internal fun UpdatePage(
    state: UpdateState,
    controller: UpdateController,
    onBackClick: () -> Unit,
    onRestartClick: () -> Unit,
) {
    val context = LocalContext.current
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

    // v552：右上角「自动检查更新」开关（纯本地偏好，默认开）。
    // 独立 ConfigStore 实例只读本地 SharedPreferences，写回即生效，不同步 Hook。
    val configStore = remember { ConfigStore(context) }
    var autoCheckUpdate by remember { mutableStateOf(configStore.read().autoCheckUpdate) }
    fun toggleAutoCheckUpdate() {
        val next = !autoCheckUpdate
        autoCheckUpdate = next
        configStore.setAutoCheckUpdate(next)
    }

    // v550：COUI 下复用关于页的 OS3 混色流光背景 + 大标题 Logo Blend 混色。
    // backdrop 单独录制 OS3 背景（不掺列表内容），标题是它的兄弟采样端 ——
    // 若把采样端塞进被录制子树会「一边录一边读同一层」触发 RenderThread SIGSEGV。
    // onDraw 先垫一层不透明页面底色，保证模糊采样恒定有色。
    val heroLogoBaseColor = COUITheme.colorScheme.background
    val heroLogoBackdrop = rememberLayerBackdrop {
        drawRect(heroLogoBaseColor)
        drawContent()
    }
    val useCouiLogoBlend = isCoui && isRuntimeShaderSupported()

    // v547：进入页面即拉取当前版本的 GitHub Release 说明，作为「更新内容」默认内容；
    // 检测到新版本后 detail 会自动切到新版本 Release body。
    LaunchedEffect(Unit) {
        controller.loadCurrentNotes()
    }

    // v543：权限返回后需要知道重试的是「正式安装包」还是「调试副本」，
    // 因为只有调试副本才跳过版本号比较（包名 / 签名校验仍照常执行）。
    var pendingInstallFile by remember { mutableStateOf<java.io.File?>(null) }
    var pendingInstallDebug by remember { mutableStateOf(false) }

    // 未知来源安装权限：从设置页返回后自动重试安装（同弹窗口径）。
    val installPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
        if (allowed) {
            pendingInstallFile?.let { file ->
                tryInstallUpdate(
                    context = context,
                    file = file,
                    controller = controller,
                    skipVersionCheck = pendingInstallDebug,
                )
            }
        }
        pendingInstallFile = null
        pendingInstallDebug = false
    }

    fun requestInstall(file: java.io.File, debug: Boolean = false) {
        tryInstallUpdate(
            context = context,
            file = file,
            controller = controller,
            onNeedPermission = {
                pendingInstallFile = file
                pendingInstallDebug = debug
                installPermissionLauncher.launch(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    )
                )
            },
            skipVersionCheck = debug,
        )
    }

    fun requestInstall() {
        val file = state.file ?: return
        // 正式安装包 debug=false；调试副本 debug=true（跳过版本比较，签名仍校验）。
        requestInstall(file, debug = state.debug)
    }

    val currentVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }

    // ---- 状态 → 三段文案（标题 / 版本胶囊 / 内容）----
    val headline: String
    val versionBadge: String
    val detail: String
    when {
        state.error != null -> {
            // 检测失败不再改模块标题；失败原因只在正文展示，按钮提供重试。
            headline = stringResource(R.string.module_name)
            versionBadge = currentVersion
            detail = state.error!!
        }
        state.checking -> {
            // 检查中大标题保持模块名不变，不再切成「正在检测更新」；
            // 进度反馈改由 COUI 按钮内的无限进度圈 / M3E 按钮内几何图形加载动画承接。
            headline = stringResource(R.string.module_name)
            versionBadge = currentVersion
            detail = stringResource(R.string.update_msg_checking)
        }
        state.downloading -> {
            headline = stringResource(R.string.update_hero_downloading)
            versionBadge = state.release?.version ?: currentVersion
            detail = stringResource(
                R.string.update_msg_downloading,
                (state.downloadFraction * 100).toInt(),
            )
        }
        state.file != null -> {
            headline = stringResource(R.string.update_hero_ready)
            versionBadge = state.release?.version ?: currentVersion
            detail = stringResource(R.string.update_msg_ready)
        }
        state.release != null -> {
            headline = stringResource(R.string.update_hero_available)
            versionBadge = state.release!!.version
            detail = state.release!!.notes.ifBlank {
                stringResource(R.string.update_msg_none)
            }
        }
        else -> {
            // v547：刚进入页面、尚未检测时不要展示「已是最新版本」这类结论性文案，
            // 大标题直接显示模块名；更新内容区显示当前版本 GitHub Release 说明。
            headline = stringResource(R.string.module_name)
            versionBadge = currentVersion
            // v548：说明区三态 —— 加载中留空（由扫光卡片占位），读取成功显示内容，
            // 无说明 / 网络失败统一显示失败文案。
            // v559：失败时把具体错误请求信息放到提示语（update_notes_failed）的第二行，
            // 没有异常详情（如空说明）时仍只显示单行提示语。
            detail = when (state.notesStatus) {
                NotesStatus.READY -> state.currentNotes
                NotesStatus.FAILED -> {
                    val hint = stringResource(R.string.update_notes_failed)
                    val reason = state.notesError
                    if (reason.isNullOrBlank()) hint else "$hint\n$reason"
                }
                NotesStatus.LOADING -> ""
            }
        }
    }

    // v565：手动点击「检测更新」时（state.checking）也请求扫光，卡片内容显示
    // 异步加载扫光并隐藏里面的文字；说明加载中（LOADING）同样请求扫光。
    // 下载 / 发现新版 / 错误态各有独立文案与进度条，不播放扫光。
    // 本页 controller 独立于 MainScreen 的启动自动检查，checking 恒指手动检测。
    val notesShimmerRequested = state.checking ||
        (state.notesStatus == NotesStatus.LOADING &&
            state.error == null && !state.downloading &&
            state.file == null && state.release == null)

    // v558：结果提前返回时不能把正在播放的扫光直接卸载。这里用 shimmerToken
    // 记录当前扫光轮次：首次进入 LOADING 立即起一轮；服务器返回结果后，只要
    // 亮带还没扫完（SWEEP_MS）就继续显示，扫完即隐藏扫光并淡入正文 —— 不再
    // 等待静止间隔 GAP_MS。若说明加载本身就慢于扫光，则扫光持续到结果返回，
    // 符合「加载中占位」语义。
    var shimmerToken by remember { mutableStateOf(if (notesShimmerRequested) 1 else 0) }
    var shimmerCycleDone by remember { mutableStateOf(false) }
    var lastShimmerRequested by remember { mutableStateOf(notesShimmerRequested) }

    LaunchedEffect(notesShimmerRequested) {
        if (notesShimmerRequested && !lastShimmerRequested) {
            shimmerToken += 1
            shimmerCycleDone = false
        }
        lastShimmerRequested = notesShimmerRequested
    }

    LaunchedEffect(shimmerToken) {
        if (shimmerToken == 0) return@LaunchedEffect
        // 结果返回后只需等扫光亮带本身跑完（SWEEP_MS），不再等静止间隔 GAP_MS。
        // 旧口径 PERIOD_MS = 扫光 + 等待，导致正文被多压 2000ms 才淡入。
        delay(CseShimmerClock.SWEEP_MS)
        shimmerCycleDone = true
    }

    val notesShimmerVisible =
        shimmerToken > 0 && (notesShimmerRequested || !shimmerCycleDone)
    val notesCardShape = RoundedCornerShape(20.dp)
    val notesCardModifier = if (notesShimmerVisible) {
        Modifier.cseShimmer(notesCardShape)
    } else {
        Modifier
    }

    // 正文可见 = 说明已结束加载 + 当前扫光轮次已完成（或从未启动扫光）。
    // 淡入仍走 500ms。
    val notesReveal = !notesShimmerRequested &&
        (shimmerToken == 0 || shimmerCycleDone)
    val notesAlpha by animateFloatAsState(
        targetValue = if (notesReveal) 1f else 0f,
        animationSpec = tween(durationMillis = 500),
        label = "update_notes_fade_in",
    )

    // ---- 底部按钮：文案、动作、强调色、下载进度随状态切换 ----
    val buttonText: String
    val buttonEnabled: Boolean
    val buttonAction: () -> Unit
    // v543：检查到新版本（可下载/可安装）时按钮切强调色；仅下载态显示色块进度条。
    val buttonAccent: Boolean
    val buttonProgress: Float?
    when {
        state.checking || state.downloading -> {
            buttonText = stringResource(R.string.update_btn_wait)
            buttonEnabled = false
            buttonAction = {}
            buttonAccent = false
            // 只有 downloading 才推进度；checking 阶段保持普通透明态。
            buttonProgress = if (state.downloading) state.downloadFraction else null
        }
        state.file != null -> {
            buttonText = stringResource(R.string.update_btn_install)
            buttonEnabled = true
            buttonAction = { requestInstall() }
            buttonAccent = true
            buttonProgress = null
        }
        state.release != null -> {
            // v544：发现新版本后只给一个「更新应用」按钮，点击后下载完成立即拉起安装，
            // 不再先下载再让用户点第二次「安装」（弹窗入口仍保持两步口径）。
            buttonText = stringResource(R.string.update_btn_update_app)
            buttonEnabled = true
            buttonAction = {
                controller.download { file -> requestInstall(file, debug = state.debug) }
            }
            buttonAccent = true
            buttonProgress = null
        }
        state.error != null -> {
            buttonText = stringResource(R.string.update_btn_retry)
            buttonEnabled = true
            buttonAction = { controller.check(manual = true, force = true) }
            buttonAccent = false
            buttonProgress = null
        }
        else -> {
            buttonText = stringResource(R.string.update_check)
            buttonEnabled = true
            buttonAction = { controller.check(manual = true, force = true) }
            buttonAccent = false
            buttonProgress = null
        }
    }

    BasePanelPage(
        title = stringResource(R.string.update_check),
        onBackClick = onBackClick,
        onRestartClick = onRestartClick,
        // v541/542：顶栏固定折叠态；重启 action 保持隐藏，v552 用「更多」承载自动检查开关。
        forceCollapsed = true,
        isRestartAvailable = false,
        contentFillHeight = true,
        // v551：检查更新页关闭顶栏玻璃条（模糊 + scrim），顶栏只留透明栏体。
        topBarGlassEnabled = false,
        // v550：背景装饰层复用关于页 —— COUI 走 OS3 官方混色流光（录制到 heroLogoBackdrop
        // 供标题采样），M3E 走 Pixel 向导双几何图形。两者都落在 LargeTitlePage 记录端、
        // 卡片之下，并被顶栏玻璃条采样模糊。
        backgroundContent = { scrollState ->
            if (isCoui) {
                Os3MixedBackground(
                    modifier = Modifier
                        .fillMaxSize()
                        .couiLayerBackdrop(heroLogoBackdrop),
                    isDark = isSystemInDarkTheme(),
                    dynamic = true,
                    // 顶栏固定折叠，本页不滚动，scrollState 恒 0 → 常显不淡出。
                    alpha = 1f,
                )
            } else {
                // 检查更新页不滚动，传 null 让双图形固定显示（不做视差/淡出）。
                M3eWizardFigures(Modifier.fillMaxSize(), scrollState = null)
            }
        },
        // v552：右上角「更多」改为「自动检查更新」开关（双主题带 checkbox）。
        isMoreAvailable = true,
        moreMenuContent = {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.update_auto_check)) },
                leadingIcon = {
                    // onCheckedChange=null：checkbox 只做状态展示，点击交给整条菜单项，
                    // 避免 checkbox 与 menu item 同时回调导致开关被切换两次。
                    Checkbox(checked = autoCheckUpdate, onCheckedChange = null)
                },
                onClick = { toggleAutoCheckUpdate() },
            )
        },
        moreMenuItems = listOf(
            io.github.suqi8.coui.kmp.basic.DropdownItem(
                text = stringResource(R.string.update_auto_check),
                selected = autoCheckUpdate,
                onClick = { toggleAutoCheckUpdate() },
            ),
        ),
    ) {
        // 页面占满剩余高度：上部弹性占位把内容推到视觉中心，底部按钮贴底。
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.weight(0.85f))

            // ---- ① 状态大标题 ----
            // v550：COUI 下与关于页完全同款的 Logo Blend —— 文字作为模糊层的 alpha
            // 遮罩（color 不透明即可，实际颜色由 couiLogoBlendColors 决定），采样
            // 录制了 OS3 流光背景的 heroLogoBackdrop，标题因此「可见且高饱和」。
            // 采样端与录制端是兄弟节点（背景在 backgroundContent、标题在 content），
            // 不会出现「一边录一边读同一层」的 RenderThread 崩溃。
            if (useCouiLogoBlend) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                    color = Color.Black, // DstIn 下仅作 alpha 遮罩
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .textureBlur(
                            backdrop = heroLogoBackdrop,
                            shape = RoundedCornerShape(0.dp),
                            blurRadius = CouiLogoBlurRadius,
                            noiseCoefficient = CouiLogoNoiseCoefficient,
                            colors = BlurDefaults.blurColors(
                                blendColors = couiLogoBlendColors(),
                            ),
                            contentBlendMode = ComposeBlendMode.DstIn,
                        ),
                )
            } else {
                ThemedUpdateText(
                    text = headline,
                    color = if (isCoui) COUITheme.colorScheme.labelPrimary
                            else MaterialTheme.colorScheme.onSurface,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ---- ② 版本胶囊 ----
            val badgeColor = if (isCoui) COUITheme.colorScheme.container8
                             else MaterialTheme.colorScheme.surfaceContainerHigh
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(badgeColor)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                ThemedUpdateText(
                    text = versionBadge,
                    color = if (isCoui) COUITheme.colorScheme.labelSecondary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // v544：M3E 专用变形加载条 —— 检测中不确定态、下载中确定态；
            // 放在「更新内容」上方，检测/下载时由它承接当前进度反馈。
            if (!isCoui && (state.checking || state.downloading)) {
                M3eMorphLoadingBar(
                    progress = if (state.downloading) state.downloadFraction else null,
                    modifier = Modifier.padding(horizontal = 28.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            // ---- ③ 更新内容 ----
            // v558：滚动容器上下边缘用 alpha 蒙版淡出文字，不再绘制页面底色色块。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.15f, fill = true)
                    .verticalScroll(rememberScrollState())
                    .fadeVerticalEdges(NotesEdgeFade)
                    .padding(horizontal = 28.dp),
            ) {
                // v551：文字列表上下各留一段 padding，避免首/末行被边缘渐变盖住。
                Spacer(modifier = Modifier.height(NotesEdgeFade))
                ThemedUpdateText(
                    text = stringResource(R.string.update_changelog),
                    color = if (isCoui) COUITheme.colorScheme.labelPrimary
                            else MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                // v543：GitHub Release 的 name 作为说明区副标题；正式检测与调试模拟
                // 共用同一条数据通路，正文 detail 仍取自 Release body。
                if (state.release != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ThemedUpdateText(
                        text = state.release!!.title,
                        color = if (isCoui) COUITheme.colorScheme.labelSecondary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                // v551：去掉外层 clip —— 文字列表不再被卡片圆角裁切；扫光的圆角裁切
                // 已下沉到 cseShimmer 内部，只裁亮带不裁文字。
                // 说明加载中时整卡播放扫光占位，高度撑到 96dp。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Transparent)
                        .then(notesCardModifier)
                        .heightIn(min = if (notesShimmerVisible) 96.dp else 0.dp),
                ) {
                    ThemedUpdateText(
                        text = detail,
                        color = if (isCoui) COUITheme.colorScheme.labelPrimary
                                else MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        lineHeight = 24.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(notesAlpha),
                    )
                }
                Spacer(modifier = Modifier.height(NotesEdgeFade))
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ---- ④ 底部主按钮（COUI 官方 Button + None 材质；M3E 配色恒定）----
            UpdateActionButton(
                text = buttonText,
                onClick = buttonAction,
                // v544：恢复 e533a23 那一版的左右边距（7826864 误删导致贴边）。
                modifier = Modifier.padding(horizontal = 28.dp),
                enabled = buttonEnabled,
                accent = buttonAccent,
                downloadProgress = buttonProgress,
                // v552：COUI 检查中用无限进度圈替换「请稍候」文字。
                checking = state.checking,
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/** 双主题文本：COUI 走 CouiText，M3E 走 Material3 Text。 */
@Composable
private fun ThemedUpdateText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
) {
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        CouiText(
            text = text,
            color = color,
            style = COUITheme.textStyles.bodyXL.copy(
                fontSize = fontSize,
                fontWeight = fontWeight,
                textAlign = textAlign ?: TextAlign.Start,
                lineHeight = lineHeight,
            ),
            modifier = modifier,
        )
    } else {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textAlign = textAlign,
            lineHeight = lineHeight,
            modifier = modifier,
        )
    }
}

/** v551：更新内容滚动容器上下边缘渐变遮罩的高度。 */
private val NotesEdgeFade: Dp = 20.dp

/**
 * v558：给滚动容器上下边缘做真正的 alpha 蒙版，专门淡出滚到边缘的文字。
 *
 * 先让内容进入离屏层，再在内容之后用 `DstIn` 画一条「源 alpha 渐变」：
 * 顶部源 alpha 0→1、底部 1→0，只改变本容器内容自身的透明度，不再绘制
 * 页面底色色块。这样在 OS3 流光 / M3E 几何图形这类复杂背景下也不会出现
 * 明显色块，文字到边缘自然淡出。
 *
 * 注意：遮罩跟随滚动容器本身（不随内容位移），所以首/末行文字另加
 * [NotesEdgeFade] 的 padding 避开它。
 */
private fun Modifier.fadeVerticalEdges(
    height: Dp,
): Modifier = this
    .graphicsLayer {
        // 隔离本节点内容，DstIn 只作用于更新说明容器，不擦掉页面背景。
        compositingStrategy = CompositingStrategy.Offscreen
    }
    .drawWithContent {
        drawContent()
        val fadePx = height.toPx()
        val h = size.height
        if (fadePx > 0f && h > 0f) {
            val band = fadePx.coerceAtMost(h / 2f)
            // 顶部：源 alpha 0→1，DstIn 后内容透明度 0→1。
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.White),
                    startY = 0f,
                    endY = band,
                ),
                topLeft = Offset(0f, 0f),
                size = Size(size.width, band),
                blendMode = ComposeBlendMode.DstIn,
            )
            // 底部：源 alpha 1→0，DstIn 后内容透明度 1→0。
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White, Color.Transparent),
                    startY = h - band,
                    endY = h,
                ),
                topLeft = Offset(0f, h - band),
                size = Size(size.width, band),
                blendMode = ComposeBlendMode.DstIn,
            )
        }
    }
