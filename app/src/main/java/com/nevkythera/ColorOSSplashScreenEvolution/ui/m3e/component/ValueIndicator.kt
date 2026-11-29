package com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 卡片右侧的**数值指示器**（小胶囊标签）。
 *
 * 用于拖拽条 / 数值输入这类"带一个当前值"的设置项，把裸文本换成带淡色圆角底的
 * 标签，视觉上明确"这是一个值"，也避免长数值把标题挤到换行。
 *
 * 配色**完全跟随动态莫奈取色**：
 *  - 底色取 [androidx.compose.material3.ColorScheme.primaryContainer] —— 在 M3 / M3E
 *    色阶里 container 本身就是低饱和的"淡"色调（浅色下 tone 90、深色下 tone 30），
 *    由 material-kolor 依种子色（`system_accent1_500`）生成，因此会随系统强调色变化；
 *  - 文字取 [androidx.compose.material3.ColorScheme.onPrimaryContainer]，与底色是
 *    同一组角色对，对比度由取色引擎保证，不额外叠加 alpha 以免削弱可读性。
 *
 * @param text 显示的数值文本（一般含单位，如 `120 ms`）。
 * @param enabled 置灰时整体按 0.38 透明度压暗（M3 disabled 表现）。
 * @param cornerRadius 圆角半径，默认 8dp。
 * @param onClick 非空时标签本身可点击（如点击数值直接弹出输入对话框）。
 */
@Composable
fun ValueIndicator(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = 8.dp,
    onClick: (() -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.38f
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .alpha(alpha),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}
