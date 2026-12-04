package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.couiTouchFeedback

private val UpdateButtonHeight = 56.dp

/**
 * 检查更新页底部主按钮（v542）。
 *
 * 两套主题**共用同一套按压架构**，只有配色与材质分流：
 *  - M3E：高亮按钮配色（`primary` / `onPrimary`），标准 Compose 点击涟漪；
 *  - COUI：`containerTheme` / `onPrimary` + `couiTouchFeedback` 原生按压材质。
 *
 * 圆角形变按「脉冲 + 按下保持」两段实现（两套主题完全一致）：
 *  1. 按下瞬间：胶囊 28dp → 12dp，用高刚度弹簧产生短促「脉冲」收拢；
 *  2. 按住期间：12dp → 18dp 回弹并**保持**，松手前不再变化；
 *  3. 松手：18dp → 28dp 回到胶囊。
 *
 * 之所以不用现成 `Button` / `CouiButton`：它们的 `shape` 只跟随
 * `collectIsPressedAsState` 做单向切换，无法表达「先收拢脉冲、再回弹保持」的
 * 两段时序；这里用 [Animatable] 显式驱动半径，颜色另走 [animateColorAsState]。
 */
@Composable
internal fun UpdateActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    // ---- 圆角脉冲 + 按下保持 ----
    val radius = remember { Animatable(28f) }
    LaunchedEffect(pressed) {
        if (pressed && enabled) {
            // ① 脉冲：快速收拢到 12dp（高刚度弹簧，带轻微过冲）。
            radius.animateTo(12f, spring(dampingRatio = 0.86f, stiffness = 1100f))
            // ② 按下保持：回弹到 18dp 并停住，直到松手。
            radius.animateTo(18f, spring(dampingRatio = 0.62f, stiffness = 300f))
        } else {
            // ③ 松手：回到胶囊。
            radius.animateTo(28f, spring(dampingRatio = 0.72f, stiffness = 360f))
        }
    }
    val shape = RoundedCornerShape(radius.value.dp)

    // ---- 配色分流：结构完全一致，只有色槽不同 ----
    val normalContainer: Color
    val pressedContainer: Color
    val contentColor: Color
    if (isCoui) {
        normalContainer = COUITheme.colorScheme.containerTheme
        pressedContainer = COUITheme.colorScheme.containerThemeHalftone
        contentColor = COUITheme.colorScheme.onPrimary
    } else {
        val primary = MaterialTheme.colorScheme.primary
        normalContainer = primary
        // primary 手动压暗一档作为按下态，避免透明叠色在浅色背景上「变浅」。
        pressedContainer = primary.copy(
            red = primary.red * 0.86f,
            green = primary.green * 0.86f,
            blue = primary.blue * 0.86f,
        )
        contentColor = MaterialTheme.colorScheme.onPrimary
    }
    val container by animateColorAsState(
        targetValue = if (pressed && enabled) pressedContainer else normalContainer,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "update_action_container",
    )
    val effectiveContainer = if (enabled) container else container.copy(alpha = 0.38f)

    // COUI 材质：原生按压反馈（tint / 边缘光）；M3E 保持标准涟漪。
    val materialModifier = if (isCoui) Modifier.couiTouchFeedback(interactionSource) else Modifier

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(UpdateButtonHeight)
            .clip(shape)
            .background(effectiveContainer)
            .then(materialModifier)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isCoui) {
            CouiText(
                text = text,
                color = contentColor,
                style = COUITheme.textStyles.bodyXL.copy(fontWeight = FontWeight.Medium),
            )
        } else {
            Text(
                text = text,
                color = contentColor,
                fontWeight = FontWeight.Medium,
                fontSize = 17.sp,
            )
        }
    }
}
