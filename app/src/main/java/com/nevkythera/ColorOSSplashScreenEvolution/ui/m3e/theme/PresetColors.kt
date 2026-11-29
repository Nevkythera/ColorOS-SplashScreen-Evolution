package com.Nevkythera.ColorOSSplashScreenEvolution.ui.m3e.theme

import androidx.compose.ui.graphics.Color

/**
 * 复刻自 Amalor 的预设种子色板（用于动态配色的 seed color）。
 * 仅作 UI 库引入，保留全部控件（含未使用项）。
 */
data class RawColor(val key: String, val color: Color)

val PresetColors = listOf(
    RawColor("default", Color(0xFF4A672D)),
    RawColor("pink", Color(0xFFB94073)),
    RawColor("red", Color(0xFFBA1A1A)),
    RawColor("orange", Color(0xFF944A00)),
    RawColor("amber", Color(0xFF8C5300)),
    RawColor("yellow", Color(0xFF795900)),
    RawColor("lime", Color(0xFF5E6400)),
    RawColor("green", Color(0xFF006D39)),
    RawColor("cyan", Color(0xFF006A64)),
    RawColor("teal", Color(0xFF006874)),
    RawColor("light_blue", Color(0xFF00639B)),
    RawColor("blue", Color(0xFF335BBC)),
    RawColor("indigo", Color(0xFF5355A9)),
    RawColor("purple", Color(0xFF6750A4)),
    RawColor("deep_purple", Color(0xFF7E42A4)),
    RawColor("blue_grey", Color(0xFF575D7E)),
    RawColor("brown", Color(0xFF7D524A)),
    RawColor("grey", Color(0xFF5F6162)),
)
