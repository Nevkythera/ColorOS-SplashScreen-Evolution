package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim

import java.util.concurrent.ConcurrentHashMap

/**
 * 建立 / 精简：可插拔效果注册表（**空壳**）。
 *
 * 由 [SplashAnimStageConfig.effectId] 查工厂、按阶段构造 [SplashAnimEffect]；
 * 未注册的 id 直接跳过。注册表为空时 [SplashAnimHost.attach] 会因为
 * `build()` 返回空表而直接返回 —— 不创建任何 View、不启动逐帧回调，
 * 这是「默认零干预、完全回落系统行为」的最后一道保险。
 *
 * 现在只保留这条注册通道本身，供后续重新设计效果时接入。
 */
object SplashAnimRegistry {

    private val factories =
        ConcurrentHashMap<String, (SplashAnimStageConfig) -> SplashAnimEffect>()

    /** 注册（同名覆盖）；返回是否新增。 */
    fun register(id: String, factory: (SplashAnimStageConfig) -> SplashAnimEffect): Boolean {
        if (id.isBlank()) return false
        val isNew = !factories.containsKey(id)
        factories[id] = factory
        return isNew
    }

    fun unregister(id: String) {
        factories.remove(id)
    }

    fun ids(): Set<String> = factories.keys.toSet()

    /**
     * 自定义动画层当前不注册内置效果。
     *
     * 阶段状态机 / 逐帧驱动 / 宿主层 / 配置模型 / 三处接线点已就绪，
     * 新增效果时在此按 id 注册工厂：
     *   register("xxx") { stage -> XxxEffect(stage) }
     *
     * 实现约束：
     *  ① 效果必须是叠加式绘制 —— 不截屏、不隐藏原生内容、不改子 View 层级。
     *     截屏式效果会让作用域外显示被 hook 的界面截图；
     *     需要改原生图标属性时，detach 必须完整 restore。
     *  ② effectId 为空串的阶段保持 disabled，系统原生 splash / 退出动画原样回落；
     *     三段全空则整个层都不创建。
     */
    fun registerBuiltIns() {
        // 注册表保持为空，不改变现有 splash 行为。
        SplashAnimHost.diag(
            "event=custom_anim reason=registry_ready implemented=${factories.size} " +
                "layer=${SplashAnimLayer.TAG_LAYER} v=${SplashAnimHost.versionTag}"
        )
    }

    /** 按三段配置构造本次 splash 需要的效果，按 id 去重（一个效果可跨多阶段）。 */
    fun build(config: SplashAnimConfig): List<SplashAnimEffect> {
        if (!config.anyEnabled || factories.isEmpty()) return emptyList()
        val out = ArrayList<SplashAnimEffect>(3)
        listOf(
            SplashAnimPhase.ENTER to config.enter,
            SplashAnimPhase.SUSTAIN to config.sustain,
            SplashAnimPhase.EXIT to config.exit
        ).forEach { (phase, stage) ->
            if (!stage.enabled || stage.effectId.isBlank()) return@forEach
            val factory = factories[stage.effectId] ?: return@forEach
            val effect = runCatching { factory(stage) }.getOrNull() ?: return@forEach
            if (phase in effect.phases) out.add(effect)
        }
        return out.distinctBy { it.id }
    }
}
