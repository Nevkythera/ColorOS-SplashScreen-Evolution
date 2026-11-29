package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.pin

import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.max

/**
 * v424：M3E 图案解锁渲染器——**接管绘制、不碰数据**。
 *
 * 实证依据（**C17 SystemUI 17.99.02** 反编译，`classes3/8.dex` + resources.arsc，
 * 修正 v423 误用 16.99.12 的问题——两者类名/字段恰好一致，但动画与取色细节
 * 以 C17 为准重新逐条核对）：
 *
 * 图案解锁页 = `OplusKeyguardPatternViewController`（extends
 * OplusKeyguardInputViewController，与 PIN 控制器同父类）+ 点阵
 * `com.coui.appcompat.lockview.COUILockPatternView`（控制器公开方法
 * `getColorLockPatternView()` 直取，内部即 findViewById 的结果）。
 *
 * 适配策略与 PIN 页「保留原生 widget、自绘 M3E 视图」相反、更轻：
 * **hook COUILockPatternView.onDraw，跳过原生绘制（不 proceed），
 * 改用 M3E 语言重画**。触摸命中、图案数据、验证、错误清除、物理
 * 键盘输入全部走原生链路，零数据流破坏；我们只当"画笔"。
 *
 * ## C17 原生 onDraw 机制（v424 逐条复刻，修 v423「连线生硬」）
 *
 * 1. **Animate 回放**：`setDisplayMode(Animate)` 记 `mAnimatingPeriodStart`，
 *    onDraw 每帧按 `(now - start) % ((n+1)*700)` 算 `t = period/700`，
 *    `mPatternDrawLookup` 前 t 个点亮；`t ∈ (0,n)` 时 `mInProgressX/Y`
 *    在 `cell[t-1] → cell[t]` 中心间按 `(period%700)/700` 插值。
 *    **原生这个 invalidate 自续帧在 onDraw 内部，我们跳过 proceed 后会丢，
 *    必须自己复刻计算 + 自续帧**（v423 未复刻，回放直接全显、无逐段生长）。
 * 2. **连线生长**：每个 CellState 的 `lineEndX/Y`（ValueAnimator 100ms
 *    FastOutSlowIn 从上一手指位置长到本点中心）。**动画正常结束不停在
 *    中心——lineEnd 就停留在终点**；只有 `cancelLineAnimations()`
 *    （松手 handleActionUp）才把 `lineEndX/Y` 置 **1.0f**（sentinel）。
 *    onDraw 判定 `lineEndX != 1f && lineEndY != 1f` 时先 `lineTo(lineEnd)`
 *    再 `lineTo(center)`，并记 hasLineEnd。**v423 把 sentinel 当成 0f，
 *    判断完全错位 → 线直接硬连中心，毫无生长感**。
 * 3. **拖尾**：`(mPatternInProgress || mode==Animate) && hasLineEnd` 时
 *    `moveTo(最后点亮中心) → lineTo(mInProgressX/Y)`。拖拽中手指移动
 *    mInProgressX/Y 随手走（handleActionMove 每步写入），线尾即跟手。
 * 4. **错误淡出**：`setDisplayMode(Wrong)` 起 1000ms ValueAnimator，
 *    keyframe `pathAlpha = 1→0.7→1→0.75→0.9→0` 写 `mPathPaint.alpha`
 *    （读 `mPathAlpha` 字段即可）；结束（`mWongAnimatorListener`）
 *    `resetPattern()` 清空。错误态取色 = error。
 * 5. **选中点三层动画**（addCellToPattern → startCellActivatedAnimation）：
 *    外圈光晕 460ms scale 1→1.5、alpha 0→max→0（max = 0.1 浅 / 0.2 深，
 *    `coui_lock_pattern_outer_circle_max_alpha`）；内圆 230ms alpha 0→1。
 * 6. **入场**（helper 播 `getEnterAnim()` → `initCellAnim`）：
 *    ObjectAnimator 属性 `cellNumberTranslateY` 258dp→0（500ms，
 *    delay = idx*16ms）+ `cellNumberAlpha` 0→regularAlpha（167ms），
 *    落点是 **CellState.translationY / alpha 字段**——hook onDraw 后
 *    照常被写入，读出来即可，无需自造入场动画。
 * 7. **stealth（防偷窥）**：`mInStealthMode` 时原生只跳过画线，点照画。
 *
 * ## M3E 视觉语言（v424，与 PIN 页同一套 Monet 派生色）
 *
 *  - 空点：**描边圆环**（AOSP/M3E 图案惯例，C17 是 10dp 实心点，取 M3E 化），
 *    outline 角色色 + CellState.alpha 入场淡入；
 *  - 选中点：accent 实心内圆 + 外圈光晕（复用原生 outer/inner 动画值）；
 *  - 连线：accent 圆头 2.5dp，严格按 lineEnd 生长 + 拖尾；
 *  - 取色：绘制中（Correct）/ 回放（Animate）→ accent；指纹匹配
 *    （FingerprintMatch）→ success；错误（Wrong / FingerprintNoMatch）
 *    → error。**全量走 M3EPinColors 派生（v423 只接了 accent，
 *    error/success 用硬编码缺省 = 用户报的「取色错误」）**。
 */
