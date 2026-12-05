package com.Nevkythera.ColorOSSplashScreenEvolution.ui.guide.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView

/**
 * v556：ONextBox C17 引导「外观预览」专用的弹窗材质小样。
 * 严格复刻官方 `ColorOsPopupMiniatureMaterial` —— 用同源的
 * [ColorOsPopupMaterialView] 绘制边缘高光/描边，按预览自己的深浅主题上色，
 * 而不是采样宿主窗口。原版弹窗动画（dynamicanimation）在本页用不到，
 * 已裁剪，避免引入额外依赖。
 */
@Composable
internal fun ColorOsPopupMiniatureMaterial(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val outline = LocalAppVisualEffects.current.outline
    key(darkTheme, density.density, outline) {
        AndroidView(
            factory = { context ->
                ColorOsPopupMaterialView(
                    context = context,
                    darkTheme = darkTheme,
                    cornerRadiusDp = 19f,
                    outlineEnabled = outline,
                ).also { view ->
                    view.isForceDarkAllowed = false
                    view.setBackgroundColor(
                        if (darkTheme) 0xFF19191B.toInt() else 0xFFFDFDFE.toInt(),
                    )
                }
            },
            modifier = modifier,
        )
    }
}
