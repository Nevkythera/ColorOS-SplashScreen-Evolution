package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import io.github.suqi8.coui.kmp.shader.RuntimeShader
import io.github.suqi8.coui.kmp.shader.asBrush
import io.github.suqi8.coui.kmp.shader.isRuntimeShaderSupported
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

/**
 * v531：ColorOS 17 / miuix OS3 官方「背景特效」——混色流光背景。
 *
 * 端口自 SukiSU-Nova 管理器的 `ui/component/miuix/effect`（其本身标注
 * "Mirrored from compose-miuix-ui example"），即 COUI/miuix 官方默认实现：
 * - [OS3_BG_FRAG] 是官方 GLSL 片元着色器（4 个流光色点 + perlin 噪声去饱和/提亮）；
 * - [Os3BgConfig] 保存官方默认的颜色/坐标/动画参数（手机浅色/深色两套）；
 * - 用 COUI 的 [RuntimeShader] + [asBrush] 生成 brush，逐帧推流 uAnimTime 动画。
 *
 * 与 v529/v530 手写 Canvas 的近似实现相比，这是官方默认参数，颜色更饱满、
 * 混色更自然，解决用户反馈的「太淡 + 颜色单一」。
 */
@Composable
fun Os3MixedBackground(
    modifier: Modifier = Modifier,
    isDark: Boolean,
    dynamic: Boolean = true,
    alpha: Float = 1f,
) {
    if (!isRuntimeShaderSupported()) {
        // 设备不支持 runtime shader：什么都不画，由调用方页面底色兜底。
        Spacer(modifier = modifier)
        return
    }

    val painter = remember { Os3BgPainter() }
    val preset = remember(isDark) { Os3BgConfig.get(isDark) }
    val colorStage = remember { Animatable(0f) }

    // 官方 colorStage 循环：每 colorInterpPeriod*500ms 平滑推进到下一段配色。
    LaunchedEffect(dynamic, preset) {
        if (!dynamic) return@LaunchedEffect
        val animates = preset.colors1 !== preset.colors2 || preset.colors2 !== preset.colors3
        if (!animates) return@LaunchedEffect
        var target = floor(colorStage.value) + 1f
        while (isActive) {
            delay((preset.colorInterpPeriod * 500).toLong().milliseconds)
            colorStage.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 35f),
            )
            target += 1f
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .then(
                Os3BgElement(
                    painter = painter,
                    preset = preset,
                    dynamic = dynamic,
                    colorStage = { colorStage.value },
                    alpha = alpha,
                )
            )
    )
}

/**
 * 官方 OS3 背景默认参数（手机浅色/深色两套）。数值逐字取自 SukiSU-Nova /
 * compose-miuix-ui 示例，未做任何改动。
 */
internal object Os3BgConfig {
    internal class Config(
        val points: FloatArray,
        val colors1: FloatArray,
        val colors2: FloatArray,
        val colors3: FloatArray,
        val colorInterpPeriod: Float,
        val lightOffset: Float,
        val saturateOffset: Float,
        val pointOffset: Float,
    )

    private val points = floatArrayOf(
        0.8f, 0.2f, 1.0f,
        0.8f, 0.9f, 1.0f,
        0.2f, 0.9f, 1.0f,
        0.2f, 0.2f, 1.0f,
    )

    private val PHONE_LIGHT = Config(
        points = points,
        colors1 = floatArrayOf(1.0f, 0.9f, 0.94f, 1.0f, 1.0f, 0.84f, 0.89f, 1.0f, 0.97f, 0.73f, 0.82f, 1.0f, 0.64f, 0.65f, 0.98f, 1.0f),
        colors2 = floatArrayOf(0.58f, 0.74f, 1.0f, 1.0f, 1.0f, 0.9f, 0.93f, 1.0f, 0.74f, 0.76f, 1.0f, 1.0f, 0.97f, 0.77f, 0.84f, 1.0f),
        colors3 = floatArrayOf(0.98f, 0.86f, 0.9f, 1.0f, 0.6f, 0.73f, 0.98f, 1.0f, 0.92f, 0.93f, 1.0f, 1.0f, 0.56f, 0.69f, 1.0f, 1.0f),
        colorInterpPeriod = 5.0f,
        lightOffset = 0.1f,
        saturateOffset = 0.2f,
        pointOffset = 0.2f,
    )

    private val PHONE_DARK = Config(
        points = points,
        colors1 = floatArrayOf(0.2f, 0.06f, 0.88f, 0.4f, 0.3f, 0.14f, 0.55f, 0.5f, 0.0f, 0.64f, 0.96f, 0.5f, 0.11f, 0.16f, 0.83f, 0.4f),
        colors2 = floatArrayOf(0.07f, 0.15f, 0.79f, 0.5f, 0.62f, 0.21f, 0.67f, 0.5f, 0.06f, 0.25f, 0.84f, 0.5f, 0.0f, 0.2f, 0.78f, 0.5f),
        colors3 = floatArrayOf(0.58f, 0.3f, 0.74f, 0.4f, 0.27f, 0.18f, 0.6f, 0.5f, 0.66f, 0.26f, 0.62f, 0.5f, 0.12f, 0.16f, 0.7f, 0.6f),
        colorInterpPeriod = 8.0f,
        lightOffset = 0.0f,
        saturateOffset = 0.17f,
        pointOffset = 0.4f,
    )

