package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 列表注释 / 说明文字（v237 新增 → v238 按 MD3E 官方重写）。
 *
 * 用于给上方的卡片 / 分组做一句话补充说明（如「一般为一个设置页面顶部的功能
 * 总开关」），形态对齐 MD3E 的 **supporting text**：
 *
 *  - 字色 `onSurfaceVariant`（比正文低一级对比，明确从属关系）；
 *  - 字号 **`bodySmall`**（v238 修正：此前用 `bodyMedium`，与本页各项的
 *    描述文字同号，注释和高亮卡片"抢戏"、显得偏大）；
 *  - 左对齐，**起点 16dp** 与邻行内容左缘对齐（v238 修正：此前 26dp 是
 *    按「16dp 内边距 + 10dp 额外」硬凑，与上下控件不对齐）；
 *  - 行高随 `bodySmall` 自带，不再叠加额外垂直内边距。
 *
 * @param horizontalPadding 左右内边距，默认 16dp（与 [SwitchWidget] 一致）。
 */
@Composable
fun NoteText(
    text: String,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp
) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
    )
}
