package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.BaseWidget
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.GroupedDropdownMenuPopup
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.LocalSegmentedItemShape
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalHideItemIcon
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.cardIconTint
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.theme.COUITheme

// ── 布局常量 ──

/** 右端下拉箭头尺寸（与 [OptionWidget] 保持一致的 12dp 细箭头）。 */
private val ARROW_SIZE = 12.dp

/** 当前值与箭头之间的间距。 */
private val GAP = 8.dp

/**
 * 右侧「当前值」的**硬宽度上限**。
 *
 * ★ 为什么用固定 dp，而不是"剩余空间的比例"、也不用 `SubcomposeLayout` 探固有宽度：
 *
 *   比例方案需要在测量前知道容器可用宽度，而可用宽度在
 *   `Column(verticalScroll) → SplicedColumnGroup → Row` 里是层层传递且**可能无界**
 *   （放进 `horizontalScroll`、或放进没有 `weight` 的 `Row` 时，
 *   `constraints.maxWidth` 就等于 `Constraints.Infinity`）。
 *
 *   `SubcomposeLayout` 探固有宽度的做法上一版试过，**直接导致应用闪退**：
 *   `Constraints.Infinity == Int.MAX_VALUE`，它与 density 相乘或与其它尺寸相加
 *   后截断成 `int` 会**变成负数**，随即抛
 *   `IllegalArgumentException: width must be >= 0`。
 */
private val VALUE_MAX_WIDTH = 150.dp

/**
 * 下拉选择设置项 —— 复刻 Amalor 的 `BaseWidget` + 分组下拉菜单（M3E 风格）。
 *
 * 内部委托 m3e [BaseWidget]：`surfaceBright` 底色、`ListItem` 排版、由外层
 * `SegmentedColumn` 下发的连接圆角（`LocalSegmentedItemShape`）裁形；
 * 点击整行弹出 [GroupedDropdownMenuPopup] 选项列表，选中项以 `primary` 高亮。
 * 公开签名保持不变，调用方（各 screen）无需改动。
 *
 * ────────────────────────────────────────────────────────────────────────
 * ★★ 右侧值文本必须**约束宽度**，但**不能**给它加 `weight`（两次真实踩坑）
 * ────────────────────────────────────────────────────────────────────────
 *
 * **坑一 —— 完全不约束右侧值：**
 *   `Row` 先按值文本"想要的完整宽度"量右侧，剩下的才给 `weight(1f)` 的标题。
 *   中文值很短（"不缩小"）看不出问题；切英文后值变成
 *   `"Follow app icon (experimental)"` 这类长串，标题区被压到只剩几十 dp，
 *   `titleMedium` 的英文单词**逐字母换行**，渲染成竖排单字。
 *
 * **坑二 —— 给两侧都加 `weight(1f)`（加 `fill = false` 也没用）：**
 *   `weight` 一旦指定就**参与分配**，`fill` 只影响是否吃掉**剩余**空间、
 *   不影响分配比例：只要值的固有宽度 ≥ 标题宽度，两边就各拿 `FREE/2`。
 *   于是拿"本来正常的行"去换"本来坏掉的行"，净效果是**把界面改坏**。
 *
 * ────────────────────────────────────────────────────────────────────────
 * 最终方案：标题侧由 `ListItem` 天然占满剩余 + 值侧**固定硬上限**（`widthIn`）
 * ────────────────────────────────────────────────────────────────────────
 *
 * ```kotlin
 * // trailing 内
 * Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
 *     Text(currentText,
 *          maxLines = 1, overflow = Ellipsis, textAlign = End,
 *          modifier = Modifier.widthIn(max = VALUE_MAX_WIDTH)  // ← 硬上限，不参与 weight
 *                    .wrapContentWidth(Alignment.End))         // ← 短值不被撑开
 *     Icon(Modifier.size(ARROW_SIZE))
 * }
 * ```
 *
 * ★ 通用准则：**只能有一个弹性区**。本组件把它留给标题（文字最多、最需要宽度），
 *   值侧用固定上限约束。
 */
@Composable
fun ChoiceWidget(
    title: String,
    selectedIndex: Int,
    options: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    description: String? = null,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    val currentText = options.getOrElse(selectedIndex) { "" }
    val contentAlpha = if (enabled) 1f else 0.38f
    val effectiveIconRes = if (LocalHideItemIcon.current) null else iconRes

    // v524：完全照搬 COUI 官方 OverlayDropdownPreference —— BasicComponent 行 +
    // DropdownValueText + DropdownArrowEndAction + OverlayDropdownPopup。宿主是 AppTheme 的
    // COUI Scaffold popup host，自带 COUI 17 背板模糊 / 阴影边缘光 / 触摸聚光 / 弹簧拖拽
    // 动效 / 精确点击锚点 / 选中态原生勾选动画。仍是裸行（不套 Card），由外层
    // CardListGroup 统一提供圆角、分割线与按下反馈。
    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        OverlayDropdownPreference(
            items = options,
            selectedIndex = selectedIndex,
            title = title,
            summary = description,
            modifier = modifier.fillMaxWidth(),
            startAction = effectiveIconRes?.let { res ->
                {
                    CouiIcon(
                        painter = painterResource(id = res),
                        contentDescription = null,
                        tint = cardIconTint(COUITheme.colorScheme.labelSecondary),
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
            enabled = enabled,
            onSelectedIndexChange = { onSelect(it) },
        )
        return
    }

    // 菜单锚点必须与整行同处一个布局作用域，才能以行为锚点弹出。
    androidx.compose.foundation.layout.Box {
        BaseWidget(
            modifier = modifier,
            title = title,
            description = description,
            shape = LocalSegmentedItemShape.current,
            icon = effectiveIconRes?.let { painterResource(id = it) },
            onClick = { expanded = true },
            enabled = enabled,
            trailingContent = { _ ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GAP),
                ) {
                    // ---- 当前值：硬上限 + 靠右；短值不撑开、长值走省略号 ----
                    Text(
                        text = currentText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = VALUE_MAX_WIDTH)
                            .wrapContentWidth(Alignment.End)
                    )

                    Icon(
                        painter = painterResource(id = R.drawable.arrow_forward_ios),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                        modifier = Modifier.size(ARROW_SIZE)
                    )
                }
            }
        )

        // 复刻 Amalor：用移植来的分组下拉菜单承载单组选项。
        GroupedDropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            groupSizes = listOf(options.size),
        ) { _, itemIndex, _ ->
            DropdownMenuItem(
                text = {
                    Text(
                        text = options[itemIndex],
                        color = if (itemIndex == selectedIndex)
                            MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                },
                onClick = {
                    expanded = false
                    onSelect(itemIndex)
                }
            )
        }
    }
}
