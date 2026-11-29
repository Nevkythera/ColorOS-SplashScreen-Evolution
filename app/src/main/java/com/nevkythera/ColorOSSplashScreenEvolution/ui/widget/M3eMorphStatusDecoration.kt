package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import android.util.Log
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.floor
import kotlin.random.Random

private const val TAG_UI = "CSE"

/**
 * 首页「已激活」高亮卡片的 **M3E 几何图形加载动画**（v497 新增，
 * v498 修启动崩溃，v499 修「完全看不到图形」，v500 镜像到右侧，
 * v501 定位改到卡片最右侧正中心再左移 4dp，
 * v502 形变时间对齐安卓原生 650ms，
 * v503 图形缩小 1/4、右移 2dp、变形前停留 8000ms、旋转再慢一半，
 * v504 定位改到右下角、取色改四态映射，
 * v505 取色改用种子色按 navigation bar 色块配置派生、旋转再慢一半、
 *      变形动画快一半）。
 * v513 取色改为直接读导航栏图标背景色块 `secondaryContainer`（深/浅随主题切换）；
 *      相位改由进程级单调时钟 `wizardNowMs()` 推导，消除切页重挂载导致的「顿」。
 * v515 起始形状随机化：进程级只随机一次（打开应用时按槽位抽取并缓存），切页重挂载不重抽、
 *      不跳相位；三个控件（关于页大/小图形、首页 StatusCard）各占一个槽位独立随机，
 *      但都不随切页刷新。
 *
 * ### 为什么自己画，而不用 material3 的 `LoadingIndicator`
 * 官方 `LoadingIndicator` 的三组时序写死、无法通过参数改：
 *   - 全局旋转 4666ms/圈；
 *   - 每次形变 650ms（spring 约 650ms 到位，剩余时间 dwell 空等）；
 *   - 形变时额外叠加 `+90°` 的 `morphRotation`，导致切换瞬间旋转被加速。
 * 这里复用同一套官方形状数据
 * （[LoadingIndicatorDefaults.IndeterminateIndicatorPolygons] + [Morph]）自行驱动。
 *
 * ### 需求的落实
 *  1. **只在卡片内、超出裁切**：[drawBehind] 画在卡片 background 之上、
 *     文字之下；调用方更外层的 `.clip(...)` 会裁掉所有溢出绘制。
 *     `drawBehind` 不参与布局测量，大控件不会把卡片撑高。
 *  2. **旋转恒定、与形变完全解耦**：[GLOBAL_ROTATION_DURATION_MS] +
 *     [LinearEasing]，唯一数据源是 `rotationState`，**绝不引用 morphPhase**，
 *     也不恢复官方切换时叠加的 `+90° morphRotation`。因此「变形前停留 /
 *     变形中 / 不切换」三种状态下旋转速度完全一致。v505 把周期在 v503 的
 *     9332ms 基础上再翻一倍到 18664ms/圈，即**旋转速度再慢一半**。
 *  3. **变形前停留 8000ms + 变形动画 325ms**：相位 `0 → morphs.size`
 *     连续线性推进，每段 [MORPH_SEGMENT_MS] = [MORPH_DWELL_MS] (8000)
 *     + [MORPH_ANIM_DURATION_MS] (325，v505 把原生 650ms 快一半)。
 *     段首 8000ms 内 t 恒为 0（形状停住），段尾 325ms 把剩余进度重映射
 *     到 0→1 插值到下一形状并套 [easeInOutCubic]。周期末尾 wrap 回第 0 对，
 *     首尾形状天然衔接，不跳变。
 *  4. **取色**（v512+）：由调用方经 `ui.theme.m3eSeedTint` 传入「导航栏图标背景色块
 *     `secondaryContainer` 的实际颜色」——直接读 `MaterialTheme.colorScheme.secondaryContainer`
 *     （深/浅随主题自动切换），不再用种子色重新派生。这里只做透明度合成 [DECORATION_ALPHA]。
 *
 * ### v498 崩溃修复（重要，别再改回去）
 * v497 把形状数据放在 `private object MorphShapes` 里，并把 `BOUND_SAMPLES`
 * 声明在 `SHAPE_BOUNDS` **之后**。Kotlin `object` 按声明顺序执行 `<clinit>`，
 * 于是 `SHAPE_BOUNDS = measureUnifiedBounds(...)` 读 `BOUND_SAMPLES` 时字段
 * 仍是 null → `array-length` 抛 NPE → `ExceptionInInitializerError` →
 * 首页 `StatusCard` 一组合就 FC。DEX 实证：读在 clinit 第 51 条、赋值在第 155 条。
 *
 * 现在改为**函数内懒加载 + 局部采样数组 + 全链路兜底**：
 *  - 不存在任何静态初始化顺序依赖，[loadMorphGeometry] 只在 composition 时
 *    通过 [remember] 调一次；
 *  - 形状库 API 差异 / `Morph` 构造异常 / 数值异常一律被 [runCatching] 吞掉，
 *    降级为「不画装饰」，**不会再让 App 崩溃**；
 *  - draw 阶段同样包一层，首帧异常后永久跳过绘制，不打日志风暴。
 *
 * ### v499 不可见修复
 * `buildMorphPath` 的 `scale = baseSize / span` 会把形状归一到 `baseSize` 大，
 * v498 却把 `baseSize` 传成了 `radius`(105dp)，图形实际只有 105dp 直径；
 * 而中心偏移仍按 105dp 半径外推，图形被推到卡片外，只剩约 6×16dp 的一角。
 * 现改为传完整直径 `shapeSize`，可见面积从 ~94dp² 回到 ~4563dp²。
 * 另外：形状库加载失败时不再静默返回 `this`，改画零依赖的旋转方块兜底；
 * 首帧打一次几何自检日志；装饰 alpha 0.5 → 0.72。
 *
 * ### v501 ~ v504 时序与定位
 *  - v501：位置改为「卡片最右侧正中心」再向左 4dp。
 *  - v502：形变时间对齐原生 `MorphIntervalMillis=650`（数值取自
 *    `material3-android:1.4.0-alpha16` 的 `LoadingIndicatorKt` 常量池：
 *    `GlobalRotationDurationMillis=4666`、`MorphIntervalMillis=650l`）；
 *    旋转速度不变，且明确不恢复官方切换时的 `+90°` 加速。
 *  - v503：图形 210→157.5dp、切换间隔 8000ms、旋转 4666→9332ms/圈。
 *  - v504：位置改到「卡片右下角，再向左上各 2dp」
 *    （`cx = size.width - 2dp`、`cy = size.height - 2dp`）。
 *
 * ### v505 本轮调整
 *  - **旋转再慢一半**：9332 → **18664ms/圈**（[GLOBAL_ROTATION_DURATION_MS]）。
 *  - **变形动画快一半**：650 → **325ms**（[MORPH_ANIM_DURATION_MS]）；
 *    变形前停留 [MORPH_DWELL_MS] 仍 8000ms，一段总长 8325ms。
 *  - 取色改为种子色派生（见需求 4），不再读强调色角色。
 *  - 其余硬编码原样保留：157.5dp 控件、右下角左上 2dp、alpha 0.72、
 *    MIN_SPAN、[easeInOutCubic] 曲线、裁切与兜底逻辑。
 *
 * 与 xposed 侧的 `MorphShapeView` 完全独立：那边是给启动遮罩用的
 * Android Canvas View、保持官方默认时序；这边是纯 Compose UI 组件，
 * 两边互不引用、互不影响。
 */
