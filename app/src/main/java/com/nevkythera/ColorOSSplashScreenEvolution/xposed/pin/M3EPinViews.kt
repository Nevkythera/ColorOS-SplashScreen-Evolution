package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.pin

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.Choreographer
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.Space
import com.Nevkythera.ColorOSSplashScreenEvolution.util.MonetColors
import kotlin.math.abs

/**
 * M3E（Material 3 Expressive）风格锁屏 PIN 键盘视图。
 *
 * 全部尺寸/动画参数实证抄自 LineageOS 24（Android 17）SystemUI 的
 * com.android.keyguard 锁屏 PIN 实现（系统界面_17lineageos.apk 反编译）：
 *
 *  - 网格（keyguard_pin_view.xml + KeyguardPINView.updateMargins$1）：
 *    ConstraintLayout Flow 3 列，横/纵间距均为 12dp
 *    （num_pad_key_margin_end / num_pad_entry_row_margin_bottom），
 *    每键 dimensionRatio = "1"（string/num_pad_key_ratio）→ 正圆；
 *  - 数字键（NumPadKey / NumPadAnimator）：
 *    静态为正圆（背景 cornerRadius = h/2）；
 *    按下时 cornerRadius h/2 → h/4（33ms LINEAR，全圆形变为 0.25h 圆角矩形），
 *    背景色/文字色 33ms 渐入 pressed，数字 textScaleX 1 → 1.35（横向挤压）；
 *    松手时 300ms STANDARD 插值全部回弹；
 *  - 数字文本 32dp（style/Widget.TextView.NumPadKey.Digit）；
 *  - 退格图标照类原生 drawable/pin_bouncer_delete_outline 移植（36 viewport：
 *    填充回退箭头 + EVEN_ODD 圆角矩形细边框），按 26dp 包围盒居中绘制；
 *    v422 起为透明背景模式（NumPadButton image-button 语言，无 ripple）；
 *  - 密码指示器双形态（PasswordTextView 依 mUsePinShapes / setIsPinHinting 分流）：
 *    ① 明文→圆点形态（PasswordTextView + CharState，非 6 位自动确认场景）：
 *      默认 mShowPassword = true——按下一位先放大显示数字文本
 *      （160ms linear_out_slow_in + 从下方 0.8 字高处上移），停留
 *      TEXT_VISIBILITY_DURATION(1300ms) 后文本消失（144ms
 *      fast_out_linear_in）、圆点延迟 30ms 以 144ms linear_out_slow_in 弹出；
 *      点径 9dp（password_dot_size），字符距 8dp（password_char_padding），
 *      文本 40sp（integer/scaled_password_text_size）；
 *    ② 形状形态（PinShapeHintingView，6 位 PIN + 满格自动验证场景，
 *      对应 KeyguardPinViewController.updateAutoConfirmationState 的
 *      autoConfirm && pinLength == 6 && !disabled 条件）：
 *      6 个 30dp 槽（password_shape_size）水平居中、无间距；
 *      空槽为 pinDotAvd（bouncer_shape_outline，r5 描边圆环 strokeWidth 3）；
 *      append 在当前位置播放 PinShapeAdapter.getShape(pos) 的 AVD——
 *      6 个形状（array/updated_bouncer_pin_shapes = bouncer_shape_1..6）
 *      构造时 Collections.shuffle，按 shapes[pos % 6] 取用；AVD 时序：
 *      pathData 0→33ms 保持静态形 → 33→66ms 静态形 morph 成四瓣花形
 *      （插值 c0.167,0.167 0.833,0.833）→ 67→350ms 花形落定回静态形
 *      （插值 c0.7,0 0.6,1）；scaleX/scaleY 0→1（67ms，插值 c0.001,0 0.5,1）；
 *      delete 播放 pinDeleteAvd（bouncer_shape_delete）——填充圆
 *      r9→r3（150ms）→ r5（200ms），填充 alpha 1 保持 150ms 后 1→0，
 *      描边圆环 strokeWidth 0 保持 150ms 后 0→3（350ms 时回到空槽圆环态）；
 *      reset 对所有已填槽同步播放 delete（无错峰）。
 *  - 退格/清除（Entry 整体淡出后移除 / PasswordTextView.reset）：
 *    dot/text/width 各自以 144ms×factor（fast_out_linear_in）收缩消失，
 *    清除时每位延迟 min(i×2×40, 200)ms。
 *
 * 用纯标准 Android View 实现，不依赖 Compose。
 */

private fun View.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
private fun View.dp(v: Float): Float = v * resources.displayMetrics.density

// ===================== 网格（LineageOS 24 keyguard_pin_view.xml） =====================
/** 键间水平间距：num_pad_key_margin_end = 12dp（行间不留纵向间距）。 */
private const val KEY_GAP_DP = 12

// ===================== 密码指示器①：可变长 PIN 形状形态（v421） =====================
/**
 * v421：可变长 PIN（无满格自动确认、带确认键那页）的指示器从「明文数字→
 * 圆点」改写为 **M3E 形状**——与 6 位定长的 PinShapeHintingView 同源
 * （同一套 bouncer_shape AVD 数据与插值器），但**不画空槽圆环**：条目数
 * 不定，只显示已输入字符的形状，整行居中；插入/删除时整行动画重定位
 * （[ROW_SHIFT_MS]），输错后逐个淡出（见 M3EPinDots.reset）。
 */
/** 形状槽边长（password_shape_size = 30dp，与定长形态一致）。 */
private const val SHAPE_CELL_W_DP = 30
/**
 * 槽间距。定长形态（PinShapeHintingView）是 30dp 槽无间距水平居中；
 * 可变长条目通常只有 4~6 个，取 10dp 间距避免形状糊成一团，也与旧版
 * 明文形态的格间距观感衔接。
 */
private const val SHAPE_CELL_GAP_DP = 10
/** 整行重定位（插入/删除后重新居中）的滑动时长。 */
private const val ROW_SHIFT_MS = 220L
/** 退格：单条目收缩 + 淡出时长（结束后移除并整行重定位）。 */
private const val ENTRY_REMOVE_MS = 250L
/** keyguard_password_height = 80dp（指示器行高）。 */
private const val PASSWORD_HEIGHT_DP = 80

// ===================== 错误波浪（KeyguardPinBasedInputViewController） =====================
/**
 * v421/v422：输错密码的按键波浪动画，1:1 抄 LineageOS 24
 * [com.android.keyguard.KeyguardPinBasedInputViewController.startErrorAnimation]：
 * 按阅读顺序（1-9、退格、0、确认）逐键错峰 [ERROR_STAGGER_MS]，每键先
 * scaleX/scaleY 1→[ERROR_SCALE_MIN]（"按钮突然变小"），再 →1
 * （"非线性快速回到正常大小"）。
 *
 * v422 微调：down 时长取 33ms 而非 50ms——同为 keyguard 按压语言的
 * NumPadAnimator.expansionDuration（33ms LINEAR）。类原生的 50ms 配
 * Interpolators.STANDARD 前段过缓，观感是"缩得不干脆"；33ms 与按压
 * 扩张同语言，"突然变小"更突然。up（回弹）与错峰保持类原生值。
 */
private const val ERROR_SCALE_MIN = 0.8f
private const val ERROR_SHRINK_MS = 33L
private const val ERROR_RETURN_MS = 617L
private const val ERROR_STAGGER_MS = 33L
/**
 * 错误反馈去重窗口。hook（COS resetPasswordText）与确认键轮询兜底两条
 * 通道都会触发 playWrongFeedback，防止同一场错误播放两次波浪。
 */
private const val WRONG_FEEDBACK_DEDUP_MS = 1500L

// ===================== 密码指示器②：形状（PinShapeHintingView） =====================
/** password_shape_size = 30dp（单个形状槽边长，mDotDiameter）。 */
private const val SHAPE_SIZE_DP = 30
/**
 * v422：形状库大小（array/updated_bouncer_pin_shapes = bouncer_shape_1..6）。
 * 定长形态的槽数由 pinLength 给（4 或 6）；可变长形态的形状取序以此为模。
 * （类原生 PinShapeHintingView 只用于 6 位；本实现自然推广到 4 位。）
 */
private const val SHAPE_LIBRARY_SIZE = 6
/** 形状 AVD 阶段①：0→33ms 保持静态形。 */
private const val SHAPE_MORPH_HOLD = 33L
/** 形状 AVD 阶段②：33→66ms 静态形 → 四瓣花形。 */
private const val SHAPE_MORPH_BLOOM = 33L
/** 形状 AVD 阶段③：67→350ms 花形 → 静态形落定。 */
private const val SHAPE_MORPH_SETTLE = 283L
/** 形状 AVD scaleX/scaleY 0→1（67ms）。 */
private const val SHAPE_SCALE_IN = 67L
/** pinDeleteAvd 填充收缩段（0→150ms，r9 → r3）。 */
private const val DELETE_FILL_SHRINK = 150L
/** pinDeleteAvd 淡出/圆环淡入段（150→350ms，r3 → r5）。 */
private const val DELETE_FADE = 200L
/** 形状 AVD 总时长（SHAPE_SCALE_IN + SHAPE_MORPH_SETTLE）。 */
private const val SHAPE_ANIM_TOTAL = 350L
/** 槽状态：空（pinDotAvd 圆环）。 */
private const val MODE_EMPTY = 0
/** 槽状态：append 动画播放中/已完成（静态形）。 */
private const val MODE_APPEND = 1
/** 槽状态：delete 动画播放中。 */
private const val MODE_DELETE = 2

// ===================== 按压动画（NumPadAnimator + PinBouncerConstants$Animation） =====================
/** expansionDuration = 33ms（按下扩张，Interpolators.LINEAR）。 */
private const val PRESS_DURATION = 33L
/** contractionDuration = 300ms（松手回弹，Interpolators.STANDARD）。 */
private const val RELEASE_DURATION = 300L
/** expand 动画 textScaleX 1.0 → 1.35（1068289229f）。 */
private const val TEXT_SCALE_PRESS = 1.35f

// ===================== 出入场动画（KeyguardPINView.mAppearAnimator） =====================
//
// 实证来源：com.android.keyguard.KeyguardPINView.startAppearAnimation +
// KeyguardPINView$$ExternalSyntheticLambda1.onAnimationUpdate（650ms
// ValueAnimator，逐行错峰 + 逐格插值）：
//
//   fraction = animator.getAnimatedFraction()
//   for (row, cells) in mViews:            // mViews 为 6 行 × 3 列
//     for (cell in cells):
//       per = (fraction - row * 0.1) / (1 - mViews.length * 0.1)   ← 0.1 = 0x3DCCCCCD
//       per = constrain(per, 0, 1)
//       p   = LEGACY_DECELERATE.getInterpolation(per)
//       if (cell is NumPadAnimationListener) cell.setAlpha(p)      ← 只数字键淡入
//       cell.setTranslationY((mYTrans + mYTransOffset * row) * (1 - p))
//       if (cell is NumPadAnimationListener) cell.setProgress(p)   ← 数字键形变进度
//
/** 入场总时长：mAppearAnimator.setDuration(650)。 */
private const val APPEAR_TOTAL_MS = 650L
/** 每行错峰 = 0.1 × 总时长（float 1033476506 = 0.1f）。 */
private const val APPEAR_ROW_DELAY_FACTOR = 0.1f
/**
 * 参与错峰的**行数**。
 *
 * 类原生 mViews 是 6 行（ECA 行 + 3 数字行 + 底行 + ECA 占位），逐行错峰
 * 0.1，分母 = 1 - 6×0.1 = 0.4。本键盘只有 4 行（行 0~2 数字行 + 行 3 底行），
 * 若照搬 6 行分母，末行在总时长 70% 处就落定、后面 30% 干等 —— 逐层感会
 * 明显偏短。这里按实际 4 行取分母 0.6，末行落在 90% 处，与类原生观感一致。
 */
private const val APPEAR_ROW_COUNT = 4
/** 入场/退场触发去重窗口（多触发源并发时只播第一次）。 */
private const val TRANSITION_THROTTLE_MS = 300L

/** v455：兜底去抖宽限期——卡死残留态须持续存活超过该时长才被拉回（防转场误触发）。 */
private const val STUCK_GRACE_MS = 400L
/**
 * 入场动画的**启动延迟**。
 *
 * 「进入密码盘」的触发源（switcher / flipper / onResume）都发生在 OPPO 页
 * 面切换的**起点**，此刻 PIN 页还在做位移动画——若立即开播 650ms 逐层动画，
 * 等页面真正露出时动画已过大半，观感就是「渐变动画过早播放 / 进来时按钮
 * 已经静止」。这里让 OPPO 的切换先走一步再开播。
 */
private const val APPEAR_START_DELAY_MS = 120L
/** dimen/pin_view_trans_y_entry = 120dp（mYTrans）。 */
private const val APPEAR_Y_TRANS_DP = 120
/** dimen/pin_view_trans_y_entry_offset = 10dp（mYTransOffset，逐行累加）。 */
private const val APPEAR_Y_OFFSET_DP = 10
/** dimen/disappear_y_translation = 110dp（mDisappearYTranslation，上滑淡出距离）。 */
private const val DISAPPEAR_Y_TRANS_DP = 110
/** KeyguardPinViewController.startDisappearAnimation：createAnimation(…, 0, 200, …)。 */
private const val DISAPPEAR_MS = 200L
/** v413：解锁成功淡出时长（只淡出，位移交给 COS 的 dismiss 动画）。 */
private const val UNLOCK_FADE_MS = 260L
/** Interpolators.STANDARD_DECELERATE（PathInterpolator(0, 0, 0, 1)）。 */
private fun standardDecelerate() = PathInterpolator(0f, 0f, 0f, 1f)
/** Interpolators.LEGACY_DECELERATE（PathInterpolator(0, 0, 0.2, 1)）。 */
private fun legacyDecelerate() = PathInterpolator(0f, 0f, 0.2f, 1f)
/** Interpolators.STANDARD（PathInterpolator(0.4, 0, 0.2, 1)）。 */
private fun standardInterp() = PathInterpolator(0.4f, 0f, 0.2f, 1f)
/** 退格键显隐的淡入淡出时长（类原生是直接 setVisibility，这里补动画）。 */
private const val DELETE_VISIBILITY_MS = 150L

// ===================== 种子色调色板（MonetColors tonal 规范） =====================

/**
 * PIN 键盘全套用色——**全部由种子色派生**，不读系统 dynamicColorScheme。
 *
 * 色相来自 seed（锁屏壁纸经 MonetColors 评分选出），亮度/彩度在 CIELCh
 * 里按 Material 3 的 tonal 规范定死，保证换壁纸后整体调性不变。
 */
