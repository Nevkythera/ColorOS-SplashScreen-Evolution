package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import android.app.Activity
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.Nevkythera.ColorOSSplashScreenEvolution.util.ThemeDepthTransition
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch

/**
 * 主题切换景深控制器。
 *
 * [switch] 先播放退出景深（内容缩小 + 背景模糊渐增），动画结束后调用
 * [apply]（写配置 + recreate 全 App）；新 Activity 首帧由 [ThemeSwitchDepthHost]
 * 读取 [ThemeDepthTransition] 标记，反向播放入场动画，形成连续过渡。
 */
fun interface ThemeDepthSwitcher {
    fun switch(apply: () -> Unit)
}

/** 由 [ThemeSwitchDepthHost] 下发；无宿主时为 null，调用方退化为直接执行切换。 */
val LocalThemeDepthSwitcher = compositionLocalOf<ThemeDepthSwitcher?> { null }

/** 景深最小缩放（ONextBox activity 切换口径：缩到 90%）。 */
private const val DEPTH_SCALE_MIN = 0.90f

/** 景深最大模糊半径（px）。 */
private const val DEPTH_BLUR_MAX_PX = 24f

/** scrim 压暗遮罩的最大不透明度：景深最深时压到全黑（100%），recreate 后再从全黑淡入。 */
private const val DEPTH_SCRIM_MAX_ALPHA = 1.0f

/**
 * 主题切换景深宿主 —— 只在 MainActivity 包住主内容。
 *
 * 实现口径参考 ONextBox 的 activity 景深切换：
 *  - 退出：整个内容层 scale 1.0 → 0.90，同时 RenderEffect 模糊 0 → 24px；
 *  - 入场：recreate 后新 Activity 从 0.90 + 24px 反向恢复；
 *  - 两者用进程级 [ThemeDepthTransition] 衔接，spring 参数与 AOSP / 共享转场一致。
 *
 * 注意：缩放/模糊作用在 graphicsLayer 绘制层，不改变布局测量，因此不会影响
 * 卡片分割线、Pager 位置或任何点击命中区域。
 */
@Composable
fun ThemeSwitchDepthHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 必须在创建 Animatable 前消费：recreate 后的首帧就要处于景深状态，避免闪一下正常画面。
    val consumeEnter = remember { ThemeDepthTransition.consumeEnter() }
    // progress: 1f = 正常；0f = 景深（缩小 + 模糊）。
    val progress = remember { Animatable(if (consumeEnter) 0f else 1f) }

    LaunchedEffect(consumeEnter) {
        if (consumeEnter) {
            progress.animateTo(1f, spring(dampingRatio = 1f, stiffness = 100f))
        }
    }

    val p = progress.value.coerceIn(0f, 1f)
    val scale = DEPTH_SCALE_MIN + (1f - DEPTH_SCALE_MIN) * p
    val blurPx = (1f - p) * DEPTH_BLUR_MAX_PX
    // scrim 不透明度随进度连贯插值：正常态 0，景深最深 DEPTH_SCRIM_MAX_ALPHA。
    val scrimAlpha = (1f - p) * DEPTH_SCRIM_MAX_ALPHA
    // 缩小后四周露出的底色 —— 取当前主题背景，避免露出系统桌面 / 黑边留白。
    val baseColor = if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        COUITheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.background
    }

    // 窗口背景模糊：与内容层模糊叠加，强化景深感（Android S+ 有效）。
    LaunchedEffect(p) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val window = (context as? Activity)?.window
            runCatching { window?.setBackgroundBlurRadius(blurPx.toInt()) }
        }
    }
    DisposableEffect(context) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { (context as? Activity)?.window?.setBackgroundBlurRadius(0) }
            }
        }
    }

    val switcher = remember(scope, progress) {
        ThemeDepthSwitcher { apply ->
            scope.launch {
                progress.animateTo(0f, spring(dampingRatio = 1f, stiffness = 100f))
                // 先标记再 recreate：recreate 会销毁当前 scope，标记必须在此之前落地。
                ThemeDepthTransition.markEnter()
                apply()
            }
        }
    }

    CompositionLocalProvider(LocalThemeDepthSwitcher provides switcher) {
        // 最底层：主题背景色垫底。内容缩到 0.90 后左右两侧露出的就是它，
        // 而不是窗口透明区（系统桌面 / 黑边）—— 这就是用户说的「背景留白」根因。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(baseColor)
        ) {
            // 中间层：内容缩放 + 模糊。绘制层变换，不改测量与命中区域。
            //
            // 缩放与模糊必须拆成两个独立的 graphicsLayer，并显式锁定缩放中心：
            //  1. scale 层只做 scaleX/scaleY，transformOrigin 固定为 TransformOrigin.Center。
            //     共享转场接入后，content() 内部多了常驻 chrome 层与 leash 窗口层，它们各自
            //     带 graphicsLayer；若把 scale 和 renderEffect 塞进同一层，blur 的 CLAMP 边界
            //     会改变该层有效绘制区，使默认 Center 的 pivot 相对内容漂移 —— 表现为下沉时
            //     「缩放中心不正确」（内容偏向一侧缩小而非以屏幕中心为轴）。显式 Center +
            //     独立层可让轴心稳定在内容正中，与共享转场其它层的 transformOrigin 口径一致。
            //  2. blur 单独一层，只负责 RenderEffect，不参与任何几何变换。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin.Center
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                renderEffect = if (blurPx >= 0.5f) {
                                    android.graphics.RenderEffect
                                        .createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                                        .asComposeRenderEffect()
                                } else {
                                    null
                                }
                            }
                        }
                ) {
                    content()
                }
            }

            // 最上层：scrim 压暗遮罩，覆盖全屏（含两侧露出的底色）。
            // alpha 随进度连贯插值，与缩放/模糊完全同步；正常态 alpha=0 不拦截点击。
            if (scrimAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                )
            }
        }
    }
}
