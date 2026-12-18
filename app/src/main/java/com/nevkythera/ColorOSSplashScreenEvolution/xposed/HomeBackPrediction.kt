package com.Nevkythera.ColorOSSplashScreenEvolution.xposed

import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * 返回桌面的预返回动画（[BackNavigationInfo] 的 `type = 1`，即 RETURN_TO_HOME）。
 *
 * 与跨应用 / 同应用（type 2 / 3）不同，返回桌面的跟手预览**不在 SystemUI 里渲染**，
 * 而是由桌面自己绘制：控制器每帧把「要缩到多大的矩形」交给桌面去画。所以这一支
 * 挂在桌面进程（`com.android.launcher`）里。
 *
 * ### 实现来源
 *
 * 移植自参考实现 ONextBox 的 `LauncherHomePredictionHooker` —— 同样的四个钩子
 * （起手势 / 进度更新 / 变换 / 收尾）、同样的字段语义、同样的几何，并对参与
 * 钩子的全部方法做 `deoptimize`（防 ART 内联绕过钩子）。
 *
 * ### 控制器与混淆映射
 *
 * 桌面控制器在深色混淆下类名与字段都是短名，且随构建漂移。映射以
 * `com.android.quickstep.d` 为主、`LauncherBackAnimationController` 为类名回退：
 *
 * | 角色 | 主映射 | 类名回退时 |
 * |---|---|---|
 * | 控制器 | `com.android.quickstep.d` | `LauncherBackAnimationController` |
 * | 起手势 | 控制器 `.q(Launcher, BackMotionEvent)` | 动画器首个参数为 `BackMotionEvent` 的方法 |
 * | 进度更新 | `fn5.d(float)` | 带 `BackEvent` 参数的回调方法 |
 * | 变换 | 控制器 `.a(RectF, float, Rect, float, float, boolean)` | 同名签名 `.l(...)` |
 * | 收尾 | 控制器 `.f(TeardownState)` | 无参 `.s()` |
 * | 几何字段 | `r` 屏幕边界 / `F` 起点 / `s` 预览矩形 / `u` 裁剪 / `w.d` 会话进度 / `E` 起始圆角 / `k()` 收尾圆角 / `C` 桌面弱引用 | 按字段类型扫描 |
 *
 * 进度更新挂在 `fn5.d(float)`：它与控制器的变换 `.a()` 处于同一调用链，单帧事件
 * 能在同链内传给变换钩子；事件从 `fn5.f` 取、控制器经 `fn5.d.c` 取。类名回退时
 * 事件改从回调方法参数取、控制器从回调字段解析。
 *
 * 解析失败时（且仅此时）会打一份结构快照：控制器 / 回调类上所有与
 * `BackEvent`、`BackMotionEvent` 相关的方法签名，以及几何字段的实际名字与类型，
 * 供把映射钉死到本机，而不是继续猜。整体失败则保留原生动画。
 */
internal object HomeBackPrediction {

    /** 跟手到满时的缩放：1 → 0.85。 */
    private const val MAX_SCALE_DROP = 0.15f

    /** 缩放后卡片与屏幕边缘的留白（dp）；拿不到宿主 dimen 时的兜底值。 */
    private const val FALLBACK_MARGIN_DP = 8f

    /** 单帧预览结果。 */
    data class Frame(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        /** 缓动后的进度（0..1），用于驱动圆角等其余插值。 */
        val progress: Float,
    )

    /**
     * 一次手势的当前帧：`update` 回调里就地提取事件数值，供同一调用链内的
     * `transform` 读取。事件在 `BackMotionEvent` / `BackEvent` 之间随版本漂移，
     * 这里只存基础类型，避免把事件对象跨钩子传递后再反射（类型不匹配）。
     *
     * [owner] 为 null 表示没能定位控制器 —— 此时退化为"同帧（120ms 内）"
     * 匹配，仍能工作，只是不校验归属。
     */
    private data class Active(
        val owner: Any?,
        val progress: Float,
        val edge: Int,
        val touchY: Float,
        val stamp: Long = System.nanoTime(),
    )

    /**
     * 计算一帧的预览矩形。与参考实现的 `homePreview` 逐式一致。
     *
     * @param width 屏幕宽 @param height 屏幕高
     * @param progress 原始手势进度（0..1）
     * @param edge 起手边（0 = 左，1 = 右）
     * @param deltaY 相对手势起点的纵向位移（向下为正）
     * @param margin 边缘留白（px）
     */
    fun preview(
        width: Float,
        height: Float,
        progress: Float,
        edge: Int,
        deltaY: Float,
        margin: Float,
    ): Frame? {
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f ||
            !progress.isFinite() || !deltaY.isFinite() || !margin.isFinite() || edge !in 0..1
        ) return null

