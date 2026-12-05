package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline as AndroidOutline
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** ColorOS NEW_G2 path, used when the platform exposes Oplus path adapters. */
internal object ColorOsPopupSmoothShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = AndroidPath()
        val radius = with(density) { 28.dp.toPx() }
        val rect = RectF(0f, 0f, size.width, size.height)
        if (!addOplusSmoothRoundRect(path, rect, radius)) {
            path.addRoundRect(rect, radius, radius, AndroidPath.Direction.CCW)
        }
        return Outline.Generic(path.asComposePath())
    }
}

/** Miniature popup preview shape used by the appearance page. */
internal object ColorOsPopupPreviewShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = AndroidPath()
        val radius = with(density) { 19.dp.toPx() }
        val rect = RectF(0f, 0f, size.width, size.height)
        if (!addOplusSmoothRoundRect(path, rect, radius)) {
            path.addRoundRect(rect, radius, radius, AndroidPath.Direction.CCW)
        }
        return Outline.Generic(path.asComposePath())
    }
}

internal fun addOplusSmoothRoundRect(
    path: AndroidPath,
    rect: RectF,
    radius: Float,
    weight: Float = 2.5f,
): Boolean = runCatching {
    val adapterClass = Class.forName("com.oplus.graphics.OplusPathAdapter")
    val adapter = adapterClass
        .getConstructor(AndroidPath::class.java, Int::class.javaPrimitiveType)
        .newInstance(path, 1)
    val directionClass = AndroidPath.Direction::class.java
    val rectMethod = runCatching {
        adapterClass.getMethod(
            "addSmoothRoundRect",
            RectF::class.java,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            directionClass,
        )
    }.getOrNull()
    if (rectMethod != null) {
        rectMethod.invoke(adapter, rect, radius, radius, weight, AndroidPath.Direction.CCW)
    } else {
        adapterClass.getMethod(
            "addSmoothRoundRect",
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            directionClass,
        ).invoke(
            adapter,
            rect.left,
            rect.top,
            rect.right,
            rect.bottom,
            radius,
            radius,
            weight,
            AndroidPath.Direction.CCW,
        )
    }
    true
}.getOrDefault(false)

/**
 * v556：外观预览弹窗材质。
 *
 * 原版依赖 ONextBox 私有的 `ColorOsSpotlightRenderer` / ShadowEdge RuntimeShader，
 * 这里只保留预览必需的圆角、描边与 Oplus 平滑圆角路径；引导流程不需要完整弹窗运动材质。
 */
@SuppressLint("NewApi")
internal class ColorOsPopupMaterialView(
    context: Context,
    private val darkTheme: Boolean,
    private val cornerRadiusDp: Float = 28f,
    private val outlineEnabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") private val spotlightEnabled: Boolean = true,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (darkTheme) 0xFF19191B.toInt() else 0xFFFDFDFE.toInt()
    }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density.coerceAtLeast(1f)
        color = if (darkTheme) 0x24FFFFFF else 0x14000000
    }
    private val drawRect = RectF()

    init {
        setWillNotDraw(false)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: AndroidOutline) {
                val radius = cornerRadiusDp * density
                val applied = runCatching {
                    val adapterClass = Class.forName("com.oplus.graphics.OplusOutlineAdapter")
                    val adapter = adapterClass
                        .getConstructor(AndroidOutline::class.java, Int::class.javaPrimitiveType)
                        .newInstance(outline, 1)
                    adapterClass.getMethod(
                        "setSmoothRoundRect",
                        Rect::class.java,
                        Float::class.javaPrimitiveType,
                        Float::class.javaPrimitiveType,
                    ).invoke(adapter, Rect(0, 0, view.width, view.height), radius, 2.5f)
                    true
                }.getOrDefault(false)
                if (!applied) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
                outline.alpha = 1f
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = cornerRadiusDp * density
        drawRect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(drawRect, radius, radius, fillPaint)
        if (outlineEnabled && width > 0 && height > 0) {
            val inset = (edgePaint.strokeWidth / 2f).roundToInt().toFloat()
            drawRect.set(inset, inset, width - inset, height - inset)
            canvas.drawRoundRect(drawRect, radius, radius, edgePaint)
        }
    }
}
