package com.Nevkythera.ColorOSSplashScreenEvolution.util

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.palette.graphics.Palette
import kotlin.math.roundToInt

/**
 * 图形工具类 —— 从 RestoreSplashScreen 的 `GraphicUtils` 精简迁移。
 *
 * 仅保留"绘制图标圆角 / 缩小图标 / 替换图标获取方式 / 替换背景颜色"所需的
 * 四个方法，去掉 MIUI 大图标、图标包、单独配置应用等无关逻辑。
 */
object GraphicUtils {

    
    /**
     * 把 Drawable 画成 `size×size` 位图（**不修改传入的 Drawable**）。
     *
     * 与 [toSampleBitmap] 同款做法 —— 在**克隆副本**上设置 bounds 并绘制，原对象零改动。
     *
     * 当该 Drawable 正是**屏幕上正在显示的
     * 应用图标**（`createIconBitmap` 钩子的入参就是它）时，在原对象上写 bounds 会污染其
     * 共享 ConstantState，导致返回后图标渲染残缺 / 加载不出来。
     * 克隆失败时退回 `BitmapDrawable` 的原位图（只读，无副作用），再不行返回
     * 一张空位图（保证调用方拿到非 null，不影响后续流程）。
     */
    fun drawable2Bitmap(drawable: Drawable, size: Int): Bitmap {
        //   输出一律是 size×size、**透明底**（不画任何背景色）。
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        if (size <= 0) return bitmap

        // ---- BitmapDrawable 分支：必须**归一化到 size×size** ----
        //
        //   这里不能直接 `return drawable.bitmap` 把原图**原样**交还 ——
        //   那样尺寸完全不受 size 控制。标准自适应图标侥幸没事（系统给的图
        //   通常就等于 mIconBitmapSize），但**主题商店的异形/不规则图标**
        //   会出问题：
        //     · 原图若小于 size → 系统按 iconSize 显示时**强制放大**（糊、变形）；
        //     · 原图若大于 size → 只显示左上角一块（被裁切）；
        //     · 原图若自带不透明底 → 直接露出**黑色 / 异色背景块**。
        //   故等比缩放居中绘制到 size×size，尺寸、比例、透明区全部受控。
        if (drawable is BitmapDrawable) {
            val src = runCatching { drawable.bitmap }.getOrNull()
            if (src != null && src.width > 0 && src.height > 0) {
                val canvas = Canvas(bitmap)
                drawScaledToSquare(canvas, src, size)
                canvas.setBitmap(null)
                return bitmap
            }
            // 取不到内部位图 → 往下走通用 Drawable 分支
        }

        val canvas = Canvas(bitmap)
        // 克隆后再画：首选 constantState.newDrawable()，退回 mutate()
        val clone = runCatching {
            drawable.constantState?.newDrawable()?.mutate()
        }.getOrNull() ?: runCatching {
            drawable.mutate().constantState?.newDrawable()?.mutate()
        }.getOrNull()
        if (clone != null) {
            try {
                clone.alpha = 255
                clone.colorFilter = null
                clone.setBounds(0, 0, size, size)
                clone.draw(canvas)
            } catch (_: Throwable) {
                // 克隆绘制失败 → 保留空白（透明）位图，调用方仍可拿到合法对象
            } finally {
                runCatching { if (clone !== drawable) clone.callback = null }
            }
        }
        canvas.setBitmap(null)
        return bitmap
    }

    /**
     * 同上，但支持指定**内容盒**尺寸：画布仍是 `size×size`，内容只占
     * `box×box`（居中）。
     *
     * 用于复刻系统 `createIconBitmap(Drawable, float scale, int size)` 的语义 ——
     * 系统本意就是把图标画在 `size` 画布的 `size*scale` 内容盒里，必须按此
     * scale 绘制，否则等于凭空放大 `1/scale` 倍。
     */
    fun drawable2Bitmap(drawable: Drawable, size: Int, contentScale: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        if (size <= 0) return bitmap
        val box = (size * contentScale.coerceIn(0.1f, 1f)).roundToInt().coerceAtLeast(1)

        if (drawable is BitmapDrawable) {
            val src = runCatching { drawable.bitmap }.getOrNull()
            if (src != null && src.width > 0 && src.height > 0) {
                val canvas = Canvas(bitmap)
                drawScaledToSquare(canvas, src, size, box)
                canvas.setBitmap(null)
                return bitmap
            }
        }

        val canvas = Canvas(bitmap)
        val clone = runCatching {
            drawable.constantState?.newDrawable()?.mutate()
        }.getOrNull() ?: runCatching {
            drawable.mutate().constantState?.newDrawable()?.mutate()
        }.getOrNull()
        if (clone != null) {
            try {
                clone.alpha = 255
                clone.colorFilter = null
                val iw = clone.intrinsicWidth
                val ih = clone.intrinsicHeight
                if (iw > 0 && ih > 0) {
                    val scale = minOf(box.toFloat() / iw, box.toFloat() / ih)
                    val dw = (iw * scale).roundToInt().coerceAtLeast(1)
                    val dh = (ih * scale).roundToInt().coerceAtLeast(1)
                    val left = ((size - dw) / 2f).roundToInt()
                    val top = ((size - dh) / 2f).roundToInt()
                    clone.setBounds(left, top, left + dw, top + dh)
                } else {
                    val pad = ((size - box) / 2f).roundToInt()
                    clone.setBounds(pad, pad, pad + box, pad + box)
                }
                clone.draw(canvas)
            } catch (_: Throwable) {
                // 克隆绘制失败 → 保留空白（透明）位图，调用方仍可拿到合法对象
            } finally {
                runCatching { if (clone !== drawable) clone.callback = null }
            }
        }
        canvas.setBitmap(null)
        return bitmap
    }

