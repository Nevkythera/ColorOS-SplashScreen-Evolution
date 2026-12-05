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
 * 而是由桌面自己绘制：`LauncherBackAnimationController` 每帧把「要缩到多大的矩形」
 * 交给桌面去画。所以这一支挂在桌面进程（`com.android.launcher`）里。
 *
 * ### 实现来源
 *
 * 移植自参考实现 ONextBox 的 `LauncherHomePredictionHooker` —— 同样的四个钩子
 * （起手势 / 进度更新 / 变换 / 收尾）、同样的字段语义、同样的几何，并对参与
 * 钩子的全部方法做 `deoptimize`（防 ART 内联绕过钩子）。
 *
 * 映射（参考实现在其机器上反编译所得）：
 *
 * | 角色 | 目标 |
 * |---|---|
 * | 控制器 | `com.android.quickstep.LauncherBackAnimationController` |
 * | 进度回调类 | `com.android.quickstep.o3`，其字段 `a` 持有控制器 |
 * | 起手势 | `com.android.quickstep.i4.b(BackMotionEvent, o3)` |
 * | 进度更新 | `o3.a(BackEvent)` |
 * | 变换 | 控制器 `.l(RectF, float, Rect, float, float, boolean)` |
 * | 收尾 | 控制器 `.s()` |
 * | 几何字段 | `c` 屏幕边界(Rect) / `z` 起点(PointF) / `s` 预览矩形(RectF) / `o` 裁剪(Rect) / `q` 会话(`q.d` 进度) / `y` 起始圆角 / `d0` 当前圆角 / `w` 桌面 WeakReference / `v()` 收尾圆角 |
 *
 * 混淆名随机型漂移，实测在本机上「起手势方法」与「回调类」两项对不上，因此这两项
 * 各有一个**收窄的回退**：回调类退化为「带 `BackEvent` 参数的方法」扫描
 * （候选含控制器自身及其父类 / 内部类 / 引用到的类型 / o0..o9），起手势缺了则改为
 * 逐帧按开关判定。其余一律按上表精确取，不做泛化猜测。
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
     * 一次手势的当前帧：`update` 回调里记下，供同一调用链内的 `transform` 读取。
     *
     * [owner] 为 null 表示没能定位回调持有的控制器 —— 此时退化为"同帧（120ms 内）"
     * 匹配，仍能工作，只是不再校验归属。
     */
    private data class Active(val owner: Any?, val event: Any, val stamp: Long = System.nanoTime())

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
        // v550：该控制器是 ColorOS 桌面内部类，不同版本类名/有无不稳定。
        // 找不到就静默放弃（原生返回动画原样保留），不再打 miss 日志——
        // 这是版本不匹配的正常降级，不是错误，刷在日志里只会干扰排查。
        val type = runCatching {
            cl.loadClass("com.android.quickstep.LauncherBackAnimationController")
        }.getOrNull() ?: return@runCatching false
        val animator = runCatching { cl.loadClass("com.android.quickstep.i4") }.getOrNull()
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

        // ---- ① 进度回调类 ----
        // 参考实现的映射是 `com.android.quickstep.o3` + 其 `a(BackEvent)`；
        // 本机上 o3 可能并不带这个方法，故退化为"声明了带 BackEvent 参数的方法"
        // 扫描，候选：映射名 → 控制器自身及其父类 → 内部类 → 控制器引用到的类型
        // → 动画器方法参数 → o0..o9。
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
        animator?.declaredMethods?.forEach { m -> m.parameterTypes.forEach(candidates::add) }
        (0..9).forEach { i ->
            runCatching { cl.loadClass("com.android.quickstep.o$i") }.getOrNull()?.let(candidates::add)
        }
        val callback = candidates.firstOrNull { c -> backEventMethod(c) != null }
        if (callback == null) {
            dumpStructure(log, type, null, event, motion)
            log("event=home_back result=miss reason=callback_class_not_found")
            return false
        }
        val update = backEventMethod(callback)!!
        update.isAccessible = true
        val eventIndex = update.parameterTypes.indexOfFirst { it == event }

        // ---- ② 回调 → 控制器 ----
        // 声明类型可能是接口 / Object（混淆后常见），故先按声明类型取，再按运行时
        // 实例类型逐字段验证；命中后按类缓存。回调类就是控制器本身时直接用 thisObject。
        val ownerFields = java.util.concurrent.ConcurrentHashMap<Class<*>, Field>()
        fun ownerOf(cb: Any): Any? {
            if (type.isInstance(cb)) return cb
            val cls = cb.javaClass
            ownerFields[cls]?.let { return runCatching { it.get(cb) }.getOrNull() }
            val f = cls.declaredFields.firstOrNull { it.type == type }
                ?: cls.declaredFields.firstOrNull {
                    it.isAccessible = true
                    runCatching { type.isInstance(it.get(cb)) }.getOrNull() == true
                }
                ?: return null
            f.isAccessible = true
            ownerFields[cls] = f
            return runCatching { f.get(cb) }.getOrNull()
        }

        // ---- ③ 几何字段（参考实现的映射，逐项带类型校验） ----
        val bounds = field(type, "c", Rect::class.java)
        val initialTouch = field(type, "z", PointF::class.java)
        val current = field(type, "s", RectF::class.java)
        if (bounds == null || initialTouch == null || current == null) {
            dumpStructure(log, type, callback, event, motion)
            log("event=home_back result=miss reason=bounds_fields_not_found")
            return false
        }
        val crop = runCatching { type.getDeclaredField("o").apply { isAccessible = true } }.getOrNull()
            ?.takeIf { it.type == Rect::class.java && it !== bounds }
        val session = runCatching { type.getDeclaredField("q").apply { isAccessible = true } }.getOrNull()
        val sessionProgress = session?.type?.declaredFields
            ?.firstOrNull { it.type == java.lang.Float.TYPE && it.name == "d" }
            ?: session?.type?.declaredFields?.firstOrNull { it.type == java.lang.Float.TYPE }
        sessionProgress?.isAccessible = true
        val initialRadius = field(type, "y", java.lang.Float.TYPE)
        val currentRadius = field(type, "d0", java.lang.Float.TYPE)
        val launcherReference = field(type, "w", java.lang.ref.WeakReference::class.java)

        // ---- ④ 起手势 / 变换 / 收尾 / 收尾圆角 ----
        val endRadius = runCatching { type.getDeclaredMethod("v").apply { isAccessible = true } }.getOrNull()
            ?.takeIf { it.returnType == java.lang.Float.TYPE && it.parameterTypes.isEmpty() }
            ?: type.declaredMethods.firstOrNull { m -> m.parameterTypes.isEmpty() && m.returnType == java.lang.Float.TYPE }
                ?.apply { isAccessible = true }
        val transform = method(
            type, "l",
            RectF::class.java, java.lang.Float.TYPE, Rect::class.java,
            java.lang.Float.TYPE, java.lang.Float.TYPE, java.lang.Boolean.TYPE,
        )
        if (transform == null) {
            dumpStructure(log, type, callback, event, motion)
            log("event=home_back result=miss reason=transform_signature_not_found")
            return false
        }
        val finish = runCatching { type.getDeclaredMethod("s").apply { isAccessible = true } }.getOrNull()
            ?.takeIf { it.parameterTypes.isEmpty() }
        // 起手势：参考实现是 `i4.b(BackMotionEvent, o3)`；本机若对不上，退化为
        // "动画器里首个参数是 BackMotionEvent 的方法"，再对不上则交给逐帧判定。
        val begin = animator?.declaredMethods?.firstOrNull { m ->
            m.parameterTypes.size == 2 &&
                m.parameterTypes[0] == motion &&
                (m.parameterTypes[1] == callback || m.parameterTypes[1].isAssignableFrom(callback))
        }?.apply { isAccessible = true }
            ?: animator?.declaredMethods?.firstOrNull { m -> m.parameterTypes.firstOrNull() == motion }
                ?.apply { isAccessible = true }

        val edge = event.getDeclaredMethod("getSwipeEdge").apply { isAccessible = true }
        val progress = event.getDeclaredMethod("getProgress").apply { isAccessible = true }
        val touchY = event.getDeclaredMethod("getTouchY").apply { isAccessible = true }
        val startEdge = runCatching { motion.getDeclaredMethod("getSwipeEdge").apply { isAccessible = true } }.getOrNull()

        // 控制器 → 本手势是否由我方接管
        val gestures = WeakHashMap<Any, Boolean>()
        // update → transform 的同线程单帧传递
        val frame = ThreadLocal<Active>()

        fun hook(method: Method, id: String, action: (XposedInterface.Chain) -> Any?) {
            register(method, id, action)
            runCatching { deopt(method) }
        }

        hook(update, "home_back_update") { chain ->
            val owner = runCatching { ownerOf(chain.thisObject) }.getOrNull()
            // 有起手势钩子时以它记录的判定为准；没有则逐帧问开关，保证功能不失效
            val active = if (begin != null) {
                owner != null && synchronized(gestures) { gestures[owner] } == true
            } else {
                enabled()
            }
            if (!active) return@hook chain.proceed()
            val eventArg = chain.args.getOrNull(eventIndex) ?: return@hook chain.proceed()
            val previous = frame.get()
            frame.set(Active(owner, eventArg))
            try { chain.proceed() } finally {
                if (previous == null) frame.remove() else frame.set(previous)
            }
        }

        begin?.let { beginMethod ->
            hook(beginMethod, "home_back_begin") { chain ->
                val listener = chain.args.getOrNull(1) ?: return@hook chain.proceed()
                val owner = runCatching { ownerOf(listener) }.getOrNull()
                    ?: return@hook chain.proceed()
                val edgeValue = chain.args.getOrNull(0)
                    ?.let { runCatching { startEdge?.invoke(it) as? Int }.getOrNull() }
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

            val projected = runCatching {
                preview(
                    width = screen.width().toFloat(),
                    height = screen.height().toFloat(),
                    progress = progress.invoke(active.event) as Float,
                    edge = edge.invoke(active.event) as Int,
                    deltaY = (touchY.invoke(active.event) as Float) - initial.y,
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
        listOfNotNull(type, callback, animator)
            .flatMap { it.declaredMethods.toList() }
            .forEach { runCatching { deopt(it) } }

        log(
            "event=home_back result=ok callback=${callback.name} update=${update.name}" +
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
