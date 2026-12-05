package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.sin
import kotlin.random.Random

/**
 * 完成页撒花的兜底层：视频解码失败时仍然给出可感知的庆祝效果。
 *
 * 不依赖任何图片/Lottie 资源，纯 Compose 绘制。粒子走归一化坐标，
 * 因此在不同屏幕尺寸上覆盖整页；动画按帧时间推进，暂停/重组不会跳变。
 */
@Composable
fun CseConfettiOverlay(modifier: Modifier = Modifier) {
    val particles = remember {
        val palette = listOf(
            Color(0xFFFF5A6E),
            Color(0xFFFFC93C),
            Color(0xFF4FC3F7),
            Color(0xFF66BB6A),
            Color(0xFFBA68C8),
            Color(0xFFFF8A65),
        )
        List(80) {
            ConfettiParticle(
                x = Random.nextFloat(),
                y = -Random.nextFloat() * 1.4f,
                speed = 0.00016f + Random.nextFloat() * 0.00026f,
                drift = (Random.nextFloat() - 0.5f) * 0.00007f,
                size = 9f + Random.nextFloat() * 15f,
                spin = (Random.nextFloat() - 0.5f) * 0.008f,
                angle = Random.nextFloat() * 360f,
                color = palette[Random.nextInt(palette.size)],
            )
        }
    }
    var elapsedMillis by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            elapsedMillis = (withFrameNanos { it } - start) / 1_000_000f
        }
    }
    Canvas(modifier = modifier) {
        val t = elapsedMillis
        if (t <= 0f) return@Canvas
        particles.forEach { particle ->
            val y = particle.y + particle.speed * t
            if (y > 1.15f) return@forEach
            val sway = sin(t / 620f + particle.x * 12f) * 0.012f
            val x = particle.x + particle.drift * t + sway
            rotate(particle.angle + particle.spin * t) {
                drawRect(
                    color = particle.color,
                    topLeft = Offset(x * size.width, y * size.height),
                    size = Size(particle.size, particle.size * 0.62f),
                )
            }
        }
    }
}

private data class ConfettiParticle(
    val x: Float,
    val y: Float,
    val speed: Float,
    val drift: Float,
    val size: Float,
    val spin: Float,
    val angle: Float,
    val color: Color,
)