@Composable
fun Modifier.m3eMorphStatusDecoration(
    tint: Color,
    alpha: Float = DECORATION_ALPHA
): Modifier {
    // 重绘触发器：仅用于驱动 drawBehind 每帧重绘。真实动画相位改由「进程级单调时钟」
    // [wizardNowMs] 推导，与组合 / 分页刷新导致的重挂载解耦 → 由本控件所在的 HomePage 切页
    // 重挂载（MainScreen 第 294 行 pager key 重建子树）后相位从全局时钟续算，不再跳回初始态
    // （消除「顿」，与关于页 M3eWizardFigures 同款修复，v513）。
    val transition = rememberInfiniteTransition(label = "status_card_morph")
    val tickState: State<Float> = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(16, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "status_tick"
    )

    // 形状数据只在 composition 时加载一次；失败 → null → 本 Modifier 退化为 no-op。
    val geometry = remember { loadMorphGeometry() }

    // shapeCount 恒 >= 1，保证周期不为 0（Compose 不允许 0 时长）。
    val shapeCount = (geometry?.morphs?.size ?: 1).coerceAtLeast(1)

    // v514：每次加载本控件抽一个随机起始形状索引 —— 不再固定从第 0 个图形开始播放。
    // v515：进程级随机一次（槽位 2 = 首页 StatusCard），打开应用时抽、切页不重抽。
    // 只平移形状索引，形变 / 旋转的时间相位仍由 wizardNowMs 全局时钟续算，切页不「顿」。
    val shapeStart = rememberRandomShapeStart(2, shapeCount)

    val path = remember { Path() }
    val paintColor = tint.copy(alpha = tint.alpha * alpha)

    // 无论形状数据是否加载成功都挂 draw 层：成功画 M3E 形变，失败画一个
    // 不依赖 shapes 库的旋转方块兜底 ——「看不到图形」不会再因为形状库异常
    // 而变成静默消失。所有 composable 调用点保持无条件执行。
    return this.drawBehind {
        if (DRAW_DISABLED.get()) return@drawBehind
        runCatching {
            // 进程级单调时钟（毫秒）：切页重挂载后从这里续算相位，动画不再跳回初始态（消除「顿」）。
            val now = wizardNowMs()
            // ① 旋转：v505 在 v503 的 9332ms/圈基础上再慢一半 → 18664ms/圈，匀速，全程与形变解耦。
            //    停留 / 切换期间速度严格一致；官方切换时叠加的 morphRotation 会让旋转加速，这里明确不恢复。
            val rotation = ((now % GLOBAL_ROTATION_DURATION_MS) / GLOBAL_ROTATION_DURATION_MS.toFloat()) * 360f
            // ② 形变：每段 = 变形前停留 8000ms + 变形动画 325ms（v505 快一半）。相位匀速推进，
            //    段内 dwell / morph 的拆分在 drawMorphShape 里完成。总周期 = MORPH_SEGMENT_MS * 形状数。
            val totalMorphMs = MORPH_SEGMENT_MS.toLong() * shapeCount
            val morphPhase = ((now % totalMorphMs).toFloat() / totalMorphMs) * shapeCount
            // 触发每帧重绘：读取 tickState 即订阅其每帧变化 → drawBehind 每帧重跑（相位由全局时钟推导）。
            tickState.value

            val shapeSize = SHAPE_SIZE_DP.dp.toPx()
            val radius = shapeSize / 2f
            // v504：位置 = 卡片右下角顶点，再向左上各 2dp。
            // cx 取右边界内收 2dp，cy 取下边界内收 2dp；图形左侧 / 上方
            // 超出卡片的部分由 clip 裁掉，卡片里只露出左上一块弧。
            // 旋转轴 pivot 与图形中心一致，切换 / 旋转都以该点为轴。
            val shift = POSITION_SHIFT_DP.dp.toPx()
            val cx = size.width - shift
            val cy = size.height - shift

            if (geometry == null || geometry.morphs.isEmpty()) {
                drawFallbackShape(path, paintColor, cx, cy, radius, rotation)
            } else {
                drawMorphShape(
                    geometry = geometry,
                    path = path,
                    color = paintColor,
                    morphPhase = morphPhase,
                    shapeStart = shapeStart,
                    rotation = rotation,
                    shapeSize = shapeSize,
                    cx = cx,
                    cy = cy
                )
            }

            if (DRAW_LOGGED.compareAndSet(false, true)) {
                Log.d(
                    TAG_UI,
                    "m3e_morph draw size=${size.width}x${size.height} " +
                        "shape=$shapeSize center=($cx, $cy) " +
                        "geometry=${geometry?.morphs?.size ?: 0} alpha=$alpha " +
                        "bounds=${geometry?.bounds?.contentToString() ?: "null"}"
                )
            }
        }.onFailure { t ->
            if (DRAW_DISABLED.compareAndSet(false, true)) {
                Log.w(TAG_UI, "m3e_morph draw failed, decoration disabled", t)
            }
        }
    }
}