class M3EPinColors(
    val seed: Int,
    val dark: Boolean,
    /**
     * v411：系统动态取色的 primary（与模块 UI 首页「已激活」栏同源）。
     * 拿不到时才退回种子色派生——见 [MonetColors.primaryFromSeed]。
     */
    val sysPrimary: Int? = null
) {
    /** 键面（surface-container）：tone 94 / 30。 */
    val surface: Int = MonetColors.surfaceContainerFromSeed(seed, dark)
    /** 按压态键面（surface-container-high）：tone 92 / 36。 */
    val pressed: Int = MonetColors.pressedContainerFromSeed(seed, dark)
    /**
     * v426：高饱和按压态键面——通用按钮按下时底色变更更鲜艳。
     * 比 [pressed] 的彩度（C* 14）显著抬高到 C* 42，且亮度与键面拉开更大一档，
     * 让"按下"的色相变化更明显（用户要求按压色饱和度更高一点）。
     */
    val pressedVivid: Int = MonetColors.tonalFromSeed(seed, dark, 90.0, 40.0, 42.0)
    /** 数字/文字/图标（on-surface）：tone 10 / 95。 */
    val onSurface: Int = MonetColors.onSurfaceFromSeed(seed, dark)
    /**
     * v412：点缀色（primary 重定调）——锁图标 / 提示文本 / 按钮数字 /
     * 密码指示器。取自系统 primary 时保留其色相，仅按我们的 tone 加深加浓。
     */
    val accent: Int = if (sysPrimary != null) {
        MonetColors.retone(sysPrimary, dark)
    } else {
        MonetColors.primaryFromSeed(seed, dark)
    }
    /** 背景遮罩（最浓的 tonal 背景）：随浓度 L* 97→90 / 16→24。 */
    val scrim: Int = MonetColors.backgroundFromSeed(seed, dark, SCRIM_TINT)

    // ===================== v424：图案解锁角色色 =====================

    /**
     * 图案空点环（outline 派生）：tone 50 / 60，C* 8。
     * C17 原生是纯黑/白 30% 透明，M3E 化改为 outline 角色 + 调用方乘
     * 透明度（M3E 规范 outline 上不再二次透明，这里直接给足 alpha 的实色）。
     */
    val dotRing: Int = MonetColors.outlineFromSeed(seed, dark)

    /** 图案选中点 / 连线（= accent，primary 重定调）。 */
    val dotFill: Int get() = accent

    /** 图案错误态（M3E error：固定色相 25°，tone 40 / 80）。 */
    val error: Int = MonetColors.errorFromSeed(dark)

    /** 图案成功态（tertiary 思路：种子色相 +120°）。 */
    val success: Int = MonetColors.successFromSeed(seed, dark)

    // ===================== v426：自由 PIN 退格/确认键（实色块）角色 =====================
    /**
     * 色块常态底色 = **密码盘内数字的显示色（accent）**。
     * 浅色模式下 accent 是深色调（tone 30）→ 色块即「数字显示的深色莫奈块」；
     * 深色模式下 accent 是浅色调（tone 75）→ 色块即「浅色莫奈块」。
     * 用户要求：色块改为数字显示的深色莫奈色，且深浅自适应。
     */
    val delBlock: Int = accent
    /** 色块常态图标色（与色块对比）：浅色模式块深→图标浅，深色模式块浅→图标深。 */
    val delIcon: Int = MonetColors.tonalFromSeed(seed, dark, 99.0, 10.0, 6.0)
    /**
     * 色块按下态底色 = 同色相、高饱和、且与常态**反相亮度**的实色：
     * 浅色模式常态块深 → 按下块浅（高饱和浅）；深色模式常态块浅 → 按下块深（高饱和深）。
     */
    val delBlockPressed: Int = run {
        val h = MonetColors.hueOf(accent)
        if (dark) MonetColors.lchToArgb(
            40.0, 56.0.coerceAtMost(MonetColors.maxChromaAt(40.0, h)), h
        )
        else MonetColors.lchToArgb(
            90.0, 56.0.coerceAtMost(MonetColors.maxChromaAt(90.0, h)), h
        )
    }
    /** 色块按下态图标色（与按下块对比）：浅块→深图标，深块→浅图标。 */
    val delIconPressed: Int = MonetColors.tonalFromSeed(seed, dark, 10.0, 99.0, 6.0)

    // ===================== v427：密码盘字符色 =====================
    /**
     * **浅色模式**的 accent（= 浅色模式下背景色块所取的颜色，tone ~40 深色莫奈）。
     * v427：深色模式下密码盘上的字符（数字/图标）观感饱和度太高（tone 80 的
     * 浅色莫奈在深色键面上显得过于鲜艳），按用户要求取浅色模式色块的颜色——
     * 同源色相 + 同源彩度（即同样的克制饱和观感），但亮度适配深色键面
     * （tone 75），否则 tone 40 直接放 tone 30 键面上会失去对比度。
     * 浅色模式下它就是 [accent] 本身，无感。
     */
    val accentLight: Int = if (sysPrimary != null) {
        MonetColors.retone(sysPrimary, false)
    } else {
        MonetColors.primaryFromSeed(seed, false)
    }
    /** 密码盘字符色（非色块键的文字/图标）：v427 起深色模式用浅色 accent 的克制彩度。 */
    val keyText: Int = if (dark) {
        val h = MonetColors.hueOf(accentLight)
        val c = MonetColors.chromaOf(accentLight)
        MonetColors.lchToArgb(75.0, c.coerceAtMost(MonetColors.maxChromaAt(75.0, h)), h)
    } else {
        accent
    }

    companion object {
        /** 遮罩染色浓度（0~1）。 */
        private const val SCRIM_TINT = 1f
        /** 取不到壁纸时的兜底种子色（莫奈默认蓝）。 */
        fun fallback() = M3EPinColors(MonetColors.DEFAULT_SEED, true)
    }
}

/** Interpolators.STANDARD（PathInterpolator(0.2, 0, 0, 1)）——NumPadAnimator 回弹用。 */
private fun standardInterpolator() = PathInterpolator(0.2f, 0f, 0f, 1f)

// ===================== 极简 SVG path 解析（支持 M/L/H/V/C/Z，大小写） =====================

/**
 * 解析 SVG pathData 为 [Path]（支持 M/m L/l H/h V/v C/c Z/z，足够覆盖
 * MD3 图标的直线+贝塞尔轮廓）。
 */
private fun parseSvgPath(data: String): Path {
    val path = Path()
    var i = 0
    val n = data.length
    var cx = 0f
    var cy = 0f
    var startX = 0f
    var startY = 0f
    var prevCmd = ' '
    fun nextFloat(): Float {
        while (i < n && (data[i] == ' ' || data[i] == ',')) i++
        val st = i
        if (i < n && (data[i] == '-' || data[i] == '+')) i++
        while (i < n && (data[i].isDigit() || data[i] == '.')) i++
        if (i < n && (data[i] == 'e' || data[i] == 'E')) {
            i++
            if (i < n && (data[i] == '-' || data[i] == '+')) i++
            while (i < n && data[i].isDigit()) i++
        }
        if (st == i) throw IllegalArgumentException("bad path at $i: $data")
        return data.substring(st, i).toFloat()
    }
    while (i < n) {
        while (i < n && (data[i] == ' ' || data[i] == ',')) i++
        if (i >= n) break
        val cmd: Char
        if (data[i].isLetter()) {
            cmd = data[i]
            i++
        } else {
            cmd = prevCmd
        }
        prevCmd = cmd
        when (cmd) {
            'M', 'm' -> {
                val x = nextFloat(); val y = nextFloat()
                if (cmd == 'm') { cx += x; cy += y } else { cx = x; cy = y }
                startX = cx; startY = cy
                path.moveTo(cx, cy)
            }
            'L', 'l' -> {
                val x = nextFloat(); val y = nextFloat()
                if (cmd == 'l') { cx += x; cy += y } else { cx = x; cy = y }
                path.lineTo(cx, cy)
            }
            'H', 'h' -> {
                val x = nextFloat()
                cx = if (cmd == 'h') cx + x else x
                path.lineTo(cx, cy)
            }
            'V', 'v' -> {
                val y = nextFloat()
                cy = if (cmd == 'v') cy + y else y
                path.lineTo(cx, cy)
            }
            'C', 'c' -> {
                val x1 = nextFloat(); val y1 = nextFloat()
                val x2 = nextFloat(); val y2 = nextFloat()
                val x3 = nextFloat(); val y3 = nextFloat()
                if (cmd == 'c') {
                    path.cubicTo(cx + x1, cy + y1, cx + x2, cy + y2, cx + x3, cy + y3)
                    cx += x3; cy += y3
                } else {
                    path.cubicTo(x1, y1, x2, y2, x3, y3)
                    cx = x3; cy = y3
                }
            }
            'Z', 'z' -> {
                path.close()
                cx = startX; cy = startY
            }
            else -> throw IllegalArgumentException("unsupported cmd $cmd")
        }
    }
    return path
}

/**
 * v423：类原生「确认 / 进入」图标——照 LineageOS 24 类原生 sysui 的
 * drawable/ic_keyboard_tab_36dp 原样移植（36×36 viewport）。
 * 实证依据：keyguard_pin_view.xml 的 key_enter（NumPadButton）样式
 * style/NumPadKey.Enter → android:src = ic_keyboard_tab_36dp。
 * 单 path 双 FILL 子路径 = 「右向箭头（箭杆 y17~19，x7~25）+ 右侧竖条
 * （x26~28）」——即 Tab 键象形「→|」。
 * v417 曾误用 pin_bouncer_confirm（「|→」，竖条在左），用户真机对比反馈
 * 方向相反，已修正。原矢量含 H/v/h/l/V/z 命令，运行时用
 * android.util.PathParser 解析。
 */
private const val CONFIRM_PATH_TAB =
    "M17.59,13.41L21.17,17H7v2h14.17l-3.59,3.59L19,24l6,-6l-6,-6L17.59,13.41z" +
        "M26,12v12h2V12H26z"
/** 兜底图标（仅当 PathParser 不可用时）——同款 Tab 象形简化绝对坐标版。 */
private const val AOSP_CONFIRM_PATH =
    "M17.6,13.4L21.2,17H7V19H21.2L17.6,22.6L19,24L25,16L19,8L17.6,9.4L21.2,13H7V15H21.2Z" +
        "M26,12V24H28V12Z"

/**
 * 类原生退格图标——照 LineageOS 24 类原生 sysui 的
 * drawable/pin_bouncer_delete_outline 原样移植（36×36 viewport，仅含
 * M/L/C/Z 命令，可用本地 parseSvgPath 解析）。
 *   - NATIVE_DELETE_ARROW：填充的「回退箭头 / X」核心字形（FILL）；
 *   - NATIVE_DELETE_RECT ：圆角矩形外框（原矢量用 clip-path 裁出"仅边框"，
 *     这里改为 STROKE 描边等效还原，无需 clip-path）。
 */
private const val NATIVE_DELETE_ARROW =
    "M22.46,21.27L25.36,24.17C25.6,24.43 25.89,24.56 26.25,24.56C26.61,24.56 26.9,24.43 " +
        "27.14,24.17C27.4,23.93 27.53,23.64 27.53,23.28C27.53,22.92 27.4,22.63 27.14,22.39L24.24,19.49L27.14,16.59C27.38,16.35 " +
        "27.49,16.06 27.49,15.7C27.49,15.34 27.37,15.05 27.14,14.81C26.91,14.57 26.61,14.46 26.25,14.46C25.89,14.46 " +
        "25.59,14.58 25.33,14.81L22.46,17.71L19.56,14.81C19.32,14.55 19.03,14.42 18.67,14.42C18.31,14.42 18.02,14.55 " +
        "17.78,14.81C17.52,15.05 17.39,15.34 17.39,15.7C17.39,16.06 17.52,16.35 17.78,16.59L20.68,19.49L17.78,22.39C17.52,22.63 " +
        "17.39,22.92 17.39,23.28C17.39,23.64 17.52,23.93 17.78,24.17C18.02,24.41 18.31,24.52 18.67,24.52C19.03,24.52 " +
        "19.32,24.4 19.56,24.17L22.46,21.27Z"
private const val NATIVE_DELETE_RECT =
    "M30.96,32H15.59C14.21,32 12.89,31.34 12.06,30.24L5.78,21.86C4.74,20.47 4.74,18.54 " +
        "5.78,17.15L12.06,8.77C12.89,7.67 14.21,7 15.59,7H30.96C33.13,7 34.89,8.76 34.89,10.93V28.08C34.89,30.25 " +
        "33.13,32.01 30.96,32.01V32ZM14.46,28.44C14.73,28.79 15.15,29 15.59,29H30.96C31.47,29 31.89,28.58 31.89,28.07V10.93C31.89,10.42 " +
        "31.47,10 30.96,10H15.59C15.15,10 14.73,10.21 14.46,10.56L8.18,18.94C7.93,19.27 7.93,19.72 8.18,20.05L14.46,28.43V28.44Z"

// ===================== 形状 AVD pathData（bouncer_shape_*，36 viewport 中心 0,0） =====================

/**
 * PinShapeAdapter 形状库（array/updated_bouncer_pin_shapes =
 * [bouncer_shape_1..6]）的静态 pathData——squircle / 圆 / 圆角方 /
 * 圆（密点变体）/ 竖椭圆 / squircle 变体，均为 36×36 viewport、中心 (0,0)。
 */
private val PIN_SHAPE_PATHS = listOf(
    // shape_1：squircle
    "M-8.34 -3.45 C-7.46,-5.58 -5.58,-7.46 -3.45,-8.34 C-1.33,-9.22 1.33,-9.22 3.45,-8.34 C5.58,-7.46 7.46,-5.58 8.34,-3.45 C9.22,-1.33 9.22,1.33 8.34,3.45 C7.46,5.58 5.58,7.46 3.45,8.34 C1.33,9.22 -1.33,9.22 -3.45,8.34 C-5.58,7.46 -7.46,5.58 -8.34,3.45 C-9.22,1.33 -9.22,-1.33 -8.34,-3.45",
    // shape_2：圆 r9
    "M9 0 C9,-2.3 7.99,-4.74 6.36,-6.36 C4.74,-7.99 2.3,-9 0,-9 C-2.3,-9 -4.74,-7.99 -6.36,-6.36 C-7.99,-4.74 -9,-2.3 -9,0 C-9,2.3 -7.99,4.74 -6.36,6.36 C-4.74,7.99 -2.3,9 0,9 C2.3,9 4.74,7.99 6.36,6.36 C7.99,4.74 9,2.3 9,0",
    // shape_3：圆角方
    "M6.35 6.37 C2.84,9.88 -2.85,9.88 -6.36,6.37 C-6.36,6.37 -6.37,6.37 -6.37,6.37 C-9.88,2.85 -9.88,-2.84 -6.37,-6.35 C-2.85,-9.86 2.84,-9.86 6.35,-6.35 C6.35,-6.35 6.35,-6.34 6.35,-6.34 C9.86,-2.83 9.86,2.86 6.35,6.37",
    // shape_4：圆（密点控制点变体）
    "M8.98 -0.01 C9,-1.16 8.76,-2.33 8.32,-3.4 C7.86,-4.49 7.18,-5.52 6.35,-6.36 C5.55,-7.18 4.58,-7.84 3.53,-8.27 C2.42,-8.74 1.2,-9 0,-9 C-1.19,-9 -2.4,-8.74 -3.5,-8.29 C-4.56,-7.85 -5.54,-7.18 -6.35,-6.36 C-7.16,-5.56 -7.83,-4.58 -8.27,-3.52 C-8.73,-2.42 -8.96,-1.2 -8.98,-0.01 C-9,1.09 -8.8,2.21 -8.39,3.22 C-7.91,4.37 -7.22,5.45 -6.35,6.35 C-5.56,7.17 -4.56,7.83 -3.51,8.27 C-2.41,8.73 -1.19,8.97 0,8.98 C1.1,9 2.24,8.8 3.26,8.37 C4.39,7.9 5.45,7.2 6.35,6.35 C7.13,5.61 7.77,4.69 8.18,3.7 C8.67,2.53 8.96,1.26 8.98,-0.01",
    // shape_5：竖椭圆
    "M-2.78 -9.43 C-1.02,-10 1.02,-10 2.78,-9.43 C4.54,-8.85 6.19,-7.65 7.28,-6.15 C8.37,-4.65 9,-2.71 9,-0.86 C9,1 8.37,2.93 7.28,4.43 C6.19,5.94 4.55,7.13 2.78,7.71 C1.02,8.28 -1.02,8.28 -2.78,7.71 C-4.54,7.13 -6.19,5.94 -7.28,4.43 C-8.37,2.93 -9,1 -9,-0.86 C-9,-2.71 -8.37,-4.65 -7.28,-6.15 C-6.19,-7.65 -4.55,-8.85 -2.78,-9.43",
    // shape_6：squircle 变体
    "M8.33 -4.31 C7.45,-6.43 5.58,-8.31 3.45,-9.19 C1.33,-10.07 -1.33,-10.07 -3.45,-9.19 C-5.58,-8.31 -7.45,-6.43 -8.33,-4.31 C-9.21,-2.18 -9.21,0.47 -8.33,2.59 C-7.45,4.72 -5.58,6.59 -3.45,7.47 C-1.33,8.35 1.33,8.35 3.45,7.47 C5.58,6.59 7.45,4.72 8.33,2.59 C9.21,0.47 9.21,-2.18 8.33,-4.31"
)

