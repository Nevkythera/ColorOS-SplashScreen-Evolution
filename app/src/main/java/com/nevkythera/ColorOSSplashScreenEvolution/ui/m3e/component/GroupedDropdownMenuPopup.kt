package com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * 复刻自 Amalor 的分组下拉菜单封装（M3E 风格）。
 * 仅作 UI 库引入，保留全部控件（含未使用项）。
 *
 * 注：material3 1.4.0-alpha16 尚无 Expressive 的 `DropdownMenuGroup` /
 * `MenuItemShapes`（这些在更晚的 alpha 才加入），此处改用公开 `DropdownMenu`
 * 实现分组，组与组之间以 2.dp 的 Spacer 分隔；`itemContent` 接收每项应使用的圆角
 * [Shape]（取自 [MaterialTheme.shapes.small]），与原 `MenuItemShapes` 语义一致。
 */
@Composable
fun GroupedDropdownMenuPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    groupSizes: List<Int>,
    modifier: Modifier = Modifier,
    itemContent: @Composable (groupIndex: Int, itemIndex: Int, shape: Shape) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) {
        val groups = groupSizes.mapIndexedNotNull { index, size ->
            size.takeIf { it > 0 }?.let { index to it }
        }
        val itemShape = MaterialTheme.shapes.small
        groups.forEachIndexed { renderedIndex, (groupIndex, itemCount) ->
            if (renderedIndex > 0) Spacer(Modifier.height(2.dp))
            repeat(itemCount) { itemIndex ->
                itemContent(groupIndex, itemIndex, itemShape)
            }
        }
    }
}
