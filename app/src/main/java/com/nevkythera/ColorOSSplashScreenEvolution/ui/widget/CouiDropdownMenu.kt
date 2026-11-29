package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.DropdownImpl
import io.github.suqi8.coui.kmp.basic.DropdownItem
import io.github.suqi8.coui.kmp.basic.ListPopupColumn

/**
 * COUI 17 原生下拉菜单（v523 崩溃修复版）。
 *
 * v522 用 COUI `WindowListPopup` 作为 popup host，但它是窗口级组件、内部强制切换
 * `WindowNavigationEventScope`（navigationevent dispatcher），并且被放在 top bar 的
 * actions row 里（违反 COUI 官方「popup 必须与触发按钮共享 Box」规则）—— 在真机上
 * 调用即崩溃。
 *
 * v523：popup host 换成稳定的标准 Compose `Popup`（只负责定位/关闭），菜单内容全部
 * 用 COUI 官方的纯内容组件 `ListPopupColumn` + `DropdownImpl` + `Card`（这三者都不
 * 依赖 navigationevent，已在 DEX 中确认）—— 行按压态、勾选态动效、squircle 卡片
 * 外壳与 COUI 排版全部保留。模糊背板因跨 window 无法采样页面内容而退化为不透明，
 * 这是 COUI 官方对 Window 类组件的约定（「Window* leave opaque」），不影响功能。
 *
 * 调用约定：本组件**必须与触发按钮放在同一个 `Box` 里**，保证锚点是按钮而非整行。
 *
 * @param expanded 是否展开。
 * @param items 菜单项（COUI 原生行渲染）。
 * @param onDismissRequest 点击外部 / 返回键关闭。
 */
@Composable
fun CouiDropdownMenu(
    expanded: Boolean,
    items: List<DropdownItem>,
    onDismissRequest: () -> Unit,
) {
    if (!expanded) return
    Popup(
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Card {
            ListPopupColumn {
                items.forEachIndexed { index, item ->
                    DropdownImpl(
                        item = item,
                        optionSize = items.size,
                        isSelected = item.selected,
                        index = index,
                        onSelectedIndexChange = { i ->
                            items.getOrNull(i)?.onClick?.invoke()
                            onDismissRequest()
                        },
                    )
                }
            }
        }
    }
}
