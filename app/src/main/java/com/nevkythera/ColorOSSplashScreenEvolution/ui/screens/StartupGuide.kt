package com.Nevkythera.ColorOSSplashScreenEvolution.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.XposedRepo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.Os3MixedBackground
import com.Nevkythera.ColorOSSplashScreenEvolution.util.RootManagerDetector
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * C17（ColorOS 17 激活流程）视觉口径取自 ONextBox：
 *   https://github.com/MiToverG422/ONextBox  (GPL-3.0)
 * 背景图 c17_guide_page_image_background.webp 与箭头 c17_arrow_next.xml 亦来自该项目。
 *
 * 装饰性组件来自 COUI 官方：Card / Checkbox / COUITheme(Light) / OS3 混色流光背景
 * （后者在 COUI 仓库 example/shared/lab/effect/OS3BgFrag.kt 有同源实现）。
 * 整体仍然强制 COUI：MainActivity 以 AppTheme(forceCoui = true) 包裹，这里再叠一层
 * 固定的浅色 ThemeController，与 ONextBox「激活页颜色不跟随 App 主题」一致。
 */

private val C17Ink = Color(0xFF17181A)
private val C17MutedInk = Color(0xFF62666C)
private val C17Blue = Color(0xFF2B76F6)
private val C17Green = Color(0xFF29A86B)
private val C17Red = Color(0xFFD94A4A)
private val C17CardWhite = Color.White.copy(alpha = 0.72f)

/**
 * 首次启动引导（强制 COUI / C17 浅色激活样式），四页：
 *  1. 欢迎页：打字机标题 + 形变箭头按钮；
 *  2. 隐私声明：COUI Card + Checkbox，按钮「同意并继续」/「退出应用」；
 *  3. Root / LSPosed 权限：状态卡片实时检测，「跳过」/「下一步」（需两项同时满足）；
 *  4. 完成页：旋转渐变环 + 打字机标题 + 固定箭头按钮。
 *
 * 必须走完第 4 页才写完成标记进入首页；第 2 页「退出应用」直接 finish。
 */
@Composable
fun StartupGuide(
    onFinished: () -> Unit,
    onExitApp: () -> Unit,
) {
    val controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.Light) }
    COUITheme(controller = controller) {
        var page by remember { mutableStateOf(0) }

        fun goto(target: Int) {
            page = target
        }

        Box(modifier = Modifier.fillMaxSize().background(Color.White)) {
            AnimatedContent(
                targetState = page,
                contentKey = { it },
                transitionSpec = { c17PageTransition() },
                label = "c17ActivationPage",
            ) { target ->
                Box(modifier = Modifier.fillMaxSize()) {
                    ActivationBackground()
                    when (target) {
                        0 -> WelcomePage(onNext = { goto(1) })
                        1 -> PrivacyPage(onAgree = { goto(2) }, onExit = onExitApp)
                        2 -> PermissionPage(onSkip = { goto(3) }, onNext = { goto(3) })
                        3 -> DonePage(onFinish = onFinished)
                    }
                }
            }
        }
    }
}

/** C17 通用背景：ONextBox 官方底图 + COUI OS3 流光做低透明度装饰。 */
@Composable
private fun ActivationBackground() {
    Image(
        painter = painterResource(R.drawable.c17_guide_page_image_background),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.fillMaxSize(),
    )
    Os3MixedBackground(
        modifier = Modifier.fillMaxSize(),
        isDark = false,
        dynamic = true,
        alpha = 0.22f,
    )
}

private fun AnimatedContentTransitionScope<Int>.c17PageTransition(): ContentTransform {
    val easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
    val forward = targetState > initialState
    val spec = tween<IntOffset>(durationMillis = 350, easing = easing)
    val enter = slideInHorizontally(
        animationSpec = spec,
        initialOffsetX = { width -> if (forward) width else -(width * 0.3f).toInt() },
    ) + scaleIn(tween<Float>(350, easing = easing), initialScale = 0.92f)
    val exit = slideOutHorizontally(
        animationSpec = spec,
        targetOffsetX = { width -> if (forward) -(width * 0.3f).toInt() else width },
    ) + scaleOut(tween<Float>(350, easing = easing), targetScale = 0.92f)
    return enter togetherWith exit
}