class M3EPatternRenderer(private val view: View) {

    private val density = view.resources.displayMetrics.density
    private val night: Boolean =
        (view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    // ---- M3E 取色（applyColors 全量注入；缺省与 M3EPinColors.fallback() 同源）----
    private var dotRing = if (night) 0xFF938F99.toInt() else 0xFF79747E.toInt()
    private var dotFill = if (night) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt()
    private var errorColor = if (night) 0xFFF2B8B5.toInt() else 0xFFB3261E.toInt()
    private var successColor = if (night) 0xFF6DD58C.toInt() else 0xFF146C2E.toInt()

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val tmpPath = Path()

    // ---- 反射缓存（类字段只找一次）----
    private var mCellStates: java.lang.reflect.Method? = null
    private var fPattern: java.lang.reflect.Field? = null
    private var fLookup: java.lang.reflect.Field? = null
    private var fInProgress: java.lang.reflect.Field? = null
    private var fInProgressX: java.lang.reflect.Field? = null
    private var fInProgressY: java.lang.reflect.Field? = null
    private var fDisplayMode: java.lang.reflect.Field? = null
    private var fPathAlpha: java.lang.reflect.Field? = null
    private var fAnimStart: java.lang.reflect.Field? = null
    private var fSquareW: java.lang.reflect.Field? = null
    private var fSquareH: java.lang.reflect.Field? = null
    private var fStealth: java.lang.reflect.Field? = null
    private var fieldCacheDone = false

    private fun dp(v: Float): Float = v * density

    /** 注入 Monet 派生色（与 PIN 键盘同源，全量覆盖四色）。 */
    fun applyColors(c: M3EPinColors) {
        dotRing = c.dotRing
        dotFill = c.accent
        errorColor = c.error
        successColor = c.success
        invalidate()
    }

    private fun invalidate() {
        runCatching { view.invalidate() }
    }

    // ===================== 反射读取原生状态 =====================

    private fun ensureFieldCache() {
        if (fieldCacheDone) return
        fieldCacheDone = true
        runCatching { mCellStates = view.javaClass.getMethod("getCellStates") }
        var c: Class<*>? = view.javaClass
        while (c != null) {
            val cls: Class<*> = c
            if (fPattern == null) fPattern = grabField(cls, "mPattern")
            if (fLookup == null) fLookup = grabField(cls, "mPatternDrawLookup")
            if (fInProgress == null) fInProgress = grabField(cls, "mPatternInProgress")
            if (fInProgressX == null) fInProgressX = grabField(cls, "mInProgressX")
            if (fInProgressY == null) fInProgressY = grabField(cls, "mInProgressY")
            if (fDisplayMode == null) fDisplayMode = grabField(cls, "mPatternDisplayMode")
            if (fPathAlpha == null) fPathAlpha = grabField(cls, "mPathAlpha")
            if (fAnimStart == null) fAnimStart = grabField(cls, "mAnimatingPeriodStart")
            if (fSquareW == null) fSquareW = grabField(cls, "mSquareWidth")
            if (fSquareH == null) fSquareH = grabField(cls, "mSquareHeight")
            if (fStealth == null) fStealth = grabField(cls, "mInStealthMode")
            c = cls.superclass
        }
    }

    private fun grabField(cls: Class<*>, name: String): java.lang.reflect.Field? =
        runCatching {
            cls.declaredFields.firstOrNull { it.name == name }?.apply { isAccessible = true }
        }.getOrNull()

    /** 9 格状态（alpha / inner / outer / lineEnd / translation 全反射读）。 */
    private fun readCellStates(): Array<Array<CellState>>? {
        ensureFieldCache()
        val raw = runCatching { mCellStates?.invoke(view) as? Array<Array<Any>> }.getOrNull()
            ?: return null
        return Array(3) { r ->
            Array(3) { cIdx ->
                val cs = raw.getOrNull(r)?.getOrNull(cIdx)
                CellState(
                    row = r, col = cIdx,
                    alpha = fieldOf(cs, "alpha", 0f),
                    innerCircleAlpha = fieldOf(cs, "innerCircleAlpha", 0f),
                    innerCircleScale = fieldOf(cs, "innerCircleScale", 1f),
                    outerCircleAlpha = fieldOf(cs, "outerCircleAlpha", 0f),
                    outerCircleScale = fieldOf(cs, "outerCircleScale", 1f),
                    lineEndX = fieldOf(cs, "lineEndX", 1f),
                    lineEndY = fieldOf(cs, "lineEndY", 1f),
                    translationX = fieldOf(cs, "translationX", 0f),
                    translationY = fieldOf(cs, "translationY", 0f),
                    needDrawCircle = fieldBoolOf(cs, "needDrawCircle", true)
                )
            }
        }
    }

    private fun fieldOf(obj: Any?, name: String, def: Float): Float {
        if (obj == null) return def
        return runCatching {
            val f = obj.javaClass.getDeclaredField(name).apply { isAccessible = true }
            f.getFloat(obj)
        }.getOrDefault(def)
    }

    private fun fieldBoolOf(obj: Any?, name: String, def: Boolean): Boolean {
        if (obj == null) return def
        return runCatching {
            val f = obj.javaClass.getDeclaredField(name).apply { isAccessible = true }
            f.getBoolean(obj)
        }.getOrDefault(def)
    }

    private class CellState(
        val row: Int, val col: Int,
        val alpha: Float,
        val innerCircleAlpha: Float,
        val innerCircleScale: Float,
        val outerCircleAlpha: Float,
        val outerCircleScale: Float,
        val lineEndX: Float, val lineEndY: Float,
        val translationX: Float, val translationY: Float,
        val needDrawCircle: Boolean
    )

    /** mPattern 选中顺序 → (row, col)。 */
    private fun patternCells(): List<Pair<Int, Int>> {
        ensureFieldCache()
        val list = runCatching { fPattern?.get(view) as? ArrayList<*> }.getOrNull() ?: return emptyList()
        val out = ArrayList<Pair<Int, Int>>(list.size)
        for (cell in list) {
            if (cell == null) continue
            val r = runCatching {
                cell.javaClass.getMethod("getRow").invoke(cell) as? Int
            }.getOrNull()
            val c = runCatching {
                cell.javaClass.getMethod("getColumn").invoke(cell) as? Int
            }.getOrNull()
            if (r != null && c != null) out.add(r to c)
        }
        return out
    }

    private fun inProgress(): Boolean =
        runCatching { fInProgress?.getBoolean(view) ?: false }.getOrDefault(false)

    private fun displayModeName(): String? =
        runCatching { fDisplayMode?.get(view)?.toString() }.getOrNull()

    private fun stealth(): Boolean =
        runCatching { fStealth?.getBoolean(view) ?: false }.getOrDefault(false)

    // ===================== 主绘制 =====================

    /** 由 onDraw hook 调用——完全接管绘制（原生 onDraw 被跳过）。 */
    fun draw(canvas: Canvas, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val wf = w.toFloat()
        val hf = h.toFloat()

        ensureFieldCache()
        val padL = view.paddingLeft.toFloat()
        val padT = view.paddingTop.toFloat()
        val squareW = runCatching { fSquareW?.getFloat(view) }.getOrNull()
            ?.takeIf { it > 0f } ?: ((wf - padL - view.paddingRight) / 3f)
        val squareH = runCatching { fSquareH?.getFloat(view) }.getOrNull()
            ?.takeIf { it > 0f } ?: ((hf - padT - view.paddingBottom) / 3f)

        val mode = displayModeName()
        val cells = patternCells()
        val cellStates = readCellStates()

        // ---- Animate 回放：复刻 C17 onDraw 内部的逐点亮 + 插值 ----
        // 原生每帧 clearPatternDrawLookup 后重算，我们不改写原生字段，
        // 用本地 lookup 数组算，避免与触摸态互相污染。
        val lookup = Array(3) { BooleanArray(3) }
        if (mode == "Animate") {
            val n = cells.size
            val start = runCatching { fAnimStart?.getLong(view) ?: 0L }.getOrDefault(0L)
            if (n > 0 && start > 0L) {
                val period = ((SystemClock.elapsedRealtime() - start) % ((n + 1) * 700L)).toInt()
                val t = period / 700
                var i = 0
                while (i < t && i < n) {
                    val (r, c) = cells[i]
                    lookup[r][c] = true
                    i++
                }
                if (t in 1 until n) {
                    val frac = (period % 700) / 700f
                    val (pr, pc) = cells[t - 1]
                    val (cr, cc) = cells[t]
                    runCatching {
                        fInProgressX?.setFloat(view, lerp(cxOf(pc, squareW, padL), cxOf(cc, squareW, padL), frac))
                        fInProgressY?.setFloat(view, lerp(cyOf(pr, squareH, padT), cyOf(cr, squareH, padT), frac))
                    }
                }
            }
        } else {
            // 非回放：lookup 直接用原生值（addCellToPattern 逐点写入）
            val raw = runCatching { fLookup?.get(view) as? Array<BooleanArray> }.getOrNull()
            if (raw != null) {
                for (r in 0..2) for (c in 0..2) lookup[r][c] = raw.getOrNull(r)?.getOrNull(c) == true
            } else if (cells.isNotEmpty()) {
                for ((r, c) in cells) lookup[r][c] = true
            }
        }

        // ---- 取色（C17 getCurrentColor 同构，M3E 角色化）----
        val activeColor = when (mode) {
            "Wrong", "FingerprintNoMatch" -> errorColor
            "FingerprintMatch" -> successColor
            // Correct（含绘制中）/ Animate（回放）/ 其余 → 主色
            else -> dotFill
        }

        val dotR = max(dp(5f), squareW * 0.095f)
        val ringW = max(dp(2f), squareW * 0.032f)
        val lineW = max(dp(2.5f), squareW * 0.045f)
        val stealth = stealth()

        // ---- 1) 9 个空点环（needDrawCircle && 未选中；入场 alpha/translationY）----
        if (cellStates != null) {
            ringPaint.color = dotRing
            ringPaint.strokeWidth = ringW
            for (r in 0..2) for (c in 0..2) {
                if (lookup[r][c]) continue
                val cs = cellStates[r][c]
                if (!cs.needDrawCircle) continue
                val a = (cs.alpha * 0.85f * 255f).toInt().coerceIn(0, 255)
                if (a <= 2) continue
                ringPaint.alpha = a
                canvas.drawCircle(
                    cxOf(c, squareW, padL) + cs.translationX,
                    cyOf(r, squareH, padT) + cs.translationY,
                    dotR, ringPaint
                )
            }
        }

        // ---- 2) 选中点：外圈光晕 + 内圆实心（原生 outer/inner 动画值驱动）----
        if (cellStates != null) {
            for (r in 0..2) for (c in 0..2) {
                if (!lookup[r][c]) continue
                val cs = cellStates[r][c]
                val cx = cxOf(c, squareW, padL) + cs.translationX
                val cy = cyOf(r, squareH, padT) + cs.translationY
                // 外圈光晕：M3E state-layer 语言（scale 1→1.5 脉冲、低 alpha）
                val glowA = (cs.outerCircleAlpha * GLOW_ALPHA * 255f).toInt().coerceIn(0, 255)
                if (glowA > 2 && cs.outerCircleScale > 0.01f) {
                    glowPaint.color = activeColor
                    glowPaint.alpha = glowA
                    canvas.drawCircle(cx, cy, dotR * GLOW_RATIO * cs.outerCircleScale, glowPaint)
                }
                // 内圆实心
                val fillA = (cs.innerCircleAlpha * cs.alpha * 255f).toInt().coerceIn(0, 255)
                if (fillA > 2) {
                    fillPaint.color = activeColor
                    fillPaint.alpha = fillA
                    canvas.drawCircle(
                        cx, cy,
                        dotR * INNER_RATIO * cs.innerCircleScale.coerceAtLeast(0.01f),
                        fillPaint
                    )
                }
            }
        }

        // ---- 3) 连线：C17 lineEnd 生长 + 拖尾 + pathAlpha 淡出 ----
        val pathAlpha = runCatching { fPathAlpha?.getFloat(view) ?: 1f }.getOrDefault(1f)
        if (!stealth && cells.isNotEmpty() && cellStates != null && pathAlpha > 0.01f) {
            tmpPath.rewind()
            var lastX = 0f
            var lastY = 0f
            var hasLineEnd = false
            for (i in cells.indices) {
                val (r, c) = cells[i]
                if (!lookup[r][c]) break
                val x = cxOf(c, squareW, padL)
                val y = cyOf(r, squareH, padT)
                if (i == 0) {
                    tmpPath.moveTo(x, y)
                } else {
                    val st = cellStates[r][c]
                    // sentinel = 1.0f（cancelLineAnimations 松手时置位）；
                    // 动画正常结束 lineEnd 停留在终点（= 点中心）≠ 1f。
                    if (st.lineEndX != 1f && st.lineEndY != 1f) {
                        tmpPath.lineTo(st.lineEndX, st.lineEndY)
                        hasLineEnd = true
                    }
                    tmpPath.lineTo(x, y)
                }
                lastX = x
                lastY = y
            }
            // 拖尾：拖拽中手指位置 / 回放插值点。
            // 注意 mInProgressX/Y 初始值为 -1f（构造实证），必须挡掉，
            // 否则静止态会朝左上角盲连一根线。
            val ipX = runCatching { fInProgressX?.getFloat(view) }.getOrNull()
            val ipY = runCatching { fInProgressY?.getFloat(view) }.getOrNull()
            if ((inProgress() || mode == "Animate") && hasLineEnd &&
                ipX != null && ipY != null && ipX >= 0f && ipY >= 0f
            ) {
                tmpPath.moveTo(lastX, lastY)
                tmpPath.lineTo(ipX, ipY)
            }
            linePaint.color = activeColor
            linePaint.strokeWidth = lineW
            linePaint.alpha = (pathAlpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawPath(tmpPath, linePaint)
        }

        // ---- 4) 自续帧：拖拽中 / 回放中 / 格动画未收敛 / 错误淡出中 ----
        if (needMoreFrames(cellStates, mode, pathAlpha)) {
            runCatching { view.postInvalidateOnAnimation() }
        }
    }

    private fun cxOf(col: Int, squareW: Float, padL: Float): Float =
        squareW * 0.5f + col * squareW + padL

    private fun cyOf(row: Int, squareH: Float, padT: Float): Float =
        squareH * 0.5f + row * squareH + padT

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun needMoreFrames(
        cellStates: Array<Array<CellState>>?,
        mode: String?,
        pathAlpha: Float
    ): Boolean {
        if (inProgress()) return true
        if (mode == "Animate") return true
        if (pathAlpha < 0.99f) return true
        if (cellStates != null) {
            for (r in 0..2) for (c in 0..2) {
                val cs = cellStates[r][c]
                // 入场淡入 / 光晕脉冲 / 内圆淡入任一未收敛即续帧
                if (cs.alpha > 0.01f && cs.alpha < 0.99f) return true
                if (abs(cs.outerCircleScale - 1f) > 0.01f) return true
                if (cs.outerCircleAlpha > 0.01f) return true
                if (cs.innerCircleAlpha > 0.01f && cs.innerCircleAlpha < 0.99f) return true
                if (abs(cs.translationY) > 0.5f) return true
            }
        }
        return false
    }

    /** view 下树时收尾（v424 无自持 animator，仅保留扩展点）。 */
    fun release() {
        invalidate()
    }

    /** 伴生对象：M3E 规范常量。 */
    companion object {
        /** 外圈光晕最大不透明度（M3E state-layer hover 量级）。 */
        const val GLOW_ALPHA = 0.16f
        /** 选中内圆 / 空点环半径比。 */
        const val INNER_RATIO = 0.68f
        /** 外圈光晕半径比（乘 outerCircleScale 后 1.5x 峰值）。 */
        const val GLOW_RATIO = 1.6f
    }
}
