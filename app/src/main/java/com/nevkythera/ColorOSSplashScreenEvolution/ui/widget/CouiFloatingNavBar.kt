package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Home

/**
 * COUI 17 **原生**悬浮胶囊底栏（v522 重写）。
 *
 * v521 是手写 Box/Row/clickable + spring 模拟：没有背景模糊、没有 reorder 拖拽、
 * 选中胶囊不会滑动。v522 换成 COUI 原生 [FloatingNavigationBar] / [FloatingNavigationBarItem]，
 * 一次性拿齐 ColorOS 17 的完整效果：
 *  - **melt-ball / bounds spring**：选中胶囊在项间滑动、宽度随标签收放、隐藏/展开有阻尼回弹；
 *  - **reorder 拖拽**：长按住页签可拖动重排（原生 TouchMotion）；
 *  - **材质模糊**：胶囊底由 `LocalMaterialBackdrop` provider 采样页面内容绘制（在 MainScreen
 *    注入 coui-blur backdrop）；provider 缺失时原生自动回退实色，不会崩。
 *
 * 定位：原生控件自己负责贴底与 navigationBar inset（defaultWindowInsetsPadding=true），
 * 调用方只需 `Modifier.align(Alignment.BottomCenter)`（保留以兼容现有调用点）。
 *
 * 图标：原生 item 只接受 ImageVector，用 COUI 官方 ColorOS 17 图标（COUIIcons.Home 等），
 * 选中态由原生 colors.contentColor 自动 tint，无需 outline/filled 两套 drawable。
 *
 * @param tabs 页签数据（这里只用 labelRes；图标按索引映射到 COUI 官方图标）。
 * @param selectedPage 当前选中页索引（由 HorizontalPager 驱动）。
 * @param onSelect 点击页签回调。
 * @param modifier 由调用方传入的定位 Modifier（BottomCenter 在此传入）。
 * @param visible 是否显示底栏。原生控件内部用它驱动 COUI 17 显隐动画：
 *   alpha（response 0.2）、scale 1↔0.8（response 0.35 / bounce 0.35）、
 *   30px 前景模糊（response 0.3）。由 [NavBarAutoHideState] 按容器滚动翻转。
 */
@Composable
fun CouiFloatingNavBar(
    tabs: List<CouiNavTab>,
    selectedPage: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    FloatingNavigationBar(
        modifier = modifier,
        visible = visible,
        // materialEffect 默认取 LocalCOUIMaterialEffectEnabled（true）；只要 MainScreen
        // 提供了 LocalMaterialBackdrop，原生胶囊就会画出 COUI 17 背景模糊。
    ) {
        tabs.forEachIndexed { index, tab ->
            FloatingNavigationBarItem(
                selected = selectedPage == index,
                onClick = { onSelect(index) },
                icon = couiNavIcon(index),
                label = stringResource(tab.labelRes),
            )
        }
    }
}

/**
 * 页签索引 → ColorOS 17 系统底栏图标。
 *
 * v526：用户要求「settings / info 图标用 COUI 内置，或从 ONextBox 搬过来」：
 *  - 主页（index 0）例外，保持 [COUIIcons.Home] 现状；
 *  - 设置（index 1）改用 C17 矢量 [C17NavIcons.SettingsOutline]（v527，与关于同源）；
 *  - 关于（index else）用从 ONextBox 搬来的 ColorOS 17 系统原生 [C17NavIcons.InfoOutline]
 *    （描边 1.9/2.05dp = normal），比 coui-icons extended 的通用 Info 更贴近真机底栏。
 */
private fun couiNavIcon(index: Int) = when (index) {
    0 -> COUIIcons.Home
    1 -> C17NavIcons.SettingsOutline
    else -> C17NavIcons.InfoOutline
}

/** 悬浮底栏页签数据（保留 labelRes / 图标 drawable 字段以兼容现有调用点）。 */
data class CouiNavTab(
    val labelRes: Int,
    val icon: Int,
    val focusIcon: Int,
)

/** 预置的三个主页签（与 MainScreen 的 Tab 一一对应）。 */
internal val CouiMainTabs = listOf(
    CouiNavTab(R.string.tab_home, R.drawable.home_outline, R.drawable.home_filled),
    CouiNavTab(R.string.tab_setting, R.drawable.settings_outline, R.drawable.settings_filled),
    CouiNavTab(R.string.tab_about, R.drawable.info_outline, R.drawable.info_filled),
)
