package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.XposedRepo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.Os3MixedBackground
import com.Nevkythera.ColorOSSplashScreenEvolution.util.RootManagerDetector
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.ButtonMaterial
import io.github.suqi8.coui.kmp.basic.FullPageStatement
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch

/**
 * v556：首次启动引导页（**强制 COUI 样式**，由 [MainActivity] 以
 * `AppTheme(forceCoui = true)` 包裹，无论用户选了 M3E 还是 COUI 主题这里都走 COUI）。
 *
 * 四页结构：
 *  1. 欢迎页：大标题 + 副标题 + 主按钮「开始设置 →」；
 *  2. 隐私/权限声明：COUI 官方 [FullPageStatement]，按钮「退出应用」/「同意并继续」；
 *  3. Root / LSPosed 权限索取：两项状态实时检测，「跳过」/「下一步」（下一步要求两项同时满足）；
 *  4. 设置完成：COUI 官方 [FullPageStatement] 口径，按钮「进入模块」。
 *
 * 装饰复用 COUI 现成的 [Os3MixedBackground]（官方 OS3 混色流光背景，关于页同源）。
 *
 * 引导必须走完（第 4 页点「进入模块」）才会写完成标记进入首页；第 2 页「退出应用」直接
 * finish Activity。第 3 页「跳过」允许在权限未就绪时继续，但仍需走完第 4 页才算完成。
 */
@Composable
fun StartupGuide(
    onFinished: () -> Unit,
    onExitApp: () -> Unit,
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()

    fun goto(page: Int) {
        scope.launch { pagerState.animateScrollToPage(page) }
    }

    Box(modifier = Modifier.fillMaxSize().background(COUITheme.colorScheme.background)) {
        // COUI 官方 OS3 混色流光背景（装饰复用，关于页同源）
        Os3MixedBackground(modifier = Modifier.fillMaxSize(), isDark = isDark, dynamic = true)

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            // 只允许按钮驱动翻页，禁止左右滑动跳过声明
            userScrollEnabled = false,
        ) { page ->
            when (page) {
                0 -> WelcomePage(onNext = { goto(1) })
                1 -> PrivacyPage(
                    onAgree = { goto(2) },
                    onExit = onExitApp,
                )
                2 -> PermissionPage(
                    onSkip = { goto(3) },
                    onNext = { goto(3) },
                )
                3 -> DonePage(onFinish = onFinished)
            }
        }

        // 顶部页码指示点（4 个）
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(4) { index ->
                Box(
                    modifier = Modifier
                        .size(if (pagerState.currentPage == index) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (pagerState.currentPage == index) {
                                COUITheme.colorScheme.primary
                            } else {
                                COUITheme.colorScheme.outline
                            }
                        )
                )
            }
        }
    }
}

/** 第 1 页：欢迎页。 */
@Composable
private fun WelcomePage(onNext: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.weight(1f))
        CouiText(
            text = androidx.compose.ui.res.stringResource(R.string.guide_welcome_title),
            style = COUITheme.textStyles.headlineL,
            fontWeight = FontWeight.Bold,
            color = COUITheme.colorScheme.labelPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        CouiText(
            text = androidx.compose.ui.res.stringResource(R.string.guide_welcome_subtitle),
            style = COUITheme.textStyles.bodyL,
            color = COUITheme.colorScheme.labelSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.weight(1f))
        PrimaryAction(
            text = androidx.compose.ui.res.stringResource(R.string.guide_welcome_start),
            onClick = onNext,
        )
        Spacer(modifier = Modifier.height(48.dp))
    }
}

/** 第 2 页：隐私/权限声明（COUI 官方 FullPageStatement）。 */
@Composable
private fun PrivacyPage(onAgree: () -> Unit, onExit: () -> Unit) {
    FullPageStatement(
        title = androidx.compose.ui.res.stringResource(R.string.guide_privacy_title),
        content = AnnotatedString(
            androidx.compose.ui.res.stringResource(R.string.guide_privacy_content)
        ),
        primaryButtonText = androidx.compose.ui.res.stringResource(R.string.guide_agree),
        onPrimaryButtonClick = onAgree,
        secondaryButtonText = androidx.compose.ui.res.stringResource(R.string.guide_exit),
        onSecondaryButtonClick = onExit,
    )
}

