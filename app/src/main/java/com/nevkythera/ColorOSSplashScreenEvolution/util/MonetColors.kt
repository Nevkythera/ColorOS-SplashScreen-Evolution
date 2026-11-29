package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.graphics.Bitmap
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * 莫奈（Material You）风格取色器 —— 取代旧的 "HSV 压饱和度" 取色器。
 *
 * ## 为什么旧的取色器"很奇怪"
 *
 * 旧实现是 `Palette.getDominantColor()` 拿一个"面积最大的颜色"，然后在 **HSV** 空间硬调：
 * 饱和度强行抬到 0.30（灰度图标凭空造一个色相）、明度夹到 0.45~0.92，
 * 背景再把饱和度压到 0.10~0.22。问题在于 **HSV 是感知不均匀空间**：
 * 同一个 `S=0.18`，在黄色上看着很脏、在蓝色上几乎就是白的。
 * 于是"每个应用取出来的背景都怪怪的、彼此风格不统一"。
 *
 * ## 莫奈真正怎么做的
 *
 * Material You 的取色分两步，本类完整复刻这两步：
 *
 * ### 1. 选 seed（种子色）
 *
 * 不是取"面积最大"的颜色，而是**评分**选出最适合做主题源的色相
 * （对齐 `MaterialColorUtilities` 的 `Score` 算法）：
 *   - 丢掉透明像素、近黑（L*<12）、近白（L*>96）、以及彩度不足（C*<10）的像素；
 *   - 按色相分 36 桶（10°/桶）累计面积；
 *   - 每桶得分 = **彩度分**（高斯，目标 C*≈48，太灰不讨喜、太刺眼也不行）
 *     × **面积分**（`√proportion`，主色有优势但不压死配色）；
 *   - 黄绿区间（15°~105°）观感偏差，轻微降权（Google 同样处理）；
 *   - 拿不出有彩像素（纯灰度图标）→ 返回 `null`，由调用方用 [DEFAULT_SEED]（莫奈默认蓝）。
 *
 * ### 2. 由 seed 生成 tonal palette
 *
 * 在 **CIELCh(ab)**（感知均匀空间）里固定色相，独立指定亮度与彩度：
 *
 * | 角色 | L* | C* | 说明 |
 * |---|---|---|---|
 * | 背景（浅） | 97 → 90 | 3 → 16 | 随 [backgroundFromSeed] 的 `strength` 插值 |
 * | 背景（暗） | 16 → 24 | 4 → 18 | 同上 |
 * | 强调色（浅） | 44.0 | 46.0 | 对应 tonal palette 的 tone 40 |
 * | 强调色（暗） | 80.0 | 40.0 | 对应 tonal palette 的 tone 80 |
 *
 * 因为是在感知均匀空间里定的 L 星与 C 星，**不同色相得到的目标色亮度、彩度观感一致** ——
 * 这正是莫奈主题"换壁纸但整体调性不变"的原因。
 *
 * ### gamut 收敛
 *
 * 指定的 (L*, C*, h) 可能落在 sRGB 色域之外（例如高彩度的青色）。
 * 做法是**固定 L* 与色相、逐步降低彩度**直到落回色域 —— 与 Monet 的
 * gamut mapping 同思路，绝不做 RGB 逐通道 clamp（那会改变色相）。
 */
object MonetColors {

    /** 莫奈在源图无彩色时的默认种子色（Material Color Utilities 的同款蓝）。 */
    const val DEFAULT_SEED: Int = 0xFF4285F4.toInt()

    private const val SAMPLE_SIZE = 64
    private const val HUE_BUCKETS = 36
    private const val BUCKET_DEG = 360.0 / HUE_BUCKETS

    // ---- CIELab (D65) 白点 ----
    private const val XN = 0.95047
    private const val YN = 1.0
    private const val ZN = 1.08883

    // =====================================================================
    // 1. seed 选取
    // =====================================================================

