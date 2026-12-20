package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.navigation.Route

/**
 * 一页的「下沉容器」—— oshin / ONextBox 包菜式转场模型里的一层。
 *
 * 旧架构把 workspace 的 scale/alpha/blur 做成 [SharedElementController] 上的**唯一一套全局
 * Animatable**，所有页面共用。于是「二级→三级」只能复用同一套 track，靠 `park`/`suspendParent`/
 * `suspendedParents` 栈去模拟多层，各级互相踩踏 —— 这正是最近一系列多级嵌套 bug 的根源。
 *
 * 包菜模型里，每一页被下一页覆盖时，是**它自己**这一层在下沉（scale→0.9 + alpha→0 + blur），
 * 页面与页面之间像包菜一样一层套一层、互不干扰。本类就是这样一层：一个 [Route] 独占三条
 * 下沉 track，生命周期跟随该页在回退栈中的存在。
 *
 * 迁移分两阶段，保持每阶段可编译、可回退：
 *  - 阶段一（当前）：Controller 的 `workspaceScale/Alpha/blur` 委托给 `activeSink`，而 `activeSink`
 *    恒定为 Home —— 行为与旧的全局单套 track 完全等价，仅把状态归属挪进容器。
 *  - 阶段二：首页→二级驱动 Home 容器；二级→三级驱动二级页自己的容器，Home 容器保持已下沉态
 *    不再被重置 —— 两级互不干扰，删掉 `suspendedParents` 等全局补丁。
 *
 * 三条 track 的初值、spring 参数、velocity 语义全部保持与旧全局 track 一致，确保阶段一零行为变化。
 */
@Stable
class PageSinkScope(val route: Route) {
    /** 工作区 scale 进度：1=未下沉（静止全屏），0=完全下沉。 */
    val scale = Animatable(0f)
    /** 工作区 alpha 进度：与 scale 同步，驱动源场景淡出。 */
    val alpha = Animatable(0f)
    /** 工作区 blur 进度：与 scale 同步，驱动源场景与 chrome 的下沉模糊。 */
    val blur = Animatable(0f)

    /** 这一层是否正在被驱动下沉。静止（未被覆盖）时为 false。 */
    var active: Boolean = false
}
