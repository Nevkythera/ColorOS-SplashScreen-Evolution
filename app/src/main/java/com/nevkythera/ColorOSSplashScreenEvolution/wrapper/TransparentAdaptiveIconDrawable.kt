package com.Nevkythera.ColorOSSplashScreenEvolution.wrapper

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable

/**
 * 透明背景的 AdaptiveIconDrawable —— 从 RestoreSplashScreen 迁移。
 *
 * 用于"替换图标获取方式"时包裹主题图标，避免 SystemUI 自己的
 * normalizeAndWrapToAdaptiveIcon 对图标二次缩放造成白边/错位。
 *
 * 原项目用 YukiHookAPI 反射访问 AdaptiveIconDrawable 的私有字段，
 * 这里改用标准 Java 反射。
 *
 * ## v242 修复：异形 / 不规则图标「强制放大 + 圆角裁切框 + 黑块」
 *
 * 主题商店的异形图标（不规则轮廓、四周透明）走的是"整张图就是形状"的模型，
 * 而 AdaptiveIconDrawable 走的是"外框里装内容"的模型。旧实现把前景**拉伸填满
 * 整个外框**（`setBounds(0,0,w,h)`），于是：
 *
 *   · **强制放大** —— 图标被拉到和外框等大，比系统原生尺寸明显大一圈；
 *   · **变形** —— 非正方形的前景被非等比拉伸，轮廓走样；
 *   · **圆角矩形裁切框** —— 内容顶到外框边缘后，`mMaskScaleOnly`（系统
 *     自适应图标遮罩，就是圆角方形）的边界就成了肉眼可见的一圈硬边；
 *   · **黑 / 异色块** —— `mLayersBitmap` 由父类按**首次 draw 时**的 bounds
 *     创建，尺寸与后续实际 bounds 不符时 `BitmapShader(CLAMP)` 会把这张
 *     尺寸不对的位图拉伸铺满，边缘像素被 clamp 出来、未清干净的残留像素
 *     直接显形。
 *
 * 现在改为：
 *   1. 内容盒 = `min(w,h) * contentScale`（`contentScale` 取系统自己算出的
 *      归一化比例），**与系统原生尺寸一致**，不再放大；
 *   2. 前景在内容盒内 **FIT_CENTER 等比居中**，绝不拉伸；
 *   3. `mLayersBitmap` **尺寸必须与 bounds 严格一致**，不符就重建；
 *   4. 拿不到图层位图（ROM 改了字段名）时直接把前景画到画布，绝不空白。
 */
