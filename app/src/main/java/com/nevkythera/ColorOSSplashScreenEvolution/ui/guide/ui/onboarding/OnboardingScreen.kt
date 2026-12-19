@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding

import androidx.compose.runtime.setValue

import androidx.compose.runtime.getValue

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import android.widget.Toast
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.lsp.LspStatus
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.lsp.LsposedScopeRequester
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.ONextBoxLogo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppLocale
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppLogStore
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppUiTokens
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.ColorOsPopupMiniatureMaterial
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.ColorOsPopupPreviewShape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppThemeMode
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.ConfigBackup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.RootAccessInfo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.RootAccessState
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.isMonet
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.queryRootAccess
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.readCachedRootAccessInfo
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.lspStatusText
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common.LspMissingScopesNotice
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding.OnboardingPreferences.Agreement
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding.OnboardingPreferences.DraftStep
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.onboarding.OnboardingPreferences.CompletionResult
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.settings.AppUpdatePreferences
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.platform.findActivity
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.settings.SettingsDivider
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.settings.SettingsTokens
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.SegmentedColumn
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.ThemeColorPreset
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.rememberSystemMonetColorScheme
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.BootregMatteVideoSandwich
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.BootregVideoPlayer
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.BootregVideoScaleMode
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget.CseConfettiOverlay
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.ButtonMaterial
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.RadioButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.ExpandMore
import io.github.suqi8.coui.kmp.effect.couiPressScale
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * — 引导页配色统一从 COUI 官方 [COUITheme.colorScheme] 读取（视觉层官方化）。
 * 引导页固定 ColorSchemeMode.Light 且背景是浅色图，官方 token 的深色文字能正确呈现。
 * 各函数保留原名，调用点零改动，核心功能与流程完全不受影响。
 */
@Composable
private fun ActivationInk(): Color = COUITheme.colorScheme.labelPrimary

@Composable
private fun ActivationMutedInk(): Color = COUITheme.colorScheme.labelSecondary

@Composable
private fun ActivationBlue(): Color = COUITheme.colorScheme.blue

@Composable
private fun ActivationGreen(): Color = COUITheme.colorScheme.green

@Composable
private fun ActivationRed(): Color = COUITheme.colorScheme.red

private val ActivationSurface = Color.White.copy(alpha = 0.76f)
private val ActivationSurfacePressed = Color.White.copy(alpha = 0.93f)
private val ActivationSurfaceSelected = Color(0xFFE8F1FF)
private val ActivationSurfaceDisabled = Color.White.copy(alpha = 0.44f)
private val ActivationCapsuleSurface = Color.Black.copy(alpha = 0.0784f)
private val ActivationCapsuleSurfaceDisabled = Color.Black.copy(alpha = 0.04f)

/**
 * C17 引导页控件交互状态。
 *
 * 形变与高光全部交给 COUI 官方实现，这里只保留 pressed 状态来源
 * （由官方 `clickable` 的 `interactionSource` 驱动），不自绘 scale / drag / spring。
 */
private class GuideInteractionState(
    val interactionSource: MutableInteractionSource,
)

@Composable
private fun rememberGuideInteractionState(): GuideInteractionState = remember {
    GuideInteractionState(interactionSource = MutableInteractionSource())
}

/**
 * C17 引导页自绘控件的统一交互层（官方默认参数）。
 *
 * 严格对齐 ONextBox / COUI 17 官方控件手感：
 * - **形变**：[couiPressScale] 是 COUI 官方区域按压形变，target / spring 全部由
 *   `pressFractionSpring` 按控件自身 dp 尺寸与宽高比计算（官方默认参数）；
 * - **高光**：官方 `clickable` 携带的 `LocalIndication` 高光波纹（由 COUITheme 提供）；
 * - **点击**：官方 `clickable`（interactionSource 驱动按压态），禁用态不响应。
 *
 * 形变幅度完全交给 COUI 官方公式，不暴露自绘 scale / drag / spring 参数，
 * 避免自定义参数导致的异常手感。
 */
@Composable
private fun Modifier.guideInteractive(
    state: GuideInteractionState,
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
): Modifier {
    val pressed by state.interactionSource.collectIsPressedAsState()
    return this
        // COUI 官方区域按压形变（默认参数：按控件尺寸/宽高比计算 target 与 spring）。
        .couiPressScale(pressed = pressed && enabled, enabled = enabled)
        // 官方点击 + COUI 官方高光波纹（LocalIndication，由 COUITheme 提供）。
        .clickable(
            interactionSource = state.interactionSource,
            indication = LocalIndication.current,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick,
        )
}

@Composable
private fun guideSurfaceColor(
    state: GuideInteractionState,
    selected: Boolean = false,
    enabled: Boolean = true,
    base: Color = ActivationSurface,
    pressed: Color = ActivationSurfacePressed,
    selectedBase: Color = ActivationSurfaceSelected,
    disabled: Color = ActivationSurfaceDisabled,
): Color {
    // 颜色过渡改由官方 Card 按压语义驱动：读取官方 interactionSource 的 pressed 态。
    val isPressed by state.interactionSource.collectIsPressedAsState()
    val pressColor = if (isPressed && enabled) pressed else if (selected) selectedBase else base
    val target = if (enabled) pressColor else disabled
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = 1f, stiffness = 438.65f),
        label = "guideInteractiveSurface",
    )
    return animated
}

private data class AgreementUi(
    val agreement: Agreement,
    @StringRes val title: Int,
    @StringRes val checkText: Int,
    @StringRes val summary: Int,
)

private data class ActivationPage(
    val step: DraftStep,
)

private sealed interface MigrationImportState {
    data object Idle : MigrationImportState
    data object Importing : MigrationImportState
    data object Imported : MigrationImportState
    data class Failed(val detail: String) : MigrationImportState
}

private val agreementRows = listOf(
    AgreementUi(
        Agreement.TermsAndRisk,
        R.string.onboarding_agreement_terms_title,
        R.string.onboarding_agreement_terms_check,
        R.string.onboarding_agreement_terms_summary,
    ),
    AgreementUi(
        Agreement.Privacy,
        R.string.onboarding_agreement_privacy_title,
        R.string.onboarding_agreement_privacy_check,
        R.string.onboarding_agreement_privacy_summary,
    ),
    AgreementUi(
        Agreement.PrivilegedAccess,
        R.string.onboarding_agreement_privileged_title,
        R.string.onboarding_agreement_privileged_check,
        R.string.onboarding_agreement_privileged_summary,
    ),
    AgreementUi(
        Agreement.OpenSourceLicenses,
        R.string.onboarding_agreement_licenses_title,
        R.string.onboarding_agreement_licenses_check,
        R.string.onboarding_agreement_licenses_summary,
    ),
)

private fun android.content.Context.readAgreementText(agreement: Agreement): String =
    resources.openRawResource(agreement.localizedTextResource)
        .bufferedReader(Charsets.UTF_8)
        .use { reader -> reader.readText().trim() }

/**
 * Versioned first-run activation flow. It intentionally sits above the app navigation host so the
 * home screen and privileged probes cannot be composed before the agreements are accepted.
 */