/**
 * 形状库异常时的兜底：用纯 Compose [Path] 画一个旋转方块，零第三方依赖，
 * 位置 / 尺寸 / 取色与正常分支完全一致，超出卡片同样被 clip 裁切。
 */
private fun DrawScope.drawFallbackShape(
    path: Path,
    color: Color,
    cx: Float,
    cy: Float,
    radius: Float,
    rotation: Float
) {
    path.rewind()
    path.moveTo(cx - radius, cy - radius)
    path.lineTo(cx + radius, cy - radius)
    path.lineTo(cx + radius, cy + radius)
    path.lineTo(cx - radius, cy + radius)
    path.close()
    rotate(degrees = rotation, pivot = Offset(cx, cy)) {
        drawPath(path = path, color = color)
    }
}

private fun DrawScope.drawMorphShape(
    geometry: MorphGeometry,
    path: Path,
    color: Color,
    morphPhase: Float,
    /** v514：随机起始形状索引，把形状序列整体平移，使每次加载从不同图案开始。 */
    shapeStart: Int,
    rotation: Float,
    shapeSize: Float,
    cx: Float,
    cy: Float
) {
    val morphs = geometry.morphs
    val count = morphs.size
    // 相位到达 count 的瞬间 clamp 到最后一段末尾，避免 idx 越界。
    val phase = morphPhase.coerceIn(0f, count.toFloat() - 0.0001f)
    val step = floor(phase)
    // v514：段内进度（local / t / 停留 / 形变时序）完全不变，仅把「当前形状」按随机
    // 起点在序列里平移 → 起始图案随机，动画节奏 / 相位连续，切页不「顿」。
    val idx = (step.toInt().coerceIn(0, count - 1) + shapeStart) % count
    val local = phase - step
    // v505：每段拆成「变形前停留 8000ms」+「变形动画 325ms」（原生 650ms 快一半）。
    // 停留段 t 恒为 0（形状停在 morphs[idx] 起点），变形段把剩余进度
    // 重新映射到 0→1 再插值，动画时长严格等于 325ms。
    // rotation 与本计算无关，停留 / 切换期间旋转速度恒定。
    val dwellRatio = MORPH_DWELL_MS.toFloat() / MORPH_SEGMENT_MS
    val t = if (local < dwellRatio) {
        0f
    } else {
        easeInOutCubic((local - dwellRatio) / (1f - dwellRatio))
    }

    // 控件做大，中心落在卡片右下角（再左上各 2dp）；溢出部分由卡片
    // clip 裁掉，于是卡片里只露出图形左上那一块弧，随形变与旋转变化。
    // v499：baseSize 必须传完整直径 shapeSize（而非 radius）。
    // scale = baseSize / span 会把形状归一到 baseSize 大，传 radius 会让
    // 实际图形只有一半大，却仍按完整半径外推中心 → 只剩 6×16dp 的一角。
    val morph = morphs[idx]
    val nxt = (idx + 1) % count
    val centers = geometry.centers
    val fitX = centers[idx * 2] + (centers[nxt * 2] - centers[idx * 2]) * t
    val fitY = centers[idx * 2 + 1] + (centers[nxt * 2 + 1] - centers[idx * 2 + 1]) * t

    buildMorphPath(
        path = path,
        cubics = morph.asCubics(t),
        ccx = fitX,
        ccy = fitY,
        baseSize = shapeSize,
        cx = cx,
        cy = cy,
        bounds = geometry.bounds
    )

    rotate(degrees = rotation, pivot = Offset(cx, cy)) {
        drawPath(path = path, color = color)
    }
}