/**
 * 每个形状 AVD 的"绽放"中间态 pathData（objectAnimator② 33→66ms 的 morph
 * 目标）——静态形胀成四瓣花形，67ms 起再落定回静态形。
 */
private val PIN_SHAPE_BLOOM_PATHS = listOf(
    // shape_1 花形
    "M-13.65 -3.95 C-16.31,-10.09 -10.09,-16.31 -3.95,-13.65 C-0.76,-12.26 0.77,-12.23 3.95,-13.65 C9.91,-16.31 16.31,-10.09 13.65,-3.95 C12.26,-0.76 12.26,0.76 13.65,3.95 C16.31,10.09 9.91,16.31 3.95,13.65 C0.76,12.22 -0.76,12.26 -3.95,13.65 C-10.09,16.31 -16.31,10.09 -13.65,3.95 C-12.26,0.75 -12.25,-0.73 -13.65,-3.95",
    // shape_2 花形
    "M15.06 7.12 C15.06,7.12 5.57,-11.84 5.57,-11.84 C4.43,-14.13 2.23,-15.28 0.02,-15.28 C-2.18,-15.28 -4.39,-14.13 -5.53,-11.84 C-5.53,-11.84 -15.01,7.12 -15.01,7.12 C-17.62,12.34 -12.27,18.03 -6.91,15.56 C-3.18,13.84 -1.9,13.04 0.02,13.04 C1.94,13.04 4.59,14.43 6.96,15.56 C12.14,18.03 17.67,12.34 15.06,7.12",
    // shape_3 花形
    "M11.96 11.96 C6.61,17.31 -2.06,17.31 -7.41,11.96 C-7.41,11.96 -11.96,7.42 -11.96,7.42 C-17.31,2.06 -17.31,-6.61 -11.96,-11.96 C-6.61,-17.31 2.06,-17.31 7.42,-11.96 C7.42,-11.96 11.96,-7.41 11.96,-7.41 C17.31,-2.06 17.31,6.61 11.96,11.96",
    // shape_4 花形
    "M15.94 0 C15.94,-2.68 12.74,-2.45 11.62,-4.58 C10.5,-6.72 13.17,-9.54 11.27,-11.27 C9.37,-13 6.84,-10.78 4.74,-11.54 C2.63,-12.3 2.77,-15.94 0,-15.94 C-2.77,-15.94 -2.85,-12.34 -4.73,-11.52 C-6.62,-10.71 -9.31,-13.21 -11.27,-11.27 C-13.23,-9.33 -10.95,-7.11 -11.55,-4.93 C-12.15,-2.77 -15.94,-2.78 -15.94,0 C-15.94,2.78 -12.4,2.92 -11.62,4.69 C-10.85,6.47 -13.32,9.29 -11.27,11.27 C-9.22,13.25 -6.57,10.83 -4.82,11.64 C-3.07,12.46 -2.63,15.94 0,15.94 C2.63,15.94 2.64,12.52 4.72,11.67 C6.8,10.82 9.66,13.2 11.27,11.27 C12.88,9.34 10.62,6.93 11.65,4.63 C12.68,2.34 15.94,2.68 15.94,0",
    // shape_5 花形
    "M-3.08 -15.05 C-1.24,-16.37 1.24,-16.37 3.08,-15.05 C3.08,-15.05 13.71,-7.34 13.71,-7.34 C15.57,-5.99 16.34,-3.59 15.63,-1.4 C15.63,-1.4 11.59,11.01 11.59,11.01 C10.88,13.18 8.86,14.65 6.59,14.66 C6.59,14.66 -6.59,14.66 -6.59,14.66 C-8.86,14.65 -10.88,13.18 -11.59,11.01 C-11.59,11.01 -15.63,-1.4 -15.63,-1.4 C-16.34,-3.59 -15.57,-5.99 -13.71,-7.34 C-13.71,-7.34 -3.08,-15.05 -3.08,-15.05",
    // shape_6 花形
    "M14.18 -5.39 C14.18,-5.39 4.53,-15.04 4.53,-15.04 C2.03,-17.55 -2.03,-17.55 -4.53,-15.04 C-4.53,-15.04 -14.18,-5.39 -14.18,-5.39 C-16.69,-2.89 -16.69,1.17 -14.18,3.67 C-14.18,3.67 -4.53,13.32 -4.53,13.32 C-2.03,15.83 2.03,15.83 4.53,13.32 C4.53,13.32 14.18,3.67 14.18,3.67 C16.69,1.17 16.69,-2.89 14.18,-5.39"
)

/** 剥掉 pathData 末尾孤立的命令字母（AVD 资源以裸 c/z 表示闭合，无参数）。 */
private fun stripTrailingCommands(data: String): String {
    var s = data.trim()
    while (s.isNotEmpty() && s.last().isLetter()) s = s.dropLast(1).trimEnd()
    return s
}

/**
 * 解析 AVD pathData 为扁平浮点数组（支持 M/L/C 及隐式重复，足够覆盖
 * bouncer_shape_* 全部路径；这些路径结构恒为 M + C×n，故每两个浮点即
 * 一组 (x, y) 坐标，可直接做 morph 与平移）。
 */
private fun parsePathFloats(data: String): FloatArray {
    val s = stripTrailingCommands(data)
    val out = ArrayList<Float>(64)
    var i = 0
    val n = s.length
    var cmd = ' '
    fun nextFloat(): Float {
        while (i < n && (s[i] == ' ' || s[i] == ',')) i++
        val st = i
        if (i < n && (s[i] == '-' || s[i] == '+')) i++
        while (i < n && (s[i].isDigit() || s[i] == '.')) i++
        if (st == i) throw IllegalArgumentException("bad path at $i: $s")
        return s.substring(st, i).toFloat()
    }
    while (i < n) {
        while (i < n && (s[i] == ' ' || s[i] == ',')) i++
        if (i >= n) break
        if (s[i].isLetter()) {
            cmd = s[i]
            i++
        }
        when (cmd) {
            'M', 'm', 'L', 'l' -> {
                out.add(nextFloat()); out.add(nextFloat())
            }
            'C', 'c' -> {
                repeat(6) { out.add(nextFloat()) }
            }
            else -> throw IllegalArgumentException("unsupported cmd $cmd")
        }
    }
    return out.toFloatArray()
}

/** 同构 path 的逐控制点线性插值（AVD pathData objectAnimator 语义）。 */
private fun morphFloats(from: FloatArray, to: FloatArray, t: Float): FloatArray {
    val out = FloatArray(from.size)
    for (i in from.indices) out[i] = from[i] + (to[i] - from[i]) * t
    return out
}

/** 由扁平浮点数组重建 [Path]（M + C×n，自动 close）。 */
private fun buildPath(floats: FloatArray): Path {
    val p = Path()
    if (floats.size < 2) return p
    p.moveTo(floats[0], floats[1])
    var i = 2
    while (i + 5 < floats.size) {
        p.cubicTo(
            floats[i], floats[i + 1], floats[i + 2],
            floats[i + 3], floats[i + 4], floats[i + 5]
        )
        i += 6
    }
    p.close()
    return p
}

/** 平移扁平坐标：把 AVD 中依赖 group translate 的路径移到以 (0,0) 为中心。 */
private fun shiftedFloats(data: String, dx: Float, dy: Float): FloatArray {
    val f = parsePathFloats(data)
    var i = 0
    while (i + 1 < f.size) {
        f[i] += dx
        f[i + 1] += dy
        i += 2
    }
    return f
}

private val PIN_SHAPE_FLOATS: List<FloatArray> = PIN_SHAPE_PATHS.map { parsePathFloats(it) }
private val PIN_SHAPE_BLOOM_FLOATS: List<FloatArray> =
    PIN_SHAPE_BLOOM_PATHS.map { parsePathFloats(it) }

/**
 * v422：各形状静态 pathData 的**包围盒中心**（viewport 单位）。
 *
 * PIN_SHAPE_PATHS 注释虽称"中心 (0,0)"，但逐个核对包围盒发现 shape_5
 * （竖椭圆，y ∈ [-10, 8.28]）与 shape_6（squircle 变体，y ∈ [-10.07, 8.35]）
 * 的几何中心实际偏低约 0.86 单位——同屏多形状时视觉中心不在一条线上，
 * 用户反馈"位置有偏差，没有对齐一致"。绘制时按此表把每个形状的包围盒
 * 中心对准槽中心（见 drawShapeIndicators / onDraw）。
 */
private val PIN_SHAPE_CENTERS: List<FloatArray> = PIN_SHAPE_FLOATS.map { f ->
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    var i = 0
    while (i + 1 < f.size) {
        minX = minOf(minX, f[i])
        maxX = maxOf(maxX, f[i])
        minY = minOf(minY, f[i + 1])
        maxY = maxOf(maxY, f[i + 1])
        i += 2
    }
    floatArrayOf((minX + maxX) / 2f, (minY + maxY) / 2f)
}

/**
 * pinDotAvd（bouncer_shape_outline）：r5 描边圆环、strokeWidth 3
 * （原 path 中心 (-13.24,-8.11)，group translate (31.237,26.112) →
 *  平移到 (0,0) 后中心即 viewport 中心 (18,18)）。
 */
private val RING_FLOATS =
    shiftedFloats(
        "M-13.24 -13.11 C-10.48,-13.11 -8.24,-10.87 -8.24,-8.11 " +
            "C-8.24,-5.35 -10.48,-3.11 -13.24,-3.11 " +
            "C-16,-3.11 -18.24,-5.35 -18.24,-8.11 " +
            "C-18.24,-10.87 -16,-13.11 -13.24,-13.11",
        13.24f, 8.11f
    )

/**
 * pinDeleteAvd（bouncer_shape_delete）的三态填充圆（原 path 中心
 * (-13.54,-8.54)，group translate (31.54,26.54) → 平移到 (0,0)）：
 * 大圆 r9 → 小圆 r3 → 中圆 r5。
 */
private val DELETE_BIG_FLOATS =
    shiftedFloats(
        "M-13.54 -17.54 C-8.57,-17.54 -4.54,-13.51 -4.54,-8.54 " +
            "C-4.54,-3.57 -8.57,0.46 -13.54,0.46 " +
            "C-18.51,0.46 -22.54,-3.57 -22.54,-8.54 " +
            "C-22.54,-13.51 -18.51,-17.54 -13.54,-17.54",
        13.54f, 8.54f
    )
private val DELETE_SMALL_FLOATS =
    shiftedFloats(
        "M-13.54 -11.54 C-11.88,-11.54 -10.54,-10.2 -10.54,-8.54 " +
            "C-10.54,-6.88 -11.88,-5.54 -13.54,-5.54 " +
            "C-15.2,-5.54 -16.54,-6.88 -16.54,-8.54 " +
            "C-16.54,-10.2 -15.2,-11.54 -13.54,-11.54",
        13.54f, 8.54f
    )
private val DELETE_MID_FLOATS =
    shiftedFloats(
        "M-13.54 -13.54 C-10.78,-13.54 -8.54,-11.3 -8.54,-8.54 " +
            "C-8.54,-5.78 -10.78,-3.54 -13.54,-3.54 " +
            "C-16.3,-3.54 -18.54,-5.78 -18.54,-8.54 " +
            "C-18.54,-11.3 -16.3,-13.54 -13.54,-13.54",
        13.54f, 8.54f
    )

/**
 * 单个 M3E 风格 PIN 键——行为抄 [com.android.keyguard.NumPadKey] +
 * [com.android.keyguard.NumPadAnimator]（LineageOS 24）：
 *
 *  - 背景 GradientDrawable，静态 cornerRadius = h/2（正圆）；
 *  - 按下：cornerRadius h/2→h/4（33ms LINEAR）+ 颜色 33ms 渐入 pressed +
 *    数字 textScaleX 1→1.35（横向挤压，Android 16 M3E 按压语言）；
 *  - 松手：300ms STANDARD 全部回弹（圆角矩形 → 正圆）；
 *  - v422 退格键（[setAsDelete]）为透明模式：类原生 NumPadButton 的
 *    image-button 分支常态背景取 surface_effect 极淡色（等效透明），
 *    无 ripple——按下仅背景渐入 pressed + 图标变色 + 图标挤压。
 */
class M3EPinButton(context: Context) : View(context) {

    var label: String = ""
    var onTap: (() -> Unit)? = null
    private var isDelete = false
    /** v416：确认键（可变长 PIN：输入非空才显示，移到键盘右下角）。 */
    private var isConfirm = false
    /**
     * v426：实色块键（自由 PIN 的退格/确认键）。常态画实色莫奈块 +
     * 对色图标，按下反相亮度 + 高饱和。定长 PIN 的退格键仍是透明背景
     * （[bgTransparent]=true），故不是块键。
     */
    private var isAccentBlock = false

    private val night: Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    // 缺省调色：种子色取到之前先用中性色，取到后由 [applyColors] 覆盖。
    private var surfaceColor = if (night) 0xFF2A2A2E.toInt() else 0xFFE9E0F5.toInt()
    private var pressColor = if (night) 0xFF3B3B42.toInt() else 0xFFD6C4F0.toInt()
    private var textColor = if (night) 0xFFE6E0E9.toInt() else 0xFF1A1C1E.toInt()
    private var textPressedColor = textColor

