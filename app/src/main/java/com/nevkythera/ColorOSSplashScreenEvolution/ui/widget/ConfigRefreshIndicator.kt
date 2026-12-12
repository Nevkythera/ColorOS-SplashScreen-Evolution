package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.HookConfigRefreshCoordinator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.cardIconTint
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.ButtonMaterial
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 顶栏配置刷新状态容器。
 *
 * 刷新中显示文字与圆环，完成后容器收窄、文字淡出、圆环切换为 Material Design
 * 对勾图标并展开；COUI 走官方按钮材质，M3E 走 Material 容器，颜色均由主题角色提供。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConfigRefreshIndicator(modifier: Modifier = Modifier) {
    val state by HookConfigRefreshCoordinator.state.collectAsState()
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

    val accentColor = if (isCoui) {
        cardIconTint(COUITheme.colorScheme.primary)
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
    val checkAlpha by animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f),
    )
    val checkScale by animateFloatAsState(
        targetValue = if (done) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 520f),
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

    val content: @Composable () -> Unit = {
        Row(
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
                        InfiniteProgressIndicator(
                            color = accentColor,
                            size = 20.dp,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        LoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = accentColor,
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
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isCoui) {
                        CouiIcon(
                            painter = painterResource(id = R.drawable.check),
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(
                            painter = painterResource(id = R.drawable.check),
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
        val scheme = COUITheme.colorScheme
        val colors = ButtonDefaults.buttonColorsTransparent(
            color = scheme.secondary.copy(alpha = 0.22f),
            disabledColor = scheme.secondary.copy(alpha = 0.22f),
            contentColor = scheme.labelPrimary,
            disabledContentColor = scheme.labelPrimary,
        )
        CouiButton(
            onClick = {},
            modifier = containerModifier,
            enabled = false,
            pressScaleEnabled = false,
            cornerRadius = 20.dp,
            minWidth = 0.dp,
            minHeight = 0.dp,
            colors = colors,
            insideMargin = PaddingValues(0.dp),
            material = ButtonMaterial.Transparent,
            materialBackdrop = false,
        ) {
            content()
        }
    } else {
        Surface(
            modifier = containerModifier,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
            shape = CircleShape,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            content()
        }
    }
}

@Composable
private fun RefreshIndicatorLabel(isCoui: Boolean, color: androidx.compose.ui.graphics.Color) {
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