class TransparentAdaptiveIconDrawable(
    foregroundDrawable: Drawable,
    /**
     * 系统 `IconNormalizer` 算出的归一化比例（0..1）。
     * 传 1f 表示"按外框原尺寸画"（标准自适应图标的契约）。
     */
    private val contentScale: Float = 1f
) : AdaptiveIconDrawable(ColorDrawable(Color.TRANSPARENT), foregroundDrawable) {

    /**
     * 前景是否**异形 / 不规则图标**（主题商店那种"整张图就是形状"的图标）。
     *
     * 这类图标不是标准的 AdaptiveIconDrawable，只是被我们临时套了自适应外框；
     * 对它们再做圆角矩形裁剪会切出不规则轮廓之外的硬边，必须跳过。
     */
    val irregularForeground: Boolean = runCatching {
        !(foregroundDrawable is AdaptiveIconDrawable ||
            foregroundDrawable.javaClass.name.contains("Adaptive"))
    }.getOrDefault(false)

    private val mLayersShaderField = javaClass.superclass.getDeclaredField("mLayersShader")
        .apply { isAccessible = true }
    private val mCanvasField = javaClass.superclass.getDeclaredField("mCanvas")
        .apply { isAccessible = true }
    private val mLayersBitmapField = javaClass.superclass.getDeclaredField("mLayersBitmap")
        .apply { isAccessible = true }
    private val mPaintField = javaClass.superclass.getDeclaredField("mPaint")
        .apply { isAccessible = true }
    private val mMaskScaleOnlyField = javaClass.superclass.getDeclaredField("mMaskScaleOnly")
        .apply { isAccessible = true }

    private var mLayersShader: Shader?
        get() = runCatching { mLayersShaderField.get(this) as? Shader }.getOrNull()
        set(value) { runCatching { mLayersShaderField.set(this, value) } }

    private val mCanvas: Canvas?
        get() = runCatching { mCanvasField.get(this) as? Canvas }.getOrNull()

    private val mLayersBitmap: Bitmap?
        get() = runCatching { mLayersBitmapField.get(this) as? Bitmap }.getOrNull()

    private val mPaint: Paint?
        get() = runCatching { mPaintField.get(this) as? Paint }.getOrNull()

    private val mMaskScaleOnly: Path?
        get() = runCatching { mMaskScaleOnlyField.get(this) as? Path }.getOrNull()

    /**
     * 继承修改自 AdaptiveIconDrawable.draw：
     * 用透明色清空画布，避免背景图层把主题图标盖住。
     */
    override fun draw(canvas: Canvas) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0 || h <= 0) return

        val fg = foreground
        if (fg == null) {
            // 没有前景（极端情况）→ 交给父类，至少不会画出黑块
            runCatching { super.draw(canvas) }
            return
        }

        val bitmap = ensureLayersBitmap(w, h)
        if (bitmap == null) {
            //   拿不到图层位图（ROM 改了字段 / 尺寸非法）→ 直接把前景等比居中
            //   画到目标画布，保证"看得见图标"，绝不出现空白或黑块。
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            drawForegroundFitted(fg, canvas, w, h)
            canvas.restore()
            return
        }

        if (mLayersShader == null) {
            val c = mCanvas
            if (c == null) {
                canvas.save()
                canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
                drawForegroundFitted(fg, canvas, w, h)
                canvas.restore()
                return
            }
            c.setBitmap(bitmap)
            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

            background?.setBounds(0, 0, w, h)
            background?.draw(c)

            drawForegroundFitted(fg, c, w, h)

            mLayersShader = BitmapShader(
                bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP
            )
            mPaint?.setShader(mLayersShader)
        }
        val path = mMaskScaleOnly
        val paint = mPaint
        if (path != null && paint != null) {
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.drawPath(path, paint)
            canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
        } else {
            // 拿不到遮罩 → 直接把图层位图画上去（透明底，无黑块）
            canvas.drawBitmap(bitmap, bounds.left.toFloat(), bounds.top.toFloat(), null)
        }
    }

    /**
     * 把前景按 **FIT_CENTER 等比居中** 画进内容盒，绝不拉伸。
     *
     * 内容盒尺寸 = `min(w,h) * contentScale`，与系统原生渲染尺寸一致。
     */
    private fun drawForegroundFitted(fg: Drawable, canvas: Canvas, w: Int, h: Int) {
        val box = minOf(w, h) * contentScale.coerceIn(0.1f, 1f)
        val boxSize = box.toInt().coerceAtLeast(1)

        val iw = fg.intrinsicWidth
        val ih = fg.intrinsicHeight

        // 拿不到固有尺寸 → 退化成"填满内容盒"（与旧行为一致，但已受 contentScale 约束）
        if (iw <= 0 || ih <= 0) {
            val left = ((w - boxSize) / 2f).toInt()
            val top = ((h - boxSize) / 2f).toInt()
            fg.setBounds(left, top, left + boxSize, top + boxSize)
            runCatching { fg.draw(canvas) }
            return
        }

        // FIT_CENTER：按较小的一边缩放，保证比例不变、轮廓不走样
        val scale = minOf(boxSize.toFloat() / iw, boxSize.toFloat() / ih)
        val dw = (iw * scale).toInt().coerceAtLeast(1)
        val dh = (ih * scale).toInt().coerceAtLeast(1)
        val left = ((w - dw) / 2f).toInt()
        val top = ((h - dh) / 2f).toInt()
        fg.setBounds(left, top, left + dw, top + dh)
        runCatching { fg.draw(canvas) }
    }

    /**
     * 保证 `mLayersBitmap` 与当前 bounds **严格同尺寸**。
     *
     * 父类只在首次 draw 时按当时的 bounds 创建这张位图；一旦后续 bounds 变化，
     * `BitmapShader(CLAMP)` 就会把旧尺寸的位图拉伸铺满 —— 正是"强制放大 +
     * 边缘 clamp 出黑块"的根源。这里尺寸不符就重建，并清空 shader 缓存。
     */
    private fun ensureLayersBitmap(w: Int, h: Int): Bitmap? {
        val cur = mLayersBitmap
        if (cur != null && cur.width == w && cur.height == h && !cur.isRecycled) return cur
        val fresh = runCatching {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null
        val ok = runCatching { mLayersBitmapField.set(this, fresh) }.isSuccess
        if (!ok) {
            runCatching { fresh.recycle() }
            return null
        }
        runCatching { mLayersShaderField.set(this, null) }
        runCatching {
            (mCanvasField.get(this) as? Canvas)?.setBitmap(null)
        }
        return fresh
    }
}
