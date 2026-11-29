package com.Nevkythera.ColorOSSplashScreenEvolution.xposed.anim

import java.util.concurrent.ConcurrentHashMap

/**
 * v491 建立 / v493 精简：可插拔效果注册表（**空壳**）。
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
     * v493：v492 的 18 个效果实现整体移除 —— 观感未达预期，待重新设计。
     *
     * 阶段状态机 / 逐帧驱动 / 宿主层 / 配置模型 / 三处接线点都已就绪，
     * 后续推进只需在这里按 id 注册工厂：
     *   register("xxx") { stage -> XxxEffect(stage) }
     *
     * 曾被认可的方向清单（只作备忘，不是代码、不产生任何数据）：
     *   进入：图标缩放淡入 / 波纹揭幕 / 模糊到清晰 / 百叶窗 / 位移回弹 / 扫光
     *   持续：呼吸光晕 / 流光边框 / 粒子漂浮 / 旋转光环 / 形状呼吸 / 动态渐变
     *   结束：粒子消散 / 径向涟漪 / 上滑淡出 / 折叠退场 / 图标飞出 / 模糊消散
     *
     * 两条铁律（别在重做时踩回去）：
     *  ① 效果必须是**叠加式绘制** —— 不截屏、不隐藏原生内容、不改子 View 层级。
     *     v483 修过的「作用域外显示 hook 过的界面截图」正是截屏式效果踩的坑；
     *     需要改原生图标属性时，detach 必须完整 restore。
     *  ② effectId 为空串的阶段保持 disabled，系统原生 splash / 退出动画原样回落；
     *     三段全空则整个层都不创建。
     */
    fun registerBuiltIns() {
        // 刻意不注册任何效果：当前版本零行为变化。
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