    private val bg = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(surfaceColor)
    }
    private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    private val deleteArrowPath: Path = parseSvgPath(NATIVE_DELETE_ARROW)
    // 圆角矩形外框：原矢量由「外框 + 内框」两个子路径组成，靠 EVEN_ODD 填充
    // 形成"仅边框"的细环（即原矢量 clip-path 的等效效果）。绝不可 STROKE——
    // 描边会沿内、外两条边各画一遍，形成中间那道高亮重线。
    private val deleteRectPath: Path = parseSvgPath(NATIVE_DELETE_RECT).apply {
        fillType = Path.FillType.EVEN_ODD
    }
    private val deleteBounds: RectF = run {
        val b = RectF().also { deleteArrowPath.computeBounds(it, true) }
        val b2 = RectF().also { deleteRectPath.computeBounds(it, true) }
        b.union(b2)
        b
    }
    /**
     * v423：确认键图标 = 类原生 ic_keyboard_tab_36dp（key_enter 的
     * android:src，Tab 象形「→|」：右向箭头 + 右侧竖条，单 path 双子路径）。
     * 运行时用 framework 的 android.util.PathParser 解析（支持 H/v/h/l/V/z）；
     * 不可用时回退到 AOSP_CONFIRM_PATH（同款简化绝对坐标版）。
     */
    private val confirmPaths: List<Path> = runCatching {
        val cls = Class.forName("android.util.PathParser")
        val m = cls.getMethod("createPathFromPathData", String::class.java)
        listOf(m.invoke(null, CONFIRM_PATH_TAB) as Path)
    }.getOrElse { listOf(parseSvgPath(AOSP_CONFIRM_PATH)) }
    private val confirmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // 动画驱动状态（对应 NumPadAnimator 的可动画量）。
    private var cornerRadius = 0f
    private var textScaleX = 1f
    internal var bgColor = surfaceColor
    internal var fgColor = textColor
    private var down = false
    private val animators = ArrayList<android.animation.ValueAnimator>(4)

    /**
     * v422：透明背景模式（退格键）——跟随类原生 NumPadButton 的
     * image-button 语言（NumPadAnimator.reloadColors 实证）：
     * 常态背景色取 `pin_bouncer_action_button_bg`（→ surface_effect 系
     * 极淡色，等效透明），故不画背景圆；**类原生不绘制 ripple**——
     * 按压反馈完全由 NumPadAnimator 四连承担：背景色 33ms 渐入
     * bgPressed（浮现实色圆）+ 图标色 primary→pressed + 图标
     * textScaleX 1→1.35 横向挤压 + cornerRadius h/2→h/4。
     * 用户明确要求"跟随类原生样式"，故不自绘 ripple。
     */
    private var bgTransparent = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable = true
    }

    /**
     * @param transparentBg v423：定长 PIN（4/6 位）退格键无背景色块
     *   （类原生 image-button 语言：常态 surface_effect 极淡色≈透明）；
     *   可变长 PIN 页退格键保留实色背景圆（用户要求）。
     */
    fun setAsDelete(transparentBg: Boolean = true) {
        isDelete = true
        label = ""
        contentDescription = "delete"
        bgTransparent = transparentBg
        // v426：仅「实色块」退格键（可变长 PIN，transparentBg=false）才是块键。
        isAccentBlock = !transparentBg
        if (!down) bgColor = if (bgTransparent) 0 else surfaceColor
        invalidate()
    }

    /** v416：确认键（右箭头），类原生 key_enter 的图标语言。 */
    fun setAsConfirm() {
        isConfirm = true
        label = ""
        contentDescription = "enter"
        // v426：确认键恒为实色块键。
        isAccentBlock = true
    }

    /**
     * 注入种子色派生的全套用色（MonetColors tonal 规范）。
     * 按压态不打断（保持当前按压色，松手时自然回落新常态色）。
     */
    fun applyColors(colors: M3EPinColors) {
        if (isAccentBlock) {
            // v426：自由 PIN 退格/确认键——实色莫奈块 + 反相图标。
            surfaceColor = colors.delBlock
            pressColor = colors.delBlockPressed
            textColor = colors.delIcon
            textPressedColor = colors.delIconPressed
        } else {
            surfaceColor = colors.surface
            // v426：按压态底色用更高饱和的版本，按下时色相变化更明显。
            pressColor = colors.pressedVivid
            // v412：数字与删除键图标改用 accent。on-surface 只有 C* 4，在键面上
            // 就是一坨灰，用户反馈"按钮控件里的文本取色太淡"——它根本没上色。
            // v427：深色模式字符改用浅色 accent（浅色模式色块同源色），压低饱和观感。
            textColor = colors.keyText
            textPressedColor = colors.keyText
        }
        if (!down) {
            // 透明模式（退格键）常态背景 = 透明（类原生 surface_effect 等效）。
            bgColor = if (bgTransparent) 0 else surfaceColor
            fgColor = textColor
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // NumPadAnimator.onLayout：mStartRadius = h/2；静态态背景为全圆。
        cornerRadius = h / 2f
        bg.cornerRadius = cornerRadius
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        // v422：透明模式（退格键）常态不画背景圆；按压时 bgColor 已渐入
        // pressed（NumPadAnimator image-button 语言），此刻才画出浮现实色圆。
        if (!bgTransparent) {
            bg.setColor(bgColor)
            bg.setBounds(0, 0, w.toInt(), h.toInt())
            bg.setCornerRadius(cornerRadius)
            bg.draw(canvas)
        } else if (bgColor != 0) {
            bg.setColor(bgColor)
            bg.setBounds(0, 0, w.toInt(), h.toInt())
            bg.setCornerRadius(cornerRadius)
            bg.draw(canvas)
        }

        if (isDelete) {
            // 类原生 pin_bouncer_delete_outline：填充回退箭头 + EVEN_ODD 填充的
            // 圆角矩形细边框（外框+内框两个子路径，填充即得"仅边框"环）。
            val target = dp(26f)
            val bw = (deleteBounds.right - deleteBounds.left).coerceAtLeast(1f)
            val bh = (deleteBounds.bottom - deleteBounds.top).coerceAtLeast(1f)
            val scale = target / maxOf(bw, bh)
            canvas.save()
            // v423：退格/确认键图标按压无形变（用户要求）——textScaleX
            // 挤压仅作用于数字文本，图标键直接平移缩放居中。
            canvas.translate(w / 2f, h / 2f)
            canvas.scale(scale, scale)
            canvas.translate(
                -(deleteBounds.left + deleteBounds.right) / 2f,
                -(deleteBounds.top + deleteBounds.bottom) / 2f
            )
            iconPaint.color = fgColor
            canvas.drawPath(deleteRectPath, iconPaint)   // 细边框环（EVEN_ODD）
            canvas.drawPath(deleteArrowPath, iconPaint)  // 内部回退箭头（实心）
            canvas.restore()
        } else if (isConfirm) {
            // v423：类原生 ic_keyboard_tab_36dp 原矢量图标（36 viewport，
            // 单 path 双子路径：右向箭头 + 右侧竖条 = Tab 象形「→|」）。
            // 照 los17 原生 sysui 的包围盒缩放居中绘制。
            val target = dp(26f)
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (p in confirmPaths) {
                val b = RectF().also { p.computeBounds(it, true) }
                minX = minOf(minX, b.left); minY = minOf(minY, b.top)
                maxX = maxOf(maxX, b.right); maxY = maxOf(maxY, b.bottom)
            }
            val bw = (maxX - minX).coerceAtLeast(1f)
            val bh = (maxY - minY).coerceAtLeast(1f)
            val scale = target / maxOf(bw, bh)
            canvas.save()
            // v423：确认键图标按压同样无形变（用户要求）。
            canvas.translate(w / 2f, h / 2f)
            canvas.scale(scale, scale)
            canvas.translate(-(minX + maxX) / 2f, -(minY + maxY) / 2f)
            iconPaint.color = fgColor
            for (p in confirmPaths) canvas.drawPath(p, iconPaint)
            canvas.restore()
        } else if (label.isNotEmpty()) {
            // style/Widget.TextView.NumPadKey.Digit：textSize = 32dp。
            fgPaint.color = fgColor
            fgPaint.textSize = dp(32f)
            val baseline = h / 2f - (fgPaint.descent() + fgPaint.ascent()) / 2f
            canvas.save()
            // NumPadAnimator lambda case 3/7：mDigitTextView.setTextScaleX(1→1.35)。
            // 仅横向拉伸数字（背景不缩放），即 M3E 的"横向挤压"。
            canvas.scale(textScaleX, 1f, w / 2f, h / 2f)
            canvas.drawText(label, w / 2f, baseline, fgPaint)
            canvas.restore()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // v407：禁用态（键盘已淡出 / OPPO 密码错误锁定）一律不响应触摸。
        // 之前只是把 alpha 动画到 0，view 仍 VISIBLE，手指点上去照样触发
        // onTap——真机实测"划到指纹页后按钮看不见却能点响"。
        if (!isEnabled || !isShown) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down = true
                parent?.requestDisallowInterceptTouchEvent(true)
                isPressed = true
                press()
            }
            MotionEvent.ACTION_UP -> {
                if (down) {
                    // 锁屏按压触感（NumPadKey 用 MSDL KEYPRESS_STANDARD，模块内退化为系统触感）。
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onTap?.invoke()
                }
                release()
            }
            MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    /** NumPadButton.onTouchEvent DOWN：mExpandAnimatorSet.start()。 */
    private fun press() {
        cancelAnims()
        val h = height.toFloat()
        if (h <= 0f) return
        // 1) cornerRadius h/2 → h/4（33ms LINEAR）
        animate(cornerRadius, h / 4f, PRESS_DURATION, LinearInterpolator()) {
            cornerRadius = it; invalidate()
        }
        // 2) 背景色 normal → pressed（33ms LINEAR）。透明模式（退格键）起点
        // 为透明色，即类原生 image-button"按下浮出实色圆"的语言。
        animateColor(bgColor, pressColor, PRESS_DURATION, LinearInterpolator()) {
            bgColor = it; invalidate()
        }
        // 3) 文字/图标色 → pressed（33ms LINEAR）
        animateColor(fgColor, textPressedColor, PRESS_DURATION, LinearInterpolator()) {
            fgColor = it; invalidate()
        }
        // 4) textScaleX 1 → 1.35（33ms LINEAR）。v423：退格/确认键图标
        //    按压无形变（用户要求），仅数字文本挤压。
        if (!isDelete && !isConfirm) {
            animate(textScaleX, TEXT_SCALE_PRESS, PRESS_DURATION, LinearInterpolator()) {
                textScaleX = it; invalidate()
            }
        }
    }

    /** NumPadButton.onTouchEvent UP/CANCEL：mContractAnimatorSet.start()（300ms STANDARD）。 */
    private fun release() {
        down = false
        isPressed = false
        cancelAnims()
        val h = height.toFloat()
        if (h <= 0f) return
        // 透明模式（退格键）常态背景 = 透明，松手渐隐回无背景。
        val bgTarget = if (bgTransparent) 0 else surfaceColor
        animate(cornerRadius, h / 2f, RELEASE_DURATION, standardInterpolator()) {
            cornerRadius = it; invalidate()
        }
        animateColor(bgColor, bgTarget, RELEASE_DURATION, standardInterpolator()) {
            bgColor = it; invalidate()
        }
        animateColor(fgColor, textColor, RELEASE_DURATION, standardInterpolator()) {
            fgColor = it; invalidate()
        }
        // v423：图标键（退格/确认）无 textScaleX 回弹（按压时也未挤压）。
        if (!isDelete && !isConfirm) {
            animate(textScaleX, 1f, RELEASE_DURATION, standardInterpolator()) {
                textScaleX = it; invalidate()
            }
        }
    }

    private fun cancelAnims() {
        animators.forEach { it.cancel() }
        animators.clear()
    }

    private fun animate(
        from: Float, to: Float, dur: Long,
        interp: android.view.animation.Interpolator,
        onUpdate: (Float) -> Unit
    ) {
        val a = android.animation.ValueAnimator.ofFloat(from, to).apply {
            duration = dur
            interpolator = interp
            addUpdateListener { onUpdate(it.animatedValue as Float) }
            start()
        }
        animators.add(a)
    }

    private fun animateColor(
        from: Int, to: Int, dur: Long,
        interp: android.view.animation.Interpolator,
        onUpdate: (Int) -> Unit
    ) {
        val a = android.animation.ValueAnimator.ofArgb(from, to).apply {
            duration = dur
            interpolator = interp
            addUpdateListener { onUpdate(it.animatedValue as Int) }
            start()
        }
        animators.add(a)
    }

    override fun onDetachedFromWindow() {
        cancelAnims()
        super.onDetachedFromWindow()
    }
}

/**
 * 3 列键的行容器：按 [KeyguardPINView.updateMargins$1] 的语义复刻——
 * 每键宽 = (行宽 - 2×12dp)/3、高 = 宽（dimensionRatio "1"，正圆）；
 * 横屏（orientation == 2）时键高 = 0.66×宽（NumPadKey.onMeasure 1059648963f）。
 * 键右间距 12dp（最后一个不设），对应 Flow 的 horizontalGap。
 */
private class KeyRow(context: Context) : LinearLayout(context) {

    /** 键边长：由键盘按「同尺寸占位」约束算好后下发；<= 0 时按行宽自算。 */
    var keySize: Int = 0

    init {
        orientation = HORIZONTAL
        // 水平居中：尺寸受限（三键总宽 < 行宽）时不会偏左。
        gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val gap = dp(KEY_GAP_DP)
        val keyW = if (keySize > 0) {
            keySize
        } else {
            val available = (
                MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
                ).toFloat()
            ((available - gap * 2) / 3f).toInt().coerceAtLeast(0)
        }
        val landscape =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val keyH = if (landscape) (keyW * 0.66f).toInt() else keyW
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val isLast = i == childCount - 1
            val lp = LayoutParams(keyW, keyH)
            if (!isLast) lp.rightMargin = gap
            c.layoutParams = lp
        }
        super.onMeasure(widthMeasureSpec, keyHeightMeasureSpec(keyH))
    }

    private fun keyHeightMeasureSpec(h: Int): Int =
        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
}

/**
 * PinShapeHintingView 单个 ImageView 槽的运行时状态。
 *
 * 对应 LineageOS 24 [com.android.keyguard.PinShapeHintingView] 的子 view：
 * 初始 pinDotAvd（圆环），append 时播放形状 AVD，delete 时播放
 * pinDeleteAvd，动画结束回到圆环空态。
 */
private class ShapeSlot(val shapeIdx: Int) {
    /** 形状静态 pathData（AVD 落定态）。 */
    val staticFloats: FloatArray = PIN_SHAPE_FLOATS[shapeIdx]

    /** 形状"花形"中间态 pathData（AVD 33→66ms 的 morph 目标）。 */
    val bloomFloats: FloatArray = PIN_SHAPE_BLOOM_FLOATS[shapeIdx]

    var animator: android.animation.ValueAnimator? = null

    /** [MODE_EMPTY] / [MODE_APPEND] / [MODE_DELETE]。 */
    var mode: Int = MODE_EMPTY

    /** 当前帧绘制用扁平坐标。 */
    var pathFloats: FloatArray = RING_FLOATS

    /** AVD scaleX/scaleY（0→1，67ms）。 */
    var scale: Float = 0f

    /** pinDeleteAvd 填充 alpha（1 保持 150ms 后 1→0）。 */
    var fillAlpha: Float = 1f

    /** pinDeleteAvd 描边 strokeWidth（0 保持 150ms 后 0→3）。 */
    var strokeW: Float = 3f
}

/**
 * 密码指示器——两种形态共用同一套 M3E 形状 AVD 数据：
 *
 *  - [shapeMode] = true（**定长** PIN：4 位 / 6 位 + 满格自动验证，
 *    对应 KeyguardPinViewController.updateAutoConfirmationState 的
 *    autoConfirm && pinLength == 6 && !disabled）：PinShapeHintingView
 *    形态——[pinLength] 个 30dp 槽水平居中（无间距），空槽为 r5 描边
 *    圆环；append 播放"图形→绽放→落定"（33+33+283ms，scale 0→1 67ms）；
 *    delete 播放填充收缩淡出 + 圆环淡入（150+200ms）；reset 对所有已填
 *    槽同步 delete。整行宽度恒定，不做重定位动画。
 *    v422：4 位与 6 位完全同一形态（此前 4 位被误分流到可变长分支）。
 *
 *  - [shapeMode] = false（可变长 PIN，无满格自动确认、带确认键那页）：
 *    v421 起同为 M3E 形状——每个字符一个 30dp 槽（间距 10dp），
 *    **不画空槽圆环**，整行居中；append 播同款形状 AVD；整行随条目
 *    增减动画重定位（[ROW_SHIFT_MS]）；退格单条目收缩淡出
 *    （[ENTRY_REMOVE_MS]）后移除；reset（输错密码）逐项错峰淡出——
 *    "逐渐淡出"，每项移除后整行再重定位。
 */
class M3EPinDots(context: Context, private val pinLength: Int = 4) : View(context) {

    /**
     * 可变长形态的单个条目：字符 + 形状 AVD 运行时状态。
     * 数据与 [ShapeSlot] 同源（bouncer_shape AVD），差异只在生命周期：
     * Entry 随输入增删，ShapeSlot 是固定槽。
     */
    private class Entry(val whichChar: Char, val shapeIdx: Int) {
        /** 形状静态 pathData（AVD 落定态）。 */
        val staticFloats: FloatArray = PIN_SHAPE_FLOATS[shapeIdx]

        /** 形状"花形"中间态 pathData（AVD 33→66ms 的 morph 目标）。 */
        val bloomFloats: FloatArray = PIN_SHAPE_BLOOM_FLOATS[shapeIdx]

        /**
         * 当前帧绘制用扁平坐标。初值取 staticFloats（而非 RING_FLOATS）：
         * v422——RING 是空槽圆环，若动画首帧前发生绘制会以 FILL 画出一个
         * 实心圆点（用户反馈"键入后图形→圆点"的疑似来源之一）。
         */
        var pathFloats: FloatArray = staticFloats

        /** AVD scaleX/scaleY（0→1，67ms）。 */
        var scale: Float = 0f

        /** 整体透明度 0→1（退格收缩 / 输错淡出）。 */
        var alpha: Float = 1f

        /** 正在淡出移除（不计入 chars()，避免 diff 错位）。 */
        var removing = false

        /** append AVD / 退格收缩动画。 */
        var animator: android.animation.ValueAnimator? = null

        /** 淡出动画（退格 / reset 共用字段，按需取消）。 */
        var alphaAnim: android.animation.ValueAnimator? = null
    }

    /**
     * v422：定长形态（pinLength > 0，4/6 位满格自动验证）→ PinShapeHintingView
     * 形态；pinLength = 0（可变长 PIN）→ 无空槽的可变长形态。
     */
    private val shapeMode = pinLength > 0

    // ===================== 可变长形态状态 =====================
    private val states = ArrayList<Entry>()

