package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * ColorOS 17 系统底栏官方矢量图标（v526：从 ONextBox `AppIcons.kt` 搬来）。
 *
 * COUI 图标库（coui-icons 2.1.0 Android 版）的 `COUIIcons.Settings` / `COUIIcons.Info`
 * 是 extended 通用图标，笔画/造型与 ColorOS 17 系统设置/关于页底栏并不一致。
 * ONextBox 的这套矢量是从 ColorOS 17 Settings 反编译还原的系统原生图标，
 * 描边 1.9~2.05dp = normal 粗细，正是底栏"关于/设置"页签该有的观感。
 *
 * 主页保持 [io.github.suqi8.coui.kmp.icon.COUIIcons.Home] 不变（用户要求"除了主页"）。
 */
object C17NavIcons {

    /**
     * ColorOS 17「设置」图标 —— COUI 图标库 Normal 变体：六边形外轮廓 + 中心圆。
     *
     * v529：用户截图明确指出底栏 Settings 不应再用 8 齿齿轮，而应是 COUI 库
     * 「Settings」行的六边形螺帽造型（Normal 粗细）。这里按 24dp 视口重绘：
     * 外轮廓六边形，中心为独立圆孔，两处都用 1.7dp 描边。
     *
     * v530：修正旋转角度 —— COUI 图标库该六边形是 **尖角朝上/朝下**（pointy-top：
     * 12 点与 6 点方向是顶点、9 点与 3 点方向是竖边中点）。v529 从 0° 起算导致
     * 顶点落在左右（平顶），与截图不符；这里起点改为 -90°（顶点正上方）。
     */
    val SettingsOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "C17SettingsOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                val cx = 12f
                val cy = 12f
                val radius = 8.6f
                val degToRad = Math.PI.toFloat() / 180f
                for (i in 0 until 6) {
                    // -90° 起点 → 第一个顶点在正上方，形成 pointy-top 六边形（尖角朝上下）。
                    val angle = (i * 60f - 90f) * degToRad
                    val x = cx + radius * cos(angle)
                    val y = cy + radius * sin(angle)
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                val holeRadius = 2.65f
                val degToRad = Math.PI.toFloat() / 180f
                for (s in 0..16) {
                    val angle = (s * 360f / 16f) * degToRad
                    val x = 12f + holeRadius * cos(angle)
                    val y = 12f + holeRadius * sin(angle)
                    if (s == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
        }.build()
    }

    /** ColorOS 17「关于」图标 —— 描边圆 + 感叹号，normal 粗细。 */
    val InfoOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "C17InfoOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(12f, 3.15f)
                arcToRelative(8.85f, 8.85f, 0f, true, true, 0f, 17.7f)
                arcToRelative(8.85f, 8.85f, 0f, true, true, 0f, -17.7f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.05f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 10.1f)
                verticalLineTo(16.25f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 6.15f)
                arcToRelative(1.15f, 1.15f, 0f, true, true, 0f, 2.3f)
                arcToRelative(1.15f, 1.15f, 0f, true, true, 0f, -2.3f)
                close()
            }
        }.build()
    }
}