    /**
     * 从图标位图里选出莫奈风格的 **seed（种子色）**。
     *
     * @param areaExponent 面积权重指数：`score = 彩度分 × population^areaExponent`。
     *   默认 0.5（√proportion，即 MCU 的原版权重），适合**图标**这类"主色就是
     *   品牌色"的小样本；**壁纸**要传更大的值（如 0.85）——壁纸的大面积背景
     *   （蓝天、青色海面）才是系统莫奈的种子来源，而高彩度像素常聚集在画面
     *   局部的小物件上（绿裙子、红花），√ 权重会让局部高彩度小物件压过大
     *   面积背景，取出和系统完全不同的颜色。
     * @return seed 的 ARGB（不透明）；源图无有效有彩像素时返回 `null`
     */
    fun seedFromBitmap(src: Bitmap?, areaExponent: Double = 0.5): Int? {
        if (src == null || src.width <= 0 || src.height <= 0) return null
        val bmp = runCatching {
            Bitmap.createScaledBitmap(src, SAMPLE_SIZE, SAMPLE_SIZE, true)
        }.getOrNull() ?: return null

        return runCatching {
            val px = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
            bmp.getPixels(px, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
            val scored = scoreSeed(px, areaExponent)
            scored
        }.onFailure {
            // 采样失败不能影响启动窗口，交给调用方兜底
        }.getOrNull().also {
            if (bmp !== src) runCatching { bmp.recycle() }
        }
    }

    /**
     * 像素级评分：复刻 Material Color Utilities 的 `Score` 思路。
     */
    private fun scoreSeed(px: IntArray, areaExponent: Double): Int? {
        val count = IntArray(HUE_BUCKETS)
        val sumC = DoubleArray(HUE_BUCKETS)
        val sumL = DoubleArray(HUE_BUCKETS)
        var total = 0

        for (argb in px) {
            // 透明 / 半透明像素：图标外的空白，不参与取色
            if ((argb ushr 24) and 0xFF < 200) continue
            val lab = argbToLab(argb)
            val l = lab[0]
            // 近黑、近白：抗锯齿与底衬，不是"颜色"
            if (l < 12.0 || l > 96.0) continue
            val c = hypot(lab[1], lab[2])
            // 彩度不足：灰像素，不能代表品牌色
            if (c < 10.0) continue
            val hue = ((Math.toDegrees(kotlin.math.atan2(lab[2], lab[1]).toDouble())) + 360.0) % 360.0
            val b = (hue / BUCKET_DEG).toInt().coerceIn(0, HUE_BUCKETS - 1)
            count[b]++
            sumC[b] += c
            sumL[b] += l
            total++
        }
        if (total == 0) return null

        var best = -1
        var bestScore = -1.0
        for (b in 0 until HUE_BUCKETS) {
            if (count[b] == 0) continue
            val proportion = count[b].toDouble() / total.toDouble()
            val avgC = sumC[b] / count[b]
            // 彩度分：目标 C*≈48（莫奈 seed 的典型彩度），偏离两侧都扣分；
            // 再乘一个"彩度下限系数"（C*<30 明显打折），否则大面积的低彩度
            // 底衬会压过品牌色，取色结果退化成旧的"面积最大色"。
            val chromaScore = exp(-((avgC - 48.0).pow(2.0)) / (2.0 * 22.0 * 22.0)) *
                (avgC / 30.0).coerceAtMost(1.0)
            // 面积分：面积权重指数由调用方定（图标 √proportion，壁纸偏面积主导）
            val areaScore = proportion.pow(areaExponent)
            var score = chromaScore * areaScore
            // 黄绿区间观感偏差（Google 同样降权）
            val hueDeg = b * BUCKET_DEG
            if (hueDeg >= 15.0 && hueDeg <= 105.0) score *= 0.72
            if (score > bestScore) {
                bestScore = score
                best = b
            }
        }
        if (best < 0) return null

        val hueDeg = best * BUCKET_DEG + BUCKET_DEG / 2.0
        val c = (sumC[best] / count[best]).coerceIn(24.0, 60.0)
        val l = (sumL[best] / count[best]).coerceIn(42.0, 62.0)
        return lchToArgb(l, c, hueDeg)
    }

    // =====================================================================
    // 2. tonal palette
    // =====================================================================

    /**
     * 由 seed 生成**背景色**：浅色接近白、暗色接近黑，只带一点点 seed 的色相。
     *
     * ## 为什么 `strength` 要同时驱动亮度与彩度
     *
     * 只调彩度是没用的：**L\*≈96 这么亮的位置，sRGB 色域非常窄**（蓝、红等色相
     * 的可用彩度上限只有 5~8）。实测把 C\* 从 6 拉到 24，蓝色背景**完全不变**
     * （一直是 `#F3F3FE`）—— 因为每次都被 gamut 收敛拉回去了。
     *
     * 所以浓度越高 → 背景**略深**（L\* 97→90，色域变宽、能容纳更多彩度）
     * + **染色更强**（C\* 3→16）。
     *
     * ## 为什么彩度用「统一目标值 + 色域截断」，而不是「按色域比例」
     *
     * 早期版本按 `色域上限 × ratio` 取彩度，结果**各色相浓淡差得离谱**：
     * 绿色方向 L\*=91 处色域上限有 100+，红色只有 12，于是绿背景爆成 `#DEEBBD`、
     * 红背景却只有 `#F7DFE5`（几乎白）。CIELab 里 C\* 就是感知彩度，比例法等于
     * **给宽色域色相偷偷加浓**。
     *
     * 改成对所有色相**同一个目标 C\***，超出色域的才被 [maxChromaAt] 截断。
     * 实测 100% 时各色相实际 C\* 落在 13.9~16.0（红 14.9 / 橙 13.9 / 其余 16.0），
     * 观感终于统一；红橙这类窄色域方向自然取到上限，不会因为"比例不够"而发白。
     *
     * @param strength 染色浓度 0~1（0 = 接近中性，1 = 明显染色）
     */
    fun backgroundFromSeed(seed: Int, dark: Boolean, strength: Float): Int {
        val s = strength.coerceIn(0f, 1f)
        val hue = hueOf(seed)
        val (l, targetC) = if (dark) {
            (DARK_L_START + (DARK_L_END - DARK_L_START) * s) to
                (DARK_C_START + (DARK_C_END - DARK_C_START) * s)
        } else {
            (LIGHT_L_START + (LIGHT_L_END - LIGHT_L_START) * s) to
                (LIGHT_C_START + (LIGHT_C_END - LIGHT_C_START) * s)
        }
        // 目标彩度超出该色相在当前亮度的色域时，由色域上限截断（不改变色相）。
        val c = targetC.coerceAtMost(maxChromaAt(l, hue))
        return lchToArgb(l, c, hue)
    }

    /** 背景亮度区间：浓度 0 → 1 时 L* 的变化范围（越浓越深，色域越宽）。 */
    private const val LIGHT_L_START = 97.0
    private const val LIGHT_L_END = 90.0
    private const val DARK_L_START = 16.0
    private const val DARK_L_END = 24.0

    /**
     * 背景**目标彩度**区间：浓度 0 → 1 时 C* 的变化范围。
     *
     * 对所有色相一视同仁，超出色域的才在 [backgroundFromSeed] 里被截断。
     */
    private const val LIGHT_C_START = 3.0
    private const val LIGHT_C_END = 16.0
    private const val DARK_C_START = 4.0
    private const val DARK_C_END = 18.0

    /**
     * 求 (L\*, hue) 在 sRGB 色域内的**最大可用彩度**（二分）。
     *
     * 有了它，"染色浓度"才能按色域比例取值，而不是写死一个对所有色相都不公平的绝对值。
     */
    fun maxChromaAt(l: Double, hDeg: Double): Double {
        val rad = Math.toRadians(hDeg)
        var lo = 0.0
        var hi = 150.0
        repeat(28) {
            val mid = (lo + hi) / 2.0
            if (inGamut(labToLinearRgb(l, mid * cos(rad), mid * sin(rad)))) lo = mid else hi = mid
        }
        return lo
    }

    /**
     * 由 seed 生成**强调色**（供加载指示器 / 几何色块染色）。
     * 对应 tonal palette 的 tone 40（浅）/ tone 80（暗）。
     */
    fun accentFromSeed(seed: Int, dark: Boolean): Int {
        val hue = hueOf(seed)
        return if (dark) lchToArgb(80.0, 40.0, hue) else lchToArgb(44.0, 46.0, hue)
    }

    // =====================================================================
    // 2b. 锁屏键盘用的 tonal 角色（v403）
    // =====================================================================
    //
    // 这些角色**不读系统 dynamicColorScheme**——那套是「莫奈强调色」（运行时
    // 由 SystemUI 把墙纸色塞进 framework 的 attr），锁屏 PIN 键盘直接引它会
    // 跟系统主题互相打架、且我们拿不到 SystemUI 内部的 attr 解析结果。
    //
    // 这里统一走 Material 3 的 tonal 规范：固定色相（来自 seed），
    // 亮度 / 彩度在 CIELCh 里按 tone 定死——即「种子色派生」：
    //
    // | 角色           | tone(浅) | tone(暗) | C*  | 对应 Material 3 角色        |
    // |---|---|---|---|---|
    // | 键面（容器）   | 94 | 30 | 10 | surface-container           |
    // | 按压（容器）   | 92 | 36 | 14 | surface-container-high      |
    // | 数字/图标      | 10 | 95 | 4  | on-surface                  |
    //
    /** 键面（surface-container）：tone 94 / 30。 */
    fun surfaceContainerFromSeed(seed: Int, dark: Boolean): Int =
        tonalFromSeed(seed, dark, 94.0, 30.0, 10.0)

    /** 按压态键面（surface-container-high）：tone 92 / 36。 */
    fun pressedContainerFromSeed(seed: Int, dark: Boolean): Int =
        tonalFromSeed(seed, dark, 92.0, 36.0, 14.0)

    /** 数字/文字/图标（on-surface）：tone 10 / 95。 */
    fun onSurfaceFromSeed(seed: Int, dark: Boolean): Int =
        tonalFromSeed(seed, dark, 10.0, 95.0, 4.0)

    /** 按键禁用态内容（on-surface 降透明度前的基色）：tone 30 / 80。 */
    fun disabledContentFromSeed(seed: Int, dark: Boolean): Int =
        tonalFromSeed(seed, dark, 30.0, 80.0, 4.0)

    /**
     * v424：error 角色（图案错误 / 密码指示器错误态）——M3E 规范 error
     * 调色板：**固定色相 25°**（与种子色无关，错误必须是"那个红"），
     * tone 40（浅）/ 80（暗），C* 60。
     */
    fun errorFromSeed(dark: Boolean): Int =
        if (dark) lchToArgb(80.0, 48.0, 25.0) else lchToArgb(40.0, 60.0, 25.0)

    /**
     * v424：outline 角色（图案空点环 / 分隔线）——M3E outline：tone 50（浅）/
     * 60（暗），低彩度 C* 8，随种子色相微偏，保持与整体 Monet 调子一致。
     */
    fun outlineFromSeed(seed: Int, dark: Boolean): Int =
        tonalFromSeed(seed, dark, 50.0, 60.0, 8.0)

    /**
     * v424：success 角色（图案正确 / 指纹匹配）——M3E 无 success 角色，
     * 取 tertiary 思路：种子色相 +120°，tone 40（浅）/ 80（暗），C* 48。
     */
    fun successFromSeed(seed: Int, dark: Boolean): Int {
        val hue = (hueOf(seed) + 120.0) % 360.0
        return if (dark) lchToArgb(80.0, 40.0, hue) else lchToArgb(40.0, 48.0, hue)
    }

    /**
     * v412：primary（种子色派生的**有彩**角色）：tone 30 / 75，C* 56。
     *
     * 一路试过来：
     *   · on-surface（tone 10 / 95，C* 4）→ 彩度压到 4，看着就是纯黑纯白，
     *     完全没有莫奈痕迹；
     *   · 标准 primary（tone 40 / 80，C* 48）→ 用户仍嫌"太淡"。
     * 所以再往深压一档、彩度也提上去：
     *   · 浅色模式 → tone 30（明显更深、更浓）
     *   · 深色模式 → tone 75（比 80 深一档，但在深色键面上仍清晰可读）
     */
    fun primaryFromSeed(seed: Int, dark: Boolean): Int =
        tonalFromSeed(seed, dark, 30.0, 75.0, 56.0)

    /**
     * v412：把系统给的 primary 按上面的 tone 重新定调。
     * 保住系统那套的**色相**（这才是"取色"的来源），只把亮度和彩度
     * 按我们自己的标准重算——不然拿到的是 ColorOS 那版偏淡的 primary。
     */
    fun retone(argb: Int, dark: Boolean): Int {
        val hue = hueOf(argb)
        val l = if (dark) 75.0 else 30.0
        return lchToArgb(l, 56.0.coerceAtMost(maxChromaAt(l, hue)), hue)
    }

    /** 通用：固定 seed 色相、按 tone(L*) + 目标彩度定色（超出 sRGB 色域则降彩度）。 */
    fun tonalFromSeed(
        seed: Int,
        dark: Boolean,
        lightTone: Double,
        darkTone: Double,
        chroma: Double
    ): Int {
        val hue = hueOf(seed)
        val l = if (dark) darkTone else lightTone
        return lchToArgb(l, chroma.coerceAtMost(maxChromaAt(l, hue)), hue)
    }

    fun hueOf(argb: Int): Double {
        val lab = argbToLab(argb)
        return ((Math.toDegrees(kotlin.math.atan2(lab[2], lab[1]).toDouble())) + 360.0) % 360.0
    }

    /** v427：取颜色的 CIELCh 彩度 C*（感知饱和度），供跨亮度复用同源彩度。 */
    fun chromaOf(argb: Int): Double {
        val lab = argbToLab(argb)
        return kotlin.math.hypot(lab[1], lab[2])
    }

    // =====================================================================
    // 3. 色彩空间：sRGB <-> CIELab <-> CIELCh，含 gamut 收敛
    // =====================================================================

    /**
     * 在感知均匀空间里定色：**固定 L* 与色相，必要时降低彩度**直到落回 sRGB 色域。
     *
     * 绝不逐通道 clamp —— 那会改变色相（青色会被 clamp 成偏蓝）。
     */
    fun lchToArgb(l: Double, c: Double, hDeg: Double): Int {
        val rad = Math.toRadians(hDeg)
        var cur = c
        repeat(28) {
            val rgb = labToLinearRgb(l, cur * cos(rad), cur * sin(rad))
            if (inGamut(rgb)) return argbFromLinear(rgb)
            cur *= 0.9
        }
        // 极端情况：退化成同亮度的中性灰，保证一定返回合法颜色
        return argbFromLinear(labToLinearRgb(l, 0.0, 0.0))
    }

    fun argbToLab(argb: Int): DoubleArray {
        val r = srgbToLinear(((argb ushr 16) and 0xFF).toDouble() / 255.0)
        val g = srgbToLinear(((argb ushr 8) and 0xFF).toDouble() / 255.0)
        val b = srgbToLinear((argb and 0xFF).toDouble() / 255.0)

        val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / XN
        val y = (0.2126729 * r + 0.7151522 * g + 0.0721750 * b) / YN
        val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / ZN

        val fx = labF(x)
        val fy = labF(y)
        val fz = labF(z)
        return doubleArrayOf(116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz))
    }