    /**
     * v421：整行左缘 x（动画值）。条目增减 → 整行重新居中 → 该值滑动到
     * 新目标（见 [updateRowTarget]）——即"插入新字符时整行左右位移，
     * 而不是硬切"。
     */
    private var rowX = 0f
    private var rowXAnimator: android.animation.ValueAnimator? = null

    // ===================== 定长形状形态状态 =====================
    /** PinShapeAdapter：shapes 列表 shuffle 后 getShape(pos) = shapes[pos % 6]。 */
    private val shapeOrder: IntArray =
        (0 until SHAPE_LIBRARY_SIZE).shuffled().toIntArray()
    private val slots = ArrayList<ShapeSlot>(pinLength.coerceAtLeast(1))
    private var shapePosition = 0
    private val shapeEntry = StringBuilder()

    /** v421：可变长形态的形状取序光标（shuffle 序列循环取用）。 */
    private var shapeCursor = 0

    // 形状 AVD 内联插值器（$bouncer_shape_1__0__0/1/2 与 __1__0/1 实证）。
    private val morphInInterp = PathInterpolator(0.167f, 0.167f, 0.833f, 0.833f)
    private val morphOutInterp = PathInterpolator(0.7f, 0f, 0.6f, 1f)
    private val scaleInInterp = PathInterpolator(0.001f, 0f, 0.5f, 1f)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val cellW = dp(SHAPE_CELL_W_DP).toFloat()
        private val cellGap = dp(SHAPE_CELL_GAP_DP).toFloat()

    private val night: Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    private var dotColor = if (night) 0xFFE6E0E9.toInt() else 0xFF1A1C1E.toInt()

    /** v410：注入种子色派生的指示器用色（primary，有彩；on-surface 太黑看不出）。 */
    fun applyColors(colors: M3EPinColors) {
        dotColor = colors.accent
        paint.color = dotColor
        invalidate()
    }

    init {
        paint.color = dotColor
        setWillNotDraw(false)
        if (shapeMode) {
            // v422：定长槽数 = pinLength（4 或 6，与用户设置的 PIN 位数一致）。
            for (i in 0 until pinLength) slots.add(ShapeSlot(shapeOrder[i]))
        }
    }

    /** 当前已输入字符序列（用于 hook 侧 diff；淡出中的条目不计入）。 */
    fun chars(): String =
        if (shapeMode) shapeEntry.toString()
        else states.filter { !it.removing }.joinToString("") { it.whichChar.toString() }

    /** append(char)：定长形态播形状 AVD；可变长形态新增 Entry + 形状 AVD + 整行重定位。 */
    fun append(c: Char) {
        if (shapeMode) {
            // HintingView.append：越界保护（mPosition != pinLength 才播）。
            if (shapePosition >= pinLength) return
            shapeEntry.append(c)
            startAppendAnimation(slots[shapePosition])
            shapePosition++
            invalidate()
            return
        }
        // v421：可变长 PIN 亦走 M3E 形状（同款 AVD）：追加到行末、播放入场
        // 动画，并整行动画重定位到新中心（插入新字符的"左右位移动画"）。
        val e = Entry(c, shapeOrder[shapeCursor % SHAPE_LIBRARY_SIZE])
        shapeCursor++
        states.add(e)
        startEntryAppendAnimation(e)
        updateRowTarget(animated = true)
        invalidate()
    }

    /** 退格一位：定长形态播 delete AVD；可变长形态单条目收缩淡出后移除 + 整行重定位。 */
    fun removeLast() {
        if (shapeMode) {
            if (shapePosition <= 0) return
            if (shapeEntry.isNotEmpty()) shapeEntry.deleteCharAt(shapeEntry.length - 1)
            shapePosition--
            startDeleteAnimation(slots[shapePosition])
            invalidate()
            return
        }
        val e = states.lastOrNull { !it.removing } ?: return
        e.removing = true
        e.animator?.cancel()
        e.alphaAnim?.cancel()
        // 收缩 + 淡出（ENTRY_REMOVE_MS）：条目**保持在原位**淡出，结束后才
        // 移除并整行动画重定位——避免"边淡出边左移"的割裂感。
        e.alphaAnim = anim({ v -> e.alpha = v }, e.alpha, 0f, ENTRY_REMOVE_MS, standardInterp())
            .apply {
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        states.remove(e)
                        updateRowTarget(animated = true)
                        invalidate()
                    }
                })
                start()
            }
        // scale 与 alpha 同时长同步缩（视觉一体），复用 animator 字段。
        e.animator = anim({ v -> e.scale = v }, e.scale, 0f, ENTRY_REMOVE_MS, standardInterp())
            .also { it.start() }
    }

    /**
     * 全清（密码错误/重试）：
     *  - 定长形态：HintingView.reset——对所有已填槽同步播放 delete（无错峰）；
     *  - 可变长形态（v421）：逐项错峰**逐渐淡出**（延迟 min(i×40, 200)ms，
     *    抄 PasswordTextView.reset 的 RESET_DELAY_PER_ELEMENT / RESET_MAX_DELAY），
     *    每项结束移除并整行重定位——输错密码后指示器逐渐淡出，而非硬切。
     *
     * 注意必须遍历快照：移除发生在动画结束回调里，边遍历边删会抛
     * ConcurrentModificationException（v401 六位快速输完触发自动验证清空时
     * 的崩溃根因）。
     */
    fun reset() {
        if (shapeMode) {
            for (i in shapePosition - 1 downTo 0) startDeleteAnimation(slots[i])
            shapePosition = 0
            shapeEntry.setLength(0)
            invalidate()
            return
        }
        val snapshot = states.filter { !it.removing }
        snapshot.forEachIndexed { i, e ->
            e.removing = true
            e.animator?.cancel()
            e.alphaAnim?.cancel()
            e.alphaAnim = anim({ v -> e.alpha = v }, e.alpha, 0f, ENTRY_REMOVE_MS, standardInterp())
                .apply {
                    startDelay = minOf(i * 40L, 200L)
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            states.remove(e)
                            updateRowTarget(animated = true)
                            invalidate()
                        }
                    })
                    start()
                }
        }
    }

    /**
     * v421：是否还有可见 / 待移除的内容（错误反馈守卫）。
     * 全空时不播错误波浪——避开 bouncer 生命周期里的无谓 reset。
     * 注意 reset 的淡出过程中条目仍在（alpha > 0），守卫照样放行。
     */
    fun isShowingContent(): Boolean = when {
        shapeMode -> slots.any { it.mode != MODE_EMPTY } || shapePosition > 0
        else -> states.any { it.alpha > 0.01f }
    }

    // ===================== 形状形态：AVD 播放 =====================

    /**
     * append 动画（bouncer_shape_N AVD，总 350ms）：
     * scale 0→1（67ms）；pathData 0→33ms 保持静态形 → 33→66ms morph 成
     * 四瓣花形 → 67→350ms 花形落定回静态形。
     */
    private fun startAppendAnimation(slot: ShapeSlot) {
        slot.animator?.cancel()
        slot.mode = MODE_APPEND
        slot.scale = 0f
        slot.animator = startShapeAvd(
            { slot.scale = it },
            { slot.pathFloats = it },
            slot.staticFloats,
            slot.bloomFloats
        )
    }

    /**
     * v421：可变长条目的 append 动画——与定长槽 [startAppendAnimation]
     * 同一支 AVD（bouncer_shape_N），只是作用在 [Entry] 上。
     */
    private fun startEntryAppendAnimation(e: Entry) {
        e.animator?.cancel()
        e.scale = 0f
        e.animator = startShapeAvd(
            { e.scale = it },
            { e.pathFloats = it },
            e.staticFloats,
            e.bloomFloats
        )
    }

    /**
     * 形状 AVD 的共用帧驱动（定长槽 / 可变长条目共用）：
     * scale 0→1（67ms，scaleInInterp）；pathData 0→33ms 保持静态形 →
     * 33→66ms morph 成四瓣花形（morphInInterp）→ 67→350ms 花形落定回
     * 静态形（morphOutInterp）。返回**未 start 之外**的 animator 句柄
     * （内部已 start），供调用方按需取消。
     */
    private fun startShapeAvd(
        scaleSetter: (Float) -> Unit,
        floatsSetter: (FloatArray) -> Unit,
        staticFloats: FloatArray,
        bloomFloats: FloatArray
    ): android.animation.ValueAnimator {
        val a = android.animation.ValueAnimator.ofFloat(0f, SHAPE_ANIM_TOTAL.toFloat()).apply {
            duration = SHAPE_ANIM_TOTAL
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                scaleSetter(
                    if (t < SHAPE_SCALE_IN) {
                        scaleInInterp.getInterpolation(
                            (t / SHAPE_SCALE_IN.toFloat()).coerceIn(0f, 1f)
                        )
                    } else {
                        1f
                    }
                )
                floatsSetter(
                    when {
                        t < SHAPE_MORPH_HOLD -> staticFloats
                        t < SHAPE_MORPH_HOLD + SHAPE_MORPH_BLOOM -> morphFloats(
                            staticFloats, bloomFloats,
                            morphInInterp.getInterpolation(
                                ((t - SHAPE_MORPH_HOLD) / SHAPE_MORPH_BLOOM.toFloat())
                                    .coerceIn(0f, 1f)
                            )
                        )
                        else -> morphFloats(
                            bloomFloats, staticFloats,
                            morphOutInterp.getInterpolation(
                                ((t - SHAPE_MORPH_HOLD - SHAPE_MORPH_BLOOM) /
                                    SHAPE_MORPH_SETTLE.toFloat()).coerceIn(0f, 1f)
                            )
                        )
                    }
                )
                invalidate()
            }
            start()
        }
        return a
    }

    /**
     * delete 动画（pinDeleteAvd，总 350ms）：填充圆 r9→r3（150ms）→ r5
     * （200ms），填充 alpha 1 保持 150ms 后 1→0；描边圆环同步 morph 且
     * strokeWidth 0 保持 150ms 后 0→3。结束即回到空槽圆环态。
     */
    private fun startDeleteAnimation(slot: ShapeSlot) {
        slot.animator?.cancel()
        slot.mode = MODE_DELETE
        slot.animator = android.animation.ValueAnimator
            .ofFloat(0f, SHAPE_ANIM_TOTAL.toFloat())
            .apply {
                duration = SHAPE_ANIM_TOTAL
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    val phase = if (t < DELETE_FILL_SHRINK) {
                        t / DELETE_FILL_SHRINK.toFloat()
                    } else {
                        (t - DELETE_FILL_SHRINK) / DELETE_FADE.toFloat()
                    }
                    val e = morphInInterp.getInterpolation(phase.coerceIn(0f, 1f))
                    slot.pathFloats = if (t < DELETE_FILL_SHRINK) {
                        morphFloats(DELETE_BIG_FLOATS, DELETE_SMALL_FLOATS, e)
                    } else {
                        morphFloats(DELETE_SMALL_FLOATS, DELETE_MID_FLOATS, e)
                    }
                    slot.fillAlpha = if (t < DELETE_FILL_SHRINK) 1f else 1f - e
                    slot.strokeW = if (t < DELETE_FILL_SHRINK) 0f else 3f * e
                    invalidate()
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        // 终态 = pinDotAvd 圆环（与 delete AVD 末帧一致）。
                        if (slot.mode == MODE_DELETE) {
                            slot.mode = MODE_EMPTY
                            slot.pathFloats = RING_FLOATS
                            slot.strokeW = 3f
                            invalidate()
                        }
                    }
                })
                start()
            }
    }

    // ===================== 可变长形态：整行重定位（v421） =====================

    /**
     * 按当前条目数算整行宽度并使整行水平居中。
     *
     * 正在淡出的条目（removing）**仍占槽位**——它们要在原位淡完才移除，
     * 移除时才触发下一次重定位；否则会出现"边淡出边左移"的割裂感。
     *
     * animated = true：rowX 以 [ROW_SHIFT_MS]（STANDARD）滑动到新目标，
     * 即插入/删除字符时的整行"左右位移动画"；false 直接落定（首次
     * layout / 尺寸变化，见 [onSizeChanged]）。
     */
    private fun updateRowTarget(animated: Boolean) {
        val n = states.size
        val total = n * cellW + maxOf(0, n - 1) * cellGap
        val target = width / 2f - total / 2f
        if (!animated || width <= 0) {
            rowXAnimator?.cancel()
            rowX = target
            return
        }
        if (abs(target - rowX) < 0.5f) {
            rowX = target
            return
        }
        rowXAnimator?.cancel()
        rowXAnimator = android.animation.ValueAnimator.ofFloat(rowX, target).apply {
            duration = ROW_SHIFT_MS
            interpolator = standardInterp()
            addUpdateListener { rowX = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // 宽度变化（首次 layout / 旋转）→ 整行立即重新居中，不播滑动。
        updateRowTarget(animated = false)
        invalidate()
    }

    private fun anim(
        setter: (Float) -> Unit, from: Float, to: Float,
        dur: Long, interp: android.view.animation.Interpolator
    ): android.animation.ValueAnimator {
        val a = android.animation.ValueAnimator.ofFloat(from, to).apply {
            duration = dur
            interpolator = interp
            addUpdateListener { setter(it.animatedValue as Float); invalidate() }
        }
        return a
    }

    // ===================== 绘制 =====================

    override fun onDraw(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.strokeWidth = 0f
        paint.alpha = 255
        if (shapeMode) {
            drawShapeIndicators(canvas)
            return
        }
        if (states.isEmpty()) return
        val n = states.size
        // 固定格宽：整行居中（rowX 为动画值，见 updateRowTarget）、新字符右插。
        val total = n * cellW + maxOf(0, n - 1) * cellGap
        // 超宽兜底：条目过多导致整行超幅时，以行中心为锚整体等比缩小。
        val shrink = if (total > width && width > 0) width / total else 1f
        canvas.save()
        if (shrink < 1f) canvas.scale(shrink, shrink, width / 2f, height / 2f)
        val cy = height / 2f
        val unit = cellW / 36f // AVD viewport 36 → 槽 30dp
        var x = rowX
        for (e in states) {
            if (e.alpha > 0.01f) {
                val cx = x + cellW / 2f
                paint.alpha = (e.alpha * 255f).toInt().coerceIn(0, 255)
                // v422：形状包围盒中心 → 槽中心（同 drawShapeIndicators）。
                val c = PIN_SHAPE_CENTERS[e.shapeIdx]
                canvas.save()
                canvas.translate(cx - c[0] * unit, cy - c[1] * unit)
                canvas.scale(unit * e.scale, unit * e.scale)
                canvas.drawPath(buildPath(e.pathFloats), paint)
                canvas.restore()
            }
            x += cellW + cellGap
        }
        canvas.restore()
        paint.alpha = 255
    }

    /**
     * 定长形态绘制（keyguard_pin_shape_hinting_view：horizontal LinearLayout、
     * gravity center，[pinLength] 个 30dp ImageView 无间距水平居中）：
     *  - 空槽：pinDotAvd 圆环（r5、strokeWidth 3，36 viewport 单位）；
     *  - append 槽：填充形状（scale 0→1 生长 + pathData morph）；
     *  - delete 槽：填充收缩淡出 + 描边圆环淡入。
     *
     * v422：append 槽按 [PIN_SHAPE_CENTERS] 做包围盒中心归一化——shape_5/6
     * 的 pathData 几何中心天生偏低约 0.86 viewport 单位，不修正则同屏多形状
     * 视觉中心不齐（用户反馈"位置有偏差，没有对齐一致"）。
     */
    private fun drawShapeIndicators(canvas: Canvas) {
        val slotPx = dp(SHAPE_SIZE_DP).toFloat()
        if (slotPx <= 0f) return
        val unit = slotPx / 36f // AVD viewport 36 → 槽 30dp
        val total = slotPx * slots.size
        var x = width / 2f - total / 2f
        val cy = height / 2f
        for (slot in slots) {
            val cx = x + slotPx / 2f
            when (slot.mode) {
                MODE_EMPTY -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 3f
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.scale(unit, unit)
                    canvas.drawPath(buildPath(RING_FLOATS), paint)
                    canvas.restore()
                }
                MODE_APPEND -> {
                    paint.style = Paint.Style.FILL
                    // 形状包围盒中心 → 槽中心（RING/DELETE 已预先居中，无需此步）。
                    val c = PIN_SHAPE_CENTERS[slot.shapeIdx]
                    canvas.save()
                    canvas.translate(cx - c[0] * unit, cy - c[1] * unit)
                    canvas.scale(unit * slot.scale, unit * slot.scale)
                    canvas.drawPath(buildPath(slot.pathFloats), paint)
                    canvas.restore()
                }
                else -> {
                    // MODE_DELETE：填充（alpha 递减）+ 圆环（strokeWidth 递增）。
                    // delete 画的是已居中的 DELETE_*_FLOATS，不做形状归一化。
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.scale(unit, unit)
                    paint.style = Paint.Style.FILL
                    paint.alpha = (slot.fillAlpha * 255f).toInt().coerceIn(0, 255)
                    canvas.drawPath(buildPath(slot.pathFloats), paint)
                    paint.alpha = 255
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = slot.strokeW
                    canvas.drawPath(buildPath(slot.pathFloats), paint)
                    canvas.restore()
                }
            }
            x += slotPx
        }
    }

    override fun onDetachedFromWindow() {
        if (shapeMode) {
            slots.forEach { it.animator?.cancel() }
        } else {
            rowXAnimator?.cancel()
            states.forEach { e ->
                e.animator?.cancel(); e.alphaAnim?.cancel()
            }
            states.clear()
        }
        super.onDetachedFromWindow()
    }
}

