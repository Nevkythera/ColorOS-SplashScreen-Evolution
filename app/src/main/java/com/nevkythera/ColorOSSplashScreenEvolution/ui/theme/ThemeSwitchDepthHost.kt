package com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme

import android.app.Activity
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
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.blurWithOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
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
    // 窗口容器尺寸：作为缩放平移补偿的唯一尺寸来源。绝不能用 content() 内部缩放层的
    // GraphicsLayerScope.size —— 共享转场开启时，content() 里有常驻离屏层（chrome 的
    // ModulateAlpha graphicsLayer、leash 窗口层），它们会改变缩放层首帧的绘制边界；
    // 首帧 consumeEnter() 命中、progress 从 0 起播时读到的是被污染的 size（0 或偏移值），
    // 平移补偿就失效，内容以 (0,0) 为轴贴着左上角缩小。关闭共享转场时没有这些层，
    // size 正常 —— 正是用户观测到的「开关共享转场决定锚点是否正常」。窗口尺寸不受子树影响。
    val windowSize = LocalWindowInfo.current.containerSize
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
            // 缩放锚点必须落在屏幕正中。这里以 TopStart(0,0) 为轴缩放 s，内容从 (0,0)
            // 缩到 (0,0)-(s·W,s·H)，再整体平移 ((1-s)·W/2, (1-s)·H/2) 即精确居中。
            //
            // 关键：W/H 必须取 [windowSize]（LocalWindowInfo.containerSize，窗口级尺寸），
            // 绝不能取本层 DrawScope/GraphicsLayerScope.size —— 后者是「本层实际绘制边界」，
            // 共享转场开启时 content() 内的常驻离屏层（chrome ModulateAlpha、leash 窗口层）
            // 会把这个边界撑大或偏移，首帧读到的 size 就不再是干净的屏幕尺寸，补偿量随之错误，
            // 内容以 (0,0) 为轴贴左上缩小。关闭共享转场时没有这些层，size 恰好正确 —— 这正是
            // 「开关共享转场决定锚点是否正常」的根因。窗口尺寸不受子树绘制边界影响，两个主题一致。
            //
            // 模糊单独用 blurWithOverflow（Compose 原生 blur + 全屏边界溢出 buffer），不参与几何变换。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                        // 窗口级尺寸算居中补偿，不受 content() 内共享转场离屏层污染。
                        translationX = (1f - scale) * windowSize.width / 2f
                        translationY = (1f - scale) * windowSize.height / 2f
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx >= 0.5f) {
                                Modifier.blurWithOverflow(blurPx.dp)
                            } else Modifier,
                        )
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