/** 把 [Cubic] 列表按统一包围盒缩放、按插值中心平移后写入 Compose [Path]。 */
internal fun buildMorphPath(
    path: Path,
    cubics: List<Cubic>,
    ccx: Float,
    ccy: Float,
    baseSize: Float,
    cx: Float,
    cy: Float,
    bounds: FloatArray
) {
    val span = maxOf(bounds[2] - bounds[0], bounds[3] - bounds[1], MIN_SPAN)
    val scale = baseSize / span
    path.rewind()
    var first = true
    for (c in cubics) {
        val x0 = (c.anchor0X - ccx) * scale + cx
        val y0 = (c.anchor0Y - ccy) * scale + cy
        val x1 = (c.control0X - ccx) * scale + cx
        val y1 = (c.control0Y - ccy) * scale + cy
        val x2 = (c.control1X - ccx) * scale + cx
        val y2 = (c.control1Y - ccy) * scale + cy
        val x3 = (c.anchor1X - ccx) * scale + cx
        val y3 = (c.anchor1Y - ccy) * scale + cy
        if (first) {
            path.moveTo(x0, y0)
            first = false
        }
        path.cubicTo(x1, y1, x2, y2, x3, y3)
    }
    path.close()
}

/**
 * 三次 ease-in-out：v505 只在每段末尾 325ms 的变形动画里插值（段首
 * 8000ms 停留不插值），起止速度为 0，短时切换不显得生硬。
 */
