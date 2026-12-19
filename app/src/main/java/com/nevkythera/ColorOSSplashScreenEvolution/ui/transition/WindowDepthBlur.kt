package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 窗口背景模糊半径上限 px（对齐 CSE ThemeSwitchDepthHost 的 24px）。 */
private const val WINDOW_BLUR_MAX_PX = 24f

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * CSE 风格窗口级景深模糊 —— 从 NevaX 同名组件完整迁移，作为**兼容组件**保留。
 *
 * 迁移状态说明（与 NevaX 主集成现状一致）：NevaX 当前主链路已**不接线**本组件。
 * C17 工作区下沉时露出的边距由 [SharedElementSourceTransform] 里的 Compose
 * `Modifier.blur`（连同 scale / alpha）在同一棵 base scene 上完成；窗口级
 * `setBackgroundBlurRadius` 方案曾把窗口背景强制透明、露出裸桌面 / 黑底，且根本模糊不到
 * 下沉的工作区本身，故被废弃。
 *
 * 本文件保留的理由：
 *  - 满足「transition 组件全部迁移」的完整性与未来回落路径；
 *  - 若将来需要「模糊 Activity 之外的桌面层」（Compose blur 只能模糊本窗口绘制树），
 *    这是唯一可行的系统合成器方案；
 *  - 静止态始终恢复为 [pageBackground]，不跟踪系统深色 / Monet 时也不会露黑。
 *
 * 当前无任何调用点；不接线即零运行时副作用。
 */
@Composable
fun WindowDepthBlur(progress: Float, pageBackground: Color) {
    val context = LocalContext.current
    val p = rememberUpdatedState(progress.coerceIn(0f, 1f))
    val bg = rememberUpdatedState(pageBackground)

    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.setBackgroundDrawable(ColorDrawable(bg.value.toArgb()))
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { window?.setBackgroundBlurRadius(0) }
            }
        }
    }

    LaunchedEffect(context) {
        val window = context.findActivity()?.window ?: return@LaunchedEffect
        snapshotFlow { p.value to bg.value }
            .map { (progressValue, color) ->
                val radius = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (progressValue * WINDOW_BLUR_MAX_PX).toInt()
                } else 0
                radius to color
            }
            .distinctUntilChanged()
            .collect { (radius, color) ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radius > 0) {
                    window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                    runCatching { window.setBackgroundBlurRadius(radius) }
                } else {
                    runCatching { window.setBackgroundBlurRadius(0) }
                    window.setBackgroundDrawable(ColorDrawable(color.toArgb()))
                }
            }
    }
}
