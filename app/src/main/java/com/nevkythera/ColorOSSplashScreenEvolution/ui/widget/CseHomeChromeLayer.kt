package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit.HomeTopBarProjection
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.kit.LocalTopBarProjectionActive
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiMaterialBackdropProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.couiPopupMaterialBlurProvider
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.topBarHazeBlurStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.ChromeRouteHideDistance
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition.LocalChromeContentOpacity
import dev.chrisbanes.haze.blur.blurEffect
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.HazeState
import io.github.suqi8.coui.kmp.blur.Backdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur
import kotlinx.coroutines.launch

/**
 * CSE 根层稳定 chrome（对齐 NevaX `HomeChromeLayer`）。
 *
 * 它作为 Activity 根节点的常驻子项，夹在共享元素 leash 的 Icon 与 Task 两个表面之间：
 * 顶栏投影只在 leash 接管时绘制，底栏则常驻并随普通页面 push/pop 做 route visibility 滑入滑出。
 *
 * 这里承接原来 `MainScreen` 中的底栏绘制职责：Pager 只负责记录 COUI backdrop / M3E haze 的
 * 采样源，底栏作为兄弟采样端在根层读取，避免被普通页面或 leash 的 Task 表面覆盖。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.CseHomeChromeLayer(
    topBarVisible: Boolean,
    pagerState: PagerState,
    navBarAutoHide: NavBarAutoHideState,
    rootBackdrop: Backdrop?,
    navHazeState: HazeState,
    topBarProjection: HomeTopBarProjection,
    routeVisibility: Float = 1f,
) {
    val scope = rememberCoroutineScope()
    val contentOpacity = LocalChromeContentOpacity.current
    // route 位移只作用在底栏自身（对齐 ONextBox Root.kt：底栏 Box 的 translationY）。
    // 顶栏投影与本层同级、不参与此位移，避免二级→首页返回时顶栏从屏幕下方滑上来。
    val bottomBarOffsetY = with(LocalDensity.current) {
        (1f - routeVisibility.coerceIn(0f, 1f)) * ChromeRouteHideDistance.toPx()
    }

    // 顶栏投影：base scene 在 leash 期间把真实顶栏画成 alpha=0 的布局占位，
    // 这里用同一个 composable lambda 在稳定 chrome 层绘制清晰、未下沉的一份。
    if (topBarVisible) {
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            CompositionLocalProvider(LocalTopBarProjectionActive provides true) {
                topBarProjection.content(pagerState.currentPage)()
            }
        }
    }

    // 关键：两个主题的底栏（COUI CouiFloatingNavBar / M3E NavigationBar+hazeEffect）都自带
    // 离屏 RenderEffect 材质（couiViewBlur / hazeEffect）。此前只靠 graphicsLayer.alpha=0 隐藏，
    // 而上层的 C17StableChromeSceneLayer 在 leash 期间对整层 chrome 施加 Modifier.blur —— 离屏层
    // 重建会把本应 alpha=0 的底栏材质重新合成出来，即「背景下沉模糊把已隐藏的 navbar 显示并模糊」。
    // 只收紧 blur 的 visibility 条件不够（360ms 滑出 tween 期间 visibility 仍 >0，blur 仍挂）。
    // 正解：Home 不再是前台（routeVisibility<=0，二级/三级页）时把底栏**整个从组合树卸载**，
    // 而非仅置 alpha=0。这样无论上层整层 blur 还是材质自身的离屏层都无从复活底栏；
    // visibility>0 时照常挂载（首页→二级 leash 期间仍随工作区一起被糊，符合预期）。
    if (routeVisibility > 0f) {
        if (LocalAppUiStyle.current == AppUiStyle.COUI) {
            CompositionLocalProvider(
                LocalMaterialBackdrop provides couiMaterialBackdropProvider(rootBackdrop),
                LocalPopupMaterialBlur provides couiPopupMaterialBlurProvider(rootBackdrop),
            ) {
                CouiFloatingNavBar(
                    tabs = CouiMainTabs,
                    selectedPage = pagerState.currentPage,
                    onSelect = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            alpha = contentOpacity()
                            translationY = bottomBarOffsetY
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                    visible = navBarAutoHide.visible,
                )
            }
        } else {
            val barSurfaceColor = MaterialTheme.colorScheme.surfaceContainer
            val hazeStyle = topBarHazeBlurStyle(containerColor = barSurfaceColor)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .hazeEffect(state = navHazeState) {
                        blurEffect { style = hazeStyle }
                    }
                    .graphicsLayer {
                        alpha = contentOpacity()
                        translationY = bottomBarOffsetY
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                NavigationBar(containerColor = Color.Transparent) {
                    CouiMainTabs.forEachIndexed { index, tab ->
                        val selected = pagerState.currentPage == index
                        NavigationBarItem(
                            selected = selected,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                            icon = {
                                Icon(
                                    painter = painterResource(
                                        id = if (selected) tab.focusIcon else tab.icon
                                    ),
                                    contentDescription = stringResource(tab.labelRes),
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        )
                    }
                }
            }
        }
    }
}