/**
 * 3×4 M3E PIN 键盘（网格参数抄 LineageOS 24 keyguard_pin_view.xml 的
 * ConstraintLayout Flow：3 列、横纵间距 12dp、每键 1:1 正圆）。
 *
 * @param pinLength PIN 位数。= 6 时指示器走定长形态（PinShapeHintingView：
 *         6 个固定槽、含空槽圆环）；其他位数（含可变长 PIN 的 0）走可变长
 *         形态（v421：同为 M3E 形状、无空槽圆环、整行动画重定位）。
 * @param onDigit 数字键回调（0-9）。
 * @param onDelete 删除键回调。
 * @param withConfirm v416：true 时底行为类原生 [退格, 0, 确认]（可变长 PIN）；
 *        false 维持 [空位, 0, 退格]（定长满格自动验证，无确认键）。
 * @param onConfirm 确认键回调。
 */
class M3EPinKeyboard(
    context: Context,
    private val pinLength: Int = 4,
    var onDigit: (Int) -> Unit = {},
    var onDelete: () -> Unit = {},
    private val withConfirm: Boolean = false,
    var onConfirm: () -> Unit = {}
) : LinearLayout(context) {

    private val dots = M3EPinDots(context, pinLength)

    /** 4 个键行（行号 0~3，入场逐层按此序错峰）。 */
    private val rows = ArrayList<KeyRow>(4)
    /** 全部按键及其所在行号（入场逐格驱动用）。 */
    private val buttons = ArrayList<M3EPinButton>(12)
    private val buttonRows = ArrayList<Int>(12)
    private var deleteButton: M3EPinButton? = null
    /** v416：确认键（withConfirm=true 时非空）。 */
    private var confirmButton: M3EPinButton? = null

    /** adoptMetrics 给定的占位尺寸（<=0 表示未给定，走按宽自适应）。 */
    private var adoptedWidth = 0
    private var adoptedHeight = 0

    /** 当前种子色调色板（未取到时为 null，沿用缺省中性色）。 */
    private var colors: M3EPinColors? = null

    /** 退格键当前是否需要可见（类原生：有输入才显示）。 */
    private var deleteWanted = false
    private var deleteVisible = false

    /** v416：确认键显隐状态（同退格：有输入才显示）。 */
    private var confirmWanted = false
    private var confirmAnimator: android.animation.ValueAnimator? = null

    /** 全部按键是否可交互（淡出后 / OPPO 锁定后为 false）。 */
    private var interactionEnabled = true

    /**
     * v421：正在退场（上滑淡出 / 解锁淡出）。确认键的兜底轮询据此区分
     * "输错密码"与"已解锁"——成功解锁时 COS 也会清掉 editable，若误判
     * 成输错就会在解锁瞬间播一次错误波浪。
     */
    private var dismissing = false

    private var appearAnimator: android.animation.ValueAnimator? = null
    private var disappearAnimator: android.animation.ValueAnimator? = null
    private var deleteAnimator: android.animation.ValueAnimator? = null
    /** v421：错误波浪动画（输错密码时播放，见 [playWrongFeedback]）。 */
    private var errorAnimator: android.animation.AnimatorSet? = null
    /** v421：上次错误反馈时间（去重；hook 与轮询兜底双通道共用）。 */
    private var lastWrongFeedbackAtMs = 0L
    private var lastAppearAtMs = 0L
    private var lastDisappearAtMs = 0L

    /**
     * v549：入场/退场动画是否真正处于进行中。
     *
     * 不能用 ValueAnimator.isStarted() 判断——该方法只要 start() 过就一直为
     * true（即使 end() 已经完成，只有 cancel() 才复位），会让 v455 的卡死
     * 兜底在动画播完后永久失效。冷重启后的故障态正是：按钮停在入场起始
     * alpha=0，但交互又被镜像 hook 恢复 →「看不见却能触摸」。
     */
    private var appearAnimating = false
    private var dismissAnimating = false

    /** 已完整播过一次入场（用于区分"首次入场"与"冗余二次触发"，避免抽搐）。 */
    private var appearPlayed = false

    /** 已请求入场、但视图此刻还不可见（等真正露出再播，避免"过早播放"）。 */
    private var pendingAppear = false
    /** OnPreDraw 边沿检测用的上一次可见态。 */
    private var lastShownState = false
    private var appearRunnable: Runnable? = null

    /**
     * v455：兜底去抖 —— 卡死态（整体 alpha 残留 / 按钮停留起始态）首次被
     * 观测到的时刻。转场（入场 / 退场 / 解锁淡出刚结束）期间，残留态只存在
     * 一两帧就自然被后续流程接管；只有**持续存活**到宽限期之后的残留才是
     * 真正的卡死（如重启后无任何驱动信号）。没有这个宽限，兜底会在转场
     * 瞬间把键盘瞬跳拉亮再被入场动画重置 —— 表现为「密码盘频繁闪一下」。
     */
    private var stuckSinceMs = 0L

    /** 键盘被切走（isShown 由 true→false）时的外部回调（驱动遮罩淡出）。 */
    var onHidden: (() -> Unit)? = null
    /** 键盘露出（isShown 由 false→true）时的外部回调（驱动遮罩淡入）。 */
    var onShown: (() -> Unit)? = null
    /**
     * v421：错误密码的外部重置信号。[playWrongFeedback] 播放前先回调它——
     * 可变长 PIN 用它清空自管 entryBuf，保证数据源与指示器同步归零。
     */
    var onExternalReset: (() -> Unit)? = null
    /**
     * 需要永久压制的 COUI 遗留 view（原生点阵 PinSimpleLockInputWidget）。
     *
     * v405 只在 onShown 时按一次 GONE——但 OPPO 滑回 PIN 页时是**先把它
     * setVisibility(VISIBLE) 再露出页面**，我们按完它又亮，圆点行复活。
     * 改成在 OnPreDraw 里**逐帧压制**：它敢变 VISIBLE，下一帧就被按回 GONE，
     * 同帧内绘制前生效，用户永远看不到它。
     */
    var suppressView: View? = null
    /** v416b：第二个需逐帧压制的 COUI 遗留 view（可变长 PIN 的右上角确认箭头）。 */
    var suppressViewExtra: View? = null

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener { tickVisibility() }

    /**
     * v538：独立可见性看门狗——不依赖 ViewTreeObserver。
     *
     * 冷启动实测故障：密码盘只剩遮罩、所有按键不可见但触摸有效。根因是
     * v434/v455 把「入场触发」与「卡死兜底」全部挂在同一个 [preDrawListener]
     * 上，而它只在 [onAttachedToWindow] 注册一次且当时用 runCatching 静默吞
     * 异常。SystemUI 冷启动时 PIN 页会被反复重建，一旦这次注册落在已经
     * 失效的 observer 上（addOnPreDrawListener 抛 IllegalStateException），
     * 或页面 GONE 期间 pendingAppear 始终无法被消费，键盘就永久停在
     * alpha=0；遮罩则由独立的 [M3EScrimDriver] Choreographer 循环照常显示，
     * 于是呈现「只有遮罩、没有键盘」。
     *
     * 这里用与遮罩同款的 Choreographer 帧循环做第二驱动源，和 OnPreDraw
     * 共用同一个 [tickVisibility] 状态机（状态字段共用，天然去重），
     * 任一驱动源存活即可保证入场一定执行。旧实例 detach 即自行收手，
     * 不会把动画跑在已下树的键盘上。
     */
    private val visibilityChoreographer = Choreographer.getInstance()

    @Volatile
    private var visibilityWatchdogRunning = false

    private val visibilityWatchdogFrame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!visibilityWatchdogRunning) return
            if (!isAttachedToWindow) {
                stopVisibilityWatchdog()
                return
            }
            tickVisibility()
            if (visibilityWatchdogRunning) {
                visibilityChoreographer.postFrameCallback(this)
            }
        }
    }

    private fun startVisibilityWatchdog() {
        if (visibilityWatchdogRunning) return
        visibilityWatchdogRunning = true
        visibilityChoreographer.postFrameCallback(visibilityWatchdogFrame)
    }

    private fun stopVisibilityWatchdog() {
        visibilityWatchdogRunning = false
        visibilityChoreographer.removeFrameCallback(visibilityWatchdogFrame)
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        setPadding(0, dp(4), 0, 0)

        // 指示器行：keyguard_password_height = 80dp（空间不足时由 onMeasure 压缩）。
        addView(dots, LayoutParams(LayoutParams.MATCH_PARENT, dp(PASSWORD_HEIGHT_DP)))

        // 类原生 Flow 顺序：key1..key9, delete_button, key0, key_enter
        // （KeyguardPinBasedInputView.onFinishInflate + keyguard_pin_view.xml）。
        // 定长（满格自动验证）无确认键：底部行取类原生 [退格, 0, 空位]
        // （v422：退格移到左下角——0 的左边，对齐类原生 keyguard_pin_view.xml
        //  的 delete_button → key0 → (ok/space) 布局；此前是 [空位, 0, 退格]）；
        // 可变长 PIN（v416）：底部行取 [退格, 0, 确认]。
        val cells = listOf(
            listOf(1, 2, 3),
            listOf(4, 5, 6),
            listOf(7, 8, 9),
            if (withConfirm) listOf(-2, 0, -3) else listOf(-2, 0, -1) // -1 空位, -2 退格, -3 确认
        )
        cells.forEachIndexed { rowIdx, row ->
            val rl = KeyRow(context)
            for (cell in row) {
                if (cell == -1) {
                    // 底部行空位：占一个键宽，保持 3 列网格对齐。
                    rl.addView(Space(context))
                } else {
                    val btn = M3EPinButton(context)
                    when (cell) {
                        -2 -> {
                            // v423：可变长 PIN 页退格键保留背景色块；
                            // 定长（4/6 位）PIN 页退格键透明背景。
                            btn.setAsDelete(transparentBg = !withConfirm)
                            deleteButton = btn
                            if (withConfirm) {
                                // v416b：可变长 PIN 退格键常驻（类原生要求始终可见）。
                                btn.visibility = VISIBLE
                                btn.alpha = 1f
                            } else {
                                // v407：构造时就把**物理状态**与 deleteWanted=false 对齐。
                                // 否则首次 setDeleteVisible(false) 会被函数开头的
                                // "状态未变则 return" 短路掉，退格键会一直亮在右下角，
                                // 直到第一次真正的状态翻转才消失（真机实测现象）。
                                btn.visibility = INVISIBLE
                                btn.alpha = 0f
                            }
                        }
                        -3 -> {
                            btn.setAsConfirm()
                            confirmButton = btn
                            // v416b：可变长 PIN 确认键常驻（始终可见）。
                            btn.visibility = VISIBLE
                            btn.alpha = 1f
                        }
                        else -> btn.label = cell.toString()
                    }
                    btn.onTap = {
                        when (cell) {
                            -2 -> onDelete()
                            -3 -> onConfirm()
                            else -> onDigit(cell)
                        }
                    }
                    rl.addView(btn)
                    buttons.add(btn)
                    buttonRows.add(rowIdx)
                }
            }
            rows.add(rl)
            // 行间距 = num_pad_key_margin_end 同款 12dp：类原生密码查看行、
            // 每一行数字键之间都有纵向间距（v404 前漏掉了，按钮上下贴死）。
            addView(
                rl,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(KEY_GAP_DP)
                }
            )
        }
    }

    // ===================== 尺寸自适应（同尺寸占位替换，修错位） =====================

    /**
     * 记录被替换的 OPPO 拨盘实测占位尺寸（**只记录，不改写自身 LayoutParams**）。
     *
     * v403 曾把自身宽高钉死成拨盘尺寸 → 高度被压 → 键边长随之被算小，
     * 用户反馈「尺寸也变了」。v404 起键边长**恒由宽度决定**（与 v402 完全
     * 一致），这里记录的尺寸仅用于压缩指示器行的高度上限（见 [onMeasure]），
     * 绝不反过来压缩按钮。
     */
    fun adoptMetrics(widthPx: Int, heightPx: Int) {
        adoptedWidth = widthPx
        adoptedHeight = heightPx
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val gap = dp(KEY_GAP_DP)
        val innerW = w - paddingLeft - paddingRight

        // 键边长：**恒定按宽度算**（三列平分 + 两侧 12dp 间距），与 v402 一致。
        // 行间不留纵向间距（4 行直接堆叠），竖屏总高 = 4×键边长 + 指示器 80dp，
        // 与 v402 完全相同。
        //
        // 刻意不按高度反算键边长（v403 的做法）——那会把按钮压小，用户反馈
        // 「尺寸也变了」。同理，指示器行也保持 v402 的固定 80dp：在 onMeasure
        // 里改子 view 的 LayoutParams 会触发连锁 requestLayout，容易在
        // 「高度→压缩→再测量」之间来回震荡。
        val size = ((innerW - gap * 2) / 3f).toInt().coerceAtLeast(0)
        rows.forEach { it.keySize = size }

        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    // ===================== 入场：11 格逐层浮上来 =====================

    /**
     * 请求入场逐层动画。
     *
     * 视图此刻若还没露出（OPPO 还在做页面切换），**不立即开播**——登记
     * [pendingAppear]，等 OnPreDraw 检测到 isShown 变 true 时再播。这样动画
     * 的 650ms 完整落在"用户看得见密码盘"的时间窗内，不会过早播完。
     */
    /**
     * 请求入场逐层动画。
     *
     * **v434：改为只登记 [pendingAppear]**，真正的开播交由 [tickVisibility]
     * 每帧在 `isShown` 成立时驱动——不再走 `postDelayed(doStartAppear, 120)`。
     * 原因：冷启动 SystemUI 早期 OPPO 会反复重建 PIN 页，postDelayed 的入场
     * 任务偶发跑在已下树的旧键盘实例上，新键盘的按钮/指示器永远收不到 appear
     * → 永久停在 alpha=0（现象：重启后只剩壁纸与遮罩，密码盘与指示器不可见）。
     * 每帧驱动 + 下方 stuck 兜底确保入场一定执行。
     */
    fun requestAppear() {
        pendingAppear = true
    }

    /**
     * 落定入场时机（v434 起开播由 [tickVisibility] 每帧驱动，这里仅登记
     * [pendingAppear] 以复用节流语义，不再自行 postDelayed）。
     */
    private fun scheduleAppear() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastAppearAtMs < TRANSITION_THROTTLE_MS) return
        lastAppearAtMs = now
        pendingAppear = true
    }

    /**
     * v423：把可见按钮预置到入场起始态（alpha=0 + 起始位移）。
     *
     * 淡出终态只把**键盘整体** alpha 归零、按钮 alpha 仍为 1；若不在动画
     * 首帧前先把按钮打到起始态，"alpha=1 复位 → 首帧写入 0"之间至少会
     * 渲染出一帧「整盘全亮」——真机表现为「划回 PIN 页密码盘闪一下，
     * 随后才开始加载动画」。
     */
    private fun resetButtonsToAppearStart() {
        val yTrans = dp(APPEAR_Y_TRANS_DP).toFloat()
        val yOffset = dp(APPEAR_Y_OFFSET_DP).toFloat()
        for (i in buttons.indices) {
            val btn = buttons[i]
            if (btn.visibility != VISIBLE) continue
            btn.alpha = 0f
            btn.translationY = yTrans + yOffset * buttonRows[i]
        }
    }

    /**
     * 入场逐层动画——逐字复刻 KeyguardPINView 的 mAppearAnimator：
     *
     *   per = constrain((fraction - row × 0.1) / (1 - 行数 × 0.1), 0, 1)
     *   p   = LEGACY_DECELERATE(per)
     *   alpha        = p
     *   translationY = (120dp + 10dp × row) × (1 - p)
     *
     * 行号越小越先动 → 从上到下逐层浮上来。
     *
     * v404 去掉了 v403 自加的 scale 0.6→1：类原生这套入场**只有 alpha +
     * 位移**（形变走 setProgress，无缩放），加缩放会让按钮看起来"变小了"。
     *
     * 开头必须先把**键盘自身**的 alpha/位移复位：上一次淡出是刻意不复位
     * 的（见 [requestDisappear]），否则整棵树会一直停在 alpha=0。
     */
    private fun doStartAppear() {
        appearAnimator?.cancel()
        disappearAnimator?.cancel()
        deleteAnimator?.cancel()
        appearAnimating = false
        dismissAnimating = false
        // v421：入场即脱离退场态（兜底轮询的"已解锁"判据复位）。
        dismissing = false
        // v407：淡出时会关掉交互（防"看不见却能点"），入场必须开回来。
        setInteractionEnabled(true)
        alpha = 1f
        translationY = 0f
        val yTrans = dp(APPEAR_Y_TRANS_DP).toFloat()
        val yOffset = dp(APPEAR_Y_OFFSET_DP).toFloat()
        // v423：预置入场起始态（doStartAppear 可能被 OnPreDraw 兜底直接
        // 调用，不经 scheduleAppear，故此处同样兜一次）。
        resetButtonsToAppearStart()
        // 插值器与逐格时长分母：单 animator 驱动全树，绝不能在每帧循环里新建。
        val interp = legacyDecelerate()
        val span = 1f - APPEAR_ROW_COUNT * APPEAR_ROW_DELAY_FACTOR
        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = APPEAR_TOTAL_MS
            interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val fraction = a.animatedValue as Float
                for (i in buttons.indices) {
                    val btn = buttons[i]
                    // 隐藏中的键（无输入时的退格键）不参与逐层动画，也不被
                    // 复位到 alpha=1——否则它的淡入动画会被入场"提前充好值"，
                    // 等用户输入时就是瞬间出现、没有淡入。
                    if (btn.visibility != VISIBLE) continue
                    val row = buttonRows[i]
                    val per = ((fraction - row * APPEAR_ROW_DELAY_FACTOR) / span)
                        .coerceIn(0f, 1f)
                    val p = interp.getInterpolation(per)
                    btn.alpha = p
                    btn.translationY = (yTrans + yOffset * row) * (1f - p)
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    buttons.forEach {
                        it.translationY = 0f
                        it.scaleX = 1f
                        it.scaleY = 1f
                        if (it.visibility == VISIBLE) it.alpha = 1f
                    }
                    appearAnimating = false
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    appearAnimating = false
                }
            })
        }
        appearAnimator = anim
        appearAnimating = true
        anim.start()
    }

    // ===================== 退场：上滑淡出 =====================

    /**
     * 上滑淡出——复刻 KeyguardPinViewController.startDisappearAnimation
     * （AppearAnimationUtils.createAnimation(view, 0, 200, mDisappearYTranslation, …)）：
     * 200ms 内整体 translationY 0 → -110dp、alpha 1 → 0。
     *
     * **动画结束后刻意不复位**（v403 的 bug）：OPPO 的切页动画通常比这
     * 200ms 长，v403 在 onAnimationEnd 里立刻把 alpha 复位回 1，于是键盘在
     * 切页动画还没走完时"唰"地又整个亮回来——用户看到的就是「向上滑动进入
     * 指纹解锁，按钮控件没有正常消失」。现在保持淡出终态，由入场（[doStartAppear]
     * 或 OnPreDraw 兜底）负责复位。
     *
     * 刻意**不做 isShown 门控**：上滑时键盘此刻必定可见（切换还没执行），
     * 且必须抢在 OPPO 切页之前开播，否则动画会在隐藏的页面里空跑。
     */
    fun requestDisappear(onEnd: (() -> Unit)? = null) {
        // 上滑淡出只认第一次触发（多驱动源并发）。
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastDisappearAtMs < TRANSITION_THROTTLE_MS) return
        lastDisappearAtMs = now
        dismissing = true
        // v453：离场后置位，下次进入重新播放入场动画。
        appearPlayed = false
        pendingAppear = false
        appearRunnable?.let { removeCallbacks(it) }
        appearRunnable = null
        appearAnimator?.cancel()
        disappearAnimator?.cancel()
        appearAnimating = false
        dismissAnimating = false
        val y = dp(DISAPPEAR_Y_TRANS_DP).toFloat()
        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DISAPPEAR_MS
            interpolator = standardInterp()
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                translationY = -y * t
                alpha = 1f - t
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    // 保持终态（alpha=0 / 位移 -110dp），不复位。
                    translationY = -y
                    alpha = 0f
                    // v407：同时关掉交互。真机实测：划到指纹页后键盘虽然看不见
                    // （alpha=0）但仍 VISIBLE，手指点到原位置依然会触发按键。
                    setInteractionEnabled(false)
                    onEnd?.invoke()
                    dismissAnimating = false
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    dismissAnimating = false
                }
            })
        }
        disappearAnimator = anim
        dismissAnimating = true
        anim.start()
    }

    /**
     * v413：解锁成功的淡出。**只动 alpha，不做位移**。
     *
     * 位移由 COS 对 PIN 页整体做的 dismiss 动画负责——我们的键盘在页面里，
     * 会被一起带着上移。这里要是再叠一份 -110dp 的位移，就会变成"双倍位移"，
     * 视觉上密码盘直接飞出屏幕。
     *
     * 原生（COS）的拨盘在解锁时是"上移 + 淡出"：位移来自页面，alpha 是它
     * 自己做的。我们把 dial 换成 M3EPinKeyboard 后，位移继承到了、alpha 那个
     * 动画却随 dial 一起被移除，于是只剩"向上移动、没有淡出"。
     */
    fun requestUnlockFade() {
        if (alpha <= 0.01f) return
        // v453：离场后置位，下次进入重新播放入场动画。
        appearPlayed = false
        // v421：解锁淡出同样置退场态（兜底轮询据此收手，不在解锁瞬间误播波浪）。
        dismissing = true
        appearAnimator?.cancel()
        appearRunnable?.let { removeCallbacks(it) }
        appearRunnable = null
        pendingAppear = false
        disappearAnimator?.cancel()
        appearAnimating = false
        dismissAnimating = false
        val from = alpha
        val anim = android.animation.ValueAnimator.ofFloat(from, 0f).apply {
            duration = UNLOCK_FADE_MS
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { a -> alpha = a.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    alpha = 0f
                    setInteractionEnabled(false)
                    dismissAnimating = false
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    dismissAnimating = false
                }
            })
        }
        disappearAnimator = anim
        dismissAnimating = true
        anim.start()
    }

    /**
     * 交互开关：关掉后所有按键不再响应触摸。
     *
     * 两处使用：
     *   · 淡出结束（防"划到指纹页后看不见却能点"）；
     *   · OPPO 密码错误次数过多锁定时（镜像它对原拨盘的 setEnabled(false)）。
     */
    fun setInteractionEnabled(enabled: Boolean) {
        interactionEnabled = enabled
        isEnabled = enabled
        buttons.forEach { it.isEnabled = enabled }
    }

    /** v421：是否正在退场（上滑淡出 / 解锁淡出）——确认键兜底轮询判"已解锁"用。 */
    fun isDismissing(): Boolean = dismissing

    /**
     * 直接恢复到「完全显示 + 可交互」的静态态（不播动画）。
     *
     * OPPO 密码错误锁定解除时会对原拨盘 setVisibility(VISIBLE)，我们跟随
     * 时用它把键盘从"淡出终态"（alpha=0 / 交互关闭）一次性拉回。
     */
    fun settleVisible() {
        // v549：静态恢复必须同时清掉“动画仍在进行”的旧状态，否则卡死兜底
        // 会因为 isStarted 残留（或我们自己的标志未复位）而永不再次接管。
        appearAnimator?.cancel()
        disappearAnimator?.cancel()
        appearAnimating = false
        dismissAnimating = false
        pendingAppear = false
        stuckSinceMs = 0L
        alpha = 1f
        translationY = 0f
        dismissing = false
        setInteractionEnabled(true)
        buttons.forEach {
            it.translationY = 0f
            it.scaleX = 1f
            it.scaleY = 1f
            if (it.visibility == VISIBLE) it.alpha = 1f
        }
    }

    /** 取消一切进行中的动画并复位（onPause 后又被 onResume 时用）。 */
    fun cancelTransitions() {
        appearAnimator?.cancel()
        disappearAnimator?.cancel()
        appearAnimator = null
        disappearAnimator = null
        appearAnimating = false
        dismissAnimating = false
        pendingAppear = false
        stuckSinceMs = 0L
        dismissing = false
        // v453：重置入场标记，onResume 后重新播放入场动画。
        appearPlayed = false
        appearRunnable?.let { removeCallbacks(it) }
        appearRunnable = null
        translationY = 0f
        alpha = 1f
        buttons.forEach {
            it.translationY = 0f
            it.scaleX = 1f
            it.scaleY = 1f
            // 同上：隐藏中的退格键保持 alpha=0，别把它的淡入提前充好值。
            if (it.visibility == VISIBLE) it.alpha = 1f
        }
    }

    // ===================== 可见性边沿检测（通用兜底驱动） =====================

    /**
     * 键盘当前是否已完整落定（整体 + 所有可见按键都已 alpha≈1）。
     * 用于区分"首次/合法入场"与"冗余二次触发"——后者不应再重播动画，否则会
     * 出现「按钮被重置回起始态 → 抽搐一下 → 再继续动画」的现象。
     */
    private fun isFullyShown(): Boolean =
        alpha >= 0.99f && buttons.none { it.visibility == VISIBLE && it.alpha < 0.99f }

    /**
     * 可见性状态机——检查 isShown 边沿与卡死态：
     *
     *   false → true：补播入场 + 通知遮罩淡入（任何驱动源漏掉都能兜住）
     *   true  → false：收尾（清掉待播任务）+ 通知遮罩淡出
     *
     * v538：由 [preDrawListener] 与 [visibilityWatchdogFrame] 两个独立驱动源
     * 共同调用。所有状态字段（pendingAppear / lastShownState / stuckSinceMs /
     * appearPlayed）都在这里独占修改，重入时天然幂等，不会重复播动画。
     * 不再假设 OnPreDraw 是"唯一"驱动——冷启动竞态下它会失效。
     */
    private fun tickVisibility(): Boolean {
        // 逐帧压制 COUI 原生点阵 / 密码栏（见 suppressView 注释）。
        suppressView?.let { if (it.visibility != GONE) it.visibility = GONE }
        suppressViewExtra?.let { if (it.visibility != GONE) it.visibility = GONE }
        val shown = isShown

        // v434：每帧驱动入场——[pendingAppear] 一旦成立且键盘已可见，立即开播。
        // 不再依赖 postDelayed，规避冷启动重建竞态吞掉入场动画（详见 requestAppear）。
        // v453：抑制冗余二次触发——switcher / flipper / onPinResumed 三路都会调用
        // requestAppear，动画进行中或已完整落定时再触发只会把按钮 alpha 重置回 0、
        // 造成「抽搐一下」。故仅在「未在播」且「尚未完整落定（含首次入场）」时开播。
        if (pendingAppear && shown) {
            pendingAppear = false
            val running = appearAnimator?.isRunning == true
            if (!running && (!appearPlayed || !isFullyShown())) {
                appearPlayed = true
                doStartAppear()
            }
        }

        if (shown != lastShownState) {
            lastShownState = shown
            if (shown) {
                val running = appearAnimator?.isRunning == true
                if (alpha < 1f && !running && (!appearPlayed || !isFullyShown())) {
                    // 兜底恢复：上一次淡出把键盘留在 alpha=0，而这回露出没有
                    // 任何 OPPO 信号（全部驱动源都漏了）。不兜这个底，键盘会
                    // 永久隐形——宁可多播一次入场，也不能不显示。
                    appearPlayed = true
                    doStartAppear()
                } else if (!interactionEnabled) {
                    // 兜底恢复交互：页面已完全显示、却还关着交互，说明淡出后
                    // 没收到任何"入场"信号。不然键盘看得见却点不动。
                    setInteractionEnabled(true)
                }
                onShown?.invoke()
            } else {
                pendingAppear = false
                appearRunnable?.let { removeCallbacks(it) }
                appearRunnable = null
                onHidden?.invoke()
            }
        }

        // v434→v455→v549：兜底防卡死（带稳定期去抖）。
        //
        // v454 教训：无条件「任一不可见即兜底」会在**转场残留态**上误触发——
        // 退场动画刚播完的瞬间（dismissing=true、alpha=0、页面还在屏上），
        // settleVisible 会把键盘瞬跳拉亮，随后的入场动画又把它重置回 0 重播
        // —— 表现为「密码盘闪得更频繁」。
        //
        // v455 原方案用 ValueAnimator.isStarted() 代替 isRunning()，但 Android
        // 的 isStarted() 在 end() 之后仍为 true（只有 cancel() 才复位），
        // 导致任何一次正常播完的入场/退场都会**永久关闭**这个兜底。这正是
        // v538  watchdog 已存在、冷重启后按钮仍停在起始态的根因。
        //
        // v549 改为显式维护 [appearAnimating] / [dismissAnimating]：start 时
        // 置位，end/cancel 时清位；再配合 [STUCK_GRACE_MS] 稳定期，既不会
        // 误伤正常转场，也能真正拉回冷重启后的卡死隐藏态。
        val appearRunning = appearAnimating
        val disappearRunning = dismissAnimating
        if (shown && !pendingAppear && !appearRunning && !disappearRunning) {
            val btnStuck = buttons.any { it.visibility == VISIBLE && it.alpha < 0.5f }
            val kbHidden = alpha < 0.99f
            if (btnStuck || kbHidden) {
                val now = android.os.SystemClock.uptimeMillis()
                if (stuckSinceMs == 0L) {
                    stuckSinceMs = now
                } else if (now - stuckSinceMs >= STUCK_GRACE_MS) {
                    stuckSinceMs = 0L
                    settleVisible()
                }
            } else {
                stuckSinceMs = 0L
            }
        }
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastShownState = isShown
        // v538：注册失败必须可见——原先 runCatching 静默吞异常，冷启动时
        // observer 偶发已 dead，导致唯一驱动源悄悄失效、无从排查。
        runCatching { viewTreeObserver.addOnPreDrawListener(preDrawListener) }
            .onFailure {
                android.util.Log.w(
                    "M3EPinKeyboard",
                    "preDraw listener register failed; watchdog only: $it"
                )
            }
        // 第二驱动源：与遮罩同款 Choreographer 循环，不依赖 ViewTreeObserver。
        startVisibilityWatchdog()
        // attach 当帧立即跑一次：若此时已可见且 pendingAppear 已登记，
        // 不必等下一帧 OnPreDraw（极端情况下它可能永不到来）。
        tickVisibility()
    }

    // ===================== 退格键：按输入显隐 + 淡入淡出 =====================

    /**
     * 退格键可见性——复刻 KeyguardPinViewController.updateAutoConfirmationState：
     *
     *   if (autoConfirm) {
     *       mBackspaceKey.setVisibility(
     *           mPasswordEntry.mText.length() <= 0 ? INVISIBLE : VISIBLE);
     *   }
     *
     * 类原生是直接切可见性（无动画）；这里按用户要求补 150ms 淡入淡出。
     * 隐藏用 INVISIBLE（保留占位），与类原生一致——底行不会塌陷。
     */
    fun setDeleteVisible(want: Boolean, animated: Boolean = true) {
        if (want == deleteWanted) return
        deleteWanted = want
        val btn = deleteButton ?: return
        deleteAnimator?.cancel()
        if (!animated) {
            deleteVisible = want
            btn.visibility = if (want) VISIBLE else INVISIBLE
            btn.alpha = if (want) 1f else 0f
            return
        }
        if (want) {
            deleteVisible = true
            btn.visibility = VISIBLE
            deleteAnimator = android.animation.ValueAnimator.ofFloat(btn.alpha, 1f).apply {
                duration = DELETE_VISIBILITY_MS
                interpolator = standardInterp()
                addUpdateListener { btn.alpha = it.animatedValue as Float }
                start()
            }
        } else {
            deleteAnimator = android.animation.ValueAnimator.ofFloat(btn.alpha, 0f).apply {
                duration = DELETE_VISIBILITY_MS
                interpolator = standardInterp()
                addUpdateListener { btn.alpha = it.animatedValue as Float }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!deleteWanted) {
                            deleteVisible = false
                            btn.visibility = INVISIBLE
                        }
                    }
                })
                start()
            }
        }
    }

    // ===================== 取色 =====================

    /**
     * v416：确认键可见性——类原生 KeyguardPinBasedInputView.onUserInputChanged：
     * mOkButton 在有输入时 VISIBLE、无输入时 INVISIBLE。这里同退格键补 150ms 淡入淡出。
     */
    fun setConfirmVisible(want: Boolean, animated: Boolean = true) {
        val btn = confirmButton ?: return
        if (want == confirmWanted) return
        confirmWanted = want
        confirmAnimator?.cancel()
        if (!animated) {
            btn.visibility = if (want) VISIBLE else INVISIBLE
            btn.alpha = if (want) 1f else 0f
            return
        }
        if (want) {
            btn.visibility = VISIBLE
            confirmAnimator = android.animation.ValueAnimator.ofFloat(btn.alpha, 1f).apply {
                duration = DELETE_VISIBILITY_MS
                interpolator = standardInterp()
                addUpdateListener { btn.alpha = it.animatedValue as Float }
                start()
            }
        } else {
            confirmAnimator = android.animation.ValueAnimator.ofFloat(btn.alpha, 0f).apply {
                duration = DELETE_VISIBILITY_MS
                interpolator = standardInterp()
                addUpdateListener { btn.alpha = it.animatedValue as Float }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!confirmWanted) btn.visibility = INVISIBLE
                    }
                })
                start()
            }
        }
    }

    // ===================== 取色 =====================

    /** 注入种子色派生的全套用色（键盘 + 指示器一起）。 */
    fun setColors(c: M3EPinColors) {
        colors = c
        buttons.forEach { it.applyColors(c) }
        dots.applyColors(c)
    }

    // ===================== 错误反馈：逐渐淡出 + 类原生错误波浪（v421） =====================

    /**
     * 类原生错误波浪——1:1 抄 LineageOS 24
     * [com.android.keyguard.KeyguardPinBasedInputViewController.startErrorAnimation]：
     * 按**阅读顺序**（1-9、退格、0、确认）逐键错峰 [ERROR_STAGGER_MS]；
     * 每键 AnimatorSet：scaleX/scaleY 1→[ERROR_SCALE_MIN]（[ERROR_SHRINK_MS]，
     * Interpolators.STANDARD——"按钮突然变小"）→ 再 →1（[ERROR_RETURN_MS]，
     * STANDARD——"非线性快速回到正常大小"）；全部 playTogether 成波浪。
     *
     * 顺序显式重建（不依赖 buttons 的布局顺序）：定长模式底行是
     * [空位, 0, 退格]，可变长是 [退格, 0, 确认]，两种布局都归一到
     * 类原种的阅读顺序。
     */
    private fun playErrorAnimation() {
        errorAnimator?.cancel()
        val wave = ArrayList<M3EPinButton>(12)
        buttons
            .filter { it.label.length == 1 && it.label[0] in '1'..'9' }
            .sortedBy { it.label.toInt() }
            .forEach { wave.add(it) }
        deleteButton?.let { wave.add(it) }
        buttons.firstOrNull { it.label == "0" }?.let { wave.add(it) }
        confirmButton?.let { wave.add(it) }
        if (wave.isEmpty()) return
        val sets = ArrayList<android.animation.Animator>(wave.size)
        wave.forEachIndexed { i, btn ->
            val downX = android.animation.ObjectAnimator.ofFloat(
                btn, View.SCALE_X, 1f, ERROR_SCALE_MIN
            )
            val downY = android.animation.ObjectAnimator.ofFloat(
                btn, View.SCALE_Y, 1f, ERROR_SCALE_MIN
            )
            val upX = android.animation.ObjectAnimator.ofFloat(
                btn, View.SCALE_X, ERROR_SCALE_MIN, 1f
            )
            val upY = android.animation.ObjectAnimator.ofFloat(
                btn, View.SCALE_Y, ERROR_SCALE_MIN, 1f
            )
            downX.duration = ERROR_SHRINK_MS
            downY.duration = ERROR_SHRINK_MS
            upX.duration = ERROR_RETURN_MS
            upY.duration = ERROR_RETURN_MS
            downX.interpolator = standardInterp()
            downY.interpolator = standardInterp()
            upX.interpolator = standardInterp()
            upY.interpolator = standardInterp()
            val seq = android.animation.AnimatorSet().apply {
                play(downX).with(downY)
                play(upX).after(downX)
                play(upY).after(downY)
                startDelay = i * ERROR_STAGGER_MS
            }
            sets.add(seq)
        }
        errorAnimator = android.animation.AnimatorSet().apply {
            playTogether(sets)
            start()
        }
    }

    /**
     * v421：输错密码反馈 = 指示器**逐渐淡出**（[M3EPinDots.reset]）+ 按键
     * **错误波浪**（[playErrorAnimation]）。
     *
     * 三重守卫防误播：
     *   · 键盘不可见（已解锁/已切走）→ 不播；
     *   · 指示器已全空（无谓 reset）→ 不播；
     *   · [WRONG_FEEDBACK_DEDUP_MS] 去重——COS resetPasswordText hook 与
     *     确认键轮询兜底两条通道都会调它，防止同一场错误播两次。
     */
    fun playWrongFeedback(wave: Boolean = true) {
        if (!isShown) return
        if (!dots.isShowingContent()) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastWrongFeedbackAtMs < WRONG_FEEDBACK_DEDUP_MS) return
        lastWrongFeedbackAtMs = now
        // 先清数据源（可变长 PIN 的 entryBuf），再淡出指示器。
        onExternalReset?.invoke()
        dots.reset()
        if (wave) playErrorAnimation()
    }

    // ===================== entry 同步 =====================

    /**
     * 按控制器 entry 全量同步指示器（hook setEntry 统一驱动）。
     * 与当前显示序列 diff：变长→append、变短→退格收缩、归零→reset。
     * 同时驱动退格键显隐（有输入才显示）。
     */
    fun syncEntry(entry: String) {
        val cur = dots.chars()
        when {
            entry == cur -> Unit
            entry.isEmpty() -> if (cur.isNotEmpty()) dots.reset()
            entry.length > cur.length -> {
                for (i in cur.length until entry.length) dots.append(entry[i])
            }
            entry.length < cur.length -> {
                repeat(cur.length - entry.length) { dots.removeLast() }
            }
            else -> {
                // 同长不同内容（极少见，如 PIN 混淆重排）：重置后重放。
                dots.reset()
                entry.forEach { dots.append(it) }
            }
        }
        if (withConfirm) {
            // v416b：可变长 PIN 的退格 + 确认键常驻显示（类原生要求二者始终可见）。
            setDeleteVisible(true)
            setConfirmVisible(true)
        } else {
            setDeleteVisible(entry.isNotEmpty())
        }
    }

    override fun onDetachedFromWindow() {
        // v538：旧实例下树即停帧循环——绝不能把入场动画跑在已下树的键盘上
        // （v434 注释里记录过这个坑）。
        stopVisibilityWatchdog()
        runCatching {
            val vto = viewTreeObserver
            if (vto.isAlive) vto.removeOnPreDrawListener(preDrawListener)
        }
        appearRunnable?.let { removeCallbacks(it) }
        appearRunnable = null
        appearAnimator?.cancel()
        disappearAnimator?.cancel()
        deleteAnimator?.cancel()
        confirmAnimator?.cancel()
        errorAnimator?.cancel()
        super.onDetachedFromWindow()
    }
}

