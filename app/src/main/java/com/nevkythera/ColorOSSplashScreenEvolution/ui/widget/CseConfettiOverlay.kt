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
 * 粒子统一从标题下方（距底部 [bottomInsetFraction]）以抛物线向上抛撒，
 * 不再从四面八方进入。坐标按帧实时换算，不依赖任何图片/Lottie 资源。
 */
@Composable
fun CseConfettiOverlay(
    modifier: Modifier = Modifier,
    bottomInsetFraction: Float = 0.22f,
) {
    val particles = remember {
        val palette = listOf(
            Color(0xFFFF5A6E),
            Color(0xFFFFC93C),
            Color(0xFF4FC3F7),
            Color(0xFF66BB6A),
            Color(0xFFBA68C8),
            Color(0xFFFF8A65),
        )
        List(96) {
            ConfettiParticle(
                spread = (Random.nextFloat() - 0.5f) * 2f,
                launchSpeed = 0.42f + Random.nextFloat() * 0.5f,
                driftSpeed = (Random.nextFloat() - 0.5f) * 0.62f,
                size = 8f + Random.nextFloat() * 14f,
                spin = (Random.nextFloat() - 0.5f) * 9f,
                rotation = Random.nextFloat() * 360f,
                delayMillis = Random.nextFloat() * 260f,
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
        val origin = Offset(size.width * 0.5f, size.height * (1f - bottomInsetFraction))
        val gravity = size.height * 1.15f
        particles.forEach { particle ->
            val activeMillis = elapsedMillis - particle.delayMillis
            if (activeMillis <= 0f) return@forEach
            val t = activeMillis / 1000f
            if (t > 4.2f) return@forEach

            val vy = particle.launchSpeed * size.height
            val x = origin.x + particle.driftSpeed * size.width * t +
                sin(t * 7f + particle.spread * 3f) * size.width * 0.012f
            val y = origin.y - vy * t + 0.5f * gravity * t * t
            if (y > origin.y + size.height * 0.12f && t > 0.6f) return@forEach

            val fade = ((4.2f - t) / 1.2f).coerceIn(0f, 1f)
            rotate(particle.rotation + particle.spin * t) {
                drawRect(
                    color = particle.color.copy(alpha = fade),
                    topLeft = Offset(x, y),
                    size = Size(particle.size, particle.size * 0.62f),
                )
            }
        }
    }
}

private data class ConfettiParticle(
    /** 横向发射散布，-1..1。 */
    val spread: Float,
    /** 相对屏高的初速度，越大抛得越高。 */
    val launchSpeed: Float,
    /** 相对屏宽的横向速度。 */
    val driftSpeed: Float,
    val size: Float,
    val spin: Float,
    val rotation: Float,
    val delayMillis: Float,
    val color: Color,
)