    internal fun get(isDark: Boolean): Config = if (isDark) PHONE_DARK else PHONE_LIGHT
}

/**
 * 官方 painter：把 [Os3BgConfig] 参数与逐帧动画时间推入 GLSL uniform。
 * 端口自 SukiSU `BgEffectPainter`。
 */
internal class Os3BgPainter {
    val runtimeShader by lazy {
        RuntimeShader(OS3_BG_FRAG).also { shader ->
            shader.setFloatUniform("uTranslateY", 0f)
            shader.setFloatUniform("uNoiseScale", 1.5f)
            shader.setFloatUniform("uPointRadiusMulti", 1f)
            shader.setFloatUniform("uAlphaMulti", 1f)
        }
    }
    val brush get() = runtimeShader.asBrush()

    private val resolution = FloatArray(2)
    private val bound = FloatArray(4)
    private val colorsBuffer = FloatArray(16)
    private val pointsAnimBuffer = FloatArray(8)

    private var animTime = Float.NaN
    private var cachedColorStage = Float.NaN
    private var cachedPreset: Os3BgConfig.Config? = null
    private var cachedPointsTime = Float.NaN
    private var cachedPointsPreset: Os3BgConfig.Config? = null
    private var presetApplied = false
    private var presetAppliedFor: Os3BgConfig.Config? = null

    fun updateResolution(width: Float, height: Float) {
        if (resolution[0] == width && resolution[1] == height) return
        resolution[0] = width
        resolution[1] = height
        runtimeShader.setFloatUniform("uResolution", resolution)
    }

    fun updateAnimTime(time: Float) {
        if (animTime == time) return
        animTime = time
        runtimeShader.setFloatUniform("uAnimTime", animTime)
    }

    fun updatePointsAnim(time: Float, preset: Os3BgConfig.Config) {
        if (cachedPointsTime == time && cachedPointsPreset === preset) return
        val offset = preset.pointOffset
        var i = 0
        while (i < 4) {
            val srcX = preset.points[i * 3]
            val srcY = preset.points[i * 3 + 1]
            val animX = srcX + sin(time + srcY) * offset
            val animY = srcY + cos(time + animX) * offset
            pointsAnimBuffer[i * 2] = animX
            pointsAnimBuffer[i * 2 + 1] = animY
            i++
        }
        runtimeShader.setFloatUniform("uPointsAnim", pointsAnimBuffer)
        cachedPointsTime = time
        cachedPointsPreset = preset
    }

    fun updateColors(preset: Os3BgConfig.Config, stage: Float) {
        if (cachedPreset === preset && cachedColorStage == stage) return
        val base = stage.toInt()
        val fraction = stage - base
        val start = colorsForCycleIndex(preset, base)
        val end = colorsForCycleIndex(preset, base + 1)
        for (i in 0 until 16) {
            colorsBuffer[i] = start[i] + (end[i] - start[i]) * fraction
        }
        runtimeShader.setFloatUniform("uColors", colorsBuffer)
        cachedPreset = preset
        cachedColorStage = stage
    }

    private fun colorsForCycleIndex(preset: Os3BgConfig.Config, index: Int): FloatArray =
        when (index.mod(4)) {
            1 -> preset.colors1
            3 -> preset.colors3
            else -> preset.colors2
        }

    fun updatePresetIfNeeded(preset: Os3BgConfig.Config) {
        if (presetApplied && presetAppliedFor === preset) return
        runtimeShader.setFloatUniform("uPoints", preset.points)
        runtimeShader.setFloatUniform("uLightOffset", preset.lightOffset)
        runtimeShader.setFloatUniform("uSaturateOffset", preset.saturateOffset)
        presetApplied = true
        presetAppliedFor = preset
    }

    fun updateBound(logoHeight: Float, totalHeight: Float, totalWidth: Float) {
        val heightRatio = logoHeight / totalHeight
        if (totalWidth <= totalHeight) {
            bound[0] = 0f
            bound[1] = 1f - heightRatio
            bound[2] = 1f
            bound[3] = heightRatio
        } else {
            val aspectRatio = totalWidth / totalHeight
            val contentCenterY = 1f - heightRatio / 2f
            bound[0] = 0f
            bound[1] = contentCenterY - aspectRatio / 2f
            bound[2] = 1f
            bound[3] = aspectRatio
        }
        runtimeShader.setFloatUniform("uBound", bound)
    }
}

/** DrawModifierNode 元素：把 painter 的 brush 铺满并逐帧推进动画。 */
private data class Os3BgElement(
    val painter: Os3BgPainter,
    val preset: Os3BgConfig.Config,
    val dynamic: Boolean,
    val colorStage: () -> Float,
    val alpha: Float,
) : ModifierNodeElement<Os3BgNode>() {
    override fun create() = Os3BgNode(painter, preset, dynamic, colorStage, alpha)
    override fun update(node: Os3BgNode) {
        node.painter = painter
        node.preset = preset
        node.dynamic = dynamic
        node.colorStage = colorStage
        node.alpha = alpha
        if (node.playing != dynamic) {
            node.playing = dynamic
            if (dynamic) node.startAnimation() else node.stopAnimation()
        }
        node.invalidateDraw()
    }
}