internal fun easeInOutCubic(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return if (v < 0.5f) {
        4f * v * v * v
    } else {
        val u = 2f - 2f * v
        1f - u * u * u / 2f
    }
}

// ===================== 形状数据（懒加载 + 全兜底） =====================

internal data class MorphGeometry(
    val morphs: List<Morph>,
    val bounds: FloatArray,
    val centers: FloatArray
)

/** draw 阶段一旦抛异常就永久跳过绘制，避免每帧重试 + 日志风暴。 */
private val DRAW_DISABLED = AtomicBoolean(false)

/** 首帧几何自检日志只打一次，便于真机确认「画了 / 画在哪 / 形状数据是否加载」。 */
private val DRAW_LOGGED = AtomicBoolean(false)

/**
 * 官方形状数据 + 预计算包围盒 / 各关键帧中心（与 xposed/MorphShapeView 同算法）。
 *
 * 全部放在函数里：采样数组是**局部变量**，不存在 v497 那种静态初始化顺序陷阱；
 * 任何一步失败都返回 null，调用方退化为不绘制装饰。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun loadMorphGeometry(): MorphGeometry? = runCatching {
    val polygons: List<RoundedPolygon> =
        LoadingIndicatorDefaults.IndeterminateIndicatorPolygons
    require(polygons.isNotEmpty()) { "IndeterminateIndicatorPolygons is empty" }

    // 预建形变对（含最后→最前 wrap），避免每帧 new Morph。
    val morphs: List<Morph> = polygons.indices.map { i ->
        Morph(
            polygons[i].normalized(),
            polygons[(i + 1) % polygons.size].normalized()
        )
    }
    require(morphs.isNotEmpty()) { "no morph pairs" }

    // 采样点作为局部变量，0→1 均匀取样覆盖整个形变过程。
    val samples = floatArrayOf(
        0f, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f
    )

    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (morph in morphs) {
        for (p in samples) {
            for (c in morph.asCubics(p)) {
                minX = minOf(minX, c.anchor0X, c.anchor1X)
                minY = minOf(minY, c.anchor0Y, c.anchor1Y)
                maxX = maxOf(maxX, c.anchor0X, c.anchor1X)
                maxY = maxOf(maxY, c.anchor0Y, c.anchor1Y)
            }
        }
    }
    // 采样失败 / 退化 / 数值异常时退回 [0,1]，保证不会画出 NaN。
    val span = maxOf(maxX - minX, maxY - minY)
    val valid = minX < maxX && minY < maxY && span.isFinite() && span in 0.1f..10f
    val bounds = if (valid) floatArrayOf(minX, minY, maxX, maxY)
    else floatArrayOf(0f, 0f, 1f, 1f)

    // 各关键帧形状的中心（旋转轴落点）。惯例取包围盒中心；官方形状序列里
    // 第 2 个（五边形）的包围盒中心比图形中心高，改取质心，否则形变交接
    // 会横向闪一下。
    val centers = FloatArray(morphs.size * 2)
    for (i in morphs.indices) {
        val c = morphs[i].asCubics(0f)
        val cen = centroidOf(c, bounds)
        val box = boundsCenterOf(c)
        centers[i * 2] = if (i == 2) cen[0] else box[0]
        centers[i * 2 + 1] = if (i == 2) cen[1] else box[1]
    }

    Log.d(
        TAG_UI,
        "m3e_morph init ok morphs=${morphs.size} " +
            "bounds=[${bounds[0]}, ${bounds[1]}, ${bounds[2]}, ${bounds[3]}]"
    )
    MorphGeometry(morphs, bounds, centers)
}.onFailure { t ->
    Log.w(TAG_UI, "m3e_morph init failed, decoration disabled (no crash)", t)
}.getOrNull()

/** shoelace 质心：用闭合曲线 anchor 点组成的多边形按面积加权积分。 */
private fun centroidOf(cubics: List<Cubic>, bounds: FloatArray): FloatArray {
    var area = 0f
    var gx = 0f
    var gy = 0f
    for (c in cubics) {
        val cross = c.anchor0X * c.anchor1Y - c.anchor1X * c.anchor0Y
        area += cross
        gx += (c.anchor0X + c.anchor1X) * cross
        gy += (c.anchor0Y + c.anchor1Y) * cross
    }
    area /= 2f
    val fallback = floatArrayOf(
        (bounds[0] + bounds[2]) / 2f,
        (bounds[1] + bounds[3]) / 2f
    )
    if (!area.isFinite() || kotlin.math.abs(area) < 1e-9f) return fallback
    val cx = gx / (6f * area)
    val cy = gy / (6f * area)
    return if (cx.isFinite() && cy.isFinite()) floatArrayOf(cx, cy) else fallback
}

