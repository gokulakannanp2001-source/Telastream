package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

/**
 * Provides smooth Android TV pivot scrolling using Compose Foundation's official
 * [BringIntoViewSpec]. Keeps the focused item framed at a comfortable screen fraction
 * while clamping at the start and end of lists to prevent over-scrolling.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvFocusPivotLayout(
    parentFraction: Float = 0.14f,
    childFraction: Float = 0f,
    content: @Composable () -> Unit
) {
    val bringIntoViewSpec = remember(parentFraction, childFraction) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                val initialTarget = parentFraction * containerSize - (childFraction * size)
                val targetLeading = when {
                    size <= containerSize && (containerSize - initialTarget) < size ->
                        containerSize - size
                    initialTarget < 0f -> 0f
                    else -> initialTarget
                }
                return offset - targetLeading
            }
        }
    }

    CompositionLocalProvider(
        LocalBringIntoViewSpec provides bringIntoViewSpec,
        content = content
    )
}

/**
 * Opts a child scrollable back into standard edge-aligned BringIntoView behavior inside
 * a [TvFocusPivotLayout].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DefaultPivotScope(content: @Composable () -> Unit) {
    val defaultSpec = remember { object : BringIntoViewSpec {} }
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides defaultSpec,
        content = content
    )
}

/**
 * Shared snappy TV animation durations so D-pad navigation feels instantaneous.
 */
object TvMotion {
    const val FocusDurationMs = 60
    const val ScreenEnterMs = 140
    const val ScreenExitMs = 100
    const val HeroDebounceMs = 90L
    const val HeroCrossfadeMs = 130
}
