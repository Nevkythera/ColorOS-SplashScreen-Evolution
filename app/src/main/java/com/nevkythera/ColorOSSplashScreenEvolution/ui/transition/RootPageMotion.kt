package com.Nevkythera.ColorOSSplashScreenEvolution.ui.transition

import androidx.compose.animation.core.spring

// One physical curve for entry, return, interruption and gesture release.
internal val RootPageSpring = spring<Float>(
    dampingRatio = 0.95f,
    stiffness = 300f,
    visibilityThreshold = 0.001f,
)

internal const val RootCoveredPageOffset = -0.25f

// C17-style workspace sink applied to the covered page during an ordinary (non-leash) transition
// such as detail -> detail. The first-level Home -> detail transition already gets the full
// SharedElementSourceTransform from the leash, so this only kicks in for pages pushed on top of
// one another with no floating window — giving them the same "background sinks and blurs" language.
internal const val RootCoveredMinScale = 0.92f
internal const val RootCoveredMaxBlurDp = 12f

internal fun rootLayerFollowsGesture(key: Any, current: Any, previous: Any?, dragging: Boolean): Boolean =
    dragging && (key == current || key == previous)

internal fun rootGesturePageOffset(start: Float, end: Float, progress: Float): Float =
    start + (end - start) * progress.coerceIn(0f, 1f)

/** 0 = page fully in front, 1 = page fully covered (offset reached RootCoveredPageOffset). */
internal fun rootCoveredProgress(offset: Float): Float =
    (-offset / -RootCoveredPageOffset).coerceIn(0f, 1f)