    fun labToLinearRgb(l: Double, a: Double, b: Double): DoubleArray {
        val fy = (l + 16.0) / 116.0
        val fx = fy + a / 500.0
        val fz = fy - b / 200.0

        val x = labFInv(fx) * XN
        val y = labFInv(fy) * YN
        val z = labFInv(fz) * ZN

        return doubleArrayOf(
            3.2404542 * x - 1.5371385 * y - 0.4985314 * z,
            -0.9692660 * x + 1.8760108 * y + 0.0415560 * z,
            0.0556434 * x - 0.2040259 * y + 1.0572252 * z
        )
    }

    private fun argbFromLinear(rgb: DoubleArray): Int {
        val r = (linearToSrgb(rgb[0].coerceIn(0.0, 1.0)) * 255.0).toInt().coerceIn(0, 255)
        val g = (linearToSrgb(rgb[1].coerceIn(0.0, 1.0)) * 255.0).toInt().coerceIn(0, 255)
        val b = (linearToSrgb(rgb[2].coerceIn(0.0, 1.0)) * 255.0).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    }

    private fun inGamut(rgb: DoubleArray, eps: Double = 1e-4): Boolean =
        rgb[0] >= -eps && rgb[0] <= 1.0 + eps &&
            rgb[1] >= -eps && rgb[1] <= 1.0 + eps &&
            rgb[2] >= -eps && rgb[2] <= 1.0 + eps

    private fun labF(t: Double): Double =
        if (t > 0.008856) Math.cbrt(t) else (7.787 * t) + (16.0 / 116.0)

    private fun labFInv(t: Double): Double {
        val t3 = t * t * t
        return if (t3 > 0.008856) t3 else (t - 16.0 / 116.0) / 7.787
    }

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double =
        if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
}