@Composable
fun OnboardingScreen(
    appLanguageTag: String,
    onAppLanguageChange: (String) -> Unit,
    appUiStyle: AppUiStyle,
    onAppUiStyleChange: (AppUiStyle) -> Unit,
    appThemeMode: AppThemeMode,
    onAppThemeModeChange: (AppThemeMode) -> Unit,
    themeColorPreset: Int,
    onThemeColorPresetChange: (Int) -> Unit,
    onDestinationPreparationRequested: () -> Unit,
    onActivationCommitted: (rootGranted: Boolean) -> Unit,
    onExitFinished: () -> Unit,
) {
    val context = LocalContext.current
    // 协议正文与所有引导文案都跟随引导页选择的语言，不依赖 Activity 是否立刻重建。
    val localizedContext = remember(context, appLanguageTag) {
        AppLocale.wrapContext(context, appLanguageTag)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val initialSnapshot = remember(context) { OnboardingPreferences.read(context) }
    var step by remember { mutableStateOf(initialSnapshot.draftStep) }
    // 步骤是会话状态：进程重启后 initialSnapshot.draftStep 恒为 Welcome，
    // 这里也用 remember（不是 rememberSaveable），避免系统保存的旧标记跳过开场动画。
    var welcomeIntroFinished by remember { mutableStateOf(false) }
    val agreementState = remember {
        mutableStateMapOf<Agreement, Boolean>().also { state ->
            Agreement.entries.forEach { agreement ->
                state[agreement] = agreement in initialSnapshot.acceptedAgreements
            }
        }
    }
    var rootInfo by remember(context) {
        mutableStateOf(readCachedRootAccessInfo(context) ?: RootAccessInfo(RootAccessState.NotGranted))
    }
    var rootVerifiedThisRun by remember { mutableStateOf(false) }
    val lspSnapshot by LsposedScopeRequester.states.collectAsState()
    var lspChecking by remember { mutableStateOf(false) }
    var lspRefreshPending by remember { mutableStateOf(false) }
    var lspRefreshFailed by remember { mutableStateOf(false) }
    var completionVerified by remember { mutableStateOf(false) }
    var lspOpenFailed by remember { mutableStateOf(false) }
    var stateErrorMessage by remember { mutableStateOf<Int?>(null) }
    var isExiting by remember { mutableStateOf(false) }
    var pageTransitioning by remember { mutableStateOf(false) }
    var stateWriteInProgress by remember { mutableStateOf(false) }
    var completeButtonBoundsInRoot by remember {
        mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    }
    val exitProgress = remember { Animatable(0f) }
    val activePage = ActivationPage(step)
    val pageTransition = updateTransition(activePage, label = "c17ActivationPageState")

    LaunchedEffect(pageTransition.currentState, pageTransition.targetState, pageTransition.isRunning, activePage) {
        if (!pageTransition.isRunning && pageTransition.currentState == activePage &&
            pageTransition.targetState == activePage) pageTransitioning = false
    }

    fun acceptsPageAction(page: ActivationPage): Boolean = !stateWriteInProgress && OnboardingNavigationRules.acceptsAction(
        page.step, step, pageTransitioning, isExiting,
    )

    fun pageAction(page: ActivationPage, action: () -> Unit): () -> Unit = {
        if (acceptsPageAction(page)) action()
    }

    fun reportStateWriteFailure() {
        stateErrorMessage = R.string.onboarding_save_failed
        AppLogStore.w("Activation", "Draft state write failed at ${step.persistedValue}")
        if (step != DraftStep.Agreements && step != DraftStep.Complete) {
            Toast.makeText(context, R.string.onboarding_save_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun navigateTo(newStep: DraftStep, errorMessage: Int? = null) {
        if (stateWriteInProgress) return
        // Guard repeated clicks synchronously; keep the atomic disk confirmation off Main.
        stateWriteInProgress = true
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    OnboardingPreferences.saveDraftStep(context, newStep)
                }
                if (!saved) {
                    reportStateWriteFailure()
                    return@launch
                }
                if (step != newStep) {
                    pageTransitioning = true
                }
                completionVerified = false
                step = newStep
                stateErrorMessage = errorMessage
            } finally {
                stateWriteInProgress = false
            }
        }
    }

    fun returnToMissingAgreement(reason: CompletionResult) {
        val snapshot = OnboardingPreferences.read(context)
        Agreement.entries.forEach { agreementState[it] = it in snapshot.acceptedAgreements }
        AppLogStore.w("Activation", "Completion blocked: $reason; accepted agreements=${snapshot.acceptedAgreements.size}")
        navigateTo(DraftStep.Agreements, R.string.onboarding_agreements_required)
    }

    fun requireCurrentAgreements(): Boolean = when (val reason = OnboardingPreferences.completionBlockReason(context)) {
        null -> true
        CompletionResult.AgreementsRequired, CompletionResult.PolicyChanged -> {
            returnToMissingAgreement(reason)
            false
        }
        else -> {
            stateErrorMessage = R.string.onboarding_save_failed
            AppLogStore.w("Activation", "Completion validation failed: $reason")
            false
        }
    }

    fun moveTo(newStep: DraftStep) {
        if (newStep in setOf(DraftStep.RootAccess, DraftStep.Lsposed, DraftStep.Complete) &&
            !requireCurrentAgreements()) return
        navigateTo(newStep)
    }

    fun refreshLsp() {
        if (lspChecking) {
            lspRefreshPending = true
            return
        }
        lspChecking = true
        lspRefreshFailed = false
        completionVerified = false
        scope.launch {
            try {
                val refreshed = withContext(Dispatchers.IO) {
                    LsposedScopeRequester.refreshSnapshot(context)
                }
                if (step == DraftStep.Complete && !isExiting) {
                    if (refreshed.canContinue) {
                        completionVerified = true
                    } else {
                        moveTo(DraftStep.Lsposed)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                lspRefreshFailed = true
                if (step == DraftStep.Complete && !isExiting) moveTo(DraftStep.Lsposed)
            } finally {
                lspChecking = false
                if (isActive && lspRefreshPending) {
                    lspRefreshPending = false
                    if (step == DraftStep.Lsposed || step == DraftStep.Complete) refreshLsp()
                }
            }
        }
    }

    BackHandler(enabled = isExiting || step != DraftStep.Welcome) {
        if (!isExiting && !pageTransitioning && !stateWriteInProgress) {
            when (step) {
                DraftStep.Welcome -> Unit
                DraftStep.Language -> moveTo(DraftStep.Welcome)
                DraftStep.Appearance -> moveTo(DraftStep.Language)
                DraftStep.Migration -> moveTo(DraftStep.Appearance)
                DraftStep.Agreements -> moveTo(DraftStep.Migration)
                DraftStep.RootAccess -> moveTo(DraftStep.Agreements)
                DraftStep.Lsposed -> moveTo(DraftStep.RootAccess)
                DraftStep.Complete -> moveTo(DraftStep.Lsposed)
            }
        }
    }

    LaunchedEffect(context, step) {
        if (step == DraftStep.Lsposed && requireCurrentAgreements()) refreshLsp()
        if (step == DraftStep.Complete && requireCurrentAgreements()) {
            onDestinationPreparationRequested()
            refreshLsp()
        }
    }
    DisposableEffect(lifecycleOwner, step) {
        var skipCurrentResume = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                (step == DraftStep.Lsposed || step == DraftStep.Complete)) {
                if (skipCurrentResume) skipCurrentResume = false
                else refreshLsp()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(step, lspSnapshot.moduleState, lspSnapshot.status, lspSnapshot.isRefreshing) {
        if (step == DraftStep.Complete && completionVerified && !isExiting && !lspChecking &&
            !lspSnapshot.isRefreshing &&
            lspSnapshot.status != LspStatus.CHECKING &&
            !lspSnapshot.canContinue) {
            moveTo(DraftStep.Lsposed)
        }
    }

    // LocalContext is deliberately re-localized in OnboardingActivity without recreating it.
    // The View still owns the real Activity context used for window/inset operations.
    val activity = LocalView.current.context.findActivity()
    DisposableEffect(activity) {
        activity?.window?.let { window ->
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            activity?.window?.let { window ->
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    val controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.Light) }
    CompositionLocalProvider(LocalContext provides localizedContext) {
        COUITheme(controller = controller) {
            Box(
            modifier = Modifier
                .fillMaxSize()
                // C17 draws the final hollow path with PorterDuff.SRC over the already-rendered
                // page. The offscreen layer is essential: a sibling Canvas using normal SrcOver
                // can only paint white and cannot replace completed page pixels with transparency.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (!isExiting) return@drawWithContent

                    val progress = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
                        .transform(exitProgress.value.coerceIn(0f, 1f))
                    val bounds = completeButtonBoundsInRoot
                    val startHalfWidth = bounds?.width?.div(2f) ?: 80.dp.toPx()
                    val startHalfHeight = bounds?.height?.div(2f) ?: 40.dp.toPx()
                    val startCenterX = bounds?.center?.x ?: size.width / 2f
                    val startCenterY = bounds?.center?.y ?: size.height - 160.dp.toPx()
                    val targetCenterY = size.height / 2f
                    val targetRadius = kotlin.math.sqrt(
                        (startCenterX * startCenterX) +
                            (targetCenterY * targetCenterY),
                    )
                    val halfWidth = startHalfWidth +
                        (targetRadius - startHalfWidth) * progress
                    var halfHeight = startHalfHeight +
                        (targetRadius - startHalfHeight) * progress
                    if (halfWidth > halfHeight) halfHeight *= 1f + progress
                    if (halfHeight > halfWidth) halfHeight = halfWidth
                    val centerY = startCenterY -
                        (startCenterY - targetCenterY) * progress
                    val sourceAlpha = (1f - 1.5f * progress).coerceIn(0f, 1f)

                    drawRoundRect(
                        color = if (sourceAlpha > 0f) {
                            Color.White.copy(alpha = sourceAlpha)
                        } else {
                            Color.Transparent
                        },
                        topLeft = Offset(startCenterX - halfWidth, centerY - halfHeight),
                        size = Size(halfWidth * 2f, halfHeight * 2f),
                        cornerRadius = CornerRadius(halfWidth, halfWidth),
                        blendMode = if (sourceAlpha > 0f) BlendMode.Src else BlendMode.Clear,
                    )
                },
        ) {
            ActivationBackground()
            pageTransition.AnimatedContent(
                transitionSpec = { c17ActivationPageTransition() },
                contentKey = { page -> page },
            ) { page ->
                Box(modifier = Modifier.fillMaxSize()) {
                    // BootReg moves two opaque Activity/page surfaces in parallel. Keeping the
                    // background only below AnimatedContent makes the incoming page transparent,
                    // which lets the outgoing video, title and button bleed through it.
                    ActivationBackground()
                    when (page.step) {
                        DraftStep.Welcome -> if (welcomeIntroFinished) {
                            WelcomeGuidePage(
                                active = step == DraftStep.Welcome && !stateWriteInProgress,
                                onNext = pageAction(page) { moveTo(DraftStep.Language) },
                            )
                        } else {
                            WelcomeIntro { welcomeIntroFinished = true }
                        }
                        DraftStep.Language -> LanguagePage(
                            selectedLanguageTag = appLanguageTag,
                            onLanguageSelected = onAppLanguageChange,
                            onNext = pageAction(page) { moveTo(DraftStep.Appearance) },
                            onBack = pageAction(page) { moveTo(DraftStep.Welcome) },
                        )
                        DraftStep.Appearance -> AppearancePage(
                            selectedUiStyle = appUiStyle,
                            onUiStyleSelected = onAppUiStyleChange,
                            selectedThemeMode = appThemeMode,
                            onThemeModeSelected = onAppThemeModeChange,
                            themeColorPreset = themeColorPreset,
                            onThemeColorPresetChange = onThemeColorPresetChange,
                            onNext = pageAction(page) { moveTo(DraftStep.Migration) },
                            onBack = pageAction(page) { moveTo(DraftStep.Language) },
                        )
                        DraftStep.Migration -> MigrationPage(
                            onNext = pageAction(page) { moveTo(DraftStep.Agreements) },
                            onBack = pageAction(page) { moveTo(DraftStep.Appearance) },
                        )
                        DraftStep.Agreements -> UnifiedAgreementsPage(
                            accepted = Agreement.entries.all { agreementState[it] == true },
                            errorMessage = stateErrorMessage,
                            onAgreementChanged = { accepted ->
                                if (acceptsPageAction(page)) {
                                    stateWriteInProgress = true
                                    scope.launch {
                                        try {
                                            val saved = withContext(Dispatchers.IO) {
                                                OnboardingPreferences.setAllAgreementsAccepted(context, accepted)
                                            }
                                            if (saved) {
                                                Agreement.entries.forEach { agreementState[it] = accepted }
                                                stateErrorMessage = null
                                            } else {
                                                reportStateWriteFailure()
                                            }
                                        } finally {
                                            stateWriteInProgress = false
                                        }
                                    }
                                }
                            },
                            onNext = pageAction(page) {
                                val snapshot = OnboardingPreferences.read(context)
                                if (!OnboardingNavigationRules.canContinueAgreements(snapshot.acceptedAgreements)) {
                                    returnToMissingAgreement(CompletionResult.AgreementsRequired)
                                } else {
                                    moveTo(DraftStep.RootAccess)
                                }
                            },
                            onBack = pageAction(page) { moveTo(DraftStep.Migration) },
                        )
                        DraftStep.RootAccess -> RootAccessPage(
                            rootInfo = rootInfo,
                            verified = rootVerifiedThisRun,
                            onPrimaryAction = pageAction(page) {
                                if (rootVerifiedThisRun) {
                                    moveTo(DraftStep.Lsposed)
                                } else if (rootInfo.state != RootAccessState.Checking) {
                                    scope.launch {
                                        rootInfo = RootAccessInfo(RootAccessState.Checking)
                                        val result = queryRootAccess(context)
                                        rootInfo = result
                                        rootVerifiedThisRun = result.state == RootAccessState.Granted
                                    }
                                }
                            },
                            onBack = pageAction(page) { moveTo(DraftStep.Agreements) },
                        )
                        DraftStep.Lsposed -> LsposedPage(
                            rootReady = rootVerifiedThisRun || rootInfo.state == RootAccessState.Granted,
                            snapshot = lspSnapshot,
                            checking = lspChecking,
                            refreshFailed = lspRefreshFailed,
                            openFailed = lspOpenFailed,
                            onOpenOrNext = pageAction(page) {
                                if (!lspRefreshFailed && lspSnapshot.canContinue) {
                                    moveTo(DraftStep.Complete)
                                } else {
                                    scope.launch {
                                        lspOpenFailed = false
                                        val result = withContext(Dispatchers.IO) {
                                            LsposedScopeRequester.openManager(context)
                                        }
                                        lspOpenFailed =
                                            result.status == LsposedScopeRequester.ManagerOpenStatus.FAILED
                                    }
                                }
                            },
                            onRefresh = pageAction(page) { refreshLsp() },
                            onBack = pageAction(page) { moveTo(DraftStep.RootAccess) },
                        )
                        DraftStep.Complete -> CompletePage(
                            errorMessage = stateErrorMessage,
                            exitProgress = exitProgress.value,
                            isExiting = isExiting,
                            canFinish = completionVerified && !lspChecking && !lspRefreshFailed &&
                                !pageTransitioning && Agreement.entries.all { agreementState[it] == true } &&
                                lspSnapshot.status != LspStatus.CHECKING && lspSnapshot.canContinue,
                            onButtonBoundsChanged = { completeButtonBoundsInRoot = it },
                            onFinish = pageAction(page) {
                                if (!isExiting && completionVerified && !lspChecking &&
                                    !lspRefreshFailed && lspSnapshot.status != LspStatus.CHECKING &&
                                    lspSnapshot.canContinue && requireCurrentAgreements()) {
                                    // Prepare the destination underneath the completion animation.
                                    onDestinationPreparationRequested()
                                    isExiting = true
                                    stateErrorMessage = null
                                    scope.launch {
                                        var committed = false
                                        try {
                                            exitProgress.snapTo(0f)
                                            exitProgress.animateTo(
                                                1f,
                                                tween(
                                                    durationMillis = 1_000,
                                                    easing = LinearEasing,
                                                ),
                                            )
                                            val refreshed = withContext(Dispatchers.IO) {
                                                LsposedScopeRequester.refreshSnapshot(context)
                                            }
                                            if (!refreshed.canContinue) {
                                                moveTo(DraftStep.Lsposed)
                                                return@launch
                                            }
                                             val result = withContext(Dispatchers.IO) {
                                                 OnboardingPreferences.completeWithResult(
                                                     context,
                                                     AppUpdatePreferences.getUpdateNotificationsEnabled(context) ||
                                                         AppUpdatePreferences.getAutomaticSilentUpdate(context),
                                                 )
                                             }
                                            if (result == CompletionResult.Completed) {
                                                committed = true
                                                onActivationCommitted(
                                                    rootVerifiedThisRun ||
                                                        rootInfo.state == RootAccessState.Granted,
                                                )
                                                withFrameNanos { }
                                                onExitFinished()
                                            } else if (result == CompletionResult.AgreementsRequired ||
                                                result == CompletionResult.PolicyChanged) {
                                                returnToMissingAgreement(result)
                                            } else {
                                                stateErrorMessage = R.string.onboarding_save_failed
                                                AppLogStore.w("Activation", "Activation commit failed: $result")
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            lspRefreshFailed = true
                                            moveTo(DraftStep.Lsposed)
                                        } finally {
                                            if (!committed) {
                                                isExiting = false
                                                exitProgress.snapTo(0f)
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    }
}

private fun AnimatedContentTransitionScope<ActivationPage>.c17ActivationPageTransition(): ContentTransform {
    val easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
    val forward = targetState.step > initialState.step
    val duration = 350

    if (initialState.step == DraftStep.Welcome || targetState.step == DraftStep.Welcome) {
        val enter: EnterTransition = slideInHorizontally(
            animationSpec = tween(durationMillis = duration, easing = easing),
            initialOffsetX = { width -> if (forward) width else -(width * 0.3f).toInt() },
        )
        val exit: ExitTransition = slideOutHorizontally(
            animationSpec = tween(durationMillis = duration, easing = easing),
            targetOffsetX = { width -> if (forward) -(width * 0.3f).toInt() else width },
        )
        return enter togetherWith exit
    }

    val enter = slideInHorizontally(
        animationSpec = tween(durationMillis = duration, easing = easing),
        initialOffsetX = { width -> if (forward) width else -width },
    ) + scaleIn(
        animationSpec = tween(durationMillis = duration, easing = easing),
        initialScale = 0.9f,
    )
    val exit = slideOutHorizontally(
        animationSpec = tween(durationMillis = duration, easing = easing),
        targetOffsetX = { width -> if (forward) -width else width },
    ) + scaleOut(
        animationSpec = tween(durationMillis = duration, easing = easing),
        targetScale = 0.9f,
    )
    return enter togetherWith exit
}

@Composable
private fun ActivationBackground() {
    Image(
        painter = painterResource(R.drawable.c17_guide_page_image_background),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun WelcomeIntro(onFinished: () -> Unit) {
    val firstTitle = stringResource(R.string.onboarding_welcome_first)
    val secondTitle = stringResource(R.string.onboarding_welcome_second)
    var startupCompleted by remember { mutableStateOf(false) }
    var backgroundFirstFrame by remember { mutableStateOf(false) }
    var slideDownCompleted by remember { mutableStateOf(false) }
    var welcomeTextTyping by remember { mutableStateOf(false) }
    var welcomeDollFinished by remember { mutableStateOf(false) }
    // [CSE-DIAG-OVERLAY] 时序对齐：小布首帧/可见状态；文字必须等小布探头后才开始。
    var dollFirstFrame by remember { mutableStateOf(false) }
    var dollVisible by remember { mutableStateOf(false) }
    var dollPeeked by remember { mutableStateOf(false) }
    var shownTitle by remember { mutableStateOf("") }
    var secondTitleActive by remember { mutableStateOf(false) }
    val panelOffset = remember { Animatable(0f) }
    val panelCorner = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(1f) }

    LaunchedEffect(startupCompleted) {
        if (!startupCompleted) return@LaunchedEffect
        val slideEasing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
        coroutineScope {
            launch {
                panelCorner.animateTo(
                    32f,
                    tween(durationMillis = 300, easing = slideEasing),
                )
            }
            launch {
                panelOffset.animateTo(
                    72f,
                    tween(durationMillis = 540, easing = slideEasing),
                )
                panelOffset.animateTo(
                    62f,
                    tween(durationMillis = 180, easing = slideEasing),
                )
                panelOffset.animateTo(
                    72f,
                    tween(durationMillis = 180, easing = slideEasing),
                )
            }
        }
        slideDownCompleted = true
        // 面板落定后先启动小布动画；文字必须等小布探头完成后才开始（对齐 oshin 时序）。
        dollVisible = true
    }
    // 小布首帧之后等待探头时间（约 0.3s，视频 0.2s 冒眼、0.4s 头部出现）再放行文字。
    // 若小布播放失败则立即放行，避免文字被永久阻塞。
    LaunchedEffect(slideDownCompleted, dollFirstFrame, welcomeDollFinished) {
        if (!slideDownCompleted) return@LaunchedEffect
        if (dollPeeked) return@LaunchedEffect
        if (welcomeDollFinished || dollFirstFrame) {
            if (dollFirstFrame) delay(300)
            dollPeeked = true
        }
    }
    // 兜底：面板落定后 1.5s 仍未等到首帧（设备解码异常），也放行文字。
    LaunchedEffect(slideDownCompleted) {
        if (!slideDownCompleted) return@LaunchedEffect
        delay(1_500)
        if (!dollPeeked) {
            dollPeeked = true
        }
    }
    LaunchedEffect(dollPeeked, firstTitle, secondTitle) {
        if (!dollPeeked) return@LaunchedEffect
        // C17 starts the depth strip with the typewriter after the little cloth peeks out.
        welcomeTextTyping = true
        val secondParts = secondTitle.split('\n', limit = 2)
        val secondLead = secondParts.first() + if (secondParts.size > 1) "\n" else ""
        val characterCount = (firstTitle.length + secondTitle.length).coerceAtLeast(1)
        // 打字窗口对齐小布视频（6.07s）：留出 0.6s 探头 + 尾部停顿，文字走完时小布恰好播完。
        val intervalMillis = ((5_467L - 950L - 50L - 200L) / characterCount)
            .coerceAtLeast(22L)
        welcomeCharacterEnds(firstTitle).forEach { end ->
            shownTitle = firstTitle.take(end)
            delay(intervalMillis)
        }
        delay(950)
        shownTitle = ""
        secondTitleActive = true
        delay(50)
        welcomeCharacterEnds(secondLead).forEach { end ->
            shownTitle = secondLead.take(end)
            delay(intervalMillis)
        }
        if (secondParts.size > 1) delay(200)
        val tail = secondParts.getOrNull(1).orEmpty()
        welcomeCharacterEnds(tail).forEach { end ->
            shownTitle = secondLead + tail.take(end)
            delay(intervalMillis)
        }
        // Hide the doll before the slide-up delay; video completion must not gate navigation.
        welcomeTextTyping = false
        delay(100)
        coroutineScope {
            launch {
                panelOffset.animateTo(
                    0f,
                    tween(
                        durationMillis = 600,
                        easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f),
                    ),
                )
            }
            launch {
                titleAlpha.animateTo(
                    0f,
                    tween(
                        durationMillis = 400,
                        easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f),
                    ),
                )
            }
        }
        delay(48)
        onFinished()
    }

    // 小布由面板落定驱动（dollVisible），与文字动画（welcomeTextTyping）解耦；
    // 文字在小布探头后才开始，因此小布有完整 6.07s 播放窗口。
    val welcomeDollVisible = dollVisible && !welcomeDollFinished
    BootregMatteVideoSandwich(
        videoResId = R.raw.c17_guide_little_cloth,
        scaleMode = BootregVideoScaleMode.Stretch,
        playCount = 1,
        autoPlay = welcomeDollVisible,
        layersVisible = welcomeDollVisible,
        // The 2160x360 asset contains two 1080x360 halves: a native 360x120 dp strip.
        // Keep it outside the translated/clipped panel so the foreground can cross its edge.
        layerModifier = Modifier.requiredSize(width = 360.dp, height = 120.dp),
        onFirstFrame = { dollFirstFrame = true },
        onCompleted = { welcomeDollFinished = true },
        onError = { welcomeDollFinished = true },
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(y = panelOffset.value.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = panelCorner.value.dp,
                        topEnd = panelCorner.value.dp,
                    ),
                ),
        ) {
            Image(
                painter = painterResource(R.drawable.c17_guide_page_image_background),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            if (startupCompleted) {
                BootregVideoPlayer(
                    videoResId = R.raw.c17_guide_video_background,
                    playCount = Int.MAX_VALUE,
                    scaleMode = BootregVideoScaleMode.Stretch,
                    backgroundColor = Color.Transparent,
                    onFirstFrame = { backgroundFirstFrame = true },
                    onError = { _, _ -> backgroundFirstFrame = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            WelcomeTypewriter(
                text = shownTitle,
                fullText = if (secondTitleActive) secondTitle else firstTitle,
                gradientStart = if (secondTitleActive) secondTitle.indexOf('\n').let { if (it < 0) 0 else it + 1 } else -1,
                active = slideDownCompleted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 72.dp, start = 32.dp, end = 32.dp)
                    .graphicsLayer(alpha = titleAlpha.value),
            )
        }
        if (!backgroundFirstFrame) {
            BootregVideoPlayer(
                videoResId = R.raw.c17_guide_first_startup,
                hapticResId = R.raw.c17_welcome_startup_haptic,
                playCount = 1,
                scaleMode = BootregVideoScaleMode.Stretch,
                backgroundColor = Color.Black,
                onCompleted = { startupCompleted = true },
                onError = { _, _ -> startupCompleted = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun WelcomeGuidePage(active: Boolean, onNext: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)),
    ) {
        ActivationBackground()
        BootregVideoPlayer(
            videoResId = R.raw.c17_guide_content_animation,
            hapticResId = R.raw.c17_guide_next_morph_haptic,
            playCount = 5,
            scaleMode = BootregVideoScaleMode.Stretch,
            autoPlay = active,
            visible = active,
            backgroundColor = Color.Transparent,
            modifier = Modifier.fillMaxWidth().height(480.dp).align(Alignment.TopCenter),
        )
        C17MorphArrowButton(
            visible = true,
            enabled = active,
            contentDescription = stringResource(R.string.onboarding_get_started),
            onClick = onNext,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun LanguagePage(
    selectedLanguageTag: String,
    onLanguageSelected: (String) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    val languageOptions = AppLocale.options(LocalContext.current)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        ActivationBackButton(onBack = onBack)
        Spacer(modifier = Modifier.height(26.dp))
        PageHeading(
            title = stringResource(R.string.onboarding_language_title),
            summary = stringResource(R.string.onboarding_language_summary),
        )
        Spacer(modifier = Modifier.height(22.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = AppUiTokens.PreferenceCardCornerRadius,
            ) {
                languageOptions.forEachIndexed { index, (tag, label) ->
                    if (index > 0) SettingsDivider()
                    BasicComponent(
                        title = label,
                        summary = null,
                        insideMargin = SettingsTokens.RowInsideMargin,
                        endActions = {
                            C17RadioIndicator(selected = selectedLanguageTag == tag)
                        },
                        enabled = true,
                        onClick = { onLanguageSelected(tag) },
                    )
                }
            }
        }
        ActivationCapsuleButton(
            label = stringResource(R.string.onboarding_next),
            visible = true,
            enabled = true,
            onClick = onNext,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 14.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun AppearancePage(
    selectedUiStyle: AppUiStyle,
    onUiStyleSelected: (AppUiStyle) -> Unit,
    selectedThemeMode: AppThemeMode,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    themeColorPreset: Int,
    onThemeColorPresetChange: (Int) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    val themeModes = listOf(
        AppThemeMode.System to stringResource(R.string.theme_mode_system),
        AppThemeMode.Light to stringResource(R.string.theme_mode_light),
        AppThemeMode.Dark to stringResource(R.string.theme_mode_dark),
    )
    val selectedBrightness = OnboardingAppearance.brightnessOf(selectedThemeMode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        ActivationBackButton(onBack = onBack)
        Spacer(modifier = Modifier.height(26.dp))
        PageHeading(
            title = stringResource(R.string.onboarding_appearance_title),
            summary = stringResource(R.string.onboarding_appearance_summary),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = stringResource(R.string.setting_theme_mode),
                color = ActivationMutedInk(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = AppUiTokens.PreferenceCardCornerRadius,
            ) {
                Text(
                    text = stringResource(R.string.onboarding_appearance_style_title),
                    color = ActivationInk(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 16.dp, top = 14.dp),
                )
                Text(
                    text = stringResource(R.string.onboarding_appearance_style_summary),
                    color = ActivationMutedInk(),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 3.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppearanceStylePoster(
                        label = stringResource(R.string.onboarding_style_coui),
                        selected = selectedUiStyle == AppUiStyle.ColorOs,
                        onClick = { onUiStyleSelected(AppUiStyle.ColorOs) },
                        modifier = Modifier.weight(1f),
                        preview = { AppearanceStylePosterPreview(AppUiStyle.ColorOs) },
                    )
                    AppearanceStylePoster(
                        label = stringResource(R.string.onboarding_style_m3e),
                        selected = selectedUiStyle == AppUiStyle.Material3,
                        onClick = { onUiStyleSelected(AppUiStyle.Material3) },
                        modifier = Modifier.weight(1f),
                        preview = { AppearanceStylePosterPreview(AppUiStyle.Material3) },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                SettingsDivider()
                themeModes.forEachIndexed { index, (mode, label) ->
                    if (index > 0) SettingsDivider()
                    BasicComponent(
                        title = label,
                        summary = null,
                        insideMargin = SettingsTokens.RowInsideMargin,
                        endActions = {
                            C17RadioIndicator(selected = selectedBrightness == mode)
                        },
                        onClick = { onThemeModeSelected(mode) },
                    )
                }
            }
            // COUI 17 专属：外观卡片组下方展开/收起主题色选择。
            // 使用 Compose 官方 AnimatedVisibility + expand/shrinkVertically，
            // 与设置主页的可见性动画语义一致。
            AnimatedVisibility(
                visible = selectedUiStyle == AppUiStyle.ColorOs,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    cornerRadius = AppUiTokens.PreferenceCardCornerRadius,
                ) {
                    val presets = ThemeColorPreset.available()
                    val currentPreset = ThemeColorPreset.resolve(themeColorPreset)
                    Text(
                        text = stringResource(R.string.theme_color_preset),
                        color = ActivationInk(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 16.dp, top = 14.dp),
                    )
                    Text(
                        text = stringResource(R.string.theme_color_preset_desc),
                        color = ActivationMutedInk(),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 3.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        presets.forEach { preset ->
                            val selected = preset == currentPreset
                            val swatch = preset.seedHex?.let { Color(it) }
                                ?: if (preset == ThemeColorPreset.CouiBlue) Color(0xFF0080FF)
                                else COUITheme.colorScheme.primary
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) COUITheme.colorScheme.primary
                                        else COUITheme.colorScheme.outline,
                                        shape = CircleShape,
                                    )
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .couiPressScale()
                                    .clickable { onThemeColorPresetChange(preset.ordinal) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (preset == ThemeColorPreset.FollowSystem) {
                                    Text(
                                        text = stringResource(R.string.theme_preset_follow_system_mark),
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.onboarding_appearance_theme_note),
                color = ActivationMutedInk(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }
        ActivationCapsuleButton(
            label = stringResource(R.string.onboarding_next),
            visible = true,
            enabled = true,
            onClick = onNext,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 14.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun AppearanceStylePoster(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable BoxScope.() -> Unit,
) {
    val interaction = rememberGuideInteractionState()
    val surface = guideSurfaceColor(interaction, selected = selected)
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color(0x802B76F6) else Color.Transparent,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "appearancePosterBorder",
    )
    Column(
        modifier = modifier
            // clip 必须前置到 guideInteractive 之前，让官方 clickable 的按压 indication
            // （高光/压暗遮罩）也被裁进圆角，否则按下时会出现直角溢出。
            .clip(RoundedCornerShape(20.dp))
            .guideInteractive(
                state = interaction,
                onClick = onClick,
                role = Role.RadioButton,
                onClickLabel = label,
            )
            .background(surface)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp)
                .clip(RoundedCornerShape(14.dp)),
            content = preview,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = ActivationInk(),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.weight(1f))
            C17RadioIndicator(selected = selected)
        }
    }
}

@Composable
private fun AppearanceStylePosterPreview(style: AppUiStyle) {
    if (style == AppUiStyle.Material3) {
        // M3E 海报用系统莫奈动态取色，遵守 Material 3 Expressive 设计语言。
        MaterialTheme(
            colorScheme = rememberSystemMonetColorScheme(isSystemInDarkTheme()),
        ) {
            M3eAppearancePosterPreview()
        }
    } else {
        CouiAppearancePosterPreview()
    }
}

@Composable
private fun PosterMiniSwitchRow(
    title: String,
    primary: Color,
    accent: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(Color.White)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = primary,
            fontSize = 9.sp,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(15.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(accent),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .padding(end = 2.dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
private fun PosterMiniValueRow(
    title: String,
    value: String,
    primary: Color,
    secondary: Color,
    accent: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(Color.White)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = secondary,
            fontSize = 9.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            color = accent,
            fontSize = 9.sp,
        )
    }
}

/**
 * M3E 海报内的迷你开关：不使用传统 Switch 控件，改用素材手绘，
 * 尺寸严格对齐隔壁 COUI 海报里的 [PosterMiniSwitchRow]（26×15dp / 11dp 滑块），
 * 但走 M3E 开关语义——选中轨道用 primary、滑块用 onPrimary 并叠加 check 素材。
 */
@Composable
private fun PosterMiniM3eSwitch(scheme: androidx.compose.material3.ColorScheme) {
    Box(
        modifier = Modifier
            .width(26.dp)
            .height(15.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(scheme.primary),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            modifier = Modifier
                .padding(end = 2.dp)
                .size(11.dp)
                .clip(CircleShape)
                .background(scheme.onPrimary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.check),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(7.dp),
            )
        }
    }
}

/** M3E 海报背景的五边形色块装饰（正五边形 Path，仅作装饰）。 */
@Composable
private fun PosterPentagonDecoration(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = minOf(size.width, size.height) / 2f
        val path = Path().apply {
            for (i in 0 until 5) {
                val angle = -Math.PI / 2 + i * (2.0 * Math.PI / 5.0)
                val x = cx + radius * kotlin.math.cos(angle).toFloat()
                val y = cy + radius * kotlin.math.sin(angle).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
private fun CouiAppearancePosterPreview() {
    val background = Brush.linearGradient(listOf(Color(0xFFF3F5F8), Color(0xFFF7F9FC)))
    val primary = ActivationInk()
    val secondary = ActivationMutedInk()
    val accent = Color(0xFF2B76F6)
    val divider = Color(0x14000000)
    val cardShape = RoundedCornerShape(12.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
        ) {
            Text(
                text = "COUI 17",
                color = primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(7.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Color.White),
            ) {
                PosterMiniSwitchRow(
                    title = "显示与亮度",
                    primary = primary,
                    accent = accent,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .padding(horizontal = 10.dp)
                        .background(divider),
                )
                PosterMiniValueRow(
                    title = "主题模式",
                    value = "跟随系统",
                    primary = primary,
                    secondary = secondary,
                    accent = accent,
                )
            }
        }
    }
}

@Composable
private fun M3eAppearancePosterPreview() {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.surfaceContainerLowest),
    ) {
        // M3E 背景几何点缀：五边形 + 四叶草，仅作装饰；控件本体走官方 M3E 材质。
        PosterPentagonDecoration(
            color = scheme.primary.copy(alpha = 0.10f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 18.dp, y = (-18).dp)
                .size(78.dp),
        )
        Icon(
            painter = painterResource(R.drawable.ic_bu_clover),
            contentDescription = null,
            tint = scheme.tertiary.copy(alpha = 0.14f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-22).dp, y = 18.dp)
                .size(56.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
        ) {
            Text(
                text = "M3E",
                color = scheme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            SegmentedColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                item(key = "poster_display") { shape ->
                    Row(
                        modifier = Modifier
                            .clip(shape)
                            .background(scheme.surfaceBright)
                            .fillMaxWidth()
                            .height(36.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "显示与亮度",
                            color = scheme.onSurface,
                            fontSize = 9.sp,
                            modifier = Modifier.weight(1f),
                        )
                        PosterMiniM3eSwitch(scheme = scheme)
                    }
                }
                item(key = "poster_theme") { shape ->
                    Row(
                        modifier = Modifier
                            .clip(shape)
                            .background(scheme.surfaceBright)
                            .fillMaxWidth()
                            .height(36.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "主题模式",
                            color = scheme.onSurfaceVariant,
                            fontSize = 9.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "跟随系统",
                            color = scheme.primary,
                            fontSize = 9.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceStylePreview(
    themeMode: AppThemeMode,
    modifier: Modifier = Modifier,
) {
    val dark = when (OnboardingAppearance.brightnessOf(themeMode)) {
        AppThemeMode.Dark -> true
        AppThemeMode.Light -> false
        else -> isSystemInDarkTheme()
    }
    AnimatedContent(
        targetState = OnboardingAppearance.brightnessOf(themeMode) to dark,
        modifier = modifier.clip(RoundedCornerShape(28.dp)),
        transitionSpec = {
            (fadeIn(tween(300)) + scaleIn(tween(300), initialScale = 0.96f)) togetherWith
                (fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 1.03f))
        },
        label = "activationThemePreview",
    ) { (previewMode, previewDark) ->
        MiniAppearanceSettings(dark = previewDark, themeMode = previewMode)
    }
}

@Composable
private fun MiniAppearanceSettings(
    dark: Boolean,
    themeMode: AppThemeMode,
) {
    val background = when {
        dark -> Color(0xFF09090B)
        else -> Color(0xFFF2F3F5)
    }
    val surface = when {
        dark -> Color(0xFF1E1E20)
        else -> Color.White
    }
    val menuSurface = when {
        dark -> Color(0xFF19191B)
        else -> Color(0xFFFDFDFE)
    }
    val foreground = if (dark) Color(0xFFF7F5F8) else ActivationInk()
    val secondary = if (dark) Color(0xFFB8B2BE) else ActivationMutedInk()
    val accent = run {
        if (dark) Color(0xFF78AAFF) else ActivationBlue()
    }
    // These are the same spring targets used by ColorOsPopup. The preview is clipped to its miniature screen,
    // so it cannot mount a real platform Popup window here.
    val closedScale = 0f
    val menuScale = remember { Animatable(closedScale) }
    val menuAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(850)
            coroutineScope {
                launch {
                    menuScale.animateTo(
                        1f,
                        spring(dampingRatio = 0.8f, stiffness = 322.27f),
                    )
                }
                launch {
                    menuAlpha.animateTo(
                        1f,
                        spring(dampingRatio = 0.8f, stiffness = 322.27f),
                    )
                }
            }
            delay(1_100)
            coroutineScope {
                launch {
                    menuScale.animateTo(
                        closedScale,
                        spring(dampingRatio = 1f, stiffness = 438.65f),
                    )
                }
                launch {
                    menuAlpha.animateTo(
                        0f,
                        spring(dampingRatio = 1f, stiffness = 631.65f),
                    )
                }
            }
            delay(650)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 11.dp,
                    end = 11.dp,
                    top = 9.dp,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(35.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(27.dp)
                        .then(
                            Modifier
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            if (dark) Color(0xFF333336) else Color.White,
                                            if (dark) Color(0xFF202023) else Color(0xFFF1F1F2),
                                        ),
                                    ),
                                )
                                .drawBehind {
                                    drawCircle(
                                        color = if (dark) Color.White.copy(alpha = 0.16f)
                                        else Color.Black.copy(alpha = 0.10f),
                                        style = Stroke(width = 0.6.dp.toPx()),
                                    )
                                }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = COUIIcons.Back,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.tab_settings),
                    modifier = Modifier.padding(start = 7.dp),
                    color = foreground,
                    fontSize = 17.sp,
                    fontWeight = FontWeight(550),
                )
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = stringResource(R.string.settings_section_display),
                color = secondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 12.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(surface),
                verticalArrangement = Arrangement.Top,
            ) {
                MiniAppearanceRow(
                    title = stringResource(
                        R.string.setting_theme_mode,
                    ),
                    summary = null,
                    value = stringResource(
                            when (OnboardingAppearance.brightnessOf(themeMode)) {
                                AppThemeMode.Light -> R.string.theme_mode_light
                                AppThemeMode.Dark -> R.string.theme_mode_dark
                                else -> R.string.theme_mode_system
                            },
                        ),

                    foreground = foreground,
                    secondary = secondary,
                )
                MiniAppearanceDivider(dark)
                MiniAppearanceRow(
                    title = stringResource(
                        R.string.setting_app_language,
                    ),
                    summary = stringResource(R.string.setting_app_language_summary),
                    value = stringResource(R.string.language_system),

                    foreground = foreground,
                    secondary = secondary,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                // Align the COUI popup with the theme row's lower edge.
                .padding(end = 13.dp, top = 104.dp)
                .width(168.dp)
                .graphicsLayer {
                    alpha = menuAlpha.value
                    scaleX = menuScale.value
                    scaleY = menuScale.value
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    shadowElevation = 8.dp.toPx() * menuAlpha.value
                    shape = ColorOsPopupPreviewShape
                    clip = true
                }
                .background(menuSurface),
        ) {
            run {
                ColorOsPopupMiniatureMaterial(
                    darkTheme = dark,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.Top,
            ) {
            val options = listOf(
                AppThemeMode.System to stringResource(R.string.theme_mode_system),
                AppThemeMode.Light to stringResource(R.string.theme_mode_light),
                AppThemeMode.Dark to stringResource(R.string.theme_mode_dark),
            )
            options.forEach { (option, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {

                    Text(
                        text = label,
                        color = if (option == OnboardingAppearance.brightnessOf(themeMode)) accent else foreground,
                        fontSize = 11.sp,
                        fontWeight = if (option == OnboardingAppearance.brightnessOf(themeMode)) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (option == OnboardingAppearance.brightnessOf(themeMode)) {
                        Canvas(modifier = Modifier.size(16.dp)) {
                            val x = size.width / 24f
                            val y = size.height / 24f
                            val check = Path().apply {
                                moveTo(5f * x, 12.435f * y)
                                lineTo(9.388f * x, 17f * y)
                                lineTo(19f * x, 7f * y)
                            }
                            drawPath(
                                path = check,
                                color = accent,
                                style = Stroke(
                                    width = 1.05.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun MiniAppearanceRow(
    title: String,
    value: String?,
    summary: String? = null,
    foreground: Color,
    secondary: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (summary == null) 36.dp else 44.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = foreground,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            if (summary != null) {
                Text(
                    text = summary,
                    color = secondary,
                    fontSize = 8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                color = secondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        androidx.compose.material3.Icon(
            imageVector = COUIIcons.ExpandMore,
            contentDescription = null,
            tint = secondary,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun MiniAppearanceDivider(dark: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .height(0.5.dp)
            .background(if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)),
    )
}

@Composable
private fun MigrationPage(
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importState by remember { mutableStateOf<MigrationImportState>(MigrationImportState.Idle) }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importState = MigrationImportState.Importing
            importState = runCatching {
                withContext(Dispatchers.IO) {
                    ConfigBackup.importFromUri(context, uri)
                }
            }.fold(
                onSuccess = { MigrationImportState.Imported },
                onFailure = { error ->
                    MigrationImportState.Failed(error.localizedMessage.orEmpty())
                },
            )
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        ActivationBackButton(onBack = onBack)
        Spacer(modifier = Modifier.height(22.dp))
        PageHeading(
            title = stringResource(R.string.onboarding_migration_title),
            summary = stringResource(R.string.onboarding_migration_summary),
        )
        Spacer(modifier = Modifier.height(18.dp))
        MigrationTransferPreview(importState = importState)
        Spacer(modifier = Modifier.height(16.dp))
        val cardRadius = AppUiTokens.CardCornerRadius
        val cardShape = RoundedCornerShape(cardRadius)
        val importEnabled = importState !is MigrationImportState.Importing
        val importInteraction = rememberGuideInteractionState()
        val importSurface = guideSurfaceColor(
            state = importInteraction,
            enabled = importEnabled,
            base = Color.White.copy(alpha = 0.72f),
            pressed = Color.White.copy(alpha = 0.93f),
            disabled = Color.White.copy(alpha = 0.58f),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // clip 前置，裁切官方按压 indication 到卡片圆角内。
                .clip(cardShape)
                .guideInteractive(
                    state = importInteraction,
                    onClick = {
                        importLauncher.launch(arrayOf(ConfigBackup.MIME_TYPE, "text/*"))
                    },
                    enabled = importEnabled,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.onboarding_migration_import_action),
                )
                .background(importSurface)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Text(
                text = when (importState) {
                    MigrationImportState.Importing -> stringResource(R.string.onboarding_migration_importing)
                    MigrationImportState.Imported -> stringResource(R.string.onboarding_migration_imported)
                    else -> stringResource(R.string.onboarding_migration_import_action)
                },
                color = if (importState is MigrationImportState.Imported) {
                    ActivationGreen()
                } else {
                    ActivationInk()
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = when (val state = importState) {
                    is MigrationImportState.Failed -> {
                        stringResource(R.string.onboarding_migration_import_failed, state.detail)
                    }
                    MigrationImportState.Imported -> stringResource(R.string.onboarding_migration_imported_summary)
                    else -> stringResource(R.string.onboarding_migration_import_summary)
                },
                color = if (importState is MigrationImportState.Failed) ActivationRed() else ActivationMutedInk(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = stringResource(R.string.onboarding_migration_later),
            color = ActivationMutedInk(),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        ActivationCapsuleButton(
            label = stringResource(R.string.onboarding_next),
            visible = true,
            enabled = importState !is MigrationImportState.Importing,
            onClick = onNext,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 12.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun MigrationTransferPreview(importState: MigrationImportState) {
    val imported = importState is MigrationImportState.Imported
    val animationDuration = if (importState is MigrationImportState.Importing) 1_600 else 2_400
    val transferMotion = rememberInfiniteTransition(label = "migrationPreview")
    val animatedProgress by transferMotion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(animationDuration, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "migrationPreviewProgress",
    )
    val transferProgress = if (imported) 1f else animatedProgress
    val endFade = if (imported) 1f else {
        (1f - ((transferProgress - 0.9f) / 0.1f).coerceIn(0f, 1f))
    }
    val deliveryProgress = List(3) { index ->
        if (imported) {
            1f
        } else {
            val arrival = 0.5f + index * 0.16f
            migrationSmoothStep(arrival, arrival + 0.06f, transferProgress) * endFade
        }
    }
    val transferDescription = stringResource(R.string.onboarding_migration_preview_a11y)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .semantics { contentDescription = transferDescription },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MigrationDeviceCard(
                label = stringResource(R.string.onboarding_migration_preview_source),
                target = false,
                itemProgress = deliveryProgress.map { 1f - it * 0.55f },
            )
            MigrationTransferTrack(
                transferProgress = transferProgress,
                imported = imported,
                modifier = Modifier
                    .weight(1f)
                    .height(108.dp),
            )
            MigrationDeviceCard(
                label = stringResource(R.string.onboarding_migration_preview_target),
                target = true,
                itemProgress = deliveryProgress,
                imported = imported,
            )
        }
    }
}

@Composable
private fun MigrationTransferTrack(
    transferProgress: Float,
    imported: Boolean,
    modifier: Modifier = Modifier,
) {
    val guideBlue = ActivationBlue()
    BoxWithConstraints(
        modifier = modifier.clip(RoundedCornerShape(12.dp)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackStart = 4.dp.toPx()
            val trackEnd = size.width - 4.dp.toPx()
            val laneGap = size.height / 4f
            repeat(3) { index ->
                val y = laneGap * (index + 1)
                drawLine(
                    color = Color(0xFFCED4DE),
                    start = Offset(trackStart, y),
                    end = Offset(trackEnd, y),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                if (imported) {
                    drawLine(
                        color = guideBlue.copy(alpha = 0.72f),
                        start = Offset(trackStart, y),
                        end = Offset(trackEnd, y),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(
                    color = if (imported) guideBlue else Color(0xFFCED4DE),
                    radius = 2.4.dp.toPx(),
                    center = Offset(trackEnd, y),
                )
                drawLine(
                    color = if (imported) guideBlue else Color(0xFFAEB6C2),
                    start = Offset(trackEnd - 5.dp.toPx(), y - 4.dp.toPx()),
                    end = Offset(trackEnd, y),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = if (imported) guideBlue else Color(0xFFAEB6C2),
                    start = Offset(trackEnd - 5.dp.toPx(), y + 4.dp.toPx()),
                    end = Offset(trackEnd, y),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        if (!imported) {
            val packetSize = 24.dp
            val travelDistance = maxWidth - packetSize
            repeat(3) { index ->
                val start = index * 0.16f
                val packetProgress = ((transferProgress - start) / 0.5f).coerceIn(0f, 1f)
                val edgeAlpha = (
                    migrationSmoothStep(0f, 0.1f, packetProgress) *
                        (1f - migrationSmoothStep(0.86f, 1f, packetProgress))
                    ).coerceIn(0f, 1f)
                MigrationDataPacket(
                    index = index,
                    modifier = Modifier
                        .offset(
                            x = travelDistance * packetProgress,
                            y = 15.dp + 27.dp * index,
                        )
                        .graphicsLayer {
                            alpha = edgeAlpha
                            val packetScale = 0.88f + 0.12f * edgeAlpha
                            scaleX = packetScale
                            scaleY = packetScale
                        },
                )
            }
        }
    }
}

@Composable
private fun MigrationDataPacket(
    index: Int,
    modifier: Modifier = Modifier,
) {
    val colors = listOf(
        Color(0xFF4D8BFF),
        Color(0xFF45B88A),
        Color(0xFF8B72E8),
    )
    Canvas(
        modifier = modifier
            .size(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors[index]),
    ) {
        val white = Color.White.copy(alpha = 0.94f)
        when (index) {
            0 -> {
                drawLine(white, Offset(size.width * 0.25f, size.height * 0.36f), Offset(size.width * 0.75f, size.height * 0.36f), 1.4.dp.toPx(), StrokeCap.Round)
                drawLine(white, Offset(size.width * 0.25f, size.height * 0.64f), Offset(size.width * 0.75f, size.height * 0.64f), 1.4.dp.toPx(), StrokeCap.Round)
                drawCircle(white, 2.1.dp.toPx(), Offset(size.width * 0.43f, size.height * 0.36f))
                drawCircle(white, 2.1.dp.toPx(), Offset(size.width * 0.61f, size.height * 0.64f))
            }
            1 -> repeat(3) { dot ->
                drawCircle(
                    color = white,
                    radius = 2.3.dp.toPx(),
                    center = Offset(size.width * (0.3f + dot * 0.2f), size.height * 0.5f),
                )
            }
            else -> repeat(4) { tile ->
                val column = tile % 2
                val row = tile / 2
                drawRoundRect(
                    color = white,
                    topLeft = Offset(size.width * (0.29f + column * 0.24f), size.height * (0.29f + row * 0.24f)),
                    size = Size(size.width * 0.17f, size.height * 0.17f),
                    cornerRadius = CornerRadius(1.2.dp.toPx()),
                )
            }
        }
    }
}

@Composable
private fun MigrationDeviceCard(
    label: String,
    target: Boolean,
    itemProgress: List<Float>,
    imported: Boolean = false,
) {
    val guideBlue = ActivationBlue()
    Column(
        modifier = Modifier.width(82.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(112.dp)
                .drawBehind {
                    val glow = if (target) itemProgress.maxOrNull() ?: 0f else 0f
                    drawRoundRect(
                        color = guideBlue.copy(alpha = glow * 0.12f),
                        topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                        size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                        cornerRadius = CornerRadius(22.dp.toPx()),
                    )
                    drawRoundRect(
                        color = if (target && glow > 0.05f) {
                            guideBlue.copy(alpha = 0.35f + glow * 0.35f)
                        } else {
                            Color(0xFFBFC6D0)
                        },
                        cornerRadius = CornerRadius(19.dp.toPx()),
                        style = Stroke(width = 1.4.dp.toPx()),
                    )
                }
                .clip(RoundedCornerShape(19.dp))
                .background(Color(0xFFF4F6F9))
                .padding(horizontal = 9.dp, vertical = 7.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(16.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFB7BEC8)),
                )
                Spacer(modifier = Modifier.height(5.dp))
                if (!target) {
                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(guideBlue.copy(alpha = 0.13f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.size(15.dp)) {
                            drawRoundRect(
                                color = guideBlue,
                                cornerRadius = CornerRadius(2.dp.toPx()),
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                            repeat(2) { line ->
                                val y = size.height * (0.42f + line * 0.24f)
                                drawLine(
                                    color = guideBlue,
                                    start = Offset(size.width * 0.23f, y),
                                    end = Offset(size.width * 0.77f, y),
                                    strokeWidth = 1.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                } else {
                    ActivationMark(
                        modifier = Modifier.size(27.dp),
                        showLogo = false,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                repeat(3) { index ->
                    val progress = itemProgress[index].coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(13.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (target) {
                                    Color.White.copy(alpha = 0.82f)
                                } else {
                                    Color(0xFFE7EAF0)
                                },
                            )
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (target) {
                                        guideBlue.copy(alpha = 0.18f + 0.82f * progress)
                                    } else {
                                        listOf(Color(0xFF4D8BFF), Color(0xFF45B88A), Color(0xFF8B72E8))[index]
                                            .copy(alpha = 0.35f + 0.65f * progress)
                                    },
                                ),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(
                                    if (target) {
                                        guideBlue.copy(alpha = 0.1f + 0.7f * progress)
                                    } else {
                                        ActivationMutedInk().copy(alpha = 0.18f + 0.3f * progress)
                                    },
                                ),
                        )
                    }
                    if (index < 2) Spacer(modifier = Modifier.height(3.dp))
                }
            }

            if (target && imported) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(ActivationGreen()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "✓",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            color = if (target) ActivationInk() else ActivationMutedInk(),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = if (target) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun migrationSmoothStep(start: Float, end: Float, value: Float): Float {
    if (start == end) return if (value < start) 0f else 1f
    val progress = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return progress * progress * (3f - 2f * progress)
}

@Composable
private fun C17RadioIndicator(selected: Boolean) {
    // 替换为 COUI 官方 RadioButton（视觉层官方化）。
    // onClick = null 表示只读展示，点击仍由父级 BasicComponent / AppearanceStylePoster 处理，
    // 选择状态与全部回调逻辑保持不变。
    RadioButton(
        selected = selected,
        onClick = null,
    )
}

@Composable
private fun ActivationBackButton(onBack: () -> Unit) {
    ActivationTextButton(
        text = "‹  ${stringResource(R.string.onboarding_back)}",
        onClick = onBack,
        color = ActivationInk(),
        onClickLabel = stringResource(R.string.onboarding_back),
        // COUI TextButton 默认 minWidth=132dp，且内容居中；用在左上角返回时文字会被推到
        // 约 64dp 处，比 ONextBox 的 34dp 明显偏右。这里沿用 ONextBox 的按钮尺寸：
        // 页面 24dp 外边距 + 按钮内边距 10dp，文字从 34dp 起。
        minWidth = 0.dp,
        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    )
}

@Composable
private fun ActivationTextButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    color: Color = ActivationInk(),
    role: Role = Role.Button,
    onClickLabel: String? = null,
    modifier: Modifier = Modifier,
    minWidth: Dp = ButtonDefaults.MinWidth,
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
) {
    // 改用 COUI 官方 TextButton（官方按压形变、高光、材质与字体），
    // color 参数继续决定文字色，enabled / onClick 与调用点保持不变。
    TextButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        minWidth = minWidth,
        insideMargin = insideMargin,
        colors = ButtonDefaults.textButtonColors(
            color = Color.Transparent,
            disabledColor = Color.Transparent,
            textColor = color,
        ),
        textStyle = COUITheme.textStyles.buttonL,
        modifier = modifier,
    )
}

@Composable
private fun UnifiedAgreementsPage(
    accepted: Boolean,
    @StringRes errorMessage: Int?,
    onAgreementChanged: (Boolean) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    // Returning to the page starts collapsed; expansion never implies agreement acceptance.
    var expandedAgreement by remember { mutableStateOf<Agreement?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        ActivationBackButton(onBack)
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = stringResource(R.string.onboarding_agreements_title),
            color = ActivationInk(),
            fontSize = 30.sp,
            lineHeight = 37.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.onboarding_agreements_summary),
            color = ActivationMutedInk(),
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            agreementRows.forEachIndexed { index, row ->
                ExpandableAgreementCard(
                    row = row,
                    number = index + 1,
                    expanded = expandedAgreement == row.agreement,
                    onToggle = {
                        expandedAgreement = row.agreement.takeUnless { expandedAgreement == it }
                    },
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
        val acceptInteraction = rememberGuideInteractionState()
        val acceptSurface = guideSurfaceColor(
            state = acceptInteraction,
            selected = accepted,
            base = Color.White.copy(alpha = 0.76f),
            pressed = Color.White.copy(alpha = 0.94f),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                // clip 前置，裁切官方按压 indication 到卡片圆角内。
                .clip(RoundedCornerShape(24.dp))
                .guideInteractive(
                    state = acceptInteraction,
                    onClick = { onAgreementChanged(!accepted) },
                    role = Role.Checkbox,
                    onClickLabel = stringResource(R.string.onboarding_agreements_accept_all),
                )
                .background(acceptSurface)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                state = ToggleableState(accepted),
                onClick = { onAgreementChanged(!accepted) },
            )
            Text(
                text = stringResource(R.string.onboarding_agreements_accept_all),
                color = ActivationInk(),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f).padding(start = 9.dp),
            )
        }
        if (errorMessage != null) {
            Text(
                text = stringResource(errorMessage),
                color = ActivationRed(),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        ActivationCapsuleButton(
            label = stringResource(R.string.onboarding_next),
            visible = true,
            enabled = accepted,
            onClick = onNext,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 12.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun ExpandableAgreementCard(
    row: AgreementUi,
    number: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    val expandLabel = stringResource(
        if (expanded) R.string.enabled_features_collapse else R.string.enabled_features_expand,
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 340f),
        label = "activationAgreementArrow",
    )
    val interaction = rememberGuideInteractionState()
    val headerSurface = guideSurfaceColor(
        state = interaction,
        base = Color.White.copy(alpha = 0.72f),
        pressed = Color.White.copy(alpha = 0.93f),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.72f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .guideInteractive(
                    state = interaction,
                    onClick = onToggle,
                    role = Role.Button,
                    onClickLabel = expandLabel,
                )
                .background(headerSurface)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = number.toString(),
                color = ActivationMutedInk(),
                fontSize = 13.sp,
                modifier = Modifier.width(24.dp),
            )
            Text(
                text = stringResource(row.title),
                color = ActivationInk(),
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            io.github.suqi8.coui.kmp.basic.Icon(
                imageVector = COUIIcons.ExpandMore,
                contentDescription = null,
                tint = ActivationMutedInk(),
                modifier = Modifier.padding(start = 10.dp).size(22.dp)
                    .graphicsLayer(rotationZ = arrowRotation),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(280), expandFrom = Alignment.Top) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(240), shrinkTowards = Alignment.Top) + fadeOut(tween(140)),
        ) {
            // Keep text composed until the collapse finishes, with no truncation or nested scroll.
            val agreementText = remember(context, row.agreement) {
                context.readAgreementText(row.agreement)
            }
            Column(modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 20.dp)) {
                Text(
                    text = stringResource(row.summary),
                    color = ActivationMutedInk(),
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = agreementText,
                    color = ActivationInk(),
                    fontSize = 15.sp,
                    lineHeight = 25.sp,
                )
            }
        }
    }
}

@Composable
private fun RootAccessPage(
    rootInfo: RootAccessInfo,
    verified: Boolean,
    onPrimaryAction: () -> Unit,
    onBack: () -> Unit,
) {
    RuntimePageFrame(
        title = stringResource(R.string.onboarding_root_title),
        summary = stringResource(R.string.onboarding_root_summary),
        onBack = onBack,
        statusContent = {
            RuntimePair(
                rootReady = verified,
                lspReady = false,
            )
            Spacer(modifier = Modifier.height(16.dp))
            RuntimeDetailCard(
                title = stringResource(R.string.onboarding_root_card_title),
                detail = when {
                    rootInfo.state == RootAccessState.Checking ->
                        stringResource(R.string.onboarding_root_checking)
                    verified -> stringResource(
                        R.string.onboarding_root_granted,
                        rootInfo.managerVersion ?: "uid 0",
                    )
                    rootInfo.state == RootAccessState.NotGranted ||
                        rootInfo.state == RootAccessState.Error ->
                        stringResource(R.string.onboarding_root_denied)
                    else -> stringResource(R.string.onboarding_root_idle)
                },
                color = if (verified) ActivationGreen() else ActivationBlue(),
                loading = rootInfo.state == RootAccessState.Checking,
            )
        },
        primaryLabel = if (verified) {
            stringResource(R.string.onboarding_next)
        } else {
            stringResource(R.string.onboarding_request_root)
        },
        primaryEnabled = rootInfo.state != RootAccessState.Checking,
        onPrimaryAction = onPrimaryAction,
    )
}

@Composable
private fun LsposedPage(
    rootReady: Boolean,
    snapshot: LsposedScopeRequester.StatusSnapshot,
    checking: Boolean,
    refreshFailed: Boolean,
    openFailed: Boolean,
    onOpenOrNext: () -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
) {
    val status = when {
        refreshFailed -> LspStatus.UNKNOWN
        else -> snapshot.status
    }
    val refreshing = checking || snapshot.isRefreshing || status == LspStatus.CHECKING
    RuntimePageFrame(
        title = stringResource(R.string.onboarding_lsp_title),
        summary = stringResource(R.string.onboarding_lsp_summary),
        onBack = onBack,
        statusContent = {
            RuntimePair(
                rootReady = rootReady,
                lspReady = snapshot.isReady && !refreshFailed,
            )
            Spacer(modifier = Modifier.height(16.dp))
            RuntimeDetailCard(
                title = stringResource(R.string.onboarding_lsp_card_title),
                detail = lspStatusText(status, snapshot.frameworkVersionText),
                color = when {
                    status == LspStatus.READY -> ActivationGreen()
                    status == LspStatus.DISABLED -> ActivationRed()
                    else -> ActivationBlue()
                },
                loading = status == LspStatus.CHECKING,
            )
            if (status == LspStatus.MISSING_SCOPE && snapshot.missingScopes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                LspMissingScopesNotice(status, snapshot.missingScopes)
            }
            if (openFailed) {
                Text(
                    text = stringResource(R.string.onboarding_lsposed_open_failed),
                    color = ActivationRed(),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                )
            }
            ActivationTextButton(
                text = stringResource(R.string.onboarding_refresh),
                onClick = onRefresh,
                enabled = !refreshing,
                color = ActivationBlue(),
                onClickLabel = stringResource(R.string.onboarding_refresh),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        },
        primaryLabel = if (!refreshFailed && snapshot.moduleEnabled && status != LspStatus.API_UNSUPPORTED) {
            stringResource(R.string.onboarding_next)
        } else {
            stringResource(R.string.onboarding_open_lsposed)
        },
        primaryEnabled = !refreshing,
        onPrimaryAction = onOpenOrNext,
        scrollStatus = true,
    )
}

@Composable
private fun RuntimePageFrame(
    title: String,
    summary: String,
    onBack: () -> Unit,
    statusContent: @Composable ColumnScope.() -> Unit,
    primaryLabel: String,
    primaryEnabled: Boolean,
    onPrimaryAction: () -> Unit,
    scrollStatus: Boolean = false,
) {
    val statusScrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 26.dp, vertical = 22.dp),
    ) {
        ActivationBackButton(onBack = onBack)
        Spacer(modifier = Modifier.height(34.dp))
        PageHeading(title = title, summary = summary)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (scrollStatus) Modifier.verticalScroll(statusScrollState) else Modifier)
                .padding(top = 42.dp),
            content = statusContent,
        )
        ActivationCapsuleButton(
            label = primaryLabel,
            visible = true,
            enabled = primaryEnabled,
            onClick = onPrimaryAction,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 72.dp),
        )
    }
}

@Composable
private fun RuntimePair(rootReady: Boolean, lspReady: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CompactRuntimeCard(
            title = stringResource(R.string.onboarding_runtime_root),
            ready = rootReady,
            modifier = Modifier.weight(1f),
        )
        CompactRuntimeCard(
            title = stringResource(R.string.onboarding_runtime_lsp),
            ready = lspReady,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CompactRuntimeCard(
    title: String,
    ready: Boolean,
    modifier: Modifier = Modifier,
) {
    val indicatorColor by animateColorAsState(
        targetValue = if (ready) ActivationGreen() else Color(0xFFAAAEB4),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "runtimeIndicatorColor",
    )
    Column(
        modifier = modifier
            .requiredHeight(90.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(indicatorColor),
            )
            Text(
                text = title,
                color = ActivationInk(),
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
            label = "runtimeCompactStatus",
        ) { targetReady ->
            Text(
                text = stringResource(
                    if (targetReady) R.string.onboarding_runtime_ready
                    else R.string.onboarding_runtime_waiting,
                ),
                color = ActivationMutedInk(),
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun RuntimeDetailCard(
    title: String,
    detail: String,
    color: Color,
    loading: Boolean,
) {
    val animatedAccent by animateColorAsState(
        targetValue = color,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "runtimeDetailAccent",
    )
    val loadingPulse = rememberInfiniteTransition(label = "runtimeDetailLoading")
    val pulseProgress by loadingPulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "runtimeDetailLoadingPulse",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .drawBehind {
                val pulse = if (loading) pulseProgress else 0f
                drawCircle(
                    color = animatedAccent.copy(alpha = 0.14f + pulse * 0.07f),
                    radius = (78.dp + 8.dp * pulse).toPx(),
                    center = Offset(size.width, 0f),
                )
            }
            .padding(20.dp),
    ) {
        Text(
            text = title,
            color = ActivationInk(),
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        AnimatedContent(
            targetState = detail,
            transitionSpec = {
                (fadeIn(tween(260, delayMillis = 70)) +
                    slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 2 } +
                    scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.98f))
                    .togetherWith(
                        fadeOut(tween(150)) +
                            slideOutVertically(tween(190)) { -it / 3 },
                    )
            },
            contentKey = { it },
            label = "runtimeDetailStatus",
        ) { targetDetail ->
            Text(
                text = targetDetail,
                color = ActivationMutedInk(),
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
    }
}

@Composable
private fun CompletePage(
    @StringRes errorMessage: Int?,
    exitProgress: Float,
    isExiting: Boolean,
    canFinish: Boolean,
    onButtonBoundsChanged: (androidx.compose.ui.geometry.Rect) -> Unit,
    onFinish: () -> Unit,
) {
    val logoAlpha = remember { Animatable(0f) }
    var typedTitle by remember { mutableStateOf("") }
    // 视频解码失败时启用纯 Compose 撒花兜底，保证完成页不会「没动画」。
    var confettiFallback by remember { mutableStateOf(false) }
    val title = stringResource(R.string.onboarding_complete_title)
    val logoExitProgress = CubicBezierEasing(0.31f, 0f, 0.11f, 0.97f)
        .transform(exitProgress)
    val textExitProgress = CubicBezierEasing(0.31f, 0f, 0.66f, 1f)
        .transform(exitProgress)
    LaunchedEffect(title) {
        delay(300)
        title.forEachIndexed { index, _ ->
            typedTitle = title.take(index + 1)
            delay(100)
        }
    }
    LaunchedEffect(Unit) {
        delay(1_000)
        logoAlpha.animateTo(1f, tween(durationMillis = 833, easing = LinearEasing))
    }
    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        Image(
            painter = painterResource(R.drawable.c17_guide_page_image_background),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        // ONextBox 官方完成页撒花：左右半幅颜色/遮罩视频，由 matte sandwich 合成播放。
        // 播放器与资源均对齐官方 H.264 Main@Level 6.0；不叠加自定义前景变换，
        // 否则 matte alpha 的发射点会偏离官方轨迹。
        BootregMatteVideoSandwich(
            videoResId = R.raw.c17_anim_of_complete_page,
            hapticResId = R.raw.c17_vibration_res_of_complete_page,
            scaleMode = BootregVideoScaleMode.Stretch,
            playCount = 1,
            autoPlay = !isExiting,
            layersVisible = !isExiting,
            fadeInDurationMillis = 0,
            onError = { confettiFallback = true },
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-112).dp)
                    .graphicsLayer(
                        alpha = logoAlpha.value,
                        translationY = -202f * logoExitProgress,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                ONextBoxLogo(
                    color = ActivationInk(),
                    fontSize = 44.sp,
                    lineHeight = 52.sp,
                    strokeWidth = 0.4.dp,
                    maxLines = 1,
                )
            }
            Text(
                text = typedTitle,
                color = ActivationInk(),
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 254.dp)
                    .graphicsLayer(translationY = -142f * textExitProgress),
            )
            if (errorMessage != null) {
                Text(
                    text = stringResource(errorMessage),
                    color = ActivationRed(),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(start = 28.dp, end = 28.dp, bottom = 224.dp),
                )
            }
            C17FixedArrowButton(
                visible = !isExiting,
                enabled = !isExiting && canFinish,
                contentDescription = stringResource(R.string.onboarding_enter_app),
                onBoundsChanged = onButtonBoundsChanged,
                onClick = onFinish,
                modifier = Modifier
                    .align(Alignment.BottomCenter),
            )
        }
        if (confettiFallback) {
            CseConfettiOverlay(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PageHeading(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            color = ActivationInk(),
            fontSize = 32.sp,
            lineHeight = 39.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(9.dp))
        Text(
            text = summary,
            color = ActivationMutedInk(),
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun ActivationMark(
    modifier: Modifier = Modifier,
    showLogo: Boolean = true,
) {
    val infinite = rememberInfiniteTransition(label = "activationMark")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "activationMarkRotation",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(rotationZ = rotation),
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
                ONextBoxLogo(
                    color = ActivationInk(),
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    strokeWidth = 0.25.dp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun C17MorphArrowButton(
    visible: Boolean,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val morphProgress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (!visible) {
            morphProgress.snapTo(0f)
        } else {
            morphProgress.snapTo(0f)
            morphProgress.animateTo(
                1f,
                tween(durationMillis = 900, easing = LinearEasing),
            )
        }
    }

    val progress = morphProgress.value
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
    val ready = visible && enabled && progress >= 0.999f

    // 首末页的特殊大箭头按钮改用 COUI 官方 Button：按压缩放、拖拽橡皮筋、面积守恒形变、
    // 官方 press/hover 遮罩与焦点描边全部由官方实现提供（内部 couiTouchMotion），
    // 不用 guideInteractive 的近似实现。material=None 关闭材质层，保留官方按压语义，
    // 同时避开 COUI 材质 backdrop 采样导致的 RenderThread 自引用环。
    Box(modifier = modifier.fillMaxSize()) {
        Button(
            onClick = onClick,
            enabled = ready,
            colors = ButtonDefaults.buttonColors(
                color = ActivationCapsuleSurface,
                disabledColor = ActivationCapsuleSurfaceDisabled,
            ),
            material = ButtonMaterial.None,
            materialBackdrop = false,
            cornerRadius = Dp.Unspecified,
            minWidth = 0.dp,
            minHeight = 0.dp,
            insideMargin = PaddingValues(0.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (translationY - bottomMargin).dp)
                .width(width.dp)
                .height(height.dp)
                .graphicsLayer(alpha = if (visible) 1f else 0f)
                .semantics { this.contentDescription = contentDescription },
        ) {
            Image(
                painter = painterResource(R.drawable.c17_arrow_next),
                contentDescription = contentDescription,
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer(alpha = phase3),
            )
        }
    }
}

@Composable
private fun C17FixedArrowButton(
    visible: Boolean,
    enabled: Boolean,
    contentDescription: String,
    onBoundsChanged: (androidx.compose.ui.geometry.Rect) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ready = visible && enabled
    // 完成页大箭头按钮同样改用官方 Button，交互语义与首页一致。
    Button(
        onClick = onClick,
        enabled = ready,
        colors = ButtonDefaults.buttonColors(
            color = ActivationCapsuleSurface,
            disabledColor = ActivationCapsuleSurfaceDisabled,
        ),
        material = ButtonMaterial.None,
        materialBackdrop = false,
        cornerRadius = Dp.Unspecified,
        minWidth = 0.dp,
        minHeight = 0.dp,
        insideMargin = PaddingValues(0.dp),
        modifier = modifier
            .offset(y = (-120).dp)
            .width(160.dp)
            .height(80.dp)
            .onGloballyPositioned { coordinates ->
                onBoundsChanged(coordinates.boundsInRoot())
            }
            .graphicsLayer(alpha = if (visible) 1f else 0f)
            .semantics { this.contentDescription = contentDescription },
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

@Composable
private fun ActivationCapsuleButton(
    label: String,
    visible: Boolean,
    enabled: Boolean,
    dramaticEntrance: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // C17 reserves 160 x 80 dp for the large arrow capsule on Guide/Complete pages. Text CTAs on
    // activation and agreement pages use the standard 220 x 44 dp bottom button instead.
    val width = remember { Animatable(if (dramaticEntrance) 255f else 220f) }
    val height = remember { Animatable(if (dramaticEntrance) 255f else 44f) }
    val verticalOffset = remember { Animatable(if (dramaticEntrance) 280f else 0f) }
    val alpha = remember { Animatable(0f) }
    val interactionEnabled = visible && enabled
    LaunchedEffect(visible, label, dramaticEntrance) {
        if (!visible) {
            width.snapTo(if (dramaticEntrance) 255f else 220f)
            height.snapTo(if (dramaticEntrance) 255f else 44f)
            verticalOffset.snapTo(if (dramaticEntrance) 280f else 0f)
            alpha.snapTo(0f)
        } else if (dramaticEntrance) {
            coroutineScope {
                launch {
                    verticalOffset.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
                }
                launch {
                    width.animateTo(200f, tween(600, easing = FastOutSlowInEasing))
                    width.animateTo(220f, tween(300, easing = FastOutSlowInEasing))
                }
                launch {
                    height.animateTo(95f, tween(600, easing = FastOutSlowInEasing))
                    height.animateTo(44f, tween(300, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(590)
                    alpha.animateTo(1f, tween(300))
                }
            }
        } else {
            alpha.animateTo(1f, tween(200))
        }
    }
    // 按钮主体改用 COUI 官方 Button（官方材质、按压形变、高光与配色），
    // 外层保留原有的入场/位移动画与 visible/enabled 语义，onClick 与调用点零改动。
    Button(
        onClick = onClick,
        enabled = interactionEnabled,
        colors = ButtonDefaults.buttonColors(),
        modifier = modifier
            .width(width.value.dp)
            .height(height.value.dp)
            .graphicsLayer(
                alpha = if (visible) 1f else 0f,
                translationY = verticalOffset.value,
            )
            .semantics { contentDescription = label },
    ) {
        Text(
            text = label,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = COUITheme.textStyles.buttonL,
            modifier = Modifier.graphicsLayer(alpha = alpha.value),
        )
    }
}
