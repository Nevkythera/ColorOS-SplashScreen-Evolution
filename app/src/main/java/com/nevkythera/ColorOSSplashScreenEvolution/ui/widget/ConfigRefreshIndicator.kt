package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.HookConfigRefreshCoordinator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.basic.Check
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 顶栏配置刷新状态容器。
 *
 * 刷新中显示文字与圆环，完成后容器收窄、文字淡出、圆环切换为 Material Design
 * 对勾图标并展开；COUI 走官方按钮材质（含拖拽形变），M3E 走 Material 容器，
 * 颜色均由主题角色提供。
 */
@Composable
fun ConfigRefreshIndicator(modifier: Modifier = Modifier) {
    val state by HookConfigRefreshCoordinator.state.collectAsState()
    // 空闲态彻底退出顶栏动作区：动作区按 spacedBy 排布子项，一个宽度为 0 的
    // 占位项仍会分到间距，把右侧重启按钮往内推，右边距就会大于左侧返回按钮。
    // 用水平收拢动画让对勾有收尾，动画结束后子项被移除，不再占用间距。
    AnimatedVisibility(
        visible = state != HookConfigRefreshCoordinator.State.IDLE,
        enter = fadeIn() + expandHorizontally(animationSpec = spring(stiffness = 420f)),
        exit = fadeOut() + shrinkHorizontally(animationSpec = spring(stiffness = 420f)),
    ) {
        ConfigRefreshIndicatorContent(state, modifier)
    }
}

@Composable
private fun ConfigRefreshIndicatorContent(
    state: HookConfigRefreshCoordinator.State,
    modifier: Modifier = Modifier,
) {
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

    val accentColor = if (isCoui) {
        COUITheme.colorScheme.labelPrimary
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    val labelColor = if (isCoui) {
        COUITheme.colorScheme.labelPrimary
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    val refreshing = state == HookConfigRefreshCoordinator.State.REFRESHING
    val done = state == HookConfigRefreshCoordinator.State.DONE

    val targetWidth by animateDpAsState(
        targetValue = when (state) {
            HookConfigRefreshCoordinator.State.REFRESHING -> 112.dp
            HookConfigRefreshCoordinator.State.DONE -> 40.dp
            HookConfigRefreshCoordinator.State.IDLE -> 0.dp
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
    )
    val containerAlpha by animateFloatAsState(
        targetValue = if (state == HookConfigRefreshCoordinator.State.IDLE) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 520f),
    )
    val spinnerAlpha by animateFloatAsState(
        targetValue = if (refreshing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 520f),
    )
    // 对勾以自身为中心淡入展开；出场时向自身中心缩小并淡出。
    val checkAlpha by animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f),
    )
    val checkScale by animateFloatAsState(
        targetValue = if (done) 1f else 0.4f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
    )

    val description = if (refreshing) {
        stringResource(R.string.config_refreshing)
    } else {
        stringResource(R.string.config_refresh_done)
    }
    val containerModifier = modifier
        .width(targetWidth)
        .height(40.dp)
        .graphicsLayer(alpha = containerAlpha)
        .clip(CircleShape)
        .semantics { contentDescription = description }

    // COUI 容器内的按钮带拖拽形变，按下期间由外层关闭 pager 用户滚动，
    // 避免拖拽被 ViewPager 抢走（与顶栏图标按钮同一套机制）。
    val isHomePager = LocalTopBarTouchCaptured.current
    val guardedModifier = if (isCoui) {
        containerModifier.captureTopBarTouch(isHomePager)
    } else {
        containerModifier
    }

    val content: @Composable () -> Unit = {
        Row(
            // COUI 的 IconButton 自带内容内边距；M3E 的 Surface 没有，
            // 需显式补水平边距，否则「刷新中」文字贴着容器左沿、看起来没有屏幕边距。
            modifier = if (isCoui) Modifier else Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnimatedVisibility(
                visible = refreshing,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                RefreshIndicatorLabel(isCoui = isCoui, color = labelColor)
            }

            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer(alpha = spinnerAlpha),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isCoui) {
                        // COUI 分支复用官方圆环加载指示器资源。
                        InfiniteProgressIndicator(
                            color = accentColor,
                            size = 20.dp,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        // M3E 分支用几何图形自绘圆环指示器。必须显式给尺寸：
                        // 外层 Box 用 contentAlignment=Center 时对子项施加 wrapContent 约束，
                        // Canvas 若不指定 size 会被测得 0×0，指示器不可见。
                        GeometricSpinner(
                            color = accentColor,
                            strokeWidth = 2.dp,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer(
                            alpha = checkAlpha,
                            scaleX = checkScale,
                            scaleY = checkScale,
                            transformOrigin = TransformOrigin.Center,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    // 两套主题共用 Material Design 官方描边对勾图标，
                    // 比旧的粗填充勾更精确、缩放后不糊。
                    val checkIcon = COUIIcons.Basic.Check
                    if (isCoui) {
                        CouiIcon(
                            imageVector = checkIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(
                            imageVector = checkIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }

    if (isCoui) {
        // 与顶栏其它 action 按钮同款：直接使用官方 IconButton 默认材质与配色，
        // 不再自定义 secondary 透明度。收窄到 0 / 胶囊圆角通过尺寸参数保证。
        CouiIconButton(
            onClick = {},
            modifier = guardedModifier,
            enabled = true,
            cornerRadius = 20.dp,
            minWidth = 0.dp,
            minHeight = 0.dp,
        ) {
            content()
        }
    } else {
        Surface(
            modifier = guardedModifier,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
            shape = CircleShape,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            content()
        }
    }
}

/** M3E 几何图形圆环指示器：旋转弧线，纯 Canvas 绘制。 */
@Composable
private fun GeometricSpinner(color: Color, strokeWidth: Dp, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "config_refresh_spinner")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "config_refresh_spinner_rotation",
    )
    Canvas(modifier = modifier.graphicsLayer { rotationZ = rotation }) {
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 300f,
            useCenter = false,
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun RefreshIndicatorLabel(isCoui: Boolean, color: Color) {
    val text = stringResource(R.string.config_refreshing)
    if (isCoui) {
        CouiText(
            text = text,
            color = color,
            style = COUITheme.textStyles.bodyS,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
