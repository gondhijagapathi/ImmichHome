package com.jagapathi.slidekick.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val CompactWidthBreakpoint: Dp = 600.dp
internal val ExpandedWidthBreakpoint: Dp = 840.dp

@Composable
internal fun windowWidthDp(): Dp {
    val widthPx = LocalWindowInfo.current.containerSize.width
    return if (widthPx > 0) {
        with(LocalDensity.current) { widthPx.toDp() }
    } else {
        ExpandedWidthBreakpoint
    }
}

@Composable
internal fun isCompactWidth(): Boolean = windowWidthDp() < CompactWidthBreakpoint

@Composable
internal fun isTouchInputMode(): Boolean = LocalInputModeManager.current.inputMode == InputMode.Touch
