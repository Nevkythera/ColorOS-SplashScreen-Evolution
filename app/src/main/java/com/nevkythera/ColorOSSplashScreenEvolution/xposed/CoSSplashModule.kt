package com.Nevkythera.ColorOSSplashScreenEvolution.xposed

import android.animation.Animator
import android.annotation.SuppressLint
import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import android.view.animation.PathInterpolator
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import com.Nevkythera.ColorOSSplashScreenEvolution.util.AppNameFontStore
import com.Nevkythera.ColorOSSplashScreenEvolution.util.GraphicUtils
import com.Nevkythera.ColorOSSplashScreenEvolution.util.MonetColors
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SplashImageStore
import com.Nevkythera.ColorOSSplashScreenEvolution.util.SplashMedia
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.pin.M3EPinColors
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.pin.M3EPinKeyboard
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.pin.M3EPinScrim
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.pin.M3EScrimDriver
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.pin.M3EPatternRenderer
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim.SplashAnimConfig
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim.SplashAnimHost
import com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim.SplashAnimRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.util.Locale


class CoSSplashModule : XposedModule() {

    private companion object {
        const val TAG = "CSE"

        /**
         * 构建指纹。日志里必须能区分到底加载的是哪个构建——
         * 每次递增 versionCode 时同步改这里。
         */
        const val BUILD_CODE = 553

        /**
         * 解锁淡出时序。密码盘先 requestUnlockFade（260ms 纯 alpha 淡出），
         * 遮罩延迟到它结束后再 fadeOut，避免"键盘没走完遮罩先撤"的断层。
         */
        const val SCRIM_POST_UNLOCK_DELAY_MS = 280L

        // ==================== 安卓版本分支 ====================
        //
        // ColorOS 17（安卓 17，SDK 37）把预测返回（预返回）动画链路**整体重构**了。
        // 反编译 `SystemUI_17.99.02` 与 `SystemUI_16.99.12` 逐类对比（dexdump），
        // 确认的断代差异：
        //
        //  ① BackAnimationBackground#ensureBackground 大重载签名变化（dex 实证）：
        //     C16 `(Rect,I,Transaction,I,Rect,F,I)` —— 7 参，第 6 参 float 圆角；
        //     C17 `(Rect,I,Transaction,I,Rect,[F,I,SurfaceControl)` —— 8 参，
        //     第 6 参 float→float[4] 圆角数组，并追加第 8 参 parent SurfaceControl。
        //     （两代都另有 5 参 `(Rect,I,Transaction,I,I)` 重载，仅委托大重载，
        //      传 null Rect / null 圆角 / null parent。）
        //     K5 的重载筛选据此按 PB_ANDROID_17 分流选 8/7 参。
        //  ② CrossActivityBackAnimation#<init> 由 5 参变 6 参（追加 Optional
        //     bubbleController）。
        //  ③ DefaultCrossActivityBackAnimation#<init> 由 1 种变 2 种（均追加
        //     Optional，其二再追加 Transaction）。
        //  ④ CustomCrossActivityBackAnimation#<init> 两种重载均追加 Optional。
        //  ⑤ CrossBackAnimationExt 新增实例注册表 sExtInstances 与圆角 API
        //     （CANCEL_CORNER_RADIUS_OFFSET / SPECIAL_CORNER_RADIUS_PACKAGES）。
        //  ⑥ CrossTaskBackAnimation 新增 -$$Nest$m* 合成方法（内部重构）。
        //
        // 因此「AOSP 预返回动画 + 模糊」在 C17 上失效，而白名单（独立的
        // system_server 放行链）不受影响 —— 与本模块 hook 的内部结构假设不符。
        // 本版据此建立分支：识到安卓 17 走 [installPredictiveBackRenderHooksC17]，
        // 否则走既有的 [installPredictiveBackRenderHooks]（C16 正常链路，零改动）。
        const val SDK_ANDROID_16 = 36
        const val SDK_ANDROID_17 = 37

        /** system_server 的进程名固定为 "android" */
        const val PROCESS_SYSTEM = "android"

        /**
         * 现代模块（API 101+）里 system_server 的 scope 包名是 "system"
         * （旧式模块才是反的：旧式 `android` = system_server）。
         * 这里两个都认，避免因作用域写法差异而错过兜底。
         */
        const val PROCESS_SYSTEM_ALT = "system"

        /** 本模块唯一的 Hook 目标进程：SystemUI */
        const val PROCESS_SYSTEMUI = "com.android.systemui"

        /**
         * 系统桌面进程（ColorOS 17 的 Launcher）。
         *
         * 「还原 Pixel Launcher 锁屏进入桌面动画」的唯一作用域 —— 整条 FastUnlock
         * 动画链（`FastUnlockManager` → `KeyGuardDismissedService` →
         * `LauncherAppState` → `com.android.launcher.Launcher` →
         * `OplusDragLayer` → `OplusWorkspace#doUnlockAnim`）都活在这个进程里，
         * 且它是**常驻**进程： Hook 装一次即可长期生效，重启桌面即重载配置。
         */
        const val PROCESS_LAUNCHER = "com.android.launcher"

        // ---- StartingWindow 类型常量（android.window.StartingWindowInfo） ----
        const val TYPE_NONE = 0                   // 不加启动窗口（AOSP STARTING_WINDOW_TYPE_NONE）
        const val TYPE_SPLASH_SCREEN = 1          // 原生 SplashScreen（大图标 + ripple）
        const val TYPE_SNAPSHOT = 2               // 截图（snapshot）
        const val TYPE_SPLASH_SCREEN_SOLID = 3    // 原生 SplashScreen（纯色，可能带 XML icon）
        const val TYPE_LEGACY_SPLASH_SCREEN = 4   // legacy SC（ColorOS XML 预览图）
        const val TYPE_WINDOWLESS = 5             // 无「内容」的窗口（仍会创建窗口，不等于不建窗口）

        // ---- 退出动画类型（SplashScreenExitAnimationUtils） ----
        const val EXIT_ANIM_RIPPLE = 0            // TYPE_RADIAL_VANISH_SLIDE_UP
        const val EXIT_ANIM_FADE_OUT = 1          // TYPE_FADE_OUT

        // ---- 退出动画模式 ----
        const val EXIT_MODE_DEFAULT = 0
        const val EXIT_MODE_DIFFUSE = 1
        const val EXIT_MODE_DISSOLVE = 2

        // ---- 仿 Pixel 进入桌面动画（仅 com.android.launcher 进程）----
        //
        // 曲线出处——用户要求「按 pixellauncher 来，不要猜」，全部逐字取自 AOSP：
        //
        //   ① 数学：`WorkspaceUnlockAnim#setUnlockAmount`（packages/apps/Launcher3，
        //      googlesource 删除 diff 逐字可见）：
        //        scale  = START_SCALE(0.9f) + (1f - 0.9f) * amount
        //        alpha  = amount
        //        transY = -dpToPx(START_TRANSLATION_DP=15) * (1f - amount)
        //        pivot  = workspace 默认 pivot (0,0)（左上角）：
        //                `workspace.setPivotToScaleWithSelf(hotseat)` 是把
        //                hotseat 的 pivot 对齐到 workspace 的 pivot
        //                （Workspace.java:3815 逐字），两者作为**同一刚体**
        //                绕该点缩放；Workspace 自身从不改 pivot，即默认值。
        //      `prepareForUnlock()` 先把 workspace/hotseat alpha 置 0。
        //      注：AOSP Launcher3 在 android16 世代已删除该类（实现移入 Pixel 闭源树），
        //      但 SystemUI 侧合同未变——见②。
        //   ② 时长：`KeyguardUnlockAnimationController.LAUNCHER_ICONS_ANIMATION_DURATION_MS
        //      = 633L`，**android16-release 仍现行**（`playUnlockAnimation(true, 633L, delay)`）。
        //   ③ 延迟：`CANNED_UNLOCK_START_DELAY`——旧值 100L；android16 起
        //      `fasterUnlockTransition` flag 开时缩短为 25L。本模块取与 633ms
        //      同世代的 100L（`LEGACY_CANNED_UNLOCK_START_DELAY`）。
        //   ④ 插值器：`EMPHASIZED_DECELERATE = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)`
        //      （`com.android.app.animation.Interpolators`，frameworks/libs/systemui
        //      animationlib；与 2016 年起 `com.android.systemui.animation.Interpolators`
        //      同值未变，Material「decelerate emphasized」规范值）。
        //
        // ColorOS 侧承载：hook `keyguardservice.b#b`。原生实现做四层（dragLayer 淡入 /
        // 快捷栏弹簧上浮 / 图标 6 倍缩放射入 / 标签淡入），整体替换为上面的 Pixel 曲线：
        // dragLayer（宿主视图里唯一可靠拿到的容器，且 jadx 读 launcher.xml 实证包含
        // workspace+hotseat+指示器）保持默认 pivot (0,0)，0.9→1.0 缩放并上移落位
        // ——缩放父容器时所有子 view 自动绕同一 pivot 缩放，与 AOSP 的
        // workspace+hotseat 刚体合成结果数学等价。

        /** 解锁动画总闸（ColorOS 侧）。`j()` = isUnLockAnimDisable，false = 不禁用。 */
        const val CLS_KG_S6 = "com.android.common.util.s6"

        /** 锁屏时钟连贯动画的构造器（返回 null 即整个时钟位移动画不播）。 */
        const val CLS_UNLOCK_ANIM_HELPER = "com.android.keyguardservice.UnlockAnimHelper"

        /** KeyGuardDismissedUtils：原生解锁动画（图标缩放 + 快捷栏上浮 + 淡入）承载体。 */
        const val CLS_KG_UTILS_B = "com.android.keyguardservice.b"

        /**
         * 系统桌面 17.6.3：解锁动画总闸从 `com.android.common.util.s6#j()` 迁到
         * 默认包 `fk5#h()`；运行时类名就是 `fk5`（jadx 写到 defpackage/ 下）。
         */
        const val CLS_UNLOCK_GATE_NEW = "fk5"

        /**
         * 系统桌面 17.6.3：旧 `keyguardservice.b#t/s` 的标签/渲染优化迁到默认包
         * `ac5#n/o(ViewGroup, boolean)`。
         */
        const val CLS_UNLOCK_RENDER_NEW = "ac5"

        // ---- Pixel（AOSP WorkspaceUnlockAnim）曲线常量 ----

        /**
         * workspace/dragLayer 起始缩放。
         *
         * **恒为 1.0**（整层不缩放）。原因：把「缩放 + 向中心
         * 收缩」整体下放给逐图标（见 [PIXEL_STAGGER_START_SCALE]），整层若仍
         * 以 dragLayer 默认 pivot (0,0)（左上角）做 0.9→1.0，会与逐图标的
         * 「绕屏幕中心收缩」叠加成错误的合成变换（且壁纸/搜索栏会被无谓缩放）。
         * 保留常量与 scaleAnim 只是为了复用 cancel/复位链路，视觉上恒等。
         */
        const val PIXEL_UNLOCK_START_SCALE = 1.0f

        /**
         * 起始上移量（AOSP `WorkspaceUnlockAnim.START_TRANSLATION_DP = 15`，非滑动解锁档；
         * 滑动解锁档是 60dp）。方向为**负**（内容从上方 15dp 落位），逐字照抄。
         */
        const val PIXEL_UNLOCK_START_TRANSLATION_DP = 15f

        /**
         * 动画时长（AOSP `KeyguardUnlockAnimationController.LAUNCHER_ICONS_ANIMATION_DURATION_MS
         * = 633L`；android16-release 仍在用）。
         */
        const val PIXEL_UNLOCK_DURATION_MS = 633L

        /**
         * 起始延迟（AOSP `CANNED_UNLOCK_START_DELAY` 旧值 100L；android16 的
         * `fasterUnlockTransition` flag 档为 25L，这里取同世代 100L）。
         */
        const val PIXEL_UNLOCK_START_DELAY_MS = 100L

        // ---- 逐图标错峰落位（staggered drop-in，从下往上浮 + 淡入）----
        //
        // 需求来源：用户提供的 Pixel 实机解锁录屏 —— 「屏幕四周图标最先播放
        // 动画，慢慢轮到屏幕中央播放」。量化取证（3×3 网格分区，相对终态帧的
        // onset/settle 时刻，见交付说明）：
        //   外圈 onset 比中心早 ≈63ms、settle 比中心早 ≈205ms
        // → 边缘 delay 小、中心 delay 大，即**从四周向中心推进**。
        //
        // 注意方向：ColorOS 原生 `b.b` 是**反的** —— 它按 `d(...)`（格子到
        // 中心格的曼哈顿距离）分 5 组，最近的组 delay = 0L，逐字：
        //   c(list, g1, dur, 0L,  i); c(list, g2, dur, 33L, i);
        //   c(list, g3, dur, 50L, i); c(list, g4, dur, 58L, i); c(list, g5, dur, 66L, i)
        // 即「中心先、四周后」。所以这里**不能**照抄原生顺序，只借用它的
        // 错峰跨度（0~66ms）量级并放大到可见。
        //
        // AOSP 开源侧没有「按到屏幕中心距离错峰」的解锁实现：
        //   - StaggeredWorkspaceAnim：按**行**错峰（invertedRow = totalRows -
        //     row，从底部往上，APP_CLOSE_ROW_START_DELAY_MS = 10），是 swipe-up
        //     回桌面场景，不是解锁；
        //   - ScalingWorkspaceRevealAnim（Android 15+）：整层缩放揭示，无逐图标；
        //   - WorkspaceUnlockAnim：整层 0.9→1.0 + 15dp，无逐图标。
        // Android 16 起 WorkspaceUnlockAnim 已被删（实现移入 Pixel 闭源树），
        // 故逐图标错峰的**方向**以实机录屏为准，数值沿用下面两个常量。

        /**
         * 逐图标落位的位移量（dp），方向为**从下往上**：起始 translationY =
         * +15dp（图标在终态下方），动画上浮回 0。
         *
         * 方向由用户确认。量级与
         * [PIXEL_UNLOCK_START_TRANSLATION_DP] 同值（15dp）—— AOSP 的解锁
         * 落位位移就是 15dp，只是 这 15dp **整体下放给逐图标**（方向
         * 反过来），整层不做 translationY，详见
         * [replaceUnlockAnimWithPixelReveal] ② 的注释。
         * 与 AOSP `swipe_up_max_workspace_trans_y = -60dp`
         * （StaggeredWorkspaceAnim 的逐图标位移量级）同档、更保守。
         *
         * 当前位移以屏幕中心为锚点，由偏中心位置
         * 非线性位移 + 放大到原位，即所有图标从**屏幕中心方向**收缩处向
         * 外扩散 —— 不是统一的下方。位移量由 [PIXEL_STAGGER_START_SCALE]
         * 与「图标中心到屏幕中心的距离」相乘得出（中心的图标几乎不动、
         * 边角的图标位移最大），不用固定 dp。本常量保留仅作文档与回退。
         */
        const val PIXEL_STAGGER_TRANS_DP = 15f

        /**
         * 逐图标缩放的**起始**倍率。
         *
         * 用户 反馈：「图标几乎无缩放，所有图标从下往上淡入」不像
         * Pixel。期望的是 **以屏幕中心为锚点，由偏中心位置非线性位移和放大
         * 到原位**。这在数学上等价于「绕屏幕中心做一次 s0 → 1 的刚体
         * 缩放」，落到单个图标上就是两件事同时发生：
         *   - `scaleX/scaleY = base × (s0 + (1-s0)×p)`（图标自身由小变大）
         *   - `translationX/Y = base − (1−s0) × (图标中心 − 屏幕中心) × (1−p)`
         *     （图标由靠近屏幕中心的位置，回到自己的原位）
         * 即：**s0 同时决定「缩多小」和「离中心多近」**，不需要额外的位移常量。
         *
         * 取 0.85：与 AOSP `ScalingWorkspaceRevealAnim.MIN_SIZE = 0.85f` 同值
         * （该常量是 AOSP 里唯一带「缩放揭示」语义的揭示动画），也接近
         * `swipe_up_scale_start = 0.88`。屏幕半高 ~1000px 时边缘图标位移
         * ≈ 150px，配合 15% 的自身缩小，肉眼明确可见但不夸张。
         */
        const val PIXEL_STAGGER_START_SCALE = 0.85f

        /**
         * 错峰层数（**离散的环**，对应官方命名里的 ring）。
         *
         * 用的是**连续**渐变（delay = MAX × (1-r)），实测相邻格只差几十
         * ms，肉眼看起来是「一片一起动」而不是「一层一层推进」—— 用户反馈
         * 「没有逐层动画 / 不明显」。实现按半径离散分成 [本值] 个环，
         * 每环一个固定延迟，层与层之间是**台阶**而非斜坡，推进感才出得来。
         * 与 ColorOS 原生分 5 组的做法同构（原生也是离散分组，只是方向相反）。
         */
        const val PIXEL_STAGGER_RING_COUNT = 5

        /**
         * 每一环的错峰步进（ms）。最外环 0、最内环 `(RING_COUNT-1) × [本值]`。
         *
         * 取值的关键不是绝对大小，而是它与 [PIXEL_STAGGER_FADE_MS] 的比值：
         * 单图标淡入越短、步进越大，同一时刻正在淡入的环数越少，「波纹」
         * 越清晰。70ms 步进配 130ms 淡入 → 同时只有约 2 环在亮，推进看得见；
         * 的 50ms 步进配 500ms 淡入 → 同时有 10 环在亮，就是一片一起亮。
         */
        const val PIXEL_STAGGER_RING_DELAY_MS = 70L

        /**
         * 最大错峰延迟（ms）= 最内环的延迟，即 `(RING_COUNT-1) × RING_DELAY_MS`
         * = 280。用于时间窗计算与文档，不直接参与取值。
         */
        const val PIXEL_STAGGER_MAX_DELAY_MS = 280L

        /**
         * 单个图标落位的时长（ms）。是 500，与 150ms 的错峰窗口相比太长，
         * 波纹被摊平；缩到 260，错峰窗口（280ms）已**大于**单图标时长，
         * 于是相邻环在时间上几乎不重叠，「一层一层推进」才看得出来。
         * 与 AOSP `StaggeredWorkspaceAnim.DURATION_MS = 250` 同档。
         */
        const val PIXEL_STAGGER_DURATION_MS = 260L

        /**
         * 图标淡入时长（ms），**独立于位移时长**。
         *
         * 让淡入与位移同为 500ms（照抄 AOSP `StaggeredWorkspaceAnim` 的
         * 「同 duration」），用户反馈「淡入时间过长」。AOSP 里也有淡入快于
         * 位移的先例 —— `ScalingWorkspaceRevealAnim`：
         * `FADE_DURATION_MS = 200`、`clampToProgress(LINEAR, 0f, fadeClamp)`，
         * 即在 **1000ms** 的缩放里只用前 **200ms** 完成淡入（占 20%）。
         * 本动画总长 633ms，按同比例换算 ≈ 127ms，故取 130。
         */
        const val PIXEL_STAGGER_FADE_MS = 130L

        // ---- 类名 ----
        const val CLS_PHONE_TYPE_ALGORITHM =
            "com.android.wm.shell.startingsurface.phone.PhoneStartingWindowTypeAlgorithm"
        const val CLS_OPLUS_MANAGER =
            "com.android.wm.shell.startingsurface.OplusShellStartingWindowManager"

        /**
         * system_server 侧决定“启动窗口类型”的 ColorOS 类（在 oplus-services.jar）。
         *
         * `ActivityRecord#addStartingWindow` 取类型时调的是 `ActivityRecordExtImpl`
         * （→ IOplusStartingWindowManager → `OplusStartingWindowManager`），
         * 而不是 `ActivityRecord#getStartingWindowType`（后者只在某些分支里被间接调用）。
         */
        const val CLS_OPLUS_STARTING_WINDOW_MANAGER =
            "com.android.server.wm.OplusStartingWindowManager"
        const val CLS_ACTIVITY_RECORD_EXT_IMPL =
            "com.android.server.wm.ActivityRecordExtImpl"

        /**
         * 「最小遮罩显示时长」Hook 用：system_server 侧的启动窗口 surface。
         *
         * 它唯一的方法 `remove(ZZ)` 是系统向 SystemUI 发起移除的**唯一入口**
         * （内部才去构造 StartingWindowRemovalInfo —— 连同 SurfaceControl/leash）。
         * 因此推迟它 = 推迟“发起移除”，而完全不接触 SurfaceControl。
         */
        const val CLS_STARTING_SURFACE =
            "com.android.server.wm.StartingSurfaceController\$StartingSurface"

        /** 基线用：创建启动窗口 surface 的两个入口（`createSplashScreenStartingSurface` /
         *  `createTaskSnapshotSurface`）。 */
        const val CLS_STARTING_SURFACE_CONTROLLER =
            "com.android.server.wm.StartingSurfaceController"

        /**
         * 「最小遮罩显示时长」Hook 用（**主实现**，SystemUI 侧）。
         *
         * ColorOS 上 system_server 的 `StartingSurface#remove(ZZ)` **从不被调用**
         * （日志实证：189 次 splash 创建、0 次该 hook 命中），真正移除发生在 shell：
         * `StartingWindowRecordManager#removeWindow(StartingWindowRemovalInfo, boolean)`
         * ——它是「窗口 / 无窗口」两类 record 的**共用出口**（反编译 StartingSurfaceDrawer 确认）。
         *
         * 对应的 record（`SplashWindowRecord` / `WindowlessSplashWindowCreator$SplashWindowRecord`）
         * 持有构造时刻 `mCreateTime`，正是"最小显示时长"所需的真实起点。
         */
        const val CLS_STARTING_WINDOW_RECORD_MANAGER =
            "com.android.wm.shell.startingsurface.StartingSurfaceDrawer\$StartingWindowRecordManager"

        const val CLS_CONTENT_DRAWER =
            "com.android.wm.shell.startingsurface.SplashscreenContentDrawer"

        /**
         * OPlus「应用界面截图快照（Surface Preview）」白名单控制器，
         * 位于 system_server（oplus-services / classes3.dex）。
         *
         * 真机日志 TAG 是 `StartingSurfacePreviewPolicy`（且 listener 对象的
         * 类名也是 `com.android.server.wm.StartingSurfacePreviewPolicy`），
         * 而手头 ROM dex 反编译出来的类名是
         * `com.android.server.wm.StartingSurfacePreviewController` ——
         * 同一套实现在不同 ROM 版本改过名 / TAG，**两个名字都探测**。
         *
         * `checkSupportSurfacePreview(ActivityInfo, Intent)` 把系统应用
         * （isSystemApp && !camera）写进 `mAppInfoMap` 白名单并缓存应用界面
         * 为 .webp；之后 `ActivityRecord#addStartingWindow` 里
         *   attachExStartingSurface(...) || interceptScheduleAddSplashScreen()
         * 命中白名单就 return false，标准 `SplashScreenStartingData` 根本不创建，
         * 改由 OPlus 显示缓存的应用内界面截图（用户看到的「截图快照」）。
         */
        const val CLS_STARTING_SURFACE_PREVIEW_CONTROLLER =
            "com.android.server.wm.StartingSurfacePreviewController"
        const val CLS_STARTING_SURFACE_PREVIEW_POLICY =
            "com.android.server.wm.StartingSurfacePreviewPolicy"

        const val CLS_SPLASH_VIEW_BUILDER =
            "com.android.wm.shell.startingsurface.SplashscreenContentDrawer\$SplashViewBuilder"

        /**
         * Android 15 起 AOSP 把 SplashViewBuilder 改名为 StartingWindowViewBuilder
         * （参考项目 RestoreSplashScreen 也是二选一 fallback）。
         * 若这里只认旧名，Android 15+ 上 C 层（定型层）与"缩小图标"会一起静默失效。
         */
        const val CLS_STARTING_WINDOW_VIEW_BUILDER =
            "com.android.wm.shell.startingsurface.SplashscreenContentDrawer\$StartingWindowViewBuilder"

        
        const val CLS_EXIT_ANIM_UTILS =
            "com.android.wm.shell.shared.startingsurface.SplashScreenExitAnimationUtils"

        const val CLS_EXIT_ANIM =
            "com.android.wm.shell.startingsurface.SplashScreenExitAnimation"

        /** 图标 Hook 用：Launcher 图标提供器（替换图标获取方式）。 */
        const val CLS_ICON_PROVIDER = "com.android.launcher3.icons.IconProvider"

        /** 图标 Hook 用：ColorOS / AOSP 高分辨率图标提供器（getIcon 的真正入口）。 */
        const val CLS_HIGH_RES_ICON_PROVIDER =
            "com.android.wm.shell.startingsurface.SplashscreenContentDrawer\$HighResIconProvider"

        /** 图标/背景 Hook 用：SplashScreenView.Builder（build / createIconDrawable / 圆角）。 */
        const val CLS_SPLASH_VIEW_BUILDER_FRAMEWORK = "android.window.SplashScreenView\$Builder"

        /** 真正的 SplashScreenView（装饰只允许作用在它身上）。 */
        const val CLS_ADAPTIVE_SMOOTH_SHELL_ANIM =
            "com.android.wm.shell.transition.AdaptiveSmoothShellAnimManager"

        /** ColorOS 转场动画控制器（matchOplusStyleCondition / getOplusDefaultTransition 所在）。 */
        const val CLS_OPLUS_ANIMATION_CONTROLLER =
            "com.oplus.transition.OplusAnimationController"

        /** J2 trans_default_anim：framework TransitionAnimation（loadAnimationAttr / loadDefaultAnimationAttr 所在）。 */
        const val CLS_INTERNAL_TRANSITION_ANIMATION =
            "com.android.internal.policy.TransitionAnimation"



        const val CLS_CROSS_BACK_ANIM =
            "com.android.wm.shell.back.CrossActivityBackAnimation"

        /** K6 pb_blur：跨应用（type=3）预返回动画类。 */
        const val CLS_CROSS_TASK_BACK_ANIM =
            "com.android.wm.shell.back.CrossTaskBackAnimation"

        /** K6 pb_blur：同应用（type=2）预返回的默认实现（收尾每帧回调所在）。 */
        const val CLS_DEFAULT_CROSS_ACTIVITY_BACK_ANIM =
            "com.android.wm.shell.back.DefaultCrossActivityBackAnimation"

        /** K6 pb_blur：type=2/3 共用的手势扩展（cancel spring 每帧回调所在）。 */
        const val CLS_CROSS_BACK_ANIM_EXT =
            "com.android.wm.shell.back.CrossBackAnimationExt"

        /** K6 pb_blur：type=3 原生背景色块层宿主（mBackgroundSurface 挂 DTA z=-1）。 */
        const val CLS_BACK_ANIM_BACKGROUND =
            "com.android.wm.shell.back.BackAnimationBackground"

        /**
         * K7【· C17 模糊半径失效】`COUI Material` 状态总管。
         *
         * **仅 ColorOS 17 存在**（反编译 SystemUI_17.99.02 实证；SystemUI_16.99.12
         * 中该类完全不存在，grep 计数为 0）。它统一治理「材质」类效果，其中
         * `WINDOW_BACKGROUND_BLUR_ENABLE`（PUBLIC STATIC 非 final 布尔）是
         * **窗口背景模糊的总闸**，判定式（dex 实证，见 updateState$... 0x9b4-0x13b）：
         *
         *   WINDOW_BACKGROUND_BLUR_ENABLE
         *     = checkThemeEnable(ctx)                          // coui_blur_enable && !is_immersive_theme
         *     && Settings.System["system_material_blur_enable"] != 0
         *     && !IS_WINDOW_BLUR_DISABLED                      // !Settings.Global["disable_window_blurs"]
         *
         * 任一条件不满足 → 总闸关 → **无视调用方传入的模糊半径**（层还在，
         * 但半径参数被丢弃）。这正是 C17 用户反馈「模糊生效但半径很大且
         * 无法调节」的根因：C16 没有这层管控，所以 C16 一切正常。
         *
         * 修复策略（对齐 C16 的行为）：在 C17 上于每次状态更新后把该字段
         * 拉回 true，让窗口模糊恢复成 C16 那样的「调用方说了算」。
         */
        const val CLS_COUI_MATERIAL_STATE_MANAGER =
            "com.coui.appcompat.COUIMaterialStateManager"

        /** 总闸字段名（PUBLIC STATIC，非 final —— 可反射改写）。 */
        const val FLD_COUI_WINDOW_BG_BLUR = "WINDOW_BACKGROUND_BLUR_ENABLE"

        /** 状态更新入口（公有 final 虚方法，C17 各监听器最终都汇到这里）。 */
        const val MTH_COUI_UPDATE_STATE = "updateState\$coui_support_effect_release"

        // ---------- 预测返回：system_server 侧（放行否决链） ----------
        const val CLS_BACK_NAV_CONTROLLER = "com.android.server.wm.BackNavigationController"
        const val CLS_BACK_NAV_CONTROLLER_EXT =
            "com.android.server.wm.BackNavigationControllerExtImpl"
        /** pb_animatable 诊断目标：AOSP 判断是否「可动画」的适配器。 */
        const val CLS_BACK_ANIMATION_ADAPTER = "android.window.BackAnimationAdapter"
        /** pb_prepare_anim 诊断目标：AnimationHandler#prepareAnimation。 */
        const val CLS_BACK_NAV_ANIM_HANDLER =
            "com.android.server.wm.BackNavigationController\$AnimationHandler"
        const val CLS_OPLUS_GLOBAL_PB_READER =
            "com.android.server.wm.OplusGlobalPredictiveBackAppReader"
        const val CLS_PREDICT_BACK_RUS = "com.android.server.wm.PredictBackAnimRUSHelper"
        const val CLS_OPLUS_PB_CONTROLLER =
            "com.android.server.wm.OplusPredictiveBackAnimController"
        const val CLS_WINDOW_STATE_EXT = "com.android.server.wm.WindowStateExtImpl"
        const val CLS_TASK_EXT = "com.android.server.wm.TaskExtImpl"
        /** 全景（折叠/平板展开态）相关的 4 个否决类，同一个方法名全部要钩。 */
        val CLS_PANORAMA = arrayOf(
            "com.android.server.wm.OplusPanoramaWorkBranchController",
            "com.android.server.wm.PanoramaWorkBranchController",
            "com.android.server.wm.PanoramaFoldWorkBranchController",
            "com.android.server.wm.PanoramaWorkBranchBaseController"
        )

        // ---------- 预测返回：SystemUI 侧（渲染还原） ----------
        const val CLS_DEFAULT_CROSS_ACTIVITY =
            "com.android.wm.shell.back.DefaultCrossActivityBackAnimation"
        const val CLS_CROSS_BACK_EXT = "com.android.wm.shell.back.CrossBackAnimationExt"
        const val CLS_SHELL_BACK_REGISTRY =
            "com.android.wm.shell.back.ShellBackAnimationRegistry"
        const val CLS_BACK_ANIM_BG = "com.android.wm.shell.back.BackAnimationBackground"

        const val CLS_SHELL_INTERPOLATORS =
            "com.android.wm.shell.shared.animation.Interpolators"
        const val CLS_BACK_ANIM_RUNNER = "com.android.wm.shell.back.BackAnimationRunner"

        const val CLS_SPLASH_SCREEN_VIEW = "android.window.SplashScreenView"

        /** 背景 Hook 用：从缓存取背景色（缓存 mTmpAttrs）。 */
        const val CLS_GET_BG_COLOR_FROM_CACHE = "getBGColorFromCache"

        /** 强制不缩小 Hook 用：阻止 SystemUI 对非自适应图标二次缩放。 */
        const val CLS_BASE_ICON_FACTORY = "com.android.launcher3.icons.BaseIconFactory"

        // ---- 功能开关 ----
        // 这些是"远程偏好读取失败时"的兜底默认值。
        // 正常情况下 readRemoteConfig() 会在 onModuleLoaded / onPackageReady 阶段
        // 从 LSPosed 远程偏好（cse_prefs）读取用户实际设置并覆盖它们。
        //
        // 当前各功能的门控关系：
        //  - FORCE_NATIVE 是总开关，所有功能 Hook 前必须先验证它；
        //  - ripple 跟随总开关（E 层用 FORCE_NATIVE 控制）；
        //  - 新增图标（绘制圆角 / 缩小 / 替换获取方式）与背景（替换颜色）配置。
        @Volatile
        var FORCE_NATIVE = true

        // ---- 作用域（splashscreen 白/黑名单）----
        /** "whitelist" = 仅集合内接管；"blacklist" = 仅集合外接管。 */
        @Volatile var SCOPE_MODE = SCOPE_MODE_BLACKLIST
        @Volatile var SCOPE_PACKAGES: Set<String> = HashSet()

        // ---- 「应用获取 SplashScreen 界面」的独立作用域 ----
        // keep_splash_in_shell（isCopyable → false）专用门控，与模块总作用域互不干扰。
        // 语义：黑名单 = **阻止名单** ——
        //   blacklist（默认）= 仅集合内应用被阻断（拿不到 SplashScreenView），
        //                      其余正常获取；空名单 = 功能关闭；
        //   whitelist        = 仅集合内应用允许获取，其余全部阻断。
        @Volatile var SPLASH_ACQUIRE_SCOPE_MODE = SCOPE_MODE_BLACKLIST
        @Volatile var SPLASH_ACQUIRE_SCOPE_PACKAGES: Set<String> = HashSet()

        // ---- 强制显示遮罩（system_server 侧，按名单独立门控）----
        // 与 fnGate() / FORCE_NATIVE 彻底分离：本功能命中与否只看下面这三个值。
        // 默认全关 + 空名单 → validateStartingWindowTheme 恒透传原生结果，
        // 对既有 splash 链路零行为变化。
        @Volatile var FORCE_SHOW_SPLASH_ENABLED = false
        @Volatile var FORCE_SHOW_SPLASH_PACKAGES: Set<String> = HashSet()
        /** 默认开：只认从系统界面发起的启动，抑制应用内中转误弹。 */
        @Volatile var FORCE_SHOW_SPLASH_REDUCE = true

        // 作用域读取健康度诊断（只在 debug 日志里用）。
        @Volatile var scopePrefsFailCount = 0
        @Volatile var scopeConfigVersion = 0
        /** 包名提取失败累计次数（用于限流日志，见 extractCurrentPackageName）。 */
        val scopeNoPkgCount = java.util.concurrent.atomic.AtomicLong(0)

        @Volatile
        var DISABLE_PREVIEW = true

        @Volatile
        var DRAW_ROUND_CORNER = false

        @Volatile
        var ICON_SCALE = 100   // 图标大小百分比（100 = 原始大小）

        @Volatile
        var REPLACE_ICON = false

        @Volatile
        var CHANGE_BG_COLOR_TYPE = 0   // 0=不替换 / 1=跟随图标取色 / 2=莫奈取色 / 3=自定义

        /** 单个粒子自身的运动时长（毫秒）。 */
        @Volatile
        var PARTICLE_TIME_MS = 600

        /**
         * MD3 Expressive 几何形变加载动画（默认关闭）。
         *
         * 在 SplashScreen 图标背后放一个持续形变 + 旋转的几何色块
         * （圆 → 四角星 → 圆 → 花瓣 → 圆，见 [MorphShapeView]）。
         * 开启后**跳过静态模糊背景**：两者都贴在图标背后，叠在一起很脏。
         */
        @Volatile
        var ENABLE_MORPH_SHAPE = false

        /**
         * 指示器大小：相对"缩小后的图标"的倍率百分比（50% ~ 300%，默认 100%）。
         * 100% 表示色块直径 = 图标的 2 倍（与录屏实测比例一致）。
         */
        @Volatile
        var MORPH_SHAPE_SCALE = 100

        /**
         * 指示器取色方式：0 = 莫奈取色（primary），1 = 跟随应用图标取色（Palette）。
         */
        @Volatile
        var MORPH_SHAPE_COLOR_TYPE = 0

        /**
         * 加载动画模式：0 = 不启用 / 1 = 几何图形 / 2 = 加载条。
         * 旧布尔开关 [KEY_ENABLE_MORPH_SHAPE] 仍兼容读取（true → 几何图形）。
         */
        @Volatile
        var LOADING_ANIM_MODE = LOADING_ANIM_NONE

        /**
         * 自定义动画层的运行时配置锚点。
         *
         * 恒为 [SplashAnimConfig.DISABLED]（三段全关）。效果实现与设置项已整体
         * 移除，这里只保留接入点：后续重新设计效果时，在 refreshConfigSilently
         * 里重建这个对象即可，三处接线（attach / requestExit / detach）无需改动。
         * 全关时 [SplashAnimHost.attach] 与 [SplashAnimHost.requestExit] 都是
         * 一次布尔早退 —— 不创建 View、不启动逐帧回调，零行为变化。
         */
        @Volatile
        var CUSTOM_ANIM_CONFIG: SplashAnimConfig = SplashAnimConfig.DISABLED

        /** 加载条长度（dp）。 */
        @Volatile
        var LOADING_BAR_LENGTH = LOADING_BAR_LENGTH_DEFAULT

        /** 加载条粗细（dp）。 */
        @Volatile
        var LOADING_BAR_THICKNESS = LOADING_BAR_THICKNESS_DEFAULT

        /** 图标水平 / 垂直位移（dp，默认 0 = 原位置）。 */
        @Volatile
        var ICON_OFFSET_X = 0

        @Volatile
        var ICON_OFFSET_Y = 0

        /** 加载动画指示器水平 / 垂直位移（dp，相对默认位置，默认 0）。 */
        @Volatile
        var INDICATOR_OFFSET_X = 0

        @Volatile
        var INDICATOR_OFFSET_Y = 0

        /**
         * 移除图标：强制隐藏 SplashScreen 上的**应用图标**（不含底部品牌图）。
         * 与"关闭截图覆盖"（DISABLE_PREVIEW）、"移除底部图片"（REMOVE_BRANDING_IMAGE）互相独立。
         */
        @Volatile
        var REMOVE_ICON = false

        /** 移除底部图片：清掉应用自带的底部品牌图（mBrandingImage）。 */
        @Volatile
        var REMOVE_BRANDING_IMAGE = false

        /** 显示应用名称。 */
        @Volatile
        var SHOW_APP_NAME = false

        /** 应用名称文本大小（sp）。 */
        @Volatile
        var APP_NAME_TEXT_SIZE = 14

        /** 应用名称水平 / 垂直位移（dp）。 */
        @Volatile
        var APP_NAME_OFFSET_X = 0

        @Volatile
        var APP_NAME_OFFSET_Y = 0

        /** 应用名称显示位置：0 = 图标正下方，1 = 底部。 */
        @Volatile
        var APP_NAME_POSITION = APP_NAME_POS_BOTTOM

        /** 应用名称取色：0 = 跟随图标，1 = 自定义颜色，2 = 跟随系统。 */
        @Volatile
        var APP_NAME_COLOR_TYPE = APP_NAME_COLOR_FROM_SYSTEM

        /** 应用名称自定义颜色（ARGB 十六进制字符串）。 */
        @Volatile
        var APP_NAME_CUSTOM_COLOR = "#FFFFFF"

        /** 应用名称字体粗细（100~900）。 */
        @Volatile
        var APP_NAME_FONT_WEIGHT = 400

        /** 使用英语作为文本（应用支持英语时）。 */
        @Volatile
        var APP_NAME_USE_ENGLISH = false

        /** 自定义字体文件名（空 = 未选择）。 */
        @Volatile
        var APP_NAME_FONT_NAME = ""

        /** 自定义字体版本（换字体时更新）。 */
        @Volatile
        var APP_NAME_FONT_VERSION = 0L

        /** 自定义背景图片：是否启用。 */
        @Volatile
        var SPLASH_IMAGE_ENABLED = false

        /** 自定义背景图片：不透明度（0~100）。 */
        @Volatile
        var SPLASH_IMAGE_ALPHA = 100

        /** 背景媒体类型（image / gif / video）。 */
        @Volatile
        var SPLASH_MEDIA_KIND = SplashMedia.KIND_IMAGE

        /** 背景媒体的归一化裁切变换（GIF/视频用）。 */
        @Volatile
        var SPLASH_MEDIA_TRANSFORM = ""

        /** 背景媒体版本号（换图时更新）。 */
        @Volatile
        var SPLASH_MEDIA_VERSION = 0L

        
        @Volatile
        var ENABLE_HOT_START_SPLASH = false

        /**
         * 退出动画效果：0 = 默认（保持 Android 原生 ripple）/ 1 = 粒子消失。
         * 粒子模式会拦截 `SplashScreenExitAnimationUtils#startAnimations`，
         * 替换为 [SplashParticleView] 的整屏粒子消散。
         */
        @Volatile
        var EXIT_ANIM_MODE = 0

        /** 粒子消失动画总时长（毫秒）。 */
        @Volatile
        var EXIT_PARTICLE_DURATION_MS = 600

        /** 粒子退出动画是否使用 GPU 硬件位图（仅自定义动画生效）。 */
        @Volatile
        var EXIT_PARTICLE_GPU = false

        @Volatile
        var BG_COLOR_MODE = 2          // 0=浅色 / 1=暗色 / 2=跟随系统

        /**
         * 「跟随图标取色」的背景**染色浓度**（0~100）。
         *
         * 只调彩度是不够的：L\*≈96 这么亮的位置，蓝 / 橙等色相早已顶到 sRGB 色域边界，
         * 实测把 C\* 从 6 拉到 24 颜色**完全不变**。所以这里同时驱动亮度与彩度：
         * 浓度越高 → 背景略深（色域变宽）+ 染色更强。详见 [MonetColors.backgroundFromSeed]。
         */
        @Volatile
        var ICON_BG_TINT = ICON_BG_TINT_DEFAULT

        /** 染色浓度默认值：比「莫奈中性」档明显，但不至于喧宾夺主。 */
        const val ICON_BG_TINT_DEFAULT = 60
        const val ICON_BG_TINT_MIN = 0
        const val ICON_BG_TINT_MAX = 100

        @Volatile
        var CUSTOM_BG_COLOR = "#FFFFFF"

        @Volatile
        var CUSTOM_BG_COLOR_NIGHT = "#000000"

        /** 远程偏好仓库名，需与 App 侧 XposedRepo.REMOTE_PREFS_NAME 保持一致。 */
        const val REMOTE_PREFS_NAME = "cse_prefs"

        /** 设置 App → SystemUI 的 M3E 配置变更广播（与 XposedRepo 侧一致）。 */
        const val ACTION_M3E_CONFIG_CHANGED = "com.nevkythera.cse.action.M3E_CONFIG_CHANGED"

        const val KEY_FORCE_NATIVE = "force_native"

        // ---- 作用域（与 App 侧 ConfigStore 逐字同步）----
        const val KEY_SCOPE_MODE = "scope_mode"
        const val KEY_SCOPE_PACKAGES = "scope_packages"
        const val SCOPE_MODE_WHITELIST = "whitelist"
        const val SCOPE_MODE_BLACKLIST = "blacklist"

        // ---- 「应用获取 SplashScreen 界面」独立作用域（与 App 侧逐字同步）----
        const val KEY_SPLASH_ACQUIRE_SCOPE_MODE = "splash_acquire_scope_mode"
        const val KEY_SPLASH_ACQUIRE_SCOPE_PACKAGES = "splash_acquire_scope_packages"

        // ---- 强制显示遮罩（与 App 侧 CseConfig 逐字同步）----
        const val KEY_FORCE_SHOW_SPLASH_ENABLED = "force_show_splash_enabled"
        const val KEY_FORCE_SHOW_SPLASH_PACKAGES = "force_show_splash_packages"
        const val KEY_FORCE_SHOW_SPLASH_REDUCE = "force_show_splash_reduce"

        // ---- 日志限速（见 cseLog）----
        /** 每 [LOG_BUCKET_REFILL_MS] 窗口内允许写出的 INFO/DEBUG 条数。 */
        const val LOG_BUCKET_CAPACITY = 40
        const val LOG_BUCKET_REFILL_MS = 5000L
        /** 每被丢弃多少条补一条 log_throttled 提示。 */
        const val LOG_SUPPRESS_NOTICE_EVERY = 200L

        // ---- 多窗口 / 同进程多任务下的身份隔离 ----
        //
        // 背景：C17 的「双小窗」会让 SystemUI 在**同一进程、几乎同一时刻**为两个
        // 不同应用各建一个启动窗口。而本模块的 splash 状态（当前包名、图标去重标记、
        // 退出动画标记……）若按**进程级单例**处理，第二个窗口一进来就会把第一个的状态
        // 覆盖掉，于是：
        //   · 作用域误判（读到别人的包名）；
        //   · 退出动画 / 最小显示时长按错误的 task 计算 → 遮罩不移除或重复移除；
        // 最坏情况直接把 shell 的 record 表搞乱，SystemUI 随之崩溃或卡死。
        //
        // 这里给关键状态加一层「每线程 / 每 task」隔离，见 [splashStateOwner]、
        // [withTaskScope]、[perTask]。
        /** 超过这个时长的旧 task 条目会被清理，避免 ConcurrentHashMap 无限增长。 */
        const val TASK_SCOPE_TTL_MS = 60_000L
        const val TASK_SCOPE_MAX = 32

        const val KEY_DISABLE_PREVIEW = "disable_preview"
        const val KEY_DRAW_ROUND_CORNER = "draw_round_corner"
        const val KEY_SHRINK_ICON = "shrink_icon"
        const val KEY_ICON_SCALE = "icon_scale"
        const val KEY_REPLACE_ICON = "replace_icon"
        const val KEY_CHANGE_BG_COLOR_TYPE = "change_bg_color_type"
        const val KEY_BG_COLOR_MODE = "bg_color_mode"
        /** 「跟随图标取色」背景染色浓度（0~100，见 [ICON_BG_TINT]）。 */
        const val KEY_ICON_BG_TINT = "icon_bg_tint"
        const val KEY_CUSTOM_BG_COLOR = "custom_bg_color"
        const val KEY_CUSTOM_BG_COLOR_NIGHT = "custom_bg_color_night"
        const val KEY_PARTICLE_TIME_MS = "exit_particle_time_ms"
        const val KEY_ENABLE_MORPH_SHAPE = "enable_morph_shape"

        /** 还原 AOSP 过渡动画（附加功能）。 */
        const val KEY_AOSP_TRANSITION = "aosp_transition"

        /** 预测返回总开关。 */
        const val KEY_PREDICTIVE_BACK = "predictive_back"

        /** 锁屏 PIN → M3E 键盘开关（默认关）。 */
        const val KEY_PIN_M3E_ENABLED = "pin_m3e_enabled"

        /** 锁屏图案 → M3E 点阵开关（默认关）。 */
        const val KEY_PATTERN_M3E_ENABLED = "pattern_m3e_enabled"

        /** 预返回背景模糊总开关：关闭 = 不建任何模糊层（含分层模糊）。 */
        const val KEY_PB_BG_BLUR_ENABLED = "pb_bg_blur_enabled"
        /** K6 预返回背景模糊半径（0~100 px，0 = 关闭）。 */
        const val KEY_PB_BG_BLUR = "pb_bg_blur"
        /** 分层模糊：type=2 前台 activity 单独一层（默认关）。 */
        const val KEY_PB_LAYER_BLUR = "pb_layer_blur"

        /** 详细日志开关（默认开）。 */
        const val KEY_DETAILED_LOG = "detailed_log"

        /** 自定义背景图片：是否启用。 */
        const val KEY_SPLASH_IMAGE_ENABLED = "splash_image_enabled"

        /** 自定义背景图片：不透明度（0~100）。 */
        const val KEY_SPLASH_IMAGE_ALPHA = "splash_image_alpha"

        /** 关掉后只保留 WARN/ERROR。 */
        @Volatile
        var DETAILED_LOG = true

        /**
         * C17 图标工厂诊断探针开关（默认关）。
         *
         * 调试 OPPO theme 色块期间临时加的 `event=c17_icon_factory` 逐图标探测日志
         * （每次图标 wrap / badge / scale 都会触发，是真正的日志洪流），现在统一收口到
         * 这个独立开关下。正常运行时保持关闭，避免污染日志流；以后要复现现象，临时置
         * true 即可重新打开，与 [DETAILED_LOG] 正交、互不影响。
         */
        @Volatile
        var DEBUG_C17_DIAG = false

        /** 开关状态：true 时放弃 ColorOS 的过渡动画覆盖，回落 AOSP 资源动画。 */
        @Volatile
        var AOSP_TRANSITION = false

        /** 预测返回开关：true 时放行 system_server 否决链 + 还原 SystemUI 原生渲染。 */
        @Volatile
        var PREDICTIVE_BACK = true

        // ---- 解锁动画全量可调参数（UI 滑条实时改，每次解锁实时重读）----
        // 默认值 = 用户调定值。App 侧 CseConfig 持有同名键，两端必须一致。

        /** 总门控：仿 Pixel 桌面动画（L1~L4 全链）。默认开。 */
        @Volatile
        var UNLOCK_ANIM_ENABLED = true

        // ---- 打开/退出应用过渡动画 ----
        /** 总开关。默认**关**（新功能，需要用户自行确认是否生效）。 */
        @Volatile var ICON_DYNAMIC_RADIUS_ENABLED = false
        /** 曲线：0=Emphasized（Pixel 手感）1=Standard 2=Linear。默认 0。 */
        /** 时长比例（%）。100 = 完全跟随原厂。默认 100。 */
        /** 阻尼档位 0=临界（不回弹）1=轻微回弹 2=原厂。默认 0。 */
        /** 刚度倍率（%）。刚度越大越快（时长约 ∝ 1/√k）。默认 100。 */

        /** 子门控：进入桌面动画（仅 L3 替换体；关 = 放行原生 b.b）。默认开。 */
        @Volatile
        var UNLOCK_ENTER_ENABLED = true

        /** 起始缩放（%，100 = 原始大小；同时决定「离屏幕中心多近」）。默认 75。 */
        @Volatile var UNLOCK_START_SCALE_PCT = 75
        /** 错峰环数（1 = 无错峰）。默认 5。 */
        @Volatile var UNLOCK_RING_COUNT = 5
        /** 每环错峰步进（ms）。默认 45。 */
        @Volatile var UNLOCK_RING_DELAY_MS = 45L
        /** 单图标位移+缩放时长（ms）。默认 800。 */
        @Volatile var UNLOCK_ICON_DURATION_MS = 800L
        /** 单图标淡入时长（ms）。默认 175。 */
        @Volatile var UNLOCK_FADE_MS = 175L
        /** 起始延迟（ms，解锁触发到动画开播）。默认 100。 */
        @Volatile var UNLOCK_START_DELAY_MS = 100L
        /** 收缩位移系数（%，100 = 数学精确的绕中心刚体缩放）。默认 150。 */
        @Volatile var UNLOCK_TRANS_FACTOR_PCT = 150

        /** 曲线固定为陡减速（快→慢）贝塞尔，不可调。 */
        val unlockCurveInterpolator: android.view.animation.Interpolator =
            android.view.animation.PathInterpolator(0.1f, 1f, 0.2f, 1f)

        /**
         * **是否运行在安卓 17（SDK 37）及以上**。
         *
         * 安卓 17（ColorOS 17）重构了预测返回动画链路的类结构（见类头断代说明），
         * 该标志决定预返回渲染链走 [installPredictiveBackRenderHooksC17] 还是
         * 既有的 [installPredictiveBackRenderHooks]。只读一次，进程内恒定。
         */
        val PB_ANDROID_17: Boolean by lazy {
            android.os.Build.VERSION.SDK_INT >= SDK_ANDROID_17
        }

        /**
         * 预返回背景模糊**总开关**。
         *
         * 关闭时 `PB_BG_BLUR` / `PB_LAYER_BLUR` 一律不生效（连模糊层都不建），
         * 对应设置页里「预返回背景模糊」开关关闭 + 其下子项全部置灰。
         */
        @Volatile
        var PB_BG_BLUR_ENABLED = false

        /**
         * 预返回背景模糊的**默认半径**（dp）。必须与 App 侧
         * `CseConfig.DEFAULT_PB_BG_BLUR` 保持一致。
         *
         * 只把 **App 侧**默认提到 60，Hook 侧兜底默认仍是 0。
         * 一旦 `cse_prefs` 里没有 `pb_bg_blur` 键（用户从未动过滑块 / 远程
         * 偏好未落盘），Hook 侧 `getInt(KEY_PB_BG_BLUR, 0)` 就读到 0，
         * 与界面显示的 60 不一致 → `pbBlurSetting()==0` → 模糊层永不建。
         * 这里对齐为 60，两侧同源。
         */
        const val DEFAULT_PB_BG_BLUR = 60

        @Volatile
        var PB_BG_BLUR = DEFAULT_PB_BG_BLUR

        /**
         * /entering（后台 activity）**start** 矩形的中心缩放因子。
         *
         * 因：原生 `preparePreCommitEnteringRectMovement` 只对 start 做
         * `offset(-enteringStartOffset, 0)`（不缩放），导致背景卡与前台卡
         * 尺寸完全相同（用户反馈「两个卡片大小一模一样」）；补一次中心缩放
         * 后背景卡开局即小于前台卡。
         *
         * **全分支统一**（C16/C17、Default/Custom 共用一套，见
         * pbEnteringEndpoints）。
         */
        const val PB_ENTERING_START_SCALE = 0.9f

        /**
         * entering **target** 相对 start 的内缩比例。
         *
         * `target = start` 四边各内缩 `INSET/2` → 边长 × (1 − INSET)。
         * 取 0.1 时：target = 0.9 × 0.9 = **0.81**。
         *
         * **0.81 是刻意值**：前台 closing
         * 的官方终态是 `scaleCentered(0.9)`，后台取 0.81 —— 后台卡明显小于
         * 前台卡，消除用户实测的「前台窗口比后台窗口小」的尺寸倒挂观感。
         */
        const val PB_ENTERING_TARGET_INSET = 0.1f

        /**
         * 【已废弃】引入的官方缩放常量与 C17 原生 target 校正系数。
         *
         * 全分支统一用 `PB_ENTERING_START_SCALE` +
         * `PB_ENTERING_TARGET_INSET` 现算，不读原生字段、不做比例校正
         * （详见 pbEnteringEndpoints 的 说明）。此处保留常量仅为避免
         * 大范围改动历史注释引用，实际已无调用点。
         */
        const val PB_ENTERING_OFFICIAL_SCALE = 0.9f
        const val PB_C17_NATIVE_TARGET_SCALE = 0.9f

        /**
         * 分层模糊：type=2 时给**前台 activity**（closing）单独加一层
         * 模糊；关掉则维持现状（只糊上一级 activity 及其下的背景）。
         *
         * 半径复用 PB_BG_BLUR，行为学 type=3：拖拽期随手势进度抬升（上限
         * R/2），收尾/回落渐变归零后销毁。
         */
        @Volatile
        var PB_LAYER_BLUR = false

        /**
         * 【C17 半径调不动 ②】：是否解除 COUIMaterialStateManager 对窗口
         * 背景模糊的压制。
         *
         * 仅 C17 生效（C16 上该类不存在，hook 自然装不上，此开关为 no-op）。
         * 默认 **true** —— 目的就是把 C17 拉回 C16 的「调用方说了算」语义，
         * 否则用户在省电模式 / 特殊主题 / 该机全局开关下，模糊半径恒被忽略。
         */
        @Volatile
        var PB_C17_UNLOCK_BLUR = true

        /**
         * t3 模糊层的绝对 z。
         *
         * 实测「糊反了」：模糊层以 DTA + setRelativeLayer(closing,+1)
         * 挂载，实际沉到卡片之下 —— 卡片不透明盖住自己，两侧露出的背景被
         * 糊，中心卡片反而清晰。原因：过渡期间 closing leash 会被 WM/Shell
         * 反复 reparent，relative 锚点一旦跨 parent 链就失效沉底（同款
         * 教训），模糊层建成 **closing leash 的子层**：
         *  - 子层天然在卡片窗口（leash 子树的 task surface）之上；
         *  - 继承 leash 的 setCrop/setPosition/setCornerRadius 变换，卡片移动
         *    时模糊层自动跟随，无需逐帧改 crop；
         *  - leash 后续被 reparent 时整棵子树一起走，锚定不会失效。
         * 模糊层是我们自建层，setLayer 抬它不影响任何他人层的管理状态
         * 。
         */
        const val PB_BLUR_T3_Z = 100000

        /**
         * 自建黑色遮罩（scrim）在 entering leash 子树内的 z。
         * 抬它是为了压过 entering 自己的窗口内容；遮罩是我们自建层，
         * 与 WM 管理的 leash 无关，动它不影响任何人的层级状态。
         */
        const val PB_SCRIM_Z = 100000
        const val KEY_MORPH_SHAPE_SCALE = "morph_shape_scale"
        const val KEY_MORPH_SHAPE_COLOR_TYPE = "morph_shape_color_type"
        const val KEY_LOADING_ANIM_MODE = "loading_anim_mode"
        const val KEY_LOADING_BAR_LENGTH = "loading_bar_length"
        const val KEY_LOADING_BAR_THICKNESS = "loading_bar_thickness"
        const val KEY_ICON_OFFSET_X = "icon_offset_x"
        const val KEY_ICON_OFFSET_Y = "icon_offset_y"
        const val KEY_INDICATOR_OFFSET_X = "indicator_offset_x"
        const val KEY_INDICATOR_OFFSET_Y = "indicator_offset_y"
        const val KEY_REMOVE_ICON = "remove_icon"
        const val KEY_REMOVE_BRANDING_IMAGE = "remove_branding_image"
        const val KEY_SHOW_APP_NAME = "show_app_name"
        const val KEY_APP_NAME_TEXT_SIZE = "app_name_text_size"
        const val KEY_APP_NAME_OFFSET_X = "app_name_offset_x"
        const val KEY_APP_NAME_OFFSET_Y = "app_name_offset_y"
        const val KEY_APP_NAME_COLOR_TYPE = "app_name_color_type"
        const val KEY_APP_NAME_CUSTOM_COLOR = "app_name_custom_color"
        const val KEY_APP_NAME_POSITION = "app_name_position"
        const val KEY_APP_NAME_FONT_WEIGHT = "app_name_font_weight"
        const val KEY_APP_NAME_USE_ENGLISH = "app_name_use_english"
        const val KEY_APP_NAME_FONT_NAME = "app_name_font_name"
        const val KEY_APP_NAME_FONT_VERSION = "app_name_font_version"

        /** 装饰层标识：MD3E 几何形变。 */
        const val TAG_MORPH_SHAPE = "cse_morph_shape"

        /** 装饰层标识：MD3 加载条。 */
        const val TAG_LOADING_BAR = "cse_loading_bar"

        /** 装饰层标识：自定义背景图片。 */
        const val TAG_SPLASH_IMAGE = "cse_splash_image"

        /** 远程共享目录里的图片文件名（需与 App 侧 SplashImageStore.FILE_NAME 一致）。 */
        const val SPLASH_IMAGE_FILE = SplashImageStore.FILE_NAME

        /** 背景媒体类型：image / gif / video。 */
        const val KEY_SPLASH_MEDIA_KIND = "splash_media_kind"

        /** 背景媒体的归一化裁切变换。 */
        const val KEY_SPLASH_MEDIA_TRANSFORM = "splash_media_transform"

        /** 背景媒体版本号（换图时更新）。 */
        const val KEY_SPLASH_MEDIA_VERSION = "splash_media_version"

        /** SystemUI 侧媒体缓存文件名与版本记录。 */
        const val MEDIA_CACHE_FILE = "cse_splash_media"
        const val MEDIA_CACHE_VERSION_FILE = "cse_splash_media.ver"

        /** 配置全量读取的最小间隔（毫秒）。 */
        const val CONFIG_REFRESH_THROTTLE_MS = 80L

        /** 自定义最小遮罩显示时长：默认值 / 输入范围。 */
        const val MIN_SPLASH_SHOW_MS_DEFAULT = 400
        const val MIN_SPLASH_SHOW_MS_MIN = 100
        const val MIN_SPLASH_SHOW_MS_MAX = 60000

        /** 自定义最小遮罩显示时长：是否启用。 */
        @Volatile
        var MIN_SPLASH_SHOW_ENABLED = true

        /** 自定义最小遮罩显示时长（ms）。 */
        @Volatile
        var MIN_SPLASH_SHOW_MS = MIN_SPLASH_SHOW_MS_DEFAULT

        /** 最小遮罩保持：重放失败后的重试间隔 / 最大重试次数（防止遮罩卡死）。 */
        const val MIN_SPLASH_HOLD_RETRY_MS = 150L
        /**
         * 重放次数上限。80ms × 25 次 = 2s 的重试窗口 —— 双小窗下这段时间足以让
         * 另一个窗口完整走完「显示 → 移除」，我们的重放会与它交织，是最危险的
         * 状态。150ms × 8 次 = 1.2s，既够系统在正常时序下把窗口移除完，又不至于
         * 长时间占着同一条 shell 执行器线程。
         */
        const val MIN_SPLASH_HOLD_MAX_RETRY = 8

        const val KEY_MIN_SPLASH_SHOW_ENABLED = "min_splash_show_enabled"
        const val KEY_MIN_SPLASH_SHOW_MS = "min_splash_show_ms"

        // ------------------------------------------------------------------
        // 遮罩移除兜底看门狗（修复「启用模块后 splash 永不消失」）
        //
        // 逆向 C17 SystemUI 得到的硬性事实：
        //   SplashscreenWindowCreator$SplashWindowRecord#removeIfPossible(info, immediately)
        //     · mRootView == null                          → return true
        //     · mSplashView == null                        → 移除窗口（同步）
        //     · immediately == true                        → 移除窗口（同步）★
        //     · mSuggestType != TYPE_SPLASH_SCREEN(4)      → 移除窗口（同步）
        //     · info.playRevealAnimation == false          → 移除窗口（同步，先 GONE）
        //     · 其余                                        → applyExitAnimation（**异步**）
        //   本模块的 force_reveal_anim 会把 playRevealAnimation 置 true，也就是把
        //   「同步移除」改成了「异步动画移除」。异步路径的唯一出口是
        //   SplashScreenExitAnimation#reset()：
        //       if (mSplashScreenView.isAttachedToWindow()) { GONE; mFinishCallback.run(); }
        //   ——只要动画结束时视图已 detach、或动画本身没跑完（异常 / 动画器未结束 /
        //     最小显示时长的重放被判定放弃），finishCallback 就**永远不会执行**，
        //   启动窗口会一直挂在 WM 上。表现就是用户反馈的「一直卡在 splashscreen
        //   不消失，同时能交互应用内的控件」（启动窗口不吃触摸，应用窗口已绘制完成）。
        //
        //   兜底策略：在进入异步路径时挂一个延时看门狗，到点检查窗口是否还在，
        //   还在就用 immediately=true 调回 removeIfPossible —— 该分支**必然同步移除**，
        //   且不依赖动画、不依赖 finishCallback。
        // ------------------------------------------------------------------

        /**
         * 进入异步路径（applyExitAnimation）后，等待动画自行收尾的宽限时间。
         *
         * 最坏合法耗时 = applyExitAnimation 内部 postDelayed（≤500ms，getShowingDuration 封顶）
         *              + 退出动画最坏时长（原生约 400ms；粒子模式 = 扫描时长 2000
         *                + 单粒子生命 2000 = 4000ms）≈ 4.5s，留 1.5s 余量。
         */
        const val SPLASH_WATCHDOG_ANIM_MS = 6000L

        /**
         * 在「最小显示时长」挂起点武装的看门狗，额外要覆盖的等待量：
         * 保持时长本身 + 重放重试窗口（8 × 150ms）+ 动画宽限 → 取 8s。
         */
        const val SPLASH_WATCHDOG_HOLD_EXTRA_MS = 8000L

        /**
         * 【reset 短路】专用短延时。
         *
         * C17 `SplashScreenExitAnimation#reset()`（dex 实证）：
         *   `if (mSplashScreenView.isAttachedToWindow()) { setVisibility(GONE);
         *    mFinishCallback.run(); mFinishCallback = null; }`
         * —— **只有仍 attached 才收尾**。而 `SplashScreenView` 一旦经
         * `copySplashScreenView` → `onCopied()` 转移给应用，系统侧它就不
         * attached ⇒ `reset()` 恒短路 ⇒ 启动窗口（原生图标容器 + 背景色块）
         * 永远挂在屏幕上。判据因此非常干净：
         * **`attached == false` 就能确定这条路已经断了**，不必苦等 6s。
         *
         * 仍保留一段短延时，是为了给动画一个机会（视图刚 detach 时动画可能
         * 才刚起步），以及避开「应用尚未绘制完第一帧就摘窗口」的闪屏。
         */
        const val SPLASH_RESET_SHORTCIRCUIT_MS = 800L

        /**
         * **原生退出动画**（ripple / radial vanish）模式下用的看门狗延时。
         *
         * 原生 `SplashScreenExitAnimation` 的动画时长约 400~500ms，加上
         * `applyExitAnimation` 内部 postDelayed（≤500ms），正常 1s 内必定收尾。
         * 一律等 6s，是为了迁就**粒子模式**（扫描 2000 + 单粒子生命
         * 2000 ≈ 4.5s）。但大多数用户用的是原生模式 —— 一旦动画收尾失败，
         * 就要白等 6 秒才兜底，观感等同「卡住」。这里按模式分流：原生 1.5s
         * 足够，粒子才走 6s。
         */
        const val SPLASH_WATCHDOG_NATIVE_MS = 1500L

        /** 当前该用哪个看门狗延时：粒子模式走长档，原生模式走短档。 */
        private fun splashWatchdogDelay(): Long =
            if (EXIT_ANIM_MODE != EXIT_MODE_DEFAULT) {
                SPLASH_WATCHDOG_ANIM_MS
            } else {
                SPLASH_WATCHDOG_NATIVE_MS
            }

        /** 指示器取色方式。 */
        const val MORPH_COLOR_FROM_MONET = 0
        const val MORPH_COLOR_FROM_ICON = 1

        /** 加载动画模式 / 尺寸 / 位移常量（需与 App 侧 CseConfig 保持一致）。 */
        const val LOADING_ANIM_NONE = 0
        const val LOADING_ANIM_SHAPE = 1
        const val LOADING_ANIM_BAR = 2
        const val LOADING_BAR_LENGTH_MIN = 40
        const val LOADING_BAR_LENGTH_MAX = 480
        const val LOADING_BAR_LENGTH_DEFAULT = 160
        const val LOADING_BAR_THICKNESS_MIN = 2
        const val LOADING_BAR_THICKNESS_MAX = 24
        const val LOADING_BAR_THICKNESS_DEFAULT = 4
        const val OFFSET_MIN = -300
        const val OFFSET_MAX = 300

        /** 加载条相对图标底边的默认间距（dp）。 */
        const val BELOW_ICON_GAP_DP = 12f

        /** 应用名称相对图标底边的默认间距（dp）。 */
        const val APP_NAME_GAP_DP = 40f

        /** 装饰层标识：应用名称。 */
        const val TAG_APP_NAME = "cse_app_name"

        /** 应用名称取色：0 = 跟随图标，1 = 自定义颜色，2 = 跟随系统。 */
        const val APP_NAME_COLOR_FROM_ICON = 0
        const val APP_NAME_COLOR_CUSTOM = 1
        const val APP_NAME_COLOR_FROM_SYSTEM = 2

        /** 应用名称显示位置：0 = 图标正下方，1 = 底部。 */
        const val APP_NAME_POS_BELOW_ICON = 0
        const val APP_NAME_POS_BOTTOM = 1

        /** 选「底部」且没有品牌图时的兜底底边距（dp）。 */
        const val APP_NAME_BOTTOM_MARGIN_DP = 48f

        /** SystemUI 侧字体缓存文件名与版本记录。 */
        const val FONT_CACHE_FILE = "cse_app_name_font"
        const val FONT_CACHE_VERSION_FILE = "cse_app_name_font.ver"

        /** 指示器色块的不透明度（略透明，避免完全压住背景遮罩颜色）。 */
        const val TINT_ALPHA = 0xE6

        /** 图标取色用的单线程池（Palette 是同步计算，不能跑主线程）。 */
        val ICON_COLOR_EXECUTOR: java.util.concurrent.ExecutorService =
            java.util.concurrent.Executors.newSingleThreadExecutor()
        const val KEY_ENABLE_HOT_START_SPLASH = "enable_hot_start_splash"
        const val KEY_EXIT_ANIM_MODE = "exit_anim_mode"
        const val KEY_EXIT_PARTICLE_DURATION_MS = "exit_particle_duration_ms"
        /** 粒子退出动画 GPU 硬件位图开关（仅自定义动画生效）。 */
        const val KEY_EXIT_PARTICLE_GPU = "exit_particle_gpu"


        /**
         * 仿 Pixel 进入桌面动画开关键（仅桌面进程读取）。
         *
         * 旧键 `unlock_anim_mode`（Int 三档 0/1/2）仅保留作一次性迁移：
         * 读不到新键时按旧键解析——OFF(0)→false，ColorOS(1)/Pixel(2)→true。
         * 与 App 侧 `CseConfig` 的迁移规则逐字一致。
         */
        const val KEY_UNLOCK_ANIM_ENABLED = "unlock_anim_enabled"
        // ---- 打开/退出应用过渡动画（与 App 侧 CseConfig 同名同义）----
        // spring 阻尼 / 刚度（UI 用这两个参数，因为这条动画里
        // 压根没有标准 animator，全是 CustomRectFSpringAnim）
        const val KEY_ICON_DYNAMIC_RADIUS_ENABLED = "icon_dynamic_radius_enabled"

        /** 应用开关窗口动画用的spring 实现类（OPPO 自研 RectF spring）。 */
        const val CLS_OPPO_RECTF_SPRING_ANIM =
            "com.android.quickstep.util.animation.CustomRectFSpringAnim"

        /** 桌面 ColorOS 自己的「应用开关窗口动画」实现类。 */
        const val CLS_OPLUS_APP_TRANSITION_HELPER =
            "com.android.launcher3.anim.OplusLauncherAppTransitionHelper"
        private const val KEY_UNLOCK_ANIM_MODE_LEGACY = "unlock_anim_mode"
        const val KEY_UNLOCK_ENTER_ENABLED = "unlock_enter_enabled"

        // ---- 解锁动画可调参数键（与 App 侧 CseConfig 逐字一致）----
        const val KEY_UNLOCK_START_SCALE = "unlock_anim_start_scale"
        const val KEY_UNLOCK_RING_COUNT = "unlock_anim_ring_count"
        const val KEY_UNLOCK_RING_DELAY = "unlock_anim_ring_delay"
        const val KEY_UNLOCK_ICON_DURATION = "unlock_anim_icon_duration"
        const val KEY_UNLOCK_FADE_DURATION = "unlock_anim_fade_duration"
        const val KEY_UNLOCK_START_DELAY = "unlock_anim_start_delay"
        const val KEY_UNLOCK_TRANS_FACTOR = "unlock_anim_trans_factor"

        
        const val AR_STARTING_WINDOW_TYPE_NONE = 0
        const val AR_STARTING_WINDOW_TYPE_SNAPSHOT = 1
        const val AR_STARTING_WINDOW_TYPE_SPLASH_SCREEN = 2

        /** system_server 里承载热启动判断的类。 */
        const val CLS_ACTIVITY_RECORD = "com.android.server.wm.ActivityRecord"

        // ---- 图标大小 ----
        //   百分比（100 = 原始大小）控制图标大小。
        //   旧 key `shrink_icon` 仅用于迁移读取，见 refreshConfigSilently。

        /** 粒子动画时长范围与默认值（毫秒），需与 App 侧 CseConfig 保持一致。 */
        const val EXIT_DURATION_MIN = 200
        const val EXIT_DURATION_MAX = 2000
        const val EXIT_DURATION_DEFAULT = 600

        /**
         * 粒子采样前的屏幕内容降采样倍数（1/CAPTURE_SCALE）。
         * 取 1（原分辨率）：铺底原图不缩放 → 未被锋面扫到的区域保持清晰；
         * 粒子密度则靠 SplashParticleView 的采样步长控制。
         */
        const val CAPTURE_SCALE = 1

        // ---- 替换背景颜色类型 ----
        const val BG_TYPE_NONE = 0
        const val BG_TYPE_FROM_ICON = 1
        const val BG_TYPE_FROM_MONET = 2
        const val BG_TYPE_FROM_CUSTOM = 3

        // ---- 背景颜色模式 ----
        const val BG_MODE_LIGHT = 0
        const val BG_MODE_DARK = 1
        const val BG_MODE_FOLLOW_SYSTEM = 2
    }

    private val routedPackages = mutableSetOf<String>()

    // ---- 图标/背景 Hook 的运行时状态（随每个 SplashScreen 生命周期刷新） ----
    @Volatile
    private var currentPackageName: String = ""

    /**
     * **进程级「可靠包名」**，只由能确实拿到 ActivityInfo / ComponentName 的
     * 来源写入（builder_build 的 mActivityInfo、scope_inject、extractCurrentPackageName
     * 成功路径，统一走 [bindSplashIdentity]）。**绝不被「提取失败」清空**。
     *
     * 存在的理由（跨应用跳转作用域 bug 的第三重根因）：
     *  - F 段窗口类型 hook 是最早的决策点，参数里 StartingWindowInfo 的 @hide 字段
     *    不可达 → 提取 100% 失败。为阻断陈旧身份，在失败分支把
     *    currentPackageName 一并清空；
     *  - 但 SplashScreenView#isCopyable 跑在**另一个线程**，currentPkgForGate() 的
     *    ThreadLocal 身份失效后只能回退进程级 currentPackageName —— 此时已被清空，
     *    于是 splashAcquireGate() 拿到空串直接放行，「阻止应用获取 SplashScreen
     *    界面」在跳转应用里失效。
     *  - 拆分两条轨道：currentPackageName 供本轮 fnGate 用（失败即清空，保证保守
     *    不接管）；splashResolvedPkg 供跨线程门控用（保留最后一次可靠解析结果）。
     */
    @Volatile
    private var splashResolvedPkg: String = ""

    /** [splashResolvedPkg] 的解析时刻，用于日志与新鲜度诊断。 */
    @Volatile
    private var splashResolvedAtMs: Long = 0L

    /** hidden API 豁免只尝试一次，避免每个 stage 重复反射。 */
    @Volatile
    private var hiddenApiExemptAttempted = false

    /**
     * 图标缓存当前属于哪个 task。
     *
     * 图标缓存（Drawable / Bitmap / 取色）是全局单槽，但多窗口下两个 task 会交替
     * 使用它。记录归属后，[resetSplashState] 只在**换 task** 时才真正回收并重算，
     * 这样 A 小窗的图标不会被 B 小窗的 reset 抹成"同色"或空。
     */
    @Volatile
    private var iconCacheOwner: Int = 0

    /** 当前应用的图标主色（供背景"跟随图标取色"使用）。 */
    @Volatile
    private var currentIconDominantColor: Int? = null

    /** 当前应用的图标 Drawable（供模糊背景 / 跟随图标取色 fallback 使用）。 */
    @Volatile
    private var currentIconDrawable: Drawable? = null

    
    @Volatile
    private var currentIconBitmap: android.graphics.Bitmap? = null

    /** 当前应用图标的**最终**主色（优先由 [currentIconBitmap] 采样得到）。 */
    @Volatile
    private var currentFinalIconAccentColor: Int? = null

    /**
     * 当前应用图标的**莫奈 seed（种子色）**。
     *
     * 与 [currentFinalIconAccentColor] 的区别：seed 只决定**色相**，
     * 背景色 / 强调色都由它按 tonal palette 派生，保证同一图标下两者色相统一。
     */
    @Volatile
    private var currentFinalIconSeedColor: Int? = null

    /** 当前图标是否需要缩小（供 createIconDrawable 改 mFinalIconSize）。 */
    @Volatile
    private var currentIsNeedShrinkIcon: Boolean = false

    /** 远程偏好实例缓存：避免每次 Hook 调用都走一遍 getRemotePreferences。 */
    private var cachedRemotePrefs: android.content.SharedPreferences? = null

    // ===================== M3E 锁屏开关热重载 =====================

    /** M3E 密码盘开关（volatile，广播驱动刷新，所有 hook 拦截点实时读）。 */
    @Volatile
    private var m3ePinEnabled = true

    /** M3E 图案解锁开关。 */
    @Volatile
    private var m3ePatternEnabled = true

    /** 配置热重载接收器只注册一次。 */
    private var m3eConfigHotReloadInstalled = false

    /** 见过的 PIN 控制器（弱引用），开关重新打开时用来即时重挂 M3E 键盘。 */
    private val pinControllersSeen =
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<Any, Boolean>())

    /** 见过的图案控制器（弱引用），开关重新打开时用来即时重挂渲染器。 */
    private val patternControllersSeen =
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<Any, Boolean>())

    /** 控制器 → 被替换下来的原生 COUI 键盘（弱引用），还原时用。 */
    private val pinKeypadByController = java.util.WeakHashMap<Any, View>()

    /** 从远程偏好刷新两个 volatile 开关，返回发生翻转的键集合。 */
    private fun refreshM3eSwitches(): Set<String> {
        // v433b：一律重新拉取，丢弃进程内缓存，保证读到 App 最新写入值。
        val prefs = freshRemotePrefs()
        fun read(key: String, def: Boolean): Boolean = runCatching {
            prefs?.getBoolean(key, def) ?: def
        }.getOrDefault(def)
        val changed = mutableSetOf<String>()
        val pin = read(KEY_PIN_M3E_ENABLED, false)
        if (pin != m3ePinEnabled) { changed.add("pin"); m3ePinEnabled = pin }
        val pattern = read(KEY_PATTERN_M3E_ENABLED, false)
        if (pattern != m3ePatternEnabled) { changed.add("pattern"); m3ePatternEnabled = pattern }
        return changed
    }

    /**
     * 注册配置变更广播接收器（幂等）。
     *
     * 宿主 Context 在 SystemUI 启动早期取不到——
     * `ActivityThread.currentApplication()` 为 null（日志
     * `hot-reload: no host context` 实证），接收器注册会失败。
     *
     * 注册 RECEIVER_EXPORTED 广播必须用**宿主进程自己的 Context**，
     * 因此只保留两条安全通道：
     *   1. 传入 context（锁屏 view / 点阵 view 的 context，挂载时调用）；
     *   2. hostAppContext()（ActivityThread.currentApplication()）。
     * 已移除 `systemThreadContext()` 通道：它的 caller package 是 "android"，
     * 在 SystemUI 进程注册导出广播会抛 SecurityException
     * （旧日志 6 个不同 SystemUI PID 实证 "caller package android is not
     * running in process ...systemui"）。
     * 两者皆空 → 返回 false，由 [m3ePollRefreshSwitches] 轮询重试注册并同步
     * 开关；后续 PIN / 图案 view attach 也会带真实 Context 再进来。
     */
    private fun installM3eConfigHotReload(context: android.content.Context? = null): Boolean {
        if (m3eConfigHotReloadInstalled) return true
        refreshM3eSwitches()
        // 注册 RECEIVER_EXPORTED 广播必须用**宿主进程自己的 Context**。
        //   `systemThreadContext()` 的 caller package 是 "android"，在 SystemUI
        //   进程注册会抛 SecurityException（旧日志 6 个不同 SystemUI PID 实证：
        //   "Given caller package android is not running in process ...systemui"）。
        //   拿不到宿主 Context 就先不注册，交给 [m3ePollRefreshSwitches] 轮询降级；
        //   后续 PIN / 图案 view attach 会带真实 Context 再进来注册成功。
        val ctx = context ?: hostAppContext() ?: return false
        runCatching {
            val filter = android.content.IntentFilter(ACTION_M3E_CONFIG_CHANGED)
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context?, i: android.content.Intent?) {
                    applyM3eChanges()
                }
            }
            // 目标系统 ≥ Android 13，动态注册跨 App 广播必须显式声明可导出。
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(
                    receiver, filter, android.content.Context.RECEIVER_EXPORTED
                )
            } else {
                @Suppress("DEPRECATION")
                ctx.registerReceiver(receiver, filter)
            }
            m3eConfigHotReloadInstalled = true   // 只在注册成功后才置位
            cseLog(
                Log.WARN, TAG,
                "m3e: config hot-reload receiver registered v=${CSE_VERSION}"
            )
        }.onFailure {
            m3eConfigHotReloadInstalled = false
            cseLog(
                Log.WARN, TAG,
                "m3e: register receiver $it fallback=poll v=${CSE_VERSION}"
            )
        }
        // 兜底通道：远程偏好监听。LSPosed 的实现若不支持监听会静默失效，
        // 由下面的轮询降级补上。
        runCatching {
            freshRemotePrefs()?.registerOnSharedPreferenceChangeListener { _, key ->
                if (key == KEY_PIN_M3E_ENABLED || key == KEY_PATTERN_M3E_ENABLED) {
                    applyM3eChanges()
                }
            }
        }
        return m3eConfigHotReloadInstalled
    }

    /**
     * 配置同步的**必达通道**。广播注册失败、宿主 Context 早期不可得、
     * 或广播被系统丢掉时，靠它保证 App 里改完开关 SystemUI 一定能同步到，
     * 不会出现「开关已关但周期驱动器还在跑」。
     *
     * 调用点：M3E 锁屏拦截点、独立看门狗；2s 节流。
     * 未注册成功时顺带重试一次注册（拿到宿主 Context 后即可补上）。
     */
    @Volatile
    private var lastM3ePollMs = 0L

    private fun m3ePollRefreshSwitches() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastM3ePollMs < 2000L) return
        lastM3ePollMs = now
        // installM3eConfigHotReload 内部会刷新一次开关值，差异会被它「消费」；
        // 这里用前后值对比把那次变化一并捕获，避免注册重试路径吞掉翻转。
        val wasPin = m3ePinEnabled
        val wasPattern = m3ePatternEnabled
        if (!m3eConfigHotReloadInstalled) {
            runCatching { installM3eConfigHotReload() }
        }
        val consumed = mutableSetOf<String>()
        if (wasPin != m3ePinEnabled) consumed.add("pin")
        if (wasPattern != m3ePatternEnabled) consumed.add("pattern")
        val changed = runCatching { refreshM3eSwitches() }
            .getOrDefault(emptySet()) + consumed
        if (changed.isEmpty()) return
        cseLog(
            Log.WARN, TAG,
            "m3e: poll changed=$changed pin=$m3ePinEnabled " +
                "pattern=$m3ePatternEnabled v=${CSE_VERSION}"
        )
        // PIN / 图案的 View 操作必须在主线程；广播不可用时由轮询补一次。
        if (!m3eConfigHotReloadInstalled && ("pin" in changed || "pattern" in changed)) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                applyM3eChanges(changed)
            }
        }
    }

    /**
     * 独立开关看门狗。不依赖任何开关状态——广播未注册成功时
     * 每 2s 拉一次远程偏好，注册成功后自行停止（此后由广播 + 偏好监听负责），
     * 保证 PIN / 图案开关在 SystemUI 启动早期也能同步到。
     */
    @Volatile
    private var m3eSwitchWatchdogRunning = false

    private fun startM3eSwitchWatchdog() {
        if (m3eSwitchWatchdogRunning) return
        m3eSwitchWatchdogRunning = true
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val task = object : Runnable {
            override fun run() {
                if (m3eConfigHotReloadInstalled) {
                    m3eSwitchWatchdogRunning = false
                    return
                }
                m3ePollRefreshSwitches()
                h.postDelayed(this, 2000L)
            }
        }
        h.postDelayed(task, 2000L)
    }

    /**
     * 每次配置变更：刷新开关 → 应用差异。广播与偏好监听共用。
     *
     * `knownChanged` 供轮询路径传入它自己已经算出的差异。
     * 若函数内部无条件再 refresh 一次，变化已被上一次读取消费，
     * 第二次必然返回空集并在这里直接 return —— 轮询检测到的开关翻转
     * 会永远得不到应用。
     */
    private fun applyM3eChanges(knownChanged: Set<String>? = null) {
        val changed = knownChanged
            ?: runCatching { refreshM3eSwitches() }.getOrDefault(emptySet())
        if (changed.isEmpty()) return
        cseLog(
            Log.WARN, TAG,
            "m3e: hot-reload changed=$changed pin=$m3ePinEnabled " +
                "pattern=$m3ePatternEnabled v=${CSE_VERSION}"
        )
        if ("pin" in changed) {
            if (m3ePinEnabled) reattachPinM3EForAll() else detachPinM3EForAll()
        }
        if ("pattern" in changed) {
            if (m3ePatternEnabled) reattachPatternM3EForAll()
            else detachPatternM3EForAll()
        }
    }

    /**
     * 取一个**保证可用**的系统 Context（SystemUI 启动早期 currentApplication
     * 可能为 null，但 currentActivityThread 及其 systemContext 已就绪）。
     */
    private fun systemThreadContext(): android.content.Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getDeclaredMethod("currentActivityThread")
            .apply { isAccessible = true }
            .invoke(null) ?: return null
        thread.javaClass.getMethod("getSystemContext").invoke(thread)
                as? android.content.Context
    }.getOrNull()

    /**
     * 动态取本模块 versionCode，替换日志里写死的 `v=NNN` 字面量。
     *
     * 通过系统 Context 的 PackageManager 查本模块自身包
     * （com.Nevkythera.ColorOSSplashScreenEvolution）的版本号。
     * 这样每次发版只改 build.gradle 的 versionCode，日志自动同步，
     * 无需逐个手改 40+ 处字面量。
     *
     * 首次取不到（ActivityThread 尚不可用）时返回 0 并原地重试，
     * 取到有效值后缓存，避免每条日志都查 PackageManager。
     */
    private var _cseVersionCode = 0
    private fun cseVersionCode(): Int {
        if (_cseVersionCode != 0) return _cseVersionCode
        _cseVersionCode = runCatching {
            val ctx = systemThreadContext() ?: return@runCatching 0
            val pi = ctx.packageManager.getPackageInfo(
                "com.Nevkythera.ColorOSSplashScreenEvolution", 0
            )
            if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt()
            else @Suppress("DEPRECATION") pi.versionCode
        }.getOrDefault(0)
        return _cseVersionCode
    }

    /** 日志版本标记，用法：`v=${CSE_VERSION}`。 */
    private val CSE_VERSION: Int get() = cseVersionCode()

    /**
     * 重新从框架取一份远程偏好（丢弃进程内缓存）。
     *
     * v433b：`cachedRemotePrefs` 的 getBoolean 可能读到进程内旧值（App 写入
     * 后本进程缓存不刷新）——这就是「开关改了但没反应」的另一半原因。
     * 配置变更路径上一律走 fresh 实例。
     */
    private fun freshRemotePrefs(): android.content.SharedPreferences? = runCatching {
        cachedRemotePrefs = null
        getRemotePreferences(REMOTE_PREFS_NAME)?.also { cachedRemotePrefs = it }
    }.getOrNull()

    /** 关闭 M3E 密码盘：还原所有已替换的键盘、遮罩、压制目标。 */
    private fun detachPinM3EForAll() {
        val entries = ArrayList(pinControllerKeyboards.entries)
        for ((controller, kb) in entries) {
            runCatching {
                // 还原被逐帧压制的原生视图（固定 PIN 的 COUI 点阵 / 可变长 PIN
                // 的 COS 密码栏 + 确认箭头）。
                kb.suppressView?.visibility = View.VISIBLE
                kb.suppressViewExtra?.visibility = View.VISIBLE
                kb.suppressView = null
                kb.suppressViewExtra = null
                val parent = kb.parent as? ViewGroup
                val idx = parent?.indexOfChild(kb) ?: -1
                val lp = kb.layoutParams
                parent?.removeView(kb)
                val keypad = pinKeypadByController[controller] as? View
                if (parent != null && keypad != null && idx >= 0) {
                    parent.addView(keypad, idx, lp)
                }
            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: detach $it") }
            removeScrimFor(controller)
        }
        pinControllerKeyboards.clear()
        pinProcessedWidgets.clear()
        pinKeypadByController.clear()
        pinMirrorActive = false
        pinMirrorKeypad = null
        pinMirrorKeyboard = null
    }

    /** 打开 M3E 密码盘：对见过的存活控制器即时重挂。 */
    private fun reattachPinM3EForAll() {
        for (controller in ArrayList(pinControllersSeen)) {
            runCatching { replacePinKeypadIfNeeded(controller) }
                .onFailure { cseLog(Log.WARN, TAG, "pin_m3e: reattach $it") }
        }
    }

    /** 关闭 M3E 图案解锁：释放渲染器（onDraw hook 检测不到渲染器即走原生绘制）。 */
    private fun detachPatternM3EForAll() {
        val entries = ArrayList(patternRenderers.entries)
        for ((lpView, renderer) in entries) {
            runCatching { renderer.release() }
            patternRenderers.remove(lpView)
            runCatching { lpView.invalidate() }
        }
        for (controller in ArrayList(patternControllersSeen)) {
            removeScrimFor(controller)
        }
    }

    /** 打开 M3E 图案解锁：对见过的存活控制器即时重挂渲染器 + 遮罩。 */
    private fun reattachPatternM3EForAll() {
        for (controller in ArrayList(patternControllersSeen)) {
            runCatching { attachPatternRendererIfNeeded(controller) }
                .onFailure { cseLog(Log.WARN, TAG, "pattern_m3e: reattach $it") }
        }
    }

    /** 上次全量读取配置的时间戳（节流用）。 */
    private var lastConfigReadMs = 0L

    /**
     * 粒子退出动画是否已接管。
     *
     * 退出时会把 splash 的子 View（含我们加的指示器 / 应用名称）隐藏，只留粒子。
     * 但定位回调（layout listener / preDraw）可能在之后又被触发并把它们重新显示，
     * 导致“粒子飞的同时本体还留在屏幕上”——这个标记用来阻止重新显示。
     */
    private val exitAnimatingFlag = PerTaskFlag()
    private var exitAnimating: Boolean
        get() = exitAnimatingFlag.get()
        set(value) = exitAnimatingFlag.set(value)

    /** 本次启动遮罩“开始显示”的时刻（uptimeMillis），供“最小遮罩显示时长”用。 */
    private val splashShownAtMap = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    @Volatile
    private var splashShownAtGlobal = 0L
    private var splashShownAtMs: Long
        get() {
            val owner = splashStateOwner()
            return if (owner <= 0) splashShownAtGlobal else (splashShownAtMap[owner] ?: 0L)
        }
        set(value) {
            val owner = splashStateOwner()
            if (owner <= 0) splashShownAtGlobal = value else splashShownAtMap[owner] = value
        }

    /** 本次生命周期是否已执行过缩小（防止 createIconDrawable 被多次调用导致重复缩小）。 */
    private val iconShrinkAppliedFlag = PerTaskFlag()
    private var iconShrinkApplied: Boolean
        get() = iconShrinkAppliedFlag.get()
        set(value) = iconShrinkAppliedFlag.set(value)

    private val iconReplacedFlag = PerTaskFlag()
    private var iconReplaced: Boolean
        get() = iconReplacedFlag.get()
        set(value) = iconReplacedFlag.set(value)

    /** 本次生命周期是否已计算过「是否需要缩小」（getIconExt 命中时由它算，否则由 createIconDrawable 补算）。 */
    private val iconStateDecidedFlag = PerTaskFlag()
    private var iconStateDecided: Boolean
        get() = iconStateDecidedFlag.get()
        set(value) = iconStateDecidedFlag.set(value)

    /**
     * 本次生命周期是否已经在某个 build() 出口做过"圆角 / 模糊"装饰。
     *
     * 同一张 SplashScreenView 会先后经过两个 build()：
     *   1) com.android.wm.shell.startingsurface.SplashscreenContentDrawer$SplashViewBuilder#build()
     *   2) android.window.SplashScreenView$Builder#build()
     * 两者都 hook 了（双保险），这个标记保证只装饰一次，避免叠两层模糊。
     */
    private val iconDecorAppliedFlag = PerTaskFlag()
    private var iconDecorApplied: Boolean
        get() = iconDecorAppliedFlag.get()
        set(value) = iconDecorAppliedFlag.set(value)

    @Volatile
    private var mTmpAttrsInstance: Any? = null

    /** 图标圆角程度（百分比，0~100）。沿用 RestoreSplashScreen 的 dev 默认值 25。 */
    private val iconRoundCornerRate: Int = 25

    /** 图标处理去重标记：阻止 getIconExt 4 参 → 6 参的级联重复处理。 */
    private val iconProcessing = ThreadLocal<Boolean>()

    // ================================================================ 生命周期

    /**
     * 本进程已安装过的 (pkg → classLoader) 路由记录（安装去重用）。
     * 原「热更新后重放路由」的用途已随热重载功能一并删除。
     */
    private val processRoutes = LinkedHashMap<String, ClassLoader>()

    /**
     * 详细日志开关：关掉后只保留 WARN/ERROR。
     *
     * 加**全局限速**。LSPosed 的 log 是同步写文件 + 每条都往 framework 抛，
     * SystemUI 里每 5 秒写两遍（dump logcat 时更密）—— 在启动窗口构建的关键路径上
     * 这就是实打实的主线程阻塞。冷启动时 `makeSplashScreenContentView` 一次要打
     * 5~6 条，一旦写盘卡住，splash 的显示/移除就会被拖到几秒之后 —— 正好对应
     * “双小窗拉起第二个窗口时 SystemUI 卡死/闪退”。
     *
     * 策略：INFO/DEBUG 走令牌桶（[LOG_BUCKET_CAPACITY] 条 / [LOG_BUCKET_REFILL_MS]），
     * 超出的直接丢弃并每 [LOG_SUPPRESS_NOTICE_EVERY] 条补一条提示；
     * WARN 及以上**永不限速**（错误信息一条都不能丢）。
     */
    private fun cseLog(priority: Int, tag: String, message: String) {
        if (priority < Log.WARN && (!DETAILED_LOG || !tryConsumeLogToken(priority))) return
        // 框架写日志本身也可能抛（文件句柄 / IPC 异常）。这些调用发生在
        // SystemUI 的启动窗口构建路径上，一旦把异常抛回去就是 SystemUI 崩溃，
        // 所以日志这一层必须绝对不抛。
        runCatching { log(priority, tag, message) }
    }

    private fun cseLog(priority: Int, tag: String, message: String, t: Throwable) {
        if (priority < Log.WARN && (!DETAILED_LOG || !tryConsumeLogToken(priority))) return
        runCatching { log(priority, tag, message, t) }
    }

    /** 日志令牌桶（全局，不分 tag）。 */
    private val logBucketTokens = java.util.concurrent.atomic.AtomicInteger(LOG_BUCKET_CAPACITY)
    @Volatile private var logBucketRefilledAt = 0L
    private val logSuppressed = java.util.concurrent.atomic.AtomicLong(0L)
    private val logRefillLock = Any()

    private fun tryConsumeLogToken(priority: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - logBucketRefilledAt >= LOG_BUCKET_REFILL_MS) {
            // 只有一个线程能完成补充，避免并发下反复回填把限速失效。
            synchronized(logRefillLock) {
                if (now - logBucketRefilledAt >= LOG_BUCKET_REFILL_MS) {
                    logBucketRefilledAt = now
                    logBucketTokens.set(LOG_BUCKET_CAPACITY)
                }
            }
        }
        if (logBucketTokens.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) return true
        // 被限速：每 N 条补一条提示，保证“日志被吞了”这件事本身可见。
        if (logSuppressed.incrementAndGet() % LOG_SUPPRESS_NOTICE_EVERY == 0L) {
            log(Log.DEBUG, TAG, "event=log_throttled suppressed=${logSuppressed.get()} window=5s")
        }
        return false
    }

    // ================================================================ 多窗口状态隔离
    //
    // 详见 companion 里的常量注释。C17 双小窗会在同一进程内近乎并发地构建两个启动
    // 窗口，而模块的 splash 状态是进程级单例 —— 第二个窗口一进来就把第一个的
    // 包名 / 去重标记 / 退出动画标记全冲掉。这里用**线程级 task 归属**把它们分开。

    /** 当前线程正在处理哪个 task 的启动窗口；null = 未标注（按全局单槽处理）。 */
    private val taskScope = ThreadLocal<Int?>()

    /** taskId → 最近一次进入作用的时刻，用于 TTL 清理。 */
    private val taskScopeSeenAt = java.util.concurrent.ConcurrentHashMap<Int, Long>()

    /**
     * 给指定 task 打上线程级归属，执行完自动还原（支持嵌套）。
     *
     * shell 的启动窗口构建跑在 `mSplashScreenExecutor` 单线程上，线程级绑定足够；
     * 其它线程拿不到归属时 taskId=0，保持既有语义。
     */
    private inline fun <T> withTaskScope(taskId: Int, block: () -> T): T {
        val prev = taskScope.get()
        taskScope.set(taskId)
        if (taskId > 0) {
            val now = SystemClock.uptimeMillis()
            taskScopeSeenAt[taskId] = now
            if (taskScopeSeenAt.size > TASK_SCOPE_MAX) {
                taskScopeSeenAt.entries.removeAll { now - it.value > TASK_SCOPE_TTL_MS }
            }
        }
        try {
            return block()
        } finally {
            if (prev == null) taskScope.remove() else taskScope.set(prev)
        }
    }

    /** 当前 splash 状态的归属 key：taskId（>0）或 0（未知归属）。 */
    private fun splashStateOwner(): Int = taskScope.get() ?: 0

    /**
     * 一次 splash 构建的「身份」—— 它属于哪个 task、哪个应用、哪个 windowingMode。
     *
     * 双小窗（split / freeform / floating）下，SystemUI 会为两个应用各建一个启动
     * 窗口，两者共用同一进程的全部单例状态。把这个身份绑到线程上，后续所有
     * 门控 / 状态读写就都能各归各的。
     */
    private class SplashIdentity(
        val taskId: Int,
        val pkg: String,
        /** 0 = 全屏；1/3/4/5 = 分屏/画中画/自由窗口等。仅用于日志与降级判断。 */
        val windowingMode: Int
    )

    private val splashIdentity = ThreadLocal<SplashIdentity?>()

    /** `mSplashScreenExecutor` 线程上的单槽（线程 → 包名），用于同线程内多次调用。 */
    private val splashExecutorPkg = ThreadLocal<Pair<Thread, String>?>()

    /** 在指定身份下执行（可嵌套，退出自动还原）。 */
    private inline fun <T> withSplashIdentity(identity: SplashIdentity, block: () -> T): T {
        val prev = splashIdentity.get()
        splashIdentity.set(identity)
        splashExecutorPkg.set(Thread.currentThread() to identity.pkg)
        try {
            return withTaskScope(identity.taskId, block)
        } finally {
            if (prev == null) splashIdentity.remove() else splashIdentity.set(prev)
        }
    }

    /** 把「本次构建属于哪个应用」记到当前线程；task / 模式能拿到就一起记。 */
    private fun bindSplashIdentity(pkg: String, taskId: Int = -1) {
        val prev = splashIdentity.get()
        val t = taskId.takeIf { it > 0 } ?: prev?.taskId ?: -1
        splashIdentity.set(SplashIdentity(t, pkg, prev?.windowingMode ?: 0))
        splashExecutorPkg.set(Thread.currentThread() to pkg)
        // 所有能可靠解析出包名的入口（builder_build / scope_inject /
        // extractCurrentPackageName 成功路径 / hot_start pkg_sync）都经过这里，
        // 统一发布到进程级「可靠包名」，供跨线程门控（isCopyable）读取。
        // 注意：unbindSplashIdentity() **不清理**它 —— 清掉就会把跳转目标应用
        // 的身份一起擦掉，正是 让独立作用域失效的原因。
        if (pkg.isNotEmpty()) {
            splashResolvedPkg = pkg
            splashResolvedAtMs = android.os.SystemClock.uptimeMillis()
        }
    }

    /** 清掉当前线程的身份（一次构建结束后调用，避免污染同一线程上的后续构建）。 */
    private fun unbindSplashIdentity() {
        splashIdentity.remove()
        splashExecutorPkg.remove()
    }

    /**
     * 「按 task 隔离」的布尔标记，语义等同 `@Volatile var xxx: Boolean`。
     *
     * 读写都在 [withTaskScope] 的线程内进行；找不到归属时落到 key=0 的全局槽，
     * 保持无归属时的兜底语义。
     */
    private inner class PerTaskFlag {
        private val map = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()
        @Volatile private var global = false

        fun get(): Boolean {
            val owner = splashStateOwner()
            return if (owner <= 0) global else (map[owner] ?: false)
        }

        fun set(value: Boolean) {
            val owner = splashStateOwner()
            if (owner <= 0) global = value else map[owner] = value
        }

        fun reset() {
            map.clear()
            global = false
        }
    }

    /**
     * 为本进程放开 hidden API 反射限制。
     *
     * 目的不是「hook 隐藏方法」（框架已经帮我们做了），而是让
     * [findLaunchPackageDeep] 能读到 `StartingWindowInfo.taskInfo` /
     * `TaskInfo.topActivity` 这类 @hide **字段**。C17 实测模块 classloader
     * 拿不到这些字段（getDeclaredFields 不返回、getDeclaredField 抛
     * NoSuchFieldException），/补白名单因此全部落空。
     *
     * 用 ART 标准的 VMRuntime.setHiddenApiExemptions("L")，幂等、异常安全。
     */
    private fun exemptHiddenApiForSplash() {
        if (hiddenApiExemptAttempted) return
        hiddenApiExemptAttempted = true
        runCatching {
            val vm = Class.forName("dalvik.system.VMRuntime")
            val runtime = vm.getDeclaredMethod("getRuntime")
                .apply { isAccessible = true }.invoke(null)
            val exemptions: Array<String> = arrayOf("L")
            vm.getDeclaredMethod("setHiddenApiExemptions", Array<String>::class.java)
                .apply { isAccessible = true }
                .invoke(runtime, exemptions as Any)
            cseLog(Log.INFO, TAG, "event=hidden_api result=exempted v=${CSE_VERSION}")
        }.onFailure {
            cseLog(
                Log.DEBUG, TAG,
                "event=hidden_api result=skip reason=${it.javaClass.simpleName} v=${CSE_VERSION}"
            )
        }
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        cseLog(
            Log.INFO, TAG,
            "event=module_loaded result=ok process=${param.processName} " +
                "build=$BUILD_CODE " +
                "api=${getApiVersion()} framework=${getFrameworkName()} version=${getFrameworkVersion()}"
        )
        // 尽早放开 hidden API —— F 段窗口类型 hook 是全链路最早的决策点，
        // 它只能从 StartingWindowInfo.taskInfo(→TaskInfo.topActivity) 取目标包名，
        // 而这些字段是框架 @hide；模块 classloader 未豁免时 getDeclaredFields/
        // f.get() 全被拦（用户日志 356 条 no_pkg / 0 条 ok）。LSPosed 通常已在
        // zygote 侧全局豁免，这里再做一次幂等兜底，失败也不影响其它功能。
        exemptHiddenApiForSplash()
        // 从远程偏好拉取用户配置。
        //
        // 激活状态由设置界面通过 XposedServiceHelper 绑定框架服务判定；
        // Hook 侧不落盘任何激活信号文件，
        // 这里只负责从远程偏好拉取用户配置。
        readRemoteConfig()
    }

    // 热重载（onHotReloading / onHotReloaded）整段删除 —— 自动热重载
    // 实测无用且易失败，仍需重启作用域。不实现 HotReloading 回调，
    // 框架更新模块后按默认行为要求重启作用域进程。

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        cseLog(
            Log.INFO, TAG,
            "event=module_loaded result=ok process=system_server " +
                "build=$BUILD_CODE " +
                "api=${getApiVersion()} framework=${getFrameworkName()} version=${getFrameworkVersion()}"
        )
        readRemoteConfig()
        hotStartInstalled = true
        processRoutes["android"] = param.classLoader
        installStage("J_hot_start") { installHotStartSplashHook(param.classLoader) }
        installStage("J2_hot_start_ext") {
            installHotStartForceHook(
                param.classLoader, CLS_ACTIVITY_RECORD_EXT_IMPL, "hot_start_ext"
            )
        }
        installStage("J3_hot_start_oplus") {
            installHotStartForceHook(
                param.classLoader, CLS_OPLUS_STARTING_WINDOW_MANAGER, "hot_start_oplus"
            )
        }
        installStage("J4_min_splash_hold") {
            installMinSplashHoldHook(param.classLoader)
        }
        // J5：强制显示遮罩。独立名单门控，不与 J 段的热启动类型改写共用 hook。
        installStage("J5_force_show_splash") {
            installForceShowSplashHook(param.classLoader)
        }
        // J6：骗过 OPlus「应用界面截图快照」白名单，让系统应用回落到
        // 标准 SplashScreenStartingData。默认常开、无开关、无 UI 入口。
        installStage("J6_surface_preview_whitelist_spoof") {
            installSurfacePreviewWhitelistSpoofHook(param.classLoader)
        }
        // K：预测返回放行（system_server 侧否决链）。主路径放在这里；
        //     onPackageReady 同名 stage 作为兜底保留，防止框架 API 行为变化。
        installStage("K_predictive_back") {
            installPredictiveBackHooks(param.classLoader)
            installPredictiveBackDiagnostics(param.classLoader)
        }
    }

    /** 热启动 Hook 是否已安装（避免 onPackageReady 的兜底分支重复安装）。 */
    @Volatile
    private var hotStartInstalled: Boolean = false

    /**
     * 读取 LSPosed 远程偏好，覆盖功能开关。
     *
     * 远程偏好由 App 侧通过 `XposedService.getRemotePreferences("cse_prefs")` 写入，
     * 这里读到的是用户实时调整后的值，**无需重启 SystemUI** 即可生效。
     * 任一环节失败都静默回落到编译期默认值，保证 Hook 不会因为读配置而崩。
     */
    private fun readRemoteConfig() {
        refreshConfigSilently(logResult = true)
    }

    /**
     * 实时刷新配置（不打印日志，供每次 intercept 高频调用）。
     *
     * getRemotePreferences 返回的是框架缓存的 SharedPreferences 实例，
     * 其 getXxx() 每次都会读到底层最新数据，因此这里每次调用都能拿到
     * 用户刚在设置界面里改的值 —— 这就是"实时生效"的关键。
     */
    private fun refreshConfigSilently(logResult: Boolean = false) {
        //   两个缓存：远程偏好实例只取一次（避免每次 Hook 都走一次框架侧 IPC）；
        //   再加一个短节流，避免同一次启动里被多个 Hook 反复全量读取（会拖慢首帧）。
        val now = android.os.SystemClock.uptimeMillis()
        if (!logResult && now - lastConfigReadMs < CONFIG_REFRESH_THROTTLE_MS) return
        lastConfigReadMs = now
        try {
            val prefs = cachedRemotePrefs ?: (getRemotePreferences(REMOTE_PREFS_NAME)?.also {
                cachedRemotePrefs = it
            }) ?: return
            // /总开关已删除。**这里绝不能再写 FORCE_NATIVE = true** ——
            // 同一次 splash 的多个 Hook 都会走 refreshConfigSilently，任何一次
            // 重写都会把 extractCurrentPackageName 刚定下的作用域决策覆盖掉
            //（这正是 作用域失效的根因）。FORCE_NATIVE 的基值恒为 true
            //（companion 初始化），逐 splash 的修正只在 extractCurrentPackageName 做。
            DISABLE_PREVIEW = prefs.getBoolean(KEY_DISABLE_PREVIEW, false)
            DRAW_ROUND_CORNER = prefs.getBoolean(KEY_DRAW_ROUND_CORNER, false)
            //   老配置只有「缩小图标」两态开关；开启时近似映射成 67%（/1.5）。
            val legacyShrink = prefs.getInt(KEY_SHRINK_ICON, 0)
            ICON_SCALE = prefs.getInt(KEY_ICON_SCALE, if (legacyShrink == 2) 67 else 100)
                .coerceIn(50, 150)
            // 父子门控：「替换图标获取方式」以「忽略应用 SplashScreen 动画」为前提
            // （其 hook 生效建立在大图标回落链路上）。上层关闭时这里直接归一化为 false，
            // 使下游所有 REPLACE_ICON 判断一并失效，即便 stored 值仍为 true。
            // 归一化集中在配置读取一处，避免在多处 `REPLACE_ICON || DISABLE_PREVIEW`
            // 混用、互相引用（解耦）。
            REPLACE_ICON = prefs.getBoolean(KEY_REPLACE_ICON, false) && DISABLE_PREVIEW
            CHANGE_BG_COLOR_TYPE = prefs.getInt(KEY_CHANGE_BG_COLOR_TYPE, 0)
            BG_COLOR_MODE = prefs.getInt(KEY_BG_COLOR_MODE, 2)
            ICON_BG_TINT = prefs.getInt(KEY_ICON_BG_TINT, ICON_BG_TINT_DEFAULT)
                .coerceIn(ICON_BG_TINT_MIN, ICON_BG_TINT_MAX)
            CUSTOM_BG_COLOR = prefs.getString(KEY_CUSTOM_BG_COLOR, "#FFFFFF") ?: "#FFFFFF"
            CUSTOM_BG_COLOR_NIGHT =
                prefs.getString(KEY_CUSTOM_BG_COLOR_NIGHT, "#000000") ?: "#000000"
            // 作用域（splashscreen 白/黑名单）。包名换行分隔存储。
            SCOPE_MODE = prefs.getString(KEY_SCOPE_MODE, SCOPE_MODE_BLACKLIST)
                ?.takeIf { it == SCOPE_MODE_WHITELIST } ?: SCOPE_MODE_BLACKLIST
            SCOPE_PACKAGES = prefs.getString(KEY_SCOPE_PACKAGES, "")
                ?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toHashSet()
                ?: HashSet()
            // 「应用获取 SplashScreen 界面」独立作用域。
            SPLASH_ACQUIRE_SCOPE_MODE = prefs
                .getString(KEY_SPLASH_ACQUIRE_SCOPE_MODE, SCOPE_MODE_BLACKLIST)
                ?.takeIf { it == SCOPE_MODE_WHITELIST } ?: SCOPE_MODE_BLACKLIST
            SPLASH_ACQUIRE_SCOPE_PACKAGES = prefs
                .getString(KEY_SPLASH_ACQUIRE_SCOPE_PACKAGES, "")
                ?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toHashSet()
                ?: HashSet()
            // 强制显示遮罩。总开关关闭时仍读完整三键（成本极低），
            // 保证「刚关掉开关」的那一次启动立刻回落，不会残留旧名单命中。
            FORCE_SHOW_SPLASH_ENABLED = prefs.getBoolean(KEY_FORCE_SHOW_SPLASH_ENABLED, false)
            FORCE_SHOW_SPLASH_PACKAGES = prefs
                .getString(KEY_FORCE_SHOW_SPLASH_PACKAGES, "")
                ?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toHashSet()
                ?: HashSet()
            FORCE_SHOW_SPLASH_REDUCE = prefs.getBoolean(KEY_FORCE_SHOW_SPLASH_REDUCE, true)
            PARTICLE_TIME_MS = prefs.getInt(KEY_PARTICLE_TIME_MS, 600).coerceIn(100, 2000)
            val rawMode = prefs.getInt(KEY_LOADING_ANIM_MODE, -1)
            LOADING_ANIM_MODE = if (rawMode in LOADING_ANIM_NONE..LOADING_ANIM_BAR) {
                rawMode
            } else if (prefs.getBoolean(KEY_ENABLE_MORPH_SHAPE, false)) {
                // 老配置只有布尔开关（true = 几何图形），迁移为新模式
                LOADING_ANIM_SHAPE
            } else {
                LOADING_ANIM_NONE
            }
            ENABLE_MORPH_SHAPE = LOADING_ANIM_MODE == LOADING_ANIM_SHAPE
            MORPH_SHAPE_SCALE = prefs.getInt(KEY_MORPH_SHAPE_SCALE, 100).coerceIn(50, 300)
            MORPH_SHAPE_COLOR_TYPE = prefs.getInt(KEY_MORPH_SHAPE_COLOR_TYPE, 0)
            LOADING_BAR_LENGTH = prefs.getInt(KEY_LOADING_BAR_LENGTH, LOADING_BAR_LENGTH_DEFAULT)
                .coerceIn(LOADING_BAR_LENGTH_MIN, LOADING_BAR_LENGTH_MAX)
            LOADING_BAR_THICKNESS = prefs.getInt(
                KEY_LOADING_BAR_THICKNESS, LOADING_BAR_THICKNESS_DEFAULT
            ).coerceIn(LOADING_BAR_THICKNESS_MIN, LOADING_BAR_THICKNESS_MAX)
            ICON_OFFSET_X = prefs.getInt(KEY_ICON_OFFSET_X, 0).coerceIn(OFFSET_MIN, OFFSET_MAX)
            ICON_OFFSET_Y = prefs.getInt(KEY_ICON_OFFSET_Y, 0).coerceIn(OFFSET_MIN, OFFSET_MAX)
            INDICATOR_OFFSET_X = prefs.getInt(KEY_INDICATOR_OFFSET_X, 0)
                .coerceIn(OFFSET_MIN, OFFSET_MAX)
            INDICATOR_OFFSET_Y = prefs.getInt(KEY_INDICATOR_OFFSET_Y, 0)
                .coerceIn(OFFSET_MIN, OFFSET_MAX)
            REMOVE_ICON = prefs.getBoolean(KEY_REMOVE_ICON, false)
            REMOVE_BRANDING_IMAGE = prefs.getBoolean(KEY_REMOVE_BRANDING_IMAGE, false)
            SHOW_APP_NAME = prefs.getBoolean(KEY_SHOW_APP_NAME, false)
            APP_NAME_TEXT_SIZE = prefs.getInt(KEY_APP_NAME_TEXT_SIZE, 14).coerceIn(8, 48)
            APP_NAME_OFFSET_X = prefs.getInt(KEY_APP_NAME_OFFSET_X, 0).coerceIn(OFFSET_MIN, OFFSET_MAX)
            APP_NAME_OFFSET_Y = prefs.getInt(KEY_APP_NAME_OFFSET_Y, 0).coerceIn(OFFSET_MIN, OFFSET_MAX)
            APP_NAME_POSITION = prefs.getInt(KEY_APP_NAME_POSITION, APP_NAME_POS_BOTTOM)
            APP_NAME_COLOR_TYPE = prefs.getInt(KEY_APP_NAME_COLOR_TYPE, APP_NAME_COLOR_FROM_SYSTEM)
            APP_NAME_CUSTOM_COLOR = prefs.getString(KEY_APP_NAME_CUSTOM_COLOR, "#FFFFFF") ?: "#FFFFFF"
            APP_NAME_FONT_WEIGHT = prefs.getInt(KEY_APP_NAME_FONT_WEIGHT, 400).coerceIn(100, 900)
            APP_NAME_USE_ENGLISH = prefs.getBoolean(KEY_APP_NAME_USE_ENGLISH, false)
            APP_NAME_FONT_NAME = prefs.getString(KEY_APP_NAME_FONT_NAME, "") ?: ""
            APP_NAME_FONT_VERSION = prefs.getLong(KEY_APP_NAME_FONT_VERSION, 0L)
            ENABLE_HOT_START_SPLASH = prefs.getBoolean(KEY_ENABLE_HOT_START_SPLASH, false)
            MIN_SPLASH_SHOW_ENABLED = prefs.getBoolean(KEY_MIN_SPLASH_SHOW_ENABLED, false)
            MIN_SPLASH_SHOW_MS = prefs.getInt(KEY_MIN_SPLASH_SHOW_MS, MIN_SPLASH_SHOW_MS_DEFAULT)
                .coerceIn(MIN_SPLASH_SHOW_MS_MIN, MIN_SPLASH_SHOW_MS_MAX)
            EXIT_ANIM_MODE = when (prefs.getInt(KEY_EXIT_ANIM_MODE, EXIT_MODE_DEFAULT)) {
                EXIT_MODE_DIFFUSE, EXIT_MODE_DISSOLVE ->
                    prefs.getInt(KEY_EXIT_ANIM_MODE, EXIT_MODE_DEFAULT)
                else -> EXIT_MODE_DEFAULT
            }
            EXIT_PARTICLE_DURATION_MS = prefs
                .getInt(KEY_EXIT_PARTICLE_DURATION_MS, EXIT_DURATION_DEFAULT)
                .coerceIn(EXIT_DURATION_MIN, EXIT_DURATION_MAX)
            EXIT_PARTICLE_GPU = prefs.getBoolean(KEY_EXIT_PARTICLE_GPU, false)
            AOSP_TRANSITION = prefs.getBoolean(KEY_AOSP_TRANSITION, false)
            PREDICTIVE_BACK = prefs.getBoolean(KEY_PREDICTIVE_BACK, true)
            // 仿 Pixel 进入桌面动画（仅桌面进程有意义，其他进程读了也不用）。
            // 旧三档键迁移：新键缺失时按 旧键解析（OFF→false，其余→true）。
            UNLOCK_ANIM_ENABLED = if (prefs.contains(KEY_UNLOCK_ANIM_ENABLED)) {
                prefs.getBoolean(KEY_UNLOCK_ANIM_ENABLED, false)
            } else {
                prefs.getInt(KEY_UNLOCK_ANIM_MODE_LEGACY, 1) != 0
            }
            // 打开/退出应用过渡动画（每次触发动画时实时重读）。
            ICON_DYNAMIC_RADIUS_ENABLED =
                prefs.getBoolean(KEY_ICON_DYNAMIC_RADIUS_ENABLED, false)
            // 解锁动画可调参数（每次解锁在 L1/L3 hook 里实时重读）。
            UNLOCK_ENTER_ENABLED = prefs.getBoolean(KEY_UNLOCK_ENTER_ENABLED, false)
            UNLOCK_START_SCALE_PCT = prefs.getInt(KEY_UNLOCK_START_SCALE, 75).coerceIn(50, 100)
            UNLOCK_RING_COUNT = prefs.getInt(KEY_UNLOCK_RING_COUNT, 5).coerceIn(1, 8)
            UNLOCK_RING_DELAY_MS = prefs.getInt(KEY_UNLOCK_RING_DELAY, 45).coerceIn(0, 200).toLong()
            UNLOCK_ICON_DURATION_MS = prefs.getInt(KEY_UNLOCK_ICON_DURATION, 800).coerceIn(100, 2000).toLong()
            UNLOCK_FADE_MS = prefs.getInt(KEY_UNLOCK_FADE_DURATION, 175).coerceIn(0, 400).toLong()
            UNLOCK_START_DELAY_MS = prefs.getInt(KEY_UNLOCK_START_DELAY, 100).coerceIn(0, 300).toLong()
            UNLOCK_TRANS_FACTOR_PCT = prefs.getInt(KEY_UNLOCK_TRANS_FACTOR, 150).coerceIn(0, 300)
            PB_BG_BLUR_ENABLED = prefs.getBoolean(KEY_PB_BG_BLUR_ENABLED, false)
            PB_BG_BLUR = prefs.getInt(KEY_PB_BG_BLUR, DEFAULT_PB_BG_BLUR).coerceIn(0, 200)
            PB_LAYER_BLUR = prefs.getBoolean(KEY_PB_LAYER_BLUR, false)
            DETAILED_LOG = prefs.getBoolean(KEY_DETAILED_LOG, true)
            SPLASH_IMAGE_ENABLED = prefs.getBoolean(KEY_SPLASH_IMAGE_ENABLED, false)
            SPLASH_IMAGE_ALPHA = prefs.getInt(KEY_SPLASH_IMAGE_ALPHA, 100).coerceIn(0, 100)
            SPLASH_MEDIA_KIND = prefs.getString(KEY_SPLASH_MEDIA_KIND, SplashMedia.KIND_IMAGE)
                ?: SplashMedia.KIND_IMAGE
            SPLASH_MEDIA_TRANSFORM = prefs.getString(KEY_SPLASH_MEDIA_TRANSFORM, "") ?: ""
            SPLASH_MEDIA_VERSION = prefs.getLong(KEY_SPLASH_MEDIA_VERSION, 0L)
            if (logResult) {
                cseLog(
                    Log.INFO, TAG,
                    "event=remote_config result=ok force_native=$FORCE_NATIVE " +
                        "disable_preview=$DISABLE_PREVIEW round_corner=$DRAW_ROUND_CORNER " +
                        "icon_scale=$ICON_SCALE replace_icon=$REPLACE_ICON " +
                        "remove_icon=$REMOVE_ICON " +
                        "morph=$ENABLE_MORPH_SHAPE morph_scale=$MORPH_SHAPE_SCALE " +
                        "morph_color=$MORPH_SHAPE_COLOR_TYPE " +
                        "bg_type=$CHANGE_BG_COLOR_TYPE bg_mode=$BG_COLOR_MODE " +
                        "hot_start=$ENABLE_HOT_START_SPLASH " +
                        "exit_anim=$EXIT_ANIM_MODE exit_duration=$EXIT_PARTICLE_DURATION_MS gpu=$EXIT_PARTICLE_GPU " +
                        "force_show=$FORCE_SHOW_SPLASH_ENABLED list=${FORCE_SHOW_SPLASH_PACKAGES.size} " +
                        "reduce=$FORCE_SHOW_SPLASH_REDUCE"
                )
            }
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "event=remote_config result=fail reason=exception", t)
        }
    }

    // 自定义动画层的「偏好 → SplashAnimConfig」解析已随效果实现一并移除。
    // 后续重新设计效果时在这里重建即可；当前 CUSTOM_ANIM_CONFIG 恒为 DISABLED，
    // 所有接线点都是零开销早退。

    /**
     * system_server 侧只装**热启动**这一条 Hook。
     *
     * 历史：早期版本在此安装 A/B/C/D/E 全套 Hook，结果全部 ClassNotFoundException ——
     * system_server 的类路径里只有 services.jar / oplus-services.jar，而
     * `com.android.wm.shell.*` 自 Android 12 起已迁到独立的 com.android.systemui 进程。
     *
     * 但 `com.android.server.wm.ActivityRecord`（热启动判定）**确实在 services.jar**，
     * 且只有 system_server 的类加载器能加载它 —— 所以这里正好是它的唯一正确入口。
     * 其余 Hook 仍全部装在 SystemUI 进程（见 onPackageReady）。
     */

    /**
     * SystemUI 进程：A/B/C/D/E 五层主体 Hook 全部装在这里。
     *
     * 注意：SystemUI 会被 lspd 以「包」的形式多次回调（每个包一次），
     * 因此必须用 routedPackages 去重，避免同一进程内重复安装。
     * 但去重键要带上进程名 —— 系统里可能存在 com.android.systemui:xxx 子进程，
     * 它们类路径不同，漏装会导致某些场景失效。
     */
    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val pkg = param.packageName
        // 热重载要重放路由，先记录（必须在任何去重 return 之前）
        runCatching { processRoutes[pkg] = param.classLoader }

        //
        // 先尝试加载 ActivityRecord 类，避免刷屏 ClassNotFoundException：
        // 直接加载一次，加载不到就静默跳过。
        if ((pkg == PROCESS_SYSTEM || pkg == PROCESS_SYSTEM_ALT) && !hotStartInstalled) {
            if (runCatching { param.classLoader.loadClass(CLS_ACTIVITY_RECORD) }.isSuccess) {
                if (!routedPackages.add("$pkg#system")) {
                    cseLog(Log.INFO, TAG, "event=install_skipped result=skip reason=already_installed package=$pkg")
                    return
                }
                val sysCl = param.classLoader
                readRemoteConfig()
                cseLog(
                    Log.INFO, TAG,
                    "event=route_match result=ok route=system_server package=$pkg " +
                    "hooks=J(hot_start)+J5(force_show)+J6(surface_preview) via=fallback"
                )
                hotStartInstalled = true
                installStage("J_hot_start") { installHotStartSplashHook(sysCl) }
                installStage("J2_hot_start_ext") {
                    installHotStartForceHook(sysCl, CLS_ACTIVITY_RECORD_EXT_IMPL, "hot_start_ext")
                }
                installStage("J3_hot_start_oplus") {
                    installHotStartForceHook(
                        sysCl, CLS_OPLUS_STARTING_WINDOW_MANAGER, "hot_start_oplus"
                    )
                }
                installStage("J4_min_splash_hold") { installMinSplashHoldHook(sysCl) }
                // J5：强制显示遮罩（兜底路径，与主路径同名 stage）。
                installStage("J5_force_show_splash") { installForceShowSplashHook(sysCl) }
                installStage("J6_surface_preview_whitelist_spoof") {
                    installSurfacePreviewWhitelistSpoofHook(sysCl)
                }
                // K：兜底路径（正常情况下 onSystemServerStarting 已装过，这里带
                //    !hotStartInstalled 守卫通常不会执行）。
                installStage("K_predictive_back") {
                    installPredictiveBackHooks(sysCl)
                    installPredictiveBackDiagnostics(sysCl)
                }
            } else {
                cseLog(
                    Log.INFO, TAG,
                    "event=route_skip result=skip reason=not_system_server package=$pkg id=android_hot_start"
                )
            }
            return
        }

        // 系统桌面（com.android.launcher）——「还原 Pixel Launcher 锁屏进入
        // 桌面动画」的专属作用域。整条 FastUnlock 链都在这个进程里，且桌面是
        // 常驻进程：装一次即长期生效，用户改完开关「重启桌面」即重载配置。
        //
        // 注意去重键带 #launcher 后缀：桌面可能被以不同包名拉起（如
        // com.android.launcher 与第三方 Launcher 替换场景），键冲突会漏装。
        if (pkg == PROCESS_LAUNCHER) {
            if (!routedPackages.add("$pkg#launcher")) {
                cseLog(
                    Log.INFO, TAG,
                    "event=install_skipped result=skip reason=already_installed package=$pkg"
                )
                return
            }
            readRemoteConfig()
            cseLog(
                Log.INFO, TAG,
                "event=route_match result=ok route=launcher package=$pkg " +
                    "hooks=L(unlock_anim) enabled=$UNLOCK_ANIM_ENABLED"
            )
            // **不能**用 param.classLoader 直接装钩子。实证（反编译云漾
            // 1.0.8，com.zuyqa.launchermodule.hook.LauncherClassLoader）：云漾
            // 会在 AppComponentFactory#instantiateClassLoader 阶段把桌面整个
            // ClassLoader 换成它自建的 LauncherClassLoader（owned 集合覆盖全部
            // 桌面类 + 它自己的 patch 版），之后桌面实际加载的
            // OplusLauncherAppTransitionHelper / CustomRectFSpringAnim 都来自
            // 新 loader —— 钩在原 loader 上的方法永远不会被调用。
            // 所以统一推迟到 Application#attach，用 ctx.classLoader（无论云漾
            // 在不在，都是桌面真正在用的那个）装全部 L 系列。
            installStage("L_launcher_boot_defer") { installLauncherHooksOnAppAttach() }
            return
        }

        if (pkg != PROCESS_SYSTEMUI) {
            cseLog(Log.INFO, TAG, "event=route_skip result=skip reason=package_mismatch package=$pkg")
            return
        }
        if (!routedPackages.add(pkg)) {
            cseLog(Log.INFO, TAG, "event=install_skipped result=skip reason=already_installed package=$pkg")
            return
        }

        val cl = param.classLoader

        // 每个新进程都重新读一次远程配置，保证用户改完开关后
        // 新拉起的 SystemUI 进程立刻使用新值。
        exemptHiddenApiForSplash()
        readRemoteConfig()

        cseLog(
            Log.INFO, TAG,
            "event=route_match result=ok route=systemui package=$pkg " +
                "hooks=A(force_enable_splash_screen)+B+C+D+E+F+G(icon)+H(bg)+I(build) high_risk=true"
        )

        installStage("A_force_suggest_type") { installForceSuggestTypeHooks(cl) }
        // 作用域决策注入 SystemUI —— 在 splash 链路上最早可用的几个入口
        // （builder 构造 / 视图构建）预先跑一次包名提取 + 实时配置读取，
        // 保证后续所有 fnGate() 调用点读到的 currentPackageName 与名单都是新的。
        installStage("A2_scope_inject") { installScopeInjectionHooks(cl) }
        installStage("B_reset_window_attrs") { installResetWindowAttrsHook(cl) }
        installStage("C_clean_builder_fields") { installCleanBuilderFieldsHook(cl) }
        installStage("D_block_content_background") { installBlockContentBackgroundHook(cl) }
        // 原 D2「纯色降级」hook 已移除 —— 实测该链路从未参与
        //（OplusStartingWindowExtendedInfo 里 mForceSolidColorSplash=false、
        //  mIsSystemApp=false）。真正的断点在 system_server，见 J6。
        installStage("E_restore_ripple") { installRestoreRippleHooks(cl) }
        installStage("E2_exit_particle") { installExitParticleHook(cl) }
        // E2b：最小遮罩显示时长（**SystemUI 侧主实现**）。
        //   必须在 E3 之前装：本 hook 只是把"移除时刻"整体后移，
        //   而 E3 改写的是移除过程中 playRevealAnimation 字段 —— 两者互不干扰，
        //   顺序在此仅为稳定可预期。
        installStage("E2b_min_splash_hold_shell") { installMinSplashHoldShellHook(cl) }
        installStage("E3_force_reveal_anim") { installForceRevealAnimationHook(cl) }
        installStage("E4_exit_anim_probe") { installExitAnimProbe(cl) }
        // E5：阻断「把 splash 视图交给应用」
        installStage("E5_keep_splash_in_shell") { installKeepSplashInShellHook(cl) }
        installStage("F_legacy_type_rewrite") { installLegacyTypeRewriteHooks(cl) }
        // F2：崩溃修复的纵深防御 —— 拦住流进 TaskSnapshotWindow.create 的
        // null 快照（国际版 C17 此处不判空，会拖死整个 SystemUI 进程）。
        installStage("F2_task_snapshot_null_guard") { installTaskSnapshotNullGuard(cl) }
        installStage("G_icon_features") { installIconHooks(cl) }
        installStage("H_background_features") { installBackgroundHooks(cl) }
        installStage("I_splash_view_build") { installSplashViewBuildHook(cl) }
        // I2：wm.shell 侧 build() 出口，负责圆角 + 模糊
        installStage("I2_splash_view_decor") { installSplashViewDecorHook(cl) }
        //     与 build() 是否被 ROM 绕过、返回的 view 是不是最终那一个都无关。
        installStage("I3_splash_view_attached") { installSplashViewAttachedHook(cl) }
        // 仅保留自定义动画层前置组件（阶段模型 / 逐帧驱动 / 效果注册 /
        //   宿主层回收 / 三处接线点）。效果实现与设置项已删除，注册表为空，
        //   装上后不改变任何现有 splash 行为，后续可直接在此继续推进。
        installStage("I4_custom_anim_layer") { installCustomAnimDetachHook(cl) }
        installStage("J_aosp_transition") { installAospTransitionHook(cl) }
        // J2：loadAnimationAttr 重定向——系统应用改用 AOSP 默认跨 activity
        // 动画（task 级 change 无需此钩子即落 loadDefaultAnimationAttr）。
        installStage("J2_trans_default_anim", "trans_default_anim") {
            installTransAospDefaultAnimHook(cl)
        }
        // 开关热重载看门狗由 M3E 锁屏入口统一启动。
        startM3eSwitchWatchdog()
        // N：锁屏 PIN 键盘替换为 M3E 风格按钮（COUI → M3E）。
        installStage("N_pin_m3e") { installPinM3EHooks(cl) }
        // 图案解锁 → M3E 点阵（接管 COUILockPatternView.onDraw 绘制）。
        installStage("N_pattern_m3e") { installPatternM3EHooks(cl) }

        // K3/K4/K5：预测返回渲染还原（SystemUI 侧）。
        // 顺序即 LSPosed 拦截链顺序 —— 先安装者在外层先执行，K3 必须先于 K4。
        installPredictiveBackRenderHooks(cl)
    }


    // ================================================================ 热重载
    //
    // 热重载（onHotReloading / onHotReloaded）已随 libxposed API 102 的
    // hotReloadModule 功能一并移除——实测无效。设置改动后通过
    // 「重启系统界面」使新配置生效（readRemoteConfig 在每个新进程里都会重新拉取）。

    // ====== A2. 作用域决策注入（SystemUI 进程，）
    //
    // 作用域判定依赖两个东西：①当前启动的包名；②用户最新的白/黑名单。
    // 过去两者都只在 A（makeSplashScreenContentView）里刷新 —— 一旦某个 ROM
    // 走了不同入口（builder 构造 / 直接 build 视图），currentPackageName 就
    // 停留在上一轮，表现为「作用域偶尔失效」。
    //
    // 这里在 SystemUI 的 splash 构建链路上挂一组**只观测、不改返回值**的钩子：
    // 每次命中就把「本次 splash 的包名 + 最新名单」同步进静态状态，
    // 之后所有 fnGate() 都读到同一份新鲜数据。
    private fun installScopeInjectionHooks(cl: ClassLoader) {
        // 候选入口：类名 → 方法名（都是启动遮罩构建链上必经的无害观测点）。
        val candidates = listOf(
            CLS_CONTENT_DRAWER to "makeSplashScreenContentView",
            CLS_CONTENT_DRAWER to "getWindowAttrs",
            CLS_OPLUS_MANAGER to "getWindowAttrsIfPresent",
            CLS_OPLUS_MANAGER to "makeSplashScreenContentView"
        )
        candidates.forEach { (className, methodName) ->
            try {
                val cls = runCatching { cl.loadClass(className) }.getOrNull()
                    ?: return@forEach
                val methods = cls.declaredMethods.filter { it.name == methodName }
                if (methods.isEmpty()) return@forEach
                methods.forEach { m ->
                    m.isAccessible = true
                    hook(m)
                        .setId("scope_inject_${m.name}_${m.parameterTypes.size}")
                        .setPriority(XposedInterface.PRIORITY_LOWEST)
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            val result = chain.proceed()
                            // 观测为主：任何异常都不得影响 splash 本身。
                            runCatching {
                                // 只在拿到 ActivityInfo 时才更新包名（避免把
                                // 有用的旧值覆盖成空串）。
                                val args = chain.args.toTypedArray()
                                refreshScopeConfigNow()
                                val info = args.firstNotNullOfOrNull { findActivityInfo(it) }
                                    ?: findLaunchPackageDeep(args)
                                if (info != null && !info.packageName.isNullOrEmpty()) {
                                    // 写进程级字段（兼容其它线程）的同时，
                                    // 也把身份绑到当前线程 —— 双小窗并发建窗口时
                                    // 两个线程各拿各的包名，互不覆盖。
                                    currentPackageName = info.packageName
                                    bindSplashIdentity(info.packageName)
                                }
                            }
                            result
                        }
                    cseLog(
                        Log.INFO, TAG,
                        "event=install_hook result=ok id=scope_inject " +
                            "target=$className#$methodName count=${methods.size}"
                    )
                }
            } catch (t: Throwable) {
                logHookFailure("scope_inject_${className.substringAfterLast('.')}_$methodName", t)
            }
        }
    }

    // ====== A. 决策层：强制开启启动遮罩（对齐 RestoreSplashScreen 的
    //        「显示 → 强制开启启动遮罩 / FORCE_ENABLE_SPLASH_SCREEN」）

    
    private fun installForceSuggestTypeHooks(cl: ClassLoader) {
        //   是否"强制开启启动遮罩"在每次 intercept 里实时读取。
        try {
            val cls = cl.loadClass(CLS_CONTENT_DRAWER)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "makeSplashScreenContentView" &&
                    m.parameterTypes.any { it == Int::class.javaPrimitiveType }
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException(
                    "$CLS_CONTENT_DRAWER#makeSplashScreenContentView(... int ...)"
                )
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("drawer_make_content_view")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        // 线程级 splash 图标会话标记点 —— 日志实证 splash
                        // 图标作业（builder_build → icon_state → create_icon_drawable）
                        // 与本调用同栈同线程（tid 29416，间隔 ~5ms），用
                        // ThreadLocal 精确圈定「splash 正在构建」的调用栈；
                        // 气泡头像等后台图标作业拿不到标记，BaseIconFactory
                        // 钩子对其完全放行（气泡弹出崩溃修复）。
                        withSplashIconSession {
                            refreshConfigSilently()

                            val args = chain.args.toTypedArray()

                            // 新的一次启动：先清掉上一轮的图标/背景状态，再解析包名
                            resetSplashState()
                            // 同时清掉上一轮留在执行器线程上的 splash 身份。
                            //   C17 实证 extractCurrentPackageName 的
                            //   StartingWindowInfo 路径因 hidden API 100% 失败
                            //   （no_pkg 356 / ok 0），旧身份不清，本轮 fnGate()
                            //   就会按**上一个应用**的名单判定 —— 白名单模式下
                            //   表现为「作用域时好时坏」（B 应用套用 A 应用的判定）。
                            //   清掉后提取失败则走「无包名 → 一律接管」的既定兜底，
                            //   再由 builder_build 的新同步补上正确包名重判。
                            unbindSplashIdentity()
                            extractCurrentPackageName(args)
                            splashShownAtMs = android.os.SystemClock.uptimeMillis()

                            // 探针：走到这里说明 shell 真的在构建 SplashScreenView（而不是贴一张截图）。
                            // 与 exit_anim_probe 对看，就能区分“有遮罩且有动画”与“只有截图”两种情况。
                            cseLog(
                                Log.INFO, TAG,
                                "event=splash_built_probe id=drawer_make_content_view " +
                                    "pkg=$currentPackageName"
                            )

                            // 类型改写和 F 段一样属于「窗口类型决策」，必须
                            //   走严格空兜底。只收紧了 F/J 段，这里仍是
                            //   fnGate() 默认兜底（拿不到包名 → 一律接管），跨应用
                            //   跳转时照样把 suggestType 改成 TYPE_SPLASH_SCREEN，
                            //   系统因此构建出原生纯色 splash 内容视图 —— 这正是
                            //   「图标没了，但 splashscreen 背景还在」的第二个入口。
                            // 名单排除时的「原生背景抑制」统一放到 C/D/I 层做
                            //   （那里有 builder 的可靠 mActivityInfo 包名）。
                            //   A 层拿不到本轮包名时绝不能用 splashResolvedPkg
                            //   回退去压类型 —— 那是上一轮来源应用的身份，会把
                            //   「从黑名单应用跳到允许接管的应用」误伤成无遮罩。
                            val idx = args.indexOfFirst { it is Int }
                            // 只有总开关打开、且本轮身份明确允许时才强制改写窗口类型
                            if (fnGate(strictEmpty = true) && idx >= 0) {
                                val original = args[idx] as Int
                                args[idx] = TYPE_SPLASH_SCREEN
                                if (original != TYPE_SPLASH_SCREEN) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=hook_hit id=drawer_make_content_view " +
                                            "original=$original argIndex=$idx " +
                                            "decision=force_enable_splash_screen -> $TYPE_SPLASH_SCREEN"
                                    )
                                }
                                return@intercept chain.proceed(args)
                            }
                            chain.proceed()
                        }
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=drawer_make_content_view " +
                    "target=SplashscreenContentDrawer#makeSplashScreenContentView " +
                    "strategy=first_int_arg count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("drawer_make_content_view", t)
        }
    }

    // ================================ B. 属性层：getWindowAttrsIfPresent = false

    
    private fun installResetWindowAttrsHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_OPLUS_MANAGER)
            val methods = cls.declaredMethods.filter {
                it.name == "getWindowAttrsIfPresent" && it.returnType == Boolean::class.javaPrimitiveType
            }
            if (methods.isEmpty()) throw NoSuchMethodException("$CLS_OPLUS_MANAGER#getWindowAttrsIfPresent")

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("oplus_window_attrs_if_present")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        // B 阶段早于锚点执行 —— 在这里也做一次包名提取，
                        // 避免 fnGate() 读到上一轮 splash 的 currentPackageName。
                        extractCurrentPackageName(chain.args.toTypedArray())
                        val raw = chain.proceed() as? Boolean ?: false
                        if (fnGate() && raw) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=hook_hit id=oplus_window_attrs_if_present original=true " +
                                    "decision=force_reparse_native_attrs -> false"
                            )
                            false
                        } else {
                            raw
                        }
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=oplus_window_attrs_if_present " +
                    "target=OplusShellStartingWindowManager#getWindowAttrsIfPresent count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("oplus_window_attrs_if_present", t)
        }
    }

    // ============================= C. 定型层：build() 前的字段三重清理

    
    private fun installCleanBuilderFieldsHook(cl: ClassLoader) {
        try {
            val cls = loadSplashViewBuilderClass(cl)
            val methods = cls.declaredMethods.filter { it.name == "build" && it.parameterCount == 0 }
            if (methods.isEmpty()) throw NoSuchMethodException("${cls.name}#build()")

            val fSuggest = cls.declaredFields.firstOrNull { it.name == "mSuggestType" }
                ?.apply { isAccessible = true }
            val fOverlay = cls.declaredFields.firstOrNull { it.name == "mOverlayDrawable" }
                ?.apply { isAccessible = true }
            val fContext = cls.declaredFields.firstOrNull { it.name == "mContext" }
                ?.apply { isAccessible = true }
            //   （真实 smali 第 1423 行 setWindowBGColor 就是写这个字段，
            //     fillViewWithIcon 第 289 行读它 → setBackgroundColor）
            val fThemeColor = cls.declaredFields.firstOrNull { it.name == "mThemeColor" }
                ?.apply { isAccessible = true }
            //   返回 true，从而 getIconExt 走 getIconResource（应用自身 icon）而非
            //   loadIcon（默认 icon），实现"已适配 splashscreen API 但用自定义图片
            //   的应用也替换成应用图标"。
            val fForceBigIcon = cls.declaredFields.firstOrNull { it.name == "mForceBigIcon" }
                ?.apply { isAccessible = true }
            //   让 needKeepStyleWithLauncherIcon 满足 `!preview && forceBigIcon` 条件。
            val fSupportPreview = cls.declaredFields.firstOrNull { it.name == "mIsSupportSplashScreenPreview" }
                ?.apply { isAccessible = true }

            if (fSuggest == null) {
                log(Log.WARN, TAG, "event=install_hook result=partial code=CSE-FLD-001 id=builder_build reason=mSuggestType_not_found")
            }
            if (fOverlay == null) {
                log(Log.WARN, TAG, "event=install_hook result=partial code=CSE-FLD-001 id=builder_build reason=mOverlayDrawable_not_found")
            }
            if (fContext == null) {
                log(Log.WARN, TAG, "event=install_hook result=partial code=CSE-FLD-001 id=builder_build reason=mContext_not_found")
            }
            if (fThemeColor == null) {
                log(Log.WARN, TAG, "event=install_hook result=partial code=CSE-FLD-001 id=builder_build reason=mThemeColor_not_found")
            }
            if (fForceBigIcon == null) {
                log(Log.WARN, TAG, "event=install_hook result=partial code=CSE-FLD-001 id=builder_build reason=mForceBigIcon_not_found")
            }
            if (fSupportPreview == null) {
                log(Log.WARN, TAG, "event=install_hook result=partial code=CSE-FLD-001 id=builder_build reason=mIsSupportSplashScreenPreview_not_found")
            }

            // 抽屉类（this$0 的声明类）上的 getWindowAttrs(Context, attrs) 方法，供重新解析用。
            // 优先静态方法（AOSP 里是 SplashscreenContentDrawer#getWindowAttrs 静态方法），
            // 找不到再回退到实例方法（部分 ROM 实现为实例方法）。
            val drawerGetWindowAttrs: Pair<Method?, Boolean>? =
                cls.declaredFields.firstOrNull { it.name == "this\$0" }?.let { f ->
                    val drawerCls = f.type
                    val statics = drawerCls.declaredMethods.firstOrNull { m ->
                        m.name == "getWindowAttrs" && m.parameterCount == 2 &&
                            java.lang.reflect.Modifier.isStatic(m.modifiers)
                    }?.apply { isAccessible = true }
                    if (statics != null) {
                        statics to true
                    } else {
                        val instanceM = drawerCls.declaredMethods.firstOrNull { m ->
                            m.name == "getWindowAttrs" && m.parameterCount == 2
                        }?.apply { isAccessible = true }
                        if (instanceM != null) instanceM to false else null
                    }
                }
            val drawerGetWindowAttrsMethod = drawerGetWindowAttrs?.first
            val drawerGetWindowAttrsStatic = drawerGetWindowAttrs?.second ?: false

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("builder_build")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val self = chain.thisObject

                        // **无条件**同步本轮包名 + 按真实包名重判作用域。
                        //
                        // 根因（C17 用户日志实证）：StartingWindowInfo.targetActivityInfo
                        // 是框架 @hide 字段，被 hidden API 黑名单过滤（模块 classloader
                        // 非豁免：getDeclaredFields 不返回、getDeclaredField 抛
                        // NoSuchFieldException），extractCurrentPackageName 的
                        // StartingWindowInfo 路径 100% 失败（no_pkg 356 / ok 0）→
                        // currentPackageName 永空 → fnGate() 的 `pkg.isEmpty() →
                        // 一律接管` 兜底让白/黑名单彻底失效（用户观感：
                        // 「作用域不生效 / 时好时坏，要重开模块刷新状态」）。
                        //
                        // 唯一可靠来源是 builder 自带的 mActivityInfo（SystemUI
                        // 自有类字段，不受 hidden API 限制；C17 dex 实证存在）。
                        // 这次同步不能藏在 `CHANGE_BG_COLOR_TYPE != BG_TYPE_NONE`
                        // 门控后 —— 用户关闭背景色功能（bg_type=0）时同步 0 次
                        // （C17 场次 pkg_sync=0），而 C16 场次 bg_type=2 时
                        // pkg_sync=85、作用域正常。
                        //
                        // builder_build 是强制原生 splash 的必经路径、每轮必触发；
                        // 在此与背景色功能解耦：同步包名 → 刷新名单 → 重判
                        // FORCE_NATIVE → 绑线程身份。之后本钩子的 fnGate() 以及
                        // 后续 D/E/E2b/E3 各层读到的全部是本轮正确决策。
                        runCatching {
                            activityInfoOfBuilder(self)?.packageName?.let { pkg ->
                                if (pkg.isNotBlank()) {
                                    if (pkg != currentPackageName) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=pkg_sync id=builder_build from=$currentPackageName to=$pkg"
                                        )
                                        currentPackageName = pkg
                                    }
                                    // 无论包名是否变化都刷新身份 + 重判作用域：
                                    // 上一轮留在执行器线程上的身份可能属于另一个
                                    // 应用（unbindSplashIdentity 只覆盖 A 层入口，
                                    // 简单启动画面路径不走 A 层），不重判就会延续
                                    // 错误的 FORCE_NATIVE。名单实时读 + 按本轮
                                    // 真实包名判定，并绑线程身份防多窗口串味。
                                    refreshScopeConfigNow()
                                    bindSplashIdentity(pkg)
                                    val allow = splashScopeAllows(pkg)
                                    if (FORCE_NATIVE != allow) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=splash_scope package=$pkg mode=$SCOPE_MODE " +
                                                "allow=$allow via=builder_build"
                                        )
                                    }
                                    FORCE_NATIVE = allow
                                }
                            }
                        }.onFailure {
                            log(Log.WARN, TAG, "event=hook_error id=builder_build decision=pkg_sync", it)
                        }

                        // 总开关关闭 / 作用域外 → 不做任何"强制原生"动作，直接放行。
                        // 额外判一次 splashScopeExcluded()，防止本轮身份串台时
                        // fnGate() 走「一律接管」兜底把自定义内容插进排除应用窗口；
                        // suppressNativeSplashBackground 现在只打限流诊断日志，不改 View。
                        if (!fnGate() || splashScopeExcluded()) {
                            val built = chain.proceed()
                            suppressNativeSplashBackground(built, "builder_build")
                            return@intercept built
                        }

                        // --- mSuggestType -> 1 ---
                        if (fSuggest != null) {
                            runCatching {
                                val cur = fSuggest.get(self)
                                if (cur != TYPE_SPLASH_SCREEN) {
                                    cseLog(Log.INFO, TAG, "event=hook_hit id=builder_build field=mSuggestType original=$cur decision=force_native -> $TYPE_SPLASH_SCREEN")
                                    fSuggest.set(self, TYPE_SPLASH_SCREEN)
                                }
                            }.onFailure { log(Log.WARN, TAG, "event=hook_error id=builder_build field=mSuggestType", it) }
                        }

                        // --- mOverlayDrawable -> null ---
                        if (DISABLE_PREVIEW && fOverlay != null) {
                            runCatching {
                                val cur = fOverlay.get(self)
                                if (cur != null) {
                                    cseLog(Log.INFO, TAG, "event=hook_hit id=builder_build field=mOverlayDrawable original=${cur.javaClass.simpleName} decision=clear -> null")
                                    fOverlay.set(self, null)
                                }
                            }.onFailure { log(Log.WARN, TAG, "event=hook_error id=builder_build field=mOverlayDrawable", it) }
                        }

                        // --- 原生大图标路径：mForceBigIcon -> true ---
                        //   这个字段**只归「忽略应用 SplashScreen 动画」(DISABLE_PREVIEW)**。
                        //   「替换图标获取方式」(REPLACE_ICON) 只改图标来源（包服务取图），
                        //   不触碰动画/大图标字段 —— 两个开关的 hook 链路彻底拆开：
                        //     · DISABLE_PREVIEW 开 → 清动画图标 + forceBigIcon → 回落大图标动画；
                        //     · REPLACE_ICON 开 → 仅在无自带动画时把图标换成包服务图标；
                        //   两者叠加时各管各的，互不短路。
                        if (DISABLE_PREVIEW && fForceBigIcon != null) {
                            runCatching {
                                val cur = fForceBigIcon.get(self)
                                if (cur != true) {
                                    fForceBigIcon.set(self, true)
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=hook_hit id=builder_build field=mForceBigIcon " +
                                            "original=$cur decision=force_big_icon -> true " +
                                            "ignore_splash_anim=$DISABLE_PREVIEW " +
                                            "replace_icon=$REPLACE_ICON v=${CSE_VERSION}"
                                    )
                                }
                            }.onFailure { log(Log.WARN, TAG, "event=hook_error id=builder_build field=mForceBigIcon", it) }
                        }

                        // --- 截图覆盖：mIsSupportSplashScreenPreview -> false ---
                        //     （配合 mForceBigIcon=true，触发 needKeepStyleWithLauncherIcon）
                        if (DISABLE_PREVIEW && fSupportPreview != null) {
                            runCatching {
                                val cur = fSupportPreview.get(self)
                                if (cur != false) {
                                    fSupportPreview.set(self, false)
                                    cseLog(Log.INFO, TAG, "event=hook_hit id=builder_build field=mIsSupportSplashScreenPreview original=$cur decision=force_no_preview -> false")
                                }
                            }.onFailure { log(Log.WARN, TAG, "event=hook_error id=builder_build field=mIsSupportSplashScreenPreview", it) }
                        }

                        // --- 重新解析 mTmpAttrs：修复"背景透明" ---
                        //   再清空 mSplashScreenIcon，逼出原生大图标路径。
                        var drawer: Any? = null
                        var attrs: Any? = null
                        runCatching {
                            drawer = cls.getDeclaredField("this$0")
                                .apply { isAccessible = true }
                                .get(self)
                            if (drawer != null) {
                                attrs = drawer.javaClass.getDeclaredField("mTmpAttrs")
                                    .apply { isAccessible = true }
                                    .get(drawer)
                            }
                        }.onFailure {
                            log(Log.WARN, TAG, "event=hook_error id=builder_build field=mTmpAttrs", it)
                        }
                        // --- 背景色替换：直接写 mThemeColor（兜底，覆盖所有场景） ---
                        //   fillViewWithIcon() 在 build() 末尾读 mThemeColor → setBackgroundColor，
                        //   而 mThemeColor 是由 makeSplashScreenContentView 里的
                        //   setWindowBGColor(v7) 提前写好的。我们在这里直接覆盖它，
                        //   就能保证无论 getThemeBackgroundColor 是否覆盖过 v7，
                        //   最终背景色都是用户要的颜色。
                        if (fThemeColor != null && CHANGE_BG_COLOR_TYPE != BG_TYPE_NONE) {
                            runCatching {
                                val ctx = fContext?.get(self) as? android.content.Context
                                //
                                //   与 setWindowBGColor 落点同样的处理：先用 builder 自带的
                                //   ActivityInfo 校正包名，再拿本轮确定的图标。
                                //   简单启动画面路径（makeSimpleSplashScreenContentView）里
                                //   mTmpAttrs 刚被 reset，splashIconOf 必为 null，
                                //   过去的 fallback currentIconDrawable 是**上一轮的残留**。
                                val ai = activityInfoOfBuilder(self)
                                ai?.packageName?.let { pkg ->
                                    if (pkg.isNotBlank() && pkg != currentPackageName) {
                                        currentPackageName = pkg
                                    }
                                }
                                val src = splashIconOf(attrs)
                                    ?: ai?.let { appIconFromActivityInfo(ctx ?: hostAppContext(), it) }
                                    ?: appIconByPackage(ctx ?: hostAppContext())
                                getBackgroundColor(cl, ctx ?: hostAppContext(), src)?.let { color ->
                                    val old = fThemeColor.get(self)
                                    if (old != color) {
                                        fThemeColor.set(self, color)
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=hook_hit id=builder_build field=mThemeColor " +
                                                "original=$old decision=replace_bg -> $color"
                                        )
                                    }
                                }
                            }.onFailure {
                                log(Log.WARN, TAG, "event=hook_error id=builder_build field=mThemeColor", it)
                            }
                        }


                        if (drawer != null && attrs != null && drawerGetWindowAttrsMethod != null && fContext != null) {
                            runCatching {
                                val context = fContext.get(self)
                                if (drawerGetWindowAttrsStatic) {
                                    drawerGetWindowAttrsMethod.invoke(null, context, attrs)
                                } else {
                                    drawerGetWindowAttrsMethod.invoke(drawer, context, attrs)
                                }
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=hook_hit id=builder_build decision=reparse_window_attrs -> mTmpAttrs"
                                )
                            }.onFailure {
                                log(Log.WARN, TAG, "event=hook_error id=builder_build decision=reparse_window_attrs", it)
                            }
                        }

                        // --- 清空 mTmpAttrs.mSplashScreenIcon ---
                        //   也强制替换成应用图标。虽然 mSuggestType 已强制为 1（build() 不会进
                        //   3/4 的 XML 图标分支），但清空 mSplashScreenIcon 能兜底：
                        //   万一某 ROM 版本在 mSuggestType==1 时仍读取 mSplashScreenIcon，
                        //   这里也保证它走 HighResIconProvider.getIcon() 拿应用图标。
                        //   （取色不依赖 mSplashScreenIcon。）
                        if (DISABLE_PREVIEW) runCatching {
                            val fSplashIcon = attrs?.javaClass?.getDeclaredField("mSplashScreenIcon")
                                ?.apply { isAccessible = true }
                            val cur = if (fSplashIcon != null && attrs != null)
                                fSplashIcon.get(attrs) else null
                            if (cur != null) {
                                fSplashIcon!!.set(attrs, null)
                            }
                            // 无论是否命中都记录，便于确认「忽略动画」链路。
                            cseLog(
                                Log.INFO, TAG,
                                "event=ignore_splash_anim id=builder_build " +
                                    "attrs=${attrs != null} field=${fSplashIcon != null} " +
                                    "hadAnim=${cur != null} cleared=${if (cur != null) "yes" else "no"} v=${CSE_VERSION}"
                            )
                        }.onFailure {
                            log(Log.WARN, TAG, "event=hook_error id=builder_build field=mSplashScreenIcon", it)
                        }

                        // --- 清空 mTmpAttrs.mBrandingImage（"移除底部图片"打开时） ---
                        //   否则会 setBrandingDrawable(...) 把品牌图贴在底部（smali 第 340-391 行）。
                        if (REMOVE_BRANDING_IMAGE) {
                            runCatching {
                                val fBranding = attrs?.javaClass?.getDeclaredField("mBrandingImage")
                                    ?.apply { isAccessible = true }
                                if (fBranding != null && attrs != null) {
                                    val cur = fBranding.get(attrs)
                                    if (cur != null) {
                                        fBranding.set(attrs, null)
                                        cseLog(Log.INFO, TAG, "event=hook_hit id=builder_build field=mBrandingImage decision=clear -> null")
                                    }
                                }
                            }.onFailure {
                                log(Log.WARN, TAG, "event=hook_error id=builder_build field=mBrandingImage", it)
                            }
                        }

                        val built = chain.proceed()
                        suppressNativeSplashBackground(built, "builder_build")
                        built
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=builder_build " +
                    "target=SplashViewBuilder#build count=${methods.size} reparseAttrs=${drawerGetWindowAttrsMethod != null}"
            )
        } catch (t: Throwable) {
            logHookFailure("builder_build", t)
        }
    }

    // ===================== D. 兜底层：setContentViewBackground 阻断

    /**
     * OplusShellStartingWindowManager#setContentViewBackground(SplashScreenView, Drawable)
     *
     * 该方法内部只是把 lambda$setContentViewBackground$0（唯一语句 SplashScreenView.setBackground）
     * 投递到 RemoteCallExecutor 执行。阻断它，则 XML 图永远不会被 setBackground() 贴上去。
     *
     * 参考项目同样是 before + result = null。
     */
    private fun installBlockContentBackgroundHook(cl: ClassLoader) {
        //
        //   参照仓库 ColorOSHookHandler 是**无条件**拦截 setContentViewBackground
        //   （result = null，没有 DISABLE_PREVIEW 之类的门控）。
        //   原因：只要 FORCE_NATIVE 强制走原生 AOSP SplashScreen 路径，
        //   XML 预览图就**永远不该**被 setBackground() 贴上去——因为
        //   build() 里已经通过 fillViewWithIcon → setBackgroundColor(mThemeColor)
        //   把背景色写好了，setContentViewBackground 再 setBackground(drawable)
        //   会**整体替换**掉这个纯色背景。而部分应用的 XML preview bitmap
        //   是透明的，于是"关闭截图覆盖"（DISABLE_PREVIEW=false，不拦截）
        //   时这些应用的遮罩背景就变成了透明。
        //
        //   因此：只要 FORCE_NATIVE，就无条件拦截（对齐参照仓库）。
        try {
            val cls = cl.loadClass(CLS_OPLUS_MANAGER)
            val methods = cls.declaredMethods.filter {
                it.name == "setContentViewBackground" && it.returnType == Void.TYPE
            }
            if (methods.isEmpty()) throw NoSuchMethodException("$CLS_OPLUS_MANAGER#setContentViewBackground")

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("oplus_set_content_bg")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        if (fnGate()) {
                            cseLog(Log.INFO, TAG, "event=hook_hit id=oplus_set_content_bg decision=block_xml_overlay")
                            null
                        } else {
                            // 作用域外回落系统行为 —— 原生 XML 预览背景
                            // 交给系统自己设置，不拦成 null（否则原生 splash
                            // 缺了背景，看起来就像「没有启动窗口」）。
                            chain.proceed()
                        }
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=oplus_set_content_bg " +
                    "target=OplusShellStartingWindowManager#setContentViewBackground count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("oplus_set_content_bg", t)
        }
    }

    // ============ J6. 骗过 OPlus「应用界面截图快照」白名单 ============
    //
    // 现象（用户 反馈 + LSPosed_20261112_232633 日志实证）：
    //   时钟 com.coloros.alarmclock 冷启动显示的是**应用内界面的截图快照**，
    //   不是色块、也不是标准 SplashScreen；拨号 com.android.contacts 等同理
    //   （用户：「其它部分系统应用也有这种情况」）。
    //
    // 根因在 system_server，不是 SystemUI：
    //   StartingSurfacePreview{Controller|Policy}#checkSupportSurfacePreview
    //   把「系统应用」写进 mAppInfoMap 白名单，并把应用界面缓存为 .webp：
    //     StartingSurfacePreviewPolicy: checkSupportSurfacePreview,
    //         token=com.coloros.alarmclock/... enableSurfacePreview=true
    //     StartingSurfacePreviewPolicy: already has captured file,
    //         name=com.coloros.alarmclock_..._MAIN_48.webp
    //   随后 ActivityRecord#addStartingWindow（services.jar classes4.dex:1727）：
    //     if (mActivityRecordExt.attachExStartingSurface(...)
    //             || mActivityRecordExt.interceptScheduleAddSplashScreen()) {
    //         return false;                       // ← 日志命中这一行
    //     }
    //     mStartingData = new SplashScreenStartingData(...);
    //     scheduleAddStartingWindow();
    //   白名单命中 → 短路 return false → **标准 SplashScreen 从未创建**，
    //   于是 SystemUI 侧 A~I 全部 splash hook 链根本没有运行机会。日志里
    //   OplusStartingWindowExtendedInfo{mForceSolidColorSplash=false,
    //   mIsSystemApp=false} 也反证 那条纯色降级链完全没参与。
    //   另外 interceptScheduleAddSplashScreen 的 Slog 会被打印，说明
    //   `attachExStartingSurface(...)` 这一项返回了 false（|| 未短路），
    //   所以只需要断开第二项即可让标准 splash 恢复，无需触碰第一项。
    //
    // 做法（默认常开、无开关、无名单、无 UI 入口）：
    //   ① 白名单写入点 checkSupportSurfacePreview(..)V → no-op，从源头不让
    //      系统应用进白名单（不调 chain.proceed()，返回 null 替换 void 方法体，
    //      写法与 D 段 oplus_set_content_bg 一致）；
    //   ② 所有白名单读判定 boolean → false：isInSurfacePreviewMap /
    //      supportSurfacePreview / supportSurfacePreviewStrict /
    //      interceptScheduleAddSplashScreen；
    //   ③ 类名稳定的转发点 ActivityRecordExtImpl#
    //      interceptScheduleAddSplashScreen()Z → false 兜底：即使两个
    //      Controller/Policy 类名在别的 ROM 上都对不上，addStartingWindow
    //      也一定往下走到 SplashScreenStartingData。
    //   两个类名都尝试挂载；签名按「方法名 + 返回类型 + 参数个数」模糊匹配，
    //   避免不同 ROM 上参数类型微调导致 NoSuchMethod 静默失效。
    //
    // ★ 隔离（踩过的坑，别改）：
    //   - 只改 boolean / no-op void，**不产生任何 int 窗口类型**，不碰
    //     getStartingWindowType / getReviseStartingWindowType / F 段改写、
    //     fnGate() / FORCE_NATIVE / splashScopeAllows() —— 与「热启动也适用
    //     启动遮罩」零冲突，也不会重现两套常量语义反转导致的空快照崩溃。
    //   - 不读任何配置、不查名单、不新增任何开关 / 设置项 / UI 入口
    //     （用户明确要求），作用域内外一视同仁；作用域外仍由 透传逻辑
    //     回落系统行为。
    //   - 与 「强制显示遮罩」（J5 / 名单 / 三个配置键）完全独立，
    //     本 hook 不引用也不修改那套逻辑的任何一行。
    //   - system_server 侧 hook：必须挂 onSystemServerStarting（onPackageReady
    //     兜底分支带 `&& !hotStartInstalled` 守卫，见 /教训）；
    //     日志里 system_server 仍是 build=494 而 SystemUI 已是 495，
    //     说明只重启 SystemUI 不会重载 system_server 的模块。
    //
    // 生效方式：装 APK 后**重启手机**。
    private fun installSurfacePreviewWhitelistSpoofHook(cl: ClassLoader) {
        // ① 转发点：ActivityRecordExtImpl#interceptScheduleAddSplashScreen()Z
        //    这是 ActivityRecord#addStartingWindow 直接调用的方法，类名稳定，
        //    即使下面的白名单控制器都加载失败，也能让标准 splash 恢复。
        try {
            val cls = cl.loadClass(CLS_ACTIVITY_RECORD_EXT_IMPL)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "interceptScheduleAddSplashScreen" &&
                    m.returnType == java.lang.Boolean.TYPE &&
                    m.parameterCount == 0
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException(
                    "$CLS_ACTIVITY_RECORD_EXT_IMPL#interceptScheduleAddSplashScreen()Z"
                )
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("surface_preview_whitelist_spoof_forward")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { false }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=surface_preview_whitelist_spoof_forward " +
                    "target=ActivityRecordExtImpl#interceptScheduleAddSplashScreen " +
                    "count=${methods.size} mode=always_on v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("surface_preview_whitelist_spoof_forward", t)
        }

        // ② 白名单控制器：两个候选类名都尝试（ROM 版本差异）
        val candidates = listOf(
            CLS_STARTING_SURFACE_PREVIEW_CONTROLLER,
            CLS_STARTING_SURFACE_PREVIEW_POLICY
        )
        var matchedClass = 0
        candidates.forEach { clsName ->
            val cls = runCatching { cl.loadClass(clsName) }.getOrNull() ?: return@forEach
            matchedClass++

            // 写入点：checkSupportSurfacePreview(ActivityInfo, Intent)V → no-op
            val writeMethods = cls.declaredMethods.filter { m ->
                m.name == "checkSupportSurfacePreview" &&
                    m.returnType == Void.TYPE &&
                    m.parameterCount == 2
            }
            writeMethods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("surface_preview_whitelist_spoof_write")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { null }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=${if (writeMethods.isEmpty()) "skip" else "ok"} " +
                    "id=surface_preview_whitelist_spoof_write " +
                    "target=$clsName#checkSupportSurfacePreview " +
                    "count=${writeMethods.size} mode=always_on v=${CSE_VERSION}"
            )

            // 读判定点：全部 boolean → false（骗过白名单）
            val booleanTargets = listOf(
                Triple("isInSurfacePreviewMap", 1, "map"),
                Triple("supportSurfacePreview", 2, "support"),
                Triple("supportSurfacePreviewStrict", 1, "strict"),
                Triple("interceptScheduleAddSplashScreen", 1, "intercept")
            )
            booleanTargets.forEach { (name, argc, suffix) ->
                val methods = cls.declaredMethods.filter { m ->
                    m.name == name &&
                        m.returnType == java.lang.Boolean.TYPE &&
                        m.parameterCount == argc
                }
                methods.forEach { m ->
                    m.isAccessible = true
                    hook(m)
                        .setId("surface_preview_whitelist_spoof_$suffix")
                        .setPriority(XposedInterface.PRIORITY_DEFAULT)
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { false }
                }
                cseLog(
                    Log.INFO, TAG,
                    "event=install_hook result=${if (methods.isEmpty()) "skip" else "ok"} " +
                        "id=surface_preview_whitelist_spoof_$suffix " +
                        "target=$clsName#$name argc=$argc count=${methods.size} " +
                        "mode=always_on v=${CSE_VERSION}"
                )
            }
        }
        if (matchedClass == 0) {
            cseLog(
                Log.WARN, TAG,
                "event=install_hook result=skip id=surface_preview_whitelist_spoof " +
                    "reason=class_not_found candidates=${candidates.size} v=${CSE_VERSION}"
            )
        }
    }

    // ============================================== E. 动画层：恢复 ripple

    
    private fun installRestoreRippleHooks(cl: ClassLoader) {
        // ---- 1) SplashScreenExitAnimationUtils#startAnimations 第 0 参强制 0 ----
        try {
            val cls = cl.loadClass(CLS_EXIT_ANIM_UTILS)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "startAnimations" &&
                    m.parameterCount >= 2 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_EXIT_ANIM_UTILS#startAnimations(int, ...)")
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("exit_anim_utils")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val args = chain.args.toTypedArray()
                        val original = args.getOrNull(0)
                        // 退出动画属于「接管才介入」的开关，必须与 A/F/J 段对齐——
                        //   严格空兜底（黑名单下拿不到包名 → 不接管）+ 作用域排除短路。
                        //   旧代码用默认 fnGate()（空包名 → 一律接管），退出动画阶段身份
                        //   已解绑，导致主作用域黑名单应用也被强制成系统默认 ripple。
                        val gate = fnGate(strictEmpty = true)
                        val excluded = splashScopeExcluded()
                        val pkg = currentPkgForGate().ifEmpty { splashResolvedPkg }
                            .ifEmpty { "<empty>" }
                        // 探针：退出动画入口是否被调用、传进来的类型、门控与作用域判定。
                        cseLog(
                            Log.INFO, TAG,
                            "event=exit_anim_probe id=exit_anim_utils args=${args.size} " +
                                "type=$original arg1=${args.getOrNull(1)?.javaClass?.simpleName} " +
                                "gate=$gate excluded=$excluded pkg=$pkg mode=$SCOPE_MODE"
                        )
                        if (gate && !excluded && original is Int && original != EXIT_ANIM_RIPPLE) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=hook_hit id=exit_anim_utils original=$original " +
                                    "decision=force_ripple -> $EXIT_ANIM_RIPPLE " +
                                    "pkg=$pkg mode=$SCOPE_MODE"
                            )
                            args[0] = EXIT_ANIM_RIPPLE
                            return@intercept chain.proceed(args)
                        }
                        chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=exit_anim_utils " +
                    "target=SplashScreenExitAnimationUtils#startAnimations count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("exit_anim_utils", t)
        }

        // ---- 2) SplashScreenExitAnimation#<init> 后写回 mAnimationType = 0 ----
        try {
            val cls = cl.loadClass(CLS_EXIT_ANIM)
            val ctor: Executable = cls.declaredConstructors.maxByOrNull { it.parameterCount }
                ?: throw NoSuchMethodException("$CLS_EXIT_ANIM has no constructor")

            val field: Field? = runCatching {
                cls.getDeclaredField("mAnimationType").apply { isAccessible = true }
            }.getOrNull()
            if (field == null) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-FLD-001 id=exit_anim_ctor reason=mAnimationType_not_found")
            }

            ctor.isAccessible = true
            hook(ctor)
                .setId("exit_anim_ctor")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    chain.proceed()
                    refreshConfigSilently()
                    // 与 exit_anim_utils 同口径——严格空兜底 + 作用域排除短路，
                    //   作用域外 / 身份丢失的名单应用不被写回 mAnimationType=0。
                    if (fnGate(strictEmpty = true) && !splashScopeExcluded() && field != null) {
                        runCatching {
                            val current = field.get(chain.thisObject)
                            if (current != EXIT_ANIM_RIPPLE) {
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=hook_hit id=exit_anim_ctor original=$current " +
                                        "decision=force_ripple -> $EXIT_ANIM_RIPPLE " +
                                        "pkg=${currentPkgForGate().ifEmpty { splashResolvedPkg }} mode=$SCOPE_MODE"
                                )
                                field.set(chain.thisObject, EXIT_ANIM_RIPPLE)
                            }
                        }.onFailure {
                            log(Log.WARN, TAG, "event=hook_error id=exit_anim_ctor fallback=true reason=field_write_failed", it)
                        }
                    }
                    null
                }
            cseLog(Log.INFO, TAG, "event=install_hook result=ok id=exit_anim_ctor target=SplashScreenExitAnimation#<init>")
        } catch (t: Throwable) {
            logHookFailure("exit_anim_ctor", t)
        }
    }

    // ================== F. 补充：窗口类型改写（兜住截图/legacy 的其它入口）

    /**
     * 这些都是 wmshell 内部的类，和 A/B/C/D/E 一样位于 SystemUI 进程。
     */
    private fun installLegacyTypeRewriteHooks(cl: ClassLoader) {
        hookIntReturning(
            cl, CLS_PHONE_TYPE_ALGORITHM, "getSuggestedWindowType",
            id = "phone_suggest_type",
            label = "PhoneStartingWindowTypeAlgorithm#getSuggestedWindowType"
        ) { original ->
            if (original == TYPE_SNAPSHOT || original == TYPE_LEGACY_SPLASH_SCREEN) TYPE_SPLASH_SCREEN else original
        }

        hookIntReturning(
            cl, CLS_OPLUS_MANAGER, "getReviseStartingWindowType",
            id = "oplus_revise_type",
            label = "OplusShellStartingWindowManager#getReviseStartingWindowType"
        ) { original ->
            when {
                original == TYPE_LEGACY_SPLASH_SCREEN -> TYPE_SPLASH_SCREEN
                // 热启动：系统/ColorOS 给的是“截图”类型时改成真正的 SplashScreen，
                // 让它走完整的 splash 流程（开关打开时才改）。
                original == TYPE_SNAPSHOT && ENABLE_HOT_START_SPLASH -> TYPE_SPLASH_SCREEN
                else -> original
            }
        }

        hookIntReturning(
            cl, CLS_OPLUS_MANAGER, "adjustSuggestedWindowType",
            id = "oplus_adjust_type",
            label = "OplusShellStartingWindowManager#adjustSuggestedWindowType"
        ) { original ->
            when {
                original == TYPE_LEGACY_SPLASH_SCREEN -> TYPE_SPLASH_SCREEN
                // 同上：热启动时的"截图"换成 SplashScreen。
                original == TYPE_SNAPSHOT && ENABLE_HOT_START_SPLASH -> TYPE_SPLASH_SCREEN
                else -> original
            }
        }
    }

    /**
     * wmshell 侧「null TaskSnapshot」兜底 —— 崩溃链最后一环。
     *
     * 国际版 ColorOS 17（OnePlus CPH2653 / PJZ110，SystemUI 17.99.02）的
     * `TaskSnapshotWindow.create` 在快照为空时不判空，直接
     * `snapshot.isBufferValid()` → NPE → wmshell.splashscreen 线程崩溃 →
     * SystemUI 进程死亡。两名用户日志的堆栈完全相同（同一 retraceme 哈希）。
     *
     * 主修复已在 [hookIntReturning] 里保证模块绝不伪造 SNAPSHOT 类型；这里再
     * 加一道**纵深防御**：即便系统自己（或其它模块）在冷启动新 task / 应用锁
     * 密码页这类「没有快照」的场景走进 SNAPSHOT 分支，也在这里提前拦下，
     * 不让 null 快照流进 create()。
     *
     * 为什么返回 null 是安全的：`TaskSnapshotWindow.create` 的 AOSP 契约本就
     * 允许返回 null（快照无效时），调用方 `SnapshotWindowCreator#makeTask-
     * SnapshotWindow` 对该返回值有判空，返回 null 等价于「本次不加启动窗口」。
     * 只在明确检测到 null 快照时介入；其余情况一律 `chain.proceed()`，
     * 正常热启动的快照窗口行为零改动、零日志开销。
     */
    private fun installTaskSnapshotNullGuard(cl: ClassLoader) {
        cseLog(Log.INFO, TAG, "event=install_stage_enter id=task_snapshot_null_guard v=${CSE_VERSION}")
        try {
            val cls = cl.loadClass("com.android.wm.shell.startingsurface.TaskSnapshotWindow")
            // 只 hook 名字为 create、且参数里带「快照相关类型」的重载。
            // 用 endsWith 而非全限定名精确比对：framework 类不会被混淆，但不同 ROM
            // 可能传子类 / 包装类，精确匹配会把守卫整个跳过（真机只会看到 result=skip）。
            fun isSnapParam(p: Class<*>) = p.name.endsWith("TaskSnapshot")
            fun isInfoParam(p: Class<*>) = p.name.endsWith("StartingWindowInfo")
            val methods = cls.declaredMethods.filter { m ->
                m.name == "create" &&
                    m.parameterTypes.any { isSnapParam(it) || isInfoParam(it) }
            }
            if (methods.isEmpty()) {
                cseLog(
                    Log.INFO, TAG,
                    "event=install_hook result=skip id=task_snapshot_null_guard " +
                        "reason=no_create_overloads v=${CSE_VERSION}"
                )
                return
            }
            methods.forEach { m ->
                m.isAccessible = true
                val snapIdx = m.parameterTypes.indices.filter { isSnapParam(m.parameterTypes[it]) }
                // 安装期就把 StartingWindowInfo 上的快照字段解析好并缓存，好处有二：
                //   1) 运行时只做一次 f.get()，没有逐次反射开销；
                //   2) 字段找不到时该索引直接跳过 —— 绝不因为「无法判断」而吞掉
                //      正常热启动的快照窗口。早期版本把「反射失败」也当成 null 快照，
                //      会在字段改名的 ROM 上误伤所有热启动，这里必须区分。
                val snapFields = m.parameterTypes.indices
                    .filter { isInfoParam(m.parameterTypes[it]) }
                    .mapNotNull { i ->
                        val f = runCatching {
                            var c: Class<*>? = m.parameterTypes[i]
                            var found: Field? = null
                            while (c != null && found == null) {
                                for (n in arrayOf(
                                    "taskSnapshot", "mTaskSnapshot", "snapshot",
                                    "mSnapshot", "taskSnap", "mTaskSnap"
                                )) {
                                    found = runCatching { c!!.getDeclaredField(n) }.getOrNull()
                                    if (found != null) break
                                }
                                c = c.superclass
                            }
                            found?.apply { isAccessible = true }
                        }.getOrNull()
                        if (f == null) null else i to f
                    }
                // 形态 2b：部分 ROM 的快照不是字段而是 getter（getTaskSnapshot /
                // getSnapshot / getTaskSnapshotIfExists）。字段探测不到时必须补 getter
                // 探测，否则快照挂在 getter 上、字段为 null，会被误判为「有快照」而放行 → NPE。
                val snapGetters = m.parameterTypes.indices
                    .filter { isInfoParam(m.parameterTypes[it]) }
                    .mapNotNull { i ->
                        val g = runCatching {
                            var c: Class<*>? = m.parameterTypes[i]
                            var found: Method? = null
                            while (c != null && found == null) {
                                for (n in arrayOf(
                                    "getTaskSnapshot", "getSnapshot", "getTaskSnapshotIfExists"
                                )) {
                                    found = runCatching { c!!.getDeclaredMethod(n) }.getOrNull()
                                    if (found != null) break
                                }
                                c = c.superclass
                            }
                            found?.apply { isAccessible = true }
                        }.getOrNull()
                        if (g == null) null else i to g
                    }
                hook(m)
                    .setId("task_snapshot_null_guard")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        var reason = ""
                        // 形态 1：TaskSnapshot 是 create() 的直接参数且为 null —— 最强信号，
                        // 与崩溃堆栈里的 snapshot.isBufferValid() 一一对应。
                        if (snapIdx.any { chain.args.getOrNull(it) == null }) {
                            reason = "null_snapshot_arg"
                        }
                        // 形态 2：快照挂在 StartingWindowInfo 上且为 null（字段或 getter）。
                        // 仅当字段 / getter 确实存在时才判定，探测不到一律放行。
                        if (reason.isEmpty()) {
                            for ((i, f) in snapFields) {
                                val info = chain.args.getOrNull(i) ?: continue
                                if (runCatching { f.get(info) }.getOrNull() == null) {
                                    reason = "null_info_snapshot"
                                    break
                                }
                            }
                        }
                        // 形态 2b：快照经 getter 取得且为 null（部分 ROM 的 TaskSnapshot
                        // 不在字段里、而在 getTaskSnapshot() 返回值里）。
                        if (reason.isEmpty()) {
                            for ((i, g) in snapGetters) {
                                val info = chain.args.getOrNull(i) ?: continue
                                if (runCatching { g.invoke(info) }.getOrNull() == null) {
                                    reason = "null_info_snapshot_getter"
                                    break
                                }
                            }
                        }
                        if (reason.isNotEmpty()) {
                            cseLog(
                                Log.WARN, TAG,
                                "event=task_snapshot_null_guard " +
                                    "decision=block_create reason=$reason v=${CSE_VERSION}"
                            )
                            null
                        } else {
                            chain.proceed()
                        }
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=task_snapshot_null_guard " +
                    "count=${methods.size} v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("task_snapshot_null_guard", t)
        }
    }

    // ======================= G. 图标栏：圆角 / 缩小 / 替换获取方式
    //
    //   导致「替换图标获取方式」「缩小图标」在 ColorOS 上全部失效。真正的生效点只有一个：
    //
    //     SplashscreenContentDrawer$HighResIconProvider#getIcon(ActivityInfo, int, int, ...)
    //     / com.android.launcher3.icons.IconProvider#getIcon
    //
    //   其**第一个参数就是 ActivityInfo**，包名/Activity 直接从 args[0] 拿，
    //   在 after 阶段对返回值 Drawable 做「替换获取方式 → 缩小 → 圆角」三连处理，
    //   再用 BitmapDrawable 回填 result。这一步与 ColorOS 的真实调用链完全吻合。

    
    private fun installIconHooks(cl: ClassLoader) {
        val appContext = hostAppContext()

        //   参照仓库 ColorOSHookHandler 只 hook 了这一个方法（getIconExt_OplusShellStartingWindowManager）。
        //
        //   HighResIconProvider#getIcon / IconProvider#getIcon 内部最终都会回调到 getIconExt，
        //   而 getIconExt 的 4 参重载内部又会调 6 参重载。若同时 hook 多个入口，
        //   同一张图标会被 processIconDrawable 反复 bitmap 化（圆角叠加、缩小叠加），
        //
        //   因此这里**只 hook getIconExt 一个入口**，并在内部用去重标记（ThreadLocal）
        //   阻止 4 参 → 6 参 的级联重复处理。
        installGetIconExtHook(cl, appContext)

        // ---- 「忽略应用 SplashScreen 动画」专属链路（只管动画回落） ----
        //   与「替换图标获取方式」的取图 hook 完全分离，见函数注释。
        installIgnoreSplashAnimHook(cl)

        // ---- 图标背景保护：强制 IconColor.mIsBgComplex = true ----
        //   防止系统对"背景简单"的自适应图标走无背景放大路径（图标巨大、背景被抹掉）。
        installIconColorComplexHook(cl)
        // ---- 源头清掉系统给 OPPO theme 图标垫的纯白底板 ----
        installIconBackgroundPlateHook(cl)

        // ---- 缩小图标 + 替换图标兜底：hook createIconDrawable 的 before ----
        //   改 mFinalIconSize 字段（÷1.5），并在 getIconExt 未命中时兜底替换图标、
        //   补算「是否需要缩小」（实测本 ROM 上 getIconExt 从不命中）。
        installCreateIconDrawableShrinkHook(cl, appContext)

        // ---- 缩小图标兜底：hook fillViewWithIcon 的 p1（createIconDrawable 未生效时补刀） ----
        installFillViewWithIconShrinkHook(cl)

        // ---- 阻止 SystemUI 对非自适应图标二次缩放（修复"强制不缩小"不生效） ----
        installBaseIconFactoryHooks(cl, appContext)

        // ---- 背景色主落点：hook setWindowBGColor 的入参 ----
        //   比"写 mThemeColor 字段"更可靠：不依赖字段名，且覆盖所有调用点
        //   （ColorOS 走 IOplusShellStartingWindowManager#getThemeBackgroundColor 拿到颜色
        //   之后就是传给这个方法）。
        installWindowBGColorHook(cl, appContext)
    }

    /**
     * 「忽略应用 SplashScreen 动画」(DISABLE_PREVIEW) 的**专属** hook，
     * 从源头清掉应用自带的 SplashScreen 动画图标。
     *
     * 目标链路（C17 反编译实证）：
     * ```
     * SplashscreenContentDrawer#getWindowAttrs(Context, SplashScreenWindowAttrs)
     *   └─ attrs.mSplashScreenIcon = windowSplashScreenAnimatedIcon
     *        └─ SplashViewBuilder#build() 在 mSplashScreenIcon != null 时
     *           createIconDrawable(mSplashScreenIcon) → 显示应用自带动画
     * ```
     *
     * `builder_build` 里已有一次清空，但它依赖 `this$0 -> mTmpAttrs`
     * 能取到 attrs 对象；而 attrs 还可能来自 `getWindowAttrsIfPresent`
     * 的缓存 copyFrom、或 `getWindowAttrsForQuickStart` 回填，这些路径能
     * 绕过那次清空 —— 这正是「单独开启忽略应用自带图标没效果」的成因。
     * 这里在 getWindowAttrs 出口直接置 null，与 builder_build 的清空白
     * 形成双保险，覆盖所有带 splash 动画的应用。
     *
     * 与「替换图标获取方式」(REPLACE_ICON) 完全无关：本钩子不决定图标来源，
     * 也不触碰 mForceBigIcon 之外的图标链路。
     */
    private fun installIgnoreSplashAnimHook(cl: ClassLoader) {
        try {
            val drawerCls = cl.loadClass(CLS_CONTENT_DRAWER)
            val methods = drawerCls.declaredMethods.filter {
                it.name == "getWindowAttrs" && it.parameterCount == 2
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_CONTENT_DRAWER#getWindowAttrs")
            }
            methods.forEach { m ->
                m.isAccessible = true
                // 沿继承链找字段，ROM 把字段挪到父类时也能命中。
                val fSplashIcon = runCatching {
                    var c: Class<*>? = m.parameterTypes[1]
                    var f: java.lang.reflect.Field? = null
                    while (c != null && f == null) {
                        f = runCatching { c!!.getDeclaredField("mSplashScreenIcon") }.getOrNull()
                        c = c.superclass
                    }
                    f?.apply { isAccessible = true }
                }.getOrNull()

                hook(m)
                    .setId("ignore_splash_anim")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val result = chain.proceed()
                        if (DISABLE_PREVIEW && fnGate()) {
                            val attrs = chain.args.getOrNull(1)
                            val before = if (fSplashIcon != null && attrs != null) {
                                runCatching { fSplashIcon.get(attrs) }.getOrNull()
                            } else null
                            if (before != null) {
                                fSplashIcon!!.set(attrs, null)
                            }
                            // 每次命中都记一条（含「本来就没有动画」的情况），
                            //   否则无法区分「钩子没执行」与「执行了但没检测到动画」。
                            cseLog(
                                Log.INFO, TAG,
                                "event=ignore_splash_anim id=get_window_attrs " +
                                    "field=${fSplashIcon != null} hadAnim=${before != null} " +
                                    "cleared=${before?.javaClass?.simpleName ?: "none"} " +
                                    "replace_icon=$REPLACE_ICON v=${CSE_VERSION}"
                            )
                        }
                        return@intercept result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=ignore_splash_anim " +
                    "target=$CLS_CONTENT_DRAWER#getWindowAttrs " +
                    "count=${methods.size} v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("ignore_splash_anim", t)
        }
    }

    /**
     * 背景色**主落点**：改 `SplashViewBuilder#setWindowBGColor(int)` 的入参。
     *
     * 反编译印证（`SystemUI_16.99.12` / `classes2.dex`）：
     * ```
     * [45786c] SplashScreenContentDrawer$SplashViewBuilder.setWindowBGColor:(I)...
     *   0000: iput v1, v0, ...mThemeColor:I
     * ```
     * 即该方法**唯一职责**就是把入参写进 `mThemeColor`，而 `fillViewWithIcon`
     * 在 `0x2e` 处 `SplashScreenView$Builder.setBackgroundColor(mThemeColor)`。
     * 所以改它的入参 = 改最终背景色，链路最短、不依赖任何字段名。
     */
    private fun installWindowBGColorHook(cl: ClassLoader, appContext: android.content.Context?) {
        try {
            val cls = loadSplashViewBuilderClass(cl)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "setWindowBGColor" && m.parameterCount == 1
            }
            if (methods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=builder_window_bg_color reason=method_not_found")
                return
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("builder_window_bg_color")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val args = chain.args.toTypedArray()
                        // **无条件**同步本轮包名 + 重判作用域 —— 简单启动
                        //   画面路径的唯一可靠落点。makeSimpleSplashScreenContentView
                        //   不走 A 层也不走 builder_build（反编译 457de0：自己 new
                        //   一个 SplashViewBuilder 然后 setWindowBGColor(v4) 直接
                        //   完事），过去唯一能校正包名的地方就是这里，却被
                        //   `fnGate() && CHANGE_BG_COLOR_TYPE != BG_TYPE_NONE`
                        //   门控 —— 用户关背景色功能（bg_type=0）时这条路径的
                        //   包名永不更新，作用域只能按陈旧包名判定（C17 实测
                        //   pkg_sync=0）。语义与 builder_build 的同步一致：
                        //   同步 → 刷新名单 → 重判 FORCE_NATIVE → 绑线程身份。
                        runCatching {
                            activityInfoOfBuilder(chain.thisObject)?.packageName?.let { pkg ->
                                if (pkg.isNotBlank()) {
                                    if (pkg != currentPackageName) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=pkg_sync id=builder_window_bg_color " +
                                                "from=$currentPackageName to=$pkg"
                                        )
                                        currentPackageName = pkg
                                    }
                                    refreshScopeConfigNow()
                                    bindSplashIdentity(pkg)
                                    val allow = splashScopeAllows(pkg)
                                    if (FORCE_NATIVE != allow) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=splash_scope package=$pkg mode=$SCOPE_MODE " +
                                                "allow=$allow via=builder_window_bg_color"
                                        )
                                    }
                                    FORCE_NATIVE = allow
                                }
                            }
                        }.onFailure {
                            log(Log.WARN, TAG, "event=hook_error id=builder_window_bg_color decision=pkg_sync", it)
                        }
                        // 作用域外回落系统行为 —— 不改写系统传入的
                        //   mThemeColor 改透明；同时用 splashScopeExcluded() 短路，
                        //   防止本轮身份串台时 fnGate() 误判接管而改写背景色。
                        //   （这里也是「简单启动画面」路径的唯一起点，不走 A 层。）
                        if (splashScopeExcluded()) {
                            return@intercept chain.proceed()
                        }
                        if (fnGate() && CHANGE_BG_COLOR_TYPE != BG_TYPE_NONE) {
                            val raw = (args.getOrNull(0) as? Number)?.toInt()
                            val ctx = appContext ?: hostAppContext()
                            //
                            //   本轮来源：直接从 builder 身上取 ActivityInfo，再向 PM 要图标。
                            //   这一步是"部分应用取色失败"的关键修复 —— 过去这里只能靠
                            //   全局 currentPackageName 兜底，而简单启动画面路径不更新它，
                            //   于是取到的是上一个应用的图标色。
                            val ai = activityInfoOfBuilder(chain.thisObject)
                            ai?.packageName?.let { pkg ->
                                if (pkg.isNotBlank() && pkg != currentPackageName) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=pkg_sync id=builder_window_bg_color " +
                                            "from=$currentPackageName to=$pkg"
                                    )
                                    currentPackageName = pkg
                                }
                            }
                            val src = ai?.let { appIconFromActivityInfo(ctx, it) }
                            getBackgroundColor(cl, ctx, src)?.let { color ->
                                if (raw != color) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=hook_hit id=builder_window_bg_color " +
                                            "original=$raw decision=replace_bg -> $color"
                                    )
                                }
                                args[0] = color
                                return@intercept chain.proceed(args)
                            }
                        }
                        chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=builder_window_bg_color count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("builder_window_bg_color", t)
        }
    }

    
    private fun installIconColorComplexHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(
                "com.android.wm.shell.startingsurface.SplashscreenContentDrawer\$ColorCache\$IconColor"
            )
            // 精确匹配 <init>(IIIZZF)：6 参且第 4 个参数是 boolean（对应 mIsBgComplex）
            val ctor = cls.declaredConstructors.firstOrNull { c ->
                c.parameterCount == 6 &&
                    c.parameterTypes[3] == Boolean::class.javaPrimitiveType
            } ?: throw NoSuchMethodException("${cls.name}.<init>(IIIZZF)")

            ctor.isAccessible = true
            hook(ctor)
                .setId("icon_color_is_bg_complex")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        val args = chain.args.toTypedArray()
                        // 诊断：把 6 个参数原样打出来，确认哪个 int 是
                        // mIconBackgroundColor（若白底是取色失败落到 Color.WHITE，
                        // 一眼就能看出来，不必再猜）。
                        if (pbHitLogged.add("icon_color_probe")) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=icon_color_probe args=" +
                                    args.joinToString(",") { it?.toString() ?: "null" } +
                                    " v=${CSE_VERSION}"
                            )
                        }
                        // 参数顺序 (IIIZZF)：index 3 = isBgComplex（smali p4）
                    if (fnGate() && args.size > 3 && args[3] != true) {
                        args[3] = true
                        cseLog(
                            Log.INFO, TAG,
                            "event=hook_hit id=icon_color_is_bg_complex " +
                                "decision=keep_icon_background isBgComplex=false -> true"
                        )
                    }
                    chain.proceed(args)
                }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=icon_color_is_bg_complex target=IconColor#<init>"
            )
        } catch (t: Throwable) {
            logHookFailure("icon_color_is_bg_complex", t)
        }
    }

    /**
     * 源头拦截系统给图标垫的纯白底板。
     *
     * AOSP `SplashScreenView.Builder#setIconBackground` / ColorOS 的等价
     * 方法会在图标不是 AdaptiveIconDrawable 时垫一块纯色底板；取色失败
     * 就落到 `Color.WHITE`。OPPO theme 返回的正是 `BitmapDrawable`，
     * 所以只有走 theme 修饰（而非图标包 APK 的标准自适应图标）才会
     * 出现纯白方块。只把**纯白不透明**的底板换成透明，其它配色保持
     * 系统原样，不影响正常取色场景。
     */
    private fun installIconBackgroundPlateHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_SPLASH_VIEW_BUILDER_FRAMEWORK)
            val methods = cls.declaredMethods.filter {
                it.name == "setIconBackground" || it.name == "setIconBackgroundColor"
            }
            if (methods.isEmpty()) {
                cseLog(
                    Log.INFO, TAG,
                    "event=install_hook result=skip id=icon_bg_plate " +
                        "reason=method_not_found note=fallback_to_view_cleanup v=${CSE_VERSION}"
                )
                return
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("icon_bg_plate")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        if (!fnGate()) return@intercept chain.proceed()
                        val args = chain.args.toTypedArray()
                        var changed = false
                        for (i in args.indices) {
                            when (val a = args[i]) {
                                is android.graphics.drawable.ColorDrawable -> {
                                    // 纯黑底板也要认（C17 硬编码 -16777216）
                                    if (isSystemIconPlateColor(a.color)) {
                                        args[i] = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
                                        changed = true
                                    }
                                }
                                is Int -> {
                                    if (m.name == "setIconBackgroundColor" &&
                                        isSystemIconPlateColor(a)
                                    ) {
                                        args[i] = Color.TRANSPARENT
                                        changed = true
                                    }
                                }
                            }
                        }
                        if (changed && pbHitLogged.add("icon_bg_plate#${m.name}")) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=theme_icon_bg id=icon_bg_plate method=${m.name} " +
                                    "decision=transparent v=${CSE_VERSION}"
                            )
                        }
                        // 无论是否改色都留一条命中记录，用于确认该钩子
                        //   在 C17 上是否真的被调用。
                        cseLog(
                            Log.INFO, TAG,
                            "event=icon_bg_plate_probe id=${m.name} " +
                                "args=${args.joinToString(",") { it?.javaClass?.simpleName ?: "null" }} " +
                                "changed=$changed v=${CSE_VERSION}"
                        )
                        if (changed) chain.proceed(args) else chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=icon_bg_plate " +
                    "target=${cls.name}#setIconBackground count=${methods.size} " +
                    "note=c17_white_plate_is_backed_in_BaseIconFactory_bitmap v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("icon_bg_plate", t)
        }
    }

    
    private fun installCreateIconDrawableShrinkHook(
        cl: ClassLoader,
        appContext: android.content.Context?
    ) {
        try {
            val cls = loadSplashViewBuilderClass(cl)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "createIconDrawable" &&
                    m.parameterTypes.firstOrNull() == Drawable::class.java
            }
            if (methods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=builder_create_icon_drawable reason=method_not_found")
                return
            }

            // 缓存 mFinalIconSize 字段
            val fFinalIconSize = cls.declaredFields.firstOrNull { it.name == "mFinalIconSize" }
                ?.apply { isAccessible = true }

            if (fFinalIconSize == null) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-FLD-001 id=builder_create_icon_drawable reason=mFinalIconSize_not_found")
                return
            }

            //   用于兜底替换图标（不依赖 getIconExt 是否命中）。
            val fActivityInfo = cls.declaredFields.firstOrNull { it.name == "mActivityInfo" }
                ?.apply { isAccessible = true }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("builder_create_icon_drawable")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val args = chain.args.toTypedArray()

                        if (fnGate()) {
                            runCatching {
                                val self = chain.thisObject
                                val ai = fActivityInfo?.get(self) as? ActivityInfo
                                val pkg = ai?.packageName?.takeIf { it.isNotBlank() }
                                    ?: currentPackageName

                                // ---- 1) 「替换图标获取方式」的兜底注入接线 ----
                                // C17 实测 getIconExt 从不命中，图标最终一定经过
                                //   SplashViewBuilder#createIconDrawable。唯一实现在
                                //   [resolveSplashIcon]，与 getIconExt 路径完全同源。
                                // 解耦：这条接线**只服务 REPLACE_ICON**。旧条件
                                //   `(REPLACE_ICON || DISABLE_PREVIEW)` 把「忽略动画」也
                                //   OR 进来，等于让动画回落链路从这里注入图标（合入）。
                                //   现在 DISABLE_PREVIEW 只在自己的接线（builder_build /
                                //   installIgnoreSplashAnimHook）回落动画，不注入图标。
                                // 的「两个开关都关完全不碰 args[0]」同样成立：
                                //   REPLACE_ICON 关（含 DISABLE_PREVIEW 单独开）→ 不进块 →
                                //   零干预，保留系统按 mFinalIconSize 处理好的 BitmapDrawable。
                                if (fnGate() && !iconReplaced &&
                                    REPLACE_ICON &&
                                    pkg.isNotBlank() && appContext != null
                                ) {
                                    val current = args.getOrNull(0) as? Drawable
                                    val hasAnim = isSplashAnimationDrawable(current)
                                    val resolved = runCatching {
                                        resolveSplashIcon(
                                            appContext.packageManager, pkg, null, current
                                        )
                                    }.getOrNull()
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=icon_decision entry=create_icon_drawable pkg=$pkg " +
                                            "replace_icon=$REPLACE_ICON ignore_splash_anim=$DISABLE_PREVIEW " +
                                            "has_splash_anim=$hasAnim iconReplaced=$iconReplaced " +
                                            "result=${if (resolved == null) "keep_original" else resolved.second} v=${CSE_VERSION}"
                                    )
                                    if (resolved != null && current != null) {
                                        args[0] = resolved.first
                                        iconReplaced = true
                                        currentIconDrawable = resolved.first
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=icon_matrix entry=builder_fallback pkg=$pkg " +
                                                "replace_icon=$REPLACE_ICON ignore_splash_anim=$DISABLE_PREVIEW " +
                                                "src=${resolved.second} class=${resolved.first.javaClass.simpleName} " +
                                                "decision=replace v=${CSE_VERSION}"
                                        )
                                    } else if (resolved == null) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=icon_matrix entry=builder_fallback pkg=$pkg " +
                                                "replace_icon=$REPLACE_ICON ignore_splash_anim=$DISABLE_PREVIEW " +
                                                "src=native decision=keep_original v=${CSE_VERSION}"
                                        )
                                    }
                                }

                                // ---- 2) 补算「是否需要缩小」（getIconExt 未命中时在此兜底） ----
                                if (!iconStateDecided) {
                                    val d = args.getOrNull(0) as? Drawable
                                    if (d != null) {
                                        val iconSize = appIconSize(cl)
                                        currentIsNeedShrinkIcon = ICON_SCALE != 100
                                        iconStateDecided = true
                                        if (!iconReplaced) currentIconDrawable = d
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=icon_state pkg=$pkg " +
                                                "iconScale=$ICON_SCALE iconSize=$iconSize " +
                                                "intrinsic=${d.intrinsicWidth} " +
                                                "isAdaptive=${d is android.graphics.drawable.AdaptiveIconDrawable} " +
                                                "needShrink=$currentIsNeedShrinkIcon " +
                                                "source=create_icon_drawable"
                                        )
                                    }
                                }

                                // ---- 3) 缩小：改 mFinalIconSize（同一次生命周期只缩一次） ----
                                if (currentIsNeedShrinkIcon && !iconShrinkApplied) {
                                    val cur = fFinalIconSize.get(self) as? Int
                                    if (cur != null && cur > 0) {
                                        val newSize = (cur * ICON_SCALE / 100)
                                        if (newSize > 0) {
                                            fFinalIconSize.set(self, newSize)
                                            iconShrinkApplied = true
                                            cseLog(
                                                Log.INFO, TAG,
                                                "event=hook_hit id=builder_create_icon_drawable " +
                                                    "decision=shrink mFinalIconSize=$cur -> $newSize"
                                            )
                                        }
                                    }
                                }
                            }.onFailure {
                                log(Log.WARN, TAG, "event=hook_error id=builder_create_icon_drawable", it)
                            }
                        }
                        chain.proceed(args)
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=builder_create_icon_drawable " +
                    "target=${cls.name}#createIconDrawable count=${methods.size} " +
                    "mActivityInfo=${fActivityInfo != null}"
            )
        } catch (t: Throwable) {
            logHookFailure("builder_create_icon_drawable", t)
        }
    }

    
    private fun installFillViewWithIconShrinkHook(cl: ClassLoader) {
        try {
            val cls = loadSplashViewBuilderClass(cl)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "fillViewWithIcon" &&
                    m.parameterTypes.firstOrNull() == Int::class.javaPrimitiveType
            }
            if (methods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=builder_fill_view_with_icon_shrink reason=method_not_found")
                return
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("builder_fill_view_with_icon_shrink")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()

                        if (fnGate() && currentIsNeedShrinkIcon && !iconShrinkApplied) {
                            val args = chain.args.toTypedArray()
                            val cur = args.getOrNull(0) as? Int
                            if (cur != null && cur > 0) {
                                val newSize = (cur * ICON_SCALE / 100)
                                if (newSize > 0) {
                                    args[0] = newSize
                                    iconShrinkApplied = true
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=hook_hit id=builder_fill_view_with_icon_shrink " +
                                            "decision=shrink_fallback iconSize=$cur -> $newSize"
                                    )
                                    return@intercept chain.proceed(args)
                                }
                            }
                        }
                        chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=builder_fill_view_with_icon_shrink " +
                    "target=${cls.name}#fillViewWithIcon count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("builder_fill_view_with_icon_shrink", t)
        }
    }

    
    private fun installGetIconExtHook(cl: ClassLoader, appContext: android.content.Context?) {
        try {
            val cls = cl.loadClass(CLS_OPLUS_MANAGER)
            //   6 参 (Context, ActivityInfo, int, ZZZ)。而 HighResIconProvider#getIcon
            //   内部通过 IOplusShellStartingWindowManager 接口调用的是 **6 参**版本。
            //   "替换图标获取方式"因此静默失效。
            //
            //   这里匹配所有 getIconExt 重载（3..6 参），用 ThreadLocal 去重阻断 4 参→6 参的级联。
            val methods = cls.declaredMethods.filter {
                it.name == "getIconExt" &&
                    it.returnType == Drawable::class.java &&
                    it.parameterCount in 3..6
            }
            if (methods.isEmpty()) throw NoSuchMethodException("$CLS_OPLUS_MANAGER#getIconExt")

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("oplus_get_icon_ext")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val original = chain.proceed() as? Drawable ?: return@intercept null

                        if (!fnGate()) return@intercept original

                        // 诊断：记录 OPPO theme / 系统返回的图标形态与背景层
                        // 颜色。白底若仍在，一眼就能看出是哪一层挂上去的。
                        val diagBg = (original as? android.graphics.drawable.AdaptiveIconDrawable)
                            ?.background as? android.graphics.drawable.ColorDrawable
                        val diagBgText = diagBg?.let { Integer.toHexString(it.color) } ?: "none"
                        // 白底不在 getIconExt 出口（C17 上它在之后的
                        //   BaseIconFactory#createScaledBitmap 里才被烘进位图），
                        //   这里补上位图尺寸与四角像素，便于确认图标原始像素。
                        val diagBmp = (original as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        val diagBmpText = diagBmp?.let {
                            runCatching {
                                val w = it.width; val h = it.height
                                val c = if (!it.isRecycled) it.getPixel(0, 0) else 0
                                "${w}x${h}@${Integer.toHexString(c)}"
                            }.getOrDefault("invalid")
                        } ?: "none"
                        cseLog(
                            Log.INFO, TAG,
                            "event=theme_icon_probe id=oplus_get_icon_ext " +
                                "class=${original.javaClass.name} " +
                                "adaptive=${original is android.graphics.drawable.AdaptiveIconDrawable} " +
                                "bg=$diagBgText bitmap=$diagBmpText v=${CSE_VERSION}"
                        )

                        //   同一图标会被处理两次（圆角/缩小叠加）。用 ThreadLocal 标记阻断级联。
                        if (iconProcessing.get() == true) return@intercept original
                        iconProcessing.set(true)
                        try {
                            val pkgName = extractPkgNameFromFirstArg(chain.args)
                            val pkgActivity = extractActivityFromFirstArg(chain.args)
                            //   processIconDrawable 的返回值**必须回填到 hook 结果**。
                            //   它内部就是"替换图标获取方式"的实际执行点（pm.getApplicationIcon
                            //   拿新图标），但它做的是 `currentIconDrawable = drawable; return drawable`
                            //   —— 只改了模块自己的状态，**没有把新图标交给系统**。
                            //   原代码只是调用了一下就不管返回值，于是：
                            //     · 系统继续用 original（旧图标）出图；
                            //     · 而 currentIconDrawable 已是新图标 —— 取色与显示彻底错位，
                            //       正是"跟随图标取色会显示成系统颜色 / 颜色对不上"的直接原因。
                            //   写上 return@intercept 才真正替换成功。
                            val processed = processIconDrawable(
                                cl, appContext, original, pkgName, pkgActivity
                            )
                            // 这里不剥 AdaptiveIconDrawable 的白色背景层。
                            //   加的这道兜底对「图标自身带白色/浅色背景层」的
                            //   正常图标是误伤（背景凭空消失），而且换成
                            //   TransparentAdaptiveIconDrawable 后前景被 FIT_CENTER
                            //   重绘、主体明显变小。C17 白底的真正生成点是
                            //   BaseIconFactory$IconOptions.wrapperBackgroundColor，
                            //   已在 [installC17IconOptionsPlateFix] 位图出口精确剥离，
                            //   图标出口必须保持系统返回的 Drawable 结构原样。
                            if (processed !== original) {
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=hook_hit id=oplus_get_icon_ext " +
                                        "decision=apply_replaced_drawable pkg=$pkgName " +
                                        "newClass=${processed.javaClass.simpleName} v=${CSE_VERSION}"
                                )
                            }
                            return@intercept processed
                        } finally {
                            iconProcessing.remove()
                        }
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=oplus_get_icon_ext " +
                    "target=OplusShellStartingWindowManager#getIconExt count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("oplus_get_icon_ext", t)
        }
    }

    /**
     * 挂一个「返回 Drawable 的 getIcon」提供器，after 阶段统一处理图标。
     */
    private fun installIconProviderHook(
        cl: ClassLoader,
        className: String,
        id: String,
        appContext: android.content.Context?
    ) {
        try {
            val cls = cl.loadClass(className)
            val methods = cls.declaredMethods.filter {
                it.name == "getIcon" && it.returnType == Drawable::class.java
            }
            if (methods.isEmpty()) throw NoSuchMethodException("$className#getIcon")

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId(id)
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val original = chain.proceed() as? Drawable ?: return@intercept null

                        // 仅总开关打开时才处理图标（替换/缩小/圆角）
                        if (!fnGate()) return@intercept original

                        val pkgName = extractPkgNameFromFirstArg(chain.args)
                        val pkgActivity = extractActivityFromFirstArg(chain.args)
                        //   原代码只调用、不返回，等于"替换图标获取方式"在这个入口上
                        //   永远没有真正生效（系统仍拿到 original）。
                        //   与 getIconExt 一处同源 bug，见那边的详细注释。
                        val processed = processIconDrawable(
                            cl, appContext, original, pkgName, pkgActivity
                        )
                        if (processed !== original) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=hook_hit id=$id " +
                                    "decision=apply_replaced_drawable pkg=$pkgName " +
                                    "newClass=${processed.javaClass.simpleName}"
                            )
                        }
                        return@intercept processed
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=$id target=$className#getIcon count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure(id, t)
        }
    }

    
    // ================== splash 图标会话标记（ThreadLocal） ==================
    //
    //   BaseIconFactory 是 SystemUI 进程的**全局**图标工厂：除 splash drawer 外，
    //   气泡头像（Bubbles 的 shortcut/会话图标，经 LauncherApps 查 shortcut 后
    //   交给图标工厂）等后台作业也走它。对它无差别 hook，实测
    //   （2026-10-07 日志包：7 份 SystemUI tombstone，全部 pool-3-thread-1 +
    //   `Error, cannot access an invalid/free'd bitmap here!` + 栈
    //   `Bitmap.createBitmap → Canvas.drawBitmap`，且崩溃前 0.5s 有
    //   `ShortcutService: Getting shortcuts for launcher=com.android.systemui`）
    //   会在**气泡通知弹出**时把系统图标作业的中间态搅乱，最终画到已释放
    //   位图 → SystemUI 原生崩溃（SIGABRT）。
    //
    //   修复（按用户要求「只绕过气泡，splash 其他场景照旧」）：
    //   - 日志实证 splash 图标作业与 makeSplashScreenContentView **同栈同线程**
    //     （tid 29416 连续完成 drawer_make_content_view → builder_build →
    //     icon_state/create_icon_drawable，间隔 ~5ms）；
    //   - 因此用 ThreadLocal 在该栈内置位标记，BaseIconFactory 两个钩子只在
    //     标记置位时干预 —— 气泡路径（后台线程池）拿不到标记 → 完全放行；
    //   - 从通知/桌面/最近任务打开应用都经过同一 drawer 入口 → 行为与既往
    //     版本完全一致，零回退。
    private val splashIconSession = ThreadLocal<Boolean>()

    private fun splashIconSessionActive(): Boolean = splashIconSession.get() == true

    private inline fun <T> withSplashIconSession(block: () -> T): T {
        val prev = splashIconSession.get() == true
        splashIconSession.set(true)
        return try {
            block()
        } finally {
            splashIconSession.set(prev)
        }
    }

    private fun installBaseIconFactoryHooks(cl: ClassLoader, appContext: android.content.Context?) {
        try {
            val cls = cl.loadClass(CLS_BASE_ICON_FACTORY)

            // 缓存 mIconBitmapSize 字段（用于 createIconBitmap 取正确尺寸）
            val fIconBitmapSize = cls.declaredFields.firstOrNull { it.name == "mIconBitmapSize" }
                ?.apply { isAccessible = true }

            // OPPO theme 图标白底来源 —— Launcher3 BaseIconFactory 用这个
            // 颜色（默认 Color.WHITE）包裹非 AdaptiveIconDrawable 的图标。
            // OPPO theme 修改的图标通常不是标准自适应图标，于是 splash 上出现
            // 一块纯白方块。字段名在不同 ROM 上有变体，找不到时由出口净化兜底。
            val fWrapperBackgroundColor = cls.declaredFields.firstOrNull {
                it.name == "mWrapperBackgroundColor" || it.name == "mWrapperColor"
            }?.apply { isAccessible = true }

            // ---- 1) normalizeAndWrapToAdaptiveIcon(Drawable, float[]) ----
            val normalizeMethods = cls.declaredMethods.filter { m ->
                m.name == "normalizeAndWrapToAdaptiveIcon"
            }
            if (normalizeMethods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=base_icon_factory_normalize reason=method_not_found")
            } else {
                normalizeMethods.forEach { m ->
                    m.isAccessible = true
                    hook(m)
                        .setId("base_icon_factory_normalize")
                        .setPriority(XposedInterface.PRIORITY_DEFAULT)
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            refreshConfigSilently()
                            // splash 图标会话外（气泡头像 / 通知 / shortcut
                            // 等全局图标作业）一律原样放行 —— 不改 scaleArr、
                            // 不包 wrapper。这是气泡弹出崩溃的修复核心。
                            if (!fnGate() || !splashIconSessionActive()) {
                                return@intercept chain.proceed()
                            }

                            val args = chain.args

                            // 真实签名：第一个参数是 Drawable，第二个是 float[]
                            val drawable = args.firstOrNull { it is Drawable } as? Drawable
                            val scaleArr = args.firstOrNull { it is FloatArray } as? FloatArray
                            // 不做「出口净化」：给所有带白色背景层的
                            //   AdaptiveIconDrawable 换成 TransparentAdaptiveIconDrawable 会剥掉自带白底
                            //   并把前景重绘得更小。
                            //   C16 的 mWrapperBackgroundColor 已在下面源头改透明，
                            //   C17 的白底由 IconOptions 源头处理，出口必须原样放行。

                            // splash 会话内把系统白色 wrapper 改成透明，
                            //   从源头不给 OPPO theme 图标套纯白方块。
                            //   非 splash 的全局图标作业（气泡头像等）完全不碰。
                            runCatching {
                                fWrapperBackgroundColor?.setInt(
                                    chain.thisObject, Color.TRANSPARENT
                                )
                            }

                            if (drawable != null && scaleArr != null && scaleArr.isNotEmpty()) {
                                //   已经是我们自己的透明包装 → 直接复用，绝不二次包裹
                                //   （二次包裹会让 contentScale 被再乘一次，图标越缩越小）。
                                if (drawable is com.Nevkythera.ColorOSSplashScreenEvolution.wrapper
                                        .TransparentAdaptiveIconDrawable
                                ) {
                                    return@intercept drawable
                                }

                                val originalScale = scaleArr[0]
                                //
                                //   「不缩小」只是把**系统归一化比例**改回 1.0，让系统侧不要再压
                                //   一层；我们自己的包装则用 contentScale 精确控制系统尺寸。
                                scaleArr[0] = 1.0f

                                val returnType = m.returnType
                                if (android.graphics.drawable.AdaptiveIconDrawable::class.java
                                        .isAssignableFrom(returnType)
                                ) {
                                    //
                                    //   关键修复：异形 / 不规则图标（主题商店）**按系统自己
                                    //   算出的归一化比例** 包裹，而不是强行撑满外框。
                                    //   把前景拉伸到 (0,0,w,h)：非标准比例图标会被**强制放大 + 变形**，
                                    //   顶到外框后又被自适应遮罩切出一圈圆角矩形硬边，
                                    //   即反馈的「放大 / 清晰裁切框 / 黑块」。
                                    //   故沿用系统算出的归一化比例，不撑满外框。
                                    val contentScale = if (originalScale > 0f) originalScale else 1f
                                    val wrapped = runCatching {
                                        com.Nevkythera.ColorOSSplashScreenEvolution.wrapper
                                            .TransparentAdaptiveIconDrawable(drawable, contentScale)
                                    }.getOrNull()
                                    if (wrapped != null) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=hook_hit id=base_icon_factory_normalize " +
                                                "decision=force_no_shrink original_scale=$originalScale -> 1.0 " +
                                                "contentScale=$contentScale " +
                                                "adaptive=${isAdaptiveIconLike(drawable)} " +
                                                "class=${drawable.javaClass.simpleName}"
                                        )
                                        return@intercept wrapped
                                    }
                                }
                                // 无法包裹时仍放行（scale 已改成 1.0）
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=hook_hit id=base_icon_factory_normalize " +
                                        "decision=force_scale_only original_scale=$originalScale -> 1.0"
                                )
                            }
                            // 出口一律原样放行，绝不替换系统返回的 Drawable。
                            chain.proceed()
                        }
                }
            }

            // ---- 2) createIconBitmap(Drawable, float, int) ----
            val createIconBitmapMethods = cls.declaredMethods.filter { m ->
                m.name == "createIconBitmap" &&
                    m.parameterCount == 3 &&
                    Drawable::class.java.isAssignableFrom(m.parameterTypes[0])
            }
            if (createIconBitmapMethods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=base_icon_factory_create_icon_bitmap reason=method_not_found")
            } else {
                createIconBitmapMethods.forEach { m ->
                    m.isAccessible = true
                    hook(m)
                        .setId("base_icon_factory_create_icon_bitmap")
                        .setPriority(XposedInterface.PRIORITY_DEFAULT)
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            refreshConfigSilently()

                            // splash 图标会话外完全放行 —— 不登记取色、
                            // 不走兜底自绘，让气泡头像等作业完全走原生路径。
                            if (!splashIconSessionActive()) return@intercept chain.proceed()

                            val drawable = chain.args.firstOrNull() as? Drawable
                            if (drawable == null) return@intercept chain.proceed()

                            // 不改写系统入参 Drawable。剥壳会破坏图标自身
                            //   的白色背景层与前景尺寸；白底已在位图出口精确剥离。
                            val proceedArgs = chain.args.toTypedArray()

                            //
                            //   ## 不替换系统产物：**先放行、再登记**
                            //
                            //   若在这里自己 `drawable2Bitmap(drawable, size)` 并返回，
                            //   就会把系统 BaseIconFactory 的输出整个顶掉；我们复刻不了
                            //   系统的全部处理（归一化 scale、自适应外框、遮罩、badge），
                            //   于是主题商店的**异形 / 不规则图标**被画成：
                            //     · 拉伸填满 → **强制放大 + 变形**；
                            //     · 顶到外框 → 被圆角矩形遮罩切出**清晰裁切框**；
                            //     · 尺寸/位图不匹配 → **黑 / 异色背景块**。
                            //   本钩子的**唯一真实职责**是「把最终像素登记为取色源」，
                            //   「不缩小」由 normalizeAndWrapToAdaptiveIcon 负责，
                            //   「缩放」由 ICON_SCALE / mFinalIconSize 负责。
                            //   所以这里直接采用系统自己的位图 —— 显示与原生严格一致。
                            val result = runCatching { chain.proceed(proceedArgs) }
                                .onFailure {
                                    log(Log.WARN, TAG, "event=hook_error id=base_icon_factory_create_icon_bitmap", it)
                                }.getOrNull()

                            val sysBitmap = result as? android.graphics.Bitmap
                            if (sysBitmap != null && sysBitmap.width > 0 && sysBitmap.height > 0) {
                                //   取色源 = 屏幕上的真实像素（比任何中间态都准）
                                registerFinalIcon(sysBitmap)
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=hook_hit id=base_icon_factory_create_icon_bitmap " +
                                        "decision=use_system_bitmap " +
                                        "size=${sysBitmap.width}x${sysBitmap.height} " +
                                        "adaptive=${isAdaptiveIconLike(drawable)} " +
                                        "class=${drawable.javaClass.simpleName}"
                                )
                                return@intercept sysBitmap
                            }

                            // ---- 兜底：系统没给出合法位图（ROM 差异 / proceed 抛错） ----
                            //    才自己画一份。此时严格按方法参数取尺寸与 scale，
                            //    绝不擅自放大。
                            if (result != null) return@intercept result
                            runCatching {
                                val self = chain.thisObject
                                val scaleArg = (chain.args.getOrNull(1) as? Number)?.toFloat()
                                val sizeArg = (chain.args.getOrNull(2) as? Number)?.toInt()
                                val size = sizeArg?.takeIf { it > 0 }
                                    ?: (fIconBitmapSize?.get(self) as? Int)?.takeIf { it > 0 }
                                    ?: appIconSize(cl).takeIf { it > 0 }
                                    ?: 100
                                //   尊重系统 scale：只在合法区间内取值，缺失时按 1.0
                                val scale = scaleArg?.takeIf { it > 0f }?.coerceAtMost(1f) ?: 1f
                                val bitmap = GraphicUtils.drawable2Bitmap(drawable, size, scale)
                                registerFinalIcon(bitmap)
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=hook_hit id=base_icon_factory_create_icon_bitmap " +
                                        "decision=fallback_draw size=$size scale=$scale"
                                )
                                return@intercept bitmap
                            }.onFailure {
                                log(Log.WARN, TAG, "event=hook_error id=base_icon_factory_create_icon_bitmap", it)
                            }
                            return@intercept chain.proceed(proceedArgs)
                        }
                }
            }

            // C17 (ColorOS 17 / Android 16) 的 BaseIconFactory 已重写为
            //   SettingsLib IconLoader 风格，normalizeAndWrapToAdaptiveIcon /
            //   createIconBitmap / mWrapperBackgroundColor 三者全部不存在。
            //   OPPO theme 图标的纯白底板来自新类 IconOptions.wrapperBackgroundColor
            //   （默认 -1 = 0xFFFFFFFF）。旧路径在这里全部空转，必须单独挂新钩子。
            installC17IconOptionsPlateFix(cl, cls)

            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=base_icon_factory " +
                    "target=BaseIconFactory normalize=${normalizeMethods.size} " +
                    "createIconBitmap=${createIconBitmapMethods.size} " +
                    "c17_plate_fix=installed v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("base_icon_factory", t)
        }
    }

    /**
     * C17 上 OPPO theme 图标「纯白底板」的根因修复。
     *
     * 反编译 C16/C17 SystemUI 逐类 diff 的结论（两份 APK 的
     * SplashscreenContentDrawer / SplashViewBuilder / SplashscreenIconDrawableFactory /
     * OplusShellStartingWindowManager / ShapeIconFactory 逐字相同，白底不是
     * SplashScreenView 侧新增类造成的），真正的差异在 BaseIconFactory：
     *
     * ```
     * SplashViewBuilder#build()
     *   └─ processAdaptiveIcon(icon) == false      ← OPPO theme 图标是 BitmapDrawable
     *      └─ new ShapeIconFactory(...).createScaledBitmap(icon, 0)
     *         └─ BaseIconFactory#createScaledBitmap
     *            └─ createBadgedIconBitmap(drawable, new IconOptions())
     *               └─ wrapToAdaptiveIcon(drawable, iconOptions)
     *                  └─ new AdaptiveIconDrawable(
     *                       new ColorDrawable(iconOptions.getWrapperBackgroundColor()),
     *                       wrapIntoSquareDrawable(drawable, LEGACY_ICON_SCALE))
     * ```
     *
     * `IconOptions.wrapperBackgroundColor` 默认 **-1（纯白）**，白色方底由此
     * 被烘进最终位图 —— 完美对应「只有 OPPO theme 有 / 图标包与官方自适应
     * 图标没有 / 设置应用列表没有 / C16 没有」。
     *
     * C16 走的是 `normalizeAndWrapToAdaptiveIcon` + `mWrapperBackgroundColor`
     * 字段；C17 上这两个符号已改名，所以 的反射设字段、
     * 的出口剥壳与视图层清底板全部空转，`theme_icon_plate` 日志自然不出现。
     *
     * 实测日志：`wrapperBg=#unknown neutralize=true field=true intFields=1
     * in=BitmapDrawable out=AdaptiveIconDrawable plate=#0 plateFixed=false` ——
     * 反射成功、把 wrapperBackgroundColor 写成透明后，用户看到的却是**纯黑**，
     * 且不受深色模式影响。反编译证实 C17 还有与 IconOptions 无关的纯黑源：
     * ```
     * createBadgedIconBitmap: isFullBleed 分支
     *   new AdaptiveIconDrawable(new ColorDrawable(-16777216), new InsetDrawable(...))
     * getSystemBGColor(): 兜底 return -16777216
     * ```
     * 把外层白壳改透明，只是把这层黑露出来 —— 白变黑。
     *
     * 结论：**不要碰 IconOptions / Drawable 结构**。真正修掉白底的
     * 是 `createScaledBitmap` 出口的像素剥离，误删后色块立即回归。
     * 现在两层：
     *  1) `wrapToAdaptiveIcon` / `createBadgedIconBitmap`：只读诊断，记录底板色；
     *  2) `createScaledBitmap` 出口：[stripSystemIconPlate] 把满铺矩形的
     *     纯白/纯黑边缘精确抠成透明（判据收紧，不误伤图标自带背景）。
     */
    private fun installC17IconOptionsPlateFix(cl: ClassLoader, cls: Class<*>) {
        try {
            // 先按签名拿到方法；IconOptions 类从方法参数类型取，100% 可靠。
            val wrapMethods = cls.declaredMethods.filter {
                it.name == "wrapToAdaptiveIcon" && it.parameterCount == 2
            }
            val badgedMethods = cls.declaredMethods.filter {
                it.name == "createBadgedIconBitmap" &&
                    it.parameterCount == 2 &&
                    Drawable::class.java.isAssignableFrom(it.parameterTypes[0])
            }
            val scaledMethods = cls.declaredMethods.filter {
                it.name == "createScaledBitmap" && it.parameterCount == 2
            }

            val iconOptionsCls = (wrapMethods.firstOrNull() ?: badgedMethods.firstOrNull())
                ?.parameterTypes?.getOrNull(1)
                ?: runCatching {
                    cls.declaredClasses.firstOrNull { it.simpleName == "IconOptions" }
                }.getOrNull()

            val fWrapperBg = iconOptionsCls?.declaredFields?.firstOrNull {
                it.name == "wrapperBackgroundColor" &&
                    it.type == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true }

            // 字段名被混淆时，按「int 字段 + 值是系统底板色」定位。
            val intFields = iconOptionsCls?.declaredFields?.filter {
                it.type == Int::class.javaPrimitiveType
            }?.map { it.apply { isAccessible = true } } ?: emptyList()

            fun hex(v: Int?) = v?.let { Integer.toHexString(it) } ?: "unknown"

            /**
             * **只读**探测 IconOptions 底板色，不写任何字段。
             *
             * 实测把 `wrapperBackgroundColor` 写成透明后，日志变成
             * `plate=#0 plateFixed=false`，但用户看到的是纯黑（且不受深色
             * 模式影响）。反编译证实 C17 还有与 IconOptions 无关的第二层
             * 纯黑：`createBadgedIconBitmap` 的 isFullBleed 分支硬编码
             * `new ColorDrawable(-16777216)`，`getSystemBGColor()` 兜底也是
             * `-16777216`。把外层白壳改透明，只是把这层黑露了出来。
             *
             * 之所以成功，恰恰是因为当时反射失败、**没有**改 IconOptions，
             * 而是在最终位图出口把整圈纯色像素抠透明。回到这条实证有效的
             * 路径：让系统按原样生成纯色壳，最后统一精确剥离。
             */
            fun readPlateColor(options: Any?): Int? {
                if (options == null) return null
                if (fWrapperBg != null) {
                    return runCatching { fWrapperBg.getInt(options) }.getOrNull()
                }
                return intFields.firstNotNullOfOrNull { f ->
                    runCatching { f.getInt(options) }.getOrNull()
                }
            }
            val canProbe = fWrapperBg != null || intFields.isNotEmpty()

            // ---- 1) 底板生成点：wrapToAdaptiveIcon(Drawable, IconOptions) ----
            wrapMethods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("c17_icon_factory_wrap")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        if (!fnGate()) return@intercept chain.proceed()
                        val input = chain.args.getOrNull(0)
                        val options = chain.args.getOrNull(1)
                        val raw = readPlateColor(options)
                        // 不写 IconOptions、不改产出 Drawable。
                        //   ColorDrawable 壳（白或黑）保持原样，交给
                        //   createScaledBitmap 出口按位图精确剥离；否则
                        //   透明壳会把下层硬编码纯黑露出来。
                        val result = chain.proceed()
                        val plate = (result as? android.graphics.drawable.AdaptiveIconDrawable)
                            ?.background as? android.graphics.drawable.ColorDrawable
                        val plateColor = plate?.color
                        // 回到 唯一实证成功的做法 —— **替换整个对象**。
                        //
                        // （IconOptions 写透明）与 （只把 ColorDrawable
                        // 设透明）都变成纯黑：系统 AdaptiveIconDrawable 的图层
                        // 位图在背景透明时没有显式 CLEAR，未初始化的残留像素
                        // 直接显形。的 TransparentAdaptiveIconDrawable 会
                        // 接管绘制并 drawColor(TRANSPARENT, CLEAR) 清空图层，
                        // 所以白底消失且不会变黑。
                        //
                        // 副作用防护：
                        //   · 只在入参不是 AdaptiveIconDrawable 时替换（系统新建壳）；
                        //   · 只认精确纯白 / 纯黑（图标自带彩色/浅色背景不碰）；
                        //   · contentScale 传 1f，且保持原 bounds，不做 FIT_CENTER 缩小。
                        val aid = result as? android.graphics.drawable.AdaptiveIconDrawable
                        val replaced: Drawable? = if (
                            input != null &&
                            input !is android.graphics.drawable.AdaptiveIconDrawable &&
                            aid != null && plateColor != null &&
                            isSystemIconPlateColor(plateColor)
                        ) {
                            val fg = aid.foreground
                            if (fg != null) runCatching {
                                com.Nevkythera.ColorOSSplashScreenEvolution.wrapper
                                    .TransparentAdaptiveIconDrawable(fg, 1f)
                                    .apply { setBounds(aid.bounds) }
                            }.getOrNull() else null
                        } else null
                        val finalResult: Any? = replaced ?: result
                        if (DEBUG_C17_DIAG) cseLog(
                            Log.INFO, TAG,
                            "event=c17_icon_factory id=wrap_to_adaptive " +
                                "wrapperBg=#${hex(raw)} probe=$canProbe " +
                                "optionsNull=${options == null} " +
                                "iconOptions=${iconOptionsCls?.simpleName ?: "none"} " +
                                "field=${fWrapperBg != null} intFields=${intFields.size} " +
                                "in=${input?.javaClass?.simpleName} " +
                                "out=${result?.javaClass?.simpleName} " +
                                "plate=#${hex(plateColor)} replaced=${replaced != null} v=${CSE_VERSION}"
                        )
                        return@intercept finalResult
                    }
            }

            // ---- 2) 兜住 $default / 其它不经 wrapToAdaptiveIcon 的调用 ----
            badgedMethods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("c17_icon_factory_badged")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        if (!fnGate()) return@intercept chain.proceed()
                        val raw = readPlateColor(chain.args.getOrNull(1))
                        if (DEBUG_C17_DIAG) cseLog(
                            Log.INFO, TAG,
                            "event=c17_icon_factory id=create_badged_icon_bitmap " +
                                "wrapperBg=#${hex(raw)} probe=$canProbe " +
                                "in=${chain.args.getOrNull(0)?.javaClass?.simpleName} " +
                                "untouched=yes v=${CSE_VERSION}"
                        )
                        return@intercept chain.proceed()
                    }
            }

            // ---- 3) 最终位图出口：精确剥离系统纯色底板 ----
            //   真正修掉白底的就是这一刀，误删了。
            //   判据比 严格得多（四角 + 四边全为同一个精确纯色），
            //   圆角/带边距/带阴影的图标自身背景不会命中。
            //   不依赖 splashIconSessionActive() —— 实测该会话标记在
            //   部分 C17 路径为 false，会让这一刀整个空转。
            scaledMethods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("c17_icon_factory_scaled")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val result = chain.proceed()
                        val bmp = result as? android.graphics.Bitmap
                            ?: return@intercept result
                        if (!fnGate()) return@intercept result
                        val corner = runCatching { bmp.getPixel(0, 0) }.getOrNull()
                        val center = runCatching {
                            bmp.getPixel(bmp.width / 2, bmp.height / 2)
                        }.getOrNull()
                        val cleaned = stripSystemIconPlate(bmp)
                        val finalBmp = cleaned ?: bmp
                        registerFinalIcon(finalBmp)
                        if (DEBUG_C17_DIAG) cseLog(
                            Log.INFO, TAG,
                            "event=c17_icon_factory id=create_scaled_bitmap " +
                                "size=${bmp.width}x${bmp.height} " +
                                "corner=#${hex(corner)} center=#${hex(center)} " +
                                "in=${chain.args.getOrNull(0)?.javaClass?.simpleName} " +
                                "session=${splashIconSessionActive()} " +
                                "cleared=${cleaned != null} v=${CSE_VERSION}"
                        )
                        return@intercept finalBmp
                    }
            }

            if (DEBUG_C17_DIAG) cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=c17_icon_factory " +
                    "iconOptions=${iconOptionsCls != null} field=${fWrapperBg != null} " +
                    "intFields=${intFields.size} wrap=${wrapMethods.size} " +
                    "badged=${badgedMethods.size} scaled=${scaledMethods.size} v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("c17_icon_factory", t)
        }
    }

    
    private fun processIconDrawable(
        cl: ClassLoader,
        appContext: android.content.Context?,
        oriDrawable: Drawable,
        pkgName: String?,
        pkgActivity: String?
    ): Drawable {
        if (appContext == null) return oriDrawable

        val iconSize = appIconSize(cl)
        if (iconSize <= 0) return oriDrawable

        val pm = appContext.packageManager
        val targetPkg = pkgName ?: currentPackageName
        if (targetPkg.isBlank()) return oriDrawable

        // ---- 1) 图标矩阵：阻止 xml Legacy 样式启动图，统一走 SplashScreen API ----
        // 本入口是「缩小图标 / 圆角 / 取色登记 / 替换来源」的公共接线，
        //   是否进入只由作用域 [fnGate] + settings 特例决定；
        //   `REPLACE_ICON ||` 是冗余引用（fnGate 已兜底），不纳入判据以免把「替换图标」
        //   开关绑到公共入口上。「是否替换图标来源」的唯一决定权在 [resolveSplashIcon]
        //   内部的 REPLACE_ICON，与动画回落（builder_build / installIgnoreSplashAnimHook
        //   接线）彻底分开：
        //   · 两者都没开    ：默认取图（应用适配动画 → 清单图标 → 系统兜底）
        //   · 仅开「忽略」  ：不注入图标，由 builder 的 mForceBigIcon 回落大图标
        //   · 开「替换」    ：(必先开「忽略」) 图标来自包服务
        val drawable: Drawable = if (targetPkg == "com.android.settings" || fnGate()) {
            runCatching {
                when {
                    targetPkg == "com.android.contacts" &&
                        pkgActivity == "com.android.contacts.activities.PeopleActivity" -> {
                        val d = pm.getActivityIcon(
                            android.content.ComponentName(
                                "com.android.contacts",
                                "com.android.contacts.DialtactsActivityAlias"
                            )
                        )
                        cseLog(
                            Log.INFO, TAG,
                            "event=icon_matrix pkg=$targetPkg " +
                                "replace_icon=$REPLACE_ICON ignore_splash_anim=$DISABLE_PREVIEW " +
                                "src=special_contacts class=${d.javaClass.simpleName}"
                        )
                        d
                    }
                    targetPkg == "com.android.settings" &&
                        pkgActivity == "com.android.settings.BackgroundApplicationsManager" -> {
                        val d = pm.getApplicationIcon("com.android.settings")
                        cseLog(
                            Log.INFO, TAG,
                            "event=icon_matrix pkg=$targetPkg " +
                                "replace_icon=$REPLACE_ICON ignore_splash_anim=$DISABLE_PREVIEW " +
                                "src=special_settings class=${d.javaClass.simpleName}"
                        )
                        d
                    }
                    else -> {
                        val r = resolveSplashIcon(pm, targetPkg, pkgActivity, oriDrawable)
                        cseLog(
                            Log.INFO, TAG,
                            "event=icon_matrix pkg=$targetPkg " +
                                "replace_icon=$REPLACE_ICON ignore_splash_anim=$DISABLE_PREVIEW " +
                                "has_splash_anim=${isSplashAnimationDrawable(oriDrawable)} " +
                                if (r == null)
                                    "src=native decision=keep_original v=${CSE_VERSION}"
                                else
                                    "src=${r.second} class=${r.first.javaClass.simpleName} " +
                                        "decision=replace v=${CSE_VERSION}"
                        )
                        cseLog(
                            Log.INFO, TAG,
                            "event=icon_decision entry=get_icon_ext pkg=$targetPkg " +
                                "replace_icon=$REPLACE_ICON ignore_splash_anim=$DISABLE_PREVIEW " +
                                "has_splash_anim=${isSplashAnimationDrawable(oriDrawable)} " +
                                "result=${if (r == null) "keep_original" else r.second} v=${CSE_VERSION}"
                        )
                        r?.first ?: oriDrawable
                    }
                }
            }.onSuccess {
                cseLog(
                    Log.INFO, TAG,
                    "event=icon_replace result=ok pkg=$targetPkg activity=$pkgActivity"
                )
            }.getOrElse {
                log(Log.WARN, TAG, "event=icon_replace result=fail reason=resolveSplashIcon pkg=$targetPkg", it)
                oriDrawable
            }
        } else {
            oriDrawable
        }

        // ---- 2) 计算"是否需要缩小"状态（供 createIconDrawable 改 mFinalIconSize） ----
        //   只有**真的替换了图标**才置 iconReplaced；无条件置 true 会
        //   导致 getIconExt 命中但没替换时（例如「忽略动画」且当前非动画图标）
        //   createIconDrawable 的兜底决策被整个跳过 —— 两个开关"没效果"的
        //   另一半原因。
        iconReplaced = drawable !== oriDrawable
        iconStateDecided = true
        currentIsNeedShrinkIcon = ICON_SCALE != 100
        //   这里把缩放判定的全部输入输出打出来，便于从 LSPosed 日志直接确诊。
        cseLog(
            Log.INFO, TAG,
            "event=icon_state pkg=$targetPkg iconScale=$ICON_SCALE " +
                "iconSize=$iconSize intrinsic=${drawable.intrinsicWidth} " +
                "isAdaptive=${drawable is android.graphics.drawable.AdaptiveIconDrawable} " +
                "needShrink=$currentIsNeedShrinkIcon"
        )

        // ---- 3) 记录当前图标 + 提取主色（供"跟随图标取色"与模糊背景使用） ----
        currentIconDrawable = drawable

        //   这里只做「登记」，取色推迟到
        //   createIconBitmap 产出最终像素之后（见 registerFinalIcon）。
        //
        //   为什么原实现一定取不准：
        //     此处处在 getIconExt（G 层）路径上，拿到的 drawable 是**原始图标**，
        //     而屏幕上最终显示的是 createIconBitmap 的产物 —— 中间还要经过
        //     normalizeAndWrapToAdaptiveIcon 包裹、IconNormalizer 归一化、
        //     createIconBitmap 缩放。原实现在这里就采样并冻结主色，等于用
        //     "半成品"的颜色去染色，跟用户看到的图标必然对不上。
        //
        //   采样若用 drawable2Bitmap 会污染 Drawable：采样 bounds 会
        //     永久留在正在显示的图标上（「图标消失 / 显示残缺 / 自适应图标前景
        //     背景尺寸不对等」的根因）。取色改用无副作用的 toSampleBitmap，
        //     此处不做采样，连这一隐患也一并消除。
        //
        //   保留这段日志便于在真机日志里确认「最终图标」链路是否走通。
        cseLog(
            Log.INFO, TAG,
            "event=icon_state_registered pkg=$targetPkg " +
                "class=${drawable.javaClass.simpleName} " +
                "intrinsic=${drawable.intrinsicWidth} " +
                "note=accent_deferred_to_create_icon_bitmap"
        )
        return drawable
    }

    /**
     * 两个开关**解耦后**的「模块侧注入图标」决策。
     * 供 getIconExt / createIconDrawable 兜底两种入口共用，
     * **返回 null = 保留原生取图结果，不覆盖**。
     *
     * 两个开关必须解耦：若合在一条链路里，分支① `DISABLE_PREVIEW && hasAnim && !REPLACE_ICON`
     * 由「忽略动画」自己调 `pm.getApplicationIcon`（native_big_icon_fallback），
     * 等于把「替换图标获取方式」的取图活也一并做了；分支② `REPLACE_ICON` 里又判
     * `!DISABLE_PREVIEW` —— 两个开关互相引用、互相短路。
     * 这就是「忽略应用 splashscreen 动画的 hook 把替换图标获取方式也一并合入」的风险。
     * 两条链路各自放到**对应的接线**上、互不引用：
     *
     *  · [REPLACE_ICON]「替换图标获取方式」→ 接线 = 图标来源（本函数 / getIconExt /
     *    createIconDrawable）。**唯一负责改图标来源**：改由包服务
     *    `PackageManager#getApplicationIcon` 获取（可跟随主题图标包）。
     *    本开关在配置读取处已按 `REPLACE_ICON && DISABLE_PREVIEW` 归一化（父子门控），
     *    所以这里只判断 REPLACE_ICON 一个值，完全不引用 DISABLE_PREVIEW。
     *  · [DISABLE_PREVIEW]「忽略应用 SplashScreen 动画」→ 接线 = 动画回落
     *    （builder_build 清 mSplashScreenIcon / mOverlayDrawable、置 mForceBigIcon
     *    与 mIsSupportSplashScreenPreview=false；installIgnoreSplashAnimHook 在
     *    getWindowAttrs 出口清 mSplashScreenIcon）。它**不注入任何图标**，
     *    本函数对它返回 null，让原生大图标回落链路自己决定图标。
     *
     * 两者都不开：保持模块原有默认行为（应用适配动画 → 清单图标 → 系统兜底）。
     *
     * @return Pair(图标, 来源标记) —— src ∈ package_service / splash_anim /
     *         manifest / system_fallback；null = 保留原生取图结果
     */
    private fun resolveSplashIcon(
        pm: android.content.pm.PackageManager,
        pkg: String,
        activity: String?,
        original: Drawable? = null,
    ): Pair<Drawable, String>? {
        // ① 「替换图标获取方式」：唯一改图标来源的接线。已由父子门控归一化，
        //    只看 REPLACE_ICON 一个开关，不引用 DISABLE_PREVIEW / hasAnim。
        if (REPLACE_ICON) {
            return runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
                ?.let { Pair(it, "package_service") }
        }

        // ② 「忽略应用 SplashScreen 动画」：只管动画回落（见 KDoc 的 builder_build /
        //    installIgnoreSplashAnimHook 两条接线），不注入图标，返回 null → 保留原生取图。
        if (DISABLE_PREVIEW) return null

        // ③ 两个都不开：保持模块原有默认行为（应用适配动画 → 清单图标 → 系统兜底）。
        return resolveDefaultSplashIcon(pm, pkg, activity)
    }

    /**
     * 判断系统传入的图标是否是「应用自带 SplashScreen 动画图标」。
     *
     * 两个判据，任一命中即为动画：
     *  · 与 `mTmpAttrs.mSplashScreenIcon` 是同一个实例（C17 build() 里
     *    `createIconDrawable(mSplashScreenIcon)` 的直接证据，静态动画图标也适用）；
     *  · Drawable 实现 `Animatable` / 类名带 Animated、Animation（AVD 等）。
     */
    private fun isSplashAnimationDrawable(d: Drawable?): Boolean {
        if (d == null) return false
        val declared = runCatching { splashIconOf(mTmpAttrsInstance) }.getOrNull()
        if (declared != null && declared === d) return true
        if (d is android.graphics.drawable.Animatable) return true
        val n = d.javaClass.name
        return n.contains("Animated", ignoreCase = true) ||
            n.contains("Animation", ignoreCase = true)
    }

    /** 两个开关都关时的默认取图。 */
    private fun resolveDefaultSplashIcon(
        pm: android.content.pm.PackageManager,
        pkg: String,
        activity: String?,
    ): Pair<Drawable, String>? {
        val res = runCatching { pm.getResourcesForApplication(pkg) }.getOrNull()
        val appInfo = runCatching {
            pm.getApplicationInfo(pkg, android.content.pm.PackageManager.GET_META_DATA)
        }.getOrNull()
        val info = runCatching {
            if (activity != null)
                pm.getActivityInfo(android.content.ComponentName(pkg, activity), 0)
            else null
        }.getOrNull() ?: appInfo

        // 应用自带的 SplashScreen 动画图标（windowSplashScreenAnimatedIcon）
        val anim = info?.let { loadSplashAnimatedIcon(it, res) }

        // 默认行为：应用适配的 SplashScreen 动画优先
        anim?.let { return Pair(it, "splash_anim") }

        val bigRes = appInfo?.icon?.takeIf { it != 0 }
        bigRes?.let { r ->
            runCatching { res?.getDrawable(r, null) }.getOrNull()
        }?.let {
            return Pair(it, "manifest")
        }
        runCatching { pm.getApplicationIcon(pkg) }.getOrNull()?.let {
            return Pair(it, "system_fallback")
        }
        return null
    }

    /**
     * 读取应用 theme 里声明的 windowSplashScreenAnimatedIcon（SplashScreen 适配图标），
     * 取不到返回 null —— 调用方保留 ColorOS 原始图标（零痕迹）。
     */
    private fun loadSplashAnimatedIcon(
        info: android.content.pm.PackageItemInfo,
        res: android.content.res.Resources?,
    ): Drawable? = runCatching {
        res ?: return@runCatching null
        val themeRes = (info as? android.content.pm.ActivityInfo)?.theme
            ?: (info as? android.content.pm.ApplicationInfo)?.theme
            ?: return@runCatching null
        if (themeRes == 0) return@runCatching null
        val styleableCls = Class.forName("com.android.internal.R\$styleable")
        val winSplash = styleableCls.getField("WindowSplashScreen").get(null) as? IntArray
            ?: return@runCatching null
        val animatedAttr = styleableCls.getField("WindowSplashScreen_windowSplashScreenAnimatedIcon")
            .get(null) as? Int ?: return@runCatching null
        val theme = res.newTheme()
        theme.applyStyle(themeRes, true)
        val ta = theme.obtainStyledAttributes(winSplash)
        val d = ta.getDrawable(animatedAttr)
        ta.recycle()
        d
    }.getOrNull()

    /**
     * 从 getIcon 的第一个参数里提取包名。
     *
     * 参考实现：args(0).cast<ActivityInfo>()?.packageName!!
     * 但 getIcon 可能有多种重载（首参不一定是 ActivityInfo），
     * 这里遍历所有参数，取第一个能解析出 ActivityInfo 的。
     */
    private fun extractPkgNameFromFirstArg(args: List<Any?>): String? {
        for (a in args) {
            val pkg = when (a) {
                is ActivityInfo -> a.packageName
                else -> runCatching {
                    val f = a?.javaClass?.getDeclaredField("packageName")
                    f?.isAccessible = true
                    f?.get(a) as? String
                }.getOrNull()
            }
            if (!pkg.isNullOrBlank()) return pkg
        }
        return null
    }

    /** 从 getIcon 参数里提取 targetActivity（供 contacts/settings 特殊处理）。 */
    private fun extractActivityFromFirstArg(args: List<Any?>): String? {
        for (a in args) {
            val act = when (a) {
                is ActivityInfo -> a.targetActivity
                else -> runCatching {
                    val f = a?.javaClass?.getDeclaredField("targetActivity")
                    f?.isAccessible = true
                    f?.get(a) as? String
                }.getOrNull()
            }
            if (!act.isNullOrBlank()) return act
        }
        return null
    }

    // （3）绘制图标圆角 已合并进 G 层 getIcon 的 bitmap 处理，见 processIconDrawable()
    //     （对齐参考实现 SystemUIHooker 的 roundBitmapByShader 处理，不用 outlineProvider 裁剪）

    // ====================== H. 背景栏：替换背景颜色
    //
    //
    //   通道一（保留，1.6 实测有效，负责"背景遮罩不透明"这一基础需求）：
    //     SplashscreenContentDrawer#getBGColorFromCache 改返回值。
    //     —— 这个 Hook 保证 build() 用我们的颜色填充 SplashScreenView 背景，
    //       解决"背景透明"的问题。它必须保留，不能动。
    //
    //   通道二（新增，对齐参照仓库 SystemUIHooker，负责"从图标/莫奈/自定义"三色替换）：
    //     SplashViewBuilder#createIconDrawable(Drawable, boolean, ...) 的 before。
    //     —— 系统在 createIconDrawable 时会把「已处理好的图标」作为 args(0) 传入，
    //       参照仓库正是在这里用 args(0) 直接 Palette 取色，写 instance.mThemeColor。
    //       这一步不依赖任何跨方法状态（不等 currentIconDominantColor），
    //       彻底绕开"getBGColorFromCache 在 getIcon 之前调用、currentIconDominantColor 为 null"
    //       的时序 bug —— 这正是"只能读默认颜色"的根因。

    /**
     * 背景颜色 Hook：getBGColorFromCache 改返回值 + createIconDrawable 写 mThemeColor。
     */
    private fun installBackgroundHooks(cl: ClassLoader) {
        //
        // 背景色替换的生效点（基于真实 smali）：
        //   makeSplashScreenContentView 里 getBGColorFromCache 返回 v7 →
        //   （可能被 getThemeBackgroundColor 覆盖 v7）→ setWindowBGColor(v7) 写 mThemeColor →
        //   build() → fillViewWithIcon() 读 mThemeColor → SplashScreenView$Builder.setBackgroundColor()
        //
        // 所以最可靠的替换点有两个：
        //   1) getBGColorFromCache 改返回值（对"未被 getThemeBackgroundColor 覆盖"的场景有效）；
        //   2) SplashViewBuilder.build() 的 before 里直接写 mThemeColor 字段
        //      （覆盖所有场景，包括被 getThemeBackgroundColor 覆盖的情况）。
        //
        // 这里保留 1) 作为第一道，真正的兜底在 C 层 builder_build 里写 mThemeColor（见下）。
        installCacheTmpAttrsHook(cl)
    }

    // ========= I. android.window.SplashScreenView$Builder#build —— 圆角 + 模糊背景 Hook
    //
    //   1) 绘制圆角：给 mIconView 设 ViewOutlineProvider + clipToOutline = true
    //   2) 模糊背景：缩小图标后，在图标背后叠一层放大的模糊图标当背景

    private fun installSplashViewBuildHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_SPLASH_VIEW_BUILDER_FRAMEWORK)
            val methods = cls.declaredMethods.filter { it.name == "build" && it.parameterCount == 0 }
            if (methods.isEmpty()) throw NoSuchMethodException("$CLS_SPLASH_VIEW_BUILDER_FRAMEWORK#build")

            val appContext = hostAppContext()
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("splash_view_builder_build")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val master = fnGate()

                        val result = chain.proceed()

                        // 作用域外完全透传 —— 只短路（防身份串台注入），
                        // 不清背景/熄 View，系统原生 splash 原样保留。
                        if (splashScopeExcluded()) {
                            suppressNativeSplashBackground(result, "framework_builder")
                            return@intercept result
                        }

                        if (!master) return@intercept result

                        applyIconDecor(cl, result, source = "framework_builder")

                        result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=splash_view_builder_build " +
                    "target=SplashScreenView\$Builder#build count=${methods.size} gate=live"
            )
        } catch (t: Throwable) {
            logHookFailure("splash_view_builder_build", t)
        }
    }

    // ========= J. 热启动也适用启动遮罩（system_server / 系统框架作用域）
    //
    //
    //   activityRecordClass.method { name = "getStartingWindowType"; paramCount(7) }.hook {
    //       before {
    //           val isHotStartCompatible = prefs.get(ENABLE_HOT_START_COMPATIBLE)
    //                   && prefs.get(FORCE_ENABLE_SPLASH_SCREEN) && args(1).boolean()
    //           if (isHotStartCompatible) result = 2
    //       }
    //   }
    //
    //   原理：热启动（Activity 已在后台任务栈里，进程还活着）时系统默认复用任务快照
    //   （STARTING_WINDOW_TYPE_SNAPSHOT = 1），不会再生成 Splash Screen。
    //   这里在"热启动"参数为真时把窗口类型改成 SPLASH_SCREEN(2)，
    //   强制系统重新走一次启动遮罩流程。
    //
    //   因此模块默认作用域必须包含「系统框架（android）」——
    //   见 resources/META-INF/xposed/scope.list。

    /**
     * hook com.android.server.wm.ActivityRecord#getStartingWindowType（system_server）。
     *
     * 参数个数随 Android 版本变化（AOSP 12 是 6 个，13+ 是 7 个），
     * 这里用 5..8 的宽松区间匹配，避免版本差异导致静默失效。
     */
    private fun installHotStartSplashHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_ACTIVITY_RECORD)
            //   （AOSP 12/13/14/15 各有增删），写死个数会直接 NoSuchMethodException。
            //   我们**只看返回值**做判断，所以签名怎么变都不影响。
            val methods = cls.declaredMethods.filter { m ->
                m.name == "getStartingWindowType" && m.returnType == Int::class.javaPrimitiveType
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_ACTIVITY_RECORD#getStartingWindowType")
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("android_hot_start_splash")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        // system_server 侧若不提取包名，fnGate() 会恒走
                        //   「无包名 → 一律接管」兜底 —— 热启动强制遮罩对作用域外
                        //   的应用同样生效。ActivityRecord#getStartingWindowType 的
                        //   thisObject 就是 ActivityRecord，连同 args 一起交给提取器
                        //   （findActivityInfo / findLaunchPackageDeep 会兜底下钻）。
                        extractCurrentPackageName(chain.args.toTypedArray() + chain.thisObject)
                        if (!fnGate(strictEmpty = true) || !ENABLE_HOT_START_SPLASH) {
                            return@intercept chain.proceed()
                        }

                        //   热启动的典型表现就是走快照，把它换成 Splash Screen 即可。
                        //
                        //    启动窗口"的场景（半透明 Activity / 同 App 内跳转）
                        //    也强行改成 Splash，容易闪一下，已去掉。）
                        val original = chain.proceed() as? Int
                        val needForce = original == AR_STARTING_WINDOW_TYPE_SNAPSHOT

                        if (needForce) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=hook_hit id=android_hot_start_splash " +
                                    "decision=force_splash_screen paramCount=${m.parameterCount} " +
                                    "original=$original " +
                                    "result=$AR_STARTING_WINDOW_TYPE_SPLASH_SCREEN"
                            )
                            return@intercept AR_STARTING_WINDOW_TYPE_SPLASH_SCREEN
                        }
                        original
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=android_hot_start_splash " +
                    "target=$CLS_ACTIVITY_RECORD#getStartingWindowType count=${methods.size} " +
                    "signatures=${methods.joinToString("|") { "${it.name}(${it.parameterTypes.joinToString { p -> p.simpleName }}):${it.returnType.simpleName}" }} " +
                    "gate=live"
            )
        } catch (t: Throwable) {
            logHookFailure("android_hot_start_splash", t)
        }
    }

    /**
     * 热启动：在 ColorOS 的几个候选入口上做“返回 SNAPSHOT 就改成 SPLASH_SCREEN”。
     *
     * 逆向 framework（oplus-services.jar）后确认：`ActivityRecord#addStartingWindow` 取类型时调的是
     * `mActivityRecordExt.getStartingWindowType(...)`，即 `ActivityRecordExtImpl` →
     * `IOplusStartingWindowManager` → `OplusStartingWindowManager`；而 AOSP 的
     * `ActivityRecord#getStartingWindowType` 只在某些分支里才会被间接调用。所以这里把
     * ColorOS 的两个实现都钩上（哪个进都行），并打一条探针日志便于定位。
     */
    private fun installHotStartForceHook(cl: ClassLoader, className: String, id: String) {
        try {
            val cls = cl.loadClass(className)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "getStartingWindowType" &&
                    m.returnType == Int::class.javaPrimitiveType &&
                    // ActivityRecordExtImpl 侧是 7 个（Z×6 + TaskSnapshot，ActivityRecord 存字段），
                    // OplusStartingWindowManager 侧是 8 个（多一个 ActivityRecord 参数）。
                    m.parameterCount in 7..8
            }
            if (methods.isEmpty()) {
                log(
                    Log.WARN, TAG,
                    "event=install_hook result=skip code=CSE-SIG-001 id=$id reason=method_not_found"
                )
                return
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId(id)
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        // 同上 —— 先用本轮入参（8 参版本的末参就是 ActivityRecord）
                        //   提取包名并重判作用域，再决定是否强制热启动遮罩。
                        extractCurrentPackageName(chain.args.toTypedArray() + chain.thisObject)
                        if (!fnGate(strictEmpty = true) || !ENABLE_HOT_START_SPLASH) {
                            return@intercept chain.proceed()
                        }
                        val args = chain.args
                        val original = chain.proceed() as? Int
                        cseLog(
                            Log.INFO, TAG,
                            "event=hot_start_probe id=$id " +
                                "newTask=${args.getOrNull(1)} taskSwitch=${args.getOrNull(2)} " +
                                "processRunning=${args.getOrNull(3)} allowSnapshot=${args.getOrNull(4)} " +
                                "activityCreated=${args.getOrNull(5)} allDrawn=${args.getOrNull(6)} " +
                                "hasSnapshot=${args.getOrNull(7) != null} original=$original"
                        )
                        if (original == AR_STARTING_WINDOW_TYPE_SNAPSHOT) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=hook_hit id=$id decision=force_splash_screen " +
                                    "original=$original result=$AR_STARTING_WINDOW_TYPE_SPLASH_SCREEN"
                            )
                            return@intercept AR_STARTING_WINDOW_TYPE_SPLASH_SCREEN
                        }
                        original
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=$id target=$className#getStartingWindowType " +
                    "count=${methods.size} gate=live"
            )
        } catch (t: Throwable) {
            logHookFailure(id, t)
        }
    }

    
    // ========= J5. 强制显示遮罩（system_server / 系统框架作用域）
    //
    // 参考实现：SplashScreenAdvanced / AndroidHooker.kt
    //   hook ActivityRecord#validateStartingWindowTheme(r, pkg, theme)Z，
    //   命中名单时 resultTrue()，让「系统本来判定不显示启动窗口」的分支重新显示。
    //
    // 为什么必须挂这个点：showStartingWindow → evaluateStartingWindowTheme →
    // validateStartingWindowTheme → addStartingWindow。该方法返回 false 时
    // resolvedTheme = 0，addStartingWindow 里 `if (resolvedTheme == 0 && theme != 0)`
    // 直接 return false —— 系统根本不会创建启动窗口。本模块既有的
    // A_force_suggest_type / F_legacy_type_rewrite / J_hot_start 全都在
    // 「系统已决定创建窗口」之后改类型，这个分支它们一次都不会被调用。
    //
    // ★ 与「热启动也适用启动遮罩」共存的六条约束（逐条落实在下面）：
    //  ① 只返回 boolean true，**不返回任何 int 窗口类型** —— 绕开两套常量
    //     （wmshell TYPE_SPLASH_SCREEN=1 / ActivityRecord AR_*_SPLASH_SCREEN=2）
    //     语义反转导致的 null 快照崩溃链。
    //     注意 hookIntReturning 那道「绝不伪造 SNAPSHOT」不变量在 SystemUI 进程，
    //     跨进程管不到 system_server，这里靠「不产生 int 返回值」保证。
    //  ② **不新增 getStartingWindowType hook**，也不做 NONE→SPLASH 改写：
    //     J 段已 hook 该方法全部 int 重载，再装一个会形成 chain 顺序依赖、
    //     让 J 段的 needForce 读到被改过的值；且 AOSP 在 trampoline 分支显式
    //     返回 NONE（源码注释写明「splash screen may also be weird」），
    //     强改会与热启动叠加造出系统刻意避免的闪屏。
    //  ③ 独立名单门控，**不碰 fnGate() / FORCE_NATIVE**：本 hook 的 args[1]
    //     是裸 String 包名（100% 可靠），而 J 段的 extractCurrentPackageName()
    //     在 C17 上实测 356 条 no_pkg / 0 条 ok；两者身份来源不同，混用会
    //     出现「遮罩弹出来了但内容层不接管」。名单另并入 splashScopeAllows()。
    //  ④ 名单由 App 侧写远程偏好，Hook 内**无节流定向读三个键**，改动即时生效；
    //     不复用 refreshConfigSilently 的 80ms 节流。
    //  ⑤ 不引入全局 FORCE_ENABLE：本工程的 ENABLE_HOT_START_SPLASH 是独立
    //     开关，参考仓库「热启动兼容依赖全局强制开启」的耦合在这里不存在。
    //  ⑥ 「减少不必要遮罩」默认开，用 launchedFromSystemSurface() 抑制
    //     应用内中转（微信小视频 / 支付宝小程序等）误弹。
    //
    // 生效条件：装 APK 后必须重启手机（system_server Hook 只在启动时安装）。

    /**
     * 按名单强制放行启动窗口主题校验。命中时短路返回 true，其余情况透传原生结果。
     */
    private fun installForceShowSplashHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_ACTIVITY_RECORD)
            // ROM 实证（services.jar / classes4.dex）：
            //   private boolean validateStartingWindowTheme(ActivityRecord, String, int)
            // 非 static → args[1] 是包名，thisObject 是 ActivityRecord。
            val m = cls.declaredMethods.firstOrNull { c ->
                c.name == "validateStartingWindowTheme" &&
                    c.returnType == java.lang.Boolean.TYPE &&
                    c.parameterCount == 3 &&
                    c.parameterTypes[1] == String::class.java
            } ?: throw NoSuchMethodException(
                "$CLS_ACTIVITY_RECORD#validateStartingWindowTheme(ActivityRecord,String,int)"
            )
            m.isAccessible = true
            // 进程内只解析一次，避免每次 activity 启动做全表反射扫描。
            val launchedFromSystemSurface = runCatching {
                cls.getDeclaredMethod("launchedFromSystemSurface")
                    .apply { isAccessible = true }
            }.getOrNull()
            hook(m)
                .setId("force_show_splash")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val args = chain.args
                    val pkg = args.getOrNull(1) as? String
                    val force = runCatching {
                        forceShowSplashAllows(pkg, chain.thisObject, launchedFromSystemSurface)
                    }.getOrDefault(false)
                    if (force) {
                        // 等价参考实现 resultTrue()：不调 chain.proceed()，
                        // 直接短路返回 true，让上层继续构造 SplashScreenStartingData。
                        return@intercept true
                    }
                    chain.proceed()
                }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=force_show_splash " +
                    "target=$CLS_ACTIVITY_RECORD#validateStartingWindowTheme " +
                    "signature=(${m.parameterTypes.joinToString { it.simpleName }}):${m.returnType.simpleName} " +
                    "reduce_method=${launchedFromSystemSurface != null} v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("force_show_splash", t)
        }
    }

    /**
     * 强制显示遮罩的独立门控。零命中时一次远程偏好读取 + 一次集合判断即返回，
     * 不会触发 launchedFromSystemSurface 反射调用。
     */
    private fun forceShowSplashAllows(
        pkg: String?,
        activityRecord: Any?,
        launchedMethod: java.lang.reflect.Method?
    ): Boolean {
        val prefs = cachedRemotePrefs
            ?: (getRemotePreferences(REMOTE_PREFS_NAME)?.also { cachedRemotePrefs = it })
            ?: return false
        if (!prefs.getBoolean(KEY_FORCE_SHOW_SPLASH_ENABLED, false)) return false
        if (pkg.isNullOrEmpty()) return false
        val list = prefs.getString(KEY_FORCE_SHOW_SPLASH_PACKAGES, "")
            ?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: emptyList()
        if (pkg !in list) return false
        val reduce = prefs.getBoolean(KEY_FORCE_SHOW_SPLASH_REDUCE, true)
        if (reduce) {
            // 只有「明确返回 false」才跳过：方法解析失败 / hidden API 反射被拒时
            // 宁可放行，也不能让整个功能静默失效。
            val fromSystem = if (launchedMethod == null) true else runCatching {
                launchedMethod.invoke(activityRecord) as? Boolean
            }.getOrNull() != false
            if (!fromSystem) {
                cseLog(
                    Log.DEBUG, TAG,
                    "event=force_show_splash decision=skip reason=not_from_system_surface " +
                        "pkg=$pkg v=${CSE_VERSION}"
                )
                return false
            }
        }
        cseLog(
            Log.INFO, TAG,
            "event=force_show_splash decision=force pkg=$pkg reduce=$reduce v=${CSE_VERSION}"
        )
        return true
    }

    // ================================================================ 最小遮罩显示时长（system_server 侧 · 兜底）
    //
    // ⚠️ 这一侧**只在 AOSP 类 ROM 上才可能生效**。ColorOS 不走
    //    `StartingSurfaceController$StartingSurface#remove(ZZ)`（日志实证：
    //    189 次 splash 创建、该 hook 0 次命中），真实移除发生在 SystemUI 侧，
    //    由 `installMinSplashHoldShellHook`（主实现）负责。
    //    两条 hook 天然不冲突：进程不同（system_server vs SystemUI）、目标类不同，
    //    彼此不会同时拦截同一次移除。这里保留是为了覆盖走旧路径的 ROM。
    //
    // 推迟点选在 system_server 的 `StartingSurfaceController$StartingSurface#remove(ZZ)`：
    // 它是系统向 shell 发起移除的**唯一入口**（在 AOSP 路径上），执行它之后才会构造
    // StartingWindowRemovalInfo（连同 SurfaceControl/leash）发给 SystemUI。
    // 在它之前推迟 → 完全不碰 SurfaceControl → 不会有失效句柄导致的
    // SystemUI 原生崩溃。
    //
    // 基线只记**一个全局时刻**：`StartingSurface` 没有可靠的实例身份可用
    // （构造器 hook 里不保证能拿到 thisObject），而 splash / snapshot 两条创建
    // 路径共用这一个时间点就够用：遮罩基本是串行出现的。
    //
    // 切记：shell 侧那条 `removeIfPossible` 路径**绝不能推迟**（见
    // installForceRevealAnimationHook 的注释）。

    /** system_server 进程内：遮罩开始显示的时刻（uptimeMillis）；0 = 还没记录到。 */
    @Volatile
    private var sysSplashShownAtMs = 0L

    private fun markSysSplashShown() {
        sysSplashShownAtMs = android.os.SystemClock.uptimeMillis()
    }

    /** system_server 主线程 Handler（懒建，避免类加载期取 Looper）。 */
    @Volatile
    private var systemMainHandler: android.os.Handler? = null

    private fun mainHandlerOf(): android.os.Handler? {
        systemMainHandler?.let { return it }
        return runCatching {
            android.os.Handler(android.os.Looper.getMainLooper()).also { systemMainHandler = it }
        }.getOrNull()
    }

    /** 沿继承链找字段（只用于日志）。 */
    private fun fieldUp(cls: Class<*>, name: String): java.lang.reflect.Field? {
        var c: Class<*>? = cls
        while (c != null) {
            val f = runCatching { c!!.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            c = c.superclass
        }
        return null
    }

    /** 取遮罩所属 task 的 id（仅用于日志）。 */
    private fun taskIdOfSurface(surface: Any): Int = runCatching {
        val task = fieldUp(surface.javaClass, "mTask")?.get(surface) ?: return -1
        fieldUp(task.javaClass, "mTaskId")?.getInt(task) ?: -1
    }.getOrDefault(-1)

    /**
     * 延迟释放（最小显示时长结束后移除遮罩）的健壮实现。
     *
     * 为什么不能直接 `removeMethod.invoke(...)`：
     *  - ROM 可能给 `remove` 加了重载，捕获到的 Method 与实参类型不匹配时
     *    反射会抛 IllegalArgumentException；
     *  - 一旦抛异常且被静默吞掉，遮罩就**永远**不会被移除 —— 正是
     *    「splash 卡住不消失、但能点到下面应用」这一现象。
     *
     * 因此这里：① 按实参类型重新解析最匹配的 remove 重载；② 失败后退化为
     * 无参/单参重载；③ 仍然失败则安排一次超时兜底（再多等 1.5s 强推一次），
     * 并打出显式 WARN 日志。
     */
    private fun scheduleSplashRelease(
        surface: Any,
        cls: Class<*>,
        a0: Any?,
        a1: Any?,
        delayMs: Long,
        taskId: Int
    ) {
        val handler = mainHandlerOf() ?: return
        val argTypes = arrayOf(a0?.javaClass ?: Boolean::class.javaPrimitiveType,
            a1?.javaClass ?: Boolean::class.javaPrimitiveType)

        fun resolveMethod(): java.lang.reflect.Method? {
            // ① 精确匹配实参类型
            cls.declaredMethods.firstOrNull { m ->
                m.name == "remove" && m.returnType == Void.TYPE &&
                    m.parameterCount == argTypes.size &&
                    m.parameterTypes.indices.all { i ->
                        val p = m.parameterTypes[i]
                        p == argTypes[i] || (p.isPrimitive && !argTypes[i]!!.isPrimitive &&
                            p == if (argTypes[i] == java.lang.Boolean::class.java) Boolean::class.javaPrimitiveType
                            else Int::class.javaPrimitiveType)
                    }
            }?.let { return it }
            // ② 同名同参数量即可
            cls.declaredMethods.firstOrNull {
                it.name == "remove" && it.parameterCount == argTypes.size
            }?.let { return it }
            // ③ 退化：无参 / 单参
            return cls.declaredMethods.firstOrNull { it.name == "remove" && it.parameterCount <= 1 }
        }

        fun doRelease(tag: String) {
            runCatching {
                val m = resolveMethod() ?: error("no remove overload")
                m.isAccessible = true
                when (m.parameterCount) {
                    2 -> m.invoke(surface, a0, a1)
                    1 -> m.invoke(surface, a1 ?: a0)
                    else -> m.invoke(surface)
                }
            }.onSuccess {
                cseLog(Log.INFO, TAG, "event=hook_hit id=min_splash_hold decision=release tag=$tag task=$taskId")
            }.onFailure { t ->
                cseLog(Log.WARN, TAG, "event=hook_error id=min_splash_hold reason=release_failed tag=$tag task=$taskId msg=${t.message}")
            }
        }

        handler.postDelayed({ doRelease("normal") }, delayMs.coerceAtLeast(0L))
        // 超时兜底：万一主释放路径被 ROM 的窗口服务拒掉（返回即抛），再来一次。
        handler.postDelayed({ doRelease("timeout_rescue") }, delayMs + 1500L)
    }

    private fun installMinSplashHoldHook(cl: ClassLoader) {
        // 基线一（主）：`StartingSurfaceController` 上两个"给 Activity 建启动窗口"的入口。
        // 用方法名识别、不带 thisObject 依赖 —— 这是系统真正决定“该给这个应用看遮罩了”
        // 的时刻，也正好是遮罩开始显示的时刻。
        runCatching {
            val controller = cl.loadClass(CLS_STARTING_SURFACE_CONTROLLER)
            val creators = controller.declaredMethods.filter {
                it.name == "createSplashScreenStartingSurface" ||
                    it.name == "createTaskSnapshotSurface"
            }
            creators.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("min_splash_hold_created")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        runCatching { markSysSplashShown() }
                        chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=min_splash_hold_created " +
                    "target=$CLS_STARTING_SURFACE_CONTROLLER count=${creators.size}"
            )
        }.onFailure { logHookFailure("min_splash_hold_created", it) }

        val cls = runCatching { cl.loadClass(CLS_STARTING_SURFACE) }.getOrNull()
        if (cls == null) {
            logHookFailure("min_splash_hold", ClassNotFoundException(CLS_STARTING_SURFACE))
            return
        }

        // 基线二（兜底）：surface 构造时刻，覆盖将来新增的创建路径。
        runCatching {
            val ctor = cls.declaredConstructors.firstOrNull { it.parameterCount == 3 }
                ?: throw NoSuchMethodException("$CLS_STARTING_SURFACE#<init>(3)")
            ctor.isAccessible = true
            hook(ctor)
                .setId("min_splash_hold_created_ctor")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    runCatching { markSysSplashShown() }
                    chain.proceed()
                }
        }.onFailure { logHookFailure("min_splash_hold_created_ctor", it) }

        val removeMethod = cls.declaredMethods.firstOrNull { m ->
            m.name == "remove" && m.returnType == Void.TYPE && m.parameterCount == 2 &&
                m.parameterTypes.all { it == Boolean::class.javaPrimitiveType }
        }
        if (removeMethod == null) {
            logHookFailure(
                "min_splash_hold", NoSuchMethodException("$CLS_STARTING_SURFACE#remove(ZZ)")
            )
            return
        }

        removeMethod.isAccessible = true
        hook(removeMethod)
            .setId("min_splash_hold")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                refreshConfigSilently()
                val surface = chain.thisObject
                if (!fnGate() || !MIN_SPLASH_SHOW_ENABLED) {
                    return@intercept chain.proceed()
                }
                val taskId = taskIdOfSurface(surface)
                val shownAt = sysSplashShownAtMs
                val age = if (shownAt > 0L) {
                    android.os.SystemClock.uptimeMillis() - shownAt
                } else {
                    -1L
                }
                cseLog(
                    Log.INFO, TAG,
                    "event=hook_hit id=min_splash_hold decision=check task=$taskId " +
                        "ageMs=$age holdMs=$MIN_SPLASH_SHOW_MS"
                )
                if (shownAt <= 0L || age >= MIN_SPLASH_SHOW_MS) {
                    return@intercept chain.proceed()
                }
                val handler = mainHandlerOf()
                if (handler == null) return@intercept chain.proceed()
                val delay = MIN_SPLASH_SHOW_MS - age
                val a0 = chain.args.getOrNull(0)
                val a1 = chain.args.getOrNull(1)
                cseLog(
                    Log.INFO, TAG,
                    "event=hook_hit id=min_splash_hold decision=hold task=$taskId " +
                        "ageMs=$age holdMs=$MIN_SPLASH_SHOW_MS delayMs=$delay"
                )
                // 延迟释放改用「运行时解析的重载」调用。
                //   写死 `removeMethod.invoke(surface, a0, a1)` 在 ROM 上
                //   `remove` 有多个重载 / 参数类型对不上时反射会抛异常，而异常被
                //   runCatching 吞掉后**遮罩就再也不会被移除**：表现为「splash 一直
                //   不消失，但底下的应用其实已经起来了、还能点到控件」。
                //   这里：① 按实参类型重新解析方法；② 再加一层兜底重试与超时强推。
                scheduleSplashRelease(surface, cls, a0, a1, delay, taskId)
                // **不 `return null` 吞掉这次调用**。
                //   若直接返回（等价于吞掉 remove）就完全依赖 scheduleSplashRelease
                //   稍后重放；一旦重放失败（重载解析不到 / ROM 在窗口已失效时拒绝），
                //   该次移除会彻底丢失 —— 表现为「splash 永远不消失，但底下应用能点」。
                //   这里：立即放行一次正常移除，再安排一次兜底重放；重复释放对
                //   StartingSurface 是幂等的（内部会判空），不会造成二次崩溃。
                runCatching { chain.proceed() }
                return@intercept null
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=min_splash_hold " +
                "target=$CLS_STARTING_SURFACE#remove(ZZ) role=fallback " +
                "note=ColorOS 走 SystemUI 侧主实现（min_splash_hold_shell）"
        )
    }

    private fun installSplashViewDecorHook(cl: ClassLoader) {
        try {
            val cls = loadSplashViewBuilderClass(cl)
            val methods = cls.declaredMethods.filter {
                it.name == "build" && it.parameterCount == 0
            }
            if (methods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=wm_shell_builder_decor reason=method_not_found")
                return
            }

            val appContext = hostAppContext()
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("wm_shell_builder_decor")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val result = chain.proceed()
                        // 与 framework_builder / splash_view_attached 对齐，
                        //   名单排除应用在这里也必须提前短路；若只判
                        //   fnGate()，它在「本轮包名丢失」时会走「一律
                        //   接管」兜底返回 true，自定义图片/GIF/视频就会被插进
                        //   排除应用的启动窗口 —— 冷启动闪一帧的直接缺口。
                        // 短路保持，但不熄灭 View，完全透传系统原生内容。
                        if (splashScopeExcluded()) {
                            suppressNativeSplashBackground(result, "wm_shell_builder")
                            return@intercept result
                        }
                        if (!fnGate()) return@intercept result

                        applyIconDecor(cl, result, source = "wm_shell_builder")
                        result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=wm_shell_builder_decor " +
                    "target=${cls.name}#build count=${methods.size} gate=live"
            )
        } catch (t: Throwable) {
            logHookFailure("wm_shell_builder_decor", t)
        }
    }

    /**
     * 统一执行"圆角 + 模糊背景"装饰（两个 build() 出口共用，靠 iconDecorApplied 去重）。
     */
    private fun applyIconDecor(
        cl: ClassLoader,
        splashScreenView: Any?,
        source: String
    ) {
        //
        // 在本 ROM 上被状态栏/控制中心/锁屏/通知等大量**非 Splash 的 View** 复用，
        // 模糊层与 MD3E 指示器于是被加得到处都是。
        //
        // 这里沿整个继承链精确比对类名，凡不是 SplashScreenView 的（哪怕也是
        // FrameLayout 子类）一律直接丢弃，从根上杜绝误装饰。
        if (!isSplashScreenView(splashScreenView)) {
            log(
                Log.WARN, TAG,
                "event=decor_skip reason=not_splash_screen_view source=$source " +
                    "actual=${splashScreenView?.javaClass?.name ?: "null"}"
            )
            return
        }
        val view = splashScreenView as FrameLayout

        val appContext = view.context
        if (appContext == null) {
            log(Log.WARN, TAG, "event=hook_error id=apply_icon_decor source=$source reason=view_context_null")
            return
        }

        // 自定义动画层的统一 attach 出口（前置组件接线点）。
        // 放在所有装饰出口之前，不依赖 iconDecorApplied / REMOVE_ICON 早退链。
        // 当前配置恒为 DISABLED、效果注册表为空，这里是纯布尔早退；
        // 作用域外的应用同样不挂层，系统原生 splash 行为完整保留。
        if (fnGate() && !splashScopeExcluded()) {
            SplashAnimHost.attach(view, CUSTOM_ANIM_CONFIG)
        }

        // 清掉系统给 OPPO theme 图标垫的纯白底板（最终视图出口，
        //   必须在 iconDecorApplied / REMOVE_ICON 早退之前执行）。
        clearWhiteIconPlate(view, "apply_icon_decor/$source")

        if (SPLASH_IMAGE_ENABLED) {
            addSplashBackgroundImage(view, source)
        }

        if (SHOW_APP_NAME && findTagView(view, TAG_APP_NAME) == null) {
            addAppName(view, source)
        }

        if (REMOVE_ICON) {
            val hidden = hideIconView(view)
            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=remove_icon source=$source decision=hide_icon " +
                    "hidden=$hidden"
            )
            iconDecorApplied = true
            return
        }

        applyIconOffset(view, source)

        if (iconDecorApplied) return

        val iconSize = appIconSize(cl)
        cseLog(
            Log.INFO, TAG,
            "event=blur_check source=$source " +
                "needShrink=$currentIsNeedShrinkIcon " +
                "loadingAnim=$LOADING_ANIM_MODE " +
                "roundCorner=$DRAW_ROUND_CORNER hasIcon=${currentIconDrawable != null} " +
                "iconSize=$iconSize childCount=${view.childCount}"
        )

        runCatching {
            if (DRAW_ROUND_CORNER) {
                drawIconRoundCorner(cl, splashScreenView)
                iconDecorApplied = true
            }
            when (LOADING_ANIM_MODE) {
                LOADING_ANIM_SHAPE -> if (findTagView(view, TAG_MORPH_SHAPE) == null) {
                    addMorphShape(cl, view, source)
                }
                LOADING_ANIM_BAR -> if (findTagView(view, TAG_LOADING_BAR) == null) {
                    addLoadingBar(cl, view, source)
                }
            }
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=apply_icon_decor source=$source", it)
        }
    }

    /** 在 view 树里找我们加的装饰层（用 tag 标识）。 */
    private fun findTagView(view: View, tag: String): View? {
        if (tag == view.tag) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i) ?: continue
                val found = findTagView(child, tag)
                if (found != null) return found
            }
        }
        return null
    }

    /**
     * 判断某个对象是不是真正的 android.window.SplashScreenView。
     *
     * 沿继承链精确比对类名（用 `getClass()`，不碰 ClassLoader，避免加载失败）。
     * 这样既能放过 SplashScreenView 自己，也能放过 ColorOS 对其做的子类化；
     * 但其它任何 View（状态栏、控制中心、锁屏、通知里的 FrameLayout 等）都会被拒绝。
     */
    private fun isSplashScreenView(obj: Any?): Boolean {
        if (obj !is View) return false
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            if (c.name == CLS_SPLASH_SCREEN_VIEW) return true
            c = c.superclass
        }
        return false
    }

    /**
     * 自定义启动遮罩背景媒体（图片 / GIF / 视频）。
     *
     * 由 App 存在私有目录，通过 SplashImageProvider 暴露，这里用 contentResolver 读取。
     * 关键：SplashScreenView **自身不绘制 background**（可见底色来自窗口），所以必须作为
     * **子 View** 插入。层级：图标(0) > MD3E 指示器(-1) > 媒体(-2) > 窗口底色。
     *  - 图片：已由 App 烘成裁切后的 PNG，直接 centerCrop；
     *  - GIF：原始 GIF + 归一化变换（ImageView MATRIX）→ 循环播放；
     *  - 视频：原始 MP4 + 归一化变换（TextureView + MediaPlayer）→ 静音循环播放。
     */
    private fun addSplashBackgroundImage(view: FrameLayout, source: String) {
        if (findTagView(view, TAG_SPLASH_IMAGE) != null) return
        val kind = SPLASH_MEDIA_KIND
        val transform = SplashMedia.Transform.decode(SPLASH_MEDIA_TRANSFORM)
        runCatching {
            // 注意：view.context 是**被启动应用**的 Context（启动遮罩视图由目标应用 Context 创建），
            // 其 filesDir 指向该应用私有目录，SystemUI 无法写入。缓存必须用**本进程（SystemUI）**
            // 自己的 Application Context。
            val ctx = hostAppContext() ?: view.context
            if (kind == SplashMedia.KIND_VIDEO) {
                val file = obtainVideoFile(ctx)
                    ?: throw java.io.FileNotFoundException("media_unavailable")
                addSplashVideo(view, file, transform, source)
                return
            }
            // 先试 SystemUI 缓存（不依赖 App 进程），失败/未命中再回 App 的 Provider。
            var resolved = cachedMediaBytes(ctx)?.let { b ->
                runCatching { decodeSplashDrawable(b) }.getOrNull()?.also {
                    cseLog(Log.INFO, TAG, "event=media_source result=cache")
                }
            }
            if (resolved == null) {
                providerMediaBytes(ctx)?.let { fromApp ->
                    refreshMediaCache(ctx, fromApp)
                    resolved = runCatching { decodeSplashDrawable(fromApp) }.getOrNull()?.also {
                        cseLog(Log.INFO, TAG, "event=media_source result=provider")
                    }
                }
            }
            val drawable = resolved ?: throw java.io.FileNotFoundException("media_unavailable")
            val useMatrix = kind == SplashMedia.KIND_GIF && transform != null
            val imageView = ImageView(view.context).apply {
                tag = TAG_SPLASH_IMAGE
                z = -2f
                alpha = SPLASH_IMAGE_ALPHA.coerceIn(0, 100) / 100f
                scaleType = if (useMatrix) ImageView.ScaleType.MATRIX
                else ImageView.ScaleType.CENTER_CROP
                setImageDrawable(drawable)
            }
            view.addView(
                imageView,
                0,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            (drawable as? android.graphics.drawable.AnimatedImageDrawable)?.apply {
                repeatCount = android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
                start()
            }
            if (useMatrix) {
                view.post {
                    imageView.imageMatrix = SplashMedia.matrix(transform, view.width, view.height)
                }
            }
            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=add_splash_image source=$source kind=$kind " +
                    "drawable=${drawable.javaClass.simpleName} alpha=$SPLASH_IMAGE_ALPHA"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=add_splash_image source=$source", it)
        }
    }

    private fun mediaCacheFile(ctx: android.content.Context): java.io.File =
        java.io.File(ctx.filesDir, MEDIA_CACHE_FILE)

    private fun mediaCacheVersionFile(ctx: android.content.Context): java.io.File =
        java.io.File(ctx.filesDir, MEDIA_CACHE_VERSION_FILE)

    /** 读 SystemUI 本地缓存（仅当旁路版本文件与当前版本一致时）。失败返回 null，绝不影响显示。 */
    private fun cachedMediaBytes(ctx: android.content.Context): ByteArray? = runCatching {
        val f = mediaCacheFile(ctx)
        val vf = mediaCacheVersionFile(ctx)
        if (!f.exists() || !vf.exists()) return@runCatching null
        val ver = vf.readText().trim().toLongOrNull() ?: return@runCatching null
        if (ver != SPLASH_MEDIA_VERSION) return@runCatching null
        f.readBytes()
    }.getOrNull()

    /** 同上，但返回缓存文件本身（视频需路径）。 */
    private fun cachedMediaFile(ctx: android.content.Context): java.io.File? = runCatching {
        val f = mediaCacheFile(ctx)
        val vf = mediaCacheVersionFile(ctx)
        if (!f.exists() || !vf.exists()) return@runCatching null
        val ver = vf.readText().trim().toLongOrNull() ?: return@runCatching null
        if (ver != SPLASH_MEDIA_VERSION) return@runCatching null
        f
    }.getOrNull()

    /** 从模块 App 的 ContentProvider 读原始字节（App 被杀 / 未启动时为 null）。 */
    private fun providerMediaBytes(ctx: android.content.Context): ByteArray? = runCatching {
        val pkg = getModuleApplicationInfo().packageName
        ctx.contentResolver.openInputStream(SplashImageStore.contentUri(pkg))?.use { it.readBytes() }
    }.getOrNull()

    /** 把字节写进 SystemUI 缓存（尽力而为，失败不影响显示）。 */
    private fun refreshMediaCache(ctx: android.content.Context, bytes: ByteArray) {
        runCatching {
            mediaCacheFile(ctx).writeBytes(bytes)
            mediaCacheVersionFile(ctx).writeText(SPLASH_MEDIA_VERSION.toString())
            cseLog(
                Log.INFO, TAG,
                "event=media_cache result=ok size=${bytes.size} ver=$SPLASH_MEDIA_VERSION dir=${ctx.filesDir}"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=media_cache result=fail", it)
        }
    }

    /** 解码图片/GIF（软件位图，兼容 GIF）。 */
    private fun decodeSplashDrawable(bytes: ByteArray): Drawable =
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** 取视频文件：缓存命中直接用，否则从 App 拉一份落到缓存；全程防御，失败返回 null。 */
    private fun obtainVideoFile(ctx: android.content.Context): java.io.File? =
        cachedMediaFile(ctx) ?: run {
            val bytes = providerMediaBytes(ctx) ?: return null
            refreshMediaCache(ctx, bytes)
            cachedMediaFile(ctx)
        }

    /** 视频背景：TextureView + MediaPlayer，静音循环，按归一化变换摆放。 */
    private fun addSplashVideo(
        view: FrameLayout,
        file: java.io.File,
        transform: SplashMedia.Transform?,
        source: String
    ) {
        val ctx = view.context
        val textureView = TextureView(ctx).apply {
            tag = TAG_SPLASH_IMAGE
            z = -2f
            alpha = SPLASH_IMAGE_ALPHA.coerceIn(0, 100) / 100f
        }
        view.addView(
            textureView,
            0,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            private var player: MediaPlayer? = null

            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, w: Int, h: Int) {
                runCatching {
                    player = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        setSurface(Surface(surface))
                        isLooping = true
                        setVolume(0f, 0f)
                        setOnPreparedListener { mp ->
                            // 用播放器实际输出的分辨率重算矩阵（避免旋转元数据不一致导致拉伸）。
                            applyVideoTransform(
                                textureView, transform, mp.videoWidth, mp.videoHeight,
                                view.width, view.height
                            )
                            mp.start()
                        }
                        prepareAsync()
                    }
                }.onFailure {
                    log(Log.WARN, TAG, "event=video_error id=splash_video reason=prepare", it)
                }
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, w: Int, h: Int) = Unit

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                runCatching { player?.release() }
                player = null
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        cseLog(
            Log.INFO, TAG,
            "event=hook_hit id=add_splash_video source=$source transform=$transform"
        )
    }

    /**
     * 视频变换：TextureView 默认把视频像素 1:1 映射到视图坐标，因此直接用与
     * 图片相同的 [SplashMedia.matrix]（源像素 → 视图坐标）即可，裁剪/缩放/旋转一致。
     */
    private fun applyVideoTransform(
        textureView: TextureView,
        t: SplashMedia.Transform?,
        videoW: Int,
        videoH: Int,
        viewW: Int,
        viewH: Int
    ) {
        if (t == null || videoW <= 0 || videoH <= 0) return
        if (viewW <= 0 || viewH <= 0) {
            textureView.post {
                applyVideoTransform(
                    textureView, t, videoW, videoH,
                    textureView.width, textureView.height
                )
            }
            return
        }
        textureView.setTransform(
            SplashMedia.matrix(t.copy(iw = videoW, ih = videoH), viewW, viewH)
        )
    }

    
    private fun addMorphShape(cl: ClassLoader, splashScreenView: FrameLayout, source: String) {
        runCatching {
            val appContext = splashScreenView.context
            var rawIconSize = appIconSize(cl)
            if (rawIconSize <= 0) rawIconSize = dp2px(appContext, 108f)
            val iconSize = (rawIconSize / 1.5).toInt().coerceAtLeast(1)
            // 基准：色块直径 = （缩小后）图标的 2 倍（录屏实测比例），再乘用户调的倍率
            val scale = MORPH_SHAPE_SCALE.coerceIn(50, 300) / 100f
            val size = (iconSize * 2f * scale).toInt().coerceAtLeast(1)

            val fallback = monetTint(appContext)
            val morphView = MorphShapeView(appContext).apply {
                tag = TAG_MORPH_SHAPE
                z = -1f
                // 先隐藏，定位成功后再显示：避免首帧出现在中间再“跳”过去。
                visibility = View.INVISIBLE
                setTint(fallback)
            }
            // 先用 CENTER 挂上去（保证首帧不飞），随后 [alignIndicator] 会按图标
            // 实际位置重设 margin —— 图标不一定在 SplashScreenView 正中。
            splashScreenView.addView(
                morphView,
                0,
                FrameLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER }
            )
            alignIndicator(
                splashScreenView, morphView, findIconView(splashScreenView),
                size, size, below = false, what = "morph"
            )

            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=add_morph_shape source=$source iconSize=$iconSize " +
                    "scale=$scale size=$size colorType=$MORPH_SHAPE_COLOR_TYPE " +
                    "childCount=${splashScreenView.childCount}"
            )

            // 跟随应用图标取色：见 [resolveIconAccentColor] 的说明。
            if (MORPH_SHAPE_COLOR_TYPE == MORPH_COLOR_FROM_ICON) {
                resolveIconAccentColor(morphView, appContext, fallback) { morphView.setTint(it) }
            }
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=add_morph_shape source=$source", it)
        }
    }

    /**
     * 加载条（不确定型）：在图标下方放一条持续「拉伸 → 收缩」的双虫进度条。
     */
    private fun addLoadingBar(cl: ClassLoader, splashScreenView: FrameLayout, source: String) {
        runCatching {
            val appContext = splashScreenView.context
            val density = appContext.resources.displayMetrics.density
            val width = (LOADING_BAR_LENGTH * density).toInt().coerceAtLeast(1)
            val height = (LOADING_BAR_THICKNESS * density).toInt().coerceAtLeast(1)

            val fallback = monetTint(appContext)
            val barView = LoadingBarView(appContext).apply {
                tag = TAG_LOADING_BAR
                z = -1f
                // 先隐藏，定位成功后再显示：避免首帧出现在中间再“跳”过去。
                visibility = View.INVISIBLE
                setTint(fallback)
            }
            // 先用 CENTER 挂上去（保证首帧不飞），随后 [alignIndicator] 按图标位置重排。
            splashScreenView.addView(
                barView,
                0,
                FrameLayout.LayoutParams(width, height).apply { gravity = Gravity.CENTER }
            )
            alignIndicator(
                splashScreenView, barView, findIconView(splashScreenView),
                width, height, below = true, what = "loading_bar"
            )

            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=add_loading_bar source=$source length=$LOADING_BAR_LENGTH " +
                    "thickness=$LOADING_BAR_THICKNESS size=${width}x$height " +
                    "colorType=$MORPH_SHAPE_COLOR_TYPE childCount=${splashScreenView.childCount}"
            )

            if (MORPH_SHAPE_COLOR_TYPE == MORPH_COLOR_FROM_ICON) {
                resolveIconAccentColor(barView, appContext, fallback) { barView.setTint(it) }
            }
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=add_loading_bar source=$source", it)
        }
    }

    /**
     * 在启动遮罩上显示应用名称。默认水平居中于图标中心、垂直放在图标下方
     * [APP_NAME_GAP_DP] dp，可通过 [APP_NAME_OFFSET_X] / [APP_NAME_OFFSET_Y] 微调。
     */
    private fun addAppName(splashScreenView: FrameLayout, source: String) {
        runCatching {
            val appContext = splashScreenView.context
            val label = appLabel(appContext)
            if (label.isEmpty()) return

            val fallback = monetTint(appContext)
            val tv = TextView(appContext).apply {
                tag = TAG_APP_NAME
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, APP_NAME_TEXT_SIZE.toFloat())
                setTextColor(fallback)
                typeface = appNameTypeface(appContext)
                gravity = Gravity.CENTER
                // 先隐藏，定位成功后再显示：避免首帧出现在中间再“跳”过去。
                visibility = View.INVISIBLE
            }
            splashScreenView.addView(
                tv,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ).apply { gravity = Gravity.CENTER }
            )
            val branding = findBrandingView(splashScreenView)
            val iconForAlign = if (REMOVE_ICON) null else findIconView(splashScreenView)
            alignAppName(splashScreenView, tv, branding, iconForAlign, "app_name")

            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=add_app_name source=$source label=$label " +
                    "textSize=$APP_NAME_TEXT_SIZE colorType=$APP_NAME_COLOR_TYPE"
            )

            when (APP_NAME_COLOR_TYPE) {
                APP_NAME_COLOR_FROM_ICON ->
                    resolveIconAccentColor(tv, appContext, fallback) { tv.setTextColor(it) }

                APP_NAME_COLOR_CUSTOM ->
                    tv.setTextColor(parseColorOrNull(APP_NAME_CUSTOM_COLOR) ?: fallback)

                // 跟随系统：已用 monetTint 作初始色
            }
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=add_app_name source=$source", it)
        }
    }

    /**
     * 摆放应用名称。默认位置 = **原品牌图（branding image）所在位置**（与之同心）；
     * 没有品牌图时回落到图标下方，再没有则屏幕中心。
     * 用 translation 相对“父容器居中”偏移（TextView 是 WRAP_CONTENT，不便直接算 margin）。
     */
    private fun alignAppName(
        parent: FrameLayout,
        target: View,
        brandingView: View?,
        iconView: View?,
        what: String
    ) {
        val density = parent.resources.displayMetrics.density
        val gap = APP_NAME_GAP_DP * density
        val bottomMargin = APP_NAME_BOTTOM_MARGIN_DP * density
        val dx = APP_NAME_OFFSET_X * density
        // dp 为正 = 向上偏移（屏幕 Y 轴向下为正，故取负）。
        val dy = -APP_NAME_OFFSET_Y * density

        fun applyAlign(why: String): Boolean = runCatching {
            if (parent.width <= 0 || parent.height <= 0) return false
            val parentLoc = IntArray(2)
            parent.getLocationOnScreen(parentLoc)
            val parentCenterX = parent.width / 2f
            val parentCenterY = parent.height / 2f

            var cx = parentCenterX
            var cy = parentCenterY
            if (APP_NAME_POSITION == APP_NAME_POS_BELOW_ICON) {
                // 图标正下方
                if (iconView != null && iconView.width > 0 && iconView.height > 0) {
                    val loc = IntArray(2)
                    iconView.getLocationOnScreen(loc)
                    cx = loc[0] - parentLoc[0] + iconView.width / 2f
                    cy = loc[1] - parentLoc[1] + iconView.height + gap
                }
            } else {
                // 底部：优先对齐品牌图（原品牌图位置），否则屏幕底部居中
                if (brandingView != null && brandingView.width > 0 && brandingView.height > 0) {
                    val loc = IntArray(2)
                    brandingView.getLocationOnScreen(loc)
                    cx = loc[0] - parentLoc[0] + brandingView.width / 2f
                    cy = loc[1] - parentLoc[1] + brandingView.height / 2f
                } else {
                    cy = parent.height - bottomMargin - target.height / 2f
                }
            }
            target.translationX = cx - parentCenterX + dx
            target.translationY = cy - parentCenterY + dy
            target.visibility = if (exitAnimating) View.INVISIBLE else View.VISIBLE
            true
        }.getOrDefault(false)

        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            runCatching { applyAlign("layout_change") }
        }
        val anchor = brandingView ?: iconView
        anchor?.addOnLayoutChangeListener(layoutListener)
        target.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                if (anchor != null) {
                    runCatching { anchor.removeOnLayoutChangeListener(layoutListener) }
                }
            }
        })

        val observer = parent.viewTreeObserver
        if (!observer.isAlive) return
        var tries = 0
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                tries++
                val ok = runCatching { applyAlign("predraw") }.getOrDefault(false)
                if (ok || tries >= 10) {
                    runCatching { parent.viewTreeObserver.removeOnPreDrawListener(this) }
                    if (!ok) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=hook_hit id=align_app_name target=$what " +
                                "reason=not_laid_out keep=center"
                        )
                        if (!exitAnimating) target.visibility = View.VISIBLE
                    }
                }
                return true
            }
        })
    }

    /** 反射取品牌图视图（AOSP: SplashScreenView#mBrandingImageView）。 */
    private fun findBrandingView(splashScreenView: View): View? {
        runCatching {
            var v: Class<*>? = splashScreenView.javaClass
            while (v != null && v != View::class.java) {
                val f = runCatching { v!!.getDeclaredField("mBrandingImageView") }.getOrNull()
                if (f != null) {
                    f.isAccessible = true
                    val view = f.get(splashScreenView) as? View
                    if (view != null) return view
                }
                v = v.superclass
            }
        }
        return null
    }

    /** 解析 "#RRGGBB" / "#AARRGGBB"；失败返回 null。 */
    private fun parseColorOrNull(hex: String): Int? =
        runCatching { Color.parseColor(hex) }.getOrNull()

    /**
     * 取被启动应用的名称。开了「使用英语」且应用提供英语资源时用英语，否则回落默认。
     */
    private fun appLabel(appContext: android.content.Context): String {
        val pm = appContext.packageManager
        val appInfo = runCatching {
            pm.getApplicationInfo(appContext.packageName, 0)
        }.getOrNull() ?: return ""
        val fallback = runCatching { pm.getApplicationLabel(appInfo).toString() }
            .getOrNull().orEmpty()
        if (!APP_NAME_USE_ENGLISH) return fallback
        //   用应用的 Resources + 英语 Configuration “另建”一份，取英语标签；
        //   应用没做英语翻译时它会自然回落到默认值。
        return runCatching {
            val baseRes = pm.getResourcesForApplication(appInfo)
            val conf = Configuration(baseRes.configuration).apply { setLocale(Locale.ENGLISH) }
            val enRes = android.content.res.Resources(baseRes.assets, baseRes.displayMetrics, conf)
            if (appInfo.labelRes != 0) enRes.getText(appInfo.labelRes).toString() else null
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }

    /** 应用名称字体：自定义 ttf（若有）叠加用户选的粗细。 */
    private fun appNameTypeface(appContext: android.content.Context): Typeface {
        val base = loadCustomFont(appContext) ?: Typeface.DEFAULT
        val weight = APP_NAME_FONT_WEIGHT.coerceIn(100, 900)
        return runCatching { Typeface.create(base, weight, false) }.getOrDefault(base)
    }

    /** 载入用户选的自定义字体：先读 SystemUI 缓存，未命中再从 App 的 Provider 拉一份。 */
    private fun loadCustomFont(appContext: android.content.Context): Typeface? {
        if (APP_NAME_FONT_NAME.isEmpty()) return null
        val ctx = hostAppContext() ?: appContext
        val file = cachedFontFile(ctx) ?: run {
            val bytes = providerFontBytes(ctx) ?: return null
            refreshFontCache(ctx, bytes)
            cachedFontFile(ctx)
        } ?: return null
        return runCatching { Typeface.createFromFile(file) }.getOrNull()
    }

    private fun fontCacheFile(ctx: android.content.Context): java.io.File =
        java.io.File(ctx.filesDir, FONT_CACHE_FILE)

    private fun fontCacheVersionFile(ctx: android.content.Context): java.io.File =
        java.io.File(ctx.filesDir, FONT_CACHE_VERSION_FILE)

    /** 读 SystemUI 本地字体缓存（仅当旁路版本文件与当前版本一致时）。 */
    private fun cachedFontFile(ctx: android.content.Context): java.io.File? = runCatching {
        val f = fontCacheFile(ctx)
        val vf = fontCacheVersionFile(ctx)
        if (!f.exists() || !vf.exists()) return@runCatching null
        val ver = vf.readText().trim().toLongOrNull() ?: return@runCatching null
        if (ver != APP_NAME_FONT_VERSION) return@runCatching null
        f
    }.getOrNull()

    /** 从模块 App 的 ContentProvider 读字体字节（App 被杀 / 未启动时为 null）。 */
    private fun providerFontBytes(ctx: android.content.Context): ByteArray? = runCatching {
        val pkg = getModuleApplicationInfo().packageName
        ctx.contentResolver.openInputStream(AppNameFontStore.contentUri(pkg))?.use { it.readBytes() }
    }.getOrNull()

    /** 把字体字节写进 SystemUI 缓存（尽力而为，失败不影响显示）。 */
    private fun refreshFontCache(ctx: android.content.Context, bytes: ByteArray) {
        runCatching {
            fontCacheFile(ctx).writeBytes(bytes)
            fontCacheVersionFile(ctx).writeText(APP_NAME_FONT_VERSION.toString())
            cseLog(
                Log.INFO, TAG,
                "event=font_cache result=ok size=${bytes.size} ver=$APP_NAME_FONT_VERSION"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=font_cache result=fail", it)
        }
    }

    /**
     * 解析「跟随应用图标取色」的最终颜色，并交给 [applyIndicatorTint] 染色。
     *
     * 取色优先级：
     *   1) [currentFinalIconAccentColor] —— 由 createIconBitmap 在**最终像素**上提前
     *      算好（最准，且不受跨生命周期竞态影响）；
     *   2) 若还没算出来（颜色值尚未回填），退回现算，采样对象用**最终图标位图**
     *      [currentIconBitmap]（而非 getIconExt 的原始 Drawable）；
     *   3) 两者都没有才退回原始 Drawable —— 这条路径下取色可能与屏幕略有偏差，
     *      日志里会明确标注 result=fallback_drawable。
     *
     * Palette 量化是 CPU 密集型，绝不能在主线程跑，所以后两条路径丢到
     * [ICON_COLOR_EXECUTOR]，算完 [applyIndicatorTint] 会 post 回主线程染色。
     */
    private fun resolveIconAccentColor(
        target: View,
        appContext: android.content.Context,
        fallback: Int,
        setTint: (Int) -> Unit
    ) {
        val cachedColor = currentFinalIconAccentColor
        val finalBitmap = currentIconBitmap
        val drawable = currentIconDrawable

        when {
            cachedColor != null ->
                // 已经算好了：主线程直接染色，零延迟、零量化开销
                applyIndicatorTint(target, cachedColor, "final_bitmap_cached", fallback, setTint)

            finalBitmap != null -> ICON_COLOR_EXECUTOR.execute {
                val color = runCatching {
                    iconSeedFromBitmap(finalBitmap)
                        ?.let { MonetColors.accentFromSeed(it, isDarkMode(appContext)) }
                }.getOrNull()
                applyIndicatorTint(target, color ?: fallback, "final_bitmap", fallback, setTint)
            }

            drawable != null -> ICON_COLOR_EXECUTOR.execute {
                // 后台线程：纯计算，异常一律吞掉，绝不外泄（否则线程池线程死掉）
                val color = runCatching {
                    iconSeedFromDrawable(drawable)
                        ?.let { MonetColors.accentFromSeed(it, isDarkMode(appContext)) }
                }.getOrNull()
                applyIndicatorTint(target, color ?: fallback, "fallback_drawable", fallback, setTint)
            }

            else -> log(
                Log.WARN, TAG,
                "event=hook_error id=indicator_icon_color reason=icon_drawable_null keep=monet"
            )
        }
    }

    /**
     * 把颜色应用到指示器视图上（统一入口，主线程调用）。
     *
     * 抽出这个方法的理由：取色有「缓存命中 / 位图现算 / 退回 Drawable」三条路径，
     * 三条都要做同样的事 —— post 回主线程 + attach 校验 + 吞掉异常 + 打日志。
     * 复制三遍迟早会漏掉其中一条（历史上 `post_failed` 分支就是这样被漏掉的）。
     *
     * @param color    最终颜色（调用方已保证非 null，取色失败时传 fallback）
     * @param source   取色来源标记，只用于日志定位
     * @param fallback 兜底色，用于区分「真取到了」还是「回落莫奈」
     * @param setTint  实际染色动作（几何色块 / 加载条各自的 setTint）
     */
    private fun applyIndicatorTint(
        target: View,
        color: Int,
        source: String,
        fallback: Int,
        setTint: (Int) -> Unit
    ) {
        runCatching {
            target.post {
                runCatching {
                    // 视图必须仍挂在窗口上，否则 setTint 的 invalidate 无意义
                    // （极端情况下视图已 detach，留着也不报错，但白干）
                    if (!target.isAttachedToWindow) {
                        log(
                            Log.WARN, TAG,
                            "event=hook_error id=indicator_icon_color " +
                                "reason=detached source=$source keep=monet"
                        )
                        return@runCatching
                    }
                    setTint(color)
                    cseLog(
                        Log.INFO, TAG,
                        "event=hook_hit id=indicator_icon_color " +
                            "source=$source " +
                            "result=${if (color == fallback) "fallback_monet" else "ok"} " +
                            "color=#${Integer.toHexString(color)}"
                    )
                }
            }
        }.onFailure {
            log(
                Log.WARN, TAG,
                "event=hook_error id=indicator_icon_color reason=post_failed source=$source"
            )
        }
    }

    /**
     * 图标位移：把 SplashScreenView 上的应用图标平移用户设定的偏移量。
     *
     * 指示器对齐时读的是图标的 on-screen 位置（含 translation），因此图标位移后
     * 指示器会跟着走，再叠加自身的 [INDICATOR_OFFSET_X] / [INDICATOR_OFFSET_Y]。
     */
    private fun applyIconOffset(splashScreenView: FrameLayout, source: String) {
        runCatching {
            val icon = findIconView(splashScreenView) ?: return
            val density = splashScreenView.resources.displayMetrics.density
            val dx = ICON_OFFSET_X * density
            val dy = -ICON_OFFSET_Y * density
            if (icon.translationX == dx && icon.translationY == dy) return
            icon.translationX = dx
            icon.translationY = dy
            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=icon_offset source=$source dx=$dx dy=$dy"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=icon_offset source=$source", it)
        }
    }

    /**
     * 找到 SplashScreenView 上的图标 View。
     *
     * 优先反射 `mIconView` 字段（AOSP 原生字段名）；部分 ROM 改过字段名，
     * 则退回遍历直接子 View 找第一个 ImageView。
     */
    private fun findIconView(splashScreenView: View): ImageView? {
        runCatching {
            var v: Class<*>? = splashScreenView.javaClass
            while (v != null && v != View::class.java) {
                val f = runCatching { v!!.getDeclaredField("mIconView") }.getOrNull()
                if (f != null) {
                    f.isAccessible = true
                    val iv = f.get(splashScreenView) as? ImageView
                    if (iv != null) return iv
                }
                v = v.superclass
            }
        }
        if (splashScreenView is android.view.ViewGroup) {
            for (i in 0 until splashScreenView.childCount) {
                val child = splashScreenView.getChildAt(i)
                if (child is ImageView) return child
            }
        }
        return null
    }

    
    private fun alignIndicator(
        parent: FrameLayout,
        target: View,
        iconView: View?,
        width: Int,
        height: Int,
        below: Boolean,
        what: String
    ) {
        if (iconView == null) {
            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=align_indicator target=$what reason=icon_view_null keep=center"
            )
            target.visibility = View.VISIBLE
            return
        }

        val density = parent.resources.displayMetrics.density
        val gap = (BELOW_ICON_GAP_DP * density).toInt()
        val dx = (INDICATOR_OFFSET_X * density).toInt()
        val dy = (-INDICATOR_OFFSET_Y * density).toInt()

        /** 按图标当前位置重设 target 的 margin。返回是否成功定位。 */
        fun applyAlign(why: String): Boolean = runCatching {
            if (iconView.width <= 0 || iconView.height <= 0) return false
            if (parent.width <= 0 || parent.height <= 0) return false
            val parentLoc = IntArray(2)
            val iconLoc = IntArray(2)
            parent.getLocationOnScreen(parentLoc)
            iconView.getLocationOnScreen(iconLoc)

            val cx = iconLoc[0] - parentLoc[0] + iconView.width / 2f
            val iconTop = iconLoc[1] - parentLoc[1]

            // below = true：水平对齐图标中心、垂直放到图标下方 [BELOW_ICON_GAP_DP] dp（加载条）；
            // below = false：完全居中于图标中心（几何色块）。
            // 最后叠加用户的指示器位移。
            val left = kotlin.math.round(cx - width / 2f).toInt() + dx
            val top = if (below) {
                kotlin.math.round((iconTop + iconView.height + gap).toFloat()).toInt() + dy
            } else {
                kotlin.math.round(iconTop + iconView.height / 2f - height / 2f).toInt() + dy
            }

            val lp = target.layoutParams as? FrameLayout.LayoutParams
            if (lp != null && lp.gravity == (Gravity.TOP or Gravity.LEFT) &&
                lp.leftMargin == left && lp.topMargin == top &&
                lp.width == width && lp.height == height
            ) {
                return true // 没变化，避免无谓的 requestLayout
            }
            target.layoutParams = FrameLayout.LayoutParams(width, height).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                leftMargin = left
                topMargin = top
            }
            target.visibility = if (exitAnimating) View.INVISIBLE else View.VISIBLE
            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=align_indicator target=$what why=$why left=$left top=$top " +
                    "size=${width}x$height parentWH=${parent.width}x${parent.height} " +
                    "iconWH=${iconView.width}x${iconView.height}"
            )
            true
        }.getOrDefault(false)

        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            runCatching { applyAlign("layout_change") }
        }
        iconView.addOnLayoutChangeListener(layoutListener)
        // 视图移除时注销，避免持有已回收的视图
        target.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                runCatching { iconView.removeOnLayoutChangeListener(layoutListener) }
            }
        })

        // preDraw 兜底：等首次布局完成（icon 尚未测量时 width/height 为 0）
        val observer = parent.viewTreeObserver
        if (!observer.isAlive) return
        var tries = 0
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                tries++
                val ok = runCatching { applyAlign("predraw") }.getOrDefault(false)
                // 定位成功，或等够 10 帧放弃（保持 CENTER）
                if (ok || tries >= 10) {
                    runCatching { parent.viewTreeObserver.removeOnPreDrawListener(this) }
                    if (!ok) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=hook_hit id=align_indicator target=$what " +
                                "reason=icon_not_laid_out keep=center"
                        )
                        if (!exitAnimating) target.visibility = View.VISIBLE
                    }
                }
                return true
            }
        })
    }

    /**
     * 莫奈取色：动态色的 primary（主强调色）。
     * 不用 background（与遮罩背景同色 = 完全看不见）。
     */
    private fun monetTint(appContext: android.content.Context): Int = runCatching {
        val dark = isDarkMode(appContext)
        val scheme = if (dark) {
            dynamicDarkColorScheme(appContext)
        } else {
            dynamicLightColorScheme(appContext)
        }
        val c = scheme.primary.toArgb()
        Color.argb(TINT_ALPHA, Color.red(c), Color.green(c), Color.blue(c))
    }.getOrDefault(Color.argb(TINT_ALPHA, 0xFF, 0xFF, 0xFF))

    
    private fun registerFinalIcon(bitmap: android.graphics.Bitmap) {
        // 自己拷一份：原 bitmap 的所有权在系统侧，我们不能持有它做异步读取
        val copy = runCatching {
            bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: return

        // 上一轮遗留的副本立刻释放，避免连续启动时位图堆积
        currentIconBitmap?.let { runCatching { it.recycle() } }
        currentIconBitmap = copy

        //   seed / 强调色在后台算（量化是 CPU 密集型，绝不能在主线程跑）
        ICON_COLOR_EXECUTOR.execute {
            val appContext = hostAppContext()
            val dark = appContext?.let { isDarkMode(it) } ?: false
            val seed = runCatching { iconSeedFromBitmap(copy) }.getOrNull()
            currentFinalIconSeedColor = seed
            val color = seed?.let { MonetColors.accentFromSeed(it, dark) }
            currentFinalIconAccentColor = color
            cseLog(
                Log.INFO, TAG,
                "event=final_icon_color " +
                    "seed=${seed?.let { "#" + Integer.toHexString(it) } ?: "none"} " +
                    "accent=${color?.let { "#" + Integer.toHexString(it) } ?: "none"} " +
                    "bg=${seed?.let { "#" + Integer.toHexString(MonetColors.backgroundFromSeed(it, dark, ICON_BG_TINT / 100f)) } ?: "none"} " +
                    "size=${copy.width}x${copy.height}"
            )
        }
    }

    /**
     * 从**最终图标位图**提取莫奈 seed（种子色）。
     *
     * 与 `paletteAccentFromBitmap` 的区别：
     * 取"面积最大色"后在 **HSV** 空间硬调饱和度 / 明度会感知不均匀，
     * 每个应用风格不一致，灰度图标还会被凭空染成一个怪色相；
     * 这里交给 [MonetColors.seedFromBitmap] 做**色相评分 + 感知均匀空间定色**，
     * 所有应用得到的是同一套调性、只色相不同的颜色。
     *
     * 透明像素处理：图标位图四角必然是透明的（圆角 / 自适应图标外框）。
     * 这里先按中心 80% 裁掉外圈，避免采到抗锯齿灰边。
     */
    private fun iconSeedFromBitmap(src: android.graphics.Bitmap): Int? = runCatching {
        if (src.width <= 0 || src.height <= 0) return@runCatching null

        // 中心裁剪：取中心 80% 区域，避开圆角外的透明像素与抗锯齿边缘
        val cropSize = (minOf(src.width, src.height) * 0.8f).toInt().coerceAtLeast(1)
        val x = (src.width - cropSize) / 2
        val y = (src.height - cropSize) / 2
        val cropped = if (cropSize >= minOf(src.width, src.height)) {
            src
        } else {
            runCatching { android.graphics.Bitmap.createBitmap(src, x, y, cropSize, cropSize) }
                .getOrNull() ?: src
        }
        val seed = MonetColors.seedFromBitmap(cropped)
        if (cropped !== src) runCatching { cropped.recycle() }
        seed
    }.getOrNull()

    /**
     * 从 Drawable 提取莫奈 seed：先在独立画布上安全采样，不动原 Drawable 任何状态。
     *
     * 注意：本方法**必须在后台线程调用**（量化是同步计算，会卡顿）。
     */
    private fun iconSeedFromDrawable(drawable: Drawable): Int? = runCatching {
        val bitmap = GraphicUtils.toSampleBitmap(drawable, 64) ?: run {
            log(Log.WARN, TAG, "event=hook_error id=morph_icon_color reason=sample_bitmap_null")
            return@runCatching null
        }
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            runCatching { bitmap.recycle() }
            return@runCatching null
        }
        val seed = MonetColors.seedFromBitmap(bitmap)
        // 采样位图用完即回收（这里是我们自己创建的副本，回收安全）
        runCatching { bitmap.recycle() }
        seed
    }.onFailure {
        log(Log.WARN, TAG, "event=hook_error id=morph_icon_color reason=quantize", it)
    }.getOrNull()

    /**
     * 移除图标：只隐藏 SplashScreenView 上的**应用图标**（由 [findIconView] 定位）。
     *
     * 不递归隐藏所有 ImageView —— 那会把底部品牌图一并隐藏，
     * 与「移除底部图片」（清 mBrandingImage）职责重叠，两者互相独立。
     *
     * @return 是否真的隐藏了图标
     */
    private fun hideIconView(splashScreenView: View): Boolean {
        val icon = findIconView(splashScreenView) ?: return false
        if (icon.visibility == View.GONE) return false
        icon.visibility = View.GONE
        return true
    }

    
    private fun installSplashViewAttachedHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass("android.window.SplashScreenView")
            // SplashScreenView 自己不一定 override onAttachedToWindow（ColorOS 上就没有），
            // 所以沿父类链往上找；但**绝不勾到 android.view.View**，否则 systemui 里
            // 每一个 View 的 attach 都会进 hook，开销不可接受。
            val methods = mutableListOf<java.lang.reflect.Method>()
            var cursor: Class<*>? = cls
            while (cursor != null && cursor.name != "android.view.View") {
                methods.addAll(
                    cursor.declaredMethods.filter {
                        it.name == "onAttachedToWindow" && it.parameterCount == 0
                    }
                )
                cursor = cursor.superclass
            }
            if (methods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=splash_view_attached reason=method_not_found note=fallback_to_build_hooks")
                return
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("splash_view_attached")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val result = chain.proceed()
                        // 最终 attach 出口只做作用域短路（防身份串台注入），
                        // 不清任何原生背景，系统原生 splash 原样保留。
                        if (splashScopeExcluded()) {
                            suppressNativeSplashBackground(chain.thisObject, "splash_view_attached")
                            return@intercept result
                        }
                        if (!fnGate()) return@intercept result
                        // 双保险：即便父类链回退勾到了中间类，也只在真 SplashScreenView 上装饰
                        if (!isSplashScreenView(chain.thisObject)) return@intercept result

                        applyIconDecor(cl, chain.thisObject, source = "attached")
                        result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=splash_view_attached " +
                    "target=android.window.SplashScreenView#onAttachedToWindow " +
                    "count=${methods.size} gate=live"
            )
        } catch (t: Throwable) {
            logHookFailure("splash_view_attached", t)
        }
    }

    
    /**
     * 是否为"标准自适应图标"—— 只有这类图标才适合套统一圆角外框。
     *
     * 判断：`AdaptiveIconDrawable` 本身，或包装链里含它（ColorOS 常用
     * `TransparentAdaptiveIconDrawable` / 各种 `WrapperDrawable` 包一层）。
     *
     * 其余形态（尤其 `BitmapDrawable` —— 主题商店异形图标的典型实现）
     * 一律视为**不规则图标**，保留其自身轮廓，不做方块化裁剪。
     */
    private fun isAdaptiveIconLike(drawable: Drawable): Boolean {
        var cur: Drawable? = drawable
        var guard = 0
        while (cur != null && guard++ < 6) {
            // 直接的 AdaptiveIconDrawable，或其子类 / ColorOS 的自适应包装类
            if (cur is android.graphics.drawable.AdaptiveIconDrawable) return true
            if (cur.javaClass.name.contains("Adaptive")) return true
            // 下钻一层通用包装（ColorOS 常用 XXXWrapperDrawable 包一层）
            cur = runCatching {
                val f = cur?.javaClass?.declaredFields?.firstOrNull {
                    Drawable::class.java.isAssignableFrom(it.type) &&
                        (it.name == "mDrawable" || it.name == "mWrappedDrawable" ||
                            it.name == "mDelegate" || it.name == "mIcon")
                }
                f?.isAccessible = true
                f?.get(cur) as? Drawable
            }.getOrNull()
        }
        return false
    }

    private fun drawIconRoundCorner(
        cl: ClassLoader,
        splashScreenView: Any?
    ) {
        if (splashScreenView !is FrameLayout) {
            log(Log.WARN, TAG, "event=hook_error id=draw_icon_round_corner reason=view_not_framelayout")
            return
        }
        val appContext = splashScreenView.context ?: hostAppContext()
        if (appContext == null) {
            log(Log.WARN, TAG, "event=hook_error id=draw_icon_round_corner reason=context_null")
            return
        }

        runCatching {
            val iconView = splashScreenView.javaClass.getDeclaredField("mIconView")
                .apply { isAccessible = true }
                .get(splashScreenView) as? ImageView ?: return

            val iconSize = appIconSize(cl)
            if (iconSize <= 0) return

            // 动态图标（IconAnimateListener 接口）不绘制圆角
            val drawable = iconView.drawable
            if (drawable != null &&
                drawable.javaClass.interfaces.any { it.name.contains("IconAnimateListener") }
            ) {
                return
            }

            //   异形 / 不规则图标**绝不裁剪**。
            //
            //   主题商店的异形图标（不规则轮廓，周围是透明区）最典型的实现就是
            //   BitmapDrawable —— 它的形状本身就是"图"，不是"方块里的内容"。
            //   对这种图标套圆角矩形裁剪，等于把不规则轮廓硬切成方块，
            //   用户会看到一圈**清晰的裁切圆角矩形框**。
            //   只有标准 AdaptiveIconDrawable 才是"内容 + 统一外框"的模型，
            //   裁剪它才符合预期。
            //
            //   注意：异形图标也可能被我们的透明包装套了一层外框（见
            //   TransparentAdaptiveIconDrawable），此时 `isAdaptiveIconLike`
            //   会误判为"自适应" —— 所以这里先按包装内前景的真实形态判一次。
            if (drawable is com.Nevkythera.ColorOSSplashScreenEvolution.wrapper
                    .TransparentAdaptiveIconDrawable && drawable.irregularForeground
            ) {
                cseLog(
                    Log.INFO, TAG,
                    "event=hook_hit id=draw_icon_round_corner decision=skip_irregular_icon " +
                        "wrapped=true class=${drawable.javaClass.simpleName}"
                )
                return
            }
            if (drawable != null && !isAdaptiveIconLike(drawable)) {
                cseLog(
                    Log.INFO, TAG,
                    "event=hook_hit id=draw_icon_round_corner decision=skip_irregular_icon " +
                        "class=${drawable.javaClass.simpleName}"
                )
                return
            }

            val cornerRate = iconRoundCornerRate / 100f
            iconView.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    val border = dp2px(appContext, 1.5f)
                    val w = (view.width - border * 2).coerceAtLeast(0)
                    val h = (view.height - border * 2).coerceAtLeast(0)
                    //   半径按 **View 实际尺寸**（而非系统 iconSize）计算：
                    //   图标被缩放时 View 尺寸 ≠ iconSize，用 iconSize 会让圆角
                    //   与实际矩形比例失衡，裁切边框更加明显。
                    val radius = minOf(w, h) * cornerRate
                    outline.setRoundRect(border, border, border + w, border + h, radius)
                }
            }
            iconView.clipToOutline = true
            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=draw_icon_round_corner iconSize=$iconSize rate=$cornerRate"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=draw_icon_round_corner", it)
        }
    }

    
    private fun installCacheTmpAttrsHook(cl: ClassLoader) {
        val appContext = hostAppContext()
        try {
            val cls = cl.loadClass(CLS_CONTENT_DRAWER)
            val methods = cls.declaredMethods.filter {
                it.name == CLS_GET_BG_COLOR_FROM_CACHE && it.parameterCount == 2
            }
            if (methods.isEmpty()) {
                // 宽松匹配：找不到精确签名就按名字匹配
                val loose = cls.declaredMethods.filter { it.name == CLS_GET_BG_COLOR_FROM_CACHE }
                if (loose.isEmpty()) throw NoSuchMethodException("$CLS_CONTENT_DRAWER#getBGColorFromCache")
                installCacheTmpAttrsLoose(cl, cls, loose, appContext)
                return
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("drawer_get_bg_color_from_cache")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val self = chain.thisObject
                        // 缓存 mTmpAttrs（供"跟随图标取色"fallback）
                        val attrs = runCatching {
                            val fTmpAttrs = self.javaClass.getDeclaredField("mTmpAttrs")
                                .apply { isAccessible = true }
                            fTmpAttrs.get(self).also { mTmpAttrsInstance = it }
                        }.getOrNull()
                        // 取原始背景色，再按配置决定是否替换
                        val raw = chain.proceed() as? Int
                        if (fnGate() && CHANGE_BG_COLOR_TYPE != BG_TYPE_NONE) {
                            getBackgroundColor(
                                    cl, appContext,
                                    splashIconOf(attrs)
                                        ?: appIconByPackage(appContext)
                                )?.let { color ->
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=hook_hit id=drawer_get_bg_color_from_cache " +
                                        "original=$raw decision=replace_bg -> $color"
                                )
                                return@intercept color
                            }
                        }
                        raw
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=drawer_get_bg_color_from_cache " +
                    "target=SplashscreenContentDrawer#getBGColorFromCache count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("drawer_get_bg_color_from_cache", t)
        }
    }

    private fun installCacheTmpAttrsLoose(
        cl: ClassLoader,
        cls: Class<*>,
        methods: List<Method>,
        appContext: android.content.Context?
    ) {
        methods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("drawer_get_bg_color_from_cache")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    refreshConfigSilently()
                    val self = chain.thisObject
                    val attrs = runCatching {
                        val fTmpAttrs = self.javaClass.getDeclaredField("mTmpAttrs")
                            .apply { isAccessible = true }
                        fTmpAttrs.get(self).also { mTmpAttrsInstance = it }
                    }.getOrNull()
                    val raw = chain.proceed() as? Int
                    if (fnGate() && CHANGE_BG_COLOR_TYPE != BG_TYPE_NONE) {
                        getBackgroundColor(
                                    cl, appContext,
                                    splashIconOf(attrs)
                                        ?: appIconByPackage(appContext)
                                )?.let { color ->
                            cseLog(
                                Log.INFO, TAG,
                                "event=hook_hit id=drawer_get_bg_color_from_cache " +
                                    "original=$raw decision=replace_bg -> $color"
                            )
                            return@intercept color
                        }
                    }
                    raw
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=drawer_get_bg_color_from_cache " +
                "target=SplashscreenContentDrawer#getBGColorFromCache count=${methods.size} (loose)"
        )
    }

    /**
     * 背景色替换已在 C 层 builder_build 里直接写 mThemeColor 完成（对齐真实 smali），
     * 这里无需单独的 createIconDrawable / setBackgroundColor hook。
     */

    
    /**
     * 从 `SplashscreenContentDrawer$SplashScreenWindowAttrs` 里取出**应用图标 Drawable**。
     *
     * 背景色 hook（`getBGColorFromCache`）比 `createIconBitmap`（→ [registerFinalIcon]）
     * 更早执行，此时 [currentFinalIconAccentColor] / [currentIconBitmap] 都还是空的；
     * 而 `mTmpAttrs.mSplashScreenIcon` 是系统在这一轮 splash 里已经解析好的**真实应用图标**，
     * 是这里最可靠的取色源。取不到就返回 null（上层会继续回退）。
     */
    private fun splashIconOf(attrs: Any?): Drawable? {
        if (attrs == null) return null
        return runCatching {
            val f = attrs.javaClass.getDeclaredField("mSplashScreenIcon").apply { isAccessible = true }
            f.get(attrs) as? Drawable
        }.getOrNull()
    }

    /**
     * 从 `SplashViewBuilder` 实例里取出**本轮启动的** [ActivityInfo]。
     *
     * 为什么不能只用 [currentPackageName]：那条全局状态只在 A 层
     * `makeSplashScreenContentView` 的 before 阶段写入，而
     * **`makeSimpleSplashScreenContentView`（简单启动画面）不走 A 层**
     * （反编译 `457de0`，它自己 new 一个 `SplashViewBuilder` 然后
     * `setWindowBGColor(v4)` 直接完事）。于是走这条路径的应用，
     * `currentPackageName` 还停在**上一个**启动的应用上 ——
     * 背景取色拿到上一个应用的图标色，表现就是"部分应用取色失败"，
     * 而加载条因为是在 View 挂载后才染色（那时全局状态已经是对的）所以正常。
     *
     * `SplashViewBuilder` 的构造函数第三个参数就是 `ActivityInfo`（见 `457ff8`），
     * 所以**按类型反射**取，不依赖任何字段名 —— 混淆后也不会失效。
     */
    private fun activityInfoOfBuilder(builder: Any?): ActivityInfo? {
        if (builder == null) return null
        var cls: Class<*>? = builder.javaClass
        while (cls != null && cls.name != "java.lang.Object") {
            val hit = cls.declaredFields.firstOrNull { f ->
                ActivityInfo::class.java.isAssignableFrom(f.type)
            }
            if (hit != null) {
                return runCatching {
                    hit.isAccessible = true
                    hit.get(builder) as? ActivityInfo
                }.getOrNull()
            }
            cls = cls.superclass
        }
        return null
    }

    /**
     * 按 [ActivityInfo] 现场向 PackageManager 要应用图标。
     *
     * 与 [appIconByPackage] 的区别：包名取自 **builder 自带**的 ActivityInfo，
     * 一定是本轮启动的应用，不受全局状态陈旧的影响。
     */
    private fun appIconFromActivityInfo(
        context: android.content.Context?,
        ai: ActivityInfo
    ): Drawable? {
        val ctx = context ?: return null
        val pkg = ai.packageName
        if (pkg.isNullOrBlank()) return null
        return runCatching { ctx.packageManager.getApplicationIcon(pkg) }
            .onFailure {
                log(Log.WARN, TAG, "event=icon_source source=pm_ai_icon result=fail pkg=$pkg", it)
            }.getOrNull()
    }

    /**
     * 兜底：按当前启动包名**现场**向 PackageManager 要应用图标。
     *
     * 前两级取色源（`mTmpAttrs.mSplashScreenIcon`、`currentIconDrawable`）都可能
     * 在特定时序下为空（系统清空缓存 / 跨生命周期竞态）。这里用包名直接问 PM，
     * 只要应用装在系统上就一定拿得到 —— 是「跟随图标取色」的最后一道保证。
     *
     * 只在需要时（前两级都为空）才调用，且失败一律返回 null，不影响主流程。
     */
    private fun appIconByPackage(context: android.content.Context?): Drawable? {
        val pkg = currentPackageName
        if (context == null || pkg.isBlank()) return null
        return runCatching {
            context.packageManager.getApplicationIcon(pkg)
        }.onSuccess {
            cseLog(
                Log.INFO, TAG,
                "event=icon_source source=pm_get_application_icon pkg=$pkg " +
                    "class=${it.javaClass.simpleName}"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=icon_source source=pm_get_application_icon result=fail pkg=$pkg", it)
        }.getOrNull()
    }

    /**
     * 背景色决策（唯一的出口）。
     *
     * 分支：
     *   - 跟随图标取色：取应用图标强调色 → 按莫奈规范"变淡"后作背景；取不到则回退莫奈；
     *   - 莫奈取色：直接取 `dynamicXxxColorScheme().background`；
     *   - 自定义颜色：读用户设定的十六进制色。
     */
    private fun getBackgroundColor(
        cl: ClassLoader,
        appContext: android.content.Context?,
        iconDrawable: Drawable? = null
    ): Int? {
        if (appContext == null) return null
        val dark = resolvedDark(appContext)

        return when (CHANGE_BG_COLOR_TYPE) {
            // ---- 跟随应用图标取色 ----
            //
            //   取色优先级（每一项产出的都是 **seed**，再由 [MonetColors] 统一派生背景色）：
            //     1) 传入的 iconDrawable —— **本轮确定**的图标：builder_build 给的是
            //        mTmpAttrs.mSplashScreenIcon，setWindowBGColor 给的是按 builder
            //        自带 ActivityInfo 向 PM 要的应用图标。绝不会是上一轮残留；
            //     2) currentFinalIconSeedColor —— createIconBitmap 在**最终像素**上算好
            //        （后台线程，此处只是读缓存）；
            //     3) currentIconBitmap —— 最终图标位图，现算；
            //     4) 按包名现场 getApplicationIcon —— 只要应用装在系统上就一定拿得到。
            //   四级都拿不到 → 回退莫奈（用户指定），保证视觉上始终是 Material You 风格。
            BG_TYPE_FROM_ICON -> {
                //
                //  ★ 顺序调整：传入的 iconDrawable **排在最前**。
                //    调用方（builder_build 的 mTmpAttrs.mSplashScreenIcon /
                //    setWindowBGColor 的 ActivityInfo 图标）拿到的都是**本轮确定**的图标，
                //    而下面那些全局缓存（currentFinalIconSeedColor / currentIconBitmap /
                //    currentIconDrawable）在不走 resetSplashState 的路径上可能是**上一轮的残留**。
                //    残留值一旦排在前面，就会盖住正确结果 —— 这是"部分应用取色失败"的直接原因。
                var srcTag = "icon"
                val seed = iconDrawable?.let {
                    runCatching { iconSeedFromDrawable(it) }.getOrNull()
                }?.also { srcTag = "icon_this_round" }
                    ?: currentFinalIconSeedColor?.also { srcTag = "final_pixel_seed" }
                    ?: currentIconBitmap?.let {
                        runCatching { iconSeedFromBitmap(it) }.getOrNull()
                    }?.also { srcTag = "final_bitmap" }
                    //
                    //   currentIconDrawable **不作为取色源**：它在不走
                    //   resetSplashState 的路径上（简单启动画面）就是上一轮的残留，
                    //   一旦命中就把本轮的正确色盖掉。包名兜底同样能覆盖它的场景，
                    //   而且包名已经由调用方用 builder 的 ActivityInfo 校正过。
                    ?: appIconByPackage(appContext)?.let {
                        runCatching { iconSeedFromDrawable(it) }.getOrNull()
                    }?.also { srcTag = "pm_by_package" }
                //
                //   关键：这里**永远产出颜色**，没有"取不到就回退莫奈"的静默分支。
                //   纯灰度图标（没有任何有彩像素）拿到的是莫奈默认蓝 seed ——
                //   这正是 Material You 对灰度壁纸的行为：给一套蓝色主题。
                val effectiveSeed = seed ?: MonetColors.DEFAULT_SEED
                val bg = MonetColors.backgroundFromSeed(effectiveSeed, dark, ICON_BG_TINT / 100f)
                cseLog(
                    Log.INFO, TAG,
                    "event=bg_color source=icon_from_app result=ok " +
                        "seed=#${Integer.toHexString(effectiveSeed)} " +
                        "hue=${MonetColors.hueOf(effectiveSeed).toInt()} " +
                        "color=#${Integer.toHexString(bg)} dark=$dark " +
                        "pkg=$currentPackageName " +
                        "seedSource=${if (seed == null) "monet_default" else srcTag}"
                )
                bg
            }
            // 莫奈取色
            BG_TYPE_FROM_MONET -> monetBackgroundOrNull(appContext, dark)
            // 自定义颜色
            BG_TYPE_FROM_CUSTOM -> {
                runCatching {
                    Color.parseColor(if (dark) CUSTOM_BG_COLOR_NIGHT else CUSTOM_BG_COLOR)
                }.getOrNull()
            }
            else -> null
        }
    }

    /**
     * 莫奈背景色：对齐参照项目 RestoreSplashScreen 自身 App 界面所用的动态背景色
     * （`dynamicXxxColorScheme().background`）。
     *
     * [BG_COLOR_MODE] 决定浅色 / 暗色 / 跟随系统；[systemDark] 是系统夜间模式的判定结果。
     */
    private fun monetBackgroundOrNull(
        appContext: android.content.Context,
        systemDark: Boolean
    ): Int? = runCatching {
        val base = when (BG_COLOR_MODE) {
            BG_MODE_LIGHT -> dynamicLightColorScheme(appContext).background.toArgb()
            BG_MODE_DARK -> dynamicDarkColorScheme(appContext).background.toArgb()
            else -> if (!systemDark)
                dynamicLightColorScheme(appContext).background.toArgb()
            else
                dynamicDarkColorScheme(appContext).background.toArgb()
        }
        // 与「跟随应用」共用「背景染色浓度」：以系统莫奈背景的色相为种子，
        // 按 ICON_BG_TINT 浓度重新派生亮度 / 彩度，使两档的染色浓度滑块行为一致。
        val color = MonetColors.backgroundFromSeed(base, systemDark, ICON_BG_TINT / 100f)
        cseLog(
            Log.INFO, TAG,
            "event=bg_color source=monet mode=$BG_COLOR_MODE dark=$systemDark " +
                "tint=$ICON_BG_TINT color=#${Integer.toHexString(color)}"
        )
        color
    }.onFailure {
        log(Log.WARN, TAG, "event=bg_color source=monet result=fail", it)
    }.getOrNull()

    /**
     * 背景色已由 [MonetColors.backgroundFromSeed] 直接产出 ——
     * 色相来自图标 seed，亮度 / 彩度在感知均匀的 CIELCh 空间里按 tonal palette 定死。
     *
     * 旧的 HSV "压饱和度到 0.10~0.22" 做法已废弃：HSV 感知不均匀，
     * 同一个饱和度在不同色相上观感天差地别，这正是"取出来的背景很奇怪"的根源。
     */

    /**
     * 「背景」页深浅模式解析：优先用 [BG_COLOR_MODE] 覆盖，否则跟随系统夜间模式。
     *
     * 跟随图标取色 / 莫奈取色共用；自定义颜色沿用系统判定（其有独立的浅/暗两套色值）。
     */
    private fun resolvedDark(appContext: android.content.Context): Boolean =
        when (BG_COLOR_MODE) {
            BG_MODE_LIGHT -> false
            BG_MODE_DARK -> true
            else -> isDarkMode(appContext)
        }

    // ---- 图标/背景 Hook 的辅助方法 ----

    /**
     * 每一次 Splash Screen 生命周期开始时清掉上一轮遗留的运行时状态。
     *
     * 参考实现是在 removeStartingWindow() 里 resetCache()；
     * 本模块把它提前到 makeSplashScreenContentView（A 层）的 before 阶段，
     * 与"取图标 → 缩小 → 圆角 → 背景"的调用顺序天然吻合。
     *
     * 图标相关的「全局单例缓存」（Drawable / Bitmap / 取色结果）在多窗口下
     * 会被第二个窗口清空 —— 它必须按 task 隔离，见 [iconCacheOwner]。这里只在
     * 换了一个 task 时才回收上一份，避免 A 小窗的图标被 B 小窗的 reset 抹掉。
     */
    private fun resetSplashState() {
        val owner = splashStateOwner()
        if (iconCacheOwner != owner) {
            // 换了归属：回收上一份缓存（Bitmap 必须显式 recycle，否则连续启动
            // 应用会在 SystemUI 进程里堆积位图 → 内存压力 → 卡顿）。
            currentIconBitmap?.let { runCatching { it.recycle() } }
            currentIconBitmap = null
            currentIconDrawable = null
            currentIconDominantColor = null
            currentFinalIconAccentColor = null
            currentFinalIconSeedColor = null
            iconCacheOwner = owner
        }
        currentIsNeedShrinkIcon = false
        iconShrinkApplied = false
        iconReplaced = false
        iconStateDecided = false
        iconDecorApplied = false
        // 上一轮粒子退出置的标记必须在这里清掉，否则之后每一轮的装饰层
        // （加载指示器 / 应用名称）都会因为“正在退出”而被永久隐藏。
        exitAnimating = false
        mTmpAttrsInstance = null
    }

    /**
     * 作用域门控 —— **每次 Hook 执行时动态求值**（对齐 SSA 分支的
     * `HookManager.defaultExecCondition = { isHooking && !exceptCurrentApp }`）。
     *
     * 不能把决策写进 FORCE_NATIVE 变量：早于锚点
     * （makeSplashScreenContentView）执行的 Hook 会读到上一轮 splash 的旧值，
     * 用户改完名单也可能读到旧决策；这里在消费点实时读 currentPackageName
     * 判作用域，配置与包名永远取当前最新值。
     */
    // 作用域外不压任何窗口类型（含 TYPE_NONE），见 hookIntReturning 说明。
    // 系统自己决定用 SNAPSHOT / WINDOWLESS / SPLASH_SCREEN / NONE 都原样保留。

    /**
     * 本轮应用是否被作用域**明确排除**（包名可靠且不在名单内）。
     *
     * `fnGate()` 为 false 的原因有很多（总开关关闭、包名未知、名单排除），
     * 这里只认「可靠包名 + 名单判定」这一种，避免拿不到包名时误伤正常
     * 接管的应用，也避免用户只是关掉总开关时反而去改系统原生行为。
     */
    private fun splashScopeExcluded(): Boolean {
        val pkg = currentPkgForGate().ifEmpty { splashResolvedPkg }
        if (pkg.isEmpty()) return false
        runCatching { refreshScopeConfigNow() }
        return !splashScopeAllows(pkg)
    }

    /**
     * **作用域外不抑制任何内容**，本函数只保留一条限流诊断日志。
     *
     * 若在这里把作用域排除应用的 SplashScreenView 清背景 / 设 GONE，
     * 配合类型层压 [TYPE_NONE] 想消掉「排除应用仍弹出原生 splash 遮罩」，
     * 但「不接管」的正确语义是让系统完整走原生流程：窗口类型、mThemeColor、
     * XML 预览背景、SplashScreenView 及其子 View 全部原样保留。主动熄灭反而
     * 造成「完全没有 splashscreen」，且覆盖不到的路径会残留模块自定义内容
     * （表现为「我们 hook 过的界面一闪」）。详见 [hookIntReturning] 的说明。
     *
     * 保留函数与各 builder 出口的调用点，是为了维持「作用域排除 → 提前短路」
     * 的结构：本轮身份串台时 `fnGate()` 可能误判接管，短路能阻止自定义图片 /
     * GIF / 视频被插进排除应用的启动窗口。短路处现在直接返回系统原结果。
     */
    private fun suppressNativeSplashBackground(view: Any?, from: String) {
        if (view !is View) return
        if (!splashScopeExcluded()) return
        if (pbHitLogged.add("scope_passthrough#$from")) {
            cseLog(
                Log.INFO, TAG,
                "event=scope_passthrough id=$from " +
                    "pkg=${currentPkgForGate().ifEmpty { splashResolvedPkg }} " +
                    "decision=keep_system_splash v=${CSE_VERSION}"
            )
        }
    }

    /**
     * 把系统强制垫上的纯白 ColorDrawable 底板改成透明，**保持
     * AdaptiveIconDrawable 结构不变**。
     *
     * 不把白色背景的 AdaptiveIconDrawable 整个换成
     * `TransparentAdaptiveIconDrawable(foreground, 1f)` 只留前景层：那样有
     * 两个致命副作用（「有些图标背景消失了，主体部分变小了」）：
     *  1. 图标**自身设计**的白色/浅色背景层被当成系统白底一并剥掉；
     *  2. 包装类按 FIT_CENTER 把前景重绘到整个 bounds，破坏了
     *     AdaptiveIconDrawable 的前景绘制契约（108dp 画布 / 72dp 可见区），
     *     前景相对可见区缩小 → 主体变小。
     *
     * 现在只调用 `ColorDrawable#setColor(TRANSPARENT)`：背景层还在、前景
     * bounds 与遮罩全都不动，系统后续出图的尺寸与原生严格一致。
     *
     * 注意：本函数**只允许**在 `wrapToAdaptiveIcon` 的出口兜底调用（且仅在
     * IconOptions 反射失败时），图标获取链路的其它出口一律不得改写 Drawable。
     */
    private fun stripThemeIconWhiteBackground(
        result: Any?,
        fallbackForeground: Drawable?,
        contentScale: Float,
        from: String
    ): Any? {
        val d = result as? Drawable ?: return result
        if (d !is android.graphics.drawable.AdaptiveIconDrawable) return result
        val bg = d.background as? android.graphics.drawable.ColorDrawable ?: return result
        val c = bg.color
        if (!isNearWhiteOpaque(c)) return result
        runCatching {
            val mutable = bg.mutate() as? android.graphics.drawable.ColorDrawable ?: bg
            mutable.setColor(Color.TRANSPARENT)
        }
        if (pbHitLogged.add("theme_icon_bg#$from")) {
            cseLog(
                Log.INFO, TAG,
                "event=theme_icon_bg id=$from color=#${Integer.toHexString(c)} " +
                    "decision=background_color_to_transparent keep_structure=yes v=${CSE_VERSION}"
            )
        }
        return d
    }

    /** 不透明近白判定（纯白底板 / 白色画布）。 */
    private fun isNearWhiteOpaque(c: Int): Boolean =
        Color.alpha(c) >= 250 && Color.red(c) >= 240 &&
            Color.green(c) >= 240 && Color.blue(c) >= 240

    /**
     * 系统给非自适应图标垫的底色。
     *
     * C17 反编译（`BaseIconFactory#wrapToAdaptiveIcon` /
     * `createBadgedIconBitmap`）实证只有两种：
     *  · `-1` = 0xFFFFFFFF **纯白**（IconOptions.wrapperBackgroundColor 默认值）；
     *  · `-16777216` = 0xFF000000 **纯黑**（isFullBleed 路径）。
     * 深色模式下 ROM 也可能把 wrapperBackgroundColor 设成黑，所以白黑都要认。
     *
     * 只认「不透明 + 无彩灰阶 + 两极」，彩色 / 半透明 / 图标自身的浅色背景
     * 一律不碰；配合调用点的「入参不是 AdaptiveIconDrawable」判据，
     * 可以做到零误伤。
     */
    private fun isSystemIconPlateColor(c: Int): Boolean {
        if (Color.alpha(c) < 250) return false
        val r = Color.red(c)
        val g = Color.green(c)
        val b = Color.blue(c)
        if (r != g || g != b) return false
        return r >= 245 || r <= 10
    }

    /**
     * 把系统给图标套上的纯白 / 纯黑底板改成透明。
     *
     * 用 `TransparentAdaptiveIconDrawable` **替换整个对象**并按
     * FIT_CENTER 重绘前景，因而剥掉了图标自带的背景层、还让主体变小
     * （用户 反馈）。这里只把 `AdaptiveIconDrawable.background` 那层
     * ColorDrawable 的颜色设成透明：
     *   · AdaptiveIconDrawable 对象不变 —— 108dp 画布 / mask / bounds 全部保持；
     *   · 前景 Drawable 不变 —— 不重绘、不缩放，主体尺寸完全不动；
     *   · 只认精确纯白 / 纯黑的不透明灰阶，图标自身的彩色或浅色背景不碰。
     *
     * 实证：色块颜色精确跟随 `wrapperBackgroundColor`
     * ，而 `createScaledBitmap` 位图四角是
     * 透明的（`corner=#0`）—— 说明色块是 Drawable / View 层叠加，
     * 不是烘进位图的像素，位图层的所有兜底都是空转。
     */
    private fun neutralizeAdaptiveIconPlate(d: Drawable?, from: String): Boolean {
        if (d !is android.graphics.drawable.AdaptiveIconDrawable) return false
        val bg = d.background as? android.graphics.drawable.ColorDrawable ?: return false
        val c = bg.color
        if (!isSystemIconPlateColor(c)) return false
        val ok = runCatching {
            bg.setColor(Color.TRANSPARENT)
            true
        }.getOrDefault(false)
        cseLog(
            Log.INFO, TAG,
            "event=icon_plate_neutralized id=$from " +
                "color=#${Integer.toHexString(c)} ok=$ok " +
                "fg=${d.foreground?.javaClass?.simpleName ?: "none"} v=${CSE_VERSION}"
        )
        return ok
    }

    /**
     * 把最终位图**四边连通**的系统纯色底板精确抠成透明。
     * 同时覆盖纯白 `0xFFFFFFFF`（IconOptions.wrapperBackgroundColor 默认 -1）
     * 与纯黑 `0xFF000000`（isFullBleed / getSystemBGColor 的硬编码值）。
     *
     * 为什么这一刀必须存在：实测把 IconOptions 写成透明后，日志
     * `plate=#0` 但屏幕上是纯黑且不受深色模式影响 —— 说明系统还有第二层
     * 不依赖 IconOptions 的纯黑底板。只在 Drawable 层改颜色永远修不掉
     * 已经烘进位图的色块，必须在位图出口处理。修好白底靠的就是
     * 这一层，删掉后色块立刻复现。
     *
     * 为什么不会误伤：
     * 系统底板的独有特征是**满铺矩形** —— 四个角与四条边的每个像素都是
     * 完全相同的、不透明的极端纯色。图标自带的白色/黑色背景几乎都是
     * 圆角、带边距、带渐变或阴影，四角必然是透明或不同色，因此四角
     * 一致性检查会直接排除它们。
     *
     * 剥离只从四条边向内蔓延，遇到第一个非该色像素即停，图标主体
     * （包括图标内部的白色/黑色元素）一律不动。
     */
    private fun stripSystemIconPlate(src: Bitmap): Bitmap? {
        val w = src.width
        val h = src.height
        if (w < 8 || h < 8 || w * h > 1024 * 1024) return null
        val px = runCatching {
            IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        }.getOrNull() ?: return null

        // 1) 四角必须是同一个精确的系统底板色
        val plate = px[0]
        if (!isSystemIconPlateColor(plate)) return null
        if (px[w - 1] != plate ||
            px[(h - 1) * w] != plate ||
            px[(h - 1) * w + w - 1] != plate
        ) return null

        // 2) 四条边逐像素：≥95% 与四角完全同色（抗锯齿/阴影图标在此被排除）
        var edge = 0
        var edgePlate = 0
        for (x in 0 until w) {
            for (y in intArrayOf(0, h - 1)) {
                edge++
                if (px[y * w + x] == plate) edgePlate++
            }
        }
        for (y in 0 until h) {
            for (x in intArrayOf(0, w - 1)) {
                edge++
                if (px[y * w + x] == plate) edgePlate++
            }
        }
        if (edge == 0 || edgePlate * 100 < edge * 95) return null

        // 3) 必须有足够的非底板内容，避免把空白/纯色图标整张清掉
        var nonPlate = 0
        for (c in px) if (c != plate) nonPlate++
        if (nonPlate < w * h / 50) return null

        // 4) 从四边向内连通剥离，遇第一个非底板像素即停
        val clear = BooleanArray(w * h)
        for (y in 0 until h) {
            val base = y * w
            var x = 0
            while (x < w && px[base + x] == plate) {
                clear[base + x] = true; x++
            }
            x = w - 1
            while (x >= 0 && px[base + x] == plate) {
                clear[base + x] = true; x--
            }
        }
        for (x in 0 until w) {
            var y = 0
            while (y < h && px[y * w + x] == plate) {
                clear[y * w + x] = true; y++
            }
            y = h - 1
            while (y >= 0 && px[y * w + x] == plate) {
                clear[y * w + x] = true; y--
            }
        }
        var cleared = 0
        for (i in px.indices) {
            if (clear[i]) { px[i] = Color.TRANSPARENT; cleared++ }
        }
        if (cleared == 0) return null
        val out = runCatching {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * 清掉系统给非自适应图标垫的纯白底板。
     *
     * 日志实证 `getIconExt` 出口是 `BitmapDrawable / adaptive=false /
     * bg=none` —— 白底既不在 AdaptiveIconDrawable 包装层，也不在
     * `mWrapperBackgroundColor`，而是系统在 `SplashScreenView` 侧后加的
     * 图标底板，或已经被烘进位图像素。这里在最终视图出口三层兜底：
     *  1) `mIconBackground` 字段（View / Drawable 两种形态）；
     *  2) 图标 `ImageView` 的纯白 `background`；
     *  3) `BitmapDrawable` 位图的四边白底（[stripSystemIconPlate]）。
     * 并把每层实际值写进日志，若仍未清除，下一条日志即可定位。
     */
    private fun clearWhiteIconPlate(root: Any?, from: String) {
        if (root !is View) return
        // 恢复 的视图层清理，但**不替换 Drawable 对象**。
        //   在最终视图出口做三件事：清 mIconBackground、清 ImageView
        //   底板、剥 AdaptiveIconDrawable 的纯色背景 —— 那一版用户确认完全
        //   修好；若改成纯诊断，色块会立刻复现。
        //   副作用（主体变小 / 图标背景消失）来自 用
        //   TransparentAdaptiveIconDrawable 整体替换 + FIT_CENTER 重绘；
        //   改用 [neutralizeAdaptiveIconPlate] 只改背景色。
        runCatching {
            val iconView = findIconView(root)
            val rootBg = root.background
            val rootBgColor = (rootBg as? android.graphics.drawable.ColorDrawable)?.color
            val bg = iconView?.background
            val bgClass = bg?.javaClass?.simpleName ?: "none"
            val bgColor = (bg as? android.graphics.drawable.ColorDrawable)?.color
            var drawable = iconView?.drawable
            val drawableClass = drawable?.javaClass?.simpleName ?: "none"

            // 1) SplashScreenView 上的 mIconBackground（ROM 可能是 View 或 Drawable）
            var fieldState = "absent"
            var c: Class<*>? = root.javaClass
            while (c != null && c != View::class.java) {
                val f = runCatching { c!!.getDeclaredField("mIconBackground") }.getOrNull()
                if (f != null) {
                    f.isAccessible = true
                    when (val v = f.get(root)) {
                        is View -> {
                            val vb = v.background as? android.graphics.drawable.ColorDrawable
                            if (vb != null && isSystemIconPlateColor(vb.color)) {
                                vb.setColor(Color.TRANSPARENT)
                                fieldState = "view_bg_transparent"
                            } else fieldState = "view_bg_keep"
                        }
                        is Drawable -> {
                            val vd = v as? android.graphics.drawable.ColorDrawable
                            if (vd != null && isSystemIconPlateColor(vd.color)) {
                                f.set(root, android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                                fieldState = "drawable_transparent"
                            } else fieldState = "drawable_keep"
                        }
                        else -> fieldState = "null_or_other"
                    }
                    break
                }
                c = c.superclass
            }

            // 2) 图标 ImageView 的纯白 / 纯黑 background
            var plateState = "none"
            if (bgColor != null && isSystemIconPlateColor(bgColor)) {
                (bg as? android.graphics.drawable.ColorDrawable)
                    ?.setColor(Color.TRANSPARENT)
                plateState = "cleared_${Integer.toHexString(bgColor)}"
            }

            // 3) 图标 Drawable 自带的纯色壳：只改背景色，保持结构 / 前景尺寸
            val wrapperState = if (
                neutralizeAdaptiveIconPlate(drawable, "theme_icon_plate/$from")
            ) "plate_transparent" else "keep"

            // 4) 位图兜底
            var bitmapState = "not_bitmap"
            val bmp = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (bmp != null && !bmp.isRecycled) {
                val cleaned = stripSystemIconPlate(bmp)
                if (cleaned != null && iconView != null) {
                    iconView.setImageDrawable(
                        android.graphics.drawable.BitmapDrawable(root.resources, cleaned)
                    )
                    bitmapState = "edge_plate_cleared"
                } else bitmapState = "no_edge_plate"
            }

            cseLog(
                Log.INFO, TAG,
                "event=theme_icon_plate id=$from " +
                    "rootBg=${rootBg?.javaClass?.simpleName ?: "none"} " +
                    "rootBgColor=#${rootBgColor?.let { Integer.toHexString(it) } ?: "none"} " +
                    "bg=$bgClass bgColor=#${bgColor?.let { Integer.toHexString(it) } ?: "none"} " +
                    "drawable=$drawableClass iconView=${iconView != null} " +
                    "field=$fieldState plate=$plateState wrapper=$wrapperState " +
                    "bitmap=$bitmapState v=${CSE_VERSION}"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=theme_icon_plate id=$from reason=failed", it)
        }
    }

    private fun fnGate(strictEmpty: Boolean = false): Boolean {
        if (!FORCE_NATIVE) return false
        // 多窗口下「当前包名」必须按线程/Cookie 取 —— 双小窗会并发建两个
        // 启动窗口，共用一个 currentPackageName 会出现「A 窗口按 B 的名单判定」，
        // 表现为作用域时不时失效，严重时两个窗口的移除流程互相踩踏。
        val pkg = currentPkgForGate()
        if (pkg.isEmpty()) {
            // 无包名上下文（提取失败，典型为跨应用跳转时 StartingWindowInfo
            //   的 ActivityInfo 因 hidden API 限制不可达，的 TaskInfo /
            //   ComponentName 兜底在此 ROM 仍 100% 失败）。
            //
            // strictEmpty = true 只给「窗口类型决策」类 hook 用（F 段 / J 段）：
            //   它们是「原生 splash 遮罩是否出现」的开关，黑名单模式下拿不到
            //   包名就必须保守不接管，否则会用来源应用 A 的陈旧身份把目标
            //   应用 B 改成 TYPE_SPLASH_SCREEN（用户看到的现象）。
            //   白名单模式保留历史兜底接管，避免误杀名单内应用。
            // strictEmpty = false（默认）：内容层 hook 保持历史「一律接管」兜底，
            //   它们的包名由 builder_build 的可靠 mActivityInfo 随后同步纠正，
            //   若在这里也收紧会让自定义图标/背景/文字整体失效。
            //
            // ★ 曾写成 `SCOPE_MODE != SCOPE_MODE_WHITELIST`，默认 blacklist
            //   下恒为 true，等于什么都没改；修正方向并限定适用范围。
            return if (strictEmpty) SCOPE_MODE == SCOPE_MODE_WHITELIST else true
        }
        // 门控处再确保一次配置新鲜 —— fnGate 的调用点分布在 splash 链路
        // 各处，有些早于锚点提取包名，若那时读的仍是缓存旧值就会出现
        // 「有时生效、有时不生效」的间歇性失效。
        refreshScopeConfigNow()
        return splashScopeAllows(pkg)
    }

    /**
     * 取「本次 Hook 调用所属的」包名。
     *
     * 优先级：
     *  ① 当前线程绑定的 splash 身份（[withSplashIdentity] 建立，最准确）；
     *  ② `mSplashScreenExecutor` 线程上的单槽（所有启动窗口都在这一条线程上建，
     *     同一时刻必有且只有一个 —— 用它即可让并发的两个 task 各判各的）；
     *  ③ 进程级旧字段，兼容其它线程上的调用点。
     */
    private fun currentPkgForGate(): String {
        splashIdentity.get()?.let { return it.pkg }
        val t = Thread.currentThread()
        val stored = splashExecutorPkg.get()
        if (stored != null && stored.first === t) return stored.second
        return currentPackageName
    }

    /**
     * 作用域判定 —— 当前应用是否由本模块接管 splashscreen。
     *
     * 白名单：包名在集合内才接管；黑名单：包名在集合内不接管。
     * 判定失败（集合为空等）按「接管」处理，保持无配置时的历史行为。
     *
     * 白名单模式下，[FORCE_SHOW_SPLASH_PACKAGES] 命中且功能开启时也算作用域内。
     * 理由：强制显示遮罩在 system_server 侧按自己的名单放行，若这里仍把该应用判为
     * 作用域外，用户会看到一个**未经模块美化**的原生遮罩，容易误判成 bug（对齐
     * 参考实现 ScopeRule.isExcept 的处理）。总开关关闭时该分支恒 false，
     * 的作用域语义完全不变。
     */
    private fun splashScopeAllows(pkg: String): Boolean = when (SCOPE_MODE) {
        SCOPE_MODE_WHITELIST -> pkg in SCOPE_PACKAGES ||
            (FORCE_SHOW_SPLASH_ENABLED && pkg in FORCE_SHOW_SPLASH_PACKAGES)
        else -> pkg !in SCOPE_PACKAGES
    }

    /**
     * →「应用获取 SplashScreen 界面」的独立判定 —— 当前应用是否被
     * `keep_splash_in_shell`（isCopyable → false）阻断。
     *
     * 语义修正（黑名单 = **阻止名单**，与模块总作用域的「豁免名单」相反）：
     *  - 黑名单（默认）：**仅勾选的应用被阻断**（拿不到 SplashScreenView），
     *    其余应用正常获取。空名单 = 谁都不阻断 = 功能关闭；
     *  - 白名单：**仅勾选的应用允许获取**，其余全部阻断（全量兜底「无法正常
     *    销毁 SplashScreen 界面的应用」时用这个模式 + 勾选常用应用即可）。
     */
    private fun splashAcquireBlocks(pkg: String): Boolean = when (SPLASH_ACQUIRE_SCOPE_MODE) {
        SCOPE_MODE_WHITELIST -> pkg !in SPLASH_ACQUIRE_SCOPE_PACKAGES
        else -> pkg in SPLASH_ACQUIRE_SCOPE_PACKAGES
    }

    /**
     * keep_splash_in_shell 专用门控。
     *
     * isCopyable 跑在 splash 拷贝链路上，与 builder_build 往往**不是同一线程**，
     * currentPkgForGate() 的 ThreadLocal 身份此时拿不到；而进程级 currentPackageName
     * 又可能被更早的 F 段失败提取清空。因此这里补一级：回退到
     * [splashResolvedPkg] —— 由 builder_build 的可靠 mActivityInfo 发布，跨线程可读、
     * 不被失败提取清空。这正是「阻止应用获取 SplashScreen 界面」在应用内跳转
     * 到另一个应用时失效的直接修法（hook 判断时机/身份归属问题）。
     */
    private fun splashAcquireGate(): Boolean {
        val inThread = currentPkgForGate()
        val pkg = inThread.ifEmpty { splashResolvedPkg }
        // 两条轨道都取不到包名时**不阻断** —— 黑名单模式下宁可放行也不能误杀
        // 未知上下文（isCopyable 只在 splash 拷贝链路上被调，正常都有包名身份）。
        if (pkg.isEmpty()) return false
        refreshScopeConfigNow()
        return splashAcquireBlocks(pkg)
    }

    /**
     * 作用域配置的**无节流**实时读取 —— 每轮 splash 锚点处强制走一次。
     *
     * refreshConfigSilently 有 80ms 节流且读的是整份配置；用户在 App 里改完
     * 白/黑名单后立刻启动应用，必须保证决策用的是最新值，所以这里单独读
     * scope 两个键（远程偏好读取很便宜，不做节流）。
     */
    private fun refreshScopeConfigNow() {
        runCatching {
            val prefs = cachedRemotePrefs ?: (getRemotePreferences(REMOTE_PREFS_NAME)?.also {
                cachedRemotePrefs = it
            }) ?: run {
                // 拿不到远程偏好（LSPosed 服务未就绪 / 绑定丢失）时，
                // 以往会**保留旧值**继续用 —— 表现就是「作用域时不时失效」
                // （名单还在内存里，但配置早已不是用户当前设置）。
                // 这里显式记一次日志，便于定位；值保持不变（宁可维持上一次
                // 已知结果，也不要回退成「全部接管」而突然改变用户观感）。
                if (scopePrefsFailCount++ % 20 == 0) {
                    cseLog(Log.WARN, TAG, "event=splash_scope result=no_prefs count=$scopePrefsFailCount")
                }
                return
            }
            val mode = prefs.getString(KEY_SCOPE_MODE, SCOPE_MODE_BLACKLIST)
                ?.takeIf { it == SCOPE_MODE_WHITELIST || it == SCOPE_MODE_BLACKLIST }
                ?: SCOPE_MODE_BLACKLIST
            val pkgs = prefs.getString(KEY_SCOPE_PACKAGES, "")
                ?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toHashSet()
                ?: HashSet()
            val changed = mode != SCOPE_MODE || pkgs != SCOPE_PACKAGES
            SCOPE_MODE = mode
            SCOPE_PACKAGES = pkgs
            // 同步刷新「应用获取 SplashScreen 界面」独立作用域。
            val acqMode = prefs.getString(KEY_SPLASH_ACQUIRE_SCOPE_MODE, SCOPE_MODE_BLACKLIST)
                ?.takeIf { it == SCOPE_MODE_WHITELIST || it == SCOPE_MODE_BLACKLIST }
                ?: SCOPE_MODE_BLACKLIST
            val acqPkgs = prefs.getString(KEY_SPLASH_ACQUIRE_SCOPE_PACKAGES, "")
                ?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toHashSet()
                ?: HashSet()
            SPLASH_ACQUIRE_SCOPE_MODE = acqMode
            SPLASH_ACQUIRE_SCOPE_PACKAGES = acqPkgs
            // 无节流路径同样刷新强制显示名单，保证白名单联动
            // （splashScopeAllows）用的是用户刚改过的值。
            FORCE_SHOW_SPLASH_ENABLED = prefs.getBoolean(KEY_FORCE_SHOW_SPLASH_ENABLED, false)
            FORCE_SHOW_SPLASH_PACKAGES = prefs
                .getString(KEY_FORCE_SHOW_SPLASH_PACKAGES, "")
                ?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toHashSet()
                ?: HashSet()
            FORCE_SHOW_SPLASH_REDUCE = prefs.getBoolean(KEY_FORCE_SHOW_SPLASH_REDUCE, true)
            if (changed) {
                scopeConfigVersion++
                cseLog(
                    Log.INFO, TAG,
                    "event=splash_scope result=config_sync mode=$mode size=${pkgs.size}"
                )
            }
        }
    }

    /**
     * 从 makeSplashScreenContentView 的参数里提取当前启动的应用包名。
     *
     * 预期签名：makeSplashScreenContentView(Context, StartingWindowInfo, int, Consumer)。
     * 加固 —— 依次尝试：
     *   ① args[1] 直接是 ActivityInfo；
     *   ② args[1].targetActivityInfo 字段（沿类层级向上找，兼容 ROM 子类）；
     *   ③ 遍历 args[1] 的全部字段找第一个 ActivityInfo 类型值；
     *   ④ 遍历整个 args 找 ActivityInfo 实例。
     * 任何一步拿到非空 packageName 即定案；全部失败按「接管」处理。
     */
    private fun extractCurrentPackageName(args: Array<Any?>) {
        runCatching {
            // 默认接管：提取失败（拿不到包名）时保持历史行为，本轮 Hook 全生效。
            // 这一行必须在这里 —— refreshConfigSilently 不重置
            // FORCE_NATIVE，若上一轮 splash 被作用域排除（FORCE_NATIVE=false），
            // 不重置会让下一轮无关应用也走系统默认。
            FORCE_NATIVE = true

            // 实时读作用域配置（用户改完名单立刻启动应用也要生效）。
            refreshScopeConfigNow()

            val activityInfo: ActivityInfo? = findActivityInfo(args.getOrNull(1))
                ?: args.firstNotNullOfOrNull { findActivityInfo(it) }
                ?: findLaunchPackageDeep(args)

            if (activityInfo != null && !activityInfo.packageName.isNullOrEmpty()) {
                currentPackageName = activityInfo.packageName
                // 把「本次构建属于哪个应用」绑到当前线程 / shell 执行器线程，
                // 之后所有 fnGate() 都按它判定，不会与并发的另一个启动窗口串味。
                bindSplashIdentity(activityInfo.packageName)
                // 作用域决策 —— 每一轮 splash 事件实时算一次 FORCE_NATIVE，
                // 白名单外/黑名单内的应用直接走系统默认（37 处 FORCE_NATIVE
                // 使用点不需要任何改动）。
                val allow = splashScopeAllows(currentPackageName)
                FORCE_NATIVE = allow
                cseLog(
                    Log.INFO, TAG,
                    "event=splash_scope package=$currentPackageName mode=$SCOPE_MODE " +
                        "allow=$allow size=${SCOPE_PACKAGES.size} via=extract v=${CSE_VERSION}"
                )
            } else {
                // /提取失败（跨应用跳转时 StartingWindowInfo 的 ActivityInfo
                // 因 hidden API 不可达）。清空**本轮** currentPackageName 与线程身份，
                // 避免沿用来源应用 A 的身份把黑名单目标应用 B 误判为接管；配合 
                // 修正后的 fnGate 空兜底（黑名单 → 不接管），早期窗口类型改写就不会
                // 把 SNAPSHOT 变成 TYPE_SPLASH_SCREEN —— 原生遮罩背景+大图标不出现。
                //
                // ★ 但**不清 splashResolvedPkg**：那是 builder_build 用可靠 mActivityInfo
                //   发布的进程级身份，专门给跨线程的 isCopyable 门控用，清了就会让
                //   「阻止应用获取 SplashScreen 界面」在跳转应用里失效。
                currentPackageName = ""
                unbindSplashIdentity()
                // 提取失败必须留痕，否则「不生效」永远查不出原因。
                // 但它是**每次启动窗口构建都会命中**的路径（日志里 88 条全是它），
                //   继续用 WARN 会把 LSPosed 日志刷爆、并连带拖慢 SystemUI 主线程。
                //   改成每 10 次留一条 WARN（带累计计数），其余降为 DEBUG。
                val n = scopeNoPkgCount.incrementAndGet()
                val line = "event=splash_scope result=no_pkg count=$n v=${CSE_VERSION} " +
                    "resolved=$splashResolvedPkg types=" +
                    args.joinToString(",") { it?.javaClass?.simpleName ?: "null" }
                if (n % 10 == 1L) cseLog(Log.WARN, TAG, line) else cseLog(Log.DEBUG, TAG, line)
            }
        }.onFailure {
            // 解析异常同样不能沿用上一轮身份去接管。
            currentPackageName = ""
            unbindSplashIdentity()
            log(Log.WARN, TAG, "event=package_info result=fail reason=extract v=${CSE_VERSION}", it)
        }
    }

    /**
     * **深度兜底**提取包名 —— 日志里 `event=splash_scope result=no_pkg` 反复出现，
     * 说明 `makeSplashScreenContentView(Context, StartingWindowInfo, …)` 的入参里
     * `ActivityInfo` 藏得比预想深（C17 把 StartingWindowInfo 又包了一层）。
     *
     * 逐层下钻（最多 3 层、总量有上限），只要碰到非 null 的 `packageName: String`
     * 或 `ApplicationInfo` 就收工。绝不抛异常，找不到返回 null 走「一律接管」。
     */
    private fun findLaunchPackageDeep(args: Array<Any?>): ActivityInfo? {
        val visited = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<Any, Boolean>()
        )
        var budget = 300
        var fieldGetDenied = 0

        fun wrap(pkg: String?): ActivityInfo? =
            if (pkg.isNullOrEmpty()) null else ActivityInfo().apply { packageName = pkg }

        // StartingWindowInfo.taskInfo → TaskInfo.topActivity 是框架 @hide
        // 字段，模块 classloader 未豁免时 getDeclaredFields()/f.get() 会被拦，
        // 这正是 /反复补白名单仍 100% no_pkg 的原因。但 TaskInfo /
        // Intent / ActivityRecord 的 toString() 通常仍会输出
        //   topActivity=ComponentInfo{com.foo.bar/com.foo.bar.MainActivity}
        //   / cmp=com.foo.bar/.MainActivity / packageName=com.foo.bar
        // toString() 是公开方法，不受 hidden API 限制 —— 作为字段反射之外的
        // 独立兜底，按「目标应用」优先级取（跳转场景 topActivity 才是 B）。
        val toStringPatterns = listOf(
            Regex("""topActivity=ComponentInfo\{([a-zA-Z][a-zA-Z0-9_.]*)/"""),
            Regex("""realActivity=ComponentInfo\{([a-zA-Z][a-zA-Z0-9_.]*)/"""),
            Regex("""cmp=([a-zA-Z][a-zA-Z0-9_.]*)/"""),
            Regex("""ComponentInfo\{([a-zA-Z][a-zA-Z0-9_.]*)/"""),
            Regex("""packageName=([a-zA-Z][a-zA-Z0-9_.]*)""")
        )

        fun fromToString(obj: Any?, clsName: String): ActivityInfo? {
            if (obj == null) return null
            // 只对「任务/启动信息容器」做 toString 提取，避免对 ContextImpl、
            // Drawable 等无关对象误取到框架类名。
            val container = clsName.contains("TaskInfo") ||
                clsName.contains("StartingWindowInfo") ||
                clsName.contains("ActivityRecord") ||
                clsName.contains("Intent") ||
                clsName.contains("ComponentName") ||
                clsName.contains("ActivityInfo") ||
                clsName.contains("Splash")
            if (!container) return null
            val s = runCatching { obj.toString() }.getOrNull() ?: return null
            if (s.length < 8 || s.startsWith("$clsName@")) return null
            for (re in toStringPatterns) {
                val g = re.find(s)?.groupValues?.getOrNull(1) ?: continue
                if (!g.contains('.')) continue
                if (pbHitLogged.add("pkg_via_tostring")) {
                    cseLog(Log.INFO, TAG, "event=pkg_probe result=ok via=toString sample=$s v=${CSE_VERSION}")
                }
                return wrap(g)
            }
            return null
        }

        fun look(obj: Any?, depth: Int): ActivityInfo? {
            if (obj == null || budget-- <= 0) return null
            if (!visited.add(obj)) return null
            if (obj is String) return null
            val cls = obj.javaClass
            val clsName = cls.name
            if (cls.isPrimitive || clsName.startsWith("java.") ||
                clsName.startsWith("android.util.Sparse") ||
                cls == Class::class.java || cls == ClassLoader::class.java
            ) return null
            // 直接是 ActivityInfo / ApplicationInfo / ComponentName
            if (obj is ActivityInfo) return obj
            if (obj is android.content.pm.ApplicationInfo) return wrap(obj.packageName)
            if (obj is android.content.ComponentName) return wrap(obj.packageName)
            fromToString(obj, clsName)?.let { return it }
            if (depth >= 3) return null
            var c: Class<*>? = cls
            var levels = 0
            while (c != null && levels++ < 4) {
                for (f in c.declaredFields) {
                    if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
                    val t = f.type
                    if (t.isPrimitive) continue
                    val nameLc = f.name.lowercase()
                    // 不只靠类型名白名单 —— ROM 把 TaskInfo 包成子类或
                    // 包装类时类型名可能不匹配，补字段名启发式；同时统计
                    // f.get() 被拦次数，下一轮日志能直接确认 hidden API 现状。
                    val interested = t == ActivityInfo::class.java ||
                        t == android.content.pm.ApplicationInfo::class.java ||
                        t.name == "android.content.TaskInfo" ||
                        t.name.endsWith("TaskInfo") ||
                        t.name == "android.content.ComponentName" ||
                        t.name.endsWith("ComponentName") ||
                        t.name == "android.window.StartingWindowInfo" ||
                        t.name.endsWith("StartingWindowInfo") ||
                        t.name.contains("ActivityRecord") ||
                        nameLc.contains("taskinfo") ||
                        nameLc.contains("activityinfo") ||
                        nameLc == "realactivity" ||
                        nameLc == "topactivity" ||
                        nameLc == "baseactivity" ||
                        nameLc == "baseintent" ||
                        nameLc == "intent" ||
                        nameLc.contains("component")
                    if (!interested) continue
                    val v = runCatching {
                        f.isAccessible = true
                        f.get(obj)
                    }.getOrElse {
                        fieldGetDenied++
                        null
                    } ?: continue
                    if (v is ActivityInfo && !v.packageName.isNullOrEmpty()) return v
                    if (v is android.content.pm.ApplicationInfo) return wrap(v.packageName)
                    look(v, depth + 1)?.let { return it }
                }
                c = c.superclass
            }
            return null
        }

        args.forEach { a -> look(a, 0)?.let { return it } }
        // 深度/预算提前耗尽时，再对顶层入参本身补一次 toString 兜底。
        args.firstNotNullOfOrNull { fromToString(it, it?.javaClass?.name ?: "") }
            ?.let { return it }
        if (fieldGetDenied > 0 && pbHitLogged.add("pkg_field_get_denied")) {
            cseLog(
                Log.WARN, TAG,
                "event=pkg_probe result=field_get_denied count=$fieldGetDenied v=${CSE_VERSION} " +
                    "note=hidden_api_restricted"
            )
        }
        return null
    }

    /** 从任意对象里挖 ActivityInfo：本体 → targetActivityInfo 字段 → 首个 ActivityInfo 类型字段。 */
    private fun findActivityInfo(obj: Any?): ActivityInfo? {
        if (obj == null) return null
        if (obj is ActivityInfo) return obj
        var cls: Class<*>? = obj.javaClass
        var depth = 0
        while (cls != null && depth++ < 4) {
            for (f in cls.declaredFields) {
                if (f.type != ActivityInfo::class.java && f.type != android.content.pm.ApplicationInfo::class.java) continue
                runCatching {
                    f.isAccessible = true
                    when (val v = f.get(obj)) {
                        is ActivityInfo -> return v
                        is android.content.pm.ApplicationInfo ->
                            return ActivityInfo().apply {
                                applicationInfo = v
                                packageName = v.packageName
                            }
                    }
                }
            }
            cls = cls.superclass
        }
        return null
    }

    /**
     * 获取宿主 App 的 Context（用于 packageManager / 动态取色）。
     *
     * 注意：`android.app.ActivityThread` 是 Android 的 hidden API（@hide），
     * 不在公开的 android.jar 里，**编译期无法直接引用**，必须用反射调用：
     *   ActivityThread.currentApplication()
     * 这是 Xposed 模块获取宿主 Context 的标准做法。
     */
    private fun hostAppContext(): android.content.Context? = runCatching {
        val activityThread = Class.forName("android.app.ActivityThread")
        val method = activityThread.getDeclaredMethod("currentApplication")
        method.isAccessible = true
        method.invoke(null) as? android.content.Context
    }.getOrNull()

    /** 判断当前系统是否深色模式。 */
    private fun isDarkMode(context: android.content.Context): Boolean =
        (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** 获取 SplashScreen 图标的标准尺寸（starting_surface_icon_size）。 */
    private fun appIconSize(cl: ClassLoader): Int = runCatching {
        val appResources = hostAppContext()?.resources ?: return 0
        val resId = appResources.getIdentifier(
            "starting_surface_icon_size", "dimen", "android"
        )
        if (resId != 0) appResources.getDimensionPixelSize(resId) else 0
    }.getOrDefault(0)

    /** dp 转 px（用于圆角 outline 的 border 计算）。 */
    private fun dp2px(context: android.content.Context, dp: Float): Int =
        (dp * context.resources.displayMetrics.density + 0.5f).toInt()

    // ==================== E2. 粒子退出动画（替换原生 ripple 退出动画）
    //
    //   SplashScreenExitAnimationUtils 有两个 startAnimations 重载，**均返回 void**：
    //     startAnimations(int, ViewGroup, ...)  ← 14 参，唯一汇合点（12 参版内部转调它）
    //   14 参版：p0=animationType，p1=ViewGroup(splashScreenView)，p12=AnimatorListener。
    //   方法体只是在 `type == 1 ? createFadeOutAnimation : createRadialVanishSlideUpAnimator`
    //   之后 `animator.start()`。
    //
    //   传入的 AnimatorListener 其实就是 SplashScreenExitAnimation 自己，它的
    //   onAnimationEnd 只做 `reset()`（隐藏 splash + 触发移除窗口的回调），
    //   **完全不用它的 Animator 参数**。于是可以：
    //     1) 不创建 / 不启动原生动画；
    //     2) 自己播粒子；
    //     3) 粒子播完手动调一次 listener.onAnimationEnd(null) —— splash 正常消失。
    //   返回 null 是安全的（原方法返回 void）。
    //
    //   优先级取 PRIORITY_HIGHEST：必须**先于** E 层的 ripple 强制钩子执行，
    //   这样粒子模式下 E 层根本不会被调用（我们直接 return null 不 proceed）。

    private fun installExitParticleHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_EXIT_ANIM_UTILS)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "startAnimations" &&
                    m.parameterCount >= 2 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_EXIT_ANIM_UTILS#startAnimations(int, ...)")
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("exit_particle")
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        // 系统开始执行退出动画 → 通知自定义动画层进入 EXIT 段。
                        // 层不存在时是一次空表遍历，不影响既有粒子 / ripple 链路。
                        SplashAnimHost.requestExit(chain.args.getOrNull(1))
                        // 自定义粒子模式：整屏粒子接管退出动画
                        // 与 E 段同口径，作用域外 / 身份丢失的应用不播粒子。
                        if (fnGate(strictEmpty = true) && !splashScopeExcluded() &&
                            EXIT_ANIM_MODE != EXIT_MODE_DEFAULT
                        ) {
                            val args = chain.args
                            val host = args.getOrNull(1) as? ViewGroup
                            if (host != null) {
                                val listener = args.getOrNull(12)
                                    as? android.animation.Animator.AnimatorListener
                                if (playParticleExit(host, listener)) {
                                    // 已接管：不调用原生动画（原方法返回 void，null 安全）
                                    return@intercept null
                                }
                            }
                        }
                        chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=exit_particle " +
                    "target=SplashScreenExitAnimationUtils#startAnimations " +
                    "count=${methods.size} priority=HIGHEST"
            )
        } catch (t: Throwable) {
            logHookFailure("exit_particle", t)
        }
    }

    /**
     * 自定义动画层的兜底回收 hook + 前置组件初始化。
     *
     * 层自身 override 了 onDetachedFromWindow 会释放资源，这里再在宿主出口
     * 显式 detach 一次：某些 ROM 走的是 view 迁移 / 复用路径，子 View 未必
     * 收到 detach 回调，双保险避免 Bitmap / frame callback 泄漏。
     *
     * 与 I3 一样沿父类链找方法，**绝不勾到 android.view.View**；
     * 配置全关时 hook 装上但每次都直接 proceed（空表查询，无分配）。
     */
    private fun installCustomAnimDetachHook(cl: ClassLoader) {
        SplashAnimHost.versionTag = CSE_VERSION.toString()
        SplashAnimHost.diagnostics = { msg -> cseLog(Log.INFO, TAG, msg) }
        SplashAnimRegistry.registerBuiltIns()
        try {
            val cls = cl.loadClass("android.window.SplashScreenView")
            val methods = mutableListOf<java.lang.reflect.Method>()
            var cursor: Class<*>? = cls
            while (cursor != null && cursor.name != "android.view.View") {
                // 只勾 SplashScreenView 自身及 ROM 的子类；**绝不勾到 framework 的
                // View / ViewGroup / FrameLayout**，否则 SystemUI 里每一个 ViewGroup
                // 的 detach 都会进 hook，白白多一次子树遍历。
                if (!cursor.name.startsWith("android.view.")) {
                    methods.addAll(
                        cursor.declaredMethods.filter {
                            it.name == "onDetachedFromWindow" && it.parameterCount == 0
                        }
                    )
                }
                cursor = cursor.superclass
            }
            if (methods.isEmpty()) {
                cseLog(
                    Log.INFO, TAG,
                    "event=install_hook result=skip id=custom_anim_detach " +
                        "reason=method_not_found note=layer_self_release " +
                        "registered=${SplashAnimRegistry.ids().size} v=${CSE_VERSION}"
                )
                return
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("custom_anim_detach")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        // 配置全关（默认）时连子树遍历都不做，保证零额外开销。
                        if (!CUSTOM_ANIM_CONFIG.anyEnabled ||
                            !isSplashScreenView(chain.thisObject)
                        ) {
                            return@intercept chain.proceed()
                        }
                        SplashAnimHost.detach(chain.thisObject)
                        chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=custom_anim_detach " +
                    "target=android.window.SplashScreenView#onDetachedFromWindow " +
                    "count=${methods.size} registered=${SplashAnimRegistry.ids().size} " +
                    "config=${CUSTOM_ANIM_CONFIG.anyEnabled} v=${CSE_VERSION}"
            )
        } catch (t: Throwable) {
            logHookFailure("custom_anim_detach", t)
        }
    }

    // ================================================================ 最小遮罩显示时长（SystemUI 侧主实现）
    //
    // 为什么改到这里：
    //   system_server 的 `StartingSurface#remove(ZZ)` 在 ColorOS 上**从不被调用**
    //   （日志实证：189 次 splash 创建、0 次命中），所以旧 hook 形同虚设。
    //   真正的移除入口在 shell：`StartingWindowRecordManager#removeWindow(info, immediately)`
    //   —— 它是 SplashWindowRecord / WindowlessSplashWindowCreator$SplashWindowRecord /
    //   SnapshotRecord 等所有 record 类型的**共用出口**。
    //
    // 为什么能拿到"开始显示的时刻"：
    //   各 record 构造时都记了 `mCreateTime = SystemClock.uptimeMillis()`，
    //   这正是"遮罩已显示多久"的正确起点（比 system_server 侧的近似值准）。
    //
    // 为什么保证结束动画不丢：
    //   本 hook 只在 removeWindow **入口**把整次调用顺延，不改写 info 里的任何字段；
    //   放行后照常走 record.removeIfPossible → playRevealAnimation → applyExitAnimation，
    //   原生 ripple / 粒子链路完整保留。
    //
    // 防重复：同一 task 在"等待放行"期间，后续重复的 removeWindow 一律吞掉，
    //   避免多次重放造成重复移除 / 闪烁。

    /** taskId → 已安排的放行时刻（uptimeMillis）；用于去重。 */
    private val minSplashHoldPending =
        java.util.concurrent.ConcurrentHashMap<Int, Long>()

    /** 已排过"重放失败兜底"的 taskId，避免无限重试。 */
    private val minSplashHoldRetry =
        java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    /** 最近一次进入 `removeWindow` 的 manager 实例（只用于判定视图是否还在）。 */
    @Volatile
    private var minSplashHoldManager: Any? = null

    /** 反射缓存的 `StartingWindowRecord.mCreateTime` 字段（各 record 类型共用同一名字）。 */
    @Volatile
    private var minSplashHoldCreateTimeField: java.lang.reflect.Field? = null

    private fun installMinSplashHoldShellHook(cl: ClassLoader) {
        val cls = runCatching { cl.loadClass(CLS_STARTING_WINDOW_RECORD_MANAGER) }.getOrNull()
        if (cls == null) {
            log(
                Log.WARN, TAG,
                "event=install_hook result=skip code=CSE-SIG-001 " +
                    "id=min_splash_hold_shell target=$CLS_STARTING_WINDOW_RECORD_MANAGER"
            )
            return
        }
        // 只匹配 `removeWindow(StartingWindowRemovalInfo, boolean)` 这一个重载
        // （类里还有 removeWindow(int)，不能误伤 —— 后者走 this.removeWindow(info, true)，
        //  最终仍会经过本方法，所以漏掉它不影响功能）。
        val method = cls.declaredMethods.firstOrNull { m ->
            m.name == "removeWindow" && m.parameterCount == 2 &&
                m.parameterTypes[0].name == "android.window.StartingWindowRemovalInfo" &&
                m.parameterTypes[1] == Boolean::class.javaPrimitiveType
        }
        if (method == null) {
            logHookFailure(
                "min_splash_hold_shell",
                NoSuchMethodException("$CLS_STARTING_WINDOW_RECORD_MANAGER#removeWindow(info,ZZ)")
            )
            return
        }

        method.isAccessible = true
        hook(method)
            .setId("min_splash_hold_shell")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                refreshConfigSilently()
                // 作用域外 / 身份丢失的应用不推迟移除，走系统原生收尾。
                if (!fnGate(strictEmpty = true) || splashScopeExcluded() ||
                    !MIN_SPLASH_SHOW_ENABLED
                ) {
                    return@intercept chain.proceed()
                }
                val self = chain.thisObject
                minSplashHoldManager = self
                val info = chain.args.getOrNull(0)
                if (info == null) return@intercept chain.proceed()
                // StartingWindowRemovalInfo.taskId 是 public int（反编译确认），
                // 但仍走反射读取以防未来字段被改名/隐藏。
                val taskId = runCatching {
                    fieldUp(info.javaClass, "taskId")?.getInt(info) ?: -1
                }.getOrDefault(-1)
                if (taskId <= 0) return@intercept chain.proceed()

                // 【双小窗】同时存在多个待放行的 task 时，说明用户正在拉第二个
                //   窗口（分屏 / 自由窗口）。此时**必须立刻放开所有等待**：
                //   我们是靠「推迟 removeWindow + 稍后重放」实现最小显示时长的，
                //   而重放依赖 shell 的单线程执行器与 record 表的一致性。两个
                //   task 同时挂起时，任一方在重放前被系统抢先移除，另一方就会
                //   在失效 record 上重放 → record 表错乱 → SystemUI 崩溃/卡死。
                //   宁可少等这一轮的几十毫秒，也不能把 SystemUI 拖下水。
                val pendingOthers = minSplashHoldPending.keys.filter { it != taskId }
                if (pendingOthers.isNotEmpty()) {
                    pendingOthers.forEach { other ->
                        minSplashHoldPending.remove(other)
                        minSplashHoldRetry.remove(other)
                    }
                    cseLog(
                        Log.WARN, TAG,
                        "event=hook_hit id=min_splash_hold_shell " +
                            "decision=multiwindow_abort task=$taskId released=${pendingOthers.size}"
                    )
                    return@intercept chain.proceed()
                }

                // 已在等待放行 → 吞掉重复调用（防重复移除 / 闪烁）
                if (minSplashHoldPending.containsKey(taskId)) {
                    cseLog(
                        Log.INFO, TAG,
                        "event=hook_hit id=min_splash_hold_shell " +
                            "decision=drop_duplicate task=$taskId"
                    )
                    return@intercept null
                }

                val createTime = recordCreateTimeOf(self, taskId)
                val age = if (createTime > 0L) {
                    android.os.SystemClock.uptimeMillis() - createTime
                } else {
                    -1L
                }
                cseLog(
                    Log.INFO, TAG,
                    "event=hook_hit id=min_splash_hold_shell decision=check " +
                        "task=$taskId ageMs=$age holdMs=$MIN_SPLASH_SHOW_MS"
                )
                // 拿不到创建时刻，或已显示够久 → 原样放行（保证结束动画正常）
                if (createTime <= 0L || age >= MIN_SPLASH_SHOW_MS) {
                    return@intercept chain.proceed()
                }

                //   关键：必须把"重放"投递回**当前这次调用所在的 Looper**。
                //   `removeWindow` 跑在 shell 的 `mSplashScreenExecutor`（单线程）上，
                //   而 `mStartingWindowRecords`（SparseArray）不是线程安全的。
                //   早先版本用 SystemUI 主线程 Handler 重放 → 跨线程操作该数组，
                //   一旦推迟时间较长（主线程早已空闲、shell executor 时序也走远），
                //   重放就会踩到错乱的记录状态 → **遮罩再也移不掉**（用户实测：
                //   "调多大都没用，到点也不结束"）。改用捕获的当前 Looper 后，
                //   重放与首次调用处于同一线程，状态一致。
                //
                //   二次加固：即使同线程，`mStartingWindowRecords` 里的 record
                //   也可能在我们等待期间被系统以别的路径清掉（例如 5s 后的
                //   lambda$5、或 task 被回收）。因此这里：
                //     · 取不到 Looper 时**放弃推迟**，直接放行 —— 宁可少等，绝不卡死；
                //     · 重放后**复核** record 是否已消失，没消失就短周期重试（有上限）；
                //     · 全程同一 Looper，不跨线程。
                val looper = android.os.Looper.myLooper()
                if (looper == null) {
                    cseLog(
                        Log.WARN, TAG,
                        "event=hook_error id=min_splash_hold_shell " +
                            "reason=no_looper task=$taskId decision=proceed_now"
                    )
                    return@intercept chain.proceed()
                }
                val handler = android.os.Handler(looper)
                val delay = MIN_SPLASH_SHOW_MS - age
                val a0 = chain.args.getOrNull(0)
                val a1 = chain.args.getOrNull(1)
                minSplashHoldPending[taskId] =
                    android.os.SystemClock.uptimeMillis() + delay
                cseLog(
                    Log.INFO, TAG,
                    "event=hook_hit id=min_splash_hold_shell decision=hold " +
                        "task=$taskId ageMs=$age holdMs=$MIN_SPLASH_SHOW_MS delayMs=$delay"
                )

                //   挂起点兜底看门狗 —— 补上最大的一个空洞。
                //   推迟期间 removeIfPossible **一次都没跑**，因此上面两条看门狗（
                //   remove_if_possible / apply_exit_animation）都不会武装。而重放存在
                //   多条「主动放弃」路径：release_gone（record 不在表里）、
                //   abort_view_gone（视图判定已消失）、重试用尽。任一条命中，
                //   这一轮移除就彻底没人接手 → 启动窗口永久挂着（用户实测到的现象）。
                //   这里在挂起的同时就武装：到点根视图还挂着，就用 immediately=true
                //   同步摘掉。延时 = 剩余保持时长 + 动画宽限 + 重试窗口余量。
                runCatching {
                    val holdRoot = rootViewOf(self, taskId)
                    val holdRecord = recordOf(self, taskId)
                    if (holdRoot != null && holdRecord != null && a0 != null) {
                        val watchdogDelay = delay + SPLASH_WATCHDOG_HOLD_EXTRA_MS
                        if (armSplashWatchdog(watchdogDelay) {
                                runCatching {
                                    if (!splashWindowStillShown(holdRoot)) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=splash_watchdog result=already_removed via=hold " +
                                                "task=$taskId root=${holdRoot.javaClass.simpleName} " +
                                                "attached=${holdRoot.isAttachedToWindow}"
                                        )
                                        return@runCatching
                                    }
                                    cseLog(
                                        Log.WARN, TAG,
                                        "event=splash_watchdog result=force_remove via=hold " +
                                            "task=$taskId root=${holdRoot.javaClass.simpleName}"
                                    )
                                    forceRemoveSplashRecord(holdRecord, a0, holdRoot)
                                }
                            }
                        ) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=splash_watchdog result=armed via=hold task=$taskId " +
                                    "delayMs=$watchdogDelay"
                            )
                        }
                    }
                }.onFailure {
                    cseLog(
                        Log.WARN, TAG,
                        "event=splash_watchdog result=arm_fail via=hold task=$taskId " +
                            "msg=${it.javaClass.simpleName}"
                    )
                }

                //   重放动作（在捕获到的同一 Looper 上执行）。返回 true = 记录已消失
                //   （遮罩移除完成），false = 记录仍在（需要重试）。
                fun replayOnce(attempt: Int) {
                    minSplashHoldPending.remove(taskId)
                    // **先确认还活着，再检查是否已经不需要我们插手**。
                    //   前提是 record 真的被移除。另一种同样常见但易忽略的
                    //   情况是：遮罩已经被系统用别的路径撤掉了（视图 detach /
                    //   task 直接被销毁），此时再 invoke 一次 removeWindow 就是
                    //   在已失效的 record 上重复移除 —— 双小窗下两个窗口的移除
                    //   流程交替，这种二次移除极易把 record 表打乱，SystemUI 随后
                    //   崩溃或彻底卡死（用户反馈的「拉第二个小窗就崩」）。
                    val stillThere = recordCreateTimeOf(self, taskId) > 0L
                    if (!stillThere) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=hook_hit id=min_splash_hold_shell " +
                                "decision=release_gone task=$taskId attempt=$attempt"
                        )
                        minSplashHoldRetry.remove(taskId)
                        return
                    }
                    if (splashViewGoneOf(taskId)) {
                        // 视图已不在（已被移除），继续重放只会重复移除。
                        cseLog(
                            Log.INFO, TAG,
                            "event=hook_hit id=min_splash_hold_shell " +
                                "decision=abort_view_gone task=$taskId attempt=$attempt"
                        )
                        minSplashHoldRetry.remove(taskId)
                        return
                    }
                    val ok = runCatching { method.invoke(self, a0, a1) }
                        .onFailure { t ->
                            cseLog(
                                Log.WARN, TAG,
                                "event=hook_error id=min_splash_hold_shell " +
                                    "reason=release_failed msg=${t.message} " +
                                    "task=$taskId attempt=$attempt"
                            )
                        }.isSuccess
                    cseLog(
                        Log.INFO, TAG,
                        "event=hook_hit id=min_splash_hold_shell " +
                            "decision=release task=$taskId attempt=$attempt ok=$ok"
                    )
                    //   复核：若记录仍在（例如首次重放时 record 状态尚未允许移除），
                    //   短周期重试，最多 MIN_SPLASH_HOLD_MAX_RETRY 次，绝不无限循环。
                    //   次数从 25 降到 [MIN_SPLASH_HOLD_MAX_RETRY_V347]，并且
                    //   每次失败都重新确认 record 还属于我们这个 task —— 双小窗下
                    //   重试窗口拉得太长，会盖住另一个窗口的完整生命周期。
                    if (recordCreateTimeOf(self, taskId) > 0L &&
                        !splashViewGoneOf(taskId) &&
                        attempt < MIN_SPLASH_HOLD_MAX_RETRY
                    ) {
                        handler.postDelayed({ replayOnce(attempt + 1) }, MIN_SPLASH_HOLD_RETRY_MS)
                    } else {
                        minSplashHoldRetry.remove(taskId)
                        cseLog(
                            Log.INFO, TAG,
                            "event=hook_hit id=min_splash_hold_shell " +
                                "decision=release_done task=$taskId attempt=$attempt"
                        )
                    }
                }

                minSplashHoldRetry.add(taskId)
                handler.postDelayed({ replayOnce(1) }, delay)
                return@intercept null
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=min_splash_hold_shell " +
                "target=$CLS_STARTING_WINDOW_RECORD_MANAGER#removeWindow(info,ZZ)"
        )
    }

    /**
     * 取某个 task 当前启动窗口 record 的构造时刻（`mCreateTime`）。
     *
     * record 从 `thisObject.mStartingWindowRecords`（SparseArray，静态字段）里按 taskId 取；
     * `mCreateTime` 沿继承链找（不同 record 类型的字段都叫这个名字）。
     * 任一环节缺失都返回 0（调用方据此原样放行，不会卡住）。
     */
    private fun recordCreateTimeOf(manager: Any?, taskId: Int): Long = runCatching {
        if (manager == null) return@runCatching 0L
        val records = fieldUp(manager.javaClass, "mStartingWindowRecords")?.get(manager)
            as? android.util.SparseArray<*> ?: return@runCatching 0L
        val record = records.get(taskId) ?: return@runCatching 0L
        var f = minSplashHoldCreateTimeField
        if (f == null || f.declaringClass != record.javaClass) {
            f = fieldUp(record.javaClass, "mCreateTime")?.also { minSplashHoldCreateTimeField = it }
        }
        f?.getLong(record) ?: 0L
    }.getOrDefault(0L)

    /**
     * 按 taskId 取当前 record 对象（拿不到返回 null）。
     *
     * 与 [recordCreateTimeOf] 共用同一套字段解析，仅供看门狗使用。
     */
    private fun recordOf(manager: Any?, taskId: Int): Any? = runCatching {
        if (manager == null) return@runCatching null
        val records = fieldUp(manager.javaClass, "mStartingWindowRecords")?.get(manager)
            as? android.util.SparseArray<*> ?: return@runCatching null
        records.get(taskId)
    }.getOrNull()

    /** 取某个 task 的启动窗口**根视图**（`mRootView`，即真正的 WM 窗口内容）。 */
    private fun rootViewOf(manager: Any?, taskId: Int): View? = runCatching {
        val record = recordOf(manager, taskId) ?: return@runCatching null
        fieldUp(record.javaClass, "mRootView")?.get(record) as? View
    }.getOrNull()

    /**
     * 该 task 的启动窗口视图是否**已经不在**了。
     *
     * 用来避免在「遮罩已被系统用别的路径撤掉」时继续重放 removeWindow ——
     * 对已失效的 record 重复移除，是双小窗下把 shell record 表搞乱、进而
     * 拖崩 SystemUI 的最短路径。
     *
     * 判定方式（任一成立即认为已消失）：
     *   · 记录表里已经没有这个 task；
     *   · 记录上的 `mSplashScreenView`（无窗口模式是 `mWindowlessSplashScreenView`）
     *     为 null 或 `isAttachedToWindow == false`。
     * 拿不到字段时保守返回 false（沿用旧行为：继续按 record 判定）。
     */
    private fun splashViewGoneOf(taskId: Int): Boolean = runCatching {
        val mgr = minSplashHoldManager ?: return@runCatching false
        val records = fieldUp(mgr.javaClass, "mStartingWindowRecords")?.get(mgr)
            as? android.util.SparseArray<*> ?: return@runCatching false
        val record = records.get(taskId) ?: return@runCatching true
        // C17 的 SplashscreenWindowCreator$SplashWindowRecord 里字段实际叫
        //   **mSplashView**（见 removeIfPossible：`iget-object v3, mSplashView`），
        //   上面的 `mSplashScreenView` 在窗口化路径上恒命中不到，于是这里恒返回
        //   false —— 属于「继续重放」的安全方向，保留原样即可。
        //
        //   但必须补一条更硬的判据：**根视图还挂着就没算移除完**。
        //   reset() 只有在 `mSplashScreenView.isAttachedToWindow()` 为真时才跑
        //   finishCallback，所以完全可能出现「splash 视图已 detach、根视图仍挂
        //   在 WM 上」的中间态。此时若据此判定“已消失”而放弃重放，启动窗口就
        //   永远留在屏幕上了。
        val rootView = fieldUp(record.javaClass, "mRootView")
            ?.let { runCatching { it.get(record) }.getOrNull() } as? View
        // 统一走 [splashWindowStillShown] —— 它除了 isAttachedToWindow
        // 还会交叉验证 WindowManagerGlobal.mViews，是"系统是否还挂着这个窗口"
        // 的权威来源；`parent != null` 对根视图恒为 false（根视图挂在
        // ViewRootImpl 上，mParent 为空），等于漏判了一层。
        if (rootView != null && splashWindowStillShown(rootView)) {
            return@runCatching false
        }
        for (name in arrayOf("mSplashScreenView", "mWindowlessSplashScreenView", "mStartingWindowView", "mSplashView")) {
            val f = fieldUp(record.javaClass, name) ?: continue
            val v = runCatching { f.get(record) }.getOrNull() ?: continue
            return@runCatching (v is View) && !v.isAttachedToWindow
        }
        false
    }.getOrDefault(false)

    /**
     * 判断启动窗口**是否真的还挂在窗口管理器上**（看门狗的唯一判据）。
     *
     * 的判据是 `isAttachedToWindow || parent != null`（任一成立 = 还在），
     * 实测**恒为真**，导致大量误报 force_remove：
     * ```
     * event=splash_watchdog result=force_remove via=apply_exit_animation
     *   view=SplashScreenView attached=false
     * ```
     * 根因：**View 从窗口 detach 之后，`parent` 引用不会被清空** ——
     * `ViewGroup.removeView()` 才清 mParent，而单纯的窗口 detach（
     * `WindowManagerGlobal.removeView` → `dispatchDetachedFromWindow`）只把
     * mAttachInfo 置空、把 `isAttachedToWindow()` 变成 false，子视图的 parent
     * 字段原封不动。于是 `parent != null` 在整个退出动画期间都不可能为假，
     * 看门狗到点必然认为"窗口还在"，对**已经正常移除**的窗口再打一遍
     * removeWindowInner / WMG.removeView。
     *
     * 正确判据只有一条：**沿 parent 链上溯到根视图，看系统是否还持有它**。
     *  1. 根视图 `isAttachedToWindow()` → 还在；
     *  2. 否则交叉验证 `WindowManagerGlobal.mViews` —— 这张表才是"系统是否还
     *     挂着这个窗口"的权威来源（`removeWindowInner` 的最后一步正是从它里
     *     面删掉根视图）。
     */
    private fun splashWindowStillShown(view: View): Boolean = runCatching {
        val root = viewRootOf(view)
        if (root.isAttachedToWindow) return@runCatching true
        val held = wmgHoldsRootView(root)
        // 【保守兜底】拿不到权威答案时**认定窗口还在**。
        //   在这里返回 false（"已移除"），结果 WMG 反射一旦不可用
        //   （字段名变化 / hidden API 拦截）就恒判已移除 → 看门狗永远
        //   already_removed、一次都不 force → 遮罩永久挂在屏幕上
        //   （用户实测「一直不会消失」）。宁可多摘一次（removeWindowInner
        //   对已摘窗口是幂等空转），也绝不能该摘不摘。
        held ?: true
    }.getOrDefault(true)

    /**
     * 沿 parent 链上溯到**窗口真正的根视图**。
     *
     * ⚠️ 这是 force 兜底路径的边界：`view.parent as? View ?: view`
     * 对根视图不成立 —— 根视图的 parent 是 **ViewRootImpl**
     * （它**不是** View 子类），`as? View` 恒为 null，于是 fallback 成
     * `removeView(SplashScreenView)`。SplashScreenView 从来不在
     * `WindowManagerGlobal.mViews` 里（表里只有根视图），这一步必然抛
     * IllegalArgumentException 被 runCatching 吞掉 —— 日志上显示
     * `force_remove` 成功，实际**窗口一动没动**，大图标和背景色块原样留在
     * 屏幕上（正是用户反馈的现象）。
     */
    private fun viewRootOf(view: View): View {
        var root = view
        var guard = 0
        while (guard++ < 32) {
            val p = root.parent
            if (p is View) root = p else break
        }
        return root
    }

    /**
     * 反射检查 `WindowManagerGlobal.mViews`（系统当前挂着的所有窗口根视图）
     * 是否仍持有该根视图。
     *
     * @return true=仍挂着 / false=已摘掉 / **null=无从判断**（反射不可用，
     *         调用方必须按保守方向处理，见 [splashWindowStillShown]）。
     */
    private fun wmgHoldsRootView(root: View): Boolean? = runCatching {
        val cls = Class.forName("android.view.WindowManagerGlobal")
        val inst = cls.getMethod("getInstance").invoke(null)
        val f = cls.getDeclaredField("mViews").apply { isAccessible = true }
        val views = f.get(inst) as? MutableCollection<*> ?: return null
        views.contains(root)
    }.onFailure { t ->
        // 记一次就够，避免刷屏
        if (pbHitLogged.add("wmg_probe_fail")) {
            cseLog(
                Log.WARN, TAG,
                "event=wmg_probe result=unavailable msg=${t.javaClass.simpleName}"
            )
        }
    }.getOrNull()

    // ================================================================
    // 遮罩移除兜底看门狗
    // ================================================================

    /** 看门狗是否已武装过（只用于日志降噪）。 */
    @Volatile
    private var splashWatchdogArmedCount = 0

    /**
     * 在当前 Looper 上挂一个延时兜底任务。
     *
     * 必须投递回**当前调用所在的 Looper**：`mStartingWindowRecords` 是 SparseArray，
     * 不是线程安全的，跨线程操作会把 record 表打乱（历史上这正是「遮罩再也移不掉」
     * 的成因）。拿不到 Looper 时直接不武装 —— 宁可少一层兜底，也不能引入跨线程风险。
     */
    private fun armSplashWatchdog(delayMs: Long, action: () -> Unit): Boolean {
        val looper = android.os.Looper.myLooper() ?: return false
        android.os.Handler(looper).postDelayed(action, delayMs)
        splashWatchdogArmedCount++
        return true
    }

    /**
     * 最后手段：绕过 shell 的 record 流程，直接用 `WindowManagerGlobal` 摘掉窗口。
     *
     * 全反射实现，不产生编译期依赖；若该隐藏 API 被拦截（模块类加载器未获豁免），
     * 抛出的异常由调用方 [runCatching] 吞掉，不会拖累任何正常流程。
     */
    private fun detachViewViaWindowManagerGlobal(view: View) {
        val cls = Class.forName("android.view.WindowManagerGlobal")
        val inst = cls.getMethod("getInstance").invoke(null)
        cls.getMethod("removeView", View::class.java, java.lang.Boolean.TYPE)
            .invoke(inst, view, java.lang.Boolean.FALSE)
    }

    /** 释放启动窗口的动画 leash（`removeWindowInner` 的职责之一）。 */
    private fun releaseSplashLeash(leash: Any?) {
        val sc = leash as? android.view.SurfaceControl ?: return
        runCatching { if (sc.isValid) sc.release() }
    }

    /**
     * 兜底动作 ①（记录级）：用 `removeIfPossible(info, immediately=true)` 强制同步移除。
     *
     * `immediately=true` 是 C17 上**必然同步移除**的分支（见常量区注释），
     * 不依赖动画、不依赖 finishCallback，也不受 playRevealAnimation 影响 ——
     * 因此即使我们自己的 force_reveal_anim 钩子在重入时又把该字段置回 true，
     * 也不会把流程带回异步路径。
     */
    private fun forceRemoveSplashRecord(record: Any, info: Any, rootView: View) {
        val removeIfPossible = runCatching {
            record.javaClass.declaredMethods.firstOrNull { m ->
                m.name == "removeIfPossible" && m.parameterCount == 2 &&
                    m.parameterTypes[1] == Boolean::class.javaPrimitiveType
            }?.apply { isAccessible = true }
        }.getOrNull()

        runCatching { removeIfPossible?.invoke(record, info, java.lang.Boolean.TRUE) }
            .onFailure { t ->
                cseLog(
                    Log.WARN, TAG,
                    "event=splash_watchdog result=record_remove_throw " +
                        "msg=${t.javaClass.simpleName}:${t.message}"
                )
            }

        // 判据统一走 [splashWindowStillShown]（parent 在 detach 后不清空，
        // 不能拿 parent 判存亡，详见该函数注释）。
        if (!splashWindowStillShown(rootView)) return

        // 同步分支没能摘掉（极端情况）→ 手动补一遍 removeWindowInner 的三个动作
        runCatching { rootView.visibility = View.GONE }
        runCatching {
            releaseSplashLeash(fieldUp(info.javaClass, "windowAnimationLeash")?.get(info))
        }
        runCatching { detachViewViaWindowManagerGlobal(rootView) }
            .onFailure { t ->
                cseLog(
                    Log.WARN, TAG,
                    "event=splash_watchdog result=wmg_detach_fail " +
                        "msg=${t.javaClass.simpleName}"
                )
                // 同上 —— 摘不掉就把整棵树藏起来，杜绝原生内容残留。
                runCatching { hideSplashContent(rootView) }
            }
    }

    /**
     * 兜底动作 ②（视图级）：直接跑 `applyExitAnimation` 传进来的 finish 回调。
     *
     * finish 就是 `() -> removeWindowInner(creator, mRootView, info, ...)`，是框架
     * 自己的收尾入口（会释放 leash + GONE + 摘视图）。重复调用是安全的：
     * removeWindowInner 内部对 IllegalArgumentException 有 catch，且窗口已摘掉时
     * 再跑一次只是空转。
     */
    private fun forceRemoveSplashView(view: View, finish: Runnable?, leash: Any?) {
        runCatching { view.visibility = View.GONE }
        runCatching { releaseSplashLeash(leash) }
        runCatching { finish?.run() }

        // 同上 —— 判存亡只看根视图是否还挂在 WMG 上。
        if (!splashWindowStillShown(view)) return
        // finish 没能摘掉 → 自己摘根视图（**必须上溯到真正的根视图**，
        // 直接拿 view.parent 拿到的是 ViewRootImpl，详见 [viewRootOf] 注释）。
        val root = viewRootOf(view)
        runCatching { root.visibility = View.GONE }
        runCatching { detachViewViaWindowManagerGlobal(root) }
            .onFailure { t ->
                cseLog(
                    Log.WARN, TAG,
                    "event=splash_watchdog result=wmg_view_detach_fail " +
                        "msg=${t.javaClass.simpleName}"
                )
                // 【大图标/背景色块残留兜底】连根视图都摘不掉时，最后退一步：
                // 把整棵视图树藏起来。模块自己的装饰层（加载条等）有
                // exitAnimating 联动会被隐藏，原生的大图标与背景色块却完全
                // 依赖「窗口被摘掉」这一条路 —— 这一步失败它们就常驻屏幕，
                // 正是用户反馈「只销毁了模块自定义功能，大图标和背景色块没销毁」。
                // 藏起来之后即使窗口还在，屏幕上也什么都不剩。
                runCatching { hideSplashContent(root) }
            }
    }

    /**
     * 兜底隐藏启动窗口里的**原生内容**（大图标 + 背景色块）。
     *
     * 只在「根视图摘不掉」的极端兜底路径上调用（正常流程永远走不到），
     * 因此无条件隐藏是安全的 —— 此时窗口本就该消失了。
     */
    private fun hideSplashContent(root: View) {
        root.visibility = View.GONE
        root.background = null
        if (root !is android.view.ViewGroup) return
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i) ?: continue
            runCatching { hideSplashContent(child) }
        }
    }

    /**
     * 探针：记录 `applyExitAnimation` 被调用时“遮罩已显示多久”。
     *
     * ⚠️ 这里**只打日志，不做任何推迟**：在此用 `postDelayed` 延后调用以实现
     * “最小遮罩显示时长”会让推迟路径走不完移除流程，**所有应用都卡在遮罩上**。
     */
    private fun installExitAnimProbe(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_CONTENT_DRAWER)
            val methods = cls.declaredMethods.filter {
                it.name == "applyExitAnimation" && it.parameterCount == 6
            }
            if (methods.isEmpty()) {
                log(Log.WARN, TAG, "event=install_hook result=skip code=CSE-SIG-001 id=exit_anim_delay")
                return
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("exit_anim_delay")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        val args = chain.args
                        // 探针：记录遮罩已显示多久（供后续实现“最小显示时长”时定位用）。
                        //
                        // ⚠️ 在此 `postDelayed` 延后 applyExitAnimation 实现“最小显示时长”会
                        //    导致**所有应用都卡在遮罩上**（推迟路径没能走完移除流程）。
                        //    这里**只有日志，始终原样执行**，不做任何推迟。
                        runCatching {
                            val createTime = (args.getOrNull(4) as? Long) ?: 0L
                            cseLog(
                                Log.INFO, TAG,
                                "event=exit_anim_probe id=apply_exit_animation " +
                                    "ageMs=${android.os.SystemClock.uptimeMillis() - createTime} " +
                                    "holdEnabled=$MIN_SPLASH_SHOW_ENABLED " +
                                    "holdMs=$MIN_SPLASH_SHOW_MS"
                            )
                        }
                        // 异步移除路径的兜底看门狗。
                        //   applyExitAnimation 一旦被调用，窗口的移除就完全押在
                        //   SplashScreenExitAnimation#reset() 上；只要动画中途出意外
                        //   （异常 / 动画器没跑完 / 结束时视图已 detach），
                        //   finishCallback 永不执行 → 启动窗口永久挂着。
                        //   这里记下 finish 回调，到点若窗口还在就直接跑它收尾。
                        // 作用域外 / 身份丢失的应用由系统自行收尾，不武装看门狗。
                        if (fnGate(strictEmpty = true) && !splashScopeExcluded()) {
                            val view = args.getOrNull(0) as? View
                            val finish = args.getOrNull(3) as? Runnable
                            val leash = args.getOrNull(1)
                            if (view != null && finish != null) {
                                // 【reset 短路兜底 —— 本轮问题的正解】
                                //   见 [SPLASH_RESET_SHORTCIRCUIT_MS] 的完整推导：
                                //   SplashScreenView 被 copySplashScreenView 转移给
                                //   应用后，系统侧 `isAttachedToWindow()` 为 false，
                                //   `reset()` 于是既不 GONE 也不跑 finishCallback ——
                                //   启动窗口就再也没人摘了。现象与用户反馈完全一致：
                                //     · 模块装饰层（挂在 SplashScreenView 上）随之不可见
                                //       → 「我们改的东西完美移除了」；
                                //     · 原生图标与背景属于启动窗口本身 → 「没被移除」；
                                //     · reset 短路导致动画收尾缺席 → 「结束动画没播放」。
                                //   这里不等 6s，用短延时直接判死：attached 为假就是断了。
                                if (!view.isAttachedToWindow) {
                                    cseLog(
                                        Log.WARN, TAG,
                                        "event=splash_exit_short_circuit " +
                                            "view=${view.javaClass.simpleName} attached=false " +
                                            "reason=reset_will_skip_finish"
                                    )
                                    armSplashWatchdog(SPLASH_RESET_SHORTCIRCUIT_MS) {
                                        runCatching {
                                            if (!splashWindowStillShown(view)) {
                                                cseLog(
                                                    Log.INFO, TAG,
                                                    "event=splash_watchdog result=already_removed " +
                                                        "via=reset_short_circuit"
                                                )
                                                return@runCatching
                                            }
                                            cseLog(
                                                Log.WARN, TAG,
                                                "event=splash_watchdog result=force_remove " +
                                                    "via=reset_short_circuit " +
                                                    "root=${viewRootOf(view).javaClass.simpleName}"
                                            )
                                            // finish = ExternalSyntheticLambda0 →
                                            // removeWindowInner(mRootView, info, true)，
                                            // 是框架自己的收尾入口，绕过 reset 直接跑。
                                            forceRemoveSplashView(view, finish, leash)
                                        }
                                    }
                                }
                                if (armSplashWatchdog(splashWatchdogDelay()) {
                                        runCatching {
                                            if (!splashWindowStillShown(view)) {
                                                cseLog(
                                                    Log.INFO, TAG,
                                                    "event=splash_watchdog result=already_removed " +
                                                        "via=apply_exit_animation " +
                                                        "view=${view.javaClass.simpleName} " +
                                                        "attached=${view.isAttachedToWindow} " +
                                                        "wmg=${wmgHoldsRootView(viewRootOf(view))}"
                                                )
                                                return@runCatching
                                            }
                                            cseLog(
                                                Log.WARN, TAG,
                                                "event=splash_watchdog result=force_remove " +
                                                    "via=apply_exit_animation " +
                                                    "view=${view.javaClass.simpleName} " +
                                                    "attached=${view.isAttachedToWindow}"
                                            )
                                            forceRemoveSplashView(view, finish, leash)
                                        }
                                    }
                                ) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=splash_watchdog result=armed via=apply_exit_animation " +
                                            "delayMs=${splashWatchdogDelay()}"
                                    )
                                }
                            }
                        }
                        chain.proceed()
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=exit_anim_delay " +
                    "target=applyExitAnimation count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("exit_anim_delay", t)
        }
    }

    /**
     * 【遮罩不消失的正解】阻断「把 SplashScreenView 交给应用」。
     *
     * ### 为什么必须阻断
     *
     * `SplashscreenWindowCreator#copySplashScreenView`（C17 dex 实证 277934）：
     * ```
     * SplashScreenView v = record.mSplashView;
     * if (v != null && v.isCopyable()) {
     *     parcelable = new SplashScreenViewParcelable(v);
     *     parcelable.setClientCallback(new RemoteCallback(...));  // 应用移除后的回调
     *     v.onCopied();                                          // ★ 转移给应用
     *     mAnimatedSplashScreenSurfaceHosts.append(taskId, v.getSurfaceHost());
     * }
     * ActivityTaskManager.onSplashScreenViewCopyFinished(taskId, parcelable);
     * ```
     * AOSP 的设定是：系统把视图交给应用 → 应用播退出动画 → 应用 remove 掉 →
     * RemoteCallback 通知系统摘窗口。
     *
     * 但 **C17 不回调应用的 `OnExitAnimationListener`**（已对全部
     * `classes*.dex` 循环 dexdump 实证，引用数为 0）。于是：
     *  · 应用侧拿到的 SplashScreenView **永远不会被移除** → 图标 + 背景常驻；
     *  · 系统侧的窗口虽然摘掉了，但屏幕上
     *    剩下的是**应用侧那一份** —— 用户看到「遮罩一直不会消失」；
     *  · 应用侧那份是 Parcelable 反序列化重建的，**只含原生内容**，我们模块
     *    addView 的装饰层不在里面 —— 对应「模块改的东西消失了、原来的
     *    图标和背景还在」；
     *  · 系统侧的退出动画（radial vanish，`type=0`）对着一份已被交出去的视图
     *    播，收尾 `reset()` 又因 `isAttachedToWindow()` 为假而短路 ——
     *    「结束动画没有播放」。
     *
     * ### 修法
     *
     * 让 `isCopyable()` 返回 false。这样 `copySplashScreenView` 会跳过整个
     * 转移块，同时**照常**调用 `onSplashScreenViewCopyFinished(taskId, null)`
     * —— system_server 依然能收到「拷贝已完成」，不会卡在等待状态。
     * 视图留在系统侧，于是：退出动画正常播、`reset()` 不短路、窗口正常摘除，
     * 屏幕上不会留下任何一份孤儿 splash。
     *
     * 代价：应用再也拿不到 SplashScreenView，自定义退出动画失效。但在 C17 上
     * 它本来就收不到回调、本来就是坏的 —— 没有实际损失。
     */
    @SuppressLint("BlockedPrivateApi")
    private fun installKeepSplashInShellHook(cl: ClassLoader) {
        try {
            // framework 类，走 boot classloader；hook 在 SystemUI 进程生效即可。
            val vCls = Class.forName("android.window.SplashScreenView")
            val m = vCls.getDeclaredMethod("isCopyable")
            m.isAccessible = true
            hook(m)
                .setId("keep_splash_in_shell")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    refreshConfigSilently()
                    // 使用「应用获取 SplashScreen 界面」独立作用域 —— 不
                    // 跟随模块总作用域（fnGate），名单在「杂项 → 应用获取
                    // SplashScreen 界面」页单独配置；黑名单 = 阻止名单。
                    // isCopyable 与 builder_build 常常不同线程，ThreadLocal
                    //   身份失效，改用 splashAcquireGate() 的进程级可靠包名兜底。
                    //   这里把「本线程身份 / 可靠包名 / 最终判定」都记一条，
                    //   用于确认跳转目标应用 B 有没有被正确识别。
                    val inThreadPkg = currentPkgForGate()
                    val effectivePkg = inThreadPkg.ifEmpty { splashResolvedPkg }
                    val blocked = splashAcquireGate()
                    if (pbHitLogged.add("keep_splash_in_shell")) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=hook_hit id=keep_splash_in_shell decision=" +
                                (if (blocked) "block_copy" else "allow_copy") +
                                " pkg=$effectivePkg in_thread=$inThreadPkg " +
                                "resolved=$splashResolvedPkg " +
                                "mode=$SPLASH_ACQUIRE_SCOPE_MODE v=${CSE_VERSION}"
                        )
                    }
                    if (blocked) return@intercept false
                    chain.proceed()
                }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=keep_splash_in_shell " +
                    "target=SplashScreenView#isCopyable"
            )
        } catch (t: Throwable) {
            logHookFailure("keep_splash_in_shell", t)
        }
    }

    /**
     * 强制播退出动画：让 shell 在移除遮罩时真的走 `applyExitAnimation`（ripple / 粒子）。
     *
     * 逆向 SystemUI 得到：`SplashscreenWindowCreator$SplashWindowRecord#removeIfPossible`
     * 只有在 `StartingWindowRemovalInfo.playRevealAnimation == true` 时才会调
     * `SplashscreenContentDrawer#applyExitAnimation`；否则直接移除窗口（表现就是“硬切”）。
     * 该字段由 system_server 依据显示/旋转等条件算出来，热启动时经常是 false ——
     * 所以在 before 阶段直接把它置 true。
     */
    private fun installForceRevealAnimationHook(cl: ClassLoader) {
        val targets = listOf(
            "com.android.wm.shell.startingsurface.SplashscreenWindowCreator\$SplashWindowRecord",
            "com.android.wm.shell.startingsurface.WindowlessSplashWindowCreator\$SplashWindowRecord"
        )
        targets.forEach { clsName ->
            try {
                val cls = cl.loadClass(clsName)
                val methods = cls.declaredMethods.filter { m ->
                    m.name == "removeIfPossible" && m.parameterCount == 2 &&
                        m.parameterTypes[0].name == "android.window.StartingWindowRemovalInfo"
                }
                if (methods.isEmpty()) {
                    log(
                        Log.WARN, TAG,
                        "event=install_hook result=skip code=CSE-SIG-001 " +
                            "id=force_reveal_anim target=$clsName"
                    )
                    return@forEach
                }
                val fReveal = runCatching {
                    methods[0].parameterTypes[0].getDeclaredField("playRevealAnimation")
                        .apply { isAccessible = true }
                }.getOrNull()
                methods.forEach { m ->
                    m.isAccessible = true
                    hook(m)
                        .setId("force_reveal_anim")
                        .setPriority(XposedInterface.PRIORITY_DEFAULT)
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            refreshConfigSilently()
                            // 作用域外 / 身份丢失的应用不改 playRevealAnimation。
                            if (fnGate(strictEmpty = true) && !splashScopeExcluded() &&
                                fReveal != null
                            ) {
                                val info = chain.args.getOrNull(0)
                                if (info != null) {
                                    runCatching {
                                        if (!fReveal.getBoolean(info)) {
                                            fReveal.setBoolean(info, true)
                                            cseLog(
                                                Log.INFO, TAG,
                                                "event=hook_hit id=force_reveal_anim " +
                                                    "target=${clsName.substringAfterLast('.')} " +
                                                    "playRevealAnimation=false -> true"
                                            )
                                        }
                                    }
                                }
                            }
                            // 【分支诊断】removeIfPossible 的分支完全由三个量决定
                            // （C17 dex 实证 27721c）。注意 `if-ne , v4, 0022` 的语义是
                            // **不等于 4 才跳 0x22（继续判定、可能播动画）**，等于 4 反而
                            // 落到 `goto 0046` 同步移除 —— 把这条读反了，命名误导过一轮：
                            //   immediately == true          → 0x46 同步移除
                            //   mSuggestType == 4            → 0x46 同步移除
                            //   playRevealAnimation == false → 0x42 removeWindowInner(.., true)
                            //   其余                          → 0x3e applyExitAnimation（异步）
                            runCatching {
                                val info0 = chain.args.getOrNull(0)
                                val rec0 = chain.thisObject
                                val imm = chain.args.getOrNull(1) as? Boolean ?: false
                                val suggestType = runCatching {
                                    fieldUp(rec0.javaClass, "mSuggestType")?.get(rec0) as? Int
                                }.getOrNull()
                                val reveal = runCatching {
                                    info0?.javaClass?.getDeclaredField("playRevealAnimation")
                                        ?.apply { isAccessible = true }?.getBoolean(info0)
                                }.getOrNull()
                                val splashView = runCatching {
                                    fieldUp(rec0.javaClass, "mSplashView")?.get(rec0) as? View
                                }.getOrNull()
                                val branch = when {
                                    imm -> "sync_immediately"
                                    suggestType == 4 -> "sync_suggest_type_4"
                                    reveal != true -> "sync_no_reveal"
                                    else -> "async_apply_exit_animation"
                                }
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=splash_remove_branch branch=$branch immediately=$imm " +
                                        "suggestType=$suggestType playReveal=$reveal " +
                                        "splashAttached=${splashView?.isAttachedToWindow}"
                                )
                            }

                            // 记录级兜底看门狗。
                            //   这一层补的是「applyExitAnimation 压根没被调用到」的空洞：
                            //   removeIfPossible 入口到 applyExitAnimation 之间若抛异常，
                            //   上面那条视图级看门狗根本不会武装，窗口就没人收了。
                            //   这里只认 record 上的 mRootView —— 到点它还挂在 WM 上，
                            //   就用 immediately=true 把它同步摘掉。
                            // 作用域外 / 身份丢失的应用由系统自行收尾，不武装看门狗。
                            if (fnGate(strictEmpty = true) && !splashScopeExcluded()) {
                                val infoObj = chain.args.getOrNull(0)
                                val rootView = runCatching {
                                    fieldUp(chain.thisObject.javaClass, "mRootView")
                                        ?.get(chain.thisObject) as? View
                                }.getOrNull()
                                if (infoObj != null && rootView != null) {
                                    val record = chain.thisObject
                                    if (armSplashWatchdog(splashWatchdogDelay()) {
                                            runCatching {
                                                if (!splashWindowStillShown(rootView)) {
                                                    cseLog(
                                                        Log.INFO, TAG,
                                                        "event=splash_watchdog result=already_removed " +
                                                            "via=remove_if_possible " +
                                                            "root=${rootView.javaClass.simpleName} " +
                                                            "attached=${rootView.isAttachedToWindow} " +
                                                            "wmg=${wmgHoldsRootView(rootView)}"
                                                    )
                                                    return@runCatching
                                                }
                                                cseLog(
                                                    Log.WARN, TAG,
                                                    "event=splash_watchdog result=force_remove " +
                                                        "via=remove_if_possible " +
                                                        "root=${rootView.javaClass.simpleName}"
                                                )
                                                forceRemoveSplashRecord(record, infoObj, rootView)
                                            }
                                        }
                                    ) {
                                        cseLog(
                                            Log.INFO, TAG,
                                            "event=splash_watchdog result=armed via=remove_if_possible " +
                                                "delayMs=${splashWatchdogDelay()}"
                                        )
                                    }
                                }
                            }

                            // **必须把异常交给框架**，绝不能在 SystemUI 里抛出去。
                            //   双小窗时两个 record 会交替进入移除流程，`removeIfPossible`
                            //   内部（removeWindow / SurfaceControl 释放）极易撞上
                            //   「record 已被另一个窗口的移除流程清掉」的竞态而抛异常。
                            //   这里用 PROTECTIVE 之外再兜一层：失败只记日志，
                            //   让移除流程自己超时走系统兜底，不拖垮整个 SystemUI。
                            try {
                                chain.proceed()
                            } catch (t: Throwable) {
                                cseLog(
                                    Log.WARN, TAG,
                                    "event=hook_error id=force_reveal_anim " +
                                        "reason=remove_failed target=${clsName.substringAfterLast('.')} " +
                                        "msg=${t.javaClass.simpleName}:${t.message}"
                                )
                                null
                            }
                        }
                }
                cseLog(
                    Log.INFO, TAG,
                    "event=install_hook result=ok id=force_reveal_anim target=$clsName " +
                        "count=${methods.size} field=${fReveal != null}"
                )
            } catch (t: Throwable) {
                logHookFailure("force_reveal_anim", t)
            }
        }
    }

    /**
     * 在 [host]（SplashScreenView）上播放粒子消散，并负责让 splash 正常结束。
     *
     * @return true 表示已接管（调用方应跳过原生动画）；false 表示未接管（走原生）。
     */
    private fun playParticleExit(
        host: ViewGroup,
        listener: android.animation.Animator.AnimatorListener?
    ): Boolean {
        return try {
            val context = host.context ?: return false
            val w = host.width
            val h = host.height
            if (w <= 0 || h <= 0) {
                log(Log.WARN, TAG, "event=hook_error id=exit_particle reason=view_size_zero ${w}x$h")
                return false
            }

            // 1) 把当前屏幕内容截下来（1/CAPTURE_SCALE）：既作铺底原图，也供粒子采样。
            val bw = (w / CAPTURE_SCALE).coerceAtLeast(1)
            val bh = (h / CAPTURE_SCALE).coerceAtLeast(1)
            val source = android.graphics.Bitmap.createBitmap(
                bw, bh, android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(source)
            canvas.scale(1f / CAPTURE_SCALE, 1f / CAPTURE_SCALE, 0f, 0f)
            host.draw(canvas)
            canvas.setBitmap(null)

            val durationMs = EXIT_PARTICLE_DURATION_MS
                .coerceIn(EXIT_DURATION_MIN, EXIT_DURATION_MAX)
            // 原生 AnimatorListener 的 onAnimation* 参数类型是**非空** Animator（不能传 null），
            // 而其实现（SplashScreenExitAnimation）根本不用这个参数 —— 传一个未启动的
            // 占位 Animator 即可，调用它只为触发 reset()（隐藏 splash + 移除窗口）。
            val placeholderAnimator = android.animation.ValueAnimator()
            val finish: () -> Unit = {
                // 走系统原本的结束回调：reset() 会隐藏 splash 并触发窗口移除。
                runCatching { listener?.onAnimationStart(placeholderAnimator) }
                runCatching { listener?.onAnimationEnd(placeholderAnimator) }
                Unit
            }

            // source 交给 SplashParticleView（消散模式当底图 + 采样颜色），
            // 由视图在 detach 时自行回收。这里不要再回收。
            val particleView = SplashParticleView(
                context, source, CAPTURE_SCALE, durationMs,
                EXIT_ANIM_MODE == EXIT_MODE_DISSOLVE, PARTICLE_TIME_MS, EXIT_PARTICLE_GPU, finish
            )

            // 2) 隐藏原内容 + 去掉背景色，屏幕上只剩粒子。
            exitAnimating = true
            runCatching {
                host.background = null
                for (i in 0 until host.childCount) {
                    host.getChildAt(i)?.visibility = View.INVISIBLE
                }
            }

            host.addView(
                particleView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            particleView.start()

            cseLog(
                Log.INFO, TAG,
                "event=hook_hit id=exit_particle decision=play_particle " +
                    "duration=$durationMs size=${w}x$h sample=${bw}x$bh"
            )
            true
        } catch (t: Throwable) {
            log(Log.WARN, TAG, "event=hook_error id=exit_particle reason=setup", t)
            false
        }
    }

    // ============================================================ Hook 辅助工具

    /**
     * 解析 SplashViewBuilder / StartingWindowViewBuilder。
     *
     * 类名随 Android 版本不同：Android 14 及以前为 `SplashscreenContentDrawer$SplashViewBuilder`，
     * Android 15 起为 `SplashscreenContentDrawer$StartingWindowViewBuilder`
     * （参考项目 RestoreSplashScreen 也是这样二选一 fallback）。
     *
     * 只认其中一个名字，会导致定型层（C）与缩小图标（G）在新系统上静默失效。
     */
    private fun loadSplashViewBuilderClass(cl: ClassLoader): Class<*> =
        runCatching { cl.loadClass(CLS_SPLASH_VIEW_BUILDER) }.getOrNull()
            ?: runCatching { cl.loadClass(CLS_STARTING_WINDOW_VIEW_BUILDER) }.getOrNull()
            ?: throw ClassNotFoundException(
                "$CLS_SPLASH_VIEW_BUILDER / $CLS_STARTING_WINDOW_VIEW_BUILDER"
            )

    /**
     * Hook 一个「返回 int」的方法，按 name 宽松匹配（不写死参数签名，避免 ROM 改签名后失效）。
     * 若目标类有多个同名重载，全部挂钩。
     */
    private inline fun hookIntReturning(
        cl: ClassLoader,
        className: String,
        methodName: String,
        id: String,
        label: String,
        crossinline transform: (Int) -> Int
    ) {
        try {
            val cls = cl.loadClass(className)
            val methods = cls.declaredMethods.filter {
                it.name == methodName && it.returnType == Int::class.javaPrimitiveType
            }
            if (methods.isEmpty()) throw NoSuchMethodException("$className#$methodName")

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId(id)
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        // 类型决策 hook 是启动窗口链路里**最早**执行的 —— 此刻
                        //   本轮的包名身份还没建立（drawer / builder 的包名提取都在
                        //   其后），fnGate() 只能读到上一轮或进程级的陈旧身份，走
                        //   「无包名 → 一律接管」兜底后，黑名单内 / 白名单外的应用
                        //   照样被改写成 TYPE_SPLASH_SCREEN，表现为「作用域排除的
                        //   应用仍弹出原生 splash 遮罩」。与 drawer 等入口对齐：
                        //   先用本轮入参提取包名 + 重判作用域，再做门控。
                        extractCurrentPackageName(chain.args.toTypedArray())
                        val raw = chain.proceed()
                        val original = raw as? Int ?: return@intercept raw
                        // 类型决策是「原生 splash 遮罩是否出现」的唯一开关，
                        // 把本轮拿到的包名、门控结果与改写结果全部落日志，
                        // 下一轮即可直接确认 F 段有没有把 B 误判成 A。
                        val gatedPkg = currentPkgForGate()
                        // 类型决策是「原生 splash 遮罩是否出现」的开关，
                        // 必须走严格空兜底（黑名单下拿不到包名就不接管）。
                        val gate = fnGate(strictEmpty = true)
                        // 先算出本轮拟返回的类型，最后统一过一道
                        //   「绝不伪造 SNAPSHOT」不变量再返回（见文件末尾说明）。
                        val proposed: Int = if (!gate) {
                            // 作用域外 = **完全回落系统行为**，窗口类型原样透传。
                            //
                            //   历史 -在这里主动压类型（SNAPSHOT →
                            //   WINDOWLESS → NONE），再叠加内容层把 SplashScreenView
                            //   设 GONE/alpha=0「熄灭」，本意是消掉「作用域排除应用
                            //   仍弹出原生 splash 遮罩」。但这不是回落，而是模块替系统
                            //   做了决定，直接造成两类用户可见故障：
                            //     · 压 TYPE_NONE → addStartingWindow 直接 return，
                            //       系统原生启动窗口根本不建 → 「完全没有 splashscreen」；
                            //     · 熄灭覆盖不到的路径（系统自己走 SNAPSHOT、或本轮
                            //       身份串台让 fnGate() 误判接管）仍把模块自定义图片 /
                            //       GIF / 视频插进启动窗口 → 「显示我们 hook 过的界面
                            //       的一张截图」。
                            //   正确语义：模块不接管时一个字节都不改，让系统按自己
                            //   自己的类型、参数、内容走完整个启动窗口流程。
                            //   包名未知 / 总开关关闭同样一律透传（最保守，绝不误杀）。
                            cseLog(
                                Log.INFO, TAG,
                                "event=type_decision id=$id pkg=$gatedPkg " +
                                    "resolved=$splashResolvedPkg gate=false " +
                                    "original=$original decision=passthrough v=${CSE_VERSION}"
                            )
                            original
                        } else {
                            val mapped = transform(original)
                            cseLog(
                                Log.INFO, TAG,
                                "event=type_decision id=$id pkg=$gatedPkg gate=true " +
                                    "original=$original mapped=$mapped v=${CSE_VERSION}"
                            )
                            if (mapped != original) {
                                cseLog(Log.INFO, TAG, "event=hook_hit id=$id label=$label original=$original decision=force_native -> $mapped")
                            } else {
                                // 探针：没改变也要记一笔，否则看不出该入口是否命中、原值是多少。
                                cseLog(Log.INFO, TAG, "event=type_probe id=$id label=$label original=$original keep")
                            }
                            mapped
                        }
                        // 出口不变量（第二道防线）：只要「系统返回的不是
                        // SNAPSHOT」而本模块的 transform / suppress 却要返回
                        // SNAPSHOT，一律改成 NONE。这样即便以后有人改坏
                        // transform、或系统某条路径又伪造出 SNAPSHOT，也不会再
                        // 把 SystemUI 送进那个不判空的 create()；同时也不留一个
                        // 会「一闪而过」的 windowless 窗口。系统自己决定用
                        // SNAPSHOT 时（original == SNAPSHOT）保持不动 —— 那条
                        // 路径必然已备好 TaskSnapshot，是安全的。
                        if (proposed == TYPE_SNAPSHOT && original != TYPE_SNAPSHOT) {
                            cseLog(
                                Log.WARN, TAG,
                                "event=type_guard id=$id " +
                                    "decision=block_forged_snapshot original=$original " +
                                    "-> TYPE_NONE v=${CSE_VERSION}"
                            )
                            TYPE_NONE
                        } else proposed
                    }
            }
            cseLog(Log.INFO, TAG, "event=install_hook result=ok id=$id target=$label count=${methods.size}")
        } catch (t: Throwable) {
            logHookFailure(id, t)
        }
    }

    /**
     * J / aosp_transition：AdaptiveSmoothShellAnimManager#hookTransitionAnimation（6 参）。
     *
     * 链路事实（ColorOS 16.99.12 反编译，TransitionAnimationHelper
     * #loadAttributeAnimation）——每个 change 依次经过：
     *   1) 6 参 hookTransitionAnimation：非 null = ColorOS AdaptiveSmooth 转场动画
     *      （getOplusDefaultTransition，「左右位移+淡入淡出」）且 setIsOplusAnimRes(TRUE)；
     *   2) activity 级 change（AnimationOptions type=14）→ loadAnimationAttr(应用包名,…)
     *      = 应用声明的 override/windowAnimations（ColorOS 系统应用同样是位移动画）；
     *   3) task 级 → 3 参 hookTransitionAnimation（手机恒 false）→
     *      loadDefaultAnimationAttr = **AOSP 系统默认动画**。
     *
     * 语义：AOSP_TRANSITION 开启时**一律返回 null**（第三方与系统应用同权）——
     * 6 参版被放弃后，系统应用自然落向第 2/3 层，再由 J2 把第 2 层的系统应用
     * 重定向到第 3 层的 AOSP 默认动画，实现「系统应用打开/关闭二级页面走 AOSP 分支」。
     * 原 proceed()（欺骗语义）已废弃：实测它只产出 ColorOS 定制动画。
     */
        @Suppress("unused")
    private fun installAospTransitionHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_ADAPTIVE_SMOOTH_SHELL_ANIM)
            val methods = cls.declaredMethods.filter {
                it.name == "hookTransitionAnimation" && it.parameterCount == 6
            }
            if (methods.isEmpty()) {
                log(
                    Log.WARN, TAG,
                    "event=install_hook result=skip code=CSE-SIG-001 " +
                        "id=aosp_transition reason=method_not_found"
                )
                return
            }
            // 把接管判定权还给 ColorOS —— 反射 ROM 自己的
            // TransitionAnimationUtil.isSystemApp（名单更新自动跟随）
            val isSystemApp = runCatching {
                cl.loadClass("com.android.wm.shell.transition.TransitionAnimationUtil")
                    .getDeclaredMethod("isSystemApp", String::class.java)
                    .apply { isAccessible = true }
            }.getOrNull()
            val probes = java.util.Collections.synchronizedSet(HashSet<String>())
            // 本开关按**热重载实时生效**处理（用户要求：与预返回动画一致）。
            //
            // 它 hook 了 SystemUI / system_server 两段链路；`refreshConfigSilently()` 每轮
            // intercept 都从**框架侧共享的远程偏好**重新读取，两进程读的是同一份数据源，
            // 不存在"一半生效一半不生效"。
            // 因此这里每次进入都读实时值，不把值**冻在安装时刻**；
            // 否则开关切换后必须重启系统界面。
            // （与 pbActive() 的读法一致），切换立即生效。
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("aosp_transition")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        // 关 → 原生 ColorOS（什么都不做）。判定读**实时值**（热重载）。
                        if (!AOSP_TRANSITION) return@intercept chain.proceed()
                        val util = isSystemApp
                        if (util == null) {
                            // 反射不到判定工具 → 保守回落 block_all（= 行为）
                            if (probes.add("unavailable")) {
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=aosp_transition_pass_probe result=unavailable"
                                )
                            }
                            return@intercept null
                        }
                        if (atTransitionTouchesSystemApp(chain.args, util)) {
                            // （第二步）：系统应用也放弃 ColorOS 动画（不置
                            // IsOplusAnimRes），下游落向 AOSP 默认动画——task 级
                            // change 直达 loadDefaultAnimationAttr；activity 级
                            // 经 loadAnimationAttr（由 J2 trans_default_anim 重定向）。
                            if (probes.add("omit")) {
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=aosp_transition_omit reason=system_app_use_aosp"
                                )
                            }
                            return@intercept null
                        }
                        if (probes.add("block")) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=aosp_transition_block reason=no_system_app"
                            )
                        }
                        // 纯第三方 → 放弃覆盖，回落 AOSP 资源动画
                        null
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=aosp_transition " +
                    "target=${cls.name}#hookTransitionAnimation count=${methods.size} " +
                    "gate=live_hot_reload"
            )
        } catch (t: Throwable) {
            logHookFailure("aosp_transition", t)
        }
    }

    /**
     * J2 / trans_default_anim：系统应用的 loadAnimationAttr 重定向到
     * loadDefaultAnimationAttr（AOSP 跨 activity 默认动画）。
     *
     * 背景：aosp_transition 对系统应用返回 null（放弃 ColorOS
     * 动画）后，TransitionAnimationHelper#loadAttributeAnimation 的下游走向：
     *   - task 级 change（无 AnimationOptions）→ 3 参 hookTransitionAnimation
     *     （手机上恒 false）→ loadDefaultAnimationAttr(i7, waterfall)
     *     = AOSP 默认动画，无需本钩子；
     *   - activity 级 change（打开二级页的典型形态）→ framework 类
     *     com.android.internal.policy.TransitionAnimation#loadAnimationAttr
     *     (String pkg, int resId, int i7, boolean waterfall)（应用声明动画）。
     *     系统应用未声明时它返回 null，最终也落 AOSP 默认；但为了对声明了
     *     动画的系统应用（如自带 offset 资源的 ColorOS 应用）也强制 AOSP
     *     默认，此处把该调用重定向到 thisObject#loadDefaultAnimationAttr
     *     （ColorOS TransitionAnimationHelper 自身就在调用它，签名必然存在）。
     * 第三方不受影响。AOSP_TRANSITION 关闭时完全旁路。
     */
    @Suppress("unused")
    private fun installTransAospDefaultAnimHook(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_INTERNAL_TRANSITION_ANIMATION)
            val methods = cls.declaredMethods.filter {
                it.name == "loadAnimationAttr" && it.parameterCount == 4 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[3] == java.lang.Boolean.TYPE
            }
            if (methods.isEmpty()) {
                log(
                    Log.WARN, TAG,
                    "event=install_hook result=skip code=CSE-SIG-001 " +
                        "id=trans_default_anim reason=method_not_found"
                )
                return
            }
            val isSystemApp = runCatching {
                cl.loadClass("com.android.wm.shell.transition.TransitionAnimationUtil")
                    .getDeclaredMethod("isSystemApp", String::class.java)
                    .apply { isAccessible = true }
            }.getOrNull()
            // 重定向目标：thisObject#loadDefaultAnimationAttr(int, boolean)
            // （与 TransitionAnimationHelper L283 的调用形态同签名）
            val fallback = cls.declaredMethods.firstOrNull {
                it.name == "loadDefaultAnimationAttr" && it.parameterCount == 2 &&
                    it.parameterTypes[0] == java.lang.Integer.TYPE &&
                    it.parameterTypes[1] == java.lang.Boolean.TYPE
            }?.apply { isAccessible = true }
            val probes = java.util.Collections.synchronizedSet(HashSet<String>())
            // 同 J_aosp_transition —— **热重载实时生效**，
            // 每轮 intercept 读实时值（理由见 installAospTransitionHook 顶部注释）。
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("trans_default_anim")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        refreshConfigSilently()
                        if (!AOSP_TRANSITION) return@intercept chain.proceed()
                        if (isSystemApp == null || fallback == null) {
                            // 反射工具/重定向目标缺席 → 不干预（保底原逻辑）
                            return@intercept chain.proceed()
                        }
                        // 参数序（TransitionAnimationHelper L281 同源）：
                        // loadAnimationAttr(pkg, resId, i7, waterfall)
                        val pkg = chain.args.getOrNull(0) as? String
                        val sysHit = !pkg.isNullOrEmpty() && runCatching {
                            isSystemApp.invoke(null, pkg) as? Boolean
                        }.getOrNull() == true
                        if (!sysHit) return@intercept chain.proceed()
                        val i7 = chain.args.getOrNull(2)
                        val waterfall = chain.args.getOrNull(3)
                        if (i7 == null || waterfall == null) {
                            return@intercept chain.proceed()
                        }
                        val anim = runCatching {
                            fallback.invoke(chain.thisObject, i7, waterfall)
                        }.getOrNull()
                        if (anim == null) {
                            // 重定向失败（或默认动画为 null）→ 回落原方法；
                            // 返回 null 时调用方自会继续落 task 级默认动画
                            return@intercept chain.proceed()
                        }
                        if (probes.add(pkg)) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=trans_default_anim aosp_default pkg=$pkg"
                            )
                        }
                        anim
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=trans_default_anim " +
                    "target=${cls.name}#loadAnimationAttr count=${methods.size} " +
                    "fallback=${fallback != null} gate=live_hot_reload " +
                    "isSystemApp=${isSystemApp != null}"
            )
        } catch (t: Throwable) {
            logHookFailure("trans_default_anim", t)
        }
    }

    /**
     * 判断一次过渡的目标里是否含系统应用（与 ColorOS 的 getTargetPackageName 同源）。
     *
     * 取包名的顺序：`taskInfo.realActivity` → `change.getPackageName()` →
     * 参数里的 `animationOptions.getPackageName()`。任一命中 isSystemApp 即判定为
     * 「该过渡涉及系统应用」（aosp_transition 对其放弃 ColorOS 动画）。
     */
    private fun atTransitionTouchesSystemApp(
        args: List<Any?>,
        isSystemApp: java.lang.reflect.Method
    ): Boolean {
        fun check(pkg: String?): Boolean {
            if (pkg.isNullOrEmpty()) return false
            return runCatching { isSystemApp.invoke(null, pkg) as? Boolean }.getOrNull() == true
        }
        // 1) TransitionInfo.getChanges() → change.getTaskInfo().realActivity
        val info = args.firstOrNull { a ->
            a != null && runCatching { a.javaClass.getMethod("getChanges") }.isSuccess
        } ?: return false
        val changes = runCatching {
            info.javaClass.getMethod("getChanges").invoke(info) as? Iterable<*>
        }.getOrNull() ?: return false
        for (change in changes) {
            if (change == null) continue
            val taskInfo = runCatching {
                change.javaClass.getMethod("getTaskInfo").invoke(change)
            }.getOrNull()
            if (taskInfo != null) {
                // 与 ColorOS getPackageNameFromChange 同源的三级提取
                // （baseActivity → realActivity），realActivity 为空的转场不漏判。
                for (name in listOf("baseActivity", "realActivity")) {
                    val realActivity = runCatching {
                        runCatching {
                            taskInfo.javaClass
                                .getMethod("get" + name.replaceFirstChar { it.uppercaseChar() })
                                .invoke(taskInfo)
                        }.getOrElse {
                            taskInfo.javaClass.getField(name).get(taskInfo)
                        }
                    }.getOrNull() ?: continue
                    val pkg = runCatching {
                        realActivity?.javaClass?.getMethod("getPackageName")?.invoke(realActivity) as? String
                    }.getOrNull()
                    if (check(pkg)) return true
                }
            }
            // 2) ：change.getAnimationOptions().getPackageName() ——
            //    activity 级 change（taskInfo 为 null，打开二级页的典型形态）的
            //    包名只挂在这里；在 args 里找 getPackageName() 是死链。
            val pkgOpt = runCatching {
                val options = change.javaClass.getMethod("getAnimationOptions").invoke(change)
                options?.javaClass?.getMethod("getPackageName")?.invoke(options) as? String
            }.getOrNull()
            if (check(pkgOpt)) return true
            val pkg2 = runCatching {
                change.javaClass.getMethod("getPackageName").invoke(change) as? String
            }.getOrNull()
            if (check(pkg2)) return true
        }
        return false
    }

    /**
     * stage 安装包裹：stage 名用于「哪一段没装上」的粗定位，`errId` 与 的
     * 内部异常日志 id 对齐（同一个失败在日志里两种写法都留一份，方便拿旧日志对账）。
     */
    private inline fun installStage(stage: String, errId: String = stage, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "event=install_hook result=fail stage=$stage id=$errId", t)
        }
    }

    private fun logHookFailure(id: String, t: Throwable) {
        val code = when (t) {
            is ClassNotFoundException -> "CSE-CL-001/class_not_found"
            is NoSuchMethodException -> "CSE-SIG-001/method_not_found"
            is NoSuchFieldException -> "CSE-FLD-001/field_not_found"
            else -> "CSE-HOOK-001/${t.javaClass.simpleName}"
        }
        log(Log.WARN, TAG, "event=install_hook result=skip code=$code id=$id", t)
    }

    // ==================================================================
    // 预测返回（predictive back）—— 的主线功能
    // ------------------------------------------------------------------
    // 两层分工：
    //   1) system_server（本段）：只做「放行」。ColorOS 有一整条否决链把返回
    //      类型降级成 TYPE_CALLBACK(4)（=无动画），这里把否决方法的返回值改写
    //      成放行值，让 AOSP 原生类型（2 同应用 / 3 跨应用）保留下来。
    //   2) SystemUI（K3/K4/K5）：做「渲染还原」。ColorOS 把 AOSP 的逐帧渲染
    //      换成自己的 ext 弹簧，这里静音它、改用原生数学渲染。
    //
    // 铁律（踩过坑，别改）：
    //   - 必须先 proceed 保留副作用，再改写返回值 —— Oplus 的这些方法内部
    //     会写状态位，直接返回会跳过状态迁移。
    //   - system_server 里抛异常 = 手机重启，所有异常一律吞掉。
    //   - 新 hook 必须挂到 onSystemServerStarting：onPackageReady 的兜底分支
    //     带 `&& !hotStartInstalled` 守卫，永远不执行。
    // ==================================================================

    /**
     * 预测返回是否生效。
     *
     * **并入 AOSP_TRANSITION 门控** —— 用户要求「还原 AOSP 过渡动画」总闸
     * 须一并管住预返回动画：总闸关闭时，预返回（预测返回/手势返回）动画
     * **完全回到系统原生**（我方所有 pb 渲染 hook 休眠，不建层、不写帧）。
     *
     * **与 splash 作用域门控彻底拆开**（用户反馈「不接管应用上 AOSP
     * 预返回动画完全不生效」）：判据不带 `FORCE_NATIVE`，因为它是
     * `extractCurrentPackageName` / `builder_build` 每一轮 splash 按
     * `splashScopeAllows(pkg)` 实时重写的**按包名作用域决策变量**，而非「模块总开关」：
     * **按包名作用域决策变量**：作用域排除的应用会把它置 false，且这个进程级
     * 值会残留到下一次启动窗口。返回手势发生在 splash 之后，读到的往往是
     * 上一轮遗留值 → 排除应用上 `pbActive()` 恒 false，system_server 放行链
     * 与 SystemUI 渲染链全部早退，连 K5/K6/K2c 的安装期判定也被带偏。
     *
     * 预返回是**全局系统行为**，与「某个应用的 splash 由谁接管」无关：
     * 只认它自己的两个功能开关，任何作用域 / 包名状态下都一致生效。
     *
     * 判据：`PREDICTIVE_BACK`（预测返回功能开关） && `AOSP_TRANSITION`
     *      （AOSP 过渡总闸，用户要求联动）。
     */
    private fun pbActive(): Boolean = PREDICTIVE_BACK && AOSP_TRANSITION

    /** 命中日志去重：同一 hook 只记一次，避免手势期间高频刷屏。 */
    private val pbHitLogged = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun pbLogOnce(id: String, detail: String) {
        if (pbHitLogged.add(id)) {
            cseLog(Log.INFO, TAG, "event=hook_hit id=$id $detail")
        }
    }

    /**
     * 模糊链路的**按代数**去重日志 —— 同一 `id` 在每个模糊层组代数
     * （[PbBlurState.epoch]）内只打一次。
     *
     * 与 [pbLogOnce] 的区别：后者是**进程级**去重，一次启动里只记一条，导致
     * 「第一次手势因半径 0 跳过」之后，用户即便把半径调大、再手势，也永远
     * 看不到新的原因码 —— 这是 /两轮诊断都无法定位 C17 模糊问题的
     * 直接原因。本函数让每次「新一轮动画」都能重新落一条当前原因。
     */
    private fun pbLogPerEpoch(id: String, detail: String) {
        if (pbHitLogged.add("$id#${pbBlur.epoch}")) {
            cseLog(Log.INFO, TAG, "event=hook_hit id=$id ep=${pbBlur.epoch} $detail")
        }
    }

    /**
     * 通用布尔返回值改写。
     *
     * 默认在 `pbActive()`（= 预测返回 && AOSP 过渡，**与 splash 作用域无关**）
     * 为真时才改写，否则原样放行。个别需要**无条件生效**的否决点（如小窗窗口
     * 模式判定）可传 `gateOnPbActive = false` 绕过该门控。
     *
     * @param paramCount 指定时只匹配该参数个数的重载。这是 的关键修复：
     *   同名方法存在多个参数个数的重载，全钩会把 ColorOS 有意不给的场景也放行。
     * @param gateOnPbActive 是否要求 `pbActive()` 为真才改写。默认 true。
     * @param syncFields 需要同步改写的布尔字段名（Oplus 类内部的缓存标志位）。
     */
    private fun hookBooleanReturning(
        cl: ClassLoader,
        className: String,
        methodName: String,
        returnValue: Boolean,
        id: String,
        paramCount: Int? = null,
        gateOnPbActive: Boolean = true,
        syncFields: Array<String>? = null
    ) {
        try {
            val cls = cl.loadClass(className)
            val methods = cls.declaredMethods.filter { m ->
                m.name == methodName &&
                    (paramCount == null || m.parameterTypes.size == paramCount)
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$className#$methodName/${paramCount ?: "*"}")
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId(id)
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        var proceeded: Any? = null
                        var done = false
                        try {
                            refreshConfigSilently()
                            if (gateOnPbActive && !pbActive()) return@intercept chain.proceed()
                            // 先跑完原实现（保留状态位写入），再改写返回值
                            proceeded = chain.proceed()
                            done = true
                            syncFields?.forEach { name ->
                                runCatching {
                                    fieldUp(cls, name)?.setBoolean(chain.thisObject, returnValue)
                                }
                            }
                            pbLogOnce(id, "return=$returnValue")
                            returnValue
                        } catch (t: Throwable) {
                            // 吞掉一切异常；已 proceed 就返回原值，否则退回放行值
                            if (done) proceeded else returnValue
                        }
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=$id " +
                    "target=${cls.simpleName}#$methodName count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure(id, t)
        }
    }

    /**
     * **仅窗口模式**否决预返回动画（小窗 / 分屏 / 自由窗口 / 灵动窗）。
     *
     * 与 [hookBooleanReturning] 的区别：本函数**条件改写** —— 只有在首个参数
     * （`Task`）的 `getWindowingMode()` 属于窗口模式集合时才返回 `true`
     * （强制降级为 CALLBACK = 不走预返回动画）；**全屏场景一律保留原返回值**，
     * 不干扰正常的跨应用 / 跨 Activity 预返回动画。
     *
     * 不能直接用 [hookBooleanReturning] 把 3 参重载无条件改写成 `true`：
     * 那等于把所有场景（含全屏）的预返回动画全部打死；这里按窗口模式精准判定。
     *
     * @param windowModes 需要否决的 windowingMode 集合。
     */
    private fun hookWindowModeBackBlock(
        cl: ClassLoader,
        className: String,
        methodName: String,
        id: String,
        paramCount: Int,
        windowModes: IntArray
    ) {
        try {
            val cls = cl.loadClass(className)
            val methods = cls.declaredMethods.filter { m ->
                m.name == methodName && m.parameterTypes.size == paramCount
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$className#$methodName/$paramCount")
            }
            // WindowingMode 读取器：走 android.app.WindowConfiguration 常量值，
            // 由于该 API 在编译期可见性不稳，这里用数值常量，含义见注释。
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId(id)
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        var proceeded: Any? = null
                        var done = false
                        try {
                            refreshConfigSilently()
                            // 先跑原实现：若原生已否决（true），保持；
                            // 若原生放行（false），再按窗口模式判定是否要否决。
                            proceeded = chain.proceed()
                            done = true
                            val nativeResult = proceeded as? Boolean ?: false
                            if (nativeResult) {
                                // 原生本来就要降级（如分屏/加密应用），直接沿用
                                pbLogOnce(id, "native=true mode=keep")
                                return@intercept true
                            }
                            val mode = pbWindowingModeOf(chain.args.firstOrNull())
                            if (mode != null && windowModes.contains(mode)) {
                                pbLogOnce(id, "native=false mode=$mode decision=block")
                                return@intercept true
                            }
                            pbLogOnce(id, "native=false mode=$mode decision=pass")
                            nativeResult
                        } catch (t: Throwable) {
                            // 吞异常：已 proceed 就保留原值（不误伤全屏），否则放行
                            if (done) proceeded else false
                        }
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=$id " +
                    "target=${cls.simpleName}#$methodName count=${methods.size} " +
                    "modes=${windowModes.joinToString(",")}"
            )
        } catch (t: Throwable) {
            logHookFailure(id, t)
        }
    }

    /**
     * 取首个参数（`Task`）的 windowingMode；
     * 取不到返回 `null`（调用方据此保持原返回值，避免误伤）。
     */
    private fun pbWindowingModeOf(task: Any?): Int? {
        if (task == null) return null
        // Task#getWindowingMode()（可能继承自 ConfigurationContainer，需沿层级找）
        pbInvokeNoArgInt(task, "getWindowingMode")?.let { return it }
        // 退路：Task#getWindowConfiguration().getWindowingMode()
        val wc = runCatching {
            pbFindNoArgMethod(task.javaClass, "getWindowConfiguration")?.invoke(task)
        }.getOrNull()
        if (wc != null) {
            pbInvokeNoArgInt(wc, "getWindowingMode")?.let { return it }
        }
        return null
    }

    /** 沿类层级找无参方法并调用，返回 Int（失败返回 null）。 */
    private fun pbInvokeNoArgInt(target: Any, name: String): Int? {
        val m = pbFindNoArgMethod(target.javaClass, name) ?: return null
        return runCatching { m.invoke(target) as? Int }.getOrNull()
    }

    /** 沿类层级查无参方法（含 private / 继承），查不到返回 null。 */
    private fun pbFindNoArgMethod(start: Class<*>, name: String): java.lang.reflect.Method? {
        var c: Class<*>? = start
        while (c != null) {
            runCatching {
                return c.getDeclaredMethod(name).apply { isAccessible = true }
            }
            c = c.superclass
        }
        return null
    }

    /** system_server：放行预测返回的全部否决点。 */
    private fun installPredictiveBackHooks(cl: ClassLoader) {
        // ── 全局开关读取器 ──
        hookBooleanReturning(
            cl, CLS_OPLUS_GLOBAL_PB_READER, "isSettingsPredictBackEnabled",
            true, "pb_settings_enable"
        )
        hookBooleanReturning(
            cl, CLS_OPLUS_GLOBAL_PB_READER, "isBackAnimTypeUnsupported",
            false, "pb_type_unsupported"
        )
        // ── RUS 热更新配置 ──
        hookBooleanReturning(
            cl, CLS_PREDICT_BACK_RUS, "isBackAnimationEnable", true, "pb_rus_enable"
        )
        hookBooleanReturning(
            cl, CLS_PREDICT_BACK_RUS, "isInAnimationBlackList", false, "pb_rus_blacklist"
        )
        // ── 主扩展：BackNavigationControllerExtImpl ──
        hookBooleanReturning(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "isBackAnimationEnable", true, "pb_ext_enable"
        )
        hookBooleanReturning(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "isInAnimationBlackList", false, "pb_ext_blacklist"
        )
        // 4 参版：加密应用判定（OPlusAccessControlManager.isEncryptedPackage），
        // 与窗口模式无关，保持放行（false）。
        hookBooleanReturning(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "shouldForceChangeTypeToCallBack",
            false, "pb_force_callback", paramCount = 4
        )
        // /3 参版 (Task, ActivityRecord, Context) 才是「窗口模式判定」——
        // 方法体依次读 getWindowingMode()（6=多窗口 / 5=分屏 / 120=小窗 /
        // 115=灵动窗）、one_handed_mode_activated、isEmbedded、isTaskCanvas、
        // isFlexibleWindowScenario 等，**任一命中即返回 true**（强制降级为
        // CALLBACK = 不走预返回动画）。
        //
        // 关键：必须钩 3 参重载 —— 只钩 4 参、按「窗口模式不钩，保持原生降级」处理，
        // 小窗/分屏的「不播放预返回动画」判定**恰恰就在这个 3 参方法里**，
        // 不钩它 → 用户在应用里声明「不启用预返回动画」对小窗完全无效。
        //
        // 否决必须按窗口模式条件化：无条件写成 true 会把**全屏**
        // 场景的预返回动画也一起打死（用户实测反馈）；这里条件否决：
        // 仅当 Task 的 windowingMode 属于「窗口模式」集合时才返回 true。
        //
        // 常量取自本机 ROM `framework.jar` 的 `android.app.WindowConfiguration`：
        //   1   WINDOWING_MODE_FULLSCREEN   ← 全屏，必须放行
        //   5   WINDOWING_MODE_FREEFORM         自由窗口
        //   6   WINDOWING_MODE_MULTI_WINDOW     多窗口 / 分屏
        //   120 WINDOWING_MODE_COMPACTWINDOW    小窗（ColorOS bracket window）
        //   115 灵动窗（Oplus magic window，ROM 内 WINDOWING_MODE_MAGIC_WINDOW）
        hookWindowModeBackBlock(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "shouldForceChangeTypeToCallBack",
            "pb_window_mode_callback", paramCount = 3,
            windowModes = intArrayOf(5, 6, 115, 120)
        )
        hookBooleanReturning(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "shouldForceChangeTypeToCancel",
            false, "pb_force_cancel"
        )
        // 命中后 startBackNavigation 直接 return null，比类型降级更彻底
        hookBooleanReturning(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "shouldIgnoreBackKeyEventForQuickBack",
            false, "pb_quick_back_ignore"
        )
        hookBooleanReturning(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "withNoneTransitionForPredictive",
            false, "pb_none_transition"
        )
        hookBooleanReturning(
            cl, CLS_BACK_NAV_CONTROLLER_EXT, "isSettingsPredictBackEnabledForSystemApp",
            true, "pb_system_app"
        )
        // ── Oplus 预测返回控制器 ──
        hookBooleanReturning(
            cl, CLS_OPLUS_PB_CONTROLLER, "shouldInterceptPredictiveBackAnimation",
            false, "pb_intercept"
        )
        // 直击根因：ColorOS 默认对第三方应用关闭预测返回
        hookBooleanReturning(
            cl, CLS_OPLUS_PB_CONTROLLER, "checkThirdAppPredictBackDisabled",
            false, "pb_third_app_disabled",
            syncFields = arrayOf("mPredictBackFeatureEnabled", "mSettingsPredictBackEnabled")
        )
        // ── 窗口 / 任务 / 全景 ──
        hookBooleanReturning(
            cl, CLS_WINDOW_STATE_EXT, "shouldInterceptPredictiveBackAnimation",
            false, "pb_intercept_ws"
        )
        hookBooleanReturning(
            cl, CLS_TASK_EXT, "getNeedCancelTaskBackAnimationStatus",
            false, "pb_cancel_task",
            syncFields = arrayOf("mNeedCancelTaskBackAnimation")
        )
        CLS_PANORAMA.forEach { clsName ->
            hookBooleanReturning(
                cl, clsName, "shouldIgnoreBackNavigationForPanorama",
                false, "pb_panorama_ignore"
            )
        }
        // 刻意不钩：skipBackAnim（内部写 mShouldIgnoreBackKeyEvent，强改会让返回键失灵）
    }

    /**
     * 诊断钩子：把手势最终拿到的 BackNavigationInfo 类型打出来。
     * 判定（本机实测，与 AOSP 文档顺序不同）：type=4(CALLBACK) = 仍被降级；
     * type=2/3 = 已放行（2=CROSS_ACTIVITY 同应用、3=CROSS_TASK 跨应用），1=RETURN_TO_HOME。
     */
    private fun installPredictiveBackDiagnostics(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_BACK_NAV_CONTROLLER)
            val methods = cls.declaredMethods.filter { it.name == "startBackNavigation" }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_BACK_NAV_CONTROLLER#startBackNavigation")
            }
            // ── 反射素材（全部可选，拿不到就打 null，不影响放行逻辑）──
            val infoCls = runCatching { cl.loadClass("android.window.BackNavigationInfo") }.getOrNull()
            val mGetType = infoCls?.let {
                runCatching { it.getDeclaredMethod("getType").apply { isAccessible = true } }.getOrNull()
            }
            val mTypeToString = infoCls?.let {
                runCatching {
                    it.getDeclaredMethod("typeToString", java.lang.Integer.TYPE)
                        .apply { isAccessible = true }
                }.getOrNull()
            }
            val mPrep = infoCls?.let {
                runCatching {
                    it.getDeclaredMethod("isPrepareRemoteAnimation").apply { isAccessible = true }
                }.getOrNull()
            }
            val mCb = infoCls?.declaredMethods?.firstOrNull { it.name == "getOnBackInvokedCallback" }
                ?.apply { isAccessible = true }
            val adapterCls = runCatching { cl.loadClass(CLS_BACK_ANIMATION_ADAPTER) }.getOrNull()
            val mIsAnimatable = adapterCls?.let {
                runCatching {
                    it.getDeclaredMethod("isAnimatable", java.lang.Integer.TYPE)
                        .apply { isAccessible = true }
                }.getOrNull()
            }
            val fSupported = adapterCls?.let {
                runCatching {
                    it.getDeclaredField("mSupportedAnimators").apply { isAccessible = true }
                }.getOrNull()
            }

            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("pb_diag_type")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        val result = chain.proceed()
                        runCatching {
                            if (!pbActive()) return@runCatching
                            val type = mGetType?.let { runCatching { it.invoke(result) }.getOrNull() } as? Int
                            val name = type?.let { t ->
                                mTypeToString?.let {
                                    runCatching { it.invoke(null, t) }.getOrNull() as? String
                                } ?: fallbackTypeName(t)
                            } ?: "null"
                            val prep = result?.let { r ->
                                mPrep?.let { runCatching { it.invoke(r) }.getOrNull() as? Boolean }
                            }
                            val cbPresent = result?.let { r ->
                                mCb?.let { runCatching { it.invoke(r) != null }.getOrNull() }
                            }
                            // args[1] 是这次返回要用的适配器，supported 就从它身上读
                            val adapter = chain.args.getOrNull(1)
                            val animatable = if (adapter != null && type != null) {
                                mIsAnimatable?.let {
                                    runCatching { it.invoke(adapter, type) }.getOrNull() as? Boolean
                                }
                            } else null
                            val supported = adapter?.let { a ->
                                fSupported?.let {
                                    runCatching {
                                        val v = it.get(a)
                                        if (v is IntArray) v.contentToString() else null
                                    }.getOrNull()
                                }
                            }
                            // 字段顺序与 完全一致，旧日志过滤规则可照搬
                            cseLog(
                                Log.INFO, TAG,
                                "event=predictive_back_diag id=pb_diag_type " +
                                    "info=${if (result != null) "obj" else "null"} " +
                                    "type=$type($name) prep=$prep animatable=$animatable " +
                                    "cbPresent=$cbPresent supported=$supported " +
                                    "force_native=$FORCE_NATIVE pb=$PREDICTIVE_BACK " +
                                    "at=$AOSP_TRANSITION pb_gate=${pbActive()}"
                            )
                        }
                        result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=pb_diag_type " +
                    "target=BackNavigationController#startBackNavigation count=${methods.size} " +
                    "getType=${mGetType != null} typeToString=${mTypeToString != null} " +
                    "prep=${mPrep != null} animatable=${mIsAnimatable != null}"
            )
        } catch (t: Throwable) {
            logHookFailure("pb_diag_type", t)
        }

        // 以下两个是 实装的纯诊断钩子：只打日志、不改返回值。
        // 用途是把「放行到底走到哪一步」变成可读证据链：
        //   pb_animatable  → AOSP 最终认定这次返回是否可动画 + 支持的动画类型数组
        //   pb_prepare_anim→ AnimationHandler 是否真的产出了动画 builder
        installPbAnimatableDiag(cl)
        installPbPrepareAnimDiag(cl)
    }

    /**
     * pb_animatable：`android.window.BackAnimationAdapter#isAnimatable()`。
     * 日志形如 `event=pb_animatable backType=3 result=true supported=[0, 1, 2, 3]`。
     * `supported` 读的是同类的 `mSupportedAnimators`（int[]）—— 这个字段是判断
     * 「系统有没有偷偷把某类动画从支持列表里摘掉」的唯一直接证据。
     */
    private fun installPbAnimatableDiag(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_BACK_ANIMATION_ADAPTER)
            val supportedField = runCatching {
                cls.getDeclaredField("mSupportedAnimators").apply { isAccessible = true }
            }.getOrNull()
            val methods = cls.declaredMethods.filter { m ->
                m.name == "isAnimatable" && m.returnType == java.lang.Boolean.TYPE
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_BACK_ANIMATION_ADAPTER#isAnimatable")
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("pb_animatable")
                    .setPriority(Int.MIN_VALUE)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        val result = chain.proceed()
                        runCatching {
                            if (!pbActive()) return@runCatching
                            val backType = (chain.args.firstOrNull() as? Int) ?: -999
                            val supported = runCatching {
                                val v = supportedField?.get(chain.thisObject)
                                if (v is IntArray) v.contentToString() else null
                            }.getOrNull()
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_animatable backType=$backType " +
                                    "result=$result supported=$supported"
                            )
                        }
                        result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=pb_animatable " +
                    "target=BackAnimationAdapter#isAnimatable count=${methods.size} " +
                    "supportedField=${supportedField != null}"
            )
        } catch (t: Throwable) {
            logHookFailure("pb_animatable", t)
        }
    }

    /**
     * pb_prepare_anim：`BackNavigationController$AnimationHandler#prepareAnimation`。
     * 日志形如 `event=pb_prepare_anim backType=3 builder=obj`。
     * builder=null 是「放行成功但动画没建起来」的典型症状 —— 现象上就是没有动画。
     */
    private fun installPbPrepareAnimDiag(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_BACK_NAV_ANIM_HANDLER)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "prepareAnimation" && m.parameterTypes.isNotEmpty()
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_BACK_NAV_ANIM_HANDLER#prepareAnimation")
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("pb_prepare_anim")
                    .setPriority(Int.MIN_VALUE)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        val result = chain.proceed()
                        runCatching {
                            if (!pbActive()) return@runCatching
                            val backType = (chain.args.firstOrNull() as? Int) ?: -999
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_prepare_anim backType=$backType " +
                                    "builder=${if (result == null) "null" else "obj"}"
                            )
                        }
                        result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=pb_prepare_anim " +
                    "target=AnimationHandler#prepareAnimation count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("pb_prepare_anim", t)
        }
    }

    /**
     * BackNavigationInfo 类型名（反编译 framework 的 typeToString() 实测值）。
     * 注意与 AOSP 14 文档顺序不同：0 不是 CALLBACK，4 才是降级终点。
     */
    private fun fallbackTypeName(type: Int?): String = when (type) {
        -1 -> "UNDEFINED"
        0 -> "DIALOG_CLOSE"
        1 -> "RETURN_TO_HOME"
        2 -> "CROSS_ACTIVITY"
        3 -> "CROSS_TASK"
        4 -> "CALLBACK"
        100 -> "CANCEL"
        else -> "?"
    }

    // ==================================================================
    // SystemUI 侧：渲染还原（K3 跨应用 / K4 同应用 / K5 壁纸背景）
    // ------------------------------------------------------------------
    // ColorOS 把 AOSP 的逐帧渲染换成了自己的 ext 弹簧（CrossBackAnimationExt）。
    // 弹簧由 Choreographer 独立帧回调驱动 —— 若不静音，就会和我们的渲染交替
    // 写同一个 transaction，表现为拖拽中背景深浅交替闪烁。
    //
    // 因此架构铁律：
    //   1. ext 渲染入口一律静音（吞掉），唯一渲染者 = 我们；
    //   2. 但 ext 的**弹簧状态机**不能杀 —— finish 时机由弹簧 EndListener 承载
    //      ，自行 finish 会让系统判定收尾未完成 → 弹回重播；
    //   3. 收尾/取消的**逐帧链**在 ColorOS 上不可靠，必须自驱 ValueAnimator。
    // ==================================================================

    /** ext 实例 → 宿主动画实例（type=2 与 type=3 共用，用于静音判定与宿主反查）。 */
    private val pbExtHostMap = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, Any>())

    /** 宿主 → 自驱收尾动画。 */
    private val pbCommitAnims = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, android.animation.ValueAnimator>())

    /** 宿主 → long[]{ 启动时刻, 时长+50ms }，延迟 finish 的安全判据（戳身份）。 */
    private val pbCommitTimes = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, LongArray>())

    /** 宿主 → 自驱取消回落动画。 */
    private val pbCancelAnims = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, android.animation.ValueAnimator>())

    /** 宿主 → 最后一次跟手的触摸 Y（cancel 后 framework 不再回调，无其它来源）。 */
    private val pbLastBackTouch = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, Float>())

    /** 宿主 → 松手时刻的 scrim alpha（收尾从该值续渐隐）。 */
    private val pbScrimAlphaCache = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, Float>())

    /** 宿主 → scrim 层（ensureScrimLayer 创建点捕获，finish 后清除）。 */
    private val pbScrimLayerCache = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, android.view.SurfaceControl>())

    /** 宿主 → 反射解析出的 finishAnimation 方法（按类缓存）。 */
    private val pbFinishMethods = java.util.HashMap<Class<*>, java.lang.reflect.Method>()

    /** 宿主 → 反射解析出的 progressAnimator 字段（按类缓存）。 */
    private val pbAnimatorFields = java.util.HashMap<Class<*>, java.lang.reflect.Field>()

    /** 线性插值：start → target，f ∈ [0,1]。 */
    private fun pbLerp(start: Float, target: Float, f: Float): Float = start + (target - start) * f

    /** 从 RemoteAnimationTarget 反射取 leash（该字段 public，@TestApi）。 */
    private fun pbLeashOf(target: Any?): android.view.SurfaceControl? {
        if (target == null) return null
        return runCatching {
            val f = target.javaClass.getField("leash")
            f.get(target) as? android.view.SurfaceControl
        }.getOrNull()
    }

    /** 沿继承链找 finishAnimation 方法（CrossActivity/CrossTask 各自有实现）。 */
    private fun pbFinishMethodOf(host: Any): java.lang.reflect.Method? {
        pbFinishMethods[host.javaClass]?.let { return it }
        var c: Class<*>? = host.javaClass
        while (c != null) {
            val m = runCatching { c!!.getDeclaredMethod("finishAnimation") }.getOrNull()
            if (m != null) {
                m.isAccessible = true
                pbFinishMethods[host.javaClass] = m
                return m
            }
            c = c.superclass
        }
        return null
    }

    /** 沿继承链找 progress 弹簧字段（mProgressAnimator / progressAnimator 两个名字都试）。 */
    private fun pbAnimatorFieldOf(host: Any): java.lang.reflect.Field? {
        pbAnimatorFields[host.javaClass]?.let { return it }
        var c: Class<*>? = host.javaClass
        while (c != null) {
            val f = runCatching { c!!.getDeclaredField("mProgressAnimator") }.getOrNull()
                ?: runCatching { c!!.getDeclaredField("progressAnimator") }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                pbAnimatorFields[host.javaClass] = f
                return f
            }
            c = c.superclass
        }
        return null
    }

    /**
     * 渲染一帧（K4 专用，type=2）。对应 的 `L()`。
     *
     * @param closingAlpha  closing 的透明度（跟手恒 1，收尾 1-t 渐隐）
     * @param scrimAlpha    非空时用**独立事务**写 scrim（脱离基类 transaction 复用状态）
     * @param closingFling  非空则覆盖 closing 的 FlingMode（收尾用 FLING_SHRINK）
     * @param enteringFling 收尾必须传 FLING_BOUNCE：基类弹簧随 commit 速度
     *                      下探，BOUNCE 无单调 cap，能跟满"下探→回升→1.0"全程；
     *                      传 SHRINK 会被 lastPostCommitFlingScale 钉死在 dip 低点。
     */
    private fun pbRenderFrame(
        fScrim: java.lang.reflect.Field?,
        fClosingTarget: java.lang.reflect.Field,
        fEnteringTarget: java.lang.reflect.Field,
        fClosingRect: java.lang.reflect.Field,
        fEnteringRect: java.lang.reflect.Field,
        mApplyTransform: java.lang.reflect.Method,
        noFling: Any?,
        mApplyTransaction: java.lang.reflect.Method,
        host: Any,
        closingAlpha: Float,
        closingFling: Any?,
        scrimAlpha: Float?,
        enteringFling: Any?
    ) {
        // scrim 独立事务：主渲染异常不得殃及遮罩
        // ① 拖拽帧传 null 会导致拖拽期无遮罩，这里传遮罩 alpha；
        //       ② 若自建遮罩层存在则写自建层（父子关系锚定、必定可见），
        //          否则退回原生 scrim 层。
        // 传进来的 scrimAlpha 已经是**绝对 alpha**（时间包络 × 系统
        //       maxScrimAlpha），这里直接写，不二次缩放（多乘一
        //       次百分比 → 双重衰减）。
        // 无论本帧是否写 scrim，都先把**原生 scrimLayer** 压回 0。
        // 原生在跟手/收尾帧会自行 setAlpha 重新点亮（见 pbScrimNativeSuppress 注释），
        // 只建层时压一次不够 —— 这就是"自建遮罩正常、却另有暗色遮罩盖在上面"的来源。
        // 【回归】：压制与写入**不受门控关闭**——关闭「接管背景」时由我方
        // 把原生 scrim 按原生包络逐帧驱动（值与纯 AOSP 完全一致），修 门控
        // 导致的「原生 scrim 静态不淡出、收尾硬切」。只有**建层**受门控控制。
        // 遮罩：**压制原生 + 写自建必须在同一事务一次提交**（详见 pbScrimWriteFrame）。
        // 拆成两次 apply 时，SurfaceFlinger 会在中间合成一帧"两层都不亮"的画面，
        // 表现为遮罩偶发闪烁。
        pbScrimWriteFrame(host, fScrim, scrimAlpha)
        val closingTarget = runCatching { fClosingTarget.get(host) }.getOrNull()
        val enteringTarget = runCatching { fEnteringTarget.get(host) }.getOrNull()
        val leashC = pbLeashOf(closingTarget)
        val leashE = pbLeashOf(enteringTarget)
        // leash 无效时不仅是 return，还要主动清掉挂在死 leash 上的
        // 分层模糊容器 —— 否则它会以最后一帧 crop 残留在屏幕上。
        if (closingTarget == null || enteringTarget == null) {
            runCatching { pbBlurRemove("render_targets_missing") }
            return
        }
        if (leashC == null || leashE == null || !leashC.isValid || !leashE.isValid) {
            cseLog(
                Log.INFO, TAG,
                "event=pb_render_leash_dead validC=${leashC?.isValid} validE=${leashE?.isValid}"
            )
            runCatching { pbBlurRemove("render_leash_dead") }
            return
        }
        val rectC = runCatching { fClosingRect.get(host) as? android.graphics.RectF }.getOrNull() ?: return
        val rectE = runCatching { fEnteringRect.get(host) as? android.graphics.RectF }.getOrNull() ?: return
        runCatching {
            mApplyTransform.invoke(host, leashC, rectC, closingAlpha, null, closingFling ?: noFling)
        }
        runCatching {
            mApplyTransform.invoke(host, leashE, rectE, 1.0f, null, enteringFling ?: noFling)
        }
        runCatching { mApplyTransaction.invoke(host) }
    }

    /**
     * 把 out 矩形设为 start→target 的插值（对应 的 `O()`，逐字段 lerp）。
     */
    private fun pbLerpRect(out: android.graphics.RectF, start: android.graphics.RectF, target: android.graphics.RectF, f: Float) {
        out.set(
            pbLerp(start.left, target.left, f),
            pbLerp(start.top, target.top, f),
            pbLerp(start.right, target.right, f),
            pbLerp(start.bottom, target.bottom, f)
        )
    }

    /**
     * **以中心为锚**缩放矩形，与 ROM 的 `CrossActivityBackAnimationKt.scaleCentered`
     * 逐指令等价（12 code units）：
     *
     * ```
     * offset(-centerX, -centerY); scale(s); offset(+centerX, +centerY)
     * ```
     *
     * 即「先平移到原点 → 缩放 → 再平移回去」，等效于四边各内缩
     * `(1-s)/2 * w` / `(1-s)/2 * h`，矩形中心不变。
     *
     * 用于 C16 的 entering start 矩形——C16 原生只 `offset` 不缩放，导致背景卡与
     * 前台卡同尺寸（用户反馈「两个卡片大小一模一样」）；这里补一次中心缩放对齐
     * C17 观感（C17 原生 `startEnteringRect` 即带 `scaleCentered`）。
     */
    private fun pbScaleCentered(rect: android.graphics.RectF, scale: Float) {
        if (scale == 1f) return
        // 注意：android.graphics.RectF 的 scale(F) 是 **hidden API**（ROM 内部可用，
        // 编译期不可见），故这里按中心缩放的定义直接改四边：
        //   newHalfW = w*s/2 ; left = cx - halfW*s ...
        val cx = rect.left + rect.width() / 2f
        val cy = rect.top + rect.height() / 2f
        val halfW = rect.width() / 2f * scale
        val halfH = rect.height() / 2f * scale
        rect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    /**
     * 解析 entering 的起止矩形（跟手 / 回落共用）。
     *
     * 【定案：全分支统一一套公式】
     *
     * C16/C17 不能走**两套不同端点**，
     * `live` 参数也不能只给**拖拽帧**用、回落帧走另一套 ——
     * 直接后果就是用户实测到的「**回落动画播放时，后面的卡片有明显的突然
     * 缩放**」：拖拽期用 A 端点、切回落瞬间换成 B 端点，几何必然跳变。
     *
     * 另外 C17 也不能再信任原生字段：反编译实证
     * `CustomCrossActivityBackAnimation#preparePreCommitEnteringRectMovement()`
     * 是 `startEntering.set(startClosing); targetEntering.set(startClosing)`
     * —— **start == target，pre-commit 完全不动**（系统应用常见），照读即
     * 「位移没了」。
     *
     * 因此 ：**C16 / C17 / Default / Custom 一律用下面这套现算公式**，
     * 拖拽帧与回落帧同源同参 —— 既不会再跳变，也不会因变体不同而异。
     *
     * ```
     * off    = enteringStartOffset（取不到时退化为 width * 0.15）
     * start  = back 左偏 off  → 中心缩放 0.9
     * target = start 内缩 10% （= 0.9 * 0.9 = 0.81）
     * ```
     *
     * **终态 0.81 是刻意值**（用户 指定）：前台 closing 的官方终态是
     * `scaleCentered(0.9)`，后台 entering 取 0.81 —— 后台卡**明显小于**
     * 前台卡，消除用户反馈的「前台窗口比后台窗口小」的尺寸倒挂观感。
     *
     * 返回 `Pair(start, target)`；任何异常都回退到同一套兜底（不崩、不黑屏）。
     */
    private fun pbEnteringEndpoints(
        host: Any,
        back: android.graphics.Rect,
        dimen: Float
    ): Pair<android.graphics.RectF, android.graphics.RectF> {
        // 左偏量：优先原生 enteringStartOffset（dimen）；ROM 上取不到该 dimen
        // 时退化为宽度 15%（与 C17 其他变体的下限同款），避免位移恒为 0。
        val off = if (dimen > 0f) dimen else back.width() * 0.15f
        val fallbackStart = android.graphics.RectF(back).apply {
            offset(-off, 0f)
            // 原生 start 只平移不缩放（与前台卡同尺寸）→ 补一次中心缩放，
            // 让背景卡开局即小于前台卡。见 pbScaleCentered 注释。
            pbScaleCentered(this, PB_ENTERING_START_SCALE)
        }
        // 注意：insetY 由**缩放后**的 start 高度推导 —— 随 start 一起等比收敛，
        // 故 C16 专用的 Y 补偿（pbEnteringNeedsYSync）无需额外调整。
        val fallbackInsetY = (fallbackStart.height() * PB_ENTERING_TARGET_INSET) / 2f
        val fallbackTarget = android.graphics.RectF(fallbackStart).apply {
            val dx = (width() * PB_ENTERING_TARGET_INSET) / 2f
            set(left + dx, top + fallbackInsetY, right - dx, bottom - fallbackInsetY)
        }
        return fallbackStart to fallbackTarget
    }


    /** C16 专用的 Y 补偿开关（C17 走 的 touchY 驱动，见调用点注释）。 */
    private fun pbEnteringNeedsYSync(): Boolean = !PB_ANDROID_17

    /**
     * 读取 ext 当前给 entering leash 施加的 **X 位移量**
     * （`CrossBackAnimationExt.mCurrentOpenSpringPos`）。
     *
     * 反编译实证（C17 SystemUI）：
     * `applyTransformForOpeningTarget()` 用
     * `transaction.setPosition(enteringLeash, f, 0f)` 直接设位置，并把同一个值
     * 存进 `mCurrentOpenSpringPos`。我方在 `onGestureProgress` 的 proceed 之后
     * 用 `applyTransform` 写 matrix（`postTranslate(ce.left, ce.top)`），而 SF 侧
     * layer 的最终位置是 **position + matrix translate** —— 二者叠加。
     * 系统应用（有 `mOpeningContinuePosition`，即"返回动画延续"）的 f 明显
     * 非零，叠加后位移就偏了。读回这个值即可在写矩形时抵消掉。
     *
     * 取不到（字段不存在 / 类型不符 / 异常）时返回 0f —— 退化为"不抵消"，
     * 与 及更早的行为一致，不会引入新的崩溃面。
     */
    private fun pbExtOpenSpringPos(host: Any): Float {
        return runCatching {
            val ext = pbFieldOf(host, "backAnimationExt")?.get(host) ?: return 0f
            pbFieldOf(ext, "mCurrentOpenSpringPos")?.getFloat(ext) ?: 0f
        }.getOrDefault(0f)
    }

    /**
     * 延迟 finish 的安全判据：捕获的 target 引用是否已变。
     * 引用一致 = 仍是本轮过渡 → 幂等 finish；已变 = 新过渡接手 → 放弃，
     * 否则会 release 掉新手势正在用的 leash。
     */
    private fun pbTargetsUnchanged(
        host: Any,
        fClosingTarget: java.lang.reflect.Field,
        fEnteringTarget: java.lang.reflect.Field,
        capClosing: Any?,
        capEntering: Any?
    ): Boolean {
        val nowC = runCatching { fClosingTarget.get(host) }.getOrNull()
        val nowE = runCatching { fEnteringTarget.get(host) }.getOrNull()
        return nowC === capClosing && nowE === capEntering
    }

    /**
     * 幂等 finish：target 引用未变才调 finishAnimation（基类实现可重入）。
     */
    private fun pbFinishIfSameTarget(
        host: Any,
        fClosingTarget: java.lang.reflect.Field,
        fEnteringTarget: java.lang.reflect.Field,
        capClosing: Any?,
        capEntering: Any?
    ) {
        runCatching {
            // WM 已直接结束本轮动画（Runner.onAnimationCancelled 里
            // release 过 leash）—— 此时再 finish 会二次 release 并可能踩到
            // 新一轮的 leash（黑屏/崩溃）。自驱动画被取消时其 EndListener 仍会
            // 走到这里，必须拦下。
            if (pbBlur.wmCancelled) return
            if (pbTargetsUnchanged(host, fClosingTarget, fEnteringTarget, capClosing, capEntering)) {
                pbFinishMethodOf(host)?.invoke(host)
            }
        }
    }

    /**
     * 静音 ext 的一个渲染入口（按方法名 + 参数个数匹配全部重载）。
     *
     * 命中（ext ∈ pbExtHostMap）→ 返回 null 吞掉；未命中 → proceed。
     * 静音是**必须**的：ext 弹簧由 Choreographer 独立帧回调驱动，不静音就会
     * 与我们的渲染在同一 vsync 内交替写 transaction → 拖拽中背景深浅闪烁。
     */
    private fun pbMuteExtMethod(extCls: Class<*>, methodName: String, paramCount: Int, id: String) {
        val methods = extCls.declaredMethods.filter {
            it.name == methodName && it.parameterTypes.size == paramCount
        }
        if (methods.isEmpty()) throw NoSuchMethodException("CrossBackAnimationExt#$methodName/$paramCount")
        methods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId(id)
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!pbActive()) return@intercept chain.proceed()
                    val self = chain.thisObject
                    if (self != null && pbExtHostMap.containsKey(self)) {
                        // 修「回落中重拉 → 窗口静止/黑屏」：静音是给正常
                        // 拖拽/收尾用的（避免与我们的渲染抢 transaction）。但在
                        // 回落动画（mIsCancel=true）期间用户**重新拉出**手势时，
                        // 原生 updateGestureBackProgress 是唯一能让窗口重新跟手
                        // 的路径；无条件吞掉它 = 窗口冻结在原地；同时 Ext 内
                        // 452 行 `if (mIsCancel) return` 也把后续 progress 丢掉，
                        // 而归位 runnable 已在队列 → 画面黑屏。
                        //
                        // 判据：仅当这是 progress 类方法且 ext 正处于回落态
                        // （mIsCancel==true）→ 先复位 mIsCancel 再放行原生方法，
                        // 让窗口按新手势正确归位；其余情况维持静音。
                        val isProgress = methodName == "updateGestureBackProgress"
                        if (isProgress) {
                            val canceling = runCatching {
                                pbFieldOf(self, "mIsCancel")?.getBoolean(self) ?: false
                            }.getOrDefault(false)
                            if (canceling) {
                                runCatching {
                                    pbFieldOf(self, "mIsCancel")?.setBoolean(self, false)
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=pb_cancel_relatch_pass id=$id " +
                                            "(fallback re-grab: let native progress drive window)"
                                    )
                                }
                                return@intercept chain.proceed()
                            }
                        }
                        if (pbHitLogged.add(id)) {
                            cseLog(Log.INFO, TAG, "event=ext_mute_hit id=$id host=type3")
                        }
                        return@intercept null
                    }
                    chain.proceed()
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=$id " +
                "target=CrossBackAnimationExt#$methodName count=${methods.size}"
        )
    }

    // ==================================================================
    // K3_cross_task_native —— 跨应用（type=3）渲染还原
    // ------------------------------------------------------------------
    // CrossTaskBackAnimation 的 AOSP 原生渲染设施（applyTransform / 收尾端点
    // updatePostCommit*Animation）在 ColorOS 上**完好保留**，只是逐帧调用被
    // 委托给了 ext 弹簧。所以 K3 的做法最简单：静音 ext，自己把那几个原生
    // 方法按原样调回来即可。
    //
    // 注意：CrossTaskBackAnimation 与 CrossActivityBackAnimation 是**平行兄弟
    // 类**（各自 extends ShellBackAnimation），字段集不同（m 前缀 vs 无前缀），
    // 不能互相套用反射字段名。
    // ==================================================================
    private fun installCrossTaskNativeHooks(cl: ClassLoader) {
        val taskCls = cl.loadClass(CLS_CROSS_TASK_BACK_ANIM)
        val extCls = cl.loadClass(CLS_CROSS_BACK_EXT)

        // 【安卓 17 健壮性】同 K4：原实现无保护硬取字段，任一字段缺失即
        // 整条 K3（type=3 预返回 + 模糊）中断。这里对**核心依赖**仍硬校验
        // （缺失则明确报错），其余保持原语义 —— 关键差异是下方把「取字段」
        // 与「取方法」的失败面收敛到日志里，便于 C17 实机定位。
        fun tfld(n: String): java.lang.reflect.Field =
            runCatching { taskCls.getDeclaredField(n).apply { isAccessible = true } }
                .getOrElse {
                    cseLog(Log.WARN, TAG, "event=k3_field_missing sdk=${android.os.Build.VERSION.SDK_INT} name=$n")
                    throw it
                }
        fun tmethod(n: String, vararg pt: Class<*>): java.lang.reflect.Method =
            runCatching { taskCls.getDeclaredMethod(n, *pt).apply { isAccessible = true } }
                .getOrElse {
                    cseLog(Log.WARN, TAG, "event=k3_method_missing sdk=${android.os.Build.VERSION.SDK_INT} name=$n")
                    throw it
                }

        val fClosingCurrent = tfld("mClosingCurrentRect")
        val fEnteringCurrent = tfld("mEnteringCurrentRect")
        val fCorner = tfld("mCornerRadius")
        val fClosingTarget = tfld("mClosingTarget")
        val fEnteringTarget = tfld("mEnteringTarget")
        val fBackAnimExt = tfld("mBackAnimationExt")

        val floatCls = java.lang.Float.TYPE
        val mApplyTransform = tmethod(
            "applyTransform", android.view.SurfaceControl::class.java,
            android.graphics.RectF::class.java, floatCls
        )
        val mApplyTransaction = tmethod("applyTransaction")
        val mPostClosing = tmethod("updatePostCommitClosingAnimation", floatCls)
        val mPostEntering = tmethod("updatePostCommitEnteringAnimation", floatCls)

        cseLog(
            Log.INFO, TAG,
            "event=k3_fields_ok sdk=${android.os.Build.VERSION.SDK_INT} " +
                "android17=$PB_ANDROID_17 all_present=true"
        )

        // ── pb_host_bind：构造时把 ext 与宿主绑定 ──
        val ctor = taskCls.declaredConstructors.firstOrNull { it.parameterTypes.size == 3 }
            ?: throw NoSuchMethodException("${CLS_CROSS_TASK_BACK_ANIM}.<init>/3")
        ctor.isAccessible = true
        hook(ctor)
            .setId("pb_host_bind")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    val self = chain.thisObject
                    if (self != null) {
                        val ext = fBackAnimExt.get(self)
                        if (ext != null) pbExtHostMap[ext] = self
                    }
                }
                result
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_host_bind target=CrossTaskBackAnimation.<init>"
        )

        // ── ext 渲染入口静音（6 个） ──
        // 前三个是 的跟手/弹簧入口；后三个是 补的收尾弹簧渲染出口
        // （弹簧本身要放行 —— 它的 EndListener 承载 finish 时机，只杀画面）。
        //
        // 【跨 task 松手后黑屏】注意：这里的「只杀画面」只适用于**窗口卡片**。
        // `applyTransformForCommitOpeningTargetScrimAlpha` 写的不是卡片，而是
        // CrossTaskBackAnimation 的原生 `mScrimLayer` —— 一块黑色 ColorLayer
        // （dex 实证：深色模式 mMaxScrimAlpha=0.8、浅色 0.2，setRelativeLayer
        // 锚在 closingLeash 之下）。静音它 = 收尾期 scrim alpha 停在拖拽末值
        // 再也不淡出，直到 finishAnimation 才被硬拆；用户看到的就是「退出到
        // 上一个 task 后背景黑一下」。该层的淡出现由 pb_commit_native 每帧按
        // `mMaxScrimAlpha * (1 - f)` 补回（AOSP 同款），这里维持静音以免与
        // 我方事务争用。
        pbMuteExtMethod(extCls, "updateGestureBackProgress", 4, "pb_ext_mute_progress")
        pbMuteExtMethod(extCls, "initSpringAnimationOnProgress", 3, "pb_ext_mute_spring_progress")
        pbMuteExtMethod(extCls, "initSpringAnimationOnCancelProgress", 3, "pb_ext_mute_spring_cancel")
        pbMuteExtMethod(extCls, "applyTransformForCommitClosingTarget", 1, "pb_ext_mute_commit_close")
        pbMuteExtMethod(extCls, "applyTransformForCommitOpeningTarget", 1, "pb_ext_mute_commit_open")
        pbMuteExtMethod(
            extCls, "applyTransformForCommitOpeningTargetScrimAlpha", 1, "pb_ext_mute_commit_scrim"
        )

        // ── pb_cancel_native：取消时桥接 framework 原生回落弹簧 ──
        val mOnBackCancelled = cl.loadClass("android.window.BackProgressAnimator")
            .getDeclaredMethod("onBackCancelled", Runnable::class.java)
            .apply { isAccessible = true }
        val cancelMethods = extCls.declaredMethods.filter {
            it.name == "onBackCancelled" && it.parameterTypes.isEmpty()
        }
        if (cancelMethods.isEmpty()) throw NoSuchMethodException("CrossBackAnimationExt#onBackCancelled/0")
        val type2Cls = runCatching { cl.loadClass(CLS_CROSS_BACK_ANIM) }.getOrNull()
        cancelMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_cancel_native")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!pbActive()) return@intercept chain.proceed()
                    val host = chain.thisObject?.let { pbExtHostMap[it] }
                    if (host == null) return@intercept chain.proceed()
                    // cancel = 手指已松开 → 手势存活标记失效。
                    pbGestureLive = false
                    // type=2 交给 K4 的自驱回落
                    if (pbCancelRecoveryArmed && type2Cls?.isInstance(host) == true) {
                        return@intercept chain.proceed()
                    }
                    runCatching {
                        val animator = pbAnimatorFieldOf(host)?.get(host)
                        if (animator != null) {
                            val finishProxy = java.lang.reflect.Proxy.newProxyInstance(
                                cl, arrayOf<Class<*>>(Runnable::class.java)
                            ) { _, _, _ ->
                                runCatching { pbFinishMethodOf(host)?.invoke(host) }
                                null
                            }
                            mOnBackCancelled.invoke(animator, finishProxy)
                        }
                    }
                    if (pbHitLogged.add("cancel")) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=cancel_native_hit id=pb_cancel_native host=bp_animator"
                        )
                    }
                    null
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_cancel_native " +
                "target=CrossBackAnimationExt#onBackCancelled count=${cancelMethods.size}"
        )

        // ── pb_commit_native：收尾（吞掉 ext 弹簧，改调原生收尾端点） ──
        val commitMethods = extCls.declaredMethods.filter {
            it.name == "onGestureCommitted" && it.parameterTypes.size == 3
        }
        if (commitMethods.isEmpty()) throw NoSuchMethodException("CrossBackAnimationExt#onGestureCommitted/3")
        commitMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_commit_native")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!pbActive()) return@intercept chain.proceed()
                    val host = chain.thisObject?.let { pbExtHostMap[it] }
                    // 只看 type=3：type=2 由 K4 的 pb_commit_native2 处理
                    if (host == null || host.javaClass.name != CLS_CROSS_TASK_BACK_ANIM) {
                        return@intercept chain.proceed()
                    }
                    val f = chain.args.getOrNull(2) as? Float ?: return@intercept chain.proceed()
                    runCatching {
                        mPostClosing.invoke(host, f)
                        mPostEntering.invoke(host, f)
                        mApplyTransaction.invoke(host)
                        // 【跨 task 松手后黑屏·根修】补回被静音的原生 scrim 淡出。
                        //
                        // dex 实证（C17 SystemUI 17.99.x）：
                        //  · CrossTaskBackAnimation.ensureScrimLayer 建一块名为
                        //    "Cross-Task back animation scrim" 的黑色 ColorLayer，
                        //    深色模式 mMaxScrimAlpha=0.8、浅色 0.2，
                        //    setRelativeLayer(层, closing.leash, -1) 后 show；
                        //  · 原生收尾帧回调 lambda$initSpringAnimationOnCommit$4
                        //    依次写 closing / entering / **scrimAlpha** /
                        //    applyTransaction。我们静音了这组 ext 渲染出口，其中
                        //    applyTransformForCommitOpeningTargetScrimAlpha 正是
                        //    唯一会让这块黑层淡出的路径 —— 静音后 alpha 冻结在
                        //    拖拽末值，直到 finishAnimation 才硬拆。用户看到的
                        //    「退出到上一个 task 后黑一下」就是它。
                        //
                        // 按 AOSP 同款线性淡出补回：alpha = mMaxScrimAlpha*(1-f)，
                        // f 为 ValueAnimator.getAnimatedFraction()（0→1，500ms）。
                        // 用**独立事务**并立即 apply：绝不写宿主 mTransaction，
                        // 避免与 applyTransaction 争用 / 把失效层引用塞进原生事务
                        // 。
                        val scrim = pbFieldOf(host, "mScrimLayer")?.get(host) as? android.view.SurfaceControl
                        if (scrim != null && scrim.isValid) {
                            val maxAlpha = (runCatching {
                                pbFieldOf(host, "mMaxScrimAlpha")?.getFloat(host)
                            }.getOrNull() ?: 0.5f).coerceIn(0f, 1f)
                            android.view.SurfaceControl.Transaction()
                                .setAlpha(scrim, maxAlpha * (1f - f.coerceIn(0f, 1f)))
                                .apply()
                        }
                    }
                    // 跨 task「播放间隔」兜底 —— 对齐 K4 的
                    // `pbCommitTimes{启动时刻, 450+50ms}` + `pb_finish_guard` 语义
                    // （详见 PB_T3_COMMIT_INTERVAL_MS 的完整说明）。
                    //
                    // 为什么不学 K4 去延迟 finishAnimation：K4 的自驱收尾动画会把
                    // 延迟的那段时间用逐帧运动填满；t3 的收尾只有 commit 时那一帧，
                    // 延迟 finish 只会让画面**冻结**几秒。所以这里只把「播放间隔」
                    // 用在壁纸层/原生色块的对账上 —— 记下本轮层批次戳，间隔走完后
                    // 若层或色块仍在册，说明本轮收尾路径缺失（removeBackground 没
                    // 来），已是孤儿，立刻补拆（色块是直接拆 + 清字段，
                    // 不还原 alpha —— 还原会把纯白孤儿块变成常驻白屏）。
                    //
                    // 正常轮次此刻 removeBackground 早已收层 → 缓存为空 → 空转。
                    // 新一轮建层会推进 pbWpLayerEpoch → 迟到兜底自动作废。
                    //
                    // 【跨 task 松手后黑屏】这里**不可强拆**色块：本轮 t3
                    // 的原生背景色块（浅色模式纯白、深色模式纯黑，z=-1）在收尾
                    // 后仍可能被 WM 的窗口切换事务引用约 2~3s；1s 到点的兜底
                    // 若 force=true 拆掉它，桌面/上一个 task 的透明窗口就会
                    // 短暂露出 SurfaceFlinger 底色 = 用户看到的「黑一下」。
                    // 采用 force=false：只拆旧批次 / 超龄孤儿色块，本轮活跃块
                    // 交给原生 removeBackground 收，真漏收的由 8s 看门狗兜底。
                    val myEpoch = pbWpLayerEpoch
                    mainHandlerOf()?.postDelayed({
                        if (pbWpLayerEpoch != myEpoch) return@postDelayed
                        val hasLayer = synchronized(pbWallpaperLayers) {
                            pbWallpaperLayers.isNotEmpty()
                        }
                        val hasBlock = synchronized(pbNativeBlocks) {
                            pbNativeBlocks.isNotEmpty()
                        }
                        if (!hasLayer && !hasBlock) return@postDelayed
                        cseLog(
                            Log.INFO, TAG,
                            "event=pb_t3_commit_interval_sweep " +
                                "interval_ms=$PB_T3_COMMIT_INTERVAL_MS layers=$hasLayer " +
                                "native_blocks=$hasBlock " +
                                "(round teardown missing -> orphan wallpaper layer/block)"
                        )
                        pbWallpaperSweep("t3_commit_interval", forceNativeBlocks = false)
                    }, PB_T3_COMMIT_INTERVAL_MS)
                    if (pbHitLogged.add("commit")) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=commit_native_hit id=pb_commit_native host=type3"
                        )
                    }
                    null
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_commit_native " +
                "target=CrossBackAnimationExt#onGestureCommitted count=${commitMethods.size}"
        )

        // ── pb_progress_native：跟手（after 补原生渲染） ──
        val progressMethods = taskCls.declaredMethods.filter {
            it.name == "updateGestureBackProgress" &&
                it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == floatCls
        }
        if (progressMethods.isEmpty()) {
            throw NoSuchMethodException("${CLS_CROSS_TASK_BACK_ANIM}#updateGestureBackProgress")
        }
        progressMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_progress_native")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val result = chain.proceed()
                    val host = chain.thisObject
                    if (pbActive() && host != null) {
                        // 手势进行中 → 看门狗续期标记保持置活。
                        pbGestureLive = true
                        if (pbHitLogged.add("progress3")) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=progress_native_hit id=pb_progress_native host=type3"
                            )
                        }
                        runCatching {
                            val ct = fClosingTarget.get(host)
                            val et = fEnteringTarget.get(host)
                            val lc = pbLeashOf(ct)
                            val le = pbLeashOf(et)
                            if (ct != null && et != null && lc != null && le != null) {
                                val corner = fCorner.getFloat(host)
                                val rc = fClosingCurrent.get(host) as? android.graphics.RectF
                                val re = fEnteringCurrent.get(host) as? android.graphics.RectF
                                if (rc != null && re != null) {
                                    mApplyTransform.invoke(host, lc, rc, corner)
                                    mApplyTransform.invoke(host, le, re, corner)
                                    mApplyTransaction.invoke(host)
                                }
                            }
                        }
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_progress_native " +
                "target=CrossTaskBackAnimation#updateGestureBackProgress count=${progressMethods.size}"
        )
    }

    /** K4 的取消回落主路径是否已安装（决定 K3 的 cancel 桥接是否让路）。 */
    @Volatile
    private var pbCancelRecoveryArmed: Boolean = false

    // ---------- 手势存活标记（预返回看门狗续期依据） ----------

    /**
     * 「手指仍在屏上」标记：看门狗触发时若为 true 则顺延强杀。
     *
     *  - `onBackStarted`：置活并记录起始时刻（续期上限的计时基准）；
     *  - 进度帧（t2 `onGestureProgress` / t3 `updateGestureBackProgress`）：保持置活
     *    —— ⚠️ 手指**不动**时没有帧，所以不能用「帧新鲜度」判活，必须用状态位；
     *  - commit / cancel / finishAnimation（各路径汇口）：清除。
     */
    @Volatile
    private var pbGestureLive: Boolean = false

    /** 当前手势轮次 onBackStarted 的时刻（elapsedRealtime），续期上限从它起算。 */
    @Volatile
    private var pbGestureStartedAtMs: Long = 0L

    /**
     * 单轮手势允许看门狗顺延的最大总时长（自 onBackStarted 起算）。
     * 防止结束事件丢失导致标记卡死 → 无限顺延。
     */
    private val PB_GESTURE_LIVE_MAX_MS = 120_000L

    // ---------- K4 共享反射上下文（安装时解析，多个 hook 复用） ----------
    private var pbK4Base: Class<*>? = null
    private var pbK4GestureProgress: java.lang.reflect.Field? = null
    private var pbK4CurrentClosing: java.lang.reflect.Field? = null
    private var pbK4CurrentEntering: java.lang.reflect.Field? = null
    private var pbK4BackAnimRect: java.lang.reflect.Field? = null
    private var pbK4Context: java.lang.reflect.Field? = null
    private var pbK4ScrimLayer: java.lang.reflect.Field? = null
    private var pbK4MaxScrimAlpha: java.lang.reflect.Field? = null
    private var pbK4ClosingTarget: java.lang.reflect.Field? = null
    private var pbK4EnteringTarget: java.lang.reflect.Field? = null
    private var pbK4TriggerBack: java.lang.reflect.Field? = null
    private var pbK4ApplyTransform: java.lang.reflect.Method? = null
    private var pbK4ApplyTransaction: java.lang.reflect.Method? = null
    private var pbK4GetYOffset: java.lang.reflect.Method? = null
    private var pbK4NoFling: Any? = null
    private var pbK4FlingShrink: Any? = null
    private var pbK4FlingBounce: Any? = null
    private var pbK4Interpolator: android.view.animation.Interpolator? = null
    private var pbK4DimenId: Int = 0

    // 【C17 几何】entering 起止矩形。C16/C17 两代 ROM 都在
    // `startBackAnimation()` 内调用 `preparePreCommitEnteringRectMovement()`
    // 时把这两个字段算好（onGestureProgress 必在其后触发），所以直接读原生
    // 字段 = 拿到 ROM 自己算出的 entering 几何，**不需要在模块里复刻公式**。
    //
    // 为什么必须读原生而不是复刻：C17 把该公式整个改写了 ——
    //   C16: start=set(closing)→offset(-enteringStartOffset,0)；target=scaleCentered(0.9)
    //   C17: start=set(closing)→scaleCentered(min(0.95,(closing.h-2*corner)/entering.h))
    //              →offset(-max(entering.w*0.15, enteringStartOffset),0)；
    //        target=scaleCentered(0.85)。
    // 复用原生字段可让「ROM 再改公式」时模块自动跟随。
    private var pbK4StartEntering: java.lang.reflect.Field? = null
    private var pbK4TargetEntering: java.lang.reflect.Field? = null
    private var pbK4StartClosing: java.lang.reflect.Field? = null

    /** 进入收尾/回落前的公共前置清理（cancel 旧动画 + 清戳）。 */
    private fun pbResetCommitState(host: Any) {
        pbCommitAnims.remove(host)?.cancel()
        pbCommitTimes.remove(host)
    }

    /**
     * 自驱收尾动画。
     *
     * 为什么必须自驱：ColorOS 的 ext.onGestureCommitted(3参) 原实现只启动弹簧、
     * **丢弃 fraction 参数**，逐帧转发链（基类 ValueAnimator → onPostCommitProgress
     * → ext）在 ColorOS 上只见一次调用。依赖它 = 收尾只剩一帧。
     *
     * 几何/曲线全部取自 AOSP 官方源码（libs/WindowManager/Shell/.../back/
     * DefaultCrossActivityBackAnimation.kt @main，即 ColorOS 反编译类的原型）：
     *  * 几何 = Default 原版：closing 起点=跟手快照 → 终点=全屏矩形平移
     *    (startClosing.left + enteringStartOffset)；entering 起点=跟手快照 → 全屏。
     *    （的 0.9 inset 终点 / 的触点锚定起点均废弃：前者锚点贴顶，
     *    后者在 ColorOS 上 initialTouchPos 未按 AOSP 维护，pivot 恒 (0,0)，
     *    实机 entering 从左侧长出 = 翻车回退。）
     *  * closing alpha = max(1 − 5·linear, 0)：200ms 快淡（AOSP 同款），
     *    rect 插值仍走 EMPHASIZED；scrim 亦按 linear 淡出。
     *  * fling 弹簧（"快速滑动才看得到缩放"的主因子）：AOSP 对 closing/entering
     *    都用 FLING_BOUNCE，startVelocity = velocity×100×(1−0.9)×edgeFactor(2)，
     *    k=STIFFNESS_LOW(200)、ζ=DAMPING_RATIO_LOW_BOUNCY(0.75)——先缩过头
     *    再弹回。ColorOS 把系数砍到 ×10 → 下探深度减半 → 快滑时几乎无缩放观感。
     *    CSE 侧自驱等价弹簧（半隐式欧拉数值积分），逐帧 scaleCentered 乘进
     *    矩形，applyTransform 走 NO_FLING——零宿主字段依赖，基类弹簧照跑无害。
     *  * 轻点保底：commit 时 gestureProgress < 0.1 → startVelocity ≥ 120（AOSP 同款）。
     * 结束**不主动 finish**，交给弹簧 EndListener—— 自行 finish 会打乱
     * 系统返回状态机导致弹回重播。
     */
    private fun pbStartCommitAnim(host: Any, velocity: Float, retry: Int) {
        // commit = 手指已松开 → 手势存活标记立即失效（看门狗恢复强杀权）。
        pbGestureLive = false
        // WM 已直接结束本轮（leash 已 release）→ 不起自驱动画，
        // 否则在死 leash 上渲染 = 黑屏 + SIGSEGV。
        if (pbBlur.wmCancelled) return
        // 【致命修复】**先换代、后 cancel**。
        //
        // 的写法是 `remove(host)?.also{ it.cancel() }` 再 `gen++` —— 顺序错了：
        // ValueAnimator.cancel() 会**同步**回调 onAnimationEnd，而此刻 gen 还没
        // ++，旧动画的 stale 判定（pbBlur.gen != myGen）读到的是**旧代数** →
        // 判定"不 stale" → 照样执行 pbFinishIfSameTarget / 恢复写窗口矩形 →
        // 这正是用户看到的"拦截写了却完全没生效"（黑屏 + 窗口静止）。
        //
        // 正确顺序：先把旧动画从 map 摘掉、立刻 gen++，使它们的同步/迟到回调
        // 在进入时就读到新代数而失效；最后才 cancel（cancel 只负责停帧写入）。
        val hadCancel = pbCancelAnims.remove(host)
        val hadCommit = pbCommitAnims.remove(host)
        if (hadCommit != null || hadCancel != null) {
            pbBlur.gen++
            cseLog(
                Log.INFO, TAG,
                "event=pb_cycle_conflict_kill host=commit new=commit " +
                    "killedCancel=${hadCancel != null} killedCommit=${hadCommit != null} " +
                    "gen=${pbBlur.gen}"
            )
        }
        hadCancel?.let { runCatching { it.cancel() } }
        hadCommit?.let { runCatching { it.cancel() } }
        val fCT = pbK4ClosingTarget ?: return
        val fET = pbK4EnteringTarget ?: return
        val fCC = pbK4CurrentClosing ?: return
        val fCE = pbK4CurrentEntering ?: return
        val fBack = pbK4BackAnimRect ?: return
        val mApply = pbK4ApplyTransform ?: return
        val mTrans = pbK4ApplyTransaction ?: return

        // 此处原有的 `pbCommitAnims.remove(host)?.cancel()` 已移除（冲突
        // 拦截处已完成 remove+gen+++cancel，避免越界重复）。
        pbCommitTimes.putIfAbsent(
            host, longArrayOf(android.os.SystemClock.elapsedRealtime(), 500L)
        )

        val ct = runCatching { fCT.get(host) }.getOrNull()
        val et = runCatching { fET.get(host) }.getOrNull()
        val lc = pbLeashOf(ct)
        val le = pbLeashOf(et)
        if (ct == null || et == null || lc == null || le == null || !lc.isValid || !le.isValid) {
            // leash 未就绪（首次预返回 targets 概率未 attach）→ 32ms 重试最多 5 次
            if (retry < 5) {
                val stamp = pbCommitTimes[host]
                mainHandlerOf()?.postDelayed({
                    if (pbCommitAnims.containsKey(host) || pbCommitTimes[host] !== stamp) return@postDelayed
                    runCatching { pbStartCommitAnim(host, velocity, retry + 1) }
                }, 32L)
            }
            return
        }

        val startClosing = android.graphics.RectF(
            runCatching { fCC.get(host) as? android.graphics.RectF }.getOrNull() ?: return
        )
        val back = runCatching { fBack.get(host) as? android.graphics.Rect }.getOrNull() ?: return
        val dimen = runCatching {
            (pbK4Context?.get(host) as? android.content.Context)
                ?.resources?.getDimension(pbK4DimenId)
        }.getOrNull() ?: 0f

        // ── entering 收尾起点：跟手末帧快照（AOSP Default 原版行为）──
        // AOSP: onGestureCommitted 里 startEnteringRect.set(currentEnteringRect)，
        // 从手势结束时的实际渲染态（0.9 缩放+偏移）展开回全屏，零跳变。
        // 快照为空（极快手势 0 跟手帧）时退化为 canonical 左偏+0.9 几何兜底。
        val snapE = runCatching { fCE.get(host) as? android.graphics.RectF }.getOrNull()
        val commitStartEntering = if (snapE != null && !snapE.isEmpty) {
            android.graphics.RectF(snapE)
        } else {
            android.graphics.RectF(back).apply {
                offset(-dimen, 0f)
                inset(width() * 0.1f / 2f, height() * 0.1f / 2f)
            }
        }

        val targetEntering = android.graphics.RectF(back)
        val targetClosing = android.graphics.RectF(back).apply {
            // AOSP Default: targetClosingRect = backAnimRect.offset(currentClosing.left
            // + enteringStartOffset)——全尺寸矩形平移滑出；closing 的"缩放观感"来自
            // 0.9 起步态 + fling 弹簧下探 + 200ms 快淡的组合，而非终点自带缩放
            // 。
            offset(startClosing.left + dimen, 0f)
        }

        val duration = runCatching {
            host.javaClass.getMethod("getPostCommitAnimationDuration").invoke(host) as? Long
        }.getOrNull() ?: 450L
        if (duration <= 0) return
        val stampNow = longArrayOf(android.os.SystemClock.elapsedRealtime(), duration + 50)
        pbCommitTimes[host] = stampNow
        // 层组代数快照 —— 结束销毁判据（见 onAnimationEnd）
        val myEpoch = pbBlur.epoch

        // 遮罩峰值 = 系统原生的 maxScrimAlpha（深色 0.8 / 浅色 0.2）；
        // 收尾包络 (1−raw) 由系统曲线决定，这里只取它的幅度。
        val scrimMax = runCatching { pbK4MaxScrimAlpha?.getFloat(host) }.getOrNull() ?: 0.5f
        val interp = pbK4Interpolator

        // ── 自驱 fling 弹簧（等价 AOSP FLING_BOUNCE 路径）──
        // x'' = −k(x−100) − c·x'；k=200（STIFFNESS_LOW），ζ=0.75（LOW_BOUNCY）
        // → c = 2ζ√k。startVelocity = velocity×100×(1−MAX_SCALE)×edgeFactor(2)，
        // coerce [0,1000]；commit 时 gestureProgress<0.1（轻点）保底 ≥120。
        // ColorOS 基类同款弹簧只有 ×10 系数（下探深度减半），这里是 ×20 全量。
        val gp0 = runCatching { pbK4GestureProgress?.getFloat(host) }.getOrNull() ?: 1f
        var sv = velocity * 100f * (1f - 0.9f) * 2f
        if (gp0 < 0.1f) sv = maxOf(sv, 120f)
        sv = sv.coerceIn(0f, 1000f)
        val springK = 200f
        val springC = 2f * 0.75f * kotlin.math.sqrt(springK)
        var sx = 100f
        var svx = -sv
        var lastNanos = android.os.SystemClock.elapsedRealtimeNanos()

        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply { setDuration(duration) }
        anim.addUpdateListener { va ->
            runCatching {
                // 弹簧推进（半隐式欧拉 4 子步，16ms 帧距下误差可忽略）
                val now = android.os.SystemClock.elapsedRealtimeNanos()
                var dtMs = (now - lastNanos) / 1_000_000f
                lastNanos = now
                if (dtMs <= 0f) dtMs = 1f
                if (dtMs > 100f) dtMs = 100f
                val sub = 4
                val h = dtMs / 1000f / sub
                var i = 0
                while (i < sub) {
                    svx += (-springK * (sx - 100f) - springC * svx) * h
                    sx += svx * h
                    i++
                }
                // fling 乘数：1.0 为中性；下探 <1（快滑加深缩放）、回弹可微过冲，
                // 上限 1.1 防御数值发散（真实速度域到不了）
                val fling = (sx / 100f).coerceIn(0.5f, 1.1f)
                val flingInset = (1f - fling) / 2f
                val raw = va.animatedFraction
                val t = interp?.getInterpolation(raw) ?: raw
                val cc = fCC.get(host) as? android.graphics.RectF ?: return@runCatching
                val ce = fCE.get(host) as? android.graphics.RectF ?: return@runCatching
                pbLerpRect(cc, startClosing, targetClosing, t)
                // AOSP applyTransform(flingMode≠NO_FLING): tempRectF.scaleCentered(mult)
                // 的等价实现——绕中心缩放后走 NO_FLING，applyTransform 只做矩阵映射
                cc.inset(cc.width() * flingInset, cc.height() * flingInset)
                pbLerpRect(ce, commitStartEntering, targetEntering, t)
                ce.inset(ce.width() * flingInset, ce.height() * flingInset)
                pbRenderFrame(
                    pbK4ScrimLayer, fCT, fET, fCC, fCE, mApply, pbK4NoFling, mTrans,
                    // closingAlpha = max(1−5·linear, 0)（AOSP：200ms 全淡，用 linear
                    // 而非 EMPHASIZED 插值后）；scrim 同按 linear；FlingMode 全 NO_FLING
                    host, maxOf(1f - raw * 5f, 0f), null, scrimMax * (1f - raw), null
                )
                // 分层模糊：收尾随 closing 一起线性归零（学 type=3，起点 R/2）
                if (pbLayerBlurOn() && pbBlur.scFront != null) {
                    val rL = pbBlurSettingPx()
                    if (rL > 0) pbLayerBlurFrame(cc, ((rL / 2f) * (1f - raw)).toInt())
                }
            }
        }
        // 快照当前层组代数 —— 旧周期被新周期接管时 gen 会推进，
        // 本动画的迟到回调据此判定"我已过期"，不销毁新周期的层。
        val myGen = pbBlur.gen
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                // 模糊的确定性销毁点；不能依赖系统侧回调链
                // （(d) onPostCommitProgress f>=1 / (h) finishAnimation ← ext
                // EndListener）：链路任一环节缺席（f 不到 1 / finish 走了没 hook 的入口），
                // 收尾动画结束后模糊层就会残留可见。
                // 自驱动画跑完是我们完全掌控的时刻：半径此刻已归零（update 末帧
                // raw=1 → 0），直接 remove 无视觉跳变。
                // 判据从「未被 cancel」换成层组代数 —— 被系统丢弃/打断
                // （截屏、强制跳转）的动画也会走到这里且没有新一轮接管，
                // epoch 未变 → 照删；被新一轮手势接管时 epoch 已变 → 不删。
                // **再加 gen 判据**。epoch 只在"层组真正重建"时推进，而
                // 的 leash 复用门让层组被复用 → epoch 不动 → 被新周期接管
                // 的旧动画照样执行删除（黑屏）；gen 在每次周期交替时都推进，
                // 因此能可靠拦住它。
                val stale = pbBlur.gen != myGen
                if (!stale && pbBlur.epoch == myEpoch) {
                    runCatching { pbBlurRemove("t2_commit_end") }
                } else if (stale) {
                    cseLog(
                        Log.INFO, TAG,
                        "event=pb_commit_end_stale gen=$myGen now=${pbBlur.gen} " +
                            "(superseded by new cycle, drop)"
                    )
                }
                val stamp = pbCommitTimes[host]
                mainHandlerOf()?.postDelayed({
                    if (stale) return@postDelayed
                    if (pbCommitTimes[host] !== stamp) return@postDelayed
                    pbFinishIfSameTarget(host, fCT, fET, ct, et)
                }, duration + 500L)
            }
        })
        pbCommitAnims[host] = anim
        anim.start()
        // watchdog：防 activity 卡死长尾
        val wdStamp = pbCommitTimes[host]
        mainHandlerOf()?.postDelayed({
            if (pbCommitTimes[host] !== wdStamp) return@postDelayed
            runCatching { anim.cancel() }
            // watchdog 走 cancel，上面回调里不会删，这里显式补
            runCatching { pbBlurRemove("t2_commit_watchdog") }
            pbFinishIfSameTarget(host, fCT, fET, ct, et)
        }, duration + 2000L)
        if (pbHitLogged.add("commit_anim")) {
            cseLog(Log.INFO, TAG, "event=commit_anim_started host=type2 duration=$duration")
        }
    }

    /**
     * 自驱取消回落。
     *
     * 原实现桥接 BackProgressAnimator 的回落弹簧，但**停留后 cancel 需要弹簧
     * start() 重启**，异常被吞掉即无渲染无 finish = 冻结 + 背景层裸露黑屏。
     * 这里彻底绕开弹簧活性依赖：以松手时刻 progress 为起点自驱 220ms 回落。
     */
    private fun pbRunCancelRecovery(host: Any) {
        // cancel = 手指已松开 → 手势存活标记失效（看门狗恢复强杀权）。
        pbGestureLive = false
        // 同 pbStartCommitAnim —— WM 已结束本轮则不起自驱动画。
        if (pbBlur.wmCancelled) return
        // **跨周期冲突拦截**（用户第 2 个 bug 的核心）。
        //
        // 现场：收尾动画（commit，450ms）还在跑，用户下落回拉手势再次触发预返回。
        // 这是"新周期接管旧周期"场景；若只处理"旧周期残留动画"这一半：
        //   - 旧 commit 的自驱 ValueAnimator 仍在跑 → 每帧把窗口矩形强行写回
        //     旧周期的插值位置 → 新周期写的位置每帧被覆盖 = **窗口静止**；
        //   - 旧 commit 的 onAnimationEnd 卸载时只判 epoch（见 pbStartCommitAnim），
        //     而 epoch 在层组复用时不推进 → 旧回调照样
        //     执行 pbFinishIfSameTarget / pbBlurRemove → **黑屏**。
        //
        // 拦截：进入新周期前，先把同宿主上所有在跑的旧周期动画**摘除并换代**，
        // 使它们的同步/迟到回调全部失效。
        //
        // 原写法 `remove(host)?.also{ it.cancel() }` 再 gen++ 是错的 ——
        // ValueAnimator.cancel() **同步**回调 onAnimationEnd，而当时 gen 尚未 ++，
        // 旧回调的 stale 判定读到旧代数 → 判定"不 stale" → 照走
        // pbFinishIfSameTarget（黑屏）+ 每帧写回旧矩形（窗口静止）。
        // 这就是"拦截写了却没生效"的真身。
        val hadCommit = pbCommitAnims.remove(host)
        val hadCancel = pbCancelAnims.remove(host)
        if (hadCommit != null || hadCancel != null) {
            // 换代：使旧动画的 onAnimationEnd 判据（epoch/gen 快照）立即失效。
            pbBlur.gen++
            cseLog(
                Log.INFO, TAG,
                "event=pb_cycle_conflict_kill host=cancel new=fallback " +
                    "killedCommit=${hadCommit != null} killedCancel=${hadCancel != null} " +
                    "gen=${pbBlur.gen}"
            )
        }
        hadCommit?.let { runCatching { it.cancel() } }
        hadCancel?.let { runCatching { it.cancel() } }
        val fCT = pbK4ClosingTarget ?: return
        val fET = pbK4EnteringTarget ?: return
        val fCC = pbK4CurrentClosing ?: return
        val fCE = pbK4CurrentEntering ?: return
        val fBack = pbK4BackAnimRect ?: return
        val mApply = pbK4ApplyTransform ?: return
        val mTrans = pbK4ApplyTransaction ?: return

        // 此处原有的 `pbCancelAnims.remove(host)?.cancel()` 已移除 ——
        // 上面冲突拦截处已完成 remove+gen+++cancel，这里再 remove 只会是
        // 冗余残留（且落在 myGen 快照之前，徒增歧义）。

        // 层组代数快照 —— 回落结束的销毁判据（见 onAnimationEnd）
        val myEpoch = pbBlur.epoch
        // 周期代数快照（跨周期冲突拦截的判据，见 onAnimationEnd）
        val myGen = pbBlur.gen

        val p0 = runCatching {
            pbK4GestureProgress?.getFloat(host)?.coerceIn(0f, 1f)
        }.getOrNull() ?: 0f
        val startClosing = android.graphics.RectF(
            runCatching { fCC.get(host) as? android.graphics.RectF }.getOrNull()
                ?: android.graphics.RectF()
        )
        val startEntering = android.graphics.RectF(
            runCatching { fCE.get(host) as? android.graphics.RectF }.getOrNull()
                ?: android.graphics.RectF()
        )
        val back = runCatching { fBack.get(host) as? android.graphics.Rect }.getOrNull()

        // 端点缺失：不 proceed（ext 取消弹簧已静音，proceed 有 NPE 风险），
        // 降级为无动画幂等 finish
        if (back == null || back.isEmpty) {
            val c0 = runCatching { fCT.get(host) }.getOrNull()
            val e0 = runCatching { fET.get(host) }.getOrNull()
            // 直通 finish 无动画回调，模糊在此显式销毁（幂等）
            runCatching { pbBlurRemove("t2_cancel_fast") }
            mainHandlerOf()?.postDelayed({
                pbFinishIfSameTarget(host, fCT, fET, c0, e0)
            }, 16L)
            cseLog(Log.INFO, TAG, "event=cancel_recovery_endpoint_miss id=pb_cancel_recovery")
            return
        }

        val touchY = pbLastBackTouch[host] ?: 0f
        val backTop = back.top.toFloat()
        val c0 = runCatching { fCT.get(host) }.getOrNull()
        val e0 = runCatching { fET.get(host) }.getOrNull()

        // 轻点即取消（p₀≈0）：跳过动画直接排幂等 finish
        if (p0 < 0.02f) {
            // 直通 finish 无动画回调，模糊在此显式销毁（幂等）
            runCatching { pbBlurRemove("t2_cancel_fast") }
            mainHandlerOf()?.postDelayed({
                pbFinishIfSameTarget(host, fCT, fET, c0, e0)
            }, 16L)
            cseLog(Log.INFO, TAG, "event=cancel_recovery_zero_finish id=pb_cancel_recovery")
            return
        }

        // 同上：回落帧的遮罩峰值同样取系统原生 maxScrimAlpha
        val scrimMax = runCatching { pbK4MaxScrimAlpha?.getFloat(host) }.getOrNull() ?: 0.5f
        val dimen = runCatching {
            (pbK4Context?.get(host) as? android.content.Context)
                ?.resources?.getDimension(pbK4DimenId)
        }.getOrNull() ?: 0f
        // entering 端点：C17 直读原生 startEnteringRect/targetEnteringRect
        // （ROM 改写过的公式），C16 沿用旧复刻。见 pbEnteringEndpoints 注释。
        val (enteringStart, enteringTarget) = pbEnteringEndpoints(host, back, dimen)
        val insetY = (enteringStart.height() * 0.1f) / 2f
        val ySync = pbEnteringNeedsYSync()
        val targetFull = android.graphics.RectF(back)

        cseLog(Log.INFO, TAG, "event=cancel_recovery_start progress=$p0 touchY=$touchY")

        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply { setDuration(220L) }
        anim.addUpdateListener { va ->
            runCatching {
                val raw = va.animatedFraction
                val t = (1f - (pbK4Interpolator?.getInterpolation(raw) ?: raw)) * p0
                val cc = fCC.get(host) as? android.graphics.RectF ?: return@runCatching
                val ce = fCE.get(host) as? android.graphics.RectF ?: return@runCatching
                // closing：快照 → 全屏（恢复分数 rec: 0→1；不能用剩余
                // 手势进度 t(p0→0) 当 lerp 分数，否则首帧即跳到"快照→全屏"的 p0 处、
                // 再反向缩回手势态，且跳大的 closing 首帧就盖住 entering，两个界面
                // 的缩放动画全部不可见）。t/p0 恒 ∈ (0,1]，p0 ≥ 0.02 已提前返回。
                // entering 走的是手势参数化（lerp(enteringStart, enteringTarget, t)
                // 本身就是正确的倒放），保持 t 不动。
                val rec = 1f - t / p0
                pbLerpRect(cc, startClosing, targetFull, rec)
                val yOffset = pbK4GetYOffset?.let {
                    runCatching { it.invoke(host, cc, touchY) as? Float }.getOrNull()
                }
                if (yOffset != null) cc.offset(0f, yOffset)
                // entering：AOSP 几何（全分支统一现算端点）
                pbLerpRect(ce, enteringStart, enteringTarget, t)
                // 同 Y 严格化 —— **仅 C16**：C17 原生 entering 由
                // `offset(-x,0)` + `scaleCentered` 构成，Y 不随进度变化；
                // 再叠加这个以 cc.top 为自变量的 Y 补偿正是 C17 上
                // 「手指左右移、卡片上下移」的根源。
                if (ySync) ce.offset(0f, (cc.top - backTop) - (insetY * t))
                // 【C17 回归 AOSP 标准】回落帧与拖拽帧同参：C17 不做 getXOffset
                // / 同步偏移那类补偿。
                // 【Y 跟手恢复·回落帧】与拖拽帧**同一公式**：从 closing 本帧
                // 几何反推纯跟手 Y 分量（剔除中心缩放的 top 增量）叠加给 entering
                // —— rec=0 时 cc=跟手末帧快照 → 与拖拽末帧严格连续，无跳变。
                if (PB_ANDROID_17) {
                    val yFollow = (cc.top - backTop) -
                        (back.height() - cc.height()) / 2f
                    if (yFollow != 0f) ce.offset(0f, yFollow)
                }
                pbK4GestureProgress?.setFloat(host, t)
                pbRenderFrame(
                    pbK4ScrimLayer, fCT, fET, fCC, fCE, mApply, pbK4NoFling, mTrans,
                    host, 1f, null, (t / p0) * scrimMax, null
                )
                // 分层模糊：回落按手势进度回卷，窗口退回起点即归零
                if (pbLayerBlurOn() && pbBlur.scFront != null) {
                    if (pbBlur.cancelStartFront <= 0) {
                        pbBlur.cancelStartFront = pbBlur.currentFront
                    }
                    pbLayerBlurFrame(cc, (pbBlur.cancelStartFront * (t / p0)).toInt())
                }
            }
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (runCatching { animation is android.animation.ValueAnimator && !anim.isRunning }.getOrDefault(true)) {
                    // 修「打断后模糊不销毁」：回落跑完**不删层**，只把
                    // 半径归零（视觉上模糊消失）。
                    //
                    // 根因：
                    //   .078 t2_cancel_end 删层  ← 回落结束
                    //   .081 同 tick 重建        ← 但系统 finish 要 13ms 后才到
                    //   .096 finish 被 skip_fresh 拦（age=13ms）← 保护把真 finish 拦了
                    //   → 重建的层残留 2.2 秒才被下一次 cancel_end 清掉
                    // 问题本质：**回落结束 ≠ 整个返回动画结束**。系统 finish /
                    // post_commit_end 才是终点；在这里删层会让 setup 误判
                    // "无层"而重建，随后真 finish 又被新鲜度保护拦下 → 残留。
                    // 不删层后：.081 因幂等门跳过（层还在），真 finish 正常
                    // 销毁（age 从首次创建算 → 远超 100ms，不被拦）。见注释下方
                    // `pbCancelAnims` 的 watchdog 兜底：极端情况下层由 8s 看门狗清。
                    // gen 判据 —— 被新周期（新手势/新回落）接管时，
                    // 本回落的迟到 finish 不执行（否则会 pbFinishIfSameTarget
                    // 杀掉新周期 → 黑屏）。
                    val stale = pbBlur.gen != myGen
                    if (stale) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=pb_cancel_end_stale gen=$myGen now=${pbBlur.gen} " +
                                "(superseded by new cycle, drop)"
                        )
                        return
                    }
                    if (pbBlur.epoch == myEpoch) {
                        pbLayerBlurFrame(null, 0)   // 分层模糊归零
                        pbBlurApply0()              // 主模糊归零（不删层）
                    }
                    mainHandlerOf()?.postDelayed({
                        pbFinishIfSameTarget(host, fCT, fET, c0, e0)
                    }, 16L)
                    cseLog(Log.INFO, TAG, "event=cancel_recovery_finish id=pb_cancel_recovery")
                }
            }
        })
        pbCancelAnims[host] = anim
        anim.start()
        mainHandlerOf()?.postDelayed({
            if (pbCancelAnims[host] !== anim) return@postDelayed
            runCatching { anim.cancel() }
            // watchdog 走 cancel，回调里不会删，这里显式补
            runCatching { pbBlurRemove("t2_cancel_watchdog") }
            pbFinishIfSameTarget(host, fCT, fET, c0, e0)
            cseLog(Log.INFO, TAG, "event=cancel_recovery_watchdog id=pb_cancel_recovery")
        }, 1600L)
    }

    // ==================================================================
    // K4_cross_activity_native —— 同应用（type=2）渲染还原
    // ------------------------------------------------------------------
    // 与 K3 的区别：type=2 的**逐帧 entering 插值被 ColorOS 删掉了**（基类
    // onGestureProgress 只剩 closing），且收尾渲染全在 ext 里。所以 K4 必须
    // 自己补出 AOSP 几何，而不能像 K3 那样直接调回原生方法。
    // ==================================================================
    private fun installCrossActivityNativeHooks(cl: ClassLoader) {
        val baseCls = cl.loadClass(CLS_CROSS_BACK_ANIM)
        val extCls = cl.loadClass(CLS_CROSS_BACK_EXT)
        pbK4Base = baseCls

        // 【安卓 17 健壮性】原实现对本组字段用**无保护的
        // `getDeclaredField`** —— 任何一代 ROM 改掉其中任意一个字段名，
        // 都会抛 NoSuchFieldException 让整个 K4（type=2 预返回 + 模糊）
        // 安装中断、静默全废。现在把「取字段」的失败面收敛成显式日志
        // （哪个字段没了、当前 SDK 多少一目了然），便于 C17 实机定位。
        fun fld(n: String): java.lang.reflect.Field =
            runCatching { baseCls.getDeclaredField(n).apply { isAccessible = true } }
                .getOrElse {
                    cseLog(Log.WARN, TAG, "event=k4_field_missing sdk=${android.os.Build.VERSION.SDK_INT} name=$n")
                    throw it
                }

        val fCurrentClosing = fld("currentClosingRect")
        val fCurrentEntering = fld("currentEnteringRect")
        val fScrimLayer = fld("scrimLayer")
        // 遮罩峰值（深色 0.8 / 浅色 0.2）：自建遮罩沿用系统的浓度，不自定义
        val fMaxScrimAlpha = fld("maxScrimAlpha")
        val fGestureProgress = fld("gestureProgress")
        val fClosingTarget = fld("closingTarget")
        val fEnteringTarget = fld("enteringTarget")
        val fBackAnimExt = fld("backAnimationExt")
        val fBackAnimRect = fld("backAnimRect")
        val fContext = fld("context")
        val fTriggerBack = fld("triggerBack")
        // entering 起止矩形（C16/C17 两代都有；C17 公式被改写，直读原生）
        val fStartEntering = fld("startEnteringRect")
        val fTargetEntering = fld("targetEnteringRect")
        val fStartClosing = fld("startClosingRect")

        cseLog(
            Log.INFO, TAG,
            "event=k4_fields_ok sdk=${android.os.Build.VERSION.SDK_INT} " +
                "android17=$PB_ANDROID_17 all_present=true"
        )

        val floatCls = java.lang.Float.TYPE
        val flingModeCls = cl.loadClass("com.android.wm.shell.back.CrossActivityBackAnimation\$FlingMode")
        val noFling = flingModeCls.enumConstants?.firstOrNull { it.toString() == "NO_FLING" }
        val flingShrink = flingModeCls.enumConstants?.firstOrNull { it.toString() == "FLING_SHRINK" }
        // FLING_BOUNCE：applyTransform 的 spring 分支对它**不做单调 cap**（直接跟
        // 弹簧值下探+回升，恰好收在 1.0）。收尾 entering 必须用它——基类
        // onGestureCommitted（proceed 放行）启动的 postCommitFlingScale 弹簧会随
        // commit 速度下探，若 entering 也走 FLING_SHRINK，倍率被 lastPostCommitFlingScale
        // 钉死在 dip 低点 → 快速滑动时 entering 缩放冻结、finish 瞬间跳全屏。
        val flingBounce = flingModeCls.enumConstants?.firstOrNull { it.toString() == "FLING_BOUNCE" }
        val mApplyTransform = baseCls.getDeclaredMethod(
            "applyTransform", android.view.SurfaceControl::class.java,
            android.graphics.RectF::class.java, floatCls,
            android.view.animation.Transformation::class.java, flingModeCls
        ).apply { isAccessible = true }
        val mApplyTransaction = baseCls.getDeclaredMethod("applyTransaction").apply { isAccessible = true }
        val mGetYOffset = baseCls.getDeclaredMethod(
            "getYOffset", android.graphics.RectF::class.java, floatCls
        ).apply { isAccessible = true }

        // EMPHASIZED：优先用 ROM shell 自己的（与 type=3 同源，100% 原生）
        val interp = runCatching {
            cl.loadClass("com.android.wm.shell.shared.animation.Interpolators")
                .getField("EMPHASIZED").get(null) as? android.view.animation.Interpolator
        }.getOrNull() ?: android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)

        val dimenId = runCatching {
            cl.loadClass("com.android.wm.shell.R\$dimen")
                .getDeclaredField("cross_activity_back_entering_start_offset").getInt(null)
        }.getOrDefault(0)

        pbK4GestureProgress = fGestureProgress
        pbK4CurrentClosing = fCurrentClosing
        pbK4CurrentEntering = fCurrentEntering
        pbK4BackAnimRect = fBackAnimRect
        pbK4Context = fContext
        pbK4ScrimLayer = fScrimLayer
        pbK4MaxScrimAlpha = fMaxScrimAlpha
        pbK4ClosingTarget = fClosingTarget
        pbK4EnteringTarget = fEnteringTarget
        pbK4TriggerBack = fTriggerBack
        pbK4StartEntering = fStartEntering
        pbK4TargetEntering = fTargetEntering
        pbK4StartClosing = fStartClosing
        pbK4ApplyTransform = mApplyTransform
        pbK4ApplyTransaction = mApplyTransaction
        pbK4GetYOffset = mGetYOffset
        pbK4NoFling = noFling
        pbK4FlingShrink = flingShrink
        pbK4FlingBounce = flingBounce
        pbK4Interpolator = interp
        pbK4DimenId = dimenId

        // ── pb_host_bind2：挂基类构造（C16 5 参 / C17 6 参）→ Default + Custom 全覆盖 ──
        // Custom（app 声明自定义转场）与 Default 同构但不覆写跟手，绑基类才不会漏。
        //
        // 【安卓 17 适配】C17 给该构造追加了一个 `java.util.Optional`
        // （bubbleController），参数个数由 5 变 6；写死 `size == 5`
        // 会在 C17 上直接抛 NoSuchMethodException → **整个 K4 type=2 链路
        // 安装失败**（预返回动画失效的直接原因之一）。这里按平台自适应：
        // 优先精确匹配平台期望的个数，取不到再退回「参数最多的那个构造」，
        // 保证任何一代 ROM 都能绑上而不炸。
        val ctor5 = baseCls.declaredConstructors.firstOrNull {
            it.parameterTypes.size == if (PB_ANDROID_17) 6 else 5
        } ?: baseCls.declaredConstructors.maxByOrNull { it.parameterCount }
        ?: throw NoSuchMethodException("${CLS_CROSS_BACK_ANIM}.<init>/any")
        cseLog(
            Log.INFO, TAG,
            "event=pb_host_bind2_pick sdk=${android.os.Build.VERSION.SDK_INT} " +
                "android17=$PB_ANDROID_17 paramCount=${ctor5.parameterTypes.size} " +
                "types=${ctor5.parameterTypes.joinToString(",") { it.simpleName }}"
        )
        ctor5.isAccessible = true
        hook(ctor5)
            .setId("pb_host_bind2")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    val self = chain.thisObject
                    if (self != null) {
                        val ext = fBackAnimExt.get(self)
                        if (ext != null) pbExtHostMap[ext] = self
                    }
                }
                result
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_host_bind2 target=CrossActivityBackAnimation.<init>"
        )

        // ── pb_progress_native2：跟手（after 补 AOSP 几何） ──
        // 几何严格复刻 Default+ 同 Y 修正 + 回调分类。
        val progressMethods = baseCls.declaredMethods.filter {
            it.name == "onGestureProgress" &&
                it.parameterTypes.size == 1 &&
                it.parameterTypes[0].name == "android.window.BackEvent"
        }
        if (progressMethods.isEmpty()) {
            throw NoSuchMethodException("${CLS_CROSS_BACK_ANIM}#onGestureProgress")
        }
        progressMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_progress_native2")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    // 逐帧路径走默认节流刷新，保证改完滑块当前这轮手势即生效。
                    refreshConfigSilently()
                    val result = chain.proceed()
                    val host = chain.thisObject
                    if (!pbActive() || host == null || baseCls.isInstance(host).not()) {
                        return@intercept result
                    }
                    // 手势进行中 → 看门狗续期标记保持置活。
                    pbGestureLive = true
                    if (pbHitLogged.add("progress2")) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=progress_native_hit id=pb_progress_native2 host=type2"
                        )
                    }
                    // 回调分类：收尾运行中收到的是乱序尾帧
                    if (pbCommitAnims.containsKey(host)) {
                        val pNow = runCatching {
                            fGestureProgress.getFloat(host).coerceIn(0f, 1f)
                        }.getOrNull() ?: 1f
                        if (pNow < 0.02f) return@intercept result   // 新手势开始才接管
                        pbCommitAnims.remove(host)?.cancel()
                        pbCommitTimes.remove(host)
                    }
                    // 记录触摸 Y（cancel 后 framework 不再回调，这是唯一来源）
                    runCatching {
                        val evt = chain.args.getOrNull(0)
                        if (evt != null) {
                            val y = evt.javaClass.getMethod("getTouchY").invoke(evt) as? Float
                            if (y != null) pbLastBackTouch[host] = y
                        }
                    }
                    runCatching {
                        val p = fGestureProgress.getFloat(host).coerceIn(0f, 1f)
                        if (p < 0.02f) pbCommitTimes.remove(host)
                        val back = fBackAnimRect.get(host) as? android.graphics.Rect
                        if (back == null || back.isEmpty) {
                            // 端点未就绪：只按宿主当前矩形画一帧，不擅自改几何
                            pbRenderFrame(
                                fScrimLayer, fClosingTarget, fEnteringTarget,
                                // 修复：传参顺序必须是 (currentClosing, currentEntering)——
                                // pbRenderFrame 约定第 4 参矩形→closingTarget leash、第 5 参→enteringTarget
                                // leash（与 的 L() 一致）。写反成 (entering, closing)，
                                // 导致跟手时两个界面几何互换（closing 大幅左偏 = 被画上了 entering 的矩形）。
                                fCurrentClosing, fCurrentEntering, mApplyTransform,
                                // 端点未就绪的兜底帧也把遮罩写满，避免首帧闪一下透明
                                noFling, mApplyTransaction, host, 1f, null,
                                runCatching { fMaxScrimAlpha.getFloat(host) }.getOrNull() ?: 0.2f, null
                            )
                            return@runCatching
                        }
                        val dimen = runCatching {
                            (fContext.get(host) as? android.content.Context)
                                ?.resources?.getDimension(dimenId)
                        }.getOrNull() ?: 0f
                        // entering 端点：全分支统一同一套现算公式。
                        // **必须与回落帧同源同参** —— 曾给拖拽帧单开一套
                        // （live=true），回落帧仍是另一套，导致切回落瞬间几何
                        // 跳变（用户实测「回落时后面的卡片有明显的突然缩放」）。
                        val (enteringStart, enteringTarget) =
                            pbEnteringEndpoints(host, back, dimen)
                        val insetY = (enteringStart.height() * 0.1f) / 2f
                        val ySync = pbEnteringNeedsYSync()
                        val ce = fCurrentEntering.get(host) as? android.graphics.RectF
                        val cc = fCurrentClosing.get(host) as? android.graphics.RectF
                        if (ce != null) {
                            pbLerpRect(ce, enteringStart, enteringTarget, p)
                            // 同 Y 严格化—— **仅 C16**（见 说明）。
                            // C17 原生 entering 无 Y 分量，此补偿会让卡片横滑竖动。
                            if (ySync && cc != null) {
                                ce.offset(0f, (cc.top - back.top.toFloat()) - (insetY * p))
                            }
                            // ───────────────────────────────────────────────────
                            // 【C17 回归 AOSP 标准】entering **无任何额外
                            // 位移补偿**，仅保留上面的 pbLerpRect 插值。
                            //
                            // 不采用以下补偿方案：
                            //   · 给 entering 补 getYOffset(ce, touchY) ——
                            //     该函数以矩形为自变量，ce 与 closing 几何不同，
                            //     返回值异常 → 用户实测「卡片上下高度不正常」；
                            //   · 改成镜像/同向同步 closing 偏移 ——
                            //     closing 的 top 差值含**缩放位移**（0.9 缩放的
                            //     top 变化）而非纯跟手分量，叠加后 Y 更歪；且
                            //     X 同步让卡片跟手横移（用户实测「明显的左右
                            //     位移」）。
                            // AOSP Default 标准里 entering 只有「左偏 offset +
                            // 中心缩放」随 progress 插值，**无 X 跟手**。
                            // 故 C17 不做 X 补偿；C16 仍走上面的 ySync 分支。
                            // ───────────────────────────────────────────────────
                            // 【C17 Y 跟手恢复】用户复核：修过头 ——
                            // 后台卡要**保留与前台一致的上下跟手位移**（只有 X
                            // 不跟手是确定的）。用 getYOffset(ce) 的老毛病
                            // 在于它以矩形为自变量（ce≠cc → 值不同 = 两卡 Y 不
                            // 一致）；这里**从 closing 的实际几何反推纯跟手
                            // 分量**：closing.top 相对起点的偏移中剔除中心缩放
                            // 造成的 top 增量 (back.h − cc.h)/2，剩下的就是两卡
                            // 应当共用的 Y 跟手量 → 叠加给 entering。X 仍纯插值
                            // 。
                            if (PB_ANDROID_17 && cc != null) {
                                val yFollow = (cc.top - back.top) -
                                    (back.height() - cc.height()) / 2f
                                if (yFollow != 0f) ce.offset(0f, yFollow)
                            }
                            // ───────────────────────────────────────────────────
                            // 【C17 系统应用位移修正】抵消 ext 的 setPosition。
                            //
                            // 反编译实证（CrossBackAnimationExt#applyTransformFor
                            // OpeningTarget）：ext 对 entering leash 用的是
                            //     transaction.setPosition(enteringLeash, f, 0f)
                            // 其中
                            //     f = (abs(mOpeningContinuePosition) > 0)
                            //       ? -(abs(mOpeningContinuePosition) - (touchDelta/4))
                            //       : -(startTaskRect.width() - closingSpringPos)/4
                            // `mOpeningContinuePosition` 由
                            // OplusTransitionReflectionHelper 反射取
                            // `getBackAnimContinuePosition` —— **系统应用/支持
                            // "返回动画延续"的场景才有非零值**，普通应用为 0。
                            //
                            // 而我们在 proceed 之后用 applyTransform 写 matrix
                            // （postTranslate(ce.left, ce.top)）。SF 里 layer 的
                            // 最终位置 = **position + matrix translate**，二者
                            // **叠加** —— 系统应用那个较大的 f 被额外加到我方
                            // 几何上，正是「系统应用位移不正常」的根因。
                            //
                            // 修法：把 ext 当前写入的位移量从 ce 里减掉，
                            // 使 f + (ce.left - f) = ce.left —— 位置完全由我方
                            // 矩形说了算（与 的 L() 一贯设计一致）。
                            if (PB_ANDROID_17) {
                                val extPos = pbExtOpenSpringPos(host)
                                if (extPos != 0f) ce.offset(-extPos, 0f)
                            }
                        }
                        // 拖拽帧若传 scrimAlpha=null（不写遮罩），而
                        // pb_scrim_ensure 又在创建时把原生 scrim 归零 —— 两个
                        // 加起来就是「拖拽期完全没有遮罩、收尾才出现」。
                        // 峰值取系统原生 maxScrimAlpha（拖拽期包络 = 恒定满值）。
                        val scrimNow = runCatching { fMaxScrimAlpha.getFloat(host) }
                            .getOrNull() ?: 0.2f
                        pbScrimAlphaCache[host] = scrimNow
                        pbRenderFrame(
                            fScrimLayer, fClosingTarget, fEnteringTarget,
                            fCurrentClosing, fCurrentEntering, mApplyTransform,
                            noFling, mApplyTransaction, host, 1f, null, scrimNow, null
                        )
                        // 分层模糊：半径随手势进度抬升，上限 R/2（学 type=3）。
                        // 背景那条模糊层拖拽期是恒定 R，两者互不影响。
                        // 【C17 诊断】模糊在 C17 可能完全不出现且无日志可查。
                        // 这里在首个进度帧打一条诊断（节流），一眼看出是
                        // 「开关没开 / 层没建起来 / 层已建但 cc 为空」哪一类。
                        // 按**代数**打（每次新手势都能重打），并补
                        // 三层门控的真实取值（force/pb/aosp）与 disp=，用于
                        // 区分「pbActive 为假」与「半径 0」这两类不同病因。
                        pbLogPerEpoch(
                            "blur_t2_frame",
                            "sdk=${android.os.Build.VERSION.SDK_INT} " +
                                "on=${pbLayerBlurOn()} total=${PB_BG_BLUR_ENABLED} " +
                                "layer=${PB_LAYER_BLUR} front=${pbBlur.scFront != null} " +
                                "host=${pbBlur.scFrontHost != null} r=${pbBlurSettingPx()} " +
                                "R=${PB_BG_BLUR} cc=${cc != null} p=$p " +
                                "fn=$FORCE_NATIVE pb=$PREDICTIVE_BACK at=$AOSP_TRANSITION " +
                                "pb_gate=${pbActive()} disp=${pbDisplayIdOf(host)}"
                        )
                        if (pbLayerBlurOn() && pbBlur.scFront != null) {
                            val r = pbBlurSettingPx()
                            if (r > 0) {
                                // 抬升段用 sqrt 缓动（由快到慢）；收尾归零仍线性。
                                pbLayerBlurFrame(
                                    cc, ((r / 2f) * pbBlurRampEase(p)).toInt()
                                )
                            }
                        } else if (pbLayerBlurOn() && pbBlur.scFront == null) {
                            // 兜底：开关开着却无层（C17 上 ensureScrimLayer
                            // 时序变化时可能出现）→ 借用首帧主动补建一次，并打原因。
                            runCatching {
                                val ok = pbLayerBlurCreate(
                                    host, displayId = pbDisplayIdOf(host)
                                )
                                if (pbHitLogged.add("blur_t2_lazy#${pbBlur.epoch}")) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=pb_blur_t2_lazy_create sdk=${android.os.Build.VERSION.SDK_INT} " +
                                            "ok=$ok front=${pbBlur.scFront != null}"
                                    )
                                }
                            }
                        }
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_progress_native2 " +
                "target=CrossActivityBackAnimation#onGestureProgress count=${progressMethods.size}"
        )

        // ── pb_scrim_ensure / pb_scrim_remove：scrim 生命周期记账 ──
        // ColorOS 创建 scrim 时就是 maxScrimAlpha 恒亮；这里创建即归零，
        // 把弧线控制权拿过来（跟手由 renderFrame 驱动）。
        val ensureMethods = baseCls.declaredMethods.filter { it.name == "ensureScrimLayer" }
        ensureMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_scrim_ensure")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching {
                        val host = chain.thisObject ?: return@runCatching
                        if (!pbActive() || !baseCls.isInstance(host)) return@runCatching
                        val sc = fScrimLayer.get(host) as? android.view.SurfaceControl
                        if (sc != null) {
                            pbScrimLayerCache[host] = sc
                            pbScrimNative = sc
                            // 回退 的 hide —— 只归零 alpha，原生层保留
                            // 在合成中（隐藏它会让遮罩整个消失）。
                            android.view.SurfaceControl.Transaction().setAlpha(sc, 0f).apply()
                        }
                    }
                    result
                }
        }
        val removeMethods = baseCls.declaredMethods.filter { it.name == "removeScrimLayer" }
        removeMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_scrim_remove")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching {
                        val host = chain.thisObject
                        if (host != null) {
                            pbScrimLayerCache.remove(host)
                            pbScrimAlphaCache.remove(host)
                        }
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_scrim_ensure/remove " +
                "target=CrossActivityBackAnimation#(ensure|remove)ScrimLayer " +
                "count=${ensureMethods.size}/${removeMethods.size}"
        )

        // ── pb_commit_rect_custom：基类 onGestureCommitted(float) after（理想触发点） ──
        // 每次 onBackInvoked 恰好触发一次、先于 ValueAnimator 首帧。
        val commitFloatMethods = baseCls.declaredMethods.filter {
            it.name == "onGestureCommitted" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == floatCls
        }
        if (commitFloatMethods.isEmpty()) {
            throw NoSuchMethodException("${CLS_CROSS_BACK_ANIM}#onGestureCommitted/1")
        }
        commitFloatMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_commit_rect_custom")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val result = chain.proceed()
                    val host = chain.thisObject
                    if (pbActive() && host != null && baseCls.isInstance(host)) {
                        runCatching {
                            if (!pbCommitAnims.containsKey(host)) {
                                // velocity 直取基类 onGestureCommitted(float) 参数
                                // （进度/秒，ColorOS ProgressVelocityTracker 产出），
                                // 供自驱 fling 弹簧复刻 AOSP startVelocity 公式
                                val v = (chain.args.getOrNull(0) as? Number)?.toFloat() ?: 0f
                                pbStartCommitAnim(host, v, 0)
                            }
                        }
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_commit_rect_custom " +
                "target=CrossActivityBackAnimation#onGestureCommitted count=${commitFloatMethods.size}"
        )

        // ── pb_commit_native2：ext.onGestureCommitted(3参) ──
        // 放行（弹簧要跑，它的 EndListener 承载 finish 时机），
        // 只在自驱收尾尚未启动时兜底启动一次。
        val extCommitMethods = extCls.declaredMethods.filter {
            it.name == "onGestureCommitted" && it.parameterTypes.size == 3
        }
        if (extCommitMethods.isEmpty()) {
            throw NoSuchMethodException("CrossBackAnimationExt#onGestureCommitted/3")
        }
        extCommitMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_commit_native2")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!pbActive()) return@intercept chain.proceed()
                    val host = chain.thisObject?.let { pbExtHostMap[it] }
                    if (host == null || !baseCls.isInstance(host)) return@intercept chain.proceed()
                    val result = runCatching { chain.proceed() }.getOrNull()
                    runCatching {
                        // 兜底启动（正常由 pb_commit_rect_custom 先行）：ext 3参签名
                        // 不带 velocity，传 0 = 无 fling 下探，仅保底几何完整
                        if (!pbCommitAnims.containsKey(host)) pbStartCommitAnim(host, 0f, 0)
                    }
                    if (pbHitLogged.add("commit2")) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=commit_native_hit id=pb_commit_native2 host=type2"
                        )
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_commit_native2 " +
                "target=CrossBackAnimationExt#onGestureCommitted count=${extCommitMethods.size}"
        )

        // ── pb_backstarted_cleanup：新手势开始，全量清理上一轮残留 ──
        val startedMethods = extCls.declaredMethods.filter { it.name == "onBackStarted" }
        startedMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_backstarted_cleanup")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching {
                        // 新一轮手势开始 → 置活并记录起始时刻。
                        pbGestureLive = true
                        pbGestureStartedAtMs = android.os.SystemClock.elapsedRealtime()
                        val host = chain.thisObject?.let { pbExtHostMap[it] }
                        // **先换代、后 cancel**（同 pbStartCommitAnim /
                        // pbRunCancelRecovery 的修正）。cancel() 会同步回调
                        // onAnimationEnd，若 gen 尚未推进，旧回调的 stale 判定
                        // 读到旧代数 → 照走 pbFinishIfSameTarget（黑屏）。
                        if (host != null && baseCls.isInstance(host)) {
                            val hadC = pbCommitAnims.remove(host)
                            val hadX = pbCancelAnims.remove(host)
                            if (hadC != null || hadX != null) pbBlur.gen++
                            hadC?.let { runCatching { it.cancel() } }
                            hadX?.let { runCatching { it.cancel() } }
                            pbCommitTimes.remove(host)
                            pbScrimAlphaCache.remove(host)
                            // 新手势开始 → 原生 scrim 层大概率已随旧轮销毁并
                            // 在本轮 ensureScrimLayer 重建，旧引用作废；由建层 hook
                            // 与新引用重新登记（否则压制会写到一个死层上）。
                            pbScrimNative = null
                        }
                        // 新手势开始 → 复位 WM 取消标记。
                        pbBlur.wmCancelled = false
                        pbBlur.wmCancelledAt = 0
                        // 新手势开始 → 停掉上一轮的遮罩淡出，交还现有遮罩
                        // （由 pb_scrim_ensure 的复用门/重建逻辑接管），避免旧
                        // 淡出动画把新遮罩的 alpha 拉走。
                        pbScrimFadeCancel()
                        // 清空前轮 leash 引用，防止同轮复用门跨手势误判。
                        pbBlur.layerLeash = null
                        pbScrimLeash = null
                        // 新手势开始 → 换代（旧代数的残留层不再受保护）。
                        pbBlur.gen++
                        pbBlur.targetDead = false
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_backstarted_cleanup " +
                "target=CrossBackAnimationExt#onBackStarted count=${startedMethods.size}"
        )

        // ── pb_finish_guard：收尾进行中拦下 ext 的 finish，等画面播完 ──
        // 弹簧 settle（~250-400ms）早于画面 450ms，不拦会被截断。
        //
        // 修「回落动画执行时再次触发预返回 → 回落动画未被强制结束、
        // 动画直接被静音 → 黑屏 + 窗口静止不动」（用户明确指路）：
        // 若把 finish 用 postDelayed(remain) 推迟到 450~500ms 后**无条件**
        // 执行。而用户在这段时间内重新拉出手势时：
        //   ① 新手势的 pbStartCommitAnim 已建立新的 pbCommitAnims[host] /
        //      pbCommitTimes[host]（后者是新的 stamp），
        //   ② 旧的 postDelayed 却仍拿旧 `m`/`chain.thisObject` 去 invoke ——
        //      在**新手势的 leash** 上执行上一轮的 finishAnimation →
        //      release 掉新 leash + 归位窗口 → 窗口静止（不跟手）+ 黑屏。
        // 这与「800ms 杀动画 bug」表现一致。
        //
        // 处置：延迟任务执行前核对 —— 轮次戳必须仍是当初那个（`stamp` 引用
        // 相等），且未发生 WM 直接取消；否则放弃这次迟到 finish（新手势已
        // 全权接管，由它自己的链路收尾）。
        val extFinishMethods = extCls.declaredMethods.filter { it.name == "finishAnimation" }
        extFinishMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_finish_guard")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!pbActive()) return@intercept chain.proceed()
                    val host = chain.thisObject?.let { pbExtHostMap[it] }
                    if (host == null || !baseCls.isInstance(host)) return@intercept chain.proceed()
                    val stamp = pbCommitTimes[host]
                    val anim = pbCommitAnims[host]
                    if (stamp == null || anim == null) return@intercept chain.proceed()
                    val total = stamp[1]
                    val elapsed = android.os.SystemClock.elapsedRealtime() - stamp[0]
                    val remain = total - elapsed
                    if (remain <= 0) return@intercept chain.proceed()
                    val thisObj = chain.thisObject
                    mainHandlerOf()?.postDelayed({
                        // 新手势接管 / WM 已取消 → 这记 finish 属于上一轮，
                        // 执行它只会杀新 leash（黑屏 + 窗口静止）。放弃。
                        val sameRound = pbCommitTimes[host] === stamp
                        val wmKilled = pbBlur.wmCancelled
                        if (!sameRound || wmKilled) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_finish_guard_abort sameRound=$sameRound " +
                                    "wmCancelled=$wmKilled (new round took over, drop late finish)"
                            )
                            return@postDelayed
                        }
                        runCatching { m.invoke(thisObj) }
                    }, remain)
                    null
                }
        }
        if (extFinishMethods.isNotEmpty()) {
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=pb_finish_guard " +
                    "target=CrossBackAnimationExt#finishAnimation count=${extFinishMethods.size}"
            )
        }

        // ── pb_base_finish_cleanup：所有 leash release 路径的汇合点 ──
        // 包括 Runner.onAnimationCancelled（WM 取消过渡，不经过 ext，戳检查拦不住）。
        // 漏了它 → 自驱动画在已 release 的 leash 上继续渲染 → native SIGSEGV。
        val baseFinishMethods = baseCls.declaredMethods.filter {
            it.name == "finishAnimation" && it.parameterTypes.isEmpty()
        }
        baseFinishMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_base_finish_cleanup")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching {
                        val host = chain.thisObject
                        // finishAnimation = 本轮动画终结 → 手势存活标记失效。
                        pbGestureLive = false
                        if (host != null) {
                            pbCommitAnims.remove(host)?.cancel()
                            pbCancelAnims.remove(host)?.cancel()
                            pbCommitTimes.remove(host)
                            pbScrimLayerCache.remove(host)
                            pbScrimAlphaCache.remove(host)
                        }
                        // **不在这里清空 layerLeash / pbScrimLeash**。
                        //
                        // 若清空，假设是"finishAnimation 后本轮结束，后续
                        // 重入必须重建"；但日志表明它与复用门
                        // 直接互斥，并制造了残留：
                        //
                        //   14:38:07.914 cancel_recovery_finish
                        //              → base.finishAnimation() → 【这里把 layerLeash 清空】
                        //   14:38:07.916 pb_blur_layer_create   ← 复用门因 cachedLeash==null
                        //                                          不命中 → 走"删旧建新"
                        //   14:38:07.927 pb_blur_remove_skip_fresh age=12ms ← 旧组没删掉
                        //   14:38:07.934 pb_blur_destroy(最后一组) → 只删了新建的那组，
                        //                                          旧组失联 → 永久残留
                        //
                        // 正确原则：**层组的生死只看 leash 是否有效**（窗口是否还活着），
                        // 与 finishAnimation 回调无关。finishAnimation 之后窗口往往
                        // 仍然存活（回落结束 ≠ 返回动画结束），此时复用旧组才是对的。
                        // 真正的跨轮清理交给 onBackStarted（新手势开始）与
                        // pbBlurRemove 本身——它们才是"本轮确实结束"的可靠信号。
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_base_finish_cleanup " +
                "target=CrossActivityBackAnimation#finishAnimation count=${baseFinishMethods.size}"
        )

        // ── 取消回落主路径：Callback#onBackCancelled ──
        // 的关键修正：K3 的 ext.onBackCancelled 先安装 = 在外层先执行，
        // 它返回 null 后 K4 的 ext hook 根本收不到调用。改钩 Callback 内部类，
        // 与 K3 是不同方法，零链序依赖。
        val cbCls = runCatching {
            cl.loadClass("com.android.wm.shell.back.CrossActivityBackAnimation\$Callback")
        }.getOrNull()
        val cbThis = cbCls?.runCatching { getDeclaredField("this\$0").apply { isAccessible = true } }?.getOrNull()
        if (cbCls != null && cbThis != null) {
            val cbCancel = cbCls.declaredMethods.filter {
                it.name == "onBackCancelled" && it.parameterTypes.isEmpty()
            }
            cbCancel.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("pb_cancel_recovery_cb")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        if (!pbActive()) return@intercept chain.proceed()
                        val host = runCatching { cbThis.get(chain.thisObject) }.getOrNull()
                        if (host == null || !baseCls.isInstance(host)) return@intercept chain.proceed()
                        // 保留原生语义：triggerBack = false
                        runCatching { fTriggerBack.setBoolean(host, false) }
                        runCatching { pbRunCancelRecovery(host) }
                        null
                    }
            }
            pbCancelRecoveryArmed = true
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=pb_cancel_recovery_cb " +
                    "target=CrossActivityBackAnimation\$Callback#onBackCancelled count=${cbCancel.size}"
            )

            // ── pb_cancel_recovery_inv：看门狗自救后松手判定返回时的防崩兜底 ──
            cbCls.declaredMethods.filter {
                it.name == "onBackInvoked" && it.parameterTypes.isEmpty()
            }.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("pb_cancel_recovery_inv")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        // 看门狗自救后，原生的 onBackInvoked 有时会因为动画状态已被我们
                        // 接管而抛异常。这里吞掉并留证据：日志里的 err= 就是被吞的异常类。
                        val r = runCatching { chain.proceed() }
                        val err = r.exceptionOrNull()
                        if (err != null) {
                            cseLog(
                                Log.WARN, TAG,
                                "event=pb_backinvoked_swallowed id=pb_cancel_recovery_inv " +
                                    "err=${err.javaClass.simpleName}"
                            )
                        }
                        r.getOrNull()
                    }
            }
        }

        // ── 取消回落备路径：ext.onBackCancelled（主路径安装失败时兜底） ──
        val extCancelMethods = extCls.declaredMethods.filter {
            it.name == "onBackCancelled" && it.parameterTypes.isEmpty()
        }
        extCancelMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_cancel_recovery")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!pbActive()) return@intercept chain.proceed()
                    val host = chain.thisObject?.let { pbExtHostMap[it] }
                    if (host == null || !baseCls.isInstance(host)) return@intercept chain.proceed()
                    runCatching { fTriggerBack.setBoolean(host, false) }
                    runCatching { pbRunCancelRecovery(host) }
                    null
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_cancel_recovery " +
                "target=CrossBackAnimationExt#onBackCancelled count=${extCancelMethods.size}"
        )
    }

    // ==================================================================
    // K5_wallpaper_bg —— 预返回背景：壁纸垫底 + 色块不透明度
    // ------------------------------------------------------------------
    // 原生背景层是纯色 ColorLayer（layer=-1）。先放行原生创建色块，
    // 再按设置对色块 setAlpha（100=原生；0=全透只看壁纸），并在其下
    // （layer=-2）垫壁纸 BufferLayer。动态壁纸（getBitmap 返回 null）自动
    // 回退：不垫壁纸、色块保持原生。
    // ==================================================================

    /** 每个 BackAnimationBackground 实例缓存的壁纸层（{层, 图宽, 图高}）。 */
    private val pbWallpaperLayers = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Any, PbWallpaperLayer>())

    private class PbWallpaperLayer(
        val surface: android.view.SurfaceControl,
        val width: Int,
        val height: Int,
        /** 建层时刻 —— 孤儿年龄判定用（见 PB_WALLPAPER_ORPHAN_AGE_MS）。 */
        val createdAt: Long = android.os.SystemClock.elapsedRealtime()
    )

    /**
     * 壁纸层「孤儿」判定的最大存活时长（ms）。
     *
     * 正常一轮预返回从 `ensureBackground` 建层到 `removeBackground` 收层不超过
     * ~1.5s（commit 动画 500ms + 系统收尾）。超过 8s 仍挂在册上，只可能是该轮
     * 被打断且所有收尾路径都没走到 —— 层已是孤儿，必须清。
     *
     * 取 8s 而不是更短：用户完全可能把返回手势按住几秒不动，那时候层**理应**
     * 活着，杀它会闪背景。8s 已远超任何真实手势时长。
     */
    private val PB_WALLPAPER_ORPHAN_AGE_MS = 8000L

    /**
     * 跨 task 收尾的「播放间隔」（ms）—— 对齐 K4 的
     * `pbCommitTimes{启动时刻, 450+50ms}` + `pb_finish_guard` 语义。
     *
     * K4 之所以不会留孤儿壁纸层：它的收尾是**模块自驱**的定长动画，配合延迟
     * finish 守卫，动画永远播满 450ms 才收 → 原生 `removeBackground` 必达。
     * 跨 task 的收尾由 ext 弹簧 EndListener 承载，一旦中途被打断（Runner 不走 /
     * 宿主 finish 不来 / 新手势未起），`removeBackground` 缺失 → 壁纸层成孤儿、
     * 原生色块残留全透 = 壁纸白屏。
     *
     * 这里不碰动画时序（绝不延迟 finish，那会让 t3 收尾冻结），只在 commit 时刻
     * 记一笔，间隔走完后若层/色块**仍在册**即判定本轮收尾缺失，立刻补拆
     * （色块直接拆除并清 mBackgroundSurface 字段，不还原 alpha）。
     * 正常轮次此刻 `removeBackground` 早已收层 → 空转，零副作用。
     */
    private val PB_T3_COMMIT_INTERVAL_MS = 1000L

    /**
     * 壁纸层「批次戳」—— `pbAttachWallpaper` 每次建层/复用层时自增。
     * 跨 task 播放间隔兜底靠它识别「这层是不是本轮 commit 时那一层」：
     * 新一轮建层会改戳，迟到的兜底就此作废，绝不误杀新层的背景。
     */
    @Volatile
    private var pbWpLayerEpoch = 0L

    /**
     * 每个 `BackAnimationBackground` 实例当前被我们"降过不透明度"的原生
     * 背景色块（`mBackgroundSurface`）。
     *
     * 白屏根因：用户把背景透明度设为 0 时，原生色块被**完全透明化**，整个预返回
     * 背景就**只剩我们的壁纸层**；一旦壁纸层失效 / 被移除而色块没被还原，画面
     * 就是白底/透底。这里记下它，在壁纸层销毁时把色块 alpha 还原回 1.0。
     */
    private val pbWallpaperNativeAlpha = java.util.Collections.synchronizedMap(
        java.util.IdentityHashMap<Any, android.view.SurfaceControl>()
    )

    /**
     * 原生背景色块（`mBackgroundSurface`）的跨 hook 记账。
     *
     * 为什么需要它：浅色模式下 ColorOS 给**跨 task**（`CrossTaskBackAnimation
     * #startBackAnimation`，dex 实证）传的色块颜色是 `#FFFFFFFF`（纯白），
     * 色块挂在 RootTaskDisplayArea **z=-1** —— 高于壁纸、低于任务窗口。
     * 正常轮次由原生 `removeBackground` 收块；一旦该轮收尾路径缺失（ext
     * 弹簧被打断 / Runner 不走 / 新手势未起），色块成孤儿：
     * **桌面 / 最近任务的窗口是透明的，白块直接盖在壁纸上 = 用户反馈的
     * 「白屏壁纸」**（应用内窗口不透明，被盖住看不见 —— 所以只在返回
     * 桌面 / 最近任务时复现，应用内显示正常壁纸）。
     *
     * 的 sweep 在这种场景下反而**制造**白屏：它把色块 alpha 还原成
     * 1.0（本意是「别让背景空着」），透明的孤儿色块被还原成不透明白块，
     * 而色块不在任何注册表里，之后谁也清不掉 → 白屏常驻。
     *
     * 现在 ensureBackground 每次建块都记账，sweep 直接**拆除**孤儿色块
     * （独立事务 + setAlpha(0) + remove + apply），而不是还原 alpha。
     */
    private val pbNativeBlocks = java.util.Collections.synchronizedMap(
        java.util.IdentityHashMap<Any, PbNativeBlock>()
    )

    private class PbNativeBlock(
        val surface: android.view.SurfaceControl,
        /** 建块时所属的层批次戳（见 [pbWpLayerEpoch]）—— 用于识别旧轮次的块。 */
        val epoch: Long,
        val createdAt: Long = android.os.SystemClock.elapsedRealtime()
    )

    /**
     * `BackAnimationBackground#mBackgroundSurface` 字段（安装期反射获取）。
     *
     * 拆除孤儿色块后必须把它清成 null —— dex 实证大重载 ensureBackground
     * （C17 8 参 / C16 7 参）入口守卫就是 `mBackgroundSurface != null → 直接
     * return`，不清字段的话下一轮手势会被原生守卫判定「已有背景层」而跳过建块，
     * 色块特征（主题色 / 主色兜底）永久丢失。该字段只被 ensureBackground /
     * removeBackground 读写（全类反编译核实），外部清空无其他副作用。
     */
    @Volatile
    private var pbFBgSurface: java.lang.reflect.Field? = null

    /** 无壁纸层时原生背景色块的**不透明下限**（%），防「背景全空 = 白屏」。 */

    /** 把某个 host 的原生背景色块 alpha 还原回不透明（幂等）。 */
    private fun pbRestoreNativeBgAlpha(host: Any?) {
        if (host == null) return
        val sc = pbWallpaperNativeAlpha.remove(host) ?: return
        runCatching {
            if (sc.isValid) {
                android.view.SurfaceControl.Transaction()
                    .setAlpha(sc, 1f)
                    .apply()
            }
        }
        cseLog(Log.INFO, TAG, "event=pb_native_bg_alpha_restore to=1.0")
    }

    private fun installWallpaperBgHooks(cl: ClassLoader) {
        val bgCls = cl.loadClass(CLS_BACK_ANIM_BG)
        val fBgSurface = bgCls.getDeclaredField("mBackgroundSurface").apply { isAccessible = true }
        // 存一份到类级字段 —— sweep 拆孤儿色块后要清掉它（见 [pbFBgSurface]）。
        pbFBgSurface = fBgSurface
        val fOrganizer = bgCls.getDeclaredField("mRootTaskDisplayAreaOrganizer").apply { isAccessible = true }

        // 以下三个都是 hidden API，编译期不可见 —— 安装期反射获取
        val mAttach = cl.loadClass("com.android.wm.shell.RootTaskDisplayAreaOrganizer")
            .getMethod("attachToDisplayArea", java.lang.Integer.TYPE, android.view.SurfaceControl.Builder::class.java)
        val mShow = android.view.SurfaceControl.Transaction::class.java
            .getMethod("show", android.view.SurfaceControl::class.java)
        val mSetMatrix = android.view.SurfaceControl.Transaction::class.java.getMethod(
            "setMatrix", android.view.SurfaceControl::class.java,
            java.lang.Float.TYPE, java.lang.Float.TYPE, java.lang.Float.TYPE, java.lang.Float.TYPE
        )
        val mGetBitmap = android.app.WallpaperManager::class.java.getMethod("getBitmap")
        // `Transaction#setColor(SC, FloatArray)` 是 hidden API（编译期不可见），
        // 反射获取 —— 主色上色兜底用。
        val mSetColor = android.view.SurfaceControl.Transaction::class.java.getMethod(
            "setColor", android.view.SurfaceControl::class.java, FloatArray::class.java
        )

        // 安卓 16/17 的「带 crop/圆角」重载参数个数**不同**（dex 实证，
        // 系统界面 16.99.12 / 17.99.02 两个 apk 的 BackAnimationBackground）：
        //   · C16：(Rect, int, Transaction, int, Rect, float, int) —— 7 参，
        //     第 6 参是单个 float（圆角半径）；
        //   · C17：(Rect, int, Transaction, int, Rect, float[], int, SurfaceControl)
        //     —— 8 参，第 6 参 float→float[]（圆角数组），并追加第 8 参
        //     parent SurfaceControl。
        // 另一个 5 参重载（Rect, int, Transaction, int, int）只是委托上述大
        // 重载（字节码实证：传 null Rect / null 圆角 / null parent），钩子装在
        // 大重载上即可同时覆盖两条调用路径。
        // 参数 0（bounds）与参数 2（Transaction）在两代都在原位，钩子主体
        // 只取这两个，故两平台共用同一段拦截逻辑。
        //
        // 写死 `size == 7` 会在 C17 上恒匹配不到 → ensureMethods 为空 →
        // 抛 NoSuchMethodException → K5 每次 SystemUI 启动都安装失败（日志
        // `event=install_hook result=fail stage=K5_wallpaper_bg` +
        // `NoSuchMethodException: BackAnimationBackground#ensureBackground/7`，
        // 10-23 日志里复现 4+ 次）→ 壁纸垫底 / 近白色块修复 / 孤儿记账
        // （[pbNativeBlocks]）整条链路在 C17 上从未生效。
        val expectArgCount = if (PB_ANDROID_17) 8 else 7
        val ensureMethods = bgCls.declaredMethods.filter {
            it.name == "ensureBackground" && it.parameterTypes.size == expectArgCount
        }
        if (ensureMethods.isEmpty()) {
            throw NoSuchMethodException("BackAnimationBackground#ensureBackground/$expectArgCount")
        }
        cseLog(
            Log.INFO, TAG,
            "event=pb_bg_overload sdk=${android.os.Build.VERSION.SDK_INT} " +
                "android17=$PB_ANDROID_17 count=${ensureMethods.size} " +
                "sig=${ensureMethods.first().parameterTypes.joinToString(",") { it.simpleName }}"
        )
        ensureMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_wallpaper_bg")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    // 进门先刷新配置 —— 门控是实时的，必须拿最新值判定。
                    // 用 logResult=true **绕过节流**：本 hook 每轮手势只进一次，
                    // 若被 80ms 节流挡住，用户「关掉开关后立刻手势」就会仍按
                    // 旧值接管背景（正是要避免的观感不一致）。
                    refreshConfigSilently(logResult = true)
                    // 原生色块「圆角/颜色」参数（C17 8 参重载第 6 参
                    // [F]，index 5），proceed 前取出。
                    val pbColorArg = pbFindColorArg(chain.args)
                    // 接管预返回背景功能已整体移除：此处门控恒为「关」，
                    // 只走原生背景路径（t2 跨 activity 保持纯白、其余清理上一轮残留）。
                    if (true) {
                        val offResult = chain.proceed()
                        // 【跨 activity 保持原生纯白背景】t2 一律不碰，
                        // 见 [pbIsCrossActivity] 上方的完整说明。
                        if (!pbIsCrossActivity(pbColorArg)) {
                            runCatching {
                                val self0 = chain.thisObject
                                val s0 = fBgSurface.get(self0) as? android.view.SurfaceControl
                                if (s0 != null) {
                                    pbFixWhiteBgBlock(s0, pbColorArg)
                                    // 门控关闭路径同样记账 + 起 watchdog ——
                                    // 被透明化的色块若成孤儿（收尾路径缺失），sweep
                                    // 要能拆掉它，否则关掉开关后背景仍留着上一轮的
                                    // 透明块（观感「开关没生效」），见 [pbNativeBlocks]。
                                    pbNativeBlocks[self0] = PbNativeBlock(s0, pbWpLayerEpoch)
                                    pbScheduleOrphanWatch()
                                }
                            }
                        } else if (pbHitLogged.add("bg_native_cross_activity_off")) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_bg_skip id=pb_wallpaper_bg " +
                                    "reason=cross_activity_keep_native_white gate=off"
                            )
                        }
                        return@intercept offResult
                    }
                    val self = chain.thisObject ?: return@intercept chain.proceed()
                    val t = chain.args.getOrNull(2) as? android.view.SurfaceControl.Transaction
                        ?: return@intercept chain.proceed()
                    // 原生守卫：已有背景层则不重复创建（幂等路径）
                    if (runCatching { fBgSurface.get(self) }.getOrNull() != null) {
                        return@intercept chain.proceed()
                    }
                    // 共存式：先放行原生创建色块（保留状态栏外观/crop/圆角等
                    // 原生逻辑），再按设置叠 alpha；壁纸层垫在色块之后（layer=-2）。
                    // 【重要】保存并**原样返回** proceed 的结果 —— 若直接
                    // `return null`，原生 ensureBackground 有非 void 返回值时
                    // 调用方拿到 null 就会 NPE（SystemUI 崩溃源之一）。
                    val nativeResult = chain.proceed()
                    // 【跨 activity 保持原生纯白背景】
                    //   `CrossActivityBackAnimation`（t2）的背后本来就显示的是
                    //   **上一个 activity 自己的窗口**，色块只是装饰层；ColorOS
                    //   在浅色模式下给它的就是 `#FFFFFFFF` 纯白 —— 这正是类原生
                    //   该有的样子，即原生的纯白背景。
                    //   而 `pbFixWhiteBgBlock` 会把这块近白色块
                    //   **无条件 alpha 写 0**（本意是透出壁纸、对齐 AOSP），
                    //   随后又垫壁纸 / 上兜底色 —— 纯白背景就是这么被改没的。
                    //   t2 这一路**整体放行原生**：不透明化、不垫壁纸、
                    //   不上兜底色、也不记账（否则 sweep 会反过来把它拆掉）。
                    if (pbIsCrossActivity(pbColorArg)) {
                        if (pbHitLogged.add("bg_native_cross_activity")) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_bg_skip id=pb_wallpaper_bg " +
                                    "reason=cross_activity_keep_native_white gate=on"
                            )
                        }
                        return@intercept nativeResult
                    }
                    runCatching {
                        val surface = runCatching {
                            fBgSurface.get(self) as? android.view.SurfaceControl
                        }.getOrNull() ?: return@runCatching
                        // 跨 activity 近白色块 → alpha 0 透出壁纸（无条件，
                        // 见 pbFixWhiteBgBlock 注释）。必须在 alpha 调整之前执行。
                        pbFixWhiteBgBlock(surface, pbColorArg)
                        // 「不透明度调节 / 颜色模式 / 自定义颜色 / 强制纯色」
                        // 均已整体移除（t2/t3 实测均不可用，用户要求删除）。
                        // K5 行为固定为二选一：
                        //  · 壁纸垫底成功 → 色块 alpha=0 全透（透出壁纸）；
                        //  · 壁纸取图失败 → 色块染成壁纸主色兜底，保持不透明，
                        //    绝不白屏；主色也取不到 → 保持 ColorOS 主题色原样。

                        // 一律尝试垫壁纸。
                        run {
                            val bounds = chain.args.getOrNull(0) as? android.graphics.Rect
                            val ok = bounds != null && runCatching {
                                pbAttachWallpaper(
                                    self, t, bounds, fOrganizer, mAttach, mSetMatrix, mShow, mGetBitmap
                                )
                            }.getOrDefault(false)
                            // 【白屏修复】仅当壁纸层**确实有效**时才敢透出色块。
                            // valid 校验兜住「attach 返回 true 但层随后失效」的竞态 ——
                            // 否则 alpha=0 时原生色块被完全透明化、壁纸层又不可见 → 白屏。
                            val layerValid = ok && runCatching {
                                pbWallpaperLayers[self]?.surface?.isValid == true
                            }.getOrDefault(false)
                            if (layerValid) {
                                // 壁纸垫底成功 → 色块全透（固定行为，无滑块）。
                                // **不要写进原生事务 t** —— 原生会在 applyTransaction
                                // 里提交该事务，若其中混入我方/失效层的操作会导致 SF 侧崩溃
                                // （见 pb_wallpaper_bg_remove 的完整说明）。用独立事务提交。
                                runCatching {
                                    // 记下被降过 alpha 的原生色块，供销毁时还原。
                                    android.view.SurfaceControl.Transaction()
                                        .setAlpha(surface, 0f)
                                        .apply()
                                    pbWallpaperNativeAlpha[self] = surface
                                }
                                if (pbHitLogged.add("wallpaper")) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=wallpaper_bg_hit id=pb_wallpaper_bg alpha=0"
                                    )
                                }
                            } else {
                                // 【白屏兜底·上色】壁纸垫层失败（动态壁纸 /
                                // 取图失败 / 层失效）：原生色块是 ColorLayer，天生长不了
                                // 位图 —— 退而求其次，把它的颜色换成兜底色，绝不白屏。
                                //
                                // 【兜底色采用主题色】兜底色若取**壁纸主色**，
                                // 实测出两个硬伤：
                                //  1. 壁纸偏暗（极常见）→ 主色接近纯黑 → 用户反馈
                                //     「背景纯黑」，而类原生浅色模式下这块本该是**白色**；
                                //  2. 与 AOSP 规范不符 —— AOSP 的 splash / 预返回背景
                                //     取的是主题属性 `windowSplashScreenBackground`，
                                //     framework 默认就是「浅色主题白 / 深色主题黑」，
                                //     从来没有「跟壁纸取色」这回事（同一条规范我们
                                //     在 修遮罩颜色时已经确认过：颜色恒定，
                                //     深浅差异只体现在 alpha，不体现在色相）。
                                // 故兜底色取**只读系统深浅主题**，与原生一致。
                                //
                                // 【白屏实锤修复】**上色前必须先把 alpha 还原成
                                // 不透明**。上方 `pbFixWhiteBgBlock`（跨 activity 近白
                                // 色块修复）已经把色块 setAlpha(0)，而 ColorLayer 的
                                // 颜色与 alpha 是两个独立属性 —— 只 setColor 不改
                                // alpha，色块依旧是全透，兜底色根本看不见，
                                // 背后又确实没有我们的壁纸层 → 就是用户反馈的白屏。
                                // 还原后同步注销记账（已经实心了，无需再还原）。
                                pbWallpaperNativeAlpha.remove(self)
                                if (runCatching { surface.isValid }.getOrDefault(false)) {
                                    runCatching {
                                        android.view.SurfaceControl.Transaction()
                                            .setAlpha(surface, 1f)
                                            .apply()
                                    }
                                }
                                pbTintSurface(
                                    mSetColor, surface, pbThemeFallbackBackground()
                                )
                                if (pbHitLogged.add("wallpaper_fail_color")) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=pb_bg_fallback_color " +
                                            "color=${String.format("#%08X", pbThemeFallbackBackground())} " +
                                            "dark=${pbThemeFallbackDark()}"
                                    )
                                }
                            }
                            // 记账原生色块（透不透明都记）—— 本轮收尾
                            // 路径缺失时它成孤儿：跨 task 浅色模式是纯白块
                            // （dex 实证 #FFFFFFFF），桌面/最近任务窗口透明 →
                            // 白块盖在壁纸上 = 白屏。由 sweep 拆除，见
                            // [pbNativeBlocks] 的完整根因说明。
                            pbNativeBlocks[self] = PbNativeBlock(surface, pbWpLayerEpoch)
                        }
                    }
                    nativeResult
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_wallpaper_bg " +
                "target=BackAnimationBackground#ensureBackground count=${ensureMethods.size}"
        )

        val removeMethods = bgCls.declaredMethods.filter {
            it.name == "removeBackground" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == android.view.SurfaceControl.Transaction::class.java
        }
        if (removeMethods.isEmpty()) throw NoSuchMethodException("BackAnimationBackground#removeBackground")
        removeMethods.forEach { m ->
            m.isAccessible = true
            hook(m)
                .setId("pb_wallpaper_bg_remove")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching {
                        val self = chain.thisObject ?: return@runCatching
                        // 原生已收块（dex 实证：isValid()==false 时跳过
                        // remove 但仍清 mBackgroundSurface 字段）→ 色块注册表
                        // 同步注销，否则 sweep 会把一个已不存在的块当孤儿反复
                        // 拆（且拆完清字段反而干扰下一轮）。
                        pbNativeBlocks.remove(self)
                        // 【门控关闭时的清理】用户在动画中途关掉开关，或本轮
                        // 动画开始时开关已是关 —— 都必须把**上一轮可能留下的**
                        // 壁纸层与被降过的色块 alpha 还原，否则关闭开关后背景
                        // 仍是模块改过的样子（甚至残留孤儿层）。
                        //
                        // 注意此处**不看门控开关**：清理必须无条件执行（有则清）。
                        // 原生 removeBackground 只认 mBackgroundSurface，不认识我们的壁纸层
                        val layer = pbWallpaperLayers.remove(self)
                        if (layer == null) {
                            // 【白屏修复】没有壁纸层（可能本就取图失败），但色块
                            // 如果被我们降过不透明度 → 必须还原，否则动画结束后底色
                            // 残留半透明/全透（白屏观感）。
                            pbRestoreNativeBgAlpha(self)
                            return@runCatching
                        }
                        // 【修复「频繁预返回后壁纸变成背景色块遮罩 / SystemUI 崩溃」】：
                        //
                        // 用**原生传入的事务 t** 做 `reparent(layer.surface, null)`
                        // 有两个致命问题：
                        //  ① `reparent(null)` 只是把层从父节点摘下 —— 层**没有被销毁**，
                        //     在 SF 里变成无父的孤儿根层，仍然显示（isValid 依旧为 true），
                        //     且已被移出 pbWallpaperLayers，**永远没人再能清掉它**。
                        //     频繁预返回 → 孤儿层累积 → 屏幕异常（tombstone 实证：
                        //     SystemUI 在 CrossActivityBackAnimation.finishAnimation →
                        //     applyTransaction → Transaction.apply() SIGSEGV，fault addr 0x24，
                        //     正是事务里混入了已失效的层引用）。
                        //  ② 污染**原生事务**：一旦该层已被 release，坏引用随原生
                        //     apply() 一起提交 → 原生侧直接空指针崩溃，动画中断 →
                        //     原生背景色块（mBackgroundSurface）没被清理 → 残留成
                        //     「壁纸上的白/黑色块遮罩」。
                        //
                        // 修复：改用**独立事务**、先判 isValid、**真正 remove**（而非
                        // reparent），并在 remove 后 apply。绝不往原生事务里塞任何
                        // 我方层的操作。
                        pbTxRemove?.let { mRemove ->
                            val txOwn = android.view.SurfaceControl.Transaction()
                            var n = 0
                            if (runCatching { layer.surface.isValid }.getOrDefault(false)) {
                                runCatching { mRemove.invoke(txOwn, layer.surface) }
                                n++
                            }
                            if (n > 0) runCatching { txOwn.apply() }
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_wallpaper_bg_destroy removed=$n applied=${n > 0}"
                            )
                        }
                        // 【白屏修复】壁纸层已撤 → 立刻把原生色块还原到不透明，
                        // 保证动画收尾后底色一定是实的（不会白屏/透底）。
                        pbRestoreNativeBgAlpha(self)
                    }
                    result
                }
        }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_wallpaper_bg_remove " +
                "target=BackAnimationBackground#removeBackground count=${removeMethods.size}"
        )
    }

    /**
     * 壁纸层全局兜底清理。
     *
     * 把所有缓存的 `CSE-PB-Background` 层**真正 remove**（独立事务 + apply）并清空缓存。
     * 用于每轮手势起点 —— 兜底任何路径漏删的孤儿壁纸层（旧 removeBackground 只
     * `reparent(null)`，层不会消失且失去引用）。上限恒为 0~1 层。
     *
     * 同时负责**拆除孤儿原生色块**（见 [pbNativeBlocks]）—— 这是
     * 「返回桌面白屏壁纸」的根修：这里只做
     * `hosts.forEach { pbRestoreNativeBgAlpha(it) }`（还原 alpha），会把
     * 透明化的孤儿色块还原成**不透明白块**，反而制造常驻白屏；这里
     * 直接拆块（setAlpha(0) + remove + apply + 清 mBackgroundSurface 字段）。
     *
     * @param forceNativeBlocks true = 无条件拆册内全部色块（调用点已断定
     *   本轮结束 / 新一轮尚未开始：gesture_start、finish*、wm_cancel*、
     *   t3_commit_interval、watchdog 的 on_launcher）；false = 只拆能判定
     *   为孤儿的块（旧层批次或超龄），进行中新一轮的块不动
     *   （watchdog 的 age_exceeded 路径）。
     */
    private fun pbWallpaperSweep(reason: String, forceNativeBlocks: Boolean = true) {
        val mRemove = pbTxRemove ?: return
        val snapshot = synchronized(pbWallpaperLayers) {
            pbWallpaperLayers.values.toList().also { pbWallpaperLayers.clear() }
        }
        // t2 壁纸垫底层同样在此兜底（finish / wm_cancel / 桌面 watchdog）。
        pbT2WallpaperRemove()
        // 原生色块注册表快照（条目保留 host 作 key，拆块后要按 host 注销）。
        val nativeEntries = synchronized(pbNativeBlocks) {
            pbNativeBlocks.entries.toList()
        }
        if (snapshot.isEmpty() && nativeEntries.isEmpty()) return
        val now = android.os.SystemClock.elapsedRealtime()
        val tx = android.view.SurfaceControl.Transaction()
        var n = 0
        snapshot.forEach { l ->
            if (runCatching { l.surface.isValid }.getOrDefault(false)) {
                // remove 之前先打成全透明 —— remove 是正规销毁路径，
                // 但用户反馈过「孤儿层无法删除」。同一事务里先 setAlpha(0) 再
                // remove：万一 SF 侧 remove 对该层无效（已脱父成根的极端情况），
                // 层至少不参与合成，不会留下白屏/花屏。
                runCatching { tx.setAlpha(l.surface, 0f) }
                runCatching { mRemove.invoke(tx, l.surface) }
                n++
            }
        }
        // 【白屏修复·核心】见方法注释：直接拆孤儿色块，**绝不还原 alpha**。
        var nb = 0
        nativeEntries.forEach { (host, b) ->
            // 「是不是孤儿」三判据：调用点已断定（force）／块属于旧层批次
            // （pbWpLayerEpoch 已被新一轮推进）／块超龄（正常一轮 <1.5s 必收，
            // 见 PB_WALLPAPER_ORPHAN_AGE_MS）。都不命中 = 进行中的新一轮 → 不动。
            val stale = forceNativeBlocks ||
                b.epoch != pbWpLayerEpoch ||
                now - b.createdAt >= PB_WALLPAPER_ORPHAN_AGE_MS
            if (!stale) return@forEach
            synchronized(pbNativeBlocks) { pbNativeBlocks.remove(host) }
            val removed = runCatching { b.surface.isValid }.getOrDefault(false) &&
                runCatching {
                    tx.setAlpha(b.surface, 0f)
                    mRemove.invoke(tx, b.surface)
                    true
                }.getOrDefault(false)
            // 清 mBackgroundSurface 字段（dex 实证：ensureBackground 入口守卫
            // `!= null → return`）—— 不清则下一轮手势被原生判定「已有背景层」
            // 而跳过建块，色块特征（主题色/主色兜底）永久丢失。remove 失败
            // （isValid()==false，已被别处拆掉）也必须清。
            runCatching {
                val f = pbFBgSurface
                if (f != null) {
                    if (!f.isAccessible) f.isAccessible = true
                    f.set(host, null)
                }
            }
            // 块已不在屏上 → 无需也不能还原 alpha；记账随块一并注销。
            pbWallpaperNativeAlpha.remove(host)
            if (removed) nb++
        }
        if (n > 0 || nb > 0) runCatching { tx.apply() }
        cseLog(
            Log.INFO, TAG,
            "event=pb_wallpaper_sweep reason=$reason removed=$n native_blocks=$nb " +
                "force=$forceNativeBlocks"
        )
    }

    // ------------------------------------------------------------------
    // 【壁纸孤儿层保底】检测到在桌面 → 立刻销毁全部壁纸孤儿层。
    //
    // 背景（用户持续反馈）：跨 task 预返回有概率壁纸白屏/黑屏 —— 壁纸层
    // 建立后，若该轮动画走了未覆盖 removeBackground 的收尾路径（跨 activity
    // 动画、异常 finish、实例复用等），层残留为孤儿：轻则盖在壁纸上
    // （观感"关闭开关后仍在接管"），重则白/黑屏。
    //
    // 监护对象从「壁纸层」扩展到「壁纸层 + 原生色块」—— 纯白孤儿
    // 色块（跨 task 浅色模式，dex 实证 #FFFFFFFF / z=-1）才是「返回桌面
    // 白屏壁纸」的直接凶手，且它不在壁纸层注册表里，旧 watchdog 根本
    // 看不见它（用户反馈"硬性加 watchdog 没用"的原因）。
    //
    // 兜底语义：壁纸层或色块非空时启动 2s 周期 watchdog，一旦检测到前台是
    // 桌面（launcher）即全部 sweep（色块强拆）；两项都清空后 watchdog
    // 自动停止，不空转。
    // ------------------------------------------------------------------

    /** watchdog 是否已排期（防重复排）。 */
    @Volatile
    private var pbOrphanWatchArmed = false

    /** 前台是否为桌面（top task 包名含 "launcher"；判定失败按 false，不误杀）。 */
    private fun pbOnLauncher(): Boolean = runCatching {
        val am = hostAppContext()
            ?.getSystemService(android.app.ActivityManager::class.java)
            ?: return false
        val top = am.getRunningTasks(1)
            .firstOrNull()?.topActivity?.packageName
        top != null && top.contains("launcher", ignoreCase = true)
    }.getOrDefault(false)

    private fun pbScheduleOrphanWatch() {
        if (pbOrphanWatchArmed) return
        pbOrphanWatchArmed = true
        mainHandlerOf()?.postDelayed(object : Runnable {
            override fun run() {
                pbOrphanWatchArmed = false
                val layers = synchronized(pbWallpaperLayers) {
                    if (pbWallpaperLayers.isEmpty()) null else pbWallpaperLayers.values.toList()
                }
                val blocks = synchronized(pbNativeBlocks) {
                    if (pbNativeBlocks.isEmpty()) null else pbNativeBlocks.values.toList()
                }
                if (layers.isNullOrEmpty() && blocks.isNullOrEmpty()) return   // 都清空 → watchdog 停止
                val now = android.os.SystemClock.elapsedRealtime()
                // **超龄即清**，不只等「回桌面」。
                //
                // 若只用 pbOnLauncher() 判据，用户在手势被打断后**留在当前应用**
                // 里（最常见：返回途中又点进另一个界面、下拉通知栏、熄屏），前台
                // 永远不是桌面，watchdog 空转到层清为止 = 白屏一直挂着。
                // 这里补一条与前台无关的判据：层/块存活超过 PB_WALLPAPER_ORPHAN_AGE_MS
                // 即可断定本轮收尾路径缺失（正常一轮 <1.5s 必收），直接清。
                val oldest = buildList {
                    layers?.forEach { add(now - it.createdAt) }
                    blocks?.forEach { add(now - it.createdAt) }
                }.minOrNull() ?: Long.MAX_VALUE
                if (pbOnLauncher()) {
                    // 在桌面 ⇒ 所有跨任务动画都已结束（新手势不可能从
                    // 桌面发起），册里的色块必是孤儿 —— 含纯白块，强拆。
                    //
                    // 【跨 task 松手后 ~2~3s 黑屏·延迟源】但 watchdog 的
                    // 2s 到点与 WM 窗口切换事务的收尾并不严格同步：用户松手
                    // 退出到上一个 task 后大约 2~3s 画面才稳定，这段时间本轮
                    // 背景色块（深色主题纯黑 / 浅色纯白，z=-1）仍可能被引用；
                    // 此刻 force=true 拆块，桌面/上一个 task 的透明窗口就会
                    // 短暂露出 SurfaceFlinger 底色 = 用户看到的「黑一下」。
                    // 判据：我方模糊层或收尾动画仍在 ⇒ 本轮尚未收完，只按
                    // 旧批次 / 超龄拆真孤儿；层组确已清空才强拆。
                    val blurAlive = pbBlur.sc != null ||
                        pbBlur.scFront != null || pbBlur.scFrontHost != null ||
                        pbBlur.animator?.isRunning == true
                    pbWallpaperSweep(
                        "orphan_on_launcher",
                        forceNativeBlocks = !blurAlive
                    )
                    return
                }
                if (oldest >= PB_WALLPAPER_ORPHAN_AGE_MS) {
                    cseLog(
                        Log.INFO, TAG,
                        "event=pb_wallpaper_orphan_age reason=age_exceeded " +
                            "oldest_ms=$oldest limit=$PB_WALLPAPER_ORPHAN_AGE_MS " +
                            "layers=${layers?.size ?: 0} native_blocks=${blocks?.size ?: 0}"
                    )
                    // force=false —— 超龄块按自身年龄必被拆，但进行中
                    // 新一轮的块（刚建、年龄不够）不被误伤。
                    pbWallpaperSweep("orphan_age_exceeded", forceNativeBlocks = false)
                    return
                }
                pbScheduleOrphanWatch()        // 仍在前台应用里 → 继续监视
            }
        }, 2000L)
    }

    // ------------------------------------------------------------------
    // 【跨 activity 近白色块修复】
    //
    // 用户反馈：无论"接管预返回动画背景"开关，跨 task 背景都是正常的
    // AOSP 底色，而跨 activity 背景是**纯白**。
    //
    // 根因：K5 的壁纸垫层挂在原生色块**下方**（layer=-2），靠色块半透明
    // 透出。跨 task 的原生色块是深色 → 观感正常；跨 activity 的原生色块
    // 是**近白**（ColorOS fallback）且 alpha=100 → 壁纸被完全盖住 = 纯白。
    // AOSP 标准下跨 activity 预返回背后显示的就是**壁纸** —— 白块本身就是
    // ColorOS 对 AOSP 行为的偏离。
    //
    // 修法：ensureBackground 的参数里带一个 float[4]（C17 8 参重载的第 6 参，
    // index 5；C16 7 参重载同位置是单个 float），按「近白判定」（分量 ≥ 0.92）
    // 用独立事务把色块 alpha 写 0，透出下层壁纸（对齐 AOSP 行为）。**无论门控
    // 开关都执行** —— 这是修 ColorOS 的白块缺陷，不是接管背景。
    //
    // 【dex 实证·判定依据修正】该 float[4] **不是颜色**，而是
    // CrossActivityBackAnimation 直接调大重载 ensureBackground 时传入的
    // **圆角半径数组**（C17 字节码实证：`array-length == 4` 校验后取 [0] 送
    // `setCornerRadius`；实测值 [28,28,28,28]，px）；跨 task 走的是 5 参
    // 重载，委托时该参数传 null。因此近白判定的实际效果恰好是：
    //   · 跨 activity（t2，有圆角数组且 28 ≥ 0.92）→ 恒 alpha 0 ✓ 修掉白块；
    //   · 跨 task（t3，null）→ 不动，由壁纸垫底/主色兜底路径接管 ✓。
    // 行为符合预期，判定逻辑照此理解。
    //
    // C16 同位置是单个 float 而非 float[] → [pbFindColorArg] 在 C16 上
    // 恒得 null → 本修复在 C16 上不生效（既有行为）；C16 的跨 activity
    // 白块由 K5 壁纸垫底链路（色块 alpha=0 透出壁纸）覆盖。
    // C16 已同步 —— [pbFindColorArg] 现也识别单个非零 Float（包装成
    // 数组），C16 上的 t2 同样走「保持原生纯白 / 近白块修复」链路。
    // ------------------------------------------------------------------

    /**
     * 从 ensureBackground 参数里找 float[3]/float[4]。
     *
     * C17 上它实际是**圆角半径数组**而非颜色（见上方 注释的
     * dex 实证）——跨 activity 传 [28,28,28,28]，跨 task 传 null。
     * 找不到 = null。
     *
     * 【C16 同步】C16 同位置是单个 float（圆角半径，t2 实测同为
     * 非零 px 值；t3 走 5 参委托传 0f）。若只认 float 数组会恒返回 null，
     * 白屏补丁（t2 保持原生纯白 + 近白块修复）在 C16 上整体失效。
     * 这里：float 数组优先（C17），取不到再找**非零 Float**（C16），
     * 包装成 floatArrayOf(v,v,v,v) —— 近白判定恒真（px 半径 ≥ 0.92），
     * 与 C17 的行为完全对齐；t3 传 0f 仍判为 null，分界不变。
     */
    private fun pbFindColorArg(args: List<Any?>?): FloatArray? = runCatching {
        args?.let { list ->
            list.filterIsInstance<FloatArray>()
                .firstOrNull { it.size == 3 || it.size == 4 }
                ?: list.filterIsInstance<Float>()
                    .firstOrNull { it > 0f }
                    ?.let { v -> floatArrayOf(v, v, v, v) }
        }
    }.getOrNull()

    private fun pbIsNearWhite(c: FloatArray?): Boolean =
        c != null && c.size >= 3 && c[0] >= 0.92f && c[1] >= 0.92f && c[2] >= 0.92f

    /**
     * 本次是不是**跨 activity**（t2）预返回。
     *
     * dex 实证（C17 SystemUI）：`CrossActivityBackAnimation` 走 8 参大重载
     * `ensureBackground`，第 6 参（index 5）是**圆角半径数组** float[4]
     * （实测 [28,28,28,28]，px）；`CrossTaskBackAnimation` 走 5 参重载委托，
     * 该参数恒为 **null**。于是「有没有这个数组」就是 t2 / t3 的天然分界，
     * 不需要再去猜调用栈。
     */
    private fun pbIsCrossActivity(colorArg: FloatArray?): Boolean = colorArg != null

    /**
     * 近白原生色块 → alpha 0（透出壁纸）。幂等；无颜色参数时不动（零回归面）。
     *
     * t3（跨 task）该参数为 null → 本方法对 t3 恒不生效；t3 的
     * 纯白块由壁纸垫底（alpha=0）/ 主色兜底 / 孤儿拆除（[pbNativeBlocks]）
     * 链路处理。
     */
    private fun pbFixWhiteBgBlock(
        surface: android.view.SurfaceControl,
        colorArg: FloatArray?
    ) {
        if (!pbIsNearWhite(colorArg)) return
        if (!surface.isValid) return
        runCatching {
            android.view.SurfaceControl.Transaction()
                .setAlpha(surface, 0f)
                .apply()
        }
        if (pbHitLogged.add("white_bg_fix")) {
            cseLog(
                Log.INFO, TAG,
                "event=pb_white_bg_fix alpha=0 rgb=" +
                    "${colorArg?.take(3)?.joinToString(",") { "%.2f".format(it) }}"
            )
        }
    }

    /**
     * 建壁纸层并挂到 display area（对应 的 `o0()`）。
     * 复用缓存时只补 transaction（不重复建层）。
     *
     * **不使用原生事务 `t`** —— 全部操作走独立事务并立即 apply。
     * 原生会把它的 `t` 交给 `applyTransaction()` 提交，一旦其中混入我方层操作
     * （或已失效层的引用），SF 侧会直接 SIGSEGV（tombstone 实证，fault addr 0x24，
     * 栈顶 `CrossActivityBackAnimation.finishAnimation → applyTransaction → apply`）。
     * `t` 参数保留仅为签名兼容，内部不使用。
     */
    private fun pbAttachWallpaper(
        self: Any,
        @Suppress("UNUSED_PARAMETER") t: android.view.SurfaceControl.Transaction,
        bounds: android.graphics.Rect,
        fOrganizer: java.lang.reflect.Field,
        mAttach: java.lang.reflect.Method,
        mSetMatrix: java.lang.reflect.Method,
        mShow: java.lang.reflect.Method,
        mGetBitmap: java.lang.reflect.Method
    ): Boolean {
        val zero = 0f
        pbWallpaperLayers[self]?.let { cached ->
            if (cached.surface.isValid) {
                runCatching {
                    val tx = android.view.SurfaceControl.Transaction()
                    tx.setLayer(cached.surface, -2)
                    mSetMatrix.invoke(
                        tx, cached.surface,
                        bounds.width().toFloat() / maxOf(1, cached.width), zero, zero,
                        bounds.height().toFloat() / maxOf(1, cached.height)
                    )
                    mShow.invoke(tx, cached.surface)
                    tx.apply()
                }.onFailure { return false }
                // 层在屏上 → 确保孤儿层 watchdog 在值守。
                pbScheduleOrphanWatch()
                // 复用同样算「本轮的层」—— 推进批次戳，让上一轮迟到的
                // 播放间隔兜底作废（否则它会拆掉刚复用的层）。
                pbWpLayerEpoch++
                return true
            }
            // 缓存已失效 → 出册，走重建（避免拿着死引用继续用）
            pbWallpaperLayers.remove(self)
        }
        val ctx = hostAppContext() ?: return false
        val wm = runCatching {
            android.app.WallpaperManager.getInstance(ctx)
        }.getOrNull() ?: return false

        // ── 静态壁纸 → 动态壁纸 三级取图回退链 ──
        // 1) getBitmap()（hidden，反射）：静态壁纸的标准来源，画质最好；
        // 2) getDrawable()（公开）：**动态壁纸**下 getBitmap 常返回 null/空白，
        //    而 getDrawable 能拿到系统合成的预览帧（LiveWallpaper 的 preview
        //    或当前帧快照），这是本版新支持的路径；
        // 3) getWallpaperFile(FLAG_SYSTEM)（公开）：直接拿壁纸源文件解码，
        //    覆盖前两者都失败但文件存在的边角机型。
        // 全部失败 → 返回 false，调用方保持原生不透明色块（行为与 一致）。
        val bitmap = pbWallpaperBitmap(wm, mGetBitmap) ?: return false
        val hw = runCatching {
            val cfg = bitmap.config
            val bmp = if (cfg != android.graphics.Bitmap.Config.HARDWARE) {
                runCatching { bitmap.copy(android.graphics.Bitmap.Config.HARDWARE, false) }.getOrNull()
            } else bitmap
            bmp?.hardwareBuffer
        }.getOrNull() ?: return false

        val builder = android.view.SurfaceControl.Builder().setName("CSE-PB-Background")
        val organizer = runCatching { fOrganizer.get(self) }.getOrNull() ?: return false
        // displayId 现取（C17 原生同源）—— 壁纸层与模糊层挂在同一个
        // DisplayArea 上，写死 0 在多显示设备上同样会静默挂错、壁纸层不可见。
        mAttach.invoke(organizer, pbDisplayIdOf(self), builder)
        val surface = builder.build()
        // 独立事务提交（不写原生事务）
        val tx = android.view.SurfaceControl.Transaction()
        tx.setBuffer(surface, hw)
        tx.setLayer(surface, -2)
        mSetMatrix.invoke(
            tx, surface,
            bounds.width().toFloat() / maxOf(1, bitmap.width), zero, zero,
            bounds.height().toFloat() / maxOf(1, bitmap.height)
        )
        mShow.invoke(tx, surface)
        tx.apply()
        pbWallpaperLayers[self] = PbWallpaperLayer(surface, bitmap.width, bitmap.height)
        // 推进批次戳（见 PB_T3_COMMIT_INTERVAL_MS 说明）。
        pbWpLayerEpoch++
        cseLog(Log.INFO, TAG, "event=pb_wallpaper_layer_create size=${bounds.width()}x${bounds.height()} src=${pbWallpaperLastSource}")
        // 孤儿层保底 —— 层建立即启动 watchdog，回桌面 2s 内必清。
        pbScheduleOrphanWatch()
        return true
    }

    /** 最近一次壁纸取图来源（诊断用：bitmap / drawable / file / none）。 */
    @Volatile
    private var pbWallpaperLastSource: String = "none"

    /** 壁纸图边长上限（防止个别机型返回超大图上传失败 / OOM）。 */
    private val PB_WALLPAPER_MAX_SIDE = 4096

    /**
     * 壁纸主色缓存（会话级）。壁纸很少换，取到一次就一直用 ——
     * 避免每次手势失败路径都重复取图/采样；取不到则每次手势重试（开销可控）。
     */
    @Volatile
    private var pbWallpaperDominantColorCache: Int? = null

    /**
     * 取**壁纸主色**。
     *
     * 复用 [pbWallpaperBitmap] 的三级取图链（bitmap → drawable → file），
     * 缩到 16×16 对非透明像素求均值。
     *
     * ⚠️ **不用于预返回背景兜底**：壁纸偏暗时主色接近纯黑，用户反馈
     * 「背景纯黑」（类原生浅色模式下这块本该是白色），且「跟壁纸取色」本身
     * 违反 AOSP 规范（背景色应取主题属性，深浅差异只体现在 alpha）。
     * 由 [pbThemeFallbackBackground] 承担该职责。函数保留仅为兼容，暂无调用点。
     *
     * @return ARGB 主色；取图/采样失败为 null。
     */
    @Suppress("unused")
    private fun pbWallpaperDominantColor(mGetBitmap: java.lang.reflect.Method): Int? {
        pbWallpaperDominantColorCache?.let { return it }
        return runCatching {
            val ctx = hostAppContext() ?: return null
            val wm = android.app.WallpaperManager.getInstance(ctx) ?: return null
            val bmp = pbWallpaperBitmap(wm, mGetBitmap) ?: return null
            // HARDWARE 位图不能直接 getPixels → 先拷成软件位图
            val safe = if (bmp.config == android.graphics.Bitmap.Config.HARDWARE) {
                bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: return null
            } else bmp
            val small = android.graphics.Bitmap.createScaledBitmap(safe, 16, 16, true)
            val px = IntArray(16 * 16)
            small.getPixels(px, 0, 16, 0, 0, 16, 16)
            if (small !== safe) small.recycle()
            var r = 0L; var g = 0L; var b = 0L; var n = 0L
            px.forEach { c ->
                val a = (c ushr 24) and 0xFF
                if (a > 32) {
                    r += (c ushr 16) and 0xFF
                    g += (c ushr 8) and 0xFF
                    b += c and 0xFF
                    n++
                }
            }
            if (n == 0L) return null
            val color =
                ((0xFFL shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)).toInt()
            pbWallpaperDominantColorCache = color
            color
        }.getOrNull()
    }

    /** 壁纸主色（无参版：内部反射 `WallpaperManager.getBitmap`，会话级缓存）。 */
    private fun pbWallpaperDominantColorCached(): Int? {
        val m = pbWallpaperGetBitmapMethod() ?: return null
        return pbWallpaperDominantColor(m)
    }

    @Volatile
    private var pbWallpaperGetBitmapM: java.lang.reflect.Method? = null

    private fun pbWallpaperGetBitmapMethod(): java.lang.reflect.Method? {
        pbWallpaperGetBitmapM?.let { return it }
        return runCatching {
            android.app.WallpaperManager::class.java.getMethod("getBitmap")
        }.getOrNull().also { pbWallpaperGetBitmapM = it }
    }

    @Volatile
    private var pbTxSetMatrixM: java.lang.reflect.Method? = null

    private fun pbTxSetMatrixMethod(): java.lang.reflect.Method? {
        pbTxSetMatrixM?.let { return it }
        return runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "setMatrix", android.view.SurfaceControl::class.java,
                java.lang.Float.TYPE, java.lang.Float.TYPE,
                java.lang.Float.TYPE, java.lang.Float.TYPE
            )
        }.getOrNull().also { pbTxSetMatrixM = it }
    }

    /**
     * 判定一张位图是否「几乎全空」（全透明 / 纯黑 / 单色）。
     *
     * 用途：动态壁纸在部分机型上 `getDrawable()` 会返回系统默认图或全透明帧，
     * 若不校验会垫出一层纯黑/空白 —— 观感比"回退原生不透明色块"更差。这里用
     * 32×32 降采样统计：
     *  - alpha 均值 < 8 → 视为全透明（不可见）；
     *  - 方差极小（颜色几乎一致）→ 视为纯色空白。
     *
     * 宁可误判为"空"（回退纯色块，行为确定）也不要垫一层黑。
     */
    private fun pbLooksBlank(bmp: android.graphics.Bitmap): Boolean = runCatching {
        val w = 32
        val h = 32
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, w, h, false)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bmp) small.recycle()
        var sumA = 0L
        var minL = 255
        var maxL = 0
        px.forEach { c ->
            val a = (c ushr 24) and 0xFF
            sumA += a
            if (a > 8) {
                val l = (((c ushr 16) and 0xFF) * 299 +
                    ((c ushr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                if (l < minL) minL = l
                if (l > maxL) maxL = l
            }
        }
        val meanA = sumA.toFloat() / px.size
        if (meanA < 8f) return@runCatching true      // 全透明
        (maxL - minL) < 6                            // 纯色（几乎无变化）
    }.getOrDefault(false)

    /**
     * **三级回退取壁纸图** —— 新增动态壁纸支持。
     *
     * 背景：`WallpaperManager.getBitmap()` 在**动态壁纸**（LiveWallpaper）下
     * 通常返回 null 或其自绘的空白帧，导致 "动态壁纸自动回退纯色块"。
     * 但系统对动态壁纸仍持有一帧可用的预览图（设置页/最近任务里看到的那张），
     * `getDrawable()` / `getWallpaperFile()` 都能取到 —— 本函数把它们串成回退链。
     *
     * 注意：**不能做到"动态壁纸实时动起来"**。预返回动画只有 ~300ms，且壁纸
     * 真实渲染发生在 WallpaperService 自己的 Surface 上；把动态壁纸搬进我们的
     * SurfaceControl 需要跨进程 Surface 复用（`SurfaceControlViewHost` /
     * `copyFrom`），在 SystemUI 上下文里既无权限也无稳定路径。因此本版提供的是
     * **动态壁纸的静态帧**（视觉上与桌面观感一致，只是不逐帧变化）。
     *
     * @return 可用的 Bitmap（已尽量转为 HARDWARE 可上传格式），失败为 null。
     */
    private fun pbWallpaperBitmap(
        wm: android.app.WallpaperManager,
        mGetBitmap: java.lang.reflect.Method
    ): android.graphics.Bitmap? {
        pbWallpaperLastSource = "none"
        // ① getBitmap()（hidden，反射；静态壁纸首选）
        val b1 = runCatching {
            mGetBitmap.invoke(wm) as? android.graphics.Bitmap
        }.getOrNull()
        if (b1 != null && b1.width > 0 && b1.height > 0 && !pbLooksBlank(b1)) {
            pbWallpaperLastSource = "bitmap"
            return b1
        }
        // ② getDrawable()（公开；动态壁纸取其系统预览帧）
        //    注意：动态壁纸下 getDrawable 的 intrinsic 尺寸常为 -1（无内在尺寸），
        //    故用屏幕尺寸兜底；同时给尺寸设上限，避免个别机型返回超大图导致
        //    上传 SF 失败或 OOM（预返回只需覆盖屏幕，超出部分无意义）。
        val b2 = runCatching {
            val d = wm.getDrawable() ?: return@runCatching null
            val dm = android.content.res.Resources.getSystem().displayMetrics
            val w = (d.intrinsicWidth.takeIf { it > 0 } ?: dm.widthPixels)
                .coerceIn(1, PB_WALLPAPER_MAX_SIDE)
            val h = (d.intrinsicHeight.takeIf { it > 0 } ?: dm.heightPixels)
                .coerceIn(1, PB_WALLPAPER_MAX_SIDE)
            android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                .also { bmp ->
                    val c = android.graphics.Canvas(bmp)
                    d.setBounds(0, 0, bmp.width, bmp.height)
                    d.draw(c)
                }
        }.getOrNull()
        if (b2 != null && b2.width > 0 && b2.height > 0 && !pbLooksBlank(b2)) {
            pbWallpaperLastSource = "drawable"
            return b2
        }
        // ③ getWallpaperFile(FLAG_SYSTEM)（公开；直接解码壁纸源文件）
        val b3 = runCatching {
            wm.getWallpaperFile(android.app.WallpaperManager.FLAG_SYSTEM)?.use { pfd ->
                android.graphics.BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor)
            }
        }.getOrNull()
        if (b3 != null && b3.width > 0 && b3.height > 0 && !pbLooksBlank(b3)) {
            pbWallpaperLastSource = "file"
            return b3
        }
        return null
    }

    // ==================================================================
    // K6_pb_blur —— 预返回背景模糊层
    // ------------------------------------------------------------------
    // 层级（顶→底，用户规格）：
    //   type=2（同应用）：前台 activity / 模糊层 / 上一级 activity / 色块背景 / 壁纸
    //   type=3（跨应用）：上一个应用 / 模糊层 / 前台应用卡片 / 色块背景 / 壁纸
    // target 术语对照：closing = 正在退出的（t2 前台 activity、t3 前台应用
    // 卡片）；entering = 返回后要显示的（t2 上一级 activity、t3 上一个应用）。
    //
    // 模糊层 = 无内容 ColorLayer + setCrop + setBackgroundBlurRadius。
    //
    // 挂载姿势：
    //   1) organizer.attachToDisplayArea(0, builder) 挂 DisplayArea；
    //   2) setRelativeLayer(blur, closingTarget.leash, offset) 锚 closing：
    //      t2 offset=-1（模糊 closing 之下的上一级 activity）；
    //      t3 offset=+1（模糊 closing 前台应用卡片 —— 修正，的
    //      -1 模糊到了 entering/背景，用户实测「模糊错了地方」）。
    //   三轮实测教训：
    //   - 挂 DTA + relative(entering,+1)：entering leash 与 DTA 的
    //     parent 链不同，relative 排序失效沉底 → 只模糊到壁纸（日志
    //     offset=1 时段），scrim 也被沉底的模糊层吞掉；
    //   - 挂 entering leash 子层 + 屏幕坐标 crop：leash 自带
    //     transform，crop 在子坐标系错位 → 模糊层提交成功（日志
    //     crop=true 全成对）但视觉完全不可见；同版对 closing 做
    //     setLayer(10000) 绝对抬层破坏 WM 排序 → scrim 拖拽期消失、
    //     收尾原生恢复 z 后才回来；
    //   - 原生 scrim（DTA + relative(closing,-1)）自 在本机
    //     始终稳定 → 模糊层照抄该姿势，不碰 closing 的 z；
    //     实测 t2 效果符合预期（用户确认「模糊生效了」）。
    //   - 实测「糊反了」：t3 的 DTA + relative(closing,+1) 实际沉到
    //     卡片之下（中心卡片清晰、两侧背景被糊）。根因同 过渡期间
    //     closing leash 会被 Shell/WM 反复 reparent，relative 锚点一旦跨
    //     parent 链即失效沉底。
    //   - 定稿（t3）：模糊层是 **closing leash 的子层**
    //     （Builder.setParent(closingLeash) + setLayer 大值压过 leash 内的
    //     task surface）。父子关系保证层级，不依赖 relative；crop 用卡片
    //     局部坐标 (0,0,W,H)，卡片每帧的 setCrop/setPosition 由父层带给
    //     子层，模糊区域自动跟手 —— 空矩形、糊反的根因一并消失。
    //     t2 仍走 DTA + relative(closing,-2)（实测稳定，不动）。
    //   - 的坑（重要）：第二层先做成「原生色块的子层」，日志显示层建
    //     成功（parent=background crop=…）却毫无效果。根因是 **父层 alpha
    //     会被子层继承** —— K5 为了让纯壁纸透出来把色块 alpha 压到 0（用户
    //     色块不透明度=0，日志 wallpaper_bg_hit alpha=0），子层跟着 alpha=0
    //     隐形。教训：模糊层别挂在**会被别人改 alpha / 可能被 remove** 的
    //     层下面，宁可挂 DTA 再 relative 锚定。
    //   - 定稿：背景模糊层 = DTA + setRelativeLayer(K5 壁纸层, +1)
    //     （两层同挂 DTA → relative 有效；位置恰在壁纸之上、色块与 leash
    //     之下；不受色块 alpha 影响）。挂载时机挪到拖拽首帧 —— K5 在
    //     ensureBackground 里才建壁纸层且取图耗时（日志：模糊层 create 早于
    //     wallpaper_bg_hit 约 50ms），建早了拿不到壁纸层。
    //
    //   ── t2 复用备忘（用户指定记录）─────────────────────────────
    //   ①「卡片 leash 子层」姿势经实证可靠，三个 DTA+relative 给不
    //     了的保证：层级由父子关系锁死、不依赖 relative 锚点（本机 t3 过渡
    //     期 relative 全部失效沉底，原生 scrim 拖拽期不显示是同病）；子层
    //     继承父层每帧 setCrop/setPosition/setCornerRadius，目标动则模糊
    //     区域跟着动、无需逐帧维护 crop（空矩形、糊反都栽在这条
    //     路径上）；只能糊到「父层子树 + 其下的全局内容」，天然圈定对象。
    //   ② 反面教训：**子层会继承父层 alpha** —— 父层被别人压 alpha
    //     （K5 给色块设 0）或会被 remove 时，模糊层直接失效/消失。挂之前
    //     先确认父层 alpha 恒 1、生命周期覆盖整个手势。
    //   ③ 要糊「父层之下、别人之上」的对象（如壁纸）时用 DTA + relative
    //     (锚点,+1)：锚点选我们自己建、alpha 恒 1 的层（K5 壁纸
    //     层），且必须等该层建完再挂（建早了拿不到）。
    //   t2 换姿势时：糊前台 activity → 复用 pbBlurCreateOnLeash（父 =
    //     closingTarget.leash、crop = 局部 bounds）；糊更底层的壁纸 → 复用
    //     pbBlurCreateBg（DTA + relative 到 K5 壁纸层）。当前 t2 的
    //     DTA+relative(closing,-2) 实测稳定、壁纸本就在其 blur behind 内，
    //     未改动。
    //   ──────────────────────────────────────────────────────────
    //
    // 被模糊范围（blur 作用于其 z 之下的全部内容）：
    //   type=2：上一级 activity 及其下的色块/壁纸（前台卡片与 scrim 不受影响）；
    //   type=3：前台应用卡片（卡片子层，crop = 卡片局部 bounds）+ 壁纸
    //     （背景模糊层 DTA + relative 到 K5 壁纸层，全屏 crop）；
    //     entering（左侧露出的上一个应用）在两层 blur 之外 → 保持清晰；
    //     原生 scrim 在卡片之下，不被模糊层吞（t3 scrim 抬层
    //     已移除）。
    //
    // 半径策略（用户设置 R = pb_bg_blur，单位 dp，0 = 关闭；应用时按系统
    // density 转 px —— 设置值语义为 dp，上限 200）：
    //   type=2 拖拽：恒定 R；
    //     收尾动画：R*(1-f) → 0（f 是 getAnimatedFraction 时间进度 0→1），
    //     f>=1 销毁；
    //     回落动画：按窗口回退比例 cancelStart*ratio → 0，ratio=0 销毁。
    //   type=3 拖拽：(R/2)*f（拉到限定距离时恰为用户设置的一半）；
    //     收尾动画：自治 500ms EMPHASIZED 插值 R/2 → 0，结束即销毁
    //     （渐消无跳变；用户层级要求「结束时半径必须为 0」）。
    // ==================================================================

    /** 模糊层全局状态（同一时刻至多一条预返回手势在跑）。 */
    private val pbBlur = PbBlurState()

    private class PbBlurState {
        /** 模糊层 SurfaceControl（无内容，靠 setBackgroundBlurRadius 生效）。 */
        @Volatile var sc: android.view.SurfaceControl? = null
        /**
         * t3 背景模糊层：原生色块 back-animation-background 的子层，
         * 只糊壁纸/色块、不碰 entering 与卡片。t2 无此层（t2 模糊层本身就是
         * 全屏 crop，壁纸已在其 blur behind 内）。
         */
        @Volatile var scBg: android.view.SurfaceControl? = null
        /**
         * 分层模糊（type=2）：盖在**前台 activity** 之上的羽化模糊层组。
         *
         * 为什么是一组而不是一层：SurfaceControl 的 background blur 强度只有
         * 「半径 + 整层 alpha」两个标量，做不到 per-pixel 渐变（AGSL/RenderEffect
         * 属于应用侧 View 绘制，Shell 的合成层用不上）。于是用 N 层同心矩形
         * 叠加来近似线性羽化：越外层 crop 越大、alpha 越低，落在最外圈的像素
         * 只被最弱的一层糊到，越往里被越多的层叠加 → 强度由外向内递增。
         * 层间 crop 各外扩 STEP_DP，边界处没有硬切线。
         */
        @Volatile var scFront: Array<android.view.SurfaceControl?>? = null
        /**
         * 羽化层组的容器（无内容、不设 crop/alpha，绝对 z 挂 DTA）。
         *
         * 为什么要有它：把 3 个羽化层直接挂 DTA（绝对 z），实机出现
         * 「前台糊了、主模糊 sc 却失效」—— 同为 4 个 blur 层共存正常
         * （当时 scFront 是 closing 子层），唯一差异就是 DTA 直接子层的 blur
         * 数量 1 → 4。对照 t3（sc + scBg 共 2 个 DTA 顶层 blur）一直正常，
         * 判定 ColorOS SF 对**同层级的 blur 层数**有限制，超限禁用最底下的
         * blur（正是 sc）。容器化后 DTA 直接子层 blur 回到 2 个（与 t3 持平），
         * 羽化层降为容器子层，blur region 数量不变、视觉效果不变。
         * 注意 /的坑：容器不设 alpha（防子层被继承隐形）、不设 crop
         * （防窗口外羽化被裁）。
         */
        @Volatile var scFrontHost: android.view.SurfaceControl? = null
        /** 分层模糊当前半径（px）。 */
        @Volatile var currentFront: Int = 0
        /** 分层模糊的回落起始半径快照。 */
        @Volatile var cancelStartFront: Int = 0
        /** 1=type2 同应用；2=type3 跨应用；0=空闲。 */
        @Volatile var mode: Int = 0
        /** 当前半径（px），逐帧更新。 */
        @Volatile var current: Int = 0
        /** 回落动画起始半径快照（cancel spring 首帧记录）。 */
        @Volatile var cancelStart: Int = 0
        /** type=3 收尾动画（自治，独立于原生 folding 动画）。 */
        var animator: android.animation.ValueAnimator? = null
        /** 诊断日志节流时间戳（elapsedRealtime）。 */
        @Volatile var diagAt: Long = 0
        /**
         * 层组代数：主模糊/分层模糊任何一次重建 +1。自驱动画结束销毁前
         * 核对代数 —— 匹配才删。覆盖两类防呆场景：
         *  ① 动画被系统丢弃（截屏/强制跳转打断）：cancelled 兜不住（没有
         *     新一轮接管，的 cancelled 判据反而跳过销毁 → 泄漏），
         *     epoch 未变 → 照删 ✓；
         *  ② 动画被新一轮手势 cancel 接管：epoch 已变 → 不删（由接管方销毁）。
         */
        @Volatile var epoch: Int = 0
        /** 安全看门狗回调（泄漏兜底，8s 强杀）。 */
        var watchdog: java.lang.Runnable? = null

        /** ext#finishAnimation 最近一次执行时刻（回落型/commit 型都记）。 */
        @Volatile var extFinishAt: Long = 0

        /** ext#finishAnimation 那一次是否 commit 型（mRealInvoked=true）。 */
        @Volatile var extFinishReal: Boolean = true

        /**
         * 当前层组的创建时刻（elapsedRealtime）。finish 类销毁用它做
         * 新鲜度判断 —— 迟到的归位 finishAnimation（日志实测距新层创建
         * 仅 13ms）到达时层组还是"新生儿"，跳过删除保护新动画的层；正常
         * finish（拖拽/弹簧走完）距创建 >100ms，不受影响。
         */
        @Volatile var lastCreateAt: Long = 0

        /**
         * 建层时挂载的 closingLeash。系统每一轮返回动画都会新建
         * leash 对象 —— 本轮 setup 时若 leash 与记录的不同，说明旧层属于
         * 上一轮（旧 leash 可能被 release 或即将 release），必须重建。
         * 用引用相等（===）比较，不用 SurfaceControl.equals（语义不保证）。
         */
        @Volatile var setupLeash: android.view.SurfaceControl? = null

        /**
         * 当前层组被新鲜度保护跳过的次数。同一组层最多放行 3 次 skip，
         * 之后强制允许销毁 —— 防止"层刚建就被反复 skip"导致永久残留
         * （日志 age=12/13ms 连拦 finish+finish_after 即此风险）。
         */
        @Volatile var freshSkipCount: Int = 0

        /**
         * 分层模糊层组挂载时所用的 leash。与 setupLeash 同源判据 ——
         * 同一动画轮内 (a)/(b) 重复触发时让 pbLayerBlurCreate 幂等跳过，
         * 不制造"删旧建新"（那会让新层被系统 finish 撞上而残留成偏移模糊）。
         */
        @Volatile var layerLeash: android.view.SurfaceControl? = null

        /**
         * 本轮动画是否已被 **WM 侧直接结束**（Runner.onAnimationCancelled）。
         *
         * 这是用户两次点明的关键路径 —— "动画被打断时，这个模糊层所模糊的
         * 窗口是直接被结束的，你要找到结束的逻辑，然后在这个窗口被销毁的
         * 同时让这个模糊也被销毁"。
         *
         * Runner.onAnimationCancelled 由 WM 直接调用（不在反编译范围内），
         * 内部调 finishAnimation → release closing/entering leash。我们的
         * t2 分层模糊层是 **relative 锚 closing-2 的非子层**，leash release
         * 带不走它 → 残留成"向右偏移的模糊块"（用户截图形态）。
         *
         * 置位后：所有 finish/cancel 类销毁**跳过新鲜度保护**（窗口已死，
         * 层必须立刻跟死，保护会让它活到 8s 看门狗）。
         */
        @Volatile var wmCancelled: Boolean = false

        /** WM 取消发生的时刻（elapsedRealtime），用于豁免窗口判定。 */
        @Volatile var wmCancelledAt: Long = 0

        /**
         * 目标窗口代数（generation）。
         *
         * 用户指出的根本事实：分层模糊容器挂在 DTA 上、**不是任何 leash 的子层**，
         * 所以"窗口死了但容器还活着"这件事，只能由我方主动探测。
         *
         * /依赖的都是**被动信号**（finished 回调 / leash.isValid 帧检 /
         * 新鲜度保护），而这三者在同一 tick 内被"删旧建新"全部绕过：
         *
         *   13:28:21.830 cancel_recovery_finish
         *   13:28:21.834 pb_blur_layer_create   ← 同 tick 重建（旧层被顶掉）
         *   13:28:21.847 finish 类销毁 → age=12ms → skip_fresh 保护留活
         *   13:28:21.854 render_targets_missing ← 想删的是**新层**，又刚好是最后一帧
         *   → 之后再无任何 pbRenderFrame 调用 → 容器永久停在最后一帧 crop 上
         *
         * 代数的作用：每轮返回动画（onBackStarted / ensureScrimLayer 建层）
         * 自增一次。所有"该不该销毁"的判定都带上代数比对——**旧代数的层一律
         * 立即销毁，且不受新鲜度保护**，因为它模糊的目标窗口已经死了。
         */
        @Volatile var gen: Long = 0

        /** 当前代数的层组创建时刻（新鲜度保护只在同代内生效）。 */
        @Volatile var genCreateAt: Long = 0

        /**
         * **停止续命**的时限。目标 leash 一旦失效即置位，此后任何
         * 动画/回调都不允许再对该层组续命；同时立刻销毁。
         */
        @Volatile var targetDead: Boolean = false

        /** 残留收割机任务句柄（null = 未运行）。 */
        @Volatile var reaper: Runnable? = null

        /** 收割机已跑过的节拍数 / 连续确认干净数。 */
        @Volatile var reaperTicks: Int = 0
        @Volatile var reaperQuiet: Int = 0

        /** 层组唯一序号（创建/销毁配对日志用）。 */
        @Volatile var curSeqId: Long = 0
    }

    /** 层组序号发生器。 */
    @Volatile private var pbBlurSeqId: Long = 0

    /** 收割机监视的宿主（每轮 ensureScrimLayer 建立时刷新）。 */
    @Volatile private var pbBlurReaperHost: Any? = null

    /** 连续多少次确认无存活层才判定本轮结束。 */
    private val PB_REAPER_QUIET_TICKS = 5

    /**
     * 用户设置模糊半径（dp），0 = 关闭模糊。
     *
     * **并入总开关** —— `PB_BG_BLUR_ENABLED=false` 时恒返回 0。这样所有
     * 以 `pbBlurSetting()` / `pbBlurSettingPx()` 为半径判据的调用点（建层、
     * 逐帧半径、`r > 0` 守卫）**自动整体短路**，无需逐个补门控。
     */
    private fun pbBlurSetting(): Int =
        if (!PB_BG_BLUR_ENABLED) 0 else PB_BG_BLUR.coerceIn(0, 200)

    /**
     * 分层模糊是否生效 —— 受三层约束。
     *
     * **修复「关了门控仍出现 t3 白屏」**：本函数必须含 `pbActive()`
     * （是全部开关谓词里唯一不能漏的）；否则用户关掉总门控（`AOSP_TRANSITION=false`
     * → `pbActive()=false`）后，只要 `PB_BG_BLUR_ENABLED && PB_LAYER_BLUR` 仍为真，
     * 分层模糊层照样被创建并一直挂在 DTA 上 —— 背景被我们的层盖住，表现为
     * **t3 转场壁纸白屏**。故统一收敛到「总门控 && 总闸 && 分层模糊」。
     */
    private fun pbLayerBlurOn(): Boolean =
        pbActive() && PB_BG_BLUR_ENABLED && PB_LAYER_BLUR

    /**
     * 把色块染成指定颜色（RGB 三通道）。
     *
     * `Transaction#setColor(SurfaceControl, FloatArray)` 是 hidden API，只有
     * **RGB 三个通道**（无 alpha）；不透明度/颜色自定义已全部移除，
     * 染色即终态（壁纸主色兜底）。
     *
     * 抽成独立函数是为了让「兜底染色」路径共用同一份实现：
     * 这段逻辑若内联在兜底分支里，复制第二份必然漂移。
     *
     * 用独立事务并立即 apply —— 绝不能写进原生的事务，原生 `applyTransaction()`
     * 提交时会连带提交我方操作，混入失效层会导致 SF 侧崩溃（详见
     * [pb_wallpaper_bg_remove] 的完整说明）。
     */
    private fun pbTintSurface(
        mSetColor: java.lang.reflect.Method,
        surface: android.view.SurfaceControl,
        color: Int
    ) {
        runCatching {
            android.view.SurfaceControl.Transaction()
                .let { tx ->
                    mSetColor.invoke(
                        tx, surface, floatArrayOf(
                            android.graphics.Color.red(color) / 255f,
                            android.graphics.Color.green(color) / 255f,
                            android.graphics.Color.blue(color) / 255f
                        )
                    )
                    tx.apply()
                }
        }
    }

    /** 当前系统是否深色模式（供预返回背景兜底色判定，读不到时按浅色处理）。 */
    private fun pbThemeFallbackDark(): Boolean = runCatching {
        val cfg = (hostAppContext()?.resources
            ?: android.content.res.Resources.getSystem()).configuration
        (cfg.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }.getOrDefault(false)

    /**
     * 预返回背景的**兜底色** —— 壁纸垫层失败时给原生 ColorLayer 染色。
     *
     * 严格遵守 AOSP 规范：splash / 预返回背景色取自主题属性
     * `windowSplashScreenBackground`，framework 默认即
     * **「浅色主题 = 白 #FFFFFFFF / 深色主题 = 黑 #FF000000」**（dex 实证：
     * 跨 task 浅色模式原生色块正是 `#FFFFFFFF`），颜色恒定、**不随壁纸取色**。
     *
     * 「壁纸主色」兜底有两个硬伤，故取只读系统深浅主题：
     *  1. 壁纸偏暗时主色接近纯黑 → 用户反馈「背景纯黑」，而类原生浅色模式下
     *     这块本该是白色；
     *  2. 与 AOSP 规范不符（与 遮罩颜色修复同一条规范：颜色恒定，
     *     深浅差异只体现在 alpha，不体现在色相）。
     */
    private fun pbThemeFallbackBackground(): Int =
        if (pbThemeFallbackDark()) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()


    /** 设置半径 dp → px（setBackgroundBlurRadius 吃 px；用系统 metrics 的 density）。 */
    private fun pbBlurSettingPx(): Int {
        val density = runCatching {
            android.content.res.Resources.getSystem().displayMetrics.density
        }.getOrDefault(1f)
        return (pbBlurSetting() * density).toInt().coerceAtLeast(0)
    }

    /** 沿类层级找字段（子类拿不到时逐级上溯）。 */
    private fun pbFieldOf(obj: Any, name: String): java.lang.reflect.Field? {
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            runCatching { return c.getDeclaredField(name).apply { isAccessible = true } }
            c = c.superclass
        }
        return null
    }

    // SurfaceControl.Transaction 的 hidden API（编译期不可见，运行期反射解析；
    // 与 K5 壁纸层的 show/setMatrix 同款做法。设备不支持时为 null，操作静默降级）。
    private val pbTxSetBlurRadius: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "setBackgroundBlurRadius",
                android.view.SurfaceControl::class.java, Integer.TYPE
            )
        }.getOrNull()
    }
    private val pbTxRemove: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "remove", android.view.SurfaceControl::class.java
            )
        }.getOrNull()
    }

    /**
     * Transaction 能力自检（一次性）。把模糊链路所有 hidden API 的解析
     * 结果一次性打出来 —— 任何一个为 null，对应的功能就是静默失效的。
     * 这是"改了却没效果"最容易被忽略的一层（我们的日志会照常打印，但操作是空操作）。
     */
    private var pbTxCapsLogged = false
    private fun pbLogTxCapability() {
        if (pbTxCapsLogged) return
        pbTxCapsLogged = true
        cseLog(
            Log.INFO, TAG,
            "event=pb_tx_caps" +
                " remove=${pbTxRemove != null}" +
                " show=${pbTxShow != null}" +
                " setBlurRadius=${pbTxSetBlurRadius != null}" +
                " setRelativeLayer=${pbTxSetRelativeLayer != null}" +
                " builderSetParent=${pbBuilderSetParent != null}" +
                " sdk=${android.os.Build.VERSION.SDK_INT}"
        )
    }
    private val pbTxShow: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "show", android.view.SurfaceControl::class.java
            )
        }.getOrNull()
    }

    //
    // 不用 `Transaction#hide(SurfaceControl)` 隐藏原生 scrim，只把 alpha 写 0
    // （hide 的意图是消除拖拽期闪烁，但）
    // hide 之后原生「跟手逐帧写 alpha」的链路一起失效，
    // **整个黑色遮罩直接消失**，再也亮不起来。
    // 这里仅 setAlpha(0f)，不引入 hide 反射。
    //
    private val pbTxSetRelativeLayer: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "setRelativeLayer", android.view.SurfaceControl::class.java,
                android.view.SurfaceControl::class.java, Integer.TYPE
            )
        }.getOrNull()
    }
    /** Builder.setParent(SurfaceControl)：hidden，用于把模糊层直接建为卡片 leash 的子层。 */
    private val pbBuilderSetParent: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Builder::class.java.getMethod(
                "setParent", android.view.SurfaceControl::class.java
            )
        }.getOrNull()
    }
    /** Transaction.reparent：Builder.setParent 不可用时的兜底（先挂 DTA 再搬进 leash）。 */
    private val pbTxReparent: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "reparent", android.view.SurfaceControl::class.java,
                android.view.SurfaceControl::class.java
            )
        }.getOrNull()
    }
    /** Transaction.setColor(SurfaceControl, float[])：hidden，自建遮罩涂黑用。 */
    private val pbTxSetColor: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "setColor", android.view.SurfaceControl::class.java,
                FloatArray::class.java
            )
        }.getOrNull()
    }
    /** Builder.setColorLayer()：hidden，遮罩需建为纯色层（普通层无内容不可见）。 */
    private val pbBuilderSetColorLayer: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Builder::class.java.getMethod("setColorLayer")
        }.getOrNull()
    }
    /** Transaction.setCornerRadius：让模糊区域跟着卡片圆角，避免四角溢出。 */
    private val pbTxSetCornerRadius: java.lang.reflect.Method? by lazy {
        runCatching {
            android.view.SurfaceControl.Transaction::class.java.getMethod(
                "setCornerRadius", android.view.SurfaceControl::class.java,
                java.lang.Float.TYPE
            )
        }.getOrNull()
    }

    /**
     * 独立 Transaction 逐帧更新模糊半径（高频调用，不落日志）。
     * crop 非空时同步更新卡片模糊层区域；t3 的背景模糊层（scBg）同步同半径。
     */
    private fun pbBlurApply(radius: Int, crop: android.graphics.Rect? = null) {
        val sc = pbBlur.sc ?: return
        val r = radius.coerceAtLeast(0)
        pbBlur.current = r
        val mSet = pbTxSetBlurRadius ?: return
        runCatching {
            val tx = android.view.SurfaceControl.Transaction()
            mSet.invoke(tx, sc, r)
            if (crop != null) tx.setCrop(sc, crop)
            pbBlur.scBg?.let { bg -> runCatching { mSet.invoke(tx, bg, r) } }
            tx.apply()
        }
    }

    /**
     * 建 t3 模糊层 = **前台卡片 leash 的子层**。
     *
     * 与 pbBlurCreate（DTA + relative）的区别：
     *  - 直接 setParent(closingLeash) 建在卡片窗口之上，层级由父子关系保证，
     *    不依赖 relative 锚点（过渡期 leash 被 reparent 会让它失效）；
     *  - crop 用 **leash 局部坐标**（= 卡片自身 bounds，(0,0,W,H)），卡片
     *    每帧的 setCrop/setPosition/setCornerRadius 变换由父层带给子层，
     *    模糊区域自动跟手，无需逐帧维护（空矩形 / 糊反的根因都不
     *    再存在）。
     * 兜底：setParent 不可用时退化为「先挂 DTA 再 reparent 进 leash」。
     */
    private fun pbBlurCreateOnLeash(
        attachTo: Pair<Any, java.lang.reflect.Method>?,
        closingLeash: android.view.SurfaceControl,
        localCrop: android.graphics.Rect,
        radius: Int,
        cornerRadius: Float,
        tag: String,
        displayId: Int = 0
    ): Boolean {
        val mBlur = pbTxSetBlurRadius
        if (mBlur == null) {
            pbLogPerEpoch("blur_fail_$tag", "reason=no_blur_method")
            return false
        }
        val ok = runCatching {
            val builder = android.view.SurfaceControl.Builder()
                .setName("CSE-PB-Blur-T3")
            var asChild = false
            pbBuilderSetParent?.let { m ->
                runCatching { m.invoke(builder, closingLeash); asChild = true }
            }
            var sc: android.view.SurfaceControl? = null
            if (asChild) {
                sc = runCatching { builder.build() }.getOrNull()
            }
            if (sc == null) {
                // 兜底路径：先按原生 scrim 姿势挂 DTA，再搬进 closing leash
                val (host, attach) = attachTo ?: run {
                    pbLogPerEpoch("blur_fail_$tag", "reason=no_parent_no_attach")
                    return@runCatching false
                }
                val b2 = android.view.SurfaceControl.Builder()
                    .setName("CSE-PB-Blur-T3")
                // displayId 现取（C17 原生同源），不写死 0
                runCatching { attach.invoke(host, displayId, b2) }
                sc = runCatching { b2.build() }.getOrNull()
                val mRep = pbTxReparent
                if (sc == null || mRep == null) {
                    pbLogPerEpoch("blur_fail_$tag", "reason=no_reparent_method")
                    return@runCatching false
                }
                runCatching {
                    val mv = android.view.SurfaceControl.Transaction()
                    mRep.invoke(mv, sc, closingLeash)
                    mv.apply()
                }
            }
            val fin = sc ?: return@runCatching false
            val tx = android.view.SurfaceControl.Transaction()
            tx.setLayer(fin, PB_BLUR_T3_Z)          // 压过 leash 内的 task surface
            tx.setCrop(fin, localCrop)              // 局部坐标 = 卡片 bounds
            mBlur.invoke(tx, fin, radius)
            if (cornerRadius > 0f) {
                pbTxSetCornerRadius?.let { m -> runCatching { m.invoke(tx, fin, cornerRadius) } }
            }
            pbTxShow?.invoke(tx, fin)
            tx.apply()
            pbBlur.sc = fin
            pbBlur.mode = 2
            pbBlur.current = radius.coerceAtLeast(0)
            pbBlur.cancelStart = 0
            pbBlur.lastCreateAt = android.os.SystemClock.elapsedRealtime()   // 新鲜度基准
            pbBlur.freshSkipCount = 0
            pbBlur.setupLeash = closingLeash   // 记录本轮 leash（幂等门判据②）
            true
        }.getOrDefault(false)
        if (ok) {
            cseLog(
                Log.INFO, TAG,
                "event=pb_blur_create tag=$tag radius=$radius parent=closing_leash " +
                    "crop=$localCrop corner=${cornerRadius.toInt()} setting=${pbBlurSetting()}"
            )
        } else {
            pbLogPerEpoch("blur_fail_$tag", "reason=create_on_leash_exception")
        }
        return ok
    }

    // ------------------------------------------------------------------
    // K6_pb_layer_blur —— type=2 分层模糊
    // ------------------------------------------------------------------
    // 现状：t2 的模糊层挂 DTA + relative(closing,−2)，在**前台 activity 之下**，
    //   所以被糊的是「上一级 activity + 色块 + 壁纸」，前台那个 activity 清晰。
    // 需求：给前台 activity 单独再来一层，且只糊它、不糊别处。
    //
    // 挂载：**挂 DTA + 绝对 z = PB_BLUR_T3_Z（100000）**。
    //   - crop 每帧按 closing 的屏幕坐标重给（跟手 + 羽化外扩），blur behind
    //     的第一个不透明内容就是前台 activity → 视觉上等于只糊它；
    //   - 绝对 z 让它压过 DTA 子树里的一切窗口内容（entering ≤ 0 < closing），
    //     且**我们的层永远不挪窝**，closing leash 怎么 reparent 都不影响。
    //
    //   【踩坑史，为什么走到绝对 z + 容器】
    //   - closing leash 子层：层级最稳，但 **parent 的 crop 会裁剪整个
    //     子树**，而 closing leash 的 crop 每帧被 applyTransform 设成当前缩放
    //     矩形 → 窗口外的模糊被硬切成一条直边（用户实测）。
    //   - DTA + relative(closing,+1)：能逃出父层 crop，但 t2 拖拽期
    //     closing leash 会被 reparent **离开 DTA**（scrim 沉底的同一个
    //     根因）→ 与我们的层不同 parent → relative 每帧重设也无效 → 层沉底
    //     被盖，模糊整个消失（用户实测）。
    //   - 绝对 z：不依赖与锚点的 parent 关系，谁动都不怕。动的是自己的
    //     层，不碰 closing/WM 管的任何层。
    //     但 3 个羽化层直接挂 DTA 后，与主模糊 sc 共 4 个 DTA 顶层 blur，
    //     实机出现「前台糊了、主模糊失效」（同为 4 个 blur 层却正常，
    //     当时羽化层是 closing 子层不算 DTA 顶层）→ 判定 ColorOS SF 对
    //     同级 blur 层数有限制，超限禁用最底下的 blur（正是 sc）。
    //   - 容器化：羽化层挂进一个无内容容器（容器占绝对 z、不设 alpha/
    //     crop，规避 alpha 继承 / 父 crop 裁子树），DTA 顶层 blur
    //     数量回到 2（与 t3 的 sc+scBg 实证安全值持平）。
    //
    // 羽化：SurfaceControl 的 background blur 强度只有「半径 + 整层 alpha」两个
    //   标量，**做不到 per-pixel 渐变**；AGSL/RenderEffect 属于应用侧 View 的
    //   绘制 API，Shell 这边操作的是 SurfaceControl 合成层，根本接不上。
    //   所以用 N 层同心矩形 + 递减 alpha 叠加来近似线性衰减：越外层 crop 越大、
    //   alpha 越低，最外圈的像素只被最弱的一层糊到，越往里被越多层叠加 → 强度
    //   由外向内递增，边界没有硬切线。层数/羽化宽度见下面两个常量。
    //
    // —— t3 分层模糊（糊 entering task，与 t2 共用 pb_layer_blur 开关）：
    //   t3 的主模糊（卡片子层）糊的是 closing task，**entering task（返回目标）
    //   清晰** —— 与 t2「前台清晰」正好互补。给 entering task 加同款羽化层组：
    //   容器 + 绝对 z 挂 DTA（t3 卡片 z 已被原生 setLayer(0)，100000 稳压），
    //   crop 每帧读宿主 mEnteringCurrentRect（entering 拖拽期在卡片左侧浮现、
    //   收尾期放大回原位，全程在动）。
    //   半径判定学 **t2 背景模糊**（与 t2 分层模糊的 R/2 跟手不同）：
    //   创建即满值 → 拖拽期恒定 → 收尾 (f) 500ms 线性归零 → 取消 (g) 按回退
    //   比例衰减（cancelStartFront 快照即满值）。
    //
    // 半径：学 type=3 —— 拖拽期 (R/2)·progress 逐帧抬升，收尾线性归零，回落按
    //   窗口回退比例衰减，结束必须销毁（半径 0 的残留层仍有合成开销）。
    // ------------------------------------------------------------------

    /** 羽化层数：1 = 不羽化（硬边）；3 = 三级阶梯渐变（默认）。 */
    private val PB_LAYER_BLUR_STEPS = 3

    /** 羽化带宽度（dp）：最外层比内层向外扩出的距离。 */
    private val PB_LAYER_BLUR_FEATHER_DP = 12

    /**
     * 【色块修复】：大半径降为**单层**的阈值（px）。
     *
     * 根因：羽化靠「N 层同心矩形 + 递减 alpha + 同款满半径」近似梯度。
     * 但 SurfaceControl 的 background blur 是**整层标量**（半径+alpha），
     * 半径一大，每层 crop 边缘的过渡带（宽度≈半径）就宽到肉眼可见 ——
     * 3 层的 crop 阶差在大半径下表现为**明显色块/硬边分层**（用户实测）。
     *
     * 判据：半径越大，单层自身的软边就越柔和、越不需要羽化层来"补边界"；
     * 反而多层阶差成为唯一噪声源。故半径 ≥ 此阈值时只用 1 层全屏模糊
     * （过渡带已被 extraGrow 整体推出屏外，天然无边界）。
     *
     * 取 40px（≈13dp@3x）：低于它时单层软边不足、需要羽化补过渡；
     * 高于它时单层已足够柔，羽化只会引入色块。
     */
    private val PB_LAYER_BLUR_SINGLE_THRESHOLD_PX = 40

    /**
     * 按当前半径决定实际羽化层数。
     *
     * - 半径 < [PB_LAYER_BLUR_SINGLE_THRESHOLD_PX] → 保留 3 层羽化（小半径下
     *   单层软边偏窄，多层叠加能补出更自然的过渡）；
     * - 半径 ≥ 阈值 → 降为 1 层（大半径下多层阶差 = 可见色块，单层最干净）。
     */
    private fun pbLayerStepsFor(radiusPx: Int): Int =
        if (radiusPx >= PB_LAYER_BLUR_SINGLE_THRESHOLD_PX) 1 else PB_LAYER_BLUR_STEPS

    /** 由内到外递减的 alpha；内圈被多层叠加，强度自然更高。 */
    private fun pbLayerAlphaOf(index: Int, steps: Int = PB_LAYER_BLUR_STEPS): Float =
        if (steps <= 1) 1f
        else (1f - index.toFloat() / steps).coerceIn(0.15f, 1f)

    /**
     * 【渐变曲线】：拖拽抬升段的「由快到慢」非线性映射。
     *
     * 用户要求：模糊渐入应是**先快后慢**，而非线性均匀。
     * 采用 sqrt（= p^0.5）：起手迅速拉起、后段渐缓，观感自然。
     *
     * 注意：只作用于**抬升**（进手势）段；收尾归零（`(1-f)`）与回落比例
     * 衰减**保持原线性不动** —— 用户明确「消失时机保持不变」。
     *
     * @param p 手势进度 0→1，自动 clamp。
     */
    private fun pbBlurRampEase(p: Float): Float =
        kotlin.math.sqrt(p.coerceIn(0f, 1f))

    /**
     * 建分层模糊层组（容器 + N 层羽化）。成功返回 true。
     *
     * 泛化出 t3 用法：
     *  - t2（默认）：糊前台 activity —— target=closingTarget，创建即半径 0
     *    （拖拽帧逐帧抬升），crop 用 closing 的窗口 bounds；
     *  - t3：糊没被主模糊覆盖的 entering task —— target=mEnteringTarget，
     *    crop 优先读宿主 mEnteringCurrentRect（entering 拖拽/收尾期都在移动），
     *    **创建即满值**（学 t2 背景模糊判定：拖拽期恒定，收尾才衰减）。
     */
    private fun pbLayerBlurCreate(
        self: Any,
        targetField: String = "closingTarget",
        currentRectField: String? = null,
        startRadius: Int = 0,
        tag: String = "blur_t2",
        dtaField: String = "rootTaskDisplayAreaOrganizer",
        anchorHostField: String? = null,
        anchorScField: String? = null,
        displayId: Int = 0
    ): Boolean {
        if (!pbLayerBlurOn()) return false
        if (pbBlurSetting() <= 0) {
            pbLogPerEpoch("blur_skip_layer", "reason=setting_0")
            return false
        }
        // 记录当前创建所用的 closing/entering leash，供每帧死亡检测 / 复用门。
        val layerLeashNow = runCatching {
            val tgt = pbFieldOf(self, targetField)?.get(self) ?: return@runCatching null
            pbFieldOf(tgt, "leash")?.get(tgt) as? android.view.SurfaceControl
        }.getOrNull()
        // /leash 状态复用门 —— 分层模糊容器挂在 DTA 上，不是任何
        // leash 的子层。同轮 ensureScrimLayer 重入时，若旧容器还活着且其
        // **创建时记录的 leash 仍然有效**，直接复用而不是"删旧建新"；后者会让
        // 旧组失联。
        //
        // 修正：判据从「cachedLeash === layerLeashNow」放宽为
        // 「cachedLeash 仍有效」。原因：`layerLeashNow` 是每次现场反射取出的
        // **新对象**，而 cachedLeash 是创建时存下的旧对象；二者即使指向同一个
        // 窗口，`===`（引用相等）也常常为 false（WM 会 reparent/重建 SurfaceControl）。
        // 若用 pb_base_finish_cleanup 把 cachedLeash 清成 null，复用门会
        // 在关键时序下 100% 不命中 —— 这是残留的直接成因。
        // 只要旧容器的 leash 还活着，就说明它模糊的窗口还在，复用即可；
        // 若 leash 已死（窗口真的没了），pbLayerBlurFrame 的每帧检查 +
        // 收割机会立刻销毁它，不会残留。
        val cachedLayerLeash = pbBlur.layerLeash
        val cachedLeashAlive = cachedLayerLeash == null || cachedLayerLeash.isValid
        if (pbBlur.scFrontHost != null && pbBlur.scFront != null && cachedLeashAlive) {
            val targetR = maxOf(pbBlur.currentFront, startRadius)
            if (targetR != pbBlur.currentFront) {
                val mSet = pbTxSetBlurRadius
                if (mSet != null) {
                    runCatching {
                        val tx = android.view.SurfaceControl.Transaction()
                        pbBlur.scFront?.forEach { s ->
                            s?.takeIf { it.isValid }?.let {
                                mSet.invoke(tx, it, targetR)
                            }
                        }
                        tx.apply()
                    }
                }
                pbBlur.currentFront = targetR
            }
            // 复用命中也要刷新 leash 记录（旧 leash 可能已死但窗口仍在，
            // 用当前现场 leash 续上，保证后续死亡检测有正确基准）。
            if (layerLeashNow != null) pbBlur.layerLeash = layerLeashNow
            cseLog(
                Log.INFO, TAG,
                "event=pb_layer_blur_create_reuse seq=${pbBlur.curSeqId} tag=$tag targetR=$targetR"
            )
            return true
        }
        // 防呆：重入自清理。快速连续手势下 (a)/(b) hook 会再次触发，
        // 而 pbBlurSetup 可能幂等跳过（旧 sc 还在）—— 直接覆盖 scFront 引用
        // 会把旧层组泄漏在合成树上（没人引用、半径停在旧值 → 屏幕常糊）。
        //
        // 删除顺序固定为 **先 remove、后 forget**，即先 pbRegistryForget
        // 再 remove，一旦 remove 因任何原因失败（层已挂到死 leash / SF 异步
        // 拒绝），该层就同时失去引用与注册表两条踪迹 —— 变成永远抓不到的野层。
        // 这正是"日志说删干净了、屏幕却还有模糊块"的机制。
        if (pbBlur.scFront != null || pbBlur.scFrontHost != null) {
            val oldFront = pbBlur.scFront
            val oldHost = pbBlur.scFrontHost
            pbBlur.scFront = null
            pbBlur.scFrontHost = null
            // 逐个用一个事务提交，确保 remove 送达后再出册
            val tx = android.view.SurfaceControl.Transaction()
            var doomed = 0
            oldFront?.forEach { s ->
                s?.let { sc ->
                    if (runCatching { sc.isValid }.getOrDefault(false)) {
                        pbTxRemove?.let { m -> runCatching { m.invoke(tx, sc) } }
                        doomed++
                    }
                    pbRegistryForget(sc)
                }
            }
            oldHost?.let { h ->
                if (runCatching { h.isValid }.getOrDefault(false)) {
                    pbTxRemove?.let { m -> runCatching { m.invoke(tx, h) } }
                    doomed++
                }
                pbRegistryForget(h)
            }
            runCatching { tx.apply() }
            if (doomed > 0) {
                cseLog(
                    Log.INFO, TAG,
                    "event=pb_layer_blur_recreate_kill seq=${pbBlur.curSeqId} killed=$doomed"
                )
            }
        }
        // 注册表清场 —— 引用已丢失但 SF 层还挂着的残留（无论从哪条
        // 泄漏路径来的），在新层组诞生前一律强杀。上限=1 组（用户方案）。
        pbRegistrySweep("layer_create")
        // 修复：DTA organizer 字段按宿主类型给 —— t2 是
        // rootTaskDisplayAreaOrganizer，t3 藏在 mBackground（getTDAOrganizer），
        // 写死 t2 字段会让 t3 在这里静默失败。
        val attach = pbDtaAttachOf(self, dtaField) ?: run {
            pbLogPerEpoch("blur_fail_layer", "reason=no_dta_organizer field=$dtaField")
            return false
        }
        val target = pbFieldOf(self, targetField)?.get(self)
        val leash = target?.let { pbFieldOf(it, "leash")?.get(it) }
            as? android.view.SurfaceControl
        if (leash == null || !leash.isValid) {
            pbLogPerEpoch("blur_fail_layer", "reason=no_target_leash")
            return false
        }
        val dm = android.content.res.Resources.getSystem().displayMetrics
        // 屏幕坐标（DTA 坐标系）。currentRectField 非空时优先用宿主维护的
        // 当前矩形（t3 entering 的实时位置），否则用窗口 bounds。
        //
        // 【C17 完整模糊覆盖扩大】用户反馈：C17 上前台窗口的模糊覆盖范围
        // 太小，能明显看到「模糊返回」的边界。根因 —— C17（Android 17）的
        // entering（后台 activity）卡片在大半径动画下会抬升并放大到接近全屏，
        // 而 t2 路径此处取的是 `pbTargetBounds(target)`（**窗口 bounds**，仅
        // entering 卡片区域），startRadius=0 时只外扩 12dp 羽化带 → crop 框
        // 远小于实际模糊需要覆盖的区域，边缘露出硬边。
        // 处置：C17 分支直接把 base 锁定为**全屏 displayMetrics**，配合下方
        // 的 `extraGrow = startRadius` 外扩，过渡带整体推出屏幕外，覆盖整个
        // 可视区。C16 维持原逻辑。
        val base = if (PB_ANDROID_17) {
            android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels)
        } else {
            currentRectField?.let {
                (pbFieldOf(self, it)?.get(self) as? android.graphics.RectF)
                    ?.takeIf { r -> !r.isEmpty }
                    ?.let { r -> android.graphics.Rect(
                        r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()) }
            } ?: run {
                val b = pbTargetBounds(target)
                if (b != null && !b.isEmpty) android.graphics.Rect(b) else null
            } ?: android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }
        val feather = (PB_LAYER_BLUR_FEATHER_DP * dm.density).toInt()
        // 按半径自适应层数 —— 大半径降为单层，消除多层 crop 阶差色块。
        val steps = pbLayerStepsFor(startRadius)
        val arr = arrayOfNulls<android.view.SurfaceControl>(steps)
        var ok = 0
        // 容器层 —— 3 个羽化层不直接挂 DTA（scFront 4 个顶层 blur 超
        // ColorOS SF 同级 blur 数限制，最底下的主模糊 sc 被禁用，见 PbBlurState
        // 注释），改挂进这个无内容容器；容器的绝对 z 决定整组的位置。
        val mSetParent = pbBuilderSetParent
        if (mSetParent == null) {
            pbLogPerEpoch("blur_fail_layer", "reason=no_parent_method")
            return false
        }
        val hostSc = runCatching {
            val hb = android.view.SurfaceControl.Builder()
                .setName("CSE-PB-Blur-FrontHost")
            // displayId 取自 C17 原生同源值，不写死 0
            attach.second.invoke(attach.first, displayId, hb)
            val h = hb.build()
            val htx = android.view.SurfaceControl.Transaction()
            // t3 分层模糊的层级用 relative 锚系统背景色块 +1。
            // 用户反馈：绝对 z=100000（PB_BLUR_T3_Z）把整组压到 entering 卡片
            // 之上，重叠区把卡片内容也糊了 —— 视觉上「前台 task 的 blur 是
            // 单独的一个」。正确位置 = 卡片之下、背景色块之上：系统色块
            // back-animation-background 挂 DTA 且 z=-1（BackAnimationBackground
            // 81 行 setLayer(-1)），锚它 +1 即落在 task 层之下（的坑是
            // 做成色块*子层*被 alpha 继承，这里是同 DTA 的 relative 兄弟层，
            // 无继承问题；同 DTA relative 已由 blur_t3_bg 锚壁纸 +1 验证可靠）。
            // t2 不传锚点 → 维持绝对 z。
            val anchor = anchorHostField?.let { ah ->
                pbFieldOf(self, ah)?.get(self)
            }?.let { host ->
                anchorScField?.let { af ->
                    pbFieldOf(host, af)?.get(host) as? android.view.SurfaceControl
                }
            }?.takeIf { it.isValid }
            if (anchor != null && pbTxSetRelativeLayer != null) {
                pbTxSetRelativeLayer?.invoke(htx, h, anchor, 1)
            } else {
                htx.setLayer(h, PB_BLUR_T3_Z)   // 整组的绝对 z（原 scFront#0 的位置）
            }
            pbTxShow?.invoke(htx, h)
            htx.apply()
            h
        }.getOrNull()
        if (hostSc == null || !hostSc.isValid) {
            pbLogPerEpoch("blur_fail_layer", "reason=create_host_exception")
            return false
        }
        // 边缘轮廓修复：blur 在 crop 边缘有宽度≈半径的过渡带（采样窗口
        // 越界被截断），只外扩羽化带（12dp）时半径一大过渡带就落在屏幕内，
        // 可见硬边轮廓（用户截图）。全屏 crop 追加整个半径即把过渡带整体推出
        // 屏幕外。
        // 判据统一为**一律外扩** —— t3 分层模糊采用
        // 与 t2 同款的全屏 crop（见 pb_blur_t3_drag），同样需要推过渡带；
        // 仅当 crop 取自屏幕内局部矩形（旧 t3 entering 方案，已废弃）时不能外扩。
        // 分层模糊的 crop 现在无一例外都是全屏 → 恒外扩安全。
        val extraGrow = startRadius
        for (i in 0 until steps) {
            val grow = (if (steps > 1) {
                (feather * i) / (steps - 1)
            } else 0) + extraGrow
            val crop = android.graphics.Rect(base).apply { inset(-grow, -grow) }
            arr[i] = runCatching {
                val builder = android.view.SurfaceControl.Builder()
                    .setName("CSE-PB-Blur-Layer$i")
                mSetParent.invoke(builder, hostSc)   // 挂容器，不直接挂 DTA
                val s = builder.build()
                val tx = android.view.SurfaceControl.Transaction()
                // 同 parent（容器）内的相对排序：0..steps-1 即可
                tx.setLayer(s, i)
                tx.setCrop(s, crop)
                tx.setAlpha(s, pbLayerAlphaOf(i, steps))
                // t2：0 起拖拽抬升；t3：创建即满值（学 t2 背景模糊判定）
                pbTxSetBlurRadius?.let { m -> m.invoke(tx, s, startRadius) }
                pbTxShow?.invoke(tx, s)
                tx.apply()
                s
            }.getOrNull()
            if (arr[i] != null) ok++
        }
        if (ok == 0) {
            // 全军覆没：容器也一并清掉，不留空壳
            // remove 必须 apply 才送达 SF，否则这个半成品容器永远留在屏幕上。
            val m = pbTxRemove
            if (m != null) {
                val tx = android.view.SurfaceControl.Transaction()
                runCatching { m.invoke(tx, hostSc) }
                runCatching { tx.apply() }
            }
            pbLogPerEpoch("blur_fail_layer", "reason=create_exception")
            return false
        }
        pbBlur.scFront = arr
        pbBlur.scFrontHost = hostSc
        // **层组指纹** —— 唯一 ID，创建/销毁成对打印。若有 ID 只出现在
        // 创建日志、从未出现在销毁日志，那一组就是残留的真身（所有"删了
        // 却没消失"的困惑都源于无法回答"到底哪一组没被回收"）。
        pbBlurSeqId++
        pbBlur.curSeqId = pbBlurSeqId
        // 新层组在册（容器 + 每个羽化层），下次创建前 sweep 的淘汰依据
        pbRegistryAdd(hostSc)
        arr.forEach { pbRegistryAdd(it) }
        pbBlur.lastCreateAt = android.os.SystemClock.elapsedRealtime()   // 新鲜度基准
        pbBlur.freshSkipCount = 0
        pbBlur.layerLeash = layerLeashNow   // 分层幂等判据
        pbBlur.currentFront = startRadius
        pbBlur.cancelStartFront = 0
        pbBlur.epoch++               // 层组重建 → 代数推进
        // 新一轮层组诞生 → 换代。旧代数的层不享受新鲜度保护。
        pbBlur.gen++
        pbBlur.genCreateAt = pbBlur.lastCreateAt
        pbBlur.targetDead = false
        pbBlurReaperHost = self
        pbBlurArmWatchdog()          // 泄漏兜底
        pbStartReaper("layer_create")   // 残留收割机（自驱，不依赖帧/回调）
        // 把锚定结果打进日志 —— 用户反馈「层级没修好」时，看这条就
        // 能区分是 relative 锚没生效（fallback）还是生效了但视觉不符预期。
        val anchorState = if (anchorHostField != null) {
            val a = anchorHostField?.let { ah -> pbFieldOf(self, ah)?.get(self) }?.let { host ->
                anchorScField?.let { af ->
                    pbFieldOf(host, af)?.get(host) as? android.view.SurfaceControl
                }
            }?.takeIf { it.isValid }
            if (a != null && pbTxSetRelativeLayer != null) "ok" else "fallback_abs_z"
        } else "abs_z"
        cseLog(
            Log.INFO, TAG,
            "event=pb_blur_layer_create seq=${pbBlur.curSeqId} tag=$tag target=$targetField " +
                "steps=$ok/$steps " +
                "base=$base r0=$startRadius setting=${pbBlurSetting()} anchor=$anchorState"
        )
        return true
    }

    /**
     * **残留收割机**（reaper）。
     *
     * 为什么必须有它：的"每帧检查 leash.isValid"看起来是确定性信号，其实
     * 有两个致命缺口 ——
     *   ① 它是**无记忆**的：帧循环一旦停（窗口被杀后宿主不再驱动 update/cancel
     *      帧），检查本身也就不再执行了，孤儿层反而永久逃逸；
     *   ② 它是**只看自己那一层**的：同 tick 内"删旧建新"后，被检查的是新层，
     *      而真正残留的旧层已经不在引用里。
     *
     * 收割机采用**定时自驱**（不依赖任何帧/回调），每 100ms 检查一次，直到
     * 连续 [REAPER_QUIET_TICKS] 次确认"无我方层存活"才自我终止。每次检查：
     *   - 用【独立于 pbBlur 引用】的 SF 层名前缀扫描，找出所有 CSE-PB-Blur*
     *     的存活层 —— 即使引用已被覆盖/丢失，孤儿也逃不掉；
     *   - 目标 leash（closing/entering）失效 → 立刻强杀全部，并豁免新鲜度保护。
     *
     * 这样无论 WM 从哪条路径杀掉窗口、无论中间发生几次删旧建新，最终态都收敛。
     */
    private fun pbStartReaper(reason: String) {
        if (pbBlur.reaper != null) return
        pbBlur.reaperTicks = 0
        pbBlur.reaperQuiet = 0
        val step = object : Runnable {
            override fun run() {
                // **门控关闭时不能让收割机直接退出** —— 否则「先开总闸
                // （建了层）→ 再关总闸」这个顺序下，已存在的层永远没人清理，
                // 背景被野层盖死 = t3 白屏。正确语义：门控只决定「要不要建新层」，
                // **清理必须照跑**，直到确认无我方层存活（收敛）才终止。
                // 只有「本来就没建过任何层」时才允许直接退出。
                pbBlur.reaperTicks++
                var alive = false
                runCatching {
                    // 目标 leash 是否还活着 —— 这是"窗口是否已死"的唯一真理来源。
                    val leashDead = pbTargetLeashDead()
                    // 引用里还剩几层（可能已全部丢失 → 交给扫描兜底）
                    val refAlive = pbBlur.scFront?.any { it != null && it.isValid } == true ||
                        pbBlur.scFrontHost?.isValid == true ||
                        pbScrimSc?.isValid == true ||
                        pbBlur.sc?.isValid == true ||
                        pbBlur.scBg?.isValid == true
                    if (leashDead) {
                        pbBlur.targetDead = true
                        // 强杀：先豁免新鲜度保护（此时 lastCreateAt 可能刚被
                        // 同 tick 的新层刷新，age<100ms 会被保护拦下）。
                        val keep = pbBlur.lastCreateAt
                        pbBlur.lastCreateAt = 0L
                        runCatching { pbBlurRemove("reaper_leash_dead") }
                        runCatching { pbScrimRemove("reaper_leash_dead") }
                        pbBlur.lastCreateAt = keep
                        // 注册表兜底：引用已丢但 SF 层还挂着的残留
                        runCatching { pbRegistrySweep("reaper_leash_dead") }
                        runCatching { pbForceKillOrphans("reaper_leash_dead") }
                    }
                    // 台账收割 —— **每拍都跑**（不只在 leash 死时）。
                    // 它按"层是否还活着"清理，与窗口生死无关，因此能兜住
                    // 任何漏网的野层。这是防残留的最后一道闸。
                    runCatching { pbLedgerReap("reaper_tick") }
                    // 存活判定：引用 + 台账双通道。二者都为空才算干净。
                    alive = refAlive && !leashDead
                    if (!alive) alive = pbLedgerAnyAlive()
                }
                if (alive) {
                    pbBlur.reaperQuiet = 0
                    // 还有层活着 —— 继续收割（上限保护，避免长期占位）
                    if (pbBlur.reaperTicks < 600) {
                        mainHandlerOf()?.postDelayed(this, 100L)
                    } else {
                        cseLog(Log.INFO, TAG, "event=pb_reaper_timeout reason=$reason")
                        pbBlur.reaper = null
                    }
                    return
                }
                pbBlur.reaperQuiet++
                if (pbBlur.reaperQuiet >= PB_REAPER_QUIET_TICKS) {
                    // 连续若干次确认为空 → 本轮真结束，卸下收割机
                    cseLog(
                        Log.INFO, TAG,
                        "event=pb_reaper_stop reason=$reason ticks=${pbBlur.reaperTicks} " +
                            "quiet=${pbBlur.reaperQuiet}"
                    )
                    pbBlur.reaper = null
                    return
                }
                mainHandlerOf()?.postDelayed(this, 100L)
            }
        }
        pbBlur.reaper = step
        mainHandlerOf()?.postDelayed(step, 100L)
    }

    /**
     * 目标 leash 是否已死。t2 用 closingTarget/enteringTarget 的 leash，
     * t3 用 mClosingTarget/mEnteringTarget。两者都没有有效 leash 即视为该死。
     */
    private fun pbTargetLeashDead(): Boolean {
        val host = pbBlurReaperHost ?: return false
        return runCatching {
            val fields = if (pbBlur.mode == 2) {
                listOf("mClosingTarget", "mEnteringTarget")
            } else {
                listOf("closingTarget", "enteringTarget")
            }
            val leashes = fields.mapNotNull { fn ->
                pbFieldOf(host, fn)?.get(host)?.let { t -> pbFieldOf(t, "leash")?.get(t) }
                    as? android.view.SurfaceControl
            }
            // 全都无效（或一个都拿不到）→ 死
            leashes.isEmpty() || leashes.none { it.isValid }
        }.getOrDefault(false)
    }

    /**
     * SF 层名扫描 —— 用前缀找出所有仍在合成链上的我方层（引用丢了也能找到）。
     * 依赖 SurfaceControl 的层名在 SF 侧可枚举；若不可用则静默降级为 false，
     * 不影响主链路（引用通道仍生效）。
     */
    private fun pbAnyOrphanLayerAlive(): Boolean {
        val prefix = "CSE-PB-"
        return runCatching {
            // SurfaceControl 的枚举 API 在不同版本差异大，这里优先用我方注册表
            // 的弱引用兜底；注册表本身就记录了所有生成过的层名。
            pbRegistryAnyAlive(prefix)
        }.getOrDefault(false)
    }

    /** 台账里是否还有存活层（收割机的"是否干净"判据）。 */
    private fun pbLedgerAnyAlive(): Boolean =
        pbBlurLedger.any { runCatching { it.isValid }.getOrDefault(false) }

    /**
     * 强杀孤儿 —— 遍历注册表，把所有名字带 CSE-PB 前缀、且目标已死的层
     * 一次清光。这是"引用已丢失"场景的唯一出路。
     */
    private fun pbForceKillOrphans(reason: String) {
        runCatching {
            val scs = pbRegistryAliveWithPrefix("CSE-PB-")
            // 【致命修复】：remove 必须落在**同一个 Transaction 上并 apply()**，
            // 否则指令不会提交给 SF —— 这才是"层删了却还在屏幕上"的真凶。
            val m = pbTxRemove
            if (m != null && scs.isNotEmpty()) {
                val tx = android.view.SurfaceControl.Transaction()
                scs.forEach { sc -> runCatching { m.invoke(tx, sc) } }
                runCatching { tx.apply() }
            }
            if (scs.isNotEmpty()) {
                cseLog(
                    Log.INFO, TAG,
                    "event=pb_force_kill_orphans reason=$reason count=${scs.size} applied=${m != null}"
                )
            }
        }
    }

    /**
     * 逐帧更新分层模糊：半径 + crop（屏幕坐标，跟着 closing 的当前矩形走）。
     *
     * crop 向外扩出羽化带 —— 扩出去的那圈会糊到窗口外的内容，靠各层递减的
     * alpha 渐隐，这就是「窗口外的模糊不被裁掉、而是透明化」。
     * 绝对 z 挂 DTA，不依赖任何 relative，无需重锚。
     */
    private fun pbLayerBlurFrame(screen: android.graphics.RectF?, radius: Int) {
        val arr = pbBlur.scFront ?: return
        val mSet = pbTxSetBlurRadius ?: return
        // 保留 leash 检查作为**快速路径**（能立刻发现就立刻删），但不
        // 把它当唯一防线 —— 它是无记忆的（帧停即失效）且只看当前引用（同 tick
        // 重建后检查的是新层、残留的旧层已逃逸）。真正的兜底是 pbStartReaper：
        // 定时自驱、按"目标窗口是否已死"判定、且跨引用扫描。
        // 【修复 bug③「回落打断时窗口不再同步模糊」】：
        //
        // 的快速路径用**单个** `pbBlur.layerLeash.isValid` 判死 —— 太激进。
        // t2 回落（cancel）期间 closing 窗口正在被系统归位，其 leash 经常已被
        // reparent/release（isValid==false），但**窗口并没有消失**（它正在动画
        // 回到原位）。此时每帧判定"leash 死了" → 立刻 pbBlurRemove 删掉分层层
        // → 回落全程看不到分层模糊（用户现象："回落打断时窗口同步模糊丢了"），
        // 且删完下一帧 setup 又建 → 删建交错 → 残留 + 时序冲突。
        //
        // 正确判据：交给 `pbTargetLeashDead()` —— 它要求 **closing 与 entering
        // 两个 leash 全部无效**（含字段取不到）才认定窗口真死。单帧 leash
        // 失效不足以判死；真正的兜底是 reaper（多帧确认）+ wmCancelled。
        if (pbBlur.wmCancelled || pbTargetLeashDead()) {
            pbBlur.targetDead = true
            cseLog(
                Log.INFO, TAG,
                "event=pb_layer_blur_leash_dead (target really gone -> kill front blur)"
            )
            pbBlurRemove("layer_leash_dead")
            pbStartReaper("leash_dead")   // 确保后续也不复活
            return
        }
        // 目标已死则**拒绝续命** —— 任何迟到的帧都不许再给孤儿层写 crop。
        if (pbBlur.targetDead) return
        // 撤销 的「帧活跃续期」。实测（用户对照：关分层防呆完好、
        // 开分层立即失效）+ 日志（09:27:15-23 打断后系统仍以 ~1.5s 心跳
        // 驱动 updateGestureBackProgress/cancel 帧）——打断后帧不会停，每帧
        // re-arm 把看门狗 deadline 无限顺延 = 永不触发 = 泄漏层永远删不掉。
        // 回归 固定 8s（日志验证过 safety_timeout 可正常清理）。
        val r = radius.coerceAtLeast(0)
        pbBlur.currentFront = r
        // v264b【C17 模糊覆盖】拖拽帧同样要把 crop 撑到**全屏** —— 创建时
        // （pbLayerBlurCreate）已经改成 C17 用全屏 base，但这里每帧又用调用方
        // 传来的 `screen`（= fCurrentClosing，**closing 窗口矩形**）做 base 覆盖
        // 回去，导致创建时的全屏设置被逐帧撤销 → 用户看到的"模糊区还是太小"。
        // C17 分支强制忽略 screen、一律取全屏；C16 维持原逻辑
        //。
        val base = if (PB_ANDROID_17) {
            android.graphics.Rect(
                0, 0,
                android.content.res.Resources.getSystem().displayMetrics.widthPixels,
                android.content.res.Resources.getSystem().displayMetrics.heightPixels
            )
        } else if (screen != null && !screen.isEmpty) {
            android.graphics.Rect(
                screen.left.toInt(), screen.top.toInt(),
                screen.right.toInt(), screen.bottom.toInt()
            )
        } else null
        val feather = (PB_LAYER_BLUR_FEATHER_DP *
            android.content.res.Resources.getSystem().displayMetrics.density).toInt()
        runCatching {
            val tx = android.view.SurfaceControl.Transaction()
            // 与创建时同款 —— 全屏 crop 追加当前半径（过渡带推出屏幕外）。
            // 判据放宽为恒外扩（t3 分层已改全屏 crop，同 t2）。
            val extraGrow = r
            // 层数取实际数组长度（大半径时已降为 1 层，羽化步长同源）。
            val steps = arr.size
            for (i in arr.indices) {
                val sc = arr[i] ?: continue
                if (!sc.isValid) continue
                mSet.invoke(tx, sc, r)
                if (base != null) {
                    val grow = (if (steps > 1) {
                        (feather * i) / (steps - 1)
                    } else 0) + extraGrow
                    tx.setCrop(sc, android.graphics.Rect(base).apply { inset(-grow, -grow) })
                }
            }
            tx.apply()
        }
    }

    /** 只改半径、不动 crop（拿不到当前矩形的路径用它）。 */
    private fun pbLayerBlurApply(radius: Int) = pbLayerBlurFrame(null, radius)

    /**
     * 把主模糊半径归零但**不删层**。用于回落结束 —— 视觉上模糊消失，
     * 层保留给系统的 finish/post_commit_end 统一销毁（避免"删了又建"交错）。
     */
    private fun pbBlurApply0() {
        val sc = pbBlur.sc ?: return
        if (!sc.isValid) return
        pbBlur.current = 0
        // 半径归零必须落在事务上并 apply，否则"视觉上模糊消失"并不成立。
        pbTxSetBlurRadius?.let { m ->
            val tx = android.view.SurfaceControl.Transaction()
            runCatching { m.invoke(tx, sc, 0) }
            runCatching { tx.apply() }
        }
    }

    /**
     * 安全看门狗：层组创建后武装，8s 内任何销毁路径失灵（动画被系统
     * 丢弃、快速连续手势时序丢失、截屏/强制跳转打断）都会在此强杀 —— 屏幕最多糊 8s。
     * 正常销毁（pbBlurRemove）第一时间拆除。
     */
    private fun pbBlurArmWatchdog() {
        pbBlurDisarmWatchdog()
        val r = object : Runnable {
            override fun run() {
                runCatching {
                    // 手指仍按在屏上（拉出返回指示器不松手停留）→ 不杀层，
                    // 顺延一轮再查。层此刻是用户正盯着的活动画的一部分，强杀 =
                    // 用户反馈的「停留超 10s 模糊和背景层被销毁」。顺延有总上限
                    // （自 onBackStarted 起算），结束事件丢失时最多多糊 2 分钟，
                    // 不会重演 的无限顺延泄漏。
                    if (pbGestureLive &&
                        pbGestureStartedAtMs > 0 &&
                        android.os.SystemClock.elapsedRealtime() - pbGestureStartedAtMs <
                        PB_GESTURE_LIVE_MAX_MS
                    ) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=pb_watchdog_deferred reason=gesture_live " +
                                "hold_ms=${android.os.SystemClock.elapsedRealtime() - pbGestureStartedAtMs}"
                        )
                        mainHandlerOf()?.postDelayed(this, 8000L)
                        return
                    }
                    pbBlurRemove("safety_timeout")
                }
            }
        }
        pbBlur.watchdog = r
        mainHandlerOf()?.postDelayed(r, 8000L)
    }

    private fun pbBlurDisarmWatchdog() {
        pbBlur.watchdog?.let { r -> mainHandlerOf()?.removeCallbacks(r) }
        pbBlur.watchdog = null
    }

    /**
     * blur 层注册表（用户方案：blur 上限=1 组，生成新的就把旧的强制
     * 销毁）。所有自建 SC（主模糊/背景/分层/容器/遮罩）都在册；任何一次
     * 新的创建动作之前先 sweep —— 把注册表里**不属于当前活跃引用**的旧层
     * 全部 tx.remove。
     *
     * 为什么需要：泄漏的本质是"引用丢失但 SF 层还在"——时序竞态（迟到的
     * finishAnimation、跨线程的归位 runnable、被系统丢弃的回调链）防不胜
     * 防，但**无论哪条路径泄漏，残留
     * 层都会留在注册表里**；下一次创建时无条件清场 → 连续预返回不再积累
     * 模糊层，最坏情况 = 残留存活到下一次手势开始。
     */
    private val pbBlurRegistry = java.util.concurrent.CopyOnWriteArrayList<android.view.SurfaceControl>()

    /**
     * 永久台账 —— 与 pbBlurRegistry 不同，它**只为排查与兜底存在**：
     * 创建即入册，只在层已死或明确强杀后剔除，不参与常规 sweep 的 keep/remove
     * 判定。用于兜住"引用和注册表两条线都断了"的野层。
     */
    private val pbBlurLedger = java.util.concurrent.CopyOnWriteArrayList<android.view.SurfaceControl>()

    private fun pbRegistryAdd(sc: android.view.SurfaceControl?) {
        if (sc != null && sc.isValid) {
            pbBlurRegistry.add(sc)
            // **永久台账** —— 一经创建就永不主动移除，只在到期清理时
            // 逐条核查 isValid 并剔除。它是我方层的最后一条踪迹：即使引用被
            // 覆盖、注册表被 sweep 出册，只要层还活着，这里就一定找得到。
            pbBlurLedger.add(sc)
        }
    }

    /**
     * 台账收割 —— 遍历永久台账，把所有**仍然存活**的层强制删除。
     * 这是"删了却没消失"的终极兜底：无论层从哪条路径逃逸（引用丢失 /
     * 出册过早 / SF 异步拒绝），只要它还在合成链上，这里都能清掉。
     */
    private fun pbLedgerReap(reason: String) {
        if (pbBlurLedger.isEmpty()) return
        val tx = android.view.SurfaceControl.Transaction()
        var killed = 0
        val it = pbBlurLedger.iterator()
        while (it.hasNext()) {
            val sc = it.next()
            val alive = runCatching { sc.isValid }.getOrDefault(false)
            if (!alive) {
                it.remove()          // 已死 → 出册
                continue
            }
            // 仍存活且不在当前活跃引用里 → 强杀
            val active = sc === pbBlur.scFrontHost || sc === pbBlur.sc ||
                sc === pbBlur.scBg || sc === pbScrimSc ||
                pbBlur.scFront?.any { it === sc } == true
            if (active) continue
            pbTxRemove?.let { m -> runCatching { m.invoke(tx, sc) } }
            it.remove()
            killed++
        }
        if (killed > 0) {
            runCatching { tx.apply() }
            cseLog(
                Log.INFO, TAG,
                "event=pb_ledger_reap reason=$reason killed=$killed"
            )
        }
    }

    private fun pbRegistryForget(sc: android.view.SurfaceControl?) {
        if (sc != null) pbBlurRegistry.remove(sc)
    }

    /** 注册表里是否还有任意存活层（引用丢失场景的兜底存活判定）。 */
    private fun pbRegistryAnyAlive(prefix: String): Boolean =
        pbBlurRegistry.any { it.isValid }

    /** 取出注册表里所有仍存活的层（供孤儿强杀）。 */
    private fun pbRegistryAliveWithPrefix(prefix: String): List<android.view.SurfaceControl> =
        pbBlurRegistry.filter { it.isValid }

    private fun pbRegistrySweep(reason: String) {
        if (pbBlurRegistry.isEmpty()) return
        val keep = HashSet<android.view.SurfaceControl>()
        pbBlur.sc?.let { keep.add(it) }
        pbBlur.scBg?.let { keep.add(it) }
        pbBlur.scFrontHost?.let { keep.add(it) }
        pbBlur.scFront?.filterNotNull()?.forEach { keep.add(it) }
        pbScrimSc?.let { keep.add(it) }
        val it = pbBlurRegistry.iterator()
        var removed = 0
        // remove 统一落在同一事务并 apply（new 完即丢会成空操作）。
        val m = pbTxRemove
        val tx = android.view.SurfaceControl.Transaction()
        while (it.hasNext()) {
            val sc = it.next()
            if (sc in keep) continue
            it.remove()
            if (sc.isValid && m != null) {
                runCatching { m.invoke(tx, sc) }
                removed++
            }
        }
        if (removed > 0) {
            runCatching { tx.apply() }
            cseLog(
                Log.INFO, TAG,
                "event=pb_registry_sweep reason=$reason removed=$removed applied=true"
            )
        }
    }

    /**
     * 回落复用守卫：回落动画尚未结束（mIsCancel=true 或回落弹簧还在跑）
     * 时用户重新拉出手势 —— 新动画的 ensureScrimLayer/onBackStarted 到来，
     * 而回落弹簧 EndListener（ext lambda$3，以 mIsCancel 为闸门）即将：
     *   ① 同步触发 finishAnimation()（闸门未开时），或
     *   ② post 出宿主 mFinishAnimation runnable（Handler 队列里排队）。
     * 任一到达都会 release 新动画的 leashes/targets + 归位窗口 —— 实测
     * 新层组建立 15ms 后即被强杀：闪一下模糊、窗口
     * 不动、遮罩/色块残留成黑屏。
     * 处置：复位闸门 → cancel 回落弹簧 → removeCallbacks 排队中的归位
     * runnable —— 迟到的 finish 被彻底解除，新手势从干净状态接管。
     */
    private fun pbCancelReuseGuard(ext: Any?): Boolean {
        if (ext == null) return false
        val now = android.os.SystemClock.elapsedRealtime()
        val fIsCancel = pbFieldOf(ext, "mIsCancel")
        val wasCancel = fIsCancel?.let { runCatching { it.getBoolean(ext) }.getOrDefault(false) } ?: false
        val spring = pbFieldOf(ext, "mFlingCancelProgressAnimation")?.get(ext)
        val springRunning = spring?.let {
            runCatching { it.javaClass.getMethod("isRunning").invoke(it) as? Boolean }.getOrNull()
        } ?: false
        // 条件 B：回落**刚结束**的窗口内重拉 —— 弹簧已
        // End、ext#finishAnimation 也已跑完（方法体把 mIsCancel 复位了，
        // 条件 A 的两个信号全是 false），但宿主归位 runnable 还在队列里
        // 。回落型的归位
        // 必须让路；commit 型（mRealInvoked=true）的归位承担 finishCallback
        // 回调，绝不能移除。
        val recentFallBack = !pbBlur.extFinishReal &&
            now - pbBlur.extFinishAt in 0..300L
        if (!wasCancel && !springRunning && !recentFallBack) return false
        // 闸门先开：弹簧 End 的 if(mIsCancel) 判 false → 不再走 finish
        if (wasCancel) runCatching { fIsCancel?.set(ext, false) }
        // 终止回落弹簧（cancel 会同步触发 EndListener，但闸门已开）
        spring?.let { runCatching { it.javaClass.getMethod("cancel").invoke(it) } }
        // 移除 Handler 队列里排队的归位 runnable（迟到的宿主 finishAnimation）
        val handler = pbFieldOf(ext, "mHandler")?.get(ext)
        val fin = pbFieldOf(ext, "mFinishAnimation")?.get(ext)
        if (handler != null && fin != null) {
            runCatching {
                handler.javaClass.getMethod("removeCallbacks", Runnable::class.java)
                    .invoke(handler, fin)
            }
        }
        cseLog(
            Log.INFO, TAG,
            "event=pb_cancel_reuse_guard result=reclaimed wasCancel=$wasCancel " +
                "springRunning=$springRunning recentFallBack=$recentFallBack"
        )
        return true
    }

    /**
     * **SF 视角探针** —— 直接问 SurfaceControl 要层名，验证"我方引用已清空"
     * 与"SF 里层是否真的没了"是否一致。
     *
     * 用户反馈"层还在"，而 stillAlive=0；二者只能有一个是真的。用 getName()
     * 把注册表里每个层的实际名字逐个打出来，配合 seq 就能定位到底哪一组活着。
     */
    /**
     * **诊断日志归口** —— pbProbeLayers 是纯探针，
     * 其失败分支改回 INFO，使它与成功分支一样受「详细日志」开关（detailed_log）
     * 控制。用 WARN 会绕过开关、在关闭详细日志时仍然刷屏。
     */
    private fun pbProbeLayers(tag: String) {
        runCatching {
            val mGetName = android.view.SurfaceControl::class.java.getMethod("getName")
            val sb = StringBuilder()
            var alive = 0
            pbBlurRegistry.forEach { sc ->
                val ok = runCatching { sc.isValid }.getOrDefault(false)
                val nm = runCatching { mGetName.invoke(sc) as? String }.getOrNull()
                if (ok) alive++
                sb.append("[").append(nm).append(":").append(if (ok) "A" else "x").append("]")
            }
            cseLog(
                Log.INFO, TAG,
                "event=pb_probe_layers tag=$tag alive=$alive total=${pbBlurRegistry.size} $sb"
            )
        }.onFailure {
            cseLog(Log.INFO, TAG, "event=pb_probe_layers tag=$tag err=${it.message}")
        }
    }

    /** 销毁模糊控件：取消进行中动画 + transaction.remove + 复位状态。 */
    private fun pbBlurRemove(reason: String) {
        // **自检**。八小时未能修复的第一个可疑点：pbTxRemove 是反射
        // 解析的 hidden API，若在 ColorOS 16 上签名变化/被改名，解析会静默
        // 失败（getOrNull），于是所有"销毁"都是空操作 —— 日志里能看到
        // pb_blur_destroy 正常打印（那只是我们自己的日志），但 SF 层纹丝不动。
        // 这条一次性日志直接把真相摆出来。
        pbLogTxCapability()
        // 新鲜度保护：finish 类销毁若发生在层组创建后 100ms 内，判定为
        // "迟到的归位 finish 杀了新动画的层"（闪模糊根因：日志 11:09:05
        // create 后 13ms 被 reason=finish 强杀、是 15ms；而正常 finish
        // 前必有拖拽/弹簧过程，距创建 >100ms）。跳过删除、保留引用 —— 新动画
        // 继续用这层，后续正常路径（commit_end/cancel_end/看门狗/下次 sweep）
        // 负责销毁。非 finish 类（safety_timeout/sweep/recreate/自驱 end）
        // 是明确意图的清理，不受限。
        //
        // 扩展：cancel 类销毁同样纳入保护。日志铁证（11:40:13.470
        // → .472）：回落动画被新手势打断的瞬间，cancel 回调里 pbBlur.current
        // 已衰到 0 → 误判"回落结束"删层；而同一个 tick 里 pbBlurSetup 又建了
        // 新层组 —— 删/建同 tick 交错 = 新层组挂的 leash 已被系统 release →
        // 孤儿层（黑屏）+ pbBlur.sc 残留非空 → 幂等门永久锁死（之后再也不建）。
        if (reason.startsWith("finish") || reason.startsWith("cancel")) {
            val age = android.os.SystemClock.elapsedRealtime() - pbBlur.lastCreateAt
            // WM 已直接结束本轮动画（Runner.onAnimationCancelled）——
            // 窗口已死/leash 已 release，此刻的层必然是孤儿，**必须立刻删**。
            // 新鲜度保护的本意是"别杀新动画刚建的层"，但 WM 取消意味着
            // 已经被杀的窗口，其上的层没有存活意义（用户：残留模糊块的成因）。
            val wmJustCancelled = pbBlur.wmCancelled &&
                android.os.SystemClock.elapsedRealtime() - pbBlur.wmCancelledAt in 0..600L
            // **目标窗口已死 → 新鲜度保护一律不适用**。
            // 13:28:21 铁证：同 tick 删旧建新把 lastCreateAt 刷成新值（age=12ms），
            // 紧接着本应杀掉残留的 finish 类销毁被 skip_fresh 拦下 → 孤儿层留活。
            // targetDead 由收割机/leash 检查置位，与创建时刻无关，因此拦不住。
            if (!wmJustCancelled && !pbBlur.targetDead &&
                pbBlur.lastCreateAt > 0 && age in 0..100L &&
                pbBlur.freshSkipCount < 3
            ) {
                pbBlur.freshSkipCount++
                cseLog(
                    Log.INFO, TAG,
                    "event=pb_blur_remove_skip_fresh reason=$reason age_ms=$age " +
                        "count=${pbBlur.freshSkipCount} (late $reason killed nothing, keep fresh layers)"
                )
                return
            }
        }
        pbBlurDisarmWatchdog()
        pbBlur.animator?.let { runCatching { it.cancel() } }
        pbBlur.animator = null
        val sc = pbBlur.sc
        val scBg = pbBlur.scBg
        val scFront = pbBlur.scFront
        val scFrontHost = pbBlur.scFrontHost
        pbBlur.sc = null
        pbBlur.scBg = null
        pbBlur.scFront = null
        pbBlur.scFrontHost = null
        pbBlur.mode = 0
        pbBlur.current = 0
        pbBlur.currentFront = 0
        pbBlur.cancelStart = 0
        pbBlur.cancelStartFront = 0
        pbBlur.freshSkipCount = 0
        pbBlur.layerLeash = null
        // 本轮已结束，后续任何重入都不再被旧的幂等判据拦住。
        pbScrimLeash = null
        val hadFront = scFront?.any { it != null } ?: false
        // 【致命修复】：三处 remove 共用事务，各自 new Transaction() 则**从不
        // apply()** —— 指令只写进了临时对象，随对象一起被 GC，从未提交给 SF。
        // 客户端 SurfaceControl 随后因引用丢失 isValid→false，于是日志打出
        // "front=true host=true removeM=true stillAlive=0" 的"一切正常"假象，
        // 而屏幕上的层纹丝不动。这正是用户反复看到的"分层模糊残留"。
        // 修复：所有 remove 落进**同一个 Transaction**，最后统一 apply()。
        val txRm = android.view.SurfaceControl.Transaction()
        var rmCount = 0
        val mRemove = pbTxRemove
        scFront?.forEach { s ->
            if (s != null && mRemove != null) {
                runCatching { mRemove.invoke(txRm, s) }
                rmCount++
            }
        }
        // 容器层随子层一起 remove（幂等）
        if (scFrontHost != null && mRemove != null) {
            runCatching { mRemove.invoke(txRm, scFrontHost) }
            rmCount++
        }
        if (sc != null && mRemove != null) {
            runCatching { mRemove.invoke(txRm, sc) }
            rmCount++
        }
        if (scBg != null && mRemove != null) {
            runCatching { mRemove.invoke(txRm, scBg) }
            rmCount++
        }
        if (rmCount > 0) runCatching { txRm.apply() }
        if (sc != null || scBg != null || hadFront || scFrontHost != null) {
            pbRegistryForget(sc)
            pbRegistryForget(scBg)
            pbRegistryForget(scFrontHost)
            scFront?.forEach { pbRegistryForget(it) }
            // **销毁后复核** —— remove 已 apply 提交 SF；客户端 isValid 会
            // 在 release 后立即翻 false，故 isValid 不足以证明 SF 已删。
            // remove 一定随事务送达（rmCount 即送达条数），保留 stillAlive 仅作
            // "客户端对象是否仍被引用"的旁证。
            val stillAlive = runCatching {
                var n = 0
                scFront?.forEach { if (it != null && it.isValid) n++ }
                if (scFrontHost?.isValid == true) n++
                if (scBg?.isValid == true) n++
                if (sc?.isValid == true) n++
                n
            }.getOrDefault(-1)
            cseLog(
                Log.INFO, TAG,
                "event=pb_blur_destroy seq=${pbBlur.curSeqId} reason=$reason bg=${scBg != null} " +
                    "front=$hadFront host=${scFrontHost != null} " +
                    "removeM=${pbTxRemove != null} removed=$rmCount applied=${rmCount > 0} " +
                    "stillAlive=$stillAlive"
            )
            // 销毁后立刻把注册表里剩余层的真实名字打出来 —— 若这里仍有
            // "CSE-PB-*" 条目且 isValid=true，那它就是残留的真身。
            // **每次都打**（仅 stillAlive>0 才打会漏，而 isValid 在
            // release 后立即翻 false → 探针几乎从不触发，"看不见真相"）。
            pbProbeLayers("after_destroy_$reason")
        }
    }

    // ------------------------------------------------------------------
    // K6_pb_scrim —— 自建黑色遮罩
    // ------------------------------------------------------------------
    // 现象：type=2 预返回拖拽全程看不到原生 scrim，收尾动画才冒出来。
    // 根因与 t3 的 「糊反了」同源：原生 scrim 用
    //   setRelativeLayer(scrimLayer, closingTarget.leash, -1)
    // 锚在任务 leash 上，而本机过渡期间 leash 会被 Shell/WM 反复 reparent，
    // relative 锚点跨 parent 链即失效 → scrim 沉到 display area 底部，被
    // 上一级 activity（全屏不透明）整个盖住；收尾阶段层级重排才重新露出。
    // （同一个病也解释了原生 scrim 在 t3 拖拽期不显示。）
    //
    // 不修原生那层，而是**自建一层遮罩挂在 entering leash 子层**：
    //  - 子层必然在父层（上一级 activity）内容之上 → 拖拽期就能看见；
    //  - entering leash 整体在 closing（前台卡片）之下 → 卡片不被遮住；
    //  - 层级由父子关系锁死，不依赖 relative；
    //  - 位置天然在模糊层之上（模糊层若沉底则在 entering 之下）→ 遮罩本身
    //    不参与模糊，符合规格「scrim 在模糊层上、不参与模糊」。
    // 自建后把原生 scrim 的 alpha 压 0，避免两层叠加发黑；自建失败则不压
    // （宁可维持现状也不要把遮罩弄丢）。
    // crop 用 entering 局部坐标 (0,0,W,H)，继承 entering 逐帧变换自动跟随。
    //
    // （回退）：加的「scrim 不透明度自定义」整体删除 —— 实机上仍有问题，
    //   且这点收益不抵它带来的复杂度：设置项 / 常量 / ConfigStore / UI / 两套
    //   字符串全部移除，遮罩浓度回到**系统原生值**（maxScrimAlpha，深色 0.8、
    //   浅色 0.2）。type=3 那一整套也一并回退（自建层、Ext#applyTransaction
    //   收口、收尾/回落驱动），它本来只是为自定义服务的，t3 原生没报错。
    //   保留的只有 的 bug 修复本身：t2 拖拽期遮罩不可见。
    // ------------------------------------------------------------------

    /** 自建遮罩层（同一时刻至多一条手势，故单例足够）。 */
    @Volatile
    private var pbScrimSc: android.view.SurfaceControl? = null

    /** 原生 scrim 层（自建成功后压 alpha=0，避免两层叠加发黑）。 */
    @Volatile
    private var pbScrimNative: android.view.SurfaceControl? = null

    /** 自建遮罩创建时刻（elapsedRealtime）—— finish 类销毁的新鲜度基准。 */
    @Volatile
    private var pbScrimCreateAt: Long = 0

    /** 自建遮罩最近一次被写入的 alpha（诊断"scrim 硬切"用）。 */
    @Volatile
    private var pbScrimLastAlpha: Float = -1f

    /** 自建遮罩挂载的 entering leash（同轮重建的幂等判据）。 */
    @Volatile
    private var pbScrimLeash: android.view.SurfaceControl? = null

    /**
     * 自建遮罩的**独立淡出自驱动画**。
     *
     * 为什么必须独立：遮罩的淡出不能搭在「自驱收尾动画」的 pbRenderFrame
     * 逐帧包络上；而"所有模糊都关闭"时（PB_BG_BLUR=0）收尾链路上多个以
     * `pbBlur.mode`/`pbBlur.sc` 为门控的 hook 会早退，加上 ColorOS 上
     * Runner.onAnimationCancelled（wm_cancel）在快速连续预返回时高频触发 ——
     * 遮罩在 alpha 仍为满值时被 pbScrimRemove **直删** = 用户看到的"硬切"。
     *
     * 销毁遮罩时若剩余 alpha 仍显著（> 0.02），不直删，而是跑一段
     * 短促的 alpha→0 自驱动画（独立事务写层），动画结束再真正 remove。
     * 全程只依赖遮罩自身的存在，与模糊层是否建立**彻底解耦**。
     */
    @Volatile
    private var pbScrimFadeAnim: android.animation.ValueAnimator? = null

    /** 遮罩淡出时长（ms）—— 短促到不拖慢返回，又足够消除硬切。 */
    private val PB_SCRIM_FADE_MS = 160L

    /**
     * 系统的遮罩峰值（maxScrimAlpha：深色 0.8 / 浅色 0.2）。
     *
     * 采用**带回退缓存** —— 读得到就用实读值并记入缓存；读不到（字段
     * 缺失/时序未就绪，日志里有 7 例退到 0.5 的"遮罩突然变深"）优先
     * 沿用上一次成功的实读值，仍无则退 0.5f（宁可给中间值，也不要 0）。
     */
    @Volatile
    private var pbScrimMaxCache: Float = -1f

    private fun pbScrimMaxOf(self: Any): Float {
        val v = runCatching { pbFieldOf(self, "maxScrimAlpha")?.getFloat(self) }.getOrNull()
        if (v != null && v > 0f) {
            val c = v.coerceIn(0f, 1f)
            pbScrimMaxCache = c
            return c
        }
        val cached = pbScrimMaxCache
        if (cached > 0f) return cached
        return 0.5f
    }

    /**
     * **逐帧压制原生 scrim 层** —— 修「scrim 之上还盖着一层暗色遮罩」。
     *
     * 根因：ColorOS 的原生 `CrossActivityBackAnimation.scrimLayer`（黑、opaque=false、
     * 挂在 closingLeash 之下 -1 层）**不只是建层时写一次 alpha**：
     *
     *   - 跟手帧：`CrossBackAnimationExt.updateGestureBackProgress(..., scrimLayer)`
     *     → `initSpringAnimationOnProgress` → `applyTransformForOpeningTargetScrim`
     *     → `mTransaction.setAlpha(scrimLayer, mCurrentOpenAlpha)`（0 → 0.5 渐深）；
     *   - 收尾帧：`initSpringAnimationOnCommit` → `applyTransformForCommitOpeningTargetScrimAlpha`
     *     → `mTransaction.setAlpha(scrimLayer, ...)`；
     *   - `ensureScrimLayer()` 内部本身也 `setAlpha(scrimLayer, maxScrimAlpha)`。
     *
     * 我方 只在 `pbScrimCreate` **建层那一刻**压过一次 alpha=0（`pbScrimNative`），
     * 之后原生每次 `applyTransaction()` 都会把这层重新点亮 —— 于是屏幕上同时存在
     * 「自建 CSE-PB-Scrim（按我们的包络淡入淡出）」+「原生 scrimLayer（按原生包络
     * 常驻发暗）」，观感就是"我们的 scrim 正常，但另外有层暗色遮罩压在上面"。
     *
     * 注意 ext 侧的 6 个 `pb_ext_mute_*` 只吞掉 ext 自己那一次 `applyTransaction`，
     * **吞不掉基类 `ensureScrimLayer` 与基类自身在 `onGestureProgress` 里复用的
     * transaction**（ColorOS 的基类 transaction 是成员字段 `this.transaction`，
     * 累积多次 setAlpha 后由 `applyTransaction()` 一次性送达），因此必须逐帧硬压。
     *
     * 做法：拖拽 / 收尾的每一帧，用独立事务把原生层 alpha 写 0（比静音更稳，
     * 不依赖原生调用链是否被吞）。层引用同时记入 `pbScrimNative` 供销毁时复查。
     */
    private fun pbScrimWriteFrame(
        host: Any?,
        fScrim: java.lang.reflect.Field?,
        scrimAlpha: Float?,
    ) {
        runCatching {
            // 遮罩正在淡出（wm_cancel 后）→ 帧驱动不得覆盖淡出包络。
            if (pbScrimFadeAnim != null) return@runCatching

            // ---- ① 原生层：要压住的那层 ----
            var nat = pbScrimNative
            if (nat == null || !nat.isValid) {
                nat = host?.let { pbFieldOf(it, "scrimLayer")?.get(it) }
                    as? android.view.SurfaceControl
            }
            nat = nat?.takeIf { it.isValid }
            if (nat != null) pbScrimNative = nat

            // ---- ② 自建层：要点亮的那层 ----
            var own = pbScrimSc?.takeIf { it.isValid }
            if (own == null && fScrim != null) {
                own = host?.let { fScrim.get(it) as? android.view.SurfaceControl }
                    ?.takeIf { it.isValid }
            }
            if (own == null) {
                own = host?.let { pbScrimLayerCache[it] }?.takeIf { it.isValid }
            }

            val a = scrimAlpha?.coerceIn(0f, 1f)
            if (nat == null && (own == null || a == null)) return@runCatching

            // 一次事务、一次 apply：压制与写入同帧生效。
            // 原生层逐帧压 alpha=0（它仍参与合成，只是不再着色，避免两层叠加
            // 把画面压得过暗）；自建层按原生包络点亮，负责真正的遮罩表现。
            // 注：不能改用 hide() —— 那会把原生层整个藏起来，而我方自建遮罩
            // 覆盖不到全部场景，结果是「黑色遮罩消失」。
            val tx = android.view.SurfaceControl.Transaction()
            if (nat != null) tx.setAlpha(nat, 0f)
            if (own != null && a != null) {
                tx.setAlpha(own, a)
                pbScrimLastAlpha = a
            }
            tx.apply()

            if (nat != null && pbScrimNativeMuteLogged.add(System.identityHashCode(host ?: nat))) {
                cseLog(
                    Log.INFO, TAG,
                    "event=pb_scrim_native_mute reason=per_frame host=${host?.javaClass?.simpleName}"
                )
            }
        }
    }

    /** 原生 scrim 层逐帧压制日志去重（每宿主一次）。 */
    private val pbScrimNativeMuteLogged =
        java.util.Collections.synchronizedSet(HashSet<Int>())

    // ------------------------------------------------------------------
    // 【跨 activity 背景垫底】照跨 task（K5）同款语义给 t2 动画铺背景。

    /**
     * 建自建遮罩（仅 type=2）。成功返回 true。
     * entering leash 拿不到 / 层创建失败 → false（静默，日志去重）。
     *
     * 【挂载重构】：
     *  - 挂 **TDA（DisplayArea）**，不随 entering leash 的 0.9 缩放；
     *  - `setRelativeLayer(closingLeash, +1)` —— closing 与 DTA 同 parent，
     *    relative 合法有效；
     *    位置在 closing 之上一级 = 压过 entering 卡片与其余一切，全屏 crop，
     *    与 AOSP「整个屏幕渐暗」的预返回观感一致；
     *  - 颜色由「颜色模式」驱动（自定义色 / 壁纸主色，回落黑）；
     *  - 初始 alpha = 0，后续每帧由 pbRenderFrame
     *    写原生包络（拖拽恒满 / 收尾渐隐 / 回落回卷；不透明度调节已移除，
     *    alpha 曲线与纯 AOSP 一致）。
     *  - 建成功后原生 scrim 层（字段 scrimLayer）压 alpha=0，避免两层叠加。
     */
    private fun pbScrimCreate(self: Any, tag: String): Boolean {
        val mSetColor = pbTxSetColor
        val mShow = pbTxShow
        if (mSetColor == null || mShow == null) {
            pbLogOnce("scrim_fail_$tag", "reason=no_color_or_show_method")
            return false
        }
        // 新建遮罩前停掉可能仍在跑的旧遮罩淡出，避免它回删新层。
        pbScrimFadeCancel()
        val leashNow = runCatching {
            val entering = pbFieldOf(self, "enteringTarget")?.get(self) ?: return@runCatching null
            pbFieldOf(entering, "leash")?.get(entering) as? android.view.SurfaceControl
        }.getOrNull()
        // leash 状态复用门 —— 同轮 ensureScrimLayer 重入时，若旧遮罩
        // 还活且锚定的 entering leash 仍有效，直接复用，避免"删旧建新"。
        // pbScrimLeash 在 finishAnimation / 新手势开始时会被清空，不会跨轮误复用。
        val cachedScrimLeash = pbScrimLeash
        if (pbScrimSc != null && cachedScrimLeash != null && cachedScrimLeash.isValid &&
            cachedScrimLeash === leashNow
        ) {
            cseLog(
                Log.INFO, TAG,
                "event=pb_scrim_create_reuse tag=$tag"
            )
            return true
        }
        val entering = pbFieldOf(self, "enteringTarget")?.get(self)
        val leash = entering?.let { pbFieldOf(it, "leash")?.get(it) }
            as? android.view.SurfaceControl
        if (leash == null || !leash.isValid) {
            pbLogOnce("scrim_fail_$tag", "reason=no_entering_leash")
            return false
        }
        // closing leash —— relative 锚点（entering 跨 parent 会沉底，见下）
        val closing = pbFieldOf(self, "closingTarget")?.get(self)
        val closingLeash = closing?.let { pbFieldOf(it, "leash")?.get(it) }
            as? android.view.SurfaceControl
        if (closingLeash == null || !closingLeash.isValid) {
            pbLogOnce("scrim_fail_$tag", "reason=no_closing_leash")
            return false
        }
        // 初始 alpha = 0 —— 建层时机（ensureScrimLayer，手势刚触发、
        // progress=0）原生 scrim 尚为 0，若此刻就给峰值会「莫名闪一下」；
        // 随后每个拖拽/收尾帧都会把包络值写进来，观感零差异。
        val alpha = 0f
        val dm = android.content.res.Resources.getSystem().displayMetrics
        val crop = android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels)
        val ok = runCatching {
            val builder = android.view.SurfaceControl.Builder()
                .setName("CSE-PB-Scrim")
            pbBuilderSetColorLayer?.let { m -> runCatching { m.invoke(builder) } }
            // 挂 TDA（照 K5 壁纸 / pbBlurSetup 同源取法）
            val (organizer, mAttach) = pbDtaAttachOf(self, "rootTaskDisplayAreaOrganizer")
                ?: run {
                    pbLogOnce("scrim_fail_$tag", "reason=no_dta_organizer")
                    return false
                }
            val displayId = pbDisplayIdOf(self)
            mAttach.invoke(organizer, displayId, builder)
            val sc = builder.build()
            val tx = android.view.SurfaceControl.Transaction()
            tx.setCrop(sc, crop)
            // 遮罩颜色**严格遵守 AOSP 源码规范 —— 恒定纯黑**。
            //
            // AOSP `CrossActivityBackAnimation#ensureScrimLayer()` 的事实：
            //     mScrimLayer = new SurfaceControl.Builder()
            //             .setName("cross-activity-back-scrim")
            //             .setColorLayer().build();
            //     mTransaction.setLayer(mScrimLayer, -1)
            //             .setColor(mScrimLayer, new float[]{0f, 0f, 0f})
            //             .setAlpha(mScrimLayer, mScrimAlpha)     // = maxScrimAlpha
            //             .show(mScrimLayer);
            //   即：颜色恒为 RGB(0,0,0)，**深浅模式的差异只体现在 alpha 峰值**
            //   （`maxScrimAlpha`：深色主题 0.8 / 浅色主题 0.2），不体现在颜色上。
            //
            //   曾改成「壁纸主色 → 取不到回退纯黑」，与 AOSP 规范不符，且
            //   壁纸取色失败/壁纸本身偏暗时整层就是纯黑不透明 —— 这正是用户反馈
            //   「遮罩完全变成黑色（无论是否开启深色模式）」的来源。现按用户要求
            //   回归 AOSP：颜色固定黑，深浅交给原生 maxScrimAlpha 的 alpha 包络。
            runCatching { mSetColor.invoke(tx, sc, floatArrayOf(0f, 0f, 0f)) }
            tx.setAlpha(sc, alpha)
            mShow.invoke(tx, sc)
            // 【锚点修正】：relative 必须锚 **closing leash**（+1）。
            // 曾锚 entering leash —— 实测结论：entering 的 parent 链
            // 与 DTA 不同，跨 parent 的 relative 会静默失效沉底 → 我方 scrim
            // 全程不可见（用户看到的一直是没被压住的原生 scrim）。closing 才是
            // 与 DTA 同 parent 的合法锚点（pbBlurCreate 同款长期验证稳定）。
            val anchored = runCatching {
                if (pbTxSetRelativeLayer != null && closingLeash != null) {
                    pbTxSetRelativeLayer?.invoke(tx, sc, closingLeash, 1)
                    true
                } else false
            }.getOrDefault(false)
            if (!anchored) {
                // 兜底：绝对高层（取不到 relative API 时尽量压过默认层）
                runCatching { tx.setLayer(sc, PB_SCRIM_Z) }
            }
            // 原生层压 0，避免两层叠加（回退 的 hide，仅 alpha=0）
            val nat = pbFieldOf(self, "scrimLayer")?.get(self)
                as? android.view.SurfaceControl
            if (nat != null && nat.isValid) {
                runCatching { tx.setAlpha(nat, 0f) }
                pbScrimNative = nat
            }
            tx.apply()
            // 即将覆盖引用 → 旧遮罩拆除并出册（覆盖即淘汰，上限=1 层）
            // remove 必须 apply 才送达 SF（new 完就丢会让旧遮罩永远
            // 留在屏幕上，每次都叠加一层，最终整屏泛黑）。
            pbScrimSc?.let { old ->
                pbTxRemove?.let { m ->
                    val txOld = android.view.SurfaceControl.Transaction()
                    runCatching { m.invoke(txOld, old) }
                    runCatching { txOld.apply() }
                }
            }
            pbRegistryForget(pbScrimSc)
            pbScrimSc = sc
            pbRegistryAdd(sc)
            pbScrimLeash = leashNow   // 幂等判据
            pbScrimCreateAt = android.os.SystemClock.elapsedRealtime()   // 新鲜度基准
            true
        }.getOrDefault(false)
        if (ok) {
            cseLog(
                Log.INFO, TAG,
                "event=pb_scrim_create tag=$tag parent=tda rel_closing+1 " +
                    "crop=$crop alpha_init=0.00 color=aosp_black(0,0,0) " +
                    "maxScrimAlpha=${pbScrimMaxOf(self)}"
            )
        } else {
            pbLogOnce("scrim_fail_$tag", "reason=create_exception")
        }
        return ok
    }

    /**
     * t2 专用壁纸垫底层（挂 TDA，**绝对 Z=-2**）。
     *
     * 为什么需要：把 t2 背景收缩成"一层全屏 scrim"后，scrim 之下
     * 只有不透明的 entering 活动窗口 → 卡片四周露出的是黑/主题色。这层
     * 补在 TDA 绝对 Z=-2（K5 壁纸层同款层位，恒在一切任务 leash 之下），
     * 只填卡片缩小时四周露出的区域，绝不遮挡 entering 卡片本身。
     *
     * 教训：不用 relative(closing, -2) —— 该层位与 entering 活动
     * 同级，同 relative 位的两层顺序不确定 → 壁纸层盖住 entering 卡片，
     * 用户实测「后台卡片全程不可见、动画结束才弹出」。绝对 Z=-2 低于
     * 所有任务，从根上消除遮挡可能。
     *
     * 取图复用 K5 的三级链（pbWallpaperBitmap），空图/动态壁纸失败则放弃
     * （保持纯色 scrim，绝不垫黑/白）。
     */
    private var pbT2WpSc: android.view.SurfaceControl? = null

    private fun pbT2WallpaperEnsure(self: Any, closingLeash: android.view.SurfaceControl?) {
        pbT2WpSc?.let { if (runCatching { it.isValid }.getOrDefault(false)) return }
        runCatching {
            val ctx = hostAppContext() ?: return
            val wm = runCatching { android.app.WallpaperManager.getInstance(ctx) }
                .getOrNull() ?: return
            val mGet = pbWallpaperGetBitmapMethod() ?: return
            val bmp = pbWallpaperBitmap(wm, mGet) ?: return
            if (pbLooksBlank(bmp)) return
            val hw = runCatching {
                val soft = if (bmp.config != android.graphics.Bitmap.Config.HARDWARE) {
                    runCatching { bmp.copy(android.graphics.Bitmap.Config.HARDWARE, false) }
                        .getOrNull() ?: bmp
                } else bmp
                soft.hardwareBuffer
            }.getOrNull() ?: return
            val (organizer, mAttach) = pbDtaAttachOf(self, "rootTaskDisplayAreaOrganizer")
                ?: return
            val dm = android.content.res.Resources.getSystem().displayMetrics
            val builder = android.view.SurfaceControl.Builder().setName("CSE-PB-T2-Wp")
            mAttach.invoke(organizer, pbDisplayIdOf(self), builder)
            val sc = builder.build()
            val tx = android.view.SurfaceControl.Transaction()
            tx.setBuffer(sc, hw)
            val mMatrix = pbTxSetMatrixMethod()
            mMatrix?.invoke(
                tx, sc,
                dm.widthPixels.toFloat() / maxOf(1, bmp.width), 0f, 0f,
                dm.heightPixels.toFloat() / maxOf(1, bmp.height)
            )
            // 绝对 Z=-2（K5 壁纸层同款）—— 低于一切任务 leash，
            // 不可能遮挡 entering 卡片；crop 全屏，只露在卡片四周。
            tx.setLayer(sc, -2)
            tx.setCrop(sc, android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels))
            pbTxShow?.invoke(tx, sc)
            tx.apply()
            pbT2WpSc?.let { old ->
                pbTxRemove?.let { m ->
                    val txOld = android.view.SurfaceControl.Transaction()
                    runCatching { m.invoke(txOld, old) }
                    runCatching { txOld.apply() }
                }
            }
            pbRegistryForget(pbT2WpSc)
            pbT2WpSc = sc
            pbRegistryAdd(sc)
            cseLog(
                Log.INFO, TAG,
                "event=pb_t2_wallpaper_create " +
                    "src=${bmp.width}x${bmp.height} disp=${pbDisplayIdOf(self)}"
            )
        }
    }

    /** 拆除 t2 壁纸垫底层（幂等；独立事务）。 */
    private fun pbT2WallpaperRemove() {
        val sc = pbT2WpSc ?: return
        pbT2WpSc = null
        pbTxRemove?.let { m ->
            runCatching {
                val tx = android.view.SurfaceControl.Transaction()
                if (runCatching { sc.isValid }.getOrDefault(false)) m.invoke(tx, sc)
                tx.apply()
            }
        }
        pbRegistryForget(sc)
    }

    /**
     * 销毁自建遮罩（**带淡出**）。
     *
     * 当遮罩当前 alpha 仍显著（> 0.02）时，**不直删**，而是跑一段
     * 短促的 alpha→0 自驱动画后再真正 remove —— 消除"所有模糊关闭时 scrim
     * 硬切"的观感。淡出只依赖遮罩自身，与模糊层是否存在完全无关。
     *
     * 直删（fade=null）保留给两类场景：
     *  ① 遮罩 alpha 已接近 0（渐隐自然走完，直删无视觉差）；
     *  ② leash 已失效（层已随父层销毁，动画无对象可写）。
     */
    private fun pbScrimRemove(reason: String) {
        // 新鲜度保护（与 pbBlurRemove 同款，含 cancel 类）：
        // 拦迟到的 finish / 被打断瞬间误判的 cancel —— 不杀新遮罩。
        if (reason.startsWith("finish") || reason.startsWith("cancel")) {
            val age = android.os.SystemClock.elapsedRealtime() - pbScrimCreateAt
            // WM 直接结束（同 pbBlurRemove）—— 遮罩同样必须立刻跟死。
            val wmJustCancelled = pbBlur.wmCancelled &&
                android.os.SystemClock.elapsedRealtime() - pbBlur.wmCancelledAt in 0..600L
            if (!wmJustCancelled && pbScrimCreateAt > 0 && age in 0..100L) {
                cseLog(
                    Log.INFO, TAG,
                    "event=pb_scrim_remove_skip_fresh reason=$reason age_ms=$age"
                )
                return
            }
        }
        val sc = pbScrimSc ?: return
        // 记录删除瞬间的 alpha（诊断"scrim 硬切"——若这里 alpha 仍高，
        // 说明删除发生在渐隐完成之前 = 直删 = 视觉硬切；正常路径应接近 0）。
        val alphaAtKill = runCatching { pbScrimLastAlpha }.getOrDefault(-1f)
        val leashOk = runCatching { pbScrimLeash?.isValid == true }.getOrDefault(false)
        val scOk = runCatching { sc.isValid }.getOrDefault(false)
        // alpha 仍显著且层仍可写 → 走淡出，不直删（消除硬切）。
        if (alphaAtKill > 0.02f && leashOk && scOk && pbStartScrimFade(sc, alphaAtKill, reason)) {
            return
        }
        pbScrimHardRemove(reason, alphaAtKill)
    }

    /** 真正移除遮罩层（独立事务 + apply），并清空全部记账。 */
    private fun pbScrimHardRemove(reason: String, alphaAtKill: Float) {
        // t2 壁纸垫底层随遮罩体系一并拆除（幂等）。
        pbT2WallpaperRemove()
        val sc = pbScrimSc ?: return
        pbScrimSc = null
        pbScrimNative = null
        pbScrimCreateAt = 0
        pbScrimLeash = null
        pbScrimLastAlpha = 0f
        pbScrimFadeAnim = null
        // remove 必须 apply 才送达 SF（否则自建遮罩的"销毁"是空操作
        // → 遮罩层在屏幕上不断累积，残留黑色/压暗块）。
        pbTxRemove?.let { m ->
            val tx = android.view.SurfaceControl.Transaction()
            runCatching { m.invoke(tx, sc) }
            runCatching { tx.apply() }
        }
        pbRegistryForget(sc)
        cseLog(
            Log.INFO, TAG,
            "event=pb_scrim_destroy reason=$reason alpha_at_kill=${"%.3f".format(alphaAtKill)}"
        )
    }

    /**
     * 启动遮罩淡出自驱动画（独立事务写层 alpha 至 0，结束即硬删）。
     *
     * **为什么必须先 reparent 到根**：自建遮罩是 entering leash 的**子层**
     * （见 pbScrimCreate），而 wm_cancel / finish 路径紧随其后就会 release
     * 该 leash —— 子层随父层一起被销毁，此时无论怎么改 alpha 都来不及显示。
     * 故淡出前用独立事务把它 reparent 到根（传 null 父层 = 顶层），脱离 leash
     * 生命周期；淡出结束由我们**显式 remove**（注册表 + 台账双保险），绝不
     * 留孤儿层。
     *
     * @return 是否成功接管（true = 调用方不得再直删）。
     */
    private fun pbStartScrimFade(
        sc: android.view.SurfaceControl,
        fromAlpha: Float,
        reason: String
    ): Boolean {
        // 若上一段淡出还在跑，先停（cancel 不删层，层仍由本次接管）。
        runCatching { pbScrimFadeAnim?.cancel() }
        pbScrimFadeAnim = null
        val start = fromAlpha.coerceIn(0f, 1f)
        if (start <= 0.02f) return false
        // 脱离 entering leash（否则 leash release 时层随父消失，淡出不可见）。
        // 同时把位置归到根坐标原点 (0,0) —— 遮罩 crop 恒为全屏 (0,0,W,H)，
        // 挂 entering leash 时随其偏移，reparent 后需显式归位，避免淡出期跳位。
        val detached = runCatching {
            pbTxReparent?.let { m ->
                val tx = android.view.SurfaceControl.Transaction()
                m.invoke(tx, sc, null)
                runCatching { tx.setPosition(sc, 0f, 0f) }
                // reparent 到根后层级归零，可能被任务层盖住 → 补一个
                // 绝对高层，保证淡出全程可见（修「遮罩莫名闪一下」）。
                runCatching { tx.setLayer(sc, PB_SCRIM_Z) }
                tx.apply()
                true
            } ?: false
        }.getOrDefault(false)
        return runCatching {
            val anim = android.animation.ValueAnimator.ofFloat(start, 0f)
            anim.duration = PB_SCRIM_FADE_MS
            anim.interpolator = android.view.animation.LinearInterpolator()
            anim.addUpdateListener { a ->
                runCatching {
                    val v = (a.animatedValue as? Float) ?: return@runCatching
                    // 层已被系统/其它路径销毁 → 停帧（结束回调会走硬删兜底）
                    if (!sc.isValid) { runCatching { a.cancel() }; return@runCatching }
                    android.view.SurfaceControl.Transaction()
                        .setAlpha(sc, v.coerceIn(0f, 1f))
                        .apply()
                    pbScrimLastAlpha = v.coerceIn(0f, 1f)
                }
            }
            anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    // 仅当引用仍指向本层时才硬删（新一轮已接管则不动）。
                    if (pbScrimSc === sc) {
                        pbScrimHardRemove("fade_end_$reason", pbScrimLastAlpha)
                    }
                    if (pbScrimFadeAnim === animation) pbScrimFadeAnim = null
                }
            })
            pbScrimFadeAnim = anim
            anim.start()
            cseLog(
                Log.INFO, TAG,
                "event=pb_scrim_fade_start reason=$reason from=${"%.3f".format(start)} " +
                    "dur=$PB_SCRIM_FADE_MS detached=$detached"
            )
            true
        }.getOrDefault(false)
    }

    /** 立即取消正在跑的遮罩淡出（新手势开始 / WM 强杀时调用）。 */
    private fun pbScrimFadeCancel() {
        runCatching { pbScrimFadeAnim?.cancel() }
        pbScrimFadeAnim = null
    }

    /**
     * 创建模糊层 —— 挂载姿势 = 原生 scrim 同款（本机唯一长期验证稳定）：
     * 1) organizer.attachToDisplayArea(0, builder) 挂 DisplayArea；
     * 2) setRelativeLayer(sc, closingLeash, offset) 锚 closing（同 parent
     *    保证 relative 生效）：offset=-1 模糊 closing 之下的内容（t2 上一级
     *    activity），offset=+1 模糊 closing 及其下（t3 前台应用卡片）；
     * 3) setCrop 设模糊区域（DTA/屏幕坐标系）；
     * 4) setBackgroundBlurRadius + show。
     * 层用 setColorLayer + 半透明（scrim 同款），与系统模糊用法一致。
     * 不用 entering leash 子层，
     * 不用 relative entering，
     * 不碰 closing 的 z。
     */
    private fun pbBlurCreate(
        attachTo: Pair<Any, java.lang.reflect.Method>,
        closingLeash: android.view.SurfaceControl,
        bounds: android.graphics.Rect?,
        radius: Int,
        t: android.view.SurfaceControl.Transaction,
        mode: Int,
        offset: Int,
        tag: String,
        displayId: Int = 0
    ): Boolean {
        // 防御：残留层先清掉（正常流程上个手势结束时已销毁，此处静默无日志）
        pbBlurRemove("recreate")
        // 注册表清场 —— 不在当前引用里的旧层全部强杀（创建即淘汰）
        pbRegistrySweep("blur_create")
        val mBlur = pbTxSetBlurRadius
        if (mBlur == null) {
            pbLogPerEpoch("blur_fail_$tag", "reason=no_blur_method")
            return false
        }
        val mRel = pbTxSetRelativeLayer
        if (mRel == null) {
            pbLogPerEpoch("blur_fail_$tag", "reason=no_relative_method")
            return false
        }
        val mShow = pbTxShow
        val (host, attach) = attachTo
        val ok = runCatching {
            // 教训：ColorLayer 默认是不透明纯黑（原生 scrim 建完立刻
            // setColor+setAlpha，模糊层没有）→ 整个背景被黑色盖死；
            // 而把 alpha 压到接近 0 会让 SF 判定层不可见、模糊失效。
            // 回退 实证可用的默认无内容层。
            val builder = android.view.SurfaceControl.Builder()
                .setName("CSE-PB-Blur")
            // displayId 取自 C17 原生同源值，不写死 0
            attach.invoke(host, displayId, builder)
            val sc = builder.build()
            if (bounds != null) t.setCrop(sc, bounds)
            mBlur.invoke(t, sc, radius)
            // 原生 scrim 同款 relative 锚定；offset 决定模糊对象（见方法注释）
            mRel.invoke(t, sc, closingLeash, offset)
            mShow?.invoke(t, sc)
            t.apply()
            pbBlur.sc = sc
            pbBlur.mode = mode
            pbBlur.current = radius.coerceAtLeast(0)
            pbBlur.cancelStart = 0
            pbBlur.epoch++               // 层组重建 → 代数推进
            pbBlurArmWatchdog()          // 泄漏兜底
            pbRegistryAdd(sc)            // 在册，供下次创建前淘汰
            pbBlur.lastCreateAt = android.os.SystemClock.elapsedRealtime()   // 新鲜度基准
            pbBlur.freshSkipCount = 0
            pbBlur.setupLeash = closingLeash   // 记录本轮 leash（幂等门判据②）
            true
        }.getOrDefault(false)
        if (ok) {
            // 每次手势都打，方便对账每次模糊层的建立
            cseLog(
                Log.INFO, TAG,
                "event=pb_blur_create tag=$tag radius=$radius relative=closing$offset crop=${bounds != null} setting=${pbBlurSetting()}"
            )
        } else {
            pbLogPerEpoch("blur_fail_$tag", "reason=create_exception")
        }
        return ok
    }

    /**
     * 建 t3 背景模糊层 = **DTA + setRelativeLayer(K5 壁纸层, +1)**。
     *
     * 实测：卡片糊了，卡片四周露出的壁纸没糊 —— 卡片子层被 crop 锁在
     * 卡片区域内，够不着外面的背景 → 需要第二层。
     * 踩坑：第二层建成「原生色块（back-animation-background）的子层」，
     * 日志显示层建成功了却毫无效果。根因 = **父层 alpha 会继承给子层**：
     * K5 为了让纯壁纸透出来把色块 alpha 压到 0（用户色块不透明度=0，
     * 日志 wallpaper_bg_hit alpha=0），子层跟着 alpha=0 直接隐形。
     * → 挂 DTA 并 relative 到**我们自己的 K5
     *   壁纸层（CSE-PB-Background，z=-2）+1**：
     *  - 同 parent（两层都由 attachToDisplayArea 挂 DTA）→ relative 有效；
     *  - 位置恰在壁纸之上、色块与所有任务 leash 之下 → 只糊壁纸，entering
     *    （左侧浮现的上一个应用）与卡片绝不被它糊到；
     *  - 不受色块 alpha 影响（不是色块的子层）；
     *  - 壁纸层缺失（K5 关闭）时放弃：此时背景是纯色块，糊了也看不出来。
     * 挂载时机：拖拽首帧（hook c）—— K5 在 ensureBackground 里才建壁纸层，
     * 且取图耗时（日志：create 早于 wallpaper_bg_hit 约 50ms），建早了会
     * 拿不到壁纸层。半径：创建即 0，随拖拽逐帧与卡片层同步抬升/衰减。
     */
    private fun pbBlurCreateBg(
        attachTo: Pair<Any, java.lang.reflect.Method>,
        anchor: android.view.SurfaceControl,
        screenCrop: android.graphics.Rect,
        tag: String,
        displayId: Int = 0
    ): Boolean {
        val mBlur = pbTxSetBlurRadius
        val mRel = pbTxSetRelativeLayer
        if (mBlur == null || mRel == null) {
            pbLogPerEpoch("blur_fail_$tag", "reason=no_blur_or_relative_method")
            return false
        }
        val ok = runCatching {
            val builder = android.view.SurfaceControl.Builder()
                .setName("CSE-PB-Blur-T3-Bg")
            val (host, attach) = attachTo
            // displayId 取自 C17 原生同源值，不写死 0
            attach.invoke(host, displayId, builder)
            val fin = runCatching { builder.build() }.getOrNull()
                ?: return@runCatching false
            val tx = android.view.SurfaceControl.Transaction()
            tx.setCrop(fin, screenCrop)
            mBlur.invoke(tx, fin, 0)            // 初始 0，拖拽逐帧抬升
            mRel.invoke(tx, fin, anchor, 1)     // 紧贴壁纸层之上（同 parent）
            pbTxShow?.invoke(tx, fin)
            tx.apply()
            // 即将覆盖引用 → 旧背景层出册并拆除（覆盖即淘汰，上限=1 层）
            // remove 必须 apply 才送达 SF。
            pbBlur.scBg?.let { old ->
                pbTxRemove?.let { m ->
                    val txOld = android.view.SurfaceControl.Transaction()
                    runCatching { m.invoke(txOld, old) }
                    runCatching { txOld.apply() }
                }
            }
            pbRegistryForget(pbBlur.scBg)
            pbBlur.scBg = fin
            pbRegistryAdd(fin)
            true
        }.getOrDefault(false)
        if (ok) {
            cseLog(
                Log.INFO, TAG,
                "event=pb_blur_create tag=$tag parent=dta relative=wallpaper+1 " +
                    "crop=$screenCrop setting=${pbBlurSetting()}"
            )
        } else {
            pbLogPerEpoch("blur_fail_$tag", "reason=create_bg_exception")
        }
        return ok
    }

    /**
     * 拖拽首帧补齐背景模糊层。锚点 = K5 壁纸层（我们自建、alpha 恒 1）。
     * 找不到壁纸层就跳过（纯色块背景糊了也看不出来，不值得冒险抬层）。
     */
    private fun pbBlurEnsureBg(self: Any) {
        if (!pbLayerBlurOn()) return   // 门控关闭时绝不建背景模糊层
        if (pbBlur.scBg != null) return
        if (pbBlur.mode != 2) return
        if (pbBlurSetting() <= 0) return
        val anchor = synchronized(pbWallpaperLayers) {
            pbWallpaperLayers.values.firstOrNull { it.surface.isValid }?.surface
        }
        if (anchor == null) {
            pbLogPerEpoch("blur_skip_blur_t3_bg", "reason=no_wallpaper_layer")
            return
        }
        val attach = pbDtaAttachOf(self, "mBackground") ?: run {
            pbLogPerEpoch("blur_skip_blur_t3_bg", "reason=no_dta_organizer")
            return
        }
        val target = pbFieldOf(self, "mClosingTarget")?.get(self)
        val crop = target?.let { pbTargetBounds(it) }
            ?.takeIf { !it.isEmpty }
            ?: android.graphics.Rect(
                0, 0,
                android.content.res.Resources.getSystem().displayMetrics.widthPixels,
                android.content.res.Resources.getSystem().displayMetrics.heightPixels
            )
        pbBlurCreateBg(
            attach, anchor, android.graphics.Rect(crop), "blur_t3_bg",
            pbDisplayIdOf(self, "mClosingTarget")
        )
    }

    /** 取目标 RemoteAnimationTarget 的窗口 bounds（模糊层 crop 用）。 */
    private fun pbTargetBounds(target: Any): android.graphics.Rect? {
        return runCatching {
            val wc = pbFieldOf(target, "windowConfiguration")?.get(target)
                ?: return@runCatching null
            wc.javaClass.getMethod("getBounds").invoke(wc) as? android.graphics.Rect
        }.getOrNull()
    }

    /**
     * 在动画宿主上定位 DTA 的 attachToDisplayArea(int, Builder)。
     * t2 宿主字段 rootTaskDisplayAreaOrganizer 直接就是 organizer；
     * t3 宿主字段 mBackground 需经 getTDAOrganizer() 转一层 —— 用鸭子
     * 类型逐层探测，两代宿主通吃（不引用编译期不可见的 shell 类）。
     */
    private fun pbDtaAttachOf(self: Any, fieldName: String): Pair<Any, java.lang.reflect.Method>? {
        var cur: Any? = pbFieldOf(self, fieldName)?.get(self) ?: return null
        var hops = 0
        while (cur != null && hops < 2) {
            val m = cur.javaClass.methods.firstOrNull {
                it.name == "attachToDisplayArea" && it.parameterTypes.size == 2 &&
                    it.parameterTypes[1] == android.view.SurfaceControl.Builder::class.java
            }
            if (m != null) return cur to m
            cur = runCatching {
                cur.javaClass.getMethod("getTDAOrganizer").invoke(cur)
            }.getOrNull()
            hops++
        }
        return null
    }

    /**
     * 取动画宿主所在显示器的 displayId（用于 `attachToDisplayArea(displayId, builder)`）。
     *
     * 【C17 修复】：C16 原生 `ensureScrimLayer` 把 displayId **硬编码为 0**
     * （`const/4 v2, #int 0`）；C17 从 `closingTarget.taskInfo.getDisplayId()`
     * 现取。若我们仍写死 0，在 displayId != 0 的显示设备/虚拟屏上，
     * `attachToDisplayArea(0, builder)` 会**静默挂错 DisplayArea**（层建出来
     * 但不在可见显示上），表现为「模糊层建好了却完全看不见」。
     *
     * 取法与原生 C17 同源：`closingTarget.taskInfo.displayId`；取不到时回退
     * `closingTarget.displayId`，再回退 0（C16 行为，兼容旧设备）。
     */
    private fun pbDisplayIdOf(self: Any, closingField: String = "closingTarget"): Int {
        val target = runCatching { pbFieldOf(self, closingField)?.get(self) }.getOrNull()
            ?: return 0
        // ① taskInfo.displayId
        runCatching {
            val ti = pbFieldOf(target, "taskInfo")?.get(target)
            val id = ti?.javaClass?.getMethod("getDisplayId")?.invoke(ti) as? Int
            if (id != null && id >= 0) return id
        }
        // ② RemoteAnimationTarget.displayId（字段）
        runCatching {
            val id = pbFieldOf(target, "displayId")?.get(target) as? Int
            if (id != null && id >= 0) return id
        }
        return 0
    }

    /**
     * 从动画宿主取 closingTarget/leash/DTA/transaction 建模糊层
     * （幂等：同 mode 已建则跳过）。模糊层与原生 scrim 同挂 DTA、同锚
     * closing leash（offset 决定模糊对象）：
     * t2 offset=-2 模糊上一级 activity 及其下的色块/壁纸 —— 比 scrim 的
     *   closing-1 再低一级，scrim 保持在模糊层之上（/实测：scrim
     *   落在 blur behind 范围内会被吞掉，拖拽期不显示、收尾才回来）；
     * t3 offset=+1 模糊前台应用卡片及其下的色块/壁纸；
     *   t3 走 childOfClosing=true 的子层方案（见 pbBlurCreateOnLeash
     *   注释）：层级由父子关系保证，crop 用卡片局部坐标、自动跟手。此时模糊
     *   层在卡片之上，原生 scrim（closing-1）在卡片之下 → scrim 不再被吞，
     *   无需再做任何 scrim 抬层。
     */
    private fun pbBlurSetup(
        self: Any,
        closingField: String,
        organizerField: String,
        txField: String,
        scrimField: String,
        mode: Int,
        startRadius: Int,
        offset: Int,
        tag: String,
        childOfClosing: Boolean = false
    ): Boolean {
        if (pbBlurSetting() <= 0) {
            pbLogPerEpoch("blur_skip_$tag", "reason=setting_0")
            return false
        }
        // 幂等门自愈（双重判据）：
        //  ① SC 已失效（leash 被 release）→ 上轮是删/建同 tick 交错留下的
        //     半死状态，必须重建，否则幂等门把残废引用永久锁死 —— 日志
        //     11:40:13 之后 600ms+ 再无任何 create，正是这个锁死的后果。
        //  ② 本轮 leash 与建层时记录的 leash 不同 → 系统已开新一轮动画，
        //     旧层是上一轮的（可能同 tick 建、随后被 release），必须重建。
        // 判据 ② 是 的关键：旧 leash 在被打断瞬间 isValid 仍可能为
        // true，单靠 ① 漏判（日志 .472 建层挂的是新一轮 leash，而引用
        // 里是上一轮的）。
        val setupLeashNow = runCatching {
            val tgt = pbFieldOf(self, closingField)?.get(self) ?: return@runCatching null
            pbFieldOf(tgt, "leash")?.get(tgt) as? android.view.SurfaceControl
        }.getOrNull()
        if (pbBlur.sc != null && pbBlur.mode == mode) {
            val scAlive = pbBlur.sc?.isValid == true
            val leashSame = pbBlur.setupLeash != null && pbBlur.setupLeash === setupLeashNow
            if (scAlive && leashSame) return false
            cseLog(
                Log.INFO, TAG,
                "event=pb_blur_setup_selfheal tag=$tag " +
                    "reason=${if (!scAlive) "stale_sc_invalid" else "leash_changed"}"
            )
            pbBlurRemove("setup_selfheal")
        }
        val closingTarget = pbFieldOf(self, closingField)?.get(self)
        if (closingTarget == null) {
            pbLogPerEpoch("blur_skip_$tag", "reason=no_closing_target")
            return false
        }
        val closingLeash = pbFieldOf(closingTarget, "leash")?.get(closingTarget)
            as? android.view.SurfaceControl
        if (closingLeash == null) {
            pbLogPerEpoch("blur_skip_$tag", "reason=missing_leash")
            return false
        }
        if (childOfClosing) {
            // 卡片局部坐标 bounds：优先 Ext.mStartTaskRect（卡片每帧
            // setCrop 用的就是它，(0,0,W,H)），拿不到就用窗口 bounds 的尺寸。
            val ext = pbFieldOf(self, "mBackAnimationExt")?.get(self)
            val extRect = ext?.let { pbFieldOf(it, "mStartTaskRect")?.get(it) }
                as? android.graphics.Rect
            val winRect = pbTargetBounds(closingTarget)
            val localCrop = if (extRect != null && !extRect.isEmpty) {
                android.graphics.Rect(extRect)
            } else if (winRect != null && !winRect.isEmpty) {
                android.graphics.Rect(0, 0, winRect.width(), winRect.height())
            } else {
                android.graphics.Rect()
            }
            if (localCrop.isEmpty) {
                pbLogPerEpoch("blur_skip_$tag", "reason=empty_local_crop")
                return false
            }
            val corner = ext?.let { pbFieldOf(it, "mCornerRadius")?.get(it) as? Float } ?: 0f
            return pbBlurCreateOnLeash(
                pbDtaAttachOf(self, organizerField), closingLeash,
                localCrop, startRadius, corner, tag,
                pbDisplayIdOf(self, closingField)
            )
        }
        val t = pbFieldOf(self, txField)?.get(self)
            as? android.view.SurfaceControl.Transaction
        if (t == null) {
            pbLogPerEpoch("blur_skip_$tag", "reason=missing_tx")
            return false
        }
        val attach = pbDtaAttachOf(self, organizerField)
        if (attach == null) {
            pbLogPerEpoch("blur_skip_$tag", "reason=no_dta_organizer")
            return false
        }
        // 模糊区域 = closing 目标窗口 bounds（全屏任务≈屏幕 rect，DTA 坐标系）
        val created = pbBlurCreate(
            attach, closingLeash, pbTargetBounds(closingTarget), startRadius, t, mode, offset, tag,
            pbDisplayIdOf(self, closingField)
        )
        if (created && scrimField.isNotEmpty()) {
            // 把原生 scrim 提到模糊层之上（t3）：blur 在 closing+1，原生
            // scrim（closing-1）落在 blur behind 内会被吞 → relative 到 blur+1
            val scrim = pbFieldOf(self, scrimField)?.get(self)
                as? android.view.SurfaceControl
            val blurSc = pbBlur.sc
            val mRel = pbTxSetRelativeLayer
            if (scrim != null && blurSc != null && mRel != null) {
                runCatching {
                    mRel.invoke(t, scrim, blurSc, 1)
                    t.apply()
                }
            }
        }
        return created
    }

    private fun installPbBlurHooks(cl: ClassLoader) {
        val t2Cls = cl.loadClass(CLS_CROSS_BACK_ANIM)
        val t3Cls = cl.loadClass(CLS_CROSS_TASK_BACK_ANIM)
        val extCls = cl.loadClass(CLS_CROSS_BACK_ANIM_EXT)

        // (a) type=2 创建：CrossActivityBackAnimation#ensureScrimLayer 之后，
        //     原生 scrim（closing-1）已建好；模糊层同挂 DTA、锚 closing -2
        //     （scrim 之下一级）：模糊上一级 activity 及其下的色块/壁纸，
        //     scrim 与前台卡片都在模糊层之上（清晰、正常显示），半径恒定。
        val t2Scrim = t2Cls.declaredMethods.firstOrNull {
            it.name == "ensureScrimLayer" && it.parameterTypes.isEmpty()
        } ?: throw NoSuchMethodException("$CLS_CROSS_BACK_ANIM#ensureScrimLayer")
        t2Scrim.isAccessible = true
        hook(t2Scrim)
            .setId("pb_blur_t2_create")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                // 【C17 半径调不动 ①】：模糊链路必须自己拉配置。
                //
                // 这里不能只靠 `pbActive()` 顺带刷新，而 pb_blur_* 系列 hook 的
                // 调用频率低（每次手势才几次），叠加 refreshConfigSilently 的
                // 80ms 节流 → 用户改完滑块的**当前这一轮手势**极可能仍读到旧
                // 半径（表现为「半径很大且怎么调都不变」）。这里进门先强制
                // 刷新一次（logResult=true 绕过节流），保证每轮动画都用最新值。
                refreshConfigSilently(logResult = true)
                if (!pbActive()) return@intercept chain.proceed()
                // 回落中重拉 —— 新动画必经 ensureScrimLayer，先解除
                // 迟到的 finish（实测 onBackStarted 在此场景根本不调）。
                runCatching {
                    val self0 = chain.thisObject
                    pbCancelReuseGuard(self0?.let { pbFieldOf(it, "backAnimationExt")?.get(it) })
                }
                chain.proceed()
                runCatching {
                    val self = chain.thisObject ?: return@runCatching
                    val setupOk = pbBlurSetup(
                        self, "closingTarget", "rootTaskDisplayAreaOrganizer",
                        "transaction", "", 1, pbBlurSettingPx(), -2, "blur_t2"
                    )
                    // 分层模糊：前台 activity 之上再来一层（必须在 pbBlurSetup
                    // 之后 —— 它内部可能 recreate 掉旧的层组）。
                    val layerOk = pbLayerBlurCreate(self, displayId = pbDisplayIdOf(self))
                    // 【C17 诊断】建层结果落日志：模糊不出现时一眼看出
                    // 是主层失败、分层失败、还是都成功（后者则问题在逐帧帧驱动）。
                    // 补 tot= / R= —— 区分「开关没开」与「开关开了但半径 0」
                    // 这两类曾使用户困惑的场景（后者是 交互陷阱的根因）。
                    // 补 disp= / 反射可用性 —— C17 上 attachToDisplayArea 的
                    // displayId 由 closingTarget.taskInfo 现取，写死 0 会静默挂错
                    // DisplayArea（层建了但看不见）。
                    if (pbHitLogged.add("t2_create_diag#${pbBlur.epoch}")) {
                        cseLog(
                            Log.INFO, TAG,
                            "event=pb_blur_t2_create sdk=${android.os.Build.VERSION.SDK_INT} " +
                                "setup=$setupOk layer=$layerOk " +
                                "on=${pbLayerBlurOn()} tot=${PB_BG_BLUR_ENABLED} " +
                                "R=${PB_BG_BLUR} r=${pbBlurSettingPx()} " +
                                "scFront=${pbBlur.scFront != null} " +
                                "disp=${pbDisplayIdOf(self)} " +
                                "blurApi=${pbTxSetBlurRadius != null} " +
                                "relApi=${pbTxSetRelativeLayer != null}"
                        )
                    }
                    // 自建遮罩（挂 TDA + relative closing+1 全屏，压暗一切）。
                    // 建层时原生那层已在 pbScrimCreate 内部压 0，这里不再重复。
                    // 整体受「接管预返回背景」门控 —— 该项已整体移除，
                    // 门控恒为「关」，永远走 else 清理上一轮残留（不放行自建遮罩/壁纸）。
                    if (false) {
                        pbScrimCreate(self, "scrim_t2")
                        // 壁纸垫底层（不透明度 <100% 时透出壁纸的关键）
                        runCatching {
                            val ct = pbFieldOf(self, "closingTarget")?.get(self)
                            val cl = ct?.let { pbFieldOf(it, "leash")?.get(it) }
                                as? android.view.SurfaceControl
                            pbT2WallpaperEnsure(self, cl)
                        }
                    } else {
                        // 关门控时清掉可能残留的上一轮自建遮罩（开关热切换）。
                        if (pbScrimSc != null) pbScrimRemove("bg_takeover_off")
                        pbT2WallpaperRemove()
                    }
                }
                null
            }

        // (b) type=3 创建：CrossTaskBackAnimation#ensureScrimLayer（public）之后，
        //     用 **前台卡片 leash 的子层**（childOfClosing=true）：模糊层
        //     在卡片窗口之上，crop = 卡片局部 bounds，自动跟随卡片位移。
        //     实测 的「糊反了」源于 DTA + relative(closing,+1) 沉底，子层
        //     方案把层级交给父子关系，不依赖 relative 锚点。
        //     初始半径 0（拖拽逐帧抬升，上限 R/2）。
        val t3Scrim = t3Cls.declaredMethods.firstOrNull {
            it.name == "ensureScrimLayer" && it.parameterTypes.isEmpty()
        } ?: throw NoSuchMethodException("$CLS_CROSS_TASK_BACK_ANIM#ensureScrimLayer")
        t3Scrim.isAccessible = true
        hook(t3Scrim)
            .setId("pb_blur_t3_create")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                // 同 (a) —— 强制刷新，避免读到上一轮手势的旧半径。
                refreshConfigSilently(logResult = true)
                if (!pbActive()) return@intercept chain.proceed()
                // 回落中重拉 —— 同 (a)，新动画必经 ensureScrimLayer。
                runCatching {
                    val self0 = chain.thisObject
                    pbCancelReuseGuard(self0?.let { pbFieldOf(it, "mBackAnimationExt")?.get(it) })
                }
                chain.proceed()
                runCatching {
                    val self = chain.thisObject ?: return@runCatching
                    pbBlurSetup(
                        self, "mClosingTarget", "mBackground",
                        "mTransaction", "", 2, 0, 1, "blur_t3", childOfClosing = true
                    )
                    // t3 分层模糊 —— 糊没被主模糊覆盖的 entering task。
                    // 与 t2 分层模糊共用 pb_layer_blur 开关；半径判定学 t2 背景
                    // 模糊：创建即满值（拖拽期恒定，与主模糊的 R/2 跟手不同），
                    // crop 优先取宿主 mEnteringCurrentRect（entering 在移动）。
                    // DTA organizer 字段给 t3 的 mBackground（写死 t2 的
                    // rootTaskDisplayAreaOrganizer 会让这里静默失败）。
                    // 创建时机后移（lazy）—— ensureScrimLayer 时刻
                    // mEnteringCurrentRect 还没被宿主写入（空 RectF，首次赋值
                    // 在拖拽帧 updateGestureBackProgress 335 行），此处建层 base
                    // 只能兜底全屏，快速滑动（无拖拽帧）时整屏糊。改到 (c) 首个
                    // 有效矩形帧创建，fast flick 由 (f) 收尾兜底。
                    // 层级 anchor（mBackground.mBackgroundSurface，垫卡片下）。
                }
                null
            }

        // (c) type=3 拖拽：updateGestureBackProgress(f, BackEvent) 每帧，
        //     半径 = (R/2)*f（f=插值进度 0→1，拉到限定距离恰为 R/2）。
        //     模糊区域不逐帧维护 —— 模糊层是卡片 leash 的子层，
        //     卡片每帧的 setCrop/setPosition 变换由父层带给子层，模糊区域
        //     自动跟着手指走。
        //     这里只保留一条节流诊断日志，用来核对卡片实际屏幕矩形。
        val t3Drag = t3Cls.declaredMethods.firstOrNull {
            it.name == "updateGestureBackProgress" && it.parameterTypes.size == 2
        } ?: throw NoSuchMethodException("$CLS_CROSS_TASK_BACK_ANIM#updateGestureBackProgress")
        t3Drag.isAccessible = true
        hook(t3Drag)
            .setId("pb_blur_t3_drag")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                // 逐帧路径走默认节流刷新（80ms），兼顾实时性与开销。
                refreshConfigSilently()
                if (!pbActive()) return@intercept chain.proceed()
                chain.proceed()
                runCatching {
                    if (pbBlur.mode != 2) return@runCatching
                    val r = pbBlurSettingPx()
                    if (r <= 0) return@runCatching
                    val f = (chain.args.getOrNull(0) as? Float)?.toFloat() ?: return@runCatching
                    // 首帧补齐背景模糊层（贴 K5 壁纸层之上，糊壁纸）
                    // —— 必须等 K5 建完壁纸层（取图有耗时），故放在拖拽帧里建
                    val self = chain.thisObject
                    if (self != null) pbBlurEnsureBg(self)
                    // 抬升段 sqrt 缓动（由快到慢）；收尾归零仍线性。
                    pbBlurApply(((r / 2f) * pbBlurRampEase(f)).toInt())
                    // t3 分层模糊**完全对齐 t2 形态**（用户要求「学 t2 分层的
                    // 样子做」）。
                    //
                    // -用的是 entering 的**局部矩形**（mEnteringCurrentRect）
                    // 做 crop → 只把 entering 抠出来单独糊，观感上"卡片清晰、四周
                    // 一圈糊"。
                    // 用户要求：「'16' 应放进主模糊里一起糊，而不是单独拎出来」。
                    //
                    // t2 分层 = pbLayerBlurCreate(self)（targetField 默认 closingTarget、
                    // **不传 currentRectField** → crop 取该窗口 bounds=全屏）+
                    // 拖拽/收尾帧 pbLayerBlurApply(r) 只改半径、**crop 全程固定全屏**。
                    // 全屏 crop 意味着模糊采样覆盖整屏 → 压在下层的后台 task
                    // （'16'）一并被糊，正是用户要的效果。
                    //
                    // 故 t3 这里照抄：targetField=mClosingTarget、currentRectField=null、
                    // crop 不随帧变动（用 pbLayerBlurApply 而非 pbLayerBlurFrame(cc,...)），
                    // 半径曲线 (R/2)*f 跟手（与 t2 分层一致）。
                    if (pbLayerBlurOn() && self != null) {
                        val layerR = ((r / 2f) * pbBlurRampEase(f)).toInt()
                        if (pbBlur.scFront == null) {
                            pbLayerBlurCreate(
                                self, "mClosingTarget", null,
                                layerR, "blur_t3", "mBackground",
                                displayId = pbDisplayIdOf(self, "mClosingTarget")
                            )
                        } else {
                            pbLayerBlurApply(layerR)
                        }
                    }
                    // 诊断（节流）：卡片当前屏幕矩形 + 进度，用于对账「糊的是不是卡片」。
                    // 宿主 CrossTaskBackAnimation 的正确字段是 mClosingCurrentRect
                    //（ext 的 mCurrentClosingRect 恒为空，不可读 → 诊断始终
                    // 打 card=[0,0,0,0]，是 "t3 分层假活"误判的根源）。
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - pbBlur.diagAt > 1500) {
                        pbBlur.diagAt = now
                        val rectF = self?.let { pbFieldOf(it, "mClosingCurrentRect")?.get(it) }
                            as? android.graphics.RectF
                        cseLog(
                            Log.INFO, TAG,
                            "event=pb_blur_t3_card f=${"%.2f".format(f)} " +
                                "card=${rectF?.let { "[${it.left.toInt()},${it.top.toInt()},${it.right.toInt()},${it.bottom.toInt()}]" } ?: "n/a"}"
                        )
                    }
                }
                null
            }

        // (d)(e) type=2 收尾：onPostCommitProgress(f)（f = getAnimatedFraction()，
        //     收尾时间进度 0→1，450ms），半径 = R*(1-f) → 0；f>=1 销毁。
        //     默认实现在 Default 子类，自定义实现在 Custom 子类（不存在时静默跳过）。
        val commitTargets = listOf(
            CLS_DEFAULT_CROSS_ACTIVITY_BACK_ANIM to "pb_blur_t2_commit",
            "com.android.wm.shell.back.CustomCrossActivityBackAnimation" to "pb_blur_t2_commit"
        )
        commitTargets.forEach { (clsName, hookId) ->
            val commitCls = runCatching { cl.loadClass(clsName) }.getOrNull()
                ?: return@forEach
            val commitM = commitCls.declaredMethods.firstOrNull {
                it.name == "onPostCommitProgress" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Float::class.java
            } ?: return@forEach
            commitM.isAccessible = true
            hook(commitM)
                .setId(hookId)
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!pbActive()) return@intercept chain.proceed()
                    chain.proceed()
                    runCatching {
                        if (pbBlur.mode != 1) return@runCatching
                        val r = pbBlurSettingPx()
                        if (r <= 0) return@runCatching
                        // f = getAnimatedFraction()：收尾时间进度 0→1 递增
                        // （原生 503 行 animatedFraction>0.8f 为末段佐证）
                        val f = (chain.args.getOrNull(0) as? Float)?.toFloat() ?: return@runCatching
                        if (f >= 1f) {
                            pbBlurRemove("post_commit_end")
                        } else {
                            pbBlurApply((r * (1f - f.coerceIn(0f, 1f))).toInt())
                            // 分层模糊同步归零（原生收尾路径）
                            if (pbLayerBlurOn() && pbBlur.scFront != null) {
                                pbLayerBlurApply(((r / 2f) * (1f - f.coerceIn(0f, 1f))).toInt())
                            }
                        }
                    }
                    null
                }
        }

        // (f) type=3 收尾：onGestureCommitted() 之后自治动画（500ms EMPHASIZED）。
        //     半径从拖拽终值 R/2 线性收至 0，结束即销毁——满足「结束时必须为 0」
        //     且模糊渐消无跳变（原方案 R/2→R 会在结束时从满值瞬间消失）。
        val t3Commit = t3Cls.declaredMethods.firstOrNull {
            it.name == "onGestureCommitted" && it.parameterTypes.isEmpty()
        } ?: throw NoSuchMethodException("$CLS_CROSS_TASK_BACK_ANIM#onGestureCommitted")
        t3Commit.isAccessible = true
        hook(t3Commit)
            .setId("pb_blur_t3_commit")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                // 收尾动画同样按最新半径定 rMax，先刷新一次。
                refreshConfigSilently(logResult = true)
                if (!pbActive()) return@intercept chain.proceed()
                chain.proceed()
                runCatching {
                    if (pbBlur.mode != 2) return@runCatching
                    val r = pbBlurSettingPx()
                    if (r <= 0) return@runCatching
                    val self = chain.thisObject
                    val rMax = r.toFloat()
                    val myEpoch = pbBlur.epoch   // 销毁判据（见 onAnimationEnd）
                    pbBlur.animator?.cancel()
                    val anim = android.animation.ValueAnimator.ofFloat(1f, 0f)
                    anim.duration = 500L
                    anim.interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
                    anim.addUpdateListener { a ->
                        runCatching {
                            val frac = a.animatedValue as? Float ?: return@runCatching
                            pbBlurApply(((rMax / 2f) * frac.coerceIn(0f, 1f)).toInt())
                            // t3 分层模糊随收尾线性归零 —— 与 t2 分层完全
                            // 同款（crop 固定全屏、只改半径）。fast flick（无拖拽帧）
                            // 时 (c) 没机会建层，这里兜底创建。
                            if (pbLayerBlurOn() && self != null) {
                                if (pbBlur.scFront == null) {
                                    pbLayerBlurCreate(
                                        self, "mClosingTarget", null,
                                        (rMax / 2f).toInt(), "blur_t3", "mBackground",
                                        displayId = pbDisplayIdOf(self, "mClosingTarget")
                                    )
                                } else {
                                    pbLayerBlurApply(
                                        ((rMax / 2f) * frac.coerceIn(0f, 1f)).toInt()
                                    )
                                }
                            }
                        }
                    }
                    anim.addListener(object : android.animation.Animator.AnimatorListener {
                        override fun onAnimationStart(animation: android.animation.Animator) {}
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            // epoch 匹配才删（防误删新一轮的层）
                            if (pbBlur.epoch == myEpoch) pbBlurRemove("post_commit_end")
                            // t3 的「遮罩→壁纸层」耦合补齐。
                            // t2 的壁纸垫底层（pbT2WpSc）挂在自建遮罩上，
                            // pbScrimHardRemove 会一并拆掉，于是继承遮罩的十来个
                            // 销毁触发点；t3 没有遮罩，壁纸层只认 removeBackground，
                            // 触发点少一大截 —— 这就是「跨 task 容易留孤儿层」的
                            // 结构性原因。这里把模糊收尾（500ms 播放间隔的自然
                            // 终点）也变成壁纸层的销毁点。
                            // 同 t3_commit_interval —— 这里只收壁纸层，
                            // 本轮色块仍可能被 WM 窗口切换事务引用，交给原生
                            // removeBackground 收；force=false 只拆旧批次/超龄孤儿。
                            if (pbBlur.epoch == myEpoch) {
                                pbWallpaperSweep("t3_post_commit_end", forceNativeBlocks = false)
                            }
                        }
                        override fun onAnimationCancel(animation: android.animation.Animator) {}
                        override fun onAnimationRepeat(animation: android.animation.Animator) {}
                    })
                    pbBlur.animator = anim
                    anim.start()
                }
                null
            }

        // (g) 回落动画（type=2/3 共用）：CrossBackAnimationExt 的 cancel scrim
        //     每帧回调。首帧快照起始半径，之后按窗口回退比例衰减 → 0；
        //     ratio=0（窗口已回到起点）销毁。
        val extCancelScrim = extCls.declaredMethods.firstOrNull {
            it.name == "applyTransformForOpeningTargetCancelScrim" && it.parameterTypes.size == 1
        } ?: throw NoSuchMethodException("$CLS_CROSS_BACK_ANIM_EXT#applyTransformForOpeningTargetCancelScrim")
        extCancelScrim.isAccessible = true
        hook(extCancelScrim)
            .setId("pb_blur_cancel")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                if (!pbActive()) return@intercept chain.proceed()
                chain.proceed()
                runCatching {
                    val self = chain.thisObject ?: return@runCatching
                    if (pbBlur.sc == null || pbBlur.mode == 0) return@runCatching
                    if (pbBlurSetting() <= 0) return@runCatching
                    // 回落路径一律**不删层**（只归零半径）—— 见 t2 回落
                    // EndListener 处的完整说明：回落结束 ≠ 动画结束，系统 finish
                    // / post_commit_end 才是终点；在此删层会让 ensureScrimLayer
                    // 误判"无层"而重建，随后真 finish 被新鲜度保护拦下 → 残留。
                    if (pbBlur.cancelStart <= 0) {
                        pbBlur.cancelStart = pbBlur.current
                        if (pbBlur.cancelStart <= 0) {
                            pbBlurApply0()
                            if (pbLayerBlurOn()) pbLayerBlurApply(0)
                            return@runCatching
                        }
                    }
                    val curX = (pbFieldOf(self, "mTempPoint")?.get(self)
                        as? android.graphics.PointF)?.x ?: return@runCatching
                    val startX = pbFieldOf(self, "mFlingCancelAnimClosingStartPos")
                        ?.getFloat(self) ?: 0f
                    val ratio = if (startX > 0f) (curX / startX).coerceIn(0f, 1f) else 1f
                    if (ratio <= 0f) {
                        // 归零不删层（同上述理由）
                        pbBlurApply0()
                        if (pbLayerBlurOn()) pbLayerBlurApply(0)
                    } else {
                        pbBlurApply((pbBlur.cancelStart * ratio).toInt())
                        // 分层模糊同步衰减（Ext cancel 路径）
                        if (pbLayerBlurOn() && pbBlur.scFront != null) {
                            if (pbBlur.cancelStartFront <= 0) {
                                pbBlur.cancelStartFront = pbBlur.currentFront
                            }
                            pbLayerBlurApply((pbBlur.cancelStartFront * ratio).toInt())
                        }
                    }
                }
                null
            }

        // (g2) 原生移除 scrim 时同步销毁自建遮罩（CrossActivityBackAnimation
        //      #removeScrimLayer，无参 private final）。它是原生侧的生命周期
        //      终点，跟着走最干净。
        runCatching {
            val rm = t2Cls.declaredMethods.firstOrNull {
                it.name == "removeScrimLayer" && it.parameterTypes.isEmpty()
            } ?: throw NoSuchMethodException("$CLS_CROSS_BACK_ANIM#removeScrimLayer")
            rm.isAccessible = true
            hook(rm)
                .setId("pb_scrim_remove")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    chain.proceed()
                    runCatching { pbScrimRemove("native_remove") }
                    // removeScrimLayer 是系统本轮动画的收尾动作 —— 它一
                    // 执行，entering/closing 侧的呈现链就走完了。此时若我们的
                    // 主模糊/分层容器还挂在已被 release 的 leash 上（日志
                    // 11:40:13.490 的孤儿层 = 黑屏源），一并清掉。
                    // 注意用独立 reason，不受新鲜度保护拦截（这是收尾而非迟到）。
                    runCatching {
                        if (pbBlur.sc?.isValid != true &&
                            (pbBlur.scFront != null || pbBlur.scFrontHost != null)
                        ) {
                            pbBlurRemove("native_remove_orphan")
                        }
                    }
                    null
                }
        }.onFailure {
            cseLog(Log.WARN, TAG, "event=install_hook result=skip id=pb_scrim_remove err=${it.message}")
        }


        // (h0) —— **用户两次点明的关键入口**：`Runner.onAnimationCancelled()`。
        //
        // 反编译实证（/tmp/sysui-back/sources/.../CrossActivityBackAnimation.java:157）：
        //   final class Runner extends IRemoteAnimationRunner.Default {
        //       public void onAnimationCancelled() { CrossActivityBackAnimation.this.finishAnimation(); }
        //   }
        // CrossTaskBackAnimation.java:127 同款。**由 WM 直接调用**（调用源不在
        // 反编译范围），是"窗口被直接结束"的原始入口 —— 用户描述的场景：
        // 「我在返回上一级的同时，打开了另外一个 activity，那么该动画的模糊
        //   就没被销毁，但是动画正常结束了」。
        //
        // 为什么所有守卫都漏掉它：
        //   * 的 pb_base_finish_cleanup 用 `baseCls.declaredMethods` 取
        //     finishAnimation —— Runner 是**内部类**，declaredMethods 拿不到；
        //   * (h) 的 pb_blur_finish_t2 钩的是外层类 finishAnimation，链序上
        //     Runner.onAnimationCancelled 先到，且它调 finishAnimation 时
        //     我们挂在 relative(closing,-2) 的**非子层**层组不会被 release 带走
        //     （leash release 只影响子层/blur behind），于是 finishAnimation
        //     内部即使删了也会被随后的重入重建 —— 这正是 /222 日志里
        //     "finish skip_fresh age=13ms" 的现场。
        //
        // 处置：在两个 Runner 内部类上钩 onAnimationCancelled，**在 WM 执行
        // finishAnimation 之前**同步删光我方所有层，并把 wmCancelled 置位
        // 让随后的 finish/finish_after 类销毁豁免新鲜度保护（窗口已死，层
        // 必须立刻跟死）。
        listOf(
            "com.android.wm.shell.back.CrossActivityBackAnimation\$Runner" to "pb_wm_cancel_t2",
            "com.android.wm.shell.back.CrossTaskBackAnimation\$Runner" to "pb_wm_cancel_t3"
        ).forEach { (runnerName, hookId) ->
            runCatching {
                val runnerCls = cl.loadClass(runnerName)
                val m = runnerCls.declaredMethods.firstOrNull {
                    it.name == "onAnimationCancelled" && it.parameterTypes.isEmpty()
                } ?: throw NoSuchMethodException("$runnerName#onAnimationCancelled")
                m.isAccessible = true
                hook(m)
                    .setId(hookId)
                    .setPriority(XposedInterface.PRIORITY_LOWEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        runCatching {
                            pbBlur.wmCancelled = true
                            pbBlur.wmCancelledAt = android.os.SystemClock.elapsedRealtime()
                            // 先换代、后停自驱动画（cancel() 会同步回调
                            // onAnimationEnd，换代在前才能让迟到回调失效）。
                            pbBlur.gen++
                            // 先停自驱动画（commit/cancel 自驱 ValueAnimator），
                            // 否则它们在已 release 的 leash 上继续渲染 → SIGSEGV。
                            pbCommitAnims.values.forEach { runCatching { it.cancel() } }
                            pbCancelAnims.values.forEach { runCatching { it.cancel() } }
                            pbCommitAnims.clear()
                            pbCancelAnims.clear()
                            pbCommitTimes.clear()
                            // 强杀（豁免新鲜度保护，见 pbBlurRemove 内 wmJustCancelled）
                            pbBlurRemove("wm_cancel")
                            // WM 直接结束 —— 遮罩同样不直删：先停旧淡出，
                            // 再用剩余 alpha 起一段短淡出（此时 leash 未 release，
                            // 层仍可写），消除"关模糊时 scrim 硬切"。
                            pbScrimFadeCancel()
                            pbScrimRemove("wm_cancel")
                            // 注册表兜底：任何引用已丢但 SF 层还挂着的残留
                            pbRegistrySweep("wm_cancel")
                            // 【白屏修复·主战场】打断路径必须清 K5 壁纸层
                            // 并还原原生色块 alpha。onAnimationCancelled 由 WM
                            // 直接调用并会 release closing/entering leash，随后
                            // `BackAnimationBackground#removeBackground` 常常不再
                            // 被调用（t3 尤甚）——壁纸层成孤儿、原生色块残留
                            // 半透明/全透，视觉上就是"壁纸白屏"。下一轮
                            // 手势起点的 pbWallpaperSweep("gesture_start") 兜底，
                            // 所以是"下一次滑动才恢复"。这里把壁纸清理前置到
                            // 打断当帧，与模糊/遮罩同步跟死。
                            runCatching { pbWallpaperSweep("wm_cancel") }
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_wm_cancel id=$hookId " +
                                    "(WM ended animation directly -> force-kill our layers)"
                            )
                        }
                        chain.proceed()
                        // 归位后若还有我方层冒出来（finishAnimation 内部的重入
                        // 路径 / ext EndListener 迟到重建），再删一次。此时
                        // wmCancelled 仍在豁免窗口内 → 必达。
                        runCatching {
                            pbBlurRemove("wm_cancel_after")
                            pbScrimRemove("wm_cancel_after")
                            pbRegistrySweep("wm_cancel_after")
                            // proceed 期间宿主 finishAnimation 可能又触发
                            // 一次壁纸层重建（ensureBackground 重入），补扫。
                            pbWallpaperSweep("wm_cancel_after")
                        }
                        null
                    }
                cseLog(
                    Log.INFO, TAG,
                    "event=install_hook result=ok id=$hookId target=$runnerName#onAnimationCancelled"
                )
            }.onFailure {
                cseLog(
                    Log.WARN, TAG,
                    "event=install_hook result=skip id=$hookId err=${it.message}"
                )
            }
        }

        // (h) 兜底销毁：两个动画类的 finishAnimation()（收尾/异常路径的
        //     汇合点），只要它被调用，模糊层必须跟着消失。
        //     时机为 **before** —— 打断路径（Runner.onAnimation
        //     Cancelled → finishAnimation）会 release closing/entering leash，
        //     after 时挂在其下的子层（t3 主模糊 childOfClosing、K6 遮罩挂
        //     entering leash）已成孤儿，remove 的有效性依赖 SF 对孤儿层的
        //     处理。before 在 leash 仍存活时先
        //     清我们的层，再让系统归位 —— 顺序确定、remove 必达。
        listOf(t2Cls to "pb_blur_finish_t2", t3Cls to "pb_blur_finish_t3").forEach { (cls, hookId) ->
            val finishM = cls.declaredMethods.firstOrNull {
                it.name == "finishAnimation" && it.parameterTypes.isEmpty()
            } ?: return@forEach
            finishM.isAccessible = true
            hook(finishM)
                .setId(hookId)
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    runCatching {
                        pbBlurRemove("finish")
                        pbScrimRemove("finish")
                        // 【白屏修复】finishAnimation 是收尾/异常路径的汇合
                        // 点，K5 壁纸层必须在此一并清掉 —— 正常路径靠
                        // removeBackground 回收，异常/打断路径该回调常缺失，
                        // 残留的孤儿壁纸层 + 半透明原生色块 = 白屏。
                        pbWallpaperSweep("finish")
                    }
                    chain.proceed()
                    // 用户要求再次强化 —— before 删完后，proceed（宿主
                    // finishAnimation 主体：release leash / removeBackground /
                    // removeScrim）期间若又冒出我们的层（任何 hook 重入），
                    // 返回前再删一次。reason=finish_after 同样受新鲜度保护，
                    // 不会误杀新动画刚建的层。
                    runCatching {
                        pbBlurRemove("finish_after")
                        pbScrimRemove("finish_after")
                        pbWallpaperSweep("finish_after")
                    }
                    null
                }
        }

        // (h2) ext 层 finishAnimation（private）—— 回落/commit 弹簧的
        //      EndListener 都从这里走。宿主侧 mFinishAnimation runnable 会被
        //      ext.onBackStarted 的 removeCallbacks 竞态移除（回落中重新拉手
        //      势的场景），宿主 finish 可能永远不来 —— ext 层 before 先删一次
        //      兜住，之后 proceed 让 ext 做它自己的状态复位。
        runCatching {
            val extFinish = extCls.declaredMethods.firstOrNull {
                it.name == "finishAnimation" && it.parameterTypes.isEmpty()
            } ?: throw NoSuchMethodException("$CLS_CROSS_BACK_ANIM_EXT#finishAnimation")
            extFinish.isAccessible = true
            hook(extFinish)
                .setId("pb_blur_finish_ext")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    runCatching {
                        val ext = chain.thisObject
                        // 记录这次 finish 的时刻与类型 —— 回落型
                        // （mRealInvoked=false）会 post 宿主归位 runnable，
                        // 若紧随其后（300ms 窗口）新动画开始，guard 会把
                        // 队列里的归位 runnable 移除（否则新层组被杀）。
                        pbBlur.extFinishAt = android.os.SystemClock.elapsedRealtime()
                        pbBlur.extFinishReal = ext?.let {
                            runCatching { pbFieldOf(it, "mRealInvoked")?.getBoolean(it) }.getOrDefault(true)
                        } ?: true
                        pbBlurRemove("finish_ext")
                        pbScrimRemove("finish_ext")
                        // 【白屏修复】ext 层 finishAnimation 是回落/commit
                        // 弹簧 EndListener 的必经点。宿主侧归位 runnable 被
                        // removeCallbacks 竞态移除时宿主 finish 永不抵达，
                        // 壁纸层同样会残留 → 此处补齐清理。
                        pbWallpaperSweep("finish_ext")
                    }
                    chain.proceed()
                    // 【白屏修复】ext 归位后再补扫一次 —— proceed 内部
                    // （宿主归位 runnable / 状态复位）可能触发重入重建。
                    runCatching { pbWallpaperSweep("finish_ext") }
                    null
                }
        }.onFailure {
            cseLog(Log.WARN, TAG, "event=install_hook result=skip id=pb_blur_finish_ext err=${it.message}")
        }

        // (h3) /回落复用守卫（onBackStarted 入口）。主战场
        //      移到 (a)/(b) 的 ensureScrimLayer —— 实测
        //      回落中重拉时 onBackStarted 根本不调，而 ensureScrimLayer 必然
        //      经过；这里保留同一守卫作为补充覆盖（部分路径 onBackStarted
        //      会先到）。
        runCatching {
            val started = extCls.declaredMethods.firstOrNull {
                it.name == "onBackStarted" && it.parameterTypes.size == 1
            } ?: throw NoSuchMethodException("$CLS_CROSS_BACK_ANIM_EXT#onBackStarted")
            started.isAccessible = true
            hook(started)
                .setId("pb_cancel_reuse_guard")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    runCatching {
                        pbCancelReuseGuard(chain.thisObject)
                    }
                    chain.proceed()
                    null
                }
        }.onFailure {
            cseLog(Log.WARN, TAG, "event=install_hook result=skip id=pb_cancel_reuse_guard err=${it.message}")
        }

        // (i) t3 背景模糊层不在 ensureBackground 里建 ——
        //     ① 挂在原生色块下面会被 K5 给色块设的 alpha 继承成隐形；
        //     ② 此时 K5 的壁纸层还没建完（取图耗时，见日志时序）。
        //     由拖拽首帧在 hook (c) 里 pbBlurEnsureBg() 按需补建。
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_blur gate=pbActive settings=pb_bg_blur"
        )
        // 补齐安装日志 —— 日志里 (a)/(b)/(c) 三个钩子
        // 在 install_hook 清单中"看不见"，一度被误判成"钩子没装上"。实际是
        // 本函数只在末尾打了一条汇总日志。这里逐条打印，便于后续核对。
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_blur_t2_create " +
                "target=$CLS_CROSS_BACK_ANIM#ensureScrimLayer(0)"
        )
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_blur_t3_create " +
                "target=$CLS_CROSS_TASK_BACK_ANIM#ensureScrimLayer(0)"
        )
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_blur_t3_drag " +
                "target=$CLS_CROSS_TASK_BACK_ANIM#updateGestureBackProgress/2"
        )
    }

    /**
     * 【C17 模糊半径失效 · 根因修复】解除 `COUIMaterialStateManager` 对
     * 窗口背景模糊的压制。
     *
     * ## 背景（反编译 SystemUI 17.99.02 实证）
     *
     * `com.coui.appcompat.COUIMaterialStateManager` 是 **C17 新增**的材质状态
     * 总管（C16 的 SystemUI_16.99.12 里该类不存在）。它维护一个
     * `WINDOW_BACKGROUND_BLUR_ENABLE`（PUBLIC STATIC，非 final）作为**窗口
     * 背景模糊的总闸**，判定式（`updateState$...` dex 0x9b4-0x13b）：
     *
     * ```
     * WINDOW_BACKGROUND_BLUR_ENABLE
     *   = checkThemeEnable(ctx)                            // coui_blur_enable && !is_immersive_theme
     *   && Settings.System["system_material_blur_enable"] != 0
     *   && !IS_WINDOW_BLUR_DISABLED                        // !Settings.Global["disable_window_blurs"]
     * ```
     *
     * 总闸为 false 时，**SurfaceControl 的模糊半径参数被丢弃** —— 层仍在
     * （所以用户看到「模糊生效了」），但半径不随设置变化（所以「很大且
     * 无法调节」）。C16 没有这层管控，用户自然「C16 能调、C17 调不动」。
     *
     * ## 修法
     *
     * 在每次状态更新（`updateState$coui_support_effect_release`，C17 各
     * ContentObserver 的公共汇点）**返回之后**，把该字段拉回 `true`：
     * 让 C17 恢复成 C16 的语义 —— 模糊是否出现、半径多大，由调用方（本模块）
     * 说了算。选择「拦截 updateState 尾部」而非「改 Settings 值」的原因：
     * 前者不落盘、不触碰系统设置、进程重启即恢复，且能覆盖省电模式 /
     * 沉浸主题等**非用户开关**触发的压制（那些走的是内存状态而非 Settings）。
     *
     * ## 安全性
     *
     * - **C16 无感**：类不存在 → `loadClass` 抛异常 → 静默跳过，零副作用。
     * - **可关**：`PB_C17_UNLOCK_BLUR=false` 时不改写字段（保持 ROM 原判定）。
     * - **不改 ROM 设置项**：不写 `Settings`，只压制内存中的状态字段，重启即恢复。
     */
    private fun installC17MaterialUnlockHook(cl: ClassLoader) {
        val cls = runCatching { cl.loadClass(CLS_COUI_MATERIAL_STATE_MANAGER) }.getOrNull()
        if (cls == null) {
            // C16 及以下：该类不存在，属预期（不是错误），安静跳过。
            cseLog(
                Log.INFO, TAG,
                "event=c17_material_unlock result=skip reason=class_absent " +
                    "cls=$CLS_COUI_MATERIAL_STATE_MANAGER"
            )
            return
        }
        val fld = runCatching {
            cls.getDeclaredField(FLD_COUI_WINDOW_BG_BLUR).apply { isAccessible = true }
        }.getOrNull()
        if (fld == null) {
            cseLog(
                Log.WARN, TAG,
                "event=c17_material_unlock result=skip reason=field_absent " +
                    "field=$FLD_COUI_WINDOW_BG_BLUR"
            )
            return
        }
        // 拦截点：C17 各 ContentObserver 的公共汇点。返回后把总闸拉回 true。
        val target = cls.declaredMethods.firstOrNull { it.name == MTH_COUI_UPDATE_STATE }
        if (target == null) {
            cseLog(
                Log.WARN, TAG,
                "event=c17_material_unlock result=skip reason=method_absent " +
                    "mth=$MTH_COUI_UPDATE_STATE"
            )
            return
        }
        target.isAccessible = true
        hook(target)
            .setId("pb_c17_material_unlock")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                val result = chain.proceed()
                runCatching {
                    // **必须同时满足「总门控开」**，否则关掉开关后仍在
                    // 外部强制打开系统窗口背景模糊总闸 —— 用户要求「门控关闭时
                    // 不要 hook 预返回动画背景的任何部分，回归原生自带」。
                    if (!pbActive()) return@runCatching
                    if (!PB_C17_UNLOCK_BLUR) return@runCatching
                    if (!fld.getBoolean(null)) {
                        fld.setBoolean(null, true)
                        pbLogOnce(
                            "c17_material_unlock",
                            "field=$FLD_COUI_WINDOW_BG_BLUR false->true " +
                                "(window bg blur gate forced open, C16 semantics)"
                        )
                    }
                }
                result
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=pb_c17_material_unlock " +
                "target=$CLS_COUI_MATERIAL_STATE_MANAGER#$MTH_COUI_UPDATE_STATE " +
                "field=$FLD_COUI_WINDOW_BG_BLUR"
        )
    }

    // ================================================================ N. 锁屏 PIN → M3E 键盘
    //
    // 【C17 主锁屏 PIN（ColorOS 17 / 系统界面 17.99.x）】
    // 实证链路（dexdump + aapt2 + 真机截图确认）：
    //   视图   OplusKeyguardFixedPinView（布局 kgd_security_pin_view_layout /
    //          kgd_security_pin_six_view_layout，dial 变体）
    //   控制器 OplusKeyguardFixedPinViewController（由
    //          OplusKeyguardSecurityViewFlipperControllerExImpl 创建；
    //          StudyPin 控制器继承自它，随之覆盖）
    //   按键   COUIPasswordDial（getKeyboardWidget()，248dp 固定宽拨盘）
    //   点阵   PinSimpleLockInputWidget（getPinSimpleLockInputWidget()，
    //          COUISimpleLock 子类）
    //   输入   控制器 entry（kotlin observable）是唯一数据源：
    //          onNumberClick(int) 追加 / onDeleteClick() 退格 / 满格自动
    //          verifyPasswordAndUnlock() 并清空；entry 的 afterChange 会
    //          setOneCode(len) 同步 COUI 点阵。
    //
    // 策略：hook onViewAttached（视图已入窗、控制器字段就绪）：
    //   - 用 M3EPinKeyboard 原位替换 COUIPasswordDial（保留 LayoutParams）
    //   - COUI 点阵置 GONE（保留在树内，控制器的 setPasswordEntryEnabled /
    //     afterChange→setOneCode 等路径继续有效，只是不可见）
    //   - 数字/删除走控制器原API；点阵由 hook setEntry 统一驱动
    //     （覆盖输入、满格清空、错误重试、指纹失败重置等全部路径）
    private fun installPinM3EHooks(cl: ClassLoader) {
        val ctrlCls = runCatching {
            cl.loadClass("com.oplus.keyguard.security.view.OplusKeyguardFixedPinViewController")
        }.getOrNull() ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: class OplusKeyguardFixedPinViewController not found")
            return
        }
        val onViewAttached = ctrlCls.declaredMethods.firstOrNull {
            it.name == "onViewAttached" && it.parameterTypes.isEmpty()
        } ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: onViewAttached not found")
            return
        }
        val setEntry = ctrlCls.declaredMethods.firstOrNull {
            it.name == "setEntry" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == String::class.java
        } ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: setEntry(String) not found")
            return
        }

        // 热重载。开关实时生效（设置 App 写入 → 广播 → volatile 刷新 +
        // 挂载/还原），不「只在 SystemUI 启动时读一次」。所有拦截点实时读
        // m3ePinEnabled，detach/reattach 均带视图树一致性保护（见
        // installM3eConfigHotReload 及其还原函数）。
        refreshM3eSwitches()
        cseLog(Log.INFO, TAG, "pin_m3e: hooks installed enabled=$m3ePinEnabled")

        // 系统壁纸 / 莫奈色调 / 深浅主题变更后，锁屏密码取色实时刷新（无须重启作用域）。
        installPinColorHotReload()
        // 开关热重载接收器。
        installM3eConfigHotReload()

        hook(onViewAttached)
            .setId("pin_m3e_onViewAttached")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val result = chain.proceed()
                if (m3ePinEnabled) {
                    runCatching { replacePinKeypadIfNeeded(chain.thisObject) }
                        .onFailure { cseLog(Log.WARN, TAG, "pin_m3e: $it") }
                }
                result
            }

        // OPPO 控制器的 AOSP 生命周期（com.android.keyguard.KeyguardInputViewController
        // 继承链上的 onResume / onPause）——用它驱动入场逐层动画与上滑淡出：
        //   · 切进密码盘 → onResume → 11 格逐层浮上来 + 遮罩淡入
        //   · 切走/解锁   → onPause  → 整体上滑淡出   + 遮罩淡出
        // 类原生 KeyguardPINView 的 appear/disappear 正是由这两个生命周期触发。
        val onResume = findNoArgMethod(ctrlCls, "onResume")
        if (onResume != null) {
            hook(onResume)
                .setId("pin_m3e_onResume")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (m3ePinEnabled) {
                        runCatching { onPinResumed(chain.thisObject) }
                            .onFailure { cseLog(Log.WARN, TAG, "pin_m3e: resume $it") }
                    }
                    result
                }
        } else {
            cseLog(Log.WARN, TAG, "pin_m3e: onResume not found")
        }
        val onPause = findNoArgMethod(ctrlCls, "onPause")
        if (onPause != null) {
            hook(onPause)
                .setId("pin_m3e_onPause")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (m3ePinEnabled) {
                        runCatching { onPinPaused(chain.thisObject) }
                            .onFailure { cseLog(Log.WARN, TAG, "pin_m3e: pause $it") }
                    }
                    result
                }
        } else {
            cseLog(Log.WARN, TAG, "pin_m3e: onPause not found")
        }

        // 【上滑切换动画】：OPPO 上滑切指纹界面的链路实证为
        //   OplusKeyguardInputViewController.onFling/case 2
        //     → canSwitchToBiometric()
        //     → OplusKsSwitcher.enterState(OplusKsState.STATE_BIOMETRIC, true)
        // 所以 OplusKsSwitcher 的 enterState 才是「PIN ↔ 指纹」切换动画的
        // 真正驱动源 —— 用它驱动我们的入场/退场，时序与 OPPO 原生一致。
        installPinSwitcherHooks(cl)
        // 密码正确解锁 → 整个 bouncer 淡出进桌面。COS 负责"向上位移"，
        // 我们补"淡出"（alpha）。hook OplusKeyguardInputViewController 的
        // startDisappearAnimation（PIN 输入视图消失的统一入口），触发淡出。
        installPinDismissHooks(cl)
        // 第二路：framework 的 ViewAnimator（ViewFlipper / ViewSwitcher
        // 的公共父类）切页驱动。switcher 依赖 OPPO 私有状态名，这条路不依赖，
        // 两路互为兜底，任一命中动画就能正常播放。
        installPinFlipperHooks()
        // 第三路：只打日志的手势探针，用于下一轮确认真实驱动点。
        installPinGestureProbe(cl)
        // 锁定态镜像（全局 hook 一次，靠 volatile 标志 + 引用比较控开销）。
        installPinStateMirrorHooks()

        // entry 是唯一数据源：任何路径（输入/退格/满格清空/错误重置/指纹失败）
        // 的位数变化都经 setEntry，用它统一驱动 M3E 点阵。
        hook(setEntry)
            .setId("pin_m3e_setEntry")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val result = chain.proceed()
                if (m3ePinEnabled) {
                    val entry = chain.args.firstOrNull() as? String
                    val kb = pinControllerKeyboards[chain.thisObject]
                    if (kb != null) {
                        runCatching {
                            // entry 全量驱动指示器（append/退格/满格清空/错误重置统一走这里）
                            kb.syncEntry(entry ?: "")
                        }
                    }
                }
                result
            }

        // 可变长 PIN（OplusKeyguardPinViewController，"下滑返回指纹解锁"
        // 那页：密码栏 + 圆形数字键）同样做 M3E 适配。
        installPinVariableM3EHooks(cl)
        // 错误密码反馈（指示器逐渐淡出 + 按键错误波浪）。
        installPinWrongPasswordHook(cl)
    }

    // ===================== 图案解锁 → M3E 点阵 =====================

    /**
     * 图案解锁 M3E 适配。
     *
     * 实证（COS SystemUI 16.99.12 反编译）：
     * ```
     * OplusKeyguardPatternViewController（extends OplusKeyguardInputViewController，
     *   与 PIN 控制器同父类；公开 getColorLockPatternView() 直取点阵 view）
     *   └─ mView = OplusKeyguardPatternView（extends OplusKeyguardInputView）
     *        └─ COUILockPatternView（com.coui.appcompat.lockview，COUI 自绘点阵）
     * ```
     *
     * 策略：**只接管 onDraw 的绘制，不碰任何数据链路**——
     * hook COUILockPatternView.onDraw，对已挂 M3EPatternRenderer 的实例
     * 跳过原生绘制（不 proceed）改用 M3E 语言重画；未挂的实例原样 proceed。
     * 触摸命中（checkForNewHit）、图案数据（mPattern）、验证
     * （checkPattern）、错误清除（cancelPatternRunnable）、物理键盘
     * 输入（patternsFromKeyboard）全部走原生，零破坏。
     *
     * 与 PIN 同样「不热重载」：开关只在 SystemUI 启动时读一次。
     */
    private fun installPatternM3EHooks(cl: ClassLoader) {
        // 热重载——拦截点实时读 m3ePatternEnabled。
        refreshM3eSwitches()
        installM3eConfigHotReload()
        val ctrlCls = runCatching {
            cl.loadClass("com.oplus.keyguard.security.view.OplusKeyguardPatternViewController")
        }.getOrNull() ?: run {
            cseLog(Log.WARN, TAG, "pattern_m3e: class OplusKeyguardPatternViewController not found")
            return
        }
        val onViewAttached = findNoArgMethod(ctrlCls, "onViewAttached") ?: run {
            cseLog(Log.WARN, TAG, "pattern_m3e: onViewAttached not found")
            return
        }
        hook(onViewAttached)
            .setId("pattern_m3e_onViewAttached")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val result = chain.proceed()
                if (m3ePatternEnabled) {
                    runCatching { attachPatternRendererIfNeeded(chain.thisObject) }
                        .onFailure { cseLog(Log.WARN, TAG, "pattern_m3e: attach $it") }
                }
                result
            }
        cseLog(Log.INFO, TAG, "pattern_m3e: hooks installed enabled=$m3ePatternEnabled")
    }

    /** view → 渲染器（弱键：view 下树即回收；renderer 持 view 成环，GC 可回收）。 */
    private val patternRenderers = java.util.WeakHashMap<View, M3EPatternRenderer>()    /** 已装 onDraw hook 的类（按实例类装，兼容 COUI 子类差异）。 */
    private val patternOnDrawHooked =
        java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Class<*>, Boolean>())

    private fun attachPatternRendererIfNeeded(controller: Any) {
        // 控制器公开方法 getColorLockPatternView() 直取 COUILockPatternView。
        val lpView = runCatching {
            controller.javaClass.getMethod("getColorLockPatternView").invoke(controller) as? View
        }.getOrNull() ?: return
        if (patternRenderers.containsKey(lpView)) return
        // 登记 controller，供开关热重载的即时重挂。
        patternControllersSeen.add(controller)
        // v433b：确保热重载接收器注册上。
        installM3eConfigHotReload(lpView.context)
        installPatternOnDrawHook(lpView.javaClass)
        val renderer = M3EPatternRenderer(lpView)
        patternRenderers[lpView] = renderer
        // 图案页遮罩——与 PIN 页共用「静止全屏宿主 + 独立 scrim view」机制
        // （findStationaryScrimHost 找 bar 的父容器，图案页与 PIN/指纹页同属
        // keyguard bouncer 子树，挂同一位点 → 切页不闪、解锁统一淡出回收）。
        lpView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                removeScrimFor(controller)
                runCatching { patternRenderers[lpView]?.release() }
            }
        })
        lpView.post {
            runCatching {
                val host = findStationaryScrimHost(lpView)
                if (host == null) {
                    cseLog(Log.WARN, TAG, "pattern_m3e: scrim stationary host not found")
                    return@runCatching
                }
                var scrim = (0 until host.childCount)
                    .map { host.getChildAt(it) }
                    .firstOrNull { it is M3EPinScrim } as? M3EPinScrim
                if (scrim == null) {
                    scrim = M3EPinScrim(host.context).also {
                        host.addView(
                            it, 0,
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                    cseLog(
                        Log.INFO, TAG,
                        "pattern_m3e: scrim inserted host=${host.javaClass.simpleName} idx=0"
                    )
                }
                pinControllerScrims[controller] = scrim
                // 图案页同样挂跟手驱动器（与 PIN 页共用同一静态遮罩）。
                // 延迟启动，先让首屏淡入走完。
                pinControllerScrimDrivers[controller]?.stop()
                val patternDriver = M3EScrimDriver(scrim, lpView)
                pinControllerScrimDrivers[controller] = patternDriver
                lpView.postDelayed({ runCatching { patternDriver.start() } }, 320L)
                pinColorsCache?.let { scrim.applyColors(it) }
                if (lpView.isShown) scrim.fadeIn()
                // 兜底：图案页可能延迟露出（bouncer 入场动画期），补一次淡入。
                lpView.postDelayed({
                    runCatching { if (lpView.isShown) scrim.fadeIn() }
                }, 400L)
            }.onFailure { cseLog(Log.WARN, TAG, "pattern_m3e: scrim attach $it") }
        }
        loadPinColorsAsync(lpView.context) { colors ->
            renderer.applyColors(colors)
            pinControllerScrims[controller]?.applyColors(colors)
        }
        cseLog(
            Log.INFO, TAG,
            "pattern_m3e: renderer attached cls=${lpView.javaClass.name} " +
                "size=${lpView.width}x${lpView.height}"
        )
    }

    /**
     * 类级一次 hook COUILockPatternView.onDraw：
     * 已挂渲染器的实例 → M3E 重绘（不 proceed，完全接管绘制）；
     * 未挂的实例 → 原样 proceed（原生绘制，双保险零行为变化）。
     */
    private fun installPatternOnDrawHook(cls: Class<*>) {
        if (!patternOnDrawHooked.add(cls)) return
        val onDraw = cls.declaredMethods.firstOrNull {
            it.name == "onDraw" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == Canvas::class.java
        } ?: run {
            cseLog(Log.WARN, TAG, "pattern_m3e: onDraw not found on ${cls.name}")
            return
        }
        runCatching {
            hook(onDraw)
                .setId("pattern_m3e_onDraw")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val v = chain.thisObject as? View
                    val renderer = v?.let { patternRenderers[it] }
                    if (renderer != null) {
                        renderer.draw(chain.args[0] as Canvas, v.width, v.height)
                        // 不 proceed：完全接管绘制，返回 null 即 void 方法的空结果。
                        null
                    } else {
                        chain.proceed()
                    }
                }
        }.onFailure { cseLog(Log.WARN, TAG, "pattern_m3e: onDraw hook $it") }
    }

    /**
     * 可变长 PIN 的 M3E hook —— 只挂 `onViewAttached` 一个入口，
     * 替换逻辑与固定 PIN 共用 [replacePinKeypadIfNeeded]（内部按控制器类名
     * 分流 fixed / variable 两种模式）。
     */
    private fun installPinVariableM3EHooks(cl: ClassLoader) {
        val ctrlCls = runCatching {
            cl.loadClass("com.oplus.keyguard.security.view.OplusKeyguardPinViewController")
        }.getOrNull() ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: class OplusKeyguardPinViewController not found")
            return
        }
        val onViewAttached = ctrlCls.declaredMethods.firstOrNull {
            it.name == "onViewAttached" && it.parameterTypes.isEmpty()
        } ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: varpin onViewAttached not found")
            return
        }
        hook(onViewAttached)
            .setId("pin_m3e_varpin_onViewAttached")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val result = chain.proceed()
                if (m3ePinEnabled) {
                    runCatching { replacePinKeypadIfNeeded(chain.thisObject) }
                        .onFailure { cseLog(Log.WARN, TAG, "pin_m3e: varpin $it") }
                }
                result
            }
        cseLog(Log.INFO, TAG, "pin_m3e: variable-pin hooks installed")
    }

    /**
     * 错误密码反馈 hook。COS 的 resetPasswordText 是定长 + 可变长
     * 两种 PIN **统一**的错误密码信号（实证见 c3 反汇编）：
     * ```
     * OplusKeyguardAbsKeyInputView.onPasswordChecked(失败)
     *   → resetPasswordText$default(view, animate=false)
     *   → OplusKeyguardPinView.resetPasswordText(ZZLWrongAnimationType)
     *     → super OplusKeyguardPinBaseInputView.resetPasswordText  ← 钩点
     *       + EditInputWidget.resetPasswordText(animate)（恒清空 edit text）
     * ```
     * 挂在基类 [OplusKeyguardPinBaseInputView] 上一处覆盖两种模式
     * （FixedPinView 与 PinView 都覆写该方法且都调 super）。第三参
     * WrongAnimationType 含 PASSWORD 时才播按键波浪；指纹/人脸失败
     * （FINGER_PRINT / FACE）只淡出指示器、不播波浪。
     */
    private fun installPinWrongPasswordHook(cl: ClassLoader) {
        val viewCls = runCatching {
            cl.loadClass("com.oplus.keyguard.security.view.OplusKeyguardPinBaseInputView")
        }.getOrNull() ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: class OplusKeyguardPinBaseInputView not found")
            return
        }
        val reset = viewCls.declaredMethods.firstOrNull {
            it.name == "resetPasswordText" && it.parameterTypes.size == 3 &&
                it.parameterTypes[0] == java.lang.Boolean.TYPE &&
                it.parameterTypes[1] == java.lang.Boolean.TYPE
        } ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: resetPasswordText(ZZL) not found")
            return
        }
        hook(reset)
            .setId("pin_m3e_wrong_password")
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                // 先播反馈再 proceed：此刻指示器还完整，reset 的错峰淡出从
                // 头开始；随后 COS 清空自家状态，之后 setEntry("") 到来时
                // syncEntry 发现 chars() 已空即自然跳过，不会二次 reset。
                if (m3ePinEnabled) {
                    runCatching {
                        val wave = chain.args.getOrNull(2)?.toString()?.contains("PASSWORD") == true
                        findPinKeyboardUnder(chain.thisObject as? View)
                            ?.playWrongFeedback(wave)
                    }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: wrong-fb $it") }
                }
                chain.proceed()
            }
        cseLog(Log.INFO, TAG, "pin_m3e: wrong-password hook installed")
    }

    /**
     * 在 PIN view 的子树里深查已替换的 M3E 键盘。
     * 键盘替换的是 COUI 拨盘（PIN view 的后代），故深查必中；不依赖任何
     * 私有字段名，比反射 mView 稳。查不到（如 SIM 页等未替换场景）→ null。
     */
    private fun findPinKeyboardUnder(v: View?): M3EPinKeyboard? {
        if (v == null) return null
        if (v is M3EPinKeyboard) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                findPinKeyboardUnder(v.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    /** 控制器 → 已替换的 M3E 键盘（弱引用，随控制器一起回收）。 */
    private val pinControllerKeyboards =
        java.util.WeakHashMap<Any, M3EPinKeyboard>()

    /** 已处理过的 COUI 键盘实例（弱引用去重，防重复替换）。 */
    private val pinProcessedWidgets =
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<Any, Boolean>())

    /** 控制器 → 背景遮罩（弱引用）。 */
    private val pinControllerScrims =
        java.util.WeakHashMap<Any, M3EPinScrim>()

    /**
     * 控制器 → 遮罩跟手驱动器。逐帧读 bouncer 实际位移 → 映射遮罩 alpha，
     * 作为 alpha 的唯一权威来源（避免硬切 fadeIn/fadeOut 在滑动场景的突变）。
     */
    private val pinControllerScrimDrivers =
        java.util.WeakHashMap<Any, M3EScrimDriver>()

    /** 上一次的 OplusKsSwitcher 状态（用于判定切换方向）。 */
    @Volatile
    private var pinKsState: String = ""

    /**
     * hook OPPO 的 PIN↔指纹切换状态机。
     *
     * 实证来源（classes3 反汇编）：
     * ```
     * OplusKeyguardInputViewController.<上滑 case 2>:
     *   if (canSwitchToBiometric())
     *       getSwitcher().enterState(OplusKsState.STATE_BIOMETRIC, true)
     *   else
     *       getSwitcher().enterState(OplusKsState.STATE_NORMAL, true)
     *       // 或 requestFaceAuth("Face auth due to swipe up on bouncer")
     * ```
     * 状态方向：
     *   · → BIOMETRIC（上滑离开密码盘）：键盘整体上滑淡出 + 遮罩淡出
     *   · BIOMETRIC → NORMAL（滑回密码盘）：11 格逐层浮上来 + 遮罩淡入
     */
    private fun installPinSwitcherHooks(cl: ClassLoader) {
        val cls = runCatching {
            cl.loadClass("com.oplus.keyguard.security.anim.OplusKsSwitcher")
        }.getOrNull() ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: OplusKsSwitcher not found")
            return
        }
        // 只按「2 参且第二参是 boolean」的精确签名找 enterState，
        // 一旦 OPPO 的签名不同（比如参数是 (State, boolean, boolean)，或状态是
        // int 编码），整条链路静默失效——这正是「上滑进指纹时按钮没消失」的
        // 第一嫌疑。这里**hook 所有名为 enterState 的重载**。
        val methods = cls.declaredMethods.filter { it.name == "enterState" }
        if (methods.isEmpty()) {
            cseLog(Log.WARN, TAG, "pin_m3e: OplusKsSwitcher.enterState not found")
            return
        }
        methods.forEachIndexed { i, enterState ->
            enterState.isAccessible = true
            runCatching {
                hook(enterState)
                    .setId("pin_m3e_switcher_enterState$i")
                    .setPriority(XposedInterface.PRIORITY_DEFAULT)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val raw = chain.args.firstOrNull()?.toString() ?: ""
                        val changed = raw.isNotEmpty() && raw != pinKsState
                        // 状态没真变（状态机反复 enterState 同一态）→ 什么都不做，
                        // 否则键盘会被误淡出。
                        if (m3ePinEnabled && changed && pinHasKeyboard()) {
                            pinKsState = raw
                            runCatching {
                                val toBiometric = raw.contains("BIOMETRIC", true)
                                val toPin = raw.contains("NORMAL", true) ||
                                    raw.contains("PIN", true) ||
                                    raw.contains("PASSWORD", true)
                                when {
                                    toBiometric -> {
                                        forEachPinKeyboard { kb, ctl ->
                                            if (kb.isAttachedToWindow) kb.requestDisappear()
                                            // 切到指纹页**不淡出遮罩**——遮罩挂在静止全屏层，
                                            // 指纹页与密码页共享该层，切页时遮罩应保留（用户要求
                                            // "划到指纹解锁时遮罩不消失"）。键盘仍按 requestDisappear 上滑。
                                        }
                                        // 挂起所有跟手驱动器，遮罩浓度冻结（保持满浓度），
                                        // 不被 bouncer 上滑带淡。
                                        pinControllerScrimDrivers.values.forEach { it.suspended = true }
                                    }
                                    toPin -> {
                                        forEachPinKeyboard { kb, ctl ->
                                            if (kb.isAttachedToWindow) {
                                                refreshPinColors(ctl)
                                                kb.requestAppear()
                                            }
                                        }
                                        // 恢复跟手驱动器——PIN 页静止时遮罩满浓度，
                                        // 滑动时逐帧连续跟随，避免硬切 fadeIn。
                                        pinControllerScrimDrivers.values.forEach { it.suspended = false }
                                    }
                                    else -> cseLog(
                                        Log.INFO, TAG,
                                        "pin_m3e: switcher unrecognized state '$raw' " +
                                            "argTypes=${enterState.parameterTypes.joinToString()}"
                                    )
                                }
                            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: switcher $it") }
                        } else if (changed) {
                            pinKsState = raw
                        }
                        chain.proceed()
                    }
            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: switcher hook $i $it") }
        }
        cseLog(Log.INFO, TAG, "pin_m3e: switcher hooks installed (${methods.size})")
    }

    /** 当前是否已有被替换的 PIN 键盘（决定要不要做子树遍历）。 */
    private fun pinHasKeyboard(): Boolean = pinControllerKeyboards.isNotEmpty()

    /**
     * 【诊断探针】：把 OPPO 锁屏手势处理方法的**真实名字**打进日志。
     *
     * 上滑切指纹的实证链路是 OplusKeyguardInputViewController 的 case 2，
     * 但具体方法名 / 签名各机型、各版本都不一样。若 switcher 与 ViewAnimator
     * 两路这轮都没命中，下一轮靠这条日志就能直接拿到正确的驱动点，不必再
     * 盲猜类名。
     *
     * 只打日志、不做任何 UI 操作；每个方法最多打 3 次，防刷屏。
     */
    /**
     * 密码正确解锁 → bouncer 整体向上消失进桌面。
     *
     * COS 的 PIN 输入视图消失统一走 `OplusKeyguardInputViewController
     * .startDisappearAnimation(Runnable)`，反编译实证。hook 它，在真正 dismiss
     * 前让所有已附着的 M3E 键盘补一次**纯 alpha 淡出**（位移交给 COS 的页面
     * 动画，叠位移会"双倍飞出"），同时把背景遮罩淡出。
     *
     * 注意它和 PIN↔指纹切换是两套链路：切指纹走 OplusKsSwitcher.enterState，
     * 这里只管"整个 bouncer 消失"。两者都收敛到 alpha=0，无冲突。
     */
    private fun installPinDismissHooks(cl: ClassLoader) {
        val cls = runCatching {
            cl.loadClass(
                "com.oplus.keyguard.security.view.OplusKeyguardInputViewController"
            )
        }.getOrNull() ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: dismiss hook class not found")
            return
        }
        val m = try {
            cls.getDeclaredMethod("startDisappearAnimation", java.lang.Runnable::class.java)
        } catch (_: NoSuchMethodException) {
            cseLog(Log.WARN, TAG, "pin_m3e: startDisappearAnimation not found")
            return
        }
        m.isAccessible = true
        runCatching {
            hook(m)
                .setId("pin_m3e_dismiss")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (m3ePinEnabled) {
                        runCatching {
                            var faded = false
                            forEachPinKeyboard { kb, ctl ->
                                if (kb.isAttachedToWindow) {
                                    kb.requestUnlockFade()
                                    faded = true
                                }
                                // **密码盘先淡出、遮罩后淡出**。
                                // COS 的 startDisappearAnimation 实证：keyboardView
                                // 单独先播（0.55s，play().before()），container 后移。
                                // 我们的 M3EPinKeyboard.requestUnlockFade 是 260ms
                                // 纯 alpha 淡出——遮罩挂起跟手驱动后，延迟到它结束
                                // 再 250ms 淡出，解锁动画全程遮罩保持，杜绝"键盘没走完
                                // 遮罩先撤"的断层。
                                pinControllerScrimDrivers[ctl]?.suspended = true
                                val scrim = pinControllerScrims[ctl]
                                if (scrim != null && faded) {
                                    kb.postDelayed(
                                        { runCatching { scrim.fadeOut() } },
                                        SCRIM_POST_UNLOCK_DELAY_MS
                                    )
                                } else {
                                    scrim?.fadeOut()
                                }
                            }
                            if (faded) {
                                cseLog(Log.INFO, TAG, "pin_m3e: dismiss → unlock fade")
                            }
                        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: dismiss $it") }
                    }
                    chain.proceed()
                }
        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: dismiss hook $it") }
    }

    private fun installPinGestureProbe(cl: ClassLoader) {
        val counts = java.util.concurrent.ConcurrentHashMap<String, Int>()
        var idx = 0
        listOf(
            "com.oplus.keyguard.security.view.OplusKeyguardFixedPinViewController",
            "com.oplus.keyguard.security.view.OplusKeyguardInputViewController"
        ).forEach { rootName ->
            var c: Class<*>? = runCatching { cl.loadClass(rootName) }.getOrNull()
            var depth = 0
            while (c != null && depth < 6) {
                val cur = c
                runCatching {
                    cur.declaredMethods.forEach { m ->
                        val mn = m.name
                        val ln = mn.lowercase()
                        if ((ln.contains("fling") || ln.contains("swipe") ||
                                ln.contains("drag")) && m.parameterTypes.size <= 2
                        ) {
                            val cn = cur.simpleName
                            val key = "$cn#$mn"
                            if (counts.putIfAbsent(key, 0) == null) {
                                m.isAccessible = true
                                val ptypes = m.parameterTypes.joinToString()
                                runCatching {
                                    hook(m)
                                        .setId("pin_m3e_gesture_probe${idx++}")
                                        .setPriority(XposedInterface.PRIORITY_DEFAULT)
                                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                        .intercept { chain ->
                                            val n = counts[key] ?: 0
                                            if (n < 3) {
                                                counts[key] = n + 1
                                                cseLog(
                                                    Log.INFO, TAG,
                                                    "pin_m3e: gesture probe $cn.$mn($ptypes)"
                                                )
                                            }
                                            chain.proceed()
                                        }
                                }.onFailure {
                                    cseLog(Log.WARN, TAG, "pin_m3e: probe $key $it")
                                }
                            }
                        }
                    }
                }
                c = cur.superclass
                depth++
            }
        }
        cseLog(Log.INFO, TAG, "pin_m3e: gesture probes installed ($idx)")
    }

    /**
     * 【第二路驱动】：hook `ViewAnimator.setDisplayedChild(int)`。
     *
     * 无论 OPPO 内部是 ViewFlipper 还是 ViewSwitcher，「PIN 页 ↔ 指纹页」的
     * 显示切换最终都落到 ViewAnimator 的这个入口上。相比 switcher（依赖
     * OPPO 私有类名与状态名），这条路用的是 **framework 公开类**，命中率高
     * 得多，且与状态机解耦。
     *
     * 时序上刻意：
     *   · 离开（当前页有我们的键盘、目标页没有）→ **proceed 之前**触发淡出，
     *     动画才能落在 OPPO 的切页动画里被看见；
     *   · 进入（目标页有我们的键盘）→ 交给 [M3EPinKeyboard.requestAppear]，
     *     它会等视图真正露出再播（修「渐变动画过早播放」）。
     */
    private fun installPinFlipperHooks() {
        val method = runCatching {
            android.widget.ViewAnimator::class.java
                .getDeclaredMethod("setDisplayedChild", Int::class.javaPrimitiveType)
        }.getOrNull() ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: ViewAnimator.setDisplayedChild not found")
            return
        }
        runCatching {
            hook(method)
                .setId("pin_m3e_viewAnimator_setDisplayedChild")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (m3ePinEnabled && pinHasKeyboard()) {
                        runCatching {
                            val self = chain.thisObject as? android.widget.ViewAnimator ?: return@runCatching
                            val target = chain.args.firstOrNull() as? Int ?: return@runCatching
                            val current = self.displayedChild
                            val from = if (current in 0 until self.childCount) self.getChildAt(current) else null
                            val to = if (target in 0 until self.childCount) self.getChildAt(target) else null
                            val kbFrom = from?.let { findKeyboardIn(it) }
                            val kbTo = to?.let { findKeyboardIn(it) }
                            if (kbFrom != null && kbTo == null) {
                                // 离开密码盘（PIN → 指纹）：键盘上滑淡出，
                                // **遮罩保持**。/ 都栽在这里——
                                // 遮罩挂在 bar 上（PIN 页之外），切页不该带走它，
                                // 它只在真正退出解锁界面（onPause）时才淡出。
                                kbFrom.requestDisappear()
                            } else if (kbFrom == null && kbTo != null) {
                                // 进入密码盘：只登记，真正开播等视图露出
                                kbTo.requestAppear()
                                // 遮罩补一次淡入（万一之前被判定为隐藏态）。
                                controllerOf(kbTo)?.let { pinControllerScrims[it]?.fadeIn() }
                            } else if (kbFrom != null && kbTo != null) {
                                // 两页都有键盘（罕见）：遮罩一律保持，只动键盘。
                                kbFrom.requestDisappear()
                                kbTo.requestAppear()
                            }
                            // 切页后目标常已重建，重扫并立即补一次着色
                            // （指纹页上那句「上滑使用指纹解锁」也在这种切换里出现）。
                            val kbAny = kbFrom ?: kbTo
                            if (kbAny != null) {
                                controllerOf(kbAny)?.let { ctl ->
                                    ensurePinTintTargets(ctl, kbAny)
                                    pinTintGuardTick(ctl)
                                }
                            }
                        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: viewanimator $it") }
                    }
                    chain.proceed()
                }
        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: viewanimator hook $it") }
        cseLog(Log.INFO, TAG, "pin_m3e: viewanimator hooks installed")
    }

    /** 在子树里找 M3EPinKeyboard（BFS，限节点数，避免拖慢切页）。 */
    private fun findKeyboardIn(root: View): M3EPinKeyboard? {
        if (root is M3EPinKeyboard) return root
        if (root !is ViewGroup) return null
        val queue = java.util.ArrayDeque<View>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 120) {
            val v = queue.poll() ?: break
            visited++
            if (v is M3EPinKeyboard) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) queue.add(v.getChildAt(i))
            }
        }
        return null
    }

    /** 反查键盘所属的控制器（用于取它的遮罩）。 */
    private fun controllerOf(kb: M3EPinKeyboard): Any? =
        pinControllerKeyboards.entries.firstOrNull { it.value === kb }?.key

    // =====================================================================
    // 密码错误锁定 → 跟随 OPPO 隐藏/禁用密码盘
    // =====================================================================

    /** 被镜像的**原 COUI 拨盘**实例（我们替换掉的那个）。 */
    @Volatile
    private var pinMirrorKeypad: Any? = null

    /** 被镜像的 M3E 键盘。 */
    @Volatile
    private var pinMirrorKeyboard: M3EPinKeyboard? = null

    /** 有 PIN 键盘时才开启镜像（避免 hook 空转）。 */
    @Volatile
    private var pinMirrorActive = false

    /**
     * 【密码错误次数过多被锁定】。
     *
     * 用户实测：连续输错 PIN 被锁定后，ColorOS 原生会把密码盘整个藏起来，
     * 而我们替换出来的键盘照旧显示。根因是 OPPO 的"锁定"通过对
     * **COUIPasswordDial** 调 setVisibility(GONE) / setEnabled(false) 实现，
     * 而我们早就把它 removeView 了 —— 它再怎么被操作，我们的键盘都收不到，
     * 而 PIN 页其余部分（OPPO 的锁定提示）仍然显示在原位。
     *
     * 这里 hook framework 的 View.setVisibility / setEnabled，**只对本拨盘
     * 实例生效**（其余一律放行），把 OPPO 的意图原样同步到 M3E 键盘上。
     */
    private fun installPinStateMirrorHooks() {
        if (!m3ePinEnabled) return
        runCatching {
            val vis = View::class.java
                .getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
            vis.isAccessible = true
            hook(vis)
                .setId("pin_m3e_mirror_visibility")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (pinMirrorActive && chain.thisObject === pinMirrorKeypad) {
                        val v = chain.args.firstOrNull() as? Int
                        val kb = pinMirrorKeyboard
                        if (v != null && kb != null) {
                            kb.visibility = v
                            if (v == View.VISIBLE) kb.settleVisible() else kb.setInteractionEnabled(false)
                        }
                    }
                    chain.proceed()
                }
        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: mirror vis hook $it") }
        runCatching {
            val en = View::class.java
                .getDeclaredMethod("setEnabled", Boolean::class.javaPrimitiveType)
            en.isAccessible = true
            hook(en)
                .setId("pin_m3e_mirror_enabled")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (pinMirrorActive && chain.thisObject === pinMirrorKeypad) {
                        val on = chain.args.firstOrNull() as? Boolean
                        if (on != null) pinMirrorKeyboard?.setInteractionEnabled(on)
                    }
                    chain.proceed()
                }
        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: mirror enabled hook $it") }
        cseLog(Log.INFO, TAG, "pin_m3e: state mirror hooks installed")
    }

    /** 遍历当前全部已替换键盘（弱表快照，避免并发修改）。 */
    private fun forEachPinKeyboard(action: (M3EPinKeyboard, Any) -> Unit) {
        pinControllerKeyboards.entries.toList().forEach { (ctl, kb) ->
            runCatching { action(kb, ctl) }
        }
    }

    /**
     * 锁屏 PIN 的**种子色**调色板——由**锁屏壁纸**取色得到，全程缓存。
     *
     * 刻意**不读系统 dynamicColorScheme**：那套是"莫奈强调色"（运行时由
     * SystemUI 注入 framework attr），锁屏侧直接引它会跟系统主题互相打架，
     * 且我们拿不到 SystemUI 内部的 attr 解析结果。这里统一走
     * [MonetColors] 的种子色规范：壁纸 → 评分选 seed → CIELCh 派生全套角色。
     */
    @Volatile
    private var pinColorsCache: M3EPinColors? = null

    /**
     * 异步算一次种子色调色板（壁纸 IO 必须离主线程），算完回主线程注入。
     *
     * ## 种子色改用系统自己的 WallpaperColors
     *
     * 用户实证：壁纸的莫奈种子是蓝、强调色是紫，但 /自评出来的
     * 是绿——我们自己的 36 桶评分跟 Material Color Utilities 的 Score 并不
     * 等价（对彩度目标 48 的高斯偏好 + √面积权重，跟系统打分细节有差），
     * 会在蓝/绿（青色系附近）之间挑错。
     *
     * 而 SystemUI 的莫奈取色源头就是 **`WallpaperManager.getWallpaperColors()`**
     * （公开 API，API 27+）。这里直接拿它的 primary/secondary/tertiary，
     * 选彩度最高的那个当种子 —— 与系统莫奈同源，蓝就是蓝。
     * 取不到时才回退到自评位图，最后是莫奈默认蓝。
     */
    private fun loadPinColorsAsync(context: android.content.Context, onReady: (M3EPinColors) -> Unit) {
        val dark = isDarkMode(context)
        // 【深色模式】：缓存必须带 dark 键。缓存一旦算好就永久复用会
        // 系统切到深色模式后键盘/遮罩仍是浅色那套 tonal（tone 94），看起来
        // 就是"没做深色模式"。这里 dark 一变就整个重算。
        pinColorsCache?.let { if (it.dark == dark) { onReady(it); return } }
        cseLog(Log.INFO, TAG, "pin_m3e: colors (re)compute dark=$dark")
        Thread({
            var path = "none"
            var seed: Int? = null
            runCatching {
                val wm = android.app.WallpaperManager.getInstance(context)
                // ⓪ 系统锁屏取色（与系统莫奈同源，优先级最高）。
                // 优先 **primaryColor**（壁纸主导色，即用户说的"蓝色种子"），
                // 彩度不足才在三色里挑最有彩的——一律挑最高彩度，结果在
                // 这张壁纸上选中了局部的高彩绿色（裙子），而不是大面积青蓝背景。
                val wc = runCatching {
                    wm.getWallpaperColors(android.app.WallpaperManager.FLAG_LOCK)
                }.getOrNull() ?: runCatching {
                    wm.getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)
                }.getOrNull()
                if (wc != null) {
                    val candidates = listOf(
                        wc.primaryColor, wc.secondaryColor, wc.tertiaryColor
                    ).map { it?.toArgb() ?: 0 }
                        .filter { (it ushr 24) and 0xFF >= 200 }
                    val primary = candidates.firstOrNull()
                    seed = when {
                        primary != null && chromaOf(primary) >= 10.0 -> {
                            path = "wallpaperColors.primary"
                            primary
                        }
                        else -> candidates.maxByOrNull { chromaOf(it) }?.also {
                            path = "wallpaperColors.chromatic"
                        }
                    }
                }
                // ① 公开 API：getDrawable()（面积权重 0.85，壁纸取色偏大面积背景）
                if (seed == null) {
                    val d = runCatching { wm.getDrawable() }.getOrNull()
                    if (d != null) {
                        path = "getDrawable"
                        seed = MonetColors.seedFromBitmap(drawableToBitmap(d), 0.85)
                    }
                }
                // ② 反射 getDrawable(int which) 取锁屏壁纸（FLAG_LOCK = 2）
                if (seed == null) {
                    val lock = runCatching {
                        wm.javaClass.getMethod("getDrawable", Int::class.javaPrimitiveType)
                            .invoke(wm, 2) as? android.graphics.drawable.Drawable
                    }.getOrNull()
                    if (lock != null) {
                        path = "getDrawable(FLAG_LOCK)"
                        seed = MonetColors.seedFromBitmap(drawableToBitmap(lock), 0.85)
                    }
                }
                // ③ 反射 getBitmap()（老路径，最后兜底）
                if (seed == null) {
                    val bmp = runCatching {
                        wm.javaClass.getMethod("getBitmap").invoke(wm) as? android.graphics.Bitmap
                    }.getOrNull()
                    if (bmp != null) {
                        path = "getBitmap"
                        seed = MonetColors.seedFromBitmap(bmp, 0.85)
                    }
                }
            }
            val effective = seed ?: MonetColors.DEFAULT_SEED
            val usedFallback = seed == null
            // primary 直接取系统那份（与模块 UI「已激活」栏同源），
            // 键面/遮罩等容器色仍走种子色派生，取不到系统色才退回派生。
            val sysPrimary = systemMonetPrimary(context)
            val colors = M3EPinColors(effective, dark, sysPrimary)
            pinColorsCache = colors
            val deliver = {
                cseLog(
                    Log.INFO, TAG,
                    "pin_m3e: seed from wallpaper path=$path fallback=$usedFallback " +
                        "dark=$dark seed=#${Integer.toHexString(effective)}"
                )
                onReady(colors)
            }
            // 拿不到主线程 Handler 时也要把颜色送出去——否则键盘会一直停在
            // "取色还没回来"的缺省中性色上，看起来就是取色没生效。
            val h = mainHandlerOf()
            if (h != null) h.post(deliver) else deliver()
        }, "cse-pin-seed").start()
    }

    /**
     * 读系统动态取色的 primary。
     *
     * 模块 UI 首页「已激活」那一栏用的是 `MaterialTheme.colorScheme.primary`，
     * 即系统由壁纸生成的 dynamicColorScheme。用户要锁屏这三处的取色与它
     * 一致，那就**直接读同一份东西**，而不是拿种子色另算一套——另算的
     * 色相/彩度跟系统那套不是一回事，看着就是"取色不对 / 颜色太淡"。
     *
     * 这些是 framework 的 internal 资源（AOSP 定义在 core/res 里、由各家
     * overlay 塞入莫奈色），只能靠 getIdentifier 拿。深浅两套值由系统配置
     * 自己解析，跟着系统主题走，不用我们判 dark。
     */
    private fun systemMonetPrimary(context: android.content.Context): Int? {
        val r = context.resources
        for (name in arrayOf("system_primary", "system_accent1_400", "system_accent1_500")) {
            val id = r.getIdentifier(name, "color", "android")
            if (id == 0) continue
            val c = runCatching { r.getColor(id, null) }.getOrNull()
            if (c != null) {
                cseLog(Log.INFO, TAG, "pin_m3e: sys primary res=$name #${Integer.toHexString(c)}")
                return c
            }
        }
        return null
    }

    /** 像素彩度（CIELCh 的 C*），用于 WallpaperColors 三色里挑"最有彩色"。 */
    private fun chromaOf(argb: Int): Double {
        val lab = MonetColors.argbToLab(argb)
        return kotlin.math.hypot(lab[1], lab[2])
    }

    /**
     * Drawable → 采样 Bitmap（64×64 足够评分）。
     * BitmapDrawable 直接取源图；其余（ColorDrawable / ShapeDrawable …）画到画布。
     */
    private fun drawableToBitmap(d: android.graphics.drawable.Drawable): android.graphics.Bitmap? {
        return runCatching {
            if (d is android.graphics.drawable.BitmapDrawable) {
                d.bitmap?.let { return it }
            }
            val w = 64
            val h = 64
            if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(bmp)
                d.setBounds(0, 0, w, h)
                d.draw(c)
                bmp
            } else {
                // 纯色壁纸：铺满一张同色图即可让评分拿到色相。
                val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                bmp.eraseColor(0xFFFFFFFF.toInt())
                val c = android.graphics.Canvas(bmp)
                d.setBounds(0, 0, w, h)
                d.draw(c)
                bmp
            }
        }.getOrNull()
    }

    /** 切进密码盘——登记入场（真正开播等视图露出）+ 遮罩淡入。 */
    private fun onPinResumed(controller: Any) {
        val kb = pinControllerKeyboards[controller] ?: return
        // 无条件登记入场。原实现在 keyboard 尚未 attach 时直接 return，
        // 连 pendingAppear 都不置——冷启动 onResume 早于 attach 时入场信号
        // 彻底丢失。requestAppear 只置标志，未 attach 也安全；attach 后由
        // tickVisibility（OnPreDraw + 独立 watchdog 双驱动）消费。
        kb.requestAppear()
        if (!kb.isAttachedToWindow) return
        refreshPinColors(controller)
        // 滑回 PIN 页时容器常已重建，目标引用失效就重扫一次。
        ensurePinTintTargets(controller, kb)
    }

    /**
     * 每次进入密码盘都刷一次配色。
     *
     * 取色结果[pinColorsCache]是带 dark 键缓存的，但只在替换键盘时算过一次；
     * 系统切到深色模式后若不重算，键盘和遮罩会一直停在上次那套 tonal 上。
     * 内部命中缓存时会立即回调，几乎零开销。
     */
    private fun refreshPinColors(controller: Any) {
        val kb = pinControllerKeyboards[controller] ?: return
        loadPinColorsAsync(kb.context) { colors ->
            kb.setColors(colors)
            pinControllerScrims[controller]?.applyColors(colors)
            applyPinTint(controller, colors)
        }
    }

    // ===================== 取色热重载（壁纸 / 莫奈 / 主题变更） =====================

    /** 广播接收器只注册一次。 */
    private var pinColorHotReloadInstalled = false

    /**
     * 注册全局广播接收器：系统壁纸、莫奈取色、深浅主题一旦变更，锁屏密码盘 /
     * 遮罩 / 图案点阵的莫奈配色**立即重算并下发**，无需重启作用域。
     *
     * 用户反馈：改系统莫奈色调后，必须「重启系统界面」锁屏颜色才更新——根因是
     * [pinColorsCache] 只按 dark 键缓存、且无任何变更监听。这里挂监听补上这个缺口。
     */
    private fun installPinColorHotReload() {
        if (pinColorHotReloadInstalled) return
        pinColorHotReloadInstalled = true
        val ctx = hostAppContext() ?: run {
            cseLog(Log.WARN, TAG, "pin_m3e: hot-reload: no host context")
            return
        }
        val filter = android.content.IntentFilter().apply {
            // 壁纸 / 莫奈取色变更 → 强制全量重算。
            addAction(android.content.Intent.ACTION_WALLPAPER_CHANGED)
            // 深浅主题切换 → 仅当 dark 翻转时刷新（CONFIGURATION_CHANGED 抖动很多：
            // 旋转、语言切换都会触发，不能每次都重算）。
            addAction(android.content.Intent.ACTION_CONFIGURATION_CHANGED)
        }
        runCatching {
            ctx.registerReceiver(object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context?, intent: android.content.Intent?) {
                    val action = intent?.action ?: return
                    if (action == android.content.Intent.ACTION_CONFIGURATION_CHANGED) {
                        val nowDark = c?.let { isDarkMode(it) } ?: return
                        // 仅深色翻转才刷新（pinColorsCache.dark 即上次已知状态）。
                        if (pinColorsCache?.dark == nowDark) return
                    }
                    cseLog(Log.INFO, TAG, "pin_m3e: hot-reload colors on $action")
                    recomputePinColorsForAll()
                }
            }, filter)
            cseLog(Log.INFO, TAG, "pin_m3e: color hot-reload receiver registered")
        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: register receiver $it") }
    }

    /**
     * 清空缓存 → 异步重算 → 把新配色下发到**所有已挂载**的键盘、遮罩、图案渲染器。
     * 迭代前先复制一份，避免 WeakHashMap 在回调中并发改动。
     */
    private fun recomputePinColorsForAll() {
        // 强制重算：置空缓存，loadPinColorsAsync 才会越过 dark 命中重新取色。
        pinColorsCache = null
        val ctx = hostAppContext() ?: return
        loadPinColorsAsync(ctx) { colors ->
            val entries = ArrayList(pinControllerKeyboards.entries)
            for ((ctl, kb) in entries) {
                runCatching {
                    kb.setColors(colors)
                    pinControllerScrims[ctl]?.applyColors(colors)
                    applyPinTint(ctl, colors)
                }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: hotreload apply $it") }
            }
            // 图案页点阵一并刷新。
            patternRenderers.values.forEach { runCatching { it.applyColors(colors) } }
        }
    }

    /** 切走/解锁——整体上滑淡出 + 遮罩淡出。 */
    private fun onPinPaused(controller: Any) {
        val kb = pinControllerKeyboards[controller] ?: return
        // 只挡"已脱离窗口"的情形。刻意**不**用 isShown 拦截：OPPO 若先切页
        // （flipper GONE）再回调 onPause，isShown 会让上滑淡出永远不播。
        if (!kb.isAttachedToWindow) return
        kb.requestDisappear()
        pinControllerScrims[controller]?.fadeOut()
    }

    /**
     * 找遮罩的挂载容器。
     *
     * 实证（c17 dex）：
     *   · PasswordUnlockGestureLayout extends FrameLayout  ← 首选
     *   · OplusKeyguardFixedPinView → … → KeyguardInputView extends RelativeLayout
     *
     * 遮罩必须挂在 **FrameLayout** 系容器里：FrameLayout 的子 view 是层叠的，
     * 插到第 0 位即"垫底铺满"，完全不参与布局计算；而 RelativeLayout 虽然也
     * 不堆叠，但 PIN 页根本身带有其它定位规则，往里塞全屏子 view 风险更高。
     */
    /**
     * 找遮罩的**全屏宿主**——从键盘父容器向上，第一个"实测尺寸 ≥ 90%
     * 屏幕 且 自身无背景"的 ViewGroup 容器。
     *
     * 必须在 layout 完成后调用（attach 阶段全树尺寸都是 0），故由
     * `keyboard.post { … }` 驱动。遮罩画在该容器背景上：容器有多大遮罩就
     * 有多大（全屏），且 PIN↔指纹 两页都装在它里面 → 切指纹时遮罩不被
     * 一起带走，而是按 onHidden 淡出。
     */
    /**
     * 遮罩的**全屏宿主**（独立 view 插进去的容器）。
     *
     * 三条硬规则：
     *   ① **排除密码盘页本身**（类名含 KeyguardFixedPinView / KeyguardPinView
     *      / SecurityPin 等）。取"最外层全屏容器"仍然挂回了密码盘——因为
     *      PIN 页本身就是 MATCH_PARENT 全屏的。排除它才能拿到 PIN↔指纹 两页
     *      共同的父容器，遮罩才不会被切页带走。
     *   ② 只接受**可重叠容器**（FrameLayout / RelativeLayout）。往 LinearLayout
     *      里塞 MATCH_PARENT 子 view 会直接破坏 weight 布局。
     *   ③ 尺寸 ≥ 90% 屏幕，且取**最外层**的合格者。
     *
     * 必须在 layout 完成后调用（attach 阶段全树尺寸都是 0）。
     */
    private fun findScrimHost(from: View): ViewGroup? {
        val dm = from.resources.displayMetrics
        val minW = (dm.widthPixels * 0.9f).toInt()
        val minH = (dm.heightPixels * 0.9f).toInt()
        var cur: View = from
        var up = 0
        var best: ViewGroup? = null
        var fallback: ViewGroup? = null
        while (cur.parent is View && up < 20) {
            cur = cur.parent as View
            up++
            if (cur !is ViewGroup) continue
            if (!isOverlayContainer(cur)) continue
            if (cur.width < minW || cur.height < minH) continue
            fallback = cur
            if (isPinPage(cur)) continue
            best = cur      // 越靠外越优先（最后留下的就是最外层）
        }
        return best ?: fallback
    }

    /** 遮罩插入位置：容器 + 索引。 */
    private class ScrimSlot(val host: ViewGroup, val idx: Int)

    /**
     * 定位"密码面板 bar 的那层自驱模糊"，给出遮罩该插到哪。
     *
     * 搜索方向必须是**从键盘沿祖先链往上**。COS 那套自驱模糊是锁屏 / 控制
     * 中心 / 通知中心共用的组件（ViewBlurProxy 到处都在用），逆着全局去找
     * 撞上的很可能是控制中心那一份——遮罩就会糊到控制中心上。只走祖先链，
     * 拿到的必然是锁屏这一侧的。
     *
     * 命中后二选一，两种都保证"盖住模糊、被内容盖住"：
     *   · 模糊层本身是可重叠容器 → 插到它**内部第 0 位**。绘制顺序变成
     *     「模糊背景 → 遮罩 → 按钮/文本」，文本就不会被盖（用户明确要求）。
     *   · 模糊层是叶子（纯背景）→ 插到它**后面一位**。
     */
    private fun findBlurSlot(from: View): ScrimSlot? {
        // ① 先一路爬到 PIN 页。/就是从键盘往上第一层就命中了，
        //    结果遮罩被塞在**PIN 页内部**——切到指纹页时 PIN 页整体隐藏，
        //    遮罩跟着没（用户反馈"指纹界面依旧没有遮罩"），而且位次还跑到
        //    按钮/文本之后（"遮罩盖在按钮上层"）。必须从 PIN 页之外起搜。
        var cur: View = from
        var pin: View? = null
        var up = 0
        while (cur.parent is View && up < 14) {
            cur = cur.parent as View
            up++
            if (isPinPage(cur)) {
                pin = cur
                break
            }
        }
        // ② 从 PIN 页往上找第一个带模糊层的容器。
        var p: View = pin ?: from
        var up2 = 0
        while (p.parent is View && up2 < 14) {
            val parent = p.parent as View
            up2++
            // 撞上控制中心/通知中心那一侧立刻停——再往上就是共享区域了。
            if (isSharedChrome(parent)) return null
            if (parent is ViewGroup) {
                // **硬上界**：遮罩的位次永远不许超过 PIN 页在这一层里的位置。
                // 绘制顺序是 child 顺序，排在 PIN 页之前 = 在下层 = 绝不遮挡
                // 按钮和文本。这条比任何"找模糊层"的启发式都可靠。
                val limit = if (pin != null) indexOfChild(parent, pin) else -1
                var hit = -1
                for (i in 0 until parent.childCount) {
                    if (isBlurLayer(parent.getChildAt(i))) hit = i
                }
                if (hit >= 0) {
                    // 模糊层必须排在 PIN 页**之前**才谈得上"盖住它"；
                    // 若它排在 PIN 页之后（前景性质的模糊），老老实实把遮罩
                    // 压到 PIN 页之前——宁可被盖，也绝不盖住按钮和文本。
                    if (limit < 0 || hit < limit) {
                        val c = parent.getChildAt(hit)
                        if (c is ViewGroup && isOverlayContainer(c) && c.childCount > 0) {
                            // 插到它内部第 0 位：模糊背景 → 遮罩 → 它的内容
                            return ScrimSlot(c, 0)
                        }
                        return ScrimSlot(parent, hit + 1)
                    }
                    return ScrimSlot(parent, limit)
                }
                // 容器自己的 background 就是模糊（bar 本体）
                if (isBlurLayer(parent) && isOverlayContainer(parent) &&
                    parent.childCount > 0
                ) {
                    return ScrimSlot(parent, clampIdx(0, limit))
                }
            }
            p = parent
        }
        return null
    }

    /** 目标 view 在父容器 children 里的位置（-1 = 不是它的直接子 view）。 */
    private fun indexOfChild(parent: ViewGroup, target: View): Int {
        for (i in 0 until parent.childCount) {
            if (parent.getChildAt(i) === target) return i
        }
        return -1
    }

    /**
     * 把插入位次压到上界之内。
     * limit >= 0 时表示 PIN 页在这一层的位次：遮罩必须排在它**之前**，
     * 否则就是盖在按钮和文本上面。
     */
    private fun clampIdx(idx: Int, limit: Int): Int =
        if (limit >= 0) idx.coerceAtMost(limit) else idx.coerceAtLeast(0)


    /**
     * 是否属于"控制中心 / 通知中心 / 状态栏"那一侧的共享容器。
     * 这些容器与锁屏共用同一套自驱模糊组件，往上撞到它们就不能再走了。
     */
    private fun isSharedChrome(v: View): Boolean {
        val n = v.javaClass.name.lowercase()
        return n.contains("controlcenter") || n.contains("control_center") ||
            n.contains("notification") || n.contains("quicksettings") ||
            n.contains("quick_settings") || n.contains("qspanel") ||
            n.contains("qs_panel") || n.contains("shade") ||
            n.contains("status_bar") || n.contains("statusbar")
    }

    /**
     * 容器里第一个"内容层"的索引（内容 = 子树含我们的键盘）。
     * 遮罩绝不能插到它之后——那就是把按钮和文本盖住了。
     */
    private fun firstContentIndex(host: ViewGroup): Int {
        for (i in 0 until host.childCount) {
            kbProbeBudget = 0
            if (containsKeyboardView(host.getChildAt(i))) return i
        }
        return Int.MAX_VALUE
    }

    private fun containsKeyboardView(v: View, depth: Int = 0): Boolean {
        if (++kbProbeBudget > 200) return false
        if (v is M3EPinKeyboard) return true
        if (depth >= 6 || v !is ViewGroup) return false
        for (i in 0 until v.childCount) {
            if (containsKeyboardView(v.getChildAt(i), depth + 1)) return true
        }
        return false
    }

    /** 键盘探测的共享节点预算（防递归扫爆）。 */
    private var kbProbeBudget = 0

    /** 可以安全插入全屏子 view 的容器类型（垂直 LinearLayout 不行）。 */
    private fun isOverlayContainer(v: View): Boolean =
        v is FrameLayout || v is android.widget.RelativeLayout

    /** 是否"密码盘页"这一层（遮罩必须挂到它**外面**）。 */
    private fun isPinPage(v: View): Boolean {
        val n = v.javaClass.name
        return n.contains("KeyguardFixedPinView") ||
            n.contains("KeyguardPinView") ||
            n.contains("SecurityPin") ||
            n.contains("OplusKeyguardPin")
    }

    /** 模糊层探测的共享节点预算（单次调用上限，防止递归扫爆）。 */
    private var blurProbeBudget = 0

    /**
     * 定位"密码面板 bar"——即**直接包含 PIN 页的那个容器**。
     *
     * 用户实证：COS 密码界面本质是个 bar，bar 的 background 就是那层自驱模糊，
     * 遮罩只要插在 bar 里、内容（按钮/文本）之下即可。bar = PIN 页的父容器。
     * 沿键盘祖先链向上找 PIN 页，取其父即为 bar；找不到 PIN 页则退回键盘的
     * 直接父（已经足够在 bar 之内）。
     */
    private fun findBarContainer(from: View): ViewGroup? {
        var cur: View = from
        var pin: View? = null
        var up = 0
        while (cur.parent is View && up < 16) {
            cur = cur.parent as View
            up++
            if (isPinPage(cur)) { pin = cur; break }
            if (isSharedChrome(cur)) break
        }
        val bar = (pin?.parent as? ViewGroup) ?: (from.parent as? ViewGroup)
        return bar
    }

    /**
     * 找遮罩的**静止全屏宿主**——即 bar 的父级（PIN 页与指纹页的共同祖先
     * 之上、不会随 bouncer 上移的那一层）。
     *
     * 为什么要改：把遮罩挂在 `findBarContainer`（bar，PIN 页的直接父、会随
     * 密码盘一起上移）→ 遮罩"跟随密码盘移动"。本函数改挂到 bar 的父容器：bar
     * 自身会平移，但其父不动，于是遮罩静止、全屏、只按 alpha 淡入淡出；同时
     * PIN 页与指纹页都挂在它下面 → 切指纹时遮罩自然保持、不会消失。
     *
     * 搜索规则（从 bar.parent 起向上，撞到控制中心/通知那侧即停）：
     *   · 优先取 ≥90% 屏幕的可重叠容器（最外层）；
     *   · 落到任意可重叠容器都作兜底；
     *   · 实在没有就用 bar 本身（至少能显示，最差只是回到"跟随移动"）。
     */
    private fun findStationaryScrimHost(from: View): ViewGroup? {
        val dm = from.resources.displayMetrics
        val minW = (dm.widthPixels * 0.9f).toInt()
        val minH = (dm.heightPixels * 0.9f).toInt()
        val start = findBarContainer(from)?.parent as? View ?: from
        var cur: View = start
        var best: ViewGroup? = null
        var fallback: ViewGroup? = null
        var up = 0
        while (cur.parent is View && up < 20) {
            cur = cur.parent as View
            up++
            if (cur !is ViewGroup) continue
            if (isSharedChrome(cur)) break
            if (!isOverlayContainer(cur)) continue
            fallback = cur
            if (cur.width < minW || cur.height < minH) continue
            best = cur
        }
        return best ?: fallback ?: findBarContainer(from)
    }

    /**
     * 子树里是否存在"模糊层"（类名含 blur，含嵌在壁纸容器里的）。
     * 只往里找 4 层、单次 ≤240 节点，避免切页被拖慢。
     */
    private fun containsBlurView(v: View, depth: Int = 0): Boolean {
        if (++blurProbeBudget > 240) return false
        if (isBlurLayer(v)) return true
        if (depth >= 4 || v !is ViewGroup || v is M3EPinKeyboard) return false
        for (i in 0 until v.childCount) {
            if (containsBlurView(v.getChildAt(i), depth + 1)) return true
        }
        return false
    }

    /**
     * 是否"背景/模糊/压暗"性质的层。
     *
     * C17 实证（classes2/3.dex）：COS 的自驱模糊**不是一个叫 BlurView 的
     * 子 view**，而是由 `ViewBlurProxy` 把 `PlatformBlurDrawable` /
     * `COUIMaterialBlurEffect` 塞进某个 view 的 **background** 里。所以按
     * view 类名去找永远找不到——这就是 "完全没效果"的根因。
     * 这里两条路一起走：类名 或 背景 drawable 是模糊的。
     */
    private fun isBlurLayer(v: View): Boolean {
        val bg = v.background
        if (bg != null && isBlurDrawable(bg)) return true
        val n = v.javaClass.name.lowercase()
        return n.contains("blur") || n.contains("wallpaper") ||
            n.contains("scrim") || n.contains("dim") ||
            n.contains("backdrop") || n.contains("glass") ||
            n.contains("frosted")
    }

    /**
     * 背景 drawable 是不是模糊类。drawable 常被 Inset/Layer 包几层，
     * 逐层剥开最多 4 层再判，别被包装壳骗过去。
     */
    private fun isBlurDrawable(d: android.graphics.drawable.Drawable): Boolean {
        var cur: android.graphics.drawable.Drawable? = d
        var guard = 0
        while (cur != null && guard++ < 4) {
            if (cur.javaClass.name.contains("blur", true) ||
                cur.javaClass.name.contains("material", true)
            ) return true
            cur = when (cur) {
                is android.graphics.drawable.InsetDrawable -> cur.drawable
                is android.graphics.drawable.LayerDrawable ->
                    if (cur.numberOfLayers > 0) cur.getDrawable(0) else null
                else -> null
            }
        }
        return false
    }

    /** 回收遮罩（PIN 页销毁 / 重复替换时用），绝不留孤儿色块。 */
    private fun removeScrimFor(controller: Any) {
        val s = pinControllerScrims.remove(controller) ?: return
        // 同步停掉跟手驱动器，避免孤立的 Choreographer 帧循环写已移除的遮罩。
        runCatching { pinControllerScrimDrivers.remove(controller)?.stop() }
        runCatching { (s.parent as? ViewGroup)?.removeView(s) }
            .onFailure { cseLog(Log.WARN, TAG, "pin_m3e: scrim remove failed $it") }
    }

    /**
     * 挂"遮罩守卫"——bar 子 view 一旦变化（COS 模糊层延迟登场就是 addView
     * 一个模糊 child），立即把遮罩重新挪到它之后。
     *
     * 关键：用**保留式** OnHierarchyChangeListener——先把 OPPO 可能已设的监听
     * 存起来，我们的回调里先 delegate 给它，再跑自己的重排。绝不直接 setXxx
     * 覆盖掉 OPPO 的监听（那会破坏 COS 自身逻辑）。
     */
    private fun attachScrimGuard(host: ViewGroup, scrim: M3EPinScrim) {
        // 反射取 OPPO 可能已设的监听（当前编译 SDK 的 android.jar 未暴露该
        // public 方法，反射绕开编译期可见性，且运行期真机 ViewGroup 必有它）。
        val existing = runCatching {
            val m = ViewGroup::class.java.getMethod("getOnHierarchyChangeListener")
            m.invoke(host) as? ViewGroup.OnHierarchyChangeListener
        }.getOrNull()
        host.setOnHierarchyChangeListener(
            object : ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: View?, child: View?) {
                    existing?.onChildViewAdded(parent, child)
                    if (parent === host) repositionScrim(scrim)
                }

                override fun onChildViewRemoved(parent: View?, child: View?) {
                    existing?.onChildViewRemoved(parent, child)
                    if (parent === host) repositionScrim(scrim)
                }
            }
        )
        // 延时兜底：模糊层可能嵌在子容器里（宿主级监听收不到 child 变化），
        // 多跑几轮 postDelayed 覆盖晚加载窗口（bouncer 入场动画期 < 3s）。
        for (d in longArrayOf(120, 400, 800, 1500, 3000)) {
            host.postDelayed({ repositionScrim(scrim) }, d)
        }
    }

    /**
     * 把遮罩放到"模糊层之后、内容层之前"。
     *   · 模糊层是 bar 的**自身 background** → 子 view 永远在 background 之上，
     *     遮罩留在 idx 0 即可（不动）。
     *   · 模糊层是 bar 的**后插入 child** → 把它之后、内容之前的位置给遮罩。
     *   找不到模糊层则保守停在 idx 0（被盖住也绝不盖 UI）。
     */
    private fun repositionScrim(scrim: M3EPinScrim) {
        runCatching {
            val host = scrim.parent as? ViewGroup ?: return@runCatching
            val cur = host.indexOfChild(scrim)
            if (cur < 0) return@runCatching
            // bar 自身 background 就是模糊（最常见）→ 子 view 必在其上，无需动。
            if (isBlurLayer(host)) return@runCatching
            var target = 0
            for (i in 0 until host.childCount) {
                if (isBlurLayer(host.getChildAt(i))) { target = i + 1; break }
            }
            // 硬上界：绝不盖住按钮 / 文本（内容层在 host 里的位置）。
            val contentIdx = firstContentIndex(host)
            if (target > contentIdx) target = contentIdx
            if (target < 0) target = 0
            if (target == cur) return@runCatching
            host.removeView(scrim)
            host.addView(
                scrim, target,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            cseLog(
                Log.INFO, TAG,
                "pin_m3e: scrim repositioned from=$cur to=$target " +
                    "host=${host.javaClass.simpleName}"
            )
        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: scrim reposition $it") }
    }

    /**
     * 完整打印 bar 子树结构，供"遮罩仍被盖"时精确定位。
     * 每个 child 标注：B=识别为模糊层 / K=子树含键盘 / bg=自带背景类名 /
     * Z=elevation / idx=位次。祖先链同理。
     */
    private fun dumpScrimContext(
        host: ViewGroup, scrim: M3EPinScrim, keyboard: M3EPinKeyboard, insertedIdx: Int
    ) {
        runCatching {
            val children = (0 until host.childCount).map { i ->
                val c = host.getChildAt(i)
                val b = if (isBlurLayer(c)) "B" else "-"
                kbProbeBudget = 0
                val k = if (containsKeyboardView(c)) "K" else "-"
                val bg = c.background?.javaClass?.simpleName ?: "-"
                "$b$k[$i]${c.javaClass.simpleName}(Z=${c.elevation.toInt()},bg=$bg)"
            }.joinToString(" | ")
            val chain = ArrayList<String>()
            var walk: View = keyboard
            for (s in 0 until 14) {
                walk = (walk.parent as? View) ?: break
                val b = if (isBlurLayer(walk)) "B" else "-"
                chain.add(
                    "$b${walk.javaClass.simpleName}(Z=${walk.elevation.toInt()}," +
                        "bg=${walk.background?.javaClass?.simpleName ?: "-"})"
                )
                if (isSharedChrome(walk)) {
                    chain.add("<shared-chrome-STOP>")
                    break
                }
            }
            cseLog(
                Log.INFO, TAG,
                "pin_m3e: scrim tree host=${host.javaClass.simpleName} " +
                    "inserted=$insertedIdx children=[$children] " +
                    "chain=[${chain.joinToString(" > ")}]"
            )
        }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: scrim dump $it") }
    }

    // =====================================================================
    // 锁图标 + "上滑使用指纹解锁" 提示文本跟随莫奈取色
    // =====================================================================

    /** 控制器 → 需要着色的控件（锁图标 ImageView / 提示文本 TextView）。 */
    private val pinTintTargets = java.util.HashMap<Any, ArrayList<View>>()

    /** 每个 view 上一次真正写进去的颜色（用于跳过无变化帧）。 */
    private val pinTintApplied = java.util.HashMap<View, Int>()

    /** 逐帧守卫句柄（root + 监听），用于页面销毁时精确摘掉。 */
    private class TintGuard(
        val root: View,
        val listener: ViewTreeObserver.OnPreDrawListener
    )

    /** 控制器 → 逐帧守卫。 */
    private val pinTintGuards = java.util.HashMap<Any, TintGuard>()

    /**
     * 摘掉守卫。
     * @param clearTargets 是否连目标引用一起清——PIN 页销毁时才需要，
     *   单纯"帧数用尽"时保留，省得下次进页又重扫一遍。
     */
    private fun releaseTintGuard(controller: Any, clearTargets: Boolean = true) {
        pinTintGuards.remove(controller)?.let { g ->
            runCatching {
                if (g.root.viewTreeObserver.isAlive) {
                    g.root.viewTreeObserver.removeOnPreDrawListener(g.listener)
                }
            }
        }
        if (clearTargets) {
            pinTintTargets.remove(controller)?.forEach { pinTintApplied.remove(it) }
        }
    }

    /**
     * 扫描 bouncer 容器（PIN 页与指纹页的共同父容器）里的目标控件。
     *
     * 目标：
     *   · **文本**：TextView 且文本含"指纹"/"上滑"/"fingerprint"；
     *   · **图标**：ImageView 且资源 id 名含 lock / fingerprint。
     *
     * 刻意**不展开 M3EPinKeyboard 子树**——键盘有自己的 tonal 配色，
     * 别把 OPPO 的着色规则套到我们自己的按钮上。
     */
    private fun scanPinTintTargets(from: View): ArrayList<View> {
        val out = ArrayList<View>()
        val dump = ArrayList<String>()
        val base = findBouncerContainer(from)
        // 锁图标可能不在 PIN 页的父容器里（它在更外层的锁屏根布局上，
        // 与 bouncer 是兄弟）。先在 bouncer 容器里扫，扫不到再往外扩一层。
        var root = base
        var up = 0
        var probe = scanTintLevel(base, out, dump)
        while (probe.hits == 0 && up < 2) {
            val parent = root.parent as? View ?: break
            root = parent
            up++
            out.clear()
            dump.clear()
            probe = scanTintLevel(root, out, dump)
        }
        // 诊断清单：一眼看清都有哪些候选、哪个被选中（大写 = 命中）。
        cseLog(
            Log.INFO, TAG,
            "pin_m3e: tint scan root=${root.javaClass.simpleName} up=$up " +
                "visited=${probe.visited} hits=${out.size} [${
                    dump.take(40).joinToString(" | ")
                }]"
        )
        return out
    }

    /** 单层扫描结果。 */
    private class TintScan(val hits: Int, val visited: Int)

    private fun scanTintLevel(
        root: View,
        out: ArrayList<View>,
        dump: ArrayList<String>
    ): TintScan {
        var hits = 0
        var visited = 0
        val q = java.util.ArrayDeque<View>()
        q.add(root)
        while (q.isNotEmpty() && visited < 400) {
            val v = q.poll() ?: break
            visited++
            when {
                v is M3EPinKeyboard -> Unit
                v is android.widget.TextView -> {
                    val txt = v.text?.toString() ?: ""
                    val hit = txt.contains("指纹") || txt.contains("上滑") ||
                        txt.contains("fingerprint", true) ||
                        txt.contains("slide", true) || txt.contains("swipe", true) ||
                        idEntryNameOf(v).contains("lock", true)
                    if (hit) {
                        out.add(v)
                        hits++
                        dump.add("TV#${idEntryNameOf(v)}:[$txt]")
                    } else if (txt.isNotEmpty() && dump.size < 40) {
                        dump.add("tv#${idEntryNameOf(v)}:[$txt]")
                    }
                }
                v is android.widget.ImageView -> {
                    val idName = idEntryNameOf(v)
                    // 尺寸门槛降到 20dp。
                    // 仍然刻意不认纯 ic_ 前缀：状态栏那排小图标不能被一起染掉。
                    val big = v.width >= 20.dpToPx(v) || v.height >= 20.dpToPx(v)
                    val hit = big && isLockish(idName)
                    if (hit) {
                        out.add(v)
                        hits++
                        dump.add("IV#${idName}(${v.width}x${v.height})")
                    } else if (dump.size < 40) {
                        dump.add("iv#${idName}(${v.width}x${v.height})")
                    }
                }
                else -> {
                    // OPPO 的锁图标常常**不是 ImageView**，而是自制 View
                    // （OplusLockIconView 之类），上面两个分支都吃不下它。
                    // 必须卡死尺寸上限（96dp）：否则 id 名含 keyguard 的
                    // **全屏容器**也会被当成锁图标收进来，一染就是整屏变色。
                    val idName = idEntryNameOf(v)
                    val small = v.width <= 96.dpToPx(v) && v.height <= 96.dpToPx(v)
                    val desc = v.contentDescription?.toString() ?: ""
                    if (small && (isLockish(idName) ||
                            desc.contains("锁") || desc.contains("lock", true))
                    ) {
                        out.add(v)
                        hits++
                        dump.add("V#${idName}:${v.javaClass.simpleName}(${v.width}x${v.height})")
                    } else if (dump.size < 40 && idName.isNotEmpty() && small) {
                        dump.add("v#${idName}:${v.javaClass.simpleName}")
                    }
                }
            }
            if (v is ViewGroup && v !is M3EPinKeyboard) {
                for (i in 0 until v.childCount) q.add(v.getChildAt(i))
            }
        }
        return TintScan(hits, visited)
    }

    /** 内部：dp → px。 */
    private fun Int.dpToPx(v: View): Int =
        (this * v.resources.displayMetrics.density).toInt()

    /**
     * id 名是否像"锁 / 指纹 / 锁屏"语义的控件。
     * 不认裸 ic_ 前缀（那会把状态栏图标全卷进来）。
     */
    private fun isLockish(id: String): Boolean {
        if (id.isEmpty()) return false
        return id.contains("lock", true) || id.contains("fingerprint", true) ||
            id.contains("finger", true) || id.contains("keyguard", true) ||
            id.contains("security", true) || id.contains("biometric", true)
    }

    /** 给自制 View 里的 ImageView 逐个上滤镜（不受尺寸门槛限制）。 */
    private fun tintImageViewsInside(v: View, c: Int, depth: Int = 0) {
        if (depth > 3 || v !is ViewGroup) return
        for (i in 0 until v.childCount) {
            val k = v.getChildAt(i)
            if (k is android.widget.ImageView) {
                runCatching { k.setColorFilter(c, android.graphics.PorterDuff.Mode.SRC_IN) }
            } else if (k is ViewGroup) {
                tintImageViewsInside(k, c, depth + 1)
            }
        }
    }

    /**
     * 找 bouncer 容器：向上找到 PIN 页，返回**它的父容器**——PIN 页与指纹页
     * 是兄弟，都在 flipper/容器里，扫父容器才能同时覆盖两页的控件。
     */
    private fun findBouncerContainer(from: View): View {
        var cur: View = from
        var up = 0
        while (cur.parent is View && up < 20) {
            cur = cur.parent as View
            up++
            if (isPinPage(cur)) return (cur.parent as? View) ?: cur
        }
        return findScrimHost(from) ?: from
    }

    /** view 的资源 id 名（拿不到就返回空串）。 */
    private fun idEntryNameOf(v: View): String {
        val id = v.id
        if (id == View.NO_ID || id == 0) return ""
        return runCatching { v.resources.getResourceEntryName(id) }.getOrDefault("")
    }

    /**
     * 逐帧守卫：OPPO 在切页/重建时会把文本和图标颜色**改回去**，
     * 只在扫描那一次着色等于白做。这里在 bouncer 容器上挂 OnPreDraw，
     * 每帧比对"当前颜色 vs 目标色"，不一致才写——颜色没变就完全不
     * invalidate，不会陷进 invalidate→preDraw→invalidate 的死循环。
     *   · 文本：读 currentTextColor 直接比，OPPO 改回白色立刻纠正；
     *   · 图标：读不出色值，用"滤镜被清空"+"目标色已变"两个信号判断。
     */
    private fun pinTintGuardTick(controller: Any) {
        val colors = pinColorsCache ?: return
        val targets = pinTintTargets[controller] ?: return
        val c = colors.accent
        for (v in targets) {
            runCatching {
                when (v) {
                    is android.widget.TextView -> {
                        val cur = runCatching { v.textColors.defaultColor }.getOrDefault(0)
                        if (cur != c) {
                            v.setTextColor(c)
                            pinTintApplied[v] = c
                        }
                    }
                    is android.widget.ImageView -> {
                        if (v.colorFilter == null || pinTintApplied[v] != c) {
                            v.setColorFilter(c, android.graphics.PorterDuff.Mode.SRC_IN)
                            pinTintApplied[v] = c
                        }
                    }
                    else -> {
                        // 自制 View（OPPO 的锁图标）：给背景染色 + 给内部的
                        // ImageView 上滤镜。每帧都做会太重，故只在颜色变化时
                        // 执行一次（pinTintApplied 记录）。
                        if (pinTintApplied[v] != c) {
                            runCatching { v.background?.setTint(c) }
                            tintImageViewsInside(v, c)
                            pinTintApplied[v] = c
                        }
                    }
                }
            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: tint $it") }
        }
    }

    /**
     * 应用着色：
     *   浅色模式 → 深色调（on-surface tone 10）
     *   深色模式 → 浅色调（on-surface tone 95）
     */
    private fun applyPinTint(controller: Any, colors: M3EPinColors) {
        val targets = pinTintTargets[controller] ?: return
        val c = colors.accent
        targets.forEach { v ->
            runCatching {
                when (v) {
                    is android.widget.TextView -> v.setTextColor(c)
                    is android.widget.ImageView ->
                        v.setColorFilter(c, android.graphics.PorterDuff.Mode.SRC_IN)
                    else -> {
                        runCatching { v.background?.setTint(c) }
                        tintImageViewsInside(v, c)
                    }
                }
                pinTintApplied[v] = c
            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: tint $it") }
        }
    }

    /** 目标失效（视图重建）时重扫一次，并挂上逐帧守卫。 */
    private fun ensurePinTintTargets(controller: Any, kb: M3EPinKeyboard) {
        val list = pinTintTargets[controller]
        if (list != null && list.any { it.isAttachedToWindow }) return
        val scanned = scanPinTintTargets(kb)
        pinTintTargets[controller] = scanned
        cseLog(
            Log.INFO, TAG,
            "pin_m3e: tint targets=${scanned.size} " +
                scanned.joinToString(",") { "${it.javaClass.simpleName}#${idEntryNameOf(it)}" }
        )
        if (scanned.isEmpty()) return
        if (!pinTintGuards.containsKey(controller)) {
            val root = runCatching { findBouncerContainer(kb) }.getOrNull()
            if (root != null && root.viewTreeObserver.isAlive) {
                val listener = object : ViewTreeObserver.OnPreDrawListener {
                    // 只跑有限帧（约 30s @60fps）：颜色稳定后就不必再打扰，
                    // 但目标引用留着，下次进页不必重扫。
                    private var ticks = 0
                    override fun onPreDraw(): Boolean {
                        ticks++
                        if (ticks > 1800) {
                            releaseTintGuard(controller, clearTargets = false)
                            return true
                        }
                        pinTintGuardTick(controller)
                        return true
                    }
                }
                root.viewTreeObserver.addOnPreDrawListener(listener)
                pinTintGuards[controller] = TintGuard(root, listener)
            }
        }
        pinColorsCache?.let { applyPinTint(controller, it) }
    }

    private fun findPinRootView(from: View): View? {        var cur = from
        var up = 0
        var gesture: View? = null
        var pinPage: View? = null
        var frame: View? = null
        var top: View? = null
        while (cur.parent is View && up < 12) {
            cur = cur.parent as View
            up++
            top = cur
            val name = cur.javaClass.name
            if (gesture == null && cur is FrameLayout && name.contains("GestureLayout")) {
                gesture = cur
            }
            if (frame == null && cur is FrameLayout) frame = cur
            if (pinPage == null &&
                (name.contains("KeyguardFixedPinView") ||
                    name.contains("KeyguardPinView") ||
                    name.contains("PasswordUnlock") ||
                    name.contains("SecurityContainer") ||
                    name.contains("Bouncer"))
            ) pinPage = cur
        }
        // 有两个致命点——
        //   ① 只认 GestureLayout / KeyguardFixedPinView，都找不到就返回 null，
        //      遮罩根本不会被 addView（"遮罩没有生效"的直接原因）；
        //   ② 即使找到了 GestureLayout（**最外层**），遮罩插在其 index 0 会被
        //      它内部那层不透明的内容容器整个盖住，依旧看不见。
        //
        // 正确位置是**最靠近键盘的那层 FrameLayout**（OPPO 布局里的"内容
        // 容器"）：它的直接子 view 只有承载 PIN 内容的 LinearLayout，后者
        // 背景透明，遮罩垫在它下面就能透出来；而键盘自己排在遮罩之后绘制，
        // 自然压在色块之上。
        //
        // 兜底链：最靠近的 FrameLayout → GestureLayout → PIN 页 → 最顶层容器。
        return frame ?: gesture ?: pinPage ?: (top as? ViewGroup)
    }

    private fun pinMaxEntryLength(controller: Any): Int =
        (callPinMethod(controller, "getMaxEntryLength") as? Int) ?: 4

    /**
     * 找无参方法：先在 public（含继承）里找，找不到再沿父类链翻 declared
     * ——OPPO 侧这些生命周期方法可能是 protected，getMethod 直接拿不到。
     */
    private fun findNoArgMethod(cls: Class<*>, name: String): Method? {
        cls.methods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }?.let { return it }
        var c: Class<*>? = cls
        while (c != null) {
            val m = c.declaredMethods.firstOrNull {
                it.name == name && it.parameterTypes.isEmpty() &&
                    !java.lang.reflect.Modifier.isAbstract(it.modifiers)
            }
            if (m != null) {
                m.isAccessible = true
                return m
            }
            c = c.superclass
        }
        return null
    }

    private fun replacePinKeypadIfNeeded(controller: Any) {
        // 取 COUI 键盘（dial 变体为 COUIPasswordDial；lockview 变体为 NumericKeyboardWidget，
        // 二者同为 COUI 体系，一并替换）
        val keypad = callPinMethod(controller, "getKeyboardWidget") as? View ?: return
        val kname = keypad.javaClass.name
        if (!kname.contains("COUIPasswordDial") && !kname.contains("NumericKeyboardWidget")) return
        if (pinProcessedWidgets.contains(keypad)) return
        // 登记 controller / 原生 keypad，供开关热重载的即时重挂与还原。
        pinControllersSeen.add(controller)
        pinKeypadByController[controller] = keypad
        // v433b：借 keypad 的 context 确保热重载接收器注册上（早期安装时
        // 宿主 context 可能拿不到，这里是可靠时机）。
        installM3eConfigHotReload(keypad.context)

        // 按控制器类名分流——可变长 PIN（OplusKeyguardPinViewController，
        // entry 在 EditInputWidget.securityEditText 里，带确认键）与
        // 固定 PIN（FixedPin，entry 在控制器里，满格自动验证）两种模式。
        val variable = controller.javaClass.name ==
            "com.oplus.keyguard.security.view.OplusKeyguardPinViewController"

        val parent = keypad.parent as? ViewGroup ?: return
        val idx = parent.indexOfChild(keypad)
        if (idx < 0) return
        val lp = keypad.layoutParams ?: return
        pinProcessedWidgets.add(keypad)

        // COUI 点阵置 GONE：保留在视图树内，控制器的 enabled/reset/setCode 路径
        // 继续有效；M3E 键盘自带点阵，视觉上取而代之。
        // **保存引用**。用户实证：滑到指纹页再滑回来，OPPO 会把它的
        // 原生点阵重新 setVisibility(VISIBLE)——图里出现两行圆点。所以每次
        // 我们的键盘露出时（onShown）都要再按一次 GONE。
        // （可变长 PIN 控制器没有该组件 → null。）
        val couiDots = if (variable) null else
            callPinMethod(controller, "getPinSimpleLockInputWidget") as? View
        couiDots?.visibility = View.GONE

        // （可变长 PIN）：COS 密码栏 = EditInputWidget（COUIEditText 圆点
        // + 眼睛开关 + pwdInputLayout 药丸），右上角确认箭头 = kgdSecurityOk。
        // 类原生形态没有这些：指示器由 M3E 键盘自带点阵按类原生规范呈现，
        // 确认键移到键盘右下角（0 的右边）。二者全部隐藏，EditText 保留在
        // 树内作为 entry 数据源（appendOrInsert / getEntry / TextWatcher 都在它上面）。
        val editWidget: Any? = if (variable) {
            runCatching { callPinMethod(controller, "getEditInputWidget") }.getOrNull()
        } else null

        /** 可变长 PIN 的 entry 读取（EditInputWidget.getEntry）。 */
        fun editEntryString(): String =
            (editWidget?.let { runCatching { callPinMethod(it, "getEntry") }.getOrNull() }
                as? CharSequence)?.toString() ?: ""

        /** 可变长 PIN 的退格：直接删 editable 末位（控制器的 onDeleteClick 是空实现）。 */
        fun editDeleteLast() {
            val et = editWidget
                ?.let { runCatching { callPinMethod(it, "getSecurityEditText") }.getOrNull() }
                as? android.widget.EditText ?: return
            runCatching {
                val editable = et.editableText ?: return@runCatching
                val sel = et.selectionStart
                if (sel in 1..editable.length) editable.delete(sel - 1, sel)
                else if (editable.isNotEmpty()) editable.delete(editable.length - 1, editable.length)
            }
        }

        //
        // 【尺寸恢复】：
        // 在这里把键盘宽高"钉死"成拨盘实测尺寸，再让内部按高度反算键
        // 边长 → 键被压缩，用户反馈「尺寸也变了」。而 attach 阶段量出来的
        // dial 高度本身也不可靠（视图还没 layout，只能靠主动 measure 猜）。
        //
        // 回到 **直接沿用拨盘 LayoutParams 的宽高原值**，键边长恒由
        // 宽度决定。原值可以是 MATCH_PARENT(-1) / WRAP_CONTENT(-2) / 固定 px，
        // 都是合法 LayoutParams 值；绝不能用 maxOf(…, 0) 把 -1/-2 抹成 0。
        // 高度膨胀只在 M3EPinKeyboard.onMeasure 里靠"压缩指示器行"缓解，
        // 按钮尺寸一律不参与妥协。
        val dialW = lp.width
        val dialH = lp.height
        val newLp = if (lp is LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams(dialW, dialH).apply {
                setMargins(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin)
                weight = lp.weight
                gravity = lp.gravity
            }
        } else if (lp is ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams(dialW, dialH).apply {
                setMargins(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin)
            }
        } else {
            ViewGroup.LayoutParams(dialW, dialH)
        }

        val maxLen = if (variable) 0 else pinMaxEntryLength(controller)
        // v416b：可变长 PIN 的 entry 由键盘**自管**（最可靠，点阵即时反映输入）。
        // COS 的 EditInputWidget 仅作为验证镜像（appendOrInsert / getEntry），
        // 不作为点阵数据源——直接读 getEntry 的链路脆弱、易不同步。
        val entryBuf = StringBuilder()
        // 6 位 PIN 满格自动验证（OPPO 六位拨盘无确认键，onNumberClick 满格即
        // verifyPasswordAndUnlock）对应 LineageOS 24 的
        // updateAutoConfirmationState(autoConfirm && pinLength == 6) → 指示器
        // 走 PinShapeHintingView 形状形态；其他位数走 PasswordTextView 文本形态。
        // 可变长 PIN：maxLen=0 → 明文→圆点形态，带确认键
        // （底行 [退格, 0, 确认]，与类原生 keyguard_pin_view.xml 一致）。
        val keyboard = M3EPinKeyboard(parent.context, maxLen, withConfirm = variable).apply {
            onDigit = { d ->
                if (variable) {
                    // 自管 entry：先入本地 buffer 驱动点阵（即时、零依赖），
                    // 再镜像进 COS EditInputWidget 供 verifyPasswordAndUnlock 校验。
                    entryBuf.append(d)
                    runCatching {
                        editWidget?.let { callPinMethod(it, "appendOrInsert", d.toString()) }
                    }
                    syncEntry(entryBuf.toString())
                } else {
                    callPinMethod(controller, "onNumberClick", d)
                    // 双保险：正常情况下 setEntry hook 已驱动；控制器若未触发
                    // setEntry（如样式差异）时这里兜底同步。
                    syncEntry(pinEntryString(controller))
                }
            }
            onDelete = {
                if (variable) {
                    if (entryBuf.isNotEmpty()) entryBuf.deleteCharAt(entryBuf.length - 1)
                    editDeleteLast()
                    syncEntry(entryBuf.toString())
                } else {
                    callPinMethod(controller, "onDeleteClick")
                    syncEntry(pinEntryString(controller))
                }
            }
            onConfirm = {
                if (variable) {
                    // 与 kgdSecurityOk 原点击完全同款：verifyPasswordAndUnlock。
                    // 但 verifyPasswordAndUnlock 读 getEntry() = securityEditText.getText()，
                    // 故确认前先把完整 entry 全量同步进控件（双保险，避免 editable
                    // 被 OPPO 重置后内容与 entryBuf 不一致导致校验失败）。
                    runCatching {
                        val et = editWidget
                            ?.let { runCatching { callPinMethod(it, "getSecurityEditText") }.getOrNull() }
                            as? android.widget.EditText
                        et?.setText(entryBuf.toString())
                        callPinMethod(controller, "verifyPasswordAndUnlock")
                    }
                    // 不立即清空——错误密码由 COS 的
                    // resetPasswordText 链路驱动（installPinWrongPasswordHook →
                    // playWrongFeedback：指示器逐渐淡出 + 按键错误波浪）。
                    // 这里只起兜底轮询（60ms 间隔）：
                    //   · COS 侧 editable 被清空（校验失败）→ 补播一次错误
                    //     反馈（playWrongFeedback 内部 1.5s 去重，防与 hook 双播）；
                    //   · 键盘已退场（dismissing / 不可见 / 已下树）→ 收手
                    //     （校验成功正在解锁，绝不能误播错误波浪）；
                    //   · 2.5s 仍无任何信号 → 按 行为强制清空，防极端
                    //     ROM 差异下指示器卡住。
                    val kb = this@apply
                    val watchdog = object : Runnable {
                        val startedAt = android.os.SystemClock.uptimeMillis()
                        override fun run() {
                            if (!kb.isAttachedToWindow) return
                            if (!kb.isShown || kb.alpha <= 0.05f || kb.isDismissing()) return
                            if (editEntryString().isEmpty()) {
                                kb.playWrongFeedback()
                                return
                            }
                            if (android.os.SystemClock.uptimeMillis() - startedAt > 2500L) {
                                entryBuf.setLength(0)
                                kb.syncEntry("")
                                return
                            }
                            kb.postDelayed(this, 60L)
                        }
                    }
                    kb.postDelayed(watchdog, 60L)
                }
            }
        }
        pinControllerKeyboards[controller] = keyboard
        // 错误密码链路（COS resetPasswordText，见
        // installPinWrongPasswordHook）触发 playWrongFeedback 时，先回调它
        // 清空自管 entryBuf，再淡出指示器——数据源与视觉同步归零。
        if (variable) keyboard.onExternalReset = { entryBuf.setLength(0) }

        // 登记状态镜像目标（OPPO 后续对原拨盘的可见性/可用性操作，
        // 原样同步到我们的键盘上——输错次数过多被锁定时会用它藏密码盘）。
        pinMirrorKeypad = keypad
        pinMirrorKeyboard = keyboard
        pinMirrorActive = true

        parent.removeView(keypad)
        parent.addView(keyboard, idx, newLp)

        // 沿用拨盘内边距（padding 是 view 自身属性，不随 LayoutParams 继承）。
        keyboard.setPadding(
            keypad.paddingLeft, keypad.paddingTop,
            keypad.paddingRight, keypad.paddingBottom
        )
        keyboard.adoptMetrics(dialW, dialH)
        // 类原生：定长 PIN 无输入时退格键不显示（updateAutoConfirmationState）；
        // 可变长 PIN 的退格 + 确认常驻（见 M3EPinKeyboard.syncEntry / init）。
        if (!variable) keyboard.setDeleteVisible(false, animated = false)

        // 用键盘 OnPreDraw 逐帧压制（OPPO 滑回 PIN 页时会把
        // 它重新 VISIBLE，onShown 里按一次 GONE 会输给它的时序）。
        // 固定 PIN：压制原生点阵 PinSimpleLockInputWidget；可变长 PIN：压制
        // COS 密码栏（editWidget）+ 右上角确认箭头（okView），见下方 variable 块。
        if (!variable) keyboard.suppressView = couiDots

        // （可变长 PIN）：隐藏 COS 密码栏与右上角确认箭头（见上注释），
        // 并挂 TextWatcher 反向同步——editable 的任何变化（键盘输入、退格、
        // 错误重置、指纹失败清空）统一经 afterTextChanged 驱动 M3E 点阵，
        // 与固定 PIN 的 setEntry hook 完全对等。
        if (variable) {
            val editView = editWidget as? View
            editView?.visibility = View.GONE
            var okView: View? = null
            runCatching {
                var c: Class<*>? = controller.javaClass
                while (c != null) {
                    val f = c.declaredFields.firstOrNull { it.name == "kgdSecurityOk" }
                    if (f != null) {
                        f.isAccessible = true
                        okView = f.get(controller) as? View
                        break
                    }
                    c = c.superclass
                }
            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: varpin ok hide $it") }
            okView?.visibility = View.GONE
            // v416b：逐帧压制 COS 密码栏 + 右上角确认箭头（即便 OPPO 把它们
            // 重新 VISIBLE，下一帧即被按回 GONE，与固定 PIN 的 suppressView 同机制）。
            keyboard.suppressView = editView
            keyboard.suppressViewExtra = okView
            runCatching {
                val edit = editWidget ?: return@runCatching
                val twClass = Class.forName("android.text.TextWatcher")
                val watcher = java.lang.reflect.Proxy.newProxyInstance(
                    controller.javaClass.classLoader, arrayOf(twClass)
                ) { _, m, _ ->
                    if (m.name == "afterTextChanged") {
                        runCatching {
                            // entryBuf 自管为唯一权威，不用 COS 控件内容
                            // 反向覆盖它。根因：appendOrInsert 依赖 securityEditText
                            // 的光标/内部状态，OPPO 自带的 TextWatcher/InputFilter 可能
                            // 把 editable 重置成单字符，进而把 entryBuf 与 dots 截断到
                            // 只剩 1 位（现象：无论输多少密码只显示 1 个圆点）；处理为
                            // 仅当 COS 侧**清空**（输错密码 / 指纹失败重置）时回收。
                            val real = editEntryString()
                            if (real.isEmpty() && entryBuf.isNotEmpty()) {
                                entryBuf.setLength(0)
                                pinControllerKeyboards[controller]?.syncEntry("")
                            }
                        }
                        // 同款压制：COS 的 textWatcher 可能在输入变化时把
                        // kgdSecurityOk 重新置 VISIBLE，下一帧按回 GONE。
                        okView?.takeIf { it.visibility != View.GONE }?.visibility = View.GONE
                    }
                    null
                }
                callPinMethod(edit, "addTextChangedListener", watcher)
                keyboard.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {}
                    override fun onViewDetachedFromWindow(v: View) {
                        runCatching { callPinMethod(edit, "removeTextChangedListener", watcher) }
                    }
                })
            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: varpin watcher $it") }
        }
        keyboard.onShown = {
            pinControllerScrims[controller]?.fadeIn()
            couiDots?.visibility = View.GONE
        }
        // 键盘隐藏（含切到指纹页时被 OPPO 置 GONE）**不驱动遮罩淡出**——
        // 否则划到指纹解锁时键盘一隐藏就把遮罩一起淡掉，与"遮罩保持"相悖。
        // 遮罩淡出只发生在真正解锁（dismiss）/ 离开锁屏（onPause）。
        keyboard.onHidden = { /* scrim 不由此驱动，见 switcher / flipper / dismiss / onPause */ }
        // PIN 页一被销毁就把遮罩 removeView 回收——把色块画在
        // SystemUI 容器的背景上，容器被 OPPO 重建后根本收不回来，真机上就留下
        // "删不掉的孤儿遮罩层"。独立 view + 主动回收 = 零残留。
        keyboard.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                removeScrimFor(controller)
                // 连同着色目标一起释放（持有的是已经下树的 view）。
                releaseTintGuard(controller, clearTargets = true)
                if (pinMirrorKeyboard === keyboard) {
                    pinMirrorKeyboard = null
                    pinMirrorKeypad = null
                    pinMirrorActive = false
                }
            }
        })
        // 遮罩作为独立 view 插进"密码盘层之外的最外层全屏容器"。
        // 必须等 layout 完成才能量出"谁是全屏"，故 post 一次。
        keyboard.post {
            runCatching {
                // 遮罩挂载点是**静止的全屏共同祖先**（bar 的父容器，不随
                // bouncer 上移，且 PIN 页与指纹页都挂在它下面）。
                // 不挂在 bar（PIN 页直接父、会随密码盘上移），否则遮罩"跟随密码盘
                // 移动"；现挂在静止层 → 全屏、不动，只按 alpha 淡入淡出；
                // 切指纹时因共享该层，遮罩自然保持、不会消失。
                val host = findStationaryScrimHost(keyboard)
                if (host == null) {
                    cseLog(Log.WARN, TAG, "pin_m3e: scrim stationary host not found")
                    return@runCatching
                }
                // 同一宿主只留一层遮罩（PIN 页重建时不叠加）。
                var scrim = (0 until host.childCount)
                    .map { host.getChildAt(it) }
                    .firstOrNull { it is M3EPinScrim } as? M3EPinScrim
                if (scrim == null) {
                    // 插到第 0 位：静止层最底，全屏铺满；bar（含按钮/文本）在其
                    // 上、模糊层（bar 背景）也在其上 → 遮罩既不盖 UI、又不随 bouncer 移动。
                    scrim = M3EPinScrim(host.context).also {
                        host.addView(
                            it, 0,
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                    cseLog(
                        Log.INFO, TAG,
                        "pin_m3e: scrim inserted host=${host.javaClass.simpleName} idx=0"
                    )
                }
                pinControllerScrims[controller] = scrim
                // 挂遮罩跟手驱动器——逐帧读 bouncer 位移驱动 alpha，
                // 取代 enterState 的硬切 fadeIn/fadeOut。
                // 延迟到首屏淡入（250ms）结束后再启动，避免驱动器首帧直接置满
                // 吃掉淡入；启动后若 bouncer 静止则维持满浓度，滑动时连续跟随。
                pinControllerScrimDrivers[controller]?.stop()
                val pinDriver = M3EScrimDriver(scrim, keyboard)
                pinControllerScrimDrivers[controller] = pinDriver
                keyboard.postDelayed({ runCatching { pinDriver.start() } }, 320L)
                // 取色是异步的（后台线程算完后才回调），可能比这次 post 早——
                // 那时遮罩还没创建，颜色就丢了，遮罩会一直透明。这里补一次。
                pinColorsCache?.let { scrim.applyColors(it) }
                // 锁图标 /「上滑使用指纹解锁」文本——等 layout 完成再扫，
                // 才能一路找到 PIN 页与指纹页的共同父容器。
                ensurePinTintTargets(controller, keyboard)
                // 滑出密码盘即全屏淡入；指纹页共享该静止层 → 遮罩保持可见。
                if (keyboard.isShown) scrim.fadeIn()
            }.onFailure { cseLog(Log.WARN, TAG, "pin_m3e: scrim attach $it") }
        }

        // 取色：壁纸 → 种子色 → 全套角色（后台线程算，算完回主线程注入）。
        loadPinColorsAsync(parent.context) { colors ->
            keyboard.setColors(colors)
            pinControllerScrims[controller]?.applyColors(colors)
            applyPinTint(controller, colors)
            cseLog(
                Log.INFO, TAG,
                "pin_m3e: colors applied seed=#${Integer.toHexString(colors.seed)} " +
                    "hue=${MonetColors.hueOf(colors.seed).toInt()} dark=${colors.dark} " +
                    "surface=#${Integer.toHexString(colors.surface)} " +
                    "accent=#${Integer.toHexString(colors.accent)} " +
                    "scrim=#${Integer.toHexString(colors.scrim)}"
            )
        }

        keyboard.syncEntry(if (variable) editEntryString() else pinEntryString(controller))
        // 请求入场：若 PIN 页此刻还没露出，只登记不播（等真正露出再开播，
        // 修「渐变动画过早播放」）；热替换场景（页面已在屏上）则直接开播。
        keyboard.requestAppear()
        // 遮罩此时可能还没 attach（post 里才创建），淡入由那边补做。
        if (keyboard.isShown) pinControllerScrims[controller]?.fadeIn()
        cseLog(
            Log.INFO, TAG,
            "pin_m3e: keypad replaced ($kname) mode=${if (variable) "variable" else "fixed"} " +
                "maxLen=$maxLen " +
                "shapeHinting=${maxLen == 6} parent=${parent.javaClass.simpleName} " +
                "lp=${dialW}x${dialH} pad=${keypad.paddingTop} shown=${keyboard.isShown}"
        )
    }

    private fun pinEntryString(controller: Any): String =
        (callPinMethod(controller, "getEntry") as? String) ?: ""

    private val pinMethodCache =
        java.util.concurrent.ConcurrentHashMap<String, java.lang.reflect.Method>()

    private fun callPinMethod(target: Any, name: String, vararg args: Any?): Any? {
        val argTypes = args.map { arg ->
            when (arg) {
                is Int -> Int::class.javaPrimitiveType
                is Boolean -> Boolean::class.javaPrimitiveType
                else -> arg?.javaClass ?: Any::class.java
            }!!
        }.toTypedArray()
        val key = "${target.javaClass.name}#$name#${argTypes.joinToString(",") { it.name }}"
        val m = pinMethodCache.getOrPut(key) { target.javaClass.getMethod(name, *argTypes) }
        return m.invoke(target, *args)
    }

    private fun installPredictiveBackRenderHooks(cl: ClassLoader) {
        // 按安卓版本分流。安卓 17 走独立的 hook 实现（类结构已重构），
        // 安卓 16 及以下维持既有实现（行为零改动）。
        if (PB_ANDROID_17) {
            cseLog(
                Log.INFO, TAG,
                "event=pb_android_branch sdk=${android.os.Build.VERSION.SDK_INT} " +
                    "branch=android17"
            )
            installPredictiveBackRenderHooksC17(cl)
            return
        }
        cseLog(
            Log.INFO, TAG,
            "event=pb_android_branch sdk=${android.os.Build.VERSION.SDK_INT} " +
                "branch=android16_or_below"
        )
        installStage("K2_sysui_back_diag") { installSysuiBackDiagnostics(cl) }
        installStage("K3_cross_task_native", "pb_cross_task_native") {
            installCrossTaskNativeHooks(cl)
        }
        installStage("K4_cross_activity_native", "pb_cross_activity_native") {
            installCrossActivityNativeHooks(cl)
        }
        // **门控关闭时不安装任何「预返回背景」hook**（K5 壁纸背景 + K6 模糊），
        // 完全用原生自带 —— 用户明确要求「门控开关关闭时，不要 hook 预返回
        // 动画背景的任何部分」。「装上去再靠 pbActive() 早退」过不了闸，
        // 但 K6 的 `pbLayerBlurOn()` 漏了 pbActive()、K2c 强制开系统模糊总闸也
        // 门控关了背景仍被我们接管 → t3 白屏，因此**安装期就不装**，
        // 从根上杜绝。
        if (pbActive()) {
            installStage("K5_wallpaper_bg") { installWallpaperBgHooks(cl) }
            installStage("K6_pb_blur") { installPbBlurHooks(cl) }
        } else {
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=skip id=K5_K6_pb_bg reason=gate_off " +
                    "pb=$PREDICTIVE_BACK at=$AOSP_TRANSITION " +
                    "(预返回背景回归原生；门控与 splash 作用域无关)"
            )
        }
    }

    /**
     * **安卓 17 分支**的预返回渲染链。
     *
     * 与安卓 16 的差异（见常量区断代说明）决定了两条路必须分开：
     *  - `BackAnimationBackground#ensureBackground` 的大重载从 C16 的 7 参
     *    （第 6 参单个 float 圆角）变成 C17 的 **8 参**（第 6 参 float[] 圆角
     *    数组 + 追加第 8 参 parent SurfaceControl），壁纸垫层与模糊层的挂载
     *    依赖该方法内部对 `mBackgroundSurface` 的接线；
     *  - `CrossBackAnimationExt` 新增 `sExtInstances` 实例注册表，逐帧回调的
     *    实例获取方式从注册表遍历；
     *  - `CrossActivityBackAnimation` / `DefaultCrossActivityBackAnimation` /
     *    `CustomCrossActivityBackAnimation` 构造签名追加 `Optional`，type=2 的
     *    实例定位需按新签名匹配（不能用固定参数个数）。
     *
     * K5 的重载筛选已按 `PB_ANDROID_17` 分流（C17 选 8 参 / C16 选
     * 7 参）—— 写死 7 参会让 K5 在 C17 上装不上（见
     * [installWallpaperBgHooks] 内 注释）。
     *
     * 目前骨架阶段：**先按新签名把能装的装上、并在诊断里把 C17 的实际结构
     * 打出来**（`event=pb_c17_probe`），下一轮依据实机日志把模糊/壁纸垫层
     * 接到正确的内部状态上。
     */
    private fun installPredictiveBackRenderHooksC17(cl: ClassLoader) {
        installStage("K2_sysui_back_diag") { installSysuiBackDiagnostics(cl) }
        installStage("K2b_c17_probe") { installC17StructureProbe(cl) }
        // K2c：解除 C17 独有的 COUIMaterialStateManager 对窗口背景
        // 模糊的压制 —— 不装它，C17 上模糊半径永远被总闸丢弃（用户反馈
        // 「半径很大且无法调节」的根因）。C16 无此类，本 stage 静默跳过。
        // **门控关闭时不装** —— 它会把系统窗口背景模糊总闸强制打开，
        // 属「背景」范畴，必须随总门控一起用原生。
        if (pbActive()) {
            installStage("K2c_c17_material_unlock") { installC17MaterialUnlockHook(cl) }
        }
        installStage("K3_cross_task_native", "pb_cross_task_native") {
            installCrossTaskNativeHooks(cl)
        }
        installStage("K4_cross_activity_native", "pb_cross_activity_native") {
            installCrossActivityNativeHooks(cl)
        }
        // 同 C16 分支 —— 门控关闭时不装任何「预返回背景」hook。
        if (pbActive()) {
            installStage("K5_wallpaper_bg") { installWallpaperBgHooks(cl) }
            installStage("K6_pb_blur") { installPbBlurHooks(cl) }
        } else {
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=skip id=K2c_K5_K6_pb_bg reason=gate_off " +
                    "pb=$PREDICTIVE_BACK at=$AOSP_TRANSITION " +
                    "(预返回背景回归原生；门控与 splash 作用域无关)"
            )
        }
    }

    /**
     * 安卓 17 结构探针。
     *
     * 把 C17 相对 C16 的**实际运行时结构**一次性打进日志，作为下一轮精确
     * 接线的输入：每个类的方法签名、`ensureBackground` 各重载（C17 为 5 参 +
     * 8 参，C16 为 5 参 + 7 参）的参数类型、`CrossBackAnimationExt` 的实例
     * 注册表字段、各构造函数的参数个数。
     * 只在安卓 17 安装，安卓 16 不受影响。
     */
    private fun installC17StructureProbe(cl: ClassLoader) {
        runCatching {
            val sb = StringBuilder()

            // ① ensureBackground 重载参数类型（决定壁纸/模糊挂载点的取参索引）
            runCatching {
                val bg = cl.loadClass(CLS_BACK_ANIM_BG)
                bg.declaredMethods
                    .filter { it.name == "ensureBackground" }
                    .forEachIndexed { i, m ->
                        sb.append("bg_ensure$i=")
                            .append(m.parameterTypes.joinToString(",") { it.simpleName })
                            .append(' ')
                    }
            }

            // ② CrossBackAnimationExt：实例注册表 + 圆角相关字段是否存在
            runCatching {
                val ext = cl.loadClass(CLS_CROSS_BACK_EXT)
                val hasRegistry = ext.declaredFields.any { it.name == "sExtInstances" }
                sb.append("ext_sExtInstances=$hasRegistry ")
                ext.declaredFields
                    .filter { it.name.contains("Corner") || it.name.contains("corner") }
                    .forEach { sb.append("ext_f:${it.name} ") }
            }

            // ③ type=2 三个类的构造签名参数个数（C17 追加了 Optional）
            listOf(
                "CrossActivityBackAnimation" to CLS_CROSS_BACK_ANIM,
                "DefaultCrossActivityBackAnimation" to CLS_DEFAULT_CROSS_ACTIVITY_BACK_ANIM,
                "CustomCrossActivityBackAnimation" to
                    "com.android.wm.shell.back.CustomCrossActivityBackAnimation"
            ).forEach { (tag, cn) ->
                runCatching {
                    val c = cl.loadClass(cn)
                    val counts = c.declaredConstructors
                        .joinToString("|") { it.parameterCount.toString() }
                    sb.append("ctor_$tag=$counts ")
                }
            }

            cseLog(
                Log.INFO, TAG,
                "event=pb_c17_probe sdk=${android.os.Build.VERSION.SDK_INT} $sb"
            )
        }.onFailure {
            log(Log.WARN, TAG, "event=hook_error id=pb_c17_probe", it)
        }
    }

    /**
     * type=1（返回桌面）预返回动画整套代码已**按用户要求移除**。
     *
     * 历史：移植 AOSP 动画（补位）→ 取证（ColorOS 占满 key 1/2/3）
     * → 强占注册。实机验证后用户决定不要这套动画（ColorOS 自己的
     * type=1 动画保留原样），相关 hook / 配置 / UI / 动画实现全部删除。
     * type=1 链路现在只保留 K2 的入口诊断（`pb_start_gesture` /
     * `pb_diag_type`），方便后续排查。
     */

    /**
     * K2 / pb_start_gesture：SystemUI 侧的入口诊断。
     * 目标 `com.android.wm.shell.back.ShellBackAnimationRegistry#startGesture`（返回 boolean）。
     *
     * 这里不打 gating、不做改写 —— 它是整条链最上游的**事实记录点**：
     * `result=false` = SystemUI 直接拒绝起动画（后面 K3/K4 再努力也没有画面），
     * `result=true`  = 已接手，若仍无动画，问题一定在下游渲染（K3/K4）。
     * 排查时先看这条，能一分为二定位是「没放行」还是「没渲染」。
     */
    private fun installSysuiBackDiagnostics(cl: ClassLoader) {
        try {
            val cls = cl.loadClass(CLS_SHELL_BACK_REGISTRY)
            val methods = cls.declaredMethods.filter { m ->
                m.name == "startGesture" && m.returnType == java.lang.Boolean.TYPE
            }
            if (methods.isEmpty()) {
                throw NoSuchMethodException("$CLS_SHELL_BACK_REGISTRY#startGesture")
            }
            methods.forEach { m ->
                m.isAccessible = true
                hook(m)
                    .setId("pb_start_gesture")
                    .setPriority(Int.MIN_VALUE)
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        val result = chain.proceed()
                        runCatching {
                            val type = (chain.args.firstOrNull() as? Int) ?: -999
                            cseLog(
                                Log.INFO, TAG,
                                "event=pb_start_gesture type=$type " +
                                    "(${fallbackTypeName(type)}) result=$result"
                            )
                            // 手势起点清场（用户方案的正确落点）：这是整条
                            // 链**最上游**、每种动画类型都必经的入口。上一轮若因
                            // 「预返回期间打开新 activity / 手势滞留被接管」而
                            // 未走完销毁（日志：t3 层创建后滞留 3.5s 才被下
                            // 一次手势的 finish 清掉 = 用户看到的"卡出模糊不销毁"），
                            // 这里在**新手势开始的第一时间**把它清掉 —— 模糊层
                            // 上限恒为 1 组，绝不跨手势积累。
                            //
                            // 只在「有残留」时动作：正常流程上一轮已在结束路径
                            // 清空，这里 pbBlur.sc 为 null → 零开销。
                            runCatching {
                                val hadBlur = pbBlur.sc != null || pbBlur.scBg != null ||
                                    pbBlur.scFront != null || pbBlur.scFrontHost != null
                                val hadScrim = pbScrimSc != null
                                if (hadBlur || hadScrim) {
                                    val age = android.os.SystemClock.elapsedRealtime() -
                                        pbBlur.lastCreateAt
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=pb_gesture_start_sweep blur=$hadBlur " +
                                            "scrim=$hadScrim prev_age_ms=$age"
                                    )
                                    pbBlurRemove("gesture_start_sweep")
                                    pbScrimRemove("gesture_start_sweep")
                                }
                                // 无论有无残留，清空跨手势的进度残留，避免
                                // 上一轮的状态污染新一轮（cancelStart 等快照）。
                                pbBlur.cancelStart = 0
                                pbBlur.cancelStartFront = 0
                            }
                            // **壁纸层兜底清理**（新手势起点，最上游入口）——
                            // 修复「频繁预返回后壁纸被背景色块/孤儿层盖住」。
                            // removeBackground 只 reparent(null) 且用原生
                            // 事务，孤儿层既无法回收又会污染原生事务（SF SIGSEGV）。
                            // 这里在每轮手势起点把缓存里的壁纸层全部真正 remove，
                            // 无论它是否已被移出缓存 —— 上限恒为 0~1 层，绝不累积。
                            runCatching { pbWallpaperSweep("gesture_start") }
                        }
                        result
                    }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=pb_start_gesture " +
                    "target=ShellBackAnimationRegistry#startGesture count=${methods.size}"
            )
        } catch (t: Throwable) {
            logHookFailure("pb_start_gesture", t)
        }
    }

    // ==================================================================
    // 系统桌面 —— 仿 Pixel Launcher 进入桌面全屏图标缩放动画
    // ------------------------------------------------------------------
    // 背景（jadx 全量反编译 launcher17.apk 实证，全链路见交付文档）：
    //
    //   ColorOS 17 把 AOSP 的「解锁后桌面淡入」换成了一套自研 FastUnlock 动画：
    //
    //     KeyGuardDismissedService（IPC what=0x64）
    //       → LauncherAppState#onScreenLockStateChange
    //       → com.android.launcher.Launcher#onScreenLockStateChange（接口分发，真身）
    //       → OplusDragLayer / OplusWorkspace#onScreenLockStateChange
    //       → OplusWorkspace#doUnlockAnim(c)          ← 动画总装
    //            ├─ dragLayer.setAlpha(0f)
    //            ├─ UnlockAnimHelper#e(c$a, …) → StackEditAnimationSet
    //            │     └─ 非空 = 「锁屏时钟连贯动画」（时钟物理位移，C17 新特性）
    //            │        且**整个取代**后面的图标动画（b.b 不调用）
    //            └─ 非空时跳过；为空时 keyguardservice.b#b(…)：
    //                 dragLayer alpha 0→1 + 快捷栏/指示器上浮 + 图标弹簧缩放
    //                 （3.0/6.0 → 1.0，分 5 组错峰 0/33/50/58/66ms）+ 标签淡入
    //
    //   Pixel Launcher（AOSP）的做法：`WorkspaceUnlockAnim#setUnlockAmount`
    //   （曲线逐字见本文件顶部常量注释）—— workspace+hotseat 作为同一刚体，
    //   绕 workspace 默认 pivot（左上角）0.9→1.0 缩放、同步上移 15dp 落位、
    //   alpha 跟随 amount，633ms / 延迟 100ms / EMPHASIZED_DECELERATE。
    //
    // 因此「仿 Pixel」= 把 ColorOS 自研的四层运动整体替换成上面的缩放落位：
    //   L1  s6.j()              → 强制 false（解锁动画总闸，10 个调用方全在解锁链）
    //   L2  UnlockAnimHelper.e  → 返回 null（不播时钟位移，改走 b.b 分支）
    //   L3  keyguardservice.b.b → 整体替换为「dragLayer 保持默认 pivot (0,0)
    //                              0.9→1.0 缩放 + 上移落位」（独立驱动，
    //                              不经 animSet/render 包装——实测该包装会把
    //                              任意时长压缩到 ~150ms，见替换体②注释）
    //   L4  keyguardservice.b.t/s → 作用域内压制（多节点渲染/硬件层切换 +
    //                              标签清零，实测的「顿一下」「单图标
    //                              各自动」元凶）
    //
    // 为什么缩 dragLayer：jadx 实证 launcher.xml 里 drag_layer 直接包含
    // workspace / hotseat / pageIndicator（缩放父容器即全屏覆盖，与 AOSP
    // 「workspace+hotseat 同 pivot 缩放」的合成结果一致）；且 dragLayer 是
    // 宿主视图链上唯一稳定可得的容器（调用方只传 swc/hotseat/indicator/launcher）。
    //
    // 铁律：
    //   - 开关每次调用实时读（refreshConfigSilently），桌面常驻 → 改完重启桌面即生效；
    //   - L3 替换失败一律回落原生 proceed()，保证「至少有动画」而不是黑屏；
    //   - 所有反射包 runCatching，桌面崩了用户连 home 都没了。
    // ==================================================================

    /** 桌面进程入口。四个 hook 各自独立安装，互不依赖。 */
    private fun installLauncherUnlockAnimHook(cl: ClassLoader) {
        // L1~L4（进入桌面动画）与 L6（图标动态圆角 / 禁止拉伸形变）是
        // 两条独立的链。17.6.3 只重排了前者；的提前 return 把 L6 一起
        // 跳过，导致「禁止使用图标拉伸形变动画」在新桌面完全失效。
        // 新旧探测只决定 L1~L4 的装法，L6 无论哪条链都必须装。
        val chain1763 = installLauncherUnlockAnimHook1763(cl)
        if (!chain1763) {
            installStage("L1_unlock_anim_gate") { installUnlockAnimGateHook(cl) }
            installStage("L2_unlock_clock_anim") { installUnlockClockAnimHook(cl) }
            installStage("L3_unlock_reveal_pixel") { installUnlockRevealPixelHook(cl) }
            installStage("L4_unlock_render_opt") { installUnlockRenderOptHook(cl) }
        }
        // 图标动态圆角（强制「拉面条」分层图标动画 + 圆角过渡到屏幕圆角）
        installStage("L6_icon_dynamic_radius") { installIconDynamicRadiusHook(cl) }
    }

    /** 桌面 L 系列只装一次（attach 可能因多 Application 实例触发多次）。 */
    private val launcherHooksInstalled = java.util.concurrent.atomic.AtomicBoolean(false)

    // ------------------------------------------------------------------
    // –图标动态圆角（恢复 AOSP 原生「拉面条」分层图标动画）。
    //
    // 目标：图标启动动画走分层像素延伸（底层像素向下拉出）+ 圆角从图标
    // 圆角过渡到屏幕圆角。oplus 原版由两个布尔决定：
    //   IconLayerGeometry.cropHeight     → 拉面条分支开关
    //   IconLayerVisibility.radiusEnable → 圆角过渡总闸
    //
    // 四次失败教训：
    //   a) 静态钩布尔 getter + proceedWith 强改返回值 → 云漾（Zuyqa）把
    //      桌面方法桥接进伪装类（android.media.FrairnQuerlaetNoorsip 等，
    //      每次重启改名），thisObject 与声明类不匹配，LSPosed 校验抛
    //      IllegalArgumentException —— 点图标无反应、上滑回桌面必崩。
    //   b) 不支持的图标（主题/文件夹/黑名单包名）被强推进拉面条盲区 →
    //      setDrawable NPE → 护栏吞异常 → 回调链断 → 点击没反应。
    //   c) 钩 declaredClasses 找匿名回调 → Kotlin 回调是 invokedynamic
    //      合成类，declaredClasses 列不出来。
    //
    // 定案（复刻「16.6.14 第四版」修改版桌面的安全模型）：
    //   桌面自己给每个图标算 support1px（IconDrawableLoader 产物），
    //   只有 support1px=true 的图标才配走拉面条分支。全部走**字段
    //   反射**（云漾无从校验字段）、零 proceedWith：
    //     钩A（静态）：IconSurfaceRecord#loadIconSurface —— proceed 前
    //       把 args[2]（IconSurfaceSetupRequest）里的
    //       IconLayerVisibility.radiusEnable 置 true（圆角过渡总闸，
    //       与修改版桌面默认值一致）；
    //     钩B（静态+动态）：IconDrawableLoader#getIcon(callback, z) 拿
    //       回调实例的**运行时类**（绕开 declaredClasses 问题 + 云漾类
    //       替换：运行时类是什么就钩什么），去重后在其
    //       onDrawableLoaded(drawable, support1px, hasStyleBounds) 上
    //       装钩 —— support1px=true 时把回调捕获的
    //       IconLayerGeometry.cropHeight 置 true（资格门控 = 修改版
    //       桌面同款），radiusEnable 捕获布尔兜底置 true；
    //     钩C（护栏保留）：盲区漏网图标吞异常，保桌面不崩。
    // ------------------------------------------------------------------

    private fun installIconDynamicRadiusHook(cl: ClassLoader) {
        // 跨 Hook 共享的"当前是否处于旋转/倾斜场景"标志。
        // 由 setupFloatingIconSurface hook 依据 TransformParams.L 更新，
        // transferViewToSurface hook 据此决定是否强写 supportIconExtended：
        // 旋转/倾斜场景下不强写，避免与外部"仿 iOS 倾斜应用窗口打开动画"
        // 在同一套 surface 几何参数上互相覆盖。
        val iconSurfaceRotatingScene = java.util.concurrent.atomic.AtomicBoolean(false)
        // ④ 崩溃护栏：/两次实证——布尔翻转后，不支持的图标
        // （主题图标/文件夹图标/黑名单包名）会被推进「拉面条」盲区路径，
        // getColumnExtendedDrawable 失败返回 null → null 流入盲写的
        // setDrawable/onIconLoaded → NPE → 桌面崩溃。这里把渲染链上三个
        // 易炸入口全部包进 try/catch：异常被吞、动画降级（图标可能不显示
        // 或动画缺失），但桌面绝不崩；同时把罪魁祸首（类#方法 + 异常 +
        // 首帧栈）写进日志，下次拿日志即可精确定位是哪个分支不兼容。
        runCatching {
            val guardTargets = listOf(
                "com.android.launcher3.anim.floatingdrawable.IconDrawableView",
                "com.android.launcher3.anim.floatingdrawable.MorphIconDrawableView",
                "com.android.launcher3.anim.floatingdrawable.FolderIconDrawableView",
                "com.android.launcher3.anim.iconsurfacemanager.surface.IconSurfaceRenderer",
                "com.android.launcher3.anim.iconsurfacemanager.surface.IconSurfaceRecord",
            )
            val guardNames = setOf(
                "setDrawable", "onDraw", "onIconLoaded", "transferViewToSurface"
            )
            // 同一入口的同类异常只记前 5 次，防止 onDraw 逐帧刷日志
            val guardLogCount = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
            var n = 0
            for (name in guardTargets) {
                val cls = runCatching { cl.loadClass(name) }.getOrNull() ?: continue
                for (m in cls.declaredMethods) {
                    if (m.name !in guardNames) continue
                    m.isAccessible = true
                    val id = "icon_radius_guard_${cls.simpleName}_${m.name}"
                    hook(m)
                        .setId(id)
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            if (!ICON_DYNAMIC_RADIUS_ENABLED) {
                                return@intercept chain.proceed()
                            }
                            try {
                                chain.proceed()
                            } catch (t: Throwable) {
                                val key = "$id:${t.javaClass.name}"
                                val cnt = guardLogCount.getOrPut(key) { java.util.concurrent.atomic.AtomicInteger() }
                                if (cnt.incrementAndGet() <= 5) {
                                    val top = t.stackTrace.firstOrNull()?.let { "${it.className}.${it.methodName}:${it.lineNumber}" } ?: "?"
                                    cseLog(
                                        Log.ERROR, TAG,
                                        "event=icon_radius_guard culprit=${cls.simpleName}#${m.name} " +
                                            "ex=${t.javaClass.name}:${t.message} top=$top count=${cnt.get()}"
                                    )
                                }
                                // 吞掉：渲染链降级，但不让异常炸到桌面主线程
                                null
                            }
                        }
                    n++
                }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=icon_radius_guard installed=$n"
            )
        }
        // ⑤ 字段反射精准强制（钩A + 钩B，零 proceedWith）。
        //    云漾只校验「方法钩的 thisObject vs 声明类」，字段反射它
        //    无从校验；运行时类动态钩绕开 declaredClasses
        //    列不出 invokedynamic 合成类的问题。
        runCatching {
            // ---- 钩A：loadIconSurface → setupRequest.visibility.radiusEnable=true ----
            var anchorOk = false
            runCatching {
                val recCls = cl.loadClass(
                    "com.android.launcher3.anim.iconsurfacemanager.surface.IconSurfaceRecord"
                )
                val loadM = recCls.declaredMethods.firstOrNull {
                    it.name == "loadIconSurface" && it.parameterTypes.size == 4 &&
                        it.parameterTypes[2].name.endsWith("IconSurfaceSetupRequest")
                }
                if (loadM == null) {
                    cseLog(Log.WARN, TAG, "event=install_hook result=miss id=icon_radius_anchor_load")
                } else {
                    loadM.isAccessible = true
                    hook(loadM)
                        .setId("icon_radius_anchor_load")
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            if (ICON_DYNAMIC_RADIUS_ENABLED) {
                                runCatching {
                                    val req = chain.args.getOrNull(2) ?: return@runCatching
                                    // 沿字段链找 IconLayerVisibility（不调 getter，
                                    // 防云漾桥接）；radiusEnable 置 true。
                                    var rc: Class<*>? = req.javaClass
                                    while (rc != null) {
                                        for (f in rc.declaredFields) {
                                            runCatching {
                                                if (!f.type.name.endsWith("IconLayerVisibility")) {
                                                    return@runCatching
                                                }
                                                f.isAccessible = true
                                                val v = f.get(req) ?: return@runCatching
                                                findInheritedField(
                                                    v.javaClass, "radiusEnable"
                                                )?.let { vf ->
                                                    if (!vf.getBoolean(v)) {
                                                        vf.setBoolean(v, true)
                                                        logIconRadiusForceHit(
                                                            req, "radiusEnable=true(anchor)"
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        rc = rc.superclass
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    anchorOk = true
                }
            }
            // ---- 钩B：getIcon → 回调运行时类 → onDrawableLoaded 字段强制 ----
            var captureOk = false
            runCatching {
                val loaderCls = cl.loadClass(
                    "com.android.launcher3.anim.iconsurfacemanager.loader.IconDrawableLoader"
                )
                val getIcon = loaderCls.declaredMethods.firstOrNull {
                    it.name == "getIcon" && it.parameterTypes.size == 2 &&
                        it.parameterTypes[0].name.endsWith("IconViewCallback") &&
                        it.parameterTypes[1] == java.lang.Boolean.TYPE
                }
                if (getIcon == null) {
                    cseLog(Log.WARN, TAG, "event=install_hook result=miss id=icon_radius_capture")
                } else {
                    getIcon.isAccessible = true
                    // 同一运行时类只装一次（loadIconSurface$1 / drawIconSurface$2
                    // 就两个，Lambda 合成类按调用点各一个）。
                    val seen = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
                    val cbEnterLogs = java.util.concurrent.atomic.AtomicInteger()
                    hook(getIcon)
                        .setId("icon_radius_capture")
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            if (ICON_DYNAMIC_RADIUS_ENABLED) {
                                val cb = chain.args.getOrNull(0)
                                if (cb != null) {
                                    runCatching {
                                        val rt = cb.javaClass
                                        if (seen.putIfAbsent(rt.name, true) == null) {
                                            var n = 0
                                            for (m in rt.declaredMethods) {
                                                if (m.name != "onDrawableLoaded" ||
                                                    m.parameterTypes.size != 3
                                                ) continue
                                                if (m.parameterTypes[0].name !=
                                                    "android.graphics.drawable.Drawable"
                                                ) continue
                                                m.isAccessible = true
                                                hook(m)
                                                    .setId("icon_radius_force_${rt.name}")
                                                    .setExceptionMode(
                                                        XposedInterface.ExceptionMode.DEFAULT
                                                    )
                                                    .intercept { chain2 ->
                                                        if (ICON_DYNAMIC_RADIUS_ENABLED) {
                                                            runCatching {
                                                                // 参数1 = support1px：
                                                                // 桌面自己算的拉面条资格 flag。
                                                                val support1px =
                                                                    chain2.args.getOrNull(1) as? Boolean
                                                                        ?: false
                                                                val self = chain2.thisObject
                                                                if (self != null) {
                                                                    val n = cbEnterLogs.incrementAndGet()
                                                                    if (n <= 12) {
                                                                        // 探针：$request.startRectF
                                                                        // 的宽高比就是「1x1 还是大图标」
                                                                        // 的唯一可靠判据（合成字段名稳
                                                                        // 定，R8 不改名）。同时带上
                                                                        // $clickedView 尺寸做交叉验证。
                                                                        val shape = runCatching {
                                                                            val reqF =
                                                                                findFieldAny(self, "\$request")
                                                                            val req = reqF?.get(self)
                                                                            val rect = runCatching {
                                                                                req?.javaClass
                                                                                    ?.getMethod("getStartRectF")
                                                                                    ?.invoke(req)
                                                                                    as? android.graphics.RectF
                                                                            }.getOrNull()
                                                                            val cvF =
                                                                                findFieldAny(self, "\$clickedView")
                                                                            val cv = cvF?.get(self) as? android.view.View
                                                                            "rect=${rect?.width()?.toInt()}x${rect?.height()?.toInt()} " +
                                                                                "cv=${cv?.width}x${cv?.height}"
                                                                        }.getOrElse { "probe_fail:${it.message}" }
                                                                        cseLog(
                                                                            Log.INFO, TAG,
                                                                            "event=icon_radius_cb_enter " +
                                                                                "class=${self.javaClass.simpleName} " +
                                                                                "support1px=$support1px $shape n=$n"
                                                                        )
                                                                    }
                                                                    forceIconCallbackFields(
                                                                        self, support1px
                                                                    )
                                                                }
                                                                // 不改写 support1px 入参。
                                                                //
                                                                //  曾把它置 true（想以此让 1x1
                                                                //  走大图标分支），但 构造探针
                                                                //  实证：改写后 1x1 依旧构造
                                                                //  IconScaleDrawable —— 调用方早被
                                                                //  ART 内联，参数根本传不进去。
                                                                //
                                                                //  更糟的是这段改写是**有害的**：
                                                                //  onDrawableLoaded 的 support1px 也
                                                                //  喂给几何计算，置 true 会让 1x1 的
                                                                //  cropHeight / 九宫格边界全算错。
                                                                //  1x1 的圆角过渡改由
                                                                //  「⑥b/⑥c 九宫格切片」承担，
                                                                //  入参一律保持原值。
                                                                runCatching {
                                                                    chain2.args.getOrNull(1)
                                                                }
                                                            }
                                                        }
                                                        chain2.proceed()
                                                    }
                                                n++
                                            }
                                            if (n > 0) {
                                                cseLog(
                                                    Log.INFO, TAG,
                                                    "event=icon_radius_force_installed " +
                                                        "class=${rt.name} methods=$n"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    captureOk = true
                }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=icon_radius_force mode=dynamic_runtime_class " +
                    "anchor=$anchorOk capture=$captureOk"
            )
        }
        // ⑥ 决策点直改 —— AbsDrawableViewKt.getDrawableView 是图标动画
        //    路由的唯一入口。C17 桌面（17.3.12）dexdump 实证的完整分叉：
        //
        //      v8  = iconSupport1px（日志串自证）
        //          = !(s6.e() == false || == false || isCardDisable1px == false
        //              || isOctagonAppIcon == false)
        //      v4  = isWidgetDisable1px（日志串自证）
        //
        //      047a: if-nez v8, 04d7   // 无 1px 资格 → 直接去大图标分支
        //      047c: if-eqz , 0480
        //      047e: if-eqz v4,  04d7
        //      0480: IconScaleDrawable        ← 1x1 走「缩放形变」（用户看到的拉伸）
        //      04d7: if-eqz v4, 04df
        //      04d9: MorphIconDrawableView
        //      04df: IconDrawableView         ← 大图标走「拉面条 + 圆角过渡」
        //      0510: IconDrawableView.setDrawable(...)
        //
        //    结论：1x1 与大图标**共用同一套 setDrawable 实现**，唯一区别是
        //    在 047a/047e 被 `v8 && !&& !v4` 拦进了 0480。所以要让 1x1
        //    也拿到拉面条 + 圆角过渡，只需让这个拦门条件恒假：
        //      args[4]=isWidgetDisable1px → false   // 047e/047a 双双放行
        //      其余入参（cropHeight/support1px/radiusEnable）保持用户原值
        //
        //    原实现把 args[4] 置 true（当作 cropHeight），方向反了 ——
        //    等于每次都把 1x1 往 0480 赶。参数顺序（14 个）：
        //      0 Launcher / 1 Drawable / 2 Bitmap / 3 LoadSurfaceSizeParams
        //      4 Z isWidgetDisable1px / 5 Z / 6 Z / 7 String pkg
        //      8 RectF / 9 Z / 10 Z / 11 Z / 12 Z / 13 RotationDirection
        runCatching {
            val ktxCls = cl.loadClass(
                "com.android.launcher3.anim.floatingdrawable.AbsDrawableViewKt"
            )
            val gdv = ktxCls.declaredMethods.firstOrNull {
                it.name == "getDrawableView" && it.parameterTypes.size == 14
            }
            if (gdv == null) {
                // 17.6.3 起 AbsDrawableViewKt 已不存在（路由内联进
                // onIconLoaded$default），本钩子按设计跳过；最终强制由 ⑧
                // icon_radius_oil_force 承担，不影响功能。
                cseLog(
                    Log.WARN, TAG,
                    "event=install_hook result=miss id=icon_radius_gdv " +
                        "(AbsDrawableViewKt absent on 17.6.3; oil_force is authoritative)"
                )
            } else {
                gdv.isAccessible = true
                val gdvLogs = java.util.concurrent.atomic.AtomicInteger()
                hook(gdv)
                    .setId("icon_radius_gdv")
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        val a = chain.args.toTypedArray()
                        var didForce = false
                        if (ICON_DYNAMIC_RADIUS_ENABLED) {
                            runCatching {
                                // 放开 047a/047e 的拦门：把 isWidgetDisable1px
                                // 与 support1px 都置 false 会让 047a 直接跳到
                                // 04d7（大图标分支）。这正是我们要的：1x1 也用
                                // IconDrawableView。
                                a[4] = java.lang.Boolean.FALSE
                                didForce = true
                                val n = gdvLogs.incrementAndGet()
                                if (n <= 8) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=icon_radius_gdv_args pkg=${a.getOrNull(7)} " +
                                            "morph=${a.getOrNull(10)} n=$n"
                                    )
                                }
                            }
                        }
                        val r = chain.proceed()
                        if (didForce && gdvLogs.get() <= 8) {
                            runCatching {
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=icon_radius_gdv_result " +
                                        "cls=${r?.javaClass?.name ?: "null"} n=${gdvLogs.get()}"
                                )
                            }
                        }
                        r
                    }
                // 自检：打印方法修饰符 + 全部 14 个参数类型。
                // C17 桌面有大量 R8 裁剪后的死代码 —— 若日志显示本钩子
                // 装上了却零命中，说明真正执行的不是这个方法（另一份
                // 等价实现），下一轮据此改挂点。
                runCatching {
                    cseLog(
                        Log.INFO, TAG,
                        "event=icon_radius_gdv_installed mods=${gdv.modifiers} " +
                            "decl=${gdv.declaringClass.name} " +
                            "params=${gdv.parameterTypes.joinToString(",") { it.simpleName }}"
                    )
                }
                cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_radius_gdv")
            }
        }
        // ⑥b 1x1 图标「拉面条 + 圆角过渡」—— 九宫格切片移植。
        //
        //  构造探针已实证（日志 09:52:13 / 09:52:28）：
        //      1x1  support1px=false → 只构造 IconScaleDrawable
        //      2x1  support1px=true  → MorphIconDrawableView + IconDrawableView
        //  且在回调里把 support1px 改写成 true 之后，1x1 依旧构造
        //  IconScaleDrawable —— 改写根本没传进去。对照实验很干净：
        //  icon_radius_ctor（构造函数，有实体）稳定命中，icon_radius_gdv
        //  （static 方法）与 icon_radius_oil_force（static 桥接）零命中。
        //  结论：这两条 static 都被 ART 内联，钩子挂在了内联点之外。
        //  「把 1x1 拧进大图标分支」在 C17 上此路不通，别再试了。
        //
        //  改走「就地升级」。dex 实证两个类的差异不在圆角开关
        //  （两者的 needAdjustCornerRadius 都 return false，
        //   isIconClamped 分别是 true/false），真正的差异在 setDrawable：
        //
        //    IconScaleDrawable#setDrawable   → 原图 bounds 直接设成
        //                                      (0,0,designW,designH)，整张硬拉。
        //    IconDrawableView#setDrawable    → 逐像素扫描内容边界，切成
        //                                      九宫格 6 块独立 drawable：
        //                                        topLeft / topRight
        //                                        btmLeft / btmRight  （四角）
        //                                        realTopBg / realBtmBg（两条边）
        //                                      拉伸时只有中间段被拉长，
        //                                      四角按原比例保持 → 这就是
        //                                      「拉面条 + 圆角过渡」的实体。
        //
        //  所以做法是：钩 IconScaleDrawable#setDrawable，借用
        //  IconDrawableView 自己的 public 方法把九宫格算出来（算法复杂且
        //  含逐像素 alpha 判定，重写必错），再把 6 块 drawable 搬到
        //  IconScaleDrawable 上，最后让它的 draw 按九宫格顺序绘制。
        //  算法一行没抄，全是复用。
        runCatching {
            val scaleCls = runCatching {
                cl.loadClass("com.android.launcher3.anim.floatingdrawable.IconScaleDrawable")
            }.getOrNull()
            val setD = scaleCls?.declaredMethods?.firstOrNull {
                it.name == "setDrawable" && it.parameterTypes.size == 5
            }
            if (scaleCls == null || setD == null) {
                cseLog(Log.WARN, TAG, "event=install_hook result=miss id=icon_radius_scale")
            } else {
                // 九宫格计算器：一个从不参与渲染的 IconDrawableView 实例，
                // 只用来跑它的切片算法。它需要 initIconSize 过的基类状态，
                // 这里在每次调用前把关键字段同步过去。
                val calcHolder = java.util.concurrent.atomic.AtomicReference<Any?>(null)
                // 真机（17.6.3）的 IconDrawableView 构造函数签名不是单参
                // (Context)，写死 getDeclaredConstructor(Context) 每次都抛
                // NoSuchMethodException —— 既把 WARN 日志刷屏，又让九宫格计算
                // 扫描所有构造函数，优先第一个参数是 Context
                // 的、取参数最少者，其余 View 常见参数按类型补默认值。
                // 彻底失败也只记一次，避免逐帧刷屏。
                val calcFailed = java.util.concurrent.atomic.AtomicBoolean(false)
                fun calculator(): Any? {
                    calcHolder.get()?.let { return it }
                    if (calcFailed.get()) return null
                    return runCatching<Any?> {
                        val viewCls = cl.loadClass(
                            "com.android.launcher3.anim.floatingdrawable.IconDrawableView"
                        )
                        // LauncherApplication 是桌面内部类，编译期不可见，
                        // 全程走反射（同本文件其余桌面钩子的做法）。
                        val appCls = cl.loadClass("com.android.common.LauncherApplication")
                        // 17.6.3 把 getAppContext() 内联删掉，只剩
                        // public static Context q；旧桌面两者都在，优先用方法。
                        val ctx: Any = runCatching {
                            appCls.getMethod("getAppContext").invoke(null)
                        }.getOrElse {
                            val f = appCls.getDeclaredField("q")
                            f.isAccessible = true
                            f.get(null) ?: throw NoSuchFieldError("LauncherApplication.q")
                        }
                        val ctxCls = Class.forName("android.content.Context")
                        val ctor = viewCls.declaredConstructors
                            .filter { c ->
                                c.parameterTypes.firstOrNull()?.let {
                                    ctxCls.isAssignableFrom(it) || it.isAssignableFrom(ctxCls)
                                } == true
                            }
                            .minByOrNull { it.parameterTypes.size }
                            ?: throw NoSuchMethodException("IconDrawableView ctor(Context,...)")
                        ctor.isAccessible = true
                        val args = Array(ctor.parameterTypes.size) { i ->
                            if (i == 0 && ctxCls.isAssignableFrom(ctor.parameterTypes[i])) {
                                ctx
                            } else {
                                when (ctor.parameterTypes[i].name) {
                                    "boolean" -> false
                                    "int", "long", "short", "byte", "char", "float", "double" -> 0
                                    else -> null
                                }
                            }
                        }
                        val v = ctor.newInstance(*args)
                        calcHolder.set(v)
                        v
                    }.getOrElse { t ->
                        if (calcFailed.compareAndSet(false, true)) {
                            cseLog(
                                Log.WARN, TAG,
                                "event=icon_radius_calc_fail ex=${t.javaClass.simpleName}:${t.message}"
                            )
                        }
                        null
                    }
                }
                setD.isAccessible = true
                val setLogs = java.util.concurrent.atomic.AtomicInteger()
                hook(setD)
                    .setId("icon_radius_scale")
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        // 原生行为先跑完：它会把 originalIconDrawable 存好、
                        // 设好 bounds、并把 mBitmap 转成 ARGB_8888（HARDWARE
                        // 位图取不出像素，切片算法依赖 getPixels）。
                        val r = chain.proceed()
                        if (!ICON_DYNAMIC_RADIUS_ENABLED) return@intercept r
                        val self = chain.thisObject ?: return@intercept r
                        runCatching {
                            val ok = buildNinePatchOnScaleDrawable(self, calculator())
                            val n = setLogs.incrementAndGet()
                            if (n <= 6) {
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=icon_radius_scale_patch ok=$ok " +
                                        "design=${self.javaClass.simpleName} n=$n"
                                )
                            }
                        }.onFailure { t ->
                            val n = setLogs.incrementAndGet()
                            if (n <= 6) {
                                cseLog(
                                    Log.WARN, TAG,
                                    "event=icon_radius_scale_patch_fail " +
                                        "ex=${t.javaClass.simpleName}:${t.message} n=$n"
                                )
                            }
                        }
                        r
                    }
                cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_radius_scale")
            }
        }
        // ⑥c IconScaleDrawable#draw 每帧强制分层绘制 + 无条件帧日志。
        //
        // ------------------------------------------------------------------
        // 「装背景层」无效的原因（用户实测 + 反编译复核）
        // ------------------------------------------------------------------
        // IconScaleDrawable.draw 的第一句是 invoke-super View.draw —— 走的是
        // View 绘制三步曲，会回调 AbsDrawableView.onDraw。但 onDraw 里画背景
        // 层前有 needAdjustCornerRadius / isIconClamped / needDrawIconSurface
        // 一串门卫，1x1 分支（needAdjustCornerRadius=false 恒定）根本不画。
        // 所以塞进去的 realTop/realBtm 背景层从来没被绘制过 —— 分层是假的。
        //
        // ------------------------------------------------------------------
        // 做法：不指望任何原生路径，draw 钩子里自己画
        // ------------------------------------------------------------------
        //   ① 屏蔽原生绘制（originalIconDrawable 置 null 后 proceed，
        //      super 那两层是空的，不会画任何东西）
        //   ② 底板层：原图位图拉伸铺满 design 矩形（这就是「拉面条」里
        //      被拉长的部分，颜色与图标本体一致，观感自然）
        //   ③ 内容层：原图位图按 min(w,h) 等比居中 —— 底板在变形，
        //      内容不跟着变形，这就是「分层动画」的实体
        //   ④ 圆角遮罩：clipPath(设计圆角)，半径随底板尺寸逐帧更新
        //
        // 每一帧都打 icon_layer_frame 日志（前 40 帧 + 尺寸变化帧），
        // 用来直接回答「桌面到底走没走这个 draw」——不靠推测。
        runCatching {
            val scaleCls = runCatching {
                cl.loadClass("com.android.launcher3.anim.floatingdrawable.IconScaleDrawable")
            }.getOrNull()
            val drawM = scaleCls?.declaredMethods?.firstOrNull {
                it.name == "draw" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0].name == "android.graphics.Canvas"
            }
            if (scaleCls == null || drawM == null) {
                cseLog(Log.WARN, TAG, "event=install_hook result=miss id=icon_layer_force")
            } else {
                drawM.isAccessible = true
                val dLogs = java.util.concurrent.atomic.AtomicInteger()
                val gLogs = java.util.concurrent.atomic.AtomicInteger()
                val lastGeo = java.util.Collections.synchronizedMap(
                    java.util.WeakHashMap<Any, IntArray>()
                )
                hook(drawM)
                    .setId("icon_layer_force")
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        if (!ICON_DYNAMIC_RADIUS_ENABLED) return@intercept chain.proceed()
                        val self = chain.thisObject
                        val canvas = chain.args.getOrNull(0) as? android.graphics.Canvas
                        if (self == null || canvas == null) return@intercept chain.proceed()

                        val n = dLogs.incrementAndGet()
                        val iconField = runCatching {
                            findFieldAny(self, "originalIconDrawable")
                        }.getOrNull()
                        val icon = runCatching {
                            iconField?.get(self) as? android.graphics.drawable.Drawable
                        }.getOrNull()

                        // ---- 帧日志：无条件确认这条 draw 是否在动画里逐帧触发 ----
                        val dW0 = runCatching {
                            self.javaClass.getMethod("getDesignWidth").invoke(self) as Int
                        }.getOrElse { 0 }
                        val dH0 = runCatching {
                            self.javaClass.getMethod("getDesignHeight").invoke(self) as Int
                        }.getOrElse { 0 }
                        if (n <= 40) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=icon_layer_frame n=$n design=${dW0}x$dH0 " +
                                    "bounds=${icon?.bounds} canvas=${canvas.width}x${canvas.height} " +
                                    "iconCls=${icon?.javaClass?.simpleName}"
                            )
                        }
                        if (icon == null) return@intercept chain.proceed()

                        val bmp = runCatching { bitmapOfDrawable(icon) }.getOrNull()
                        if (bmp == null) return@intercept chain.proceed()

                        // ---- 几何：底板 = design 矩形；内容 = min 边等比居中 ----
                        val b = icon.bounds
                        val plateL = if (b != null && !b.isEmpty) b.left else 0
                        val plateT = if (b != null && !b.isEmpty) b.top else 0
                        val plateW = if (dW0 > 0) dW0 else (b?.width() ?: 0)
                        val plateH = if (dH0 > 0) dH0 else (b?.height() ?: 0)
                        if (plateW <= 0 || plateH <= 0) return@intercept chain.proceed()
                        val plate = android.graphics.RectF(
                            plateL.toFloat(), plateT.toFloat(),
                            (plateL + plateW).toFloat(), (plateT + plateH).toFloat()
                        )
                        val side = minOf(plateW, plateH).toFloat()
                        val contentL = plateL + (plateW - side) / 2f
                        val contentT = plateT + (plateH - side) / 2f
                        val content = android.graphics.RectF(
                            contentL, contentT, contentL + side, contentT + side
                        )

                        // ---- 圆角：随底板尺寸逐帧变化 ----
                        val radius = computeCornerRadius(self, plateW)
                            .coerceAtMost(side / 2f)

                        // 尺寸变化帧也打一条，验证圆角是否真的在动
                        val prev = lastGeo[self]
                        if (prev == null || prev[0] != plateW || prev[1] != plateH) {
                            lastGeo[self] = intArrayOf(plateW, plateH)
                            val g = gLogs.incrementAndGet()
                            if (g <= 40) {
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=icon_layer_geo plate=${plateW}x$plateH " +
                                        "content=${side.toInt()}x${side.toInt()} " +
                                        "radius=${"%.1f".format(radius)} g=$g"
                                )
                            }
                        }

                        // ---- ① 屏蔽原生绘制 ----
                        val saved = canvas.save()
                        val backup = icon
                        try {
                            runCatching { iconField?.set(self, null) }
                            runCatching { chain.proceed() }
                        } finally {
                            runCatching { iconField?.set(self, backup) }
                            runCatching { canvas.restoreToCount(saved) }
                        }

                        // ---- ②③④ 分层绘制 ----
                        val sc = canvas.save()
                        try {
                            val path = android.graphics.Path()
                            path.addRoundRect(
                                plate, radius, radius,
                                android.graphics.Path.Direction.CW
                            )
                            canvas.clipPath(path)
                            val src = android.graphics.Rect(0, 0, bmp.width, bmp.height)
                            val paint = android.graphics.Paint(
                                android.graphics.Paint.FILTER_BITMAP_FLAG
                            )
                            // ② 底板层：拉伸铺满（拉面条的实体）
                            canvas.drawBitmap(
                                bmp, src,
                                android.graphics.Rect(
                                    plate.left.toInt(), plate.top.toInt(),
                                    plate.right.toInt(), plate.bottom.toInt()
                                ),
                                paint
                            )
                            // ③ 内容层：等比居中（不跟随底板变形）
                            canvas.drawBitmap(
                                bmp, src,
                                android.graphics.Rect(
                                    content.left.toInt(), content.top.toInt(),
                                    content.right.toInt(), content.bottom.toInt()
                                ),
                                paint
                            )
                        } finally {
                            runCatching { canvas.restoreToCount(sc) }
                        }
                        null
                    }
                cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_layer_force")
            }
        }

        // ⑥e 官方分层总闸 —— IconLayerVisibility(hideOriginal, isOpen, radiusEnable)。
        //
        // 反编译实证链路：
        //   startAppCloseWindowAnim / startAppLaunchWindowAnim
        //     → new IconLayerVisibility(Z,Z,Z)   // iput 顺序：v1=hideOriginal v2=isOpen v3=radiusEnable
        //     → IconSurfaceSetupRequest → IconSurfaceSession.setupFloatingIconSurface
        //     → IconSurfaceLoadCoordinator.createIconSurface
        //     → IconSurfaceRecord.loadIconSurface → visibility.getRadiusEnable()
        //     → onIconLoaded$default → AbsDrawableViewKt.getDrawableView(...)
        //   无参构造 IconLayerVisibility() 把三个布尔全设 true —— 全 true 是官方分层正常态。
        //   1x1 走拉伸分支的原因就是 radiusEnable=false。这里强制改 true + 记录原值。
        runCatching {
            val visCls = cl.loadClass(
                "com.android.launcher3.anim.iconsurfacemanager.api.IconLayerVisibility"
            )
            val visInit = visCls.getDeclaredConstructor(
                Boolean::class.java, Boolean::class.java, Boolean::class.java
            ).apply { isAccessible = true }
            hook(visInit).setId("icon_layer_visibility_gate")
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    val r = chain.proceed()
                    runCatching {
                        val self = chain.thisObject
                        if (self != null) {
                            val fHide = visCls.getDeclaredField("hideOriginal")
                            val fOpen = visCls.getDeclaredField("isOpen")
                            val fRad = visCls.getDeclaredField("radiusEnable")
                            fHide.isAccessible = true
                            fOpen.isAccessible = true
                            fRad.isAccessible = true
                            val before =
                                "${fHide.get(self)},${fOpen.get(self)},${fRad.get(self)}"
                            fRad.set(self, true)
                            cseLog(
                                Log.INFO, TAG,
                                "event=icon_layer_visibility before=$before radiusForced=true"
                            )
                        }
                    }
                    r
                }
            cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_layer_visibility_gate")

            // 诊断：setupFloatingIconSurface 收到的 visibility/geometry 是否真的变成全 true
            val sesCls = runCatching {
                cl.loadClass(
                    "com.android.launcher3.anim.iconsurfacemanager.api.IconSurfaceSession"
                )
            }.getOrNull()
            if (sesCls != null) {
                val setupM = sesCls.declaredMethods.firstOrNull {
                    it.name == "setupFloatingIconSurface"
                }
                if (setupM != null) {
                    setupM.isAccessible = true
                    hook(setupM).setId("icon_layer_setup_log")
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            runCatching {
                                val req: Any? = chain.args.firstOrNull()
                                val vis = runCatching {
                                    req?.javaClass?.getMethod("getVisibility")
                                        ?.invoke(req) as Any?
                                }.getOrNull()
                                val geo = runCatching {
                                    req?.javaClass?.getMethod("getGeometry")?.invoke(req) as Any?
                                }.getOrNull()
                                // dump TransformParams 全部基础类型字段，用于 1x1 vs 大图标对比
                                val tfDump = runCatching {
                                    val tf = req?.javaClass?.getMethod("getTransform")
                                        ?.invoke(req) as Any?
                                    if (tf == null) "transform=null" else {
                                        // E 是窗口 surface 的裁剪策略开关
                                        //（k01#f 中 E=true 会跳过正常裁剪、直接设近似
                                        // 全宽裁剪；k79 中 E && j>0 触发逐帧 break）。
                                        // 它与外部"仿 iOS 倾斜应用窗口打开动画"的
                                        // 按方向重算 crop 冲突，故降级为纯诊断：
                                        // 只读记录，不强写 true。
                                        val eF = tf.javaClass.getDeclaredField("E")
                                        eF.isAccessible = true
                                        val eBefore = eF.getBoolean(tf)

                                        // 顺带记录旋转方向（L != NONE 即倾斜场景），
                                        // 供 transferViewToSurface 的 supportIconExtended
                                        // 保护使用。
                                        runCatching {
                                            val lF = tf.javaClass.getDeclaredField("L")
                                            lF.isAccessible = true
                                            val lVal = lF.get(tf)
                                            val noneVal = lVal?.javaClass
                                                ?.getDeclaredField("c")?.get(null)
                                            iconSurfaceRotatingScene.set(
                                                lVal != null && lVal !== noneVal
                                            )
                                        }

                                        val sb = StringBuilder(
                                            "E=$eBefore(no force) transform["
                                        )
                                        for (f in tf.javaClass.declaredFields) {
                                            f.isAccessible = true
                                            val v = f.get(tf)
                                            val vs = when (v) {
                                                is Float -> String.format("%.2f", v)
                                                else -> v?.toString() ?: "null"
                                            }
                                            if (v is Number || v is Character ||
                                                v is Boolean
                                            ) sb.append("${f.name}=$vs ")
                                        }
                                        sb.append("]").toString()
                                    }
                                }.getOrDefault("transform=<err>")
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=icon_layer_setup vis=$vis geom=$geo $tfDump"
                                )
                            }
                            chain.proceed()
                            // isViewSupportAsync 决定应用打开动画每帧走
                            // "异步图标层"还是"同步"分支（见
                            // startAppLaunchWindowAnim$10 第 117-147 行）。
                            // 无条件强写 true 会把桌面原生分支判断劫持到异步链，
                            // 与外部"仿 iOS 倾斜应用窗口打开动画"的同步/老链
                            // 时序冲突。纯诊断：只读记录，不强写。
                            runCatching {
                                val f = chain.thisObject.javaClass.getDeclaredField(
                                    "isViewSupportAsync"
                                )
                                f.isAccessible = true
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=isViewSupportAsync_field_observed " +
                                        "value=${f.getBoolean(chain.thisObject)} (no force)"
                                )
                            }
                        }
                    cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_layer_setup_log")
                }
            }
        }

        // ⑥f 录制开关 —— IconSurfaceRenderer.transferViewToSurface 的 needAdjustCornerRadius。
        //
        // 反编译实证：IconSurface 构造全 dex 仅 1 处调用（47ded4），位于
        // transferViewToSurface(I, IconSurfaceProvider, AbsDrawableView, View, ViewRootImpl,
        //   I w, I h, DrawableSize, Z needAdjustCornerRadius, I cropOffset,
        //   Z supportIconExtended, SurfaceSession, cropDir, cont)
        // IconSurface(sc, size, needAdjustCornerRadius, matchDev, cropOffset, ...) 的
        // needAdjustCornerRadius 直接取自这里第 9 参。
        // 1x1 的 IconScaleDrawable.needAdjustCornerRadius() 硬编码 false，
        // 录出的 Surface 是单层无圆角素材 → 逐帧只能整体缩放 → 拉伸。
        // 这里直接把该参数强写 true，让录制侧产出分层素材。
        runCatching {
            val rCls = cl.loadClass(
                "com.android.launcher3.anim.iconsurfacemanager.surface.IconSurfaceRenderer"
            )
            val tvM = rCls.declaredMethods.firstOrNull {
                it.name == "transferViewToSurface"
            }
            if (tvM == null) {
                cseLog(Log.WARN, TAG, "event=install_hook result=miss id=icon_surface_needradius")
            } else {
                tvM.isAccessible = true
                hook(tvM).setId("icon_surface_needradius")
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        val a = chain.args.toTypedArray()
                        // 参数下标：0=id 1=provider 2=absDrawableView 3=view 4=viewRoot
                        //           5=w 6=h 7=size 8=needAdjustCornerRadius(Z)
                        //           9=cropOffset 10=supportIconExtended(Z)
                        // f$b.a 分支实证：!supportIconExtended → 普通缩放（拉面条失效根因）
                        val drawableCls =
                            (if (a.size > 2) a[2] else null)?.javaClass?.name ?: "?"
                        val nac = if (a.size > 8) a[8] else "?"
                        val sie = if (a.size > 10) a[10] else "?"
                        var changed = false
                        // needAdjustCornerRadius 是"禁止拉伸形变"的主体开关，
                        // 保持强写 true（只影响图标层素材是否分层，不改窗口变换）。
                        if (a.size > 8 && a[8] != true) {
                            a[8] = true; changed = true
                        }
                        // supportIconExtended 决定 qp4#a/b 的 scale/crop/
                        // radius weight 几何分支，会被应用窗口打开动画复用。
                        // 旋转/倾斜场景（L != RotationDirection.c/NONE）下
                        // 不强写，让桌面按方向重算几何，避免与外部
                        // "仿 iOS 倾斜应用窗口打开动画"互相覆盖。
                        val rotating = iconSurfaceRotatingScene.get()
                        if (!rotating && a.size > 10 && a[10] != true) {
                            a[10] = true; changed = true
                        }
                        if (changed) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=transfer_view_to_surface drawable=$drawableCls " +
                                    "needAdjustCornerRadius=$nac supportIconExtended=$sie " +
                                    "-> forced rotating=$rotating"
                            )
                            return@intercept chain.proceed(a)
                        }
                        cseLog(
                            Log.INFO, TAG,
                            "event=transfer_view_to_surface drawable=$drawableCls " +
                                "needAdjustCornerRadius=$nac supportIconExtended=$sie " +
                                "(no force rotating=$rotating)"
                        )
                        chain.proceed(a)
                    }
                cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_surface_needradius")
            }
        }

        // ⑥d 一次把所有可疑挂载点全部装上（用户要求「不要一个一个试」）。
        //
        // 目的是**摸清运行时到底哪个环节在动 1x1 的圆角**。
        // 每个钩子只做两件事：记录命中次数 + 记录关键入参；不改返回值、
        // 不 proceedWith，避免二次改坏。命中计数就是下一轮的判据。
        //
        // 覆盖范围：
        //   A. AbsDrawableView#setDrawable / #initIconSize  —— 基类几何入口
        //   B. 全部子类的 needAdjustCornerRadius / isIconClamped —— 圆角开关
        //   C. IconSurfaceRenderer / IconSurfaceRecord 全部方法 —— Surface 侧
        //   D. IconDrawableLoader#getIcon / 各 Drawable 的 draw —— 渲染侧
        //   E. IconSurface 构造函数 —— needAdjustCornerRadius 的真实来源
        runCatching {
            val probeCounts = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
            fun probeCount(id: String): Int =
                probeCounts.getOrPut(id) { java.util.concurrent.atomic.AtomicInteger() }.incrementAndGet()

            var probeN = 0
            val fdRoot = "com.android.launcher3.anim.floatingdrawable."
            val subClasses = listOf(
                "IconDrawableView", "IconScaleDrawable", "MorphIconDrawableView",
                "FolderIconDrawableView", "FolderScaleIconDrawableView",
                "CardDrawableView", "CardScaleDrawableView",
                "BreenoDrawableView", "DefaultIconDrawable",
            )
            for (sn in subClasses) {
                val c = runCatching { cl.loadClass(fdRoot + sn) }.getOrNull() ?: continue
                // B：圆角开关（PUBLIC FINAL，2 条指令，理论可被内联；先记下来看谁命中）
                for (mn in listOf("needAdjustCornerRadius", "isIconClamped")) {
                    val m = runCatching {
                        c.getDeclaredMethod(mn).apply { isAccessible = true }
                    }.getOrNull() ?: continue
                    runCatching {
                        hook(m).setId("icon_radius_probe_${sn}_$mn")
                            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                            .intercept { chain ->
                                val id = "icon_radius_probe_${sn}_$mn"
                                val n = probeCount(id)
                                if (n <= 6) {
                                    cseLog(Log.INFO, TAG, "event=icon_radius_probe hit=$id n=$n")
                                }
                                chain.proceed()
                            }
                        probeN++
                    }
                }
                // D：draw —— 看 1x1 到底是谁在画
                val dm = runCatching {
                    c.getDeclaredMethod("draw", android.graphics.Canvas::class.java)
                        .apply { isAccessible = true }
                }.getOrNull()
                if (dm != null) {
                    runCatching {
                        hook(dm).setId("icon_radius_probe_${sn}_draw")
                            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                            .intercept { chain ->
                                val id = "icon_radius_probe_${sn}_draw"
                                val n = probeCount(id)
                                if (n <= 6) {
                                    cseLog(Log.INFO, TAG, "event=icon_radius_probe hit=$id n=$n")
                                }
                                chain.proceed()
                            }
                        probeN++
                    }
                }
            }
            // E：IconSurface 构造函数 —— needAdjustCornerRadius 的真正来源
            runCatching {
                val isCls = cl.loadClass(fdRoot + "IconSurface")
                val ctor = isCls.declaredConstructors.firstOrNull { it.parameterTypes.size == 7 }
                if (ctor != null) {
                    ctor.isAccessible = true
                    hook(ctor).setId("icon_radius_probe_IconSurface_ctor")
                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                        .intercept { chain ->
                            val n = probeCount("icon_radius_probe_IconSurface_ctor")
                            if (n <= 8) {
                                // 参数序：sc, originalIconSize, supportIconExtended,
                                //        matchDevice, cropOffset, needAdjustCornerRadius,
                                //        cropWidthDirection
                                val a = chain.args.toTypedArray()
                                cseLog(
                                    Log.INFO, TAG,
                                    "event=icon_radius_probe hit=IconSurface_ctor " +
                                        "supportExt=${a.getOrNull(2)} matchDev=${a.getOrNull(3)} " +
                                        "cropOffset=${a.getOrNull(4)} " +
                                        "adjustRadius=${a.getOrNull(5)} " +
                                        "size=${a.getOrNull(1)} n=$n"
                                )
                            }
                            chain.proceed()
                        }
                    probeN++
                }
            }
            // C：IconSurfaceRenderer / IconSurfaceRecord 全方法（只记录，不改）
            for (cn in listOf(
                "com.android.launcher3.anim.iconsurfacemanager.surface.IconSurfaceRenderer",
                "com.android.launcher3.anim.iconsurfacemanager.surface.IconSurfaceRecord",
                "com.android.launcher3.anim.floatingdrawable.AbsDrawableView",
            )) {
                val c = runCatching { cl.loadClass(cn) }.getOrNull() ?: continue
                val short = c.simpleName
                for (m in c.declaredMethods) {
                    if (java.lang.reflect.Modifier.isAbstract(m.modifiers)) continue
                    if (m.name.contains("$")) continue
                    runCatching {
                        m.isAccessible = true
                        val id = "icon_radius_probe_${short}_${m.name}"
                        hook(m).setId(id)
                            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                            .intercept { chain ->
                                val n = probeCount(id)
                                if (n <= 4) {
                                    cseLog(Log.INFO, TAG, "event=icon_radius_probe hit=$id n=$n")
                                }
                                chain.proceed()
                            }
                        probeN++
                    }
                }
            }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=icon_radius_probe_all installed=$probeN"
            )
        }
        // ⑦ 内部 1px 总闸 —— dexdump 字节码实证 getDrawableView 开头
        //    就调 `com.android.common.util.s6.e()Z`（C17 版
        //    isLauncher1PxEnable：读 RUS 配置 + RLM 设备判定）。C17 上这个
        //    RUS 总闸默认关 → z17 等价判定恒 false → 图标全走缩放分支
        //    。静态方法，直接返回 true，
        //    与 L1 的 s6#j() 同款模式。
        runCatching {
            // 17.6.3 把 com.android.common.util.s6 整体迁到默认包 fk5。
            // 新类里 e()Z 仍是 1px 资格总闸（fk5#e() = !pf8.h(4)），
            // h()Z 是 L1 的解锁总闸（已由 installLauncherUnlockAnimHook1763 安装）。
            // 两者都是 static boolean 无参，只是类名不同；先试旧类，失败再试新类。
            val gateCls = runCatching { cl.loadClass("com.android.common.util.s6") }
                .getOrElse { runCatching { cl.loadClass(CLS_UNLOCK_GATE_NEW) }.getOrNull() }
            val e1px = gateCls?.declaredMethods?.firstOrNull {
                it.name == "e" && it.parameterTypes.isEmpty() &&
                    it.returnType == java.lang.Boolean.TYPE
            }
            if (e1px == null) {
                cseLog(
                    Log.WARN, TAG,
                    "event=install_hook result=miss id=icon_radius_1px_gate " +
                        "class=${gateCls?.name ?: "absent"}"
                )
            } else {
                e1px.isAccessible = true
                var gateLogged = false
                hook(e1px)
                    .setId("icon_radius_1px_gate")
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        if (!ICON_DYNAMIC_RADIUS_ENABLED) {
                            return@intercept chain.proceed()
                        }
                        if (!gateLogged) {
                            gateLogged = true
                            cseLog(
                                Log.INFO, TAG,
                                "event=icon_radius_1px_gate -> true (forced)"
                            )
                        }
                        true
                    }
                cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_radius_1px_gate")
            }
        }
        // ⑧ 最终执行点强制 + 诊断 —— dexdump 实证：真 onIconLoaded 被
        //    R8 单调用方内联进了 `onIconLoaded$default`（PUBLIC STATIC，
        //    875 指令，完整渲染逻辑，唯一调用 getDrawableView 处）。签名：
        //    (record, View, SurfaceSession, Launcher, Z cropHeight,
        //     LoadSurfaceSizeParams, Z radiusEnable, Drawable, Z support1px,
        //     Z hasStyleBounds, RectF, setup$2, RotationDirection, int, int)
        //    即 args[4]=cropHeight / args[6]=radiusEnable / args[8]=support1px。
        //    在这里直接改参数 = 决定性强制，不依赖 getDrawableView 钩子
        //    是否可达（/336 疑案：gdv 钩从未触发，但 s6.e() 触发 ——
        //    说明点击路径很可能根本没走到 getDrawableView，或走了云漾改写
        //    的分支；从源头 $default 强制绕开一切中间环节）。
        runCatching {
            val recCls = cl.loadClass(
                "com.android.launcher3.anim.iconsurfacemanager.surface.IconSurfaceRecord"
            )
            val oil = recCls.declaredMethods.firstOrNull {
                it.name == "onIconLoaded\$default" && it.parameterTypes.size == 15
            }
            if (oil == null) {
                cseLog(Log.WARN, TAG, "event=install_hook result=miss id=icon_radius_oil_force")
            } else {
                oil.isAccessible = true
                val oilLogs = java.util.concurrent.atomic.AtomicInteger()
                hook(oil)
                    .setId("icon_radius_oil_force")
                    .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                    .intercept { chain ->
                        var forced = false
                        if (ICON_DYNAMIC_RADIUS_ENABLED) {
                            runCatching {
                                val a = chain.args.toTypedArray()
                                a[4] = java.lang.Boolean.TRUE   // cropHeight：拉面条
                                a[6] = java.lang.Boolean.TRUE   // radiusEnable：圆角过渡
                                a[8] = java.lang.Boolean.TRUE   // support1px：资格 flag
                                forced = true
                                val n = oilLogs.incrementAndGet()
                                if (n <= 5) {
                                    cseLog(
                                        Log.INFO, TAG,
                                        "event=icon_radius_oil_force " +
                                            "drawable=${a.getOrNull(7)?.javaClass?.name} " +
                                            "pkg=${a.getOrNull(3)?.javaClass?.name} n=$n"
                                    )
                                }
                            }
                        }
                        val r = chain.proceed()
                        // 记录渲染走向（前 5 次）：onIconLoaded 内部还会调
                        // transferViewToSurface；若这里都没触发，说明点击路径
                        // 根本没进 onIconLoaded（preDraw 复用/stale 丢弃）。
                        if (forced && oilLogs.get() <= 5) {
                            runCatching {
                                cseLog(Log.INFO, TAG, "event=icon_radius_oil_done n=${oilLogs.get()}")
                            }
                        }
                        r
                    }
                cseLog(Log.INFO, TAG, "event=install_hook result=ok id=icon_radius_oil_force")
            }
        }
    }

    /** 字段强制命中计数（仅日志观证）。 */
    private val iconRadiusForceHits = java.util.concurrent.atomic.AtomicInteger()

    /** 字段强制命中日志节流（前 5 次，防逐图标刷屏）。 */
    private val iconRadiusHitLogs = java.util.concurrent.atomic.AtomicInteger()

    private fun logIconRadiusForceHit(host: Any, what: String) {
        iconRadiusForceHits.incrementAndGet()
        if (iconRadiusHitLogs.incrementAndGet() <= 5) {
            cseLog(
                Log.INFO, TAG,
                "event=icon_radius_force_hit class=${host.javaClass.name} $what " +
                    "total=${iconRadiusForceHits.get()}"
            )
        }
    }

    /** 沿继承链按字段名查找（合成字段名 R8 不改，稳定可靠）。 */
    private fun findFieldAny(o: Any, name: String): java.lang.reflect.Field? {
        var c: Class<*>? = o.javaClass
        while (c != null) {
            val f = try {
                c.getDeclaredField(name)
            } catch (t: Throwable) {
                null
            }
            if (f != null) {
                f.isAccessible = true
                return f
            }
            c = c.superclass
        }
        return null
    }

    /**
     * 在 IconViewCallback 实现对象（loadIconSurface$1 / drawIconSurface$2）
     * 上翻字段。C17 桌面 dexdump 实证：
     *
     *   IconSurfaceRecord$loadIconSurface$1 的字段：
     *     $session / $geometry(IconLayerGeometry) / $clickedView
     *     $loadSizeParams / $originRect / $callback / this$0
     *
     * 它的 onDrawableLoaded 里第一件事就是 `$geometry.getCropHeight()`，
     * 这个布尔直接喂进 onIconLoaded$default 的第 6 参（cropHeight），
     * 再传给 getDrawableView 的 args[4]。所以只要把 $geometry.cropHeight
     * 置 true，就等于「无条件走拉面条分支」。
     *
     * 原实现用「类型名尾缀 + boolFields.size==1」的启发式，实际
     * 从未命中（日志零 force_hit）—— 因为回调类字段远多于 1 个布尔。
     * 按合成字段名精确定位，完全绕开启发式。
     */
    private fun forceIconCallbackFields(self: Any, support1px: Boolean) {
        var hitGeometry = false
        // ① 精确：$geometry 字段（loadIconSurface$1）
        findFieldAny(self, "\$geometry")?.let { gf ->
            runCatching {
                val g = gf.get(self)
                if (g != null) {
                    hitGeometry = true
                    findInheritedField(g.javaClass, "cropHeight")?.let { cf ->
                        if (!cf.getBoolean(g)) {
                            cf.setBoolean(g, true)
                            logIconRadiusForceHit(self, "cropHeight=true(geometry)")
                        }
                    }
                }
            }
        }
        // ② 兜底：任何 IconLayerGeometry 类型字段
        if (!hitGeometry) {
            var c: Class<*>? = self.javaClass
            while (c != null) {
                for (f in c.declaredFields) {
                    runCatching {
                        f.isAccessible = true
                        val fn = f.type.name
                        when {
                            fn.endsWith("IconLayerGeometry") -> {
                                hitGeometry = true
                                val g = f.get(self)
                                if (g != null) {
                                    findInheritedField(g.javaClass, "cropHeight")?.let { cf ->
                                        if (!cf.getBoolean(g)) {
                                            cf.setBoolean(g, true)
                                            logIconRadiusForceHit(self, "cropHeight=true(field)")
                                        }
                                    }
                                }
                            }
                            fn.endsWith("IconLayerVisibility") -> {
                                val v = f.get(self)
                                if (v != null) {
                                    findInheritedField(v.javaClass, "radiusEnable")?.let { vf ->
                                        if (!vf.getBoolean(v)) {
                                            vf.setBoolean(v, true)
                                            logIconRadiusForceHit(self, "radiusEnable=true(vis)")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                c = c.superclass
            }
        }
    }

    /**
     * 等 `Application#attach(Context)` 再装桌面钩子，用 attach 时的
     * `ctx.classLoader` —— 这是桌面真正在用的 loader。云漾在场时它是云漾
     * 注入的 LauncherClassLoader（云漾把整个桌面类都换成自己的 patch 版），
     * 我们照样能钩到它的 `CustomRectFSpringAnim#O(SpringChannel,f,f)`，因为它
     * 的调参也走这个方法；云漾不在场时它就是原 PathClassLoader，行为不变。
     */
    private fun installLauncherHooksOnAppAttach() {
        val attach = runCatching {
            android.app.Application::class.java
                .getDeclaredMethod("attach", android.content.Context::class.java)
        }.getOrElse {
            cseLog(Log.WARN, TAG, "event=install_hook result=miss stage=L_boot_defer ex=attach_absent")
            return
        }
        runCatching {
            hook(attach)
                .setId("launcher_boot_loader")
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    chain.proceed()
                    if (launcherHooksInstalled.compareAndSet(false, true)) {
                        val ctx = chain.args.firstOrNull() as? android.content.Context
                        val cl = ctx?.classLoader
                        if (cl != null) {
                            cseLog(
                                Log.INFO, TAG,
                                "event=launcher_boot result=ok loader=${cl.javaClass.name}"
                            )
                            installLauncherUnlockAnimHook(cl)
                            // 返回桌面的预返回动画（BackNavigationInfo.type = 1 / RETURN_TO_HOME）。
                            // 跟手预览是桌面自己画的（不是 SystemUI），所以必须挂在这里。
                            // 解析不到对应类/方法时它会自己放弃并打日志，原生动画原样保留。
                            HomeBackPrediction.install(
                                cl,
                                log = { msg -> cseLog(Log.INFO, TAG, msg) },
                                enabled = { PREDICTIVE_BACK },
                                register = { m, id, cb ->
                                    hook(m)
                                        .setId(id)
                                        .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                                        .intercept(cb)
                                },
                                // 注册后对目标方法做 deoptimize，防 ART 内联绕过钩子。
                                deopt = { m -> runCatching { deoptimize(m) } },
                            )
                        }
                    }
                }
            cseLog(Log.INFO, TAG, "event=install_hook result=ok id=launcher_boot_loader")
        }.onFailure {
            cseLog(
                Log.WARN, TAG,
                "event=install_hook result=miss id=launcher_boot_loader ex=${it.javaClass.simpleName}"
            )
        }
    }

    // ------------------------------------------------------ 组装窗口 & 现场反馈

    // ------------------------------------------------- 1x1 九宫格切片
    //
    // C17 桌面 dexdump 实证（IconDrawableView#setDrawable, 4734a4 起）：
    // 大图标之所以「拉面条时四角不变形 + 圆角过渡」，是因为它把图标切成
    // 九宫格 —— 四角各一块、上下两条边各一块，拉伸时只有中间段被拉长。
    // 而 1x1 走的 IconScaleDrawable 是整张硬贴，所以只会整体变形。
    //
    // 【修正】/版本「切片成功但画面无变化」，根因是组装错：
    //   ① 四角直接复用了 row/col 的 left/right 原始切片，而原生
    //      IconDrawableView 的四角是再经 getLeftMiddleRightBgDrawable
    //      调 setBounds 裁过的（473230 / getDrawableBoundsOnCroppedWidth）；
    //   ② realTopBg / realBtmBg 用的是 getMiddleBgDrawableOnly 产出的
    //      半高/半宽居中块，直接塞 middleDrawable 是错的；
    //   ③ 切片顺序照抄了 decode 顺序，但 0120 那组（ih-rowOffset）才是
    //      **下方**两条边、0207 那组才是**上方**两条边 —— 上下搞反。
    //
    // 严格按 dex 的分支还原：
    //   src == null（图标 mBitmap 为空）→ 用 col 组（iconHeight 为界）切左右
    //   src != null                    → 用 row 组（iconWidth  为界）切上下
    //   再各按 (hasLeft, hasRight) 决定走全量裁切（getLeftMiddleRightBg）
    //   还是只取中段（getMiddleBgDrawableOnly）。
    //   算法一行没抄，全部反射委托给 IconDrawableView / AbsDrawableView 自己。

    /** 挂在 IconScaleDrawable 上的九宫格状态（弱引用存 view，防泄漏）。 */
    private class ScaleNinePatch(
        /** onDraw 顺序：realTopBg → topLeft → topRight → realBtmBg → btmLeft → btmRight */
        val topBg: android.graphics.drawable.Drawable?,
        val topLeft: android.graphics.drawable.Drawable?,
        val topRight: android.graphics.drawable.Drawable?,
        val btmBg: android.graphics.drawable.Drawable?,
        val btmLeft: android.graphics.drawable.Drawable?,
        val btmRight: android.graphics.drawable.Drawable?,
        /** 原图标裁掉空边后应落的 Rect（IconDrawableView 里是 calculateIconBounds 的结果）。 */
        val iconRect: android.graphics.Rect? = null,
    )

    /** view 实例 → 九宫格。WeakHashMap 保证 view 回收后条目一起消失。 */
    private val scaleNinePatchMap = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, ScaleNinePatch>()
    )

    /** draw 阶段取九宫格；没切成功返回 null（调用方退回原生硬贴）。 */
    private fun ninePatchOf(view: Any): ScaleNinePatch? = scaleNinePatchMap[view]

    // ====================================================================
    // 分层 —— 先有图层，圆角才可能是「裁」出来的
    // ====================================================================
    //
    // 前几轮一直失败，根子在没分层。
    //
    // 桌面 getDrawableView（dex 047a~04d3，IconScaleDrawable 分支）：
    //     = IconScaleDrawable
    //     = / = / = ← 三个都是「drawable 参数本身」
    //     invoke IconScaleDrawable#setDrawable
    //
    // 也就是说 1x1 走的这条路上：
    //     originalDrawable == background == foreground == 同一个对象
    // 而 IconScaleDrawable 类**只有一个实例字段** originalIconDrawable
    // （Class descriptor 里 Instance fields 只有它一条），background /
    // foreground 两个参数只做了 checkNotNullParameter，**一个字节都没存**。
    // 它的 draw 也只有两句：super.draw(canvas) + originalIconDrawable.draw(canvas)。
    //
    // 结论：IconScaleDrawable 是**单层容器**，天生没有背景层与内容层之分。
    // 所以「圆角裁切」在这里根本无处实施 —— 没有独立的层可以被裁。
    // 这也是为什么无论我怎么画（九宫格 / 位图烤圆角 / 清屏重绘），
    // 结果要么是「田」字、要么是色块、要么完全没变化。
    //
    // 而 2x2 走 MorphIconDrawableView（dex 04d9），它有两个独立来源：
    //   ① originalIconDrawable   —— 内容层（App 图标本身）
    //   ② realTopBgDrawable / realBtmBgDrawable + 四个 ExtentedDrawable
    //      —— 背景层（底板，独立于内容）
    // 再配合 setBounds 逐帧插值，才有「底板与图标分开动」的分层动画。
    //
    // ---- 本版做法 ----
    //
    // **先建立层次**，把层次关系打出来看清楚：
    //
    //   第 0 层：底板（圆角矩形填充）
    //   第 1 层：图标内容（原图，按内容区比例缩放，可以比底板小）
    //   第 2 层：圆角遮罩（把 0+1 一起裁成圆角）
    //
    // 层与层之间的缩放比由 [LayeredIconState] 明确记录，并且**每帧打印**：
    // 底板的 bounds、内容区的 bounds、两者的比例、圆角半径。
    // 有了这三组数字，"分层有没有建立起来"就不靠猜。
    //
    // 同时撤掉 的位图烤圆角 —— 那是「四周不明色块」的直接来源：
    // IconScaleDrawable#setDrawable 末尾会调
    //     BitmapDrawable.setTargetDensity(displayMetrics.densityDpi)
    // 把位图按 density 重新采样，我事先烤进位图的边缘填充色被插值扩散，
    // 于是图标四周出现一圈脏色。分层之后圆角由 draw 时的 clipPath 完成，
    // 位图完全不改，色块问题随之消失。

    /** 分层状态：底板 / 内容 / 圆角，三者各自独立的几何。 */
    private class LayeredIconState(
        /** 底板层：每帧按 design 尺寸铺满 */
        val plateBounds: android.graphics.RectF,
        /** 内容层：按原图比例，居中，可比底板小一圈 */
        val contentBounds: android.graphics.RectF,
        /** 圆角半径（屏幕像素，随底板尺寸变化） */
        val radius: Float,
        /** 圆角相对底板的归一化比例，用于验证是否随拉伸线性变化 */
        val radiusRatio: Float,
        /** 原图位图（不修改） */
        val bitmap: android.graphics.Bitmap,
    )

    /** view 实例 → 分层状态。WeakHashMap 保证 view 回收后条目一起消失。 */
    private val layeredStateMap = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, LayeredIconState>()
    )

    private val layerLogs = java.util.concurrent.atomic.AtomicInteger()

    /** 上一次打印的底板宽高，用来只在尺寸变化时打日志（避免每帧刷屏）。 */
    private val lastPlateSize = java.util.Collections.synchronizedMap(
        java.util.WeakHashMap<Any, IntArray>()
    )

    /** 从任意 Drawable 里抠出 Bitmap（BitmapDrawable / FastBitmapDrawable 都试）。 */
    private fun bitmapOfDrawable(d: android.graphics.drawable.Drawable): android.graphics.Bitmap? {
        (d as? android.graphics.drawable.BitmapDrawable)?.let {
            val b = runCatching { it.bitmap }.getOrNull()
            if (b != null) return b
        }
        runCatching {
            findFieldAny(d, "mBitmap")?.get(d) as? android.graphics.Bitmap
        }.getOrNull()?.let { return it }
        // 退化：光栅化到同尺寸空白位图
        val w = d.intrinsicWidth
        val h = d.intrinsicHeight
        if (w <= 0 || h <= 0) return null
        val out = runCatching {
            android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null
        runCatching {
            val c = android.graphics.Canvas(out)
            d.setBounds(0, 0, w, h)
            d.draw(c)
        }
        return out
    }

    /**
     * 圆角半径（屏幕像素）：优先问桌面，问不到按比例兜底。
     *
     * IconDrawableLoader.calcIconCornerRadius(Context, F iconSize, I spanX, I spanY)
     * 是 private static，反射即可。
     */
    private fun computeCornerRadius(view: Any, iconSize: Int): Float {
        runCatching {
            val ctx = view.javaClass.getMethod("getContext").invoke(view)
                as? android.content.Context
            if (ctx != null) {
                val loader = Class.forName(
                    "com.android.launcher3.anim.iconsurfacemanager.loader.IconDrawableLoader",
                    false, view.javaClass.classLoader
                )
                val m = loader.getDeclaredMethod(
                    "calcIconCornerRadius",
                    android.content.Context::class.java,
                    Float::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                )
                m.isAccessible = true
                val v = m.invoke(null, ctx, iconSize.toFloat(), 1, 1) as Float
                if (v > 0f) return v
            }
        }
        return iconSize * 0.24f
    }

    private val npLogs = java.util.concurrent.atomic.AtomicInteger()

    /** 沿继承链按名字+参数类型找方法（桌面类全混淆，只能靠形状定位）。 */
    private fun findMethodAny(
        cls: Class<*>,
        name: String,
        vararg params: Class<*>,
    ): java.lang.reflect.Method? {
        var c: Class<*>? = cls
        while (c != null) {
            runCatching {
                val m = c!!.getDeclaredMethod(name, *params)
                m.isAccessible = true
                return m
            }
            c = c.superclass
        }
        return null
    }

    /** 取 ExtentedDrawableSet 的 left/middle/right（实际是 Kotlin getter）。 */
    private fun edSetPart(set: Any?, which: String): android.graphics.drawable.Drawable? {
        if (set == null) return null
        val getter = "get" + which.replaceFirstChar { it.uppercaseChar() }
        return runCatching { findMethodAny(set.javaClass, getter)?.invoke(set) }
            .getOrNull() as? android.graphics.drawable.Drawable
    }

    /**
     * 把 IconDrawableView 的九宫格能力搬到 IconScaleDrawable 上。
     *
     * 前置条件全部由 IconScaleDrawable#setDrawable 原生逻辑保证（本函数在其
     * proceed 之后调用）：originalIconDrawable 已赋值、HARDWARE 位图已
     * copy 成 ARGB_8888（切片算法依赖 getPixels）。
     */
    private fun buildNinePatchOnScaleDrawable(self: Any, calc: Any?): Boolean {
        if (calc == null) {
            val n = npLogs.incrementAndGet()
            if (n <= 8) cseLog(Log.WARN, TAG, "event=icon_radius_slice_fail reason=calc_null n=$n")
            return false
        }
        val icon = runCatching {
            findFieldAny(self, "originalIconDrawable")?.get(self)
                as? android.graphics.drawable.Drawable
        }.getOrNull() ?: return false
        val iw = icon.intrinsicWidth
        val ih = icon.intrinsicHeight
        if (iw <= 0 || ih <= 0) {
            val n = npLogs.incrementAndGet()
            if (n <= 8) cseLog(Log.WARN, TAG, "event=icon_radius_slice_fail reason=icon_size iw=$iw ih=$ih n=$n")
            return false
        }

        val designW = runCatching {
            self.javaClass.getMethod("getDesignWidth").invoke(self) as Int
        }.getOrNull() ?: return false
        val designH = runCatching {
            self.javaClass.getMethod("getDesignHeight").invoke(self) as Int
        }.getOrNull() ?: return false
        if (designW <= 0 || designH <= 0) {
            val n = npLogs.incrementAndGet()
            if (n <= 8) cseLog(Log.WARN, TAG, "event=icon_radius_slice_fail reason=design_size dw=$designW dh=$designH n=$n")
            return false
        }

        // ---- 把基类状态同步到计算器上 ----
        // 切片结果与原图 intrinsic 尺寸强相关，计算器必须看到和真实 view
        // 一致的 design 尺寸 / matchDevice / cropOffset 等。
        for (name in listOf(
            "designWidth", "designHeight", "originalWidth", "originalHeight",
            "containerSize", "matchDevice", "extendMaxOffset",
            "iconScreenshotBitmap", "realTopBgDrawable", "realBtmBgDrawable",
            "noNeedDrawIconSurface"
        )) {
            runCatching {
                val src = findFieldAny(self, name) ?: return@runCatching
                val dst = findFieldAny(calc, name) ?: return@runCatching
                if (src.type != dst.type) return@runCatching
                dst.set(calc, src.get(self))
            }
        }

        // ---- cropOffset 必须自己算 ----
        // cropOffset 是 IconDrawableView 的私有实例字段（dex field@aed8），
        // 只有它自己的 setDrawable 会赋值，而计算器从没跑过那条路径。
        // 不补齐它，getDrawableBoundsOnCroppedWidth 里的
        // `right - cropOffset` 会按 0 算 → 右边界溢出 → 右侧图块被画到屏幕外
        //。
        //
        // dex 473626（00ba 起）等价逻辑：
        //   alpha(orig[(iw-1), ih/2]) < 179  → cropOffset = ceil(designW / iw)
        val drawableCls = android.graphics.drawable.Drawable::class.java
        val boolCls = java.lang.Boolean.TYPE
        val cropOffset = runCatching {
            val bitmapOf = Class.forName("d1.b", false, self.javaClass.classLoader)
                .getMethod(
                    "a",
                    android.graphics.drawable.Drawable::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                )
            val bm = bitmapOf.invoke(null, icon, 0, 0, 7) as? android.graphics.Bitmap
                ?: throw IllegalStateException("no_bitmap")
            val a = android.graphics.Color.alpha(bm.getPixel(iw - 1, ih / 2))
            if (a < 179) Math.ceil(designW.toDouble() / iw).toInt() else 0
        }.getOrElse {
            npLogs.incrementAndGet().let { n ->
                if (n <= 8) cseLog(
                    Log.WARN, TAG,
                    "event=icon_radius_slice_fail at=cropOffset ex=${it.message} n=$n"
                )
            }
            0
        }
        runCatching { findFieldAny(calc, "cropOffset")?.setInt(calc, cropOffset) }
        npLogs.incrementAndGet().let { n ->
            if (n <= 8) cseLog(Log.INFO, TAG, "event=icon_radius_crop cropOffset=$cropOffset n=$n")
        }

        // ---- 先让切片看到的原图有真实像素 ----
        //
        // 的 icon_radius_bounds 是决定性证据：
        //     tl=0,0,540,522 ... embW=1x1  bgW=1x4
        // 九宫格六个 Drawable 的 intrinsic 全是 1×1 / 1×4 —— 它们是从一张
        // 1×1 的位图切出来的。原因链：
        //
        //   ① 那段「回调里把 support1px 置 true」虽然 已删，
        //      但 C17 另有一条路：`getExtentedDrawableSet` 里
        //      `extendMaxOffset = 0` 时，取核心位的循环一次都不跑，
        //      直接 createBitmap(bmp, 0, 0, 1, 1) —— 得到 1×1。
        //      1x1 图标本来就没有可延伸区，走这条「无延伸」分支是正常的。
        //   ② 正常大图标靠 bitmap 的 density 把 1px 撑成屏幕像素。
        //      但 不把 support1px 强改 true，计算器拿到的
        //      density 与真实 view 不一致，1×1 位图就真的只画 1 个像素。
        //
        // 所以这里不「自己重算切片」——那等于重写桌面算法：
        //   **在计算器实例上，用真实 view 的入参把 IconDrawableView 自己的
        //   setDrawable 完整跑一遍**，然后直接读它算好的七个字段
        //   （topLeftExtentedDrawable / topRightExtentedDrawable /
        //     btmLeftExtentedDrawable / btmRightExtentedDrawable /
        //     realTopBgDrawable / realBtmBgDrawable / originalIconDrawable）。
        //   那七个字段就是 onDraw 的全部输入，语义、顺序、bounds 全部由
        //   桌面自己保证，不会再出现「我组装的和它要的不一致」。
        var fromOwnSetDrawable = false
        // calc 是否已创建成功、真实 view 上有没有 iconScreenshotBitmap，
        // 这两个条件是 整段静默跳过的唯一入口 —— 必须打出来。
        runCatching {
            val bmpOfSelf = runCatching {
                findFieldAny(self, "iconScreenshotBitmap")?.get(self)
            }.getOrNull()
            npLogs.incrementAndGet().let { n ->
                if (n <= 10) cseLog(
                    Log.INFO, TAG,
                    "event=icon_radius_state calc=${calc != null} " +
                        "selfBmp=${(bmpOfSelf as? android.graphics.Bitmap)?.let { "${it.width}x${it.height}" }} " +
                        "calcBmp=${runCatching { findFieldAny(calc!!, "iconScreenshotBitmap")?.get(calc) }
                            .getOrNull().let { (it as? android.graphics.Bitmap)?.let { b: android.graphics.Bitmap -> "${b.width}x${b.height}" } }} " +
                        "icon=${iw}x$ih design=${designW}x$designH n=$n"
                )
            }
        }
        runCatching {
            val realBg = runCatching {
                findFieldAny(self, "iconScreenshotBitmap")?.get(self)
            }.getOrNull() as? android.graphics.Bitmap
            if (realBg != null) {
                // setDrawable(orig, background, foreground, dp, cropHeight)
                val bg = android.graphics.drawable.ColorDrawable(0)
                val fg = android.graphics.drawable.ColorDrawable(0)
                val dp = runCatching {
                    val m = findMethodAny(calc.javaClass, "getMatchDevice")
                    @Suppress("UNUSED_EXPRESSION") m
                    Class.forName(
                        "com.android.launcher3.DeviceProfile",
                        false, self.javaClass.classLoader
                    ).let { dc ->
                        // 真实 DeviceProfile 拿不到就传 null —— 原生只把它
                        // 当作可空入参（Kotlin 非空断言在 dex 里看不到）。
                        null as Any?
                    }
                }.getOrNull()
                @Suppress("UNUSED_VARIABLE") val unusedDp = dp
                val m = findMethodAny(
                    calc.javaClass, "setDrawable",
                    drawableCls, drawableCls, drawableCls,
                    Class.forName(
                        "com.android.launcher3.DeviceProfile",
                        false, self.javaClass.classLoader
                    ),
                    boolCls
                ) ?: throw IllegalStateException("no_setDrawable")
                m.invoke(calc, icon, bg, fg, null, false)
                fromOwnSetDrawable = true
                npLogs.incrementAndGet().let { n ->
                    if (n <= 8) cseLog(
                        Log.INFO, TAG,
                        "event=icon_radius_own_setDrawable ok=true n=$n"
                    )
                }
            }
        }.onFailure { t ->
            val real = if (t is java.lang.reflect.InvocationTargetException) {
                t.targetException ?: t
            } else t
            npLogs.incrementAndGet().let { n ->
                if (n <= 8) cseLog(
                    Log.WARN, TAG,
                    "event=icon_radius_own_setDrawable ok=false " +
                        "ex=${real.javaClass.simpleName}:${real.message} n=$n"
                )
            }
        }

        // rowOffset / columnOffset：IconDrawableView 里构造时写死的 2
        //（dex 0009/000b），作用是剔掉图标最外圈的空白描边。
        val viewCls = runCatching {
            Class.forName(
                "com.android.launcher3.anim.floatingdrawable.IconDrawableView",
                false, self.javaClass.classLoader
            )
        }.getOrNull()
        val rowOffset = runCatching {
            viewCls!!.getDeclaredField("rowOffset").apply { isAccessible = true }.getInt(calc)
        }.getOrElse { 2 }
        val colOffset = runCatching {
            viewCls!!.getDeclaredField("columnOffset").apply { isAccessible = true }.getInt(calc)
        }.getOrElse { 2 }

        val intCls = Int::class.javaPrimitiveType!!
        val floatCls = java.lang.Float.TYPE
        val rectCls = android.graphics.Rect::class.java
        val edSetCls = runCatching {
            Class.forName(
                "com.android.launcher3.anim.floatingdrawable.ExtentedDrawableSet",
                false, self.javaClass.classLoader
            )
        }.getOrNull()

        fun sliceFail(what: String, t: Throwable?) {
            val n = npLogs.incrementAndGet()
            if (n <= 10) {
                val real = if (t is java.lang.reflect.InvocationTargetException) {
                    t.targetException ?: t
                } else t
                cseLog(
                    Log.WARN, TAG,
                    "event=icon_radius_slice_fail at=$what " +
                        "ex=${real?.javaClass?.simpleName}:${real?.message} n=$n"
                )
            }
        }

        /** AbsDrawableView#getRowExtendedDrawable / getColumnExtendedDrawable */
        fun callSlice(methodName: String, vararg args: Any?): Any? {
            return runCatching {
                val m = findMethodAny(calc.javaClass, methodName, drawableCls, intCls, intCls, intCls, boolCls)
                    ?: throw IllegalStateException("no_$methodName")
                m.invoke(calc, *args)
            }.getOrElse { t ->
                sliceFail(methodName, t)
                null
            }
        }

        // ---- 第一步：算图标内容边界 ----
        // 原生是 calculateIconBounds(orig, designW, designH, matchDevice, rect)，
        // 它把过宽的图标按高度居中、过高的按宽度居中，结果写进 rect。
        // 原始图与 design 同比例时 rect == (0,0,designW,designH)。
        val rect = android.graphics.Rect()
        var boundsOk = false
        runCatching {
            val matchDevice = runCatching {
                findFieldAny(calc, "matchDevice")?.getBoolean(calc)
            }.getOrElse { false }
            val m = findMethodAny(
                calc.javaClass, "calculateIconBounds",
                drawableCls, intCls, intCls, boolCls, rectCls
            ) ?: throw IllegalStateException("no_calculateIconBounds")
            m.invoke(calc, icon, designW, designH, matchDevice, rect)
            boundsOk = true
        }.onFailure { sliceFail("calculateIconBounds", it) }
        if (!boundsOk) rect.set(0, 0, designW, designH)

        // ---- 第二步：cropOffset 已在上面算好 ----

        // ---- 第三步：按原生分支切两刀 ----
        // src == null → col 组（以 iconHeight 为界，切左右两条边）
        // src != null → row 组（以 iconWidth  为界，切上下两条边）
        val src = runCatching {
            findFieldAny(self, "iconScreenshotBitmap")?.get(self)
        }.getOrNull()

        val rowSet = if (src != null) {
            callSlice("getRowExtendedDrawable", icon, ih - rowOffset, iw, 0, true)
        } else null
        val colSet = if (src == null) {
            callSlice("getColumnExtendedDrawable", icon, iw - colOffset, ih, 0, true)
        } else null

        runCatching {
            val n = npLogs.incrementAndGet()
            if (n <= 6) cseLog(
                Log.INFO, TAG,
                "event=icon_radius_slice row=${rowSet?.javaClass?.simpleName} " +
                    "col=${colSet?.javaClass?.simpleName} src=${src != null} " +
                    "icon=${iw}x$ih design=${designW}x$designH " +
                    "rect=${rect.width()}x${rect.height()} crop=$cropOffset n=$n"
            )
        }

        // ---- 优先直接搬 IconDrawableView 自己算好的七个字段 ----
        // 这是 onDraw 的完整输入，语义与顺序都由桌面保证。
        fun fieldDrawable(obj: Any, name: String) = runCatching {
            findFieldAny(obj, name)?.get(obj) as? android.graphics.drawable.Drawable
        }.getOrNull()

        if (fromOwnSetDrawable) {
            val ownTl = fieldDrawable(calc, "topLeftExtentedDrawable")
            val ownTr = fieldDrawable(calc, "topRightExtentedDrawable")
            val ownBl = fieldDrawable(calc, "btmLeftExtentedDrawable")
            val ownBr = fieldDrawable(calc, "btmRightExtentedDrawable")
            val ownTbg = fieldDrawable(calc, "realTopBgDrawable")
            val ownBbg = fieldDrawable(calc, "realBtmBgDrawable")
            val own = listOf(ownTl, ownTr, ownBl, ownBr, ownTbg, ownBbg)
            if (own.any { it != null }) {
                npLogs.incrementAndGet().let { n ->
                    if (n <= 8) cseLog(
                        Log.INFO, TAG,
                        "event=icon_radius_own_parts n=$n " +
                            "tl=${ownTl != null} tr=${ownTr != null} " +
                            "bl=${ownBl != null} br=${ownBr != null} " +
                            "tbg=${ownTbg != null} bbg=${ownBbg != null} " +
                            "embW=${ownTl?.intrinsicWidth}x${ownTl?.intrinsicHeight} " +
                            "bgW=${ownTbg?.intrinsicWidth}x${ownTbg?.intrinsicHeight}"
                    )
                }
                scaleNinePatchMap[self] = ScaleNinePatch(
                    topBg = ownTbg, topLeft = ownTl, topRight = ownTr,
                    btmBg = ownBbg, btmLeft = ownBl, btmRight = ownBr,
                    iconRect = android.graphics.Rect(rect),
                )
                return true
            }
        }

        // ---- 兜底：手动组装 ----

        fun hasLR(set: Any?) =
            edSetPart(set, "leftDrawable") != null && edSetPart(set, "rightDrawable") != null

        // getLeftMiddleRightBgDrawable(Z isRow, F w, F h, Set, F ratio, Z, Rect)
        fun callLmrBg(
            isRow: Boolean, w: Float, h: Float, set: Any?, ratio: Float, flag: Boolean
        ): Any? = runCatching {
            val m = findMethodAny(
                calc.javaClass, "getLeftMiddleRightBgDrawable",
                boolCls, floatCls, floatCls, edSetCls!!, floatCls, boolCls, rectCls
            ) ?: throw IllegalStateException("no_getLeftMiddleRightBgDrawable")
            m.invoke(calc, isRow, w, h, set, ratio, flag, rect)
        }.getOrElse { t ->
            sliceFail("getLeftMiddleRightBgDrawable", t)
            null
        }

        // getMiddleBgDrawableOnly(Z isRow, F w, F h, Set, Z, Rect) —— PRIVATE STATIC
        fun callMidOnly(
            isRow: Boolean, w: Float, h: Float, set: Any?, flag: Boolean
        ): android.graphics.drawable.Drawable? = runCatching {
            val m = findMethodAny(
                calc.javaClass, "getMiddleBgDrawableOnly",
                boolCls, floatCls, floatCls, edSetCls!!, boolCls, rectCls
            ) ?: throw IllegalStateException("no_getMiddleBgDrawableOnly")
            m.invoke(null, isRow, w, h, set, flag, rect) as? android.graphics.drawable.Drawable
        }.getOrElse { t ->
            sliceFail("getMiddleBgDrawableOnly", t)
            null
        }

        // ratio = min(designW/iw, designH/ih)，原生是 xt.i.d(...)
        val ratio = runCatching {
            Math.min(designW.toFloat() / iw, designH.toFloat() / ih)
        }.getOrElse { 1f }
        val fw = designW.toFloat()
        val fh = designH.toFloat()

        var topLeft: android.graphics.drawable.Drawable? = null
        var topRight: android.graphics.drawable.Drawable? = null
        var topBg: android.graphics.drawable.Drawable? = null
        var btmLeft: android.graphics.drawable.Drawable? = null
        var btmRight: android.graphics.drawable.Drawable? = null
        var btmBg: android.graphics.drawable.Drawable? = null

        if (rowSet != null) {
            // ---- src != null：row 组（上下） ----
            // 0120 组：下方两条边 / 0161 组：上方两条边（dex 顺序，勿倒）
            if (hasLR(rowSet)) {
                val s = callLmrBg(true, fw, fh, rowSet, ratio, true)
                btmLeft = edSetPart(s, "leftDrawable")
                btmBg = edSetPart(s, "middleDrawable")
                btmRight = edSetPart(s, "rightDrawable")
            } else {
                btmBg = callMidOnly(true, fw, fh, rowSet, true)
            }
            // 第二组：从图标左上角切顶部
            val rowTop = callSlice("getRowExtendedDrawable", icon, 0, iw, 0, false)
            if (hasLR(rowTop)) {
                val s = callLmrBg(true, fw, fh, rowTop, ratio, false)
                topLeft = edSetPart(s, "leftDrawable")
                topBg = edSetPart(s, "middleDrawable")
                topRight = edSetPart(s, "rightDrawable")
            } else {
                topBg = callMidOnly(true, fw, fh, rowTop, false)
            }
        } else if (colSet != null) {
            // ---- src == null：col 组（左右） ----
            // 01c6 组：左/右两条边 / 0207 组：同样是左右但以 0 为界（兜底）
            if (hasLR(colSet)) {
                val s = callLmrBg(false, fw, fh, colSet, ratio, true)
                btmLeft = edSetPart(s, "leftDrawable")
                btmBg = edSetPart(s, "middleDrawable")
                btmRight = edSetPart(s, "rightDrawable")
            } else {
                btmBg = callMidOnly(false, fw, fh, colSet, true)
            }
            val colTop = callSlice("getColumnExtendedDrawable", icon, 0, ih, 0, false)
            if (hasLR(colTop)) {
                val s = callLmrBg(false, fw, fh, colTop, ratio, false)
                topLeft = edSetPart(s, "leftDrawable")
                topBg = edSetPart(s, "middleDrawable")
                topRight = edSetPart(s, "rightDrawable")
            } else {
                topBg = callMidOnly(false, fw, fh, colTop, false)
            }
        }

        val anyPart = listOf(topLeft, topRight, topBg, btmLeft, btmRight, btmBg).any { it != null }
        if (!anyPart) {
            val n = npLogs.incrementAndGet()
            if (n <= 8) cseLog(
                Log.WARN, TAG,
                "event=icon_radius_slice_fail reason=all_parts_null " +
                    "row=${rowSet != null} col=${colSet != null} n=$n"
            )
            return false
        }

        // ---- 第四步：原图标只保留中间那一块 ----
        // 原生最后一句是 originalIconDrawable.setBounds(rect)，而 rect 是裁过
        // 的内容框。漏了这步，原图整张铺满 → 把九宫格全盖住，这正是
        // 「ok=true 但画面原样」的直接原因。
        runCatching {
            val ir = android.graphics.Rect(
                rect.left + cropOffset,
                rect.top,
                rect.right - cropOffset,
                rect.bottom
            )
            if (ir.width() > 0 && ir.height() > 0) icon.bounds = ir
        }

        scaleNinePatchMap[self] = ScaleNinePatch(
            topBg = topBg, topLeft = topLeft, topRight = topRight,
            btmBg = btmBg, btmLeft = btmLeft, btmRight = btmRight,
            iconRect = android.graphics.Rect(rect),
        )
        // 诊断：把六块的 bounds 打出来。
        // 六个 Rect 都在 0..1080（design 空间），而 draw 拿到的 canvas 是
        // surface 的、尺寸只有约 246px —— 这就是「田」字错位的根源候选。
        npLogs.incrementAndGet().let { n ->
            if (n <= 4) {
                fun b(d: android.graphics.drawable.Drawable?): String =
                    d?.let { "${it.bounds.left},${it.bounds.top},${it.bounds.right},${it.bounds.bottom}" }
                        ?: "null"
                cseLog(
                    Log.INFO, TAG,
                    "event=icon_radius_bounds n=$n " +
                        "tl=${b(topLeft)} tr=${b(topRight)} bl=${b(btmLeft)} br=${b(btmRight)} " +
                        "tbg=${b(topBg)} bbg=${b(btmBg)} " +
                        "icon=${icon.bounds.left},${icon.bounds.top},${icon.bounds.right},${icon.bounds.bottom} " +
                        "embW=${topLeft?.intrinsicWidth}x${topLeft?.intrinsicHeight} " +
                        "bgW=${topBg?.intrinsicWidth}x${topBg?.intrinsicHeight}"
                )
            }
        }
        return true
    }


    /** 已动态装过 step 钩子的运行时类（Identity 语义）。 */

    /** 沿继承链上溯找字段（SpringHolder 字段可能声明在父类）。 */
    private fun findInheritedField(cls: Class<*>, name: String): java.lang.reflect.Field? {
        var c: Class<*>? = cls
        while (c != null) {
            runCatching {
                return c.getDeclaredField(name).apply { isAccessible = true }
            }
            c = c.superclass
        }
        return null
    }





    // ------------------------------------------------------------------









    /**
     * L1：解锁动画总闸 `com.android.common.util.s6#j()Z`（isUnLockAnimDisable）。
     *
     * dexsql 实证：`j()` 的 10 个调用方**全部**落在解锁动画链上
     * （Launcher.onCreate ×2 / onScreenLockStateChange / onStop /
     * hideDragLayerForScreenLock / tryKeepScreenLockState /
     * OplusDragLayer / OplusWorkspace / DragLayerStateTranslationAnimation /
     * keyguardservice.a.h / integration.ui.a.q），是总闸而非局部开关。
     *
     * 开关打开时强制返回 false = 「不禁用」，把 ROM 可能默认关掉的解锁动画
     * 拉起来（否则 L3 的 b.b 根本不会被调用）；关闭时完全放行原生。
     */
    private fun installUnlockAnimGateHook(cl: ClassLoader) {
        val cls = cl.loadClass(CLS_KG_S6)
        val m = cls.declaredMethods.firstOrNull {
            it.name == "j" && it.parameterTypes.isEmpty() &&
                it.returnType == java.lang.Boolean.TYPE
        } ?: throw NoSuchMethodException("$CLS_KG_S6#j()Z")
        m.isAccessible = true
        var logged = false
        hook(m)
            .setId("unlock_anim_gate")
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                refreshConfigSilently()
                if (!UNLOCK_ANIM_ENABLED) {
                    chain.proceed()
                } else {
                    if (!logged) {
                        logged = true
                        cseLog(
                            Log.INFO, TAG,
                            "event=unlock_anim_gate result=forced " +
                                "target=$CLS_KG_S6#j()Z -> false(isUnLockAnimDisable=false)"
                        )
                    }
                    false
                }
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=unlock_anim_gate target=$CLS_KG_S6#j()Z"
        )
    }

    /**
     * L2：锁屏时钟连贯动画构造器
     * `com.android.keyguardservice.UnlockAnimHelper#e(c$a, ShortcutAndWidgetContainer, ShortcutAndWidgetContainer)`。
     *
     * dexsql 实证：`e` 的**唯一**调用方是 `OplusWorkspace#doUnlockAnim`，且返回值
     * 非空时 doUnlockAnim **只播时钟动画**（跳过 b.b 的图标/快捷栏动画）。
     * 返回值的门控在里面：`s6.g`（模糊总闸）/ 各处 null / 文件夹打开中 → 本就返回 null。
     *
     * 开关打开时强制返回 null = 不做时钟物理位移，让 doUnlockAnim 落到
     * b.b 分支（再由 L3 接管成 Pixel 缩放落位）；关闭时完全放行，时钟连贯
     * 动画原样播放。
     */
    private fun installUnlockClockAnimHook(cl: ClassLoader) {
        val cls = cl.loadClass(CLS_UNLOCK_ANIM_HELPER)
        val m = cls.declaredMethods.firstOrNull {
            it.name == "e" && it.parameterTypes.size == 3 &&
                it.returnType.name.endsWith("StackEditAnimationSet")
        } ?: throw NoSuchMethodException("$CLS_UNLOCK_ANIM_HELPER#e(c\$a,SWC,SWC)")
        m.isAccessible = true
        var logged = false
        hook(m)
            .setId("unlock_clock_anim")
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                refreshConfigSilently()
                if (UNLOCK_ANIM_ENABLED) {
                    if (!logged) {
                        logged = true
                        cseLog(
                            Log.INFO, TAG,
                            "event=unlock_clock_anim result=nulled " +
                                "reason=no_clock_displacement(pixel workspace zoom only)"
                        )
                    }
                    null
                } else {
                    chain.proceed()
                }
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=unlock_clock_anim target=$CLS_UNLOCK_ANIM_HELPER#e"
        )
    }

    /**
     * L3：`keyguardservice.b#b(ShortcutAndWidgetContainer, OplusHotseat,
     * OplusPageIndicator, Launcher, AnimatorSet, int, c$a)` —— Pixel 档整体替换。
     *
     * 原生实现（jadx 全量反编译）做四件事：
     *   ① dragLayer alpha 0→1（时长 `f(0.01f,200,200,200)` ≈ 2ms，延迟 33ms，LINEAR）；
     *   ② 快捷栏/页面指示器/底部搜索 translationY 压到屏幕下方再弹簧上浮
     *      （起点写在静态字段 `b.a` = sDissmissHotseatTranslateY）；
     *   ③ 图标按「距屏幕中心距离」分 5 组，scale 5.0/6.0 → 1.0 错峰弹入；
     *   ④ 标签 alpha 0→1（`d3.c` 监听器逐 child 调 setAlphaWithoutIcon/setTextAlpha）。
     *
     * 按 **Pixel Launcher（AOSP Launcher3 `WorkspaceUnlockAnim`）** 的
     * 全屏缩放落位重写，替掉 的纯淡入（用户反馈「效果不理想，我要的是
     * pixellauncher 同款进入桌面时的全屏图标缩放动画」）：
     *   - 缩放对象是 **dragLayer**：jadx 读 launcher.xml 实证 OplusDragLayer
     *     直接包含 OplusWorkspace + OplusHotseat + OplusPageIndicator，
     *     缩它 = 全屏图标一起缩；
     *   - pivot **保持默认 (0,0)（dragLayer 左上角）**：AOSP 的
     *     `workspace.setPivotToScaleWithSelf(hotseat)` 语义是把 hotseat 的
     *     pivot 对齐到 workspace 的 pivot（Workspace 从不改自身 pivot，即
     *     默认 0,0），使 workspace+hotseat 作为**同一个刚体**绕该点缩放
     *     （见 /tmp/l3src/src_com_android_launcher3_Workspace.java:3815 逐字）。
     *     缩放父容器 dragLayer 时，所有子 view 自动绕同一 pivot 缩放，
     *     与该合成结果数学等价，无需逐个设置 pivot；
     *   - 曲线逐字取 `WorkspaceUnlockAnim#setUnlockAmount`：
     *     scale = 0.9 + 0.1 × amount、translationY = -15dp × (1 - amount)、
     *     alpha = amount；时长/延迟/插值器见 [PIXEL_UNLOCK_DURATION_MS] 等
     *     常量注释（Android 16 世代 SystemUI 侧合同）。
     *
     * ② 的起点位置由原生自己写，若不播弹簧就必须**手动归位**，否则快捷栏/
     * 指示器会留在屏幕外（本替换的第一步就是复位）；③ 拆成**两层**：
     * 整层 dragLayer 缩放落位 **+** 逐图标错峰落位（四周先、中央后，见
     * [PIXEL_STAGGER_MAX_DELAY_MS]）；④ 标签淡入整体删除：由
     * dragLayer alpha 统一承担，原生的 `b.t`/`b.s` 清零与渲染切换由
     * [installUnlockRenderOptHook] 在作用域内压制。
     *
     * 补齐用户反馈的「缺少逐层图标位移动画」—— 录屏里是「屏幕四周
     * 图标最先播放、慢慢轮到屏幕中央」。只有整层缩放，图标之间无相对
     * 运动，所以看着「像 Pixel 的缩放，但没有那股波纹推进感」。
     *
     * 调用方共 4 处：`OplusWorkspace#doUnlockAnim` ×2（flags=0/1）与
     * `OplusWSNAnimationHelper#a` ×2（首次进桌面，flags=0/1）—— 都是同类场景，
     * 一并替换；`flags != 0` 是第二屏容器（swc2，hotseat/indicator 为 null），
     * 不做任何事 —— 避免两个容器对同一个 dragLayer 互相打架。
     */
    private fun installUnlockRevealPixelHook(cl: ClassLoader) {
        val bCls = cl.loadClass(CLS_KG_UTILS_B)
        val m = bCls.declaredMethods.firstOrNull {
            it.name == "b" && it.parameterTypes.size == 7 &&
                it.parameterTypes[4] == android.animation.AnimatorSet::class.java
        } ?: throw NoSuchMethodException("$CLS_KG_UTILS_B#b(SWC,Hotseat,Indicator,Launcher,AnimatorSet,int,c\$a)")
        m.isAccessible = true
        var logged = false
        hook(m)
            .setId("unlock_reveal_pixel")
            .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
            .intercept { chain ->
                refreshConfigSilently()
                if (!UNLOCK_ANIM_ENABLED || !UNLOCK_ENTER_ENABLED) {
                    return@intercept chain.proceed()
                }
                val ok = runCatching {
                    replaceUnlockAnimWithPixelReveal(chain.args, cl)
                }.isSuccess
                if (ok) {
                    if (!logged) {
                        logged = true
                        cseLog(
                            Log.INFO, TAG,
                            "event=unlock_reveal_pixel result=replaced mode=pixel " +
                                "v292: per-icon shrink-to-screen-center " +
                                "s0=" + UNLOCK_START_SCALE_PCT + "% trans=" + UNLOCK_TRANS_FACTOR_PCT + "% " +
                                UNLOCK_RING_COUNT + " rings x " + UNLOCK_RING_DELAY_MS + "ms, " +
                                "rise " + UNLOCK_ICON_DURATION_MS + "ms, fade " + UNLOCK_FADE_MS + "ms, " +
                                "startDelay " + UNLOCK_START_DELAY_MS + "ms, curve=(0.1,1,0.2,1); " +
                                "b.t/b.s suppressed in scope)"
                        )
                    }
                    null // 吞掉原生实现
                } else {
                    // 替换中途失败 → 回落原生，保证至少有 ColorOS 动画而不是黑屏。
                    log(
                        Log.WARN, TAG,
                        "event=unlock_reveal_pixel result=fallback reason=replace_failed " +
                            "-> native ColorOS anim"
                    )
                    chain.proceed()
                }
            }
        cseLog(
            Log.INFO, TAG,
            "event=install_hook result=ok id=unlock_reveal_pixel target=$CLS_KG_UTILS_B#b"
        )
    }

    /**
     * Pixel 档替换体：「dragLayer 全屏缩放落位」独立驱动，
     * 去掉整层 translationY，**整层 scale 也恒为 1** ——
     * 「缩放 + 向屏幕中心收缩」全部下放给逐图标（见
     * [PIXEL_STAGGER_START_SCALE]）。dragLayer 现在只承担 reset + alpha=1。
     *
     * 顺序即原生的依赖顺序 —— **先复位、后动画**：
     * 原生是「先压到屏幕下方再弹回」，我们不弹，所以必须自己把
     * 快捷栏/指示器/底部搜索放到终态；逐图标的 scale/pivot 走原生 `b.o`
     * 复位，逐图标的缩放与位移由本替换体的错峰动画承担。
     *
     * AOSP 依据（`WorkspaceUnlockAnim#setUnlockAmount`，Android 16 起已删、
     * 实现移入 Pixel 闭源树）：
     * ```
     * amountInverse = 1f - amount
     * scale         = START_SCALE + (1f - START_SCALE) * amount  // 0.9 → 1.0
     * translationY  = -dp(START_TRANSLATION_DP) * amountInverse  // 上方 15dp 落位
     * alpha         = amount
     * ```
     * 的偏离：AOSP 的 scale 是**整层**绕 workspace 默认 pivot (0,0) 做的；
     * 用户要的是绕**屏幕中心**、且要逐层错峰，所以改成逐图标
     * `scale × (0.85→1.0)` + `translation = −(1−s0)·(P − C)·(1−e)`，
     * 两者合成即「绕屏幕中心的刚体缩放」，同时保留 5 环错峰。
     *
     * 标签 ramp 整体删除 —— 原生 `b.t(swc, true)` 的标签清零与
     * `setMultiNodeEnable`/硬件层切换由 [installUnlockRenderOptHook] 在作用域
     * 内吞掉，标签 alpha 全程 =1，淡入由逐图标 alpha 通道承担（；
     * 是 dragLayer 整体 alpha，因「整体淡入」反馈改掉）。
     * 每帧 40 次反射 + 40 次 setTextAlpha 重绘是卡顿主因之一。
     */
    private fun replaceUnlockAnimWithPixelReveal(args: List<Any?>, cl: ClassLoader) {
        val container = args[0] as? android.view.ViewGroup ?: return
        val hotseat = args[1] as? android.view.View
        val pageIndicator = args[2] as? android.view.View
        val launcher = args[3]
        val animSet = args[4] as? android.animation.AnimatorSet
        val flags = (args[5] as? Int) ?: 0

        // ---- ① 复位（原生在动画过程中才做的事，这里直接给终态）----
        hotseat?.let { hs ->
            runCatching { hs.visibility = android.view.View.VISIBLE }
            runCatching { hs.translationY = 0f }
            runCatching { hs.alpha = 1f }
        }
        pageIndicator?.let { runCatching { it.translationY = 0f } }
        resolveBottomSearchView(cl)?.let { bs ->
            runCatching { bs.translationY = 0f }
            runCatching { bs.alpha = 1f }
        }
        // 原生 b.b 第一行就写 b.f = true（解锁动画运行中位），OplusWorkspace$11
        // 结束时经 b.p 清零 —— 照抄以保持其它组件（滚动压制等）行为一致。
        runCatching {
            val fField = cl.loadClass(CLS_KG_UTILS_B).getDeclaredField("f")
            fField.isAccessible = true
            fField.setBoolean(null, true)
        }
        // 图标 scale/pivot 复位（原生 b.o：scale=1、pivot=中心、大文件夹还原滤镜）
        runCatching { invokeBStatic(cl, "o", 1, container) }
        // 不强制子项可见性 —— 官方默认行为是锁屏期间桌面时钟等
        // 组件保持隐藏、由系统自己的动画/逻辑决定显示时机；无差别
        // setVisibility(VISIBLE) 会让时钟组件提前点亮（双时钟）。
        // 容器 alpha + 关裁剪（原生动画末尾同样做，防图标投影被切）
        runCatching {
            container.alpha = 1f
            container.clipChildren = false
            container.clipToPadding = false
            container.clipBounds = null
        }

        // ---- ② dragLayer 缩放落位（AOSP WorkspaceUnlockAnim 逐字曲线）----
        // **真实动画不放进 animSet**。实测（用户录屏 30fps 逐帧）：
        // 调用方把 animSet 交给 `OplusRenderNodeAnimator.createRenderValueAnimator`
        // （framework 层 com.oplus.view，源码不可得）包装驱动后，无论子动画声明
        // 多长，实际过渡都被压缩到 ~150ms ——
        // 这正是「顿一下（实为跳变）+ 观感不明显」的根因。真实动画由**本替换体
        // 自行 start**（不经 animSet / 不经 render 包装），时长与插值器完全自控；
        // animSet 里只放一个 0ms 占位，让调用方流程照走。
        //
        // alpha 通道交还调用方：doUnlockAnim 先把 dragLayer.alpha 置 0，其
        // onAnimationEnd 会经 `OplusAsyncAnimatorUtils.setAlpha` +
        // `getAnimationImpl().j(1.0f, 128)` 做一次 128ms 异步淡入 —— 免费、
        // 与原生同通道；我们若自己 ramp alpha，会被 end 回调的恢复覆盖成闪烁。
        // 本动画只驱动 scale + translationY（RenderNode 属性，不触发重绘）。
        //
        // flags==0 才是主屏容器；flags!=0 是第二屏 swc2（hotseat/indicator 为
        // null），原生对 dragLayer 的动画同样只做一次（b.b 里
        // `launcher != null && i7 == 0` 门控），这里照做。
        val dragLayer = runCatching { resolveDragLayer(launcher) }.getOrNull()
        if (dragLayer != null && flags == 0) {
            val startScale = PIXEL_UNLOCK_START_SCALE
            // **整层不做 translationY**。
            // /这里是 `translationY = -15dp × (1-amount)`（AOSP
            // WorkspaceUnlockAnim 的「从上落下」）。逐图标位移改成了
            // 用户确认的**从下往上**（+15dp → 0），若整层仍从上方 -15dp 落，
            // 两者方向相反：起始净位移 ≈ 0，过程中还因两条曲线不同步出现
            // 「先上后下」的往返 —— 图标浮起根本看不见。
            // 所以这 15dp 落位**整体下放给逐图标**。
            //
            // **整层 scale 也一并下放**（[PIXEL_UNLOCK_START_SCALE] 恒 1）。
            // 用户 反馈「图标几乎无缩放，所有图标从下往上淡入」不像 Pixel，
            // 期望「以屏幕中心为锚点，由偏中心位置非线性位移和放大到原位」。
            // 整层缩放有两个问题：① pivot 是 dragLayer 左上角 (0,0)，缩放时图标
            // 朝左上角收而不是朝屏幕中心收；② 它带着壁纸/搜索栏一起缩放，
            // 且无法参与逐层错峰（整层只有一个变换）。
            // 因此「缩放 + 向中心收缩」全部下放给逐图标，dragLayer 保持 1:1。
            // ---- ②-a 逐图标错峰目标：必须在预置 scale 之前采集 ----
            // dragLayer 一旦被设 scale，子 view 的屏幕坐标会带上该 transform，
            // 「距屏幕中心的归一化距离」必须在缩放前算，否则 r 全被压扁。
            val staggerTargets = buildStaggeredDropTargets(dragLayer, container, hotseat)
            // 新一轮解锁先取消上一轮（连续两次解锁间 doUnlockAnim 只 cancel
            // 自己的 render 包装，不管我们这两个独立动画）。
            // **必须在预置起始态之前 cancel**：两个动画的 cancel 回调都会把
            // scale / translationY 复位成终态，放在预置之后会把刚预置的起始态
            // 冲掉 —— 动画有 100ms startDelay，那 100ms 内桌面会以终态（无缩放
            // 无位移）显示、随后跳变到起始态，正是要避免的「反向跳变」。
            runCatching { pixelUnlockAnim?.cancel() }
            runCatching { pixelStaggerAnim?.cancel() }
            // 同步预置起始态（scale=1，即整层不缩放，见上方 注释）：
            // 占位 animSet 会让调用方的 onAnimationEnd 在一帧内触发并恢复
            // alpha=1 —— 若不预置，桌面会先以原尺寸闪现、再缩小再放大（反向
            // 跳变）。预置在 b.b 调用栈内同步完成，第一帧渲染前生效，无时序竞争。
            // translationY 置 0：上轮若被打断可能残留非零值，这里一并清掉。
            runCatching {
                dragLayer.scaleX = startScale
                dragLayer.scaleY = startScale
                dragLayer.translationY = 0f
                // **关掉整体淡入**。
                // 调用方 doUnlockAnim 在调 b.b 之前把 dragLayer.alpha 置 0，
                // onAnimationEnd 再经 `OplusAsyncAnimatorUtils.setAlpha` +
                // `getAnimationImpl().j(1.0f, 128)` 做一次 128ms 的**整体**淡入。
                // 一直沿用这条通道（当时没有逐图标 alpha），结果就是
                // 用户反馈的「整体淡入」—— 整屏同时亮起来，把逐图标的错峰
                // 淡入完全盖住。dragLayer 直接置 1，淡入只由逐图标
                // alpha 通道承担（最外环先亮，逐环推进到中心）。
                dragLayer.alpha = 1f
            }
            // 图标起始态同样同步预置：缩到 0.85 + 拽向屏幕中心 + alpha=0，
            // 随后各自按错峰窗口非线性放大/扩散并淡入
            // （方向与锚点依据见 [PIXEL_STAGGER_START_SCALE] 注释）。
            runCatching { presetStaggeredDrop(staggerTargets) }
            val scaleAnim = android.animation.ValueAnimator.ofFloat(0f, 1f)
            pixelUnlockAnim = scaleAnim
            scaleAnim.duration = PIXEL_UNLOCK_DURATION_MS
            scaleAnim.startDelay = UNLOCK_START_DELAY_MS
            // EMPHASIZED_DECELERATE：launcher 侧 `LauncherUnlockAnimationController`
            // 逐字确认 —— mWorkspaceAnimator.setInterpolator(EMPHASIZED_DECELERATE)，
            // duration/startDelay 由 SystemUI playUnlockAnimation(633L, delay) 直灌。
            scaleAnim.interpolator = android.view.animation.PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
            scaleAnim.addUpdateListener { va ->
                val amount = va.animatedValue as? Float ?: return@addUpdateListener
                val s = startScale + (1f - startScale) * amount
                dragLayer.scaleX = s
                dragLayer.scaleY = s
            }
            // 结束/取消都强制复位：原生 b.p 只复位 hotseat/indicator，
            // **不清 dragLayer 的 scale/translationY**（jadx 实证），漏一个
            // 0.97 的缩放出去桌面就永远小一圈。alpha=1 是兜底：若调用方
            // onAnimationEnd 的恢复条件（isInState(NORMAL) 等）不满足，
            // dragLayer.alpha 会停在 0 → 黑屏。
            scaleAnim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    dragLayer.scaleX = 1f
                    dragLayer.scaleY = 1f
                    dragLayer.translationY = 0f
                    dragLayer.alpha = 1f
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    onAnimationEnd(animation)
                }
            })
            // 自行启动（b.b 调用栈内，早于调用方 L818 的 animSet.start()）
            scaleAnim.start()
            // ---- ②-b 逐图标错峰落位（从下往上浮 + 淡入，与整层缩放并行、各自独立驱动）----
            runCatching { startStaggeredIconDrop(staggerTargets) }
            // 记录作用域：b.t/b.s 吞判定用（见 installUnlockRenderOptHook）
            pixelUnlockScopeViews.add(container)
            pixelUnlockScopeUntilUptimeMs = android.os.SystemClock.uptimeMillis() +
                UNLOCK_START_DELAY_MS + kotlin.math.max(
                    PIXEL_UNLOCK_DURATION_MS,
                    (UNLOCK_RING_COUNT - 1) * UNLOCK_RING_DELAY_MS + UNLOCK_ICON_DURATION_MS
                ) + 1300L
        }

        // ---- ③ animSet 占位 ----
        // animSet 只放一个 0ms 动画：调用方仍会正常 start / render 包装 / end
        // （onAnimationStart 里的 b.t/b.s 由 [installUnlockRenderOptHook] 吞掉，
        // onAnimationEnd 里的 alpha 恢复 + b.p 复位正是我们要的），但没有真实
        // 动画经 render 包装被压缩。第二屏（flags!=0）什么都不加。
        if (animSet != null && flags == 0) {
            val placeholder = android.animation.ValueAnimator.ofFloat(0f, 1f)
            placeholder.duration = 0L
            animSet.play(placeholder)
        }
    }

    // ===================== 逐图标错峰落位（从下往上 + 淡入） =====================
    //
    // 需求：用户 Pixel 实机录屏里「屏幕四周图标最先播放动画，慢慢轮到屏幕
    // 中央播放」。只有整层 dragLayer 缩放落位，缺这一层。
    //
    // 方向（关键）：**边缘 delay 小、中心 delay 大**。依据是录屏 3×3 网格
    // 分区量化 —— 外圈 onset 比中心早 ≈63ms、settle 比中心早 ≈205ms。
    // 与 ColorOS 原生 `b.b` **相反**（原生按格子到中心格的距离分 5 组，最近
    // 中心那组 delay=0L，即中心先；见 [PIXEL_STAGGER_MAX_DELAY_MS] 注释里
    // 的逐字代码），所以不能照抄原生顺序，只借它的错峰跨度。
    //
    // 实现刻意用**一个** ValueAnimator 驱动全部图标（每帧按各自的 delay 算
    // 局部进度），而不是每个图标一个 animator：
    //   - 只有一次调度、一个时间基准，图标之间的相对错峰不会因各自 start()
    //     的帧对齐误差而抖动；
    //   - 每帧只写 translationY（RenderNode 属性，不触发 measure/layout/draw），
    //     已验证这类纯属性写入不掉帧。

    /** 一个错峰落位目标：view + 它相对动画起点的延迟 + 起始态（结束时原样恢复）。 */
    private class StaggerTarget(
        val view: android.view.View,
        val delayMs: Long,
        val baseTranslationX: Float,
        val baseTranslationY: Float,
        val baseScaleX: Float,
        val baseScaleY: Float,
        val baseAlpha: Float,
        /** 绕屏幕中心收缩的起始偏移（px），动画结束时归零。 */
        val offsetX: Float,
        val offsetY: Float
    )

    /** 当前在跑的逐图标错峰动画（新一轮解锁先 cancel 旧轮）。 */
    @Volatile
    private var pixelStaggerAnim: android.animation.ValueAnimator? = null

    /**
     * 采集错峰目标：容器（当前页）的每个可见 child + hotseat 本体（AOSP 对
     * hotseat 是整体处理，不逐图标）。
     *
     * 必须在 dragLayer 被设置 scale 之前调用 —— 见 [replaceUnlockAnimWithPixelReveal] ②-a。
     *
     * 同时算出**绕屏幕中心收缩**的起始偏移 [StaggerTarget.offsetX] /
     * [StaggerTarget.offsetY]（= −(1−s0) × (图标中心 − 屏幕中心)），锚点是
     * [root]（= dragLayer）自身的中心，不是图标网格中心 —— 用户明确要求
     * 「以屏幕中心为锚点」。
     */
    private fun buildStaggeredDropTargets(
        root: android.view.View,
        container: android.view.ViewGroup,
        hotseat: android.view.View?
    ): List<StaggerTarget> {
        val cw = container.width.toFloat()
        val ch = container.height.toFloat()
        if (cw <= 0f || ch <= 0f) return emptyList()
        // 错峰参考中心取**图标网格自身**的中心，而不是整屏中心：整屏中心被
        // hotseat/导航栏往下拽，会让「底部行」算得比「顶部行」更靠中心、
        // 从而更晚播放；而录屏量化里底部中间格是最早的一档（0.17s，早于
        // 顶部行的 0.44s），即上下缘都是「四周」。
        val cc = centerInRoot(container, root) ?: return emptyList()
        val cx = cc[0]
        val cy = cc[1]
        val ax = cw / 2f
        val ay = ch / 2f
        // 收缩锚点 = dragLayer 自身中心（= 屏幕中心，用户指定）。
        // 起始缩放与位移系数均可在 UI 调节。
        val ax0 = root.width / 2f
        val ay0 = root.height / 2f
        val s0 = UNLOCK_START_SCALE_PCT / 100f
        val shrink = 1f - s0
        val tFac = UNLOCK_TRANS_FACTOR_PCT / 100f
        // 第一遍：只算归一化半径 r，顺便取到**实际最大 r**。
        // 必须做这一步归一化：r 是按「半宽/半高」归一到角落=1 的，但图标中心
        // 永远到不了角落（4 列时最外侧中心只到 0.75），实测 r 上限只有 ~0.78。
        // 若直接拿 r 分环，最外那档环永远没人落进去，5 环实际只用到 4 环，
        // 外圈和次外圈被并成一层 —— 这也是「逐层不明显」的一个成因。
        val raw = ArrayList<Triple<android.view.View, Float, FloatArray>>(container.childCount + 1)
        var maxR = 0f
        for (i in 0 until container.childCount) {
            val v = container.getChildAt(i) ?: continue
            if (v.visibility == android.view.View.GONE || v.width <= 0 || v.height <= 0) continue
            val c = centerInRoot(v, root) ?: continue
            val r = normalizedRadius(c[0], c[1], cx, cy, ax, ay)
            if (r > maxR) maxR = r
            raw.add(Triple(v, r, c))
        }
        // hotseat 在网格之外（下方），dy > 1 → r 被 clamp 到 1 → 环 0（最早），
        // 与最外圈图标同时起播（录屏里底部中间格正是最早的一档）。
        // 它不参与 maxR 统计（否则会把整屏半径抬到 1，压缩图标那几环的区分度）。
        val hotseatR = if (hotseat != null && hotseat.width > 0 && hotseat.height > 0) {
            centerInRoot(hotseat, root)?.let { normalizedRadius(it[0], it[1], cx, cy, ax, ay) }
        } else null
        if (maxR <= 0f) maxR = 1f

        // 第二遍：按 r/maxR 落到离散环上，并算出绕屏幕中心收缩的偏移。
        val out = ArrayList<StaggerTarget>(raw.size + 1)
        for ((v, r, c) in raw) {
            out.add(
                StaggerTarget(
                    v,
                    ringDelayMs(r / maxR),
                    v.translationX,
                    v.translationY,
                    v.scaleX,
                    v.scaleY,
                    fadeBaseAlpha(v.alpha),
                    -shrink * tFac * (c[0] - ax0),
                    -shrink * tFac * (c[1] - ay0)
                )
            )
        }
        if (hotseat != null && hotseatR != null) {
            val hc = centerInRoot(hotseat, root)
            out.add(
                StaggerTarget(
                    hotseat,
                    ringDelayMs(hotseatR / maxR),
                    hotseat.translationX,
                    hotseat.translationY,
                    hotseat.scaleX,
                    hotseat.scaleY,
                    fadeBaseAlpha(hotseat.alpha),
                    if (hc != null) -shrink * tFac * (hc[0] - ax0) else 0f,
                    if (hc != null) -shrink * tFac * (hc[1] - ay0) else 0f
                )
            )
        }
        return out
    }

    /**
     * 淡入的**终态** alpha。正常情况下就是采集到的 [a]（=1）；但若采集时刻
     * 调用方已经把 child alpha 清零了（"整体淡入"的另一种形态：父层 0 之外
     * 子层也 0），淡入到 0 就是「永远不出现」。这里兜底成 1 —— 解锁结束时
     * 图标本来就该是可见的。
     */
    private fun fadeBaseAlpha(a: Float): Float = if (a > 0.01f) a else 1f

    /** view 中心在 [root] 布局坐标系里的位置（不受 root 自身 transform 影响）。 */
    private fun centerInRoot(v: android.view.View, root: android.view.View): FloatArray? {
        var x = 0f
        var y = 0f
        var cur: android.view.View? = v
        while (cur != null && cur !== root) {
            x += cur.left + cur.translationX
            y += cur.top + cur.translationY
            // 父的滚动偏移要减掉（workspace 横向翻页时子 view 的屏幕位置会平移）
            val p = cur.parent as? android.view.View
            if (p != null) {
                x -= p.scrollX
                y -= p.scrollY
            }
            cur = p
        }
        if (cur !== root) return null // 不在 root 子树里
        return floatArrayOf(x + v.width / 2f, y + v.height / 2f)
    }

    /**
     * 归一化椭圆半径：0 = 正中，1 = 角落（以图标网格自身中心为原点）。
     * 调用方会再除以实测最大半径，见 [buildStaggeredDropTargets]。
     */
    private fun normalizedRadius(px: Float, py: Float, cx: Float, cy: Float, ax: Float, ay: Float): Float {
        val dx = (px - cx) / ax.coerceAtLeast(1f)
        val dy = (py - cy) / ay.coerceAtLeast(1f)
        return (kotlin.math.sqrt(dx * dx + dy * dy) / 1.4142135f).coerceIn(0f, 1f)
    }

    /**
     * 距中心越**近**延迟越**大** —— 即「四周先、中央后」。
     *
     * **离散环**。[rn] = 1（最外）→ 环 0（最早）；[rn] = 0（正中）→
     * 环 RING_COUNT-1（最晚）。层与层之间是台阶而不是斜坡（的连续斜坡
     * 被反馈「没有逐层动画 / 不明显」），依据见 [PIXEL_STAGGER_RING_COUNT]。
     */
    private fun ringDelayMs(rn: Float): Long {
        val ring = ((1f - rn) * UNLOCK_RING_COUNT).toInt()
            .coerceIn(0, UNLOCK_RING_COUNT - 1)
        return ring * UNLOCK_RING_DELAY_MS
    }

    /**
     * 像素位移量（dp → px）。位移改由「锚点收缩」算出
     * （-[PIXEL_STAGGER_START_SCALE] × 图标到屏幕中心的距离），本函数不
     * 参与动画，仅作为量级参考与回退路径保留。
     */
    @Suppress("unused")
    private fun staggerTransPx(v: android.view.View): Float =
        PIXEL_STAGGER_TRANS_DP * v.resources.displayMetrics.density

    /**
     * 同步预置起始态（在 b.b 调用栈内，第一帧渲染前生效）：
     *
     * `scaleX/scaleY = base × [PIXEL_STAGGER_START_SCALE]`、
     * `translationX/Y = base + offset`（offset 把图标拽向**屏幕中心**）、
     * `alpha = 0`。
     *
     * 三者在数学上等价于「绕屏幕中心做一次 s0 的刚体缩放」：
     * 图标中心 `P` → `C + s0·(P − C)`，自身尺寸 × s0。
     */
    private fun presetStaggeredDrop(targets: List<StaggerTarget>) {
        if (targets.isEmpty()) return
        val s0 = UNLOCK_START_SCALE_PCT / 100f
        for (t in targets) {
            t.view.scaleX = t.baseScaleX * s0
            t.view.scaleY = t.baseScaleY * s0
            t.view.translationX = t.baseTranslationX + t.offsetX
            t.view.translationY = t.baseTranslationY + t.offsetY
            t.view.alpha = 0f
        }
    }

    /**
     * 启动逐图标错峰落位（绕屏幕中心收缩 + 放大 + 淡入）：
     * 单个 ValueAnimator 线性推进时间，每帧按各目标的 delay 算局部进度。
     *
     * 每个图标在同一局部进度 `e` 上同时驱动三条通道：
     * ```
     * e = EMPHASIZED_DECELERATE(local / DURATION)          // 位移 + 缩放，260ms
     * scale     = base × (s0 + (1 − s0) × e)               // 由小变大
     * translation= base + offset × (1 − e)                 // 由偏中心回到原位
     * alpha     = base × min(local / FADE, 1)              // LINEAR，130ms
     * ```
     * 前两条合起来就是「以屏幕中心为锚点、由偏中心位置非线性位移和放大到
     * 原来的位置」。
     *
     * 通道结构与时长依据仍逐字对应 AOSP `StaggeredWorkspaceAnim#addStaggeredAnimationForView`：
     * ```
     * v.setTranslationY(mSpringTransY);
     * v.setAlpha(0);
     * ObjectAnimator alpha = ObjectAnimator.ofFloat(v, View.ALPHA, 0f, 1f);
     * alpha.setInterpolator(LINEAR);
     * alpha.setDuration(duration);
     * alpha.setStartDelay(startDelay);
     * ```
     * 三处刻意偏离 AOSP：
     *   1. 位移方向/锚点：AOSP 是 swipe-up 场景的固定方向；这里是用户确认的
     *      解锁场景 —— 绕**屏幕中心**收缩，不是统一的下方/上方；
     *   2. 淡入时长：AOSP 与位移同 duration，
     *      独立缩到 [PIXEL_STAGGER_FADE_MS]（130ms）；
     *   3. 多一条 scale 通道：AOSP 的逐图标只位移 + 淡入，缩放由 workspace
     *      整体承担；把缩放也下放到逐图标，锚点为屏幕中心。
     * 位移/缩放插值用 EMPHASIZED_DECELERATE（与整层同源），淡入用 LINEAR。
     */
    private fun startStaggeredIconDrop(targets: List<StaggerTarget>) {
        if (targets.isEmpty()) return
        val s0 = UNLOCK_START_SCALE_PCT / 100f
        // 插值器可由 UI 选择（默认 DECELERATE 语义的最陡快→慢贝塞尔
        // (0.1,1,0.2,1) —— 用户 反馈 EMPHASIZED_DECELERATE 观感太「平」）。
        val interp = unlockCurveInterpolator
        // 注意：**这里不 cancel 上一轮**。cancel 会触发 onAnimationCancel 把
        // 各属性复位成终态，而本函数是在预置之后才被调用的，会把刚预置的起始态
        // 冲掉（于是 startDelay 的 100ms 内图标以终态显示、随后跳变）。
        // 取消统一提前到 [replaceUnlockAnimWithPixelReveal] 的 ②-a 里做。
        val maxDelay = (UNLOCK_RING_COUNT - 1) * UNLOCK_RING_DELAY_MS
        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f)
        pixelStaggerAnim = anim
        anim.duration = maxDelay + UNLOCK_ICON_DURATION_MS
        anim.startDelay = UNLOCK_START_DELAY_MS
        // 时间轴线性；插值在局部进度上做（否则错峰窗口会被曲线整体扭曲）
        anim.interpolator = android.view.animation.LinearInterpolator()
        anim.addUpdateListener { va ->
            val now = va.currentPlayTime
            for (t in targets) {
                val local = (now - t.delayMs).toFloat()
                val p = (local / UNLOCK_ICON_DURATION_MS).coerceIn(0f, 1f)
                val e = interp.getInterpolation(p)
                // 缩放：base × s0 → base × 1（绕图标自身中心）
                t.view.scaleX = t.baseScaleX * (s0 + (1f - s0) * e)
                t.view.scaleY = t.baseScaleY * (s0 + (1f - s0) * e)
                // 位移：base + offset（偏中心）→ base（原位）
                t.view.translationX = t.baseTranslationX + t.offsetX * (1f - e)
                t.view.translationY = t.baseTranslationY + t.offsetY * (1f - e)
                // 淡入：0 → baseAlpha，LINEAR，**130ms**（比位移短）
                val pf = (local / UNLOCK_FADE_MS).coerceIn(0f, 1f)
                t.view.alpha = t.baseAlpha * pf
            }
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                for (t in targets) {
                    t.view.scaleX = t.baseScaleX
                    t.view.scaleY = t.baseScaleY
                    t.view.translationX = t.baseTranslationX
                    t.view.translationY = t.baseTranslationY
                    t.view.alpha = t.baseAlpha
                }
            }

            override fun onAnimationCancel(animation: android.animation.Animator) {
                onAnimationEnd(animation)
            }
        })
        anim.start()
    }

    // ===================== b.t / b.s 压制 =====================
    //
    // 原生解锁链在 onAnimationStart 里调 `b.t(swc, true)` + `b.s(swc, true)`：
    //   b.t：逐 child `setMultiNodeEnable(true)`（图标文本切到**独立 RenderNode**
    //        渲染）+ TEXT 节点 setLayerType(HARDWARE)（经 b.k）+ 标签 alpha 清零；
    //   b.s：逐 child 文本 setLayerType(LAYER_TYPE_HARDWARE) + 隐藏卡片指示器。
    // 一次解锁 = 几十个图标 × 多次渲染层切换 → **起手顿一下**；且多节点渲染让
    // 标签/图标走与父容器 matrix 不同的绘制路径 → 观感「单个图标各自动」而非
    // 整层缩放。
    // Pixel 替换体不需要这些（无逐图标动画、标签不单独动），作用域窗口内直接
    // 吞掉；标签 alpha 从此全程 =1，淡入由 dragLayer alpha 统一承担（同 AOSP：
    // WorkspaceUnlockAnim 只设 workspace/hotseat 的 alpha，没有标签 ramp）。
    // 替换体失败回落原生时不记录作用域 → b.t/b.s 照常放行，原生动画不受影响。

    /** Pixel 替换生效的容器（弱引用），配合时间窗做 b.t/b.s 吞判定。 */
    private val pixelUnlockScopeViews: MutableSet<android.view.View> =
        java.util.Collections.newSetFromMap(
            java.util.Collections.synchronizedMap(
                java.util.WeakHashMap<android.view.View, Boolean>()
            )
        )

    @Volatile
    private var pixelUnlockScopeUntilUptimeMs = 0L

    /** 当前在跑的 Pixel 替换动画（新一轮解锁先 cancel 旧轮，防叠加）。 */
    @Volatile
    private var pixelUnlockAnim: android.animation.ValueAnimator? = null

    /**
     * L4：压制 `keyguardservice.b#t(ViewGroup, boolean)` / `#s(ViewGroup, boolean)`
     * —— 仅在 Pixel 替换的作用域（容器匹配 + ~2s 时间窗）内生效，其余场景放行。
     */
    private fun installUnlockRenderOptHook(cl: ClassLoader) {
        val bCls = cl.loadClass(CLS_KG_UTILS_B)
        for (name in listOf("t", "s")) {
            val m = bCls.declaredMethods.firstOrNull {
                it.name == name && it.parameterTypes.size == 2 &&
                    ViewGroup::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                    it.parameterTypes[1] == java.lang.Boolean.TYPE
            } ?: throw NoSuchMethodException("$CLS_KG_UTILS_B#$name(ViewGroup,Z)")
            m.isAccessible = true
            hook(m)
                .setId("unlock_render_opt_$name")
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!UNLOCK_ANIM_ENABLED) {
                        return@intercept chain.proceed()
                    }
                    val vg = chain.args[0] as? android.view.View
                    if (vg != null &&
                        android.os.SystemClock.uptimeMillis() < pixelUnlockScopeUntilUptimeMs &&
                        pixelUnlockScopeViews.contains(vg)
                    ) {
                        null // 吞掉：不清标签 / 不切多节点渲染（Pixel 替换不需要）
                    } else {
                        chain.proceed()
                    }
                }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=unlock_render_opt_$name target=$CLS_KG_UTILS_B#$name"
            )
        }
    }

    /** 取 `launcher.getDragLayer()`（公开方法，失败返回 null）。 */
    private fun resolveDragLayer(launcher: Any?): android.view.View? {
        if (launcher == null) return null
        return runCatching {
            launcher.javaClass.getMethod("getDragLayer").invoke(launcher) as? android.view.View
        }.getOrNull()
    }

    /**
     * 取底部搜索框 view：`bottomsearch.i.b`（静态，类型 e）的字段 `a`。
     * 与原生 b.b 的取法完全一致（sget-object + iget-object）。
     */
    private fun resolveBottomSearchView(cl: ClassLoader): android.view.View? {
        return runCatching {
            val iCls = cl.loadClass("com.android.launcher.bottomsearch.i")
            val bField = iCls.getDeclaredField("b").apply { isAccessible = true }
            val holder = bField.get(null) ?: return null
            val aField = holder.javaClass.getDeclaredField("a").apply { isAccessible = true }
            aField.get(holder) as? android.view.View
        }.getOrNull()
    }

    /** 调 `keyguardservice.b` 的指定静态方法（按名字 + 参数个数匹配，返回 null = 没找到）。 */
    private fun invokeBStatic(
        cl: ClassLoader,
        name: String,
        paramCount: Int,
        vararg args: Any?
    ): Any? {
        val bCls = cl.loadClass(CLS_KG_UTILS_B)
        val m = bCls.declaredMethods.firstOrNull {
            it.name == name && it.parameterTypes.size == paramCount
        } ?: return null
        m.isAccessible = true
        return m.invoke(null, *args)
    }

    // ===================== 系统桌面 17.6.3 新混淆链 =====================
    //
    // 17.6.3 把旧链整体重排，旧四个目标全部失配：
    //   旧 L1  com.android.common.util.s6#j()Z        → 新 fk5#h()Z（默认包）
    //   旧 L2  UnlockAnimHelper#e(...)                → 已内联进 b#a，主类消失
    //   旧 L3  keyguardservice.b#b(7 参, AnimatorSet) → 新 b#a(Launcher, AnimatorSet,
    //                                                    lp9, SWC, CellLayout):boolean
    //   旧 L4  keyguardservice.b#t/s(ViewGroup, Z)    → 新 ac5#n/o(ViewGroup, Z)
    //
    // 新 b#a 内部：时钟动画非空 → animatorSet.play(clockSet) 并 return true；
    // 否则调 ac5.a(...) 播图标/快捷栏动画并 return false。调用方据此决定是否再包一层
    // RenderValueAnimator。我们整段替换 b#a，返回 true，让 animSet 不经 render 包装
    // （实测 render 包装会把动画压到 ~150ms），从而保住 Pixel 档的完整曲线。

    /** 探测 17.6.3 新目标并安装；任一目标缺失即返回 false，交回旧链路。 */
    private fun installLauncherUnlockAnimHook1763(cl: ClassLoader): Boolean {
        val gate = runCatching {
            cl.loadClass(CLS_UNLOCK_GATE_NEW).declaredMethods.firstOrNull {
                it.name == "h" && it.parameterTypes.isEmpty() &&
                    it.returnType == java.lang.Boolean.TYPE
            }
        }.getOrNull() ?: return false

        val reveal = runCatching {
            cl.loadClass(CLS_KG_UTILS_B).declaredMethods.firstOrNull {
                it.name == "a" && it.parameterTypes.size == 5 &&
                    it.parameterTypes[1] == android.animation.AnimatorSet::class.java &&
                    it.parameterTypes[3].name.endsWith("ShortcutAndWidgetContainer")
            }
        }.getOrNull() ?: return false

        val render = runCatching {
            cl.loadClass(CLS_UNLOCK_RENDER_NEW).declaredMethods.firstOrNull {
                it.name == "n" && it.parameterTypes.size == 2 &&
                    ViewGroup::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                    it.parameterTypes[1] == java.lang.Boolean.TYPE
            }
        }.getOrNull() ?: return false

        // N1：总闸。旧 s6.j() = isUnLockAnimDisable；新 fk5.h() 同义。
        installStage("N1_unlock_anim_gate_1763") {
            gate.isAccessible = true
            var logged = false
            hook(gate)
                .setId("unlock_anim_gate_1763")
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    refreshConfigSilently()
                    if (!UNLOCK_ANIM_ENABLED) {
                        chain.proceed()
                    } else {
                        if (!logged) {
                            logged = true
                            cseLog(
                                Log.INFO, TAG,
                                "event=unlock_anim_gate result=forced " +
                                    "target=$CLS_UNLOCK_GATE_NEW#h()Z -> false"
                            )
                        }
                        false
                    }
                }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=unlock_anim_gate_1763 target=$CLS_UNLOCK_GATE_NEW#h()Z"
            )
        }

        // N2：旧 L2 已内联进 b#a，整段替换时天然跳过时钟位移，无需单独 hook。
        installStage("N2_unlock_clock_inlined_1763") {
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=skipped id=unlock_clock_anim reason=inlined_into_b_a"
            )
        }

        // N3：Pixel 档整段替换。返回 true = 告诉调用方不要再包 RenderValueAnimator。
        installStage("N3_unlock_reveal_pixel_1763") {
            reveal.isAccessible = true
            var logged = false
            hook(reveal)
                .setId("unlock_reveal_pixel_1763")
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    refreshConfigSilently()
                    if (!UNLOCK_ANIM_ENABLED || !UNLOCK_ENTER_ENABLED) {
                        return@intercept chain.proceed()
                    }
                    val ok = runCatching {
                        replaceUnlockAnimWithPixelReveal1763(chain.args, cl)
                    }.isSuccess
                    if (ok) {
                        if (!logged) {
                            logged = true
                            cseLog(
                                Log.INFO, TAG,
                                "event=unlock_reveal_pixel result=replaced mode=pixel " +
                                    "target=$CLS_KG_UTILS_B#a(5) return=true(skip_render_wrapper)"
                            )
                        }
                        true
                    } else {
                        log(
                            Log.WARN, TAG,
                            "event=unlock_reveal_pixel result=fallback reason=replace_failed " +
                                "-> native ColorOS anim"
                        )
                        chain.proceed()
                    }
                }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=unlock_reveal_pixel_1763 target=$CLS_KG_UTILS_B#a(5)"
            )
        }

        // N4：新 ac5#n/o 承接旧 b.t/b.s。仅吞 true（清标签/切多节点）；false 是还原，放行。
        installStage("N4_unlock_render_opt_1763") { installUnlockRenderOptHook1763(cl) }

        cseLog(
            Log.INFO, TAG,
            "event=unlock_hook_layout result=new_1763 gate=$CLS_UNLOCK_GATE_NEW#h " +
                "reveal=$CLS_KG_UTILS_B#a(5) render=$CLS_UNLOCK_RENDER_NEW#n/o"
        )
        return true
    }

    /** 17.6.3 版的 Pixel 替换体：参数布局独立，动画算法保持完全一致。 */
    private fun replaceUnlockAnimWithPixelReveal1763(args: List<Any?>, cl: ClassLoader) {
        val launcher = args[0]
        val animSet = args[1] as? android.animation.AnimatorSet
        // args[2] = lp9（锁屏时钟 bounds），Pixel 档不需要位移，直接忽略。
        val container = args[3] as? ViewGroup ?: return
        val cellLayout = args[4] as? ViewGroup

        val workspace = runCatching {
            launcher?.javaClass?.getMethod("getWorkspace")?.invoke(launcher)
        }.getOrNull()
        val hotseat = resolveWorkspacePart(workspace, "getHotseat")
        val pageIndicator = resolveWorkspacePart(workspace, "getPageIndicator")

        // ---- ① 复位：与新 b.a 调 ac5.a(...flags=0/1) 前的终态一致 ----
        hotseat?.let { hs ->
            runCatching {
                hs.visibility = View.VISIBLE
                hs.translationY = 0f
                hs.alpha = 1f
            }
        }
        pageIndicator?.let { runCatching { it.translationY = 0f } }
        resolveBottomSearchView1763(cl)?.let { bs ->
            runCatching {
                bs.translationY = 0f
                bs.alpha = 1f
            }
        }
        runCatching {
            val f = cl.loadClass(CLS_UNLOCK_RENDER_NEW)
                .getDeclaredField("f").apply { isAccessible = true }
            f.setBoolean(null, true)
        }
        runCatching { invokeAc5Static(cl, "l", 1, container) }
        runCatching { invokeAc5Static(cl, "m", 1, cellLayout) }
        val secondContainer = runCatching {
            cellLayout?.javaClass?.getMethod("getShortcutsAndWidgets")?.invoke(cellLayout) as? ViewGroup
        }.getOrNull()
        if (secondContainer != null && secondContainer !== container) {
            runCatching { invokeAc5Static(cl, "l", 1, secondContainer) }
        }
        runCatching {
            container.alpha = 1f
            container.clipChildren = false
            container.clipToPadding = false
            container.clipBounds = null
        }

        // ---- ② dragLayer + 逐图标错峰：相同的曲线 ----
        val dragLayer = runCatching { resolveDragLayer(launcher) }.getOrNull()
        if (dragLayer != null) {
            val startScale = PIXEL_UNLOCK_START_SCALE
            val primary = buildStaggeredDropTargets(dragLayer, container, hotseat)
            val targets = if (secondContainer != null && secondContainer !== container) {
                primary + buildStaggeredDropTargets(dragLayer, secondContainer, null)
            } else {
                primary
            }

            runCatching { pixelUnlockAnim?.cancel() }
            runCatching { pixelStaggerAnim?.cancel() }
            runCatching {
                dragLayer.scaleX = startScale
                dragLayer.scaleY = startScale
                dragLayer.translationY = 0f
                dragLayer.alpha = 1f
            }
            runCatching { presetStaggeredDrop(targets) }

            val scaleAnim = android.animation.ValueAnimator.ofFloat(0f, 1f)
            pixelUnlockAnim = scaleAnim
            scaleAnim.duration = PIXEL_UNLOCK_DURATION_MS
            scaleAnim.startDelay = UNLOCK_START_DELAY_MS
            scaleAnim.interpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
            scaleAnim.addUpdateListener { va ->
                val amount = va.animatedValue as? Float ?: return@addUpdateListener
                val s = startScale + (1f - startScale) * amount
                dragLayer.scaleX = s
                dragLayer.scaleY = s
            }
            scaleAnim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    dragLayer.scaleX = 1f
                    dragLayer.scaleY = 1f
                    dragLayer.translationY = 0f
                    dragLayer.alpha = 1f
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    onAnimationEnd(animation)
                }
            })
            scaleAnim.start()
            runCatching { startStaggeredIconDrop(targets) }

            pixelUnlockScopeViews.add(container)
            if (secondContainer != null) pixelUnlockScopeViews.add(secondContainer)
            pixelUnlockScopeUntilUptimeMs = android.os.SystemClock.uptimeMillis() +
                UNLOCK_START_DELAY_MS + kotlin.math.max(
                    PIXEL_UNLOCK_DURATION_MS,
                    (UNLOCK_RING_COUNT - 1) * UNLOCK_RING_DELAY_MS + UNLOCK_ICON_DURATION_MS
                ) + 1300L
        }

        // ---- ③ animSet 占位：让调用方照常 start / end（alpha 恢复走原生通道）----
        if (animSet != null) {
            val placeholder = android.animation.ValueAnimator.ofFloat(0f, 1f)
            placeholder.duration = 0L
            animSet.play(placeholder)
        }
    }

    private fun resolveWorkspacePart(workspace: Any?, method: String): View? {
        if (workspace == null) return null
        return runCatching {
            workspace.javaClass.getMethod(method).invoke(workspace) as? View
        }.getOrNull()
    }

    /** 17.6.3：底部搜索框在 `iu0.c.c`。 */
    private fun resolveBottomSearchView1763(cl: ClassLoader): View? {
        return runCatching {
            val holder = cl.loadClass("iu0")
                .getDeclaredField("c").apply { isAccessible = true }.get(null) ?: return null
            holder.javaClass.getDeclaredField("c").apply { isAccessible = true }
                .get(holder) as? View
        }.getOrNull()
    }

    private fun invokeAc5Static(
        cl: ClassLoader,
        name: String,
        paramCount: Int,
        vararg args: Any?
    ): Any? {
        val m = cl.loadClass(CLS_UNLOCK_RENDER_NEW).declaredMethods.firstOrNull {
            it.name == name && it.parameterTypes.size == paramCount
        } ?: return null
        m.isAccessible = true
        return m.invoke(null, *args)
    }

    /** 17.6.3：ac5#n/o 承接旧 b.t/b.s，布尔 true 是「清标签/切渲染」，作用域内吞掉。 */
    private fun installUnlockRenderOptHook1763(cl: ClassLoader) {
        val cls = cl.loadClass(CLS_UNLOCK_RENDER_NEW)
        for (name in listOf("n", "o")) {
            val m = cls.declaredMethods.firstOrNull {
                it.name == name && it.parameterTypes.size == 2 &&
                    ViewGroup::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                    it.parameterTypes[1] == java.lang.Boolean.TYPE
            } ?: continue
            m.isAccessible = true
            hook(m)
                .setId("unlock_render_opt_${name}_1763")
                .setExceptionMode(XposedInterface.ExceptionMode.DEFAULT)
                .intercept { chain ->
                    if (!UNLOCK_ANIM_ENABLED) {
                        return@intercept chain.proceed()
                    }
                    val on = chain.args.getOrNull(1) as? Boolean ?: false
                    val vg = chain.args.getOrNull(0) as? View
                    if (on && vg != null &&
                        android.os.SystemClock.uptimeMillis() < pixelUnlockScopeUntilUptimeMs &&
                        pixelUnlockScopeViews.contains(vg)
                    ) {
                        null
                    } else {
                        chain.proceed()
                    }
                }
            cseLog(
                Log.INFO, TAG,
                "event=install_hook result=ok id=unlock_render_opt_${name}_1763 " +
                    "target=$CLS_UNLOCK_RENDER_NEW#$name(ViewGroup,Z)"
            )
        }
    }
}
