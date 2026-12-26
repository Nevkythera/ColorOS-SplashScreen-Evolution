package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.content.Intent
import android.view.WindowManager
import com.Nevkythera.ColorOSSplashScreenEvolution.R

private const val ACTION_NONE = ""
private const val ACTION_SYSTEMUI = "systemui"
private const val ACTION_REBOOT = "reboot"
private const val ACTION_LAUNCHER = "launcher"

/** 浮层进出场动画时长（毫秒）。 */
private const val OVERLAY_ANIM_MS = 200

/** 窗口级黑色遮罩的最大不透明度。 */
private const val SCRIM_ALPHA = 0.5f

/** 旧版 ViewOverlay 系统栏 scrim 广播action，仅用于一次性清零残留。 */
private const val ACTION_OVERLAY_SCRIM = "com.nevkythera.cse.action.OVERLAY_SCRIM"
private const val EXTRA_OVERLAY_SCRIM_ALPHA = "alpha"

/**
 * 参考 M3E 详细调节 dialog（ColorOsDialogSystemBars）的 scrim 写法：
 * 直接给 Dialog 窗口设置 FLAG_DIM_BEHIND 与 dimAmount，由 WindowManager
 * 合成遮罩，而不是在 Composable 内画全屏 Box 或往 SystemUI 窗口挂 ViewOverlay。
 */
@Composable
private fun RestartDialogSystemBars(progress: Float) {
    var ancestor = LocalView.current.parent
    while (ancestor != null && ancestor !is DialogWindowProvider) ancestor = ancestor.parent
    val window = (ancestor as? DialogWindowProvider)?.window ?: return
    DisposableEffect(window) {
        val previousDim = window.attributes.dimAmount
        val previousDimBehind =
            window.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0
        onDispose {
            window.setDimAmount(previousDim)
            if (!previousDimBehind) window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
    }
    SideEffect {
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(SCRIM_ALPHA * progress.coerceIn(0f, 1f))
    }
}

/**
 * 重启菜单（窗口级 Dialog）：窗口 dim 遮罩 + 居中卡片，点击空白处关闭。
 * 窗口 dim 覆盖应用内容，同时把 alpha 广播给 SystemUI，由系统栏面板层全屏
 * 遮罩窗口压暗状态栏 / 导航栏；二级（选项）→ 三级（确认）带淡入淡出动画。
 *
 * 由宿主无条件组合并传入 [visible]：关闭时能播完整退出动画，且内部状态跨开关保留。
 *
 * @param launcherMode true = 桌面模式：
 *         二级菜单只留「重启桌面」一行 —— 该页所有 hook 都挂在桌面进程，
 *         重启系统界面/重启系统对它毫无意义。默认 false，其余页面零变化。
 * @param onRestartLauncher 桌面模式下点「确认」的回调（由宿主决定怎么杀桌面）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestartOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    onRestartSystemUi: () -> Unit,
    onRebootSystem: () -> Unit,
    launcherMode: Boolean = false,
    onRestartLauncher: () -> Unit = {}
) {
    var pending by remember { mutableStateOf(ACTION_NONE) }

    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = OVERLAY_ANIM_MS, easing = FastOutSlowInEasing),
        label = "restart_overlay"
    )

    // 每次打开都回到「二级：选择重启对象」
    LaunchedEffect(visible) { if (visible) pending = ACTION_NONE }

    // 同步 scrim 强度给 SystemUI：应用窗口 dim 只盖得住应用内容，状态栏 /
    // 导航栏由 SystemUI 的系统栏面板层全屏遮罩窗口压暗（模块未激活时静默降级）。
    val context = LocalContext.current
    fun sendSystemBarScrim(alpha: Float) {
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_OVERLAY_SCRIM)
                    .setPackage("com.android.systemui")
                    .putExtra(EXTRA_OVERLAY_SCRIM_ALPHA, alpha)
            )
        }
    }
    LaunchedEffect(progress) { sendSystemBarScrim(SCRIM_ALPHA * progress) }
    DisposableEffect(Unit) { onDispose { sendSystemBarScrim(0f) } }

    // 完全关闭（且动画归零）后不渲染，避免全屏 Dialog 拦截触摸
    if (!visible && progress == 0f) return

    // 独立 Dialog 窗口 + FLAG_DIM_BEHIND：应用内容由 WindowManager 合成的窗口 dim
    // 压暗，不叠 Composable 黑色 Box（避免双重叠加变过暗）；系统栏由 SystemUI 侧
    // 高 z 序遮罩窗口按同一 alpha 压暗。
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        RestartDialogSystemBars(progress)
        BackHandler(enabled = visible) { onDismiss() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress
                        val s = 0.85f + 0.15f * progress
                        scaleX = s
                        scaleY = s
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.restart_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    AnimatedContent(
                        targetState = pending,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(160)) togetherWith
                                fadeOut(animationSpec = tween(100))
                        },
                        label = "restart_stage"
                    ) { stage ->
                        if (stage == ACTION_NONE) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (launcherMode) {
                                    // 桌面模式：唯一选项「重启桌面」（home_filled 图标）。
                                    RestartOverlayRow(
                                        iconRes = R.drawable.home_filled,
                                        label = stringResource(R.string.restart_launcher),
                                        onClick = { pending = ACTION_LAUNCHER }
                                    )
                                } else {
                                    RestartOverlayRow(
                                        iconRes = R.drawable.ic_restart_systemui,
                                        label = stringResource(R.string.restart_systemui),
                                        onClick = { pending = ACTION_SYSTEMUI }
                                    )
                                    RestartOverlayRow(
                                        iconRes = R.drawable.ic_restart_device,
                                        label = stringResource(R.string.restart_device),
                                        onClick = { pending = ACTION_REBOOT }
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(
                                        when (stage) {
                                            ACTION_REBOOT -> R.string.reboot_confirm_message
                                            ACTION_LAUNCHER -> R.string.restart_launcher_confirm_message
                                            else -> R.string.restart_confirm_message
                                        }
                                    ),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = { pending = ACTION_NONE }) {
                                        Text(stringResource(R.string.dialog_cancel))
                                    }
                                    TextButton(
                                        onClick = {
                                            pending = ACTION_NONE
                                            onDismiss()
                                            when (stage) {
                                                ACTION_REBOOT -> onRebootSystem()
                                                ACTION_LAUNCHER -> onRestartLauncher()
                                                else -> onRestartSystemUi()
                                            }
                                        }
                                    ) {
                                        Text(stringResource(R.string.dialog_confirm))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RestartOverlayRow(
    iconRes: Int,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(text = label, style = MaterialTheme.typography.titleSmall)
        }
    }
}
