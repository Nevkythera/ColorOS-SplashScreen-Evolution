package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.data.HookConfigRefreshCoordinator
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 顶栏配置刷新状态容器。
 *
 * 刷新中显示文字与圆环，完成后容器收窄、文字淡出、圆环切换为对勾；
 * 颜色全部取自当前主题色板，COUI 与 M3E 的深浅色 / 莫奈配色都会自动跟随。
 */
@Composable
fun ConfigRefreshIndicator(modifier: Modifier = Modifier) {
    val state by HookConfigRefreshCoordinator.state.collectAsState()
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI

    val accentColor = if (isCoui) {
        COUITheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val labelColor = if (isCoui) {
        COUITheme.colorScheme.labelPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val containerColor = if (isCoui) {
        COUITheme.colorScheme.containerThemeHalftone
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
    }

    val refreshing = state == HookConfigRefreshCoordinator.State.REFRESHING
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
        targetValue = if (state == HookConfigRefreshCoordinator.State.DONE) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f),
    )
    val checkScale by animateFloatAsState(
        targetValue = if (state == HookConfigRefreshCoordinator.State.DONE) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 520f),
    )

    val description = if (refreshing) {
        stringResource(R.string.config_refreshing)
    } else {
        stringResource(R.string.config_refresh_done)
    }

    Box(
        modifier = modifier
            .width(targetWidth)
            .height(40.dp)
            .graphicsLayer(alpha = containerAlpha)
            .clip(CircleShape)
            .background(containerColor)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnimatedVisibility(
                visible = refreshing,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Text(
                    text = stringResource(R.string.config_refreshing),
                    color = labelColor,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer(alpha = spinnerAlpha),
                    color = accentColor,
                    strokeWidth = 2.dp,
                )
                Text(
                    text = "✓",
                    color = accentColor,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.graphicsLayer(
                        alpha = checkAlpha,
                        scaleX = checkScale,
                        scaleY = checkScale,
                    ),
                )
            }
        }
    }
}