    /**
     * 把源位图**等比缩放、居中**绘制到 `size×size` 画布的 `box×box` 内容盒。
     *
     * 用 FIT_CENTER（`min(scaleX, scaleY)`）而不是拉伸填满：
     *   - 异形/不规则图标的**比例与透明轮廓必须原样保留**，否则就是"变形 + 糊"；
     *   - 四周留透明边，绝不补齐任何背景色 —— 透明即"没有"，避免黑块。
     * 源图已经等于内容盒尺寸时直接 1:1 画（零重采样、最清晰）。
     *
     * @param box 内容盒边长；缺省等于 `size`（铺满，标准自适应图标的契约）
     */
    private fun drawScaledToSquare(canvas: Canvas, src: Bitmap, size: Int, box: Int = size) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val target = box.coerceIn(1, size)
        if (src.width == target && src.height == target) {
            val pad = ((size - target) / 2f).roundToInt()
            canvas.drawBitmap(src, pad.toFloat(), pad.toFloat(), paint)
            return
        }
        val scale = minOf(target.toFloat() / src.width, target.toFloat() / src.height)
        val dw = (src.width * scale).roundToInt().coerceAtMost(target)
        val dh = (src.height * scale).roundToInt().coerceAtMost(target)
        val left = ((size - dw) / 2f)
        val top = ((size - dh) / 2f)
        canvas.drawBitmap(
            src,
            android.graphics.Rect(0, 0, src.width, src.height),
            android.graphics.RectF(left, top, left + dw, top + dh),
            paint
        )
    }

    
    /**
     * 在**独立副本**上采样图标，绝不改动传入的 Drawable。
     *
     * ## 修复：「取色器导致 SplashScreen 图标加载不出来」
     *
     * 不能对传入的 Drawable 直接做 `setBounds / alpha / colorFilter` 再在
     * `finally` 里还原 —— 看似无副作用，实测仍会破坏图标显示，原因有三：
     *
     *  1. **共享 ConstantState**：`AdaptiveIconDrawable` / 应用图标 Drawable 的
     *     `constantState` 常被**多个 Drawable 实例共享**（PackageManager 缓存、
     *     IconView、我们自己的引用是同一份状态）。对其中一个实例 `setBounds`
     *     会写进共享状态，连带把**正在屏幕上的图标** bounds 改掉 → 图标渲染残缺
     *     或直接消失；
     *  2. **绘制期被改**：取色在后台线程跑，而该 Drawable 可能正被 UI 线程绘制，
     *     `setBounds` 与之竞态 = 未定义行为（自适应图标尤其明显：前景/背景层
     *     尺寸对不上）；
     *  3. **`AdaptiveIconDrawable.draw()` 会重算内部 layer bounds**，还原 bounds
     *     参数并不能还原它内部已经重算过的中间状态。
     *
     * 修法：**先克隆一个 Drawable 再画**，原对象一个字节都不碰。
     * 克隆优先走 `constantState.newDrawable()`（同一 ConstantState 派生新实例，
     * 状态彼此独立）；拿不到再退到 `Drawable.mutate()`（断开关联）后克隆；
     * 两者都不可用时**放弃采样**（返回 null，让调用方回退默认色）——
     * 宁可取不到色，也不能把用户的图标画坏。
     *
     * @param drawable   源图标（**本方法不会修改它**）
     * @param targetSize 采样边长（px）
     * @return 采样位图；无法在副本上采样时返回 null
     */
    fun toSampleBitmap(drawable: Drawable, targetSize: Int = 64): Bitmap? {
        // ① 克隆：constantState.newDrawable() —— 首选，派生独立实例
        val clone: Drawable? = runCatching {
            val st = drawable.constantState
            st?.newDrawable()?.mutate()     // mutate() 确保与 ConstantState 断开关联
        }.getOrNull()
            // ② 退路：对原对象 mutate() 后（此时已断开共享）再取 constantState 克隆
            ?: runCatching {
                drawable.mutate().constantState?.newDrawable()?.mutate()
            }.getOrNull()
            // ③ 再退路：极少数 Drawable 无 ConstantState（如纯自定义实现），
            //    直接拿原引用 —— 但**只在无 state 时**才可能安全（无共享状态可破坏）
            ?: runCatching { if (drawable.constantState == null) drawable else null }.getOrNull()

        if (clone == null) {
            // 宁可放弃采样，也不碰原 Drawable
            return null
        }

        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        return try {
            clone.alpha = 255
            clone.colorFilter = null
            clone.bounds = android.graphics.Rect(0, 0, targetSize, targetSize)
            clone.draw(canvas)
            canvas.setBitmap(null)
            out
        } catch (t: Throwable) {
            runCatching { canvas.setBitmap(null) }
            runCatching { out.recycle() }
            null
        } finally {
            // 只回收**副本**，原 Drawable 全程未被触碰
            runCatching { if (clone !== drawable) clone.callback = null }
        }
    }

    /**
     * 绘制图标圆角（使用 BitmapShader）。
     *
     * @param bitmap        待绘制圆角的 Bitmap
     * @param cornerRadius  圆角半径（px）
     * @param shrinkTrigger 若图标尺寸小于此数值则放大图标（低分辨率图标放大），
     *                      传 0 表示不放大。对齐 RestoreSplashScreen 的
     *                      GraphicUtils#roundBitmapByShader(bitmap, roundDegree, shrinkTrigger)。
     * @return 绘制圆角后的 Bitmap，输入为 null 时返回 null
     */
    fun roundBitmapByShader(bitmap: Bitmap?, cornerRadius: Float, shrinkTrigger: Int = 0): Bitmap? {
        if (bitmap == null) return null

        val targetBitmap =
            Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(targetBitmap).drawRoundRect(
            RectF(0F, 0F, bitmap.width.toFloat(), bitmap.height.toFloat()),
            cornerRadius,
            cornerRadius,
            Paint().apply {
                isAntiAlias = true
                shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
        )

        // 低分辨率图标放大（尺寸小于 shrinkTrigger 时放大 1.7 倍）
        if (bitmap.width < shrinkTrigger) {
            val enlarged = Bitmap.createBitmap(
                (bitmap.width * 1.7).toInt(),
                (bitmap.width * 1.7).toInt(),
                Bitmap.Config.ARGB_8888
            )
            Canvas(enlarged).drawBitmap(
                targetBitmap,
                (enlarged.width * 0.5 - bitmap.width * 0.5).toFloat(),
                (enlarged.height * 0.5 - bitmap.height * 0.5).toFloat(),
                null
            )
            return enlarged
        }
        return targetBitmap
    }

    /**
     * 按给定路径裁剪位图，输出同尺寸透明底副本。
     *
     * 用于 G2 连续圆角：路径由调用方构造（优先 ColorOS Oplus 平滑圆角，
     * 失败降级超椭圆）。用 `drawPath + BitmapShader` 而非 `clipPath + drawBitmap`：
     * 前者带抗锯齿、边缘平滑，且不受 clipPath 对 path 方向的限制；不碰输入位图。
     * rate=100% 时调用方传入的路径本身即为正圆/超椭圆。
     */
    fun roundBitmapByPath(bitmap: Bitmap?, path: Path): Bitmap? {
        if (bitmap == null) return null
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        try {
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            })
        } finally {
            canvas.setBitmap(null)
        }
        return out
    }

    /**
     * 根据 Bitmap 获取背景颜色（主色提取）。
     *
     * @param bitmap 从中获取颜色的图片
     * @param isLight 是否为浅色模式
     */
    fun getBgColor(bitmap: Bitmap, isLight: Boolean): Int {
        val hsv = FloatArray(3)
        val color = Palette.from(bitmap).maximumColorCount(8).generate()
            .getDominantColor(Color.parseColor(if (isLight) "#F5F5F5" else "#1C2833"))
        Color.colorToHSV(color, hsv)
        if (isLight) {
            hsv[1] = hsv[1] - 0.4f // 减小饱和度
            hsv[2] = hsv[2] + 0.2f // 增大明度
        } else {
            hsv[1] = hsv[1] - 0.2f // 减小饱和度
            hsv[2] = hsv[2] - 0.7f // 减小明度
        }
        return Color.HSVToColor(hsv)
    }

    }
