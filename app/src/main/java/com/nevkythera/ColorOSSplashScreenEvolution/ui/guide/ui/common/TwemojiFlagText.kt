package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import io.github.suqi8.coui.kmp.basic.Text

/**
 * v556：用户明确要求不引入第三方旗帜字体。
 *
 * 系统字体自带 emoji 字形，直接渲染即可；保留组件名是为了不改动 ONextBox 原版调用点。
 */
@Composable
internal fun TwemojiFlagText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified,
    color: Color = Color.Unspecified,
) {
    Text(
        text = text,
        modifier = modifier,
        fontSize = fontSize,
        color = color,
        fontFamily = FontFamily.Default,
    )
}
