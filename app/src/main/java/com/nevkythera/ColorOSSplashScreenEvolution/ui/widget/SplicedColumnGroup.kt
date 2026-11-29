package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.component.SegmentedColumn
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalHideItemIcon
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.DividerDefaults
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUIRoundCorner

/**
 * 一组连续（连接式）设置卡片 —— 按当前 UI 风格分流：
 *
 * - **M3E**（默认）：复刻 Amalor 的 `SegmentedColumn` 视觉（首/末 16dp 大圆角、
 *   相邻 5dp 小圆角、卡片间无间隙、surfaceBright 底色），可见性动画由 SegmentedColumn 接管。
 * - **COUI 17**（v519 新增）：改用 COUI 原生 `Card` + `CardListGroup`，
 *   自动获得 ColorOS 17 的 squircle 圆角、内部分割线与按下反馈；可见性变化用
 *   `AnimatedVisibility` 保持展开/收起动画（与 M3E 侧体验一致）。
 *
 * 公开签名（`title` / `animateChanges` / `entries`）保持不变，所有 screen 调用方零改动。
 */
@Composable
fun SplicedColumnGroup(
    modifier: Modifier = Modifier,
    title: String = "",
    animateChanges: Boolean = true,
    entries: List<StableEntry>
) {
    if (entries.isEmpty()) return

    if (LocalAppUiStyle.current == AppUiStyle.COUI) {
        // v535：分割线起点口径。COUI 原生 CardListGroup 的 divider 起点 = 标题文字起始 x
        // （Component.kt: insideMargin.start + startAction宽 + startActionSpacing）：
        //   · 有图标行：16dp(insideMargin) + 24dp(图标) + 16dp(spacing) = 56dp；
        //   · 二级页整体隐藏图标（LocalHideItemIcon=true）→ 文案顶格 → 16dp。
        // 终点固定 = 卡片右缘内缩 DividerDefaults.CardInset(16dp)。
        // 这样分割线从标题起笔，不再压在左侧图标下面。
        val hideItemIcon = LocalHideItemIcon.current
        val dividerStartInset = if (hideItemIcon) DividerDefaults.CardInset else 56.dp
        // v523：COUI 17 分组标题 —— M3E 侧由 SegmentedColumn 绘制 title，COUI 侧此前直接丢弃
        // （用户反馈「列表组文本不显示」）。补上 COUI 原生 PreferenceCategory，标题左缘与
        // 卡片内容（16dp 页边距 + 行内边距）对齐，字号/配色走 COUI token，深浅色自适应。
        if (title.isNotEmpty()) {
            PreferenceCategory(title = title)
        }
        // v535：卡片角对齐 COUI 原生 —— 显式用 CardDefaults.CornerRadius
        // （COUIRoundCorner.Normal.XL = 24dp）+ Normal.Weight(2.5) 的超椭圆角，
        // 与 ColorOS 17 设置卡片一致；不再让 Card 落在其它的隐式默认上。
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            cornerRadius = CardDefaults.CornerRadius,
        ) {
            // v534：关掉 COUI 内建分割线，改用自绘常显分割线。
            // 根因：CardListGroup 内建 divider 的 alpha = 1 - max(本行 pressHide, 邻行
            // pressHide)，且只要本行或邻行 selected 就直接不画。按下任意行时
            // pressHide 弹到 1、selected 置 true —— 于是「按下卡片时相邻分割线消失」。
            // showDividers=false 只关绘制、不影响行的按压材质与动效。
            CardListGroup(showDividers = false) {
                // 分割线画在「当前行之前」，仅当它前面已经有可见行时才出现。
                // 这样首行上方不会多一条线，末行下方也不会多一条线，
                // 所有分割线都严格落在相邻两行之间。
                var visibleBefore = 0
                val showDividerByKey = entries.associate { entry ->
                    val show = entry.visible && visibleBefore > 0
                    if (entry.visible) visibleBefore++
                    entry.key to show
                }
                entries.forEach { entry ->
                    item(key = entry.key, showDivider = false) {
                        Column {
                            AnimatedVisibility(
                                visible = entry.visible,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically(),
                            ) {
                                if (showDividerByKey[entry.key] == true) {
                                    HorizontalDivider(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            // v535：起点对齐标题文字（避开左侧图标），终点内缩 CardInset。
                                            .padding(
                                                start = dividerStartInset,
                                                end = DividerDefaults.CardInset,
                                            )
                                    )
                                }
                                // v535：shape 对齐 COUI 超椭圆 —— 传官方 card-list 圆角
                                // （24dp / weight 2.5），与外层 Card 的 squircle 同一 token。
                                // 原生 BasicComponent 行由外层 Card 统一裁切、会忽略该 shape；
                                // 少数自定义 entry.content 走 Modifier.clip(shape) 时即得超椭圆角。
                                entry.content(
                                    SquircleShape(
                                        CardDefaults.CornerRadius,
                                        COUIRoundCorner.Normal.Weight,
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    SegmentedColumn(
        modifier = modifier,
        title = title,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
    ) {
        entries.forEach { entry ->
            item(key = entry.key, animatedVisibility = entry.visible) {
                entry.content(it)
            }
        }
    }
}


class StableEntry(
    val key: String,
    val visible: Boolean = true,
    val content: @Composable (Shape) -> Unit
)

/**
 * 构造 [StableEntry] 的便捷函数，让调用点读起来仍然像 `add { ... }`。
 *
 * ```kotlin
 * entries = buildList {
 *     entry("round") { SwitchWidget(...) }
 *     entry("blur", visible = shrink != 0) { SwitchWidget(...) }
 * }
 * ```
 */
fun MutableList<StableEntry>.entry(
    key: String,
    visible: Boolean = true,
    content: @Composable (Shape) -> Unit
) {
    add(StableEntry(key, visible, content))
}
