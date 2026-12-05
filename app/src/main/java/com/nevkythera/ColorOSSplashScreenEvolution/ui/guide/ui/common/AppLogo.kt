package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.Nevkythera.ColorOSSplashScreenEvolution.R
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * v556：严格复刻引导页中的品牌标识。
 *
 * 用户明确要求「不需要第三方字体，视频内的字体是系统自带的」，
 * 因此这里只使用系统默认字形，通过 COUI 的 headline 样式和较大的字重还原观感。
 * [strokeWidth] 保留在 API 里以兼容调用点，但不再做描边叠字，避免额外字体/绘制依赖。
 */
val ONextBoxLogoFontFamily: FontFamily = FontFamily.Default

@Composable
@Suppress("UNUSED_PARAMETER")
fun ONextBoxLogo(
    modifier: Modifier = Modifier,
    color: Color = COUITheme.colorScheme.labelPrimary,
    fontSize: TextUnit = 32.sp,
    lineHeight: TextUnit = 38.sp,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    strokeWidth: androidx.compose.ui.unit.Dp = 0.6.dp,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val style = COUITheme.textStyles.headlineL.copy(
        fontFamily = ONextBoxLogoFontFamily,
        fontWeight = fontWeight,
        fontSize = fontSize,
        lineHeight = lineHeight,
    )
    Text(
        text = stringResource(R.string.app_name),
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier,
    )
}