private class Os3BgNode(
    internal var painter: Os3BgPainter,
    internal var preset: Os3BgConfig.Config,
    internal var dynamic: Boolean,
    internal var colorStage: () -> Float,
    internal var alpha: Float,
) : Modifier.Node(), DrawModifierNode {
    internal var playing: Boolean = dynamic
    private var animationJob: Job? = null
    private var animTime = 0f
    private var startOffset = 0f

    override fun onAttach() {
        if (playing) startAnimation()
    }

    override fun onDetach() {
        animationJob?.cancel()
        animationJob = null
    }

    internal fun startAnimation() {
        animationJob?.cancel()
        startOffset = animTime
        animationJob = coroutineScope.launch {
            val minDelta = 1_000_000_000L / 60L
            val origin = withFrameNanos { it }
            var lastEmit = origin
            while (isActive) {
                val now = withFrameNanos { it }
                if (now - lastEmit < minDelta) continue
                lastEmit = now
                animTime = startOffset + (now - origin) / 1_000_000_000f
                invalidateDraw()
            }
        }
    }

    internal fun stopAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    override fun ContentDrawScope.draw() {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) {
            drawContent()
            return
        }
        painter.updateResolution(w, h)
        // 官方：全屏时画到 0.8*height，普通 0.5*height。本页用作全屏背景 → 0.8。
        val drawHeight = h * 0.8f
        painter.updateBound(drawHeight, h, w)
        painter.updatePresetIfNeeded(preset)
        painter.updateColors(preset, colorStage())
        painter.updateAnimTime(animTime)
        painter.updatePointsAnim(animTime, preset)
        drawRect(painter.brush, alpha = alpha)
        drawContent()
    }
}

/** 官方 OS3 背景 GLSL 片元着色器（逐字取自 SukiSU-Nova OS3BgFrag.kt）。 */
private const val OS3_BG_FRAG = """
uniform vec2 uResolution;
uniform float uAnimTime;
uniform vec4 uBound;
uniform float uTranslateY;
uniform vec3 uPoints[4];
uniform vec2 uPointsAnim[4];
uniform vec4 uColors[4];
uniform float uAlphaMulti;
uniform float uNoiseScale;
uniform float uPointRadiusMulti;
uniform float uSaturateOffset;
uniform float uLightOffset;
vec3 rgb2hsv(vec3 c) {
  vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
  vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
  vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
  float d = q.x - min(q.w, q.y);
  float e = 1.0e-10;
  return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
}
vec3 hsv2rgb(vec3 c) {
  vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
  vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
  return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
}
float hash(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.13);
  p3 += dot(p3, p3.yzx + 3.333);
  return fract((p3.x + p3.y) * p3.z);
}
float perlin(vec2 x) {
  vec2 i = floor(x);
  vec2 f = fract(x);
  float a = hash(i);
  float b = hash(i + vec2(1.0, 0.0));
  float c = hash(i + vec2(0.0, 1.0));
  float d = hash(i + vec2(1.0, 1.0));
  vec2 u = f * f * (3.0 - 2.0 * f);
  return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
}
float gradientNoise(in vec2 uv) {
  return fract(52.9829189 * fract(dot(uv, vec2(0.06711056, 0.00583715))));
}
vec4 main(vec2 fragCoord){
  vec2 vUv = fragCoord/uResolution;
  vUv.y = 1.0-vUv.y;
  vec2 uv = vUv;
  uv -= vec2(0., uTranslateY);
  uv.xy -= uBound.xy;
  uv.xy /= uBound.zw;
  vec4 color = vec4(0.0);
  float noiseValue = perlin(vUv * uNoiseScale + vec2(-uAnimTime, -uAnimTime));
  for (int i = 0; i < 4; i++){
    vec4 pointColor = uColors[i];
    pointColor.rgb *= pointColor.a;
    vec2 point = uPointsAnim[i];
    float rad = uPoints[i].z * uPointRadiusMulti;
    float d = distance(uv, point);
    float pct = smoothstep(rad, 0., d);
    color.rgb = mix(color.rgb, pointColor.rgb, pct);
    color.a = mix(color.a, pointColor.a, pct);
  }
  float oppositeNoise = smoothstep(0., 1., noiseValue);
  color.rgb /= color.a;
  vec3 hsv = rgb2hsv(color.rgb);
  hsv.y = mix(hsv.y, 0.0, oppositeNoise * uSaturateOffset);
  color.rgb = hsv2rgb(hsv);
  color.rgb += oppositeNoise * uLightOffset;
  color.a = clamp(color.a, 0., 1.);
  color.a *= uAlphaMulti;
  color += (10.0 / 255.0) * gradientNoise(fragCoord.xy) - (5.0 / 255.0);
  return vec4(color.rgb * color.a, color.a);
}
"""