/**
 * 背景色块遮罩——锁屏 ↔ 密码盘切换时全屏淡入淡出。
 *
 * ## v408：又改回「独立子 view」
 *
 * 走过的三段弯路，都记下来免得再踩：
 *   · v403/v404：独立 view 插 PIN 页层级（第 0 位 / 最近 FrameLayout）
 *     → 插哪都被盖住，纯盲猜层级；
 *   · v405~v407：改画在**祖先容器的背景 drawable** 上 → 倒是"不可能被盖"，
 *     但代价是**改了 SystemUI 自己的容器**：OPPO 切页时容器会被重建/替换，
 *     旧容器上那个色块我们再也没机会收回来 —— 真机表现为"划回 PIN 后壁纸
 *     上残留一层删不掉的孤儿遮罩"。
 *
 * v408 回到独立 view，但把两件事做对：
 *   1. **挂载点排除密码盘页本身**，往上取最外层的可重叠容器（见
 *      CoSSplashModule.findScrimHost），这样 PIN↔指纹 切换时遮罩不会被带走；
 *   2. **PIN 页销毁时 removeView 回收**（attach 状态监听），绝不留下孤儿。
 *
 * 颜色由种子色按 MonetColors tonal 规范派生（深色 L*16→24 / 浅色 L*97→90）。
 */
