package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.navigation3.runtime.NavKey
import java.util.concurrent.ConcurrentHashMap

/**
 * CSE 适配版 [DetailSeedStore] —— 对齐 NevaX 同名组件的「详情首帧预热」机制。
 *
 * NevaX 原版以具体的网络数据模型（PostDetail / UserInformationData / AppDetail）为值类型，
 * 原因有三级网络详情页：卡片点击时手里已有列表模型，先转成部分详情 seed 进缓存，详情页
 * 进入组合时同步读到它（真实文字 / 图标 / 图片从第一帧就在），再静默替换为网络权威结果，
 * 避免共享元素窗口飞过一张空白 loading 页 —— 即「硬切 / 吞掉开合动画」。
 *
 * CSE 的详情页都是本地配置页，同步读取 [com.Nevkythera.ColorOSSplashScreenEvolution.data.ConfigStore]，
 * 进入首帧即有内容，没有网络空白帧问题。因此本组件迁移的是**机制**而非具体网络模型：
 * 以 [NavKey] 路由为 key 缓存一份详情首帧快照（[Any]），供未来引入网络详情页、或跨页面
 * 数据预热时零成本接入。API 形状（seed / get / put / remove / clear）与 NevaX 一一对应。
 *
 * 线程安全：与 NevaX 一致用 [ConcurrentHashMap]，seed 可能来自点击回调线程，get 在组合线程。
 */
object DetailSeedStore {
    private val seeds = ConcurrentHashMap<NavKey, Any>()

    /** 写入一条详情 seed。重复 seed 覆盖旧值（与 NevaX seedPost 的语义一致）。 */
    fun <T : Any> seed(route: NavKey, value: T) {
        seeds[route] = value
    }

    /** 读取详情 seed；详情页进入组合时同步取用，取不到则回退到权威数据源。 */
    @Suppress("UNCHECKED_CAST")
    fun <T> get(route: NavKey): T? = seeds[route] as? T

    /** 用权威结果覆盖 seed（详情页加载到网络/磁盘权威数据后调用）。 */
    fun <T : Any> put(route: NavKey, value: T) {
        seeds[route] = value
    }

    /** 是否存在该路由的 seed。 */
    fun contains(route: NavKey): Boolean = seeds.containsKey(route)

    /** 移除单条 seed（详情页销毁或数据失效时调用）。 */
    fun remove(route: NavKey) {
        seeds.remove(route)
    }

    /** 清空全部 seed（账号切换 / 配置重置时调用）。 */
    fun clear() {
        seeds.clear()
    }
}