private fun boundsCenterOf(cubics: List<Cubic>): FloatArray {
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (c in cubics) {
        minX = minOf(minX, c.anchor0X, c.control0X, c.control1X, c.anchor1X)
        minY = minOf(minY, c.anchor0Y, c.control0Y, c.control1Y, c.anchor1Y)
        maxX = maxOf(maxX, c.anchor0X, c.control0X, c.control1X, c.anchor1X)
        maxY = maxOf(maxY, c.anchor0Y, c.control0Y, c.control1Y, c.anchor1Y)
    }
    return floatArrayOf((minX + maxX) / 2f, (minY + maxY) / 2f)
}

// ===================== 动画 / 几何参数 =====================
/** v505：v503 的 9332ms/圈再慢一半（速度 ×0.5 → 周期 ×2）；切换时同速。 */
private const val GLOBAL_ROTATION_DURATION_MS = 18664
/** v505：变形动画本身时长，原生 `MorphIntervalMillis=650` 快一半 → 325ms。 */
private const val MORPH_ANIM_DURATION_MS = 325
/** v503：每次变形前的停留间隔（v505 不变）。 */
private const val MORPH_DWELL_MS = 8000
/** 单个形状段总时长 = 变形前停留 + 变形动画。相位按此匀速推进。 */
private const val MORPH_SEGMENT_MS = MORPH_DWELL_MS + MORPH_ANIM_DURATION_MS
/** 控件直径：v503 缩小四分之一（210 → 157.5），超出卡片的部分由 clip 裁切。 */
private const val SHAPE_SIZE_DP = 157.5f
/** v504：图形中心从卡片右下角顶点向左 / 向上各内收的距离。 */
private const val POSITION_SHIFT_DP = 2f
/** 装饰透明度：v499 从 0.5 提高，保证相反强调色在高亮卡片上清晰可见。 */
private const val DECORATION_ALPHA = 0.72f
internal const val MIN_SPAN = 1e-4f

/**
 * 进程级单调毫秒时钟（由 [System.nanoTime] 派生）：作为两处 M3E 图形动画相位的唯一时间源。
 * 切页重挂载（分页刷新导致子树销毁重建）后从此续算，动画不再跳回初始态（消除「顿」）。
 * 两个控件（首页 StatusCard 与关于页双图形）共用此函数，保证相位口径一致。
 */
internal fun wizardNowMs(): Long = System.nanoTime() / 1_000_000L

/**
 * v515：进程级**只随机一次**的形状序列起始索引 `[0, shapeCount)`。
 * 按 [slot]（0=关于页大图形, 1=关于页小图形, 2=首页 StatusCard）分别缓存；每个槽位在
 * **整个应用进程生命周期内**只抽取一次（= 打开应用时随机一次），之后切页 / 子树销毁重建
 * 导致的重挂载都会读到同一缓存值 —— 图案不再随切页刷新（v514 用组合级 `remember` 会重抽）。
 * 重新打开应用（新进程）才会重新随机。
 *
 * 随机的是**起始图案索引**；动画的**时间相位**仍由 [wizardNowMs] 全局时钟续算，
 * 两者互不干扰 —— 切页只换起始图案、不重置播放进度，不会重新引入 v513 修好的「顿」。
 */
private val processShapeStarts = IntArray(4) { -1 }

internal fun rememberRandomShapeStart(slot: Int, shapeCount: Int): Int {
    val n = shapeCount.coerceAtLeast(1)
    val s = slot.coerceIn(0, processShapeStarts.lastIndex)
    val cur = processShapeStarts[s]
    if (cur < 0 || cur >= n) {
        processShapeStarts[s] = Random.nextInt(n)
    }
    return processShapeStarts[s]
}