class M3EPinScrim(context: Context) : View(context) {
    private var animator: android.animation.ValueAnimator? = null

    /** 注入种子色派生的遮罩色。 */
    fun applyColors(colors: M3EPinColors) {
        setBackgroundColor(colors.scrim)
    }

    /**
     * v425：跟手写入 alpha（供 ScrimDrive 帧循环逐帧驱动）。
     * 会取消进行中的 fade 动画，避免两写者打架。
     */
    fun driveAlpha(a: Float) {
        animator?.cancel()
        animator = null
        if (a <= 0.001f) {
            alpha = 0f
            visibility = GONE
        } else {
            visibility = VISIBLE
            alpha = a.coerceIn(0f, 1f)
        }
    }

    /** 遮罩目标浓度（跟手驱动的上限）。 */
    val targetAlpha: Float get() = SCRIM_ALPHA

    /** 是否正在进行 fade 动画。 */
    val isFading: Boolean get() = animator?.isRunning == true

    /** 淡入到目标浓度（进入密码盘）。 */
    fun fadeIn(durationMs: Long = SCRIM_FADE_MS) {
        visibility = VISIBLE
        fadeTo(SCRIM_ALPHA, durationMs)
    }

    /** 淡出到全透明（切走/解锁）——结束后置 GONE，避免透明层参与绘制。 */
    fun fadeOut(durationMs: Long = SCRIM_FADE_MS) {
        fadeTo(0f, durationMs, goneOnEnd = true)
    }

    private fun fadeTo(target: Float, durationMs: Long, goneOnEnd: Boolean = false) {
        animator?.cancel()
        animator = android.animation.ValueAnimator.ofFloat(alpha, target).apply {
            duration = durationMs
            interpolator = standardInterp()
            addUpdateListener { alpha = it.animatedValue as Float }
            if (goneOnEnd) {
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (alpha <= 0.001f) visibility = GONE
                    }
                })
            }
            start()
        }
    }

    init {
        // 纯色块，自身不绘制内容；默认透明且 GONE（首帧不闪）。
        setWillNotDraw(true)
        alpha = 0f
        visibility = GONE
        // 事件一律穿透：遮罩绝不吞掉锁屏的滑动手势。
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    companion object {
        /** 遮罩目标不透明度。 */
        private const val SCRIM_ALPHA = 0.55f
        /** 遮罩淡入淡出时长。 */
        private const val SCRIM_FADE_MS = 250L
    }
}

/**
 * v425：遮罩跟手驱动器。
 *
 * 问题：原先遮罩只在 enterState（离散状态切换）时做 fadeIn/fadeOut，滑动过程中
 * 没有连续驱动 → 从密码界面滑回锁屏页是"硬切"（遮罩要么突变全透、要么不跟手）。
 *
 * 解法：用 Choreographer 帧循环，逐帧读 bouncer 的**真实屏幕位移**，把它映射成
 * 遮罩 alpha，让遮罩像原生面板一样跟手淡入淡出：
 *
 *   - 锚点 = 键盘（PIN 页）或图案点阵（图案页）自身；
 *   - 取 `anchor.locationOnScreen.y - anchor.translationY` 作为 bouncer 驱动的
 *     位移（减掉我们自己加在 anchor 上的入场/退场 translationY，避免被我们的动画
 *     误判成滑动）；
 *   - 学出"静止位" restY（连续多帧稳定且可见时记录）；
 *   - `p = |y - restY| / travel`（travel = 屏高，bouncer 整屏移走时 p→1），
 *     alpha = target * (1 - p)；bouncer 整屏移走 → alpha→0 → GONE。
 *
 * 这样无论上滑进指纹、下滑回锁屏、还是回弹，遮罩都随手指连续变化，无硬切。
 * 解锁 / 切指纹时外部置 [suspended]，驱动器让位给显式 fade 动画。
 */
class M3EScrimDriver(
    private val scrim: M3EPinScrim,
    private val anchor: View
) {
    /** 解锁 / 切指纹等显式动画期间挂起：驱动器不再写 alpha，交给外部 fade。 */
    @Volatile
    var suspended = false

    private val choreographer = Choreographer.getInstance()
    private val tmp = IntArray(2)
    private var restY = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var stableFrames = 0
    private var running = false
    private val screenH: Int by lazy {
        val dm = anchor.context.resources.displayMetrics
        maxOf(dm.heightPixels, dm.widthPixels)
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            tick()
            if (running) choreographer.postFrameCallback(this)
        }
    }

    fun start() {
        if (running) return
        running = true
        choreographer.postFrameCallback(frameCallback)
    }

    fun stop() {
        running = false
        choreographer.removeFrameCallback(frameCallback)
        runCatching { scrim.driveAlpha(0f) }
    }

    private fun tick() {
        if (suspended) return
        // 锚点已脱离窗口 / 被隐藏（bouncer 整屏移走）→ 遮罩收 0 并停止循环，
        // 避免空转持续写已移除的遮罩；下次重新挂载会新建驱动器。
        if (!anchor.isAttachedToWindow || anchor.visibility == View.GONE) {
            scrim.driveAlpha(0f)
            running = false
            choreographer.removeFrameCallback(frameCallback)
            return
        }
        anchor.getLocationOnScreen(tmp)
        // 减掉我们自己的入场/退场位移，只留 bouncer 真实滑动位移。
        val y = tmp[1] - anchor.translationY.toInt()
        if (restY == Int.MIN_VALUE || kotlin.math.abs(y - lastY) < 2) {
            stableFrames++
        } else {
            stableFrames = 0
        }
        lastY = y
        if (stableFrames >= 3 && anchor.isShown) {
            // 连续稳定 → 这是"密码盘静止在屏上"的位置，记为静止位。
            restY = y
        }
        val travel = maxOf(screenH, 1)
        val delta = if (restY == Int.MIN_VALUE) 0 else (y - restY)
        val p = (kotlin.math.abs(delta).toFloat() / travel).coerceIn(0f, 1f)
        scrim.driveAlpha(scrim.targetAlpha * (1f - p))
    }
}