        // 进度走 ease-out：起手阶段位移小、后段放开，与跟手速度感一致
        val bounded = progress.coerceIn(0f, 1f)
        val eased = 1f - (1f - bounded) * (1f - bounded)

        val scale = 1f - MAX_SCALE_DROP * eased
        val w = width * scale
        val h = height * scale

        val inset = margin.coerceIn(0f, minOf(width, height) * 0.075f)

        // 纵向跟随手指：位移越大越往手指方向偏，最多偏移掉上下留白
        val y = (kotlin.math.abs(deltaY) / (height * 0.5f)).coerceIn(0f, 1f)
        val yEase = 1f - (1f - y) * (1f - y)
        val shift = maxOf(0f, (height - h) * 0.5f - inset) * yEase * kotlin.math.sign(deltaY)

        val left = if (edge == 1) eased * inset else width - w - eased * inset
        return Frame(left, (height - h) * 0.5f + shift, w, h, eased)
    }

    /**
     * 装配返回桌面的预返回渲染。
     *
     * @param log 诊断日志出口（失败时必须打，便于定位"没生效"）
     * @param enabled 开关判定（缺起手势钩子时逐帧问一次）
     * @param register 钩子注册器：`(方法, id, 回调) -> Unit`
     * @param deopt 反优化器：注册后对目标方法做 deoptimize，防 ART 内联绕过钩子
     * @return true = 装配成功；false = 未命中，原生动画原样保留
     */
    fun install(
        cl: ClassLoader,
        log: (String) -> Unit,
        enabled: () -> Boolean,
        register: (Method, String, (XposedInterface.Chain) -> Any?) -> Unit,
        deopt: (Method) -> Unit = {},
    ): Boolean = runCatching {
        // 该控制器是 ColorOS 桌面内部类，不同版本类名/有无不稳定。
        // 找不到就静默放弃（原生返回动画原样保留），不打 miss 日志——
        // 这是版本不匹配的正常降级，不是错误，刷在日志里只会干扰排查。
        val type = runCatching { cl.loadClass("com.android.quickstep.d") }.getOrNull()
            ?: runCatching { cl.loadClass("com.android.quickstep.LauncherBackAnimationController") }.getOrNull()
            ?: return@runCatching false
        // 当前控制器把进度/起手/收首都收在自己身上；旧版依赖独立动画器与回调类。
        val onController = type.name == "com.android.quickstep.d"
        val motion = cl.loadClass("android.window.BackMotionEvent")
        val event = cl.loadClass("android.window.BackEvent")

        /** 按混淆名精确取字段；取不到再按字段类型扫描。 */
        fun field(owner: Class<*>, name: String, expect: Class<*>): Field? =
            runCatching { owner.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
                ?.takeIf { it.type == expect }
                ?: owner.declaredFields.firstOrNull { it.type == expect }?.apply { isAccessible = true }

        /** 按混淆名精确取方法；取不到再按参数类型扫描。 */
        fun method(owner: Class<*>, name: String, vararg params: Class<*>): Method? =
            runCatching { owner.getDeclaredMethod(name, *params).apply { isAccessible = true } }.getOrNull()
                ?: owner.declaredMethods.firstOrNull { m ->
                    m.parameterTypes.size == params.size &&
                        params.indices.all { i -> m.parameterTypes[i] == params[i] }
                }?.apply { isAccessible = true }

        // ---- ① 进度更新入口 ----
        // 当前控制器把进度 / 起手 / 收首都收在自己身上，但变换 d.a() 由状态机
        // fn5.d(float) 在 spring 动画回调里调用。update 必须挂在 fn5.d(float) ——
        // 它与 d.a() 同一调用链，frame 能传到 transform；事件从 fn5.f(BackMotionEvent)
        // 取，owner 经 fn5.d(om5).c 取控制器。只挂 d.p(BME) 不行：它仅驱动 spring，
        // 与下一帧的 d.a() 不同链，frame 在 finally 就被清掉。
        // 回退：声明了带 BackEvent 参数方法的回调类（旧版 o3 一脉），事件在方法参数里。
        var ownerOf: (Any) -> Any? = { it }
        val update: Method
        val eventIndex: Int
        // 当前分支专属：从 fn5 实例取事件 / 控制器的取值器。
        var eventOf: ((Any) -> Any?)? = null
        var ownerOfFn5: ((Any) -> Any?)? = null
        if (onController) {
            val cb = runCatching { cl.loadClass("fn5") }.getOrNull()
            update = cb?.let { method(it, "d", java.lang.Float.TYPE) }
                ?: run {
                    dumpStructure(log, type, cb, event, motion)
                    log("event=home_back result=miss reason=callback_method_not_found")
                    return@runCatching false
                }
            eventIndex = -1 // 事件不在参数里，在 fn5.f 字段
            val evField = cb?.let {
                runCatching { it.getDeclaredField("f").apply { isAccessible = true } }.getOrNull()
            }
            val ownField = cb?.let {
                runCatching { it.getDeclaredField("d").apply { isAccessible = true } }.getOrNull()
            }
            val ownInner = ownField?.type?.let {
                runCatching { it.getDeclaredField("c").apply { isAccessible = true } }.getOrNull()
            }
            if (evField == null || ownField == null || ownInner == null) {
                dumpStructure(log, type, cb, event, motion)
                log("event=home_back result=miss reason=callback_fields_not_found")
                return@runCatching false
            }
            eventOf = { cbObj -> runCatching { evField.get(cbObj) }.getOrNull() }
            ownerOfFn5 = { cbObj ->
                runCatching { ownInner.get(ownField.get(cbObj)) }.getOrNull()?.let { o ->
                    if (type.isInstance(o)) o else null
                }
            }
        } else {
            fun backEventMethod(c: Class<*>): Method? = runCatching {
                c.declaredMethods.firstOrNull { m -> m.parameterTypes.size == 1 && m.parameterTypes[0] == event }
                    ?: c.declaredMethods.firstOrNull { m -> m.parameterTypes.any { it == event } }
            }.getOrNull()
            val candidates = LinkedHashSet<Class<*>>()
            runCatching { cl.loadClass("com.android.quickstep.o3") }.getOrNull()?.let(candidates::add)
            var scan: Class<*>? = type
            while (scan != null && scan != Any::class.java) {
                candidates.add(scan)
                scan = scan.superclass
            }
            type.declaredClasses.forEach(candidates::add)
            type.declaredFields.forEach { candidates.add(it.type) }
            type.declaredMethods.forEach { m ->
                m.parameterTypes.forEach(candidates::add)
                candidates.add(m.returnType)
            }
            runCatching { cl.loadClass("com.android.quickstep.i4") }.getOrNull()
                ?.declaredMethods?.forEach { m -> m.parameterTypes.forEach(candidates::add) }
            (0..9).forEach { i ->
                runCatching { cl.loadClass("com.android.quickstep.o$i") }.getOrNull()?.let(candidates::add)
            }
            val callback = candidates.firstOrNull { c -> backEventMethod(c) != null }
            if (callback == null) {
                dumpStructure(log, type, null, event, motion)
                log("event=home_back result=miss reason=callback_class_not_found")
                return@runCatching false
            }
            update = backEventMethod(callback)!!.apply { isAccessible = true }
            eventIndex = update.parameterTypes.indexOfFirst { it == event }
            // 回调 → 控制器：声明类型可能是接口 / Object（混淆后常见），按运行时实例逐字段验证。
            val ownerFields = java.util.concurrent.ConcurrentHashMap<Class<*>, Field>()
            ownerOf = { cb ->
                if (type.isInstance(cb)) cb
                else {
                    val cls = cb.javaClass
                    ownerFields[cls]?.let { runCatching { it.get(cb) }.getOrNull() }
                        ?: cls.declaredFields.firstOrNull { f ->
                            f.isAccessible = true
                            runCatching { type.isInstance(f.get(cb)) }.getOrNull() == true
                        }?.let { f ->
                            ownerFields[cls] = f
                            runCatching { f.get(cb) }.getOrNull()
                        }
                }
            }
        }

        // ---- ② 几何字段（逐项带类型校验） ----
        val bounds = field(type, if (onController) "r" else "c", Rect::class.java)
        val initialTouch = field(type, if (onController) "F" else "z", PointF::class.java)
        val current = field(type, "s", RectF::class.java)
        if (bounds == null || initialTouch == null || current == null) {
            dumpStructure(log, type, null, event, motion)
            log("event=home_back result=miss reason=bounds_fields_not_found")
            return@runCatching false
        }
        val crop = runCatching {
            type.getDeclaredField(if (onController) "u" else "o").apply { isAccessible = true }
        }.getOrNull()?.takeIf { it.type == Rect::class.java && it !== bounds }
        val session = runCatching {
            type.getDeclaredField(if (onController) "w" else "q").apply { isAccessible = true }
        }.getOrNull()
        val sessionProgress = session?.type?.declaredFields
            ?.firstOrNull { it.type == java.lang.Float.TYPE && it.name == "d" }
            ?: session?.type?.declaredFields?.firstOrNull { it.type == java.lang.Float.TYPE }
        sessionProgress?.isAccessible = true
        val initialRadius = field(type, if (onController) "E" else "y", java.lang.Float.TYPE)
        // 当前控制器没有独立的"当前圆角"字段；旧版 d0 保留回退。
        val currentRadius = if (onController) null else field(type, "d0", java.lang.Float.TYPE)
        val launcherReference = field(type, if (onController) "C" else "w", java.lang.ref.WeakReference::class.java)

        // ---- ③ 变换 / 收尾 / 起手 ----
        val transform = method(
            type, if (onController) "a" else "l",
            RectF::class.java, java.lang.Float.TYPE, Rect::class.java,
            java.lang.Float.TYPE, java.lang.Float.TYPE, java.lang.Boolean.TYPE,
        )
        if (transform == null) {
            dumpStructure(log, type, null, event, motion)
            log("event=home_back result=miss reason=transform_signature_not_found")
            return@runCatching false
        }
        val endRadiusName = if (onController) "k" else "v"
        val endRadius = runCatching { type.getDeclaredMethod(endRadiusName).apply { isAccessible = true } }.getOrNull()
            ?.takeIf { it.returnType == java.lang.Float.TYPE && it.parameterTypes.isEmpty() }
            ?: type.declaredMethods.firstOrNull { m ->
                m.parameterTypes.isEmpty() && m.returnType == java.lang.Float.TYPE
            }?.apply { isAccessible = true }

        // 起手：当前是控制器 .q(Launcher, BackMotionEvent)；旧版是动画器首个参数为 BME 的方法。
        val begin: Method? = if (onController) {
            val launcher = runCatching { cl.loadClass("com.android.launcher3.BaseQuickstepLauncher") }.getOrNull()
            (if (launcher != null) method(type, "q", launcher, motion) else null)
                ?: type.declaredMethods.firstOrNull { m ->
                    m.parameterTypes.size == 2 && m.parameterTypes[1] == motion
                }?.apply { isAccessible = true }
        } else {
            runCatching { cl.loadClass("com.android.quickstep.i4") }.getOrNull()
                ?.declaredMethods?.firstOrNull { m ->
                    m.parameterTypes.size == 2 && m.parameterTypes[0] == motion
                }?.apply { isAccessible = true }
        }

        // 收尾：当前是控制器 .f(TeardownState)；旧版是无参 .s()。
        val finish: Method? = if (onController) {
            type.declaredMethods.firstOrNull { m ->
                m.parameterTypes.size == 1 &&
                    m.parameterTypes[0].name.endsWith("TeardownState") &&
                    m.returnType == java.lang.Void.TYPE
            }?.apply { isAccessible = true }
        } else {
            runCatching { type.getDeclaredMethod("s").apply { isAccessible = true } }.getOrNull()
                ?.takeIf { it.parameterTypes.isEmpty() }
        }

        // 事件对象随版本在 BackEvent / BackMotionEvent 间漂移：两套 getter 各自绑定
        // 声明它们的类，update 时按事件实际类型挑一套，避免跨类型 invoke。
        data class EventGetters(
            val progress: Method,
            val edge: Method,
            val touchY: Method,
        )
        // BackMotionEvent 的 getProgress/getSwipeEdge 可能继承自 BackEvent，
        // 沿类层次向上找，避免 getDeclaredMethod 只查本类而取不到。
        fun findGetter(c: Class<*>, name: String): Method? {
            var scan: Class<*>? = c
            while (scan != null && scan != Any::class.java) {
                runCatching { scan.getDeclaredMethod(name).apply { isAccessible = true } }.getOrNull()
                    ?.let { return it }
                scan = scan.superclass
            }
            return null
        }
        fun gettersOf(c: Class<*>): EventGetters? {
            val p = findGetter(c, "getProgress") ?: return null
            val e = findGetter(c, "getSwipeEdge") ?: return null
            val t = findGetter(c, "getTouchY") ?: return null
            return EventGetters(p, e, t)
        }
        val eventGetters = gettersOf(event)
        val motionGetters = gettersOf(motion)
        val startEdge = motionGetters?.edge

        // 控制器 → 本手势是否由我方接管
        val gestures = WeakHashMap<Any, Boolean>()
        // update → transform 的同线程单帧传递
        val frame = ThreadLocal<Active>()

        fun hook(method: Method, id: String, action: (XposedInterface.Chain) -> Any?) {
            register(method, id, action)
            runCatching { deopt(method) }
        }

        hook(update, "home_back_update") { chain ->
            // 当前：事件/owner 在 fn5 实例上；回退：事件在方法参数、owner 从回调字段解析。
            val owner = if (onController) ownerOfFn5?.invoke(chain.thisObject)
                else runCatching { ownerOf(chain.thisObject) }.getOrNull()
            // 有起手势钩子时以它记录的判定为准；没有则逐帧问开关，保证功能不失效
            val active = if (begin != null) {
                owner != null && synchronized(gestures) { gestures[owner] } == true
            } else {
                enabled()
            }
            if (!active) return@hook chain.proceed()
            val eventArg = if (onController) eventOf?.invoke(chain.thisObject)
                else chain.args.getOrNull(eventIndex)
            if (eventArg == null) return@hook chain.proceed()
            // 按事件实际类型挑 getter，就地提取数值；提取失败则本帧不接管。
            val getters = if (event.isInstance(eventArg)) eventGetters
                else if (motion.isInstance(eventArg)) motionGetters
                else null
            if (getters == null) return@hook chain.proceed()
            val values = runCatching {
                Triple(
                    getters.progress.invoke(eventArg) as Float,
                    getters.edge.invoke(eventArg) as Int,
                    getters.touchY.invoke(eventArg) as Float,
                )
            }.getOrNull() ?: return@hook chain.proceed()
            val previous = frame.get()
            frame.set(Active(owner, values.first, values.second, values.third))
            try { chain.proceed() } finally {
                if (previous == null) frame.remove() else frame.set(previous)
            }
        }

        begin?.let { beginMethod ->
            hook(beginMethod, "home_back_begin") { chain ->
                // 当前：owner=thisObject、BME 在 args[1]；旧版：owner 从 args[1] 解析、BME 在 args[0]。
                val owner = if (onController) {
                    chain.thisObject
                } else {
                    val listener = chain.args.getOrNull(1) ?: return@hook chain.proceed()
                    runCatching { ownerOf(listener) }.getOrNull() ?: return@hook chain.proceed()
                }
                val eventArg = chain.args.getOrNull(if (onController) 1 else 0)
                val edgeValue = eventArg?.let { runCatching { startEdge?.invoke(it) as? Int }.getOrNull() }
                synchronized(gestures) {
                    gestures[owner] = enabled() && edgeValue in listOf(0, 1)
                }
                chain.proceed()
            }
        }

        finish?.let { finishMethod ->
            hook(finishMethod, "home_back_finish") { chain ->
                try { chain.proceed() } finally {
                    synchronized(gestures) { gestures.remove(chain.thisObject) }
                }
            }
        }

        hook(transform, "home_back_transform") { chain ->
            val active = frame.get()
            if (active == null) return@hook chain.proceed()
            // 归属校验：能定位控制器就严格比对实例；定位不到则退化为同帧匹配。
            val belongs = active.owner === chain.thisObject ||
                (active.owner == null && System.nanoTime() - active.stamp < 120_000_000L)
            if (!belongs) return@hook chain.proceed()
            val owner = active.owner ?: chain.thisObject
            val screen = runCatching { bounds.get(owner) as? Rect }.getOrNull()
                ?: return@hook chain.proceed()
            val initial = runCatching { initialTouch.get(owner) as? PointF }.getOrNull()
                ?: return@hook chain.proceed()

            // 缩放留白优先取宿主自己的 dimen（与原生预览的边距口径一致）
            val context = launcherReference?.let {
                runCatching { (it.get(owner) as? java.lang.ref.WeakReference<*>)?.get() as? Context }.getOrNull()
            }
            val margin = context?.let {
                val res = it.resources
                val id = res.getIdentifier("swipe_back_window_scale_x_margin", "dimen", it.packageName)
                if (id != 0) res.getDimension(id) else null
            } ?: (FALLBACK_MARGIN_DP * android.content.res.Resources.getSystem().displayMetrics.density)

            // 当前控制器把插值后的进度作为变换参数传入（args[4]），优先用它；
            // edge / touchY 由 update 就地提取，跨钩子只传基础类型。
            val progressValue = (chain.args.getOrNull(4) as? Float)?.takeIf { it in 0f..1f }
                ?: active.progress
            val projected = runCatching {
                preview(
                    width = screen.width().toFloat(),
                    height = screen.height().toFloat(),
                    progress = progressValue,
                    edge = active.edge,
                    deltaY = active.touchY - initial.y,
                    margin = margin,
                )
            }.getOrNull() ?: return@hook chain.proceed()

            // 预览矩形要落在宿主的手势坐标系里（screen.left/top 偏移）
            val rect = RectF(
                screen.left + projected.left,
                screen.top + projected.top,
                screen.left + projected.left + projected.width,
                screen.top + projected.top + projected.height,
            )
            // 圆角从起始值向桌面收尾圆角按进度插值；缺字段时沿用主机原值
            val radius = if (initialRadius != null && endRadius != null) {
                runCatching {
                    initialRadius.getFloat(owner).let { start ->
                        start + ((endRadius.invoke(owner) as Float) - start) * projected.progress
                    }
                }.getOrNull() ?: (chain.args.getOrNull(1) as? Float ?: 0f)
            } else {
                chain.args.getOrNull(1) as? Float ?: 0f
            }

            // 原生取消路径与图标接力读的是同一批矩形 / 裁剪，能同步就同步
            runCatching { (current.get(owner) as RectF).set(rect) }
            runCatching { (chain.args[0] as RectF).set(rect) }
            if (sessionProgress != null) {
                runCatching { sessionProgress.setFloat(session?.get(owner), projected.progress) }
            }
            if (currentRadius != null) {
                runCatching { currentRadius.setFloat(owner, radius) }
            }

            val args = chain.args.toTypedArray()
            args[1] = radius
            crop?.let { runCatching { args[2] = it.get(owner) } }
            args[3] = 1f
            args[4] = projected.progress
            chain.proceed(args)
        }

        // 全量反优化，防 ART 内联绕过钩子
        listOfNotNull(type, runCatching { cl.loadClass("fn5") }.getOrNull())
            .flatMap { it.declaredMethods.toList() }
            .forEach { runCatching { deopt(it) } }

        log(
            "event=home_back result=ok type=${type.name} update=${update.name}" +
                " begin=${begin != null} finish=${finish != null} crop=${crop != null}" +
                " radius=${initialRadius != null && endRadius != null}" +
                " session=${sessionProgress != null} context=${launcherReference != null}"
        )
        true
    }.onFailure {
        log("event=home_back result=miss reason=${it.javaClass.simpleName}: ${it.message}")
    }.getOrDefault(false)

    /**
     * 解析失败时打一份结构快照（只打一次性的静态信息），用于把映射钉死到本机：
     * 控制器 / 回调类上所有与 `BackEvent`、`BackMotionEvent` 相关的方法签名，
     * 以及几何字段的实际名字与类型。
     */
    private fun dumpStructure(
        log: (String) -> Unit,
        type: Class<*>,
        callback: Class<*>?,
        event: Class<*>,
        motion: Class<*>,
    ) = runCatching {
        fun describe(m: Method) = buildString {
            append(m.name)
            append("(")
            append(m.parameterTypes.joinToString(",") { it.simpleName })
            append("):")
            append(m.returnType.simpleName)
        }
        val interesting = fun(m: Method) =
            m.parameterTypes.any { it == event || it == motion }

        log("event=home_back_dump target=${type.name}")
        runCatching {
            type.declaredMethods.filter(interesting).joinToString(" | ").ifEmpty { "(none)" }
        }.getOrDefault("(unreadable)").let { log("event=home_back_dump controller_methods=$it") }
        runCatching {
            type.declaredFields.joinToString(" | ") { "${it.name}:${it.type.simpleName}" }
        }.getOrDefault("(unreadable)").let { log("event=home_back_dump controller_fields=$it") }
        callback?.let { cb ->
            runCatching {
                cb.declaredMethods.filter(interesting).joinToString(" | ") { describe(it) }.ifEmpty { "(none)" }
            }.getOrDefault("(unreadable)").let { log("event=home_back_dump callback=${cb.name} methods=$it") }
            runCatching {
                cb.declaredFields.joinToString(" | ") { "${it.name}:${it.type.simpleName}" }
            }.getOrDefault("(unreadable)").let { log("event=home_back_dump callback_fields=$it") }
        }
    }
}