/** 第 3 页：Root / LSPosed 权限索取。 */
@Composable
private fun PermissionPage(onSkip: () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { XposedRepo.getInstance(context) }
    val permissionScope = rememberCoroutineScope()

    var rootOk by remember { mutableStateOf(false) }
    var lsposedOk by remember { mutableStateOf(repo.isActive) }

    suspend fun refreshRoot() {
        rootOk = RootManagerDetector.isRootAvailable()
    }

    LaunchedEffect(Unit) { refreshRoot() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        lsposedOk = repo.isActive
        permissionScope.launch { refreshRoot() }
    }
    DisposableEffect(repo) {
        repo.onActiveChanged = { active -> lsposedOk = active }
        onDispose { repo.onActiveChanged = null }
    }

    val allGranted = rootOk && lsposedOk

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(96.dp))
        CouiText(
            text = androidx.compose.ui.res.stringResource(R.string.guide_perm_title),
            style = COUITheme.textStyles.headlineM,
            fontWeight = FontWeight.Bold,
            color = COUITheme.colorScheme.labelPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        CouiText(
            text = androidx.compose.ui.res.stringResource(R.string.guide_perm_desc),
            style = COUITheme.textStyles.bodyM,
            color = COUITheme.colorScheme.labelSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(28.dp))

        PermissionRow(
            name = androidx.compose.ui.res.stringResource(R.string.guide_perm_root),
            desc = androidx.compose.ui.res.stringResource(R.string.guide_perm_root_desc),
            granted = rootOk,
        )
        Spacer(modifier = Modifier.height(12.dp))
        PermissionRow(
            name = androidx.compose.ui.res.stringResource(R.string.guide_perm_lsposed),
            desc = androidx.compose.ui.res.stringResource(R.string.guide_perm_lsposed_desc),
            granted = lsposedOk,
        )

        Spacer(modifier = Modifier.height(20.dp))
        CouiText(
            text = androidx.compose.ui.res.stringResource(R.string.guide_perm_hint),
            style = COUITheme.textStyles.bodyS,
            color = COUITheme.colorScheme.labelSecondary,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                SecondaryAction(
                    text = androidx.compose.ui.res.stringResource(R.string.guide_skip),
                    onClick = onSkip,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                PrimaryAction(
                    text = androidx.compose.ui.res.stringResource(R.string.guide_next),
                    onClick = onNext,
                    enabled = allGranted,
                )
            }
        }
        Spacer(modifier = Modifier.height(48.dp))
    }
}

/** 权限状态行：名称 + 说明 + 右侧「已就绪/未就绪」胶囊。 */
@Composable
private fun PermissionRow(name: String, desc: String, granted: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = COUITheme.colorScheme.surfaceContainerHighest,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            )
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            CouiText(
                text = name,
                style = COUITheme.textStyles.bodyXL,
                fontWeight = FontWeight.Medium,
                color = COUITheme.colorScheme.labelPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            CouiText(
                text = desc,
                style = COUITheme.textStyles.bodyS,
                color = COUITheme.colorScheme.labelSecondary,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        CouiText(
            text = androidx.compose.ui.res.stringResource(
                if (granted) R.string.guide_granted else R.string.guide_not_granted
            ),
            style = COUITheme.textStyles.bodyM,
            fontWeight = FontWeight.Medium,
            color = if (granted) COUITheme.colorScheme.primary else COUITheme.colorScheme.error,
        )
    }
}

/** 第 4 页：设置完成（COUI 官方 FullPageStatement 口径）。 */
@Composable
private fun DonePage(onFinish: () -> Unit) {
    FullPageStatement(
        title = androidx.compose.ui.res.stringResource(R.string.guide_done_title),
        content = AnnotatedString(
            androidx.compose.ui.res.stringResource(R.string.guide_done_content)
        ),
        primaryButtonText = androidx.compose.ui.res.stringResource(R.string.guide_enter),
        onPrimaryButtonClick = onFinish,
    )
}

/** COUI 主按钮（Primary 材质）。 */
@Composable
private fun PrimaryAction(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColorsPrimary(),
        material = ButtonMaterial.Primary,
    ) {
        CouiText(
            text = text,
            style = COUITheme.textStyles.buttonL,
            color = COUITheme.colorScheme.onPrimary,
        )
    }
}

/** COUI 次要按钮（无底色文字按钮）。 */
@Composable
private fun SecondaryAction(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        colors = ButtonDefaults.buttonColorsTransparent(
            color = Color.Transparent,
            disabledColor = Color.Transparent,
            contentColor = COUITheme.colorScheme.primary,
            disabledContentColor = COUITheme.colorScheme.primary,
        ),
        material = ButtonMaterial.None,
    ) {
        CouiText(
            text = text,
            style = COUITheme.textStyles.buttonL,
            color = COUITheme.colorScheme.primary,
        )
    }
}