/* --------------------------------------------------------------------------- */
/* 第 1 页：欢迎                                                                */
/* --------------------------------------------------------------------------- */

@Composable
private fun WelcomePage(onNext: () -> Unit) {
    val title = stringResource(R.string.guide_welcome_title)
    val subtitle = stringResource(R.string.guide_welcome_subtitle)
    val typedTitle by rememberTypedText(title, startDelay = 220L, perChar = 58L)
    var subtitleVisible by remember { mutableStateOf(false) }

    LaunchedEffect(title) {
        delay(220L + title.length * 58L + 180L)
        subtitleVisible = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(116.dp))
            ActivationMark(
                modifier = Modifier.size(148.dp),
                showLogo = false,
            )
            Spacer(modifier = Modifier.height(36.dp))
            Text(
                text = typedTitle,
                color = C17Ink,
                fontSize = 30.sp,
                lineHeight = 39.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            androidx.compose.animation.AnimatedVisibility(visible = subtitleVisible) {
                Text(
                    text = subtitle,
                    color = C17MutedInk,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
        }
        C17MorphArrowButton(
            contentDescription = stringResource(R.string.guide_welcome_start),
            onClick = onNext,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun rememberTypedText(
    text: String,
    startDelay: Long,
    perChar: Long,
): androidx.compose.runtime.State<String> {
    val shown = remember(text) { mutableStateOf("") }
    LaunchedEffect(text) {
        shown.value = ""
        delay(startDelay)
        for (index in text.indices) {
            shown.value = text.take(index + 1)
            delay(perChar)
        }
    }
    return shown
}

/* --------------------------------------------------------------------------- */
/* 第 2 页：隐私声明                                                            */
/* --------------------------------------------------------------------------- */

@Composable
private fun PrivacyPage(onAgree: () -> Unit, onExit: () -> Unit) {
    var accepted by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        C17BackButton(label = stringResource(R.string.guide_exit), onClick = onExit)
        Spacer(modifier = Modifier.height(24.dp))
        PageHeading(
            title = stringResource(R.string.guide_privacy_title),
            summary = stringResource(R.string.guide_privacy_hint),
        )
        Spacer(modifier = Modifier.height(18.dp))
        Card(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            cornerRadius = 24.dp,
            insideMargin = PaddingValues(20.dp),
            colors = CardDefaults.defaultColors(
                color = C17CardWhite,
                contentColor = C17Ink,
                pressedColor = Color.White.copy(alpha = 0.62f),
            ),
        ) {
            Text(
                text = stringResource(R.string.guide_privacy_content),
                color = C17Ink,
                fontSize = 14.sp,
                lineHeight = 23.sp,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(C17CardWhite)
                .clickable { accepted = !accepted }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(state = ToggleableState(accepted), onClick = { accepted = !accepted })
            Text(
                text = stringResource(R.string.guide_agreement_accept),
                color = C17Ink,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f).padding(start = 9.dp),
            )
        }
        C17CapsuleButton(
            label = stringResource(R.string.guide_agree),
            enabled = accepted,
            onClick = onAgree,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 8.dp),
        )
    }
}

/* --------------------------------------------------------------------------- */
/* 第 3 页：权限                                                                */
/* --------------------------------------------------------------------------- */

@Composable
private fun PermissionPage(onSkip: () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { XposedRepo.getInstance(context) }
    val scope = rememberCoroutineScope()

    var rootOk by remember { mutableStateOf(false) }
    var lsposedOk by remember { mutableStateOf(repo.isActive) }

    suspend fun refreshRoot() {
        rootOk = RootManagerDetector.isRootAvailable()
    }

    LaunchedEffect(Unit) { refreshRoot() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        lsposedOk = repo.isActive
        scope.launch { refreshRoot() }
    }
    DisposableEffect(repo) {
        repo.onActiveChanged = { active -> lsposedOk = active }
        onDispose { repo.onActiveChanged = null }
    }

    val allGranted = rootOk && lsposedOk

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 26.dp, vertical = 22.dp),
    ) {
        C17BackButton(label = stringResource(R.string.guide_skip), onClick = onSkip)
        Spacer(modifier = Modifier.height(34.dp))
        PageHeading(
            title = stringResource(R.string.guide_perm_title),
            summary = stringResource(R.string.guide_perm_desc),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 42.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    C17StatusCard(
                        title = stringResource(R.string.guide_perm_root),
                        ready = rootOk,
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    C17StatusCard(
                        title = stringResource(R.string.guide_perm_lsposed),
                        ready = lsposedOk,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            C17DetailCard(
                title = stringResource(if (allGranted) R.string.guide_granted else R.string.guide_not_granted),
                detail = stringResource(R.string.guide_perm_hint),
                color = if (allGranted) C17Green else C17Blue,
                loading = false,
            )
        }
        C17CapsuleButton(
            label = stringResource(R.string.guide_next),
            enabled = allGranted,
            onClick = onNext,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 72.dp),
        )
    }
}

@Composable
private fun C17StatusCard(title: String, ready: Boolean) {
    val indicator by animateColorAsState(
        targetValue = if (ready) C17Green else Color(0xFFAAAEB4),
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "c17RuntimeIndicator",
    )
    Column(
        modifier = Modifier
            .height(90.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(C17CardWhite)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(9.dp).clip(CircleShape).background(indicator),
            )
            Text(
                text = title,
                color = C17Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Spacer(modifier = Modifier.height(9.dp))
        AnimatedContent(
            targetState = ready,
            transitionSpec = {
                (fadeIn(tween(240, delayMillis = 60)) +
                    slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 3 })
                    .togetherWith(
                        fadeOut(tween(140)) +
                            slideOutVertically(tween(180)) { -it / 4 },
                    )
            },
            contentKey = { it },
            label = "c17RuntimeStatus",
        ) { target ->
            Text(
                text = stringResource(if (target) R.string.guide_granted else R.string.guide_not_granted),
                color = C17MutedInk,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun C17DetailCard(title: String, detail: String, color: Color, loading: Boolean) {
    val accent by animateColorAsState(
        targetValue = color,
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "c17DetailAccent",
    )
    val pulseTransition = rememberInfiniteTransition(label = "c17DetailLoading")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween<Float>(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "c17DetailPulse",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(C17CardWhite)
            .drawBehind {
                val progress = if (loading) pulse else 0f
                drawCircle(
                    color = accent.copy(alpha = 0.14f + progress * 0.07f),
                    radius = (78.dp + 8.dp * progress).toPx(),
                    center = Offset(size.width, 0f),
                )
            }
            .padding(20.dp),
    ) {
        Text(
            text = title,
            color = C17Ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = detail,
            color = C17MutedInk,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

/* --------------------------------------------------------------------------- */
/* 第 4 页：完成                                                                */
/* --------------------------------------------------------------------------- */

@Composable
private fun DonePage(onFinish: () -> Unit) {
    val title = stringResource(R.string.guide_done_title)
    val typedTitle by rememberTypedText(title, startDelay = 420L, perChar = 95L)
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(178.dp))
            ActivationMark(modifier = Modifier.size(196.dp))
            Spacer(modifier = Modifier.height(56.dp))
            Text(
                text = typedTitle,
                color = C17Ink,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
        }
        C17FixedArrowButton(
            contentDescription = stringResource(R.string.guide_enter),
            onClick = onFinish,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/** C17 旋转渐变环：中心留白放模块标识，来自激活页的装饰写法。 */
@Composable
private fun ActivationMark(modifier: Modifier = Modifier, showLogo: Boolean = true) {
    val rotation by rememberInfiniteTransition(label = "c17ActivationMark").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween<Float>(9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "c17ActivationMarkRotation",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotation },
        ) {
            val stroke = size.minDimension * 0.055f
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(
                        Color(0xFF6FA8FF),
                        Color(0xFF8D77FF),
                        Color(0xFFFF8EA8),
                        Color(0xFFFFB56D),
                        Color(0xFF6FA8FF),
                    ),
                ),
                startAngle = 18f,
                sweepAngle = 304f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        if (showLogo) {
            Box(
                modifier = Modifier
                    .fillMaxSize(0.78f)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "CSE",
                    color = C17Ink,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/* --------------------------------------------------------------------------- */
/* C17 通用零件                                                                 */
/* --------------------------------------------------------------------------- */

@Composable
private fun PageHeading(title: String, summary: String) {
    Column {
        Text(
            text = title,
            color = C17Ink,
            fontSize = 32.sp,
            lineHeight = 39.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(9.dp))
        Text(
            text = summary,
            color = C17MutedInk,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun C17BackButton(label: String, onClick: () -> Unit) {
    Text(
        text = "‹  $label",
        color = C17Ink,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/** 220×44 胶囊按钮（禁用态淡灰），C17 声明/权限页统一主按钮。 */
@Composable
private fun C17CapsuleButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressScale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val background by animateColorAsState(
        targetValue = if (enabled) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.04f),
        animationSpec = tween(220),
        label = "c17CapsuleBackground",
    )
    Box(
        modifier = modifier
            .width(220.dp)
            .height(44.dp)
            .graphicsLayer { scaleX = pressScale.value; scaleY = pressScale.value }
            .clip(CircleShape)
            .background(background)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            val press = launch {
                                pressScale.animateTo(
                                    0.93f,
                                    tween(200, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                                )
                            }
                            val released = tryAwaitRelease()
                            press.cancel()
                            if (released) onClick()
                            pressScale.animateTo(
                                1f,
                                tween(340, easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)),
                            )
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) C17Ink else C17MutedInk,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/** 欢迎页从 255 圆收缩到 160×80 胶囊的形变箭头按钮。 */
@Composable
private fun C17MorphArrowButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val morph = remember { Animatable(0f) }
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        morph.animateTo(1f, tween(900, easing = LinearEasing))
    }

    val progress = morph.value
    val phase1 = c17SmoothStep((progress / (1f / 3f)).coerceIn(0f, 1f))
    val phase2 = c17SmoothStep(((progress - 1f / 3f) / (1f / 3f)).coerceIn(0f, 1f))
    val phase3Linear = ((progress - 2f / 3f) / (1f / 3f)).coerceIn(0f, 1f)
    val phase3 = CubicBezierEasing(0.25f, 0f, 0.15f, 1f).transform(phase3Linear)
    val width = when {
        progress <= 1f / 3f -> 255f
        progress <= 2f / 3f -> 255f + (200f - 255f) * phase2
        else -> 200f + (160f - 200f) * phase3
    }
    val height = when {
        progress <= 1f / 3f -> 255f
        progress <= 2f / 3f -> 255f + (95f - 255f) * phase2
        else -> 95f + (80f - 95f) * phase3
    }
    val translationY = when {
        progress <= 1f / 3f -> 255f + (206.55f - 255f) * phase1
        progress <= 2f / 3f -> 206.55f * (1f - phase2)
        else -> 0f
    }
    val bottomMargin = if (progress <= 2f / 3f) 0f else 120f * phase3
    val ready = progress >= 0.999f

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (translationY - bottomMargin).dp)
                .width(width.dp)
                .height(height.dp)
                .graphicsLayer(scaleX = pressScale.value, scaleY = pressScale.value)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.0784f))
                .pointerInput(ready) {
                    if (!ready) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            coroutineScope {
                                val press = launch {
                                    pressScale.animateTo(
                                        0.93f,
                                        tween(200, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                                    )
                                }
                                val released = tryAwaitRelease()
                                press.cancel()
                                if (released) onClick()
                                pressScale.animateTo(
                                    1f,
                                    tween(340, easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)),
                                )
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.c17_arrow_next),
                contentDescription = contentDescription,
                modifier = Modifier.size(32.dp).graphicsLayer(alpha = phase3),
            )
        }
    }
}

/** 完成页固定 160×80 箭头按钮。 */
@Composable
private fun C17FixedArrowButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressScale = remember { Animatable(1f) }
    Box(
        modifier = modifier
            .offset(y = (-120).dp)
            .width(160.dp)
            .height(80.dp)
            .graphicsLayer(scaleX = pressScale.value, scaleY = pressScale.value)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.0784f))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            val press = launch {
                                pressScale.animateTo(
                                    0.93f,
                                    tween(200, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                                )
                            }
                            val released = tryAwaitRelease()
                            press.cancel()
                            if (released) onClick()
                            pressScale.animateTo(
                                1f,
                                tween(340, easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)),
                            )
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.c17_arrow_next),
            contentDescription = contentDescription,
            modifier = Modifier.size(32.dp),
        )
    }
}

private fun c17SmoothStep(value: Float): Float {
    val clamped = value.coerceIn(0f, 1f)
    return clamped * clamped * (3f - 2f * clamped)
}
